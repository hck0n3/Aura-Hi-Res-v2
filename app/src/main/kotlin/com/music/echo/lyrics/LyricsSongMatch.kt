package iad1tya.echo.music.lyrics

import java.text.Normalizer
import kotlin.math.abs

/**
 * Row 1233 (owner 2026-12-14: «Las letras de algunas canciones no coinciden… si no hay letra para la canción que la busque en
 * los demás proveedores y si no hay que no ponga y listo»): the one test a provider's search hit must pass before its lyrics
 * can reach [LyricsProviderRace]. A hit that fails it is a miss for that provider, so the race goes on with the others, and
 * with no provider left the song shows no lyrics.
 *
 * The rule is lrc.red's (row 1190), moved here so every provider that picks among search hits uses the same one:
 *  · the same title, without the video tags [LyricsQuery.cleanTitle] removes and the credits and remaster marks that do not
 *    change the recording; «(Live)», «(Acoustic)» or «(Remix)» stay, so another recording never matches;
 *  · an artist in common, when both sides name one;
 *  · a length within [DURATION_TOLERANCE_SECONDS], when both sides know it.
 * A hit without a title is not this song. Case, accents and apostrophes do not count, as in LrcLib's `tokenize`.
 */
object LyricsSongMatch {
    /** The length window lrc.red and SimpMusic use; a provider's own tighter window still applies on top of it. */
    const val DURATION_TOLERANCE_SECONDS = 10.0

    fun isSameSong(
        title: String,
        artist: String,
        durationSeconds: Int,
        theirTitle: String?,
        theirArtist: String?,
        theirSeconds: Double?,
    ): Boolean {
        val wantedTitle = titleKey(title)
        if (wantedTitle.isEmpty() || titleKey(theirTitle.orEmpty()) != wantedTitle) return false
        val wantedArtists = artistKeys(artist)
        val theirArtists = artistKeys(theirArtist.orEmpty())
        if (wantedArtists.isNotEmpty() && theirArtists.isNotEmpty() &&
            wantedArtists.none { ours -> theirArtists.any { it == ours || it.contains(ours) || ours.contains(it) } }
        ) return false
        if (durationSeconds > 0 && theirSeconds != null && theirSeconds > 0 &&
            abs(theirSeconds - durationSeconds) > DURATION_TOLERANCE_SECONDS
        ) return false
        return true
    }

    private val BRACKETED_VERSION_NOISE =
        Regex("""[(\[]\s*(?:feat\.?|ft\.?|with|prod\.?)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

    /**
     * A remaster mark and nothing else, in brackets or after " - ", with its year before or after:
     * "(Remastered 2011)", "(2011 Remaster)", "[2009 Digital Remaster]", "- Remastered 2011". A bracket that also
     * says something else ("(Live / Remastered 2011)") stays, so it can still tell a recording apart.
     */
    private val REMASTER_MARK = Regex(
        """(?:[(\[]\s*|\s[-–—]\s+)(?:\d{4}\s+)?(?:digital(?:ly)?\s+)?remaster(?:ed)?(?:\s+(?:in\s+)?\d{4})?(?:\s+version)?\s*(?:[)\]]|$)""",
        RegexOption.IGNORE_CASE,
    )
    private val TRAILING_FEATURE = Regex("""\s(?:feat\.?|ft\.?)\s.*$""", RegexOption.IGNORE_CASE)
    private val ARTIST_SEPARATOR = Regex("""[,&/]|\b(?:feat\.?|ft\.?|with|x)\b""", RegexOption.IGNORE_CASE)
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val ACCENT = Regex("""\p{Mn}+""")
    private val APOSTROPHE = Regex("""['’ʼ`´]""")

    private fun titleKey(title: String): String =
        normalize(
            LyricsQuery.cleanTitle(title)
                .replace(BRACKETED_VERSION_NOISE, " ")
                .replace(REMASTER_MARK, " ")
                .replace(TRAILING_FEATURE, ""),
        )

    private fun artistKeys(artist: String): List<String> =
        artist.split(ARTIST_SEPARATOR).map(::normalize).filter { it.isNotEmpty() }

    private fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(ACCENT, "")
            .replace(APOSTROPHE, "")
            .replace(NON_WORD, " ")
            .trim()
}
