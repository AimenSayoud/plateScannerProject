package com.example.alpr.database.format

/**
 * Decoded representation of an Algerian (DZ) license plate (`SSSSS(S) CYY WW`).
 */
data class AlgerianPlateInfo(
    val rawDigits: String,
    val serial: String,
    val middleGroup: String,
    val wilayaCode: String,
    val wilayaName: String,
    val categoryCode: Int,
    val categoryLabel: String,
    val yearDigits: String,
    val fullYear: Int
) {
    /** Canonical Algerian display format: `12345 - 118 - 16` or `074597 - 119 - 16`. */
    val formattedHyphen: String get() = "$serial - $middleGroup - $wilayaCode"

    /** Spaced display format: `12345 118 16`. */
    val formattedSpaced: String get() = "$serial $middleGroup $wilayaCode"

    /** Summary subtitle, e.g. `Alger (16) • Private Car • 2018`. */
    val summaryLabel: String get() = "$wilayaName ($wilayaCode) • $categoryLabel • $fullYear"
}

/**
 * Parser, formatter, and metadata decoder for Algerian license plates.
 */
object AlgerianPlateFormat {

    private val WILAYA_NAMES = mapOf(
        "01" to "Adrar",
        "02" to "Chlef",
        "03" to "Laghouat",
        "04" to "Oum El Bouaghi",
        "05" to "Batna",
        "06" to "Béjaïa",
        "07" to "Biskra",
        "08" to "Béchar",
        "09" to "Blida",
        "10" to "Bouira",
        "11" to "Tamanrasset",
        "12" to "Tébessa",
        "13" to "Tlemcen",
        "14" to "Tiaret",
        "15" to "Tizi Ouzou",
        "16" to "Alger",
        "17" to "Djelfa",
        "18" to "Jijel",
        "19" to "Sétif",
        "20" to "Saïda",
        "21" to "Skikda",
        "22" to "Sidi Bel Abbès",
        "23" to "Annaba",
        "24" to "Guelma",
        "25" to "Constantine",
        "26" to "Médéa",
        "27" to "Mostaganem",
        "28" to "M'Sila",
        "29" to "Mascara",
        "30" to "Ouargla",
        "31" to "Oran",
        "32" to "El Bayadh",
        "33" to "Illizi",
        "34" to "Bordj Bou Arréridj",
        "35" to "Boumerdès",
        "36" to "El Tarf",
        "37" to "Tindouf",
        "38" to "Tissemsilt",
        "39" to "El Oued",
        "40" to "Khenchela",
        "41" to "Souk Ahras",
        "42" to "Tipaza",
        "43" to "Mila",
        "44" to "Aïn Defla",
        "45" to "Naâma",
        "46" to "Aïn Témouchent",
        "47" to "Ghardaïa",
        "48" to "Relizane",
        "49" to "Timimoun",
        "50" to "Bordj Badji Mokhtar",
        "51" to "Ouled Djellal",
        "52" to "Béni Abbès",
        "53" to "In Salah",
        "54" to "In Guezzam",
        "55" to "Touggourt",
        "56" to "Djanet",
        "57" to "El M'Ghair",
        "58" to "El Meniaa",
        "59" to "Aflou",
        "60" to "Barika",
        "61" to "Ksar Chellala",
        "62" to "Messaad",
        "63" to "Aïn Oussera",
        "64" to "Boussaâda",
        "65" to "El Abiodh Sidi Cheikh",
        "66" to "El Kantara",
        "67" to "Bir El Ater",
        "68" to "Ksar El Boukhari",
        "69" to "El Aricha"
    )

    private val CATEGORY_LABELS = mapOf(
        1 to "Private Car",
        2 to "Heavy Truck",
        3 to "Light Van",
        4 to "Bus / Coach",
        5 to "Road Tractor",
        6 to "Tractor",
        7 to "Special Vehicle",
        8 to "Trailer",
        9 to "Motorcycle"
    )

    /**
     * Parses a raw or formatted Algerian plate string if it conforms to the 10/11-digit DZ format.
     * Returns null when the input is not a valid DZ plate.
     */
    fun parse(plateText: String, regionCode: String = "DZ"): AlgerianPlateInfo? {
        if (regionCode != "DZ") return null
        val digits = plateText.filter { it.isDigit() }
        if (digits.length != 10 && digits.length != 11) return null

        val serialLen = digits.length - 5
        val serial = digits.substring(0, serialLen)
        val middle = digits.substring(serialLen, serialLen + 3)
        val wilaya = digits.substring(serialLen + 3, digits.length)

        val category = middle[0].digitToIntOrNull() ?: return null
        if (category !in 1..9) return null

        val wilayaInt = wilaya.toIntOrNull() ?: return null
        if (wilayaInt !in 1..69) return null

        val yearDigits = middle.substring(1, 3)
        val yy = yearDigits.toIntOrNull() ?: return null
        val fullYear = if (yy <= 35) 2000 + yy else 1900 + yy

        return AlgerianPlateInfo(
            rawDigits = digits,
            serial = serial,
            middleGroup = middle,
            wilayaCode = wilaya,
            wilayaName = WILAYA_NAMES[wilaya] ?: "Wilaya $wilaya",
            categoryCode = category,
            categoryLabel = CATEGORY_LABELS[category] ?: "Category $category",
            yearDigits = yearDigits,
            fullYear = fullYear
        )
    }

    /** Formats a plate string for display (`12345 - 118 - 16` for valid DZ plates, or raw text otherwise). */
    fun formatForDisplay(plateText: String, regionCode: String = "DZ"): String =
        parse(plateText, regionCode)?.formattedHyphen ?: plateText

    /** Looks up a wilaya name by its 2-digit code (`"01"`..`"69"`). */
    fun wilayaName(code: String): String? = WILAYA_NAMES[code.padStart(2, '0')]
}
