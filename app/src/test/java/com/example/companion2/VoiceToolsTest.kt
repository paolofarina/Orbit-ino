package com.example.companion2

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// What each voice command does, with stand-ins for the phone. No Gemini and no Android needed.
class VoiceToolsTest {
    private val now = ZonedDateTime.of(2026, 12, 27, 18, 30, 0, 0, ZoneId.of("Europe/Rome"))

    private class FakeReminders : Reminders {
        val list = mutableListOf<Pair<Long, String>>()
        var timer: Boolean? = null
        var problem: String? = null
        var warning: String? = null
        override fun reminderList() = list.toList()
        override fun addReminder(at: Long, what: String, isTimer: Boolean, isEvent: Boolean): String? {
            if (problem == null) list.add(at to what)
            timer = isTimer
            return problem
        }
        override fun removeReminder(reminder: Pair<Long, String>) = list.remove(reminder)
        override fun alarmWarning() = warning
    }

    private class FakeMusic(val says: String) : MusicPlayer {
        var asked = ""
        private fun did(what: String): String { asked = what; return says }
        override fun play(query: String) = did("play $query")
        override fun playRadio(what: String) = did("radio $what")
        override fun playSounds(kind: String) = did("sounds $kind")
        override fun control(action: String) = did("control $action")
        override fun describe() = did("describe")
        override fun sleepTimer(minutes: Double) = did("sleep $minutes")
    }

    private class FakeMemories : Memories {
        override var memoryOn = true
        override var diaryOn = true
        override var innerLifeOn = false
        override var userName = ""
        override var birthday = ""
        override var hobby = ""
        val notes = mutableListOf<String>()
        val moments = mutableListOf<String>()
        val messages = mutableListOf<Settings.Message>()
        var diary = listOf<String>()
        override fun addMemory(note: String) { notes.add(note) }
        override fun removeMemory(note: String) { notes.remove(note) }
        override fun addMoment(note: String) { moments.add(note) }
        override fun diaryList() = diary
        override fun addMessage(to: String, from: String, text: String) {
            messages.add(Settings.Message(System.currentTimeMillis(), to, from, text))
        }
        override fun takeMessages(name: String) = messages.filter { it.to == name }.also { messages.removeAll(it) }
    }

    private class FakeCharacter : Character {
        override var personality = "calmo"
        override var verbosity = "balanced"
        override var speechSpeed = "normal"
        override var greet = false
    }

    private class FakeAbilities(
        override val peopleOn: Boolean = false, override val neckOn: Boolean = false,
        override val screenLookOn: Boolean = true, override val screenBackCamera: Boolean = false
    ) : Abilities

    private fun List<VoiceTool>.use(name: String, args: String = "{}") = ToolBox(this).find(name)!!.answer(JSONObject(args))

    private fun body(abilities: Abilities = FakeAbilities(), acts: MutableList<String> = mutableListOf()) =
        bodyTools(abilities, { name, _ -> acts.add(name) }, { "You can see them." }, { true }, { null })

    // ---- Timers ----

    @Test fun aTimerIsSetForTheRightMoment() {
        val reminders = FakeReminders()
        val said = timerTools(reminders) { now }.use("set_reminder", """{"what":"pasta","is_timer":true,"in_seconds":90}""")!!
        assertEquals(now.toInstant().toEpochMilli() + 90_000 to "pasta", reminders.list.single())
        assertEquals(true, reminders.timer)
        assertTrue(said, said.startsWith("Impostato con successo") && "90 secondi" in said)
    }

    @Test fun unusedFieldsFilledWithZeroDontCount() {
        val reminders = FakeReminders()
        timerTools(reminders) { now }.use("set_reminder", """{"what":"sveglia","is_timer":false,"in_seconds":0,"in_minutes":0,"at":"7:00"}""")
        val due = Instant.ofEpochMilli(reminders.list.single().first).atZone(now.zone)
        assertEquals(now.plusDays(1).withHour(7).withMinute(0), due)
        assertEquals(false, reminders.timer)
    }

    @Test fun aTimerThatCantBeSetIsNeverConfirmed() {
        val reminders = FakeReminders()
        val tools = timerTools(reminders) { now }
        for (args in listOf("""{"what":"x"}""", """{"what":"x","in_seconds":10,"at":"7:00"}""", """{"what":"x","in_seconds":10,"in_minutes":1}""",
            """{"what":"x","at":"boh"}""", """{"what":"x","at":"10:00","date":"2026-12-01"}""")) {
            val said = tools.use("set_reminder", args)!!
            assertFalse("$args: $said", said.startsWith("Impostato"))
        }
        assertTrue(reminders.list.isEmpty())
        reminders.problem = "permesso negato"
        assertEquals("Timer NON impostato: permesso negato", tools.use("set_reminder", """{"what":"x","in_seconds":10}"""))
    }

    @Test fun anAlarmThatMightNotBeHeardSaysSo() {
        val reminders = FakeReminders().apply { warning = "volume a zero" }
        assertTrue("volume a zero" in timerTools(reminders) { now }.use("set_reminder", """{"what":"x","in_minutes":5}""")!!)
    }

    @Test fun cancellingTakesTheMatchingOnesOnly() {
        val reminders = FakeReminders().apply { list += listOf(1L to "Pasta", 2L to "forno") }
        val tools = timerTools(reminders) { now }
        assertEquals("Cancelled: Pasta.", tools.use("cancel_reminder", """{"what":"pasta"}"""))
        assertEquals(listOf(2L to "forno"), reminders.list.toList())
        assertTrue("forno" in tools.use("cancel_reminder", """{"what":"doccia"}""")!!)
        tools.use("cancel_reminder", """{"what":"all"}""")
        assertTrue(reminders.list.isEmpty())
    }

    // ---- Music and weather ----

    @Test fun startingMusicMakesTheConversationGiveWay() {
        var started = 0
        val radio = FakeMusic("Playing jazz")
        val said = musicTools({ radio }) { started++ }.use("play_radio", """{"what":"jazz"}""")!!
        assertEquals("radio jazz", radio.asked)
        assertEquals(1, started)
        assertTrue("The conversation closes" in said)
    }

    @Test fun musicThatDidntStartKeepsTheConversationOpen() {
        var started = 0
        val tools = musicTools({ FakeMusic("Couldn't open the music app") }) { started++ }
        tools.use("play_music", """{"query":"x"}""")
        musicTools({ FakeMusic("Done: pause") }) { started++ }.use("music", """{"action":"pause"}""")
        musicTools({ null }) { started++ }.use("play_sounds", """{"kind":"rain"}""")
        assertEquals(0, started)
        musicTools({ FakeMusic("Done: resume") }) { started++ }.use("music", """{"action":"resume"}""")
        assertEquals(1, started)
    }

    @Test fun weatherAsksForTheRightDay() {
        val asked = mutableListOf<String>()
        val forecasts = object : Forecasts {
            override fun setTown(town: String) = "town".also { asked.add(town) }
            override fun report(wanted: String) = "sun".also { asked.add(wanted) }
        }
        val tools = weatherTools { forecasts }
        assertEquals("sun", tools.use("get_weather"))
        tools.use("get_weather", """{"when":"saturday"}""")
        tools.use("set_location", """{"town":"Torino"}""")
        assertEquals(listOf("now", "saturday", "Torino"), asked)
        assertEquals("Weather isn't available", weatherTools { null }.use("get_weather"))
    }

    // ---- Memory and character ----

    @Test fun notesAreRememberedAndForgottenByTheirNumber() {
        val memories = FakeMemories()
        val tools = memoryTools(memories) { listOf("uno", "due") }
        memories.notes += listOf("uno", "due")
        assertNull(tools.use("remember", """{"note":" tre "}"""))
        tools.use("forget", """{"number":2}""")
        tools.use("forget", """{"number":9}""")
        assertEquals(listOf("uno", "tre"), memories.notes.toList())
    }

    @Test fun messagesReachTheRightPersonOnce() {
        val memories = FakeMemories().apply { userName = "Anna" }
        val tools = memoryTools(memories) { emptyList() }
        tools.use("leave_message", """{"to":"Luca","message":"cena pronta"}""")
        val passed = tools.use("get_messages", """{"name":"Luca"}""")!!
        assertTrue(passed, "From Anna (just now): \"cena pronta\"" in passed)
        assertEquals("No messages for them.", tools.use("get_messages", """{"name":"Luca"}"""))
        assertEquals("Ask who it's for and what to say.", tools.use("leave_message", """{"to":"Luca"}"""))
    }

    @Test fun theDiaryIsSearchedByWordOrMonth() {
        val memories = FakeMemories().apply { diary = listOf("2026-10-02: il viaggio", "2026-11-03: la cucina") }
        val tools = memoryTools(memories) { emptyList() }
        assertEquals("2026-10-02: il viaggio", tools.use("search_diary", """{"words":"2026-10"}"""))
        assertEquals("2026-11-03: la cucina", tools.use("search_diary", """{"words":"Cucina"}"""))
        assertEquals("Nothing in your diary about that.", tools.use("search_diary", """{"words":"mare"}"""))
    }

    @Test fun impossibleBirthdaysAreIgnored() {
        val memories = FakeMemories()
        val tools = memoryTools(memories) { emptyList() }
        tools.use("set_birthday", """{"month":13,"day":1}""")
        assertEquals("", memories.birthday)
        tools.use("set_birthday", """{"month":3,"day":7}""")
        assertEquals("03-07", memories.birthday)
    }

    @Test fun characterChangesAreCheckedBeforeSaving() {
        val character = FakeCharacter()
        val tools = characterTools(character)
        tools.use("set_personality", """{"description":"ironico"}""")
        tools.use("set_verbosity", """{"level":"brief"}""")
        tools.use("set_speech_speed", """{"speed":"warp"}""")
        tools.use("set_greeting", """{"on":true}""")
        assertEquals("ironico", character.personality)
        assertEquals("brief", character.verbosity)
        assertEquals("normal", character.speechSpeed)
        assertTrue(character.greet)
    }

    // ---- All together ----

    @Test fun actionsArePassedOnByName() {
        val acts = mutableListOf<String>()
        assertNull(body(acts = acts).use("go_to_sleep"))
        body(acts = acts).use("start_focus", """{"minutes":25}""")
        assertEquals(listOf("go_to_sleep", "start_focus"), acts)
    }

    @Test fun commandsAreOfferedOnlyWhenTheyCanWork() {
        fun names(tools: List<VoiceTool>) = ToolBox(tools).offered().map { it.getString("name") }
        assertFalse("turn_head" in names(body()))
        assertTrue(names(body(FakeAbilities(neckOn = true))).containsAll(listOf("turn_head", "find_screen", "aim_screen")))
        val memories = FakeMemories().apply { memoryOn = false }
        assertFalse(names(memoryTools(memories) { emptyList() }).any { it in listOf("remember", "forget", "search_diary", "set_hobby") })
    }

    @Test fun everyCommandIsFullyDescribed() {
        val all = characterTools(FakeCharacter()) + memoryTools(FakeMemories()) { emptyList() } + weatherTools { null } +
            musicTools({ null }) {} + timerTools(FakeReminders()) + body()
        val box = ToolBox(all)  // also checks that no two share a name
        for (tool in all) {
            assertNotNull(box.find(tool.name))
            assertTrue(tool.name, tool.declaration.getString("description").length > 20)
            val parameters = tool.declaration.optJSONObject("parameters") ?: continue
            val required = parameters.getJSONArray("required")
            for (i in 0 until required.length()) assertTrue(tool.name, parameters.getJSONObject("properties").has(required.getString(i)))
        }
    }

    @Test fun aBrokenCommandAnswersInsteadOfCrashing() {
        val broken = VoiceTool(declare("broken", "Always fails.")) { error("boom") }
        assertEquals("That didn't work: boom", broken.answer(JSONObject()))
    }
}
