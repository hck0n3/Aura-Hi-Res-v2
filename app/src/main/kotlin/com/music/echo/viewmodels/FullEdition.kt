package iad1tya.echo.music.viewmodels

import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.releaseradar.ReleaseRadarMatching
import iad1tya.echo.music.utils.CompletedDataStore
import iad1tya.echo.music.utils.iTunesDiscography
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import kotlin.math.ceil

/**
 * Row 1262 (owner 2026-12-14, beta 19, third report: «Lauren Daigle» still opens her 8-clip TikTok bundle; «El problema no solo pasa con
 * ese artista, así que quiero una solución general»). What the album page ([AlbumViewModel]) uses to open the full edition of a bundle
 * of clips or a cut edition, whatever screen opened it, without needing the artist's iTunes catalogue to prove it:
 * - the candidates, cheapest first ([nearHits]): the bundle's own «Otras versiones» (no search), then the album of its longest song (one
 *   song search); the album search of row 1222 only after them ([ArtistItemsViewModel.readEditionHits]);
 * - the rule that takes one ([accepts]): same release, his channel, real songs, more songs than the bundle, and the bundle's songs in it;
 * - the answer kept on the phone ([write], [restore]): an edition found opens at once on the next days; «none» is asked again after
 *   [RECHECK_MS];
 * - the diagnosis lines (`EDITION …`, ids and numbers only — AGENTS rule 4).
 */
object FullEdition {
    /** An album read for the look: its page's album (artists with their channels, year) and its songs ((seconds, title)). */
    data class Read(val album: AlbumItem, val songs: List<Pair<Int, String>>)

    /** A «none» kept on the phone is asked again after a day (owner: not frozen). */
    const val RECHECK_MS = 24 * 60 * 60_000L

    /** Review (H6): an edition found is asked again after a month — never kept for ever (YouTube may retire or change it). */
    const val FOUND_RECHECK_MS = 30 * RECHECK_MS

    /** Review (H1): the songs a cut edition has at least — a single or a two-song release is never one. */
    const val MIN_CUT_SONGS = 4

    /** Review (H3): the reads of each source, apart, per album and session — row 1222's album search keeps its own three. */
    const val VERSION_READS = 2
    const val SONG_READS = 1

    /** The median song a real album has at least, in seconds — the quality check's own ([ArtistItemsViewModel.qualityOf]). */
    private const val REAL_TRACK_S = 90

    /**
     * An edition with fewer than 60 % of the songs of its known iTunes floor ([floor], [isComplete]'s share): a cut upload. False with
     * no floor (nothing is read for it).
     */
    fun truncated(songCount: Int, floor: Int?): Boolean = floor != null && floor > 0 && songCount < ceil(floor * 0.6).toInt()

    /**
     * Review (H1): YouTube's page calls the release a Single or an EP ([headerType]: [ReleaseRadarMatching.youTubeHeaderType]) — never
     * a bundle of the album of its title nor a cut edition of it («Lover», the single, is not a cut «Lover»).
     */
    fun singleOrEp(headerType: String?): Boolean =
        headerType == ReleaseRadarMatching.TYPE_SINGLE || headerType == ReleaseRadarMatching.TYPE_EP

    /**
     * Review (H1): an edition may be a cut one only when YouTube's page types it ([typeText], as its header words it) and not as a
     * Single or an EP, with at least [MIN_CUT_SONGS] songs. Unknown type (the songs on the phone, before YouTube answers): no.
     */
    fun mayBeCut(typeText: String?, songCount: Int): Boolean =
        !typeText.isNullOrBlank() && !singleOrEp(ReleaseRadarMatching.youTubeHeaderType(typeText)) && songCount >= MIN_CUT_SONGS

    /**
     * [hit] may be [bundle]'s full edition: another album of the same release ([AlbumEditions.sameRelease]: title, liveness, version
     * words, year ±1 — a hit without a year is not rejected for it) and no instrumental one for a vocal album. Pure.
     */
    fun candidate(bundle: AlbumItem, hit: AlbumItem): Boolean =
        hit.browseId != bundle.browseId && AlbumEditions.sameRelease(bundle, hit, yearOptional = true) &&
            (isInstrumentalTitle(bundle.title) || !isInstrumentalTitle(hit.title))

    /**
     * Of a song search's [items], the albums (ids, at most two) of a song of [bundle]'s release that is not the bundle's: titled as the
     * bundle (no instrumental, remix or live album), at least [REAL_TRACK_S] long, credited to one of [channels] when it names a channel.
     */
    fun songAlbums(bundle: AlbumItem, items: List<YTItem>, channels: Set<String>): List<String> =
        items.filterIsInstance<SongItem>().filter { song ->
            val album = song.album ?: return@filter false
            album.id != bundle.browseId && (song.duration ?: 0) >= REAL_TRACK_S &&
                sameTitle(bundle.title, album.name) &&
                (song.artists.none { it.id != null } || song.artists.any { it.id in channels })
        }.map { it.album!!.id }.distinct().take(2)

    private fun sameTitle(bundle: String, other: String): Boolean {
        val title = iTunesDiscography.normalizeTitle(bundle)
        return title.isNotBlank() && iTunesDiscography.normalizeTitle(other) == title &&
            matchesLiveness(other, reconKey(bundle)) &&
            AlbumEditions.versionMarkers(other) == AlbumEditions.versionMarkers(bundle) &&
            (isInstrumentalTitle(bundle) || !isInstrumentalTitle(other))
    }

    /** The title of [songs]' longest song (the one a song search finds best); null when none is timed. */
    fun longestTrack(songs: List<Pair<Int, String>>): String? =
        songs.filter { it.first > 0 && it.second.isNotBlank() }.maxByOrNull { it.first }?.second

    /**
     * [read] is [bundle]'s full edition ([bundleSongs]: its songs, (seconds, title)) — without the artist's iTunes catalogue: another
     * album of the same release ([candidate]), credited to one of [channels] (his channel), a median song of at least [REAL_TRACK_S],
     * more songs than the bundle, at least 60 % of [floor] when it is known, and at least 80 % of the bundle's song titles in it.
     * Pure.
     */
    fun accepts(bundle: AlbumItem, bundleSongs: List<Pair<Int, String>>, channels: Set<String>, read: Read, floor: Int?): Boolean {
        if (!confirms(bundle, bundleSongs, channels, read)) return false
        val timed = read.songs.map { it.first }.filter { it > 0 }.sorted()
        if (timed.isEmpty() || timed[timed.size / 2] < REAL_TRACK_S) return false
        return !(floor != null && floor > 0 && truncated(read.songs.size, floor))
    }

    /**
     * Review (H2): [read] may stand for [bundle] at all — the same release by its own page (its real year: [candidate]), credited to one
     * of [channels], more songs than the bundle, and at least 80 % of the bundle's song titles in it (a «(Christmas Edition)» of the same
     * title and as many songs is another record). What row 1222's proven answer ([ArtistItemsViewModel.answerEdition]: the iTunes floor
     * and the song count only) must also pass — its candidates now include «Otras versiones», a song's album and hits without a year.
     */
    fun confirms(bundle: AlbumItem, bundleSongs: List<Pair<Int, String>>, channels: Set<String>, read: Read): Boolean {
        if (!candidate(bundle, read.album)) return false
        if (read.album.artists.orEmpty().none { it.id != null && it.id in channels }) return false
        if (read.songs.size <= bundleSongs.size) return false
        val own = read.songs.mapTo(HashSet()) { iTunesDiscography.normalizeTitle(it.second) }
        val wanted = bundleSongs.map { iTunesDiscography.normalizeTitle(it.second) }.filter { it.isNotBlank() }
        return wanted.isNotEmpty() && wanted.count { it in own } * 5 >= wanted.size * 4
    }

    /**
     * Review (H3, H7): the order «Otras versiones» are read in — the card titled exactly as [bundle] first (no «(Deluxe)», «(Clean)»…),
     * then the explicit one (row 486: explicit content is never hidden; [bundle]'s own flag is not known — `YouTube.album` sets none).
     */
    fun nearOrder(bundle: AlbumItem): Comparator<AlbumItem> =
        compareByDescending<AlbumItem> { it.title.trim().equals(bundle.title.trim(), ignoreCase = true) }.thenByDescending { it.explicit }

    /** What one look gathered, for its log line. */
    class Look(val albumId: String, val clip: Boolean, val songs: Int, val floor: Int?, val startedMs: Long) {
        /** Where each candidate came from (by browse id): `otherVersions`, `song` or `search`. */
        val sources = java.util.concurrent.ConcurrentHashMap<String, String>()

        /** A search the look needed was not answered: no definite «none». */
        @Volatile var unanswered = false

        /** Review: a candidate's read that had its turn failed (no network): no definite «none» — never a «none» kept a day for it. */
        @Volatile var unread = false
    }

    /** The near candidates ([nearHits]) and whether one is already the full edition (then no album search is made). */
    class Near(val hits: List<Pair<AlbumItem, AlbumQuality?>>, val found: Boolean)

    // The session's reads (by browse id) and song-search answers (by the bundle's id): a retry of the look costs nothing again.
    private val reads = java.util.concurrent.ConcurrentHashMap<String, Read>()
    private val songHits = java.util.concurrent.ConcurrentHashMap<String, List<String>>()
    private val budgets = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>()

    // Third review: the candidates whose read failed, per look's album ("album|candidate"), for the session — one of them a retry leaves
    // without a turn (the budget went to the next one) is still «not judged», never a «none».
    private val failedReads = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun readOf(browseId: String): Read? = reads[browseId]

    /**
     * Review: what the look asks YouTube — its song search, sent without the account (H4: not one of the user's searches, row 997),
     * and an album's page ([ArtistItemsViewModel.readEdition]). A test puts its simulated YouTube here.
     */
    internal var songSearch: suspend (String) -> List<YTItem>? =
        { query -> YouTube.search(query, YouTube.SearchFilter.FILTER_SONG, anonymous = true).getOrNull()?.items }
    internal var albumRead: suspend (String) -> Read? = { ArtistItemsViewModel.readEdition(it) }

    internal fun keep(browseId: String, read: Read): Read {
        if (reads.size >= 300) reads.clear()
        reads[browseId] = read
        return read
    }

    /**
     * The album reads one bundle's looks share for the session (its retries included), per source (review H3: three shelf variants
     * that fail no longer leave row 1222's search without reads): `search` (the album search), `otherVersions`, `song`.
     */
    fun budget(albumId: String, source: String = "search"): java.util.concurrent.atomic.AtomicInteger {
        if (budgets.size >= 300) budgets.clear()
        return budgets.getOrPut("$albumId|$source") { java.util.concurrent.atomic.AtomicInteger(0) }
    }

    /**
     * [browseId] read within [reads]' budget of [maxReads] ([ArtistItemsViewModel.readEdition]); a read that failed gives its turn back
     * and, unlike one the budget left out, tells [look] (review: a failed read is «not judged», never a «none») — third review: also
     * when a later look of the same album leaves it without a turn.
     */
    internal suspend fun read(browseId: String, reads: java.util.concurrent.atomic.AtomicInteger, maxReads: Int, look: Look? = null): Read? {
        readOf(browseId)?.let { return it }
        val failedKey = look?.let { "${it.albumId}|$browseId" }
        if (reads.incrementAndGet() > maxReads) {
            reads.decrementAndGet()
            if (failedKey != null && failedKey in failedReads) look?.unread = true
            return null
        }
        return albumRead(browseId).also {
            if (it == null) {
                reads.decrementAndGet()
                look?.unread = true
                if (failedKey != null) {
                    if (failedReads.size >= 300) failedReads.clear()
                    failedReads += failedKey
                }
            } else if (failedKey != null) {
                failedReads -= failedKey
            }
        }
    }

    /**
     * The cheapest candidates of [bundle] ([songs]: its songs), read: those of its own «Otras versiones» ([versions], no search, in
     * [nearOrder], one after another until one is its full edition, at most [VERSION_READS]) and, when none is, the albums of its
     * longest song (one song search, kept for the session, at most [SONG_READS] read). Only the candidates read are listed: one the
     * budget left unread is no «not judged» for ever; one whose read failed marks [look] ([Look.unread]). [floor]: its known iTunes floor,
     * if any.
     */
    internal suspend fun nearHits(
        bundle: AlbumItem,
        songs: List<Pair<Int, String>>,
        artistName: String,
        artistId: String,
        versions: List<AlbumItem>,
        floor: Int?,
        look: Look?,
    ): Near = coroutineScope {
        val channels = ArtistChannels.of(artistId) + artistId
        fun accepted(id: String) = readOf(id)?.let { accepts(bundle, songs, channels, it, floor) } == true
        val hits = ArrayList<Pair<AlbumItem, AlbumQuality?>>()
        val versionReads = budget(bundle.browseId, "otherVersions")
        for (hit in versions.filter { candidate(bundle, it) }.distinctBy { it.browseId }.sortedWith(nearOrder(bundle))) {
            look?.sources?.putIfAbsent(hit.browseId, "otherVersions")
            read(hit.browseId, versionReads, VERSION_READS, look) ?: continue
            hits += hit to ArtistItemsViewModel.knownAlbumQuality(hit.browseId)
            if (accepted(hit.browseId)) return@coroutineScope Near(hits, true)
        }
        val track = longestTrack(songs) ?: return@coroutineScope Near(hits, false)
        val songReads = budget(bundle.browseId, "song")
        val cached = songHits[bundle.browseId]
        // No read left for a song's album: its search is not sent (nothing it found could be judged).
        if (cached == null && songReads.get() >= SONG_READS) return@coroutineScope Near(hits, false)
        val ids = cached ?: songSearch("$artistName $track")
            ?.let { items -> songAlbums(bundle, items, channels).also { if (songHits.size >= 300) songHits.clear(); songHits[bundle.browseId] = it } }
        if (ids == null) look?.unanswered = true
        val known = hits.mapTo(HashSet()) { it.first.browseId }
        for (id in ids.orEmpty().filter { it !in known }) {
            look?.sources?.putIfAbsent(id, "song")
            val album = read(id, songReads, SONG_READS, look)?.album ?: continue
            hits += album to ArtistItemsViewModel.knownAlbumQuality(id)
            if (accepted(id)) return@coroutineScope Near(hits, true)
        }
        Near(hits, false)
    }

    /**
     * The look's answer: the edition [proven] by row 1222's rule (the iTunes floor) when its own page [confirms] it (review H2), else the
     * best of [hits] [accepts] takes (review H7: the explicit card, then the most songs; its read album, [read]); a definite «none» only
     * when every search answered ([unanswered]: not) and no candidate's read failed ([unread]: not — second review), and every hit was
     * judged or [proven] already said so; else asked again. Pure.
     */
    fun answer(
        proven: Result<AlbumItem?>,
        hits: Result<List<Pair<AlbumItem, AlbumQuality?>>>,
        bundle: AlbumItem,
        bundleSongs: List<Pair<Int, String>>,
        channels: Set<String>,
        floor: Int?,
        unanswered: Boolean,
        unread: Boolean,
        read: (String) -> Read?,
    ): Result<AlbumItem?> {
        val provenFound = proven.getOrNull()
        provenFound?.let { found ->
            read(found.browseId)?.takeIf { confirms(bundle, bundleSongs, channels, it) }?.let { return Result.success(edition(found, it)) }
        }
        // A proven edition its page does not confirm (or not read) is no answer yet — never opened on the floor alone.
        val notJudged = Result.failure<AlbumItem?>(IllegalStateException("not judged"))
        val list = hits.getOrElse { return if (provenFound != null) notJudged else proven }
        list.mapNotNull { (hit, _) -> read(hit.browseId)?.takeIf { accepts(bundle, bundleSongs, channels, it, floor) }?.let { hit to it } }
            .maxWithOrNull(compareBy<Pair<AlbumItem, Read>>({ it.first.explicit || it.second.album.explicit }, { it.second.songs.size }))
            ?.let { (hit, it) -> return Result.success(edition(hit, it)) }
        if (unanswered) return Result.failure(IllegalStateException("song search not answered"))
        // Review: a candidate whose read failed is not listed — without this, «every hit read» would hold over what is left.
        if (unread) return notJudged
        val provenNone = proven.isSuccess && provenFound == null
        val allRead = list.all { (hit, _) -> read(hit.browseId) != null } && (provenFound == null || read(provenFound.browseId) != null)
        if (provenNone || allRead) return Result.success<AlbumItem?>(null)
        return if (provenFound != null) notJudged else proven
    }

    /** The edition as its own page gives it, with the card's explicit mark (`YouTube.album` sets none). */
    private fun edition(card: AlbumItem, read: Read): AlbumItem =
        read.album.copy(explicit = read.album.explicit || card.explicit)

    // ── The answer kept on the phone, per bundle ([CompletedDataStore], the app's cache; nothing of the user's). ──

    @Serializable
    private data class Kept(val v: Int, val album: String, val at: Long, val found: AlbumItem? = null)

    private const val VERSION = 1
    private val json = Json { ignoreUnknownKeys = true }

    fun fileName(albumId: String): String = "edition~$albumId"

    /** [albumId]'s answer as kept: [found] (null = none) read at [at] (wall clock, ms). */
    fun encode(albumId: String, found: AlbumItem?, at: Long): String = json.encodeToString(Kept.serializer(), Kept(VERSION, albumId, at, found))

    /**
     * What the phone says about [albumId] at [nowMs]: the edition kept while it is younger than [FOUND_RECHECK_MS], or «none» (`null`
     * in the pair) while it is younger than [RECHECK_MS]; null when there is nothing to use (no entry, another version, one to ask
     * again). Pure.
     */
    fun decode(albumId: String, text: String, nowMs: Long): Pair<AlbumItem?, Long>? {
        val kept = runCatching { json.decodeFromString(Kept.serializer(), text) }.getOrNull() ?: return null
        if (kept.v != VERSION || kept.album != albumId) return null
        if (kept.found != null) return if (nowMs - kept.at in 0 until FOUND_RECHECK_MS) kept.found to kept.at else null
        return if (nowMs - kept.at in 0 until RECHECK_MS) null to kept.at else null
    }

    fun write(disk: CompletedDataStore, albumId: String, found: AlbumItem?, nowMs: Long) {
        disk.write(fileName(albumId), encode(albumId, found, nowMs))
    }

    /**
     * Before [albumId]'s page reads anything: an edition the phone keeps for it opens at once ([AlbumEditions.restore]), and a recent
     * «none» counts as answered until [RECHECK_MS] after it ([AlbumEditions.noteAnswered]). File I/O.
     */
    fun restore(disk: CompletedDataStore, albumId: String, nowMs: Long, nowElapsedMs: Long) {
        val text = disk.read(fileName(albumId)) ?: return
        val (found, at) = decode(albumId, text, nowMs) ?: return
        if (found != null) {
            AlbumEditions.restore(albumId, found)
            Timber.i("EDITION kept album=%s answer=found:%s", albumId, found.browseId)
        } else {
            AlbumEditions.noteAnswered(albumId, nowElapsedMs - (nowMs - at))
            Timber.i("%s", skipLine(albumId, "kept_none"))
        }
    }

    // ── Diagnosis (app.log, shared by the user): ids and numbers only. ──

    /** The look's line: `EDITION look album=… clip=… songs=… floor=… hits=… candidates=… source=… answer=… elapsedMs=… within=…`. */
    fun lookLine(look: Look, hits: Int, candidates: Int, answer: Result<AlbumItem?>?, nowMs: Long, within: Boolean): String {
        val found = answer?.getOrNull()
        val said = when {
            answer == null -> "fail:cut"
            found != null -> "found:${found.browseId}"
            answer.isSuccess -> "none"
            else -> "fail:" + reasonOf(answer.exceptionOrNull()?.message)
        }
        val source = found?.let { look.sources[it.browseId] ?: "search" } ?: "-"
        return "EDITION look album=${look.albumId} clip=${look.clip} songs=${look.songs} floor=${look.floor ?: "-"} hits=$hits " +
            "candidates=$candidates source=$source answer=$said elapsedMs=${nowMs - look.startedMs} within=$within"
    }

    private fun reasonOf(message: String?): String = when (message) {
        "no proven floor yet" -> "no_floor"
        "search not answered" -> "search"
        "not judged" -> "not_judged"
        "song search not answered" -> "song_search"
        else -> "error"
    }

    fun skipLine(albumId: String, reason: String): String = "EDITION skip album=$albumId reason=$reason"
}
