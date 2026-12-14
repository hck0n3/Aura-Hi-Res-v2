package iad1tya.echo.music.releaseradar

import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

data class ReleaseCandidate(
    val title: String,
    val artist: String,
    val date: LocalDate,
    val source: String,      // "yt" | "spotify"
    val artworkUri: String?,
    val playId: String,      // videoId/browseId for playback
    val followed: Boolean = false, // artist the user FOLLOWS (priority) vs just listens to
    val type: String = ReleaseRadarMatching.TYPE_UNKNOWN, // stored in release_radar.type, see releaseType
)

object ReleaseRadarMatching {
    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")

    /**
     * Row 1266 (owner 2026-12-14, «sin repetir»): the artist half of the radar's keys. [norm] keeps only a-z and 0-9, so every name
     * written in another script (Korean, Japanese, Arabic…) was the same empty key and one such artist's release pushed out all the
     * others ([onePerArtist]). A name whose old key is empty (only letters of another script) keeps its letters
     * ([ArtistDiscography.fold], no spaces); every other name keeps its old key — review: also a name in two scripts («林俊傑 JJ Lin»
     * stays «jjlin»), so the stored rows, the remembered searches and Spotify's «JJ Lin» still match.
     */
    fun artistKey(artist: String): String = norm(artist).ifEmpty {
        if (hasNonLatinLetter(artist)) iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(artist).replace(" ", "") else ""
    }

    /** Row 1266: a letter of a script other than Latin (accents, «ø», «ß» and digits are Latin or common: those names keep their key). */
    fun hasNonLatinLetter(text: String): Boolean = text.codePoints().anyMatch { cp ->
        Character.isLetter(cp) && Character.UnicodeScript.of(cp).let {
            it != Character.UnicodeScript.LATIN && it != Character.UnicodeScript.COMMON && it != Character.UnicodeScript.INHERITED
        }
    }

    fun dedupeKey(c: ReleaseCandidate): String = dedupeKey(c.artist, c.title)

    /** The same key before a candidate exists (the worker looks a release up in the table by it). Row 1266: the artist by [artistKey]. */
    fun dedupeKey(artist: String, title: String): String = artistKey(artist) + "|" + norm(title)

    /** Keep one per key; prefer source "yt" (directly playable). */
    fun dedupe(items: List<ReleaseCandidate>): List<ReleaseCandidate> =
        items.groupBy { dedupeKey(it) }
            .values
            .map { group -> group.firstOrNull { it.source == "yt" } ?: group.first() }

    /**
     * Spotify's HARD cap of one track per artist: keep only the most recent release per artist
     * (a followed release wins ties so the priority artist survives the cap).
     */
    fun onePerArtist(items: List<ReleaseCandidate>): List<ReleaseCandidate> =
        items.groupBy { artistKey(it.artist) }
            .values
            .map { group ->
                group.maxWithOrNull(
                    compareBy<ReleaseCandidate> { it.date }.thenBy { it.followed },
                )!!
            }

    /**
     * [onePerArtist] + [rankForRadar] applied BEFORE the YouTube lookups (review of row 674, battery rule 7): only the
     * newest release of each artist inside the pass's cap can end up in the pass's list, so only those are worth a
     * search. (If that newest one has no YouTube match, the artist adds nothing this pass instead of an older one.)
     */
    fun <T> newestPerArtistRanked(
        items: List<T>,
        artist: (T) -> String,
        date: (T) -> LocalDate,
        followed: (T) -> Boolean,
        cap: Int,
    ): List<T> =
        items.groupBy { artistKey(artist(it)) }
            .values
            .map { group -> group.maxWithOrNull(compareBy<T> { date(it) }.thenBy { followed(it) })!! }
            .sortedWith(compareByDescending<T> { followed(it) }.thenByDescending { date(it) })
            .take(cap)

    /** Order followed-artist releases first, then by release date descending, and cap the list. */
    fun rankForRadar(items: List<ReleaseCandidate>, cap: Int): List<ReleaseCandidate> =
        items.sortedWith(
            compareByDescending<ReleaseCandidate> { it.followed }.thenByDescending { it.date },
        ).take(cap)

    /** Values of `release_radar.type`. Rows written before 2026-11-22 hold [TYPE_UNKNOWN] ("Release"). */
    const val TYPE_SINGLE = "single"
    const val TYPE_EP = "ep"
    const val TYPE_ALBUM = "album"
    const val TYPE_COMPILATION = "compilation"
    const val TYPE_UNKNOWN = "Release"

    private val EP_IN_TITLE = Regex("""(?i)(^|[^\w])EP([^\w]|$)""")
    private val SINGLE_IN_TITLE = Regex("""(?i)(^|[^\w])Single([^\w]|$)""")

    /**
     * Owner (2026-11-22): Novedades must say whether a release is a Single, an EP or an album. Spotify's
     * [albumType] wins; Spotify files EPs as "single", so a single with 4-6 tracks or "EP" in its title is an
     * EP. Without a type (YouTube-only path) only the title can tell; otherwise [TYPE_UNKNOWN].
     */
    fun releaseType(albumType: String?, totalTracks: Int, title: String): String {
        // Owner 2026-11-23: one track is a single, never an album, whatever the type says.
        if (totalTracks == 1) return TYPE_SINGLE
        val epTitle = EP_IN_TITLE.containsMatchIn(title)
        return when (albumType?.lowercase()) {
            "ep" -> TYPE_EP
            "single" -> if (epTitle || totalTracks in 4..6) TYPE_EP else TYPE_SINGLE
            "album" -> if (epTitle) TYPE_EP else TYPE_ALBUM
            "compilation" -> TYPE_COMPILATION
            else -> when {
                epTitle -> TYPE_EP
                SINGLE_IN_TITLE.containsMatchIn(title) -> TYPE_SINGLE
                else -> TYPE_UNKNOWN
            }
        }
    }

    /**
     * Owner 2026-11-23: «dice que son de un álbum pero no son de un álbum porque solo es una canción». The album
     * page's type, decided like the Novedades card (`typeHint` + `auraContentKind`: a «Single» title or the stored
     * single wins, then EP): [storedType] is the album's `release_radar.type` (null when it is not in the radar)
     * and [trackCount] its song count (0 = unknown). One track is a single.
     * Row 726: [youTubeType] ([youTubeHeaderType] of the album page) only fills the gap where the radar has no type.
     */
    fun albumPageType(storedType: String?, trackCount: Int, title: String, youTubeType: String? = null): String {
        val fromYouTube = youTubeType?.takeIf { storedType == null || storedType == TYPE_UNKNOWN }
        return when {
            trackCount == 1 || storedType == TYPE_SINGLE || SINGLE_IN_TITLE.containsMatchIn(title) -> TYPE_SINGLE
            storedType == TYPE_EP || EP_IN_TITLE.containsMatchIn(title) -> TYPE_EP
            fromYouTube == TYPE_SINGLE -> TYPE_SINGLE
            fromYouTube == TYPE_EP -> TYPE_EP
            else -> TYPE_ALBUM
        }
    }

    /**
     * Row 726: the type YouTube writes first in its album page header (`AlbumPage.typeText`), worded in the `hl`
     * the client sends. Only the known English/Spanish single and EP words count; anything else (an album, another
     * language) is null and the page keeps today's logic.
     */
    fun youTubeHeaderType(typeText: String?): String? = when (typeText?.trim()?.lowercase(Locale.ROOT)) {
        "single", "sencillo" -> TYPE_SINGLE
        "ep" -> TYPE_EP
        else -> null
    }

    fun isWithinWindow(date: LocalDate, ref: LocalDate, days: Long): Boolean {
        val diff = abs(date.toEpochDay() - ref.toEpochDay())
        return diff <= days
    }
}
