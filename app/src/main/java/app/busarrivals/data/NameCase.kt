package app.busarrivals.data

/**
 * KMB sends its English names in capitals ("SHEK TONG TSUI UC COMPLEX"); Citybus writes them in mixed case.
 * This puts a capitals name into the same style ("Shek Tong Tsui UC Complex"), keeping abbreviations and
 * brand names as they are written. A name that is already mostly lower case is left alone.
 */
object NameCase {
    /** Kept in capitals: abbreviations and brand names seen in the KMB and Citybus feeds. */
    private val KEEP = setOf(
        "AM", "PM", "BBI", "CAD", "CCC", "CLP", "CNT", "DB", "DHC", "DHL", "EKCC", "EMSD", "GTC", "HK", "HKCEC", "HKCECE",
        "HKSYU", "HKU", "HKUST", "HQ", "HSBC", "HSR", "HZMB", "IFC", "II", "III", "IV", "IVE", "JPC", "KMB", "LOHAS",
        "KLN", "LWB", "MOKO", "MTR", "MUSEA", "NOVO", "OSH", "PTI", "RTHK", "SPCA", "TKO", "UC", "WKCD", "WM", "YMCA", "YOHO", "YWCA",
    )
    /** Written in a particular way. */
    private val SPECIAL = mapOf("MEGABOX" to "MegaBox", "SKYCITY" to "SkyCity", "APM" to "apm")
    /** Lower case inside a name ("Mayfair by the Sea"), never first. Not "ON", "TO", "SO" or "A": those are Cantonese names. */
    private val SMALL = setOf("OF", "AND", "THE", "BY", "FOR", "AT")

    private val word = Regex("[A-Za-z]+(?:'[A-Za-z]+)?")

    fun tidy(s: String): String {
        val letters = s.count { it.isLetter() }
        if (letters == 0) return s
        // Mostly capitals: KMB's style. A Citybus name with one capitals word ("LOHAS Park") is left as written.
        if (s.count { it.isLowerCase() } * 3 > letters) return s
        var first = true
        return word.replace(s) { m ->
            val w = m.value
            val start = first
            first = false
            val prev = s.getOrNull(m.range.first - 1)
            when {
                w.any { it.isLowerCase() } -> w
                w.length == 1 -> w
                // "1ST" is one token to a reader: "1st".
                prev != null && prev.isDigit() -> w.lowercase()
                w in KEEP -> w
                w in SPECIAL -> SPECIAL.getValue(w)
                // Small words start each part too: "Argyle Street, The Astrid", "(The Mall)".
                !start && w in SMALL && s.substring(0, m.range.first).trimEnd().lastOrNull()?.let { it.isLetterOrDigit() || it == '.' } == true -> w.lowercase()
                else -> w[0] + w.substring(1).lowercase()
            }
        }
    }
}
