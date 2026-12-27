package com.example.companion2

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

// ---------------- The settings pages ----------------
//
// Page (in SettingsScreen.kt) lists them all. The six main ones are for everyday use; the ones under
// Avanzate are set once or almost never. Talking to Orbit changes many of these too ("parla più
// veloce", "non salutarmi"). The neck, computer and other-Orbit pages are in SettingsAccessories.kt.

@Composable
fun PageContent(page: Page, parts: SettingsParts, open: (Page) -> Unit) {
    val settings = parts.settings
    when (page) {
        Page.BRIEF -> BriefPage(parts, open)
        Page.VOICE -> VoicePage(settings, parts.wake, open)
        Page.ALARMS -> AlarmsPage(settings, open)
        Page.POWER -> PowerPage(settings, open)
        Page.HOME -> HomePage(parts, open)
        Page.PRIVACY -> PrivacyPage(parts, open)
        Page.ADVANCED -> AdvancedPage(open)

        Page.NAME -> NamePage(settings)
        Page.VOICES -> VoicePicker(settings, parts.gemini)
        Page.CHARACTER -> CharacterPage(settings)
        Page.ALARM_LOG -> AlarmLogPage()
        Page.NIGHT_HOURS -> NightHoursPage(settings)
        Page.TOWN -> TownPage(settings, parts.weather)
        Page.MUSIC_APPS -> MusicAppsPage(settings, parts.player)
        Page.CALLS -> CallsPage(settings, parts.wake)
        Page.MEMORY -> MemoryPage(settings)

        Page.CONVERSATION -> ConversationPage(settings, parts.mic)
        Page.WAKE -> WakePage(settings, parts.wake, open)
        Page.EYES -> EyesPage(settings)
        Page.BEHAVIOR -> BehaviorPage(settings, parts.gestures, open)
        Page.MORE_PRIVACY -> MorePrivacyPage(settings, parts.player, open)
        Page.PHONE -> PhonePage(parts, open)
        Page.ACCESSORIES -> AccessoriesPage(parts, open)
        Page.INFO -> InfoPage(parts, open)

        Page.WAKE_WORDS -> WakeWordsPage(settings, parts.wake)
        Page.TEACH -> LearnMyVoice(settings, parts.wake, settings.companionName.ifBlank { "Orbit-ino" })
        Page.HOBBY -> HobbyPage(settings, parts.life)
        Page.LOG -> LogPage(settings)
        Page.KEY -> KeyPage(settings, parts.gemini)
        Page.NECK -> NeckSettings(settings, parts.neck, parts.gemini, parts.onFindScreen)
        Page.COMPUTER -> ComputerSettings(settings, parts.desk)
        Page.PEERS -> PeersPage(settings, parts.peers)
        Page.GUIDE -> GuidePage()
    }
}

private fun onOff(on: Boolean) = if (on) tr("Acceso") else tr("Spento")

// ---- In breve: is everything all right, and the four most used choices ----

@Composable
private fun BriefPage(parts: SettingsParts, open: (Page) -> Unit) {
    val settings = parts.settings
    val context = LocalContext.current
    var now by remember { mutableStateOf(phoneState(context, parts)) }
    LaunchedEffect(Unit) {
        while (true) {
            parts.heat.check()
            now = phoneState(context, parts)
            delay(1000)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val tile = Modifier.weight(1f)
        SettingsTile(now.battery, now.power, tile, alert = now.hot) { open(Page.POWER) }
        SettingsTile(now.alarms, now.nextAlarm, tile, alert = now.alarmProblem) { open(Page.ALARMS) }
        SettingsTile(now.connection, now.connectionAbout, tile, alert = now.connectionProblem) {
            open(if (parts.gemini.hasKey()) Page.INFO else Page.KEY)
        }
    }
    SettingsGroup {
        // Only when something needs doing
        if (now.missing.isNotEmpty()) {
            button(tr("Permessi mancanti: {1}", now.missing), tr("Apri Android"), tr("Autorizzazioni → consenti")) {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
                )
            }
        }
        if (now.news.isNotEmpty()) link(now.news, tr("Vedi")) { open(Page.INFO) }
        switch(tr("Attivazione con «Orby»"), settings.wakeWordOn, tr("Lo chiami per nome e ti ascolta")) {
            settings.wakeWordOn = it
            if (it) parts.wake.prepare()
        }
        switch(tr("Saluta quando arrivo"), settings.greet) { settings.greet = it }
        slider(
            tr("Volume dei suoni"), settings.soundLevel, 0f..1f, percent(settings.soundLevel),
            help = tr("Non cambia la voce né le sveglie")
        ) { settings.soundLevel = it }
        powerChoice(settings, "")
    }
}

private fun percent(value: Float) = "${(value * 100).roundToInt()}%"

private fun SettingsRows.powerChoice(settings: Settings, help: String) =
    choices(tr("Consumo"), PowerMode.entries.map { it to it.label }, settings.powerMode, help, wide = help.isNotEmpty()) {
        settings.powerMode = it
    }

// What the three cards say, read once a second while the page is open
private class PhoneState(
    val battery: String, val power: String, val hot: Boolean,
    val alarms: String, val nextAlarm: String, val alarmProblem: Boolean,
    val connection: String, val connectionAbout: String, val connectionProblem: Boolean,
    val missing: String, val news: String
)

private fun phoneState(context: Context, parts: SettingsParts): PhoneState {
    val settings = parts.settings
    val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val plugged = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val heat = when (parts.heat.level) {
        0 -> ""
        1 -> tr(", caldo")
        else -> tr(", troppo caldo")
    }
    val exact = ReminderAlarms.exactAllowed(context)
    val warning = settings.alarmWarning()
    val next = settings.reminderList().firstOrNull { it.first > System.currentTimeMillis() }
    val net = context.getSystemService(ConnectivityManager::class.java)
    val online = net?.getNetworkCapabilities(net.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    val key = parts.gemini.hasKey()
    val denied = { p: String -> ContextCompat.checkSelfPermission(context, p) != PackageManager.PERMISSION_GRANTED }
    return PhoneState(
        battery = if (level >= 0 && scale > 0) tr("Batteria {1}%", level * 100 / scale) else tr("Batteria"),
        power = (if (plugged) tr("Alimentato") else tr("Scollegato")) + " · ${parts.heat.celsius.roundToInt()} °C$heat",
        hot = parts.heat.level > 0,
        alarms = if (exact && warning == null) tr("Sveglie pronte") else tr("Controlla le sveglie"),
        nextAlarm = if (next == null) tr("Nessuna impostata") else tr("Prossima: {1}", whenText(next.first)),
        alarmProblem = !exact || warning != null,
        connection = if (!online) tr("Senza Internet") else if (key) tr("Connesso") else tr("Chiave mancante"),
        connectionAbout = if (!online) tr("Non può parlare") else if (key) tr("Internet e chiave Gemini") else tr("Tocca per inserirla"),
        connectionProblem = !online || !key,
        missing = listOfNotNull(
            if (denied(Manifest.permission.CAMERA)) tr("fotocamera") else null,
            if (denied(Manifest.permission.RECORD_AUDIO)) tr("microfono") else null
        ).joinToString(tr(" e ")),
        news = when {
            CrashReport.read(context.filesDir) != null -> tr("Orbit-ino si è chiuso per un errore")
            else -> Updates(settings, BuildConfig.VERSION_NAME).available()?.let { tr("È uscita la versione {1}", it) }.orEmpty()
        }
    )
}

// "tra 7 min", "oggi alle 18:30", "lun 4 gen alle 07:30"
internal fun whenText(at: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
    val minutes = (at - now + 59_999) / 60_000
    if (minutes < 60) return tr("tra {1} min", minutes.coerceAtLeast(1))
    val time = Instant.ofEpochMilli(at).atZone(zone)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val day = when (time.toLocalDate()) {
        today -> tr("oggi")
        today.plusDays(1) -> tr("domani")
        else -> DateTimeFormatter.ofPattern("EEE d MMM", Words.language.locale).format(time)
    }
    return tr("{1} alle {2}", day, DateTimeFormatter.ofPattern("HH:mm", Words.language.locale).format(time))
}

// ---- Voce e carattere ----

@Composable
private fun VoicePage(settings: Settings, wake: WakeWord, open: (Page) -> Unit) {
    val custom = settings.personality !in PERSONALITIES.values
    val context = LocalContext.current
    SettingsGroup {
        choices(
            tr("Lingua"), listOf("" to tr("Del telefono")) + Language.entries.map { it.code to it.label },
            settings.language, wide = true
        ) { picked ->
            settings.language = picked
            Words.use(context, Language.of(picked) ?: Language.ofPhone())
            if (settings.wakeWordOn) wake.prepare()  // says it's ready in the new language
        }
        link(tr("Nome"), settings.companionName.ifBlank { "Orbit-ino" }) { open(Page.NAME) }
        link(tr("Voce"), settings.voice) { open(Page.VOICES) }
        choices(
            tr("Carattere"), PERSONALITIES.map { it.value to tr(it.key) } + ("" to tr("Su misura…")),
            if (custom) "" else settings.personality, wide = true
        ) { picked -> if (picked.isEmpty()) open(Page.CHARACTER) else settings.personality = picked }
        choices(
            tr("Intelligenza"), Brain.entries.map { it.key to it.label }, settings.brain,
            tr("Sono due modelli diversi. Veloce: Gemini 3.8 Live, risponde subito. " +
                "Riflessivo: Gemini 3.8 Live Extended Thinking, ragiona di più ma è più lento.")
        ) { settings.brain = it }
        choices(tr("Risposte"), namesOf(VERBOSITY_OPTIONS), settings.verbosity) { settings.verbosity = it }
        choices(tr("Velocità della voce"), namesOf(SPEECH_SPEED_OPTIONS), settings.speechSpeed) { settings.speechSpeed = it }
    }
    if (settings.brain == Brain.DEEP.key) {
        SettingsNote(tr("Riflessivo è in prova: alcuni comandi a voce, come i timer, potrebbero non partire. Se succede, torna a Veloce."), Warn)
    }
}

@Composable
private fun NamePage(settings: Settings) {
    SettingsNote(tr("Il nome con cui si presenta. Per svegliarlo a voce restano le parole in Avanzate → Attivazione vocale."))
    OutlinedTextField(
        value = settings.companionName, onValueChange = { settings.companionName = it },
        singleLine = true, modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun CharacterPage(settings: Settings) {
    SettingsNote(tr("Descrivi come deve essere. Parti dal profilo attuale e cambialo come vuoi; puoi farlo anche a voce."))
    OutlinedTextField(
        value = tr(settings.personality), onValueChange = { settings.personality = it.take(600) },
        minLines = 4, modifier = Modifier.fillMaxWidth()
    )
}

// ---- Sveglie e timer ----

@Composable
private fun AlarmsPage(settings: Settings, open: (Page) -> Unit) {
    val context = LocalContext.current
    var exact by remember { mutableStateOf(ReminderAlarms.exactAllowed(context)) }
    var audible by remember { mutableStateOf(ReminderAlarms.notificationsAllowed(context)) }
    var warning by remember { mutableStateOf(settings.alarmWarning()) }
    var pending by remember { mutableStateOf(settings.reminderList()) }
    var tested by remember { mutableStateOf("") }
    val requestNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        audible = ReminderAlarms.notificationsAllowed(context)
        ReminderAlarms.reschedule(context)
    }
    LaunchedEffect(context) {
        while (true) {
            exact = ReminderAlarms.exactAllowed(context)
            audible = ReminderAlarms.notificationsAllowed(context)
            warning = settings.alarmWarning()
            pending = settings.reminderList()
            delay(1000)
        }
    }
    fun androidSounds() = context.startActivity(
        Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
    )
    SettingsGroup {
        pending.forEach { reminder ->
            button(reminder.second, tr("Annulla"), whenText(reminder.first)) {
                settings.removeReminder(reminder)
                pending = settings.reminderList()
            }
        }
        if (pending.isEmpty()) info(tr("Nessuna sveglia impostata"), "", tr("Chiedile a voce: «svegliami alle 7», «timer di 10 minuti»"))
        if (!exact && Build.VERSION.SDK_INT >= 31) {
            button(tr("Sveglie non autorizzate"), tr("Autorizza"), tr("Senza questo permesso non possono suonare a schermo spento")) {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri())
                )
            }
        }
        if (!audible) {
            button(tr("Notifiche disattivate"), tr("Consenti"), tr("La sveglia suona, ma STOP si trova solo dentro l'app")) {
                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                        context, Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else androidSounds()
            }
        }
        if (exact && audible) {
            info(
                tr("Autorizzazioni Android"), if (warning == null) tr("Tutto a posto") else tr("Attenzione"),
                warning ?: tr("Sveglie precise e notifiche"), if (warning == null) Good else Warn
            )
        }
        button(tr("Prova la sveglia"), tr("Suona tra 5 secondi"), tested.ifEmpty { tr("Per controllare che si senta davvero") }, enabled = exact) {
            tested = ReminderAlarms.add(context, System.currentTimeMillis() + 5_000L, tr("Prova allarme"), true)
                ?: tr("Prova impostata: attendi 5 secondi")
        }
        link(tr("Suono e notifiche"), tr("Apri Android")) { androidSounds() }
        link(tr("Ultimi allarmi"), tr("Passo per passo")) { open(Page.ALARM_LOG) }
        switch(
            tr("Schermo acceso durante i timer brevi"), settings.timerKeepsScreen,
            tr("Fino a {1} minuti, con luminosità ridotta", (if (settings.timerKeepsScreen) settings.timerDisplayMinutes else TIMER_SCREEN_MINUTES).toInt())
        ) { settings.timerKeepsScreen = it }
    }
    SettingsNote(
        tr("La sveglia suona fino a STOP, al massimo 2 minuti, anche senza Internet. " +
            "Se il volume delle sveglie è molto basso viene alzato mentre suona.")
    )
}

// What happened to the latest alarms, step by step: the first thing to look at when one didn't ring
@Composable
private fun AlarmLogPage() {
    val context = LocalContext.current
    var steps by remember { mutableStateOf(ReminderAlarms.traceLines(context)) }
    LaunchedEffect(context) {
        while (true) {
            steps = ReminderAlarms.traceLines(context)
            delay(1000)
        }
    }
    SettingsNote(steps.joinToString("\n").ifEmpty { tr("Ancora nessun allarme registrato.") })
}

// ---- Schermo e batteria ----

@Composable
private fun PowerPage(settings: Settings, open: (Page) -> Unit) {
    SettingsGroup {
        powerChoice(settings, settings.powerMode.help)
        switch(tr("Orario notturno"), settings.nightOn) { settings.nightOn = it }
        if (settings.nightOn) {
            link(tr("Dalle {1} alle {2}", clockHour(settings.nightStart), clockHour(settings.nightEnd)), tr("Cambia")) { open(Page.NIGHT_HOURS) }
            choices(
                tr("Di notte"), listOf(false to tr("Attenua"), true to tr("Dorme")), settings.nightSleep,
                if (settings.nightSleep) tr("Microfono spento; si sveglia se ti vede") else tr("Occhi più scuri, il resto come di giorno")
            ) { settings.nightSleep = it }
        }
        switch(
            tr("Ascolta quando riaccendo lo schermo"), settings.wakeOnDisplay,
            tr("Avvia subito una conversazione con Gemini")
        ) { settings.wakeOnDisplay = it }
    }
}

internal fun clockHour(hour: Float) = String.format(Words.language.locale, "%02d:00", hour.toInt())

@Composable
private fun NightHoursPage(settings: Settings) {
    SettingsGroup {
        slider(tr("Inizia alle"), settings.nightStart, 0f..23f, clockHour(settings.nightStart), steps = 22) {
            settings.nightStart = it.roundToInt().toFloat()
        }
        slider(tr("Finisce alle"), settings.nightEnd, 0f..23f, clockHour(settings.nightEnd), steps = 22) {
            settings.nightEnd = it.roundToInt().toFloat()
        }
    }
}

// ---- Casa e musica ----

@Composable
private fun HomePage(parts: SettingsParts, open: (Page) -> Unit) {
    val settings = parts.settings
    val askCalendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        settings.calendarOn = ok
    }
    val musicApps = remember { parts.player.installedApps() }  // only one: no need to say "automatic"
    SettingsGroup {
        link(tr("Città per il meteo"), settings.weatherTown.ifBlank { tr("Scegli") }) { open(Page.TOWN) }
        switch(
            tr("Meteo al mattino"), settings.morningWeather,
            if (settings.greet) tr("Negli occhi e nel primo saluto") else tr("Negli occhi; anche a voce se «Saluta quando arrivo» è acceso")
        ) { settings.morningWeather = it }
        switch(
            tr("Calendario del telefono"), settings.calendarOn,
            tr("Conosce la tua giornata e ti avvisa 10 minuti prima")
        ) { on ->
            if (!on) settings.calendarOn = false
            else if (parts.calendar.allowed()) settings.calendarOn = true
            else askCalendar.launch(Manifest.permission.READ_CALENDAR)
        }
        link(
            tr("App per la musica"),
            MUSIC_APPS.firstOrNull { it.first == settings.musicApp && it.third != null }?.second
                ?: musicApps.singleOrNull() ?: tr("Automatica")
        ) { open(Page.MUSIC_APPS) }
        switch(
            tr("Gli occhi seguono la musica"), settings.followsMusic, tr("Colori, movimento e titolo del brano")
        ) { settings.followsMusic = it }
        link(tr("Ultime chiamate"), tr("Passo per passo")) { open(Page.CALLS) }
    }
}

// Where each "Orby" or tap got to: the first thing to look at when it doesn't answer
@Composable
private fun CallsPage(settings: Settings, wake: WakeWord) {
    var likeness by remember { mutableIntStateOf(0) }
    var steps by remember { mutableStateOf(CallTrace.lines()) }
    LaunchedEffect(Unit) {
        while (true) {
            likeness = (wake.likeness() * 100).toInt()
            steps = CallTrace.lines()
            delay(300)
        }
    }
    if (settings.wakeWordOn && wake.fastEarActive) {
        Text(tr("Somiglia al suo nome: {1}%", likeness), color = Accent, fontSize = 24.sp)
        SettingsNote(
            tr("Con la musica accesa basta il {1}%. In questa pagina non risponde: chiamalo e guarda il numero.",
                (wake.musicBar.needed(System.currentTimeMillis()) * 100).roundToInt())
        )
    }
    SettingsNote(steps.joinToString("\n").ifEmpty { tr("Ancora nessuna chiamata registrata.") })
}

@Composable
private fun TownPage(settings: Settings, weather: Weather) {
    var town by remember { mutableStateOf(settings.weatherTown) }
    var result by remember { mutableStateOf("") }
    SettingsNote(tr("Solo il nome della città viene inviato, al servizio meteo gratuito Open-Meteo. Puoi anche dirla a voce."))
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = town, onValueChange = { town = it }, singleLine = true,
            placeholder = { Text(tr("Per esempio Torino")) }, modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Button(onClick = {
            result = tr("Cerco…")
            val asked = town
            thread(name = "town-search") {
                // setTown answers in words meant for Gemini, so say it in our own here
                val answer = weather.setTown(asked)
                result = when {
                    answer.startsWith("Saved") -> tr("✓ Salvata: {1}", settings.weatherTown)
                    answer.startsWith("Couldn't find") -> tr("Città non trovata: prova ad aggiungere la provincia o lo Stato.")
                    else -> tr("Il servizio meteo non risponde. Riprova tra poco.")
                }
            }
        }, enabled = town.isNotBlank()) { Text(tr("Salva")) }
    }
    SettingsNote(result, Accent)
    if (settings.weatherTown.isNotBlank()) {
        OutlinedButton(onClick = { weather.show() }) { Text(tr("Mostra il meteo negli occhi")) }
    }
}

@Composable
private fun MusicAppsPage(settings: Settings, player: MusicControl) {
    var access by remember { mutableStateOf(player.hasAccess()) }
    var installed by remember { mutableStateOf(player.installedApps()) }
    LaunchedEffect(Unit) {
        while (true) {
            access = player.hasAccess()
            installed = player.installedApps()  // in case one was just installed
            delay(1000)
        }
    }
    SettingsNote(tr("La radio e i suoni di Orbit-ino funzionano senza account. Per brani e playlist usa la tua app, in tre passi:"))
    SettingsNote(tr("1.  Tocca la tua app e accedi (o installala)."), Ink)
    ChoiceRow {
        MUSIC_APPS.filter { it.third != null }.forEach { (_, label, pkg) ->
            val has = label in installed
            Choice(if (has) "$label ✓" else label, false) { player.openOrGet(pkg!!) }
        }
    }
    // (not highlighted: that would look like the app that's chosen, which is a separate thing)
    if (installed.size > 1) SettingsNote(tr("✓ vuol dire installata. Quale usare si sceglie in fondo alla pagina."))
    SettingsNote(tr("2.  Fai partire un brano per un momento, così la trova."), Ink)
    SettingsNote(tr("3.  Attiva Orbit-ino nell'elenco di Android. Serve solo per la musica: non legge le notifiche."), Ink)
    if (access) SettingsNote(tr("✓ Fatto: chiedi un brano, un artista o una playlist."), Accent)
    else {
        // Two permissions with almost the same name: people have often given the other one already
        SettingsNote(tr("È «Accesso alle notifiche»: non è il permesso di inviare notifiche, che forse hai già dato."))
        Button(onClick = { player.askAccess() }) { Text(tr("Apri l'elenco di Android")) }
        // Android 13 and later refuse this switch to apps that didn't come from a store. The way
        // round it only appears in the app's page after Android has refused once, so the order counts.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            SettingsNote(tr("Se Android risponde che l'accesso è negato, è normale: chiudi l'avviso e fai subito questi due passi."))
            SettingsNote(tr("4.  Apri la scheda di Orbit-ino, tocca ⋮ in alto a destra e scegli «Consenti impostazioni con limitazioni». Se la voce non c'è, riprova il passo 3 e torna qui."), Ink)
            OutlinedButton(onClick = { player.openAppPage() }) { Text(tr("Apri la scheda di Orbit-ino")) }
            SettingsNote(tr("5.  Riapri l'elenco e accendi l'interruttore di Orbit-ino."), Ink)
            OutlinedButton(onClick = { player.askAccess() }) { Text(tr("Apri l'elenco di Android")) }
        }
    }
    if (installed.size > 1) {
        SettingsGroup {
            choices(
                tr("App da usare"), listOf("" to tr("Automatica")) + MUSIC_APPS.filter { it.second in installed }.map { it.first to it.second },
                settings.musicApp, wide = true
            ) { settings.musicApp = it }
        }
        if (settings.musicApp.isEmpty()) {
            SettingsNote(tr("Automatica usa l'app di musica già aperta. Se non ce n'è una, {1}.", installed.first()))
        }
    }
}

// ---- Privacy e memoria ----

@Composable
private fun PrivacyPage(parts: SettingsParts, open: (Page) -> Unit) {
    val settings = parts.settings
    val people = parts.people
    var status by remember { mutableStateOf("") }
    var known by remember { mutableStateOf(people.names()) }
    var confirmWipe by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            status = if (people.meeting != null) tr("Guarda la fotocamera per un momento…") else people.status
            known = people.names()
            delay(500)
        }
    }
    LaunchedEffect(confirmWipe) {
        if (confirmWipe) {  // a stray second tap much later must not wipe anything
            delay(4000)
            confirmWipe = false
        }
    }
    SettingsGroup {
        switch(
            tr("Può guardare quando glielo chiedo"), settings.vision, tr("Scatta una sola foto e la invia a Gemini")
        ) { settings.vision = it }
        switch(
            tr("Ricorda ciò che gli dico"), settings.remembers, tr("Appunti sul telefono, inviati a Gemini quando parlate")
        ) { settings.remembers = it }
        switch(
            tr("Riconosce le persone di casa"), settings.peopleOn,
            if (settings.peopleOn) status else tr("I volti restano sul telefono")
        ) { on ->
            settings.peopleOn = on
            if (on) people.prepare()
        }
        if (settings.peopleOn) row { NewPerson(people) }
        if (settings.peopleOn) known.forEach { person ->
            button(person, tr("Dimentica"), tr("Volto conosciuto")) {
                people.forget(person)
                known = people.names()
            }
        }
        link(tr("Cosa ricorda di me"), tr("Vedi e modifica")) { open(Page.MEMORY) }
        button(
            tr("Dimentica tutto"), if (confirmWipe) tr("Tocca ancora per confermare") else tr("Cancella…"),
            tr("Nome, appunti, momenti e diario")
        ) {
            if (confirmWipe) {
                settings.memory = ""
                settings.userName = ""
                settings.moments = ""
                settings.diary = ""
            }
            confirmWipe = !confirmWipe
        }
    }
    SettingsNote(tr("La voce va a Google solo durante una conversazione. Di' «modalità privacy» per spegnere fotocamera e microfono."))
}

@Composable
private fun NewPerson(people: People) {
    var name by remember { mutableStateOf("") }
    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = name, onValueChange = { name = it }, singleLine = true,
            placeholder = { Text(tr("Nome di chi è davanti alla fotocamera")) }, modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Button(onClick = {
            people.meet(name)
            name = ""
        }, enabled = name.isNotBlank() && people.ready) { Text(tr("Impara il volto")) }
    }
}

@Composable
private fun MemoryPage(settings: Settings) {
    OutlinedTextField(
        value = settings.userName, onValueChange = { settings.userName = it }, singleLine = true,
        label = { Text(tr("Il tuo nome")) }, modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = settings.birthday, onValueChange = { settings.birthday = it.filter { c -> c.isDigit() || c == '-' }.take(5) },
        singleLine = true, label = { Text(tr("Compleanno (mese-giorno, per esempio 07-21)")) }, modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = settings.memory, onValueChange = { settings.memory = it }, minLines = 3,
        label = { Text(tr("Appunti, uno per riga")) }, modifier = Modifier.fillMaxWidth()
    )
    if (settings.diary.isNotBlank()) {
        OutlinedTextField(
            value = settings.diary, onValueChange = { settings.diary = it }, minLines = 3, maxLines = 12,
            label = { Text(tr("Diario delle conversazioni, le più recenti in fondo")) }, modifier = Modifier.fillMaxWidth()
        )
    }
    val moments = settings.momentList().takeLast(12)
    if (moments.isNotEmpty()) {
        SettingsNote(tr("Momenti recenti"), Ink)
        moments.forEach { SettingsNote(it) }
        TextButton(onClick = { settings.moments = "" }) { Text(tr("Cancella i momenti")) }
    }
    val waiting = settings.messageList()
    if (waiting.isNotEmpty()) {
        SettingsNote(tr("Messaggi da consegnare"), Ink)
        waiting.forEach { SettingsNote(tr("Per {1}, da {2}: {3}", it.to, it.from, it.text)) }
        TextButton(onClick = { settings.messages = "" }) { Text(tr("Cancella i messaggi")) }
    }
}

// ---- Avanzate ----

@Composable
private fun AdvancedPage(open: (Page) -> Unit) {
    val about = listOf(
        Page.CONVERSATION to tr("Interruzioni, sottotitoli, microfono"),
        Page.WAKE to tr("Parole e riconoscimento della voce"),
        Page.EYES to tr("Stile, grandezza, alone"),
        Page.BEHAVIOR to tr("Vivacità, gesti, sguardo"),
        Page.MORE_PRIVACY to tr("Foto, musica, registro"),
        Page.PHONE to tr("Chiave Gemini, accensione, blocco"),
        Page.ACCESSORIES to tr("Collo, computer, altri Orbit"),
        Page.INFO to tr("Versione, guida ai gesti")
    )
    about.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pair.forEach { (page, text) ->
                Column(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 84.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Panel)
                        .border(1.dp, Hairline, RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button) { open(page) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(page.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 1)
                    Text(text, fontSize = 14.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun ConversationPage(settings: Settings, mic: Microphone) {
    SettingsGroup {
        switch(tr("Posso interromperlo mentre parla"), settings.allowInterrupt) { settings.allowInterrupt = it }
        switch(tr("Sottotitoli"), settings.captions) { settings.captions = it }
        switch(tr("Suggerimenti in basso sullo schermo"), settings.showHints) { settings.showHints = it }
        slider(
            tr("Chiudi dopo un silenzio di"), settings.quietTimeout, 10f..120f, "${settings.quietTimeout.roundToInt()} s"
        ) { settings.quietTimeout = it }
        // Shown as sensitivity (more = hears quieter voices); saved as the loudness that counts as talking
        slider(
            tr("Sensibilità del microfono"), 0.52f - settings.voiceThreshold, 0.02f..0.5f,
            percent((0.5f - settings.voiceThreshold) / 0.48f), tr("Parla: la barra deve superare la linea bianca")
        ) { settings.voiceThreshold = 0.52f - it }
        row { Column(Modifier.padding(vertical = 10.dp)) { LevelMeter(mic, settings.voiceThreshold) } }
    }
}

@Composable
private fun WakePage(settings: Settings, wake: WakeWord, open: (Page) -> Unit) {
    SettingsGroup {
        link(tr("Parole di attivazione"), settings.wakePhrase) { open(Page.WAKE_WORDS) }
        switch(tr("Risponde «Sì?» quando lo chiamo"), settings.wakeReply) { settings.wakeReply = it }
        link(
            tr("Insegnagli la tua voce"), if (settings.earThreshold < STANDARD_EAR_THRESHOLD) tr("Imparata") else tr("Inizia"),
            tr("Funziona con i nomi Orbit e Orby")
        ) { open(Page.TEACH) }
    }
    if (settings.wakeWordOn) WakeWordCheck(wake)
    else SettingsNote(tr("L'attivazione con «Orby» è spenta: accendila in «In breve»."), Warn)
}

@Composable
private fun WakeWordsPage(settings: Settings, wake: WakeWord) {
    SettingsNote(tr("Separale con una virgola. Con Orbit e Orby la risposta è più veloce; altre parole usano un riconoscimento più lento."))
    OutlinedTextField(
        value = settings.wakePhrase,
        onValueChange = {
            settings.wakePhrase = it
            settings.fastWake = true  // used whenever the words allow it
        },
        singleLine = true, modifier = Modifier.fillMaxWidth()
    )
    // Load whichever recognizer the words need, once, when leaving the page
    DisposableEffect(Unit) { onDispose { if (settings.wakeWordOn) wake.prepare() } }
}

// The live wake-word check: is sound reaching it, and what does it hear?
@Composable
private fun WakeWordCheck(wake: WakeWord) {
    var status by remember { mutableStateOf(wake.status) }
    var check by remember { mutableStateOf("") }
    var replies by remember { mutableStateOf(VoiceSamples.replyStatus) }
    LaunchedEffect(Unit) {
        while (true) {
            status = wake.status
            replies = VoiceSamples.replyStatus
            val now = System.currentTimeMillis()
            check = when {
                now - wake.lastWakeAt < 3000 -> tr("✓ Ti ho sentito!")
                !wake.ready -> ""
                now - wake.lastSoundAt > 2000 -> tr("Non arriva alcun suono: il microfono è consentito?")
                wake.lastHeard.isEmpty() -> tr("In ascolto: prova a chiamarlo")
                else -> tr("Ultima cosa sentita: {1}", wake.lastHeard)
            }
            delay(300)
        }
    }
    SettingsNote(status, Accent)
    SettingsNote(check)
    SettingsNote(replies)
}

// The ready-made looks (their saved names, and what people see)
private fun eyeLooks() = listOf(
    "Holographic" to tr("Olografico"), "Classic" to tr("Classico"), "Neon" to tr("Neon"), "Minimal" to tr("Essenziale"), "Retro" to tr("Retrò")
)

@Composable
private fun EyesPage(settings: Settings) {
    val context = LocalContext.current
    var shared by remember { mutableStateOf("") }
    fun clipboard() = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    EyePreview(settings, Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(18.dp)))
    SettingsGroup {
        choices(tr("Aspetto"), eyeLooks(), settings.eyeLook(), wide = true) { look ->
            val size = settings.eyeSize  // a look changes the style, not the size you chose
            settings.applyEyePreset(look)
            settings.eyeSize = size
        }
        slider(tr("Grandezza"), settings.eyeSize, 0.6f..1.3f, percent(settings.eyeSize)) { settings.eyeSize = it }
        slider(tr("Alone luminoso"), settings.glow, 0f..3f, percent(settings.glow)) { settings.glow = it }
        switch(tr("Righe da vecchio schermo"), settings.scanLines) { settings.scanLines = it }
        // A look is a line of text to swap with other Orbit owners
        button(tr("Condividi il tuo stile"), tr("Copia"), shared.ifEmpty { tr("Una riga di testo da incollare dove vuoi") }) {
            clipboard().setPrimaryClip(ClipData.newPlainText("Orbit eyes", settings.eyeLookCode()))
            shared = tr("Copiato")
        }
        button(tr("Usa lo stile di un altro"), tr("Incolla")) {
            val pasted = clipboard().primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
            shared = if (settings.applyEyeLookCode(pasted)) tr("✓ Stile applicato") else tr("Non è uno stile: inizia con ORBIT-EYES:")
        }
    }
}

@Composable
private fun BehaviorPage(settings: Settings, gestures: Gestures, open: (Page) -> Unit) {
    var gestureStatus by remember { mutableStateOf(gestures.status) }
    LaunchedEffect(Unit) {
        while (true) {
            gestureStatus = gestures.status
            delay(500)
        }
    }
    SettingsGroup {
        slider(tr("Vivacità"), settings.liveliness, 0f..1f, percent(settings.liveliness), tr("Quanto si muove da solo")) {
            settings.liveliness = it
            settings.habits = it >= 0.08f
        }
        switch(
            tr("Reagisce a sorrisi, carezze e gesti"), settings.reactsToYou,
            if (settings.gesturesOn) gestureStatus else tr("Al primo uso scarica un modello di 8 MB")
        ) {
            settings.reactsToYou = it
            if (it) gestures.prepare()
        }
        slider(
            tr("Quanto ti segue con lo sguardo"), settings.gaze, 0.4f..1.6f, percent(settings.gaze)
        ) { settings.gaze = it }
        switch(tr("Inverti destra e sinistra"), settings.flipX, tr("Se gli occhi vanno dalla parte sbagliata")) { settings.flipX = it }
        switch(
            tr("Ti consiglia pause e riposo"), settings.nudges, tr("Parla da solo dopo due ore alla scrivania o a tarda sera")
        ) { settings.nudges = it }
        link(tr("Un suo hobby"), if (settings.innerLifeOn) settings.hobby.ifBlank { tr("Acceso") } else tr("Spento")) { open(Page.HOBBY) }
    }
}

@Composable
private fun HobbyPage(settings: Settings, life: InnerLife) {
    var status by remember { mutableStateOf(life.status) }
    LaunchedEffect(Unit) {
        while (true) {
            status = life.status
            delay(300)
        }
    }
    SettingsGroup {
        switch(
            tr("Studia un hobby"), settings.innerLifeOn, tr("Ogni giorno una piccola ricerca con Gemini, e un diario di ciò che impara")
        ) { settings.innerLifeOn = it }
        if (settings.innerLifeOn) button(tr("Studia adesso"), tr("Avvia"), status) { life.doHomework() }
    }
    if (settings.innerLifeOn) {
        OutlinedTextField(
            value = settings.hobby, onValueChange = { settings.hobby = it }, singleLine = true,
            label = { Text(tr("Hobby (vuoto: lo sceglie da solo)")) }, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = settings.journal, onValueChange = { settings.journal = it }, minLines = 4,
            label = { Text(tr("Diario, il più recente in fondo")) }, modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun MorePrivacyPage(settings: Settings, player: MusicControl, open: (Page) -> Unit) {
    SettingsGroup {
        switch(
            tr("Una foto al giorno quando arrivo"), settings.noticeThings,
            if (settings.vision && settings.greet) tr("La invia a Gemini per notare qualcosa di nuovo")
            else tr("Serve anche «Saluta quando arrivo» e «Può guardare»")
        ) { settings.noticeThings = it }
        switch(
            tr("Si collega appena inizi a parlare"), settings.connectEarly,
            tr("Risponde prima; finché non dici il suo nome non invia nulla")
        ) { settings.connectEarly = it }
        switch(tr("Ricorda la musica ascoltata"), settings.musicMemory, tr("Resta sul telefono")) { settings.musicMemory = it }
        if (settings.musicLog.isNotBlank()) button(tr("Musica già ricordata"), tr("Dimentica")) { player.forget() }
        switch(
            tr("Registro dettagliato delle conversazioni"), settings.convoLogOn,
            tr("Le ultime {1}, solo sul telefono: utile per capire gli errori", ConvoLog.KEEP)
        ) {
            settings.convoLogOn = it
            ConvoLog.enabled = it
            if (!it) ConvoLog.clear()
        }
        if (settings.convoLogOn) link(tr("Conversazioni recenti"), tr("Apri")) { open(Page.LOG) }
    }
}

@Composable
private fun LogPage(settings: Settings) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf(ConvoLog.recent()) }
    var copiedAt by remember { mutableLongStateOf(0L) }
    if (shown.isEmpty()) {
        SettingsNote(tr("Ancora nulla. Parla con {1} e la conversazione compare qui.", settings.companionName.ifBlank { "Orbit-ino" }))
        return
    }
    shown.forEach { convo ->
        Text(ConvoLog.asText(convo), color = Ink, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
        TextButton(onClick = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Orbit conversation", ConvoLog.asText(convo)))
            copiedAt = convo.startedAt
        }) { Text(if (copiedAt == convo.startedAt) tr("Copiata") else tr("Copia questa conversazione")) }
    }
    TextButton(onClick = {
        ConvoLog.clear()
        shown = emptyList()
    }) { Text(tr("Cancella il registro")) }
}

@Composable
private fun PhonePage(parts: SettingsParts, open: (Page) -> Unit) {
    val settings = parts.settings
    SettingsGroup { link(tr("Chiave Gemini"), if (parts.gemini.hasKey()) tr("Inserita") else tr("Da inserire")) { open(Page.KEY) } }
    ApplianceSettings(settings) {
        switch(tr("Telefono appeso capovolto"), settings.glados, tr("Gira schermo, fotocamere e collo")) { settings.glados = it }
    }
}

@Composable
private fun KeyPage(settings: Settings, gemini: GeminiLive) {
    SettingsNote(tr("Orbit-ino parla con Gemini di Google. La chiave è gratuita: ottienila, copiala, incollala qui e verificala."))
    KeySetup(settings, gemini)
}

@Composable
private fun AccessoriesPage(parts: SettingsParts, open: (Page) -> Unit) {
    val settings = parts.settings
    SettingsGroup {
        link(tr("Collo motorizzato"), if (settings.neckOn) parts.neck.link.status.substringBefore(" · ") else tr("Spento")) { open(Page.NECK) }
        link(tr("Computer"), if (settings.deskOn) settings.deskName.ifBlank { tr("Acceso") } else tr("Non collegato")) { open(Page.COMPUTER) }
        link(tr("Altri Orbit in casa"), onOff(settings.peersOn)) { open(Page.PEERS) }
    }
}

// ---- Aggiornamenti e informazioni ----

@Composable
private fun InfoPage(parts: SettingsParts, open: (Page) -> Unit) {
    val settings = parts.settings
    val context = LocalContext.current
    var crash by remember { mutableStateOf(CrashReport.read(context.filesDir)) }
    var crashCopied by remember { mutableStateOf(false) }
    SettingsGroup {
        crash?.let { report ->
            button(
                tr("Si è chiuso per un errore"), if (crashCopied) tr("Copiato") else tr("Copia il rapporto"),
                tr("Dice solo dove si è fermato il codice, niente di personale")
            ) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Orbit crash report", report))
                crashCopied = true
            }
            button(tr("Rapporto letto"), tr("Elimina")) {
                CrashReport.clear(context.filesDir)
                crash = null
            }
        }
        row { UpdateRow(settings) }
        switch(
            tr("Avvisami degli aggiornamenti"), settings.updateCheck, tr("Una volta al giorno chiede a GitHub l'ultima versione")
        ) { settings.updateCheck = it }
        link(tr("Guida ai gesti e ai comandi"), tr("Apri")) { open(Page.GUIDE) }
        button(tr("Primo risveglio"), tr("Rivedi"), friendship(settings)) { parts.onHatch() }
    }
    SettingsNote(tr("Da Orbit di Mike Warren (dinosaurmike) e collaboratori, licenza MIT · github.com/dinosaurmike/Orbit"))
}

private fun friendship(settings: Settings): String {
    val days = settings.daysKnown() ?: return tr("Non vi siete ancora conosciuti")
    return if (days == 1L) tr("Vi conoscete da un giorno") else tr("Vi conoscete da {1} giorni", days)
}

// The installed version, and one button that checks, downloads and installs a newer one
@Composable
private fun UpdateRow(settings: Settings) {
    val context = LocalContext.current
    val updates = remember { Updates(settings, BuildConfig.VERSION_NAME) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    // What's been downloaded: the version and its file
    var apk by remember { mutableStateOf<Pair<String, File>?>(null) }
    val newer = updates.available()

    fun install(file: File) {
        if (Updates.canInstallPackages(context)) {
            context.startActivity(Updates.installIntent(context, file))
        } else {
            status = tr("Consenti a Orbit-ino di installare app, poi tocca di nuovo Installa")
            context.startActivity(Updates.installSettingsIntent(context))
        }
    }

    fun check() {
        val known = newer
        busy = true
        status = tr("Controllo in corso…")
        thread(name = "update-check-now") {
            val result = updates.checkNow()
            status = when (result) {
                is Updates.CheckResult.Available ->
                    if (result.version == known) tr("Ho ricontrollato: è l'ultima uscita. Hai la {1}", BuildConfig.VERSION_NAME) else ""
                is Updates.CheckResult.UpToDate -> tr("È la più recente")
                is Updates.CheckResult.Failed -> tr("Controllo non riuscito: {1}", result.message)
            }
            busy = false
        }
    }

    fun download() {
        busy = true
        status = tr("Scarico…")
        thread(name = "update-download") {
            try {
                val newest = updates.newest()
                if (newest == null) {
                    status = tr("È la più recente")
                    return@thread
                }
                check(newest.apkUrl.isNotBlank()) { tr("La versione {1} non ha ancora un file da installare", newest.version) }
                val file = updates.downloadApk(context, newest.apkUrl, newest.version) { done ->
                    status = if (done >= 0) tr("Scarico… {1}%", done) else tr("Scarico…")
                }
                apk = newest.version to file
                status = tr("Scaricata")
                install(file)
            } catch (e: Exception) {
                status = e.message ?: tr("Scaricamento non riuscito")
            } finally {
                busy = false
            }
        }
    }

    Row(Modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(
                if (newer == null) tr("Versione {1}", BuildConfig.VERSION_NAME) else tr("Versione {1} disponibile", newer),
                fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink
            )
            val about = status.ifEmpty { if (newer != null) tr("Hai la {1}; impostazioni e memoria restano", BuildConfig.VERSION_NAME) else "" }
            if (about.isNotEmpty()) Text(about, fontSize = 14.sp, color = Muted, lineHeight = 19.sp)
        }
        // Only if it's still the newest: checking again may have found a later one
        val ready = apk?.takeIf { it.first == newer }?.second
        // Knowing about one new version mustn't stop you from looking for a later one
        if (newer != null) {
            TextButton(enabled = !busy, onClick = { check() }, modifier = Modifier.padding(end = 8.dp)) {
                Text(tr("Ricontrolla"), fontSize = 16.sp)
            }
        }
        OutlinedButton(enabled = !busy, onClick = {
            when {
                newer == null -> check()
                ready != null && ready.exists() -> install(ready)
                else -> download()
            }
        }) {
            Text(
                when {
                    newer == null -> tr("Controlla ora")
                    ready?.exists() == true -> tr("Installa")
                    else -> tr("Scarica e installa")
                }, fontSize = 16.sp
            )
        }
    }
}

@Composable
private fun GuidePage() {
    @Composable
    fun part(title: String, lines: List<Pair<String, String>>) = SettingsGroup {
        row { Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Accent, modifier = Modifier.padding(vertical = 10.dp)) }
        lines.forEach { (what, does) ->
            row {
                Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                    Text(what, fontSize = 16.sp, color = Ink)
                    Text(does, fontSize = 14.sp, color = Muted, lineHeight = 19.sp)
                }
            }
        }
    }
    part(
        tr("Sugli occhi"), listOf(
            tr("Un tocco") to tr("Inizia o chiude una conversazione"),
            tr("Doppio tocco") to tr("Riposo o risveglio"),
            tr("Tieni premuto") to tr("Apre queste impostazioni"),
            tr("Accarezza gli occhi") to tr("Fa le fusa"),
            tr("Un dito sulle labbra") to tr("Fa silenzio (con i gesti accesi)")
        )
    )
    part(
        tr("Durante una conversazione"), listOf(
            tr("«Timer di 5 minuti» · «Ricordami tra 20 minuti di…»") to tr("Suona alla scadenza"),
            tr("«Buonanotte»") to tr("Dorme a microfono spento e si sveglia quando ti vede"),
            tr("«Modalità privacy»") to tr("Fotocamera e microfono spenti fino al doppio tocco"),
            tr("«Basta così»") to tr("Smette di ascoltare"),
            tr("«Più forte» · «Più piano»") to tr("Cambia il volume"),
            tr("«Cosa ho in mano?»") to tr("Scatta una foto e ti risponde"),
            tr("«Lei è Sara»") to tr("Impara il volto, se riconosce le persone di casa"),
            tr("«Metti un po' di jazz»") to tr("Radio, suoni o la tua app per la musica")
        )
    )
    part(
        tr("Privacy"), listOf(
            tr("Volti e gesti") to tr("Riconosciuti sul telefono: il video non viene mai inviato"),
            tr("Voce") to tr("Va a Gemini di Google solo durante una conversazione"),
            tr("Foto") to tr("Una alla volta, quando lo chiedi (o una al giorno, se l'hai acceso in Privacy avanzata)"),
            tr("Memoria") to tr("Resta sul telefono e viene inviata a Gemini all'inizio di ogni conversazione")
        )
    )
}

// "Teach it your voice": say its name 10 times; it learns how sure its ear should be for you
@Composable
private fun LearnMyVoice(settings: Settings, wake: WakeWord, name: String) {
    var training by remember { mutableStateOf(wake.training) }
    var takes by remember { mutableIntStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    var last by remember { mutableFloatStateOf(0f) }
    var result by remember { mutableStateOf("") }
    var hasRecordings by remember { mutableStateOf(wake.myVoiceFolder.list()?.isNotEmpty() == true) }
    // Follow the training while it runs (it happens on the wake word's own thread)
    LaunchedEffect(training) {
        val t = training ?: return@LaunchedEffect
        while (true) {
            takes = t.takes
            ready = t.ready
            last = t.lastScore
            if (t.done) {
                result = t.result
                hasRecordings = true
                training = null
                break
            }
            delay(200)
        }
    }
    val custom = settings.earThreshold < STANDARD_EAR_THRESHOLD
    val word = settings.wakePhrase.split(",").first().trim().replaceFirstChar { it.uppercase() }
    SettingsNote(
        tr("Di' «{1}» {2} volte, con una pausa tra l'una e l'altra: {3} impara come suona la tua voce. " +
            "Le registrazioni restano sul telefono.", word, TRAINING_TAKES, name) + if (custom) tr(" Ora è regolato sulla tua voce.") else ""
    )
    if (!settings.wakeWordOn) {
        SettingsNote(tr("Prima accendi l'attivazione con «Orby» in «In breve»."), Warn)
        return
    }
    if (training != null) {
        SettingsNote(
            when {
                !ready -> tr("Un momento…")
                takes == 0 -> tr("Dillo adesso")
                else -> tr("{1} di {2} · l'ultima: sicuro al {3}%", takes, TRAINING_TAKES, (last * 100).toInt())
            }, Accent
        )
        OutlinedButton(onClick = {
            wake.stopTraining()
            training = null
        }) { Text(tr("Interrompi")) }
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            result = ""
            settings.fastWake = true  // it's the fast recognizer that learns
            wake.prepare()
            training = wake.startTraining()
            if (training == null) result = tr("Non riesco a iniziare: il riconoscimento veloce non è pronto.")
        }) { Text(if (custom) tr("Ricomincia") else tr("Inizia")) }
        if (custom) {
            OutlinedButton(onClick = {
                settings.earThreshold = STANDARD_EAR_THRESHOLD
                result = tr("Tornato alla regolazione normale.")
            }) { Text(tr("Azzera")) }
        }
        if (hasRecordings) {
            TextButton(onClick = {
                wake.myVoiceFolder.deleteRecursively()
                hasRecordings = false
            }) { Text(tr("Cancella le registrazioni")) }
        }
    }
    SettingsNote(result, Accent)
}
