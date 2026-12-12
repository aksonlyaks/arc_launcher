package com.arc.launcher

import com.arc.launcher.data.AppFilter
import com.arc.launcher.data.AppInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppFilterTest {
    private fun app(label: String, pkg: String = "pkg.${label.lowercase().filter { it.isLetterOrDigit() }}") =
        AppInfo(label, pkg, "$pkg.Main")

    private val apps = AppFilter.sort(
        listOf(
            app("WhatsApp"), app("Google Maps", "com.google.android.apps.maps"), app("Gmail"),
            app("Camera"), app("calculator"), app("Éclair Notes"), app("2048"), app("YouTube"), app("Messages"),
        )
    )

    @Test fun sortIsAlphabeticalAndCaseAndAccentInsensitive() {
        val labels = apps.map { it.label }
        assertEquals(listOf("2048", "calculator", "Camera", "Éclair Notes", "Gmail", "Google Maps", "Messages", "WhatsApp", "YouTube"), labels)
    }

    @Test fun emptyQueryReturnsEverything() {
        assertEquals(apps, AppFilter.filter(apps, "   "))
    }

    @Test fun prefixMatchesComeFirst() {
        val r = AppFilter.filter(apps, "ma").map { it.label }
        // "Maps" is a word-start match (rank 1); Messages doesn't match "ma"... Google Maps should be included
        assertTrue("Google Maps" in r)
        assertEquals("Google Maps", r.first())
    }

    @Test fun labelPrefixBeatsWordPrefix() {
        val r = AppFilter.filter(apps, "g").map { it.label }
        assertEquals(listOf("Gmail", "Google Maps"), r.take(2))
        assertEquals("Messages", r.last()) // substring match ranks below prefixes
    }

    @Test fun initialsMatch() {
        assertEquals(listOf("Google Maps"), AppFilter.filter(apps, "gm").filter { it.label == "Google Maps" }.map { it.label })
        // camelCase initials: WhatsApp -> "wa"
        assertTrue(AppFilter.filter(apps, "wa").any { it.label == "WhatsApp" })
    }

    @Test fun accentInsensitiveSearch() {
        assertEquals(listOf("Éclair Notes"), AppFilter.filter(apps, "ecl").map { it.label })
    }

    @Test fun substringAndPackageMatch() {
        assertTrue(AppFilter.filter(apps, "tub").any { it.label == "YouTube" })
        assertEquals(listOf("Google Maps"), AppFilter.filter(apps, "apps.maps").map { it.label })
    }

    @Test fun noMatchReturnsEmpty() {
        assertTrue(AppFilter.filter(apps, "zzzz").isEmpty())
    }

    @Test fun sectionsAreLettersWithHashLast() {
        val sections = AppFilter.group(apps).map { it.first }
        assertEquals(listOf('C', 'E', 'G', 'M', 'W', 'Y', '#'), sections)
        assertEquals(2, AppFilter.group(apps).first { it.first == 'C' }.second.size)
    }
}
