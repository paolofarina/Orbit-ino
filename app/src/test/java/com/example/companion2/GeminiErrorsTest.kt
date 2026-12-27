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
        assertTrue(worthRetrying(0, "timeout"))
        assertTrue(worthRetrying(503, "Service unavailable"))
    }

    @Test
    fun aRefusedSetupPausesWebSearchForAWhile() {
        assertTrue(pauseSearchFor(1007, "Request contains an invalid argument.") > 0)
        assertTrue(pauseSearchFor(1008, "Tool use is not supported") > 0)
        assertTrue(pauseSearchFor(1011, "Internal error encountered.") < pauseSearchFor(1007, "Invalid argument"))
        assertFalse(worthRetrying(1007, "Invalid argument"))
    }

    @Test
    fun theKeyIsNotAboutWebSearch() {
        assertEquals(0L, pauseSearchFor(1007, "API key not valid. Please pass a valid API key."))
        assertTrue("chiave" in friendlyReason(1007, "API key not valid"))
    }

    @Test
    fun aUsedUpAllowanceIsTriedWithoutWebSearchNotAgainAsItWas() {
        val refusals = listOf(
            1011 to "You exceeded your current quota, please check your plan and billing details.",
            1011 to "Resource has been exhausted (e.g. check quota).",
            429 to "Expected HTTP 101 response but was '429 Too Many Requests'"
        )
        for ((code, detail) in refusals) {
            assertTrue(detail, pauseSearchFor(code, detail) > 0)
            assertFalse(detail, worthRetrying(code, detail))
            assertTrue(detail, "gratuito" in friendlyReason(code, detail))
        }
        assertTrue(worthRetrying(1011, "Internal error encountered."))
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
