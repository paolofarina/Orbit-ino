package com.example.companion2

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------- The rows every settings page is made of ----------------
//
// A page is one or more SettingsGroup { } panels. Each line in a panel is one row: a name, a few
// words of help when the name isn't enough, and one control on the right. Rows are tall enough to
// read and hit with the phone in the hand, and about six fit on the screen: keep pages near that,
// so little has to be hunted for by scrolling. Names are 17 sp and help 14 sp; nothing goes below 13.

// Text and lines that mean "fine" and "needs you"
val Good = Color(0xFF7BE495)
val Warn = Color(0xFFFFC857)

class SettingsRows {
    internal val rows = mutableListOf<@Composable () -> Unit>()

    // Anything that isn't one of the standard rows below
    fun row(content: @Composable () -> Unit) {
        rows += content
    }

    fun switch(label: String, checked: Boolean, help: String = "", onChange: (Boolean) -> Unit) = row {
        Row(
            // The whole row flips it, not just the small switch
            Modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT)
                .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RowLabel(label, help, Modifier.weight(1f))
            Switch(checked = checked, onCheckedChange = null)
        }
    }

    // `shown` is the value in words, on the right of the slider
    fun slider(
        label: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String,
        help: String = "", steps: Int = 0, onChange: (Float) -> Unit
    ) = row {
        Row(Modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            RowLabel(label, help, Modifier.weight(1f))
            Slider(
                value = value.coerceIn(range), onValueChange = onChange, valueRange = range, steps = steps,
                modifier = Modifier.width(210.dp).semantics { contentDescription = label }
            )
            Text(
                shown, fontSize = 16.sp, color = Ink, maxLines = 1,
                modifier = Modifier.padding(start = 12.dp).width(64.dp)
            )
        }
    }

    // A few choices beside the name, or (`wide`) on their own line below it
    fun <T> choices(
        label: String, options: List<Pair<T, String>>, selected: T?, help: String = "", wide: Boolean = false,
        onPick: (T) -> Unit
    ) = row {
        val pills = @Composable {
            ChoiceRow { options.forEach { (value, name) -> Choice(name, value == selected) { onPick(value) } } }
        }
        if (wide) {
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RowLabel(label, help)
                pills()
            }
        } else {
            Row(Modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                RowLabel(label, help, Modifier.weight(1f))
                pills()
            }
        }
    }

    // Opens another page; `value` is what's set now
    fun link(label: String, value: String, help: String = "", onClick: () -> Unit) = row {
        Row(
            Modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT)
                .clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RowLabel(label, help, Modifier.weight(1f))
            Text(
                value, fontSize = 17.sp, color = Accent, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 8.dp)
            )
            Chevron(Accent)
        }
    }

    fun button(label: String, action: String, help: String = "", enabled: Boolean = true, onClick: () -> Unit) = row {
        Row(Modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            RowLabel(label, help, Modifier.weight(1f))
            OutlinedButton(onClick = onClick, enabled = enabled) { Text(action, fontSize = 16.sp) }
        }
    }

    fun info(label: String, value: String, help: String = "", color: Color = Ink) = row {
        Row(Modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            RowLabel(label, help, Modifier.weight(1f))
            Text(value, fontSize = 16.sp, color = color)
        }
    }
}

val ROW_HEIGHT = 58.dp

// A panel of rows, with a hairline between them
@Composable
fun SettingsGroup(build: SettingsRows.() -> Unit) {
    val rows = SettingsRows().apply(build).rows
    if (rows.isEmpty()) return
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Panel)
            .border(1.dp, Hairline, RoundedCornerShape(18.dp))
            .padding(horizontal = 20.dp)
    ) {
        rows.forEachIndexed { i, row ->
            if (i > 0) HorizontalDivider(color = Hairline)
            row()
        }
    }
}

@Composable
private fun RowLabel(label: String, help: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(end = 16.dp)) {
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink, lineHeight = 21.sp)
        if (help.isNotEmpty()) Text(help, fontSize = 14.sp, color = Muted, lineHeight = 19.sp)
    }
}

@Composable
private fun Chevron(color: Color) {
    Canvas(Modifier.size(14.dp)) {
        val line = 2.dp.toPx()
        drawLine(color, Offset(size.width * 0.35f, size.height * 0.12f), Offset(size.width * 0.72f, size.height * 0.5f), line, StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.72f, size.height * 0.5f), Offset(size.width * 0.35f, size.height * 0.88f), line, StrokeCap.Round)
    }
}

// A small card with a state at a glance (or, with a tap, the page about it)
@Composable
fun SettingsTile(title: String, about: String, modifier: Modifier = Modifier, alert: Boolean = false, onClick: () -> Unit) {
    val edge = if (alert) Warn else Accent
    Column(
        modifier
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(edge.copy(alpha = 0.08f))
            .border(1.dp, edge.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp)
    ) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(about, fontSize = 14.sp, color = if (alert) Warn else Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// Plain words on a page (explanations, live status)
@Composable
fun SettingsNote(text: String, color: Color = Muted) {
    if (text.isNotEmpty()) Text(text, fontSize = 15.sp, lineHeight = 21.sp, color = color, modifier = Modifier.padding(horizontal = 4.dp))
}

// Back from an inner page to the one it was opened from
@Composable
fun BackArrow(onClick: () -> Unit) {
    Box(
        Modifier.width(48.dp).height(44.dp).clip(RoundedCornerShape(22.dp))
            .border(1.dp, Color(0xFF39404D), RoundedCornerShape(22.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = tr("Indietro") },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(18.dp)) {
            val line = 2.dp.toPx()
            drawLine(Ink, Offset(size.width * 0.62f, size.height * 0.15f), Offset(size.width * 0.28f, size.height * 0.5f), line, StrokeCap.Round)
            drawLine(Ink, Offset(size.width * 0.28f, size.height * 0.5f), Offset(size.width * 0.62f, size.height * 0.85f), line, StrokeCap.Round)
        }
    }
}
