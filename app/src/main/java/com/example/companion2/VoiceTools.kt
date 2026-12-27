package com.example.companion2

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

// Voice commands ("tools" to Gemini). Each area has its own file: TimerTools, MusicTools,
// WeatherTools, MemoryTools, CharacterTools, BodyTools. To add a command, add one VoiceTool to the
// file it belongs to: what Gemini is told about it, and what happens when it's used, side by side.

// `run` gets the inputs Gemini chose and returns what to tell Gemini, or null when there's nothing
// to say about it. `slow` ones (the internet, moving the head) run on their own thread.
class VoiceTool(
    val declaration: JSONObject,
    val slow: Boolean = false,
    val offered: () -> Boolean = { true },
    val run: (JSONObject) -> String?
) {
    val name: String = declaration.getString("name")

    // What to tell Gemini, even if it goes wrong: a broken command must not end the conversation
    fun answer(args: JSONObject): String? = try {
        run(args)
    } catch (e: Exception) {
        Log.w("Orbit", "Voice command $name failed", e)
        "That didn't work: ${e.message}"
    }
}

// Every command, whichever file it comes from
class ToolBox(private val tools: List<VoiceTool>) {
    private val byName = tools.associateBy { it.name }

    init {
        require(byName.size == tools.size) { "Two voice commands have the same name" }
    }

    // The ones that make sense with the current settings, for the start of a conversation
    fun offered(): List<JSONObject> = tools.filter { it.offered() }.map { it.declaration }

    fun find(name: String): VoiceTool? = byName[name]
}

// One input of a command. `options`: the only values it can have.
internal fun input(type: String, help: String? = null, options: List<String>? = null): JSONObject =
    JSONObject().put("type", type).apply {
        if (options != null) put("enum", JSONArray(options))
        if (help != null) put("description", help)
    }

// What Gemini is told about a command. waits = it waits for the answer before it goes on talking.
// Inputs are required unless they're listed in `optional`.
internal fun declare(
    name: String,
    description: String,
    vararg inputs: Pair<String, JSONObject>,
    optional: Set<String> = emptySet(),
    waits: Boolean = false
): JSONObject = JSONObject().put("name", name).put("description", description).apply {
    if (inputs.isNotEmpty()) {
        val properties = JSONObject()
        inputs.forEach { (key, value) -> properties.put(key, value) }
        put(
            "parameters", JSONObject()
                .put("type", "object")
                .put("properties", properties)
                .put("required", JSONArray(inputs.map { it.first }.filter { it !in optional }))
        )
    }
    if (!waits) put("behavior", "NON_BLOCKING")
}
