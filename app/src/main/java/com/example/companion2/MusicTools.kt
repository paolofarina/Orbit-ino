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
internal fun musicTools(player: () -> MusicPlayer?, onStarted: () -> Unit): List<VoiceTool> {
    fun tool(declaration: JSONObject, starts: (JSONObject) -> Boolean = { false }, reply: String = SHORT_REPLY, run: MusicPlayer.(JSONObject) -> String) =
        VoiceTool(declaration, slow = true) { args ->
            val result = player()?.run(args) ?: "Music isn't available"
            // Music started: close the conversation once Orbit's had its word, so the music comes
            // back up to full (it's kept low while you talk, and the music itself would keep the
            // conversation open). "Orby" opens a new one any time.
            val worked = PLAY_FAILURES.none { result.startsWith(it) }
            if (starts(args) && worked) onStarted()
            result + (if (starts(args) && worked) ". The conversation closes after your reply so they can listen." else "") +
                " ($reply)"
        }

    return listOf(
        tool(
            declare(
                "play_music",
                "Play a specific song, artist, album or playlist from their music app (\"put on Taylor " +
                    "Swift\", \"play my Discover Weekly\"). For a genre or mood with no particular artist, " +
                    "use play_radio instead. Turn what they want into a short search. Foreign names may sound the " +
                    "way their own language reads them (Italian \"ran di em si\" is Run-DMC): work out who they " +
                    "mean and spell it the usual way. If you really can't tell, ask before playing anything.",
                "query" to input("string", "What to search for, e.g. \"lofi focus\" or \"Shake It Off\"."),
                waits = true
            ),
            starts = { true },
            reply = "Say in a few words what you're putting on, by name, so they hear whether you understood."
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
            starts = { it.optString("action") == "resume" }
        ) { control(it.optString("action")) },
        tool(
            declare(
                "play_radio",
                "Play internet radio for a genre, mood or station (\"play some jazz\", \"something to " +
                    "focus to\", \"lofi\", \"80s\", \"BBC Radio 4\"). Works with no account or app. " +
                    "It can't pick specific songs.",
                "what" to input("string", "A genre, mood or station name."),
                waits = true
            ),
            starts = { true }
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

private const val SHORT_REPLY = "Reply in a couple of words at most, or not at all."

// How answers start when nothing began to play
private val PLAY_FAILURES = listOf("Couldn't", "None", "Orbit is locked", "Unknown", "No ", "Music isn't")
