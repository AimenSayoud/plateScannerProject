package com.example.alpr.engine.consensus

import com.example.alpr.engine.SharedSpecs
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionalSyntaxValidatorTest {

    private val validator = RegionalSyntaxValidator(SharedSpecs.read("regional_syntax_rules.json"))

    @Test
    fun sharedConformanceVectorsMatchPythonReference() {
        val cases = JSONObject(SharedSpecs.read("conformance/syntax_cases.json")).getJSONArray("cases")
        val failures = mutableListOf<String>()
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val expected = if (c.isNull("expected")) null else c.getString("expected")
            val actual = validator.validateAndCorrect(c.getString("input"), c.getString("region"))
            if (actual != expected) {
                failures += "${c.getString("region")} '${c.getString("input")}': expected $expected, got $actual (${c.getString("note")})"
            }
        }
        assertTrue("${failures.size} of ${cases.length()} vectors failed:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun everyRegionIsCoveredByVectors() {
        val cases = JSONObject(SharedSpecs.read("conformance/syntax_cases.json")).getJSONArray("cases")
        val covered = (0 until cases.length()).map { cases.getJSONObject(it).getString("region") }.toSet()
        assertTrue(covered.containsAll(validator.regions.keys))
    }

    @Test
    fun exactReadingBeatsCorrectedReading() {
        assertEquals("KAB123H", validator.validateAndCorrect("KAB123H", "DE"))
    }

    @Test
    fun unknownRegionFailsClosed() {
        assertNull(validator.validateAndCorrect("AB123CD", "XX"))
    }
}
