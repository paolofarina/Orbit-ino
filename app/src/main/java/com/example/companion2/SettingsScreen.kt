@file:OptIn(ExperimentalLayoutApi::class)

package com.example.companion2

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay

// ---------------- Settings screen (long-press the eyes to open) ----------------
//
// Layout: seven sections down the left, always in view, and the chosen page on the right. The first
// six hold what people actually change; everything else is under Avanzate, one short page per
// subject. Nothing opens and closes in place: a row either changes something or opens a page.

// Settings colors: deep near-black, soft holographic cyan, quiet gray text
val Accent = Color(0xFF5CE1FF)
val AccentSoft = Color(0xFFB794FF)  // the violet half of the holographic sheen
val Muted = Color(0xFF8A93A3)
val Ink = Color(0xFFF2F4F7)
val Backdrop = Color(0xFF08090C)
val Panel = Color(0xFF111319)
val Hairline = Color(0xFF232731)

// Material's own text (buttons, text boxes), in step with the sizes used on the rows
val SettingsType = Typography().run {
    copy(
        bodyLarge = bodyLarge.copy(fontSize = 17.sp),
        bodySmall = bodySmall.copy(fontSize = 14.sp),
        labelLarge = labelLarge.copy(fontSize = 16.sp)
    )
}

val SettingsColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF00141B),
    primaryContainer = Color(0xFF0E3A47),
    onPrimaryContainer = Ink,
    secondary = Accent,
    onSecondary = Color(0xFF00141B),
    secondaryContainer = Color(0xFF16323B),
    onSecondaryContainer = Ink,
    background = Backdrop,
    onBackground = Ink,
    surface = Panel,
    onSurface = Ink,
    surfaceVariant = Color(0xFF1A1D25),
    onSurfaceVariant = Muted,
    outline = Color(0xFF39404D),
    outlineVariant = Hairline
)

// Every page, with the one its back arrow goes to (null = a section on the left)
enum class Page(private val italianTitle: String, val parent: Page? = null) {
    BRIEF(later("In breve")),
    VOICE(later("Voce e carattere")),
    ALARMS(later("Sveglie e timer")),
    POWER(later("Schermo e batteria")),
    HOME(later("Casa e musica")),
    PRIVACY(later("Privacy e memoria")),
    ADVANCED(later("Avanzate")),

    NAME(later("Nome"), VOICE),
    VOICES(later("Voce"), VOICE),
    CHARACTER(later("Carattere su misura"), VOICE),
    ALARM_LOG(later("Ultimi allarmi"), ALARMS),
    NIGHT_HOURS(later("Orario notturno"), POWER),
    TOWN(later("Città per il meteo"), HOME),
    MUSIC_APPS(later("App per la musica"), HOME),
    CALLS(later("Ultime chiamate"), HOME),
    MEMORY(later("Cosa ricorda di me"), PRIVACY),

    CONVERSATION(later("Conversazione"), ADVANCED),
    WAKE(later("Attivazione vocale"), ADVANCED),
    EYES(later("Occhi"), ADVANCED),
    BEHAVIOR(later("Comportamento"), ADVANCED),
    MORE_PRIVACY(later("Privacy avanzata"), ADVANCED),
    PHONE(later("Avvio e telefono"), ADVANCED),
    ACCESSORIES(later("Accessori"), ADVANCED),
    INFO(later("Aggiornamenti e informazioni"), ADVANCED),

    WAKE_WORDS(later("Parole di attivazione"), WAKE),
    TEACH(later("Insegnagli la tua voce"), WAKE),
    HOBBY(later("Un suo hobby"), BEHAVIOR),
    LOG(later("Conversazioni recenti"), MORE_PRIVACY),
    KEY(later("Chiave Gemini"), PHONE),
    NECK(later("Collo motorizzato"), ACCESSORIES),
    COMPUTER(later("Computer"), ACCESSORIES),
    PEERS(later("Altri Orbit in casa"), ACCESSORIES),
    GUIDE(later("Guida ai gesti e ai comandi"), INFO);

    val title get() = tr(italianTitle)

    // The section it belongs to, lit up on the left
    val section: Page get() = parent?.section ?: this
}

private val SECTIONS = Page.entries.filter { it.parent == null }

// Everything the pages work with, so each page only takes this
class SettingsParts(
    val settings: Settings,
    val mic: Microphone,
    val gemini: GeminiLive,
    val wake: WakeWord,
    val life: InnerLife,
    val neck: Neck,
    val heat: HeatWatch,
    val weather: Weather,
    val desk: DeskLink,
    val peers: OrbitPeers,
    val gestures: Gestures,
    val people: People,
    val calendar: DayCalendar,
    val player: MusicControl,
    val onHatch: () -> Unit,
    val onFindScreen: () -> Unit
)

@Composable
fun SettingsScreen(parts: SettingsParts, start: Page? = null, onClose: () -> Unit) {
    // Opens where it was asked to, else on the summary, or straight on the key if there isn't one yet
    var page by remember { mutableStateOf(start ?: if (parts.gemini.hasKey()) Page.BRIEF else Page.KEY) }
    val back = { page = page.parent ?: page }
    // The phone's Back gesture goes up one page before it leaves settings
    BackHandler(enabled = page.parent != null) { back() }

    MaterialTheme(colorScheme = SettingsColors, typography = SettingsType) {
        Row(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF0D0F14), Backdrop)))
                .padding(12.dp)
        ) {
            SectionList(page.section, onSelect = { page = it }, onClose = onClose)
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                // The main sections are already named on the left: leaving the title out there gives a
                // short, wide screen one more row
                if (page.parent != null) Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    BackArrow(back)
                    Spacer(Modifier.width(14.dp))
                    Text(
                        page.title, fontSize = 25.sp, fontWeight = FontWeight.SemiBold, color = Ink,
                        letterSpacing = (-0.3).sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                Crossfade(targetState = page, animationSpec = tween(150), label = "page") { shown ->
                    ScrollArea(
                        Modifier.fillMaxSize(), Backdrop,
                        PaddingValues(top = if (shown.parent != null) 8.dp else 0.dp, bottom = 6.dp),
                        Arrangement.spacedBy(12.dp)
                    ) { PageContent(shown, parts) { page = it } }
                }
            }
        }
    }
}

// The sections down the left side, and the way back to the eyes under them. All seven must be in
// sight without scrolling, so they share the height there is: phones differ, and so does Android's
// "display size". Larger Android text makes the names (and the list) grow, up to where they still
// fit. Only on an extremely short screen does the list scroll, with an arrow that says so.
@Composable
private fun SectionList(selected: Page, onSelect: (Page) -> Unit, onClose: () -> Unit) {
    val textSize = with(LocalDensity.current) { minOf(17.sp.toDp(), 20.dp) }
    val textSp = with(LocalDensity.current) { textSize.toSp() }
    Column(
        Modifier
            .width(212.dp * (textSize / 17.dp).coerceAtLeast(1f))
            .fillMaxHeight()
            .clip(RoundedCornerShape(22.dp))
            .background(Panel)
            .border(1.dp, Hairline, RoundedCornerShape(22.dp))
            .padding(8.dp)
    ) {
        BoxWithConstraints(Modifier.weight(1f)) {
            // Whole pixels, rounded down: seven rows rounded up would be a hair too tall, and scroll
            val share = with(LocalDensity.current) { (constraints.maxHeight / SECTIONS.size).toDp() }
            val rowHeight = share.coerceIn(SHORTEST_SECTION, 44.dp)
            ScrollArea(Modifier.fillMaxSize(), Panel) {
                SECTIONS.forEach { section ->
                    val on = section == selected
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(rowHeight)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (on) Accent.copy(alpha = 0.16f) else Color.Transparent)
                            .selectable(selected = on, role = Role.Tab, onClick = { onSelect(section) })
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            section.title, fontSize = textSp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                            color = if (on) Ink else Muted,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(Accent.copy(alpha = 0.22f), AccentSoft.copy(alpha = 0.22f))))
                .border(1.dp, Brush.horizontalGradient(listOf(Accent, AccentSoft)), CircleShape)
                .clickable(role = Role.Button, onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            Text(tr("Torna agli occhi"), fontSize = textSp, maxLines = 1, fontWeight = FontWeight.SemiBold, color = Ink)
        }
    }
}

// Any lower and the sections would be hard to hit with a finger
private val SHORTEST_SECTION = 34.dp

// The start of a setting: its name, and a short explanation in plain words
@Composable
fun SettingTitle(title: String, help: String) {
    Column(Modifier.padding(top = 18.dp)) {
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(2.dp))
        Text(help, fontSize = 15.sp, color = Muted, lineHeight = 21.sp)
    }
}

// A row of choices that wraps onto the next line instead of running off the screen
@Composable
fun ChoiceRow(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) { content() }
}

// A pill you pick: glowing outline and tint when chosen, a quiet outline when not
@Composable
fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(46.dp)
            .clip(CircleShape)
            .background(if (selected) Accent.copy(alpha = 0.16f) else Color.Transparent)
            .border(1.dp, if (selected) Accent else Color(0xFF39404D), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, fontSize = 16.sp, color = if (selected) Accent else Ink,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

// The voices as a grid of cards: tap one to choose it and hear it say hello
@Composable
fun VoicePicker(settings: Settings, gemini: GeminiLive) {
    val context = LocalContext.current
    val samples = remember { VoiceSamples(context.applicationContext) }
    DisposableEffect(Unit) { onDispose { samples.stop() } }
    // The sample player works in the background; check on it a few times a second
    var loading by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf("") }
    var tick by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            loading = samples.loading
            playing = samples.playing
            problem = samples.problem
            tick = (System.currentTimeMillis() % 100_000L) / 1000f
            delay(60)
        }
    }
    VOICE_KINDS.forEach { kind ->
        // Grouped: female, male, in between
        Text(tr(kind).uppercase(), fontSize = 13.sp, color = Muted, letterSpacing = 1.2.sp, modifier = Modifier.padding(top = 4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VOICES.filter { it.kind == kind }.forEach { voice ->
                val name = voice.name
                val sound = tr(voice.sound)
                val chosen = settings.voice == name
                Row(
                    Modifier
                        .width(158.dp)
                        .height(66.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (chosen) Accent.copy(alpha = 0.14f) else Color(0xFF15181F))
                        .border(1.dp, if (chosen) Accent else Hairline, RoundedCornerShape(16.dp))
                        .clickable {
                            settings.voice = name
                            samples.play(gemini.key(), name, settings.companionName)
                        }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            name, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.SemiBold, color = if (chosen) Accent else Ink
                        )
                        Text(sound, fontSize = 13.sp, color = Muted, maxLines = 1)
                    }
                    // Little bars dance while it plays; a pulsing dot while the sample is fetched
                    when (name) {
                        playing -> Canvas(Modifier.size(18.dp)) {
                            for (i in 0..2) {
                                val tall = 0.35f + 0.65f * abs(sin(tick * 9f + i * 1.3f))
                                val x = size.width * (0.2f + 0.3f * i)
                                drawLine(
                                    Accent, Offset(x, size.height * (1f - tall)), Offset(x, size.height),
                                    2.5.dp.toPx(), StrokeCap.Round
                                )
                            }
                        }
                        loading -> Canvas(Modifier.size(18.dp)) {
                            drawCircle(Accent, size.width * 0.18f, alpha = 0.4f + 0.6f * abs(sin(tick * 5f)))
                        }
                        else -> Canvas(Modifier.size(18.dp)) {  // a small "play" triangle
                            drawPath(Path().apply {
                                moveTo(size.width * 0.3f, size.height * 0.2f)
                                lineTo(size.width * 0.82f, size.height * 0.5f)
                                lineTo(size.width * 0.3f, size.height * 0.8f)
                                close()
                            }, Muted)
                        }
                    }
                }
            }
        }
    }
    when {
        problem.isNotEmpty() -> Text(problem, color = Accent, fontSize = 15.sp)
        loading != null -> Text(tr("Preparo la voce {1} (la prima volta ci vuole qualche secondo)…", loading), color = Muted, fontSize = 15.sp)
    }
}

// Entering and testing the Gemini key (settings, and the welcome setup)
@Composable
fun KeySetup(settings: Settings, gemini: GeminiLive) {
    val links = LocalUriHandler.current
    val context = LocalContext.current
    var showKey by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf("") }
    if (!gemini.hasKey()) {
        Text(tr("Aggiungi una chiave per iniziare a parlare."), color = Accent, fontSize = 17.sp)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = settings.apiKey,
            onValueChange = { settings.apiKey = it.trim() },
            singleLine = true,
            placeholder = { Text(tr("Incolla la chiave API qui (inizia con AIza)")) },
            visualTransformation =
                if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) tr("Nascondi") else tr("Mostra")) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { links.openUri("https://aistudio.google.com/apikey") }) {
            Text(tr("Ottieni una chiave"))
        }
        OutlinedButton(onClick = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val pasted = clipboard.primaryClip?.getItemAt(0)?.text?.toString()?.trim()
            if (!pasted.isNullOrBlank()) {
                settings.apiKey = pasted
                testResult = ""
            }
        }) { Text(tr("Incolla")) }
        Button(
            onClick = {
                testResult = tr("Verifica in corso…")
                testKey(settings.apiKey.ifBlank { BuildConfig.GEMINI_API_KEY }) { testResult = it }
            },
            enabled = gemini.hasKey()
        ) { Text(tr("Verifica")) }
        Text(testResult, color = if (testResult.startsWith("✓")) Accent else Color.Gray)
    }
    if (settings.apiKey.isBlank() && gemini.hasKey()) {
        Text(
            tr("Nessuna chiave inserita: questa versione di prova usa quella di local.properties. " +
                "Le versioni pubblicate non ce l'hanno."),
            color = Muted
        )
    }
}

// Live microphone loudness bar, with a white line at the "counts as talking" level
@Composable
fun LevelMeter(mic: Microphone, threshold: Float) {
    var level by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            level = mic.level
            delay(50)
        }
    }
    Canvas(Modifier.fillMaxWidth().height(20.dp)) {
        val scale = 0.5f  // the bar's full width = loudness 0.5
        drawRect(Color(0xFF2A2A33))
        drawRect(
            if (level > threshold) Accent else Color.Gray,
            size = Size(size.width * (level / scale).coerceIn(0f, 1f), size.height)
        )
        drawRect(
            Color.White,
            topLeft = Offset(size.width * (threshold / scale) - 2f, 0f),
            size = Size(4f, size.height)
        )
    }
}

// A setting with a title, a short explanation, and an on/off switch on the right
@Composable
fun SwitchSetting(title: String, help: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).padding(end = 16.dp)) { SettingTitle(title, help) }
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.padding(top = 18.dp))
    }
}

// The eyes on their own (settings preview, welcome setup): they look about like real eyes:
// short glances, now and then a bigger look around or straight at you, landing with a tiny
// overshoot, and blinking every few seconds
@Composable
fun EyePreview(settings: Settings, modifier: Modifier) {
    val screenHeight = with(LocalDensity.current) {
        LocalConfiguration.current.screenHeightDp.dp.toPx()
    }
    var time by remember { mutableFloatStateOf(0f) }
    var lookX by remember { mutableFloatStateOf(0f) }
    var lookY by remember { mutableFloatStateOf(0f) }
    var open by remember { mutableFloatStateOf(1f) }
    val trails = remember { mapOf(-1 to ArrayDeque<EyeShape>(), 1 to ArrayDeque<EyeShape>()) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        var last = start
        var targetX = 0f
        var targetY = 0f
        var speedX = 0f
        var speedY = 0f
        var nextLook = 600L
        var nextBlink = 1500L
        var blinkAt = -1000L
        while (true) {
            val now = withFrameNanos { it }
            val ms = (now - start) / 1_000_000L
            val dt = ((now - last) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            last = now
            time = ms / 1000f
            if (ms >= nextLook) {
                val pick = Random.nextFloat()
                when {
                    pick < 0.3f -> { targetX = 0f; targetY = 0f }  // back to you
                    pick < 0.8f -> {  // a small glance nearby
                        targetX = (targetX + (Random.nextFloat() - 0.5f) * 0.6f).coerceIn(-0.8f, 0.8f)
                        targetY = (targetY + (Random.nextFloat() - 0.5f) * 0.4f).coerceIn(-0.5f, 0.5f)
                    }
                    else -> {  // a bigger look around, often with a blink, like real eyes
                        targetX = (Random.nextFloat() - 0.5f) * 1.8f
                        targetY = (Random.nextFloat() - 0.5f) * 1f
                        if (Random.nextBoolean()) blinkAt = ms
                    }
                }
                nextLook = ms + Random.nextLong(700, 2800)
            }
            // Springy follow: about 2.6 bounces a second, damped to a small overshoot
            speedX += (267f * (targetX - lookX) - 20f * speedX) * dt
            speedY += (267f * (targetY - lookY) - 20f * speedY) * dt
            lookX += speedX * dt
            lookY += speedY * dt
            if (ms >= nextBlink) {
                blinkAt = ms
                nextBlink = ms + Random.nextLong(2000, 6000)
            }
            val sinceBlink = ms - blinkAt
            open = when {
                sinceBlink < 90 -> 1f - sinceBlink / 90f
                sinceBlink < 230 -> (sinceBlink - 90) / 140f
                else -> 1f
            }.coerceIn(0.05f, 1f)
        }
    }
    Canvas(modifier.background(Color.Black)) {
        val unit = size.minDimension
        val eyeSize = unit * 0.32f * settings.eyeSize
        val ringWidth = unit * 0.32f * 0.15f * settings.ringThickness
        val turn = abs(lookX)
        for (side in listOf(-1, 1)) {
            // The far eye a little smaller; both narrower to the side, shorter up or down
            val sideScale = 1f - 0.12f * lookX * side
            val eye = EyeShape(
                x = size.width / 2f + lookX * size.width * 0.16f + side * eyeSize * (0.85f - 0.2f * turn),
                y = size.height / 2f + lookY * size.height * 0.16f,
                width = eyeSize * sideScale * (1f - 0.25f * turn),
                height = eyeSize * sideScale * (1f - 0.3f * abs(lookY)) * open
            )
            val trail = trails.getValue(side)
            drawEye(eye, trail, ringWidth, 1f, time, side, settings)
            trail.addLast(eye)
            while (trail.size > settings.trailLength.toInt()) trail.removeFirst()
        }
        // Same line spacing as the real eyes, which fill the whole screen height
        if (settings.scanLines) drawScanLines(screenHeight / settings.scanCount, settings.scanThickness)
    }
}

// Appliance mode: start by itself, stay on screen, come back after a problem.
// Also shown in the welcome setup. `more` adds rows below (the settings page has a few extra).
@Composable
fun ApplianceSettings(settings: Settings, more: SettingsRows.() -> Unit = {}) {
    val context = LocalContext.current
    val activity = context as? Activity
    // Android's "Display over other apps" permission, checked again when you come back from
    // Android's settings page
    var canOpenItself by remember { mutableStateOf(android.provider.Settings.canDrawOverlays(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            canOpenItself = android.provider.Settings.canDrawOverlays(context)
            delay(1000)
        }
    }
    fun askToOpenItself() {
        context.startActivity(
            Intent(
                android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                "package:${context.packageName}".toUri()
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    SettingsGroup {
        switch(tr("Si apre all'accensione del telefono"), settings.autoStart) { on ->
            settings.autoStart = on
            if (on && !canOpenItself) askToOpenItself()
        }
        if (settings.autoStart && !canOpenItself) {
            button(tr("Manca un permesso di Android"), tr("Consenti"), tr("Attiva «Mostra sopra altre app», o non può aprirsi da solo")) {
                askToOpenItself()
            }
        }
        switch(
            tr("Blocca lo schermo su Orbit-ino"), settings.pinned,
            tr("Per uscire tieni premuti insieme Indietro e Recenti")
        ) { on ->
            settings.pinned = on
            try {
                if (on) activity?.startLockTask() else activity?.stopLockTask()
            } catch (e: Exception) {
                Log.w("Orbit", "Pinning failed", e)
            }
        }
        switch(tr("Riparte da solo dopo un errore"), settings.comeBack) { settings.comeBack = it }
        more()
    }
}

// For the words Gemini gets about the weather: 0 -> "midnight", 7 -> "7 AM", 12 -> "noon", 22 -> "10 PM"
fun hourLabel(hour: Int) = when {
    hour == 0 -> "midnight"
    hour < 12 -> "$hour AM"
    hour == 12 -> "noon"
    else -> "${hour - 12} PM"
}
