package iad1tya.echo.music.spotifyimport

import com.aura.migration.resolver.RecordingMatcher
import com.music.innertube.models.SongItem
import iad1tya.echo.music.ui.screens.artist.ArtistDiscography
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import kotlin.math.abs

/**
 * Owner 2026-12-03 («tienes que completarla con lo que han publicado otros usuarios u otras playlists que existan del mismo álbum»):
 * the song of an artist-page list (an Apple / Spotify release built from its songs) that YouTube Music has neither as a song nor as an
 * official video, taken from an uploaded VIDEO of that very track — strict, so a cover, a live take, a karaoke or another song never
 * passes:
 *  - its length close to the track's, both known: within [RELEASE_TOLERANCE_MS] for an upload titled as the release (the length is all
 *    that tells the track), within [NAMED_TOLERANCE_MS] (or 4 %) for one whose title names the track (uploads add a few seconds of
 *    intro: measured 4–8 s on Alex Campos' «Lenguaje de Amor»);
 *  - not another version ([ArtistExtraSources.isAltVersion]: karaoke, pistas, instrumental, cover, 8D, slowed…, tutorial), and live only
 *    for a live track;
 *  - either uploaded by the artist under the RELEASE's title (Alex Campos' channel uploads each «Lenguaje de Amor» track as a video
 *    titled «Lenguaje de Amor»: the length tells which), or by anyone with the track's title AND one of its artists in the video title.
 * The artist's own upload goes first, then the closest length. Pure, for JVM tests.
 */
object UploadedVideoMatch {

    /**
     * Owner's order (round 7): users' uploads are the LAST resort — a release is first built from official songs, then looked for as
     * a community playlist, and only then built with uploads. A matching run under `Allowed(false)` takes no upload; without the
     * element, an artist-page list takes them (a list opened by the user). [lastResort] (review fix): the release's step 4 — the
     * tracks the official-only pass left missing are looked for again whatever their «missing» mark (the list itself may have been
     * dropped from memory meanwhile, and its marks last 20 minutes).
     */
    class Allowed(val allowed: Boolean, val lastResort: Boolean = false) : kotlin.coroutines.AbstractCoroutineContextElement(Allowed) {
        companion object Key : kotlin.coroutines.CoroutineContext.Key<Allowed>
    }

    const val RELEASE_TOLERANCE_MS = 3_000L
    const val NAMED_TOLERANCE_MS = 8_000L

    private fun words(text: String) = " ${ArtistDiscography.fold(text)} "

    private fun has(text: String, part: String): Boolean {
        val p = ArtistDiscography.fold(part)
        return p.isNotEmpty() && words(text).contains(" $p ")
    }

    /** [videoTitle] without the artist / uploader [names] it carries, longest first, case aside. */
    private fun withoutNames(videoTitle: String, names: List<String>): String {
        var out = videoTitle
        for (name in names.map { it.trim() }.filter { it.length > 1 }.distinct().sortedByDescending { it.length }) {
            out = out.replace(name, " ", ignoreCase = true)
        }
        return out.replace(SPACES, " ").trim().ifEmpty { videoTitle }
    }

    private val SPACES = Regex("""\s+""")

    /** Whether the [guest] a video title credits is one of the track's own artists or guests ([credits], folded). */
    private fun credited(guest: String, credits: List<String>): Boolean {
        val name = ArtistDiscography.fold(guest)
        return name.isEmpty() || credits.any { " $it ".contains(" $name ") || " $name ".contains(" $it ") }
    }

    private val EXTRA_ALT =Regex("""\b(?:tutorial|reaccion|reaction|cover|como tocar|acordes|chords)\b""")

    /**
     * The upload of the track [title] by [artists] (of the release [album], [durationMs] long) among [candidates]; null when none is
     * surely it. [otherLengthsMs]: the lengths of the release's OTHER tracks — an upload titled as the release is told by its length
     * alone, so never when another track of it is as long (review fix: «Lenguaje de Amor» 238.9 s and «Eli» 238.2 s; «Deseo» 222.6 s
     * and «Dije Adiós» 224.7 s).
     */
    fun pick(
        title: String,
        artists: List<String>,
        album: String?,
        durationMs: Long?,
        candidates: List<SongItem>,
        otherLengthsMs: List<Long?> = emptyList(),
    ): SongItem? {
        val length = durationMs?.takeIf { it > 0 } ?: return null
        val release = album?.let(ArtistDiscography::fold).orEmpty()
        val titleTrack = release.isNotEmpty() && ArtistDiscography.fold(title) == release
        val namedTolerance = maxOf(NAMED_TOLERANCE_MS, length / 25)
        // Owner 2026-12-21: a song of a live release is live even when its title does not say so — then the studio upload is not it.
        val albumLive = !SpotifyTrackMatcher.isLiveText(title) && SpotifyTrackMatcher.isLiveAlbum(album)
        val live = ArtistExtraSources.isLive(title) || albumLive
        val artistNames = artists.map(ArtistDiscography::fold).filter { it.isNotEmpty() }
        if (artistNames.isEmpty()) return null
        val credits = (artists + RecordingMatcher.featuredArtists(title)).map(ArtistDiscography::fold).filter { it.isNotEmpty() }
        val fits = candidates.mapNotNull { video ->
            val seconds = video.duration ?: return@mapNotNull null
            val diff = abs(seconds * 1_000L - length)
            if (diff > namedTolerance) return@mapNotNull null
            if (ArtistExtraSources.isAltVersion(video.title) || EXTRA_ALT.containsMatchIn(ArtistDiscography.fold(video.title))) {
                if (!ArtistExtraSources.isAltVersion(title)) return@mapNotNull null
            }
            if (ArtistExtraSources.isLive(video.title) && !live) return@mapNotNull null
            // Unless its title says live, or it is on that very release, or it is titled as the release (only its length tells the track).
            if (albumLive && !SpotifyTrackMatcher.isLiveText(video.title) && !SpotifyTrackMatcher.sameRelease(album, video.album?.name) &&
                ArtistDiscography.fold(video.title) != release
            ) {
                return@mapNotNull null
            }
            // Review fix (row 843): never another recording — acoustic, remix, piano, orchestral, demo, «Versión X», mix / edit — nor
            // one with a guest the track does not credit.
            // Review fix: compared without the names a video title carries («Electric Light Orchestra - Mr. Blue Sky», «The Piano Guys -
            // …»): an artist named with a version word is no other version.
            val uploaders = video.artists.map { it.name }
            val bare = withoutNames(video.title, artists + uploaders)
            // The names taken out still credit their artists (a «feat.» the track asks for).
            val titleCredits = uploaders + artists.filter { it.isNotBlank() && video.title.contains(it, ignoreCase = true) }
            // Owner 2026-12-21: a live upload of a live release's song is compared without the live words its title alone carries.
            val compared = if (albumLive) SpotifyTrackMatcher.alignLive(title, album, bare, video.album?.name) else bare
            if (!RecordingMatcher.recordingVersionsCompatible(title, artists, compared, titleCredits)) return@mapNotNull null
            if (RecordingMatcher.featuredArtists(video.title).any { guest -> !credited(guest, credits) }) return@mapNotNull null
            val byArtist = video.artists.any { uploader -> ArtistDiscography.fold(uploader.name) in artistNames }
            // Titled as the release (the title track's upload too): only its length tells which track it is.
            val titledAsRelease = release.isNotEmpty() && ArtistDiscography.fold(video.title) == release
            val alone = otherLengthsMs.none { other -> other != null && other > 0 && abs(seconds * 1_000L - other) <= RELEASE_TOLERANCE_MS }
            val named = !titledAsRelease && has(video.title, title) && (byArtist || artistNames.any { name -> words(video.title).contains(" $name ") })
            when {
                // Review fix: the title track decided here, in one place — a video titled as the release (or naming it) is that track
                // within the named tolerance, but only when no other track of the release is as long: it may as well be that one's
                // upload («Lenguaje de Amor» 238.9 s, «Eli» 238.2 s).
                titleTrack && (titledAsRelease || named) -> if (alone && (byArtist || named)) Triple(video, if (byArtist) 0 else 1, diff) else null
                byArtist && titledAsRelease && alone && diff <= RELEASE_TOLERANCE_MS -> Triple(video, 0, diff)
                byArtist && named -> Triple(video, 0, diff)
                named -> Triple(video, 1, diff)
                else -> null
            }
        }
        // Review fix: told by its length only, an upload titled as the release is taken only when it is the one that fits.
        val byLength = fits.filter { (video, _, _) -> release.isNotEmpty() && ArtistDiscography.fold(video.title) == release }
        val sure = if (byLength.size > 1) fits - byLength.toSet() else fits
        return sure.minWithOrNull(compareBy({ it.second }, { it.third }))?.first
    }
}
