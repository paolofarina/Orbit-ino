package com.example.companion2

import org.junit.Assert.*
import org.junit.Test

class ReminderRecordTest {
    @Test fun persistsAndOrdersMultipleEntries() {
        val records = listOf(ReminderRecord(300, 10, "Pasta"), ReminderRecord(200, 15, "Forno"))
        assertEquals(records.reversed(), decodeReminders(encodeReminders(records)))
        assertEquals(records[1], nextReminder(records))
    }

    @Test fun dueBatchAndFutureRemainSeparate() {
        val records = listOf(ReminderRecord(100, 1, "A"), ReminderRecord(100, 2, "B"), ReminderRecord(300, 3, "C"))
        assertEquals(records.take(2), dueReminders(records, 100))
        assertEquals(listOf(records.last()), records - dueReminders(records, 100).toSet())
    }

    @Test fun oldStoredRemindersStillWork() {
        assertEquals(listOf(ReminderRecord(42, 42, "Latte")), decodeReminders("42|Latte\nbroken"))
    }

    @Test fun shortTimerUsesOriginalDurationAndNotReminders() {
        val short = ReminderRecord(900_000, 0, "Pasta", true)
        val long = ReminderRecord(1_200_000, 0, "Forno", true)
        val reminder = ReminderRecord(100_000, 0, "Telefonare")
        assertTrue(shortTimerActive(listOf(short), 100, 15))
        assertFalse(shortTimerActive(listOf(long), 1_100_000, 15))
        assertFalse(shortTimerActive(listOf(reminder), 100, 15))
        assertFalse(shortTimerActive(listOf(short), 100, 0))
        assertFalse(shortTimerActive(listOf(short), 900_000, 15))
        assertEquals(short, nextCountdown(listOf(reminder, long, short), 100))
        assertEquals(listOf(short), decodeReminders(encodeReminders(listOf(short))))
    }

    @Test fun countdownRoundsUpAndShowsHours() {
        assertEquals("00:01", countdownText(1))
        assertEquals("02:00", countdownText(120_000))
        assertEquals("1:00:00", countdownText(3_600_000))
        assertEquals("00:00", countdownText(0))
    }

    @Test fun shortDurationsAndFractionalMinutesAreSupported() {
        assertEquals(1L, relativeDurationSeconds(1.0, null))
        assertEquals(10L, relativeDurationSeconds(10.0, null))
        assertEquals(30L, relativeDurationSeconds(30.0, null))
        assertEquals(90L, relativeDurationSeconds(90.0, null))
        assertEquals(10L, relativeDurationSeconds(null, 1.0 / 6.0))
        assertEquals(30L, relativeDurationSeconds(null, 0.5))
        assertEquals(60L, relativeDurationSeconds(null, 1.0))
        assertNull(relativeDurationSeconds(0.0, null))
        assertNull(relativeDurationSeconds(-30.0, null))
        assertNull(relativeDurationSeconds(Double.NaN, null))
        assertNull(relativeDurationSeconds(30.0, 0.5))
        assertNull(relativeDurationSeconds(null, null))
    }

    @Test fun emptyRecordsHaveNoAlarm() {
        assertNull(nextReminder(decodeReminders("")))
    }
}
