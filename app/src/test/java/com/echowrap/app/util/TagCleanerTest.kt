package com.echowrap.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TagCleanerTest {

    @Test
    fun stripsMassTamilanAndWebsiteWatermarks() {
        assertEquals("Pattu Onnu", TagCleaner.cleanTitle("Pattu Onnu - MassTamilan.dev"))
        assertEquals("Vaamma Duraiyamma", TagCleaner.cleanTitle("Vaamma Duraiyamma - MassTamilan.com"))
        assertEquals("Vaa Senthaazhini", TagCleaner.cleanTitle("Vaa Senthaazhini (MassTamilan.io)"))
        assertEquals(
            "Anirudh Ravichander, Jonita Gandhi",
            TagCleaner.cleanArtist("Anirudh Ravichander, Jonita Gandhi - MassTamilan.fm")
        )
        assertEquals("Unknown Artist", TagCleaner.cleanArtist("<unknown>"))
    }
}
