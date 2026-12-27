package com.example.companion2

import java.io.File
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// Every text people read or hear exists in every language, so none is ever published half translated
class WordsTest {
    private val sources = File("src/main/java/com/example/companion2")
    private val translated = Language.entries - Language.ITALIAN

    private fun words(language: Language) =
        Words.read(File("src/main/assets/lang/${language.code}.json").readText())

    // The text of every tr("…") and later("…") in the app, with "a" + "b" joined up
    private fun italian(): Set<String> {
        val literal = """"(?:[^"\\]|\\.)*""""
        val call = Regex("""\b(?:tr|later)\(\s*($literal(?:\s*\+\s*$literal)*)""")
        return sources.listFiles { file -> file.extension == "kt" && file.name != "Words.kt" }.orEmpty()
            .flatMap { file -> call.findAll(file.readText()).map { it.groupValues[1] } }
            .map { found -> Regex(literal).findAll(found).joinToString("") { it.value.drop(1).dropLast(1) } }
            .map { it.replace("\\\"", "\"").replace("\\n", "\n").replace("\\\\", "\\") }
            .toSet()
    }

    @After fun backToItalian() = Words.use(Language.ITALIAN, emptyMap())

    @Test fun everyTextIsInEveryLanguage() {
        val italian = italian()
        assertTrue("Only ${italian.size} texts found: did tr() change its name?", italian.size > 500)
        for (language in translated) {
            val words = words(language)
            assertEquals("Missing in ${language.code}.json", emptySet<String>(), italian - words.keys)
            assertEquals("No longer used in ${language.code}.json", emptySet<String>(), words.keys - italian)
            assertEquals("Blank in ${language.code}.json", emptyList<String>(), words.filterValues { it.isBlank() }.keys.toList())
        }
    }

    @Test fun translationsKeepTheirGapsAndEdges() {
        val gap = Regex("""\{\d\}|%d|%%""")
        fun shape(text: String) = gap.findAll(text).map { it.value }.sorted().toList() to
            (text.startsWith(" ") to text.endsWith(" "))
        for (language in translated) {
            for ((italian, text) in words(language)) assertEquals("${language.code}: $italian", shape(italian), shape(text))
        }
    }

    // A "$name" inside tr() would make a different key each time, never found in the files
    @Test fun keysHaveNoTemplates() {
        assertEquals(emptyList<String>(), italian().filter { Regex("""(?<!\\)\$[A-Za-z{]""").containsMatchIn(it) })
    }

    @Test fun valuesGoWhereTheTranslationPutsThem() {
        assertEquals("Per Sara, da Tom: ciao {1}", tr("Per {1}, da {2}: {3}", "Sara", "Tom", "ciao {1}"))
        Words.use(Language.ENGLISH, mapOf("{1} di {2}" to "of {2}, {1}"))
        assertEquals("of 5, 3", tr("{1} di {2}", 3, 5))
        assertEquals("Mai tradotto", tr("Mai tradotto"))
    }

    @Test fun aNewPhoneSpeaksItsOwnLanguageOrEnglish() {
        assertEquals(Language.ITALIAN, Language.ofPhone(Locale.ITALY))
        assertEquals(Language.ENGLISH, Language.ofPhone(Locale.US))
        assertEquals(Language.GERMAN, Language.ofPhone(Locale("de", "AT")))
        assertEquals(Language.PORTUGUESE, Language.ofPhone(Locale("pt", "BR")))
        assertEquals(Language.ENGLISH, Language.ofPhone(Locale.JAPAN))
    }

    @Test fun conversationsFollowTheLanguage() {
        val rule = languageRule(Language.ENGLISH)
        assertTrue(rule, rule.startsWith("Always speak English,") && "{language}" !in rule && "Italian" !in rule)
    }
}
