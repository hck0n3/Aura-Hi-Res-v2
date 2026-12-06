package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.playback.NoRepeatKey
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.TemporalAdjusters

/**
 * Registry ROWNE5 (owner 2026-12-06): «Radar de novedades», a list in Novedades made like Spotify's: fed by the same releases
 * of the followed artists Novedades shows, NOT cumulative — replaced every Friday with releases it has not had before. Pure:
 * [RadarPlaylist] reads the table and asks YouTube, this decides.
 *
 *  - One song per release, at most [PER_ARTIST] releases per artist, at most [TARGET] songs.
 *  - The artists subscribed in Aura first (their rows carry the artist id), then the newest release first.
 *  - Nothing hidden with «No recomendar» (the release, its artist, or the song), and no release or song (by id or by
 *    [iad1tya.echo.music.playback.NoRepeatKey]) of the last [HISTORY_WEEKS] weeks: longer than the radar keeps a release
 *    ([ReleaseRadarRetention.MAX_AGE_DAYS]), so none comes back.
 */
object RadarPlaylistPlan {
    const val TARGET = 30
    const val PER_ARTIST = 2

    /** Weekly batches remembered as «already in the list» (the current one included): 63 days > the radar's 60. */
    const val HISTORY_WEEKS = 9

    /** This week's Friday at 00:00, local wall clock: the radar's weekly drop ([ReleaseRadarWorker.currentWindowStart]). */
    fun weekStart(now: LocalDateTime): LocalDateTime =
        now.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.FRIDAY)).atStartOfDay()

    /** Built once a radar pass has run in this Friday week, when the list was never built or is from an earlier one. */
    fun isDue(listUpdated: LocalDateTime?, lastPass: LocalDateTime?, now: LocalDateTime): Boolean {
        val start = weekStart(now)
        return lastPass != null && !lastPass.isBefore(start) && (listUpdated == null || listUpdated.isBefore(start))
    }

    /** The releases that may feed this week, in the order they are tried. [used] holds the remembered weeks' ids. */
    fun releases(
        rows: List<ReleaseRadarItem>,
        used: Set<String>,
        isHidden: (ReleaseRadarItem) -> Boolean,
        today: LocalDate,
    ): List<ReleaseRadarItem> =
        rows.asSequence()
            .filter { it.playId.isNotBlank() && it.playId !in used && !ReleaseRadarRetention.isExpired(it, today) && !isHidden(it) }
            .distinctBy { it.playId }
            .sortedWith(
                compareByDescending<ReleaseRadarItem> { it.artistId.isNotBlank() }
                    .thenByDescending { ReleaseRadarRetention.ageAnchor(it) },
            )
            .toList()

    /** A release's songs in the order they are tried: the one named like the release (its title track) first, then the rest. */
    fun <T> ordered(releaseTitle: String, tracks: List<T>, title: (T) -> String): List<T> {
        val wanted = NoRepeatKey.normalizeTitle(releaseTitle)
        val titleTrack = tracks.firstOrNull { wanted.isNotEmpty() && NoRepeatKey.normalizeTitle(title(it)) == wanted } ?: return tracks
        return listOf(titleTrack) + tracks.filter { it !== titleTrack }
    }

    /**
     * Walks [releases] in order and keeps one song each: the first of its [tracks] (in [ordered]'s order; empty when the release
     * gives none) that is not of the remembered weeks ([used] holds their song ids and [songKey]s — the same song comes back under
     * another id when its single becomes an album or a deluxe), not taken this week, and not disliked. An artist that has
     * [perArtist] releases in the list is not asked again, and the walk stops at [target] songs, so no request is spent on a
     * release that could not be used.
     */
    suspend fun <T> fill(
        releases: List<ReleaseRadarItem>,
        used: Set<String>,
        tracks: suspend (ReleaseRadarItem) -> List<T>,
        songId: (T) -> String,
        songKey: (T) -> String,
        isDisliked: (T) -> Boolean,
        target: Int = TARGET,
        perArtist: Int = PER_ARTIST,
    ): List<Pair<ReleaseRadarItem, T>> {
        val chosen = ArrayList<Pair<ReleaseRadarItem, T>>()
        if (target <= 0) return chosen
        val perArtistCount = HashMap<String, Int>()
        val seenIds = HashSet<String>()
        val seenKeys = HashSet<String>()
        for (release in releases) {
            val artist = NoRepeatKey.normalizeArtist(release.artist).ifEmpty { "#" + release.playId }
            val n = perArtistCount[artist] ?: 0
            if (n >= perArtist) continue
            val song = tracks(release).firstOrNull { t ->
                val id = songId(t)
                val key = songKey(t)
                id.isNotBlank() && id !in used && id !in seenIds && key !in used && key !in seenKeys && !isDisliked(t)
            } ?: continue
            seenIds += songId(song)
            seenKeys += songKey(song)
            perArtistCount[artist] = n + 1
            chosen += release to song
            if (chosen.size >= target) break
        }
        return chosen
    }

    /** What a week leaves in the history: its releases, and its songs by id and by [songKey]. Keys never hold `,` or `;`. */
    fun <T> historyBatch(chosen: List<Pair<ReleaseRadarItem, T>>, songId: (T) -> String, songKey: (T) -> String): List<String> =
        chosen.map { it.first.playId } + chosen.map { songId(it.second) } + chosen.map { songKey(it.second) }

    /** A cached answer is still good while younger than [ttlMs]; a clock moved back counts as expired. */
    fun fresh(savedAtMs: Long, nowMs: Long, ttlMs: Long): Boolean = nowMs >= savedAtMs && nowMs - savedAtMs < ttlMs
}
