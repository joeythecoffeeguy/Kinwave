package app.kinwave

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.drinkless.tdlib.TdApi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val timeOfDay = SimpleDateFormat("h:mm a", Locale.getDefault())

/** One chat: its messages, newest at the bottom, and a box to write in. Anything that can be heard plays in the player. */
@Composable
fun ChatScreen(chatId: Long, open: (Screen) -> Unit, back: () -> Unit) {
    val chats by Tg.chats.collectAsStateWithLifecycle()
    val usersVersion by Tg.usersVersion.collectAsStateWithLifecycle()
    val chat = chats.firstOrNull { it.id == chatId } ?: Tg.chat(chatId)
    val messages = remember(chatId) { mutableStateListOf<TdApi.Message>() } // newest first
    var loaded by remember(chatId) { mutableStateOf(false) }
    var more by remember(chatId) { mutableStateOf(true) }
    var draft by rememberSaveable(chatId) { mutableStateOf("") }
    val list = rememberLazyListState()
    val playing by PlayerHub.state.collectAsStateWithLifecycle()

    DisposableEffect(chatId) {
        Tg.send(TdApi.OpenChat(chatId))
        onDispose { Tg.send(TdApi.CloseChat(chatId)) }
    }
    LaunchedEffect(chatId) {
        val first = Tg.history(chatId)
        messages.addAll(first)
        loaded = true
        more = first.isNotEmpty()
        Tg.seen(chatId, first.map { it.id })
    }
    LaunchedEffect(chatId) {
        Tg.newMessages.collect { m ->
            if (m.chatId == chatId && messages.none { it.id == m.id }) {
                // A message being sent first appears under a temporary number; when Telegram confirms it, the list is read again.
                messages.add(0, m)
                Tg.seen(chatId, listOf(m.id))
            }
        }
    }
    // Reaching the oldest message on screen brings the ones before it.
    val nearEnd by remember { derivedStateOf { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.layoutInfo.totalItemsCount - 4 } }
    LaunchedEffect(nearEnd, loaded) {
        if (nearEnd && loaded && more && messages.isNotEmpty()) {
            val older = Tg.history(chatId, before = messages.last().id).filter { o -> messages.none { it.id == o.id } }
            if (older.isEmpty()) more = false else messages.addAll(older)
        }
    }

    val group = chat != null && !Tg.isPerson(chat) && !Tg.isChannel(chat)
    val tracks = messages.mapNotNull { trackOf(it) }.reversed()
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", Modifier.size(44.dp).clip(CircleShape).clickable(onClick = back).padding(10.dp), tint = Ink)
            if (chat != null) Avatar(chat.id, chat.title, size = 38, square = Tg.isChannel(chat))
            Spacer(Modifier.width(10.dp))
            Text(chat?.title.orEmpty(), fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, reverseLayout = true) {
            items(messages, key = { it.id }) { m ->
                val mine = m.isOutgoing
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 3.dp), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                    Column(
                        Modifier.widthIn(max = 310.dp).clip(RoundedCornerShape(20.dp)).background(if (mine) Ember else CardColor).padding(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        val ink = if (mine) Color.White else Ink
                        if (group && !mine) usersVersion.let { Text(Tg.senderName(m), color = Ember, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
                        val track = trackOf(m)
                        when {
                            track != null -> {
                                val current = playing.track?.key == track.key
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        if (current && playing.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (current && playing.playing) "Pause" else "Play",
                                        Modifier.size(40.dp).clip(CircleShape).background(if (mine) Color.White.copy(alpha = 0.25f) else Chip).clickable {
                                            if (current) PlayerHub.toggle() else PlayerHub.play(track, tracks.dropWhile { it.key != track.key })
                                        }.padding(8.dp),
                                        tint = ink,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(if (track.voice) "Voice share" else track.title, color = ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(clock(track.seconds), color = ink.copy(alpha = 0.7f), fontSize = 13.sp)
                                    }
                                }
                                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Pill("＋ Queue") { PlayerHub.addToQueue(track) }
                                    if (current) Pill("Open player") { open(Screen.Player) }
                                }
                            }
                            m.content is TdApi.MessageText -> Text((m.content as TdApi.MessageText).text.text, color = ink, fontSize = 16.sp, lineHeight = 22.sp)
                            // Photos, videos, stickers and files arrive and are named; showing them in full comes in the next step.
                            else -> Text(Tg.preview(m.content), color = ink, fontSize = 15.sp, fontStyle = FontStyle.Italic)
                        }
                        Text(timeOfDay.format(Date(m.date * 1000L)), Modifier.align(Alignment.End), color = ink.copy(alpha = 0.6f), fontSize = 11.sp)
                    }
                }
            }
        }
        if (playing.track != null) MiniPlayer(playing) { open(Screen.Player) }
        if (chat != null && !Tg.isChannel(chat)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = draft, onValueChange = { draft = it }, placeholder = { Text("Message") }, maxLines = 4,
                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(24.dp),
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(if (draft.isBlank()) Ember.copy(alpha = 0.4f) else Ember).clickable(enabled = draft.isNotBlank()) {
                        Tg.sendText(chatId, draft.trim())
                        draft = ""
                    },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = Color.White) }
            }
        }
    }
}
