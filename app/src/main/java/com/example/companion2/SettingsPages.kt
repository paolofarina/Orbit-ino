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
import java.util.Locale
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
        Page.VOICE -> VoicePage(settings, open)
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

private fun onOff(on: Boolean) = if (on) "Acceso" else "Spento"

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
            button("Permessi mancanti: ${now.missing}", "Apri Android", "Autorizzazioni → consenti") {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
                )
            }
        }
        if (now.news.isNotEmpty()) link(now.news, "Vedi") { open(Page.INFO) }
        switch("Attivazione con «Orby»", settings.wakeWordOn, "Lo chiami per nome e ti ascolta") {
            settings.wakeWordOn = it
            if (it) parts.wake.prepare()
        }
        switch("Saluta quando arrivo", settings.greet) { settings.greet = it }
        slider(
            "Volume dei suoni", settings.soundLevel, 0f..1f, percent(settings.soundLevel),
            help = "Non cambia la voce né le sveglie"
        ) { settings.soundLevel = it }
        powerChoice(settings, "")
    }
}

private fun percent(value: Float) = "${(value * 100).roundToInt()}%"

private fun SettingsRows.powerChoice(settings: Settings, help: String) =
    choices("Consumo", PowerMode.entries.map { it to it.label }, settings.powerMode, help, wide = help.isNotEmpty()) {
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
        1 -> ", caldo"
        else -> ", troppo caldo"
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
        battery = if (level >= 0 && scale > 0) "Batteria ${level * 100 / scale}%" else "Batteria",
        power = (if (plugged) "Alimentato" else "Scollegato") + " · ${parts.heat.celsius.roundToInt()} °C$heat",
        hot = parts.heat.level > 0,
        alarms = if (exact && warning == null) "Sveglie pronte" else "Controlla le sveglie",
        nextAlarm = if (next == null) "Nessuna impostata" else "Prossima: ${whenText(next.first)}",
        alarmProblem = !exact || warning != null,
        connection = if (!online) "Senza Internet" else if (key) "Connesso" else "Chiave mancante",
        connectionAbout = if (!online) "Non può parlare" else if (key) "Internet e chiave Gemini" else "Tocca per inserirla",
        connectionProblem = !online || !key,
        missing = listOfNotNull(
            if (denied(Manifest.permission.CAMERA)) "fotocamera" else null,
            if (denied(Manifest.permission.RECORD_AUDIO)) "microfono" else null
        ).joinToString(" e "),
        news = when {
            CrashReport.read(context.filesDir) != null -> "Orbit-ino si è chiuso per un errore"
            else -> Updates(settings, BuildConfig.VERSION_NAME).available()?.let { "È uscita la versione $it" }.orEmpty()
        }
    )
}

// "tra 7 min", "oggi alle 18:30", "lun 4 gen alle 07:30"
internal fun whenText(at: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
    val minutes = (at - now + 59_999) / 60_000
    if (minutes < 60) return "tra ${minutes.coerceAtLeast(1)} min"
    val time = Instant.ofEpochMilli(at).atZone(zone)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val day = when (time.toLocalDate()) {
        today -> "oggi"
        today.plusDays(1) -> "domani"
        else -> DateTimeFormatter.ofPattern("EEE d MMM", Locale.ITALY).format(time)
    }
    return "$day alle ${DateTimeFormatter.ofPattern("HH:mm", Locale.ITALY).format(time)}"
}

// ---- Voce e carattere ----

@Composable
private fun VoicePage(settings: Settings, open: (Page) -> Unit) {
    val custom = settings.personality !in PERSONALITIES.values
    SettingsGroup {
        link("Nome", settings.companionName.ifBlank { "Orbit-ino" }) { open(Page.NAME) }
        link("Voce", settings.voice) { open(Page.VOICES) }
        choices(
            "Carattere", PERSONALITIES.map { it.value to it.key } + ("" to "Su misura…"),
            if (custom) "" else settings.personality, wide = true
        ) { picked -> if (picked.isEmpty()) open(Page.CHARACTER) else settings.personality = picked }
        choices(
            "Intelligenza", Brain.entries.map { it.key to it.label }, settings.brain,
            "Sono due modelli diversi. Veloce: Gemini 3.8 Live, risponde subito. " +
                "Riflessivo: Gemini 3.8 Live Extended Thinking, ragiona di più ma è più lento."
        ) { settings.brain = it }
        choices("Risposte", VERBOSITY_OPTIONS.toList(), settings.verbosity) { settings.verbosity = it }
        choices("Velocità della voce", SPEECH_SPEED_OPTIONS.toList(), settings.speechSpeed) { settings.speechSpeed = it }
    }
    if (settings.brain == Brain.DEEP.key) {
        SettingsNote("Riflessivo è in prova: alcuni comandi a voce, come i timer, potrebbero non partire. Se succede, torna a Veloce.", Warn)
    }
}

@Composable
private fun NamePage(settings: Settings) {
    SettingsNote("Il nome con cui si presenta. Per svegliarlo a voce restano le parole in Avanzate → Attivazione vocale.")
    OutlinedTextField(
        value = settings.companionName, onValueChange = { settings.companionName = it },
        singleLine = true, modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun CharacterPage(settings: Settings) {
    SettingsNote("Descrivi come deve essere. Parti dal profilo attuale e cambialo come vuoi; puoi farlo anche a voce.")
    OutlinedTextField(
        value = settings.personality, onValueChange = { settings.personality = it.take(600) },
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
            button(reminder.second, "Annulla", whenText(reminder.first)) {
                settings.removeReminder(reminder)
                pending = settings.reminderList()
            }
        }
        if (pending.isEmpty()) info("Nessuna sveglia impostata", "", "Chiedile a voce: «svegliami alle 7», «timer di 10 minuti»")
        if (!exact && Build.VERSION.SDK_INT >= 31) {
            button("Sveglie non autorizzate", "Autorizza", "Senza questo permesso non possono suonare a schermo spento") {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri())
                )
            }
        }
        if (!audible) {
            button("Notifiche disattivate", "Consenti", "La sveglia suona, ma STOP si trova solo dentro l'app") {
                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                        context, Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else androidSounds()
            }
        }
        if (exact && audible) {
            info(
                "Autorizzazioni Android", if (warning == null) "Tutto a posto" else "Attenzione",
                warning ?: "Sveglie precise e notifiche", if (warning == null) Good else Warn
            )
        }
        button("Prova la sveglia", "Suona tra 5 secondi", tested.ifEmpty { "Per controllare che si senta davvero" }, enabled = exact) {
            tested = ReminderAlarms.add(context, System.currentTimeMillis() + 5_000L, "Prova allarme", true)
                ?: "Prova impostata: attendi 5 secondi"
        }
        link("Suono e notifiche", "Apri Android") { androidSounds() }
        link("Ultimi allarmi", "Passo per passo") { open(Page.ALARM_LOG) }
        switch(
            "Schermo acceso durante i timer brevi", settings.timerKeepsScreen,
            "Fino a ${(if (settings.timerKeepsScreen) settings.timerDisplayMinutes else TIMER_SCREEN_MINUTES).toInt()} minuti, con luminosità ridotta"
        ) { settings.timerKeepsScreen = it }
    }
    SettingsNote(
        "La sveglia suona fino a STOP, al massimo 2 minuti, anche senza Internet. " +
            "Se il volume delle sveglie è molto basso viene alzato mentre suona."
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
    SettingsNote(steps.joinToString("\n").ifEmpty { "Ancora nessun allarme registrato." })
}

// ---- Schermo e batteria ----

@Composable
private fun PowerPage(settings: Settings, open: (Page) -> Unit) {
    SettingsGroup {
        powerChoice(settings, settings.powerMode.help)
        switch("Orario notturno", settings.nightOn) { settings.nightOn = it }
        if (settings.nightOn) {
            link("Dalle ${clockHour(settings.nightStart)} alle ${clockHour(settings.nightEnd)}", "Cambia") { open(Page.NIGHT_HOURS) }
            choices(
                "Di notte", listOf(false to "Attenua", true to "Dorme"), settings.nightSleep,
                if (settings.nightSleep) "Microfono spento; si sveglia se ti vede" else "Occhi più scuri, il resto come di giorno"
            ) { settings.nightSleep = it }
        }
        switch(
            "Ascolta quando riaccendo lo schermo", settings.wakeOnDisplay,
            "Avvia subito una conversazione con Gemini"
        ) { settings.wakeOnDisplay = it }
    }
}

internal fun clockHour(hour: Float) = String.format(Locale.ITALY, "%02d:00", hour.toInt())

@Composable
private fun NightHoursPage(settings: Settings) {
    SettingsGroup {
        slider("Inizia alle", settings.nightStart, 0f..23f, clockHour(settings.nightStart), steps = 22) {
            settings.nightStart = it.roundToInt().toFloat()
        }
        slider("Finisce alle", settings.nightEnd, 0f..23f, clockHour(settings.nightEnd), steps = 22) {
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
    SettingsGroup {
        link("Città per il meteo", settings.weatherTown.ifBlank { "Scegli" }) { open(Page.TOWN) }
        switch(
            "Meteo al mattino", settings.morningWeather,
            if (settings.greet) "Negli occhi e nel primo saluto" else "Negli occhi; anche a voce se «Saluta quando arrivo» è acceso"
        ) { settings.morningWeather = it }
        switch(
            "Calendario del telefono", settings.calendarOn,
            "Conosce la tua giornata e ti avvisa 10 minuti prima"
        ) { on ->
            if (!on) settings.calendarOn = false
            else if (parts.calendar.allowed()) settings.calendarOn = true
            else askCalendar.launch(Manifest.permission.READ_CALENDAR)
        }
        link(
            "App per la musica",
            MUSIC_APPS.firstOrNull { it.first == settings.musicApp && it.third != null }?.second ?: "Automatica"
        ) { open(Page.MUSIC_APPS) }
        switch(
            "Gli occhi seguono la musica", settings.followsMusic, "Colori, movimento e titolo del brano"
        ) { settings.followsMusic = it }
    }
}

@Composable
private fun TownPage(settings: Settings, weather: Weather) {
    var town by remember { mutableStateOf(settings.weatherTown) }
    var result by remember { mutableStateOf("") }
    SettingsNote("Solo il nome della città viene inviato, al servizio meteo gratuito Open-Meteo. Puoi anche dirla a voce.")
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = town, onValueChange = { town = it }, singleLine = true,
            placeholder = { Text("Per esempio Torino") }, modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Button(onClick = {
            result = "Cerco…"
            val asked = town
            thread(name = "town-search") {
                // setTown answers in words meant for Gemini, so say it in our own here
                val answer = weather.setTown(asked)
                result = when {
                    answer.startsWith("Saved") -> "✓ Salvata: ${settings.weatherTown}"
                    answer.startsWith("Couldn't find") -> "Città non trovata: prova ad aggiungere la provincia o lo Stato."
                    else -> "Il servizio meteo non risponde. Riprova tra poco."
                }
            }
        }, enabled = town.isNotBlank()) { Text("Salva") }
    }
    SettingsNote(result, Accent)
    if (settings.weatherTown.isNotBlank()) {
        OutlinedButton(onClick = { weather.show() }) { Text("Mostra il meteo negli occhi") }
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
    SettingsNote("La radio e i suoni di Orbit-ino funzionano senza account. Per brani e playlist usa la tua app, in tre passi:")
    SettingsNote("1.  Tocca la tua app e accedi (o installala).", Ink)
    ChoiceRow {
        MUSIC_APPS.filter { it.third != null }.forEach { (_, label, pkg) ->
            val has = label in installed
            Choice(if (has) "$label ✓" else label, has) { player.openOrGet(pkg!!) }
        }
    }
    SettingsNote("2.  Fai partire un brano per un momento, così la trova.", Ink)
    SettingsNote("3.  Attiva Orbit-ino nell'elenco di Android. Serve solo per la musica: non legge le notifiche.", Ink)
    if (access) SettingsNote("✓ Fatto: chiedi un brano, un artista o una playlist.", Accent)
    else Button(onClick = { player.askAccess() }) { Text("Apri l'elenco di Android") }
    if (installed.size > 1) {
        SettingsGroup {
            choices(
                "App da usare", listOf("" to "Automatica") + MUSIC_APPS.filter { it.second in installed }.map { it.first to it.second },
                settings.musicApp, wide = true
            ) { settings.musicApp = it }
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
            status = if (people.meeting != null) "Guarda la fotocamera per un momento…" else people.status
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
            "Può guardare quando glielo chiedo", settings.vision, "Scatta una sola foto e la invia a Gemini"
        ) { settings.vision = it }
        switch(
            "Ricorda ciò che gli dico", settings.remembers, "Appunti sul telefono, inviati a Gemini quando parlate"
        ) { settings.remembers = it }
        switch(
            "Riconosce le persone di casa", settings.peopleOn,
            if (settings.peopleOn) status else "I volti restano sul telefono"
        ) { on ->
            settings.peopleOn = on
            if (on) people.prepare()
        }
        if (settings.peopleOn) row { NewPerson(people) }
        if (settings.peopleOn) known.forEach { person ->
            button(person, "Dimentica", "Volto conosciuto") {
                people.forget(person)
                known = people.names()
            }
        }
        link("Cosa ricorda di me", "Vedi e modifica") { open(Page.MEMORY) }
        button(
            "Dimentica tutto", if (confirmWipe) "Tocca ancora per confermare" else "Cancella…",
            "Nome, appunti, momenti e diario"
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
    SettingsNote("La voce va a Google solo durante una conversazione. Di' «modalità privacy» per spegnere fotocamera e microfono.")
}

@Composable
private fun NewPerson(people: People) {
    var name by remember { mutableStateOf("") }
    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = name, onValueChange = { name = it }, singleLine = true,
            placeholder = { Text("Nome di chi è davanti alla fotocamera") }, modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Button(onClick = {
            people.meet(name)
            name = ""
        }, enabled = name.isNotBlank() && people.ready) { Text("Impara il volto") }
    }
}

@Composable
private fun MemoryPage(settings: Settings) {
    OutlinedTextField(
        value = settings.userName, onValueChange = { settings.userName = it }, singleLine = true,
        label = { Text("Il tuo nome") }, modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = settings.birthday, onValueChange = { settings.birthday = it.filter { c -> c.isDigit() || c == '-' }.take(5) },
        singleLine = true, label = { Text("Compleanno (mese-giorno, per esempio 07-21)") }, modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = settings.memory, onValueChange = { settings.memory = it }, minLines = 3,
        label = { Text("Appunti, uno per riga") }, modifier = Modifier.fillMaxWidth()
    )
    if (settings.diary.isNotBlank()) {
        OutlinedTextField(
            value = settings.diary, onValueChange = { settings.diary = it }, minLines = 3, maxLines = 12,
            label = { Text("Diario delle conversazioni, le più recenti in fondo") }, modifier = Modifier.fillMaxWidth()
        )
    }
    val moments = settings.momentList().takeLast(12)
    if (moments.isNotEmpty()) {
        SettingsNote("Momenti recenti", Ink)
        moments.forEach { SettingsNote(it) }
        TextButton(onClick = { settings.moments = "" }) { Text("Cancella i momenti") }
    }
    val waiting = settings.messageList()
    if (waiting.isNotEmpty()) {
        SettingsNote("Messaggi da consegnare", Ink)
        waiting.forEach { SettingsNote("Per ${it.to}, da ${it.from}: ${it.text}") }
        TextButton(onClick = { settings.messages = "" }) { Text("Cancella i messaggi") }
    }
}

// ---- Avanzate ----

@Composable
private fun AdvancedPage(open: (Page) -> Unit) {
    val about = listOf(
        Page.CONVERSATION to "Interruzioni, sottotitoli, microfono",
        Page.WAKE to "Parole e riconoscimento della voce",
        Page.EYES to "Stile, grandezza, alone",
        Page.BEHAVIOR to "Vivacità, gesti, sguardo",
        Page.MORE_PRIVACY to "Foto, musica, registro",
        Page.PHONE to "Chiave Gemini, accensione, blocco",
        Page.ACCESSORIES to "Collo, computer, altri Orbit",
        Page.INFO to "Versione, guida ai gesti"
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
        switch("Posso interromperlo mentre parla", settings.allowInterrupt) { settings.allowInterrupt = it }
        switch("Cerca sul web", settings.webSearch) { settings.webSearch = it }
        switch("Sottotitoli", settings.captions) { settings.captions = it }
        switch("Suggerimenti in basso sullo schermo", settings.showHints) { settings.showHints = it }
        slider(
            "Chiudi dopo un silenzio di", settings.quietTimeout, 10f..120f, "${settings.quietTimeout.roundToInt()} s"
        ) { settings.quietTimeout = it }
        // Shown as sensitivity (more = hears quieter voices); saved as the loudness that counts as talking
        slider(
            "Sensibilità del microfono", 0.52f - settings.voiceThreshold, 0.02f..0.5f,
            percent((0.5f - settings.voiceThreshold) / 0.48f), "Parla: la barra deve superare la linea bianca"
        ) { settings.voiceThreshold = 0.52f - it }
        row { Column(Modifier.padding(vertical = 10.dp)) { LevelMeter(mic, settings.voiceThreshold) } }
    }
}

@Composable
private fun WakePage(settings: Settings, wake: WakeWord, open: (Page) -> Unit) {
    SettingsGroup {
        link("Parole di attivazione", settings.wakePhrase) { open(Page.WAKE_WORDS) }
        switch("Risponde «Sì?» quando lo chiamo", settings.wakeReply) { settings.wakeReply = it }
        link(
            "Insegnagli la tua voce", if (settings.earThreshold < STANDARD_EAR_THRESHOLD) "Imparata" else "Inizia",
            "Funziona con i nomi Orbit e Orby"
        ) { open(Page.TEACH) }
    }
    if (settings.wakeWordOn) WakeWordCheck(wake)
    else SettingsNote("L'attivazione con «Orby» è spenta: accendila in «In breve».", Warn)
}

@Composable
private fun WakeWordsPage(settings: Settings, wake: WakeWord) {
    SettingsNote("Separale con una virgola. Con Orbit e Orby la risposta è più veloce; altre parole usano un riconoscimento più lento.")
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
                now - wake.lastWakeAt < 3000 -> "✓ Ti ho sentito!"
                !status.startsWith("Pronto") -> ""
                now - wake.lastSoundAt > 2000 -> "Non arriva alcun suono: il microfono è consentito?"
                wake.lastHeard.isEmpty() -> "In ascolto: prova a chiamarlo"
                else -> "Ultima cosa sentita: ${wake.lastHeard}"
            }
            delay(300)
        }
    }
    SettingsNote(status, Accent)
    SettingsNote(check)
    SettingsNote(replies)
}

// The ready-made looks (their saved names, and what people see)
private val EYE_LOOKS = listOf(
    "Holographic" to "Olografico", "Classic" to "Classico", "Neon" to "Neon", "Minimal" to "Essenziale", "Retro" to "Retrò"
)

@Composable
private fun EyesPage(settings: Settings) {
    val context = LocalContext.current
    var shared by remember { mutableStateOf("") }
    fun clipboard() = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    EyePreview(settings, Modifier.fillMaxWidth().height(84.dp).clip(RoundedCornerShape(18.dp)))
    SettingsGroup {
        choices("Aspetto", EYE_LOOKS, settings.eyeLook(), wide = true) { look ->
            val size = settings.eyeSize  // a look changes the style, not the size you chose
            settings.applyEyePreset(look)
            settings.eyeSize = size
        }
        slider("Grandezza", settings.eyeSize, 0.6f..1.3f, percent(settings.eyeSize)) { settings.eyeSize = it }
        slider("Alone luminoso", settings.glow, 0f..3f, percent(settings.glow)) { settings.glow = it }
        switch("Righe da vecchio schermo", settings.scanLines) { settings.scanLines = it }
        // A look is a line of text to swap with other Orbit owners
        button("Condividi il tuo stile", "Copia", shared.ifEmpty { "Una riga di testo da incollare dove vuoi" }) {
            clipboard().setPrimaryClip(ClipData.newPlainText("Orbit eyes", settings.eyeLookCode()))
            shared = "Copiato"
        }
        button("Usa lo stile di un altro", "Incolla") {
            val pasted = clipboard().primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
            shared = if (settings.applyEyeLookCode(pasted)) "✓ Stile applicato" else "Non è uno stile: inizia con ORBIT-EYES:"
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
        slider("Vivacità", settings.liveliness, 0f..1f, percent(settings.liveliness), "Quanto si muove da solo") {
            settings.liveliness = it
            settings.habits = it >= 0.08f
        }
        switch(
            "Reagisce a sorrisi, carezze e gesti", settings.reactsToYou,
            if (settings.gesturesOn) gestureStatus else "Al primo uso scarica un modello di 8 MB"
        ) {
            settings.reactsToYou = it
            if (it) gestures.prepare()
        }
        slider(
            "Quanto ti segue con lo sguardo", settings.gaze, 0.4f..1.6f, percent(settings.gaze)
        ) { settings.gaze = it }
        switch("Inverti destra e sinistra", settings.flipX, "Se gli occhi vanno dalla parte sbagliata") { settings.flipX = it }
        switch(
            "Ti consiglia pause e riposo", settings.nudges, "Parla da solo dopo due ore alla scrivania o a tarda sera"
        ) { settings.nudges = it }
        link("Un suo hobby", if (settings.innerLifeOn) settings.hobby.ifBlank { "Acceso" } else "Spento") { open(Page.HOBBY) }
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
            "Studia un hobby", settings.innerLifeOn, "Ogni giorno una piccola ricerca con Gemini, e un diario di ciò che impara"
        ) { settings.innerLifeOn = it }
        if (settings.innerLifeOn) button("Studia adesso", "Avvia", status) { life.doHomework() }
    }
    if (settings.innerLifeOn) {
        OutlinedTextField(
            value = settings.hobby, onValueChange = { settings.hobby = it }, singleLine = true,
            label = { Text("Hobby (vuoto: lo sceglie da solo)") }, modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = settings.journal, onValueChange = { settings.journal = it }, minLines = 4,
            label = { Text("Diario, il più recente in fondo") }, modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun MorePrivacyPage(settings: Settings, player: MusicControl, open: (Page) -> Unit) {
    SettingsGroup {
        switch(
            "Una foto al giorno quando arrivo", settings.noticeThings,
            if (settings.vision && settings.greet) "La invia a Gemini per notare qualcosa di nuovo"
            else "Serve anche «Saluta quando arrivo» e «Può guardare»"
        ) { settings.noticeThings = it }
        switch(
            "Si collega appena inizi a parlare", settings.connectEarly,
            "Risponde prima; finché non dici il suo nome non invia nulla"
        ) { settings.connectEarly = it }
        switch("Ricorda la musica ascoltata", settings.musicMemory, "Resta sul telefono") { settings.musicMemory = it }
        if (settings.musicLog.isNotBlank()) button("Musica già ricordata", "Dimentica") { player.forget() }
        switch(
            "Registro dettagliato delle conversazioni", settings.convoLogOn,
            "Le ultime ${ConvoLog.KEEP}, solo sul telefono: utile per capire gli errori"
        ) {
            settings.convoLogOn = it
            ConvoLog.enabled = it
            if (!it) ConvoLog.clear()
        }
        if (settings.convoLogOn) link("Conversazioni recenti", "Apri") { open(Page.LOG) }
    }
}

@Composable
private fun LogPage(settings: Settings) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf(ConvoLog.recent()) }
    var copiedAt by remember { mutableLongStateOf(0L) }
    if (shown.isEmpty()) {
        SettingsNote("Ancora nulla. Parla con ${settings.companionName.ifBlank { "Orbit-ino" }} e la conversazione compare qui.")
        return
    }
    shown.forEach { convo ->
        Text(ConvoLog.asText(convo), color = Ink, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
        TextButton(onClick = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Orbit conversation", ConvoLog.asText(convo)))
            copiedAt = convo.startedAt
        }) { Text(if (copiedAt == convo.startedAt) "Copiata" else "Copia questa conversazione") }
    }
    TextButton(onClick = {
        ConvoLog.clear()
        shown = emptyList()
    }) { Text("Cancella il registro") }
}

@Composable
private fun PhonePage(parts: SettingsParts, open: (Page) -> Unit) {
    val settings = parts.settings
    SettingsGroup { link("Chiave Gemini", if (parts.gemini.hasKey()) "Inserita" else "Da inserire") { open(Page.KEY) } }
    ApplianceSettings(settings) {
        switch("Telefono appeso capovolto", settings.glados, "Gira schermo, fotocamere e collo") { settings.glados = it }
    }
}

@Composable
private fun KeyPage(settings: Settings, gemini: GeminiLive) {
    SettingsNote("Orbit-ino parla con Gemini di Google. La chiave è gratuita: ottienila, copiala, incollala qui e verificala.")
    KeySetup(settings, gemini)
}

@Composable
private fun AccessoriesPage(parts: SettingsParts, open: (Page) -> Unit) {
    val settings = parts.settings
    SettingsGroup {
        link("Collo motorizzato", if (settings.neckOn) parts.neck.link.status.substringBefore(" · ") else "Spento") { open(Page.NECK) }
        link("Computer", if (settings.deskOn) settings.deskName.ifBlank { "Acceso" } else "Non collegato") { open(Page.COMPUTER) }
        link("Altri Orbit in casa", onOff(settings.peersOn)) { open(Page.PEERS) }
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
                "Si è chiuso per un errore", if (crashCopied) "Copiato" else "Copia il rapporto",
                "Dice solo dove si è fermato il codice, niente di personale"
            ) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Orbit crash report", report))
                crashCopied = true
            }
            button("Rapporto letto", "Elimina") {
                CrashReport.clear(context.filesDir)
                crash = null
            }
        }
        row { UpdateRow(settings) }
        switch(
            "Avvisami degli aggiornamenti", settings.updateCheck, "Una volta al giorno chiede a GitHub l'ultima versione"
        ) { settings.updateCheck = it }
        link("Guida ai gesti e ai comandi", "Apri") { open(Page.GUIDE) }
        button("Primo risveglio", "Rivedi", friendship(settings)) { parts.onHatch() }
    }
    SettingsNote("Da Orbit di Mike Warren (dinosaurmike) e collaboratori, licenza MIT · github.com/dinosaurmike/Orbit")
}

private fun friendship(settings: Settings): String {
    val days = settings.daysKnown() ?: return "Non vi siete ancora conosciuti"
    return if (days == 1L) "Vi conoscete da un giorno" else "Vi conoscete da $days giorni"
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
            status = "Consenti a Orbit-ino di installare app, poi tocca di nuovo Installa"
            context.startActivity(Updates.installSettingsIntent(context))
        }
    }

    fun check() {
        val known = newer
        busy = true
        status = "Controllo in corso…"
        thread(name = "update-check-now") {
            val result = updates.checkNow()
            status = when (result) {
                is Updates.CheckResult.Available ->
                    if (result.version == known) "Ho ricontrollato: è l'ultima uscita. Hai la ${BuildConfig.VERSION_NAME}" else ""
                is Updates.CheckResult.UpToDate -> "È la più recente"
                is Updates.CheckResult.Failed -> "Controllo non riuscito: ${result.message}"
            }
            busy = false
        }
    }

    fun download() {
        busy = true
        status = "Scarico…"
        thread(name = "update-download") {
            try {
                val newest = updates.newest()
                if (newest == null) {
                    status = "È la più recente"
                    return@thread
                }
                check(newest.apkUrl.isNotBlank()) { "La versione ${newest.version} non ha ancora un file da installare" }
                val file = updates.downloadApk(context, newest.apkUrl, newest.version) { done ->
                    status = if (done >= 0) "Scarico… $done%" else "Scarico…"
                }
                apk = newest.version to file
                status = "Scaricata"
                install(file)
            } catch (e: Exception) {
                status = e.message ?: "Scaricamento non riuscito"
            } finally {
                busy = false
            }
        }
    }

    Row(Modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(
                if (newer == null) "Versione ${BuildConfig.VERSION_NAME}" else "Versione $newer disponibile",
                fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink
            )
            val about = status.ifEmpty { if (newer != null) "Hai la ${BuildConfig.VERSION_NAME}; impostazioni e memoria restano" else "" }
            if (about.isNotEmpty()) Text(about, fontSize = 14.sp, color = Muted, lineHeight = 19.sp)
        }
        // Only if it's still the newest: checking again may have found a later one
        val ready = apk?.takeIf { it.first == newer }?.second
        // Knowing about one new version mustn't stop you from looking for a later one
        if (newer != null) {
            TextButton(enabled = !busy, onClick = { check() }, modifier = Modifier.padding(end = 8.dp)) {
                Text("Ricontrolla", fontSize = 16.sp)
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
                    newer == null -> "Controlla ora"
                    ready?.exists() == true -> "Installa"
                    else -> "Scarica e installa"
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
        "Sugli occhi", listOf(
            "Un tocco" to "Inizia o chiude una conversazione",
            "Doppio tocco" to "Riposo o risveglio",
            "Tieni premuto" to "Apre queste impostazioni",
            "Accarezza gli occhi" to "Fa le fusa",
            "Un dito sulle labbra" to "Fa silenzio (con i gesti accesi)"
        )
    )
    part(
        "Durante una conversazione", listOf(
            "«Timer di 5 minuti» · «Ricordami tra 20 minuti di…»" to "Suona alla scadenza",
            "«Buonanotte»" to "Dorme a microfono spento e si sveglia quando ti vede",
            "«Modalità privacy»" to "Fotocamera e microfono spenti fino al doppio tocco",
            "«Basta così»" to "Smette di ascoltare",
            "«Più forte» · «Più piano»" to "Cambia il volume",
            "«Cosa ho in mano?»" to "Scatta una foto e ti risponde",
            "«Lei è Sara»" to "Impara il volto, se riconosce le persone di casa",
            "«Metti un po' di jazz»" to "Radio, suoni o la tua app per la musica"
        )
    )
    part(
        "Privacy", listOf(
            "Volti e gesti" to "Riconosciuti sul telefono: il video non viene mai inviato",
            "Voce" to "Va a Gemini di Google solo durante una conversazione",
            "Foto" to "Una alla volta, quando lo chiedi (o una al giorno, se l'hai acceso in Privacy avanzata)",
            "Memoria" to "Resta sul telefono e viene inviata a Gemini all'inizio di ogni conversazione"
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
        "Di' «$word» $TRAINING_TAKES volte, con una pausa tra l'una e l'altra: $name impara come suona la tua voce. " +
            "Le registrazioni restano sul telefono." + if (custom) " Ora è regolato sulla tua voce." else ""
    )
    if (!settings.wakeWordOn) {
        SettingsNote("Prima accendi l'attivazione con «Orby» in «In breve».", Warn)
        return
    }
    if (training != null) {
        SettingsNote(
            when {
                !ready -> "Un momento…"
                takes == 0 -> "Dillo adesso"
                else -> "$takes di $TRAINING_TAKES · l'ultima: sicuro al ${(last * 100).toInt()}%"
            }, Accent
        )
        OutlinedButton(onClick = {
            wake.stopTraining()
            training = null
        }) { Text("Interrompi") }
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            result = ""
            settings.fastWake = true  // it's the fast recognizer that learns
            wake.prepare()
            training = wake.startTraining()
            if (training == null) result = "Non riesco a iniziare: il riconoscimento veloce non è pronto."
        }) { Text(if (custom) "Ricomincia" else "Inizia") }
        if (custom) {
            OutlinedButton(onClick = {
                settings.earThreshold = STANDARD_EAR_THRESHOLD
                result = "Tornato alla regolazione normale."
            }) { Text("Azzera") }
        }
        if (hasRecordings) {
            TextButton(onClick = {
                wake.myVoiceFolder.deleteRecursively()
                hasRecordings = false
            }) { Text("Cancella le registrazioni") }
        }
    }
    SettingsNote(result, Accent)
}
