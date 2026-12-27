package com.example.companion2

import androidx.core.content.edit
import android.annotation.SuppressLint
import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import java.time.LocalDate
import kotlin.concurrent.thread
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.system.exitProcess
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    private val tracker = FaceTracker()
    private val mic = Microphone()
    private lateinit var settings: Settings
    private lateinit var gemini: GeminiLive
    private lateinit var wake: WakeWord
    private lateinit var life: InnerLife
    private lateinit var neck: Neck
    private lateinit var heat: HeatWatch
    private lateinit var sounds: Sounds
    private lateinit var weather: Weather
    private lateinit var desk: DeskLink
    private lateinit var peers: OrbitPeers
    private lateinit var screenFinder: ScreenFinder
    private lateinit var gestures: Gestures
    private lateinit var people: People
    private lateinit var calendar: DayCalendar
    private lateinit var cameras: Cameras
    private lateinit var visits: Visits
    private val sleep = Sleep()              // whether it's asleep, and why
    private val screen = PhoneScreen(this)
    private val music = MusicSense()
    // Quick spoken replies to its name ("Yes?"), recorded once in Orbit's voice
    private val replies by lazy { VoiceSamples(applicationContext) }
    @Volatile private var lastPerkAt = 0L  // when the eyes last perked up at what might be its name
    private var quietSince = 0L             // when it last went quiet (for noticing you start talking)
    private lateinit var player: MusicControl  // plays and controls your music
    private var lastSongReaction = 0L
    private var wasConversing = false
    private var unsureCall = false  // opened by what was only maybe its name, over music
    private var maybeCalledAt = 0L  // when it last heard what might be its name (music dips)
    // Whether the phone can reach the internet (for the "offline" sign)
    @Volatile private var online = true
    private var settingsStart: Page? = null  // the page settings open on (null = the usual one)
    private var showSettings by mutableStateOf(false)
    private var showWelcome by mutableStateOf(false)  // the first-time setup
    private val wakeConversation = WakeConversationGate()
    private var activityStarted = false
    private var activityResumed = false
    private var screenReceiverRegistered = false
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    if (activityStarted) {
                        wakeConversation.screenOff(canArmWakeConversation())
                        mic.stop()
                        gemini.stop()
                    }
                }
                Intent.ACTION_SCREEN_ON -> {
                    wakeConversation.screenOn(SystemClock.elapsedRealtime())
                    if (activityResumed && !sleep.asleep && allowed(Manifest.permission.RECORD_AUDIO)) mic.start()
                    maybeStartWakeConversation()
                }
            }
        }
    }

    // News from coding agents on the computer (through Orbit Desk)
    private lateinit var agents: AgentBridge
    private val updates by lazy { Updates(settings, BuildConfig.VERSION_NAME) }
    private var lastAgentSpeech = 0L

    // Dozing: awake, but nobody has been around for a while and no conversation is open
    private fun dozing() = !sleep.asleep && !gemini.active && !settings.keepTimerVisible(System.currentTimeMillis()) &&
        System.currentTimeMillis() - tracker.lastAround > settings.dozeAfter * 60_000

    // What the cameras ask, and what happens when they see something
    private val sight = object : CameraHost {
        override fun resting() = dozing() || heat.level >= 1
        override fun dozing() = this@MainActivity.dozing()
        override fun present(awayFor: Long) = visits.present(awayFor)
        override fun cameBack() = wakeUp()
        override fun gesture(gesture: String) = onGesture(gesture)
        override fun covered() {
            if (player.playing || gemini.active) quietNow(if (player.playing) tr("Shh… musica in pausa") else tr("Shh…"))
        }
    }

    // Asks for camera and microphone permission, then starts whatever was allowed
    private val askForPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            if (sleep.asleep) return@registerForActivityResult
            if (results[Manifest.permission.CAMERA] == true) cameras.start()
            if (results[Manifest.permission.RECORD_AUDIO] == true) mic.start()
        }

    private fun allowed(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // First of all, so even a crash while starting up is kept (the settings show it)
        comeBackAfterCrashes()


        // Use the whole screen, including beside the camera hole, with no dark strip
        // behind the navigation bar area
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        // and no see-through dark band where the status bar would be
        if (Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        screen.hideSystemBars()

        settings = Settings(this)
        applyScreenAwake()
        // GLaDOS mode: hanging upside down, so the screen turns over (before anything is drawn;
        // needs the settings, so it comes right after them)
        screen.hang(settings.glados)
        // The detailed log of recent conversations (Settings → Avanzate → Privacy avanzata), kept on the phone
        ConvoLog.init(filesDir)
        ConvoLog.enabled = settings.convoLogOn
        // Test builds may fall back to your own key from local.properties; published builds never do
        gemini = GeminiLive(
            settings,
            if (BuildConfig.DEBUG) BuildConfig.GEMINI_API_KEY else "",
            getSystemService(AudioManager::class.java)
        )

        // Watches the phone's temperature (checked below)
        heat = HeatWatch(this)
        // Already know each other from before this update: no first wake-up, count from today
        if (!settings.hatched && (settings.userName.isNotBlank() || settings.memoryNotes().isNotEmpty())) {
            settings.hatched = true
            if (settings.firstMet.isBlank()) settings.firstMet = LocalDate.now().toString()
        }
        // Met before the welcome setup existed (on an earlier day): no need to see it
        if (settings.hatched && settings.firstMet.isNotBlank() && settings.firstMet != LocalDate.now().toString()) {
            settings.setupDone = true
        }

        // Its little sounds (made in code), and the weather for the eyes
        sounds = Sounds(settings)
        weather = Weather(settings)
        // Orbit Desk on your computer, so it can look at your screen when you ask
        desk = DeskLink(settings)
        gemini.desk = desk
        // News from coding agents and scripts on the computer, through Orbit Desk
        agents = AgentBridge(settings, desk, ::agentStatus) { news -> runOnUiThread { onAgentNews(news) } }
        agents.start()
        // Nearby Orbies on the same Wi-Fi (discovery + short turn-taking banter)
        peers = OrbitPeers(
            settings = settings,
            replies = replies,
            geminiKey = { gemini.key() },
            seesPerson = { personHere() },
            isBusy = { sleep.asleep || gemini.active || showSettings },
            onSpeakStart = { expr -> runOnUiThread { gemini.showExpression(expr, 2000) } }
        )
        peers.start()
        gemini.onPeerChat = { topic ->
            val msg = peers.chatWith(topic = topic)
            if (msg.startsWith("Started")) afterSpeaking { gemini.stop() }
            msg
        }

        // Its own life: a little homework on its hobby once a day (checked below)
        life = InnerLife(settings) { gemini.key() }

        // The neck (pan/tilt stand over Bluetooth). Its moves are worked out even with no neck
        // connected, so they can be watched on the Neck tab.
        neck = Neck(settings, tracker, gemini, NeckLink(this, settings))
        if (settings.neckOn && neck.link.hasPermission()) neck.link.start()

        // Keep track of the internet connection, so it can say plainly when it's offline
        watchInternet()

        // Hand gestures, knowing who's who, and the phone's calendar (all on the phone)
        gestures = Gestures(this, settings)
        if (settings.gesturesOn) gestures.prepare()
        people = People(this, settings)
        if (settings.peopleOn) people.prepare()
        people.onMet = { name, _ ->
            runOnUiThread {
                settings.addMoment("Met $name")
                gemini.showExpression("happy")
                if (!gemini.tell("(You've now learned $name's face, so you'll know them next time. Say so in a few happy words.)")) {
                    gemini.status = tr("Piacere di conoscerti, {1}!", name)
                }
            }
        }
        calendar = DayCalendar(this, settings)
        // What it sees, and what it does by itself about it
        visits = Visits(
            settings, gemini, tracker, sleep, people, calendar, weather, sounds, music,
            lifecycleScope, online = { online }, dozing = { dozing() }
        )
        cameras = Cameras(this, settings, tracker, sleep, gestures, people, sight)
        screenFinder = ScreenFinder(settings, neck, gemini) { deliver -> cameras.snapBack(1280f, deliver) }
        // Who's here and what's on today, for the conversation
        gemini.extraContext = { visits.aboutPeopleAndDay() + aboutMusic() }

        // Music: what's playing in your music apps, and controls
        player = MusicControl(this, settings)
        player.start()
        player.onSongChanged = { title, artist -> runOnUiThread { songChanged(title, artist) } }
        gemini.musicPlayer = player
        gemini.musicWaiting = { player.held }
        gemini.onStopMusic = { player.controlSoon("pause") }
        gemini.onMusicStarted = { runOnUiThread { endAfterReply() } }
        // The voice direction test records in stereo, so the usual microphone pauses meanwhile
        neck.voice.onStart = { mic.stop() }
        neck.voice.onStop = { if (!sleep.asleep && allowed(Manifest.permission.RECORD_AUDIO)) mic.start() }
        // Weather in words when asked (and in the eyes while it says it); its town is remembered
        gemini.forecasts = weather
        lifecycleScope.launch {
            var last = System.nanoTime()
            while (true) {
                // Done fine-tuning where the screen is (the conversation ended): back to normal
                if (neck.manualAim != null && !gemini.active && !screenFinder.busy && !showSettings) {
                    neck.manualAim = null
                }
                val now = System.nanoTime()
                neck.step(((now - last) / 1_000_000_000f).coerceAtMost(0.2f))
                last = now
                delay(33)
            }
        }

        // Wake word: saying the phrase starts a conversation, like a tap
        wake = WakeWord(this, settings)
        // The start of its name, maybe: drop the music right away so it can hear the rest
        // (it comes back after 3 seconds if that wasn't its name)
        wake.onMaybe = {
            // Sounds like its name: connect early (not facing it, the voice onset didn't count)
            if (!sleep.asleep && !gemini.active && gemini.hasKey()) gemini.prewarm()
            runOnUiThread {
                if (player.playing && !gemini.active) {
                    maybeCalledAt = System.currentTimeMillis()
                    player.duck()
                }
                // ...and the eyes perk up already, like a dog's ears (if it wasn't its name, the
                // perk just fades). At most every 3 seconds, so a chatty room doesn't twitch it.
                val now = System.currentTimeMillis()
                if (!showSettings && !sleep.asleep && !gemini.active && now - lastPerkAt > 3000) {
                    lastPerkAt = now
                    gemini.showExpression("perk", 900)
                }
            }
        }
        wake.musicOn = { player.playing }
        wake.onHeard = { sure ->
            runOnUiThread {
                // In settings it just shows it heard you (so you can test it there)
                if (!showSettings && !sleep.asleep && !gemini.active && gemini.hasKey()) {
                    tracker.touched()
                    sounds.hushedUntil = 0L  // calling it by name ends a "shh"
                    // The eyes stay calm while it connects, then glide into listening as one smooth
                    // movement (see GeminiLive.listeningGlide): no flash on top of it, which made
                    // two animations fight and the eyes stutter
                    val percent = (wake.likeness() * 100).toInt()
                    unsureCall = !sure
                    holdMusic(if (sure) tr("Mi hai chiamato: sicuro al {1}%", percent) else tr("Forse mi hai chiamato: sicuro al {1}%", percent))
                    // Starts listening straight away: whatever you say next is kept and passed on as
                    // soon as it's connected ("Orby, what time is it?" in one go)
                    val now = System.currentTimeMillis()
                    sounds.repliedAt = now + 2000  // no "listening" chime over you as it connects
                    if (settings.wakeReply) replies.prepareReplies(gemini.key(), settings.voice)
                    gemini.start(fromWakeWord = true, fastEar = wake.fastEarActive)
                    // It only says "Yes?" if you pause after its name (see checkReply)
                    replyLoud = 0
                    // (nor when it isn't sure it was called)
                    replyWantedAt = if (settings.wakeReply && sure) now else 0L
                }
            }
        }
        if (settings.wakeWordOn) wake.prepare()
        // Record the quick replies ("Yes?") in Orbit's voice, if they aren't on the phone yet
        if (settings.wakeWordOn && settings.wakeReply) replies.prepareReplies(gemini.key(), settings.voice)

        // "What am I holding?": hand the next camera frame to Gemini as a photo.
        // If no frame comes (the camera is off), give up after 3 seconds.
        // Screen photos with the back camera (null on phones without one: then the front camera)
        gemini.onScreenPhoto = { deliver ->
            if (settings.screenSpotBack) cameras.snapBack(2048f, deliver) else gemini.onLook?.invoke(true, deliver) ?: deliver(null)
        }
        gemini.onLook = { sharp, deliver -> cameras.lookPhoto(if (sharp) 1600f else 768f, deliver) }

        // Things you can ask for out loud ("goodnight", "that's all", "louder"…)
        gemini.onCommand = { name, args -> runOnUiThread { voiceCommand(name, args) } }

        if (allowed(Manifest.permission.CAMERA)) cameras.start()
        val missing = listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            .filterNot { allowed(it) }
        if (missing.isNotEmpty()) askForPermissions.launch(missing.toTypedArray())

        // Your voice goes to Gemini whenever a conversation is open
        mic.onSound = alarmAware@{ sound, level ->
            // Only while it rings (it would hear itself): afterwards it must listen again by itself
            if (AlarmRingingService.ringing) return@alarmAware
            gemini.sendSound(sound, level)
            CallTrace.sound(level)
            // Just woken by its name: say "Yes?" only if you pause
            if (replyWantedAt != 0L) checkReply(level)
            // Between conversations, listen (on the phone only) for the wake phrase
            if (settings.wakeWordOn && !gemini.active && !sleep.asleep) wake.listen(sound)
            // ...and if you start talking while facing it, the eyes perk up straight away: before
            // the wake word is recognised (which takes a moment), so calling its name feels instant
            if (settings.wakeWordOn && !gemini.active && !sleep.asleep) noticeVoice(level)
            // ...and for music, to bob along to
            if (settings.musicOn && !gemini.active && !sleep.asleep) music.listen(sound)
        }

        // Every 30 seconds: has night started or ended, and is today's homework due?
        // (Homework waits until no conversation is open, and until the phone isn't warm.)
        lifecycleScope.launch {
            while (true) {
                follow(sleep.night(settings.isNight(), settings.nightSleep))
                if (!gemini.active && heat.level == 0 && life.homeworkDue()) life.doHomework()
                visits.checkNudges()
                visits.checkCalendar()
                // Quick replies ("Yes?"): record them as soon as the wake word is on (cheap once done)
                if (settings.wakeWordOn && settings.wakeReply && !gemini.active) {
                    replies.prepareReplies(gemini.key(), settings.voice)
                }
                visits.maybeDaydream()
                // Is there a newer Orbit? (once a day, on its own thread)
                if (settings.updateCheck && System.currentTimeMillis() - settings.lastUpdateCheck > 24 * 3_600_000L) {
                    thread(name = "update-check") { updates.checkIfDue() }
                }
                delay(30_000)
            }
        }

        // Every 10 seconds: is the phone too warm?
        lifecycleScope.launch {
            while (true) {
                heat.check()
                follow(sleep.heat(heat.level))
                delay(10_000)
            }
        }

        // Every second: refresh interactive companion behavior (alarms are delivered by Android).
        lifecycleScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                if (activityResumed) ReminderAlarms.deliverIfLate(this@MainActivity)
                AlarmRingingService.expireMissed(gemini.active)
                // Someone with messages waiting is in front of it: pass them on
                visits.deliverMessages(now)
                // News from agents on the computer, kept until you're back at your desk
                deliverAgentNews()
                // Music: the sleep timer, and quieter only while a conversation is open
                player.tick(now)
                // Dozing for a while with nobody around: it really falls asleep (z's); seeing
                // you or a tap wakes it as usual
                if (settings.sleepAfterDoze > 0f && dozing() &&
                    now - tracker.lastAround > ((settings.dozeAfter + settings.sleepAfterDoze) * 60_000).toLong()
                ) {
                    goToSleep()
                }
                // Conversations that start in other ways (a greeting, a reminder) pause it too, but not
                // music that they ask for during one
                val conversing = gemini.active
                if (conversing && !wasConversing) player.holdForTalk()
                if (!conversing) player.releaseAfterTalk()
                if (wasConversing && !conversing && unsureCall) {
                    unsureCall = false
                    if (gemini.heardThem) wake.musicBar.itWasThem() else wake.musicBar.nobodySpoke(now)
                }
                wasConversing = conversing
                if (gemini.active || AlarmRingingService.ringing) player.duck() else if (now - maybeCalledAt > 3000) player.unduck()
                // GLaDOS mode switched on or off: turn the screen over, then the cameras
                screen.hang(settings.glados)
                cameras.restartIfTurned()
                applyScreenAwake()
                delay(1000)
            }
        }
        // Looking down at the desk only really works with a neck to tilt the camera
        gemini.canLookDown = { settings.neckOn && neck.link.connected }
        // "Can you see me?": answered from face tracking, never guessed
        gemini.presence = { neck.whereAreThey() }
        gemini.seesThem = { tracker.seesFace() }
        // Turning to look at the computer screen needs the neck and a saved screen spot
        gemini.screenProblem = {
            when {
                !settings.neckOn || !neck.link.connected -> "your neck isn't connected, so you can't turn to the screen"
                !settings.screenSpotSet -> "you don't know where their screen is yet; offer to " +
                    "look for it (find_screen)"
                else -> null
            }
        }

        setContent {
            // A short orbit animation plays first, then the eyes appear
            var intro by remember { mutableStateOf(true) }
            if (intro) {
                LaunchedEffect(Unit) { sounds.play(Sound.WHOOSH, 0.5f) }  // subtle
                Intro(settings) {
                    intro = false
                    when {
                        !settings.hatched -> hatch()  // the very first time: it wakes up and meets you
                        !settings.setupDone -> showWelcome = true  // setup was interrupted: carry on
                    }
                }
            } else {
                // The phone's Back gesture also returns from settings to the eyes
                BackHandler(enabled = showSettings) { closeSettings() }
                BackHandler(enabled = showWelcome) { finishWelcome() }

                if (showWelcome) {
                    Welcome(settings, gemini) { finishWelcome() }
                } else if (showSettings) {
                    val parts = remember {
                        SettingsParts(
                            settings, mic, gemini, wake, life, neck, heat, weather, desk, peers,
                            gestures, people, calendar, player,
                            onHatch = {
                                closeSettings()
                                hatch(replay = true)
                            },
                            onFindScreen = {
                                closeSettings()
                                findScreen()
                            }
                        )
                    }
                    SettingsScreen(parts, settingsStart, onClose = { closeSettings() })
                } else {
                    Face(
                        tracker, mic, gemini, settings, neck, sounds, weather,
                        isAsleep = { sleep.asleep },
                        isPrivate = { sleep.privacy },
                        isDozing = { dozing() },
                        isNight = { settings.isNight() && !settings.nightSleep },
                        music = music,
                        player = player,
                        isWarm = { heat.level >= 1 },
                        isOffline = { !online },
                        onTap = {
                            val wasDozing = dozing()
                            tracker.touched()
                            sounds.hushedUntil = 0L  // a tap ends a "shh"
                            when {
                                wasDozing -> {}  // the first tap just wakes it from dozing
                                sleep.asleep -> {}
                                // Music on, and nothing to talk to: a tap still stops it
                                player.playing && (!gemini.hasKey() || !online) -> quietNow(tr("Musica in pausa"))
                                !gemini.hasKey() -> { showSettings = true }  // needs a key first
                                gemini.active -> gemini.stop()
                                !online -> {  // nothing to talk to: say so plainly
                                    gemini.status = tr("Offline · niente internet")
                                    sounds.play(Sound.END, 0.4f)
                                }
                                // (with music on: it goes quiet at once and listens. The panel's Pausa
                                // keeps it quiet; otherwise it carries on after the conversation)
                                else -> {
                                    if (player.playing) player.showPanel()
                                    unsureCall = false
                                    holdMusic(tr("Mi hai toccato"))
                                    gemini.start()
                                }
                            }
                        },
                        onDoubleTap = {
                            tracker.touched()
                            if (sleep.asleep) wakeUp() else goToSleep()
                        },
                        onLongPress = {
                            tracker.touched()
                            gemini.stop()
                            showSettings = true
                        },
                        onMusicAccess = {
                            settingsStart = Page.MUSIC_APPS
                            showSettings = true
                        },
                        onSwipe = { direction -> swiped(direction) }
                    )
                }
            }
            val alarmLabels = AlarmRingingService.labels
            if (alarmLabels.isNotEmpty()) {
                LaunchedEffect(Unit) {
                    gemini.stop()
                    applyScreenAwake()
                }
                AlarmWindow(alarmLabels, AlarmRingingService.ringing) { AlarmRingingService.acknowledge(this@MainActivity) }
            }
        }
    }

    private fun voiceCommand(name: String, args: JSONObject) {
        when (name) {
            "go_to_sleep" -> afterSpeaking { if (!sleep.asleep) goToSleep() }
            "privacy_mode" -> afterSpeaking { goToSleep(private = true) }
            "find_screen" -> findScreen()
            "start_focus" -> startFocus(args.optDouble("minutes", 25.0))
            "stop_focus" -> stopFocus()
            "meet_person" -> meetPerson(args.optString("name"))
            "aim_screen" -> aimScreen(args)
            "turn_head" -> neck.turn(args.optString("direction"), args.optString("amount", "more"))
            "save_screen_spot" -> {
                neck.manualAim = null  // the spot is saved as it moves; just let go
                gemini.showExpression("happy")
            }
            "end_conversation" -> afterSpeaking { gemini.stop() }
            "change_volume" -> changeVolume(louder = args.optString("direction") != "down")
        }
    }

    // Looks around for the computer screen, then (in conversation) asks you to fine-tune it
    private fun findScreen() {
        if (screenFinder.busy) return
        sounds.play(Sound.TWINKLE, 0.4f)
        screenFinder.find { problem ->
            runOnUiThread {
                val message = if (problem == null) SCREEN_FOUND else screenNotFound(problem)
                if (problem == null) gemini.showExpression("happy")
                when {
                    gemini.tell(message) -> {}
                    gemini.hasKey() -> gemini.start(greet = message)
                    else -> gemini.status = problem ?: tr("Schermo trovato")
                }
            }
        }
    }

    // "A bit left", "more up"…: nudge the head and keep the new spot
    private fun aimScreen(args: JSONObject) {
        val (pan, tilt) = neck.manualAim ?: (settings.screenPan to settings.screenTilt)
        val step = if (args.optString("amount") == "more") 10f else 4f
        // With the back camera, they steer where the BACK of the head points: the face turns
        // the opposite way
        val flip = if (settings.screenSpotBack) -1f else 1f
        val (dPan, dTilt) = when (args.optString("direction")) {
            "left" -> -step * flip to 0f
            "right" -> step * flip to 0f
            "up" -> 0f to -step * 0.7f * flip
            "down" -> 0f to step * 0.7f * flip
            else -> 0f to 0f
        }
        val aim = (pan + dPan).coerceIn(-settings.panRange, settings.panRange) to
            (tilt + dTilt).coerceIn(-settings.tiltUp, settings.tiltDown)
        neck.manualAim = aim
        settings.screenPan = aim.first
        settings.screenTilt = aim.second
        settings.screenSpotSet = true
    }

    // Lets Orbit finish its goodnight or goodbye before acting (gives up after 8 seconds)
    private fun afterSpeaking(action: () -> Unit) {
        lifecycleScope.launch {
            delay(800)  // its last words may not have started playing yet
            val giveUpAt = System.currentTimeMillis() + 8000
            while (gemini.speaking() && System.currentTimeMillis() < giveUpAt) delay(200)
            action()
        }
    }

    // Two steps louder or quieter, for both call-style and normal playback
    private fun changeVolume(louder: Boolean) {
        val audio = getSystemService(AudioManager::class.java)
        val direction = if (louder) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        for (stream in listOf(AudioManager.STREAM_VOICE_CALL, AudioManager.STREAM_MUSIC)) {
            repeat(2) { audio.adjustStreamVolume(stream, direction, 0) }
        }
    }

    // The welcome setup is done (or skipped): back to the eyes, and say hello if it can talk
    private fun finishWelcome() {
        showWelcome = false
        settings.setupDone = true
        tracker.touched()
        screen.hideSystemBars()
        if (gemini.hasKey()) {
            gemini.status = TAP_HINT
        } else {
            gemini.status = tr("Tieni premuto per inserire la chiave API.")
        }
    }

    // Appliance mode: if Orbit ever crashes, open it again (but not over and over: if it
    // crashes again within a minute, let it stop so the problem can be seen)
    private fun comeBackAfterCrashes() {
        val usual = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            Log.e("Orbit", "Crashed", error)
            CrashReport.save(filesDir, error, BuildConfig.VERSION_NAME)
            val crashes = getSharedPreferences("orbit_crashes", MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val previous = crashes.getLong("last", 0L)
            saveCrashTime(crashes, now)
            // Starts again by itself (once a minute at most), unless it crashed while starting
            if (::settings.isInitialized && settings.comeBack && now - previous > 60_000) {
                try {
                    startActivity(
                        Intent(this, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    )
                } catch (_: Exception) {
                }
                Process.killProcess(Process.myPid())
                exitProcess(10)
            } else {
                usual?.uncaughtException(thread, error)
            }
        }
    }

    // Appliance mode: keep Orbit pinned on screen (Android's "pin app"), if switched on.
    // Android shows an "App pinned" message each time an app pins itself, so: only if it isn't
    // pinned already, only once the intro is over and nothing's open on top, and never in test
    // builds run from Android Studio (they relaunch all the time). The switch in settings
    // still pins straight away when you turn it on.
    private var pinLater: kotlinx.coroutines.Job? = null

    private fun pinIfWanted() {
        if (!settings.pinned || BuildConfig.DEBUG) return
        pinLater?.cancel()
        pinLater = lifecycleScope.launch {
            delay(6000)
            val pinning = getSystemService(android.app.ActivityManager::class.java)?.lockTaskModeState
            if (pinning != android.app.ActivityManager.LOCK_TASK_MODE_NONE) return@launch
            if (showSettings || showWelcome) return@launch
            try {
                startLockTask()
            } catch (e: Exception) {
                Log.w("Orbit", "Couldn't pin Orbit", e)
            }
        }
    }

    private fun closeSettings() {
        tracker.touched()
        showSettings = false
        settingsStart = null
        screen.hideSystemBars()  // the keyboard in settings can bring the system bars back
    }

    // Android sometimes brings the bars back (after a pop-up or the keyboard); hide them again
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            screen.hideSystemBars()
            maybeStartWakeConversation()
        }
    }

    // The night schedule and the phone's temperature can put it to sleep and wake it: see Sleep
    private fun follow(change: Sleep.Change) {
        when (change) {
            Sleep.Change.SLEEP -> goToSleep()
            Sleep.Change.PRIVATE_SLEEP -> goToSleep(private = true)
            Sleep.Change.WAKE -> wakeUp()
            Sleep.Change.NONE -> {}
        }
    }

    // Sleep: eyes shut, microphone off, no conversations. Ordinary sleep keeps checking for a
    // face once a second (on the phone) and wakes when you come back; privacy sleep switches
    // the camera off too and only wakes on a double-tap.
    private fun goToSleep(private: Boolean = false) {
        sleep.fallAsleep(private, System.currentTimeMillis())
        neck.privacy = private
        gemini.stop()
        mic.stop()
        if (private) cameras.stop()
    }

    private fun wakeUp() {
        sleep.wake()
        neck.privacy = false
        if (allowed(Manifest.permission.CAMERA)) cameras.start()
        if (allowed(Manifest.permission.RECORD_AUDIO)) mic.start()
    }

    private fun screenInteractive() = getSystemService(PowerManager::class.java).isInteractive

    // Only arm from the eyes, never from setup/settings or explicit privacy sleep.
    private fun canArmWakeConversation() =
        settings.wakeOnDisplay && !showSettings && !showWelcome && !sleep.privacy

    private fun maybeStartWakeConversation() {
        if (!activityResumed || !hasWindowFocus() || !screenInteractive()) return
        if (!wakeConversation.consume(SystemClock.elapsedRealtime())) return
        if (AlarmRingingService.ringing || ReminderAlarms.justAlerted() || !canArmWakeConversation() || gemini.active || !gemini.hasKey() || !online ||
            !allowed(Manifest.permission.RECORD_AUDIO) || heat.level >= 2 ||
            (settings.isNight() && settings.nightSleep)) return
        if (sleep.asleep) wakeUp()
        tracker.touched()
        sounds.hushedUntil = 0L
        mic.start()
        player.holdForTalk()
        gemini.start()
        applyScreenAwake()
    }

    // Listen only while the app is on screen. Android exposes display wake, not the physical
    // double-tap gesture: this also reacts to a power-button wake while Orbit-ino is foreground.
    override fun onStart() {
        super.onStart()
        activityStarted = true
        if (!screenReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            }
            ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            screenReceiverRegistered = true
        }
        if (screenInteractive() && !sleep.asleep && allowed(Manifest.permission.RECORD_AUDIO)) mic.start()
    }

    override fun onResume() {
        super.onResume()
        activityResumed = true
        ReminderAlarms.appOnScreen = true
        screen.touched()
        ReminderAlarms.reschedule(this)
        applyScreenAwake()
        pinIfWanted()
        player.start()  // in case music access was just allowed
        if (screenInteractive() && !sleep.asleep && allowed(Manifest.permission.RECORD_AUDIO)) mic.start()
        maybeStartWakeConversation()
    }

    override fun onPause() {
        activityResumed = false
        ReminderAlarms.appOnScreen = false
        applyScreenAwake()
        super.onPause()
    }

    override fun onStop() {
        // The screen-off broadcast and the lifecycle can arrive in either order.
        if (!screenInteractive()) wakeConversation.screenOff(canArmWakeConversation())
        else wakeConversation.clear()
        activityStarted = false
        super.onStop()
        mic.stop()
        gemini.stop()
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        screen.touched()
        if (::settings.isInitialized) applyScreenAwake()
    }

    private fun applyScreenAwake() {
        val shortTimer = activityResumed && !sleep.asleep && !showSettings && !showWelcome &&
            (!::heat.isInitialized || heat.level < 2) && settings.keepTimerVisible(System.currentTimeMillis())
        screen.keepOn(
            settings,
            talking = ::gemini.isInitialized && gemini.active,
            shortTimer = shortTimer,
            alarm = activityResumed && AlarmRingingService.ringing
        )
    }

    // Its very first wake-up (or a replay from settings): eyes flutter open, it looks around
    // in wonder, then says hello and asks your name
    private fun hatch(replay: Boolean = false) {
        tracker.touched()
        if (sleep.asleep) wakeUp()
        gemini.stop()
        gemini.showExpression("hatch", 4500)
        lifecycleScope.launch {
            delay(1700)
            sounds.play(Sound.CHIRP)  // as the eyes open properly
            delay(3000)
            if (settings.firstMet.isBlank() || !replay && !settings.hatched) {
                settings.firstMet = LocalDate.now().toString()
            }
            settings.hatched = true
            when {
                !settings.setupDone -> showWelcome = true  // the first-time setup, a step at a time
                gemini.hasKey() -> gemini.start(greet = FIRST_MEETING)
                else -> showSettings = true
            }
        }
    }

    // Follows the phone's internet connection (Wi-Fi or mobile data that actually works)
    private var internetWatcher: android.net.ConnectivityManager.NetworkCallback? = null
    private fun watchInternet() {
        val connectivity = getSystemService(android.net.ConnectivityManager::class.java) ?: return
        fun works(caps: android.net.NetworkCapabilities?) =
            caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
                caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        online = works(connectivity.getNetworkCapabilities(connectivity.activeNetwork))
        val watcher = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) {
                online = works(caps)
            }

            override fun onLost(network: android.net.Network) {
                online = false
            }
        }
        connectivity.registerDefaultNetworkCallback(watcher)
        internetWatcher = watcher
    }

    // Petting: a happy squint and a purr (a sleepy purr if it's asleep, without waking it)
    private fun pet() {
        if (!settings.petting || sleep.privacy) return
        if (sleep.asleep) {
            sounds.play(Sound.PURR, 0.5f)
            return
        }
        tracker.touched()
        gemini.showExpression("petted", 2600)
        sounds.play(Sound.PURR, 0.8f)
    }

    // A hand gesture it recognized
    private fun onGesture(gesture: String) {
        if (sleep.asleep) return
        tracker.touched()
        when (gesture) {
            "Open_Palm" -> if (player.playing && settings.musicGestures) {
                quietNow(tr("Musica in pausa"))  // a hand held up while music plays: stop
            } else {  // a wave also ends a "shh"
                sounds.hushedUntil = 0L
                gemini.showExpression("wave_back", 2200)
                sounds.play(Sound.BLIP, 0.5f)
            }
            "Thumb_Up" -> {
                gemini.showExpression("happy")
                if (player.playing && settings.musicGestures) {
                    player.controlSoon("like")
                    gemini.status = tr("♥  Segnato: questa ti piace")
                }
            }
            "Thumb_Down" -> gemini.showExpression("sad")
            "Victory" -> gemini.showExpression("wink")
            "ILoveYou" -> gemini.showExpression("love", 2600)
            "Pointing_Up" -> {  // "shh": stop talking, and keep quiet (no sounds, no antics) a while
                player.pauseNow()
                gemini.hush()
                sounds.hushedUntil = System.currentTimeMillis() + 10 * 60_000
                gemini.showExpression("shh", 1800)
            }
        }
    }

    // "Help me focus for 25 minutes": a draining ring, calm eyes, and a celebration at the end
    private fun startFocus(minutes: Double) {
        val ms = (minutes.coerceIn(1.0, 240.0) * 60_000).toLong()
        val until = System.currentTimeMillis() + ms
        stopFocus()
        val error = settings.addReminder(until, FOCUS_LABEL)
        if (error != null) {
            gemini.tell("(Focus session NOT started: $error. Tell the user.)")
            return
        }
        settings.focusUntil = until.toString()
        gemini.showExpression("content")
        // Nothing playing? Mention what they usually focus to, so Orbit can offer to put it on
        if (!player.playing && settings.musicMemory) {
            player.focusFavourite()?.let {
                gemini.tell("(They often listen to $it while focusing. Offer, in a few words, to put it on.)")
            }
        }
    }

    private fun stopFocus() {
        settings.focusUntil = ""
        settings.reminderList().filter { it.second == FOCUS_LABEL }.forEach { settings.removeReminder(it) }
    }

    // "This is Sarah": learn the face in front of it
    private fun meetPerson(name: String) {
        if (name.isBlank()) return
        if (!settings.peopleOn) settings.peopleOn = true
        people.prepare()
        people.meet(name)
    }

    // ---- News from coding agents on the computer ----

    private fun personHere() = tracker.seesFace() || System.currentTimeMillis() - tracker.lastSeen < 10_000

    // How it's doing, sent with each "anything new?" so agents can decide whether to wait
    private fun agentStatus(): Map<String, String> {
        val now = System.currentTimeMillis()
        fun flag(on: Boolean) = if (on) "1" else "0"
        return mapOf(
            "present" to flag(!sleep.asleep && personHere()),
            "seen" to (if (tracker.lastSeen == 0L) 99_999L else ((now - tracker.lastSeen) / 1000).coerceAtMost(99_999L)).toString(),
            "asleep" to flag(sleep.asleep),
            "talking" to flag(gemini.active),
            "focus" to flag(settings.focusing()),
            "waiting" to AgentNews.count().toString()
        )
    }

    private fun onAgentNews(news: List<AgentEvent>) {
        for (e in news) {
            if (e.kind == "express") {
                // Just a reaction (a nod, a little celebration), when it would be seen
                if (!sleep.asleep && !showSettings && personHere()) gemini.showExpression(e.move, 1600)
            } else {
                AgentNews.add(e)
            }
        }
        deliverAgentNews()
    }

    // Tells you the news once you're there to hear it: straight away if you're at your desk,
    // otherwise when it next sees you. Waits while a conversation is open or it's asleep.
    // Focus session: finished/FYI news is shown quietly; "needs you" and problems still speak.
    private fun deliverAgentNews() {
        if (AgentNews.count() == 0 || sleep.asleep || showSettings || gemini.active || !personHere()) return
        val now = System.currentTimeMillis()
        // It came while you were away: you've just sat back down, after the news arrived
        val away = AgentNews.firstWaitingSince in 1 until tracker.arrivedAt
        val news = AgentNews.takeAll()
        val urgent = news.any { it.kind == "needs_input" || it.kind == "failed" }
        val (move, sound) = when {
            news.any { it.kind == "needs_input" } -> "alert" to Sound.CHIME
            news.any { it.kind == "failed" } -> "sad" to Sound.BLIP
            news.any { it.kind == "done" } -> "happy" to Sound.TWINKLE
            else -> "perk" to Sound.BLIP
        }
        tracker.touched()  // it's looking at you now
        gemini.showExpression(move, 2200)
        val quiet = settings.focusing() && !urgent
        if (quiet) return
        sounds.play(sound, 0.4f)
        if (settings.agentSpeak && gemini.hasKey() && now - lastAgentSpeech > 8_000) {
            lastAgentSpeech = now
            player.duck()
            maybeCalledAt = now + 6000  // keeps the music down while it speaks
            replies.say(gemini.key(), settings.voice, AgentNews.spoken(news, away))
        }
    }

    // commit, not apply: the app is about to close after a crash, so it must be written right now
    @SuppressLint("ApplySharedPref")
    private fun saveCrashTime(prefs: android.content.SharedPreferences, now: Long) {
        prefs.edit(commit = true) { putLong("last", now) }
    }

    override fun onDestroy() {
        if (screenReceiverRegistered) {
            unregisterReceiver(screenReceiver)
            screenReceiverRegistered = false
        }
        super.onDestroy()
        internetWatcher?.let { getSystemService(android.net.ConnectivityManager::class.java)?.unregisterNetworkCallback(it) }
        agents.stop()
        peers.stop()
        cameras.close()
        neck.link.stop()
        player.stop()
    }

    // You started talking (after half a second of quiet) while it can see you: perk up at once.
    // At most every 2.5 seconds, and only when someone's there, so a radio in an empty room doesn't.
    // After its name: if you carry straight on ("Orby, what time is it?"), it just listens; if you
    // pause for half a second, it says "Yes?" in its own voice so you know it's listening.
    // (The eyes have already reacted the moment it heard its name.) On the microphone's thread.
    @Volatile private var replyWantedAt = 0L
    private var replyLoud = 0
    private fun checkReply(level: Float) {
        val at = replyWantedAt
        if (at == 0L) return
        if (!gemini.active) {
            replyWantedAt = 0L
            return
        }
        // Two loud moments in a row (0.1 s): that's you talking, not a click
        replyLoud = if (level > settings.voiceThreshold) replyLoud + 1 else 0
        if (replyLoud >= 2) {
            replyWantedAt = 0L
            return
        }
        val now = System.currentTimeMillis()
        if (now - at >= 500) {
            replyWantedAt = 0L
            val clip = replies.replyClip(settings.voice) ?: return
            sounds.repliedAt = now
            gemini.sayNow(clip)
        }
    }

    private fun noticeVoice(level: Float) {
        val now = System.currentTimeMillis()
        if (level < settings.voiceThreshold) {
            if (quietSince == 0L) quietSince = now
            return
        }
        val wasQuiet = quietSince != 0L && now - quietSince > 500
        quietSince = 0L
        // You've started talking while facing it: probably to it, so connect to Google now. If it's
        // "Orby, …", the conversation is ready sooner; if not, the connection closes by itself.
        if (wasQuiet && tracker.seesFace() && !sleep.asleep && !showSettings && !gemini.active && gemini.hasKey()) gemini.prewarm()
        if (!wasQuiet || now - lastPerkAt < 2500 || !tracker.seesFace()) return
        lastPerkAt = now
        runOnUiThread {
            if (!showSettings && !sleep.asleep && !gemini.active) gemini.showExpression("perk", 1100)
        }
    }

    // ---- Music ----

    // Someone called it: music pauses so it can hear them, and each step is noted (see CallTrace)
    private fun holdMusic(how: String) {
        val music = player.playing
        CallTrace.begin(how, music)
        if (!music) return
        player.holdForTalk()
        lifecycleScope.launch {
            delay(1500)
            if (player.held) CallTrace.add(if (player.stillSounding()) tr("La musica non si è fermata") else tr("Musica in pausa"))
        }
    }

    // Stops everything at once: music paused, Orbit stops talking (tap, ✋, 🤫, or covering its eyes)
    private fun quietNow(message: String) {
        if (player.playing) player.showPanel()  // its buttons can start it again, or close it
        player.pauseNow()
        gemini.hush()
        gemini.showExpression("shh", 1500)
        gemini.status = message
    }

    // A swipe across the eyes: skips songs while music plays (right to left = next), otherwise a pet
    private fun swiped(direction: Int) {
        if (player.playing && settings.musicGestures && !sleep.asleep) {
            tracker.touched()
            player.controlSoon(if (direction < 0) "next" else "previous")
            gemini.showExpression(if (direction < 0) "look_away" else "curious", 900)
            gemini.status = if (direction < 0) tr("♪  Brano successivo") else tr("♪  Brano precedente")
        } else {
            pet()
        }
    }

    // A new song started
    private fun songChanged(title: String, artist: String) {
        if (settings.musicTitle) player.showPanel()
        if (!settings.musicReact || sleep.asleep || artist == "radio" || artist == "Orbit sounds") return
        val now = System.currentTimeMillis()
        // A happy look when one of their favourites comes on. Never words: in a conversation it was
        // already saying what it put on, and this made it speak twice.
        if (!gemini.active && now - lastSongReaction > 60 * 60_000 && player.isFavourite(artist)) {
            lastSongReaction = now
            gemini.showExpression("love", 2600)
        }
    }

    // Waits for Orbit's short reply to start and finish (or for it to say nothing), then ends the conversation
    private fun endAfterReply() {
        lifecycleScope.launch {
            delay(2500)  // time for the reply to begin
            val giveUpAt = System.currentTimeMillis() + 10_000
            while (gemini.speaking() && System.currentTimeMillis() < giveUpAt) delay(200)
            delay(400)
            if (gemini.active) gemini.stop()
        }
    }

    // What's playing and what they like, for the conversation
    private fun aboutMusic(): String {
        val now = player.describe()
        val memory = player.memorySummary()
        val apps = player.installedApps()
        val connected = when {
            apps.isEmpty() -> "No music app is installed, so for anything use play_radio or play_sounds."
            !player.hasAccess() -> "Their music apps (${apps.joinToString()}) aren't connected yet; play_music " +
                "can still open them. They can connect them in settings (Music)."
            else -> "Music apps connected: ${apps.joinToString()}. Genres, moods and playlists go there too: the " +
                "radio is only for when they say radio."
        }
        return "\n\nMusic as this conversation starts: $now. $connected You can play and control music with your music tools; when " +
            "they say stop or quiet, use the music tool to pause it at once, whatever you think is playing. " +
            "When you start or change music, say only what it is, in a few words, or nothing; don't wish them well or add their name." + (if (memory.isNotEmpty()) " $memory" else "")
    }
}
