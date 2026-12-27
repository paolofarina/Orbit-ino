package com.example.companion2

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class BrainTest {
    private fun waiting() = declare("weather", "The weather.", waits = true)
    private fun quick() = declare("express", "A face.")

    @Test
    fun theFastModelWaitsOnlyForCommandsThatNeedIt() {
        assertEquals("BLOCKING", Brain.FAST.adapt(waiting()).getString("behavior"))
        assertEquals("NON_BLOCKING", Brain.FAST.adapt(quick()).getString("behavior"))
        assertNull(Brain.FAST.thinking())
    }

    @Test
    fun theDeepModelIsNeverAskedToWait() {
        assertEquals("NON_BLOCKING", Brain.DEEP.adapt(waiting()).getString("behavior"))
        assertEquals("NON_BLOCKING", Brain.DEEP.adapt(quick()).getString("behavior"))
        assertEquals("MEDIUM", Brain.DEEP.thinking()!!.getString("thinkingLevel"))
    }

    @Test
    fun onlyTheFastModelGetsScheduling() {
        assertEquals("SILENT", Brain.FAST.response(null).getString("scheduling"))
        assertFalse(Brain.DEEP.response(null).has("scheduling"))
        for (brain in Brain.entries) assertEquals(JSONObject().put("result", "Sunny").toString(), brain.response("Sunny").toString())
    }

    @Test
    fun quietAnswersWaitForTheEndOfTheTurn() {
        fun held() = JSONObject().put("name", "express").put("response", Brain.FAST.response(null))
        assertEquals(listOf(true, false), listOf(Brain.FAST, Brain.DEEP).map { it.holdsQuietAnswers })
        for ((spoke, timing) in listOf(true to "SILENT", false to "WHEN_IDLE")) {
            val sent = Brain.FAST.release(held(), spoke)
            assertEquals(timing, sent.getString("scheduling"))
            assertEquals(timing, sent.getJSONObject("response").getString("scheduling"))
        }
    }

    @Test
    fun anUnknownChoiceIsTheFastModel() {
        assertEquals(Brain.DEEP, Brain.of("deep"))
        assertEquals(Brain.FAST, Brain.of("something else"))
    }

    @Test
    fun everyVoiceIsListedOnce() {
        assertEquals(30, VOICES.map { it.name }.distinct().size)
        assertEquals(30, VOICES.size)
        assertEquals(VOICE_KINDS.toSet(), VOICES.map { it.kind }.toSet())
    }
}
