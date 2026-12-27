package com.example.companion2

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// What fills the screen while an alarm rings: what it's for, readable across the kitchen, and a big
// STOP. A tap anywhere stops it too, for busy or wet hands. Once the sound has ended by itself it
// stays a while as a quieter notice (`ringing` false): dimmer, and with nothing large and bright.
//
// Drawn in the app's own screen, not as a dialog: a dialog is a separate window, so Android brought
// its bars back over the eyes and the light card looked like the phone's own clock had popped up.
@Composable
fun AlarmWindow(labels: List<String>, ringing: Boolean, onStop: () -> Unit) {
    BackHandler(onBack = onStop)
    Row(
        Modifier
            .fillMaxSize()
            .background(Backdrop)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onStop)
            .padding(horizontal = 48.dp, vertical = 24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("Tempo scaduto"), fontSize = 26.sp, color = if (ringing) Warn else Muted, fontWeight = FontWeight.Medium)
            // Several at once: smaller, so they still fit
            val size = if (labels.size > 1) 34.sp else 52.sp
            labels.take(4).forEach {
                Text(
                    it, fontSize = size, lineHeight = size * 1.15f, fontWeight = FontWeight.SemiBold, color = if (ringing) Ink else Muted,
                    maxLines = if (labels.size > 1) 1 else 3, overflow = TextOverflow.Ellipsis
                )
            }
            if (labels.size > 4) Text(tr("e altri {1}", labels.size - 4), fontSize = 22.sp, color = Muted)
        }
        Box(
            Modifier.size(if (ringing) 200.dp else 120.dp).clip(CircleShape)
                .background(if (ringing) Accent else Panel).clickable(role = Role.Button, onClick = onStop),
            contentAlignment = Alignment.Center
        ) {
            if (ringing) Text(tr("STOP"), fontSize = 48.sp, fontWeight = FontWeight.Bold, color = Color(0xFF06222A))
            else Text(tr("OK"), fontSize = 30.sp, fontWeight = FontWeight.Medium, color = Ink)
        }
    }
}
