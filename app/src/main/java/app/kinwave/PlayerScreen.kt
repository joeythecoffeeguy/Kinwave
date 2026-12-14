package app.kinwave

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** The full player: where you are in the talk, back and forward, speed, sleep timer, and what comes next. */
@Composable
fun PlayerScreen(back: () -> Unit) {
    val p by PlayerHub.state.collectAsStateWithLifecycle()
    val track = p.track
    if (track == null) {
        back()
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Filled.KeyboardArrowDown, "Close the player", Modifier.padding(top = 6.dp).size(44.dp).clip(CircleShape).clickable(onClick = back).padding(6.dp), tint = Ink)
        Box(
            Modifier.padding(top = 8.dp).fillMaxWidth(0.86f).aspectRatio(1f).clip(RoundedCornerShape(34.dp)).background(Brush.linearGradient(listOf(Color(0xFFE39A4D), Ember, Color(0xFF7A2F12)))),
            contentAlignment = Alignment.Center,
        ) { Icon(if (track.voice) Icons.Filled.Mic else Icons.Filled.Headphones, null, Modifier.size(110.dp), tint = Color.White.copy(alpha = 0.9f)) }
        Text(track.title, Modifier.padding(top = 22.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink, textAlign = TextAlign.Center, maxLines = 2)
        Text(track.from, color = Soft, fontSize = 15.sp, textAlign = TextAlign.Center, maxLines = 1)
        if (p.failed) Text("Couldn’t get this one. Check your connection and tap play again.", Modifier.padding(top = 10.dp), color = Color(0xFFB3261E), textAlign = TextAlign.Center)

        Slider(
            value = if (p.duration > 0) (p.position.toFloat() / p.duration).coerceIn(0f, 1f) else 0f,
            onValueChange = { PlayerHub.seekTo(it) }, enabled = !p.loading && !p.failed,
            colors = SliderDefaults.colors(thumbColor = Ember, activeTrackColor = Ember, inactiveTrackColor = Chip), modifier = Modifier.padding(top = 14.dp),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(clock((p.position / 1000).toInt()), color = Soft, fontSize = 13.sp)
            Text("−" + clock(((p.duration - p.position) / 1000).toInt()), color = Soft, fontSize = 13.sp)
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.SkipPrevious, "Previous", Modifier.size(44.dp).clip(CircleShape).clickable { PlayerHub.previous() }.padding(6.dp), tint = Ink)
            Icon(Icons.Filled.Replay10, "Back 10 seconds", Modifier.size(48.dp).clip(CircleShape).clickable { PlayerHub.seekBy(-10_000) }.padding(6.dp), tint = Ink)
            Box(Modifier.size(78.dp).clip(CircleShape).background(Ember).clickable { if (p.failed) PlayerHub.play(track, p.queue) else PlayerHub.toggle() }, contentAlignment = Alignment.Center) {
                if (p.loading) CircularProgressIndicator(color = Color.White, modifier = Modifier.size(30.dp), strokeWidth = 3.dp)
                else Icon(if (p.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (p.playing) "Pause" else "Play", Modifier.size(40.dp), tint = Color.White)
            }
            Icon(Icons.Filled.Forward30, "Forward 30 seconds", Modifier.size(48.dp).clip(CircleShape).clickable { PlayerHub.seekBy(30_000) }.padding(6.dp), tint = Ink)
            Icon(Icons.Filled.SkipNext, "Next", Modifier.size(44.dp).clip(CircleShape).clickable { PlayerHub.next() }.padding(6.dp), tint = Ink)
        }
        Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("${speedLabel(p.speed)} speed") { PlayerHub.cycleSpeed() }
            val left = ((p.sleepAt - System.currentTimeMillis()) / 60_000).toInt() + 1
            Pill(if (p.sleepAt > 0) "Sleep · $left min" else "Sleep timer", on = p.sleepAt > 0) {
                // Each tap steps through off, 15, 30 and 60 minutes.
                PlayerHub.sleepIn(when { p.sleepAt == 0L -> 15; left <= 15 -> 30; left <= 30 -> 60; else -> 0 })
            }
        }
        val i = p.queue.indexOfFirst { it.key == track.key }
        val after = p.queue.drop(i + 1)
        if (after.isNotEmpty()) {
            Text("UP NEXT · ${after.size}", Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 4.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, color = Soft)
            after.take(8).forEach { next ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { PlayerHub.play(next, p.queue) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(next.title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
                        Text(listOf(next.from, clock(next.seconds)).filter { it.isNotBlank() }.joinToString(" · "), color = Soft, fontSize = 13.sp, maxLines = 1)
                    }
                }
            }
        }
        Box(Modifier.size(24.dp))
    }
}
