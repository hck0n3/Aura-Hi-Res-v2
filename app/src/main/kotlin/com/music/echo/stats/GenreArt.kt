package iad1tya.echo.music.stats

/**
 * Owner 2026-12-04 («los géneros no tienen portadas y me aparecieron solo cuadros vacíos… todos los géneros de Aura tengan
 * portadas»): the artwork a genre draws, best source first. Pure (tested on the JVM): it only chooses among URLs the caller
 * already has; nothing is fetched here.
 *  1. PERSONAL: the covers of the user's own most listened songs of that genre ([ListeningStats.Summary.genreCovers]):
 *     [MOSAIC] or more make a 2×2 mosaic, fewer show the first one alone.
 *  2. The genre's own artwork from a page Aura already reads (Spotify's browse categories carry one).
 *  3. DESIGNED: the genre's colour with its initial, so a genre is never an empty box.
 */
object GenreArt {
    /** Covers of a mosaic (2×2). */
    const val MOSAIC = 4

    /** The cover of a genre tile beside its name, the smaller one of a narrow tile, and the gap between them (dp). */
    const val TILE_COVER_DP = 48
    const val TILE_COVER_NARROW_DP = 40
    const val TILE_GAP_DP = 10

    /** Least width left to the name beside the cover (dp): chosen in review, not measured. */
    const val TILE_MIN_TEXT_DP = 90

    /**
     * The cover size beside the name of a genre tile whose inside is [innerDp] wide, or null when even the narrow cover would
     * leave the name less than [TILE_MIN_TEXT_DP] or less than its longest word ([longestWordDp]): the cover then goes
     * behind the name, so no word is ever cut in the middle by the cover.
     */
    fun tileCoverDp(innerDp: Float, longestWordDp: Float): Int? {
        val need = maxOf(TILE_MIN_TEXT_DP.toFloat(), longestWordDp)
        return listOf(TILE_COVER_DP, TILE_COVER_NARROW_DP).firstOrNull { innerDp - it - TILE_GAP_DP >= need }
    }

    sealed interface Art {
        data class Mosaic(val urls: List<String>) : Art
        data class Single(val url: String) : Art

        /** [initial] is null when the name has no letter or digit: the tile draws a note instead. */
        data class Designed(val initial: String?) : Art
    }

    fun pick(personal: List<String>, remote: String?, title: String): Art {
        val own = personal.filter { it.isNotBlank() }.distinct()
        return when {
            own.size >= MOSAIC -> Art.Mosaic(own.take(MOSAIC))
            own.isNotEmpty() -> Art.Single(own.first())
            !remote.isNullOrBlank() -> Art.Single(remote)
            else -> Art.Designed(initial(title))
        }
    }

    /** The first letter or digit of [title], upper-cased («hip-hop/rap» → «H», «90s» → «9»); null when there is none. */
    fun initial(title: String): String? {
        var i = 0
        while (i < title.length) {
            val cp = title.codePointAt(i)
            if (Character.isLetterOrDigit(cp)) return String(Character.toChars(cp)).uppercase()
            i += Character.charCount(cp)
        }
        return null
    }
}
