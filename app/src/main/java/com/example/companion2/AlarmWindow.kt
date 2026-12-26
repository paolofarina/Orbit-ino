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
// STOP. A tap anywhere stops it too, for busy or wet hands.
@Composable
fun AlarmWindow(labels: List<String>, onStop: () -> Unit) {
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
            Text("Tempo scaduto", fontSize = 26.sp, color = Warn, fontWeight = FontWeight.Medium)
            // Several at once: smaller, so they still fit
            val size = if (labels.size > 1) 34.sp else 52.sp
            labels.take(4).forEach {
                Text(
                    it, fontSize = size, lineHeight = size * 1.15f, fontWeight = FontWeight.SemiBold, color = Ink,
                    maxLines = if (labels.size > 1) 1 else 3, overflow = TextOverflow.Ellipsis
                )
            }
            if (labels.size > 4) Text("e altri ${labels.size - 4}", fontSize = 22.sp, color = Muted)
        }
        Box(
            Modifier.size(200.dp).clip(CircleShape).background(Accent).clickable(role = Role.Button, onClick = onStop),
            contentAlignment = Alignment.Center
        ) { Text("STOP", fontSize = 48.sp, fontWeight = FontWeight.Bold, color = Color(0xFF06222A)) }
    }
}
