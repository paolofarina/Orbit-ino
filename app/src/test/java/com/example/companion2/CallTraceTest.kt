package com.example.companion2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CallTraceTest {
    @Before fun empty() {
        CallTrace.clear()
        ConvoLog.enabled = true
    }

    private fun steps() = CallTrace.lines().reversed().map { it.substringAfter("  ") }

    @Test fun showsEveryStepOfACall() {
        CallTrace.begin("Forse", music = true, now = 0)
        CallTrace.sound(0.2f, 100)
        CallTrace.sound(0.1f, 2600)
        CallTrace.heard("che ore", 3000)
        CallTrace.heard(" sono", 3200)
        CallTrace.answering(4000)
        CallTrace.answering(4100)
        CallTrace.end("Fine", 9000)
        assertEquals(
            listOf("Forse", "Il microfono sente: volume 20 su 100", "Ho capito: che ore sono", "Google risponde", "Fine"),
            steps()
        )
    }

    @Test fun aSilentMicrophoneIsSaidPlainly() {
        CallTrace.begin("Forse", music = true, now = 0)
        CallTrace.sound(0f, 2600)
        assertEquals("Dal microfono non arriva nessun suono", steps().last())
    }

    @Test fun onlyCallsOverMusicShowOnTheEyes() {
        CallTrace.begin("Tocco", music = false, now = 0)
        assertEquals("", CallTrace.onEyes(100))
        CallTrace.begin("Forse", music = true, now = 200)
        assertEquals("Forse", CallTrace.onEyes(300))
        assertEquals("", CallTrace.onEyes(6000))
    }

    @Test fun nothingIsNotedOutsideACall() {
        CallTrace.add("Ti ascolto")
        assertTrue(steps().isEmpty())
    }

    @Test fun wordsAreNotKeptWithTheLogOff() {
        ConvoLog.enabled = false
        CallTrace.begin("Forse", music = true, now = 0)
        CallTrace.heard("segreto", 100)
        assertFalse(steps().any { "segreto" in it })
        ConvoLog.enabled = true
    }

    @Test fun songsThatKeepCallingItRaiseTheBarForAWhile() {
        val bar = MusicWakeBar()
        assertEquals(EAR_MAYBE, bar.needed(0), 0f)
        repeat(3) { bar.nobodySpoke(it * 1000L) }
        assertEquals(MusicWakeBar.CAREFUL, bar.needed(5000), 0f)
        assertEquals(EAR_MAYBE, bar.needed(5000 + MusicWakeBar.MEMORY_MS), 0f)
        repeat(3) { bar.nobodySpoke(0) }
        bar.itWasThem()
        assertEquals(EAR_MAYBE, bar.needed(1), 0f)
    }

    @Test fun givesUpOnlyWhenWordsGetNoAnswer() {
        val watch = AnswerWatch()
        assertFalse(watch.givenUp(100_000))
        watch.words(1000)
        assertFalse(watch.givenUp(10_000))
        assertTrue(watch.givenUp(14_000))
        watch.answered()
        assertFalse(watch.givenUp(60_000))
        for (t in 100_000L..146_000L step 2000) watch.words(t)
        assertTrue(watch.givenUp(146_000))
    }
}
