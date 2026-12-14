package app.kinwave

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi

/** The voice shares and recordings from the circle, gathered once and refreshed when the circle changes. */
object ListenStore {
    val tracks = MutableStateFlow<List<Track>>(emptyList())
    val loading = MutableStateFlow(false)
    private var loadedFor: Set<Long>? = null

    suspend fun refresh(chatIds: Set<Long>, force: Boolean = false) {
        if (!force && loadedFor == chatIds) return
        loadedFor = chatIds
        loading.value = true
        val found = ArrayList<Pair<Int, Track>>()
        for (id in chatIds) for (m in Tg.audioIn(id)) trackOf(m)?.let { found += m.date to it }
        tracks.value = found.sortedByDescending { it.first }.map { it.second }
        loading.value = false
    }
}

private fun listenIds(c: Choices): Set<Long> = c.circle + listOfNotNull(c.sponsor.takeIf { it != 0L })

@Composable
fun Home(open: (Screen) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val choices by Prefs.choices.collectAsStateWithLifecycle()
    val playing by PlayerHub.state.collectAsStateWithLifecycle()
    LaunchedEffect(choices.circle, choices.sponsor) { ListenStore.refresh(listenIds(choices)) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (tab) {
                0 -> CircleTab(choices, open)
                1 -> ListenTab(choices)
                2 -> ChatsTab(choices, open)
                else -> SettingsTab(choices, open)
            }
        }
        playing.track?.let { MiniPlayer(playing) { open(Screen.Player) } }
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(64.dp).clip(RoundedCornerShape(32.dp)).background(CardColor),
            horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically,
        ) {
            TabButton("Circle", Icons.Outlined.Circle, tab == 0) { tab = 0 }
            TabButton("Listen", Icons.Filled.Headphones, tab == 1) { tab = 1 }
            TabButton("Chats", Icons.AutoMirrored.Filled.Chat, tab == 2) { tab = 2 }
            TabButton("Settings", Icons.Filled.Settings, tab == 3) { tab = 3 }
        }
    }
}

@Composable
private fun TabButton(label: String, icon: ImageVector, on: Boolean, onClick: () -> Unit) =
    Column(Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, Modifier.size(24.dp), tint = if (on) Ember else Soft)
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (on) Ember else Soft)
    }

@Composable
fun MiniPlayer(p: Playing, onOpen: () -> Unit) =
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Ink).clickable(onClick = onOpen).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (p.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (p.playing) "Pause" else "Play",
            Modifier.size(34.dp).clip(RoundedCornerShape(17.dp)).clickable { PlayerHub.toggle() }.padding(4.dp), tint = Color.White,
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(p.track?.title.orEmpty(), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val left = ((p.duration - p.position) / 1000).toInt()
            Text(
                when {
                    p.failed -> "Couldn’t get this one"
                    p.loading -> "Getting it…"
                    else -> "${clock(left)} left · ${speedLabel(p.speed)}"
                },
                color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp,
            )
        }
    }

fun speedLabel(speed: Float) = (if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()) + "×"

// --- Circle -----------------------------------------------------------------------------------------------------

@Composable
private fun CircleTab(choices: Choices, open: (Screen) -> Unit) {
    val chats by Tg.chats.collectAsStateWithLifecycle()
    val usersVersion by Tg.usersVersion.collectAsStateWithLifecycle()
    val tracks by ListenStore.tracks.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var asking by remember { mutableStateOf(false) }
    val sponsor = chats.firstOrNull { it.id == choices.sponsor }
    val circle = chats.filter { it.id in choices.circle }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Heading("My Circle")
        if (sponsor != null) {
            Card {
                Column(Modifier.padding(16.dp)) {
                    Text("YOUR SPONSOR", fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, color = Soft)
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(sponsor.id, sponsor.title)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(sponsor.title, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Ink)
                            Text(Tg.preview(sponsor.lastMessage?.content).ifBlank { "No messages yet" }, color = Soft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BigButton("Message", Modifier.weight(1f)) { open(Screen.Chat(sponsor.id)) }
                        // The phone's own dialer makes the call, and only when the sponsor shares their number with you on Telegram.
                        val number = usersVersion.let { (sponsor.type as? TdApi.ChatTypePrivate)?.let { Tg.users[it.userId]?.phoneNumber }.orEmpty() }
                        if (number.isNotBlank()) BigButton("Call", Modifier.weight(1f), color = Ink) {
                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+$number")))
                        }
                    }
                }
            }
        } else {
            Card { Line("Choose your sponsor", "Tap to pick someone from your chats", { Avatar(0, "+", glyph = "+") }, onClick = { open(Screen.EditCircle) }) }
        }
        Caption("My groups")
        if (circle.isEmpty()) Text("No groups chosen yet. Add them in Settings → Your circle.", Modifier.padding(horizontal = 22.dp), color = Soft)
        circle.forEach { chat ->
            Line(chat.title, Tg.preview(chat.lastMessage?.content), { Avatar(chat.id, chat.title, square = Tg.isChannel(chat)) }, onClick = { open(Screen.Chat(chat.id)) }) {
                if (chat.unreadCount > 0) Text("${chat.unreadCount} new", color = Ember, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
        if (tracks.isNotEmpty()) {
            Caption("New to hear")
            tracks.take(3).forEach { TrackLine(it, tracks) }
        }
        if (choices.talkTo.isNotEmpty()) {
            Card(Modifier.clickable { asking = true }, color = Ember) {
                Column(Modifier.padding(16.dp)) {
                    Text("I need to talk", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("One tap messages the people you picked.", color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    if (asking) {
        val names = chats.filter { it.id in choices.talkTo }
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Send “I need to talk”?") },
            text = { Text("This sends “I need to talk. Can you call or message me when you’re free?” to ${names.joinToString(", ") { it.title }}.") },
            confirmButton = {
                TextButton(onClick = {
                    names.forEach { Tg.sendText(it.id, "I need to talk. Can you call or message me when you’re free?") }
                    asking = false
                }) { Text("Send", color = Ember) }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text("Cancel", color = Soft) } },
        )
    }
}

// --- Listen -----------------------------------------------------------------------------------------------------

@Composable
fun TrackLine(track: Track, queue: List<Track>) {
    val playing by PlayerHub.state.collectAsStateWithLifecycle()
    val current = playing.track?.key == track.key
    Line(
        track.title, listOf(track.from, clock(track.seconds)).filter { it.isNotBlank() }.joinToString(" · "),
        { Avatar(track.chatId + track.messageId, track.title, square = true, glyph = if (track.voice) "🎤" else "🎧") },
        onClick = { if (current) PlayerHub.toggle() else PlayerHub.play(track, queue) },
    ) { Icon(if (current && playing.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (current && playing.playing) "Pause" else "Play", tint = if (current) Ember else Soft) }
}

@Composable
private fun ListenTab(choices: Choices) {
    val tracks by ListenStore.tracks.collectAsStateWithLifecycle()
    val loading by ListenStore.loading.collectAsStateWithLifecycle()
    var show by rememberSaveable { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val shown = when (show) {
        1 -> tracks.filter { it.voice }
        2 -> tracks.filter { !it.voice }
        else -> tracks
    }
    Column(Modifier.fillMaxSize()) {
        Heading("Listen")
        Row(Modifier.padding(horizontal = 22.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("New", show == 0) { show = 0 }
            Pill("Voice shares", show == 1) { show = 1 }
            Pill("Recordings", show == 2) { show = 2 }
            Pill("Refresh") { scope.launch { ListenStore.refresh(listenIds(choices), force = true) } }
        }
        if (shown.isEmpty()) {
            Text(
                when {
                    loading -> "Looking through your circle…"
                    listenIds(choices).isEmpty() -> "Add groups and channels to your circle and their voice shares and recordings show up here."
                    else -> "Nothing to hear yet in your circle."
                },
                Modifier.padding(22.dp), color = Soft, fontSize = 16.sp,
            )
        } else {
            LazyColumn(Modifier.fillMaxSize()) { items(shown, key = { it.key }) { TrackLine(it, shown) } }
        }
    }
}

// --- Chats ------------------------------------------------------------------------------------------------------

@Composable
private fun ChatsTab(choices: Choices, open: (Screen) -> Unit) {
    val chats by Tg.chats.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val mine = choices.circle + choices.talkTo + choices.sponsor
    val (inCircle, rest) = chats.partition { it.id in mine }
    // With Focus on, the circle is in front and the rest waits under "Everything else". With it off, it is one list.
    val shown = when {
        filter == 1 -> chats.filter { Tg.isPerson(it) }
        filter == 2 -> chats.filter { !Tg.isPerson(it) }
        filter == 3 -> rest
        choices.focus -> inCircle
        else -> chats
    }
    Column(Modifier.fillMaxSize()) {
        Heading("Chats")
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(if (choices.focus) "My circle" else "All", filter == 0) { filter = 0 }
            Pill("People", filter == 1) { filter = 1 }
            Pill("Groups", filter == 2) { filter = 2 }
            if (choices.focus) Pill("Everything else · ${rest.size}", filter == 3) { filter = 3 }
        }
        if (shown.isEmpty()) Text(if (chats.isEmpty()) "Getting your chats…" else "Nothing here.", Modifier.padding(22.dp), color = Soft, fontSize = 16.sp)
        LazyColumn(Modifier.fillMaxSize()) {
            items(shown, key = { it.id }) { chat ->
                Line(
                    chat.title + if (chat.id == choices.sponsor) "  ·  sponsor" else "", Tg.preview(chat.lastMessage?.content),
                    { Avatar(chat.id, chat.title, square = Tg.isChannel(chat)) }, onClick = { open(Screen.Chat(chat.id)) },
                ) {
                    if (chat.unreadCount > 0) Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Ember).padding(horizontal = 8.dp, vertical = 2.dp)) {
                        Text(chat.unreadCount.toString(), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// --- Settings ---------------------------------------------------------------------------------------------------

@Composable
private fun Toggle(title: String, detail: String, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    Line(title, detail, {}, onClick = if (enabled) ({ onChange(!on) }) else null) {
        Switch(on, onChange, enabled = enabled, colors = SwitchDefaults.colors(checkedTrackColor = Ember))
    }

@Composable
private fun SettingsTab(choices: Choices, open: (Screen) -> Unit) {
    val chats by Tg.chats.collectAsStateWithLifecycle()
    val activity = LocalContext.current as? MainActivity
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    var leaving by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Heading("Settings")
        Caption("Privacy")
        Card {
            Column(Modifier.padding(vertical = 6.dp)) {
                val canLock = activity?.canLock() == true
                Toggle("Lock Kinwave", if (canLock) "Fingerprint, face or your screen lock. Also hides the app in recent apps." else "Set a screen lock on this phone first.", choices.lock, canLock) { on -> Prefs.set { it.copy(lock = on) } }
                Line("Hide my phone number", "Asks Telegram to show your number to nobody.", {}, onClick = {
                    scope.launch { note = if (Tg.hidePhoneNumber()) "Done. Telegram now shows your number to nobody." else "Telegram didn’t accept that. Try again later." }
                })
            }
        }
        Caption("My circle")
        Card {
            Column(Modifier.padding(vertical = 6.dp)) {
                Line("Your circle", "Sponsor: ${chats.firstOrNull { it.id == choices.sponsor }?.title ?: "none"} · ${choices.circle.size} groups and channels", {}, onClick = { open(Screen.EditCircle) })
                Toggle("Focus", "Chats shows your circle first; the rest waits under Everything else.", choices.focus) { on -> Prefs.set { it.copy(focus = on) } }
            }
        }
        Caption("Listening")
        Card {
            Column(Modifier.padding(vertical = 6.dp)) {
                Line("Speed", "Tap to change", {}, onClick = { PlayerHub.cycleSpeed() }) { Text(speedLabel(choices.speed), color = Ember, fontWeight = FontWeight.Bold) }
                Toggle("Play voice shares back to back", "Good for the car.", choices.backToBack) { on -> Prefs.set { it.copy(backToBack = on) } }
            }
        }
        Caption("Account")
        Card { Line("Sign out", "Removes this account and its chats from Kinwave on this phone.", {}, onClick = { leaving = true }) }
        Text(
            "Kinwave ${BuildConfig.VERSION_NAME}. Runs on Telegram’s own system; not made by or affiliated with Telegram. Kinwave has no servers and keeps nothing about you.",
            Modifier.padding(22.dp), color = Soft, fontSize = 13.sp, lineHeight = 19.sp,
        )
    }
    note?.let { AlertDialog(onDismissRequest = { note = null }, text = { Text(it) }, confirmButton = { TextButton(onClick = { note = null }) { Text("OK", color = Ember) } }) }
    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text("Sign out of Kinwave?") },
        text = { Text("Your Telegram account stays as it is. Only this phone’s copy in Kinwave is removed.") },
        confirmButton = {
            TextButton(onClick = {
                leaving = false
                PlayerHub.stop()
                Prefs.clear()
                Tg.signOut()
            }) { Text("Sign out", color = Ember) }
        },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text("Cancel", color = Soft) } },
    )
}
