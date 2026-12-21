package iad1tya.echo.music.spotifyimport

import com.aura.migration.model.SourceTrack
import com.aura.migration.model.YtmCandidate
import com.aura.migration.resolver.RecordingMatcher
import com.aura.migration.resolver.Scorer
import com.aura.migration.resolver.Similarity
import com.aura.migration.resolver.TextNormalizer
import java.text.Normalizer
import kotlin.math.abs

/**
 * Registry row 832 (owner 2026-11-24: «quiero que la sincronización sea exacta»). The Spotify import used to accept any candidate whose
 * SpotifyMapper.matchScore reached 0.5, so another song by the same artist with a ±2 s duration (0.55) or the same title by any artist
 * (0.65) was imported, liked and pushed as if it were the user's song.
 *
 * Spotify tracks now go through the migration module's strict [Scorer] (ACCEPT 75 + MARGIN 10 over the runner-up), with three gates
 * that Scorer alone does not enforce: an empty normalized title or artist is never a match, the artist must match near-exactly, and
 * every word of the shorter title must be in the other one (Scorer only weighs the title at 20 points, so same artist + same duration
 * would pass without it; a similarity bar is not enough either: «love me» / «love you» scores 0.87). Pure, for JVM tests.
 *
 * Registry row 843: on top of that, the song taken must be the same RECORDING per [RecordingMatcher] (SongMirror's rules: no
 * live / remix / cover / acoustic / sped up… for the studio song or the reverse, complete performer credits, durations within
 * 5 s). It can only turn a pick into «no encontrada», never pick a song these gates would not: the best candidate it accepts must
 * still clear ACCEPT and the margin over every other gated candidate, the rejected ones included.
 */
object SpotifyTrackMatcher {
    /** The «casan casi perfecto» bar Scorer itself uses for the artist before trusting a match without duration. */
    const val NEAR_EXACT = 0.85f

    /** Scorer's top duration band: two uploads this close, with the same title and artist, are the same recording. */
    private const val SAME_RECORDING_MS = 2_000L

    private class Scored<T>(
        val item: T,
        /** Not the other kind of recording, live or studio ([sameKind]): only then may this candidate be taken. */
        val sameKind: Boolean,
        val candidate: YtmCandidate,
        val score: Float,
        val title: String,
        val artist: String,
        val durationMs: Long?,
    )

    /** The candidate [source] really is, or null when none is (or two different songs are too close to tell apart). */
    fun <T> pick(source: SourceTrack, candidates: List<Pair<T, YtmCandidate>>): T? {
        val title = TextNormalizer.normalize(source.title)
        if (title.isEmpty()) return null
        val artists = source.artists.filter { artistKey(it).isNotEmpty() }
        if (artists.isEmpty()) return null

        // Owner 2026-12-21: every candidate counts for the margin below; only one as live (or studio) as [source] may be taken.
        val scored = candidates.mapNotNull { (item, candidate) ->
            val sameKind = sameKind(source.title, source.album, candidate.title, candidate.album)
            evaluate(source, title, artists, item, candidate.copy(title = alignLive(source.title, source.album, candidate.title, candidate.album)), sameKind)
        }
            .sortedByDescending { it.score }
        val ranked = scored.filter { it.sameKind }
        val best = ranked.firstOrNull { RecordingMatcher.accepts(source, it.candidate) } ?: return null
        if (best.score < Scorer.ACCEPT) return null
        // The same recording uploaded twice (album + single) is not ambiguity: either one is the user's song.
        val runnerUp = scored.firstOrNull { it !== best && !sameRecording(best, it) }
        if (runnerUp != null && best.score - runnerUp.score < Scorer.MARGIN) return null
        return best.item
    }

    /**
     * Owner 2026-12-21 («si trae de Apple Music los en vivo, que los traiga en vivo a YouTube y no las versiones estudio»): whether the
     * candidate may be the song as far as live or studio goes. A song is live by its title or its album ([isLiveText], [isLiveAlbum]):
     * «Tu Fidelidad» on «Noche de Gloria (En Vivo)» is live. The candidate is the other kind only when its album is known and is another
     * release ([sameRelease]): the studio «Tu Fidelidad» on the album «Tu Fidelidad» is never the live track, nor a live album's take the
     * studio one. The same release without the live words («Noche de Gloria») or an unknown album: as before (the duration decides).
     */
    fun sameKind(title: String, album: String?, candidateTitle: String, candidateAlbum: String?): Boolean {
        val live = isLiveText(title) || isLiveAlbum(album)
        val candidateLive = isLiveText(candidateTitle) || isLiveAlbum(candidateAlbum)
        if (live == candidateLive || sameRelease(album, candidateAlbum)) return true
        return if (live) candidateAlbum.isNullOrBlank() else album.isNullOrBlank()
    }

    /**
     * [candidateTitle] as compared with the song [title] when the song is live by its album only: a generic live part of the candidate's
     * title («(En Vivo)», «(Live)»), or any when it is on the same release, is not counted against it; and a song whose title says live
     * («Eres - Live at Wembley») lends that part to the same release's untitled take. Any other pair: as it is (two concerts stay two).
     */
    internal fun alignLive(title: String, album: String?, candidateTitle: String, candidateAlbum: String?): String {
        val marked = isLiveText(title)
        val candidateMarked = isLiveText(candidateTitle)
        val release = sameRelease(album, candidateAlbum)
        return when {
            !marked && candidateMarked && isLiveAlbum(album) ->
                livePart(candidateTitle)?.takeIf { release || fold(it) in GENERIC_LIVE }?.let { candidateTitle.replace(it, " ").trim() } ?: candidateTitle
            marked && !candidateMarked && release && isLiveAlbum(candidateAlbum) -> livePart(title)?.let { "$candidateTitle $it" } ?: candidateTitle
            else -> candidateTitle
        }
    }

    private val BRACKETED = Regex("""[(\[]([^)\]]*)[)\]]""")
    private val DASH_TAIL = Regex("""\s[-–—]\s([^-–—]*)$""")
    private val MARKS = Regex("""\p{M}+""")
    private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")

    /** A part that says live and nothing else: «En Vivo», «Live», «Ao Vivo», «En Directo», «Directo», «Vivo». */
    private val GENERIC_LIVE = setOf("en vivo", "live", "ao vivo", "en directo", "directo", "vivo", "en concierto")

    /** Words that say live wherever they stand. */
    private val LIVE_ANYWHERE = Regex("""(?<![\p{L}\p{N}])(en vivo|ao vivo|en directo|en concierto)(?![\p{L}\p{N}])""")

    /** A bracket or dash part, or a whole album title, that is the live version: «Live», «Live at Wembley», «Live 2019», «Unplugged». */
    private val LIVE_PART = Regex("""^(?:live|directo|vivo|unplugged|mtv unplugged|live (?:at|from|desde) .+|live \d{4})$""")

    private fun fold(text: String): String =
        NOT_WORD.replace(MARKS.replace(Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD), ""), " ").trim()

    /** A bracket that starts with it: «(Live in Paris)», «[Vivo]». */
    private val LIVE_BRACKET = Regex("""^(?:live|vivo|directo)(?: .*)?$""")

    /**
     * A title that says live: «en vivo» / «ao vivo» / «en directo» / «en concierto» anywhere, a bracket («(En Vivo)», «(Live in Paris)»)
     * or the last dash part («- Live at Wembley»). Not «Vivo en Ti», «Live Forever», «Artista - Vivo en Ti».
     */
    internal fun isLiveText(text: String?): Boolean =
        !text.isNullOrBlank() && (LIVE_ANYWHERE.containsMatchIn(fold(text)) || livePart(text) != null)

    /** An album that is a live one: by [isLiveText], or its whole title ([LIVE_ALBUM]); not «Live Once», «Live Your Life». */
    internal fun isLiveAlbum(album: String?): Boolean =
        !album.isNullOrBlank() && (isLiveText(album) || LIVE_ALBUM.matches(fold(album)))

    /** A whole album title that is a concert: «Live», «Live at Wembley», «Live in Paris», «Live 2019», «MTV Unplugged» (not «Vivo»: a studio name too). */
    private val LIVE_ALBUM = Regex("""^(?:live|unplugged|mtv unplugged|live (?:at|in|en|from|desde) .+|live \d{4})$""")

    private fun livePart(title: String): String? =
        BRACKETED.findAll(title).firstOrNull { isLivePart(it.groupValues[1]) || LIVE_BRACKET.matches(fold(it.groupValues[1])) }?.value
            ?: DASH_TAIL.find(title)?.takeIf { isLivePart(it.groupValues[1]) }?.value?.trim()

    private fun isLivePart(part: String): Boolean = fold(part).let { LIVE_ANYWHERE.containsMatchIn(it) || LIVE_PART.matches(it) }

    /** Two albums that are one release, live words aside: «Noche de Gloria (En Vivo)» and «Noche de Gloria». Unknown: no. */
    internal fun sameRelease(album: String?, other: String?): Boolean {
        if (album.isNullOrBlank() || other.isNullOrBlank()) return false
        val key = releaseKey(album)
        return key.isNotEmpty() && key == releaseKey(other)
    }

    private val SINGLE_OR_EP = Regex("""\s+-\s+(?:Single|EP)\s*$""", RegexOption.IGNORE_CASE)

    private fun releaseKey(album: String): String {
        val bare = album.replace(SINGLE_OR_EP, "").replace(BRACKETED, " ").let { rest -> DASH_TAIL.find(rest)?.takeIf { isLivePart(it.groupValues[1]) }?.let { rest.substring(0, it.range.first) } ?: rest }
        return fold(bare)
    }

    private fun <T> evaluate(
        source: SourceTrack,
        title: String,
        artists: List<String>,
        item: T,
        candidate: YtmCandidate,
        sameKind: Boolean,
    ): Scored<T>? {
        val candidateTitle = TextNormalizer.normalize(candidate.title)
        if (candidateTitle.isEmpty()) return null
        // Each credited artist against each one (Spotify and YouTube Music do not credit the same featured artists, in the same
        // order): the best-matching pair is the one scored.
        var bestPair: Triple<String, String, Float>? = null
        for (s in artists) {
            val ns = artistKey(s)
            for (c in candidate.artists) {
                val nc = artistKey(c)
                if (nc.isEmpty()) continue
                val sim = Similarity.best(ns, nc)
                if (bestPair == null || sim > bestPair.third) bestPair = Triple(s, c, sim)
            }
        }
        val (sourceArtist, candidateArtist, artistSim) = bestPair ?: return null
        if (artistSim < NEAR_EXACT) return null
        if (!sameWords(title, candidateTitle)) return null
        val score = Scorer.score(
            source.copy(artists = listOf(sourceArtist)),
            candidate.copy(artists = listOf(candidateArtist)),
        )
        return Scored(item, sameKind, candidate, score, candidateTitle, artistKey(candidateArtist), candidate.durationMs)
    }

    /**
     * normalizeArtist cuts from a standalone «x», «y», «and», «&» or «,» to the end, a LEADING one included: «X Ambassadors» and
     * «X Japan» come out empty, so none of their songs would ever match. Such a name is compared whole instead (row 832).
     */
    private fun artistKey(name: String): String =
        TextNormalizer.normalizeArtist(name).ifEmpty { TextNormalizer.normalize(name) }

    /** Every word of the shorter title is in the longer one («se le ve» / «se le ve with x»), never a word swapped for another. */
    private fun sameWords(a: String, b: String): Boolean {
        val wa = a.split(' ').toSet()
        val wb = b.split(' ').toSet()
        return wa.containsAll(wb) || wb.containsAll(wa)
    }

    private fun sameRecording(a: Scored<*>, b: Scored<*>): Boolean {
        val da = a.durationMs ?: return false
        val db = b.durationMs ?: return false
        return a.title == b.title && a.artist == b.artist && abs(da - db) <= SAME_RECORDING_MS
    }
}
