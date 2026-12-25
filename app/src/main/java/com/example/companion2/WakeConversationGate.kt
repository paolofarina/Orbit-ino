package com.example.companion2

// One automatic conversation per genuine sleep/wake cycle, while the eyes were on screen.
// The wake broadcast can precede or follow onResume/window focus. Never start from a stale wake.
internal class WakeConversationGate {
    private var armed = false
    private var wokeAt: Long? = null

    fun screenOff(allowed: Boolean) {
        armed = allowed
        wokeAt = null
    }

    fun screenOn(now: Long) {
        if (armed && wokeAt == null) wokeAt = now
    }

    fun consume(now: Long): Boolean {
        val at = wokeAt ?: return false
        val valid = armed && now - at in 0L..5000L
        clear()
        return valid
    }

    fun clear() {
        armed = false
        wokeAt = null
    }
}
