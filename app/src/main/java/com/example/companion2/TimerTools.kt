package com.example.companion2

import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import org.json.JSONObject

// Where timers, reminders and alarms are kept (Settings, or a stand-in for the tests)
interface Reminders {
    fun reminderList(): List<Pair<Long, String>>
    // null = saved and scheduled; otherwise why not. isEvent: from the calendar, so only a short sound
    fun addReminder(at: Long, what: String, isTimer: Boolean = false, isEvent: Boolean = false): String?
    fun removeReminder(reminder: Pair<Long, String>): Boolean
    // Something that could keep an alarm from being heard, or null
    fun alarmWarning(): String?
}

// Timers, reminders and alarms by voice. Gemini waits for the answer, so it can confirm the time.
internal fun timerTools(reminders: Reminders, now: () -> ZonedDateTime = { ZonedDateTime.now() }) = listOf(
    VoiceTool(
        declare(
            "set_reminder",
            "Set a reminder, timer or alarm clock (Italian: sveglia) when the person asks (\"remind me in 20 minutes to…\", " +
                "\"set a 5 minute timer\", \"set a 10 second timer\", \"remind me at 3 pm…\", \"svegliami alle 7\"). " +
                "It rings once: repeating alarms aren't supported, so say so if they ask for one. " +
                "Supply exactly one of in_seconds, in_minutes or at. Prefer in_seconds for all countdowns; " +
                "1 second or more is supported, including 10 and 30 seconds. Set is_timer true for a countdown, false for a reminder.",
            "what" to input("string", "What it's for, e.g. \"check the oven\" or \"5 minute timer\"."),
            "is_timer" to input("boolean", "True for a countdown timer; false for a reminder or appointment."),
            "in_seconds" to input("number", "Total seconds from now, minimum 1. For 10 seconds use 10; for 1 minute and 30 seconds use 90."),
            "in_minutes" to input("number", "Minutes from now; optional alternative to in_seconds, supports fractions."),
            "at" to input("string", "A clock time, 24-hour \"HH:MM\" (next time it comes round, unless date is given)."),
            "date" to input("string", "Only with at, when they name a day (tomorrow, Monday…): that day as \"YYYY-MM-DD\"."),
            optional = setOf("in_seconds", "in_minutes", "at", "date"),
            waits = true
        )
    ) { args -> setReminder(reminders, args, now()) },
    VoiceTool(
        declare(
            "cancel_reminder", "Cancel a reminder, timer or alarm when the person asks.",
            "what" to input("string", "Words from the reminder to cancel, or \"all\"."),
            waits = true
        )
    ) { args -> cancelReminder(reminders, args) }
)

// Works out when a reminder is due, saves it, and says what was set (for Gemini to confirm)
private fun setReminder(reminders: Reminders, args: JSONObject, now: ZonedDateTime): String {
    val what = args.optString("what").trim().ifBlank { "Timer" }
    // Gemini sometimes fills in the fields it doesn't need with 0 or nothing: those don't count
    fun amount(key: String) = args.optDouble(key).takeUnless { it.isNaN() || it == 0.0 }
    fun words(key: String) = args.optString(key).trim().takeUnless { it.isEmpty() || it == "null" }
    val seconds = amount("in_seconds")
    val minutes = amount("in_minutes")
    val clockTime = words("at")
    val relative = seconds != null || minutes != null
    if (relative && clockTime != null) return "Timer NON impostato: usa soltanto una durata oppure un orario."
    val duration = if (relative) relativeDurationSeconds(seconds, minutes)
        ?: return "Timer NON impostato: indica una sola durata valida di almeno un secondo." else null
    val due = when {
        duration != null -> now.plusSeconds(duration)
        clockTime != null -> {
            val time = parseClockTime(clockTime) ?: return "Couldn't understand the time. Ask them again."
            val date = words("date")?.let {
                try {
                    LocalDate.parse(it)
                } catch (e: DateTimeParseException) {
                    return "Couldn't understand the day. Ask them again."
                }
            }
            clockTimeDue(now, time, date)
        }
        else -> return "No time given. Ask them when."
    }
    if (!due.isAfter(now)) return "That time is now or already past. Ask them again."
    val isTimer = relative && args.optBoolean("is_timer", what.contains("timer", ignoreCase = true))
    reminders.addReminder(due.toInstant().toEpochMilli(), what, isTimer)?.let { return "Timer NON impostato: $it" }
    val warning = reminders.alarmWarning()?.let { " Avvisa anche di questo: $it" }.orEmpty()
    if (duration != null) return "Impostato con successo: \"$what\", durata $duration secondi. Conferma brevemente nella durata richiesta.$warning"
    val clock = DateTimeFormatter.ofPattern("EEEE HH:mm", Locale.ITALY).format(due)
    return "Impostato con successo: \"$what\" alle $clock. Conferma brevemente, con il giorno se non è oggi.$warning"
}

private fun cancelReminder(reminders: Reminders, args: JSONObject): String {
    val words = args.optString("what").trim().lowercase()
    if (words.isBlank()) return "Chiedi quale timer annullare."
    val pending = reminders.reminderList()
    val gone = if (words == "all") pending else pending.filter { it.second.lowercase().contains(words) }
    if (gone.isEmpty()) return "No reminder matched. Pending: ${pending.joinToString { it.second }.ifEmpty { "none" }}"
    val cancelled = gone.filter { reminders.removeReminder(it) }
    return if (cancelled.size == gone.size) "Cancelled: ${cancelled.joinToString { it.second }}."
    else "Annullamento parziale o non riuscito. Rimangono: ${reminders.reminderList().joinToString { it.second }}."
}
