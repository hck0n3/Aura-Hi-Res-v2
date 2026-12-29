package iad1tya.echo.music.releaseradar

import com.music.innertube.models.AlbumItem
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Cumulative Release Radar (owner 2026-11-23, registry row 674): a release stays in Novedades until the user has
 * SEEN it there AND played at least one of its songs, for at most [MAX_AGE_DAYS]; with nothing left the screen says
 * «Estás al día». Pure rules (JVM-tested); the "played" half is the `DatabaseDao.retiredReleaseIds` query.
 */
object ReleaseRadarRetention {
    /** Oldest a release may be and still be shown. It is also the worker's fetch window, so a release pruned
     *  for age can never be fetched again as new. */
    const val MAX_AGE_DAYS = 60L

    /** `release_radar.source` of the year-only YouTube fallback (its releaseDate is 1 January of the year). */
    const val SOURCE_YT = "yt"

    /** The date a row's age counts from: the exact release date, or — year-only YouTube rows, whose date is a
     *  placeholder — the day the radar first stored it (insert-IGNORE keeps the first fetchedAt). */
    fun ageAnchor(row: ReleaseRadarItem): LocalDate =
        if (row.source == SOURCE_YT) row.fetchedAt.toLocalDate() else row.releaseDate.toLocalDate()

    fun isExpired(row: ReleaseRadarItem, today: LocalDate): Boolean =
        ageAnchor(row).isBefore(today.minusDays(MAX_AGE_DAYS))

    /**
     * What is drawn: not expired, and not retired (seen + played) — except a release whose card was already shown
     * during this visit ([shownThisVisit], by playId), so a card never vanishes under the user's finger while he is
     * looking at it or listening to it; it leaves on the next visit.
     */
    fun visible(
        rows: List<ReleaseRadarItem>,
        retiredIds: Set<String>,
        shownThisVisit: Set<String>,
        today: LocalDate,
    ): List<ReleaseRadarItem> = rows.filter { row ->
        // Row 1215 (tenth review): a row a pass hid during this visit stays under the finger too (row 675); real expiry is unchanged.
        (!isExpired(row, today) || (isHiddenYt(row) && row.playId in shownThisVisit)) &&
            (row.id !in retiredIds || row.playId in shownThisVisit)
    }

    /**
     * Row 1215 (fifth review): «Estrenos» lists an album once — two rows that play the same album (Apple's «X (feat. Y)» and Spotify's
     * «X», written before this rule) show only the first of [rows] (the table's newest date first). Rows without an album all stay.
     */
    fun onePerAlbum(rows: List<ReleaseRadarItem>): List<ReleaseRadarItem> {
        val seen = HashSet<String>()
        return rows.filter { it.playId.isBlank() || seen.add(it.playId) }
    }

    /**
     * «Estás al día»: nothing left to show although the radar has had releases — rows still in the table (retired or
     * expired), or [hadReleases] once even those were pruned. A radar that never stored anything keeps the
     * «Aún no hay novedades» hint.
     */
    fun caughtUp(rows: List<ReleaseRadarItem>, visible: List<ReleaseRadarItem>, hadReleases: Boolean): Boolean =
        visible.isEmpty() && (rows.isNotEmpty() || hadReleases)

    /** Exact-date rows older than this are deleted (outside the fetch window). */
    fun pruneThreshold(today: LocalDate): LocalDate = today.minusDays(MAX_AGE_DAYS)

    /** Year-only YouTube rows are deleted only once their year is over: until then the fallback fetches them again,
     *  and the kept row (seen flag included) is what stops a retired release from coming back as new. */
    fun ytPruneThreshold(today: LocalDate): LocalDate = LocalDate.of(today.year, 1, 1)

    /**
     * Row 756: a Spotify token that cannot be refreshed skips the YouTube fallback only on the FIRST pass in a row
     * (the transient case). When it fails again on the next pass (expired or revoked `sp_dc`, a changed token
     * endpoint) the fallback runs, or no new release would reach Novedades until every Spotify row aged out (60 days).
     * Rows it stores are replaced by Spotify's once the token works again ([upgradeYtRows]).
     */
    fun skipFallbackOnTokenFailure(failedLastPass: Boolean): Boolean = !failedLastPass

    // ── Review of row 674: bounded YouTube lookups, and Spotify rows replacing fallback rows ──────────────────

    /** A release the table does not hold is searched on YouTube on every pass only while it is this young (the old
     *  7-day window, so a no-match is retried as before); an older one is searched once (battery, rule 7). */
    const val LOOKUP_RETRY_DAYS = 7L

    fun needsLookup(releaseDate: LocalDate, today: LocalDate, alreadyLookedUp: Boolean): Boolean =
        !alreadyLookedUp || !releaseDate.isBefore(today.minusDays(LOOKUP_RETRY_DAYS))

    /** Stored lookups are "epochDay:dedupeKey"; entries older than [MAX_AGE_DAYS] (or unreadable) are dropped. */
    fun readLookups(stored: Set<String>, today: LocalDate): Map<String, Long> {
        val oldest = today.minusDays(MAX_AGE_DAYS).toEpochDay()
        return stored.mapNotNull { entry ->
            val day = entry.substringBefore(':', "").toLongOrNull() ?: return@mapNotNull null
            if (day < oldest) null else entry.substringAfter(':') to day
        }.toMap()
    }

    fun writeLookups(lookups: Map<String, Long>): Set<String> = lookups.map { (key, day) -> "$day:$key" }.toSet()

    /** Fourth review of row 1266: [stored] without the lookups of [ids] — the next pass searches those releases again. */
    fun forgetLookups(stored: Set<String>, ids: Set<String>, today: LocalDate): Set<String> = writeLookups(readLookups(stored, today) - ids)

    /**
     * What a pass must change besides inserting new rows: fallback rows a Spotify row replaces. Row 1215 (sixth review): [changedIds],
     * the upserts that play ANOTHER album than the year-only row they replace — a new release, counted for the notification.
     */
    data class YtUpgrade(val deleteIds: List<String>, val upserts: List<ReleaseRadarItem>, val changedIds: Set<String> = emptySet())

    /**
     * A Spotify row (exact date, real type — row 653) replaces a year-only YouTube-fallback row of the same release:
     * same id, or the same playable album ([ReleaseRadarItem.playId]) under another title spelling. The replacement
     * keeps `seen` (seen in either row) and the earliest `fetchedAt`; the other fallback rows are deleted, so the
     * release is never listed twice. Insert-IGNORE alone could not do this: it keeps the fallback row. Row 1215 (sixth review): a
     * year-only row proves nothing ([Held.UNKNOWN]), so the search may give ANOTHER album for its key: then the row is a new release —
     * `seen` only from a replaced row of the same album, and its id is in [YtUpgrade.changedIds].
     */
    fun upgradeYtRows(known: Collection<ReleaseRadarItem>, items: List<ReleaseRadarItem>): YtUpgrade {
        val ytRows = known.filter { it.source == SOURCE_YT }
        if (ytRows.isEmpty()) return YtUpgrade(emptyList(), emptyList())
        val byId = known.associateBy { it.id }
        val consumed = mutableSetOf<String>()
        val deletes = mutableListOf<String>()
        val upserts = mutableListOf<ReleaseRadarItem>()
        val changed = HashSet<String>()
        for (item in items) {
            if (item.source == SOURCE_YT) continue
            val replaced = ytRows.filter { yt ->
                yt.id !in consumed && (yt.id == item.id || (item.playId.isNotBlank() && yt.playId == item.playId))
            }
            if (replaced.isEmpty()) continue
            val merged = replaced + listOfNotNull(byId[item.id]?.takeIf { it.source != SOURCE_YT })
            val sameAlbum = merged.filter { it.playId == item.playId }
            if (sameAlbum.isEmpty()) changed += item.id
            // Eighth review: a hidden row's placeholder date is not the release's first sighting.
            upserts += item.copy(seen = sameAlbum.any { it.seen }, fetchedAt = merged.filterNot(::isHiddenYt).minOfOrNull { it.fetchedAt } ?: item.fetchedAt)
            replaced.forEach { consumed += it.id }
            deletes += replaced.map { it.id }.filter { it != item.id }
        }
        return YtUpgrade(deletes, upserts, changed)
    }

    /**
     * Row 1215 (eighth review): the `fetchedAt` of a HIDDEN year-only row — [isExpired], so no screen draws it ([visible], the radar
     * playlist), and still in the table until its year is over ([ytPruneThreshold]): with its id, album and seen flag kept, the YouTube
     * fallback giving it again is a release the table knows (insert-IGNORE, never counted as new, never notified again). Ninth review: a
     * tombstone only — it stays hidden until it is pruned (an artist only the fallback knew loses that row once iTunes settled it).
     */
    val YT_HIDDEN_AT: LocalDateTime = LocalDateTime.of(2000, 1, 1, 0, 0)

    fun isHiddenYt(row: ReleaseRadarItem): Boolean = row.source == SOURCE_YT && row.fetchedAt == YT_HIDDEN_AT

    /**
     * Rows 674/968, row 1215 (seventh and eighth reviews): the year-only YouTube-fallback rows ([SOURCE_YT], pinned to 1 January) to
     * HIDE ([YT_HIDDEN_AT]; never deleted) — those of an artist iTunes settled this pass ([settledArtistIds], or [settledNames] in
     * [matchTitle] form for a row with no artist id: iTunes answered and its newest release of the window is in this pass's rows, or it
     * has none in the window), that this pass does not replace ([kept]). Never one whose album backs a «Próximamente» card a check found
     * listed under another key ([hiddenYtRows]' held albums); an artist whose newest release was not
     * resolved (not on YouTube Music yet, or searched already and not searched again) keeps its rows — the year-only row may be that
     * release's only one. Another source's row never; nor one already expired (no screen draws it: nothing to change — its first
     * `fetchedAt` is kept, row 674).
     */
    fun staleYtRows(
        known: Collection<ReleaseRadarItem>,
        settledArtistIds: Set<String>,
        settledNames: Set<String>,
        kept: Set<String>,
        today: LocalDate,
    ): List<String> = known.filter { row ->
        row.source == SOURCE_YT && !isHiddenYt(row) && !isExpired(row, today) && row.id !in kept && (
            (row.artistId.isNotBlank() && row.artistId in settledArtistIds) ||
                matchArtist(row.artist).let { it.isNotEmpty() && it in settledNames }
            )
    }.map { it.id }

    /**
     * Row 1215 (eighth review): [staleYtRows] as the table is inside the write's transaction ([rows], read there by id) — only rows still
     * year-only YouTube-fallback rows (a «Próximamente» check may have replaced one with a proven row meanwhile), hidden with their seen
     * flag and album kept. Never one whose album backs a card a check found listed under another key ([heldAlbums], read in the same
     * transaction — tenth review): hidden, the card would be gone and its album too.
     */
    fun hiddenYtRows(rows: Collection<ReleaseRadarItem>, heldAlbums: Set<String>): List<ReleaseRadarItem> = rows.filter { row ->
        row.source == SOURCE_YT && !isHiddenYt(row) && row.playId !in heldAlbums &&
            row.releaseDate.toLocalDate().let { it.dayOfMonth == 1 && it.monthValue == 1 }
    }.map { it.copy(fetchedAt = YT_HIDDEN_AT) }

    /**
     * Row 1215 (tenth review): proven rows ([rows], another source) that take a year-only row's slot, with that row's state — [upgradeYtRows]'
     * rule: «seen» from a year-only row of the same album (never notified again), and never its hidden placeholder date. Others as given.
     */
    fun keepingYtState(held: Collection<ReleaseRadarItem>, rows: List<ReleaseRadarItem>): List<ReleaseRadarItem> {
        val up = upgradeYtRows(held, rows).upserts.associateBy { it.id }
        return rows.map { up[it.id] ?: it }
    }

    /**
     * Row 1215 (fifth review): what a stored row of a release's key says about THAT release. [SAME]: the same days (a store a day ahead,
     * as [AppleReleases.visibleUpcoming]) — its album is reused. [OLDER]: before them — an older release of that name (the single «Real
     * Hasta La Muerte II» weeks before the album), whose album is never taken for it. [UNKNOWN]: a year-only YouTube-fallback row (dated
     * 1 January): it may be the single or the album, so it proves nothing either way — the release is searched, and its album is not
     * excluded ([pickYouTubeAlbum]); [upgradeYtRows] replaces it once a search gives the release's album.
     */
    enum class Held { SAME, OLDER, UNKNOWN }

    fun heldRelease(stored: ReleaseRadarItem, date: LocalDate): Held = when {
        stored.source == SOURCE_YT -> Held.UNKNOWN
        !stored.releaseDate.toLocalDate().isBefore(date.minusDays(1)) -> Held.SAME
        else -> Held.OLDER
    }

    fun sameHeldRelease(stored: ReleaseRadarItem, date: LocalDate): Boolean = heldRelease(stored, date) == Held.SAME

    fun olderHeldRelease(stored: ReleaseRadarItem, date: LocalDate): Boolean = heldRelease(stored, date) == Held.OLDER

    /**
     * Row 1215 (fifth review): the rows of [items] whose key [held] (the table as it is inside the write's transaction) holds with an
     * OLDER release of that name and another album ([olderHeldRelease]): they take that row (upsert of that key only; no other row's
     * «seen» changes, row 674). Insert-IGNORE alone kept the single and the album never reached «Estrenos». A year-only row is
     * [upgradeYtRows]'s.
     */
    fun newerOfHeldKeys(held: Collection<ReleaseRadarItem>, items: List<ReleaseRadarItem>): List<ReleaseRadarItem> {
        val byId = held.associateBy { it.id }
        return items.filter { item ->
            val row = byId[item.id] ?: return@filter false
            item.source != SOURCE_YT && item.playId.isNotBlank() && row.playId != item.playId &&
                olderHeldRelease(row, item.releaseDate.toLocalDate())
        }.distinctBy { it.id }
    }

    /**
     * Row 1215 (fifth review): the type [pickYouTubeAlbum] goes by when the store gave none ([ReleaseRadarMatching.releaseType] without
     * Spotify's type is [ReleaseRadarMatching.TYPE_UNKNOWN] for most iTunes/Apple albums): seven songs or more is an album — the stores'
     * own rule, a single up to three songs and an EP four to six, as [ReleaseRadarMatching.releaseType] files Spotify's singles.
     */
    fun searchType(type: String, trackCount: Int): String =
        if (type == ReleaseRadarMatching.TYPE_UNKNOWN && trackCount >= 7) ReleaseRadarMatching.TYPE_ALBUM else type

    private val DIACRITICS = Regex("\\p{M}+")
    private val FEAT = Regex("\\b(?:feat|ft|featuring)\\b")
    private val NON_ALNUM = Regex("[^a-z0-9]+")

    /**
     * The radar's title/artist comparison form (`ReleaseRadarWorker.matchSpotifyToYoutubeAlbum`): lowercase, no diacritics (é→e), no
     * feat./ft./featuring marker, punctuation as single spaces — «Beyoncé» ≈ «Beyonce», «Album (Deluxe)» ≈ «album deluxe».
     */
    fun matchTitle(raw: String): String =
        java.text.Normalizer.normalize(raw.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(DIACRITICS, "")
            .replace(FEAT, " ")
            .replace(NON_ALNUM, " ")
            .trim()

    /**
     * Row 1215 (seventh review): [matchTitle] keeping every letter ([iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold], the
     * fold [UpcomingDueCheck.creditlessTitleKey] uses): [matchTitle] keeps only a-z and 0-9, so «LOVE 사랑» and «LOVE 이별» were both «love».
     */
    private fun foldTitle(raw: String): String =
        iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(raw.lowercase().replace(FEAT, " "))

    /**
     * Row 1266 (owner 2026-12-14): [matchTitle] for an artist's NAME. [matchTitle] keeps only a-z and 0-9, so a name in another script
     * («아이유», «米津玄師», «عمرو دياب») was "": it matched no YouTube Music album and every such artist was one in the pass. A name with a
     * letter of another script ([ReleaseRadarMatching.hasNonLatinLetter]) and nothing in a-z/0-9 keeps its letters ([foldTitle]); every
     * other name is [matchTitle] as before — review: also a name in two scripts («林俊傑 JJ Lin» is «jj lin»), so its stored Spotify id
     * is still found and Spotify's «JJ Lin» is still him.
     */
    fun matchArtist(raw: String): String =
        matchTitle(raw).ifEmpty { if (ReleaseRadarMatching.hasNonLatinLetter(raw)) foldTitle(raw) else "" }

    /**
     * Review of row 1266: the forms a name is compared in by [strictMatches] — [matchArtist], and for a name with letters of another
     * script also every letter kept ([foldTitle]): «林俊傑 JJ Lin» is both «jj lin» and «林俊傑 jj lin», so a YouTube Music album
     * credited to «JJ Lin» or to «林俊傑» is his.
     */
    fun artistForms(raw: String): Set<String> =
        setOfNotNull(matchArtist(raw), foldTitle(raw).takeIf { ReleaseRadarMatching.hasNonLatinLetter(raw) })
            .filterTo(LinkedHashSet()) { it.isNotBlank() }

    /**
     * The strict title/artist filter of the radar's YouTube Music album search (`ReleaseRadarWorker.matchSpotifyToYoutubeAlbum`), in
     * YouTube's order. A candidate passes only when BOTH hold ([matchTitle] form):
     *  - ARTIST: one of its artists equals, contains, or is contained in [artistName] (collaborations, «Artist & Guest» listings);
     *  - TITLE: forward only — it equals or CONTAINS [albumName] (a short YouTube title «Love» never matches «Love Story»); or it is the
     *    release's own title by [exactTitle] — row 1215 (seventh review): Apple's «Instagram (feat. Blessd & Wisin)» is searched as
     *    «instagram blessd wisin», which YouTube Music's «Instagram» does not contain, so [exactTitle]'s credit-free branch was never
     *    reached. [pickYouTubeAlbum] then keeps only the release's own title.
     * Empty without a usable title AND artist: nothing can be verified, so nothing is guessed. Review of row 1266: the artist in each
     * of its [artistForms]. A title in another script («봄날», [matchTitle] "") stays unusable: the stored key's title half is empty for
     * it (row 1215), so every such release of an artist would share one row (second review of row 1266).
     */
    fun strictMatches(items: List<AlbumItem>, albumName: String, artistName: String): List<AlbumItem> {
        val wantedTitle = matchTitle(albumName)
        val wantedArtists = artistForms(artistName)
        if (wantedTitle.isBlank() || wantedArtists.isEmpty()) return emptyList()
        return items.filter { item ->
            val candidateTitle = matchTitle(item.title)
            val titleOk = (candidateTitle.isNotBlank() && (candidateTitle == wantedTitle || candidateTitle.contains(wantedTitle))) ||
                exactTitle(albumName, item.title)
            titleOk && item.artists.orEmpty().any { a ->
                artistForms(a.name).any { candidateArtist ->
                    wantedArtists.any { wantedArtist ->
                        candidateArtist == wantedArtist ||
                            candidateArtist.contains(wantedArtist) ||
                            wantedArtist.contains(candidateArtist)
                    }
                }
            }
        }
    }

    /**
     * Owner 2026-12-21 (collaborations, review): [matches] without an album that names an artist of [followed]'s name on ANOTHER channel
     * than [channelId] (a namesake's guest spot, row 1266) — unless it also names his channel. Without his channel (a Spotify follow
     * alone), unchanged. Pure.
     */
    fun withoutNamesakes(matches: List<AlbumItem>, followed: String, channelId: String?): List<AlbumItem> {
        if (channelId.isNullOrBlank()) return matches
        val forms = artistForms(followed)
        return matches.filter { item ->
            val artists = item.artists.orEmpty()
            artists.any { it.id == channelId } ||
                artists.none { a -> !a.id.isNullOrBlank() && artistForms(a.name).any { it in forms } }
        }
    }

    /**
     * Row 1215 (sixth review): whether a YouTube Music result is the release's own title, not one that only CONTAINS it («Amor de
     * Verano» for «Amor», «X Pt. 1» or «X (Remixes)» for «X»): the same [matchTitle], or the same title without a store suffix, an
     * explicit mark or a guest credit ([UpcomingDueCheck.creditlessTitleKey]: Apple's «Instagram (feat. Blessd & Wisin)» is «Instagram»).
     * Seventh review: both compared with every letter kept ([foldTitle]).
     */
    fun exactTitle(wanted: String, candidate: String): Boolean {
        val want = foldTitle(wanted)
        if (want.isNotEmpty() && want == foldTitle(candidate)) return true
        val bare = UpcomingDueCheck.creditlessTitleKey(wanted)
        return bare.isNotEmpty() && bare == UpcomingDueCheck.creditlessTitleKey(candidate)
    }

    /**
     * Row 1215 (fifth and sixth reviews): the YouTube Music album for a release among the strict title/artist matches of one search
     * ([matches], in YouTube's order). Never an album in [exclude] (the album of an OLDER release of that name the table holds), never one
     * whose year YouTube gives as another than [year]. Only the release's own title ([exactTitle]); a title that only contains it never
     * (an album not on YouTube Music yet does not take its «X Pt. 1» or «X (Remixes)»; seventh review: nor a single or an EP — the
     * owner's rule, «nunca un álbum diferente cuyo título lo contiene»; a guest credit apart is [exactTitle]'s own title). The type only
     * breaks ties among those: for an album ([releaseType] album or compilation) an
     * album-typed one, then an EP, then a «Single» only for a release of one to three songs ([trackCount]; Spotify files a long two-song
     * album as an album, YouTube Music as a single) — a longer one, or of unknown count, never takes a «Single»; for a single or an EP, a
     * Single/EP-typed one first; type unknown, a «Single» after another exact one but never ruled out. Null when none fits: the release waits (a card a little
     * longer beats a wrong album).
     */
    fun pickYouTubeAlbum(
        matches: List<AlbumItem>,
        exclude: Set<String>,
        year: Int,
        releaseType: String?,
        title: String,
        trackCount: Int,
    ): AlbumItem? {
        val fitting = matches.filter { it.id !in exclude && (it.year == null || it.year == year) }
        val exact = fitting.filter { exactTitle(title, it.title) }
        val ytType = { item: AlbumItem -> ReleaseRadarMatching.youTubeHeaderType(item.typeText) }
        return when (releaseType) {
            ReleaseRadarMatching.TYPE_ALBUM, ReleaseRadarMatching.TYPE_COMPILATION ->
                exact.filter { ytType(it) != ReleaseRadarMatching.TYPE_SINGLE || trackCount in 1..3 }
                    .minByOrNull {
                        when (ytType(it)) {
                            null -> 0
                            ReleaseRadarMatching.TYPE_EP -> 1
                            else -> 2
                        }
                    }
            ReleaseRadarMatching.TYPE_SINGLE, ReleaseRadarMatching.TYPE_EP ->
                exact.minByOrNull { if (ytType(it) != null) 0 else 1 }
            else -> exact.minByOrNull { if (ytType(it) == ReleaseRadarMatching.TYPE_SINGLE) 1 else 0 }
        }
    }

    /**
     * Row 1215 (seventh review): the results that cannot be older than [day] — a search result gives only its year, so a result's
     * earliest possible day is 1 January of it; one without a year proves nothing. A release of unknown type (a marked Spotify card, an
     * Apple card on its last day without its type) is searched before YouTube Music may have its album: the same-title single of
     * earlier that year must not spend its «Guardar al estrenarse». Where nothing proves it, nothing is saved; it waits for its row.
     */
    fun notOlderThan(matches: List<AlbumItem>, day: LocalDate): List<AlbumItem> =
        matches.filter { item -> item.year?.let { !LocalDate.of(it, 1, 1).isBefore(day) } == true }

    /** A fallback row for an album the table already holds under another id (a Spotify row's title spelling) would
     *  list the release twice: it is not inserted. */
    fun withoutDuplicateAlbums(known: Collection<ReleaseRadarItem>, items: List<ReleaseRadarItem>): List<ReleaseRadarItem> {
        val heldAlbums = known.mapNotNull { row -> row.playId.takeIf { it.isNotBlank() }?.let { it to row.id } }.toMap()
        // Row 2355: nor a store's row of an album the artist's own page already gave, under the store's spelling of its title.
        val ownPageAlbums = known.filter { it.source == OwnPageReleases.SOURCE }.mapTo(HashSet()) { it.playId }
        return items.filterNot { item ->
            (item.source == SOURCE_YT || item.playId in ownPageAlbums) && heldAlbums[item.playId].let { it != null && it != item.id }
        }
    }

    /**
     * Row 968 (data audit 2026-12-06): a pass scans at most [cap] artists. With more, the first [cap] of a name-sorted list were
     * the only ones ever scanned; now each pass takes the [cap] that start at [offset] (wrapping round), and [nextScanOffset] is
     * where the next pass starts. With [cap] or fewer, all of them, as before.
     */
    fun <T> scanWindow(all: List<T>, cap: Int, offset: Int): List<T> {
        if (all.size <= cap) return all
        val start = Math.floorMod(offset, all.size)
        return List(cap) { all[(start + it) % all.size] }
    }

    fun nextScanOffset(size: Int, cap: Int, offset: Int): Int = if (size <= cap) 0 else Math.floorMod(offset + cap, size)

    /**
     * Novedades' «Próximamente» scan pages the followed Spotify artists one page a scan: the next page starts after this one
     * ([rawCount] = the rows Spotify sent, before filtering), and back at 0 once it reaches [total] (when Spotify gave one) or
     * the page came back empty.
     */
    fun nextPageOffset(offset: Int, rawCount: Int, total: Int): Int =
        if (rawCount <= 0 || (total > 0 && offset + rawCount >= total)) 0 else offset + rawCount
}
