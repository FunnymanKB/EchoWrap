package com.echowrap.app.util

/**
 * Cleans website watermarks (e.g., MassTamilan.com, MassTamilan.dev, Starmusiq, Isaimini)
 * and dangling separators from song titles, artist tags, and album tags offline.
 */
object TagCleaner {

    private val SITE_WATERMARK_REGEX = Regex(
        pattern = """(?i)(?:\s*[-–—|/•]\s*|\s*[\(\[]\s*|\b)(?:www\.)?(?:masstamilan|starmusiq|isaimini|tamilwire|tamilmp3|pagalworld|djpunjab|songspk|mp3khan|wapking|pendujatt|mr-jatt|sensongs|naasongs)(?:\.[a-z0-9]{2,6})?(?:\s*[\)\]])?""",
        option = RegexOption.IGNORE_CASE
    )

    private val TRAILING_URL_REGEX = Regex(
        pattern = """(?i)(?:\s*[-–—|/•]\s*|\s+)(?:www\.)?[a-z0-9-]+\.(?:com|in|dev|io|fm|net|org|co|me)\b"""
    )

    private val MULTI_SPACE_REGEX = Regex("""\s{2,}""")
    private val DANGLING_SEP_REGEX = Regex("""^[\s\-–—|/•]+|[\s\-–—|/•]+$""")

    fun cleanTitle(raw: String): String = cleanCommon(raw)

    fun cleanAlbum(raw: String): String {
        val cleaned = cleanCommon(raw)
        return if (cleaned.equals("<unknown>", ignoreCase = true) ||
            cleaned.equals("unknown album", ignoreCase = true)
        ) {
            ""
        } else {
            cleaned
        }
    }

    fun cleanArtist(raw: String): String {
        val cleaned = cleanCommon(raw)
        return if (cleaned.isEmpty() ||
            cleaned.equals("<unknown>", ignoreCase = true) ||
            cleaned.equals("unknown", ignoreCase = true)
        ) {
            "Unknown Artist"
        } else {
            cleaned
        }
    }

    private fun cleanCommon(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .replace(SITE_WATERMARK_REGEX, " ")
            .replace(TRAILING_URL_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .replace(DANGLING_SEP_REGEX, "")
            .trim()
    }
}
