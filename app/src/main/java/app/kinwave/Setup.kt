package app.kinwave

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
private fun Tick(on: Boolean) =
    Box(Modifier.size(28.dp).clip(CircleShape).then(if (on) Modifier.background(Ember) else Modifier.border(2.dp, Color(0xFFD8CBB7), CircleShape)), contentAlignment = Alignment.Center) {
        if (on) Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = Color.White)
    }

/** Choosing the sponsor, the people for "I need to talk", and the groups and channels for the home screen. */
@Composable
fun CircleSetup(first: Boolean, onDone: () -> Unit) {
    val chats by Tg.chats.collectAsStateWithLifecycle()
    val choices by Prefs.choices.collectAsStateWithLifecycle()
    val people = chats.filter { Tg.isPerson(it) }
    val groups = chats.filter { Tg.isGroup(it) }
    val channels = chats.filter { Tg.isChannel(it) }
    Column(Modifier.fillMaxSize()) {
        Heading(if (first) "Build your circle" else "Your circle")
        Text(
            "Pick who and what shows on your home screen. Everything else stays in Chats. You can change this any time.",
            Modifier.padding(horizontal = 22.dp), color = Soft, fontSize = 15.sp, lineHeight = 21.sp,
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            item { Caption("Your sponsor (tap one)") }
            if (people.isEmpty()) item { Text("Your chats are still loading, or you have no one-to-one chats yet.", Modifier.padding(horizontal = 22.dp), color = Soft) }
            items(people, key = { "s${it.id}" }) { chat ->
                val on = choices.sponsor == chat.id
                Line(chat.title, if (on) "Chosen as sponsor" else "", { Avatar(chat.id, chat.title) }, onClick = {
                    Prefs.set { it.copy(sponsor = if (on) 0 else chat.id, talkTo = if (on) it.talkTo else it.talkTo + chat.id) }
                }) { Tick(on) }
            }
            item { Caption("“I need to talk” goes to") }
            items(people, key = { "t${it.id}" }) { chat ->
                val on = chat.id in choices.talkTo
                Line(chat.title, "", { Avatar(chat.id, chat.title) }, onClick = { Prefs.set { it.copy(talkTo = if (on) it.talkTo - chat.id else it.talkTo + chat.id) } }) { Tick(on) }
            }
            if (groups.isNotEmpty()) item { Caption("Groups") }
            items(groups, key = { "g${it.id}" }) { chat ->
                val on = chat.id in choices.circle
                Line(chat.title, "", { Avatar(chat.id, chat.title) }, onClick = { Prefs.set { it.copy(circle = if (on) it.circle - chat.id else it.circle + chat.id) } }) { Tick(on) }
            }
            if (channels.isNotEmpty()) item { Caption("Channels to listen to") }
            items(channels, key = { "c${it.id}" }) { chat ->
                val on = chat.id in choices.circle
                Line(chat.title, "", { Avatar(chat.id, chat.title, square = true) }, onClick = { Prefs.set { it.copy(circle = if (on) it.circle - chat.id else it.circle + chat.id) } }) { Tick(on) }
            }
        }
        BigButton("Done", Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), onClick = onDone)
    }
}
