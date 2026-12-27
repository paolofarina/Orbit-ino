package com.example.companion2

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.util.Locale
import org.json.JSONObject

// Orbit's languages. Everything people read or hear is written in Italian right where it's used, as
// tr("Testo italiano"), and that text is the key to its translation in assets/lang/<code>.json.
// WordsTest fails if any language lacks one, so nothing can be published half translated.
enum class Language(val code: String, val label: String, val english: String, val locale: Locale) {
    ITALIAN("it", "Italiano", "Italian (Italiano, it-IT)", Locale.ITALY),
    ENGLISH("en", "English", "English", Locale.UK),
    SPANISH("es", "Español", "Spanish (Español, es-ES)", Locale("es", "ES")),
    FRENCH("fr", "Français", "French (Français, fr-FR)", Locale.FRANCE),
    GERMAN("de", "Deutsch", "German (Deutsch, de-DE)", Locale.GERMANY),
    PORTUGUESE("pt", "Português", "European Portuguese (Português, pt-PT)", Locale("pt", "PT"));

    companion object {
        fun of(code: String) = entries.firstOrNull { it.code == code }

        // What to speak when nobody has chosen: the phone's language, or English if it's not one of ours
        fun ofPhone(phone: Locale = Locale.getDefault()) = of(phone.language) ?: ENGLISH
    }
}

object Words {
    // Compose state: screens showing translated words redraw when the language changes
    private var table by mutableStateOf<Map<String, String>>(emptyMap())
    var language by mutableStateOf(Language.ITALIAN)
        private set

    private var started = false

    // Before anything is said or shown: the activity, but also an alarm that fires on its own
    @Synchronized
    fun start(context: Context) {
        if (started) return
        started = true
        val prefs = context.getSharedPreferences("companion_settings", Context.MODE_PRIVATE)
        if (!prefs.contains(SETTING)) {
            // Anyone who already had Orbit had it in Italian: an update doesn't change that
            prefs.edit { putString(SETTING, if (prefs.all.isEmpty()) "" else Language.ITALIAN.code) }
        }
        use(context, Language.of(prefs.getString(SETTING, "").orEmpty()) ?: Language.ofPhone())
    }

    const val SETTING = "language"  // blank = the phone's language

    fun use(context: Context, chosen: Language) {
        table = if (chosen == Language.ITALIAN) emptyMap() else try {
            read(context.assets.open("lang/${chosen.code}.json").use { it.readBytes().decodeToString() })
        } catch (e: Exception) {
            Log.w("Orbit", "Couldn't read the ${chosen.code} words", e)
            emptyMap()
        }
        language = chosen
    }

    internal fun use(chosen: Language, words: Map<String, String>) {
        table = words
        language = chosen
    }

    internal fun read(json: String): Map<String, String> {
        val words = JSONObject(json)
        return words.keys().asSequence().associateWith { words.getString(it) }
    }

    internal fun find(italian: String) = table[italian] ?: italian
}

// The words in the language in use. {1}, {2}… stand for `values`, wherever the translation puts them.
fun tr(italian: String, vararg values: Any?): String = fill(Words.find(italian), values)

// Marks Italian words kept in a list or a table, to be translated with tr() where they're shown
fun later(italian: String): String = italian

private val GAP = Regex("""\{(\d)\}""")

// In one pass, so a value that happens to contain "{2}" is left alone
private fun fill(text: String, values: Array<out Any?>): String =
    if (values.isEmpty()) text
    else GAP.replace(text) { gap -> values.getOrNull(gap.groupValues[1].toInt() - 1)?.toString() ?: gap.value }
