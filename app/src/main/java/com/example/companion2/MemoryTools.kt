package com.example.companion2

import java.util.Locale

// What it remembers about people (Settings, or a stand-in for the tests)
interface Memories {
    val memoryOn: Boolean
    val diaryOn: Boolean
    val innerLifeOn: Boolean
    var userName: String
    var birthday: String  // "MM-dd"
    var hobby: String
    fun addMemory(note: String)
    fun removeMemory(note: String)
    fun addMoment(note: String)
    fun diaryList(): List<String>
    fun addMessage(to: String, from: String, text: String)
    fun takeMessages(name: String): List<Settings.Message>
}

// Remembering by voice: notes, names, birthdays, moments, the diary, and messages for people.
// numberedNotes: the notes as they were numbered in this conversation's instructions, so "forget 3"
// still means the same note after another one has gone.
internal fun memoryTools(memories: Memories, numberedNotes: () -> List<String>) = listOf(
    VoiceTool(
        declare(
            "leave_message",
            "Save a message for someone, when asked (\"tell Sarah dinner's ready\", \"let Tom know I'll " +
                "be late\"). You'll pass it on when you see them or they ask. Confirm in a few words.",
            "to" to input("string", "Who it's for (their name)."),
            "message" to input("string", "The message, in their words."),
            "from" to input("string", "Who it's from, if you know."),
            optional = setOf("from"),
            waits = true
        )
    ) { args ->
        val to = args.optString("to").trim()
        val text = args.optString("message").trim()
        if (to.isEmpty() || text.isEmpty()) {
            "Ask who it's for and what to say."
        } else {
            memories.addMessage(to, args.optString("from").trim().ifBlank { memories.userName.ifBlank { "someone" } }, text)
            "Saved. You'll tell $to when you see them or they ask."
        }
    },
    VoiceTool(
        declare(
            "get_messages",
            "Collect the messages waiting for someone, when they're talking to you (they say who they " +
                "are, or ask \"any messages for me?\"). Then pass them on naturally.",
            "name" to input("string", "Their name.")
        )
    ) { args ->
        val list = memories.takeMessages(args.optString("name"))
        if (list.isEmpty()) "No messages for them." else "Pass these on now, naturally (who from, roughly when): " +
            list.joinToString(" ") { "From ${it.from} (${ago(it.at)}): \"${it.text}\"." }
    },
    VoiceTool(
        declare(
            "search_diary",
            "Look through your diary of past conversations for older ones (the newest are already " +
                "in your instructions), e.g. \"what did we talk about in October?\", \"when did I " +
                "mention the trip?\".",
            "words" to input("string", "A few words to look for, or a month like \"2026-10\".")
        ),
        offered = { memories.memoryOn && memories.diaryOn }
    ) { args -> searchDiary(memories.diaryList(), args.optString("words")) },
    VoiceTool(
        declare(
            "remember", "Save a short note about the person to remember in future conversations.",
            "note" to input("string", "The note, e.g. \"Has a dog called Biscuit\".")
        ),
        offered = { memories.memoryOn }
    ) { args ->
        val note = args.optString("note").trim()
        if (note.isNotEmpty()) memories.addMemory(note)
        null
    },
    VoiceTool(
        declare(
            "forget", "Delete one of your remembered notes.",
            "number" to input("integer", "The note's number from your list of memories.")
        ),
        offered = { memories.memoryOn }
    ) { args ->
        numberedNotes().getOrNull(args.optInt("number") - 1)?.let { memories.removeMemory(it) }
        null
    },
    VoiceTool(
        declare(
            "set_user_name", "Save the person's name.",
            "name" to input("string", "What they like to be called.")
        ),
        offered = { memories.memoryOn }
    ) { args ->
        val name = args.optString("name").trim()
        if (name.isNotEmpty()) memories.userName = name
        null
    },
    VoiceTool(
        declare(
            "set_hobby",
            "Take up a new hobby when the person suggests one or asks you to, or when you " +
                "decide in conversation to switch. You'll do a little homework on it each day.",
            "hobby" to input("string", "The new hobby, e.g. \"learning about volcanoes\".")
        ),
        offered = { memories.innerLifeOn }
    ) { args ->
        val hobby = args.optString("hobby").trim()
        if (hobby.isNotEmpty()) memories.hobby = hobby
        null
    },
    VoiceTool(
        declare(
            "log_moment",
            "Note a little moment worth remembering from today (something they did, finished, " +
                "shared or celebrated), so you can recap the week if they ask \"what did we do this " +
                "week?\". Short, one line. Never mention the tool.",
            "note" to input("string", "The moment, e.g. \"Mike finished the cradle design\".")
        )
    ) { args ->
        val note = args.optString("note").trim()
        if (note.isNotEmpty()) memories.addMoment(note)
        null
    },
    VoiceTool(
        declare(
            "set_birthday", "Save the person's birthday when they tell you.",
            "month" to input("integer"),
            "day" to input("integer")
        )
    ) { args ->
        val month = args.optInt("month")
        val day = args.optInt("day")
        if (month in 1..12 && day in 1..31) memories.birthday = String.format(Locale.US, "%02d-%02d", month, day)
        null
    }
)

private fun searchDiary(diary: List<String>, words: String): String {
    val wanted = words.lowercase().split(' ', ',').map { it.trim() }.filter { it.length > 2 || it.contains('-') }
    if (diary.isEmpty()) return "Your diary is empty so far."
    val found = (if (wanted.isEmpty()) diary else diary.filter { line -> wanted.any { line.lowercase().contains(it) } }).takeLast(15)
    return if (found.isEmpty()) "Nothing in your diary about that." else found.joinToString("\n")
}

private fun ago(at: Long): String {
    val minutes = (System.currentTimeMillis() - at) / 60_000
    return when {
        minutes < 2 -> "just now"
        minutes < 60 -> "$minutes minutes ago"
        minutes < 24 * 60 -> "${minutes / 60} hours ago"
        else -> "${minutes / (24 * 60)} days ago"
    }
}
