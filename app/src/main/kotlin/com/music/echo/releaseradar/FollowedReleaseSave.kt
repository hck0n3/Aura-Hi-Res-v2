package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.db.entities.ReleaseRadarItem
import java.time.LocalDate

/**
 * Row 1268 (owner 2026-12-14, a NEW option, OFF by default): «Guardar en mi Biblioteca los estrenos de los artistas que sigo». With it
 * on, each radar pass saves to the library the followed artists' releases out since the option was turned on —
 * through «Guardar al estrenarse»'s own save (`ReleaseRadarWorker.Pass.saveAlbumToLibrary`, without its download-on-like: an album already
 * saved is left as it is, nothing is ever removed). Pure rules (JVM-tested).
 */
object FollowedReleaseSave {

    /**
     * The radar rows to save now: an album (a single and an EP are albums on YouTube Music too) with an exact date (never a year-only
     * YouTube fallback row, which stands for a whole year of his records) out on or after [since] (the day the option was turned on: a
     * release out before is not news) and, for an artist subscribed in Aura, on or after the day he was followed ([followedOn]: an
     * artist followed today does not bring two months of his records). Measured on the release day, not on the pass day: a release the
     * radar finds late (its rotating share of many artists, a delayed weekly pass) is still saved. Not hidden with «No recomendar»
     * ([disliked]), not saved by this option before ([handled]: an album the user then took out of the library stays out), not already
     * in the library as another copy of the same release ([libraryKeys], the radar's own artist + title key; nothing is hidden by it),
     * each album once. The rows only hold followed artists' releases (row 366) that passed the identity check (row 1266).
     */
    fun due(
        rows: List<ReleaseRadarItem>,
        since: LocalDate,
        followedOn: Map<String, LocalDate>,
        handled: Set<String>,
        libraryKeys: Set<String>,
        disliked: (ReleaseRadarItem) -> Boolean,
    ): List<ReleaseRadarItem> = rows.filter { row ->
        val day = row.releaseDate.toLocalDate()
        row.source != ReleaseRadarRetention.SOURCE_YT && row.playId.isNotBlank() && row.playId !in handled &&
            !day.isBefore(since) && followedOn[row.artistId]?.let { !day.isBefore(it) } != false &&
            ReleaseRadarMatching.dedupeKey(row.artist, row.title) !in libraryKeys && !disliked(row)
    }.distinctBy { it.playId }

    /**
     * The radar keys ([ReleaseRadarMatching.dedupeKey]) of the albums saved in the library ([albums]: title and artist names), one per
     * artist. A title with no key (only letters of another script, row 1215) gives none: it would stand for every such title.
     */
    fun libraryKeys(albums: List<Pair<String, List<String>>>): Set<String> =
        albums.flatMapTo(HashSet()) { (title, artists) -> artists.map { ReleaseRadarMatching.dedupeKey(it, title) } }
            .filterTo(HashSet()) { !it.endsWith("|") }

    /** What stays remembered: [handled] only for albums still in the radar ([rows]); a pruned release is never fetched again. */
    fun keep(handled: Set<String>, rows: List<ReleaseRadarItem>): Set<String> {
        val inRadar = rows.mapTo(HashSet()) { it.playId }
        return handled.filterTo(HashSet()) { it in inRadar }
    }
}
