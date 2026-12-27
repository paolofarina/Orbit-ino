package com.example.companion2

// Where forecasts come from (Weather, or a stand-in for the tests)
interface Forecasts {
    fun setTown(town: String): String
    // The weather in words, for "now", a day or a date (the eyes show it too)
    fun report(wanted: String): String
}

// Weather by voice. Gemini waits for the answer; the internet can take a moment.
internal fun weatherTools(forecasts: () -> Forecasts?) = listOf(
    VoiceTool(
        declare(
            "get_weather",
            "Get the weather where they live, for the day they ask about (up to 7 days ahead). The eyes " +
                "show exactly that day while you talk. Use for any weather question (\"what's it like out?\", \"will " +
                "it rain later?\", \"do I need a coat tomorrow?\", \"what about Saturday?\"). Call it once per " +
                "question, for the day they mean, and say the answer once. Talk only about that day.",
            "when" to input(
                "string",
                "\"now\" (also for today and the next hours), \"tomorrow\", a day of the week in English " +
                    "(\"saturday\"), a date (\"2026-11-01\"), or \"week\" for the coming days in general. " +
                    "This weekend = \"saturday\"."
            ),
            waits = true
        ),
        slow = true
    ) { args -> forecasts()?.report(args.optString("when", "now")) ?: NO_WEATHER },
    VoiceTool(
        declare(
            "set_location",
            "Save the town or city they live in (for the weather), when they tell you. Include the " +
                "state or country if they say it.",
            "town" to input("string", "e.g. \"Portland, Maine\"."),
            waits = true
        ),
        slow = true
    ) { args -> forecasts()?.setTown(args.optString("town")) ?: NO_WEATHER }
)

private const val NO_WEATHER = "Weather isn't available"
