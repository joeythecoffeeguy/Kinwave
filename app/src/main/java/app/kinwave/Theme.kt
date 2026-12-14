package app.kinwave

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Icon

val Paper = Color(0xFFFFFAF2)
val Ink = Color(0xFF2A2118)
val Soft = Color(0xFF7A6C5D)
val Ember = Color(0xFFC2591F)
val Chip = Color(0xFFEFE5D6)
val CardColor = Color.White

@Composable
fun KinwaveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(primary = Ember, onPrimary = Color.White, background = Paper, surface = Paper, onBackground = Ink, onSurface = Ink, surfaceVariant = Chip, secondaryContainer = Chip),
        content = content,
    )
}

private val avatarColors = listOf(0xFFC2591F, 0xFF267A4E, 0xFF3050C0, 0xFF5B3FC0, 0xFFC0479B, 0xFF0A7F74, 0xFF8A5A12).map { Color(it) }

@Composable
fun Avatar(id: Long, title: String, size: Int = 48, square: Boolean = false, glyph: String? = null) {
    val initials = glyph ?: title.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifBlank { "•" }
    Box(
        Modifier.size(size.dp).clip(if (square) RoundedCornerShape((size / 4).dp) else CircleShape).background(avatarColors[(Math.floorMod(id, avatarColors.size.toLong())).toInt()]),
        contentAlignment = Alignment.Center,
    ) { Text(initials, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size / 2.6).sp) }
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(start = 22.dp, end = 22.dp, top = 10.dp, bottom = 6.dp), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = Ink)

@Composable
fun Caption(text: String) =
    Text(text.uppercase(), Modifier.padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 6.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, color = Soft)

@Composable
fun Card(modifier: Modifier = Modifier, color: Color = CardColor, content: @Composable () -> Unit) =
    Box(modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(color)) { content() }

@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, color: Color = Ember, enabled: Boolean = true, onClick: () -> Unit) =
    Box(
        modifier.height(52.dp).clip(RoundedCornerShape(26.dp)).background(if (enabled) color else color.copy(alpha = 0.4f)).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp) }

@Composable
fun Pill(text: String, on: Boolean = false, icon: ImageVector? = null, onClick: () -> Unit) =
    Row(
        Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(if (on) Ember else Chip).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = if (on) Color.White else Ink)
        Text(text, color = if (on) Color.White else Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
    }

/** One line of a list: a picture, two lines of words, and something at the end. */
@Composable
fun Line(title: String, detail: String, leading: @Composable () -> Unit, onClick: (() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit = {}) =
    Row(
        Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(horizontal = 22.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotBlank()) Text(detail, fontSize = 14.sp, color = Soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
