package com.example.companion2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaceTest {
    @Test fun eyesAreSmoothWheneverSomeoneIsThereOrTalking() {
        assertEquals(0L, eyesRest(Mood.IDLE, eyesShut = false, someoneHere = true, busy = false))
        for (mood in listOf(Mood.LISTENING, Mood.HEARING, Mood.THINKING, Mood.SPEAKING)) {
            assertEquals(0L, eyesRest(mood, eyesShut = false, someoneHere = false, busy = false))
        }
    }

    @Test fun eyesSlowDownWhenNobodyWouldNotice() {
        val alone = eyesRest(Mood.IDLE, eyesShut = false, someoneHere = false, busy = false)
        val asleep = eyesRest(Mood.ASLEEP, eyesShut = true, someoneHere = false, busy = false)
        assertTrue(alone > 0)
        assertTrue(asleep > alone)
        assertEquals(asleep, eyesRest(Mood.DOZING, eyesShut = true, someoneHere = false, busy = false))
    }

    @Test fun movesAndClosingEyesStaySmooth() {
        assertEquals(0L, eyesRest(Mood.IDLE, eyesShut = false, someoneHere = false, busy = true))
        assertEquals(0L, eyesRest(Mood.ASLEEP, eyesShut = false, someoneHere = false, busy = false))
    }

    @Test fun faceChecksFollowWhatIsGoingOn() {
        assertEquals(1000L, faceCheckGap(asleep = true, resting = true, seesFace = true, neckOn = true))
        assertEquals(500L, faceCheckGap(asleep = false, resting = true, seesFace = true, neckOn = true))
        assertEquals(200L, faceCheckGap(asleep = false, resting = false, seesFace = false, neckOn = true))
        assertEquals(0L, faceCheckGap(asleep = false, resting = false, seesFace = true, neckOn = true))
        assertTrue(faceCheckGap(asleep = false, resting = false, seesFace = true, neckOn = false) < 100L)
    }
}
