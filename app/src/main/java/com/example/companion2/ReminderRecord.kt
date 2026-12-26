package com.example.companion2

internal data class ReminderRecord(val at: Long, val setAt: Long, val what: String, val isTimer: Boolean = false)

internal fun decodeReminders(raw: String): List<ReminderRecord> = raw.lines().mapNotNull { line ->
    val parts = line.split('|', limit = 4)
    val at = parts[0].toLongOrNull() ?: return@mapNotNull null
    val setAt = parts.getOrNull(1)?.toLongOrNull()
    if (parts.size == 4 && setAt != null && parts[2] in listOf("T", "R"))
        ReminderRecord(at, setAt, parts[3], parts[2] == "T")
    else if (parts.size >= 3 && setAt != null) {
        val label = parts.drop(2).joinToString("|")
        ReminderRecord(at, setAt, label, label.contains("timer", ignoreCase = true))
    } else ReminderRecord(at, at, line.substringAfter('|'))
}.sortedBy { it.at }

internal fun encodeReminders(records: List<ReminderRecord>): String =
    records.sortedBy { it.at }.joinToString("\n") { "${it.at}|${it.setAt}|${if (it.isTimer) "T" else "R"}|${it.what}" }

internal fun dueReminders(records: List<ReminderRecord>, now: Long) =
    records.filter { it.at <= now }

internal fun nextReminder(records: List<ReminderRecord>) = records.minByOrNull { it.at }

internal fun nextCountdown(records: List<ReminderRecord>, now: Long) =
    records.filter { it.isTimer && it.at > now }.minByOrNull { it.at }

internal fun shortTimerActive(records: List<ReminderRecord>, now: Long, thresholdMinutes: Int): Boolean =
    thresholdMinutes > 0 && records.any {
        it.isTimer && it.at > now && it.at - it.setAt in 1L..(thresholdMinutes * 60_000L)
    }

internal fun countdownText(remainingMs: Long): String {
    val seconds = (remainingMs.coerceAtLeast(0L) + 999L) / 1000L
    val minutes = seconds / 60L
    val tail = (seconds % 60L).toString().padStart(2, '0')
    return if (minutes >= 60L) "${minutes / 60L}:${(minutes % 60L).toString().padStart(2, '0')}:$tail"
    else "${minutes.toString().padStart(2, '0')}:$tail"
}

// Exactly one relative unit. Keep fractional minutes compatible and never round a positive duration down.
internal fun relativeDurationSeconds(seconds: Double?, minutes: Double?): Long? {
    if ((seconds == null) == (minutes == null)) return null
    val value = seconds ?: (minutes!! * 60.0)
    if (!value.isFinite() || value < 1.0 || value > Int.MAX_VALUE.toDouble()) return null
    return kotlin.math.ceil(value - 0.000000001).toLong()
}
