package iad1tya.echo.music.playback

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.music.innertube.YouTube
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.extensions.SilentHandler
import iad1tya.echo.music.extensions.currentMetadata
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.MusicService.Companion.TAG
import iad1tya.echo.music.playback.queues.filterExplicit
import iad1tya.echo.music.playback.queues.filterNonMusicForAutoQueue
import iad1tya.echo.music.playback.queues.filterVideoSongs
import iad1tya.echo.music.reco.ArtistLanguageMemory
import iad1tya.echo.music.reco.ArtistStyleMemory
import iad1tya.echo.music.reco.ArtistTagStyles
import iad1tya.echo.music.reco.ContextLane
import iad1tya.echo.music.reco.ContextProfile
import iad1tya.echo.music.reco.GenreCache
import iad1tya.echo.music.reco.GenreLane
import iad1tya.echo.music.reco.MusicStyle
import iad1tya.echo.music.reco.StyleContinuity
import iad1tya.echo.music.reco.TitleLanguage
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.utils.isLocalMediaId
import iad1tya.echo.music.utils.privacySafeSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Fila 354 — the EXACT-STYLE gate of the smart queue (rules in [StyleContinuity], vocabulary in [MusicStyle],
 * learned artist styles in [ArtistStyleMemory]).
 *
 * 🔴 Dueño (2026-10-08): *"estaba escuchando una cumbia cristiana y cuando terminó la cola inteligente continuó
 * con salsa y merengue… no solo me refiero al ámbito cristiano… repara todo eso en general de los géneros"*.
 *
 * Runs LAST on every automatic continuation, after the lane/profile/language passes that already existed
 * (they stay as they were): the first radio batch and every re-seed ([startRadioSeamlessly]'s appendSeed),
 * each radio page ([MusicService.maybeLoadMoreQueuePages]) and the tapped song's own list (playQueue). It
 * never runs on the user's own lists, on a mood, or after an autoplay chip (an explicit choice of direction).
 */
internal class ExactStyleState(private val currentGeneration: () -> Int = { 0 }) {
    /** The queue generation this state belongs to, taken by [resetForNewQueue] from the queue that starts. */
    @Volatile var generation = 0
        private set

    /** Runs [write] for a caller of this queue (or a newer one); a call still working for a queue the user left writes nothing. */
    fun <T> writeFor(generation: Int, write: () -> T): T? = synchronized(this) { if (generation >= this.generation) write() else null }

    /** An autoplay chip is an explicit steer: the gate stands down until a new queue starts. */
    @Volatile var chipSteered = false

    /** Where the style fill is in its playlists and song search ([styleFillPage]). */
    val styleFill = FillCursor()

    /** Owner 2026-12-02 — the same for the continuation search ([continuationSearchPage]), so the two never reset each other. */
    val continuationFill = FillCursor()

    /** Track ids already counted in [ArtistStyleMemory] this process, so one track never counts twice. */
    val learnedIds: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    /** Same for [ArtistLanguageMemory] (row 459). */
    val learnedLangIds: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    // Row 459 — songs of the context's own artists and their neighbourhood, fetched in a BOUNDED number of artist
    // pages per queue ([LANE_FILL_REQUEST_BUDGET]) and drawn from one batch after another.
    val laneFillPool = ConcurrentLinkedQueue<MediaItem>()
    val laneFillFetched: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    @Volatile var laneFillRequests = 0

    // Fila 356, punto 3 — what the user skipped quickly in THIS queue, and what the gate let through.
    val gatedIds: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    // Row 555 — HOW each song got in («t2/own» = admitted at step 2 on the strength of its own artist), and the target it was judged
    // against. Kept so that when the owner dislikes a song that drifted out of the queue's style, the log says why the gate let it in
    // (no title, no artist: ids and counters only).
    val admissions: ConcurrentHashMap<String, String> = ConcurrentHashMap()
    @Volatile var lastTarget = ""

    /** Row 580 — the families that led this queue when its context named no style; fixed by the first batch (see ContextLane.lockedConsensus). */
    @Volatile var lockedFamilies: Set<String>? = null

    /** Row 599 — the styles that led this queue once they were known; fixed until the user starts another queue (see ContextLane.stableStyles). */
    @Volatile var lockedStyles: Set<String>? = null

    /** Owner 2026-12-02 — the context's era, fixed once decided ([eraDecided]; null era = the context spans too many years). */
    @Volatile var lockedEra: iad1tya.echo.music.playlistimport.MusicRequestEra.Range? = null
    @Volatile var eraDecided = false

    /** Owner 2026-12-02 — once this queue showed Christian evidence, it is never treated as secular again. */
    @Volatile var faithSeen = false

    /**
     * Owner 2026-12-16 (Elvis Crespo → música cristiana, row 309) — the faith the gate found for this queue's seed: true Christian,
     * false known secular, null unknown (row 999: unknown is never secular). The taste order reads it ([faithMismatchIds]).
     */
    @Volatile var seedFaith: Boolean? = null

    /** Owner 2026-12-21 (100 songs) — this queue's deeper style search ([iad1tya.echo.music.reco.StyleHold]) came back empty once. */
    @Volatile var styleHoldSpent = false

    /** Row 1723 follow-up — the engine's last batch was judged without the style this queue was held to (relaxation level 2). */
    @Volatile var styleLetGo = false

    /** Row 1723 follow-up — the songs of that batch outside the held style (null = the gate stood down: every song). */
    @Volatile var styleLetGoIds: Set<String>? = null

    /** Owner 2026-12-02 — a last source (continuation search, YouTube autoplay) fed this queue: its radio sources are spent. */
    @Volatile var fallbackLanded = false

    /**
     * Owner 2026-12-20 (log: reggaetón cristiano → secular) — a one-song queue whose seed's faith nothing knows: the first batch whose
     * artists' faith is known enough decides it once ([startFaithDecided]); true = it was mostly proven Christian, so the queue holds
     * the Christian lane from then on. Never secular (row 999: an unknown seed is never secular).
     */
    @Volatile var startFaith: Boolean? = null
    @Volatile var startFaithDecided = false

    /** The distinct artists this queue's batches brought while [startFaith] was undecided (artist key → name), judged when deciding. */
    val startFaithArtists = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Bumped each time [startFaith] is undone, so a batch that read it before does not bring the faith back. */
    @Volatile var startFaithUndos = 0

    /** Owner 2026-12-20 — «Cambiar la cola a …» presses: a batch judged before one is never appended after it. */
    @Volatile var faithRebuilds = 0

    /** Owner 2026-12-20 — this queue's faith was chosen with «Cambiar la cola a …»: the start's own artists prove no faith any more. */
    @Volatile var faithRebuilt = false

    /** The genre families the last batch's lane fenced with (the context's, or the consensus): what a search falls back on. */
    @Volatile var laneFamilies: Set<String> = emptySet()

    /** The filter level the continuation search last landed at (0 = every filter, 1 = without the «already served after this list» memory). */
    @Volatile var continuationLevel = 0

    /** Row 999 — the seed artist's own page was looked at in this queue ([iad1tya.echo.music.reco.SeedArtistStudy]). */
    val seedStudied = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Row 999 (review M5) — that reading, in the background: a slow answer is still kept for the next batches and queues. */
    @Volatile var seedStudy: kotlinx.coroutines.Job? = null

    /** Row 999 (second review M-a) — a batch already waited for that reading in this queue: no other batch waits for it. */
    val seedStudyAwaited = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Row 1725 — the seed had no channel id and that was logged once in this queue (the study is still tried by later batches). */
    val seedStudyNoIdLogged = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Owner 2026-12-16 (row 309) — the seed artist's failed genre lookup: 0 not seen, 1 seen by a batch, 2 asked again. */
    val seedGenreRetry = java.util.concurrent.atomic.AtomicInteger(0)

    /** Row 999 (review D1) — the words of the chip the user chose, for the faith-keeping rescue search. */
    @Volatile var chipTitle: String? = null

    /** Row 999 (second review D-1) — what kind of chip that is: «Relacionado», an artist or a mix ([AutoplayChip.Kind]). */
    @Volatile var chipKind: AutoplayChip.Kind? = null

    /** Row 999 — that page (browse id → page), so the lane fill does not ask for it a second time. */
    @Volatile var seedArtistPage: Pair<String, com.music.innertube.pages.ArtistPage>? = null

    /** Row 2191: the songs of the singer he chose that this queue plays first ([landSeedArtistSongs]). Main thread. */
    val seedArtistSongIds = HashSet<String>()
    val skippedArtists: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    val skippedStyles: ConcurrentHashMap<String, Int> = ConcurrentHashMap()
    val confirmedStyles: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    /** Row 1672 — the songs skipped early one right after another in this queue ([iad1tya.echo.music.reco.SkipRunStyle.next]). Never logged. */
    @Volatile var skipRun: List<iad1tya.echo.music.models.MediaMetadata> = emptyList()

    /** Row 1672 — the styles two early skips in a row put out for the rest of this queue ([excludeSkipRunStyle]). */
    val skipRunStyles: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    /**
     * Row 1410 — the songs that played in this queue outside its own context, oldest first, with whether each played to its natural
     * end (kept) or was skipped, and whether the user chose it (row 1414: not a song the smart queue added): the session's clusters
     * and its re-seeds come from them ([iad1tya.echo.music.reco.SessionStyle]). In memory only, at most
     * [iad1tya.echo.music.reco.SessionStyle.RECENT_PLAYS]; never logged.
     */
    val recentPlays = ConcurrentLinkedQueue<Triple<iad1tya.echo.music.models.MediaMetadata, Boolean, Boolean>>()

    /** Row 1410 — the ids of the kept songs that fit the session, newest first: what a re-seed of a one-song queue grows from. */
    @Volatile var keptSeeds: List<String> = emptyList()

    /** Row 1410 — the artists (keys) whose sub-genre this queue already asked MusicBrainz for ([STYLE_LOOKUPS_PER_QUEUE] at most). */
    val styleLookupsAsked: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())
    @Volatile var currentItem: iad1tya.echo.music.models.MediaMetadata? = null
    @Volatile var currentItemStartedAt = 0L

    /** Artists skipped within seconds in THIS queue, any song (not only the gated ones): the ordering demotes them. */
    val quickSkips = iad1tya.echo.music.reco.SessionSkipMemory()

    // Fila 356, punto 4 — what the queue shows ("Siguiendo: Cumbia · cristiana") and the user's correction.
    @Volatile var override: StyleContinuity.Override? = null
    val follow = MutableStateFlow<StyleContinuity.Follow?>(null)

    /**
     * Row 2135 — what is recognised of the music playing while [follow] is still null: a list or album is only judged when its end is
     * near, and until then the queue showed nothing to see or correct. For the queue screen alone; no batch reads it.
     */
    val followPreview = MutableStateFlow<StyleContinuity.Follow?>(null)

    /** Owner 2026-12-17 («No es cristiana» / «Es cristiana»): the user's correction of this queue's faith; null = as detected. */
    @Volatile var faithOverride: Boolean? = null

    /** A new queue (tap, list, external queue) starts with a clean slate. Main thread. */
    fun resetForNewQueue() {
        synchronized(this) { generation = currentGeneration() }
        chipSteered = false
        override = null
        faithOverride = null
        follow.value = null
        followPreview.value = null
        gatedIds.clear()
        admissions.clear()
        lastTarget = ""
        lockedFamilies = null
        lockedStyles = null
        lockedEra = null
        eraDecided = false
        faithSeen = false
        seedFaith = null
        fallbackLanded = false
        styleHoldSpent = false
        faithRebuilt = false
        startFaith = null
        startFaithDecided = false
        startFaithArtists.clear()
        startFaithUndos = 0
        laneFamilies = emptySet()
        continuationLevel = 0
        seedStudied.set(false)
        seedStudy = null
        seedStudyAwaited.set(false)
        seedStudyNoIdLogged.set(false)
        seedGenreRetry.set(0)
        seedArtistPage = null
        seedArtistSongIds.clear()
        chipTitle = null
        chipKind = null
        continuationFill.reset()
        skippedArtists.clear()
        skippedStyles.clear()
        confirmedStyles.clear()
        skipRun = emptyList()
        skipRunStyles.clear()
        recentPlays.clear()
        keptSeeds = emptyList()
        styleLookupsAsked.clear()
        quickSkips.clear()
        laneFillPool.clear()
        laneFillFetched.clear()
        laneFillRequests = 0
    }
}

private const val LEARNED_IDS_CAP = 20_000
private const val GATED_IDS_CAP = 5_000
private const val FILL_PAGES_PER_CALL = 2

/** Row 2135 — how many songs of the queue say what is playing, and how many unknown artists the queue screen asks about at most. */
private const val PREVIEW_SONGS = 60
private const val PREVIEW_LOOKUPS = 3

/** Row 2134 — the singers of a Christian search's page looked up before it is judged (one [GenreCache.enrich] call holds as many). */
private const val FOUND_FAITH_LOOKUPS = 15

/** Row 2134 — a judged batch is looked for in the queue this often, this many times (a reserve waits up to a minute for a crossfade). */
private const val BATCH_LANDS_MS = 3_000L
private const val BATCH_LANDS_CHECKS = 22

/** Row 2134 — iTunes' budget opens again after this long. */
private const val ITUNES_WINDOW_MS = 61_000L

// Row 1410: the sub-genre lookups of a queue's candidates (MusicBrainz, one request per second, cached per artist).
private const val STYLE_LOOKUPS_PER_QUEUE = iad1tya.echo.music.reco.SessionStyle.STYLE_LOOKUPS_PER_QUEUE

/**
 * Row 459 — the artist-page budget of the lane fill (the context's own artists and the artists YouTube lists next
 * to them). Per queue and per call, so a long session can never turn the gate into a request loop (AGENTS rule 7).
 */
private const val LANE_FILL_REQUEST_BUDGET = 6
private const val LANE_FILL_REQUESTS_PER_CALL = 3
private const val LANE_FILL_SEED_ARTISTS = 2

/** Row 1725 — the Christian artists this queue played to the end that a Christian lane's fill also asks for. */
internal const val CHRISTIAN_FILL_SEEDS = 2
private const val LANE_FILL_RELATED_ARTISTS = 2
private const val LANE_FILL_SONGS_PER_ARTIST = 6
private const val LANE_FILL_TAKE = 14

/** Row 435: the longest the continuation gate waits for album years before judging a batch (bounded; the rest is unknown). */
private const val ERA_PREFETCH_MS = 3_500L

// Owner 2026-12-02 («también debe evaluar … año»): the years of the context's albums, read once and cached, set the queue's era.
internal const val CONTEXT_ERA_MIN_KNOWN = 3
private const val CONTEXT_ERA_MAX_SPREAD = 20
private const val CONTEXT_ERA_MARGIN = 8
private const val CONTEXT_ERA_ALBUMS = 16

// The era only leads when this many same-era, style-proven songs are in the batch — enough for a batch of their own — so it
// trims the excess and never shrinks a batch the radio could not fill with the right years.
private const val ERA_MIN_IN_ERA = 8

// A reissue's year is the reissue's, not the song's: «Thriller 25 Super Deluxe Edition» is 2008.
private val REISSUE_WORDS = listOf(
    "remaster", "deluxe", "edition", "edicion", "edición", "anniversary", "aniversario", "expanded", "reissue", "reedicion", "reedición",
)

/** The album year of a song, when it says when the SONG is from: compilations (MusicRequestEra) and reissues say nothing. */
internal fun songEraYear(albumTitle: String?, year: Int?): Int? {
    val lower = albumTitle.orEmpty().lowercase()
    return if (REISSUE_WORDS.any { it in lower }) null else year
}

/**
 * The era RANKS (review: genre comes first, and a song a few years off must not lose to one whose style is unknown): a song
 * outside the era steps down one place (0 → 1, 1 → 2), and a style-unproven one goes to the catch-all step, which
 * [ContextLane.choose] only reaches when nothing better is left. The caller applies it only when the batch holds at least
 * [ERA_MIN_IN_ERA] same-era, style-proven songs.
 */
internal fun eraTier(tier: Int?, outside: Boolean): Int? = when {
    tier == null || !outside -> tier
    tier <= 1 -> tier + 1
    else -> ContextLane.MAX_TIER
}

/**
 * The years a regular smart queue keeps to: the context's known album years, the outer tenth trimmed on each side, widened by
 * [CONTEXT_ERA_MARGIN]. Null when too few years are known ([minKnown]) or the context itself spans more than
 * [CONTEXT_ERA_MAX_SPREAD] years (a playlist of every decade has no era to keep).
 */
internal fun contextEraOf(years: List<Int>, minKnown: Int): iad1tya.echo.music.playlistimport.MusicRequestEra.Range? {
    if (years.isEmpty() || years.size < minKnown) return null
    val sorted = years.sorted()
    val trim = sorted.size / 10
    val core = sorted.subList(trim, sorted.size - trim)
    if (core.last() - core.first() > CONTEXT_ERA_MAX_SPREAD) return null
    return iad1tya.echo.music.playlistimport.MusicRequestEra.Range(core.first() - CONTEXT_ERA_MARGIN, core.last() + CONTEXT_ERA_MARGIN)
}

/** A user skip within this time of a song's start says "this does not fit". */
private const val QUICK_SKIP_MS = 30_000L

/** A style skipped this many times (and never listened through) in a queue is out for that queue. */
private const val STYLE_SKIPS_TO_REJECT = 2

/** Review D2: a list is secular only when at least this many of its songs have a KNOWN faith (and most of those are secular). */
private const val SEED_FAITH_MIN_KNOWN = 3

/**
 * Row 999 (owner 2026-12-06): what SAYS a track is secular — its artist's iTunes [genre] is known and is not a Christian one, or
 * the stored Last.fm [christianTag] said not Christian — and nothing says it is Christian ([christianEvidence]). Nothing known is
 * unknown, not secular. Pure; shared by the smart queue and the playlist suggestions ([iad1tya.echo.music.reco.SuggestionFit]).
 */
internal fun knownSecularFaith(christianEvidence: Boolean, christianTag: Boolean?, genre: String?): Boolean {
    if (christianEvidence) return false
    if (christianTag == false) return true
    if (genre == null) return false
    return !GenreLane.isChristianGenre(genre) && GenreLane.styleFamily(genre) != GenreLane.STYLE_WORSHIP
}

/** Review D2: a list of songs is secular only by the songs whose faith is KNOWN, with at least a few of them, most secular. Pure. */
internal fun faithKnownSecular(secular: Int, christian: Int): Boolean {
    val knownFaith = secular + christian
    return knownFaith >= SEED_FAITH_MIN_KNOWN && secular * 2 > knownFaith
}

/** Owner 2026-12-20 (log: reggaetón cristiano → secular): [faithKnownSecular]'s mirror, for the first batch of a seed of unknown faith. */
internal fun faithKnownChristian(christian: Int, secular: Int): Boolean = faithKnownSecular(christian, secular)

// Row 527: how much of the batch's head is read for a family when the context names none, and how clear the lead must be.
private const val CONSENSUS_WINDOW = 15
private const val CONSENSUS_MIN_KNOWN = 4
private const val CONSENSUS_SHARE = 0.6

private class TrackText(
    val id: String?, val primary: String?, val artists: List<String>, val text: String, val title: String? = null, val album: String? = null,
)

private val ARTIST_SPLIT = Regex(",|;| & | feat\\.? | ft\\.? | x | con | y ", RegexOption.IGNORE_CASE)

private fun primaryOf(byline: String?): String? =
    byline?.split(ARTIST_SPLIT)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

private fun MediaItem.trackText(): TrackText {
    val m = metadata
    val title = m?.title ?: mediaMetadata.title?.toString()
    val album = m?.album?.title ?: mediaMetadata.albumTitle?.toString()
    val artists = m?.artists?.map { it.name }?.filter { it.isNotBlank() }
        ?: listOfNotNull(mediaMetadata.artist?.toString()?.takeIf { it.isNotBlank() })
    val primary = m?.artists?.firstOrNull()?.name ?: primaryOf(mediaMetadata.artist?.toString())
    return TrackText(mediaId, primary, artists, listOfNotNull(title, album).joinToString(" "), title, album)
}

private fun iad1tya.echo.music.models.MediaMetadata.trackText(): TrackText =
    TrackText(id, artists.firstOrNull()?.name, artists.map { it.name }, listOfNotNull(title, album?.title).joinToString(" "), title, album?.title)

/**
 * Row 2134 — the exact styles a finished list is followed by, as the gate reads them (the ones this queue is already held to, else its
 * songs' own), for the coarse family filter that runs before it. Stored data only.
 */
internal suspend fun MusicService.exactStylesOf(pool: List<iad1tya.echo.music.models.MediaMetadata>): Set<String>? = withContext(Dispatchers.IO) {
    exactStyle.lockedStyles?.takeIf { it.isNotEmpty() }?.let { return@withContext it }
    val service = this@exactStylesOf
    val genres = runCatching { GenreCache.snapshot(service) }.getOrDefault(emptyMap())
    val tags = runCatching { ArtistTagStyles.snapshot(service) }.getOrDefault(emptyMap())
    val memory = runCatching { ArtistStyleMemory.snapshot(service) }.getOrDefault(emptyMap())
    val tagStyles = runCatching { iad1tya.echo.music.reco.ListenBrainzSimilar.styleSnapshot(service) }.getOrDefault(emptyMap())
    val styles = pool.map { m ->
        val t = m.trackText()
        val key = ArtistStyleMemory.key(t.primary)
        val learned = key?.let { tags[it] } ?: ArtistStyleMemory.styleOf(memory, t.primary) ?: key?.let { tagStyles[it] }
        StyleContinuity.trackStyle(t.text, learned, GenreLane.lookupGenre(genres, t.primary))
    }
    StyleContinuity.collectionStyles(styles, MusicStyle.fromText(radioSeedStyleTitle())) ?: ContextLane.fewKnownStyles(styles)
}

/**
 * Owner 2026-12-16 (Elvis Crespo → música cristiana, row 309): the ids of [items] whose faith is PROVEN opposite to this queue's seed
 * ([ExactStyleState.seedFaith]) — a proven-Christian song (iTunes genre, stored tags, the seed study; never a name or a title word,
 * row 41) when the seed is known secular, a known-secular one when the seed is Christian. The taste order gives them no lift; nothing
 * is dropped here. Empty while the seed's faith is unknown (row 999). Three stored snapshots per batch, no network.
 */
internal suspend fun MusicService.faithMismatchIds(items: List<MediaItem>): Set<String> {
    val seedChristian = exactStyle.seedFaith ?: return emptySet()
    if (items.isEmpty()) return emptySet()
    val service = this
    return withContext(Dispatchers.IO) {
        val genres = runCatching { GenreCache.snapshot(service) }.getOrDefault(emptyMap())
        val tags = runCatching { ArtistTagStyles.christianSnapshot(service) }.getOrDefault(emptyMap())
        // Owner 2026-12-17: every stored source votes on the artist ([iad1tya.echo.music.reco.ArtistFaith]); a conflict proves nothing.
        val sources = iad1tya.echo.music.reco.ArtistFaith.stored(service, genres)
        items.mapNotNullTo(HashSet<String>()) { mi ->
            val t = mi.trackText()
            val faith = iad1tya.echo.music.reco.ArtistFaith.of(sources, tags, t.primary)
            val proven = faith == true
            // Known secular as the gate's knownSecular: the artist is voted secular and the song's own words say nothing Christian.
            val mismatch = if (seedChristian) {
                faith == false && GenreLane.laneOf(t.text) != GenreLane.CHRISTIAN
            } else {
                proven
            }
            mi.mediaId.takeIf { mismatch }
        }
    }
}

/** How far a fill has gone through one query's people-made playlists and then its song search. */
internal class FillCursor {
    // Song-search cursor (the last resort of the style fill).
    @Volatile var searchQuery: String? = null
    @Volatile var searchContinuation: String? = null

    // Fila 356, punto 2 — playlists people made of the style ("Cumbias cristianas"…), used one after another.
    @Volatile var playlistQuery: String? = null
    @Volatile var playlistIds: List<String> = emptyList()
    @Volatile var playlistCursor = 0

    /** Row 2194: whether any list named the style of [playlistQuery]; then a loose song of the search proves nothing by itself. */
    @Volatile var playlistsFound = false

    /** Row 2194: the styles each singer of the lists read says in its own titles ([StyleContinuity.saidStyles]). */
    @Volatile var said: Map<String, Map<String, Set<String>>> = emptyMap()

    /** Row 2194: the songs of the lists read that no page has given yet; they come before the song search, which proves nothing. */
    @Volatile var unread: List<List<SongItem>> = emptyList()

    /** Row 2194: the ids of the songs given from a list that names [playlistQuery]. */
    @Volatile var listed: Set<String> = emptySet()

    fun reset() {
        searchQuery = null
        searchContinuation = null
        playlistQuery = null
        playlistIds = emptyList()
        playlistCursor = 0
        playlistsFound = false
        said = emptyMap()
        unread = emptyList()
        listed = emptySet()
    }
}

/** One judged candidate: the style verdict and everything the lane ([ContextLane]) needs to rank it. */
private class Judged(val verdict: StyleContinuity.Verdict, val candidate: ContextLane.Candidate)

/**
 * The queue's title for the readers that take a STYLE from its words: none for a request that rules styles out («… sin reggaetón»), whose
 * title names what is not wanted. The request's own words say so too (its queue keeps its id and its text as its title; its target is
 * only kept in memory). Any other list's name is read as it is: «mix sin pausa de cumbias» rules nothing out.
 */
internal fun MusicService.radioSeedStyleTitle(): String? =
    radioSeedTitle?.takeIf {
        iad1tya.echo.music.reco.RequestStyleTargets.get(radioOriginContextId)?.excluded.isNullOrEmpty() &&
            (!iad1tya.echo.music.reco.QuickSkipLog.isMusicRequestContext(radioOriginContextId) ||
                runCatching { iad1tya.echo.music.playlistimport.MusicRequestIntent.parse(it).excludedStyles.isEmpty() }.getOrDefault(true))
    }

/**
 * Whether the queue's title names the Christian lane; for a request that rules a style or the faith itself out («… sin gospel», «… sin
 * música cristiana»), by what is left of it.
 */
internal fun MusicService.radioSeedTitleIsChristian(): Boolean {
    val title = radioSeedTitle ?: return false
    val intent = if (!iad1tya.echo.music.reco.QuickSkipLog.isMusicRequestContext(radioOriginContextId)) {
        null
    } else {
        runCatching { iad1tya.echo.music.playlistimport.MusicRequestIntent.parse(title) }.getOrNull()
    }
    // Owner 2026-12-21: «canciones de Jesús Navarro» — the name is the artist, not the faith; the songs' own evidence still counts.
    if (intent?.faithFromName == true) return false
    return if (intent == null || (intent.excludedStyles.isEmpty() && intent.excludedTerms.none { GenreLane.laneOf(it) == GenreLane.CHRISTIAN })) {
        // Owner 2026-12-21: a typed request for the faith in words a song title does not prove («himnos antiguos», «música de adoración»,
        // «música para orar») keeps its queue Christian too.
        iad1tya.echo.music.reco.SeedArtistStudy.ownWordsChristian(title) || intent?.christian == true
    } else {
        intent.christian
    }
}

/**
 * Filters [items] to the continuation's exact style and language. [anchor] is the song the continuation
 * comes from (single-song case); [collection] says the continuation is a finished album/playlist's
 * ([MusicService.radioSeedPool]), whose styles then rule. With [allowSearch], when fewer than [minMatches]
 * candidates are confirmed in style, the style itself is fetched — first from playlists people made of it,
 * then from a song search ("cumbia cristiana", "corridos", "rock en español"…) — and those songs join the batch.
 *
 * An artist's style comes, in this order, from the Last.fm tags stored before 2026-12-04 ([ArtistTagStyles], fila 356;
 * nothing is looked up any more), what the app learned from its titles ([ArtistStyleMemory]) and a concrete iTunes genre.
 *
 * Row 459 (owner 2026-10-20: *«rap cristiano en español → reggaetón → hip hop en inglés»*): the verdicts are now
 * ranked by the context's LANE ([ContextLane]) — language is a gate (strong evidence of another language never
 * plays, unless the context itself mixes them), the genre family is a gate when the concrete style is unknown,
 * and the unknowns are admitted in small steps (same language and faith first) instead of all at once. When the
 * exact steps are short, the context's own artists and their neighbourhood are fetched ([laneFillPage]) BEFORE the
 * weaker steps are accepted. [languageOnly] is the engine's last relaxation: the exact style stands down, the
 * genre family, the language and the faith (Christian or secular) still hold.
 *
 * Returns null when the gate does not apply (setting off, chip steer, "any style" with no language, nothing
 * known about the target) — the caller keeps its list exactly as before. An empty list means nothing fits:
 * the caller tries its next source rather than playing another style.
 */
internal suspend fun MusicService.exactStyleFilter(
    items: List<MediaItem>,
    anchor: iad1tya.echo.music.models.MediaMetadata?,
    collection: Boolean,
    site: String,
    minMatches: Int,
    allowSearch: Boolean,
    languageOnly: Boolean = false,
    // The caller is a strict smart-queue one: what its no-repeat drops afterwards does not count (row 655). The searching
    // callers are; the artist radio's pages are strict without searching (owner-approved «Radio de artista mejorada»).
    excludeHeard: Boolean = allowSearch,
    // Row 999: the batch comes from a Home mood the user chose (an autoplay chip is read from [ExactStyleState.chipSteered]).
    moodChosen: Boolean = false,
    // The queue generation the caller captured: the gate writes this queue's state only while it is still that queue's.
    generation: Int,
): List<MediaItem>? = withContext(Dispatchers.IO) {
    if (!keepGenreLaneHint) return@withContext null
    val service = this@exactStyleFilter
    val st = exactStyle
    // Row 999 (owner 2026-12-06: «ese arreglo lo quiero en general en todos los lados que se use la cola infinita»): a chip or a
    // mood is the user's choice of STYLE (and language: an English workout mix may be on purpose); the FAITH of the queue's seed still
    // holds, and nothing else is judged.
    val styleFree = st.chipSteered || moodChosen
    val pool = if (collection) radioSeedPool else emptyList()
    if (!collection && anchor == null) return@withContext null
    // Row 2134: read again when a Christian search's unknown singers are looked up (see askFoundFaith).
    var genres = runCatching { GenreCache.snapshot(service) }.getOrDefault(emptyMap())
    // Row 525: artists the user skipped quickly in the songs a smart queue added, in earlier queues too (30 days).
    val persistedRejected = runCatching { iad1tya.echo.music.reco.ContinuationSkipMemory.rejectedArtists(service) }.getOrDefault(emptySet())
    if (persistedRejected.isNotEmpty()) Timber.tag(TAG).i("STYLE_GATE remembered skips apply: artists=%d", persistedRejected.size)

    // LEARN first, from everything in view: the collection and this batch (own words only).
    fun learnFrom(tracks: List<TrackText>, impliedStyle: String? = null) {
        if (st.learnedIds.size > LEARNED_IDS_CAP) st.learnedIds.clear()
        // Counted only to tell, in the log, how much of what the queue «learns» comes from the songs' own words and how much
        // from the style the search ASKED for (owner 2026-10-30: the queue drifts after several songs, not at the end of the
        // context — the suspect is a style learned from the question rather than from the answer, then used as evidence).
        var fromOwnWords = 0
        var fromImplied = 0
        // Row 2134: the title each one comes from, so one song or album counts once per artist, whatever the day or the queue.
        val evidence = ArrayList<String?>()
        val observations = tracks.mapNotNull { t ->
            val id = t.id ?: return@mapNotNull null
            val artist = t.primary ?: return@mapNotNull null
            val own = MusicStyle.fromText(t.text)
            val style = own ?: impliedStyle ?: return@mapNotNull null
            if (!st.learnedIds.add(id)) return@mapNotNull null
            val source = if (own != null) ArtistStyleMemory.evidenceOf(t.title, t.album, own) ?: return@mapNotNull null else id
            evidence.add(source)
            if (own != null) fromOwnWords++ else fromImplied++
            artist to style
        }
        if (fromOwnWords + fromImplied > 0) Timber.tag(TAG).i("STYLE_GATE_LEARN own=%d implied=%d", fromOwnWords, fromImplied)
        runCatching { ArtistStyleMemory.learn(service, observations, evidence) }
        // Row 459 — and the artist's LANGUAGE, from the track's own words (a title's language never changes, so
        // an undecided title is remembered as seen too and is not re-read on every batch).
        if (st.learnedLangIds.size > LEARNED_IDS_CAP) st.learnedLangIds.clear()
        val languageObservations = tracks.mapNotNull { t ->
            val id = t.id ?: return@mapNotNull null
            val artist = t.primary ?: return@mapNotNull null
            if (!st.learnedLangIds.add(id)) return@mapNotNull null
            val language = ContextLane.languageOfText(t.text) ?: return@mapNotNull null
            artist to language
        }
        runCatching { ArtistLanguageMemory.learn(service, languageObservations) }
    }
    val poolTexts = pool.map { it.trackText() }
    learnFrom(poolTexts + items.map { it.trackText() })

    // Row 999: once per queue, what the SEED artist's own page says ([startSeedArtistStudy]). A tapped song's first batch waited
    // for it next to the genre lookups (second review D-2); otherwise ONE later batch per queue waits, bounded, only while the answer
    // is still on its way and nothing is waiting to play (review M5, second review M-a).
    startSeedArtistStudy(anchor, pool, collection, generation)
    if (site != "playQueue" && !resumeAfterSeed && !advanceIntoRadioRequested) {
        st.writeFor(generation) { st.seedStudy?.takeIf { it.isActive && st.seedStudyAwaited.compareAndSet(false, true) } }
            ?.let { job -> kotlinx.coroutines.withTimeoutOrNull(MusicService.ENRICH_BEFORE_SCORE_MS) { job.join() } }
    }
    val seedStudiedSecular = runCatching { iad1tya.echo.music.reco.SeedArtistStudy.secularSnapshot(service) }.getOrDefault(emptyMap()) +
        // Row 2191: and one whose own neighbours are secular.
        runCatching { iad1tya.echo.music.reco.SeedArtistStudy.secularCircleSnapshot(service) }.getOrDefault(emptyMap())

    val tags = runCatching { ArtistTagStyles.snapshot(service) }.getOrDefault(emptyMap())
    val memory = runCatching { ArtistStyleMemory.snapshot(service) }.getOrDefault(emptyMap())
    val tagStyles = runCatching { iad1tya.echo.music.reco.ListenBrainzSimilar.styleSnapshot(service) }.getOrDefault(emptyMap())
    // Row 459 — what else is known about the artists: the language they sing in (learned), the family / language
    // hint of their Last.fm tags, and whether those tags call them Christian.
    val langMemory = runCatching { ArtistLanguageMemory.snapshot(service) }.getOrDefault(emptyMap())
    val tagLanes = runCatching { ArtistTagStyles.laneSnapshot(service) }.getOrDefault(emptyMap())
    val christianTags = runCatching { ArtistTagStyles.christianSnapshot(service) }.getOrDefault(emptyMap())
    // Owner 2026-12-17 («investigar de todas las fuentes posibles»): what every stored source says of each artist's faith (iTunes
    // albums and the artist's own record, the seed study, MusicBrainz; the Last.fm answers above), voted by [ArtistFaith.of].
    var faithSources = iad1tya.echo.music.reco.ArtistFaith.stored(service, genres)

    fun artistStyle(artist: String?): String? =
        ArtistStyleMemory.key(artist)?.let { tags[it] } ?: ArtistStyleMemory.styleOf(memory, artist)
            ?: ArtistStyleMemory.key(artist)?.let { tagStyles[it] }

    fun styleOf(t: TrackText): String? =
        StyleContinuity.trackStyle(t.text, artistStyle(t.primary), GenreLane.lookupGenre(genres, t.primary))

    // Row 2134: which source names a track's style (a flag for the log, never a name): why a queue follows the style it follows.
    fun styleSource(t: TrackText): String {
        val key = ArtistStyleMemory.key(t.primary)
        return when {
            styleOf(t) == null -> "none"
            MusicStyle.fromText(t.text) != null -> "words"
            key != null && tags[key] != null -> "lastFm"
            ArtistStyleMemory.styleOf(memory, t.primary) != null -> "titles"
            key != null && tagStyles[key] != null -> "musicBrainz"
            else -> "itunes"
        }
    }

    // Row 1670: [styleOf], else the style learned from its artist's iTunes genre when Aura does not know that genre
    // ([MusicStyle.learnedFromGenre]): what the queue follows and what the user's listening adds, never a lookup's reason to skip.
    fun styleOrLearned(t: TrackText): String? = styleOf(t) ?: MusicStyle.learnedFromGenre(GenreLane.lookupGenre(genres, t.primary))

    // The language we can SAY about a track: its own words, else what is learned of its artist (both strong), else
    // a Spanish hint (Last.fm tags, an iTunes «Latin»/«Urbano» genre) that ranks but never excludes.
    fun languageEvidence(t: TrackText): ContextLane.LangEvidence {
        val key = ArtistStyleMemory.key(t.primary)
        val genre = GenreLane.lookupGenre(genres, t.primary)
        val spanishHint = (key != null && tagLanes[key]?.language == TitleLanguage.ES) ||
            (genre != null && ContextProfile.isSpanishGenre(genre))
        return ContextLane.candidateLanguage(
            titleLanguage = ContextLane.languageOfText(t.text),
            artistLanguage = ArtistLanguageMemory.languageOf(langMemory, t.primary),
            spanishHint = spanishHint,
        )
    }

    // The genre FAMILY of a track (urbano, rock, tropical…): its [style]'s family, else the iTunes family, else Last.fm's.
    fun familyFor(t: TrackText, style: String?): String? =
        MusicStyle.familyOf(style) ?: MusicStyle.fromGenre(GenreLane.lookupGenre(genres, t.primary)).family
            ?: ArtistStyleMemory.key(t.primary)?.let { tagLanes[it]?.family }

    // POSITIVE evidence that a track is Christian: its artist voted Christian by every stored source ([ArtistFaith]), else its words —
    // and its artist's name only while nothing at all is known of the artist (a conflict reads the words alone).
    fun christianEvidence(t: TrackText): Boolean {
        val evidence = iad1tya.echo.music.reco.ArtistFaith.evidence(faithSources, christianTags, t.primary)
        if (iad1tya.echo.music.reco.ArtistFaith.vote(evidence) == true) return true
        val artistKnown = evidence != iad1tya.echo.music.reco.ArtistFaith.FaithEvidence() || GenreLane.lookupGenre(genres, t.primary) != null
        return if (artistKnown) GenreLane.laneOf(t.text) == GenreLane.CHRISTIAN
        else GenreLane.laneOfTrack(genres, t.primary, t.text, null) == GenreLane.CHRISTIAN
    }

    // Review 2026-12-16 (row 41): what may make the SEED Christian — its own words (a name, or a credit naming one, never counts) or
    // what is PROVEN of its artist (iTunes genre, stored tags, the seed study); never the artist's name while its genre is unknown.
    fun seedEvidenceChristian(t: TrackText): Boolean =
        iad1tya.echo.music.reco.ArtistFaith.evidence(faithSources, christianTags, t.primary).let { known ->
            val voted = iad1tya.echo.music.reco.ArtistFaith.vote(known)
            // Row 2192: an ambiguous word («Personal Jesus») does not outweigh a singer PROVEN secular.
            val provenSecular = voted == false && !iad1tya.echo.music.reco.ArtistFaith.onlyHints(known)
            voted == true || iad1tya.echo.music.reco.SeedArtistStudy.run { ownWordsChristian(t.text) && (!provenSecular || plainlyFaith(t.text)) }
        }

    // Row 999 (owner 2026-12-06): what SAYS a track is secular — its artist's iTunes genre is known and is not a Christian one, or
    // the Last.fm tags stored before 2026-12-04 said not Christian — and nothing says it is Christian. Nothing known is unknown, not secular.
    fun knownSecular(t: TrackText): Boolean {
        // Owner 2026-12-17: the artist voted secular by the stored sources ([ArtistFaith]; a conflict is unknown).
        return !christianEvidence(t) && iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, t.primary) == false
    }

    val detected: StyleContinuity.Target
    val ownArtists: Set<String>
    val trackFamilies: List<String?>
    val seedArtists: List<Pair<String, String?>>
    var laneMixed = false
    if (collection && pool.isNotEmpty()) {
        val nameStyle = MusicStyle.fromText(radioSeedStyleTitle())
        // Row 554: the faith of the context also counts what is KNOWN of the artist (Last.fm tags learned before), not only the words
        // of the title/album. A Christian rapper whose song titles say nothing about it made the target «not Christian», and the
        // queue drifted to secular rap (owner log 2026-10-30).
        val christianTracks = poolTexts.count { seedEvidenceChristian(it) }
        // Row 1670 (fresh review): a style learned from a genre counts only when the songs' KNOWN styles decide nothing, so a list
        // that follows a known style is judged exactly as before.
        val knownTrackStyles = poolTexts.map { styleOf(it) }
        val trackStyles = if ((StyleContinuity.collectionStyles(knownTrackStyles, nameStyle) ?: ContextLane.fewKnownStyles(knownTrackStyles)) != null) {
            knownTrackStyles
        } else {
            poolTexts.map { styleOrLearned(it) }
        }
        // Row 459: a SHORT collection (a single, an EP) has fewer than the 3 known styles / 4 decided titles the
        // collection rules need, so its target used to be empty; the language also reads what is learned of the artists.
        val votes = poolTexts.map { languageEvidence(it) } +
            ContextLane.candidateLanguage(ContextLane.languageOfText(radioSeedTitle), null, spanishHint = false)
        val contextLanguage = ContextLane.contextLanguage(votes, ContextLane.MIN_DECIDED_COLLECTION)
        val titleLanguage = collectionLanguage()
        detected = StyleContinuity.Target(
            styles = StyleContinuity.collectionStyles(trackStyles, nameStyle) ?: ContextLane.fewKnownStyles(trackStyles),
            language = titleLanguage ?: contextLanguage.code,
            christian = christianTracks * 2 >= pool.size || radioSeedTitleIsChristian(),
        )
        laneMixed = titleLanguage == null && contextLanguage.mixed
        trackFamilies = poolTexts.mapIndexed { i, t -> familyFor(t, trackStyles[i]) }
        ownArtists = poolTexts.flatMap { it.artists }.map { it.trim().lowercase() }.toHashSet()
        seedArtists = pool.mapNotNull { it.artists.firstOrNull()?.let(ownFileSeeds::withChannel) }
            .filter { !it.id.isNullOrBlank() }
            .groupBy { it.name.trim().lowercase() }
            .entries.sortedByDescending { it.value.size }
            .take(LANE_FILL_SEED_ARTISTS)
            .map { it.value.first().name to it.value.first().id }
    } else if (anchor != null) {
        val t = anchor.trackText()
        val contextLanguage = ContextLane.contextLanguage(listOf(languageEvidence(t)), minDecided = 1)
        detected = StyleContinuity.Target(
            styles = styleOrLearned(t)?.let { setOf(it) },
            language = contextLanguage.code,
            christian = seedEvidenceChristian(t),
        )
        trackFamilies = listOf(familyFor(t, styleOf(t)))
        ownArtists = t.artists.map { it.trim().lowercase() }.toHashSet()
        seedArtists = anchor.artists.map(ownFileSeeds::withChannel).filter { !it.id.isNullOrBlank() }.take(LANE_FILL_SEED_ARTISTS).map { it.name to it.id }
    } else {
        return@withContext null
    }
    Timber.tag(TAG).i(
        "STYLE_GATE style seed: %s",
        (if (collection) poolTexts else listOfNotNull(anchor?.trackText())).groupingBy { styleSource(it) }.eachCount()
            .entries.sortedBy { it.key }.joinToString(" ") { "${it.key}=${it.value}" }.ifEmpty { "nothing" },
    )
    // Owner 2026-12-16 (Elvis Crespo → música cristiana, row 309): the seed artist's genre lookup that failed earlier in this session was
    // never asked again, so the queue's faith and family stayed unknown. A later batch of this queue (not the one that saw it fail) asks
    // ONCE more, in the background; the answer counts from the next batch. One request per queue (rule 7).
    val seedName = if (collection) seedArtists.firstOrNull()?.first else anchor?.trackText()?.primary
    if (seedName != null && GenreLane.lookupGenre(genres, seedName) == null && GenreCache.failedNow(seedName) &&
        !st.seedGenreRetry.compareAndSet(0, 1)
    ) {
        st.writeFor(generation) {
            if (st.seedGenreRetry.compareAndSet(1, 2)) {
                scope.launch(Dispatchers.IO + SilentHandler) { runCatching { GenreCache.retryFailed(service, seedName) } }
                Timber.tag(TAG).i("STYLE_GATE seed genre asked again")
            }
        }
    }
    // Fila 361: a "Pedir música" queue continues what was ASKED (styles, language, faith), not a guess.
    val requestTarget = iad1tya.echo.music.reco.RequestStyleTargets.get(radioOriginContextId)
    // «… sin reggaetón» alone names nothing to follow: the queue keeps its own lane and only the exclusion travels (see `rejected`).
    val requested = requestTarget?.takeIf { !it.styles.isNullOrEmpty() || it.language != null || it.era != null }
    // Row 605: a context that is itself children's music (a third of its songs say so, or the song it continues, or the user asked for it)
    // keeps taking children's songs; any other context leaves them out.
    val contextKids = "infantil" in (requested?.styles.orEmpty()) || (
        if (collection && pool.isNotEmpty()) {
            poolTexts.count { MusicStyle.isKidsContent(it.text) } * 3 >= pool.size
        } else {
            anchor != null && MusicStyle.isKidsContent(anchor.trackText().text)
        }
    )
    // Row 1410 (owner 2026-12-16: «escuchando merengue se me desvía por ratos a salsa, bachata y cumbia», in general for every genre,
    // «y si hay varios géneros también»): the session's clusters are the seed's styles plus every style the user KEPT playing often
    // enough ([iad1tya.echo.music.reco.SessionStyle.joined]); a candidate must fit one of them, never an in-between genre. Not under a
    // request, an override, a chip or a mood: those choose the styles. What is known of each song is read with this batch's snapshots.
    // Row 1670 (fresh review): a learned style joins the session only in a queue that already follows one.
    val followsLearned = (st.lockedStyles.orEmpty() + detected.styles.orEmpty()).any { MusicStyle.isLearned(it) }
    val sessionPlays = st.recentPlays.map { (m, kept, chosen) ->
        val t = m.trackText()
        val style = if (followsLearned) styleOrLearned(t) else styleOf(t)
        iad1tya.echo.music.reco.SessionStyle.Play(m.id, ArtistStyleMemory.key(t.primary), style, familyFor(t, style), kept, chosen)
    }
    // Row 599 (owner 2026-10-31: «la cola cambia después de las 10 canciones»): the styles that lead the queue are decided once and then kept,
    // so a later batch (or a song whose tags arrived late) cannot move them; with none known yet, the styles of the songs HEARD TO THE END in
    // this queue stand in once they agree on one. A request the user typed and an explicit override keep deciding as before.
    // Row 1419: only songs the USER chose count as heard to the end (never a filler the queue let in, which would lock its own drift).
    val heardToTheEnd = sessionPlays.filter { it.kept && it.chosen }.mapNotNullTo(HashSet()) { p ->
        p.style?.takeIf { it !in MusicStyle.YIELDING }
    }
    val stable = if (requested != null) null else iad1tya.echo.music.reco.ContextLane.stableStyles(
        locked = st.lockedStyles,
        detected = detected.styles,
        heardToTheEnd = heardToTheEnd,
    )
    // Row 1464: the songs admitted while the queue's styles were unknown are judged once, the moment they become known (null → known).
    val stylesUnknownBefore = st.lockedStyles == null
    st.writeFor(generation) { if (stable != null && st.lockedStyles == null) st.lockedStyles = stable }
    val joinedStyles = if (requested != null || st.override != null || styleFree) {
        emptySet<String>()
    } else {
        iad1tya.echo.music.reco.SessionStyle.joined(sessionPlays, stable)
    }
    val sessionStyles = if (joinedStyles.isEmpty()) stable else stable.orEmpty() + joinedStyles
    if (joinedStyles.isNotEmpty()) {
        st.writeFor(generation) { st.lockedStyles = sessionStyles }
        // Style ids only (AGENTS.md rule 4).
        Timber.tag(TAG).i("STYLE_GATE session follows the listener: styles=%s", sessionStyles.orEmpty().map { MusicStyle.logId(it) }.sorted().joinToString("+"))
    }
    if (stylesUnknownBefore && st.lockedStyles != null && !styleFree && requested == null) scope.launch(Dispatchers.IO + SilentHandler) { dropQueuedOffStyle(generation, ownArtists) }
    val base = requested
        ?: (if (sessionStyles != null) detected.copy(styles = sessionStyles) else detected).copy(excluded = requestTarget?.excluded.orEmpty())
    val override = st.override
    // Owner 2026-12-17: the user's faith correction, else a request for secular music («salsa secular»).
    val userFaith = st.faithOverride
    val faithOverride = userFaith ?: if (requestTarget?.secular == true) false else null
    // Owner 2026-12-20 review (row 309: a batch can be the drift itself): the Christian start a seed of unknown faith was given stands only
    // while nothing proves that seed secular; once the stored sources do, it is undone.
    val seedKnownSecularNow = !collection && anchor != null && anchor.trackText().let { t ->
        knownSecular(t) || (!seedEvidenceChristian(t) && ArtistStyleMemory.key(t.primary)?.let { seedStudiedSecular[it] } == true &&
            iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, t.primary) == false)
    }
    if (seedKnownSecularNow && st.startFaith == true) st.writeFor(generation) {
        if (st.startFaith == true && st.faithOverride == null) {
            st.startFaith = null
            st.startFaithDecided = false
            st.startFaithUndos++
            st.faithSeen = false
            st.seedFaith = false
        }
    }
    val startFaithUndos = st.startFaithUndos
    // Owner 2026-12-20 (log: a reggaetón cristiano seed whose faith no source knew; the first batch was 14 proven Christian to 6 secular, and
    // with nothing holding the faith the later batches drifted secular): a one-song queue whose seed is neither Christian nor known secular
    // takes the Christian faith once the distinct artists its earlier batches brought are, together, mostly proven Christian — decided once, before
    // this batch is judged (so it is judged by it), never secular (row 999). Row 309 (a batch can be the drift itself): never in the
    // tapped song's own first batch, whose lookups are cut short, nor while the seed's artist study runs, nor while its genre lookup failed and its genre is still unknown; and
    // undone above once the seed is proven secular. Every genre alike; it runs before every path of the gate, also where it stands down.
    fun decideStartFaith() {
        if (collection || anchor == null || requested != null || faithOverride != null || styleFree || st.startFaithDecided) return
        if (detected.christian || seedKnownSecularNow) return
        // Review (row 309: a batch can be the drift itself): only the artists EARLIER batches brought decide, each judged now by what the
        // stored sources say (lookups cut short in the first batch have had time to land; a conflict reads unknown). This batch's
        // artists count from the next one; a batch of a queue the user left adds none.
        val earlier = st.startFaithArtists.values.toList()
        st.writeFor(generation) {
            items.forEach { mi ->
                val primary = mi.trackText().primary ?: return@forEach
                val key = ArtistStyleMemory.key(primary) ?: return@forEach
                st.startFaithArtists.putIfAbsent(key, primary)
            }
        }
        // Row 309 (Elvis Crespo: the seed's genre lookup failed and the account-steered radio was Christian): never while the seed's
        // genre lookup failed in this session and its genre is still unknown — asked again, in flight, or never answered.
        if (site == "playQueue" || st.seedStudy?.isActive == true ||
            (seedName != null && GenreLane.lookupGenre(genres, seedName) == null && (GenreCache.failedNow(seedName) || st.seedGenreRetry.get() != 0))
        ) return
        val votes = earlier.mapNotNull { iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, it) }
        val christianVotes = votes.count { it }
        val secularVotes = votes.count { !it }
        if (christianVotes + secularVotes < SEED_FAITH_MIN_KNOWN || !faithKnownChristian(christianVotes, secularVotes)) return
        val decided = st.writeFor(generation) {
            // Review: nor a batch that read the seed before the start was undone (the seed proven secular since).
            if (st.startFaithDecided || st.faithOverride != null || st.startFaithUndos != startFaithUndos) return@writeFor false
            st.startFaithDecided = true
            st.startFaith = true
            st.faithSeen = true
            st.seedFaith = true
            true
        } == true
        // Counts only (AGENTS.md rule 4), and only when it was decided.
        if (decided) {
            Timber.tag(TAG).i("STYLE_GATE faith start decided christian=true artists=%d/%d", christianVotes, secularVotes)
            scope.launch(Dispatchers.IO + SilentHandler) { dropQueuedProvenSecular(generation) }
        }
    }
    decideStartFaith()
    val target = StyleContinuity.applyOverride(base, override).let { if (faithOverride != null) it.copy(christian = faithOverride) else it }
        // Owner 2026-12-20 (log: reggaetón cristiano → secular): the Christian start a seed of unknown faith was given (see above).
        .let { if (faithOverride == null && requested == null && !collection && !seedKnownSecularNow && st.startFaith == true) it.copy(christian = true) else it }
    // Row 1672: the style a chip the user chose names in its own words (none for «Relacionado» or an artist).
    // Under a chip or a mood (an artist chip, «Relacionado», a mood title) the user is choosing the styles: nothing stays out then.
    val chipAsked = if (styleFree) st.skipRunStyles.toList() else listOfNotNull(st.chipTitle?.takeIf { st.chipSteered }?.let { MusicStyle.fromText(it) })
    // Row 1672: where the gate stands down, a style two early skips in a row put out of this queue still stays out (never one the
    // user asked for, never the context's own artists); with none put out, the gate stands down exactly as before.
    fun withoutSkipRunStyles(kept: List<MediaItem>?): List<MediaItem>? {
        if (st.skipRunStyles.isEmpty()) return kept
        val left = (kept ?: items).filter { mi ->
            val t = mi.trackText()
            !iad1tya.echo.music.reco.SkipRunStyle.keepsOut(styleOrLearned(t), st.skipRunStyles, target.styles.orEmpty() + chipAsked) ||
                t.artists.any { it.trim().lowercase() in ownArtists }
        }
        return if (kept == null && left.size == items.size) null else left
    }
    // Owner 2026-12-20: the faith chosen with «Cambiar la cola a …» in a queue started from one song: its artists prove no faith.
    val startFaithRebuilt = st.faithRebuilt && !collection
    // Review 2026-12-17: «No es cristiana» (or a request for secular music) still holds where the gate would stand down because the
    // queue knows neither style nor language — the songs proven Christian leave, as under [secularContext]; nothing else is judged.
    fun secularOnly(): List<MediaItem> = items.filter { mi ->
        val t = mi.trackText()
        iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, t.primary) != true ||
            (!startFaithRebuilt && t.artists.any { it.trim().lowercase() in ownArtists })
    }.also { Timber.tag(TAG).i("STYLE_GATE %s: nothing known but the secular correction: kept=%d of %d", site, it.size, items.size) }
    // Row 999: under a chip or a mood the queue does not «follow» the seed's style, so it does not say it does.
    // Row 1722: the style the queue followed before this batch, for the log (a read only).
    val before = st.follow.value
    if (!styleFree) st.writeFor(generation) {
        st.follow.value = StyleContinuity.Follow(
            detected = base.styles.orEmpty().sorted(),
            applied = target.styles.orEmpty().sorted(),
            // Review 2026-12-17: a correction made or taken back while this batch was working is not undone by it — the batch then
            // writes nothing about the faith (checked again at every write).
            // Owner 2026-12-20 review: a batch that read the faith before the Christian start was decided does not take it back, and
            // one that read it before the start was undone does not bring it back.
            christian = if (st.faithOverride == userFaith) (target.christian && st.startFaithUndos == startFaithUndos) || (st.faithOverride == null && st.startFaith == true)
            else st.faithOverride ?: st.follow.value?.christian ?: target.christian,
            language = target.language,
            override = override,
        )
        // Row 1722: the queue's style or faith moved within the same queue (style keys and flags only).
        val after = st.follow.value
        // Review: from unknown to known is the queue learning, not a change (it is written, but not counted).
        val changed = (before?.applied?.isNotEmpty() == true && before.applied != after?.applied) ||
            (before?.language != null && before.language != after?.language) || (before != null && before.christian != after?.christian)
        val learned = !changed && before != null && after != null && (before.applied != after.applied || before.language != after.language)
        if (before != null && after != null && (changed || learned)) {
            if (changed) QueueTrace.noteStyleChange()
            Timber.tag(TAG).i(
                "QUEUE_STYLE %s styles=%s->%s christian=%b->%b lang=%s->%s site=%s",
                if (changed) "change" else "learned",
                // Row 1670: a learned style is written as «new», never its genre text.
                before.applied.map { MusicStyle.logId(it) }.joinToString("+").ifEmpty { "-" },
                after.applied.map { MusicStyle.logId(it) }.joinToString("+").ifEmpty { "-" },
                before.christian, after.christian, before.language ?: "-", after.language ?: "-", site,
            )
        }
    }
    // Row 459 — relaxation level 2 of the engine: the style stands down, the LANGUAGE still holds.
    // Row 503: ...unless the context is Christian — then the faith alone is still worth enforcing.
    // Owner 2026-12-02 («si la cola es secular continúa secular»): with the language unknown, a family the queue knows (its
    // style's neighbourhood or a consensus lock) is still a fence and the secular rule still applies — the gate stands down
    // only when the context says nothing at all.
    // The «Siguiendo» label says what this batch was really held to (the relaxed round and a gate that stood down are not the exact style).
    fun publishFence(fence: StyleContinuity.Fence) {
        if (!styleFree) st.writeFor(generation) { st.follow.value = st.follow.value?.copy(fence = fence) }
    }
    if (languageOnly && !styleFree && !target.styles.isNullOrEmpty()) st.writeFor(generation) { st.styleLetGo = true }
    // Row 1903 (owner 2026-12-21: «un vigilante para que nunca mezcle secular con cristiano y cristiano con secular»): where the gate
    // stands down (nothing known of style, language or family), a seed KNOWN to be secular still keeps the proven-Christian songs out,
    // as the judged path does ([secularContext]: no Christian context seen, the batch not mostly proven Christian). Unknown is never
    // secular (row 999). A Christian lane never stands down (gateOff below), so the other direction is held there.
    // Fresh review: and as its context rule ([contextFaith]: a twentieth of a list proven Christian, or a seed with Christian evidence,
    // is no secular context). Read only where the gate stands down.
    val seedSecularStandDown by lazy {
        requested == null && !st.faithSeen && items.isNotEmpty() &&
            items.count { iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, it.trackText().primary) == true } * 2 < items.size &&
            (if (collection) {
                !(poolTexts.isNotEmpty() && poolTexts.count { iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, it.primary) == true } * 20 >= poolTexts.size) &&
                    faithKnownSecular(poolTexts.count { knownSecular(it) }, poolTexts.count { christianEvidence(it) })
            } else {
                seedKnownSecularNow && anchor?.let { seedEvidenceChristian(it.trackText()) } != true
            })
    }
    if (languageOnly && target.language == null && !target.christian &&
        target.neighbourFamilies.isEmpty() && st.lockedFamilies.isNullOrEmpty()
    ) {
        publishFence(StyleContinuity.Fence.NONE)
        return@withContext withoutSkipRunStyles(if (faithOverride == false || seedSecularStandDown) secularOnly() else null)
    }
    val gateTarget = when {
        styleFree -> StyleContinuity.Target(null, null, target.christian)
        languageOnly -> StyleContinuity.Target(null, target.language, target.christian)
        else -> target
    }
    // Row 459 — the lane: the language (null = unknown or MIXED: nothing judged), the faith and, when the concrete
    // style is unknown, the genre FAMILY (a user's «cualquier estilo» or a request's own target is never narrowed).
    // Row 503 (owner 2026-10-29: «terminó Luis Miguel, siguió con cantantes de la misma época… y de la nada cumbia»):
    // the relaxation levels used to drop the style AND the family, leaving only the language — and every Spanish song
    // (a cumbia included) is Spanish. The family fence now survives the first relaxation level (the families of the
    // styles and their neighbours), and the normal levels fence a context whose styles are known too, with what is
    // KNOWN of the candidate (its iTunes genre or Last.fm tags); a candidate nothing is known about stays eligible.
    // Row 999: the families the SEED says (its songs, its styles); only these prove a family-only candidate.
    val seedFamilies = when {
        override != null || styleFree -> emptySet<String>()
        languageOnly -> target.neighbourFamilies.ifEmpty { ContextLane.familyHint(null, trackFamilies) }
        requested != null -> emptySet<String>()
        else -> ContextLane.familyHint(target.styles, trackFamilies).ifEmpty { target.neighbourFamilies }
    }
    // Review 2026-12-02: a family the queue locked by consensus (rows 527/580) is still a fence at this level.
    val baseFamilies = if (languageOnly && override == null && !styleFree) seedFamilies.ifEmpty { st.lockedFamilies.orEmpty() } else seedFamilies
    // Row 527 (owner 2026-10-29: «después de la salsa me puso rap»): a Christian salsa album has NO style and NO family the
    // tags can name (iTunes says «Christian & Gospel»), so the lane asked only for Spanish + faith and every Spanish Christian
    // song — a rap included — was a match. When the context itself says nothing, what the queue's OWN first candidates
    // say is the best hint left: if most of the batch's known songs belong to one family, that family leads. It only ever
    // narrows (a candidate nothing is known about stays eligible) and never overrides what the context or the user decided.
    // Owner 2026-12-21 (registro31, «Preguntar el estilo y no adivinar»): a Christian urban album whose artists iTunes files only as
    // «Cristiana» let the first batch — the listener's general taste — vote «tropical», and the queue kept it. Only the songs of the
    // context's own artists and of the artists stored as related to them vote now; with too few of those known, no family is guessed.
    val contextCircle: Set<String> = ownArtists + runCatching {
        val names = seedArtists.map { it.first }
        iad1tya.echo.music.reco.DeezerRelated.relatedOf(service, names) + iad1tya.echo.music.reco.ListenBrainzSimilar.relatedOf(service, names)
    }.getOrDefault(emptySet())
    fun consensusFamilies(batch: List<MediaItem>): Set<String> {
        val songs = batch.map { mi ->
            val t = mi.trackText()
            t.artists to familyFor(t, styleOf(t))
        }
        return ContextLane.circleFamilies(songs, contextCircle, CONSENSUS_WINDOW, CONSENSUS_MIN_KNOWN, CONSENSUS_SHARE)
    }
    val inferredFamilies = if (baseFamilies.isEmpty() && override == null && requested == null && !languageOnly &&
        target.styles.isNullOrEmpty() && !styleFree
    ) {
        // Row 580: the batch YouTube hands over is the weakest evidence there is; it decides ONCE, and the queue keeps that
        // decision until the user starts another one. Before, every refill voted again and a drifted batch moved the target.
        val chosen = iad1tya.echo.music.reco.ContextLane.lockedConsensus(st.lockedFamilies, consensusFamilies(items))
        st.writeFor(generation) { if (st.lockedFamilies.isNullOrEmpty() && chosen.isNotEmpty()) st.lockedFamilies = chosen }
        chosen
    } else emptySet()
    if (inferredFamilies.isNotEmpty()) {
        Timber.tag(TAG).i("STYLE_GATE %s: no style known — the batch's own family leads: families=%s", site, inferredFamilies.sorted().joinToString("+"))
    }
    val families = baseFamilies.ifEmpty { inferredFamilies }
    val lane = ContextLane.Lane(
        language = gateTarget.language,
        mixed = laneMixed && requested == null,
        christian = gateTarget.christian,
        families = families,
        stylesKnown = !gateTarget.styles.isNullOrEmpty(),
        familyFromSeed = seedFamilies.isNotEmpty(),
    )
    if (!languageOnly && !styleFree) st.writeFor(generation) { st.laneFamilies = lane.families }
    val gateOff = !gateTarget.active && lane.families.isEmpty() && !lane.christian
    publishFence(
        StyleContinuity.fenceOf(
            gateOff = gateOff,
            stylesEnforced = !gateTarget.styles.isNullOrEmpty(),
            stylesKnown = !target.styles.isNullOrEmpty(),
            familyFenced = lane.families.isNotEmpty(),
        ),
    )
    if (gateOff) {
        if (faithOverride == false || seedSecularStandDown) return@withContext withoutSkipRunStyles(secularOnly())
        Timber.tag(TAG).i("STYLE_GATE %s: style and language unknown, no filter applied", site)
        return@withContext withoutSkipRunStyles(null)
    }

    // Row 435: a request for YEARS ("del 2004 a 2010") is kept by the queue that continues it — the album years of this
    // batch are asked once, bounded, before judging (an album that never answers simply has no year).
    if (gateTarget.era != null) {
        iad1tya.echo.music.playlistimport.MusicRequestEraYears.prefetch(
            items.mapNotNull { it.metadata?.album?.id }, ERA_PREFETCH_MS,
        )
    }

    // Owner 2026-12-02 («también debe evaluar … religión o si es secular»): a context with NO Christian evidence is secular, and a
    // song that is provably Christian does not belong to it — unless it is by one of the context's own artists. A request keeps its
    // own rules.
    // Review: only what is KNOWN of the artist (iTunes genre, Last.fm tags) proves a song Christian here — never a name or a
    // word that merely contains a marker («Christian Nodal», «Cristian Castro», row 41).
    // Not the title either: «(feat. Christian Nodal)», «Adiós es…» or a video titled with the artist's name read as markers.
    fun provenChristian(t: TrackText): Boolean =
        // Second review M-d: «Praise & Worship», «CCM», «Inspirational» too ([ArtistFaith.fromGenre]). Owner 2026-12-17: every stored
        // source votes; strong sources in conflict prove nothing.
        iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, t.primary) == true
    // The CONTEXT decides, once per queue (rows 580/599: the batch is the weakest evidence and does not re-vote): a context with a
    // twentieth of its songs Christian (or a Christian anchor) is not secular. A batch that is itself mostly PROVABLY Christian
    // stands the rule down for that batch only.
    // Owner 2026-12-17: the user's «No es cristiana» is not undone by the context's evidence.
    val contextFaith = faithOverride != false && (gateTarget.christian || (
        // Owner 2026-12-16 (row 41): the twentieth counts PROVEN Christian songs only — an artist whose genre is not known yet and
        // whose NAME holds a marker («Cristian Castro», «Christian Nodal») no longer switches the secular rule off for the queue.
        if (collection) poolTexts.isNotEmpty() && poolTexts.count { provenChristian(it) } * 20 >= poolTexts.size
        else anchor != null && seedEvidenceChristian(anchor.trackText())
        ))
    st.writeFor(generation) {
        // Owner 2026-12-17: a batch that started before the user's «No es cristiana» does not bring the faith back.
        // Review: nor one that read the Christian start before it was undone (the seed proven secular since).
        if (st.faithOverride == userFaith && st.startFaithUndos == startFaithUndos) {
            if (faithOverride == false) st.faithSeen = false
            if (contextFaith) st.faithSeen = true
        }
    }
    val batchFaith = items.isNotEmpty() && items.count { provenChristian(it.trackText()) } * 2 >= items.size
    // Row 999 (owner 2026-12-06): only a seed KNOWN to be secular (most of the context's songs, or the song it continues) is secular;
    // a seed nothing is known about is unknown — before, it was secular, and the proven-Christian songs were the ones turned away.
    // Review D2: counted among the songs whose faith is KNOWN (only some artists are ever looked up), with at least a few of them.
    val seedSecular = if (collection) {
        faithKnownSecular(poolTexts.count { knownSecular(it) }, poolTexts.count { christianEvidence(it) })
    } else {
        anchor != null && knownSecular(anchor.trackText())
    }
    // Owner 2026-12-16 (Elvis Crespo → música cristiana, as in row 309): a seed whose OWN page was read and says nothing Christian
    // is secular even before iTunes answers, and a batch that is mostly Christian no longer stands the rule down for it — that
    // batch is the drift itself (YouTube's radio following the account). With the seed's faith known from iTunes alone the batch
    // still stands it down: iTunes files some Christian artists as «Pop».
    val seedPageSecular = !collection && anchor != null && !seedEvidenceChristian(anchor.trackText()) &&
        ArtistStyleMemory.key(anchor.trackText().primary)?.let { seedStudiedSecular[it] } == true &&
        // Owner 2026-12-17: not when another strong source calls the artist Christian (a conflict is unknown).
        iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, anchor.trackText().primary) == false
    // Owner 2026-12-17: the user's «No es cristiana», or a request for secular music («salsa secular»), is secular whatever the seed says.
    val secularContext = requested == null && !st.faithSeen && (!batchFaith || seedPageSecular) && items.isNotEmpty() &&
        (seedSecular || seedPageSecular) || faithOverride == false
    // Owner 2026-12-16: what the taste order needs to know of the seed (a request keeps its own rules: nothing is recorded).
    if (requested == null) {
        st.writeFor(generation) {
            if (st.faithOverride == userFaith) {
                st.seedFaith = if (st.faithSeen) true else if (seedSecular || seedPageSecular) false else st.seedFaith
                // Owner 2026-12-17: the user's faith correction stands for the taste order too.
                if (faithOverride != null) st.seedFaith = faithOverride
            }
        }
    }
    // Flags and counts only (AGENTS.md rule 4): why the secular rule did or did not act on this batch.
    Timber.tag(TAG).i(
        "STYLE_GATE faith seedSecular=%b seedPage=%b faithSeen=%b batchFaith=%b secular=%b",
        seedSecular, seedPageSecular, st.faithSeen, batchFaith, secularContext,
    )
    // Counts only (AGENTS.md rule 4): what the stored sources vote of this batch's artists, and how many of them each source knows.
    val batchFaithEvidence = items.map { iad1tya.echo.music.reco.ArtistFaith.evidence(faithSources, christianTags, it.trackText().primary) }
    Timber.tag(TAG).i(
        "STYLE_GATE faith votes: christian=%d secular=%d unknown=%d conflict=%d known by itunesAlbums=%d itunesArtist=%d study=%d " +
            "musicBrainz=%d lastFm=%d",
        batchFaithEvidence.count { iad1tya.echo.music.reco.ArtistFaith.vote(it) == true },
        batchFaithEvidence.count { iad1tya.echo.music.reco.ArtistFaith.vote(it) == false },
        batchFaithEvidence.count { iad1tya.echo.music.reco.ArtistFaith.vote(it) == null },
        batchFaithEvidence.count { iad1tya.echo.music.reco.ArtistFaith.strongConflict(it) },
        batchFaithEvidence.count { it.itunesAlbums != null },
        batchFaithEvidence.count { it.itunesArtist != null },
        batchFaithEvidence.count { it.study != null },
        batchFaithEvidence.count { it.musicBrainz != null },
        batchFaithEvidence.count { it.lastFm != null },
    )
    // Row 1671 (owner 2026-12-18, «Registro de la fe de la canción»): what each stored source says of the SEED's artist, its vote, whether
    // the seed's own words read Christian and whether its iTunes genre is known, so a shared log tells which source kept it from being
    // secular. Flags only, never a name, a title or a genre (AGENTS.md rule 4). A list's seed is its songs: their known faith, counted.
    if (collection) {
        Timber.tag(TAG).i(
            "STYLE_GATE faith seed list: secular=%d christian=%d of %d",
            poolTexts.count { knownSecular(it) }, poolTexts.count { christianEvidence(it) }, poolTexts.size,
        )
    } else if (anchor != null) {
        val seedText = anchor.trackText()
        val seedEvidence = iad1tya.echo.music.reco.ArtistFaith.evidence(faithSources, christianTags, seedText.primary)
        Timber.tag(TAG).i(
            "STYLE_GATE faith seed: %s vote=%s ownWords=%b itunesGenreKnown=%b",
            iad1tya.echo.music.reco.ArtistFaith.sourceFlags(seedEvidence),
            iad1tya.echo.music.reco.ArtistFaith.flag(iad1tya.echo.music.reco.ArtistFaith.vote(seedEvidence)),
            iad1tya.echo.music.reco.SeedArtistStudy.ownWordsChristian(seedText.text),
            GenreLane.lookupGenre(genres, seedText.primary) != null,
        )
        // Row 1725: the user's remembered word on the seed artist decided its faith (a flag only).
        if (seedEvidence.user != null) Timber.tag(TAG).i("STYLE_GATE faith seed user=%s", iad1tya.echo.music.reco.ArtistFaith.flag(seedEvidence.user))
    }
    // Owner 2026-12-02 («también debe evaluar … año»): the era of the context (see [contextEraOf]). Album years are asked once,
    // bounded, and cached; a song whose year is unknown is never judged by it.
    // Decided ONCE per queue from the context it started from (rows 580/599: what leads a queue is not re-voted batch after
    // batch, or it drifts with whatever is playing). With Data Saver on, no album is asked for.
    val dataSaver = dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)
    val contextEra = if (requested != null || override != null || languageOnly || gateTarget.era != null) null else {
        if (!st.eraDecided && !dataSaver) {
            val context = if (collection) pool else listOfNotNull(anchor)
            val albums = context.mapNotNull { it.album }.distinctBy { it.id }
            // A spread sample of the context's albums, not only its first ones.
            val step = (albums.size / CONTEXT_ERA_ALBUMS).coerceAtLeast(1)
            iad1tya.echo.music.playlistimport.MusicRequestEraYears.prefetch(
                albums.filterIndexed { i, _ -> i % step == 0 }.take(CONTEXT_ERA_ALBUMS).map { it.id },
                ERA_PREFETCH_MS,
            )
            val minKnown = if (collection) CONTEXT_ERA_MIN_KNOWN else 1
            // Years per ALBUM: three songs of one album are one piece of evidence, not three.
            val years = context.distinctBy { it.album?.id }.mapNotNull { m ->
                songEraYear(m.album?.title, iad1tya.echo.music.playlistimport.MusicRequestEraYears.yearOf(m.id, m.album?.id, m.album?.title))
            }
            st.writeFor(generation) {
                if (years.size >= minKnown) st.lockedEra = contextEraOf(years, minKnown)
                // A single song is asked about once: the next batch's anchor is whatever plays then, not what the queue started from.
                if (years.size >= minKnown || !collection) st.eraDecided = true
            }
        }
        st.lockedEra
    }
    if (contextEra != null && !dataSaver) {
        iad1tya.echo.music.playlistimport.MusicRequestEraYears.prefetch(items.mapNotNull { it.metadata?.album?.id }, ERA_PREFETCH_MS)
    }
    fun eraYearOf(mi: MediaItem): Int? = songEraYear(
        mi.metadata?.album?.title,
        iad1tya.echo.music.playlistimport.MusicRequestEraYears.yearOf(mi.mediaId, mi.metadata?.album?.id, mi.metadata?.album?.title),
    )

    val basisById = HashMap<String, String>()

    // Row 592 (owner 2026-10-31: «la cola inteligente falla, después de las 10 canciones cambia»; his own log: 7 songs skipped in 20 s, 14 of 15
    // «kept by search=14», STYLE_GATE_LEARN own=0 implied=13). A song that merely CAME from a search for the style was trusted whole when
    // nothing was known about it, and then its artist was TAUGHT that style from the question alone, so the next batch found it «learned» and
    // proven: the queue vouched for itself. Only a request the user typed («Pedir música») is a question worth trusting; everywhere else a
    // search result is judged by what is known of the song, like any other.
    fun trustSearch(fromSearch: Boolean): Boolean = fromSearch && requested != null

    // Row 2194: search results nothing says are of the style asked (a loose song search, a list full of other styles).
    val unvouched = HashSet<String>()

    // Row 2194: what the singers of this request's list and of the lists read for it say of themselves in their other titles.
    val poolSaid: Map<String, Map<String, Set<String>>> = if (requested == null) emptyMap() else
        StyleContinuity.saidStyles(poolTexts.map { it.primary to listOf(it.title, it.album) }, gateTarget.styles.orEmpty())
    fun saidBy(artist: String?): Map<String, Set<String>> {
        val key = ArtistStyleMemory.key(artist) ?: return emptyMap()
        return StyleContinuity.saidTogether(listOf(poolSaid, st.styleFill.said, st.continuationFill.said).mapNotNull { it[key] })
    }
    // Songs of a singer of several musics that say nothing of their own: not the request's style, even by a singer of its list.
    val deniedIds = HashSet<String>()

    fun judge(mi: MediaItem, listed: Boolean, faithSource: Boolean = false, genericSearch: Boolean = false): Judged {
        val t = mi.trackText()
        val vouchedList = trustSearch(listed) && mi.mediaId !in unvouched
        val textStyle = MusicStyle.fromText(t.text).let { if (vouchedList) StyleContinuity.listedTextStyle(it, t.text, gateTarget.styles.orEmpty()) else it }
        val named = artistStyle(t.primary)
        val genre = MusicStyle.fromGenre(GenreLane.lookupGenre(genres, t.primary)).let { g ->
            // Row 1670: nothing Aura knows in the genre → the style learned from it, if any.
            if (g.style == null && g.family == null) MusicStyle.GenreInfo(MusicStyle.learnedFromGenre(GenreLane.lookupGenre(genres, t.primary)), null) else g
        }
        // Row 2194: an act nothing is known about may say it in its name («Corridos de Fe»).
        val learned = named ?: if (requested != null && genre.style == null && genre.family == null) MusicStyle.fromArtistName(t.primary) else null
        val known = textStyle ?: learned ?: genre.style
        val denied = requested != null &&
            StyleContinuity.listDenied(gateTarget.styles.orEmpty(), t.primary, t.text, textStyle, learned, genre, saidBy(t.primary))
        if (denied) deniedIds.add(mi.mediaId)
        val fromSearch = vouchedList && !denied
        val rejected = (!contextKids && MusicStyle.isKidsContent(t.text) && "infantil" !in target.styles.orEmpty() &&
            !t.artists.any { it.trim().lowercase() in ownArtists }) ||
            ArtistStyleMemory.key(t.primary)?.let { it in st.skippedArtists } == true ||
            (ArtistStyleMemory.key(t.primary)?.let { it in persistedRejected } == true &&
                !t.artists.any { it.trim().lowercase() in ownArtists }) ||
            (!languageOnly && known != null && known !in target.styles.orEmpty() && known !in st.confirmedStyles &&
                (st.skippedStyles[known] ?: 0) >= STYLE_SKIPS_TO_REJECT) ||
            // Row 1672: a style two early skips in a row put out of this queue — never one the user asked for (a typed request, an
            // override, a chip's own words), never the context's own artists.
            (iad1tya.echo.music.reco.SkipRunStyle.keepsOut(known, st.skipRunStyles, target.styles.orEmpty() + chipAsked) &&
                !t.artists.any { it.trim().lowercase() in ownArtists }) ||
            // «Sin reggaetón»: what is KNOWN to be a style the request ruled out; an unknown one says nothing, and never by family.
            (known != null && known in target.excluded) ||
            (secularContext && provenChristian(t) && !t.artists.any { it.trim().lowercase() in ownArtists }) ||
            // Owner 2026-12-20 («Cambiar la cola a secular»): the chosen faith, also for the artists of the song the queue started from.
            (startFaithRebuilt && secularContext && provenChristian(t))
        val evidence = languageEvidence(t)
        val verdict = when {
            rejected -> StyleContinuity.Verdict.OFF
            // Only the family lane is active (no style, no language): nothing to say about the style itself.
            !gateTarget.active -> StyleContinuity.Verdict.UNKNOWN
            else -> StyleContinuity.verdict(
                gateTarget,
                StyleContinuity.Candidate(
                    textStyle = textStyle,
                    learnedStyle = learned,
                    genre = genre,
                    // Only STRONG evidence may call a candidate «another language»; a hint never does.
                    language = evidence.code.takeIf { evidence.strong },
                    ownArtist = !denied && t.artists.any { it.trim().lowercase() in ownArtists },
                    fromSearch = trustSearch(fromSearch),
                    rejected = rejected,
                    year = if (gateTarget.era == null) null else iad1tya.echo.music.playlistimport.MusicRequestEraYears.yearOf(
                        mi.mediaId, mi.metadata?.album?.id, mi.metadata?.album?.title,
                    ),
                ),
            )
        }
        // Row 503 — faith is a GATE in a Christian lane, so what PROVES it must be generous where it is sure: the context's
        // own artists, and the songs a Christian search ("rap cristiano en español", "música cristiana") brought.
        val ownArtist = t.artists.any { it.trim().lowercase() in ownArtists }
        // Owner 2026-12-20 («Cambiar la cola a cristiana» on a queue that started from a secular song): then the start song's artists
        // prove no faith (a list's own artists still do, row 503).
        // Row 2131 (owner 2026-12-22, «estoy escuchando Marcos Witt y la cola va a cambiar a Pepe Aguilar»): a Christian search's
        // result whose artist is voted secular is not proven Christian by the search — YouTube also answers «ranchera cristiana»
        // with secular rancheras ([ArtistFaith.searchVouchRevoked]: never on an iTunes rap/urban hint alone, row 1720). Its own
        // Christian evidence, an unknown artist and the context's own artists keep row 503's rule.
        val christian = (christianEvidence(t) || (lane.christian && (ownArtist || faithSource)) && !(startFaithRebuilt && !faithSource)) &&
            !(faithSource && !ownArtist && !christianEvidence(t) && iad1tya.echo.music.reco.ArtistFaith.searchVouchRevoked(
                iad1tya.echo.music.reco.ArtistFaith.evidence(faithSources, christianTags, t.primary),
                GenreLane.lookupGenre(genres, t.primary),
            ))
        // Row 524: remember what proved this candidate, for the summary line (counts only).
        basisById[mi.mediaId] = StyleContinuity.basis(
            gateTarget,
            StyleContinuity.Candidate(
                textStyle = textStyle,
                learnedStyle = learned,
                genre = genre,
                language = null,
                ownArtist = ownArtist && !denied,
                fromSearch = trustSearch(fromSearch),
                rejected = rejected,
            ),
        )
        val family = familyFor(t, known)
        return Judged(
            verdict,
            ContextLane.Candidate(
                verdict, evidence, family, christian, genericUnknown = genericSearch && family == null,
                languageOnly = !languageOnly && gateTarget.styles.isNullOrEmpty() && !ownArtist && !trustSearch(fromSearch),
            ),
        )
    }

    // Row 1725 (owner 2026-12-20, «Fuente cristiana al corregir»): a Christian lane also asks the Christian artists this queue played
    // to the end.
    suspend fun laneFillPage(seeds: List<Pair<String, String?>>, ok: (String) -> Boolean): List<MediaItem> {
        val artists = if (!gateTarget.christian) seeds else {
            (seeds + service.christianPlayedArtists(faithSources, christianTags)).distinctBy { it.second }
                .take(LANE_FILL_SEED_ARTISTS + CHRISTIAN_FILL_SEEDS)
        }
        return service.laneFillPage(generation, artists, ok)
    }

    // Fits the fill may add to: a related artist the context already knows to be elsewhere is not even asked for.
    fun relatedOk(name: String): Boolean {
        val key = ArtistStyleMemory.key(name) ?: return false
        if (key in st.skippedArtists || key in persistedRejected) return false
        val language = ArtistLanguageMemory.languageOf(langMemory, name)
        if (lane.language != null && language != null && language != lane.language) return false
        val style = artistStyle(name)
        val family = tagLanes[key]?.family ?: MusicStyle.familyOf(style)
        if (lane.families.isNotEmpty() && family != null && family !in lane.families) return false
        val styles = gateTarget.styles
        if (!styles.isNullOrEmpty() && style != null && style !in styles) return false
        // Row 1725 (owner 2026-12-20, «Fuente cristiana al corregir»): a Christian lane never spends a request on an artist the
        // stored sources prove secular — the gate would turn every song of theirs away.
        if (gateTarget.christian && iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, name) == false) return false
        return true
    }

    val all = ArrayList(items)
    // Row 1723 review: songs the strict style keeps although their style is unproven — the start's own fill, and what a second
    // opinion (the AI's, or the local one's reasons) kept.
    val startFill = HashSet<String>()
    fun ownSong(mi: MediaItem) = mi.mediaId !in deniedIds && mi.trackText().artists.any { it.trim().lowercase() in ownArtists }
    // Second review: a neighbour counts as the start only when its known style is the start's («parecidos del MISMO estilo»).
    fun sameStyle(mi: MediaItem) = artistStyle(mi.trackText().primary)?.let { it in gateTarget.styles.orEmpty() } == true
    fun outsideEra(i: Int): Boolean {
        val era = contextEra ?: return false
        val mi = all[i]
        if (mi.trackText().artists.any { it.trim().lowercase() in ownArtists }) return false
        return eraYearOf(mi)?.let { it !in era } == true
    }
    val judged = ArrayList(items.map { judge(it, listed = false) })
    var fetched = 0
    // Step 0 = the style (or family) AND the language proven. A candidate whose language is merely unproven (step 1)
    // is eligible but does not stop the lane fill: it is what an English song with a bare title looks like too.
    // Row 650: a song the smart queue's no-repeat drops afterwards (orderedByTaste strict) must not stop the fill.
    val heardInBatch: Set<String> =
        if (excludeHeard) items.filter { it.isHeardForSmartQueue(null) }.mapTo(HashSet<String>()) { it.mediaId } else emptySet()
    // Review M8: a family only the batch voted for ranks a step lower than before but still counts here as it did, so no more searches run.
    val countLane = lane.copy(familyFromSeed = true)
    // Review D1: under a chip or a mood every song the faith lets through counts (nothing proves a style there).
    // A heard song never counts (row 650/655); the first clause is the plain count, the second adds only what those two reviews add.
    // Owner 2026-12-20 (log: one Christian merengue playlist brought 22 songs of one artist and the per-artist cap left 2): an
    // artist outside the context counts at most [ArtistSpacing.MAX_PER_ARTIST] times, so the fill goes on for variety.
    // Review: the same artists the later cap spares (MusicService.orderedByTaste): the list's, a tapped artist chip's, an artist lock.
    val capFree = !st.chipSteered && activeMoodParams == null &&
        iad1tya.echo.music.playlistimport.RequestArtistTargets.get(radioOriginContextId) != null
    val capExempt = contextProfile?.artistSet.orEmpty() + listOfNotNull(
        st.chipTitle?.trim()?.lowercase()?.takeIf { st.chipSteered && st.chipKind == AutoplayChip.Kind.ARTIST },
    )
    fun exactCount(): Int {
        val perArtist = HashMap<String, Int>()
        return judged.indices.count { i ->
            (all[i].mediaId !in heardInBatch && ContextLane.tier(lane, judged[i].candidate) == 0 ||
                all[i].mediaId !in heardInBatch &&
                    // Owner 2026-12-16 (row 309): a song proven only by its language does not count when the seed's family is known, so the
                    // seed's own fill runs (within its usual page limits); with a family only the batch voted for it counts as before (M8).
                    ContextLane.tier(countLane, judged[i].candidate.copy(languageOnly = judged[i].candidate.languageOnly && lane.familyFromSeed)).let { if (styleFree) it != null else it == 0 }) &&
                (capFree || all[i].trackText().primary?.trim()?.lowercase()?.let { it in capExempt } == true || all[i].trackText().primary?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                    ?.let { a -> perArtist.merge(a, 1, Int::plus)!! <= ArtistSpacing.MAX_PER_ARTIST } ?: true)
        }
    }
    // Row 2134 (owner 2026-12-23, Marcos Witt → Pepe Aguilar; the same day «salsa cristiana» brought Héctor Lavoe, whom nothing stored
    // knew): the singers a Christian search brings that no source knows are looked up BEFORE they are judged — the ones in the queue's
    // style first, within iTunes' usual budget and one bounded wait per batch (none when nothing is left to play). A late answer is
    // read by [dropQueuedRevokedFaith]. An artist nobody knows stays, as row 503 says.
    val faithLookups = ArrayList<kotlinx.coroutines.Job>()
    var faithLate = false
    val faithLeft = ArrayList<String>()
    var faithWaitLeft = if (resumeAfterSeed || advanceIntoRadioRequested) 0L else MusicService.ENRICH_BEFORE_SCORE_MS
    suspend fun askFoundFaith(found: List<MediaItem>) {
        if (dataSaver) return
        val names = found.map { it.trackText() }.filter { t ->
            !t.artists.any { it.trim().lowercase() in ownArtists } && !christianEvidence(t) &&
                iad1tya.echo.music.reco.ArtistFaith.evidence(faithSources, christianTags, t.primary) == iad1tya.echo.music.reco.ArtistFaith.FaithEvidence()
        }.sortedBy { t -> if (styleOf(t)?.let { it in gateTarget.styles.orEmpty() } == true) 0 else 1 }
            .mapNotNull { it.primary?.trim()?.takeIf { p -> p.isNotEmpty() } }.distinctBy { it.lowercase() }
            .let { GenreCache.unanswered(service, it) }.take(FOUND_FAITH_LOOKUPS)
        if (names.isEmpty()) return
        val asking = scope.launch(Dispatchers.IO + SilentHandler) { runCatching { GenreCache.enrich(service, names, onlyWifi = true, reserved = true) } }
        faithLookups.add(asking)
        var inTime = false
        if (faithWaitLeft > 0) {
            val from = android.os.SystemClock.elapsedRealtime()
            inTime = kotlinx.coroutines.withTimeoutOrNull(faithWaitLeft) { asking.join() } != null
            faithWaitLeft -= android.os.SystemClock.elapsedRealtime() - from
            genres = runCatching { GenreCache.snapshot(service) }.getOrDefault(genres)
            faithSources = iad1tya.echo.music.reco.ArtistFaith.stored(service, genres)
        }
        // Asked again once iTunes' minute has passed: those its budget left out.
        val left = if (inTime) GenreCache.unanswered(service, names) else emptyList()
        faithLeft.addAll(if (inTime) left else names)
        if (!inTime || left.isNotEmpty()) faithLate = true
        // Counts only (AGENTS.md rule 4).
        Timber.tag(TAG).i("STYLE_GATE %s: found singers' faith asked=%d inTime=%b left=%d", site, names.size, inTime, left.size)
    }
    // Row 2194: a list full of other styles vouches for none of its songs.
    fun mixedList(songs: List<MediaItem>): Boolean = requested != null && !gateTarget.styles.isNullOrEmpty() &&
        StyleContinuity.listIsMixed(songs.map { it.trackText() }.map { styleOf(it) ?: MusicStyle.fromArtistName(it.primary) }, gateTarget.styles)
    // Row 2194: what the continuation's deeper search took from the lists of the style asked counts as listed, like this gate's own fill.
    val deeperQuery = st.continuationFill.playlistQuery.orEmpty()
    val deeperAsks = MusicStyle.stylesIn(deeperQuery)
    if (requested != null && deeperAsks.isNotEmpty() && gateTarget.styles.orEmpty().containsAll(deeperAsks)) {
        val deeper = items.filter { it.mediaId in st.continuationFill.listed }
        if (deeper.isNotEmpty() && !mixedList(deeper)) {
            val faith = gateTarget.christian && iad1tya.echo.music.playlistimport.MusicRequestIntent.namesFaith(deeperQuery)
            if (faith) askFoundFaith(deeper)
            val ids = deeper.mapTo(HashSet()) { it.mediaId }
            items.forEachIndexed { i, mi ->
                if (mi.mediaId in ids) {
                    val t = mi.trackText()
                    judged[i] = judge(mi, listed = true, faithSource = faith && !GenreLane.namesCristiano(t.text + ", " + t.artists.joinToString(", ")))
                }
            }
        }
    }
    // Row 503: a Christian context may still SEARCH at the relaxed levels (it asks for Christian songs, never for
    // anything else), so the faith gate never starves the queue.
    if (allowSearch && (!styleFree || lane.christian) && (!languageOnly || lane.christian) && exactCount() < minMatches) {
        val originContextId = radioOriginContextId
        val playedBefore = if (originContextId != null) {
            runCatching { database.radioContinuationPlayedIds(originContextId) }.getOrDefault(emptyList()).toHashSet()
        } else {
            emptySet()
        }
        val seen = HashSet(items.map { it.mediaId })
        val hideExplicit = dataStore.get(HideExplicitKey, false)
        val hideVideos = dataStore.get(HideVideoSongsKey, false) ||
            dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)
        // Same filters for every source of extra songs: the user's own settings, then the smart queue's no-repeat
        // (this session, the persistent «already served after this list» memory, unavailable songs).
        suspend fun admit(
            found: List<MediaItem>,
            fromSearch: Boolean,
            impliedStyle: String?,
            faithSource: Boolean = fromSearch && gateTarget.christian,
            genericSearch: Boolean = false,
            // Row 2194: false = nothing says these songs are of the style asked; each one has to say it itself.
            proven: Boolean = true,
        ): Int {
            val playable = found
                .filterExplicit(hideExplicit)
                .filterVideoSongs(hideVideos)
                .filterNonMusicForAutoQueue()
            if (gateTarget.era != null) {
                iad1tya.echo.music.playlistimport.MusicRequestEraYears.prefetch(
                    playable.mapNotNull { it.metadata?.album?.id }, ERA_PREFETCH_MS,
                )
            }
            // Row 592: the style a search ASKED for is only taught to the artists when the user's own request asked it.
            // Row 2194: and only by a list that names it and is not full of other styles.
            val vouched = proven && !mixedList(playable)
            if (!vouched) playable.mapTo(unvouched) { it.mediaId }
            // A Christian singer's genre says no style, so nothing would ever correct one taught only by a list.
            learnFrom(playable.map { it.trackText() }, impliedStyle = impliedStyle.takeIf { requested != null && vouched && !gateTarget.christian })
            val fresh = playable.filter { mi ->
                seen.add(mi.mediaId) &&
                    mi.mediaId !in sessionPlayedIds && mi.noRepeatLookupKey() !in sessionPlayedDedupKeys &&
                    mi.mediaId !in playedBefore &&
                    !mi.isHeardForSmartQueue(null) &&
                    !iad1tya.echo.music.utils.UnavailableSongs.isUnavailable(mi.mediaId)
            }
            if (faithSource && lane.christian) askFoundFaith(fresh)
            fresh.forEach { mi ->
                all.add(mi)
                // Row 1725 (owner 2026-12-20, «Cristiano espacio Ronaldo me lo toma como cristiano»): a Christian search also brings
                // songs that only name «Cristiano» as a person; the search proves nothing of those.
                val t = mi.trackText()
                val searchFaith = faithSource && !GenreLane.namesCristiano(t.text + ", " + t.artists.joinToString(", "))
                judged.add(judge(mi, fromSearch, searchFaith, genericSearch))
            }
            return fresh.size
        }

        // Row 1670: a learned style has no search of its own ([StyleContinuity.searchQuery]); a known one of the context is asked.
        val styles = gateTarget.styles?.filterNot { MusicStyle.isLearned(it) }
        val style = when {
            styles.isNullOrEmpty() -> null
            styles.size == 1 -> styles.first()
            else -> styles.random(randomSeedSource)
        }
        // Owner 2026-12-02 («rap cristiano y me puso salsa»): with no style known, a Christian lane asks for its genre FAMILY
        // before the bare «música cristiana», which brings every Christian genre at once; what that bare search brings with no
        // family known is filler only (genericUnknown). A secular lane with no style still has no fill search (row 440 b, rule 7).
        val familySearch = if (gateTarget.christian) familyQuery(lane.families, gateTarget.language, christian = true) else null
        // Review D1 (row 503 under a chip or a mood): what the user chose, in the seed's faith — see [steerSearchFor] (second review
        // D-1: «Relacionado» asks for the seed's style, an artist chip's finds prove nothing, a mix only when its title names a style).
        val steer = if (styleFree) {
            steerSearchFor(moodChosen, activeMoodTitle, st.chipKind, st.chipTitle, target.styles, target.language)
        } else {
            null
        }
        val styleQuery = if (steer != null) steer.query.takeUnless { steer.generic }
        else StyleContinuity.searchQuery(style, gateTarget.language, gateTarget.christian) ?: familySearch
        val query = if (steer != null) steer.query
        else styleQuery ?: if (gateTarget.christian) StyleContinuity.christianQuery(gateTarget.language) else null
        val genericQuery = styleQuery == null
        if (query != null) {
            repeat(FILL_PAGES_PER_CALL) {
                if (exactCount() >= minMatches) return@repeat
                val page = styleFillPage(query)
                fetched += admit(
                    page.items, fromSearch = true, impliedStyle = style, genericSearch = genericQuery,
                    faithSource = gateTarget.christian && steer?.provesFaith != false, proven = page.proven,
                )
            }
        }
        // Row 459 — still short (and, when the style is unknown, this is the ONLY source: «sin estilo no hay consulta
        // de relleno», row 440 b): the context's own artists and the artists next to them, before any weaker step.
        // Row 1723: with the start's style known the unproven filler no longer stays, so its artists and their neighbours are asked too.
        if (exactCount() < minMatches && (lane.extra || lane.stylesKnown)) {
            val start = all.size
            fetched += admit(laneFillPage(seedArtists) { relatedOk(it) }, fromSearch = false, impliedStyle = null)
            // Row 1723 review: the start's artists and their neighbours this fill brought are the start's, not drift.
            for (k in start until all.size) if (ownSong(all[k]) || sameStyle(all[k])) startFill.add(all[k].mediaId)
        }
    }
    // Owner 2026-12-14 («después de casi 10 canciones cambia a otro género»): see [iad1tya.echo.music.reco.NearArtists]. Only
    // for a queue that follows its seed on its own, and only with the outside sources switched on.
    val nearSeeds = if (!queueExternalSourcesHint || styleFree || languageOnly || requested != null || override != null) {
        emptyList()
    } else {
        seedArtists.map { it.first }
    }
    val nearArtists: Set<String> = if (nearSeeds.isEmpty()) emptySet() else {
        fun stored() = runCatching {
            iad1tya.echo.music.reco.DeezerRelated.relatedOf(service, nearSeeds) +
                iad1tya.echo.music.reco.ListenBrainzSimilar.relatedOf(service, nearSeeds)
        }.getOrDefault(emptySet())
        scope.launch(Dispatchers.IO + SilentHandler) {
            runCatching { iad1tya.echo.music.reco.ListenBrainzSimilar.ensure(service, nearSeeds) }
        }
        stored().ifEmpty {
            // Asked in the service's own scope, so a slow answer is never cut short; this batch waits for it, bounded, only
            // when nothing is waiting to play (same rule as the seed artist study above).
            val asking = scope.launch(Dispatchers.IO + SilentHandler) {
                runCatching { iad1tya.echo.music.reco.DeezerRelated.ensure(service, nearSeeds) }
            }
            if (site == "playQueue" || resumeAfterSeed || advanceIntoRadioRequested) {
                emptySet()
            } else {
                kotlinx.coroutines.withTimeoutOrNull(MusicService.ENRICH_BEFORE_SCORE_MS) { asking.join() }
                stored()
            }
        }
    }
    fun isNear(mi: MediaItem): Boolean = mi.trackText().artists.any {
        it.trim().lowercase() in ownArtists || iad1tya.echo.music.reco.DeezerRelated.key(it) in nearArtists
    }
    // Row 606 (owner 2026-10-31: «la cola inteligente falla con cualquier estilo, nunca lo mantiene»): the filter judges by LABELS, and what no
    // label can place used to be admitted «just in case». Those doubtful songs (steps 1-3: the style or the language is not proven) get a second
    // opinion from the AI of the Aura server; the ones it does not keep leave. Titles and artists only. Any failure (switch off, no network, slow,
    // quota) returns null and the queue goes on exactly as before, so the AI can only ever REMOVE a doubtful song, never add one.
    run {
        if (languageOnly || styleFree || requested?.let { it.styles.isNullOrEmpty() && it.language == null } == true) return@run
        val doubtful = judged.indices.filter { i ->
            val step = ContextLane.tier(lane, judged[i].candidate)
            all[i].mediaId !in heardInBatch && step != null && step >= 1
        }.take(iad1tya.echo.music.edge.EdgeJudge.MAX_CANDIDATES)
        if (doubtful.isEmpty()) return@run
        val context = (if (collection) poolTexts.take(iad1tya.echo.music.edge.EdgeJudge.MAX_CONTEXT) else listOfNotNull(anchor?.trackText()))
            .mapNotNull { t ->
                val title = t.text.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                iad1tya.echo.music.edge.EdgeJudge.Song(title, t.primary.orEmpty())
            }
        val asked = doubtful.map { i -> all[i].let { mi -> iad1tya.echo.music.edge.EdgeJudge.Song(mi.metadata?.title ?: mi.mediaMetadata.title?.toString().orEmpty(), mi.trackText().primary.orEmpty()) } }
        // Not while the music is stopped at the end of the queue waiting for this batch (or the user pressed Next into it): the
        // AI's answer can take seconds, and the local second opinion below stands in for it.
        val kept = if (resumeAfterSeed || advanceIntoRadioRequested) null else iad1tya.echo.music.edge.EdgeClient.judgeQueue(
            context, asked, gateTarget.styles.orEmpty().sorted(), gateTarget.language, gateTarget.christian,
        )
        if (kept == null) {
            // Owner 2026-12-01: «cuando la IA de la cola inteligente está desactivada, la cola no sirve; quiero que se comporte
            // como cuando está encendida». Without the AI's second opinion every style-unproven song (steps 2-3) was admitted as
            // filler. The local stand-in keeps one of them only when its artist belongs to the context, or its artist's style is
            // KNOWN and fits the lane (relatedOk alone answers yes for an unknown artist); the rest leave — but only when enough
            // songs stay, so the queue never runs dry. Steps 0-1 (style proven) are untouched, as the AI never removed them either.
            val enoughLocal = minOf(minMatches, StyleContinuity.ENOUGH_TO_DROP_UNKNOWN)
            val weak = doubtful.filter { i ->
                val step = ContextLane.tier(lane, judged[i].candidate) ?: return@filter false
                if (step < 2) return@filter false
                val t = all[i].trackText()
                val ownContext = t.artists.any { it.trim().lowercase() in ownArtists }
                val knownFit = artistStyle(t.primary) != null && relatedOk(t.primary.orEmpty())
                // A neighbour of the seed is not «nothing known»: it stays before a total stranger.
                !ownContext && !knownFit && !isNear(all[i])
            }
            // Owner 2026-12-05 («… sin IA, quiero que actúe como si estuviera activa la IA»): graded, no longer all or nothing —
            // see [ContextLane.weakestToDrop]. A candidate whose known genre family is the lane's stays before a total unknown.
            val localDrop = ContextLane.weakestToDrop(
                steps = weak.map { i -> ContextLane.tier(lane, judged[i].candidate) ?: ContextLane.MAX_TIER },
                familyFit = weak.map { i -> judged[i].candidate.family?.let { it in lane.families } == true },
                staying = judged.indices.count { i ->
                    i !in weak && all[i].mediaId !in heardInBatch && ContextLane.tier(lane, judged[i].candidate) != null
                },
                enough = enoughLocal,
            ).map { weak[it] }
            val remaining = judged.indices.count { i ->
                i !in localDrop && all[i].mediaId !in heardInBatch && ContextLane.tier(lane, judged[i].candidate) != null
            }
            doubtful.filter { it !in weak && (ownSong(all[it]) || sameStyle(all[it])) }.forEach { i -> startFill.add(all[i].mediaId) }
            if (localDrop.isNotEmpty() && remaining >= enoughLocal) {
                localDrop.forEach { i -> judged[i] = Judged(StyleContinuity.Verdict.OFF, judged[i].candidate.copy(verdict = StyleContinuity.Verdict.OFF)) }
                Timber.tag(TAG).i("STYLE_GATE %s: local second opinion asked=%d dropped=%d", site, doubtful.size, localDrop.size)
            }
            return@run
        }
        var dropped = 0
        doubtful.forEachIndexed { n, i ->
            if (n in kept) startFill.add(all[i].mediaId)
            if (n !in kept) {
                judged[i] = Judged(StyleContinuity.Verdict.OFF, judged[i].candidate.copy(verdict = StyleContinuity.Verdict.OFF))
                dropped++
            }
        }
        Timber.tag(TAG).i("STYLE_GATE %s: AI second opinion asked=%d dropped=%d", site, doubtful.size, dropped)
    }
    // Row 655: what the strict no-repeat drops afterwards never counts toward `enough` nor the widening cut.
    // Owner 2026-12-02 («también debe evaluar … año»): a song whose KNOWN year is outside the context's era ranks lower ([eraTier]).
    val styleTiers = judged.mapIndexed { i, j -> if (all[i].mediaId in heardInBatch) null else ContextLane.tier(lane, j.candidate) }
    val inEraProven = styleTiers.indices.count { i -> styleTiers[i].let { it != null && it <= 1 } && !outsideEra(i) }
    val eraLeads = contextEra != null && inEraProven >= ERA_MIN_IN_ERA
    val tiers = styleTiers.mapIndexed { i, t -> if (eraLeads) eraTier(t, outsideEra(i)) else t }
    if (contextEra != null) {
        Timber.tag(TAG).i(
            "STYLE_GATE %s: era %d-%d outside=%d inEra=%d leads=%b",
            site, contextEra.from, contextEra.to, all.indices.count { outsideEra(it) }, inEraProven, eraLeads,
        )
    }
    // With the second-to-last relaxation (languageOnly) every non-excluded candidate is welcome, best step first.
    val enough = if (languageOnly || styleFree) Int.MAX_VALUE else minOf(minMatches, StyleContinuity.ENOUGH_TO_DROP_UNKNOWN)
    val tierById = HashMap<String, Int?>()
    all.forEachIndexed { i, mi -> tierById[mi.mediaId] = tiers.getOrNull(i) }
    // Row 588: the style-unproven songs (tiers 2-3) are only the filler up to `enough`, not the whole step.
    val capped = ContextLane.capUnproven(
        ContextLane.choose(all, tiers, judged.map { lane.christian && it.candidate.christian }, enough),
        { tierById[it.mediaId] },
        enough,
    )
    // Row 1723 (owner 2026-12-20: «la cola si o si se termina desviando»): with the starting style known, no style-unproven filler.
    // Review: a correction by hand only takes out what is now OFF (it never empties the queue already there).
    val strictStyle = lane.stylesKnown && !styleFree && !languageOnly && site != "override"
    // Review: the style's own step, not the era's (a proven style out of the era is still the style).
    val styleTierById = HashMap<String, Int?>()
    all.forEachIndexed { i, mi -> styleTierById[mi.mediaId] = styleTiers.getOrNull(i) }
    fun fromStart(mi: MediaItem) = mi.mediaId in startFill || ownSong(mi) || (isNear(mi) && sameStyle(mi))
    val chosen = if (!strictStyle) capped else ContextLane.keepStyle(
        capped, { styleTierById[it.mediaId] }, ::fromStart,
        // Review: with nothing proven, the start's artists come back before any stranger.
        spare = all.filter { mi -> styleTierById[mi.mediaId] != null && fromStart(mi) && mi !in capped },
        // Owner 2026-12-21 (100 songs, «Buscar más a fondo, sin cambiar»): in the engine's batches of a queue still holding its style,
        // unproven filler never stands in — the batch comes back empty and the engine searches the style deeper first.
        holdEmpty = site == "appendSeed" && iad1tya.echo.music.reco.StyleHold.holds(gateTarget.styles, queueAddedIds.size),
    ).also { if (it.size != capped.size) Timber.tag(TAG).i("STYLE_GATE %s: strict style dropped=%d", site, capped.size - it.size) }
    // With no style named, the family alone let every style of it in: the seed's neighbours stand in for the style. Not on a
    // shaped artist-radio page, the automix nor an override (they keep what they are given); a heard song never counts.
    val kept = if (nearArtists.isEmpty() || !gateTarget.styles.isNullOrEmpty() || lane.families.isEmpty() ||
        !(allowSearch || site == "playQueue")
    ) {
        chosen
    } else {
        val narrowed = iad1tya.echo.music.reco.NearArtists.narrow(
            chosen,
            MusicService.CONTEXT_DROP_MIN_SURVIVORS,
            proof = { mi -> mi.trackText().artists.any { iad1tya.echo.music.reco.DeezerRelated.key(it) in nearArtists } },
        ) { isNear(it) && !it.isHeardForSmartQueue(null) }
        // Counts only (AGENTS.md rule 4).
        Timber.tag(TAG).i("STYLE_GATE %s: near artists=%d narrowed=%d->%d", site, nearArtists.size, chosen.size, narrowed.size)
        narrowed
    }
    // Row 1410: the kept songs that fit the session seed its next batches once the anchor is spent (never the filler playing now,
    // see RadioContinuationEngine's collectionFallbackSeed).
    // Owner 2026-12-20: after «Cambiar la cola a …» the kept songs (of the faith left behind) seed nothing; the search of the faith does.
    if (!styleFree && requested == null && !st.faithRebuilt) {
        val seeds = iad1tya.echo.music.reco.SessionStyle.keptSeeds(
            sessionPlays.filter { !it.id.isLocalMediaId() && !it.id.startsWith("http", ignoreCase = true) },
            target.styles, lane.families, ownArtists,
        )
        st.writeFor(generation) { st.keptSeeds = seeds }
    }
    // Row 1410: the candidates whose sub-genre nothing knows yet (no style in their words, no learned or tagged style, no concrete
    // iTunes genre: «Tropical», «Latin», «Salsa y Tropical»…) are asked to MusicBrainz in the background, a few per batch and per queue
    // (cached per artist, one request per second, mobile-data switch honoured). The answers judge the next batches, and the songs this
    // gate already queued that turn out to be another sub-genre leave the queue ([dropQueuedOffStyle]).
    // Row 1670: a learned style is never MusicBrainz's reason to skip the anchor, nor to ask about the fillers.
    val sessionTarget = target.styles?.filterNotTo(HashSet()) { MusicStyle.isLearned(it) }
    // Row 1463: with the session's style still unknown, the one song the user chose (the anchor of a one-song queue) is asked first,
    // before any filler: once its artist's sub-genre is known, the anchor's style locks the session from the next batch (row 599).
    // Same gates (Data Saver, mobile data inside ensureStyles), same per-queue budget, stops when the user leaves the queue.
    // Row 1465: only the song the user started from (never the filler playing now), and within the per-queue budget.
    val lookupsBefore = st.styleLookupsAsked.size
    val anchorText = if (collection) null else radioAnchorMetadata?.trackText()
    val anchorArtist = anchorText?.primary
    val anchorRoom = (STYLE_LOOKUPS_PER_QUEUE - st.styleLookupsAsked.size).coerceIn(0, 1)
    if (queueExternalSourcesHint && !dataSaver && !styleFree && requested == null && sessionTarget.isNullOrEmpty() &&
        anchorText != null && anchorArtist != null && styleOf(anchorText) == null && anchorRoom > 0
    ) {
        val unanswered = runCatching {
            iad1tya.echo.music.reco.ListenBrainzSimilar.unansweredStyles(service, listOf(anchorArtist))
        }.getOrDefault(emptyList())
        val ask = iad1tya.echo.music.reco.SessionStyle.styleLookups(unanswered, st.styleLookupsAsked, anchorRoom)
        if (ask.isNotEmpty() && st.writeFor(generation) { ask.forEach { st.styleLookupsAsked.add(iad1tya.echo.music.reco.DeezerRelated.key(it)) } } != null) {
            scope.launch(Dispatchers.IO + SilentHandler) {
                val learned = runCatching {
                    iad1tya.echo.music.reco.ListenBrainzSimilar.ensureStyles(service, ask) { queueGeneration == generation }
                }.getOrDefault(0)
                if (learned > 0) lockAnchorStyleAndDrop(generation, anchorText)
            }
        }
    }
    if (queueExternalSourcesHint && !dataSaver && !styleFree && requested == null && !sessionTarget.isNullOrEmpty()) {
        // Row 1418: an artist MusicBrainz already answered with no style is not asked again, so it takes no slot of the budget.
        val unknownArtists = runCatching {
            iad1tya.echo.music.reco.ListenBrainzSimilar.unansweredStyles(
                service,
                (kept + all).map { it.trackText() }.filter { t ->
                    !t.artists.any { it.trim().lowercase() in ownArtists } && MusicStyle.fromText(t.text) == null &&
                        artistStyle(t.primary) == null && MusicStyle.fromGenre(GenreLane.lookupGenre(genres, t.primary)).style == null
                }.mapNotNull { it.primary },
            )
        }.getOrDefault(emptyList())
        val room = (STYLE_LOOKUPS_PER_QUEUE - st.styleLookupsAsked.size).coerceAtMost(iad1tya.echo.music.reco.SessionStyle.STYLE_LOOKUPS_PER_BATCH)
        val ask = iad1tya.echo.music.reco.SessionStyle.styleLookups(unknownArtists, st.styleLookupsAsked, room)
        if (ask.isNotEmpty() && st.writeFor(generation) { ask.forEach { st.styleLookupsAsked.add(iad1tya.echo.music.reco.DeezerRelated.key(it)) } } != null) {
            scope.launch(Dispatchers.IO + SilentHandler) {
                // Row 1418: a queue the user left stops asking (and frees MusicBrainz's one-request-per-second turn for the new one).
                val learned = runCatching {
                    iad1tya.echo.music.reco.ListenBrainzSimilar.ensureStyles(service, ask) { queueGeneration == generation }
                }.getOrDefault(0)
                if (learned > 0) dropQueuedOffStyle(generation, ownArtists)
            }
        }
    }
    // Owner 2026-12-21 (registro31, «Preguntar el estilo y no adivinar»): a list or album whose songs say no style is asked about too — its
    // most frequent artists whose style nothing knows, within the same per-queue budget, gates and one-request-per-second turn. Their
    // answers give the list its style from the next batch ([StyleContinuity.collectionStyles]; row 1464 then re-judges what is queued).
    if (queueExternalSourcesHint && !dataSaver && !styleFree && requested == null && sessionTarget.isNullOrEmpty() && collection) {
        val listArtists = poolTexts.mapNotNull { it.primary?.trim()?.takeIf { p -> p.isNotEmpty() } }
            .groupingBy { iad1tya.echo.music.reco.DeezerRelated.key(it) }.eachCount().entries.sortedByDescending { it.value }
            .mapNotNull { e -> poolTexts.firstOrNull { it.primary?.let(iad1tya.echo.music.reco.DeezerRelated::key) == e.key }?.primary?.trim() }
            .filter { name -> artistStyle(name) == null && MusicStyle.fromGenre(GenreLane.lookupGenre(genres, name)).style == null }
            // Review: the list's top artists are already asked by the related-artists lookup ([nearSeeds]), with the style in the same answer.
            .filter { name -> seedArtists.none { iad1tya.echo.music.reco.DeezerRelated.key(it.first) == iad1tya.echo.music.reco.DeezerRelated.key(name) } }
        val unanswered = runCatching {
            iad1tya.echo.music.reco.ListenBrainzSimilar.unansweredStyles(service, listArtists)
        }.getOrDefault(emptyList())
        // Review: the list takes at most half of the queue's lookups, so the fillers' style and faith lookups keep the rest.
        val room = (STYLE_LOOKUPS_PER_QUEUE / 2 - st.styleLookupsAsked.size).coerceAtMost(iad1tya.echo.music.reco.SessionStyle.STYLE_LOOKUPS_PER_BATCH)
        val ask = iad1tya.echo.music.reco.SessionStyle.styleLookups(unanswered, st.styleLookupsAsked, room)
        if (ask.isNotEmpty() && st.writeFor(generation) { ask.forEach { st.styleLookupsAsked.add(iad1tya.echo.music.reco.DeezerRelated.key(it)) } } != null) {
            // Counts only (AGENTS.md rule 4).
            Timber.tag(TAG).i("STYLE_GATE %s: list style asked for artists=%d", site, ask.size)
            scope.launch(Dispatchers.IO + SilentHandler) {
                runCatching { iad1tya.echo.music.reco.ListenBrainzSimilar.ensureStyles(service, ask) { queueGeneration == generation } }
            }
        }
    }
    val keptIds = kept.mapTo(HashSet()) { it.mediaId }
    // Owner 2026-12-17 («investigar de todas las fuentes posibles»): with the seed's faith known, the candidates whose artist's faith no
    // stored source knows are asked to MusicBrainz too — its tags carry the faith in the same artist search as the style — within the
    // same per-batch and per-queue budgets, gates and one-request-per-second turn as the style lookups above. Their answers judge the
    // next batches, and (row 2134) take out the queued songs only a Christian search vouched for ([dropQueuedRevokedFaith]).
    val faithRoom = minOf(
        STYLE_LOOKUPS_PER_QUEUE - st.styleLookupsAsked.size,
        iad1tya.echo.music.reco.SessionStyle.STYLE_LOOKUPS_PER_BATCH - (st.styleLookupsAsked.size - lookupsBefore),
    )
    if (queueExternalSourcesHint && !dataSaver && requested == null && st.seedFaith != null && faithRoom > 0) {
        val unknownFaith = runCatching {
            iad1tya.echo.music.reco.ListenBrainzSimilar.unansweredStyles(
                service,
                (kept + all).map { it.trackText() }.filter { t ->
                    val evidence = iad1tya.echo.music.reco.ArtistFaith.evidence(faithSources, christianTags, t.primary)
                    !t.artists.any { it.trim().lowercase() in ownArtists } &&
                        // Row 1720 review: an artist known only by its iTunes genre (a hint) is asked too.
                        (iad1tya.echo.music.reco.ArtistFaith.vote(evidence) == null || iad1tya.echo.music.reco.ArtistFaith.onlyHints(evidence)) &&
                        !iad1tya.echo.music.reco.ArtistFaith.strongConflict(evidence)
                }.mapNotNull { it.primary },
            )
        }.getOrDefault(emptyList())
        val ask = iad1tya.echo.music.reco.SessionStyle.styleLookups(unknownFaith, st.styleLookupsAsked, faithRoom)
        if (ask.isNotEmpty() && st.writeFor(generation) { ask.forEach { st.styleLookupsAsked.add(iad1tya.echo.music.reco.DeezerRelated.key(it)) } } != null) {
            scope.launch(Dispatchers.IO + SilentHandler) {
                runCatching { iad1tya.echo.music.reco.ListenBrainzSimilar.ensureStyles(service, ask) { queueGeneration == generation } }
                if (lane.christian) dropQueuedRevokedFaith(generation, ownArtists, keptIds)
            }
        }
    }
    if (faithLate) scope.launch(Dispatchers.IO + SilentHandler) {
        faithLookups.forEach { it.join() }
        dropQueuedRevokedFaith(generation, ownArtists, keptIds)
        val left = GenreCache.unanswered(service, faithLeft)
        if (left.isEmpty()) return@launch
        kotlinx.coroutines.delay(ITUNES_WINDOW_MS)
        if (queueGeneration != generation) return@launch
        runCatching { GenreCache.enrich(service, left, onlyWifi = true, reserved = true) }
        dropQueuedRevokedFaith(generation, ownArtists, keptIds)
    }
    st.writeFor(generation) {
        if (st.gatedIds.size > GATED_IDS_CAP) st.gatedIds.clear()
        kept.forEach { st.gatedIds.add(it.mediaId) }
        if (st.admissions.size > GATED_IDS_CAP) st.admissions.clear()
        kept.forEach { st.admissions[it.mediaId] = "t${tierById[it.mediaId] ?: "-"}/${basisById[it.mediaId] ?: "?"}" }
        st.lastTarget = "styles=${gateTarget.styles?.map { MusicStyle.logId(it) }?.sorted()?.joinToString("+") ?: "unknown"} lang=${gateTarget.language ?: "unknown"} christian=${gateTarget.christian}"
    }
    // Counts and style/family ids only — never a title, artist or id (AGENTS.md rule 4).
    Timber.tag(TAG).i("STYLE_GATE_BASIS %s: kept by %s", site, kept.groupingBy { basisById[it.mediaId] ?: "?" }.eachCount().entries.sortedBy { it.key }.joinToString(" ") { "${it.key}=${it.value}" }.ifEmpty { "nothing" })
    Timber.tag(TAG).i(
        "STYLE_GATE %s: styles=%s lang=%s christian=%b override=%s match=%d unknown=%d off=%d fetched=%d kept=%d " +
            "mixed=%b families=%s steps=%s never=%d only=%b",
        site,
        gateTarget.styles?.map { MusicStyle.logId(it) }?.sorted()?.joinToString("+") ?: "unknown",
        gateTarget.language ?: "unknown",
        gateTarget.christian,
        override?.let { it::class.simpleName } ?: "none",
        judged.count { it.verdict == StyleContinuity.Verdict.MATCH },
        judged.count { it.verdict == StyleContinuity.Verdict.UNKNOWN },
        judged.count { it.verdict == StyleContinuity.Verdict.OFF },
        fetched,
        kept.size,
        lane.mixed,
        lane.families.sorted().joinToString("+").ifEmpty { "none" },
        (0..ContextLane.MAX_TIER).joinToString("/") { step -> tiers.count { it == step }.toString() },
        tiers.count { it == null },
        languageOnly,
    )
    // Row 1723 follow-up: a relaxed batch whose every song is still proven in the held style let nothing go.
    if (languageOnly && !styleFree && !target.styles.isNullOrEmpty()) {
        val offStyle = kept.filterNot { mi -> fromStart(mi) || styleOrLearned(mi.trackText())?.let { it in target.styles.orEmpty() } == true }
            .mapTo(HashSet()) { it.mediaId }
        st.writeFor(generation) { st.styleLetGo = offStyle.isNotEmpty(); st.styleLetGoIds = offStyle }
    }
    kept
}

/**
 * Row 1410 — the songs this gate already queued (after the next one while the crossfade has it preloaded or is fading into it, row
 * 1460; row 1423: in PLAY order, so in shuffle too) whose sub-genre is
 * now KNOWN to be another than every one of the session's styles leave the queue ([iad1tya.echo.music.reco.SessionStyle.offStyleQueued]:
 * a parent/related style, an unknown one or the context's own artists stay). Row 1416: the session's styles are read when the answer
 * arrives (a style the user's listening added meanwhile, or their correction, counts), not when the lookup started. The user's own
 * songs are never touched: only ids the gate let in. Runs after a style lookup learned something; stored data only.
 */
private suspend fun MusicService.dropQueuedOffStyle(generation: Int, ownArtists: Set<String>, skipped: Set<String>? = null) {
    val st = exactStyle
    // Row 1424: the user's exact correction judges even before the queue's own styles are known.
    // Row 1672: called for the styles two skips in a row put out ([skipped]), only those leave (under a request or a chip too).
    val styles = if (skipped != null) null else StyleContinuity.applyOverride(
        StyleContinuity.Target(st.lockedStyles?.takeIf { it.isNotEmpty() }, null, false),
        st.override,
    ).styles
    if (styles.isNullOrEmpty() && skipped.isNullOrEmpty()) return
    val tail = withContext(Dispatchers.Main) {
        if (queueGeneration != generation) return@withContext null
        // Row 1460: the next song is spared only while the crossfade has it preloaded or is fading into it (as the user's correction).
        val spareNext = isCrossfading || fadingPlayer != null || secondaryPlayer != null
        indicesInPlayOrder(forward = true).orEmpty().drop(if (spareNext) 1 else 0)
            .map { player.getMediaItemAt(it) }.filter { it.mediaId in st.gatedIds }
    } ?: return
    if (tail.isEmpty()) return
    val service = this
    val genres = runCatching { GenreCache.snapshot(service) }.getOrDefault(emptyMap())
    val tags = runCatching { ArtistTagStyles.snapshot(service) }.getOrDefault(emptyMap())
    val memory = runCatching { ArtistStyleMemory.snapshot(service) }.getOrDefault(emptyMap())
    val tagStyles = runCatching { iad1tya.echo.music.reco.ListenBrainzSimilar.styleSnapshot(service) }.getOrDefault(emptyMap())
    val queued = tail.map { mi ->
        val t = mi.trackText()
        val key = ArtistStyleMemory.key(t.primary)
        val learned = key?.let { tags[it] } ?: ArtistStyleMemory.styleOf(memory, t.primary) ?: key?.let { tagStyles[it] }
        iad1tya.echo.music.reco.SessionStyle.Queued(
            mi.mediaId,
            StyleContinuity.trackStyle(t.text, learned, GenreLane.lookupGenre(genres, t.primary))
                ?: MusicStyle.learnedFromGenre(GenreLane.lookupGenre(genres, t.primary)),
            t.artists.any { it.trim().lowercase() in ownArtists },
        )
    }
    val drop = iad1tya.echo.music.reco.SessionStyle.offStyleQueued(queued, styles) +
        iad1tya.echo.music.reco.SkipRunStyle.queuedOut(queued, skipped.orEmpty())
    if (drop.isEmpty()) return
    withContext(Dispatchers.Main) {
        if (queueGeneration != generation) return@withContext
        val nextBefore = indicesInPlayOrder(forward = true)?.firstOrNull()?.let { player.getMediaItemAt(it).mediaId }
        val removed = removeQueuedAfterCurrent(drop, spareNext = isCrossfading || fadingPlayer != null || secondaryPlayer != null)
        val nextAfter = indicesInPlayOrder(forward = true)?.firstOrNull()?.let { player.getMediaItemAt(it).mediaId }
        // Counts only (AGENTS.md rule 4).
        Timber.tag(TAG).i("STYLE_GATE off-style queued songs left the queue: removed=%d of %d", removed, tail.size)
        // Row 1468: not while one song repeats. Row 1458: a radio that still has pages is continued by loading its next page
        // HERE — pagination only runs on a song change, which an emptied queue never reaches — and before scheduleCrossfade,
        // which would otherwise re-seed on its own.
        val emptied = removed > 0 && !player.hasNextMediaItem() && player.repeatMode != Player.REPEAT_MODE_ONE
        if (emptied && currentQueue.hasNextPage()) {
            maybeLoadMoreQueuePages(isRepeatTransition = false)
        } else if (emptied) {
            startRadioSeamlessly()
        } else if (removed > 0 && nextAfter != nextBefore) {
            scheduleCrossfade()
        }
    }
}

/**
 * Row 1672 (owner 2026-12-18, «Saltos que enseñan más rápido») — the styles of [run], songs skipped early one right after another,
 * read with the stored knowledge. When they are KNOWN and the same, and none of the seed's own styles (the queue's locked ones, the
 * song or list it started from) nor of what the user asked for (a typed request, an exact or similar correction, a chip's own
 * words), that style is out for the rest of this queue: the gate keeps it out of later batches ([iad1tya.echo.music.reco.SkipRunStyle.keepsOut])
 * and the songs of it the gate already queued leave. Stored data only, no network; a style id and counts in the log.
 */
private suspend fun MusicService.excludeSkipRunStyle(generation: Int, run: List<iad1tya.echo.music.models.MediaMetadata>) {
    val st = exactStyle
    if (queueGeneration != generation) return
    val service = this
    val genres = runCatching { GenreCache.snapshot(service) }.getOrDefault(emptyMap())
    val tags = runCatching { ArtistTagStyles.snapshot(service) }.getOrDefault(emptyMap())
    val memory = runCatching { ArtistStyleMemory.snapshot(service) }.getOrDefault(emptyMap())
    val tagStyles = runCatching { iad1tya.echo.music.reco.ListenBrainzSimilar.styleSnapshot(service) }.getOrDefault(emptyMap())
    fun styleOf(t: TrackText): String? {
        val key = ArtistStyleMemory.key(t.primary)
        val learned = key?.let { tags[it] } ?: ArtistStyleMemory.styleOf(memory, t.primary) ?: key?.let { tagStyles[it] }
        // Row 1670: a style learned from an unknown genre counts like a known one here.
        return StyleContinuity.trackStyle(t.text, learned, GenreLane.lookupGenre(genres, t.primary))
            ?: MusicStyle.learnedFromGenre(GenreLane.lookupGenre(genres, t.primary))
    }
    val seed = listOfNotNull(radioAnchorMetadata) + radioSeedPool
    val requested = iad1tya.echo.music.reco.RequestStyleTargets.get(radioOriginContextId)
    val kept = st.lockedStyles.orEmpty() + seed.mapNotNull { styleOf(it.trackText()) } + requested?.styles.orEmpty() +
        StyleContinuity.applyOverride(StyleContinuity.Target(st.lockedStyles, null, false), st.override).styles.orEmpty() +
        listOfNotNull(st.chipTitle?.takeIf { st.chipSteered }?.let { MusicStyle.fromText(it) })
    val style = iad1tya.echo.music.reco.SkipRunStyle.excluded(run.map { styleOf(it.trackText()) }, kept) ?: return
    if (st.writeFor(generation) { queueGeneration == generation && st.skipRunStyles.add(style) } != true) return
    // A style id and a count only (AGENTS.md rule 4).
    Timber.tag(TAG).i("STYLE_GATE two skips in a row: style=%s out for this queue (out=%d)", MusicStyle.logId(style), st.skipRunStyles.size)
    dropQueuedOffStyle(generation, seed.flatMap { it.artists }.map { it.name.trim().lowercase() }.toHashSet(), skipped = setOf(style))
}

/**
 * Rows 1463-1464 — the anchor's sub-genre arrived (its own lookup, the seed study) after a batch was already queued under the
 * family alone: the session's style locks now exactly as the next batch would lock it (row 599: the anchor's own style, only while
 * none is locked; never under a request, a chip or a mood), and what the gate queued meanwhile is re-judged at once instead of at
 * the next batch. Stored data only; nothing is logged here.
 */
private suspend fun MusicService.lockAnchorStyleAndDrop(generation: Int, anchor: TrackText) {
    val st = exactStyle
    val requested = iad1tya.echo.music.reco.RequestStyleTargets.get(radioOriginContextId)
        ?.takeIf { !it.styles.isNullOrEmpty() || it.language != null || it.era != null }
    if (queueGeneration != generation || st.chipSteered || activeMoodParams != null || requested != null) return
    // Row 1670: a learned style gives way to the anchor's known one.
    if (st.lockedStyles.let { it == null || it.all { s -> MusicStyle.isLearned(s) } }) {
        val service = this
        val genres = runCatching { GenreCache.snapshot(service) }.getOrDefault(emptyMap())
        val tags = runCatching { ArtistTagStyles.snapshot(service) }.getOrDefault(emptyMap())
        val memory = runCatching { ArtistStyleMemory.snapshot(service) }.getOrDefault(emptyMap())
        val tagStyles = runCatching { iad1tya.echo.music.reco.ListenBrainzSimilar.styleSnapshot(service) }.getOrDefault(emptyMap())
        val key = ArtistStyleMemory.key(anchor.primary)
        val learned = key?.let { tags[it] } ?: ArtistStyleMemory.styleOf(memory, anchor.primary) ?: key?.let { tagStyles[it] }
        val style = StyleContinuity.trackStyle(anchor.text, learned, GenreLane.lookupGenre(genres, anchor.primary)) ?: return
        st.writeFor(generation) { if (st.lockedStyles.let { it == null || it.all { s -> MusicStyle.isLearned(s) } }) st.lockedStyles = setOf(style) }
    }
    if (st.gatedIds.isEmpty()) return
    dropQueuedOffStyle(generation, anchor.artists.map { it.trim().lowercase() }.toHashSet())
}

/**
 * Row 1423 — removes the songs [ids] queued after the current one in PLAY order (shuffle-aware), highest index first so the indices
 * read stay valid; never the current one, and never the next one when [spareNext]. Main thread. How many left.
 */
private fun MusicService.removeQueuedAfterCurrent(ids: Set<String>, spareNext: Boolean): Int {
    val upcoming = indicesInPlayOrder(forward = true) ?: return 0
    val next = upcoming.firstOrNull()
    val targets = upcoming.filter { !(spareNext && it == next) && player.getMediaItemAt(it).mediaId in ids }.sortedDescending()
    // Row 1428: a preloaded incoming crossfade player holds a COPY of this queue that becomes the live one at the swap; while it
    // still mirrors it, the same songs leave the copy too (so they do not come back after the swap) and the preload stays
    // reusable (no late rebuild, row 1260). Never its current (the next) song.
    val sec = secondaryPlayer?.takeIf { s ->
        !isCrossfading && secondaryTimelineVersion == timelineVersion && s.mediaItemCount == player.mediaItemCount &&
            s.currentMediaItemIndex !in targets && targets.all { s.getMediaItemAt(it).mediaId == player.getMediaItemAt(it).mediaId }
    }
    // Row 1461: a removal keeps the shuffle order (media3 takes the song out of it), so only the removal's own «stale» mark goes,
    // as TASTE_REACT does: the next song boundary does not re-draw the order.
    val shuffleStaleBefore = shuffleOrderStale
    targets.forEach { player.removeMediaItem(it) }
    if (targets.isNotEmpty()) shuffleOrderStale = shuffleStaleBefore
    if (sec != null && targets.isNotEmpty()) {
        targets.forEach { sec.removeMediaItem(it) }
        secondaryTimelineVersion = timelineVersion
    }
    // Row 1466: a preloaded copy that no longer mirrors the queue is dropped now (the swap does not check it), never mid-fade.
    if (sec == null && targets.isNotEmpty() && secondaryPlayer != null && !isCrossfading) scheduleCrossfade()
    return targets.size
}

/** Row 2192: [ids] leave the queue after the current song, as [removeQueuedAfterCurrent] does it. Main thread. */
internal fun MusicService.takeOutOfQueue(ids: Set<String>): Int = removeQueuedAfterCurrent(ids, spareNext = false)

/**
 * Row 459 — songs of the context's OWN artists and of the artists YouTube lists next to them (the «Fans might also
 * like» shelf of their page), for the lane when the exact steps are short and the style gives no search to run.
 * Bounded twice: at most [LANE_FILL_REQUESTS_PER_CALL] artist pages per call and [LANE_FILL_REQUEST_BUDGET] per queue
 * ([ExactStyleState.laneFillRequests]); what a page brings is kept in [ExactStyleState.laneFillPool] and drawn from
 * one batch after another, so a long session re-reads nothing. The songs are judged like any other candidate
 * afterwards (language, family, no-repeat); [relatedOk] only spares a request for an artist the app already knows
 * to be in another language / style.
 */
private suspend fun MusicService.laneFillPage(
    generation: Int,
    seedArtists: List<Pair<String, String?>>,
    relatedOk: (String) -> Boolean,
): List<MediaItem> {
    val st = exactStyle
    if (st.laneFillPool.isEmpty()) {
        var spent = 0
        suspend fun page(browseId: String): com.music.innertube.pages.ArtistPage? {
            if (st.laneFillRequests >= LANE_FILL_REQUEST_BUDGET || spent >= LANE_FILL_REQUESTS_PER_CALL) return null
            if (st.writeFor(generation) { st.laneFillFetched.add(browseId) } != true) return null
            // Row 999: the seed artist's page read for its style in this queue is not asked for again.
            st.seedArtistPage?.takeIf { it.first == browseId }?.let { return it.second }
            if (st.writeFor(generation) { st.laneFillRequests++ } == null) return null
            spent++
            return YouTube.artist(browseId).getOrNull()
        }
        fun com.music.innertube.pages.ArtistPage.songs(): List<SongItem> =
            sections.firstOrNull { s -> s.items.isNotEmpty() && s.items.all { it is SongItem } }
                ?.items?.filterIsInstance<SongItem>()?.take(LANE_FILL_SONGS_PER_ARTIST).orEmpty()
        val related = ArrayList<ArtistItem>()
        for ((_, id) in seedArtists) {
            val browseId = id?.takeIf { it.startsWith("UC") } ?: continue
            val artistPage = page(browseId) ?: continue
            st.writeFor(generation) { artistPage.songs().forEach { st.laneFillPool.add(it.toMediaItem()) } }
            artistPage.sections.firstOrNull { s -> s.items.isNotEmpty() && s.items.all { it is ArtistItem } }
                ?.items?.filterIsInstance<ArtistItem>()?.let { related.addAll(it) }
        }
        // Row 1676 (owner 2026-12-18, «Después de X sueles poner Y»): the artists the user himself put after the playing song's artist
        // (at least twice) come before YouTube's neighbours, inside the same pages ([LANE_FILL_RELATED_ARTISTS] per call, the queue's
        // [LANE_FILL_REQUEST_BUDGET]): no request more. Never one he marked «No recomendar»; their songs are judged like any other.
        val seedIds = seedArtists.mapNotNull { it.second }.toHashSet()
        val playing = currentMediaMetadata.value
        val chained = runCatching {
            iad1tya.echo.music.reco.SongChainMemory.learnedAfter(this, playing?.id, playing?.artists?.firstOrNull()?.name).artistIds
        }.getOrDefault(emptyList())
        val blocked = if (chained.isEmpty()) emptySet() else runCatching { dislikeStore.snapshot().artists }.getOrDefault(emptySet())
        val neighbours = (
            chained.filter { (name, id) -> id.startsWith("UC") && id !in seedIds && id !in blocked && relatedOk(name) }.map { it.second } +
                related.filter { it.id.startsWith("UC") && relatedOk(it.title) }.map { it.id }
            )
            .distinct()
            .take(LANE_FILL_RELATED_ARTISTS)
        for (artistId in neighbours) {
            val artistPage = page(artistId) ?: break
            st.writeFor(generation) { artistPage.songs().forEach { st.laneFillPool.add(it.toMediaItem()) } }
        }
    }
    return st.writeFor(generation) { generateSequence { st.laneFillPool.poll() }.take(LANE_FILL_TAKE).toList() }.orEmpty()
}

/**
 * Row 1725 — the tapped song as the queue's own copy of it knows it: a row tapped from a list can carry its artists without their
 * channel ids, and without them neither the seed study nor the lane fill can ask the artist's page. Only the same song, and only when
 * the copy has the ids the tapped row lacks; anything else returns [anchor] as it was. Pure.
 */
internal fun anchorWithArtistIds(
    anchor: iad1tya.echo.music.models.MediaMetadata,
    full: iad1tya.echo.music.models.MediaMetadata?,
): iad1tya.echo.music.models.MediaMetadata {
    if (anchor.artists.firstOrNull()?.id?.startsWith("UC") == true) return anchor
    if (full == null || full.id != anchor.id) return anchor
    // Only the ids: the names stay the tapped row's. The same name first, else the same place when both list as many artists.
    val artists = anchor.artists.mapIndexed { i, a ->
        if (a.id?.startsWith("UC") == true) return@mapIndexed a
        val match = full.artists.firstOrNull { it.name.trim().equals(a.name.trim(), ignoreCase = true) }
            ?: full.artists.getOrNull(i)?.takeIf { full.artists.size == anchor.artists.size }
        match?.id?.takeIf { it.startsWith("UC") }?.let { a.copy(id = it) } ?: a
    }
    return if (artists.firstOrNull()?.id?.startsWith("UC") == true) anchor.copy(artists = artists) else anchor
}

/**
 * Row 999 — starts, once per queue, the reading of the SEED artist's page ([studySeedArtist], in the background): the most
 * frequent artist of a collection, or the anchor's. Returns that reading while it runs (null when there is nothing to read).
 * Called by the gate and, for a tapped song, next to its genre lookups (second review D-2).
 */
internal fun MusicService.startSeedArtistStudy(
    anchor: iad1tya.echo.music.models.MediaMetadata?,
    pool: List<iad1tya.echo.music.models.MediaMetadata>,
    collection: Boolean,
    generation: Int,
): kotlinx.coroutines.Job? {
    val st = exactStyle
    return st.writeFor(generation) {
        // Row 1725: a seed with no channel id no longer spends the queue's one study (the same song may come back with its ids).
        val seed = if (collection && pool.isNotEmpty()) {
            pool.mapNotNull { it.artists.firstOrNull()?.let(ownFileSeeds::withChannel) }.filter { it.id?.startsWith("UC") == true }
                .groupBy { it.name.trim().lowercase() }.maxByOrNull { it.value.size }?.value?.first()
        } else {
            anchor?.artists?.firstOrNull()?.let(ownFileSeeds::withChannel)?.takeIf { it.id?.startsWith("UC") == true }
        }
        val seedId = seed?.id
        if (seed == null || seedId == null) {
            // Only the song the user started from (or the collection) waits for its ids; any other anchor spends the study as before.
            if (!(collection && pool.isNotEmpty()) && anchor?.id != radioAnchorMetadata?.id) {
                st.seedStudied.set(true)
            } else if (!st.seedStudied.get() && st.seedStudyNoIdLogged.compareAndSet(false, true)) {
                Timber.tag(TAG).i("STYLE_GATE seed study skipped: reason=no-artist-id collection=%b", collection)
            }
        } else if (st.seedStudied.compareAndSet(false, true)) {
            run {
                // Row 1410: next to the page, the seed artist's SUB-GENRE by its MusicBrainz tags (iTunes files many only as «Tropical»,
                // «Latin»: a family, no style), in the same job so every bounded wait on the study waits for it too. Cached per artist.
                // The song the user started from (never a filler playing now, row 1465), for the lock when the study ends.
                val studiedAnchor = anchor?.takeIf { !collection && it.id == radioAnchorMetadata?.id }?.trackText()
                st.seedStudy = scope.launch(Dispatchers.IO + SilentHandler) {
                    val styleLookup = if (queueExternalSourcesHint && !dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)) {
                        launch {
                            runCatching {
                                iad1tya.echo.music.reco.ListenBrainzSimilar.ensureStyles(this@startSeedArtistStudy, listOf(seed.name)) {
                                    queueGeneration == generation
                                }
                            }
                        }
                    } else {
                        null
                    }
                    studySeedArtist(seed.name, seedId, generation)
                    styleLookup?.join()
                    if (studiedAnchor != null) lockAnchorStyleAndDrop(generation, studiedAnchor)
                    if (studiedAnchor != null) scope.launch(Dispatchers.IO + SilentHandler) { startFaithFromSeed(generation, studiedAnchor) }
                }
            }
        }
        st.seedStudy?.takeIf { it.isActive }
    }
}

/**
 * Row 2191 (owner 2026-12-23, José «Papo» Rivera: «me cambió la cola a secular, a cristiana…») — the singer the queue was started from is
 * known to be Christian once the study ends: the queue is Christian from here on, as [exactStyleFilter] decides it from its batches, what
 * it had already queued by singers known secular leaves, and «Siguiendo: …» says so. Never over the user's correction, a request, a chip
 * or a mood. Stored data only; nothing is logged here.
 */
private suspend fun MusicService.startFaithFromSeed(generation: Int, anchor: TrackText) {
    val st = exactStyle
    val requested = iad1tya.echo.music.reco.RequestStyleTargets.get(radioOriginContextId)
    if (queueGeneration != generation || st.chipSteered || activeMoodParams != null || requested != null || st.startFaith == true) return
    val service = this
    val genres = runCatching { GenreCache.snapshot(service) }.getOrDefault(emptyMap())
    val christianTags = runCatching { ArtistTagStyles.christianSnapshot(service) }.getOrDefault(emptyMap())
    val sources = iad1tya.echo.music.reco.ArtistFaith.stored(service, genres)
    if (iad1tya.echo.music.reco.ArtistFaith.of(sources, christianTags, anchor.primary) != true) return
    val decided = st.writeFor(generation) {
        if (st.faithOverride != null) return@writeFor false
        st.startFaithDecided = true
        st.startFaith = true
        st.faithSeen = true
        st.seedFaith = true
        st.follow.value = st.follow.value?.copy(christian = true)
        true
    } == true
    if (!decided) return
    // The queue's own list, or a batch judged before this was known, may still be on its way.
    var waited = 0
    while (initialLoadPendingGeneration == generation && waited++ < BATCH_LANDS_CHECKS) kotlinx.coroutines.delay(BATCH_LANDS_MS)
    dropQueuedProvenSecular(generation)
    kotlinx.coroutines.delay(BATCH_LANDS_MS * BATCH_LANDS_CHECKS)
    dropQueuedProvenSecular(generation)
}

/**
 * Row 999 — reads the seed artist's page and learns from it ([iad1tya.echo.music.reco.SeedArtistStudy]): nothing when it was read
 * this week; the artist screen's saved copy ([iad1tya.echo.music.utils.ArtistPageCache], row 992) when there is one; otherwise one
 * request — never offline, never with Data Saver on. Runs in the background; what it learns is on disk for every later batch.
 */
private suspend fun MusicService.studySeedArtist(name: String, browseId: String, generation: Int) {
    // Row 1725: every way out says why in the log (a reason only, AGENTS.md rule 4).
    runCatching { iad1tya.echo.music.reco.SeedArtistStudy.isFresh(this, browseId) }.getOrNull().let { fresh ->
        if (fresh != false) Timber.tag(TAG).i("STYLE_GATE seed study skipped: reason=%s", if (fresh == null) "fresh-check-failed" else "fresh")
    }
    if (runCatching { iad1tya.echo.music.reco.SeedArtistStudy.isFresh(this, browseId) }.getOrDefault(true)) return
    val page = runCatching { iad1tya.echo.music.utils.ArtistPageCache.load(this, browseId) }.getOrNull() ?: run {
        val offline = !isNetworkConnected.value || dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)
        if (offline) Timber.tag(TAG).i("STYLE_GATE seed study skipped: reason=offline-or-data-saver")
        if (!isNetworkConnected.value || dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)) return
        YouTube.artist(browseId).getOrNull()
    } ?: run {
        Timber.tag(TAG).i("STYLE_GATE seed study skipped: reason=page-failed")
        return
    }
    // The lane fill of this same queue reuses it instead of asking again (review M6).
    if (queueGeneration == generation) exactStyle.seedArtistPage = browseId to page
    val titles = seedCatalogueTitles(page, browseId, name)
    // Row 2134: one title or album is one piece of evidence, also when the page is read again next week.
    val said = seedCatalogue(page, browseId, name).mapNotNull { (title, album) ->
        val style = MusicStyle.fromText(listOfNotNull(title, album).joinToString(" ")) ?: return@mapNotNull null
        ArtistStyleMemory.evidenceOf(title, album, style)?.let { style to it }
    }
    runCatching { ArtistStyleMemory.learn(this, said.map { name to it.first }, said.map { it.second }) }
    runCatching { ArtistLanguageMemory.learn(this, titles.mapNotNull { t -> ContextLane.languageOfText(t)?.let { name to it } }) }
    // Owner 2026-12-17 («investigar de todas las fuentes posibles»): a page with no description of its own is read through the
    // artist's encyclopaedia summary — Wikipedia, chosen as «Acerca de» chooses it ([iad1tya.echo.music.utils.ArtistBioFallback.fetch]:
    // the artist's own page, or one that names this page's songs; never a namesake's). Never offline, with Data Saver on or with the
    // queue's outside sources off; once per study (a week per artist).
    val summary = if (!page.description.isNullOrBlank() || !queueExternalSourcesHint || !isNetworkConnected.value ||
        dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)
    ) {
        null
    } else {
        try {
            iad1tya.echo.music.utils.ArtistBioFallback.fetch(
                name,
                iad1tya.echo.music.utils.resolveAppLanguageTag(this),
                evidence = iad1tya.echo.music.utils.ArtistBioFallback.evidenceOf(page),
            ).bio?.text
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
    // Row 1720 (owner 2026-12-20): the artist's lyrics already on the phone too (no request).
    val lyrics = try {
        database.artistLyrics(browseId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }
    val christian = iad1tya.echo.music.reco.SeedArtistStudy.christianBio(page.description) ||
        iad1tya.echo.music.reco.SeedArtistStudy.christianCatalogue(titles) ||
        iad1tya.echo.music.reco.SeedArtistStudy.christianBio(summary) ||
        iad1tya.echo.music.reco.SeedArtistStudy.christianLyrics(lyrics) ||
        iad1tya.echo.music.reco.SeedArtistStudy.christianLabels(seedCatalogue(page, browseId, name))
    // Review 2026-12-16 (rows 999/554): secular only when the page SAYS so, never because nothing Christian was read.
    val faith = when {
        christian -> true
        iad1tya.echo.music.reco.SeedArtistStudy.secularBio(page.description, titles) -> false
        iad1tya.echo.music.reco.SeedArtistStudy.secularBio(summary, titles) -> false
        else -> null
    }
    // Row 2191: nothing of theirs says it either way: the artists YouTube lists next to them do.
    val circle = if (faith == null) faithOfNeighbours(page, name) else null
    runCatching { iad1tya.echo.music.reco.SeedArtistStudy.record(this, browseId, name, faith ?: circle?.takeIf { it }, circleSecular = circle == false) }
    // Counts and flags only (AGENTS.md rule 4).
    Timber.tag(TAG).i("STYLE_GATE seed artist studied: titles=%d summary=%b lyrics=%d faith=%s circle=%s", titles.size, summary != null, lyrics.size, faith, circle)
}

/**
 * Row 2191 — what the artists of the page's own «Fans might also like» shelf say of its faith ([ArtistFaith.ofCircle]), when no strong
 * source knows the seed: at most [CIRCLE_LOOKUPS] of them are looked up, once a week per seed; nothing with the outside sources off,
 * offline or with Data Saver on. Null = they say nothing.
 */
private suspend fun MusicService.faithOfNeighbours(page: com.music.innertube.pages.ArtistPage, name: String): Boolean? {
    val service = this
    val names = page.sections.firstOrNull { s -> s.items.isNotEmpty() && s.items.all { it is ArtistItem } }
        ?.items.orEmpty().map { it.title }.filter { it.isNotBlank() && !it.trim().equals(name.trim(), ignoreCase = true) }.take(CIRCLE_ARTISTS)
    if (names.isEmpty()) return null
    val christianTags = runCatching { ArtistTagStyles.christianSnapshot(service) }.getOrDefault(emptyMap())
    fun evidence(genres: Map<String, String>, artists: List<String>): List<iad1tya.echo.music.reco.ArtistFaith.FaithEvidence> {
        val sources = iad1tya.echo.music.reco.ArtistFaith.stored(service, genres)
        return artists.map { iad1tya.echo.music.reco.ArtistFaith.evidence(sources, christianTags, it) }
    }
    val before = runCatching { GenreCache.snapshot(service) }.getOrDefault(emptyMap())
    if (evidence(before, listOf(name)).any { !iad1tya.echo.music.reco.ArtistFaith.onlyHints(it) }) return null
    val unknown = names.zip(evidence(before, names)).filter { (_, e) -> iad1tya.echo.music.reco.ArtistFaith.vote(e) == null }.map { it.first }
    if (unknown.isNotEmpty() && queueExternalSourcesHint && isNetworkConnected.value &&
        !dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)
    ) {
        try {
            GenreCache.enrich(service, unknown.take(CIRCLE_LOOKUPS), onlyWifi = true, reserved = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // What is stored already answers.
        }
    }
    val after = runCatching { GenreCache.snapshot(service) }.getOrDefault(before)
    return iad1tya.echo.music.reco.ArtistFaith.ofCircle(evidence(after, names))
}

private const val CIRCLE_ARTISTS = 10
private const val CIRCLE_LOOKUPS = 6

private val GUEST_SHELVES = listOf("Aparece en", "Appears on", "Featured on")

/**
 * Review M6 — the artist's OWN titles on its page: its songs (where it is one of the credited artists) and its albums and singles
 * (credited to it, or listed with no artist, as its own shelves are), before the shelf of related artists; never playlists or
 * other artists' albums.
 */
internal fun seedCatalogueTitles(page: com.music.innertube.pages.ArtistPage, browseId: String, name: String): List<String> =
    seedCatalogue(page, browseId, name).map { (title, album) -> listOfNotNull(title, album).joinToString(" ") }

/** [seedCatalogueTitles] with each song's album apart (row 2134). */
private fun seedCatalogue(page: com.music.innertube.pages.ArtistPage, browseId: String, name: String): List<Pair<String, String?>> {
    val key = name.trim().lowercase()
    fun ours(artists: List<com.music.innertube.models.Artist>?): Boolean =
        artists.isNullOrEmpty() || artists.any { it.id == browseId || it.name.trim().lowercase() == key }
    // The shelves after «Fans might also like» (a shelf of artists) are about other artists; «Aparece en» (the artist screen's saved
    // copy merges its guest songs there) is other artists' songs.
    return page.sections.takeWhile { s -> !(s.items.isNotEmpty() && s.items.all { it is ArtistItem }) }
        .filterNot { s -> GUEST_SHELVES.any { s.title.trim().equals(it, ignoreCase = true) } }
        .flatMap { it.items }.mapNotNull { item ->
        when (item) {
            is SongItem -> item.takeIf { it.artists.isNotEmpty() && ours(it.artists) }
                ?.let { it.title to it.album?.name }
            is com.music.innertube.models.AlbumItem -> (item.title to null as String?).takeIf { ours(item.artists) }
            else -> null
        }
    }.distinct()
}

/**
 * Fila 356, punto 2 — more songs of the style: from the playlists PEOPLE made of it (featured + community,
 * shuffled, one playlist per page so the variety is real and nothing repeats), and only once those run out
 * from YouTube's song search for the same words. Row 2194: only playlists whose title says that music ([StyleContinuity.listAnswers]).
 */
private suspend fun MusicService.styleFillPage(query: String, st: FillCursor = exactStyle.styleFill): FillPage {
    var asked = true
    if (st.playlistQuery != query) {
        st.playlistQuery = query
        st.playlistCursor = 0
        st.unread = emptyList()
        st.listed = emptySet()
        st.playlistIds = try {
            val featured = YouTube.search(query, YouTube.SearchFilter.FILTER_FEATURED_PLAYLIST).getOrNull()?.items
            val community = YouTube.search(query, YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST).getOrNull()?.items
            asked = featured != null && community != null
            val found = (featured.orEmpty() + community.orEmpty()).filterIsInstance<PlaylistItem>()
            val lists = found.filter { StyleContinuity.listAnswers(it.title, query) }
                .ifEmpty { found.filter { StyleContinuity.listAnswers(it.title, query, withOthers = true) } }
            lists.map { it.id }.distinct().take(FILL_PLAYLISTS).shuffled(randomSeedSource)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).w("STYLE_GATE playlist search failed: %s", privacySafeSummary(e))
            asked = false
            emptyList()
        }
        st.playlistsFound = st.playlistIds.isNotEmpty()
        // Row 2194: a search that failed does not say that nobody made a list; the next page asks again.
        if (!asked && !st.playlistsFound) st.playlistQuery = null
    }
    fun listPage(songs: List<SongItem>): FillPage {
        val run = StyleContinuity.contiguousRun(songs, StyleContinuity.FILL_RUN, randomSeedSource.nextInt())
        val given = run.mapTo(HashSet()) { it.id }
        songs.filter { it.id !in given }.takeIf { it.isNotEmpty() }?.let { st.unread = st.unread + listOf(it) }
        st.listed = st.listed + given
        return FillPage(run.map { it.toMediaItem() }, proven = true)
    }
    while (st.playlistCursor < st.playlistIds.size) {
        val id = st.playlistIds[st.playlistCursor++]
        val songs = try {
            YouTube.playlist(id).getOrThrow().songs
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).w("STYLE_GATE playlist load failed: %s", privacySafeSummary(e))
            emptyList()
        }
        if (songs.isNotEmpty()) {
            StyleContinuity.saidStyles(songs.map { it.artists.firstOrNull()?.name to listOf(it.title, it.album?.name) }, MusicStyle.stylesIn(query))
                .let { read -> st.said = st.said + read.mapValues { (singer, styles) -> StyleContinuity.saidTogether(listOfNotNull(st.said[singer], styles)) } }
            return listPage(songs)
        }
    }
    // Row 2194: every list gave one run; what is left of them comes round again before the style is taken for exhausted.
    st.unread.firstOrNull()?.let { songs ->
        st.unread = st.unread.drop(1)
        return listPage(songs)
    }
    // Row 2194: YouTube's first page of songs for «country cristiano» already holds Christian corridos. It proves the style only for a
    // music nobody made a list of, and never past that first page.
    val proven = asked && !st.playlistsFound && (st.searchQuery != query || st.searchContinuation == null)
    return FillPage(styleSearchPage(query, st), proven)
}

/** A page of [styleFillPage]. [proven]: a list that names the style asked, or the closest there is to one, says what these songs are. */
internal class FillPage(val items: List<MediaItem>, val proven: Boolean)

/** The most playlists one query's fill goes through before the song search. */
private const val FILL_PLAYLISTS = 10

/**
 * Owner 2026-12-02 («la cola infinita no es infinita… tiene que continuar después de que no encuentre nada con el mismo género, año,
 * religión y estilo»): what to search for when every radio source came back with nothing new. Built from what the queue FOLLOWS —
 * its style, language and faith — plus the context's decade, never from the artist. With no style known it asks for the language's
 * hits (or Christian music in a Christian context); with nothing known at all, null.
 */
internal fun MusicService.continuationQuery(): String? {
    val st = exactStyle
    val follow = st.follow.value
    val language = follow?.language ?: ContextLane.languageOfText(currentMediaMetadata.value?.title)
    val christian = follow?.christian == true
    // One style per queue (the first, in a fixed order): a query that changed at every batch restarted the playlists and the search.
    val style = follow?.applied?.sorted()?.firstOrNull { !MusicStyle.isLearned(it) }
    // With neither the style nor the family known there is no search for «the same music» (a bare «música cristiana» or the
    // language's hits brings any genre): the queue goes on with YouTube's radio of the song playing instead.
    val base = StyleContinuity.searchQuery(style, language, christian)
        ?: familyQuery(st.laneFamilies, language, christian)
        ?: return null
    return listOfNotNull(base, st.lockedEra?.let { continuationEraWords(it, language) }).joinToString(" ")
}

/**
 * Review D1 — the rescue search of a Christian queue under a chip or a mood: the chosen style in the seed's faith («dembow
 * cristiano»), else the chip's or mood's own words with the faith word («Entrenamiento cristiano», «Workout christian»), else plain
 * Christian music of the seed's language. Null with nothing to say.
 */
internal fun steerFaithQuery(words: String?, language: String?): String? {
    val style = MusicStyle.fromText(words)
    StyleContinuity.searchQuery(style, language, christian = true)?.let { return it }
    val plain = words?.trim()?.takeIf { it.isNotEmpty() } ?: return StyleContinuity.christianQuery(language)
    val faith = when (language) {
        TitleLanguage.ES -> "cristiano"
        TitleLanguage.PT -> "gospel"
        else -> "christian"
    }
    return "$plain $faith"
}

/** Row 999 (second review D-1) — the rescue search under a chip or a mood: what to ask, whether a find counts as Christian. */
internal class SteerSearch(val query: String?, val provesFaith: Boolean, val generic: Boolean = false)

/**
 * Pure. A Home mood: its title in the seed's faith. «Relacionado» (the default chip, the seed's own radio): the SEED's style in its
 * faith, else plain Christian music of its language (filler only). An artist chip: «<artist> cristiano», whose finds prove nothing —
 * they need their own Christian evidence, so a secular artist's songs never come in through it. A mix chip: only when its title names
 * a style; otherwise no search.
 */
internal fun steerSearchFor(
    mood: Boolean,
    moodTitle: String?,
    chipKind: AutoplayChip.Kind?,
    chipTitle: String?,
    seedStyles: Set<String>?,
    language: String?,
): SteerSearch = when {
    mood -> SteerSearch(steerFaithQuery(moodTitle, language), provesFaith = true)
    chipKind == AutoplayChip.Kind.ARTIST -> SteerSearch(steerFaithQuery(chipTitle, language), provesFaith = false)
    chipKind == AutoplayChip.Kind.MIX -> SteerSearch(
        MusicStyle.fromText(chipTitle)?.let { StyleContinuity.searchQuery(it, language, christian = true) },
        provesFaith = true,
    )
    else -> seedStyles.orEmpty().sorted().firstNotNullOfOrNull { StyleContinuity.searchQuery(it, language, christian = true) }
        ?.let { SteerSearch(it, provesFaith = true) }
        ?: SteerSearch(StyleContinuity.christianQuery(language), provesFaith = true, generic = true)
}

/**
 * A search for a genre FAMILY when the concrete style is unknown — only for a lane with exactly one family, and only for the
 * families a playlist title names plainly («música urbana cristiana», «rock en español»). Null otherwise.
 */
internal fun familyQuery(families: Set<String>, language: String?, christian: Boolean): String? {
    val family = families.singleOrNull() ?: return null
    if (language == TitleLanguage.ES) {
        // (secular phrase, Christian phrase) as a playlist title says them.
        val (plain, faith) = when (family) {
            MusicStyle.FAMILY_URBAN -> "música urbana" to "música urbana cristiana"
            MusicStyle.FAMILY_TROPICAL -> "música tropical" to "música tropical cristiana"
            MusicStyle.FAMILY_REGIONAL -> "regional mexicano" to "regional mexicano cristiano"
            MusicStyle.FAMILY_ROCK -> "rock en español" to "rock cristiano en español"
            MusicStyle.FAMILY_POP -> "pop en español" to "pop cristiano en español"
            MusicStyle.FAMILY_ELECTRONIC -> "música electrónica" to "música electrónica cristiana"
            MusicStyle.FAMILY_REGGAE -> "reggae en español" to "reggae cristiano"
            MusicStyle.FAMILY_WORSHIP -> "adoración" to "adoración"
            else -> return null
        }
        return if (christian) faith else plain
    }
    val base = when (family) {
        MusicStyle.FAMILY_URBAN -> "hip hop"
        MusicStyle.FAMILY_ROCK -> "rock"
        MusicStyle.FAMILY_POP -> "pop"
        MusicStyle.FAMILY_ELECTRONIC -> "electronic"
        MusicStyle.FAMILY_RNB -> "r&b"
        MusicStyle.FAMILY_REGGAE -> "reggae"
        MusicStyle.FAMILY_COUNTRY -> "country"
        MusicStyle.FAMILY_WORSHIP -> return when (language) {
            TitleLanguage.EN -> "worship"
            TitleLanguage.PT -> "louvor e adoração"
            else -> null
        }
        else -> return null
    }
    // Only the English words above: in another language they would bring songs the language fence throws away.
    if (language != TitleLanguage.EN) return null
    return if (christian) "christian $base" else base
}

/** «años 80», «años 2000», «80s», «2010s»: the decade at the middle of [era], in the words a playlist title uses. */
internal fun continuationEraWords(era: iad1tya.echo.music.playlistimport.MusicRequestEra.Range, language: String?): String {
    val decade = (era.from + era.to) / 2 / 10 * 10
    val short = if (decade < 2000) decade % 100 else decade
    return when (language) {
        TitleLanguage.ES -> "años $short"
        TitleLanguage.PT -> "anos $short"
        else -> "${short}s"
    }
}

/** The next page of songs for [continuationQuery]: the people-made playlists of it first, then the song search (see [styleFillPage]). */
internal suspend fun MusicService.continuationSearchPage(query: String): List<MediaItem> = styleFillPage(query, exactStyle.continuationFill).items

/** One page of YouTube song results for [query], continuing the previous page of the same query. */
private suspend fun MusicService.styleSearchPage(query: String, st: FillCursor): List<MediaItem> {
    val continuation = st.searchContinuation.takeIf { st.searchQuery == query }
    val result = try {
        if (continuation != null) {
            YouTube.searchContinuation(continuation).getOrThrow()
        } else {
            YouTube.search(query, YouTube.SearchFilter.FILTER_SONG).getOrThrow()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.tag(TAG).w("STYLE_GATE search failed: %s", privacySafeSummary(e))
        return emptyList()
    }
    st.searchQuery = query
    st.searchContinuation = result.continuation
    return result.items.filterIsInstance<SongItem>().map { it.toMediaItem() }
}

/**
 * Fila 356, punto 3 — learn from what the user does with the songs the gate let through. Called on every
 * track change (main thread, no I/O): a SKIP within [QUICK_SKIP_MS] of a gated song's start puts its artist —
 * and, after [STYLE_SKIPS_TO_REJECT], its style — out for the rest of this queue; a song heard to its end
 * confirms its style so it is never rejected afterwards. Counts only in the log.
 */
/** Why the gate let [mediaId] into this queue, for the log: «t2/own target=styles=rap lang=es christian=false», or «not-gated». */
internal fun MusicService.styleAdmissionOf(mediaId: String?): String {
    val st = exactStyle
    val how = mediaId?.let { st.admissions[it] } ?: return "not-gated"
    return "$how target=${st.lastTarget}"
}

/**
 * Row 1904: [keepsMemory] false (history paused, casting, a Listen Together guest) keeps this queue's memories but writes nothing
 * that lasts. A song the app itself moved past (error, dislike, not recommended, offline) arrives as PLAYLIST_CHANGED instead, and
 * then neither this queue's skip memories nor the 30-day one learn from it.
 */
internal fun MusicService.exactStyleOnTransition(newItem: MediaItem?, reason: Int, keepsMemory: Boolean = true) {
    val st = exactStyle
    val previous = st.currentItem
    val startedAt = st.currentItemStartedAt
    val now = heardSoFarMs() // Row 2250: music heard, not the wall clock
    st.currentItem = newItem?.metadata
    st.currentItemStartedAt = now
    // The smart queue's ordering memory ([SessionSkipMemory]) learns from EVERY song, not only the gated ones: a quick
    // skip counts against its artist, a song heard to the end forgives it. No I/O.
    if (previous != null && previous.id != newItem?.mediaId) {
        when (reason) {
            Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> if ((now - startedAt) in 0L until QUICK_SKIP_MS) {
                // Owner 2026-12-20 («Reaccionar a saltos ya»): the songs of that artist already queued move down now too.
                // Row 2191: never the singer the queue was started from: skipping one of their songs asks for another of theirs.
                if (!isSeedArtist(previous.artists.firstOrNull())) {
                    if (st.quickSkips.record(previous.artists.firstOrNull()?.name)) reactToQuickSkipDemotion(previous.artists.firstOrNull()?.name)
                }
            }
            Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> st.quickSkips.forgive(previous.artists.firstOrNull()?.name)
        }
    }
    // Row 1410: what the user lets play to its end (kept) or skips, outside the context's own songs (a list's songs are its context
    // already), for the session's clusters and its re-seeds. Main thread, no I/O: the styles are read later, by the gate.
    // Row 1414: «chosen» = neither the infinite queue nor this gate added it (queueAddedIds / gatedIds), so a filler never counts as
    // the user's choice.
    if (previous != null && previous.id != newItem?.mediaId &&
        (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) &&
        radioSeedPool.none { it.id == previous.id }
    ) {
        val chosen = previous.id !in queueAddedIds && previous.id !in st.gatedIds
        st.recentPlays.add(Triple(previous, reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO, chosen))
        while (st.recentPlays.size > iad1tya.echo.music.reco.SessionStyle.RECENT_PLAYS) st.recentPlays.poll()
    }
    // Row 1672 (owner 2026-12-18, «Saltos que enseñan más rápido»): songs skipped early one right after another (an early skip as
    // above; a song heard to its end or skipped late ends the run) whose style is KNOWN and the same put that style out for the rest
    // of this queue. Main thread, no I/O: the styles are read in the background.
    if (previous != null && previous.id != newItem?.mediaId &&
        (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
    ) {
        val early = reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && (now - startedAt) in 0L until QUICK_SKIP_MS
        val run = iad1tya.echo.music.reco.SkipRunStyle.next(st.skipRun, previous, early)
        st.skipRun = run
        if (run.size == iad1tya.echo.music.reco.SkipRunStyle.RUN) {
            val generation = queueGeneration
            scope.launch(Dispatchers.IO + SilentHandler) { excludeSkipRunStyle(generation, run) }
        }
    }
    if (previous == null || previous.id == newItem?.mediaId || previous.id !in st.gatedIds) return
    val t = previous.trackText()
    val ownStyle = MusicStyle.fromText(t.text)
    when (reason) {
        Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> if ((now - startedAt) in 0L until QUICK_SKIP_MS) {
            // Row 2191: one skip does not put out the singer the queue was started from.
            if (isSeedArtist(previous.artists.firstOrNull())) return
            ArtistStyleMemory.key(t.primary)?.let { st.skippedArtists.add(it) }
            // Row 525: and for the next queues too (only songs the smart queue added reach this branch).
            val skippedKey = ArtistStyleMemory.key(t.primary)
            // Row 1905: a try while browsing never puts the artist out for 30 days (this queue's memories above still learn).
            val browsing = iad1tya.echo.music.reco.BrowseBurst.kindOf(
                listenLearning.burst.streakBefore(previous.id), userSkip = true, natural = false, heardMs = now - startedAt,
            ) == iad1tya.echo.music.reco.BrowseBurst.Kind.BURST_SKIP
            if (keepsMemory && !browsing) scope.launch(Dispatchers.IO) { iad1tya.echo.music.reco.ContinuationSkipMemory.recordSkip(this@exactStyleOnTransition, skippedKey) }
            ownStyle?.let { st.skippedStyles.merge(it, 1, Int::plus) }
            Timber.tag(TAG).i(
                "STYLE_GATE quick skip learned: artists=%d styles=%d",
                st.skippedArtists.size, st.skippedStyles.size,
            )
        }
        Player.MEDIA_ITEM_TRANSITION_REASON_AUTO -> {
            ownStyle?.let { st.confirmedStyles.add(it) }
            val heardKey = ArtistStyleMemory.key(t.primary)
            if (keepsMemory) scope.launch(Dispatchers.IO) { iad1tya.echo.music.reco.ContinuationSkipMemory.forgive(this@exactStyleOnTransition, heardKey) }
        }
    }
}

/**
 * Row 2135 (owner 2026-12-23: «antes… también me salía lo que había reconocido en tiempo real y para corregir la cola manual») — fills
 * [ExactStyleState.followPreview] from what is stored about the songs playing, with the user's corrections on it, and asks once about
 * the artists nothing is known of (at most [PREVIEW_LOOKUPS], never with Data Saver on). Called while the queue screen shows its
 * footer, never on its own. Main thread.
 */
internal fun MusicService.refreshStylePreview() {
    val st = exactStyle
    if (!keepGenreLaneHint || st.follow.value != null) return
    // Row 999: under a chip or a mood the queue does not follow the seed's style, so it does not say it does.
    if (st.chipSteered || activeMoodParams != null) {
        st.followPreview.value = null
        return
    }
    val generation = queueGeneration
    val pool = radioSeedPool
    // A spread sample, never a whole list of thousands on every song change (rule 7).
    val songs = radioAnchorMetadata?.let { listOf(it) } ?: if (pool.isNotEmpty()) {
        val step = (pool.size + PREVIEW_SONGS - 1) / PREVIEW_SONGS
        pool.filterIndexed { i, _ -> i % step == 0 }
    } else {
        (0 until minOf(player.mediaItemCount, PREVIEW_SONGS)).map { player.getMediaItemAt(it) }.filter { it.mediaId !in queueAddedIds }
            .mapNotNull { it.metadata }
    }
    if (songs.isEmpty()) return
    val titleChristian = radioSeedTitleIsChristian()
    val service = this
    scope.launch(Dispatchers.IO + SilentHandler) {
        suspend fun publish() {
            val styles = exactStylesOf(songs).orEmpty()
            val genres = runCatching { GenreCache.snapshot(service) }.getOrDefault(emptyMap())
            val christianTags = runCatching { ArtistTagStyles.christianSnapshot(service) }.getOrDefault(emptyMap())
            val sources = iad1tya.echo.music.reco.ArtistFaith.stored(service, genres)
            val christianSongs = songs.map { it.trackText() }.count { t ->
                iad1tya.echo.music.reco.SeedArtistStudy.ownWordsChristian(t.text) ||
                    iad1tya.echo.music.reco.ArtistFaith.of(sources, christianTags, t.primary) == true
            }
            val language = ContextLane.contextLanguage(
                songs.map { ContextLane.candidateLanguage(ContextLane.languageOfText(it.title), null, spanishHint = false) },
                if (songs.size > 1) ContextLane.MIN_DECIDED_COLLECTION else 1,
            ).code
            st.writeFor(generation) {
                val override = st.override
                val christian = st.faithOverride ?: (titleChristian || christianSongs * 2 >= songs.size)
                st.followPreview.value = StyleContinuity.Follow(
                    detected = styles.sorted(),
                    applied = StyleContinuity.applyOverride(StyleContinuity.Target(styles.ifEmpty { null }, language, christian), override)
                        .styles.orEmpty().sorted(),
                    christian = christian,
                    language = language,
                    override = override,
                )
            }
        }
        publish()
        if (dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)) return@launch
        val unknown = GenreCache.unanswered(service, songs.mapNotNull { it.artists.firstOrNull()?.name }.distinctBy { it.trim().lowercase() })
            .take(PREVIEW_LOOKUPS)
        if (unknown.isEmpty()) return@launch
        runCatching { GenreCache.enrich(service, unknown, onlyWifi = true) }
        publish()
    }
}

/**
 * Fila 356, punto 4 — the user's choice in the queue ("Siguiendo: …"). An exact style also TEACHES: the song
 * the continuation comes from counts as that style for its artist, so the correction outlives this queue.
 * The songs the gate already queued after the current one are judged again at once and those that no longer
 * fit leave the queue; the user's own list is never touched (only ids the gate let in are judged).
 */
internal fun MusicService.setExactStyleOverride(override: StyleContinuity.Override?, teach: Boolean = true) {
    val st = exactStyle
    st.override = override
    ownFileSeeds.refused = null
    st.follow.value = st.follow.value?.let { f ->
        val detected = StyleContinuity.Target(f.detected.toSet().ifEmpty { null }, f.language, f.christian)
        f.copy(applied = StyleContinuity.applyOverride(detected, override).styles.orEmpty().sorted(), override = override)
    }
    refreshStylePreview()
    val anchor = radioAnchorMetadata ?: player.currentMetadata
    val exact = override as? StyleContinuity.Override.Exact
    val artist = anchor?.artists?.firstOrNull()?.name
    val collection = iad1tya.echo.music.reco.CollectionContinuation.isCollection(radioAnchorId != null, radioSeedPool.size)
    // Row 1423: in PLAY order (shuffle-aware), never the current song.
    val tail = indicesInPlayOrder(forward = true).orEmpty()
        .map { player.getMediaItemAt(it) }
        .filter { it.mediaId in st.gatedIds }
    val generation = queueGeneration
    scope.launch(SilentHandler) {
        // Owner 2026-12-21 review: a learned genre (row 1670) picked in the list steers this queue only; the artist memory keeps known ids.
        if (teach && exact != null && !iad1tya.echo.music.reco.MusicStyle.isLearned(exact.style) && artist != null) {
            withContext(Dispatchers.IO) {
                runCatching {
                    ArtistStyleMemory.learn(this@setExactStyleOverride, listOf(artist to exact.style, artist to exact.style))
                }
            }
        }
        if (tail.isEmpty()) return@launch
        // Int.MAX_VALUE: never "enough matches", so only what is now OFF goes — unknowns stay.
        val kept = exactStyleFilter(tail, anchor, collection, "override", Int.MAX_VALUE, allowSearch = false, generation = generation)
            ?: return@launch
        if (queueGeneration != generation) return@launch
        val keptIds = kept.mapTo(HashSet()) { it.mediaId }
        val drop = tail.map { it.mediaId }.filter { it !in keptIds }.toHashSet()
        // Row 1423: the next song stays while the crossfade has it preloaded or is fading into it (as dropQueuedOffStyle).
        val nextBefore = indicesInPlayOrder(forward = true)?.firstOrNull()?.let { player.getMediaItemAt(it).mediaId }
        val removed = removeQueuedAfterCurrent(drop, spareNext = isCrossfading || fadingPlayer != null || secondaryPlayer != null)
        val nextAfter = indicesInPlayOrder(forward = true)?.firstOrNull()?.let { player.getMediaItemAt(it).mediaId }
        if (removed > 0 && nextAfter != nextBefore) scheduleCrossfade()
        Timber.tag(TAG).i("STYLE_GATE override re-judged the queued tail: removed=%d of %d", removed, tail.size)
        if (removed > 0 && !player.hasNextMediaItem()) startRadioSeamlessly()
    }
}

/**
 * Owner 2026-12-17 («No es cristiana», «que no mezcle lo cristiano con lo secular»): the user's correction of this queue's faith in
 * «Siguiendo: …». Secular: provably Christian songs leave and stay out (the evidence of later batches does not undo it); Christian:
 * the queue keeps to the Christian lane. Per queue, like the style correction, whose re-judging of the queued songs it reuses.
 */
internal fun MusicService.setExactFaithOverride(christian: Boolean) {
    val st = exactStyle
    // Under the gate's own lock ([ExactStyleState.writeFor]): a batch at work writes before all of this or after it, never in between.
    synchronized(st) {
        st.faithOverride = christian
        st.faithSeen = christian
        st.seedFaith = christian
        st.follow.value = st.follow.value?.copy(christian = christian)
    }
    setExactStyleOverride(st.override, teach = false)
    // Row 1725 (owner 2026-12-20, «Recordar tu corrección»): remembered for the seed artist of a one-song queue, for good.
    exactFaithSeedArtist()?.let { artist ->
        scope.launch(USER_FAITH_WRITES + SilentHandler) { iad1tya.echo.music.reco.UserFaith.record(this@setExactFaithOverride, artist, christian) }
    }
    // Row 1653: «Es cristiana» removes nothing; «No es cristiana» also reaches what the queue added where the gate stood down.
    if (!christian) {
        val generation = queueGeneration
        scope.launch(Dispatchers.IO + SilentHandler) { dropQueuedProvenChristian(generation) }
    }
}

/**
 * Owner 2026-12-20 (log: a merengue queue drifted secular, «Es cristiana» kept it fed from the secular song's radio; chose «Botones
 * nuevos aparte»): «Cambiar la cola a cristiana / secular». The faith correction of [setExactFaithOverride], then every song the smart
 * queue itself added after the current one leaves, the song's radio stops feeding the queue ([currentQueue]), and the next batch comes
 * first from the search of what the queue follows in that faith ([continuationQuery], «merengue cristiano»). The user's own songs
 * stay. The songs that leave stay «already served» (no-repeat memory), as every song the queue removes. Main thread.
 */
internal fun MusicService.rebuildQueueForFaith(christian: Boolean) {
    val st = exactStyle
    // Review: the queue's faith only, as [setExactFaithOverride] sets it — no artist's faith is remembered (a choice about the queue),
    // and nothing is re-judged (every song it would judge leaves below).
    synchronized(st) {
        st.faithOverride = christian
        st.faithSeen = christian
        st.seedFaith = christian
        st.follow.value = st.follow.value?.copy(christian = christian)
        st.faithRebuilds++
        st.faithRebuilt = true
        // The kept songs seed later batches (row 1410); those of the faith left behind must not.
        st.keptSeeds = emptyList()
    }
    refreshStylePreview()
    val drop = indicesInPlayOrder(forward = true).orEmpty().map { player.getMediaItemAt(it).mediaId }
        .filter { it in queueAddedIds || it in st.gatedIds }.toHashSet()
    val removed = removeQueuedAfterCurrent(drop, spareNext = isCrossfading || fadingPlayer != null || secondaryPlayer != null)
    st.fallbackLanded = true
    // Only the smart queue's own radio stops (the criterion of maybeLoadMoreQueuePages' styleGateQueue): a list the user chose keeps its pages.
    val smartRadio = when (val q = currentQueue) {
        is iad1tya.echo.music.playback.queues.YouTubeQueue -> q.automaticRadio ||
            (radioAnchorId != null && q.metricsPlaylistId.let { it == null || it.startsWith("RD") })
        is iad1tya.echo.music.playback.queues.LocalAlbumRadio, is iad1tya.echo.music.playback.queues.YouTubeAlbumRadio -> true
        else -> false
    }
    if (smartRadio) currentQueue = iad1tya.echo.music.playback.queues.EmptyQueue
    // Counts only (AGENTS.md rule 4).
    Timber.tag(TAG).i("STYLE_GATE faith rebuild christian=%b removed=%d", christian, removed)
    // Rows 1458/1468: not while one song repeats; a list with pages left goes on with its next page; the seed before scheduleCrossfade,
    // which would otherwise seed on its own.
    val emptied = !player.hasNextMediaItem() && player.repeatMode != Player.REPEAT_MODE_ONE
    if (emptied && currentQueue.hasNextPage()) {
        maybeLoadMoreQueuePages(isRepeatTransition = false)
    } else if (emptied) {
        startRadioSeamlessly()
    } else if (removed > 0) {
        scheduleCrossfade()
    }
}

/**
 * Row 1725 (owner 2026-12-20, «Fuente cristiana al corregir»): the artists of the songs this queue played to their natural end whose
 * faith the stored sources (the user's own word first, [iad1tya.echo.music.reco.UserFaith]) prove Christian, newest first, never one
 * skipped in this queue — with their YouTube channel id. Stored data only.
 */
internal suspend fun MusicService.christianPlayedArtists(
    sources: iad1tya.echo.music.reco.ArtistFaith.Sources,
    lastFm: Map<String, Boolean>,
): List<Pair<String, String?>> {
    val st = exactStyle
    val plays = st.recentPlays.toList()
    // Review: an artist skipped once in this queue (any song), or marked «No me gusta», is no seed.
    val skipped = plays.filter { !it.second }.mapNotNullTo(HashSet()) { ArtistStyleMemory.key(it.first.artists.firstOrNull()?.name) }
    val blocked = runCatching { dislikeStore.snapshot().artists }.getOrDefault(emptySet())
    return plays.asReversed().asSequence()
        .filter { it.second }
        .mapNotNull { it.first.artists.firstOrNull() }
        .filter { a ->
            val key = ArtistStyleMemory.key(a.name)
            a.id?.startsWith("UC") == true && a.id !in blocked && key != null && key !in st.skippedArtists && key !in skipped &&
                iad1tya.echo.music.reco.ArtistFaith.of(sources, lastFm, a.name) == true
        }
        .map { it.name to it.id }
        .distinctBy { it.second }
        .toList()
}

/**
 * Row 1725 — the artist a faith correction speaks of: the song the queue started from (never the one playing now, nor a list's);
 * a list's faith is no artist's. Main thread.
 */
private fun MusicService.exactFaithSeedArtist(): String? =
    if (iad1tya.echo.music.reco.CollectionContinuation.isCollection(radioAnchorId != null, radioSeedPool.size)) null
    else radioAnchorMetadata?.trackText()?.primary

/** Row 1725 review: the remembered word is written and forgotten in the order the user tapped. */
private val USER_FAITH_WRITES = Dispatchers.IO.limitedParallelism(1)

/**
 * Row 1653 (owner 2026-12-18, audit: «No es cristiana» left the proven-Christian songs already queued until a later batch) — the
 * songs the smart queue itself added after the current one ([MusicService.queueAddedIds], or let in by this gate) whose artist the
 * stored sources PROVE Christian ([iad1tya.echo.music.reco.ArtistFaith.of]) leave the queue at once, in play order, as
 * [dropQueuedOffStyle] does: never the current song, never the next one while the crossfade has it preloaded or is fading into it,
 * never a song by the context's own artists, never one the user added. [setExactStyleOverride]'s re-judging only reaches the gate's
 * songs of a batch it judged. Stored data only; counts only in the log.
 */
private suspend fun MusicService.dropQueuedProvenChristian(generation: Int) {
    val st = exactStyle
    val read = withContext(Dispatchers.Main) {
        if (queueGeneration != generation || st.faithOverride != false) return@withContext null
        val spareNext = isCrossfading || fadingPlayer != null || secondaryPlayer != null
        val tail = indicesInPlayOrder(forward = true).orEmpty().drop(if (spareNext) 1 else 0)
            .map { player.getMediaItemAt(it) }.filter { it.mediaId in queueAddedIds || it.mediaId in st.gatedIds }
        val context = if (iad1tya.echo.music.reco.CollectionContinuation.isCollection(radioAnchorId != null, radioSeedPool.size)) {
            radioSeedPool.flatMap { m -> m.artists.map { it.name } }
        } else {
            (radioAnchorMetadata ?: player.currentMetadata)?.artists?.map { it.name }.orEmpty()
        }
        tail to context.map { it.trim().lowercase() }.toHashSet()
    } ?: return
    val (tail, ownArtists) = read
    if (tail.isEmpty()) return
    val service = this
    val genres = runCatching { GenreCache.snapshot(service) }.getOrDefault(emptyMap())
    val christianTags = runCatching { ArtistTagStyles.christianSnapshot(service) }.getOrDefault(emptyMap())
    val faithSources = iad1tya.echo.music.reco.ArtistFaith.stored(service, genres)
    val drop = tail.filter { mi ->
        val t = mi.trackText()
        !t.artists.any { it.trim().lowercase() in ownArtists } &&
            iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, t.primary) == true
    }.mapTo(HashSet()) { it.mediaId }
    if (drop.isEmpty()) return
    withContext(Dispatchers.Main) {
        if (queueGeneration != generation || st.faithOverride != false) return@withContext
        val nextBefore = indicesInPlayOrder(forward = true)?.firstOrNull()?.let { player.getMediaItemAt(it).mediaId }
        val removed = removeQueuedAfterCurrent(drop, spareNext = isCrossfading || fadingPlayer != null || secondaryPlayer != null)
        val nextAfter = indicesInPlayOrder(forward = true)?.firstOrNull()?.let { player.getMediaItemAt(it).mediaId }
        // Counts only (AGENTS.md rule 4).
        Timber.tag(TAG).i("STYLE_GATE secular correction: proven-Christian queued songs left the queue: removed=%d of %d", removed, tail.size)
        // As [dropQueuedOffStyle] (rows 1458/1468).
        val emptied = removed > 0 && !player.hasNextMediaItem() && player.repeatMode != Player.REPEAT_MODE_ONE
        if (emptied && currentQueue.hasNextPage()) {
            maybeLoadMoreQueuePages(isRepeatTransition = false)
        } else if (emptied) {
            startRadioSeamlessly()
        } else if (removed > 0 && nextAfter != nextBefore) {
            scheduleCrossfade()
        }
    }
}

/**
 * Owner 2026-12-20 review (log: reggaetón cristiano → secular): when a seed of unknown faith is given its Christian start, the songs the
 * smart queue already added that the stored sources PROVE secular leave at once, as [dropQueuedProvenChristian] does for «No es
 * cristiana»: in play order, never the current song, never the next one while it is preloaded or blending, never the seed's own artists,
 * never the user's own songs. Stored data only; counts only in the log.
 */
private suspend fun MusicService.dropQueuedProvenSecular(generation: Int) {
    val st = exactStyle
    val read = withContext(Dispatchers.Main) {
        if (queueGeneration != generation || st.faithOverride != null || st.startFaith != true) return@withContext null
        val spareNext = isCrossfading || fadingPlayer != null || secondaryPlayer != null
        val tail = indicesInPlayOrder(forward = true).orEmpty().drop(if (spareNext) 1 else 0)
            .map { player.getMediaItemAt(it) }.filter { it.mediaId in queueAddedIds || it.mediaId in st.gatedIds }
        tail to (radioAnchorMetadata ?: player.currentMetadata)?.artists?.map { it.name.trim().lowercase() }.orEmpty().toHashSet()
    } ?: return
    val (tail, ownArtists) = read
    if (tail.isEmpty()) return
    val service = this
    val genres = runCatching { GenreCache.snapshot(service) }.getOrDefault(emptyMap())
    val christianTags = runCatching { ArtistTagStyles.christianSnapshot(service) }.getOrDefault(emptyMap())
    val faithSources = iad1tya.echo.music.reco.ArtistFaith.stored(service, genres)
    val drop = tail.filter { mi ->
        val t = mi.trackText()
        !t.artists.any { it.trim().lowercase() in ownArtists } &&
            iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, t.primary) == false
    }.mapTo(HashSet()) { it.mediaId }
    if (drop.isEmpty()) return
    withContext(Dispatchers.Main) {
        if (queueGeneration != generation || st.faithOverride != null || st.startFaith != true) return@withContext
        val nextBefore = indicesInPlayOrder(forward = true)?.firstOrNull()?.let { player.getMediaItemAt(it).mediaId }
        val removed = removeQueuedAfterCurrent(drop, spareNext = isCrossfading || fadingPlayer != null || secondaryPlayer != null)
        val nextAfter = indicesInPlayOrder(forward = true)?.firstOrNull()?.let { player.getMediaItemAt(it).mediaId }
        // Counts only (AGENTS.md rule 4).
        Timber.tag(TAG).i("STYLE_GATE Christian start: proven-secular queued songs left the queue: removed=%d of %d", removed, tail.size)
        // As [dropQueuedOffStyle] (rows 1458/1468).
        val emptied = removed > 0 && !player.hasNextMediaItem() && player.repeatMode != Player.REPEAT_MODE_ONE
        if (emptied && currentQueue.hasNextPage()) {
            maybeLoadMoreQueuePages(isRepeatTransition = false)
        } else if (emptied) {
            startRadioSeamlessly()
        } else if (removed > 0 && nextAfter != nextBefore) {
            scheduleCrossfade()
        }
    }
}

/**
 * Row 2134 (owner 2026-12-23) — the songs of a Christian queue that only a Christian search vouched for leave once a stored source says
 * their singer is secular ([iad1tya.echo.music.reco.ArtistFaith.searchVouchRevoked]): the answer came after the batch was queued. Never
 * the current song, the next one while it is preloaded or blending, the start's own artists, a song whose own words are Christian, or
 * one the user queued by hand. Stored data only; counts only in the log.
 */
private suspend fun MusicService.dropQueuedRevokedFaith(generation: Int, ownArtists: Set<String>, batch: Set<String>) {
    if (batch.isEmpty()) return
    // The batch these answers are about has to be in the queue first.
    for (check in 1..BATCH_LANDS_CHECKS) {
        kotlinx.coroutines.delay(BATCH_LANDS_MS)
        val landed = withContext(Dispatchers.Main) {
            queueGeneration != generation || (0 until player.mediaItemCount).any { player.getMediaItemAt(it).mediaId in batch }
        }
        if (landed) break
    }
    val st = exactStyle
    fun stillWanted() = queueGeneration == generation && st.faithOverride != false
    val tail = withContext(Dispatchers.Main) {
        if (!stillWanted()) return@withContext null
        val spareNext = isCrossfading || fadingPlayer != null || secondaryPlayer != null
        indicesInPlayOrder(forward = true).orEmpty().drop(if (spareNext) 1 else 0).map { player.getMediaItemAt(it) }
            .filter { (it.mediaId in queueAddedIds || it.mediaId in st.gatedIds) && !isQueuedByHand(it.mediaId) }
    }
    if (tail.isNullOrEmpty()) return
    val service = this
    val genres = runCatching { GenreCache.snapshot(service) }.getOrDefault(emptyMap())
    val christianTags = runCatching { ArtistTagStyles.christianSnapshot(service) }.getOrDefault(emptyMap())
    val sources = iad1tya.echo.music.reco.ArtistFaith.stored(service, genres)
    val drop = tail.filter { mi ->
        val t = mi.trackText()
        !t.artists.any { it.trim().lowercase() in ownArtists } && GenreLane.laneOf(t.text) != GenreLane.CHRISTIAN &&
            iad1tya.echo.music.reco.ArtistFaith.searchVouchRevoked(
                iad1tya.echo.music.reco.ArtistFaith.evidence(sources, christianTags, t.primary),
                GenreLane.lookupGenre(genres, t.primary),
            )
    }.mapTo(HashSet()) { it.mediaId }
    if (drop.isEmpty()) return
    withContext(Dispatchers.Main) {
        if (!stillWanted()) return@withContext
        val nextBefore = indicesInPlayOrder(forward = true)?.firstOrNull()?.let { player.getMediaItemAt(it).mediaId }
        val removed = removeQueuedAfterCurrent(drop, spareNext = isCrossfading || fadingPlayer != null || secondaryPlayer != null)
        val nextAfter = indicesInPlayOrder(forward = true)?.firstOrNull()?.let { player.getMediaItemAt(it).mediaId }
        // Counts only (AGENTS.md rule 4).
        Timber.tag(TAG).i("STYLE_GATE Christian queue: songs of singers since known secular left it: removed=%d of %d", removed, tail.size)
        // As [dropQueuedOffStyle] (rows 1458/1468).
        val emptied = removed > 0 && !player.hasNextMediaItem() && player.repeatMode != Player.REPEAT_MODE_ONE
        if (emptied && currentQueue.hasNextPage()) {
            maybeLoadMoreQueuePages(isRepeatTransition = false)
        } else if (emptied) {
            startRadioSeamlessly()
        } else if (removed > 0 && nextAfter != nextBefore) {
            scheduleCrossfade()
        }
    }
}

/**
 * Review 2026-12-17: «Detectado» also takes the faith correction back — the queue's faith is detected again from its seed by the
 * re-judging that follows ([setExactStyleOverride]) or, with nothing queued by the gate, by the next batch.
 */
internal fun MusicService.clearExactFaithOverride() {
    val st = exactStyle
    // Row 1725: «Detectado» also forgets the remembered word on the seed artist — also in a later queue the word alone decided.
    exactFaithSeedArtist()?.let { artist ->
        scope.launch(USER_FAITH_WRITES + SilentHandler) { iad1tya.echo.music.reco.UserFaith.forget(this@clearExactFaithOverride, artist) }
    }
    st.faithRebuilt = false
    if (st.faithOverride == null) return
    synchronized(st) {
        st.faithOverride = null
        st.faithSeen = false
        st.seedFaith = null
    }
}
