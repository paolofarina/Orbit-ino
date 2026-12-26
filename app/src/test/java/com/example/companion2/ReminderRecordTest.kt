package com.example.companion2

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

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

    @Test fun calendarEventsStayDistinctFromAlarms() {
        val event = ReminderRecord(500, 1, "Dentista (inizia ora)", isEvent = true)
        val alarm = ReminderRecord(500, 1, "Sveglia")
        assertEquals(setOf(event, alarm), decodeReminders(encodeReminders(listOf(event, alarm))).toSet())
        assertEquals(listOf(alarm), decodeReminders("500|1|R|Sveglia"))
    }

    @Test fun clockTimesAreUnderstoodHoweverTheyAreWritten() {
        assertEquals(LocalTime.of(7, 0), parseClockTime("07:00"))
        assertEquals(LocalTime.of(7, 0), parseClockTime("7:00"))
        assertEquals(LocalTime.of(7, 0), parseClockTime(" 7 "))
        assertEquals(LocalTime.of(19, 30), parseClockTime("19.30"))
        assertEquals(LocalTime.of(19, 30), parseClockTime("19:30:00"))
        assertEquals(LocalTime.of(19, 30), parseClockTime("7:30 PM"))
        assertEquals(LocalTime.of(0, 15), parseClockTime("12:15 a.m."))
        assertEquals(LocalTime.of(12, 0), parseClockTime("12 pm"))
        for (bad in listOf("", "24:00", "7:60", "13 pm", "0 am", "domani", "7:5")) assertNull(bad, parseClockTime(bad))
    }

    @Test fun clockTimesRingOnTheRightDay() {
        val now = ZonedDateTime.of(2026, 12, 26, 6, 0, 0, 0, ZoneId.of("Europe/Rome"))
        val seven = LocalTime.of(7, 0)
        assertEquals(now.plusHours(1), clockTimeDue(now, seven, null))
        assertEquals(now.plusHours(23), clockTimeDue(now, LocalTime.of(5, 0), null))
        assertEquals(now.plusDays(1), clockTimeDue(now, LocalTime.of(6, 0), null))
        assertEquals(now.plusHours(25), clockTimeDue(now, seven, LocalDate.of(2026, 12, 27)))
        // A named day that has passed is left in the past, so the caller can ask again
        assertTrue(clockTimeDue(now, seven, LocalDate.of(2026, 12, 25)).isBefore(now))
    }

    @Test fun silentAlarmVolumeIsRaisedAndANormalOneIsLeftAlone() {
        assertEquals(4, audibleAlarmVolume(0, 16))
        assertEquals(4, audibleAlarmVolume(1, 16))
        assertEquals(10, audibleAlarmVolume(10, 16))
        assertEquals(1, audibleAlarmVolume(0, 2))
    }
}
