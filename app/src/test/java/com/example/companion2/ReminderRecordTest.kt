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

    @Test fun emptyRecordsHaveNoAlarm() {
        assertNull(nextReminder(decodeReminders("")))
    }
}
