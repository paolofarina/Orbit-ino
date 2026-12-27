package com.example.companion2

// How it talks and behaves (Settings, or a stand-in for the tests)
interface Character {
    var personality: String
    var verbosity: String
    var speechSpeed: String
    var greet: Boolean
}

private const val NOT_VALID = "Preferenza non valida."

// Changing its character by voice. Saved, so it stays that way in later conversations.
internal fun characterTools(character: Character) = listOf(
    VoiceTool(
        declare(
            "set_personality",
            "Save a new personality ONLY when the user explicitly asks to change your character, e.g. be more ironic, calm or formal. Use a short description in ${Words.language.english}. The preference persists across conversations.",
            "description" to input("string", "New personality description in ${Words.language.english}, at most 600 characters."),
            waits = true
        )
    ) { args ->
        val value = args.optString("description").trim()
        if (value.isBlank() || value.length > 600) NOT_VALID else {
            character.personality = value
            "Carattere salvato: $value. Adottalo da subito."
        }
    },
    VoiceTool(
        declare(
            "set_verbosity",
            "Change how talkative you are, only when explicitly requested. Examples: sii sintetico = brief, più dettagli = detailed, normale = balanced. Use the user's preference in this conversation and save it for the future.",
            "level" to input("string", options = listOf("brief", "balanced", "detailed")),
            waits = true
        )
    ) { args ->
        val value = args.optString("level")
        if (value !in VERBOSITY_OPTIONS) NOT_VALID else {
            character.verbosity = value
            "Loquacità salvata: ${VERBOSITY_OPTIONS.getValue(value)}. ${verbosityInstruction(value)}"
        }
    },
    VoiceTool(
        declare(
            "set_speech_speed",
            "Change the actual speaking playback speed when explicitly asked. Parla più lentamente = slow; parla più velocemente = fast; velocità normale = normal.",
            "speed" to input("string", options = listOf("slow", "normal", "fast")),
            waits = true
        )
    ) { args ->
        val value = args.optString("speed")
        if (value !in SPEECH_SPEED_OPTIONS) NOT_VALID else {
            character.speechSpeed = value
            "Velocità salvata: ${SPEECH_SPEED_OPTIONS.getValue(value)}."
        }
    },
    VoiceTool(
        declare(
            "set_greeting",
            "Turn on or off saying hello when the person sits down after being away, when " +
                "they ask you to start or stop doing that.",
            "on" to input("boolean", "true to greet them, false to stop.")
        )
    ) { args ->
        character.greet = args.optBoolean("on", true)
        null
    }
)
