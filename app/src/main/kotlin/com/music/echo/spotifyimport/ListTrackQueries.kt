package iad1tya.echo.music.spotifyimport

/**
 * Owner 2026-12-03: «verifica que todo el contenido lo cargue bien a toda costa, ya que sí existe en YouTube». The extra YouTube Music
 * search text tried for a song of an artist-page list ([SpotifyImportRepository.matchListTrack]) once the usual two («artist title» and
 * «title - artist») found nothing: the title without what Spotify and Apple add to it and YouTube Music does not — a «(feat. …)» or
 * «(with …)» credit, a remaster tag, «- Single Version», «- Radio Edit», «- From "…"». A live or acoustic tag stays: it names another
 * recording, which the strict matching would refuse anyway. Only the SEARCH changes; the song taken is still the one the strict matching
 * ([SpotifyTrackMatcher]) accepts for the track's real title. Pure, for JVM tests.
 */
object ListTrackQueries {

    private val FEAT = Regex("""\s*[(\[]\s*(?:feat\.?|ft\.?|featuring|with|con)\s[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

    private const val CATALOG =
        """(?:(?:\d{4}\s+)?(?:digital(?:ly)?\s+)?re-?master(?:ed)?(?:\s+(?:version|\d{4}))*(?:\s+version)?""" +
            """|single version|single edit|radio edit|radio version|album version|bonus track|from\s+["“'][^"”']*["”'])"""

    private val BRACKETED = Regex("""\s*[(\[]\s*$CATALOG\s*[)\]]""", RegexOption.IGNORE_CASE)
    private val TRAILING = Regex("""\s+[-–—]\s+$CATALOG\s*$""", RegexOption.IGNORE_CASE)

    /** [title] without credits and catalog tags; the title itself when nothing is left. */
    fun cleanTitle(title: String): String {
        var cleaned = title
        while (true) {
            val previous = cleaned
            cleaned = FEAT.replace(cleaned, "")
            cleaned = BRACKETED.replace(cleaned, "")
            cleaned = TRAILING.replace(cleaned, "")
            if (cleaned == previous) break
        }
        return cleaned.replace(Regex("""\s+"""), " ").trim().ifEmpty { title.trim() }
    }

    /** «artist cleaned title»; null when cleaning changes nothing (the usual queries already searched it). */
    fun cleanedQuery(title: String, firstArtist: String?): String? {
        val cleaned = cleanTitle(title)
        if (cleaned == title.trim()) return null
        val artist = firstArtist?.trim().orEmpty()
        return if (artist.isEmpty()) cleaned else "$artist $cleaned"
    }

    /** «title album» (owner 2026-12-05, one more way to find a list's track); null with no album, or one titled as the track. */
    fun albumQuery(title: String, album: String?): String? {
        val name = album?.trim().orEmpty()
        if (name.isEmpty() || name.equals(title.trim(), ignoreCase = true)) return null
        return "${title.trim()} $name"
    }
}
