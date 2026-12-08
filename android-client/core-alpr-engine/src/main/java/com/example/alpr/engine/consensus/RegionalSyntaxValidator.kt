package com.example.alpr.engine.consensus

import org.json.JSONObject

/**
 * Regional plate syntax validator and homoglyph corrector driven by
 * shared-specs/regional_syntax_rules.json (schema 4.0).
 *
 * Same algorithm as the Python reference (ml-platform/alpr_ml/syntax.py); both are checked
 * against shared-specs/conformance/syntax_cases.json:
 *  1. Normalise: upper-case, drop spaces, hyphens and dots.
 *  2. For each format of matching length, keep each character its slot class allows, otherwise
 *     map it through to_digit (digit slots) or to_letter (letter slots), counting a correction.
 *  3. Discard candidates failing a forbidden slice, a numeric slice or the region regex.
 *  4. Return the candidate with the fewest corrections; ties go to the earlier format.
 * Unknown regions fail closed; [ANY_REGION] only checks length and character set.
 */
class RegionalSyntaxValidator(syntaxJsonString: String) {

    companion object {
        const val ANY_REGION = "ANY"
        private val STRIP = Regex("[\\s\\-.]")
        private val ALNUM = Regex("^[0-9A-Z]+$")
    }

    internal enum class SlotKind { LETTER, DIGIT, ANY }

    internal class SlotClass(val kind: SlotKind, val chars: Set<Char>)

    internal class ForbiddenSlice(val start: Int, val end: Int, val values: Set<String>)

    internal class NumericSlice(val fromEnd: Int, val length: Int, val min: Int, val max: Int)

    class Region internal constructor(
        val code: String,
        val name: String,
        internal val formats: List<String>,
        internal val regex: Regex,
        private val classes: Map<Char, SlotClass>,
        private val forbiddenSlices: List<ForbiddenSlice>,
        private val numericSlices: List<NumericSlice>
    ) {
        internal fun slotClass(key: Char): SlotClass = classes.getValue(key)

        internal fun passesConstraints(candidate: String): Boolean {
            for (rule in forbiddenSlices) {
                if (candidate.substring(rule.start, rule.end) in rule.values) return false
            }
            for (rule in numericSlices) {
                val start = candidate.length - rule.fromEnd
                val value = candidate.substring(start, start + rule.length).toInt()
                if (value < rule.min || value > rule.max) return false
            }
            return regex.matches(candidate)
        }
    }

    private val toDigit: Map<Char, Char>
    private val toLetter: Map<Char, Char>
    private val anyMinLength: Int
    private val anyMaxLength: Int
    val regions: Map<String, Region>

    init {
        val root = JSONObject(syntaxJsonString)
        require(root.getString("schema_version") == "4.0") { "Unsupported syntax schema ${root.getString("schema_version")}" }

        val maps = root.getJSONObject("homoglyph_maps")
        toDigit = charMap(maps.getJSONObject("to_digit"))
        toLetter = charMap(maps.getJSONObject("to_letter"))

        val any = root.getJSONObject("any_region")
        anyMinLength = any.getInt("min_length")
        anyMaxLength = any.getInt("max_length")

        val defaultClasses = parseClasses(root.getJSONObject("default_classes"))

        val parsed = LinkedHashMap<String, Region>()
        val regionArray = root.getJSONArray("regions")
        for (i in 0 until regionArray.length()) {
            val r = regionArray.getJSONObject(i)
            val classes = HashMap(defaultClasses)
            r.optJSONObject("classes")?.let { classes.putAll(parseClasses(it)) }

            val formats = List(r.getJSONArray("formats").length()) { r.getJSONArray("formats").getString(it) }
            val forbidden = r.optJSONArray("forbidden_slices")?.let { arr ->
                List(arr.length()) {
                    val o = arr.getJSONObject(it)
                    val values = o.getJSONArray("values")
                    ForbiddenSlice(o.getInt("start"), o.getInt("end"), List(values.length()) { v -> values.getString(v) }.toSet())
                }
            } ?: emptyList()
            val numeric = r.optJSONArray("numeric_slices")?.let { arr ->
                List(arr.length()) {
                    val o = arr.getJSONObject(it)
                    NumericSlice(o.getInt("from_end"), o.getInt("length"), o.getInt("min"), o.getInt("max"))
                }
            } ?: emptyList()

            val code = r.getString("code")
            parsed[code] = Region(
                code = code,
                name = r.getString("name"),
                formats = formats,
                regex = Regex(r.getString("regex")),
                classes = classes,
                forbiddenSlices = forbidden,
                numericSlices = numeric
            )
        }
        regions = parsed
    }

    /** Returns the corrected plate, or null if [rawPlate] is not valid for [regionCode]. */
    fun validateAndCorrect(rawPlate: String, regionCode: String): String? {
        val text = normalize(rawPlate)
        if (regionCode == ANY_REGION) {
            return text.takeIf { it.length in anyMinLength..anyMaxLength && ALNUM.matches(it) }
        }
        val region = regions[regionCode] ?: return null
        if (text.isEmpty()) return null

        var best: String? = null
        var bestCorrections = Int.MAX_VALUE
        for (format in region.formats) {
            if (format.length != text.length) continue
            val (candidate, corrections) = applyFormat(text, format, region) ?: continue
            if (corrections < bestCorrections && region.passesConstraints(candidate)) {
                best = candidate
                bestCorrections = corrections
            }
        }
        return best
    }

    private fun applyFormat(text: String, format: String, region: Region): Pair<String, Int>? {
        val out = StringBuilder(text.length)
        var corrections = 0
        for (i in text.indices) {
            val ch = text[i]
            val slot = region.slotClass(format[i])
            if (ch in slot.chars) {
                out.append(ch)
                continue
            }
            val mapped = when (slot.kind) {
                SlotKind.DIGIT -> toDigit[ch]
                SlotKind.LETTER -> toLetter[ch]
                SlotKind.ANY -> null
            }
            if (mapped == null || mapped !in slot.chars) return null
            out.append(mapped)
            corrections++
        }
        return out.toString() to corrections
    }

    private fun normalize(raw: String) = raw.replace(STRIP, "").uppercase()

    private fun charMap(obj: JSONObject): Map<Char, Char> =
        obj.keys().asSequence().associate { it[0] to obj.getString(it)[0] }

    private fun parseClasses(obj: JSONObject): Map<Char, SlotClass> =
        obj.keys().asSequence().associate { key ->
            val c = obj.getJSONObject(key)
            val kind = when (c.getString("kind")) {
                "letter" -> SlotKind.LETTER
                "digit" -> SlotKind.DIGIT
                else -> SlotKind.ANY
            }
            key[0] to SlotClass(kind, c.getString("chars").toSet())
        }
}
