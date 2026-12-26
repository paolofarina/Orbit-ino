package com.example.companion2

internal data class ReminderRecord(val at: Long, val setAt: Long, val what: String)

internal fun decodeReminders(raw: String): List<ReminderRecord> = raw.lines().mapNotNull { line ->
    val parts = line.split('|', limit = 3)
    val at = parts[0].toLongOrNull() ?: return@mapNotNull null
    val setAt = parts.getOrNull(1)?.toLongOrNull()
    if (parts.size == 3 && setAt != null) ReminderRecord(at, setAt, parts[2])
    else ReminderRecord(at, at, line.substringAfter('|'))
}.sortedBy { it.at }

internal fun encodeReminders(records: List<ReminderRecord>): String =
    records.sortedBy { it.at }.joinToString("\n") { "${it.at}|${it.setAt}|${it.what}" }

internal fun dueReminders(records: List<ReminderRecord>, now: Long) =
    records.filter { it.at <= now }

internal fun nextReminder(records: List<ReminderRecord>) = records.minByOrNull { it.at }
