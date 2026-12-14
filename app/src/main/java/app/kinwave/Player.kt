package app.kinwave

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import java.io.File

/** Something to hear: a voice share or a recording from a chat. */
data class Track(val chatId: Long, val messageId: Long, val fileId: Int, val title: String, val from: String, val seconds: Int, val voice: Boolean) {
    val key get() = "$chatId:$messageId"
}

fun trackOf(message: TdApi.Message): Track? {
    val from = Tg.chat(message.chatId)?.title.orEmpty()
    return when (val c = message.content) {
        is TdApi.MessageVoiceNote -> Track(message.chatId, message.id, c.voiceNote.voice.id, Tg.senderName(message).ifBlank { "Voice share" }, from, c.voiceNote.duration, true)
        is TdApi.MessageAudio -> Track(
            message.chatId, message.id, c.audio.audio.id,
            c.audio.title.ifBlank { c.audio.fileName.substringBeforeLast('.').ifBlank { "Recording" } },
            listOf(c.audio.performer, from).filter { it.isNotBlank() }.distinct().joinToString(" · "), c.audio.duration, false,
        )
        else -> null
    }
}

/** Plays in the background with the usual lock-screen controls. The lock screen shows the title only when the app isn't locked. */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        session = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}

data class Playing(
    val track: Track? = null,
    val queue: List<Track> = emptyList(),
    val playing: Boolean = false,
    val loading: Boolean = false,
    val position: Long = 0,
    val duration: Long = 0,
    val speed: Float = 1f,
    /** When the sleep timer stops playback, as a clock time in milliseconds; 0 when off. */
    val sleepAt: Long = 0,
    val failed: Boolean = false,
)

/** The one player of the app. Screens read [state] and call the functions. */
object PlayerHub {
    val state = MutableStateFlow(Playing())
    private val scope = CoroutineScope(Dispatchers.Main)
    private var controller: MediaController? = null
    private var loadJob: Job? = null
    private var sleepJob: Job? = null
    private lateinit var app: Context

    fun start(context: Context) {
        app = context.applicationContext
        scope.launch {
            while (isActive) {
                controller?.let { c ->
                    if (state.value.track != null && !state.value.loading) {
                        state.value = state.value.copy(position = c.currentPosition.coerceAtLeast(0), duration = c.duration.takeIf { it > 0 } ?: state.value.duration)
                    }
                }
                delay(500)
            }
        }
    }

    private suspend fun controller(): MediaController {
        controller?.let { return it }
        val c = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync().await()
        c.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                state.value = state.value.copy(playing = isPlaying)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) next(auto = true)
            }
        })
        controller = c
        return c
    }

    /** Plays [track]; [queue] is what follows it (the list it was tapped in). */
    fun play(track: Track, queue: List<Track> = listOf(track)) {
        loadJob?.cancel()
        state.value = state.value.copy(track = track, queue = queue, loading = true, failed = false, position = 0, duration = track.seconds * 1000L, playing = false)
        loadJob = scope.launch {
            val c = controller()
            c.stop()
            val path = Tg.download(track.fileId)
            if (path == null) {
                state.value = state.value.copy(loading = false, failed = true)
                return@launch
            }
            // The lock screen and the notification never name the talk or the person while the app lock is on.
            val hide = Prefs.choices.value.lock
            val item = MediaItem.Builder()
                .setUri(Uri.fromFile(File(path)))
                .setMediaMetadata(MediaMetadata.Builder().setTitle(if (hide) "Audio" else track.title).setArtist(if (hide) "Kinwave" else track.from).build())
                .build()
            c.setMediaItem(item)
            c.setPlaybackSpeed(Prefs.choices.value.speed)
            c.prepare()
            c.play()
            state.value = state.value.copy(loading = false, speed = Prefs.choices.value.speed)
        }
    }

    fun toggle() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun seekBy(ms: Long) {
        val c = controller ?: return
        c.seekTo((c.currentPosition + ms).coerceIn(0, maxOf(0, c.duration)))
    }

    fun seekTo(fraction: Float) {
        val c = controller ?: return
        if (c.duration > 0) c.seekTo((c.duration * fraction).toLong())
    }

    fun next(auto: Boolean = false) {
        val s = state.value
        val i = s.queue.indexOfFirst { it.key == s.track?.key }
        val following = s.queue.getOrNull(i + 1)
        // Voice shares follow each other only when that is switched on; recordings always carry on down the list.
        if (following == null || (auto && s.track?.voice == true && !Prefs.choices.value.backToBack)) {
            if (auto) state.value = s.copy(playing = false)
            return
        }
        play(following, s.queue)
    }

    fun previous() {
        val s = state.value
        val i = s.queue.indexOfFirst { it.key == s.track?.key }
        if ((controller?.currentPosition ?: 0) > 4000 || i <= 0) controller?.seekTo(0) else play(s.queue[i - 1], s.queue)
    }

    fun addToQueue(track: Track) {
        val s = state.value
        if (s.track == null) play(track) else if (s.queue.none { it.key == track.key }) state.value = s.copy(queue = s.queue + track)
    }

    fun cycleSpeed() {
        val steps = listOf(1f, 1.2f, 1.5f, 2f, 0.8f)
        val nextSpeed = steps[(steps.indexOfFirst { it == Prefs.choices.value.speed } + 1) % steps.size]
        Prefs.set { it.copy(speed = nextSpeed) }
        controller?.setPlaybackSpeed(nextSpeed)
        state.value = state.value.copy(speed = nextSpeed)
    }

    /** Sleep timer: 0 turns it off. */
    fun sleepIn(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) {
            state.value = state.value.copy(sleepAt = 0)
            return
        }
        state.value = state.value.copy(sleepAt = System.currentTimeMillis() + minutes * 60_000L)
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            controller?.pause()
            state.value = state.value.copy(sleepAt = 0)
        }
    }

    fun stop() {
        loadJob?.cancel()
        sleepJob?.cancel()
        controller?.stop()
        state.value = Playing()
    }
}
