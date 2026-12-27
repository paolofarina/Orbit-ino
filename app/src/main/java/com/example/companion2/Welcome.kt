package com.example.companion2

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------- Welcome: the first-time setup, a step at a time ----------------
//
// Shown once, after Orbit's very first wake-up. Every step can be skipped, and so can the
// whole thing ("Salta configurazione", top right); everything here is also in settings.

private class Step(val title: String, val text: String, val next: String = "Avanti")

@Composable
fun Welcome(settings: Settings, gemini: GeminiLive, onDone: () -> Unit) {
    val name = settings.companionName.ifBlank { "Orbit-ino" }
    val steps = listOf(
        Step("Ciao, sono $name.", "Sono il tuo assistente domestico. Configuriamoci in un minuto.", next = "Iniziamo"),
        Step("La chiave per parlare", "Uso Gemini di Google per conversare. Incolla la tua chiave API. L'audio delle conversazioni viene inviato a Google."),
        Step("Come vuoi che parli?", "Scegli il mio nome e la mia voce. Tocca una voce per ascoltarla."),
        Step("E tu chi sei?", "Come devo chiamarti? Puoi lasciare il campo vuoto."),
        Step("Prepariamo il telefono", "Puoi usare il telefono in orizzontale, anche ruotato di 180 gradi. Le opzioni sono modificabili in Dispositivo."),
        Step("Tutto pronto!", "Tocca gli occhi per parlare. Doppio tap per il riposo, tieni premuto per le impostazioni.", next = "Cominciamo")
    )
    var step by remember { mutableIntStateOf(0) }

    MaterialTheme(colorScheme = SettingsColors, typography = SettingsType) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.radialGradient(listOf(Color(0xFF0E1620), Backdrop), radius = 1400f))
        ) {
            Row(Modifier.fillMaxSize().padding(24.dp)) {
                // Orbit itself, looking about, while it talks you through it
                EyePreview(settings, Modifier.weight(0.4f).fillMaxSize().clip(MaterialTheme.shapes.extraLarge))
                Spacer(Modifier.width(32.dp))
                Column(Modifier.weight(0.6f).fillMaxSize()) {
                    // Progress dots, and the way out
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            steps.indices.forEach { i ->
                                val wide by animateDpAsState(if (i == step) 22.dp else 7.dp, tween(250), label = "dot")
                                Box(
                                    Modifier
                                        .height(7.dp)
                                        .width(wide)
                                        .clip(CircleShape)
                                        .background(if (i <= step) Accent else Hairline)
                                )
                            }
                        }
                        if (step < steps.lastIndex) {
                            TextButton(onClick = onDone) { Text("Salta configurazione", color = Muted, fontSize = 16.sp) }
                        }
                    }

                    AnimatedContent(
                        targetState = step,
                        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                        modifier = Modifier.weight(1f),
                        label = "step"
                    ) { shown ->
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                steps[shown].title, fontSize = 32.sp, fontWeight = FontWeight.SemiBold,
                                color = Ink, letterSpacing = (-0.4).sp
                            )
                            Text(steps[shown].text, fontSize = 17.sp, color = Muted, lineHeight = 24.sp)
                            when (shown) {
                                1 -> KeySetup(settings, gemini)
                                2 -> {
                                    OutlinedTextField(
                                        value = settings.companionName,
                                        onValueChange = { settings.companionName = it },
                                        singleLine = true,
                                        label = { Text("Nome") },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    VoicePicker(settings, gemini)
                                }
                                3 -> OutlinedTextField(
                                    value = settings.userName,
                                    onValueChange = { settings.userName = it },
                                    singleLine = true,
                                    label = { Text("Il tuo nome") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                4 -> {
                                    ApplianceSettings(settings)
                                    Text(
                                        "Suggerimento: attiva il limite di carica della batteria se il telefono resta collegato.",
                                        color = Muted, fontSize = 15.sp
                                    )
                                }
                                5 -> if (!gemini.hasKey()) {
                                    Text(
                                        "Senza chiave non posso parlare. Aggiungila dalle impostazioni in qualsiasi momento.",
                                        color = Accent, fontSize = 16.sp
                                    )
                                }
                            }
                        }
                    }

                    // Back and Next
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (step > 0) {
                            Text(
                                "Indietro", color = Muted, fontSize = 17.sp,
                                modifier = Modifier.clip(CircleShape).clickable { step-- }.padding(horizontal = 16.dp, vertical = 12.dp)
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        val label = when {
                            step == 1 && !gemini.hasKey() -> "Dopo"
                            else -> steps[step].next
                        }
                        Button(
                            onClick = { if (step < steps.lastIndex) step++ else onDone() },
                            modifier = Modifier.height(54.dp).width(200.dp)
                        ) { Text(label, fontSize = 19.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}

