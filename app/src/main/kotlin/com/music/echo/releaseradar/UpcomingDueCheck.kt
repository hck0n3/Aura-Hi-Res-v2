package iad1tya.echo.music.releaseradar

import com.music.innertube.models.AlbumItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.db.entities.UpcomingReleaseEntity
import iad1tya.echo.music.ui.newui.isArtistGuestSectionTitle
import iad1tya.echo.music.ui.screens.artist.ArtistDiscography
import java.time.LocalDate

/**
 * Owner 2026-12-14 («en Próximamente me aparece que no ha estrenado, y cuando me voy al artista ya estrenó, y allí me sigue saliendo sin
 * estrenar»). An Apple card whose day came says «No disponible aún» until a radar pass finds its album with the strict YouTube Music
 * search — and a pass runs on entry only every 6 h, covers 80 artists, and its search keeps Apple's «(feat. X)» in the title. Meanwhile
 * the artist's own YouTube Music page («Ir al artista») already lists it. Here, on opening Novedades, each such card is looked for on
 * that same page; it leaves «Próximamente» only when an album there has the card's title (a store suffix, an explicit mark or a guest
 * credit apart) AND the same songs as Apple's release ([proves]): then it becomes a normal radar row (it is out and playable: the page
 * only lists a release with its play button). Without that proof the card stays (a card a little longer beats a wrong album). Pure
 * rules (JVM-tested); the requests are [ReleaseRadarWorker.checkDueUpcoming].
 */
object UpcomingDueCheck {

    /** A card already looked for is not looked for again for this long on a later entry (a pull, or «Ir al artista», asks again). */
    const val RECHECK_MS = 30 * 60 * 1000L

    /** Artist pages read per check at most (one request each), newest cards first. */
    const val MAX_ARTISTS = 10

    /**
     * The Apple cards to look for: their day came in the user's own time zone ([today]) — or comes tomorrow: Apple dates a Friday
     * release by its day, while a Latin release goes out on Thursday evening in the Americas (review of row 1215); such a card leaves
     * only on the same proof ([proves]) and keeps Apple's date — still inside the days the radar keeps searching
     * ([AppleReleases.unavailableKeptSince]), with a subscribed YouTube Music artist, a title the radar's key can hold (a title with no
     * Latin letters folds to nothing there and would collide), and not looked for within [RECHECK_MS] ([checkedAt], card id → ms; a
     * clock set back does not hold a card longer) unless [force]. Newest first.
     */
    fun due(
        rows: List<UpcomingReleaseEntity>,
        today: LocalDate,
        checkedAt: Map<String, Long>,
        nowMs: Long,
        force: Boolean,
    ): List<UpcomingReleaseEntity> {
        val oldest = AppleReleases.unavailableKeptSince(today)
        return rows.filter { row ->
            val day = AppleReleases.dayOf(row)
            val key = ReleaseRadarMatching.dedupeKey(row.artistName, row.title)
            AppleReleases.isAppleUpcoming(row) && row.artistId.startsWith("UC") &&
                !day.isAfter(today.plusDays(1)) && !day.isBefore(oldest) &&
                !key.startsWith("|") && !key.endsWith("|") &&
                (force || checkedAt[row.id]?.let { nowMs - it in 0L until RECHECK_MS } != true)
        }.sortedByDescending { it.releaseEpochMs }
    }

    /**
     * The albums of a radar row older than the card's day (a day early for the stores' time zones, as [AppleReleases.visibleUpcoming]):
     * a single out weeks before its album, under the album's name, is not the album. Fifth review: never a year-only YouTube row's
     * (dated 1 January, it may be the album itself — [ReleaseRadarRetention.Held.UNKNOWN]); the songs' proof decides on it.
     */
    fun earlierPlayIds(card: UpcomingReleaseEntity, radar: List<ReleaseRadarItem>): Set<String> {
        val from = AppleReleases.dayOf(card).minusDays(1)
        return radar.filter {
            it.playId.isNotBlank() && it.source != ReleaseRadarRetention.SOURCE_YT && it.releaseDate.toLocalDate().isBefore(from)
        }.mapTo(HashSet()) { it.playId }
    }

    private val STORE_SUFFIX = Regex("""\s+-\s+(?:single|ep)\s*$""", RegexOption.IGNORE_CASE)
    private val EXPLICIT_MARK = Regex("""[(\[]\s*(?:explicit|clean)(?:\s+version)?\s*[)\]]""", RegexOption.IGNORE_CASE)
    // Row 1215 (ninth review): only feat/ft/featuring — «(con Mariachi)» / «(with Orchestra)» name a version, and the radar's search has
    // no songs' proof to tell them from a guest (review 8's «with»/«con» reverted; «X (with Y)» no longer matching «X» is the cost).
    private val CREDIT_PART = Regex("""[(\[]\s*(?:feat|ft|featuring)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val CREDIT_TAIL = Regex("""\s+(?:feat|ft|featuring)\b.*$""", RegexOption.IGNORE_CASE)

    /** The title with only what never names another record folded away: a store's «- Single» / «- EP», «(Explicit)» / «(Clean)». */
    fun exactTitleKey(raw: String): String =
        ArtistDiscography.fold(raw.replace(STORE_SUFFIX, "").replace(EXPLICIT_MARK, " "))

    /** [exactTitleKey] without a guest credit «(feat. X)» / «[ft. X]» / «feat. X» — counted only with the songs' proof. */
    fun creditlessTitleKey(raw: String): String = ArtistDiscography.fold(creditlessTitle(raw))

    /** Row 1215 (eighth review): the title itself without a store suffix, an explicit mark or a guest credit (not folded). */
    fun creditlessTitle(raw: String): String =
        raw.replace(STORE_SUFFIX, "").replace(EXPLICIT_MARK, " ").replace(CREDIT_PART, " ").replace(CREDIT_TAIL, "")

    /**
     * Fifth review of row 1215: the radar key ([ReleaseRadarMatching.dedupeKey]) of the title without a store suffix, an explicit mark or
     * a guest credit — Apple's «Instagram (feat. Blessd & Wisin)» and Spotify's «Instagram» are one release ([AppleReleases.releaseKeys]).
     */
    fun creditlessKey(artist: String, title: String): String = ReleaseRadarMatching.dedupeKey(artist, creditlessTitle(title))

    /**
     * Review of row 1215: the title may differ only by a store suffix, an explicit/clean mark or a guest credit — never by an edition,
     * a subtitle, a part, a version or «Live» («X (Deluxe Edition)», «X (Bichota Season)», «X (Pt. 2)», «X (Versión Salsa)» are other
     * records than «X»). Folding the credit away is safe only because [sameSongs] must also hold.
     */
    fun titleMatches(cardTitle: String, ytTitle: String): Boolean {
        val exact = exactTitleKey(cardTitle)
        if (exact.isNotEmpty() && exact == exactTitleKey(ytTitle)) return true
        val bare = creditlessTitleKey(cardTitle)
        return bare.isNotEmpty() && bare == creditlessTitleKey(ytTitle)
    }

    /**
     * A candidate on the artist's own page: [titleMatches], the card's year when the page gives one, and not an album the radar
     * already had before the card's day ([earlier]). Not yet proof: [sameSongs] decides.
     */
    fun sameRelease(cardTitle: String, cardDay: LocalDate, yt: AlbumItem, earlier: Set<String>): Boolean {
        if (yt.id in earlier) return false
        if (yt.year != null && yt.year != cardDay.year) return false
        return titleMatches(cardTitle, yt.title)
    }

    /** Apple's and YouTube Music's durations of one song may differ by this much (each rounded to the second, and a fade). */
    const val SONG_TOLERANCE_S = 2

    /** Third review of row 1215: how many songs iTunes may leave out of a release's list and the songs still prove it (measured: 1). */
    const val MAX_APPLE_SONGS_MISSING = 1

    /**
     * The proof (review of row 1215, second review measured on 80 real releases): Apple's songs ([appleMs], `kind` song only — its
     * [appleTrackCount] counts [appleVideos] music videos too) against the YouTube Music album's ([ytSeconds]). Every song needs its
     * length, and every Apple song a YouTube Music song within [SONG_TOLERANCE_S] (sorted; each used once). Apple's list complete (as
     * many songs as its count without the videos): YouTube Music has exactly that many. Apple's list short (iTunes left a song out:
     * «Pisteando Con La Regida, Vol. 4», 18 tracks, 17 songs): at most [MAX_APPLE_SONGS_MISSING] missing, and YouTube Music still has
     * the WHOLE count (third review: a pre-order lists only the songs already out — the title single of a 12-song album the eve before
     * is 1 of 12, and the earlier single «X» on the artist page would have passed). An older album of that name, a deluxe edition, a
     * part 2, a remix or the title-track single of an album all fail it. No Apple song: not this proof ([sameWithoutSongs]).
     */
    fun sameSongs(appleTrackCount: Int, appleMs: List<Int>, appleVideos: Int, ytSeconds: List<Int?>): Boolean {
        val songCount = appleTrackCount - appleVideos.coerceAtLeast(0)
        if (songCount <= 0 || appleMs.isEmpty() || appleMs.size > songCount) return false
        if (appleMs.size < songCount - MAX_APPLE_SONGS_MISSING) return false
        if (appleMs.any { it <= 0 } || ytSeconds.any { it == null || it <= 0 }) return false
        if (ytSeconds.size != songCount) return false
        val apple = appleMs.map { (it + 500) / 1000 }.sorted()
        val yt = ytSeconds.map { it!! }.sorted()
        // Sorted on both sides, the first YouTube Music song still free that fits is the right pair (intervals of one width).
        var j = 0
        for (a in apple) {
            while (j < yt.size && yt[j] < a - SONG_TOLERANCE_S) j++
            if (j == yt.size || yt[j] > a + SONG_TOLERANCE_S) return false
            j++
        }
        return true
    }

    /**
     * Second review of row 1215: Apple sometimes gives a release with NO song at all («Maluma - Hits Pa' Siempre», 28 tracks;
     * «Patient Zero - Single», 3; iTunes `lookup … entity=song`, us, 2026-12-14). Then the weaker proof: the exact title (only a store
     * suffix or an explicit mark apart, never the guest credit), the card's year given by the page, the same type (Apple's count and
     * «- Single» / «- EP», against the YouTube Music page header's «Single» / «EP»; an album on both sides) and as many songs as Apple's
     * count. Residual risk, written in row 1215: an older release of the same artist, title, year, type and count the radar never held.
     */
    fun sameWithoutSongs(
        cardTitle: String,
        cardDay: LocalDate,
        appleTrackCount: Int,
        appleRawTitle: String,
        yt: AlbumItem,
        ytSongCount: Int,
        ytTypeText: String?,
    ): Boolean {
        val exact = exactTitleKey(cardTitle)
        if (exact.isEmpty() || exact != exactTitleKey(yt.title)) return false
        if (yt.year != cardDay.year) return false
        if (appleTrackCount <= 0 || ytSongCount != appleTrackCount) return false
        return kindOf(ReleaseRadarMatching.releaseType(null, appleTrackCount, appleRawTitle)) ==
            kindOf(ReleaseRadarMatching.youTubeHeaderType(ytTypeText) ?: if (appleTrackCount == 1) ReleaseRadarMatching.TYPE_SINGLE else null)
    }

    /** Single or EP; anything else (an album, Apple's «unknown», a header in another language) is the album kind. */
    private fun kindOf(type: String?): String? = type?.takeIf { it == ReleaseRadarMatching.TYPE_SINGLE || it == ReleaseRadarMatching.TYPE_EP }

    /**
     * Second review of row 1215: whether one YouTube Music album proves the card. A song greyed out on its page (not out yet in the
     * user's country — the eve counts too) is no proof: the release would not play. Third review: neither is a page that says it has
     * more songs ([ytDeclaredCount], the header's «12 songs») than it lists — YouTube Music's parser drops a row with no video or no
     * length, the unreleased songs of a pre-release album — nor a Single / EP page for an Apple album. Apple's songs when it gave any
     * ([sameSongs]), else [sameWithoutSongs].
     */
    fun proves(
        cardTitle: String,
        cardDay: LocalDate,
        release: AppleReleases.Release,
        apple: AppleReleases.Tracks?,
        yt: AlbumItem,
        ytSongs: List<Pair<Int?, Boolean>>,
        ytTypeText: String?,
        ytDeclaredCount: Int?,
    ): Boolean {
        if (ytSongs.isEmpty() || ytSongs.any { (_, unavailable) -> unavailable }) return false
        if (ytDeclaredCount != null && ytDeclaredCount != ytSongs.size) return false
        val seconds = ytSongs.map { it.first }
        return if (apple != null && apple.songsMs.isNotEmpty()) {
            val appleAlbum = kindOf(ReleaseRadarMatching.releaseType(null, release.trackCount, release.rawTitle)) == null
            !(appleAlbum && ReleaseRadarMatching.youTubeHeaderType(ytTypeText) != null) &&
                sameSongs(release.trackCount, apple.songsMs, apple.videos, seconds)
        } else {
            (apple == null || apple.videos == 0) &&
                sameWithoutSongs(cardTitle, cardDay, release.trackCount, release.rawTitle, yt, seconds.size, ytTypeText)
        }
    }

    /**
     * Second review of row 1215: what a proven release does with the radar row its key ([ReleaseRadarMatching.dedupeKey]) may hold.
     * [Slot.FREE] / [Slot.SAME]: inserted (or already there) and the card goes. [Slot.REPLACE]: the key holds an OLDER album of that
     * name ([earlier], e.g. the single «Real Hasta La Muerte II» weeks before the album) — the album takes its row, or the album
     * would never reach «Estrenos»; fifth review: so does a year-only YouTube row of another album (it proves nothing, the songs did).
     * [Slot.TAKEN]: another album of the same days — the card stays. Fifth review: [Slot.HELD] — the album is already a row under
     * another key ([listedElsewhere]: Spotify's «Instagram» for Apple's «Instagram (feat. Blessd & Wisin)»): nothing is written (it
     * would list the album twice) and the card goes, as it is out. Tenth review: a year-only YouTube row of the SAME album (hidden or
     * not) is [Slot.REPLACE] too — the proven exact-date row takes it ([ReleaseRadarRetention.keepingYtState]: its «seen» kept, never
     * hidden), or the release would show nowhere until the year's end.
     */
    enum class Slot { FREE, SAME, REPLACE, TAKEN, HELD }

    fun slotFor(occupant: ReleaseRadarItem?, playId: String, earlier: Set<String>, listedElsewhere: Boolean = false): Slot = when {
        occupant?.playId == playId && occupant.source != ReleaseRadarRetention.SOURCE_YT -> Slot.SAME
        listedElsewhere -> Slot.HELD
        occupant == null -> Slot.FREE
        occupant.source == ReleaseRadarRetention.SOURCE_YT || occupant.playId in earlier -> Slot.REPLACE
        else -> Slot.TAKEN
    }

    /** Second review of row 1215: a card with no answer (artist page or Apple failed, or Apple's cool-down) is asked again this soon. */
    const val NO_ANSWER_RECHECK_MS = 5 * 60 * 1000L

    /**
     * Third review of row 1215: the cards that take the short mark — no answer came for them: their artist page failed (not in
     * [pageAnswered]), Apple's lookup failed or was cooling down ([appleUnanswered]), or an album page failed and none proved it
     * ([albumUnanswered]). A card Apple answered WITHOUT (an id replaced at release, not sold here) is not one: asking sooner cannot help.
     */
    fun unansweredCards(
        looked: Set<String>,
        pageAnswered: Set<String>,
        appleUnanswered: Collection<String>,
        albumUnanswered: Collection<String>,
    ): Set<String> = (looked - pageAnswered) + appleUnanswered + albumUnanswered

    /**
     * Fourth review of row 1215 (rule 7): short marks in a row a card may take; a failure that repeats (a page that never parses, a
     * region block) then waits [RECHECK_MS] like an answered card. Counted in memory per process ([retriesSoon]).
     */
    const val MAX_SHORT_RETRIES = 3

    /** Whether the [streak]-th short mark in a row (1 = the first) is still a short one. */
    fun retriesSoon(streak: Int): Boolean = streak in 1..MAX_SHORT_RETRIES

    /**
     * Fifth review of row 1215: what a radar row of the card's release ([rowsOfKey]) is — the card's own release from its day − 1 on (a
     * store a day ahead), an OLDER release of that name before that (the single weeks before its album), or neither: a year-only
     * YouTube-fallback row (dated 1 January) proves nothing ([ReleaseRadarRetention.Held.UNKNOWN]).
     */
    private fun heldFor(card: UpcomingReleaseEntity, row: ReleaseRadarItem): ReleaseRadarRetention.Held =
        ReleaseRadarRetention.heldRelease(row, AppleReleases.dayOf(card))

    /**
     * The rows of the card's release: its key; or, for a card whose title carries a guest credit or a store suffix, a single or an EP
     * of the title without it ([AppleReleases.releasedOn]'s rule, one way only — sixth review: an album card «X» never takes the single
     * «X (feat. Y)» of its eve).
     */
    private fun rowsOfKey(card: UpcomingReleaseEntity, rows: Collection<ReleaseRadarItem>): List<ReleaseRadarItem> {
        val key = ReleaseRadarMatching.dedupeKey(card.artistName, card.title).takeIf { !it.startsWith("|") && !it.endsWith("|") }
        val bare = AppleReleases.creditFreeKey(card.artistName, card.title)
        return rows.filter { row ->
            val rowKey = ReleaseRadarMatching.dedupeKey(row.artist, row.title)
            row.playId.isNotBlank() && (
                (key != null && rowKey == key) ||
                    (bare != null && rowKey == bare && (row.type == ReleaseRadarMatching.TYPE_SINGLE || row.type == ReleaseRadarMatching.TYPE_EP))
                )
        }
    }

    /** Fifth review of row 1215: the album «Guardar al estrenarse» saves for [card] — only a row of its own release's days ([heldFor]). */
    fun presaveAlbumId(card: UpcomingReleaseEntity, rows: Collection<ReleaseRadarItem>): String? =
        rowsOfKey(card, rows).filter { heldFor(card, it) == ReleaseRadarRetention.Held.SAME }.maxByOrNull { it.releaseDate }?.playId

    /**
     * Fifth review of row 1215: the albums of the card's release that are an OLDER release of that name — dated before the card's own
     * day − 1, never a year-only row — never saved for it ([ReleaseRadarRetention.pickYouTubeAlbum]'s exclusions).
     */
    fun olderAlbumIds(card: UpcomingReleaseEntity, rows: Collection<ReleaseRadarItem>): Set<String> =
        rowsOfKey(card, rows).filter { heldFor(card, it) == ReleaseRadarRetention.Held.OLDER }.mapTo(HashSet()) { it.playId }

    /** The mark that makes [due] wait only [NO_ANSWER_RECHECK_MS] instead of [RECHECK_MS]. */
    fun shortMark(nowMs: Long): Long = nowMs - RECHECK_MS + NO_ANSWER_RECHECK_MS

    /** The candidates for the card's release on the artist page's own shelves (never «Aparece en»), each album once. */
    fun candidatesOnArtistPage(card: UpcomingReleaseEntity, sections: List<ArtistSection>, earlier: Set<String>): List<AlbumItem> {
        val day = AppleReleases.dayOf(card)
        return sections.filterNot { isArtistGuestSectionTitle(it.title) }
            .flatMap { it.items }
            .filterIsInstance<AlbumItem>()
            .filter { sameRelease(card.title, day, it, earlier) }
            .distinctBy { it.id }
    }
}
