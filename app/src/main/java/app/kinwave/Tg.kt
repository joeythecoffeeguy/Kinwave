package app.kinwave

import android.content.Context
import android.os.Build
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * The connection to Telegram, through Telegram's own engine (TDLib). The phone talks straight to Telegram:
 * Kinwave has no server, and nothing here is sent anywhere else.
 */
object Tg {
    /** Where sign-in stands. Null until the engine has started. */
    val auth = MutableStateFlow<TdApi.AuthorizationState?>(null)

    /** The main chat list, newest first. */
    val chats = MutableStateFlow<List<TdApi.Chat>>(emptyList())

    /** Bumped when a person's details arrive, so names on screen fill in. */
    val usersVersion = MutableStateFlow(0)
    val users = ConcurrentHashMap<Long, TdApi.User>()

    val newMessages = MutableSharedFlow<TdApi.Message>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val files = MutableSharedFlow<TdApi.File>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** The last thing Telegram refused, in its own words, for the sign-in screens. */
    val problem = MutableStateFlow<String?>(null)

    val hasKeys get() = BuildConfig.TELEGRAM_API_ID != 0 && BuildConfig.TELEGRAM_API_HASH.isNotBlank()

    private var client: Client? = null
    private val all = HashMap<Long, TdApi.Chat>()
    private val lock = Any()
    private lateinit var dir: File

    fun start(context: Context) {
        if (client != null || !hasKeys) return
        dir = context.applicationContext.filesDir
        try {
            Client.execute(TdApi.SetLogVerbosityLevel(1))
        } catch (_: Throwable) {
            // Quieter logs are a nicety.
        }
        client = Client.create({ update -> onUpdate(update) }, null, null)
    }

    fun send(query: TdApi.Function<*>, result: (TdApi.Object) -> Unit = {}) {
        client?.send(query) { result(it) }
    }

    /** Asks Telegram for something and waits for the answer; null when Telegram says no. */
    @Suppress("UNCHECKED_CAST")
    suspend fun <T : TdApi.Object> ask(query: TdApi.Function<T>): T? = suspendCancellableCoroutine { waiting ->
        val c = client
        if (c == null) {
            waiting.resume(null)
        } else {
            c.send(query) { answer ->
                if (waiting.isActive) waiting.resume(if (answer is TdApi.Error) null else answer as T)
            }
        }
    }

    /** For the sign-in steps: sends, and keeps Telegram's reason when it refuses. */
    fun step(query: TdApi.Function<*>) {
        problem.value = null
        send(query) { if (it is TdApi.Error) problem.value = friendly(it) }
    }

    private fun friendly(e: TdApi.Error): String = when {
        e.message.contains("PHONE_NUMBER_INVALID") -> "That phone number doesn’t look right. Include the country code, like +1."
        e.message.contains("PHONE_CODE_INVALID") -> "That code isn’t right. Check it and try again."
        e.message.contains("PHONE_CODE_EXPIRED") -> "That code has expired. Go back and ask for a new one."
        e.message.contains("PASSWORD_HASH_INVALID") -> "That password isn’t right."
        e.message.contains("FLOOD") || e.code == 429 -> "Telegram is asking you to wait a while before trying again."
        else -> "Telegram said: ${e.message}"
    }

    private fun onUpdate(update: TdApi.Object) {
        when (update) {
            is TdApi.UpdateAuthorizationState -> onAuth(update.authorizationState)
            is TdApi.UpdateNewChat -> change { all[update.chat.id] = update.chat }
            is TdApi.UpdateChatTitle -> edit(update.chatId) { it.title = update.title }
            is TdApi.UpdateChatPhoto -> edit(update.chatId) { it.photo = update.photo }
            is TdApi.UpdateChatLastMessage -> edit(update.chatId) {
                it.lastMessage = update.lastMessage
                it.positions = update.positions
            }
            is TdApi.UpdateChatPosition -> edit(update.chatId) { chat ->
                val rest = chat.positions.filter { it.list.constructor != update.position.list.constructor }
                chat.positions = (if (update.position.order == 0L) rest else rest + update.position).toTypedArray()
            }
            is TdApi.UpdateChatReadInbox -> edit(update.chatId) {
                it.unreadCount = update.unreadCount
                it.lastReadInboxMessageId = update.lastReadInboxMessageId
            }
            is TdApi.UpdateChatNotificationSettings -> edit(update.chatId) { it.notificationSettings = update.notificationSettings }
            is TdApi.UpdateUser -> {
                users[update.user.id] = update.user
                usersVersion.value++
            }
            is TdApi.UpdateNewMessage -> newMessages.tryEmit(update.message)
            is TdApi.UpdateFile -> files.tryEmit(update.file)
            else -> Unit
        }
    }

    private fun onAuth(state: TdApi.AuthorizationState) {
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> send(
                TdApi.SetTdlibParameters(
                    false,
                    File(dir, "td").absolutePath,
                    File(dir, "td-files").absolutePath,
                    null,
                    true,
                    true,
                    true,
                    false,
                    BuildConfig.TELEGRAM_API_ID,
                    BuildConfig.TELEGRAM_API_HASH,
                    Locale.getDefault().language.ifBlank { "en" },
                    Build.MODEL ?: "Android",
                    Build.VERSION.RELEASE ?: "",
                    BuildConfig.VERSION_NAME,
                ),
            )
            is TdApi.AuthorizationStateReady -> send(TdApi.LoadChats(TdApi.ChatListMain(), 200))
            is TdApi.AuthorizationStateClosed -> {
                // Signed out: a fresh engine waits for the next sign-in.
                synchronized(lock) { all.clear() }
                chats.value = emptyList()
                users.clear()
                client = Client.create({ update -> onUpdate(update) }, null, null)
            }
            else -> Unit
        }
        auth.value = state
    }

    private fun edit(chatId: Long, change: (TdApi.Chat) -> Unit) = change { all[chatId]?.let(change) }

    private fun change(block: () -> Unit) {
        synchronized(lock) {
            block()
            chats.value = all.values
                .mapNotNull { chat -> mainOrder(chat).takeIf { it != 0L }?.let { chat to it } }
                .sortedByDescending { it.second }
                .map { it.first }
        }
    }

    private fun mainOrder(chat: TdApi.Chat): Long =
        chat.positions.firstOrNull { it.list is TdApi.ChatListMain }?.order ?: 0L

    fun chat(id: Long): TdApi.Chat? = synchronized(lock) { all[id] }

    fun signOut() = send(TdApi.LogOut())

    // --- What a chat is ---------------------------------------------------------------------------------------------

    fun isPerson(chat: TdApi.Chat) = chat.type is TdApi.ChatTypePrivate
    fun isChannel(chat: TdApi.Chat) = (chat.type as? TdApi.ChatTypeSupergroup)?.isChannel == true
    fun isGroup(chat: TdApi.Chat) = !isPerson(chat) && !isChannel(chat) && chat.type !is TdApi.ChatTypeSecret

    fun senderName(message: TdApi.Message): String = when (val s = message.senderId) {
        is TdApi.MessageSenderUser -> users[s.userId]?.let { "${it.firstName} ${it.lastName}".trim() }.orEmpty()
        is TdApi.MessageSenderChat -> chat(s.chatId)?.title.orEmpty()
        else -> ""
    }

    /** One line that stands for a message in a list. */
    fun preview(content: TdApi.MessageContent?): String = when (content) {
        null -> ""
        is TdApi.MessageText -> content.text.text
        is TdApi.MessageVoiceNote -> "🎤 Voice share · ${clock(content.voiceNote.duration)}"
        is TdApi.MessageAudio -> "🎧 ${content.audio.title.ifBlank { content.audio.fileName.ifBlank { "Recording" } }}"
        is TdApi.MessagePhoto -> "Photo" + content.caption.text.let { if (it.isBlank()) "" else " · $it" }
        is TdApi.MessageVideo -> "Video"
        is TdApi.MessageVideoNote -> "Video message"
        is TdApi.MessageDocument -> "File · ${content.document.fileName}"
        is TdApi.MessageSticker -> "${content.sticker.emoji} Sticker"
        is TdApi.MessageAnimation -> "GIF"
        is TdApi.MessageCall -> "Call"
        is TdApi.MessageLocation -> "Location"
        is TdApi.MessageContact -> "Contact"
        is TdApi.MessagePoll -> "Poll"
        else -> "Message"
    }

    // --- Messages ---------------------------------------------------------------------------------------------------

    /** The latest messages of a chat, newest first. Telegram hands them over in small pieces, so ask until there are enough. */
    suspend fun history(chatId: Long, before: Long = 0, want: Int = 40): List<TdApi.Message> {
        val out = ArrayList<TdApi.Message>()
        var from = before
        repeat(6) {
            val page = ask(TdApi.GetChatHistory(chatId, from, 0, want, false))?.messages ?: return out
            if (page.isEmpty()) return out
            out += page
            from = page.last().id
            if (out.size >= want) return out
        }
        return out
    }

    fun sendText(chatId: Long, text: String) {
        val content = TdApi.InputMessageText(TdApi.FormattedText(text, null), null, true)
        send(TdApi.SendMessage(chatId, null, null, null, null, content))
    }

    /** Marks messages as seen, as every Telegram app must. */
    fun seen(chatId: Long, ids: List<Long>) {
        if (ids.isNotEmpty()) send(TdApi.ViewMessages(chatId, ids.toLongArray(), null, false))
    }

    /** The voice shares and recordings of a chat, newest first. */
    suspend fun audioIn(chatId: Long, limit: Int = 30): List<TdApi.Message> {
        val voice = ask(TdApi.SearchChatMessages(chatId, null, "", null, 0, 0, limit, TdApi.SearchMessagesFilterVoiceNote()))?.messages.orEmpty()
        val audio = ask(TdApi.SearchChatMessages(chatId, null, "", null, 0, 0, limit, TdApi.SearchMessagesFilterAudio()))?.messages.orEmpty()
        return (voice.toList() + audio.toList()).sortedByDescending { it.date }
    }

    /** Downloads a file fully and returns where it is on the phone; null when it can't be had. */
    suspend fun download(fileId: Int): String? {
        val file = ask(TdApi.DownloadFile(fileId, 16, 0, 0, true)) ?: return null
        return file.local.path.takeIf { file.local.isDownloadingCompleted && it.isNotBlank() }
    }

    /** Asks Telegram to show the phone number to nobody. Only ever called from a button the person taps. */
    suspend fun hidePhoneNumber(): Boolean {
        val nobody = TdApi.UserPrivacySettingRules(arrayOf(TdApi.UserPrivacySettingRuleRestrictAll()))
        return ask(TdApi.SetUserPrivacySettingRules(TdApi.UserPrivacySettingShowPhoneNumber(), nobody)) != null
    }
}

/** 75 -> "1:15", 3700 -> "1:01:40". */
fun clock(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val r = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, r) else "%d:%02d".format(m, r)
}
