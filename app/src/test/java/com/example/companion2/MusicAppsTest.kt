package com.example.companion2

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicAppsTest {
    // Android hides an installed app from Orbit unless the manifest names it
    @Test fun everyMusicAppIsNamedInTheManifest() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        for (pkg in MUSIC_APPS.mapNotNull { it.third }) assertTrue(pkg, "<package android:name=\"$pkg\" />" in manifest)
    }

    @Test fun metrolistIsDownloadedFromItsOwnProject() {
        assertEquals("https://github.com/MetrolistGroup/Metrolist/releases/latest", downloadPage("com.metrolist.music"))
        assertEquals("https://play.google.com/store/apps/details?id=com.spotify.music", downloadPage("com.spotify.music"))
    }
}
