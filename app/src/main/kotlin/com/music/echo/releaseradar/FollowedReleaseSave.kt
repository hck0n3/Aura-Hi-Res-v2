package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.db.entities.ReleaseRadarItem
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Row 1268 (owner 2026-12-14, a NEW option, OFF by default): «Guardar en mi Biblioteca los estrenos de los artistas que sigo». With it
 * on, each radar pass saves to the library the followed artists' releases out since the option was turned on —
 * through «Guardar al estrenarse»'s own save (`ReleaseRadarWorker.Pass.saveAlbumToLibrary`, without its download-on-like: an album already
 * saved is left as it is, nothing is ever removed). Pure rules (JVM-tested).
 */
object FollowedReleaseSave {

    /**
     * Fourth review of row 1268: what a YouTube Music album says of itself — its artists (names, channel ids), year and number of
     * songs, as its page gives them and as the library stores them (`insert(AlbumPage)`: `year`, `songCount` = the page's songs).
     */
    data class AlbumFacts(val artists: List<String>, val artistIds: List<String>, val year: Int?, val songCount: Int) {
        /** Whether the library's row says it all; a Spotify import stores no artist, no year and no song count. */
        val complete: Boolean get() = artists.isNotEmpty() && year != null && songCount > 0
    }

    /** An album saved in the library. */
    data class LibraryAlbum(val id: String, val title: String, val facts: AlbumFacts)

    /**
     * The radar rows to save now: an album (a single and an EP are albums on YouTube Music too) with an exact date (never a year-only
     * YouTube fallback row, which stands for a whole year of his records) out on or after [since] (the day the option was turned on: a
     * release out before is not news) and, for an artist subscribed in Aura, on or after the day he was followed ([followedOn]: an
     * artist followed today does not bring two months of his records; a row of an Aura artist no longer followed — not in
     * [followedOn] — is never saved; only a row with no Aura artist, a Spotify follow, goes by [since] alone). Measured on the release
     * day, not on the pass day: a release the radar finds late is still saved. Fourth review: only a row the radar stored once the
     * identity proof existed ([provenSince], row 1266: from then on a store row is written only for a store artist proven, or followed
     * on Spotify); one stored before never passed it. Not hidden with «No recomendar» ([disliked]), not saved or set aside by this
     * option before ([handled]: an album the user then took out of the library stays out), each album once. The rows only hold
     * followed artists' releases (row 366).
     */
    fun due(
        rows: List<ReleaseRadarItem>,
        since: LocalDate,
        followedOn: Map<String, LocalDate>,
        handled: Set<String>,
        provenSince: LocalDateTime,
        disliked: (ReleaseRadarItem) -> Boolean,
    ): List<ReleaseRadarItem> = rows.filter { row ->
        val day = row.releaseDate.toLocalDate()
        val followed = if (row.artistId.isBlank()) since else followedOn[row.artistId]
        row.source != ReleaseRadarRetention.SOURCE_YT && row.playId.isNotBlank() && row.playId !in handled &&
            !day.isBefore(since) && followed != null && !day.isBefore(followed) && !row.fetchedAt.isBefore(provenSince) && !disliked(row)
    }.distinctBy { it.playId }

    /** The library's albums by title ([ReleaseRadarRetention.matchTitle]); a title with no Latin letter or digit gives none (row 1215). */
    fun libraryByTitle(albums: List<LibraryAlbum>): Map<String, List<LibraryAlbum>> =
        albums.groupBy { ReleaseRadarRetention.matchTitle(it.title) }.filterKeys { it.isNotBlank() }

    /** The library albums of [row]'s title, other than its own album. None: it is saved without asking anything (rule 7). */
    fun copiesOf(row: ReleaseRadarItem, library: Map<String, List<LibraryAlbum>>): List<LibraryAlbum> =
        library[ReleaseRadarRetention.matchTitle(row.title)].orEmpty().filter { it.id != row.playId }

    /**
     * Fourth review of row 1268 («sin repetir»: the same release never twice, a different one never skipped): a library [copy] of
     * [row]'s title is its release — another edition, explicit or clean — when YouTube Music gives both albums ([rowAlbum], the row's
     * own page) the SAME number of songs and the same year, and the copy is by the row's artist (his channel, or his name by the radar's
     * key). Counted by YouTube on both sides, not guessed from a store's type: a single «X» (1 song) or an EP «X» never stands for the
     * album «X»; a long album of five songs finds its five-song copy. A count of 0 (unknown) is never «the same».
     */
    fun sameRelease(row: ReleaseRadarItem, rowAlbum: AlbumFacts, copy: AlbumFacts): Boolean {
        if (copy.songCount <= 0 || copy.songCount != rowAlbum.songCount) return false
        if (copy.year == null || copy.year != (rowAlbum.year ?: row.releaseDate.year)) return false
        val wanted = ReleaseRadarMatching.artistKey(row.artist)
        return copy.artistIds.any { it.isNotBlank() && it == row.artistId } ||
            copy.artists.any { name -> ReleaseRadarMatching.artistKey(name).let { it.isNotEmpty() && it == wanted } }
    }

    /**
     * What stays remembered: [handled] only for albums still in the radar ([rows]) or set aside by row 1266 ([parked], put back while
     * they last); a pruned release is never fetched again.
     */
    fun keep(handled: Set<String>, rows: List<ReleaseRadarItem>, parked: Set<String> = emptySet()): Set<String> {
        val inRadar = rows.mapTo(HashSet()) { it.playId }
        return handled.filterTo(HashSet()) { it in inRadar || it in parked }
    }
}
