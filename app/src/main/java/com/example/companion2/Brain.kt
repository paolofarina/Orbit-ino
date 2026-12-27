package com.example.companion2

import org.json.JSONObject

// Which Gemini model Orbit thinks with (Settings → Voce e carattere → Intelligenza), and what each
// one needs. Both talk with the same voices and are in Google's free allowance.
enum class Brain(val key: String, private val italianLabel: String, val model: String) {
    // Answers at once: for everyday use
    FAST("fast", later("Veloce"), GEMINI_MODEL),
    // Reasons in the background while it talks: better at harder questions, slower
    DEEP("deep", later("Riflessivo"), "gemini-3.8-live-extended-thinking");

    val label get() = tr(italianLabel)

    // For generationConfig: how much it reasons. FAST refuses the option, DEEP needs one.
    fun thinking(): JSONObject? = if (this == DEEP) JSONObject().put("thinkingLevel", "MEDIUM") else null

    // Whether Gemini waits for a command's answer before it goes on talking. DEEP never waits, and
    // refuses to connect if it's asked to. FAST is told in so many words: Google's pages don't agree
    // on what it does otherwise.
    fun adapt(declaration: JSONObject): JSONObject = when {
        this == DEEP -> declaration.put("behavior", "NON_BLOCKING")
        !declaration.has("behavior") -> declaration.put("behavior", "BLOCKING")
        else -> declaration
    }

    // What a command answers Gemini. null = done, nothing to say about it: FAST has a way to say
    // so; DEEP hangs up if it's used, so it's asked in words.
    fun response(result: String?): JSONObject = when {
        result != null -> JSONObject().put("result", result)
        this == DEEP -> JSONObject().put("result", "ok (done; don't say anything about it)")
        else -> JSONObject().put("result", "ok").put("scheduling", "SILENT")
    }

    // Whether a "nothing to say" answer has to wait for the end of Gemini's turn. Sent in the middle of
    // it, FAST starts another turn by itself: it says the same thing twice, or answers itself. Reported
    // for this model on Google's forum (thread 208817), with this as what stopped it.
    val holdsQuietAnswers get() = this == FAST

    // How a held answer is sent. If Gemini has spoken, that's all; if the turn was only the command, it
    // still owes a reply. (Google's page puts "scheduling" inside the response, its staff say beside
    // it: it's in both places.)
    fun release(answer: JSONObject, spoke: Boolean): JSONObject {
        val timing = if (spoke) "SILENT" else "WHEN_IDLE"
        answer.getJSONObject("response").put("scheduling", timing)
        return answer.put("scheduling", timing)
    }

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: FAST
    }
}
