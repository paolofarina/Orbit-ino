package com.example.companion2

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

// isEvent = from the phone's calendar: announced with one short sound instead of a ringing alarm
internal data class ReminderRecord(
    val at: Long, val setAt: Long, val what: String, val isTimer: Boolean = false, val isEvent: Boolean = false
)

internal fun decodeReminders(raw: String): List<ReminderRecord> = raw.lines().mapNotNull { line ->
    val parts = line.split('|', limit = 4)
    val at = parts[0].toLongOrNull() ?: return@mapNotNull null
    val setAt = parts.getOrNull(1)?.toLongOrNull()
    if (parts.size == 4 && setAt != null && parts[2] in listOf("T", "R", "C"))
        ReminderRecord(at, setAt, parts[3], isTimer = parts[2] == "T", isEvent = parts[2] == "C")
    else if (parts.size >= 3 && setAt != null) {
        val label = parts.drop(2).joinToString("|")
        ReminderRecord(at, setAt, label, label.contains("timer", ignoreCase = true))
    } else ReminderRecord(at, at, line.substringAfter('|'))
}.sortedBy { it.at }

internal fun encodeReminders(records: List<ReminderRecord>): String =
    records.sortedBy { it.at }.joinToString("\n") { "${it.at}|${it.setAt}|${if (it.isTimer) "T" else if (it.isEvent) "C" else "R"}|${it.what}" }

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

// A clock time as Gemini may write it: "07:00", "7:00", "7", "19.30", "7:30 PM". Null if it isn't one.
internal fun parseClockTime(text: String): LocalTime? {
    val match = Regex("""(\d{1,2})(?:[:.](\d{2}))?(?:[:.]\d{2})?\s*([ap])?\.?(?:m\.?)?""")
        .matchEntire(text.trim().lowercase()) ?: return null
    val (hourText, minuteText, half) = match.destructured
    val hour = hourText.toInt()
    val minute = minuteText.ifEmpty { "0" }.toInt()
    if (minute > 59) return null
    return when {
        half.isEmpty() -> if (hour <= 23) LocalTime.of(hour, minute) else null
        hour !in 1..12 -> null
        else -> LocalTime.of(hour % 12 + if (half == "p") 12 else 0, minute)
    }
}

// When a clock time comes round: on the given day, or else the next time it does.
internal fun clockTimeDue(now: ZonedDateTime, time: LocalTime, date: LocalDate?): ZonedDateTime {
    val at = (date ?: now.toLocalDate()).atTime(time).atZone(now.zone)
    return if (date == null && !at.isAfter(now)) at.plusDays(1) else at
}

// The volume an alarm rings at: a very low (or silent) alarm volume is raised so it can be heard.
internal fun audibleAlarmVolume(current: Int, max: Int): Int = maxOf(current, (max * 0.3f).toInt().coerceAtLeast(1))
