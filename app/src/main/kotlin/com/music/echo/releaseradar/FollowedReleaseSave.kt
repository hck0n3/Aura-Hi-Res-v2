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
        /**
         * Eighth review: whether the stored row names its artist (what a copy is compared by first; year and songs unknown are no
         * difference). A Spotify import or a device sync's shell stores none.
         */
        val knowsArtist: Boolean get() = artists.isNotEmpty() || artistIds.any { it.isNotBlank() }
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
     * to save by hand): a library [copy] of [row]'s title is its release when it is by the row's artist, of its year and of a close
     * number of songs ([closeCounts]: a YouTube clean edition can lack songs, 14 against 16, and a stored count is never updated). A
     * year or a count unknown (null, 0) is no difference.
     */
    fun sameRelease(row: ReleaseRadarItem, rowAlbum: AlbumFacts, copy: AlbumFacts): Boolean {
        if (!byRowArtist(row, rowAlbum, copy)) return false
        if (copy.year != null && copy.year != (rowAlbum.year ?: row.releaseDate.year)) return false
        return closeCounts(rowAlbum.songCount, copy.songCount)
    }

    /**
     * Sixth review of row 1268: two song counts of one work — at most 2 apart, or 20 % of the larger: 14 and 16, 1 and 1, 1 and 3 are;
     * a single of 1 to 3 songs or an EP of 5 against an album of 12 are not (third review (d): the single or the EP «X» never stands
     * for the album «X»). An unknown count (0) is no difference.
     */
    fun closeCounts(a: Int, b: Int): Boolean {
        if (a <= 0 || b <= 0) return true
        val gap = kotlin.math.abs(a - b)
        return gap <= 2 || gap * 5 <= maxOf(a, b)
    }

    /** Ninth review: what a copy's YouTube page read gave — its facts, «no such album» (HTTP 404), or nothing (any other failure). */
    sealed interface PageRead {
        data class Read(val facts: AlbumFacts) : PageRead
        data object Gone : PageRead
        data object Failed : PageRead
    }

    /**
     * Ninth review: whether the library or the database already has [row]'s release. [YES]/[NO]: decided. [UNKNOWN]: a copy could not
     * be read (network, 401/403/429, 5xx, the pass's read budget) — undecided this pass, never a try. [TOO_MANY]: more than
     * [MAX_COPY_READS] copies to read — counted as a try (then left unsaved: when in doubt, not saved).
     */
    enum class Have { YES, NO, UNKNOWN, TOO_MANY }

    /** Ninth review: at most this many copies' pages read for one row (rule 7; one row never takes the whole pass's budget). */
    const val MAX_COPY_READS = 4

    /**
     * Fifth review: whether the library already has [row]'s release — the first copy that is it ends the search (each page read is a
     * request: rule 7). An album of the device's files ([LibraryAlbum.isLocal]) has no page: sixth review, it is compared by what its
     * tags gave (artist, year, songs; unknown is no difference). Eighth review: [copies] are the library's and the other albums stored
     * in the database (saved or not); one stored without its artist (a Spotify import, a device sync's shell, a compilation) is
     * compared by its YouTube page ([read]), never by its title alone — those come last. Ninth review: a copy YouTube says does not
     * exist (404) is no copy; one that could not be read leaves the row [Have.UNKNOWN]; past [MAX_COPY_READS], [Have.TOO_MANY].
     */
    inline fun haveCopy(row: ReleaseRadarItem, rowAlbum: AlbumFacts, copies: List<LibraryAlbum>, read: (String) -> PageRead): Have {
        var unread = false
        var reads = 0
        for (copy in copies.sortedBy { needsPage(it) }) {
            val facts = if (!needsPage(copy)) {
                copy.facts
            } else {
                if (reads == MAX_COPY_READS) return if (unread) Have.UNKNOWN else Have.TOO_MANY
                reads++
                when (val page = read(copy.id)) {
                    is PageRead.Read -> page.facts
                    PageRead.Gone -> null
                    PageRead.Failed -> {
                        unread = true
                        null
                    }
                }
            }
            if (facts != null && sameRelease(row, rowAlbum, facts)) return Have.YES
        }
        return if (unread) Have.UNKNOWN else Have.NO
    }

    /** Eighth review: a copy stored without its artist that YouTube can tell about (not an album of the device's files). */
    fun needsPage(copy: LibraryAlbum): Boolean = !copy.isLocal && !copy.facts.knowsArtist

    /** Fifth review: a single of [MAX_SINGLE_SONGS] songs or fewer (its songs, when liked or in the library, are already his). */
    fun isSingle(rowAlbum: AlbumFacts): Boolean = rowAlbum.songCount in 1..MAX_SINGLE_SONGS

    /**
     * Ninth review of row 1268: every album stored in the database by [titleKey] (`DatabaseDao.albumIdsAndTitles`, id and title only,
     * read once a pass): compared in Kotlin, so «Tú», «AM», «Canción» against «Cancion», «Любовь» or «The End» among thousands are all
     * found — SQLite's `LIKE` missed short, accented and cased non-ASCII titles and cut a common word's matches off.
     */
    fun titleIndex(albums: List<iad1tya.echo.music.db.entities.AlbumIdTitle>): Map<String, List<String>> =
        albums.groupBy({ titleKey(it.title) }, { it.id }).filterKeys { it.isNotBlank() }

    /** Ninth review: the stored albums of [row]'s title — the store's or YouTube's ([youtubeTitle]) — other than its own. */
    fun storedTitled(row: ReleaseRadarItem, youtubeTitle: String?, index: Map<String, List<String>>): List<String> =
        listOfNotNull(titleKey(row.title), youtubeTitle?.let(::titleKey)).filter { it.isNotBlank() }.distinct()
            .flatMap { index[it].orEmpty() }.distinct().filter { it != row.playId }

    /** Seventh review: [title] is [row]'s by [titleKey] — the store's title or YouTube's ([youtubeTitle]). */
    fun sameTitle(row: ReleaseRadarItem, youtubeTitle: String?, title: String): Boolean {
        val key = titleKey(title)
        return key.isNotBlank() && (key == titleKey(row.title) || (youtubeTitle != null && key == titleKey(youtubeTitle)))
    }

    /**
     * Sixth review: a failed read counts against [MAX_TRIES] only when it was no network failure ([networkFailed]) and the server
     * answered — another read of this pass did, before or after ([answeredThisPass]), or YouTube said this album does not exist
     * ([notFound]: eighth review, an HTTP 404 only — a 401/403/429, an expired cookie or a throttled hour, fails every read alike and
     * never counts by itself; also a save that failed). On a train or behind a network that blocks YouTube, nothing is given up.
     */
    fun countsAsTry(networkFailed: Boolean, answeredThisPass: Int, notFound: Boolean = false): Boolean =
        !networkFailed && (notFound || answeredThisPass > 0)

    /** Eighth review: YouTube's «no such album» — an HTTP 404 answer ([status]), never another 4xx. */
    fun isNotFound(status: Int?): Boolean = status == 404

    /** Sixth review: a network failure (as [RadarPlaylist]'s): an [java.io.IOException] in the cause chain. */
    fun isNetworkError(e: Throwable?): Boolean = generateSequence(e) { it.cause }.take(8).any { it is java.io.IOException }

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
