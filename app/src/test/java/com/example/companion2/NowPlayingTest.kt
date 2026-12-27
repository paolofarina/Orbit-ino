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

    @Test fun stopTheMusicIsUnderstoodWithoutGemini() {
        for (said in listOf("Ferma la musica.", "Orby, stop musica", "metti in pausa la canzone", "Spegni la radio per favore",
            "stop the music", "para la música", "arrête la musique", "Mach die Musik aus", "desliga a música")) assertTrue(said, asksToStopMusic(said))
        for (said in listOf("", "ferma la musica tra 30 minuti", "ferma la musica fra mezz'ora", "non fermare la musica", "metti la musica",
            "stop the music in half an hour", "ferma il timer", "che musica è?", "basta questa musica, metti un'altra canzone")) assertFalse(said, asksToStopMusic(said))
    }

    @Test fun itNamesTheSong() {
        val song = NowPlaying("It's Tricky", "Run-DMC", "Metrolist", playing = true)
        assertEquals("Playing (Metrolist): \"It's Tricky\" by Run-DMC", describeMusic(song, access = true))
        assertEquals("Paused (Radio): \"Jazz\"", describeMusic(NowPlaying("Jazz", "", "Radio", playing = false), access = true))
    }
}
