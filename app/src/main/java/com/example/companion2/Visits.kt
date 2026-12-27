package com.example.companion2

import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// When Orbit speaks first: the hello when you come back, messages kept for someone, gentle
// nudges, calendar heads-ups and the odd daydream. Also what it knows about who's here and the
// day, for the conversation. Everything here runs on the main thread, except aboutPeopleAndDay.
class Visits(
    private val settings: Settings,
    private val gemini: GeminiLive,
    private val tracker: FaceTracker,
    private val sleep: Sleep,
    private val people: People,
    private val calendar: DayCalendar,
    private val weather: Weather,
    private val sounds: Sounds,
    private val music: MusicSense,
    private val scope: CoroutineScope,
    private val online: () -> Boolean,
    private val dozing: () -> Boolean
) {
    private val eventsWarned = mutableSetOf<Long>()  // calendar events it already gave a heads-up for
    // When you sat down (for "time for a stretch"), and when it last suggested one
    private var sittingSince = System.currentTimeMillis()
    private var lastStretchNudge = 0L

    // Someone is in view, after `awayFor` ms with nobody around
    fun present(awayFor: Long) {
        if (awayFor > 5 * 60_000) sittingSince = System.currentTimeMillis()
        // You just sat down after being away: look pleased, and say hello
        if (awayFor > settings.greetAfter * 60_000 && !sleep.asleep && !gemini.active) arrived()
    }

    // You sat down after being away: a double-take, a happy face, maybe the morning weather,
    // and a quick hello
    private fun arrived() {
        tracker.arrivedAt = System.currentTimeMillis()  // occasions show in the eyes again
        if (settings.focusing()) return  // focusing: just let them work
        gemini.showExpression("double_take", 1800)
        scope.launch {
            delay(700)
            sounds.play(Sound.BLIP, 0.8f)
        }
        val today = LocalDate.now().toString()
        if (settings.weatherOn && settings.weatherTown.isNotBlank() &&
            settings.lastWeather != today && LocalTime.now().hour in 5..11
        ) {
            settings.lastWeather = today
            scope.launch {
                delay(2000)
                weather.show()
            }
        }
        if (settings.greet && gemini.hasKey()) {
            if (settings.peopleOn && people.names().isNotEmpty()) {
                // Take a moment to see who it is, so the hello can use their name
                people.refresh()
                scope.launch {
                    delay(1500)
                    if (!gemini.active) gemini.start(greet = greeting())
                }
            } else {
                gemini.start(greet = greeting())
            }
        }
    }

    // Messages for whoever it recognizes (face), said straight away
    private var lastDelivery = 0L
    fun deliverMessages(now: Long) {
        if (!settings.peopleOn || sleep.asleep || !gemini.hasKey() || !online() || now - lastDelivery < 30_000) return
        val here = people.current ?: return
        if (now - people.currentAt > 20_000 || settings.messagesFor(here).isEmpty()) return
        lastDelivery = now
        val list = settings.takeMessages(here)
        val text = "($here is here, and there are messages for them. Greet them by name and pass these on " +
            "now, naturally (who from, roughly when): " + list.joinToString(" ") { "From ${it.from}: \"${it.text}\"." } + ")"
        if (!gemini.tell(text)) gemini.start(greet = text)
    }

    private fun hourMinute(at: Long): String =
        java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
            .format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.US))

    // Gentle nudges: a stretch after two hours at the desk, and bed when it's late
    fun checkNudges() {
        if (!settings.nudges || sleep.asleep || gemini.active || !gemini.hasKey() || settings.focusing()) return
        val now = System.currentTimeMillis()
        if (now - tracker.lastSeen > 60_000) return  // only if you're actually here
        if (now - sittingSince > 2 * 3_600_000L && now - lastStretchNudge > 2 * 3_600_000L) {
            lastStretchNudge = now
            gemini.start(greet = STRETCH_NUDGE)
            return
        }
        val time = LocalTime.now()
        // After midnight still counts as the evening before
        val night = (if (time.hour < 4) LocalDate.now().minusDays(1) else LocalDate.now()).toString()
        if ((time.hour >= 23 || time.hour < 4) && settings.lastLateNudge != night) {
            settings.lastLateNudge = night
            gemini.start(greet = LATE_NUDGE)
        }
    }

    // Now and then (about every 15 minutes on average), it drifts off thinking about its hobby
    fun maybeDaydream() {
        if (!settings.habits || !settings.innerLifeOn || settings.hobby.isBlank()) return
        if (sleep.asleep || gemini.active || dozing() || settings.focusing() || music.playing) return
        if (System.currentTimeMillis() < sounds.hushedUntil || Random.nextInt(30) != 0) return
        gemini.showExpression("daydream", 5000)
        sounds.play(Sound.THINK, 0.4f)
        val thought = tr("…penso a: {1}", settings.hobby)
        gemini.status = thought
        scope.launch {
            delay(6000)
            if (gemini.status == thought) gemini.status = TAP_HINT
        }
    }

    // Calendar heads-up: 10 minutes before an event, a draining ring (and a short sound at the start)
    fun checkCalendar() {
        val now = System.currentTimeMillis()
        for (event in calendar.today()) {
            if (event.allDay || event.id in eventsWarned) continue
            val until = event.start - now
            if (until in 1..10 * 60_000L) {
                if (settings.addReminder(event.start, tr("{1} (inizia ora)", event.title), isEvent = true) == null) {
                    eventsWarned.add(event.id)
                }
            }
        }
    }

    // The arrival greeting: a quick hello, plus (now and then) a mention of today's homework,
    // or (once a day, only if switched on) a glance at you and a kind word about something
    private fun greeting(): String {
        val today = LocalDate.now().toString()
        var text = GREETING.removeSuffix(")")
        // The first hello of the morning mentions the weather, in a sentence
        if (settings.weatherHello && settings.weatherTown.isNotBlank() && settings.lastWeatherHello != today &&
            LocalTime.now().hour in 5..11
        ) {
            settings.lastWeatherHello = today
            text += " After your hello, check get_weather once and mention today's weather in one short sentence."
        }
        // Who's there (if it knows their face)
        people.current?.let { name -> text += " It's $name." }
        // Their birthday: a happy birthday, once
        if (settings.occasion() == "birthday" && settings.lastBirthdayWish != today) {
            settings.lastBirthdayWish = today
            return "$text$BIRTHDAY)"
        }
        // The first hello of the morning: a quick rundown of the day from the calendar
        val events = calendar.describeToday()
        if (events.isNotEmpty() && settings.lastCalendarMorning != today && LocalTime.now().hour < 12) {
            settings.lastCalendarMorning = today
            return "$text After your hello, in one short sentence, tell them what's on today " +
                "(how many things, and the first one). Today: ${events.joinToString("; ")})"
        }
        // A friendship milestone (a week, a month, 100 days, a year…) gets mentioned once
        val days = settings.daysKnown()
        if (days != null && days in MILESTONE_DAYS && settings.lastMilestone != today) {
            settings.lastMilestone = today
            return "$text${milestone(days)})"
        }
        val newest = settings.journalNotes().lastOrNull()
        if (settings.innerLifeOn && newest != null && newest != settings.lastShared) {
            settings.lastShared = newest
            text += SHARE_HOMEWORK
        } else if (settings.noticeThings && settings.vision && settings.lastNoticed != today) {
            settings.lastNoticed = today
            text += NOTICE
        }
        return "$text)"
    }

    // Background for the conversation: who it knows and who's here, and today's calendar
    fun aboutPeopleAndDay(): String = buildString {
        // Messages waiting (names only; the messages come with get_messages)
        val waiting = settings.messageList().groupBy { it.to }
        if (waiting.isNotEmpty()) {
            append(
                "Messages are waiting for: " + waiting.entries.joinToString { "${it.key} (${it.value.size})" } +
                    ". If one of them is talking to you (they say who they are, ask for messages, or it's " +
                    "them in front of you), call get_messages with their name and pass them on. "
            )
        }
        // Messages they left that have been delivered: tell them once
        val sender = people.current ?: settings.userName
        if (sender.isNotBlank()) {
            val done = settings.takeReceipts(sender)
            if (done.isNotEmpty()) {
                append(
                    "Early on, tell them briefly that " + done.joinToString("; ") {
                        "${it.to} got their message (\"${it.text}\") at ${hourMinute(it.at)}"
                    } + ". "
                )
            }
        }
        if (isNotEmpty()) append("\n\n")
        if (settings.peopleOn) {
            val names = people.names()
            if (names.isNotEmpty()) {
                append("People you know by face: ${names.joinToString()}. ")
                val here = people.current
                append(if (here != null) "The person in front of you now is $here. " else "")
                append(
                    "When you save a memory about a particular person, start the note with their " +
                        "name, and use what you remember about whoever is in front of you."
                )
            }
        }
        val events = calendar.describeToday()
        if (events.isNotEmpty()) {
            if (isNotEmpty()) append("\n\n")
            append("Their calendar today:")
            events.forEach { append("\n- $it") }
        }
    }
}
