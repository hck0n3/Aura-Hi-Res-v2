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
 * Review of row 1233: a leading «X - » is not part of the title when X credits one of our artists or one of the hit's (a
 * YouTube video «Artista - Título (Video Oficial)», a channel upload «Adele - Hello (Lyrics)» by «7clouds», an untagged
 * «Adele - Hello.mp3», «Bad Bunny x Jhay Cortez - Dákiti»; X is split like a credit list), never any other prefix. When X
 * credits one of the hit's artists, the title has named the artist, so the artist check is met. The dash may be «-», «–» or «—».
 * Names are compared by whole words («Daddy Yankee» is in «Luis Fonsi, Daddy Yankee»; «Eve» is not in «Steve Aoki», review 7
 * of row 1233). With no artist of ours, or the
 * local scanner's «unknown artist» name ([unknownArtistName]), the artist does not decide. Otherwise names must be equal once
 * normalized: a Traditional and a Simplified Chinese spelling (周杰倫 / 周杰伦) are different names here (accepted cost, row 1233).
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
        val theirArtists = artistKeys(theirArtist.orEmpty())
        val ourNames = if (wantedArtists.isEmpty()) emptyList() else creditNames(artist)
        val theirNames = creditNames(theirArtist.orEmpty())
        val artistNames = ourNames + theirNames
        val wantedTitle = titleKey(title, artistNames)
        if (wantedTitle.isEmpty() || titleKey(theirTitle.orEmpty(), artistNames) != wantedTitle) return false
        val titleCreditsTheirArtist = credit(title)?.first?.any { it in theirNames } == true
        if (!titleCreditsTheirArtist && wantedArtists.isNotEmpty() && theirArtists.isNotEmpty() &&
            wantedArtists.none { ours -> theirArtists.any { sameName(it, ours) } }
        ) return false
        if (durationSeconds > 0 && theirSeconds != null && theirSeconds > 0 &&
            abs(theirSeconds - durationSeconds) > DURATION_TOLERANCE_SECONDS
        ) return false
        return true
    }

    private val BRACKETED_VERSION_NOISE =
        Regex("""[(\[]\s*(?:feat\.?|ft\.?|featuring|with|prod\.?)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

    /**
     * A remaster mark and nothing else, in brackets or after " - ", with its year before or after:
     * "(Remastered 2011)", "(2011 Remaster)", "[2009 Digital Remaster]", "- Remastered 2011". A bracket that also
     * says something else ("(Live / Remastered 2011)") stays, so it can still tell a recording apart.
     */
    private val REMASTER_MARK = Regex(
        """(?:[(\[]\s*|\s[-–—]\s+)(?:\d{4}\s+)?(?:digital(?:ly)?\s+)?remaster(?:ed)?(?:\s+(?:in\s+)?\d{4})?(?:\s+version)?\s*(?:[)\]]|$)""",
        RegexOption.IGNORE_CASE,
    )
    private val TRAILING_FEATURE = Regex("""\s(?:feat\.?|ft\.?|featuring)\s.*$""", RegexOption.IGNORE_CASE)
    private val ARTIST_SEPARATOR = Regex("""[,&/]|\b(?:feat\.?|ft\.?|featuring|with|x)\b""", RegexOption.IGNORE_CASE)

    /** A credit list before « - »: the artist separators plus «y» and «and» («Simon and Garfunkel - The Boxer»). */
    private val CREDIT_SEPARATOR = Regex("""[,&/]|\b(?:feat\.?|ft\.?|featuring|with|x|y|and)\b""", RegexOption.IGNORE_CASE)
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val ACCENT = Regex("""\p{Mn}+""")
    private val APOSTROPHE = Regex("""['’ʼ`´]""")

    /** Each name a credit list names, and the list whole, normalized. */
    private fun creditNames(credit: String): List<String> =
        (credit.split(CREDIT_SEPARATOR).map(::normalize) + normalize(credit)).filter { it.isNotEmpty() }

    /** The dash between a credit and the title: «-», «–» or «—» with a space on each side. */
    private val CREDIT_DASH = Regex("""\s[-–—]\s""")

    /** «X - rest» as X's [creditNames] and rest; null without a credit before the dash. */
    private fun leadingCredit(title: String): Pair<List<String>, String>? {
        val dash = CREDIT_DASH.find(title)?.takeIf { it.range.first > 0 } ?: return null
        val names = creditNames(title.substring(0, dash.range.first))
        return if (names.isEmpty()) null else names to title.substring(dash.range.last + 1)
    }

    /**
     * A label upload with no dash: «SEVENTEEN (세븐틴) 'HOT' Official MV», «TWICE "FANCY" M/V». A name, at most one bracketed
     * group, one quoted title and nothing after it but video tags ([LyricsQuery.cleanTitle]). Review 8 of row 1233.
     */
    private val QUOTED_LABEL = Regex("""^\s*(.+?)\s*(?:\(([^)]*)\)\s*)?(?:'([^']+)'|"([^"]+)"|‘([^’]+)’|“([^”]+)”)(.*)$""")

    /** «Name (group) 'Title' tags» as the names of Name and group, and Title; null for any other shape. */
    private fun quotedLabel(title: String): Pair<List<String>, String>? {
        val match = QUOTED_LABEL.find(title) ?: return null
        val quoted = (3..6).firstNotNullOfOrNull { match.groupValues[it].takeIf(String::isNotBlank) } ?: return null
        if (LyricsQuery.cleanTitle("q" + match.groupValues[7]) != "q") return null
        val names = creditNames(match.groupValues[1]) + creditNames(match.groupValues[2])
        return if (names.isEmpty()) null else names to quoted
    }

    /** The credit a title opens with: «X - rest», or with no dash at all a [quotedLabel]. */
    private fun credit(title: String): Pair<List<String>, String>? =
        leadingCredit(title) ?: if (CREDIT_DASH.containsMatchIn(title)) null else quotedLabel(title)

    /** Two normalized names are the same artist when one is the other's words, in order, whole («eve» ≠ «steve aoki»). */
    private fun sameName(a: String, b: String): Boolean {
        val x = a.split(' ')
        val y = b.split(' ')
        val (shorter, longer) = if (x.size <= y.size) x to y else y to x
        return (0..longer.size - shorter.size).any { i -> longer.subList(i, i + shorter.size) == shorter }
    }

    private fun titleKey(title: String, artistNames: List<String>): String {
        val withoutArtist = credit(title)?.takeIf { (names, _) -> names.any { it in artistNames } }?.second ?: title
        return normalize(
            LyricsQuery.cleanTitle(withoutArtist)
                .replace(BRACKETED_VERSION_NOISE, " ")
                .replace(REMASTER_MARK, " ")
                .replace(TRAILING_FEATURE, ""),
        )
    }

    /** The credited names; a name that is only a separator word (the band «X») is kept whole, not read as no artist. */
    private fun artistKeys(artist: String): List<String> =
        artist.split(ARTIST_SEPARATOR).map(::normalize).filter { it.isNotEmpty() }
            .ifEmpty { listOf(normalize(artist)).filter { it.isNotEmpty() } }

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
