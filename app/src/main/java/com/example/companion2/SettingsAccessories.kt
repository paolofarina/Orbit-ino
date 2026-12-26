package com.example.companion2

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

// ---------------- Settings → Avanzate → Accessori: the neck, the computer, other Orbits ----------------
//
// Long pages on purpose: they're for setting a thing up once, step by step.

@Composable
fun NeckSettings(settings: Settings, neck: Neck, gemini: GeminiLive, onFindScreen: () -> Unit) {
    // Live view of what the neck is doing, refreshed 10 times a second
    var status by remember { mutableStateOf(neck.link.status) }
    var pan by remember { mutableFloatStateOf(neck.pan) }
    var tilt by remember { mutableFloatStateOf(neck.tilt) }
    LaunchedEffect(Unit) {
        while (true) {
            status = neck.link.status
            pan = neck.pan
            tilt = neck.tilt
            delay(100)
        }
    }
    // Leaving this page always lets go of "hold straight ahead"
    DisposableEffect(Unit) {
        onDispose {
            neck.holdStill = false
        }
    }
    var holding by remember { mutableStateOf(false) }

    val askBluetooth = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            neck.link.start()
        } else {
            settings.neckOn = false
            status = "Il permesso Bluetooth non è stato concesso, quindi il collo non può collegarsi"
        }
    }

    SwitchSetting(
        "Collo motorizzato",
        "Orbit-ino può stare su un collo con due servomotori e una scheda ESP32, che lo gira verso " +
            "di te. Accendilo quando il collo è alimentato: il telefono lo trova da solo via Bluetooth.",
        settings.neckOn
    ) { on ->
        settings.neckOn = on
        if (!on) {
            neck.link.stop()
        } else if (neck.link.hasPermission()) {
            neck.link.start()
        } else {
            askBluetooth.launch(NeckLink.permissions().toTypedArray())
        }
    }
    Text(status, color = Accent, fontSize = 16.sp)
    if (settings.neckOn) {
        OutlinedButton(onClick = { neck.link.forget() }) { Text("Cerca di nuovo") }
        NeckUpdate(neck.link)
    }

    SettingTitle(
        "Cosa fa la testa",
        "Il punto è dove guarda, la croce è dritto davanti. Prova i movimenti qui sotto."
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width(240.dp).height(120.dp).background(Color.Black)) {
            // The box is the whole allowed range; the cross is straight ahead
            val range = settings.panRange
            val middleY = size.height * settings.tiltUp / (settings.tiltUp + settings.tiltDown)
            drawLine(Color.DarkGray, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height))
            drawLine(Color.DarkGray, Offset(0f, middleY), Offset(size.width, middleY))
            drawRect(Color.Gray, style = Stroke(2f))
            val x = size.width / 2f + pan / range * size.width / 2f
            val y = middleY + if (tilt >= 0f) {
                tilt / settings.tiltDown * (size.height - middleY)
            } else {
                tilt / settings.tiltUp * middleY
            }
            drawCircle(Accent, radius = 10f, center = Offset(x, y))
        }
        Spacer(Modifier.width(24.dp))
        Column {
            Text("Rotazione: ${pan.roundToInt()}°", color = Color.White, fontSize = 18.sp)
            Text(
                "Inclinazione: ${(-tilt).roundToInt()}° ${if (tilt > 0.5f) "(giù)" else if (tilt < -0.5f) "(su)" else ""}",
                color = Color.White,
                fontSize = 18.sp
            )
        }
    }
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for ((label, move) in listOf(
            "Sì" to "nod", "No" to "shake_head", "Felice" to "happy",
            "Triste" to "sad", "Curioso" to "curious", "Guarda altrove" to "look_away"
        )) {
            OutlinedButton(onClick = { gemini.showExpression(move) }) { Text(label) }
        }
    }
    SettingTitle(
        "Quanto ti segue da vicino",
        "Da vicino tiene il tuo viso al centro con piccoli movimenti; da lontano ti segue in modo più libero."
    )
    ChoiceRow {
        Choice("Molto", settings.watchZone < 0.08f) { settings.watchZone = 0.06f }
        Choice("Normale", settings.watchZone in 0.08f..0.14f) { settings.watchZone = 0.10f }
        Choice("Poco", settings.watchZone > 0.14f) { settings.watchZone = 0.18f }
    }
    SettingTitle(
        "Velocità: ${"%.1f".format(settings.neckFollow)}",
        "Quanto in fretta gira la testa."
    )
    Slider(value = settings.neckFollow, onValueChange = { settings.neckFollow = it }, valueRange = 0.3f..2f)

    SettingTitle("Rotazione massima: ±${settings.panRange.roundToInt()}°", "Quanto può girarsi da ogni lato.")
    Slider(value = settings.panRange, onValueChange = { settings.panRange = it }, valueRange = 15f..90f)
    SettingTitle("Verso l'alto: ${settings.tiltUp.roundToInt()}°", "Quanto può alzare la testa.")
    Slider(value = settings.tiltUp, onValueChange = { settings.tiltUp = it }, valueRange = 5f..40f)
    SettingTitle("Verso il basso: ${settings.tiltDown.roundToInt()}°", "Quanto può abbassare la testa.")
    Slider(value = settings.tiltDown, onValueChange = { settings.tiltDown = it }, valueRange = 5f..45f)

    SettingTitle(
        "Come si imposta",
        "1) Tocca Tieni dritto. 2) Muovi i due cursori finché il telefono guarda dritto e in piano. " +
            "3) Tocca di nuovo per lasciarlo. Se la testa si gira dalla parte opposta a te, accendi " +
            "Inverti rotazione (o Inverti inclinazione)."
    )
    Choice(if (holding) "Lo tengo dritto · tocca per lasciarlo" else "Tieni dritto", holding) {
        holding = !holding
        neck.holdStill = holding
    }
    SettingTitle("Centro, servo di rotazione: ${settings.panCenter.roundToInt()}°", "")
    Slider(value = settings.panCenter, onValueChange = { settings.panCenter = it }, valueRange = 90f..180f)
    SettingTitle("Centro, servo di inclinazione: ${settings.tiltCenter.roundToInt()}°", "")
    Slider(value = settings.tiltCenter, onValueChange = { settings.tiltCenter = it }, valueRange = 45f..135f)
    SwitchSetting("Inverti rotazione", "Se la testa si gira dalla parte opposta a te.", settings.flipPan) {
        settings.flipPan = it
    }
    SwitchSetting("Inverti inclinazione", "Se la testa si inclina dalla parte sbagliata.", settings.flipTilt) {
        settings.flipTilt = it
    }

    ScreenSpotSettings(settings, neck, gemini, onFindScreen)
}

// "Lo schermo del computer": show Orbit where your computer screen is, so it can turn and look at it
@Composable
fun ScreenSpotSettings(settings: Settings, neck: Neck, gemini: GeminiLive, onFindScreen: () -> Unit) {
    var aiming by remember { mutableStateOf(false) }
    var aim by remember { mutableStateOf(settings.screenPan to settings.screenTilt) }
    var view by remember { mutableStateOf<ImageBitmap?>(null) }
    DisposableEffect(Unit) { onDispose { neck.manualAim = null } }

    SettingTitle(
        "Lo schermo del computer",
        "Così può girarsi e guardarlo quando chiedi «che ne pensi?». Tocca Trova lo schermo, o dillo " +
            "a voce: si guarda intorno per circa un minuto, poi ti chiede di correggere la mira («un po' " +
            "a sinistra», «su», «perfetto»). Se lo schermo è in alto, aumenta Verso il basso: abbassando " +
            "il viso, la fotocamera posteriore punta più in alto."
    )
    Button(onClick = onFindScreen, enabled = settings.neckOn) { Text("Trova lo schermo") }
    Text(
        if (settings.screenSpotSet) "Salvato: rotazione ${settings.screenPan.toInt()}°, inclinazione ${(-settings.screenTilt).toInt()}°"
        else "Non ancora impostato",
        color = Accent
    )
    if (!aiming) {
        OutlinedButton(onClick = {
            aiming = true
            aim = settings.screenPan to settings.screenTilt
            neck.manualAim = aim
        }) { Text("Oppure mira a mano") }
        return
    }
    fun nudge(dPan: Float, dTilt: Float) {
        aim = (aim.first + dPan).coerceIn(-settings.panRange, settings.panRange) to
            (aim.second + dTilt).coerceIn(-settings.tiltUp, settings.tiltDown)
        neck.manualAim = aim
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { nudge(-5f, 0f) }) { Text("◀") }
        OutlinedButton(onClick = { nudge(0f, -4f) }) { Text("▲") }
        OutlinedButton(onClick = { nudge(0f, 4f) }) { Text("▼") }
        OutlinedButton(onClick = { nudge(5f, 0f) }) { Text("▶") }
        Text("rotazione ${aim.first.toInt()}°, inclinazione ${(-aim.second).toInt()}°", color = Color.White)
    }
    Text(
        "Le frecce non bastano? Aumenta Rotazione massima. Se ◀ gira dall'altra parte non è un " +
            "problema: guarda cosa fa la testa.",
        color = Muted, fontSize = 14.sp
    )
    ChoiceRow {
        OutlinedButton(onClick = {
            gemini.onLook?.invoke(true) { photo ->
                view = photo?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap()
            }
        }) { Text("Controlla l'inquadratura") }
        Button(onClick = {
            settings.screenPan = aim.first
            settings.screenTilt = aim.second
            settings.screenSpotSet = true
            neck.manualAim = null
            aiming = false
        }) { Text("Salva") }
        TextButton(onClick = {
            neck.manualAim = null
            aiming = false
        }) { Text("Annulla") }
    }
    view?.let {
        Image(
            it, contentDescription = "Cosa vede la fotocamera",
            modifier = Modifier.width(320.dp).height(180.dp)
        )
    }
}

@Composable
fun ComputerSettings(settings: Settings, desk: DeskLink) {
    val name = settings.companionName.ifBlank { "Orbit-ino" }
    var searching by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var testResult by remember { mutableStateOf("") }
    // The code is only needed while pairing, so it isn't saved. (Versions before pairing saved
    // it: it's filled in here, so after updating, tapping Pair is enough.)
    var code by remember { mutableStateOf(settings.deskCode) }
    // How the agent-news connection is doing (checked once a second while this page is open)
    var agentState by remember { mutableStateOf(desk.agentState) }
    LaunchedEffect(Unit) {
        while (true) {
            agentState = desk.agentState
            delay(1000)
        }
    }

    SwitchSetting(
        "Guarda lo schermo quando glielo chiedo",
        "Chiedi «che ne pensi?» o «mi aiuti con questo errore?»: $name si gira, scatta una foto e ne " +
            "parla. Serve il collo; non guarda mai da solo.",
        settings.screenLookOn
    ) { settings.screenLookOn = it }
    if (settings.screenLookOn) {
        SwitchSetting(
            "Usa la fotocamera posteriore",
            "Lo schermo di solito è dietro o accanto a $name. Spegni se è davanti. Se cambi, bisogna " +
                "trovare di nuovo lo schermo.",
            settings.screenBackCamera
        ) {
            settings.screenBackCamera = it
            settings.screenSpotSet = false
        }
        Text(
            when {
                !settings.neckOn -> "In attesa del collo (Accessori → Collo motorizzato)."
                !settings.screenSpotSet -> "Ora di' «Orby, trova il mio schermo»."
                else -> "✓ Pronto: sa dov'è lo schermo."
            },
            color = Accent
        )
    }

    SwitchSetting(
        "Orbit Desk sul computer",
        "Un piccolo programma gratuito (cartella desk su GitHub): dà a $name una vera immagine dello " +
            "schermo e lascia che gli agenti sul computer ti avvisino. Serve la stessa rete di casa.",
        settings.deskOn
    ) { settings.deskOn = it }

    if (settings.deskOn) {
        SettingTitle(
            "Come si imposta",
            "1) Apri Orbit Desk sul computer. 2) Tocca Trova il computer. 3) Scrivi il codice che mostra " +
                "e tocca Abbina (una volta sola: poi il collegamento è cifrato). 4) Verifica."
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {
                searching = true
                found = null
                desk.find {
                    found = it
                    searching = false
                }
            }, enabled = !searching) { Text(if (searching) "Cerco…" else "Trova il computer") }
            if (settings.deskSecret.isNotBlank() && settings.deskName.isNotBlank()) {
                Text("Abbinato: ${settings.deskName}", color = Color.White)
            }
        }
        found?.let { list ->
            if (list.isEmpty()) {
                Text(
                    "Nessun computer trovato. Orbit Desk è aperto, e il telefono è sulla stessa rete Wi-Fi? Puoi " +
                        "anche scrivere l'indirizzo che mostra.",
                    color = Muted
                )
            }
            list.forEach { (computer, address) ->
                OutlinedButton(onClick = {
                    settings.deskAddress = address
                    settings.deskName = computer
                    found = null
                }) { Text("$computer  ($address)") }
            }
        }
        OutlinedTextField(
            value = settings.deskAddress,
            onValueChange = { settings.deskAddress = it.trim() },
            singleLine = true,
            label = { Text("Indirizzo del computer") },
            placeholder = { Text("per esempio 192.168.1.23:$DESK_PORT") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.filter { c -> c.isDigit() }.take(6) },
                singleLine = true,
                label = { Text("Codice di abbinamento") },
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                testResult = "Abbinamento in corso…"
                desk.pair(code) {
                    testResult = it
                    if (it.startsWith("✓")) code = ""
                }
            }, enabled = settings.deskAddress.isNotBlank() && code.length == 6) { Text("Abbina") }
            if (settings.deskSecret.isNotBlank()) {
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = {
                    testResult = "Verifica in corso…"
                    desk.test { testResult = it }
                }, enabled = settings.deskAddress.isNotBlank()) { Text("Verifica") }
            }
        }
        if (testResult.isNotEmpty()) Text(testResult, color = Accent)

        if (settings.screenLookOn) {
            SwitchSetting(
                "Usalo per le immagini dello schermo",
                "Testo nitido da qualsiasi angolo. Spento: $name usa la fotocamera.",
                settings.deskScreen
            ) { settings.deskScreen = it }
        }

        SwitchSetting(
            "Avvisi dagli agenti sul computer",
            "Quando un agente o uno script finisce, si blocca o aspetta una tua decisione, $name te lo " +
                "dice. Un bagliore blu significa che un agente ti aspetta.",
            settings.agentsOn
        ) { settings.agentsOn = it }
        if (settings.agentsOn) {
            SwitchSetting(
                "Leggi gli avvisi ad alta voce",
                "Le poche parole dell'avviso vanno a Gemini per essere lette. Spento: solo uno sguardo e un suono.",
                settings.agentSpeak
            ) { settings.agentSpeak = it }
            Text(agentState, color = Accent)
            Text(
                "Prova dal computer:  python orbit_desk.py notify done \"Ciao dal computer\"",
                color = Muted
            )
        }

        SettingTitle("Dov'è il computer?", "$name guarda da quella parte.")
        ChoiceRow {
            Choice("Alla sua sinistra", settings.deskOnLeft) { settings.deskOnLeft = true }
            Choice("Alla sua destra", !settings.deskOnLeft) { settings.deskOnLeft = false }
        }
        SettingTitle(
            "Privacy",
            "L'immagine passa dal computer al telefono sulla rete di casa e poi a Gemini, solo quando lo " +
                "chiedi. Il computer elenca ogni sguardo e puoi metterlo in pausa. Su un computer di lavoro " +
                "valgono le regole dell'azienda."
        )
    }
}

// The neck's firmware: which version it runs, and a one-tap update when the app has a newer one
@Composable
private fun NeckUpdate(link: NeckLink) {
    var firmware by remember { mutableIntStateOf(link.firmware) }
    var progress by remember { mutableFloatStateOf(0f) }
    var updating by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var available by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            firmware = link.firmware
            progress = link.updateProgress
            updating = link.updating
            message = link.updateStatus
            available = link.updateAvailable()
            delay(200)
        }
    }
    if (!link.connected && message.isEmpty()) return
    val bundled = link.bundledVersion()
    Text(
        "Firmware del collo: " + (if (firmware > 0) "versione $firmware" else "controllo…") +
            when {
                bundled == 0 -> ""
                bundled > firmware -> "  ·  versione $bundled pronta da installare"
                else -> "  ·  aggiornato"
            },
        color = Muted, fontSize = 14.sp
    )
    if (link.bundledNote.isNotEmpty()) Text(link.bundledNote, color = Muted, fontSize = 13.sp)
    if (firmware == 1 && bundled > 1) {
        Text(
            "Questa prima versione non si aggiorna via Bluetooth: installa la $bundled una volta con il " +
                "cavo USB (neck/NECK_SETUP.md), poi basterà questo pulsante.",
            color = Muted, fontSize = 14.sp
        )
    }
    if (available) {
        Button(onClick = { link.update() }) { Text("Aggiorna il collo (circa un minuto)") }
    }
    if (updating) {
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    }
    if (message.isNotEmpty()) Text(message, color = Accent, fontSize = 14.sp)
}

// Other Orbits on the same Wi-Fi: short, turn-taking banter
@Composable
fun PeersPage(settings: Settings, peers: OrbitPeers) {
    var nearby by remember { mutableStateOf(peers.nearby()) }
    var status by remember { mutableStateOf(peers.status) }
    LaunchedEffect(Unit) {
        while (true) {
            nearby = peers.nearby()
            status = peers.status
            delay(2000)
        }
    }
    val labels = OrbitPeers.displayNames(nearby, settings.companionName.trim().ifBlank { "Orbit-ino" })
    SettingsGroup {
        switch(
            "Parla con gli altri Orbit", settings.peersOn, "Quelli sulla stessa rete Wi-Fi si trovano e scambiano due parole"
        ) { settings.peersOn = it }
        if (settings.peersOn) {
            if (nearby.isEmpty()) info("Nessun altro Orbit trovato", "")
            nearby.forEach { peer ->
                button(labels[peer.id] ?: peer.name, "Salutalo", if (peer.seesPerson) "Vede qualcuno" else "In ascolto") {
                    peers.chatWith(peer.id)
                    status = peers.status
                }
            }
        }
    }
    SettingsNote(status)
}
