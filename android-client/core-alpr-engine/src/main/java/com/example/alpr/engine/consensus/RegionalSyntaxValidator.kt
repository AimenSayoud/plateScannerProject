package com.example.alpr.engine.consensus

import org.json.JSONObject

/**
 * Regional syntax validator & deterministic homoglyph corrector.
 * Parses shared-specs/regional_syntax_rules.json to validate country-specific templates
 * and disambiguates visually confusable characters (O vs 0, B vs 8, I vs 1, Z vs 2).
 */
class RegionalSyntaxValidator(syntaxJsonString: String) {

    private val toDigitMap = mutableMapOf<Char, Char>()
    private val toLetterMap = mutableMapOf<Char, Char>()
    private val regions = mutableMapOf<String, RegionRule>()

    data class RegionRule(
        val code: String,
        val name: String,
        val templates: List<String>,
        val bannedChars: Set<Char>,
        val validPrefixes: Set<String>?,
        val isPureDigits: Boolean,
        val suffixRangeMin: Int?,
        val suffixRangeMax: Int?
    )

    init {
        val root = JSONObject(syntaxJsonString)

        // Parse homoglyph maps
        val hMaps = root.getJSONObject("homoglyph_maps")
        val dMap = hMaps.getJSONObject("to_digit")
        val lMap = hMaps.getJSONObject("to_letter")

        for (k in dMap.keys()) toDigitMap[k[0]] = dMap.getString(k)[0]
        for (k in lMap.keys()) toLetterMap[k[0]] = lMap.getString(k)[0]

        // Parse regions
        val regArr = root.getJSONArray("regions")
        for (i in 0 until regArr.length()) {
            val rObj = regArr.getJSONObject(i)
            val code = rObj.getString("code")
            val name = rObj.getString("name")

            val tmplList = mutableListOf<String>()
            val tmplArr = rObj.getJSONArray("templates")
            for (j in 0 until tmplArr.length()) tmplList.add(tmplArr.getString(j))

            val banned = mutableSetOf<Char>()
            if (rObj.has("banned_chars")) {
                val bArr = rObj.getJSONArray("banned_chars")
                for (j in 0 until bArr.length()) banned.add(bArr.getString(j)[0])
            }
            if (rObj.has("banned_suffix_chars")) {
                val bArr = rObj.getJSONArray("banned_suffix_chars")
                for (j in 0 until bArr.length()) banned.add(bArr.getString(j)[0])
            }

            val prefixes = if (rObj.has("valid_prefixes")) {
                val pSet = mutableSetOf<String>()
                val pArr = rObj.getJSONArray("valid_prefixes")
                for (j in 0 until pArr.length()) pSet.add(pArr.getString(j))
                pSet
            } else null

            val isPureDigits = rObj.optBoolean("is_pure_digits", false)

            var sMin: Int? = null
            var sMax: Int? = null
            if (rObj.has("suffix_range")) {
                val sObj = rObj.getJSONObject("suffix_range")
                sMin = sObj.getInt("min")
                sMax = sObj.getInt("max")
            }

            regions[code] = RegionRule(
                code = code,
                name = name,
                templates = tmplList,
                bannedChars = banned,
                validPrefixes = prefixes,
                isPureDigits = isPureDigits,
                suffixRangeMin = sMin,
                suffixRangeMax = sMax
            )
        }
    }

    /**
     * Validates a candidate plate string against the active region's rules.
     * Applies homoglyph correction slot-by-slot according to matching template.
     * Returns the corrected plate string, or null if the candidate violates syntax.
     */
    fun validateAndCorrect(rawPlate: String, activeRegionCode: String): String? {
        val cleanCandidate = rawPlate.replace(" ", "").replace("-", "").uppercase()
        val rule = regions[activeRegionCode] ?: return cleanCandidate // fallback if region unconfigured

        // Find templates matching candidate length
        val matchingTemplates = rule.templates.filter { it.length == cleanCandidate.length }
        if (matchingTemplates.isEmpty()) return null

        for (template in matchingTemplates) {
            val sb = StringBuilder(cleanCandidate.length)
            var isValidTemplateMatch = true

            for (i in cleanCandidate.indices) {
                val ch = cleanCandidate[i]
                val expectedSlot = template[i] // 'L' (Letter) or 'D' (Digit)

                when (expectedSlot) {
                    'D' -> {
                        val correctedDigit = if (ch.isDigit()) ch else (toDigitMap[ch] ?: ch)
                        if (!correctedDigit.isDigit()) {
                            isValidTemplateMatch = false
                            break
                        }
                        sb.append(correctedDigit)
                    }
                    'L' -> {
                        val correctedLetter = if (ch.isLetter()) ch else (toLetterMap[ch] ?: ch)
                        if (!correctedLetter.isLetter() || rule.bannedChars.contains(correctedLetter)) {
                            isValidTemplateMatch = false
                            break
                        }
                        sb.append(correctedLetter)
                    }
                    else -> sb.append(ch)
                }
            }

            if (isValidTemplateMatch) {
                val corrected = sb.toString()

                // Country-specific constraints validation
                if (rule.validPrefixes != null) {
                    val hasValidPrefix = rule.validPrefixes.any { corrected.startsWith(it) }
                    if (!hasValidPrefix) continue
                }

                if (rule.suffixRangeMin != null && rule.suffixRangeMax != null && corrected.length >= 2) {
                    val suffixVal = corrected.takeLast(2).toIntOrNull()
                    if (suffixVal == null || suffixVal < rule.suffixRangeMin || suffixVal > rule.suffixRangeMax) {
                        continue
                    }
                }

                return corrected
            }
        }

        return null
    }
}
