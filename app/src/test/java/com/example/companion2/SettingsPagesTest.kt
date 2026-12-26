package com.example.companion2

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsPagesTest {
    private val rome = ZoneId.of("Europe/Rome")
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(rome).toInstant().toEpochMilli()

    @Test fun choosingAPowerModeReadsBackAsTheSameMode() {
        for (mode in PowerMode.entries) assertEquals(mode, powerModeFor(mode.keepScreenOn, mode.sleepAfterDoze))
    }

    @Test fun timingsSavedByOlderVersionsStillMatchAMode() {
        assertEquals(PowerMode.SAVING, powerModeFor(keepScreenOn = false, sleepAfterDoze = 0f))
        assertEquals(PowerMode.BALANCED, powerModeFor(keepScreenOn = true, sleepAfterDoze = 45f))
    }

    @Test fun everyPageLeadsBackToAMainSection() {
        val sections = Page.entries.filter { it.parent == null }
        assertEquals(7, sections.size)
        for (page in Page.entries) assertTrue(page.name, page.section in sections)
        assertEquals(Page.ADVANCED, Page.NECK.section)
    }

    @Test fun reminderTimesReadNaturally() {
        val now = at(26, 23, 30)
        assertEquals("tra 1 min", whenText(now + 5_000, now, rome))
        assertEquals("tra 7 min", whenText(now + 7 * 60_000, now, rome))
        assertEquals("domani alle 07:00", whenText(at(27, 7), now, rome))
        assertEquals("oggi alle 18:05", whenText(at(26, 18, 5), at(26, 9), rome))
        assertTrue(whenText(at(29, 9), now, rome).endsWith("alle 09:00"))
    }

    @Test fun nightHoursShowTwoDigits() {
        assertEquals("07:00", clockHour(7f))
        assertEquals("22:00", clockHour(22f))
    }
}
