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
 *
 * Review of row 1233: a leading «<playing artist> - » is not part of the title (a YouTube video «Artista - Título (Video
 * Oficial)»; the same rule as `ArtistMusicVideos.titleKey`), never any other prefix; with no artist of ours, or the local
 * scanner's «unknown artist» name ([unknownArtistName]), the artist does not decide. Traditional and Simplified Chinese
 * (周杰倫 / 周杰伦): the repo has no conversion table (android.icu's transliterator is API 29+, minSdk 26), so two artist names
 * written only in Han characters, of the same length and with at least half of them equal in place, count as the same
 * artist ([sameHanVariant]); two titles written only in Han characters that differ count as the same title only when they
 * have the same length, an artist is in common and both lengths are known and within the window ([sameHanLength]: 東風破 /
 * 东风破 share one character of three, so a closer test would still turn it away).
 */
object LyricsSongMatch {
    /** The length window lrc.red and SimpMusic use; a provider's own tighter window still applies on top of it. */
    const val DURATION_TOLERANCE_SECONDS = 10.0

    /** `R.string.unknown_artist` in the app's language: what the local scanner names a file without an artist tag. */
    @Volatile
    var unknownArtistName: String = ""

    fun isSameSong(
        title: String,
        artist: String,
        durationSeconds: Int,
        theirTitle: String?,
        theirArtist: String?,
        theirSeconds: Double?,
    ): Boolean {
        val wantedArtists =
            if (unknownArtistName.isNotBlank() && normalize(artist) == normalize(unknownArtistName)) emptyList() else artistKeys(artist)
        val artistPrefixes = if (wantedArtists.isEmpty()) emptyList() else wantedArtists + normalize(artist)
        val wantedTitle = titleKey(title, artistPrefixes)
        if (wantedTitle.isEmpty()) return false
        val theirTitleKey = titleKey(theirTitle.orEmpty(), artistPrefixes)
        val theirArtists = artistKeys(theirArtist.orEmpty())
        val artistInCommon = wantedArtists.any { ours ->
            theirArtists.any { it == ours || it.contains(ours) || ours.contains(it) || sameHanVariant(it, ours) }
        }
        if (wantedArtists.isNotEmpty() && theirArtists.isNotEmpty() && !artistInCommon) return false
        val lengthsKnown = durationSeconds > 0 && theirSeconds != null && theirSeconds > 0
        if (lengthsKnown && abs(theirSeconds!! - durationSeconds) > DURATION_TOLERANCE_SECONDS) return false
        if (theirTitleKey == wantedTitle) return true
        return sameHanLength(theirTitleKey, wantedTitle) && artistInCommon && lengthsKnown
    }

    /**
     * Two keys written only in Han characters, of the same length, with at least half of the characters equal in the same
     * place: how a Traditional and a Simplified spelling of one name look (周杰倫 / 周杰伦) without a conversion table.
     */
    private fun sameHanVariant(first: String, second: String): Boolean {
        if (!sameHanLength(first, second)) return false
        val a = first.filterNot { it == ' ' }
        val b = second.filterNot { it == ' ' }
        return a.indices.count { a[it] == b[it] } * 2 >= a.length
    }

    /** Two keys written only in Han characters and of the same length (a Traditional/Simplified pair keeps the length). */
    private fun sameHanLength(first: String, second: String): Boolean {
        val a = first.filterNot { it == ' ' }
        val b = second.filterNot { it == ' ' }
        return a.isNotEmpty() && a.length == b.length && a.isAllHan() && b.isAllHan()
    }

    private fun String.isAllHan(): Boolean =
        codePoints().allMatch { Character.UnicodeScript.of(it) == Character.UnicodeScript.HAN }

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

    private fun titleKey(title: String, artistPrefixes: List<String>): String {
        val dash = title.indexOf(" - ")
        val withoutArtist =
            if (dash > 0 && normalize(title.substring(0, dash)).let { it.isNotEmpty() && it in artistPrefixes }) title.substring(dash + 3) else title
        return normalize(
            LyricsQuery.cleanTitle(withoutArtist)
                .replace(BRACKETED_VERSION_NOISE, " ")
                .replace(REMASTER_MARK, " ")
                .replace(TRAILING_FEATURE, ""),
        )
    }

    private fun artistKeys(artist: String): List<String> =
        artist.split(ARTIST_SEPARATOR).map(::normalize).filter { it.isNotEmpty() }

    private fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(ACCENT, "")
            .replace(APOSTROPHE, "")
            .replace(NON_WORD, " ")
            .trim()
}

/** Review of row 1233: a provider found only other songs, every hit it read failed [LyricsSongMatch.isSameSong]. */
internal class LyricsSongMismatch : IllegalStateException("Only other songs found")

/**
 * One provider call's use of [LyricsSongMatch.isSameSong]: remembers whether it turned a hit away and whether it took any,
 * so a miss caused only by other songs comes back as a [LyricsSongMismatch], not as an ordinary «no lyrics».
 */
internal class LyricsSongCheck(
    private val title: String,
    private val artist: String,
    private val durationSeconds: Int,
) {
    @Volatile private var rejected = false
    @Volatile private var accepted = false

    fun accepts(theirTitle: String?, theirArtist: String?, theirSeconds: Double?): Boolean =
        LyricsSongMatch.isSameSong(title, artist, durationSeconds, theirTitle, theirArtist, theirSeconds)
            .also { if (it) accepted = true else rejected = true }

    /** [result], unless it is a miss with no network trouble and every hit read was another song. */
    fun verdict(result: Result<String>): Result<String> {
        val error = result.exceptionOrNull() ?: return result
        return if (rejected && !accepted && !isNetworkTrouble(error)) Result.failure(LyricsSongMismatch()) else result
    }
}

/** An HTTP answer or an I/O failure anywhere in [error]'s causes: the provider could not really be asked. */
internal fun isNetworkTrouble(error: Throwable): Boolean {
    var current: Throwable? = error
    var depth = 0
    while (current != null && depth++ < 8) {
        if (current is java.io.IOException || current is io.ktor.client.plugins.ResponseException) return true
        current = current.cause
    }
    return false
}
