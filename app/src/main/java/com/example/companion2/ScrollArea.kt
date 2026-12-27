package com.example.companion2

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

// A column that scrolls when it has to, and says so: while there is more below, the bottom edge
// fades into `behind` (the colour it sits on) under a small round arrow. Without it, a list cut off
// between two rows looks finished. A tap on the arrow goes down a few rows.
@Composable
fun ScrollArea(
    modifier: Modifier, behind: Color, padding: PaddingValues = PaddingValues(),
    arrangement: Arrangement.Vertical = Arrangement.Top, content: @Composable ColumnScope.() -> Unit
) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { 220.dp.toPx() }  // about four rows
    Box(modifier) {
        Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(padding), verticalArrangement = arrangement, content = content)
        AnimatedVisibility(scroll.canScrollForward, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                // Only drawn: touches go through to the rows underneath
                Canvas(Modifier.fillMaxWidth().height(56.dp)) {
                    drawRect(Brush.verticalGradient(listOf(behind.copy(alpha = 0f), behind.copy(alpha = 0.92f))))
                }
                Box(
                    Modifier.padding(bottom = 4.dp).size(40.dp).clip(CircleShape)
                        .background(Color(0xFF17303A)).border(1.dp, Accent, CircleShape)
                        .clickable(role = Role.Button) { scope.launch { scroll.animateScrollBy(step) } }
                        .semantics { contentDescription = tr("Altro più in basso") },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.size(18.dp)) {
                        val line = 2.5.dp.toPx()
                        drawLine(Accent, Offset(size.width * 0.15f, size.height * 0.35f), Offset(size.width * 0.5f, size.height * 0.7f), line, StrokeCap.Round)
                        drawLine(Accent, Offset(size.width * 0.5f, size.height * 0.7f), Offset(size.width * 0.85f, size.height * 0.35f), line, StrokeCap.Round)
                    }
                }
            }
        }
    }
}
