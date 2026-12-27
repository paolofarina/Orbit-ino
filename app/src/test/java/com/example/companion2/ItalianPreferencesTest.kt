package com.example.companion2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ItalianPreferencesTest {
    @Test
    fun italianIsDefaultForEveryConversation() {
        assertTrue(languageRule().contains("Always speak Italian"))
        assertTrue(languageRule().contains("conversation in Italian"))
        assertEquals(listOf("Sì?", "Dimmi.", "Ti ascolto."), VoiceSamples.replyLines())
    }

    @Test
    fun speechRatesAreBoundedAndUnknownValuesAreSafe() {
        assertEquals(0.85f, speechRate("slow"), 0.001f)
        assertEquals(1f, speechRate("normal"), 0.001f)
        assertEquals(1.15f, speechRate("fast"), 0.001f)
        assertEquals(1f, speechRate("invalid"), 0.001f)
    }

    @Test
    fun verbosityOptionsHaveDistinctInstructions() {
        assertEquals(3, VERBOSITY_OPTIONS.keys.map(::verbosityInstruction).distinct().size)
        assertEquals(verbosityInstruction("balanced"), verbosityInstruction("invalid"))
        assertTrue(DEFAULT_PERSONALITY.isNotBlank())
    }
}
