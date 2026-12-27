package com.example.companion2

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Where a call to Orbit gets to, in plain words: "maybe my name", "music paused", "I heard: …",
// "Google is answering". Shown over the eyes while music is on, and kept (in memory only) for
// Casa e musica → Ultime chiamate. When it doesn't answer, this says which step it stopped at.
object CallTrace {
    private const val KEEP = 60
    private const val SHOW_MS = 5000L
    private const val SOUND_CHECK_MS = 2500L

    private class Step(val at: Long, var text: String)

    private val steps = ArrayDeque<Step>()
    private var open = false        // a call is going on
    private var overMusic = false      // ...with music, so its steps also show over the eyes
    private var words = ""          // what it understood so far, in the step being written
    private var wordsStep: Step? = null
    private var answered = false
    private var beganAt = 0L
    private var loudest = -1f       // -1 = the microphone gave nothing at all
    private var soundChecked = false

    @Synchronized
    fun begin(how: String, music: Boolean, now: Long = System.currentTimeMillis()) {
        open = true
        overMusic = music
        beganAt = now
        loudest = -1f
        soundChecked = false
        endWords()
        answered = false
        write(how, now)
    }

    @Synchronized
    fun add(text: String, now: Long = System.currentTimeMillis()) {
        if (open) write(text, now)
    }

    // Each piece of microphone sound: after a moment, says whether any of it is reaching Orbit
    @Synchronized
    fun sound(level: Float, now: Long = System.currentTimeMillis()) {
        if (!open || soundChecked) return
        loudest = maxOf(loudest, level)
        if (now - beganAt < SOUND_CHECK_MS) return
        soundChecked = true
        write(
            if (loudest <= 0f) tr("Dal microfono non arriva nessun suono")
            else tr("Il microfono sente: volume {1} su 100", (loudest * 100).toInt().coerceIn(1, 100)), now
        )
    }

    // What Google understood arrives in pieces: they grow into one step
    @Synchronized
    fun heard(piece: String, now: Long = System.currentTimeMillis()) {
        if (!open || piece.isBlank()) return
        answered = false
        words = (words + piece).takeLast(120)
        // (with the conversation log switched off, the words themselves aren't kept)
        val text = tr("Ho capito: {1}", if (ConvoLog.enabled) words.trim() else "…")
        val step = wordsStep
        if (step == null) wordsStep = write(text, now) else step.text = text
    }

    @Synchronized
    fun answering(now: Long = System.currentTimeMillis()) {
        if (!open || answered) return
        answered = true
        endWords()
        write(tr("Google risponde"), now)
    }

    @Synchronized
    fun end(why: String, now: Long = System.currentTimeMillis()) {
        add(why, now)
        open = false
    }

    private fun endWords() {
        words = ""
        wordsStep = null
    }

    private fun write(text: String, now: Long): Step {
        val step = Step(now, text)
        steps.addLast(step)
        while (steps.size > KEEP) steps.removeFirst()
        return step
    }

    // The latest step, for the eyes; "" when there's nothing worth showing
    @Synchronized
    fun onEyes(now: Long = System.currentTimeMillis()): String =
        steps.lastOrNull()?.takeIf { overMusic && now - it.at < SHOW_MS }?.text.orEmpty()

    // Newest first, for the settings
    @Synchronized
    fun lines(): List<String> {
        val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT)
        return steps.reversed().map { "${time.format(Date(it.at))}  ${it.text}" }
    }

    @Synchronized
    fun clear() {
        steps.clear()
        open = false
        endWords()
    }
}

// How much a sound must resemble its name when music is on. Over a song its name comes through
// blurred: "maybe" is often all it gets, so that's enough to pause and listen. If songs keep setting
// it off by themselves, it asks for more for a while (but never as much as in a quiet room).
class MusicWakeBar {
    private val empties = ArrayDeque<Long>()  // calls where nobody said anything

    @Synchronized
    fun needed(now: Long): Float {
        while (empties.isNotEmpty() && now - empties.first() > MEMORY_MS) empties.removeFirst()
        return if (empties.size >= 3) CAREFUL else EAR_MAYBE
    }

    @Synchronized
    fun nobodySpoke(now: Long) {
        empties.addLast(now)
    }

    @Synchronized
    fun itWasThem() = empties.clear()

    companion object {
        const val CAREFUL = 0.3f
        const val MEMORY_MS = 10 * 60_000L
    }
}

// Notices when they've said something and no answer comes. Without it the conversation stays open,
// and while one is open Orbit doesn't listen for its name.
class AnswerWatch {
    @Volatile private var firstWordsAt = 0L
    @Volatile private var lastWordsAt = 0L

    fun words(now: Long) {
        if (firstWordsAt == 0L) firstWordsAt = now
        lastWordsAt = now
    }

    fun answered() {
        firstWordsAt = 0L
        lastWordsAt = 0L
    }

    // (the second limit is for words that never stop, like a TV's or a singer's)
    fun givenUp(now: Long): Boolean =
        firstWordsAt != 0L && (now - lastWordsAt > 12_000 || now - firstWordsAt > 45_000)
}
