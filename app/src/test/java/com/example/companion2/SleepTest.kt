package com.example.companion2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTest {
    private val sleep = Sleep()

    @Test
    fun wakesWhenYouComeBackButNotWhileYouAreStillThere() {
        sleep.fallAsleep(privacy = false, now = 0)
        assertFalse(sleep.sawFace(5_000))    // still sitting there
        assertFalse(sleep.sawFace(24_000))   // never gone for 20 seconds
        assertTrue(sleep.sawFace(45_000))    // back after 21 seconds away
    }

    @Test
    fun privacySleepIgnoresFaces() {
        sleep.fallAsleep(privacy = true, now = 0)
        assertFalse(sleep.sawFace(60_000))
        sleep.wake()
        assertFalse(sleep.asleep || sleep.privacy)
    }

    @Test
    fun theNightWakesOnlyWhatItPutToSleep() {
        assertEquals(Sleep.Change.SLEEP, sleep.night(isNight = true, sleepsAtNight = true))
        sleep.fallAsleep(privacy = false, now = 0)
        assertEquals(Sleep.Change.NONE, sleep.night(isNight = true, sleepsAtNight = true))
        assertEquals(Sleep.Change.WAKE, sleep.night(isNight = false, sleepsAtNight = true))

        val byHand = Sleep()
        byHand.fallAsleep(privacy = false, now = 0)
        assertEquals(Sleep.Change.NONE, byHand.night(isNight = true, sleepsAtNight = true))
        assertEquals(Sleep.Change.NONE, byHand.night(isNight = false, sleepsAtNight = true))
    }

    @Test
    fun theNightDoesNothingWhenItsNotSetToSleep() {
        assertEquals(Sleep.Change.NONE, sleep.night(isNight = true, sleepsAtNight = false))
        assertEquals(Sleep.Change.NONE, sleep.night(isNight = false, sleepsAtNight = false))
    }

    @Test
    fun tooHotSleepsWithTheCameraOffUntilItCoolsDown() {
        assertEquals(Sleep.Change.NONE, sleep.heat(1))
        assertEquals(Sleep.Change.PRIVATE_SLEEP, sleep.heat(2))
        sleep.fallAsleep(privacy = true, now = 0)
        assertEquals(Sleep.Change.NONE, sleep.heat(2))
        assertEquals(Sleep.Change.WAKE, sleep.heat(1))
    }

    @Test
    fun alreadyAwakeAgainNeedsNoWaking() {
        assertEquals(Sleep.Change.PRIVATE_SLEEP, sleep.heat(2))
        sleep.fallAsleep(privacy = true, now = 0)
        sleep.wake()  // you double-tapped
        assertEquals(Sleep.Change.NONE, sleep.heat(0))
    }
}
