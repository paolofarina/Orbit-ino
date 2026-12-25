package com.example.companion2

import org.junit.Assert.*
import org.junit.Test

class WakeConversationGateTest {
    @Test fun noConversationOnNormalLaunch() {
        val gate = WakeConversationGate()
        gate.screenOn(100L)
        assertFalse(gate.consume(200L))
    }

    @Test fun wakesOnceEvenWithRepeatedBroadcasts() {
        val gate = WakeConversationGate()
        gate.screenOff(true)
        assertFalse(gate.consume(100L))
        gate.screenOn(200L)
        gate.screenOn(210L)
        assertTrue(gate.consume(300L))
        assertFalse(gate.consume(400L))
    }

    @Test fun privacyAndBackgroundDisarm() {
        val gate = WakeConversationGate()
        gate.screenOff(false)
        gate.screenOn(200L)
        assertFalse(gate.consume(300L))
        gate.screenOff(true)
        gate.clear()
        gate.screenOn(400L)
        assertFalse(gate.consume(500L))
    }

    @Test fun lateResumeDoesNotStartConversation() {
        val gate = WakeConversationGate()
        gate.screenOff(true)
        gate.screenOn(100L)
        assertFalse(gate.consume(5101L))
    }
}
