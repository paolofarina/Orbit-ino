package com.example.companion2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiErrorsTest {
    @Test
    fun aNetworkProblemIsTriedAgain() {
        assertTrue(worthRetrying(0, "timeout"))
        assertTrue(worthRetrying(503, "Service unavailable"))
        assertTrue(worthRetrying(1011, "Internal error encountered."))
        assertFalse(setupRefused(0, "Software caused connection abort"))
        assertFalse(setupRefused(503, "Service unavailable"))
    }

    @Test
    fun aRefusedSetupMayWorkAsAFreshConversation() {
        assertTrue(setupRefused(1007, "Request contains an invalid argument."))
        assertTrue(setupRefused(1008, "Session not found"))
        assertFalse(worthRetrying(1007, "Request contains an invalid argument."))
    }

    @Test
    fun aWrongKeyIsSaidAtOnce() {
        assertFalse(setupRefused(1007, "API key not valid. Please pass a valid API key."))
        assertTrue("chiave" in friendlyReason(1007, "API key not valid"))
    }

    @Test
    fun aUsedUpAllowanceIsSaidAtOnce() {
        val refusals = listOf(
            1011 to "You exceeded your current quota, please check your plan and billing details.",
            1011 to "Resource has been exhausted (e.g. check quota).",
            429 to "Expected HTTP 101 response but was '429 Too Many Requests'"
        )
        for ((code, detail) in refusals) {
            assertFalse(detail, worthRetrying(code, detail))
            assertFalse(detail, setupRefused(code, detail))
            assertTrue(detail, "gratuito" in friendlyReason(code, detail))
        }
    }

    @Test
    fun aMissingModelIsNotMistakenForTheAllowance() {
        // "bidiGenerateContent" has "rate" in it
        val detail = "models/x is not found for API version v1beta, or is not supported for bidiGenerateContent"
        assertTrue("aggiornamento" in friendlyReason(1008, detail))
        assertFalse(setupRefused(1008, detail))
    }

    @Test
    fun theMicrophoneIsTriedAgainMoreAndMoreSlowly() {
        assertEquals(1000L, microphoneRetryDelay(1))
        assertEquals(3000L, microphoneRetryDelay(3))
        assertEquals(10_000L, microphoneRetryDelay(500))
    }
}
