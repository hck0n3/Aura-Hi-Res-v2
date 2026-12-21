package iad1tya.echo.music.spotifyimport

import com.aura.migration.model.SourceTrack
import com.aura.migration.model.YtmCandidate
import com.aura.migration.resolver.RecordingMatcher
import com.aura.migration.resolver.Scorer
import com.aura.migration.resolver.Similarity
import com.aura.migration.resolver.TextNormalizer
import iad1tya.echo.music.reco.LiveVersion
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
        /** Both live or both studio ([sameLiveness]): only then may this candidate be taken. */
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
            val sameKind = sameLiveness(source.title, source.album, candidate.title, candidate.album)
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
     * Owner 2026-12-21 («si trae de Apple Music los en vivo, que los traiga en vivo a YouTube y no las versiones estudio»): whether two
     * songs are both live or both studio recordings, each read from its title or its album ([LiveVersion.isLive]) — «Tu Fidelidad» on
     * «… (En Vivo)» is live, and the studio «Tu Fidelidad» is never it.
     */
    fun sameLiveness(title: String, album: String?, otherTitle: String, otherAlbum: String?): Boolean =
        LiveVersion.isLive(title, album) == LiveVersion.isLive(otherTitle, otherAlbum)

    /**
     * [candidateTitle] as compared with the song [title] for one live recording: when both are live ([sameLiveness]) but only one title
     * says so (the other's album does), the candidate's title takes the song's wording — its live part («(En Vivo)», «- Live at …») added
     * or taken away — so neither the version checks nor the title words count an album's wording against it. Any other pair: as it is.
     */
    internal fun alignLive(title: String, album: String?, candidateTitle: String, candidateAlbum: String?): String {
        if (!LiveVersion.isLive(title, album) || !LiveVersion.isLive(candidateTitle, candidateAlbum)) return candidateTitle
        val marked = LiveVersion.isLiveText(title)
        val candidateMarked = LiveVersion.isLiveText(candidateTitle)
        return when {
            marked && !candidateMarked -> livePart(title)?.let { "$candidateTitle $it" } ?: candidateTitle
            !marked && candidateMarked -> livePart(candidateTitle)?.let { candidateTitle.replace(it, " ").trim() } ?: candidateTitle
            else -> candidateTitle
        }
    }

    private val BRACKETED = Regex("""[(\[][^)\]]*[)\]]""")
    private val DASH_TAIL = Regex("""\s[-–—]\s[^-–—]*$""")

    /** The part of [title] that says it is live: a bracket («(En Vivo)», «[Live]») or the last dash part («- Live at Wembley»). */
    internal fun livePart(title: String): String? =
        BRACKETED.findAll(title).map { it.value }.firstOrNull { LiveVersion.isLiveText(it) }
            ?: DASH_TAIL.find(title)?.value?.takeIf { LiveVersion.isLiveText("x$it") }?.trim()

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
