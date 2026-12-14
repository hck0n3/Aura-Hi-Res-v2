package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.db.entities.ReleaseRadarItem
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Row 1268 (owner 2026-12-14, a NEW option, OFF by default): «Guardar en mi Biblioteca los estrenos de los artistas que sigo». With it
 * on, each radar pass saves to the library the new releases of the followed artists the radar stored since the option was turned on —
 * through «Guardar al estrenarse»'s own save (`ReleaseRadarWorker.Pass.saveAlbumToLibrary`: an album already saved is left as it is,
 * nothing is ever removed). Pure rules (JVM-tested).
 */
object FollowedReleaseSave {

    /**
     * The radar rows to save now: an album (a single and an EP are albums on YouTube Music too) the radar stored from [since] on (when
     * the option was turned on; a release it held before is not news), out within the days the radar still searches a release
     * ([ReleaseRadarRetention.LOOKUP_RETRY_DAYS]: an artist followed today does not bring two months of his records), with an exact date
     * (never a year-only YouTube fallback row, which stands for a whole year of his records), not hidden with «No recomendar»
     * ([disliked]), not saved by this option before ([handled]: an album the user then took out of the library stays out), each album
     * once. The rows only hold followed artists' releases (row 366) that passed the identity check (row 1266).
     */
    fun due(
        rows: List<ReleaseRadarItem>,
        since: LocalDateTime,
        today: LocalDate,
        handled: Set<String>,
        disliked: (ReleaseRadarItem) -> Boolean,
    ): List<ReleaseRadarItem> {
        val oldest = today.minusDays(ReleaseRadarRetention.LOOKUP_RETRY_DAYS)
        return rows.filter { row ->
            row.source != ReleaseRadarRetention.SOURCE_YT && row.playId.isNotBlank() && row.playId !in handled &&
                !row.fetchedAt.isBefore(since) && !row.releaseDate.toLocalDate().isBefore(oldest) && !disliked(row)
        }.distinctBy { it.playId }
    }

    /** What stays remembered: [handled] only for albums still in the radar ([rows]); a pruned release is never fetched again. */
    fun keep(handled: Set<String>, rows: List<ReleaseRadarItem>): Set<String> {
        val inRadar = rows.mapTo(HashSet()) { it.playId }
        return handled.filterTo(HashSet()) { it in inRadar }
    }
}
