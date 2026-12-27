package com.example.companion2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiErrorsTest {
    @Test
    fun aNetworkProblemNeverTurnsOffWebSearch() {
        assertEquals(0L, pauseSearchFor(0, "Software caused connection abort"))
        assertEquals(0L, pauseSearchFor(0, "timeout"))
        assertEquals(0L, pauseSearchFor(503, "Service unavailable"))
        assertTrue(worthRetrying(0))
        assertTrue(worthRetrying(503))
    }

    @Test
    fun aRefusedSetupPausesWebSearchForAWhile() {
        assertTrue(pauseSearchFor(1007, "Request contains an invalid argument.") > 0)
        assertTrue(pauseSearchFor(1008, "Tool use is not supported") > 0)
        assertTrue(pauseSearchFor(1011, "Internal error encountered.") < pauseSearchFor(1007, "Invalid argument"))
        assertFalse(worthRetrying(1007))
    }

    @Test
    fun theKeyAndTheAllowanceAreNotAboutWebSearch() {
        assertEquals(0L, pauseSearchFor(1007, "API key not valid. Please pass a valid API key."))
        assertEquals(0L, pauseSearchFor(1011, "You exceeded your current quota"))
        assertTrue("chiave" in friendlyReason(1007, "API key not valid"))
        assertTrue("gratuito" in friendlyReason(1011, "You exceeded your current quota"))
    }

    @Test
    fun aMissingModelIsNotMistakenForTheAllowance() {
        // "bidiGenerateContent" has "rate" in it
        val detail = "models/x is not found for API version v1beta, or is not supported for bidiGenerateContent"
        assertTrue("aggiornamento" in friendlyReason(1008, detail))
        assertEquals(0L, pauseSearchFor(1008, detail))
    }

    @Test
    fun theMicrophoneIsTriedAgainMoreAndMoreSlowly() {
        assertEquals(1000L, microphoneRetryDelay(1))
        assertEquals(3000L, microphoneRetryDelay(3))
        assertEquals(10_000L, microphoneRetryDelay(500))
    }
}
