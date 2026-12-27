package com.example.companion2

// What it means when Google closes or refuses a connection: what to tell you, and whether web
// search is worth leaving out for a while. Codes are WebSocket close codes (1000 and up) or HTTP
// errors; 0 means the network failed before Google answered.

private fun aboutTheKey(text: String) = "api key" in text || "permission" in text
// ("rate limit", not "rate": Google's own method names contain "generate")
private fun aboutTheAllowance(text: String) = "quota" in text || "exhausted" in text || "rate limit" in text
private fun aboutTheModel(text: String) = "model" in text && ("not found" in text || "not supported" in text)

// Google refused before the conversation got going. Its examples say web search may not combine
// with other tools, so that could be why: how long to go without it (ms), 0 = that's not the
// reason. Never for good: this phone stays on for weeks, and it would have no web search all along.
internal fun pauseSearchFor(code: Int, detail: String): Long {
    val text = detail.lowercase()
    return when {
        code == 0 || aboutTheKey(text) || aboutTheAllowance(text) || aboutTheModel(text) -> 0L
        code == 400 || code == 1007 || code == 1008 -> 6 * 3_600_000L  // "I don't accept this setup"
        code == 1011 -> 10 * 60_000L                                   // no reason given: maybe
        else -> 0L
    }
}

// Worth quietly trying again: the network, or a hiccup on Google's side
internal fun worthRetrying(code: Int) = code == 0 || code == 1001 || code == 1011 || code == 1013 || code in 500..599

// What went wrong, in plain words (the details go to the log)
internal fun friendlyReason(code: Int, detail: String): String {
    val text = detail.lowercase()
    return when {
        code == 1000 -> tr("A presto")
        aboutTheAllowance(text) || code == 429 -> tr("Ho parlato tanto: l'uso gratuito di Google si ricarica tra un po'")
        aboutTheKey(text) || code == 401 || code == 403 ->
            tr("La chiave Gemini non funziona: controllala nelle impostazioni")
        aboutTheModel(text) -> tr("Google ha cambiato qualcosa: serve un aggiornamento dell'app")
        code == 1011 || code == 1013 || code in 500..599 -> tr("Google ha un problema momentaneo: riprova tra poco")
        "timeout" in text || "timed out" in text -> tr("Google ci mette troppo a rispondere: riprova tra un minuto")
        else -> tr("Connessione a Google persa")
    }
}
