package com.example.companion2

import org.json.JSONObject

// What plays the music (MusicControl, or a stand-in for the tests). Each says what happened, in words.
interface MusicPlayer {
    fun play(query: String): String
    fun playRadio(what: String): String
    fun playSounds(kind: String): String
    fun control(action: String): String
    fun describe(): String
    fun sleepTimer(minutes: Double): String
}

// Music by voice. Gemini waits for the answer, so it can say what's playing.
// onStarted: music has just started, so the conversation should make way for it.
// onStarting: true just before it tries to play something, false if nothing began after all.
internal fun musicTools(player: () -> MusicPlayer?, onStarting: (Boolean) -> Unit = {}, onStarted: () -> Unit): List<VoiceTool> {
    fun tool(declaration: JSONObject, starts: (JSONObject) -> Boolean = { false }, reply: String = SHORT_REPLY, run: MusicPlayer.(JSONObject) -> String) =
        VoiceTool(declaration, slow = true) { args ->
            if (starts(args)) onStarting(true)
            val result = player()?.run(args) ?: "Music isn't available"
            // Music started: close the conversation once Orbit's had its word, so the music comes
            // back up to full (it's kept low while you talk, and the music itself would keep the
            // conversation open). "Orby" opens a new one any time.
            val worked = PLAY_FAILURES.none { result.startsWith(it) }
            if (starts(args)) if (worked) onStarted() else onStarting(false)
            result + (if (starts(args) && worked) ". The conversation closes after your reply so they can listen." else "") +
                " ($reply)"
        }

    return listOf(
        tool(
            declare(
                "play_music",
                "Play music from their music app: a song, artist, album or playlist (\"put on Taylor " +
                    "Swift\", \"play my Discover Weekly\"), and also a genre or a mood (\"a rock playlist\", " +
                    "\"some jazz\", \"something to cook to\"). This is the one to use whenever they ask for music, " +
                    "unless they say radio. With no music app it plays the radio by itself. Turn what they want into a short search. Foreign names may sound the " +
                    "way their own language reads them (Italian \"ran di em si\" is Run-DMC): work out who they " +
                    "mean and spell it the usual way. If you really can't tell, ask before playing anything. Otherwise don't announce it: use this straight away and speak once, after.",
                "query" to input("string", "What to search for, e.g. \"lofi focus\" or \"Shake It Off\"."),
                waits = true
            ),
            starts = { true },
            reply = "If you haven't said yet what you're putting on, say it once, in a few words: what it is and where it plays (the app, or the radio). " +
                "If you already have, say nothing more, unless something else is playing."
        ) { play(it.optString("query")) },
        tool(
            declare(
                "music",
                "Control the music that's playing when they ask: pause, resume, next, previous, " +
                    "louder, quieter, like (they like this song), or close (stop it and put the music app away). " +
                    "Pause straight away if they say stop, quiet, or something important is happening, even if " +
                    "you think nothing is playing: they can hear it, you can't always see it.",
                "action" to input("string", options = listOf("pause", "resume", "next", "previous", "louder", "quieter", "like", "close")),
                waits = true
            ),
            // (with music on again it can't hear them, so the conversation gives way to it)
            starts = { it.optString("action") in listOf("resume", "next", "previous") }
        ) { control(it.optString("action")) },
        tool(
            declare(
                "play_radio",
                "Play internet radio, ONLY when they say radio or name a station (\"put the radio on\", \"a jazz " +
                    "station\", \"BBC Radio 4\"), or have no music app. Stations have adverts and can't play " +
                    "specific songs. For any other music use play_music.",
                "what" to input("string", "A genre, mood or station name."),
                waits = true
            ),
            starts = { true },
            reply = "Say once, in a few words, that it's the radio and which station."
        ) { playRadio(it.optString("what")) },
        tool(
            declare(
                "play_sounds",
                "Play a soundscape you make yourself, no internet needed: rain, storm, ocean, wind, " +
                    "fire, brown noise, pink noise, or ambient (soft chords). For sleep, focus or calm.",
                "kind" to input("string", options = SOUNDSCAPES),
                waits = true
            ),
            starts = { true }
        ) { playSounds(it.optString("kind")) },
        tool(declare("now_playing", "Find out what music is playing (\"who's this?\", \"what song is this?\").", waits = true)) {
            describe()
        },
        tool(
            declare(
                "music_sleep_timer",
                "Fade the music out and stop it after some minutes (\"stop the music in 30 minutes\"). 0 cancels.",
                "minutes" to input("number"),
                waits = true
            )
        ) { sleepTimer(it.optDouble("minutes", 0.0)) }
    )
}

// "Stop the music" in their own words, once they've finished the sentence. Short and plain only:
// "stop it in 30 minutes" (the sleep timer) and "don't stop it" are for Gemini to understand.
internal fun asksToStopMusic(said: String): Boolean {
    // ("in pausa" is the pause itself; any other "in" is a time)
    val words = said.lowercase().replace("in pausa", "pausa").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    if (words.isEmpty() || words.size > 9) return false
    if (words.any { word -> word in NOT_NOW || word.any { it.isDigit() } }) return false
    // "Stop this and put on…" is for Gemini too, but "put it on pause" (metti in pausa) is a stop
    if (words.any { it in PUT_ON } && words.none { it in setOf("pausa", "pause") }) return false
    return words.any { it in STOP_WORDS } && words.any { it in MUSIC_WORDS }
}

private val STOP_WORDS = setOf(
    "ferma", "fermare", "fermi", "stop", "stoppa", "spegni", "basta", "interrompi", "pausa", "chiudi",
    "pause", "para", "apaga", "detén", "pausar", "arrête", "coupe", "éteins", "stoppe", "stopp",
    "anhalten", "ausschalten", "aus", "pausiere", "desliga", "parar"
)
private val MUSIC_WORDS = setOf(
    "musica", "canzone", "brano", "radio", "music", "song", "música", "canción", "musique", "chanson",
    "musik", "lied", "rádio", "metrolist", "spotify"
)
private val PUT_ON = setOf("metti", "put", "play", "pon", "mets", "spiel", "põe")
// Not now, not at all, or not only that
private val NOT_NOW = setOf(
    "non", "tra", "fra", "dopo", "quando", "minuti", "minuto", "ore", "mezz", "mezzora", "altra", "cambia",
    "don", "not", "in", "after", "when", "minutes", "another", "cuando", "después", "minutos", "otra",
    "ne", "pas", "dans", "après", "quand", "autre", "nicht", "nach", "wenn", "minuten", "andere",
    "não", "daqui", "depois", "outra"
)

private const val SHORT_REPLY = "Reply in a couple of words at most, or not at all."

// How answers start when nothing began to play
private val PLAY_FAILURES = listOf("Couldn't", "None", "Orbit is locked", "Unknown", "No ", "Music isn't")
