package com.example.companion2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NowPlayingTest {
    // Without music access it can't know, so it must not tell someone their loud music isn't on
    @Test fun withoutAccessItNeverSaysNothingIsPlaying() {
        val opened = NowPlaying("", "", "Metrolist", playing = true, hidden = true)
        for (now in listOf(null, opened, opened.copy(playing = false))) {
            val said = describeMusic(now, access = false)
            assertFalse(said, "Nothing" in said)
            assertTrue(said, "music access" in said)
        }
        assertEquals("Nothing is playing", describeMusic(null, access = true))
    }

    @Test fun itNamesTheSong() {
        val song = NowPlaying("It's Tricky", "Run-DMC", "Metrolist", playing = true)
        assertEquals("Playing (Metrolist): \"It's Tricky\" by Run-DMC", describeMusic(song, access = true))
        assertEquals("Paused (Radio): \"Jazz\"", describeMusic(NowPlaying("Jazz", "", "Radio", playing = false), access = true))
    }
}
