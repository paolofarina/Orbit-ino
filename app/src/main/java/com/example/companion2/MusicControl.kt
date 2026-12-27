package com.example.companion2

import androidx.core.graphics.get
import androidx.core.graphics.scale
import androidx.core.net.toUri
import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.service.notification.NotificationListenerService
import android.util.Log
import android.view.KeyEvent
import androidx.core.app.NotificationManagerCompat
import java.time.LocalDate
import java.time.LocalTime
import kotlin.concurrent.thread

// Android only lets an app see and control other apps' music if it has "Notification access".
// This (empty) listener is what that permission is granted to; Orbit never reads notifications.
class MusicListener : NotificationListenerService()

// The music apps Orbit knows by name ("" = whichever is around)
val MUSIC_APPS = listOf(
    Triple("", "Any", null as String?),
    Triple("spotify", "Spotify", "com.spotify.music"),
    // Before YouTube Music, which many phones come with: whoever installs Metrolist means to use it
    Triple("metrolist", "Metrolist", "com.metrolist.music"),
    Triple("youtube", "YouTube Music", "com.google.android.apps.youtube.music"),
    Triple("amazon", "Amazon Music", "com.amazon.mp3"),
    Triple("apple", "Apple Music", "com.apple.android.music"),
    Triple("deezer", "Deezer", "deezer.android.app"),
    Triple("tidal", "Tidal", "com.aspiro.tidal"),
    Triple("pandora", "Pandora", "com.pandora.android"),
    Triple("soundcloud", "SoundCloud", "com.soundcloud.android")
)

// Where to get a music app that isn't installed: the Play Store, except for Metrolist, which
// isn't there and is downloaded from its own project page
fun downloadPage(pkg: String) =
    if (pkg == "com.metrolist.music") "https://github.com/MetrolistGroup/Metrolist/releases/latest"
    else "https://play.google.com/store/apps/details?id=$pkg"

// What's on (or paused), for the panel on the screen and for the conversation. `hidden`: a music app
// is playing but Orbit can't see the song, because it hasn't been given music access.
data class NowPlaying(
    val title: String, val artist: String, val app: String, val playing: Boolean, val hidden: Boolean = false
)

// The same in words, for Gemini. Without music access it must never claim that nothing is playing:
// it can't know, and someone standing next to loud music would only hear that it's wrong.
internal fun describeMusic(now: NowPlaying?, access: Boolean): String {
    val noAccess = "Orbit hasn't been given music access, which they can turn on in the settings under " +
        "\"${tr("App per la musica")}\""
    return when {
        now == null && access -> "Nothing is playing"
        now == null -> "You can't tell whether a music app is playing: $noAccess"
        now.hidden && now.playing -> "Music is playing in ${now.app}, but you can't see which song: $noAccess"
        now.hidden -> "${now.app} was opened for music; you can't see whether it's playing: $noAccess"
        else -> (if (now.playing) "Playing" else "Paused") + " (${now.app}): " +
            (if (now.title.isBlank()) "a song without a name" else "\"${now.title}\"") +
            (if (now.artist.isBlank()) "" else " by ${now.artist}")
    }
}

// Orbit plays your music: sees what's playing in any music app on the phone (Spotify, YouTube
// Music…), controls it, starts music by search, lowers it while you talk, fades it out on a
// sleep timer, and keeps a small memory of what you play.
class MusicControl(private val context: Context, private val settings: Settings) : MusicPlayer {
    private val handler = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, MusicListener::class.java)
    // Orbit's own radio and soundscapes (no account, no app)
    val orbit = OrbitAudio(context).also {
        it.onStarted = { name, kind -> songStarted(name, if (kind == "radio") "radio" else "Orbit sounds") }
    }

    // What's playing on the phone right now
    @Volatile var title = ""
        private set
    @Volatile var artist = ""
        private set
    @Volatile var appName = ""
        private set
    @Volatile private var phonePlaying = false
    // Without music access: the app Orbit opened itself, and whether sound is coming from the phone since
    @Volatile private var launched: String? = null
    @Volatile private var heardPlaying = false
    private var heardFor = 0        // seconds of sound (or silence) in a row, so a chime isn't music
    @Volatile private var talking = false  // a conversation is open: that sound may be Orbit's own voice
    private var announced = ""      // the last song passed on, so each is announced once
    private var ticks = 0
    // Paused only while they talk to Orbit (see holdForTalk); `heldOwn`: it was Orbit's own radio
    @Volatile var held = false
        private set
    private var heldOwn = false
    // Goes up when music is asked to start, so a pause that's still being checked gives way to it
    @Volatile private var startRequests = 0
    // Until when the panel with the song and its buttons is on the screen
    @Volatile var panelUntil = 0L
        private set
    @Volatile private var phoneColor: Int? = null
    private var controller: MediaController? = null
    // Called when a new song starts: (title, artist)
    @Volatile var onSongChanged: ((String, String) -> Unit)? = null

    private val appPlaying get() = phonePlaying || heardPlaying
    // Music is playing: a music app's, or Orbit's own radio and sounds
    val playing get() = appPlaying || orbit.playing
    // The album art's main colour, for the eyes (null = none, or too grey to use)
    val color: Int? get() = when {
        phonePlaying -> phoneColor
        orbit.playing -> orbit.color
        else -> phoneColor
    }

    // Orbit's own radio or soundscape is what's on (or paused), not a music app
    private fun ownAudio() = orbit.kind.isNotEmpty() && !appPlaying

    fun showPanel() {
        panelUntil = System.currentTimeMillis() + PANEL_MS
    }

    fun hidePanel() {
        panelUntil = 0L
    }

    // What's on, or paused; null when there's nothing
    fun now(): NowPlaying? {
        val opened = launched
        return when {
            ownAudio() -> NowPlaying(orbit.title, "", if (orbit.kind == "radio") tr("Radio") else tr("Suoni di Orbit"), orbit.playing || held)
            !watching && opened != null -> NowPlaying("", "", label(opened), heardPlaying || held, hidden = true)
            title.isNotBlank() || phonePlaying -> NowPlaying(title, artist, appName, phonePlaying || held)
            else -> null
        }
    }

    // The music apps on this phone that Orbit knows by name
    fun installedApps(): List<String> = MUSIC_APPS.filter { (_, _, pkg) -> pkg != null && isInstalled(pkg) }.map { it.second }

    fun isInstalled(pkg: String) = context.packageManager.getLaunchIntentForPackage(pkg) != null

    // Linking a music account: open the app (to sign in), or the page to get it from
    fun openOrGet(pkg: String) {
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            ?: Intent(Intent.ACTION_VIEW, downloadPage(pkg).toUri())
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    // Sleep timer: when to stop (0 = off), and the volume to put back afterwards
    @Volatile var stopAt = 0L
        private set
    private var volumeBeforeFade = -1
    // Lowered while you talk to Orbit: the volume to put back (-1 = not lowered)
    private var volumeBeforeDuck = -1
    private var duckedTo = -1
    private var rampTo = -1  // coming back up after a duck: the volume it's heading for

    fun hasAccess() = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    // Android's page for granting "Notification access"
    fun askAccess() {
        context.startActivity(
            Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    // Orbit's own page in Android's settings, where a refused access can be unlocked
    fun openAppPage() {
        context.startActivity(
            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { list -> pick(list) }
    @Volatile private var watching = false

    // Starts following the music apps (call again after access is granted)
    fun start() {
        if (!hasAccess()) {
            watching = false
            return
        }
        if (watching) return
        heardPlaying = false  // from now on it sees the music apps themselves
        try {
            sessions.addOnActiveSessionsChangedListener(sessionsChanged, listener, handler)
            watching = true
            pick(sessions.getActiveSessions(listener))
        } catch (e: SecurityException) {
            Log.w("Orbit", "No access to music apps yet", e)
        }
    }

    fun stop() {
        orbit.stop()
        if (watching) sessions.removeOnActiveSessionsChangedListener(sessionsChanged)
        watching = false
        controller?.unregisterCallback(callback)
        controller = null
    }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = read()
        override fun onPlaybackStateChanged(state: PlaybackState?) = read()
        override fun onSessionDestroyed() {
            controller = null
            phonePlaying = false
        }
    }

    // Looks again: Android doesn't always say when a different app starts playing
    private fun refresh() {
        if (!watching) return
        try {
            pick(sessions.getActiveSessions(listener))
        } catch (e: SecurityException) {
            Log.w("Orbit", "Music access was taken away", e)
        }
    }

    private fun isOn(c: MediaController?) =
        c?.playbackState?.state.let { it == PlaybackState.STATE_PLAYING || it == PlaybackState.STATE_BUFFERING }

    // Follows the music app that's playing (or the most recent one)
    @Synchronized
    private fun pick(list: List<MediaController>?) {
        val best = list?.firstOrNull { isOn(it) } ?: list?.firstOrNull()
        if (best?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(callback)
            controller = best
            best?.registerCallback(callback, handler)
        }
        read()
    }

    @Synchronized
    private fun read() {
        val c = controller
        phonePlaying = isOn(c)
        val meta = c?.metadata ?: return
        val newTitle = meta.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
        val newArtist = (meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)).orEmpty()
        appName = label(c.packageName)
        if (newTitle.isNotBlank() && (newTitle != title || newArtist != artist)) {
            title = newTitle
            artist = newArtist
            val art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            phoneColor = art?.let { mainColor(it) }
        }
        // (the name often arrives before the sound: announce it once it really plays)
        val song = "$newTitle|$newArtist"
        if (phonePlaying && newTitle.isNotBlank() && song != announced) {
            announced = song
            songStarted(newTitle, newArtist)
        }
    }

    // A new song: remember it, and let Orbit know (title fades in, maybe a reaction)
    internal fun songStarted(title: String, artist: String) {
        if (settings.musicMemory) {
            val line = listOf(
                LocalDate.now().toString(), LocalTime.now().hour.toString(),
                if (settings.focusing()) "1" else "0", clean(title), clean(artist)
            ).joinToString("|")
            settings.musicLog = (settings.musicLog.lines().filter { it.isNotBlank() } + line).takeLast(300).joinToString("\n")
        }
        onSongChanged?.invoke(title, artist)
    }

    private fun clean(text: String) = text.replace("|", "/").replace("\n", " ").trim()

    private fun label(pkg: String): String = MUSIC_APPS.firstOrNull { it.third == pkg }?.second ?: try {
        context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }

    // ---- Controls ----

    // "pause", "resume", "next", "previous", "louder", "quieter", "like", "close"; returns what happened
    override fun control(action: String) = control(action, held)

    private fun control(action: String, wasHeld: Boolean): String {
        // They've decided what happens to it: it no longer comes back by itself after the conversation
        if (action in listOf("pause", "resume", "next", "previous", "close")) held = false
        if (action in listOf("resume", "next", "previous")) startRequests++
        if (ownAudio() && action in listOf("pause", "resume", "next", "previous", "like", "close")) {
            when (action) {
                "pause" -> orbit.pause()
                "close" -> {
                    orbit.stop()
                    hidePanel()
                    return "Done: stopped and closed"
                }
                "resume" -> orbit.resume()
                "next", "previous" -> orbit.next(back = action == "previous")
                "like" -> return "Noted: they like ${orbit.title}"
            }
            return "Done: $action (${orbit.title})"
        }
        refresh()
        val c = controller
        val t = c?.transportControls
        when (action) {
            "pause" -> silenceApp(close = false)
            // Android doesn't let one app shut another down. Stopping its player is the nearest
            // thing: it lets go of the sound, and Android puts the app away by itself later.
            "close" -> {
                hidePanel()
                silenceApp(close = true)
                launched = null
            }
            "resume" -> playApp()
            "next" -> {
                if (t != null) t.skipToNext() else key(KeyEvent.KEYCODE_MEDIA_NEXT)
                if (wasHeld) playApp()  // some apps skip but stay paused
            }
            "previous" -> {
                if (t != null) t.skipToPrevious() else key(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                if (wasHeld) playApp()
            }
            "louder", "quieter" -> {
                val way = if (action == "louder") AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                repeat(2) { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, way, 0) }
            }
            "like" -> return like()
            else -> return "Unknown action"
        }
        return "Done: $action"
    }

    // The same, from a tap or gesture (a music app can be slow to answer, so not on the screen's thread)
    fun controlSoon(action: String) {
        val wasHeld = held
        if (action in listOf("pause", "close")) held = false  // now, before the conversation closes
        thread(name = "music-control") { control(action, wasHeld) }
    }

    // Pauses whatever's playing, right away (the quick "quiet!")
    fun pauseNow() {
        held = false
        if (orbit.playing) orbit.pause()
        if (appPlaying) pauseApp()
        cancelSleepTimer()
    }

    private fun playApp() {
        val t = controller?.transportControls
        if (t != null) t.play() else key(KeyEvent.KEYCODE_MEDIA_PLAY)
        if (!watching && launched != null) {
            heardFor = HEARD_SECONDS
            heardPlaying = true
        }
    }

    // A conversation is starting: pause the music until it's over. Only turning it down wasn't enough.
    // Google decides you've finished speaking when it hears you go quiet, and singing never does: it
    // waited for ever, so nothing you asked was done. The words of the song also counted as yours,
    // which kept the conversation open, and while one is open it doesn't listen for its name.
    fun holdForTalk() {
        if (held || !playing) return
        held = true
        heldOwn = orbit.playing
        if (heldOwn) orbit.pause()
        if (appPlaying) pauseApp()
    }

    // Whether a music app is still going after being paused, as far as Android can tell
    fun stillSounding(): Boolean = controller?.let { isOn(it) } ?: (audio.isMusicActive && !orbit.playing)

    // The conversation is over: carry on, unless they stopped the music or asked for something else
    fun releaseAfterTalk() {
        if (!held) return
        held = false
        startRequests++
        if (heldOwn) orbit.resume() else thread(name = "music-resume") { playApp() }
    }

    // Shows as paused at once; the app itself may take a moment
    private fun pauseApp() {
        phonePlaying = false
        heardPlaying = false
        heardFor = 0
        thread(name = "music-pause") { silenceApp(close = false) }
    }

    // Stops a music app's sound, whether or not Orbit can see that app. Waits, so not on the screen's thread.
    private fun silenceApp(close: Boolean) {
        val before = startRequests
        val c = controller
        if (c != null) {
            c.transportControls.pause()
            if (close) c.transportControls.stop()
        } else {
            key(KeyEvent.KEYCODE_MEDIA_PAUSE)
            if (close) key(KeyEvent.KEYCODE_MEDIA_STOP)
        }
        phonePlaying = false
        heardPlaying = false
        heardFor = 0
        Thread.sleep(800)
        if (startRequests != before) return  // music was asked for again meanwhile
        // Still going: ask Android for the speaker, which makes a music app pause by itself
        val stillOn = if (c != null) isOn(c) else audio.isMusicActive
        if (stillOn && !orbit.playing) {
            audio.requestAudioFocus(quiet)
            audio.abandonAudioFocusRequest(quiet)
        }
    }

    private val quiet = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        .setOnAudioFocusChangeListener { }
        .build()

    private fun key(code: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    // 👍: "like" the song, if the music app offers a like/heart/save button
    private fun like(): String {
        val c = controller ?: return "No music app to like it in"
        val action = c.playbackState?.customActions?.firstOrNull { a ->
            val words = (a.action + " " + a.name).lowercase()
            listOf("like", "heart", "thumb", "favo", "save", "add").any { it in words } && "dislike" !in words
        } ?: return "The music app doesn't let Orbit like songs (but I'll remember you like it)"
        c.transportControls.sendCustomAction(action, null)
        return "Liked it in ${appName.ifBlank { "the music app" }}"
    }

    // "Play some jazz": plays music matching the search. Returns what happened, for Gemini to say.
    override fun play(query: String): String {
        makeAudible()
        val wanted = MUSIC_APPS.firstOrNull { it.first == settings.musicApp }?.third
        // An app that's already open can be asked directly (Orbit stays on screen)
        val open = try {
            if (hasAccess()) sessions.getActiveSessions(listener) else emptyList()
        } catch (e: SecurityException) {
            emptyList()
        }.let { list ->
            // (with no app chosen, one Orbit knows is for music comes before, say, a browser)
            if (wanted != null) list.firstOrNull { it.packageName == wanted }
            else list.firstOrNull { app -> MUSIC_APPS.any { it.third == app.packageName } } ?: list.firstOrNull()
        }
        held = false  // something new instead
        startRequests++
        if (open != null && query.isNotBlank()) {
            orbit.stop()
            val before = "$title|$artist"
            open.transportControls.playFromSearch(query, Bundle())
            // Wait a moment for what it really found, so Orbit can say it (and a wrong one is noticed)
            repeat(20) {
                Thread.sleep(200)
                refresh()
                if (phonePlaying && title.isNotBlank() && "$title|$artist" != before) {
                    return "Playing \"$title\" by $artist in ${label(open.packageName)}, found with \"$query\". " +
                        "If that isn't what they asked for, say so"
                }
            }
            return "Asked ${label(open.packageName)} to play \"$query\""
        }
        // Otherwise open the music app with the search; it comes to the front for a moment
        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(SearchManager.QUERY, query)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Pick one app ourselves (the chosen one, else the first linked app that takes requests),
        // so Android never pops up "open with…"
        val target = wanted ?: MUSIC_APPS.mapNotNull { it.third }.firstOrNull { pkg ->
            isInstalled(pkg) && Intent(intent).setPackage(pkg).resolveActivity(context.packageManager) != null
        }
        if (target != null) intent.setPackage(target)
        if (target == null || intent.resolveActivity(context.packageManager) == null) {
            // No music app: the radio can still play something like it
            return orbit.playRadio(query) + ". (No music app is set up, so it's the radio: it can't pick specific songs.)"
        }
        orbit.stop()
        if (settings.pinned) return "Orbit is locked on screen, so it can't open the music app. Open it once first."
        return try {
            context.startActivity(intent)
            launched = target
            // ...then come back to the eyes (Android allows this when "Display over other apps" is on)
            handler.postDelayed({
                try {
                    context.startActivity(
                        Intent(context, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    )
                } catch (_: Exception) {
                }
            }, 4000)
            "Opening ${label(target)} to play \"$query\""
        } catch (e: Exception) {
            "Couldn't open the music app: ${e.message}"
        }
    }

    // What's on, in words (for Gemini)
    // Internet radio ("play some jazz") and soundscapes ("play rain"), straight from Orbit
    override fun playRadio(what: String): String {
        makeAudible()
        held = false
        startRequests++
        return orbit.playRadio(what)
    }

    override fun playSounds(kind: String): String {
        makeAudible()
        held = false
        startRequests++
        return orbit.playSoundscape(kind)
    }

    override fun describe(): String = describeMusic(now(), hasAccess())

    // ---- Quieter while you talk ----

    fun duck() {
        talking = true
        if (!settings.musicDuck) return
        orbit.duck(true)
        if (volumeBeforeDuck >= 0) return
        if (!appPlaying) return
        // (if it was still coming back up from the last time, remember where it was heading)
        val now = if (rampTo >= 0) rampTo else audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        rampTo = -1
        volumeBeforeDuck = now
        duckedTo = maxOf(1, (now * 0.12f).toInt())  // way down, so you can hear each other
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, duckedTo, 0)
    }

    fun unduck() {
        talking = false
        orbit.duck(false)
        if (volumeBeforeDuck < 0) return
        // Back up a step at a time over about a second (not a sudden blast), and only if nobody
        // changed the volume meanwhile
        val from = duckedTo
        val to = volumeBeforeDuck
        volumeBeforeDuck = -1
        if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) != from) return
        val steps = (to - from).coerceAtLeast(1)
        rampTo = to
        for (i in 1..steps) {
            handler.postDelayed({
                val expected = from + i - 1
                if (rampTo == to && volumeBeforeDuck < 0 && audio.getStreamVolume(AudioManager.STREAM_MUSIC) == expected) {
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, minOf(to, from + i), 0)
                    if (i == steps) rampTo = -1
                } else if (rampTo == to) {
                    rampTo = -1  // someone changed the volume: leave it alone
                }
            }, i * 1000L / steps)
        }
    }

    // Starting music with the phone's media volume at zero would be silent: bring it up to 40 %
    fun makeAudible() {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val usual = if (volumeBeforeDuck >= 0) volumeBeforeDuck else audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (usual > 0) return
        val loud = maxOf(1, (max * 0.4f).toInt())
        if (volumeBeforeDuck >= 0) volumeBeforeDuck = loud else audio.setStreamVolume(AudioManager.STREAM_MUSIC, loud, 0)
    }

    // ---- Sleep timer ----

    override fun sleepTimer(minutes: Double): String {
        if (minutes <= 0) {
            cancelSleepTimer()
            return "Sleep timer off"
        }
        stopAt = System.currentTimeMillis() + (minutes * 60_000).toLong()
        return "The music will fade out and stop in ${minutes.toInt()} minutes"
    }

    private fun cancelSleepTimer() {
        orbit.fade(1f)
        if (volumeBeforeFade >= 0) audio.setStreamVolume(AudioManager.STREAM_MUSIC, volumeBeforeFade, 0)
        volumeBeforeFade = -1
        stopAt = 0L
    }

    // How bright the eyes should be as the sleep timer runs out: 1, dimming to 0.4 over the
    // last 5 minutes
    fun sleepDim(now: Long): Float {
        if (stopAt == 0L) return 1f
        val left = (stopAt - now).coerceAtLeast(0L)
        return 0.4f + 0.6f * (left / 300_000f).coerceIn(0f, 1f)
    }

    // Called every second: keeps up with what's playing, and with the sleep timer fades the music
    // over the last 30 seconds, then stops it
    fun tick(now: Long) {
        start()
        if (!watching) listenForApp() else if (!phonePlaying && ++ticks % 5 == 0) refresh()
        if (stopAt == 0L) return
        val left = stopAt - now
        if (left <= 0) {
            pauseNow()  // also puts the volume back
            return
        }
        if (left < 30_000 && orbit.playing) orbit.fade(left / 30_000f)
        if (left < 30_000 && appPlaying) {
            if (volumeBeforeFade < 0) volumeBeforeFade = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (volumeBeforeFade * left / 30_000f).toInt(), 0)
        }
    }

    // Without music access: is there sound from the music app Orbit opened?
    private fun listenForApp() {
        if (launched == null || talking) return
        val sound = audio.isMusicActive && !orbit.playing
        heardFor = (heardFor + if (sound) 1 else -1).coerceIn(0, HEARD_SECONDS)
        if (heardFor == 0) heardPlaying = false
        if (heardFor == HEARD_SECONDS && !heardPlaying) {
            heardPlaying = true
            showPanel()
        }
    }

    // ---- Memory ----

    // A few lines about what they listen to, for the conversation
    fun memorySummary(): String {
        if (!settings.musicMemory) return ""
        val plays = settings.musicLog.lines().mapNotNull { line ->
            val p = line.split("|")
            if (p.size >= 5) p else null
        }
        if (plays.size < 5) return ""
        fun top(list: List<List<String>>) = list.filter { it[4].isNotBlank() }
            .groupingBy { it[4] }.eachCount().entries.sortedByDescending { it.value }.take(3).map { it.key }
        val parts = mutableListOf("Music they play most: ${top(plays).joinToString()}.")
        top(plays.filter { it[2] == "1" }).takeIf { it.isNotEmpty() }?.let {
            parts += "While focusing they often play ${it.joinToString()}."
        }
        top(plays.filter { (it[1].toIntOrNull() ?: 12) < 12 }).firstOrNull()?.let { parts += "In the mornings: $it." }
        top(plays.filter { (it[1].toIntOrNull() ?: 0) >= 18 }).firstOrNull()?.let { parts += "In the evenings: $it." }
        return parts.joinToString(" ")
    }

    // What they usually play while focusing, if anything
    fun focusFavourite(): String? {
        val plays = settings.musicLog.lines().map { it.split("|") }.filter { it.size >= 5 && it[2] == "1" && it[4].isNotBlank() }
        return plays.groupingBy { it[4] }.eachCount().maxByOrNull { it.value }?.key
    }

    // Is this one of their most-played artists? (for a happy look now and then)
    fun isFavourite(artist: String): Boolean {
        if (artist.isBlank() || artist == "radio" || artist == "Orbit sounds") return false
        val counts = settings.musicLog.lines().map { it.split("|") }.filter { it.size >= 5 }.groupingBy { it[4] }.eachCount()
        return counts.entries.sortedByDescending { it.value }.take(3).any { it.key == artist && it.value >= 3 }
    }

    fun forget() {
        settings.musicLog = ""
    }
}

private const val PANEL_MS = 20_000L
private const val HEARD_SECONDS = 3

// The album art's main colour: the most common strong colour, at full brightness.
// Null if the art is mostly grey (black-and-white covers keep the eyes' own colours).
fun mainColor(art: Bitmap): Int? {
    val small = art.scale(16, 16)
    val bins = FloatArray(12)
    val sums = Array(12) { FloatArray(3) }
    val hsv = FloatArray(3)
    for (y in 0 until 16) for (x in 0 until 16) {
        val p = small[x, y]
        Color.colorToHSV(p, hsv)
        val weight = hsv[1] * hsv[2]  // colourful and bright counts most
        if (weight < 0.15f) continue
        val bin = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
        bins[bin] += weight
        sums[bin][0] += Color.red(p) * weight
        sums[bin][1] += Color.green(p) * weight
        sums[bin][2] += Color.blue(p) * weight
    }
    val best = bins.indices.maxByOrNull { bins[it] } ?: return null
    if (bins[best] < 8f) return null
    val w = bins[best]
    Color.colorToHSV(Color.rgb((sums[best][0] / w).toInt(), (sums[best][1] / w).toInt(), (sums[best][2] / w).toInt()), hsv)
    hsv[1] = (hsv[1] * 1.15f).coerceAtMost(1f)
    hsv[2] = 1f
    return Color.HSVToColor(hsv)
}
