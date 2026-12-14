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

    /** An album saved in the library. Fifth review: [isLocal], an album of the device's own files (it has no YouTube page). */
    data class LibraryAlbum(val id: String, val title: String, val facts: AlbumFacts, val isLocal: Boolean = false)

    /** Fifth review: at most this many YouTube album pages read by one pass (rule 7); the rest wait for the next pass. */
    const val MAX_PAGE_READS = 12

    /** Fifth review: a release whose page (or a needed copy's) could not be read this many passes is left unsaved for good. */
    const val MAX_TRIES = 3

    /** Fifth review: up to this many songs, a single: its songs already liked or in the library mean the user has it. */
    const val MAX_SINGLE_SONGS = 3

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

    /**
     * Fifth review of row 1268: a title's comparison key — row 1215's ([UpcomingDueCheck.creditlessTitleKey]): every letter of every
     * script kept («사랑 (Japanese ver.)» and «이별 (Japanese ver.)» differ, «봄날» has a key; [ReleaseRadarRetention.matchTitle] keeps
     * only a-z and 0-9), a guest credit, a store's «- Single» / «- EP» and an «(Explicit)» / «(Clean)» mark dropped (Apple's «Instagram
     * (feat. Blessd & Wisin)» is YouTube's «Instagram»), a version kept («X (Remix)», «X (Live)», «X (Acoustic)» are not «X»).
     */
    fun titleKey(raw: String): String = UpcomingDueCheck.creditlessTitleKey(raw)

    /** The library's albums by [titleKey]; a title with no letter or digit gives none. */
    fun libraryByTitle(albums: List<LibraryAlbum>): Map<String, List<LibraryAlbum>> =
        albums.groupBy { titleKey(it.title) }.filterKeys { it.isNotBlank() }

    /**
     * The library albums of [row]'s title — the store's ([ReleaseRadarItem.title]) or YouTube's for its album ([youtubeTitle], its
     * page) — other than its own album.
     */
    fun copiesOf(row: ReleaseRadarItem, youtubeTitle: String?, library: Map<String, List<LibraryAlbum>>): List<LibraryAlbum> =
        listOfNotNull(titleKey(row.title), youtubeTitle?.let(::titleKey)).filter { it.isNotBlank() }.distinct()
            .flatMap { library[it].orEmpty() }.distinctBy { it.id }.filter { it.id != row.playId }

    /** A copy credited to [row]'s artist: his channel (the row's or one of its YouTube album's), or his name by the radar's key. */
    fun byRowArtist(row: ReleaseRadarItem, rowAlbum: AlbumFacts, copy: AlbumFacts): Boolean {
        val ids = (rowAlbum.artistIds + row.artistId).filterTo(HashSet()) { it.isNotBlank() }
        val names = (rowAlbum.artists + row.artist).map(ReleaseRadarMatching::artistKey).filterTo(HashSet()) { it.isNotEmpty() }
        return copy.artistIds.any { it in ids } || copy.artists.any { ReleaseRadarMatching.artistKey(it) in names }
    }

    /**
     * Fifth review of row 1268 (owner's order: «sin repetir»; when in doubt, NOT saved — a release left unsaved is still in Novedades
     * to save by hand): a library [copy] of [row]'s title is its release when it is by the row's artist and of its year, whatever its
     * number of songs (a YouTube clean edition can lack songs, 14 against 16, and a stored count is never updated) — unless the counts
     * clearly tell a single (one song) from a record of several: a single «X» never stands for the album «X», nor the album for it. A
     * year or a count unknown (null, 0) is no difference.
     */
    fun sameRelease(row: ReleaseRadarItem, rowAlbum: AlbumFacts, copy: AlbumFacts): Boolean {
        if (!byRowArtist(row, rowAlbum, copy)) return false
        if (copy.year != null && copy.year != (rowAlbum.year ?: row.releaseDate.year)) return false
        return !(rowAlbum.songCount > 0 && copy.songCount > 0 && (rowAlbum.songCount == 1) != (copy.songCount == 1))
    }

    /**
     * Fifth review: whether the library already has [row]'s release — the first copy that is it ends the search (each page read is a
     * request: rule 7). An album of the device's files ([LibraryAlbum.isLocal]) has no page: it is it when it is by the row's artist;
     * a copy whose stored facts do not say it all is compared by its page ([read]; null when it could not be read). Null: a copy
     * could not be read and none was it — undecided, nothing saved.
     */
    inline fun haveCopy(row: ReleaseRadarItem, rowAlbum: AlbumFacts, copies: List<LibraryAlbum>, read: (String) -> AlbumFacts?): Boolean? {
        var unread = false
        for (copy in copies) {
            val facts = when {
                copy.isLocal -> if (byRowArtist(row, rowAlbum, copy.facts)) return true else continue
                copy.facts.complete -> copy.facts
                else -> read(copy.id)
            }
            if (facts == null) unread = true else if (sameRelease(row, rowAlbum, facts)) return true
        }
        return if (unread) null else false
    }

    /** Fifth review: a single of [MAX_SINGLE_SONGS] songs or fewer (its songs, when liked or in the library, are already his). */
    fun isSingle(rowAlbum: AlbumFacts): Boolean = rowAlbum.songCount in 1..MAX_SINGLE_SONGS

    /** Fifth review: the failed passes of each release ("playId\tcount"); an unreadable entry is dropped. */
    fun readTries(stored: Set<String>): Map<String, Int> = stored.mapNotNull { entry ->
        val tab = entry.lastIndexOf('\t')
        val count = entry.substring(tab + 1).toIntOrNull()
        if (tab <= 0 || count == null) null else entry.substring(0, tab) to count
    }.toMap()

    /** Only the releases still due are kept. */
    fun writeTries(tries: Map<String, Int>, due: List<ReleaseRadarItem>): Set<String> {
        val ids = due.mapTo(HashSet()) { it.playId }
        return tries.filterKeys { it in ids }.mapTo(HashSet()) { (id, count) -> "$id\t$count" }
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
