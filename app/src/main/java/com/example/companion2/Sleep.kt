package com.example.companion2

// Whether Orbit is asleep, and what put it to sleep. It only keeps track: MainActivity does the
// rest (eyes, microphone, cameras), so the rules can be tested without a phone.
class Sleep {
    enum class Change { NONE, SLEEP, PRIVATE_SLEEP, WAKE }

    // Asleep: eyes shut, microphone off. Ordinary sleep keeps a gentle eye out, checking for a
    // face once a second on the phone, so it can wake when you come back.
    @Volatile var asleep = false
        private set
    // Privacy sleep: camera and microphone fully off until you double-tap again
    @Volatile var privacy = false
        private set
    private var sleptAt = 0L
    private var lastFace = 0L          // last time it saw a face while asleep
    private var wasNight = false
    private var sleptForNight = false
    private var lastHeat = 0
    private var sleptForHeat = false

    fun fallAsleep(privacy: Boolean, now: Long) {
        asleep = true
        this.privacy = privacy
        sleptAt = now
        lastFace = now  // you're probably right there as it falls asleep
    }

    fun wake() {
        asleep = false
        privacy = false
    }

    // It saw a face while asleep. True when that means you've come back (a face after none for 20
    // seconds), not when you're still sitting there after putting it to sleep.
    fun sawFace(now: Long): Boolean {
        if (!asleep || privacy) return false
        val back = now - lastFace > 20_000 && now - sleptAt > 20_000
        lastFace = now
        return back
    }

    // Night schedule set to sleep: go to sleep when night starts, wake when it ends
    // (only if it was the schedule that put it to sleep, not a double-tap)
    fun night(isNight: Boolean, sleepsAtNight: Boolean): Change {
        if (isNight == wasNight) return Change.NONE
        wasNight = isNight
        if (isNight && sleepsAtNight && !asleep) {
            sleptForNight = true
            return Change.SLEEP
        }
        if (!isNight && sleptForNight) {
            sleptForNight = false
            if (asleep) return Change.WAKE
        }
        return Change.NONE
    }

    // Too hot (level 2): sleep until it has cooled down, camera off too, then wake (only if the
    // heat put it to sleep)
    fun heat(level: Int): Change {
        if (level == lastHeat) return Change.NONE
        lastHeat = level
        if (level == 2 && !asleep) {
            sleptForHeat = true
            return Change.PRIVATE_SLEEP
        }
        if (level < 2 && sleptForHeat) {
            sleptForHeat = false
            if (asleep) return Change.WAKE
        }
        return Change.NONE
    }
}
