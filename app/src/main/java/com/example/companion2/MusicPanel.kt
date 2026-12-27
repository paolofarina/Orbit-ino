package com.example.companion2

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// What's playing, readable across the kitchen, with big buttons: pause, next, close. It fades away
// after a while (see MusicControl.showPanel) and leaves the small MusicStrip.
// onUsed: a button was pressed, which also settles a conversation opened by the tap before it.
@Composable
fun MusicPanel(now: NowPlaying?, player: MusicControl, onNeedsAccess: () -> Unit, onUsed: () -> Unit, modifier: Modifier) {
    // Kept while it fades out, when there's nothing left to show
    var last by remember { mutableStateOf<NowPlaying?>(null) }
    if (now != null && now != last) last = now
    AnimatedVisibility(now != null, modifier, enter = fadeIn(), exit = fadeOut()) {
        val song = last ?: return@AnimatedVisibility
        Row(
            Modifier
                .padding(horizontal = 24.dp, vertical = 14.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Panel.copy(alpha = 0.92f))
                // A tap beside the buttons is for the panel, not for the eyes behind it
                .clickable(remember { MutableInteractionSource() }, indication = null) {
                    if (song.hidden) onNeedsAccess() else player.showPanel()
                }
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (song.playing) song.app else "${song.app}  ·  ${tr("in pausa: tocca gli occhi per parlare")}",
                    fontSize = 18.sp, color = Accent, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                val title = if (song.hidden) tr("Tocca qui per farmi vedere il titolo") else song.title
                Text(
                    title, fontSize = if (song.hidden) 26.sp else 34.sp, lineHeight = 38.sp,
                    fontWeight = FontWeight.SemiBold, color = Ink,
                    maxLines = if (song.artist.isBlank()) 2 else 1, overflow = TextOverflow.Ellipsis
                )
                if (song.artist.isNotBlank()) {
                    Text(song.artist, fontSize = 26.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            PanelButton(if (song.playing) tr("Pausa") else tr("Riprendi"), main = true, { if (song.playing) pauseIcon(it) else playIcon(it) }) {
                player.showPanel()
                player.controlSoon(if (song.playing) "pause" else "resume")
                onUsed()
            }
            PanelButton(tr("Avanti"), icon = { nextIcon(it) }) {
                player.showPanel()
                player.controlSoon("next")
                onUsed()
            }
            PanelButton(tr("Chiudi"), icon = { closeIcon(it) }) {
                player.hidePanel()
                player.controlSoon("close")
                onUsed()
            }
        }
    }
}

// What's left on the screen once the panel goes: small, dim and never quite in the same place, so it
// can stay for as long as the music plays without marking the screen. A tap brings the panel back.
@Composable
fun MusicStrip(now: NowPlaying?, shift: Int, alpha: Float, player: MusicControl, modifier: Modifier) {
    val song = now ?: return
    Row(
        modifier
            .offset(x = (STRIP_X[shift % STRIP_X.size]).dp, y = -(STRIP_Y[shift % STRIP_Y.size]).dp)
            .alpha(alpha)
            .clip(RoundedCornerShape(28.dp))
            .clickable(role = Role.Button) { player.showPanel() }
            .padding(start = 18.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            listOf(song.title.ifBlank { song.app }, song.artist).filter { it.isNotBlank() }.joinToString("  ·  "),
            fontSize = 22.sp, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 420.dp)
        )
        Box(
            Modifier.size(56.dp).clip(CircleShape)
                .clickable(onClickLabel = tr("Pausa"), role = Role.Button) {
                    player.showPanel()
                    player.controlSoon("pause")
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(22.dp)) { pauseIcon(Ink) }
        }
    }
}

// Where the strip moves to, one step at a time (different lengths, so the places rarely repeat)
private val STRIP_X = listOf(0, 24, 48, 20, -16, -44, -24)
private val STRIP_Y = listOf(6, 14, 22, 12, 28)

@Composable
private fun PanelButton(label: String, main: Boolean = false, icon: DrawScope.(Color) -> Unit, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClick = onClick).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(if (main) Accent else Color(0xFF252A35)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.size(30.dp)) { icon(if (main) Color(0xFF06222A) else Ink) }
        }
        Text(label, fontSize = 16.sp, color = Ink, maxLines = 1)
    }
}

private fun DrawScope.pauseIcon(color: Color) {
    val bar = Size(size.width * 0.3f, size.height)
    drawRect(color, Offset(size.width * 0.08f, 0f), bar)
    drawRect(color, Offset(size.width * 0.62f, 0f), bar)
}

private fun DrawScope.triangle(color: Color, left: Float, right: Float) = drawPath(
    Path().apply {
        moveTo(left, 0f)
        lineTo(right, size.height / 2f)
        lineTo(left, size.height)
        close()
    }, color
)

private fun DrawScope.playIcon(color: Color) = triangle(color, size.width * 0.15f, size.width)

private fun DrawScope.nextIcon(color: Color) {
    triangle(color, 0f, size.width * 0.75f)
    drawRect(color, Offset(size.width * 0.8f, 0f), Size(size.width * 0.18f, size.height))
}

private fun DrawScope.closeIcon(color: Color) {
    val edge = size.width * 0.1f
    val far = size.width - edge
    drawLine(color, Offset(edge, edge), Offset(far, far), size.width * 0.16f, StrokeCap.Round)
    drawLine(color, Offset(far, edge), Offset(edge, far), size.width * 0.16f, StrokeCap.Round)
}
