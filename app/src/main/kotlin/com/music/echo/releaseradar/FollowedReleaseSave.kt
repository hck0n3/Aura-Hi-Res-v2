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

    /** Review of row 1268: an album saved in the library — its title and artist names, YouTube's year and its song count. */
    data class LibraryAlbum(val title: String, val artists: List<String>, val year: Int?, val songCount: Int)

    /**
     * What a radar pass does with the followed artists' releases: [save] them, or remember them as [alreadyHave] (another copy of the
     * same release is in the library) so that, once the user takes that copy out, this one is not saved in its place later.
     */
    data class Due(val save: List<ReleaseRadarItem>, val alreadyHave: List<ReleaseRadarItem>)

    /**
     * The radar rows to save now: an album (a single and an EP are albums on YouTube Music too) with an exact date (never a year-only
     * YouTube fallback row, which stands for a whole year of his records) out on or after [since] (the day the option was turned on: a
     * release out before is not news) and, for an artist subscribed in Aura, on or after the day he was followed ([followedOn]: an
     * artist followed today does not bring two months of his records; review: a row of an Aura artist no longer followed — not in
     * [followedOn] — is never saved; only a row with no Aura artist, a Spotify follow, goes by [since] alone). Measured on the release
     * day, not on the pass day: a release the radar finds late is still saved. Not hidden with «No recomendar» ([disliked]), not saved
     * or set aside by this option before ([handled]: an album the user then took out of the library stays out), each album once. One
     * whose same release is already in the library as another copy ([sameInLibrary]) goes to [Due.alreadyHave]. The rows only hold
     * followed artists' releases (row 366) that passed the identity check (row 1266).
     */
    fun due(
        rows: List<ReleaseRadarItem>,
        since: LocalDate,
        followedOn: Map<String, LocalDate>,
        handled: Set<String>,
        library: Map<String, List<LibraryAlbum>>,
        disliked: (ReleaseRadarItem) -> Boolean,
    ): Due {
        val due = rows.filter { row ->
            val day = row.releaseDate.toLocalDate()
            val followed = if (row.artistId.isBlank()) since else followedOn[row.artistId]
            row.source != ReleaseRadarRetention.SOURCE_YT && row.playId.isNotBlank() && row.playId !in handled &&
                !day.isBefore(since) && followed != null && !day.isBefore(followed) && !disliked(row)
        }.distinctBy { it.playId }
        val (have, save) = due.partition { sameInLibrary(it, library) }
        return Due(save, have)
    }

    /**
     * Review of row 1268 («sin repetir»: the same release never twice, a different one never skipped): a library album is the row's
     * release when it has the radar's artist + title key ([libraryByKey]) AND the same year AND the same kind — a single (one to three
     * songs: Spotify's «single» of four to six is an EP, [ReleaseRadarMatching.releaseType]) or a longer record. A saved single «X»
     * never stands for the later album «X»; a row of unknown type, or a copy of unknown year or song count, is never «the same».
     */
    fun sameInLibrary(row: ReleaseRadarItem, library: Map<String, List<LibraryAlbum>>): Boolean {
        val copies = library[ReleaseRadarMatching.dedupeKey(row.artist, row.title)] ?: return false
        val single = when (row.type) {
            ReleaseRadarMatching.TYPE_SINGLE -> true
            ReleaseRadarMatching.TYPE_EP, ReleaseRadarMatching.TYPE_ALBUM, ReleaseRadarMatching.TYPE_COMPILATION -> false
            else -> return false
        }
        val year = row.releaseDate.year
        return copies.any { it.year == year && it.songCount > 0 && (it.songCount <= 3) == single }
    }

    /**
     * The library's albums by the radar's key ([ReleaseRadarMatching.dedupeKey]), one entry per artist. A title with no key (only
     * letters of another script, row 1215) gives none: it would stand for every such title.
     */
    fun libraryByKey(albums: List<LibraryAlbum>): Map<String, List<LibraryAlbum>> =
        albums.flatMap { album -> album.artists.map { ReleaseRadarMatching.dedupeKey(it, album.title) to album } }
            .filter { (key, _) -> !key.endsWith("|") }
            .groupBy({ it.first }, { it.second })

    /** What stays remembered: [handled] only for albums still in the radar ([rows]); a pruned release is never fetched again. */
    fun keep(handled: Set<String>, rows: List<ReleaseRadarItem>): Set<String> {
        val inRadar = rows.mapTo(HashSet()) { it.playId }
        return handled.filterTo(HashSet()) { it in inRadar }
    }
}
