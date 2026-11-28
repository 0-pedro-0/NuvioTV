package com.nuvio.tv.domain.livetv

/**
 * Intelligent detector and blocker for adult (+18) channels, categories, and streams.
 * Filters channels across the main catalog, EPG grid, fullscreen player, and zapping drawer.
 */
object AdultContentFilter {
    private val ADULT_KEYWORDS = setOf(
        "adult", "adulto", "adultos", "xxx", "18+", "+18", "nsfw", "erotic", "erotico", "erótico",
        "porn", "porno", "pornô", "playboy", "sextreme", "venus", "hustler", "penthouse",
        "brazzers", "redlight", "vivid", "dorcel", "private tv", "sexy hot", "sexyhot",
        "for man", "forman", "babestation", "x-rated", "hentai", "onlyfans", "camgirls"
    )

    private val ADULT_WORD_REGEX = Regex(
        "\\b(xxx|nsfw|porn|porno|erotic|erotico|playboy|sextreme|hustler|penthouse|brazzers|dorcel|sexyhot|hentai)\\b",
        RegexOption.IGNORE_CASE
    )

    private val AGE_18_REGEX = Regex("(^|\\s|\\[|\\()(18\\+|\\+18|R18|TV-MA|NC-17|X-RATED)(\\s|\\]|\\)|$)", RegexOption.IGNORE_CASE)

    fun isAdultText(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val normalized = text.trim().lowercase()
        if (AGE_18_REGEX.containsMatchIn(normalized)) return true
        if (ADULT_WORD_REGEX.containsMatchIn(normalized)) return true
        return ADULT_KEYWORDS.any { keyword ->
            normalized == keyword ||
                normalized.contains("[$keyword]") ||
                normalized.contains("($keyword)") ||
                normalized.startsWith("$keyword ") ||
                normalized.endsWith(" $keyword") ||
                normalized.contains(" $keyword ")
        }
    }

    fun isAdultChannel(
        name: String,
        categories: List<String>,
        description: String? = null,
        ageRating: String? = null
    ): Boolean {
        if (isAdultText(name)) return true
        if (categories.any { isAdultText(it) }) return true
        if (isAdultText(ageRating)) return true
        if (isAdultText(description)) return true
        return false
    }

    fun filterChannels(channels: List<LiveTvChannel>, blockAdult: Boolean): List<LiveTvChannel> {
        if (!blockAdult) return channels
        return channels.filterNot { it.isAdult }
    }
}
