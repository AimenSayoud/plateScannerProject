package com.example.alpr.database.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AlgerianPlateFormatTest {

    @Test
    fun parses10DigitPlateWithMetadata() {
        val info = AlgerianPlateFormat.parse("1234511816")
        assertNotNull(info)
        info!!
        assertEquals("12345", info.serial)
        assertEquals("118", info.middleGroup)
        assertEquals("16", info.wilayaCode)
        assertEquals("Alger", info.wilayaName)
        assertEquals(1, info.categoryCode)
        assertEquals("Private Car", info.categoryLabel)
        assertEquals(2018, info.fullYear)
        assertEquals("12345 - 118 - 16", info.formattedHyphen)
        assertEquals("12345 118 16", info.formattedSpaced)
        assertEquals("Alger (16) • Private Car • 2018", info.summaryLabel)
    }

    @Test
    fun parses11DigitPlateAndNewWilaya() {
        val info = AlgerianPlateFormat.parse("07459732409")
        assertNotNull(info)
        info!!
        assertEquals("074597", info.serial)
        assertEquals("324", info.middleGroup)
        assertEquals("09", info.wilayaCode)
        assertEquals("Blida", info.wilayaName)
        assertEquals(3, info.categoryCode)
        assertEquals("Light Van", info.categoryLabel)
        assertEquals(2024, info.fullYear)
        assertEquals("074597 - 324 - 09", info.formattedHyphen)
    }

    @Test
    fun rejectsInvalidPlates() {
        assertNull(AlgerianPlateFormat.parse("1234501816")) // Category 0 invalid
        assertNull(AlgerianPlateFormat.parse("1234511800")) // Wilaya 00 invalid
        assertNull(AlgerianPlateFormat.parse("1234511875")) // Wilaya 75 invalid
        assertNull(AlgerianPlateFormat.parse("12345"))      // Too short
        assertNull(AlgerianPlateFormat.parse("1234511816", regionCode = "FR"))
    }
}
