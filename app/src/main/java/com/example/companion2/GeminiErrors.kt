package com.example.companion2

// What it means when Google closes or refuses a connection: what to tell you, and whether
// it's worth trying again. Codes are WebSocket close codes (1000 and up) or HTTP
// errors; 0 means the network failed before Google answered.

private fun aboutTheKey(text: String) = "api key" in text || "permission" in text
// ("rate limit", not "rate": Google's own method names contain "generate")
private fun aboutTheAllowance(text: String) = "quota" in text || "exhausted" in text || "rate limit" in text

// Google says the free allowance is used up
internal fun allowanceSpent(code: Int, detail: String) = code == 429 || aboutTheAllowance(detail.lowercase())

private fun aboutTheModel(text: String) = "model" in text && ("not found" in text || "not supported" in text)

// Google didn't accept the setup (or gave no reason, 1011). While carrying on an earlier
// conversation, that may simply have expired: a fresh one can still work.
internal fun setupRefused(code: Int, detail: String): Boolean {
    val text = detail.lowercase()
    return code in listOf(400, 1007, 1008, 1011) &&
        !allowanceSpent(code, detail) && !aboutTheKey(text) && !aboutTheModel(text)
}

// Worth quietly trying again as it was: the network, or a hiccup on Google's side. Not a used-up
// allowance: seconds later it's still used up.
internal fun worthRetrying(code: Int, detail: String) = !allowanceSpent(code, detail) &&
    (code == 0 || code == 1001 || code == 1011 || code == 1013 || code in 500..599)

// What went wrong, in plain words (the details go to the log)
internal fun friendlyReason(code: Int, detail: String): String {
    val text = detail.lowercase()
    return when {
        code == 1000 -> tr("A presto")
        allowanceSpent(code, detail) -> tr("Ho parlato tanto: l'uso gratuito di Google si ricarica tra un po'")
        aboutTheKey(text) || code == 401 || code == 403 ->
            tr("La chiave Gemini non funziona: controllala nelle impostazioni")
        aboutTheModel(text) -> tr("Google ha cambiato qualcosa: serve un aggiornamento dell'app")
        code == 1011 || code == 1013 || code in 500..599 -> tr("Google ha un problema momentaneo: riprova tra poco")
        "timeout" in text || "timed out" in text -> tr("Google ci mette troppo a rispondere: riprova tra un minuto")
        else -> tr("Connessione a Google persa")
    }
}
