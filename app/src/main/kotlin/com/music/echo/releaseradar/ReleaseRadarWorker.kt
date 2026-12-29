package iad1tya.echo.music.releaseradar

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.pages.AlbumPage
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import iad1tya.echo.music.R
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.constants.SpotifyAccessTokenExpiresAtKey
import iad1tya.echo.music.constants.SpotifyAccessTokenKey
import iad1tya.echo.music.constants.SpotifySpDcKey
import iad1tya.echo.music.constants.SpotifySpKeyKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.db.entities.UpcomingReleaseEntity
import iad1tya.echo.music.dislike.DislikeMatch
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.dislike.DislikeStoreEntryPoint
import iad1tya.echo.music.spotify.Spotify
import iad1tya.echo.music.spotify.SpotifyAuth
import iad1tya.echo.music.spotify.models.SpotifyAlbum
import iad1tya.echo.music.spotify.models.SpotifyArtist
import iad1tya.echo.music.utils.dataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit

/**
 * Weekly background worker that rebuilds the in-app Release Radar to mirror Spotify's real mechanics.
 *
 * Model = CUMULATIVE (owner 2026-11-23, registry row 674; it replaced the strict 7-day weekly wipe): each run ADDS
 * the releases of the last [ReleaseRadarRetention.MAX_AGE_DAYS] days that the table does not hold yet (insert-IGNORE,
 * so a known row keeps its `seen` flag and first `fetchedAt`). A release leaves Novedades once it was seen AND played
 * ([ReleaseRadarRetention], `DatabaseDao.retiredReleaseIds`) or when it is older than the window; rows that can no
 * longer be fetched are pruned (`DatabaseDao.pruneExpiredReleases`). The very first cumulative run replaces the old
 * weekly table once (rows from before rows 366/653). Releases already stored are not searched on YouTube again; of
 * the rest only the newest per artist inside the pass's cap is searched, and one older than
 * [ReleaseRadarRetention.LOOKUP_RETRY_DAYS] only once. A Spotify row replaces the YouTube-fallback row of the same
 * release, and a transient token failure does not run the fallback over a table that has Spotify rows.
 *
 * Sources (when a Spotify session exists): artists the user FOLLOWS (Spotify follows ∪ app-bookmarked artists,
 * priority) plus artists they LISTEN to (Spotify top artists ∪ local most-played). Exact dates come from
 * [Spotify.artistDiscography] (`date.isoString`) with [Spotify.newReleases] as a supplementary pool; each
 * Spotify release is resolved to a playable YouTube Music album via [YouTube.search]. Each run's list is deduped,
 * hard-capped to one release per artist, ordered followed-first then by release date desc, and capped to ~30.
 *
 * When no Spotify session is present the worker falls back to the YouTube-only path (bookmarked YT artists),
 * which only exposes a release YEAR — so it keeps this year's releases as a best-effort drop.
 */
class ReleaseRadarWorker(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {

    /** Hilt entry point so a plain CoroutineWorker can reach the singleton [MusicDatabase]. */
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ReleaseRadarEntryPoint {
        fun database(): MusicDatabase
    }

    // Row 968: the weekly run, the install seed and the classic screen's stale refresh are automatic passes.
    override suspend fun doWork(): Result = if (Pass(applicationContext).run(automatic = true)) Result.success() else Result.retry()

    /**
     * One radar pass, outside WorkManager so Novedades' pull-to-refresh can run it in the foreground (owner 2026-12-01:
     * «que el radar se actualice siempre cada vez que le doy hacia abajo»). The shared log showed the WorkManager run
     * cancelled before finishing on every try (6 of 6, «Job was cancelled», battery saver on), so [LAST_RUN_KEY] was never
     * written and the list never changed. [PASS_LOCK] keeps the worker and a pull from writing the table at the same time.
     * Row 968: [notify] is false for a pass the user is watching (Novedades' entry or pull, the classic screen): no
     * system notification about what is already on screen.
     */
    class Pass(private val context: Context, private val notify: Boolean = true) {

    /** Row 968: whether a source answered this pass, or there was nobody to ask (see [runLocked]). */
    @Volatile private var sourceAnswered = false

    /** Row 2355: the subscriptions' own pages answered this pass; the year-only fallback has nothing to add then. */
    @Volatile private var ownPagesOk = false

    /**
     * Row 1215 (fifth/sixth reviews): Apple card id → its release type and song count, from this worker's Apple step (missing: unknown,
     * see [savePresaved]). In memory only: the «Próximamente» table has no column for it (no schema change for this).
     */
    @Volatile private var appleCardTypes: Map<String, Pair<String, Int>> = emptyMap()

    /** Row 1266: the kept store-artist verdicts ([RadarIdentity]), read once a pass and stored by [saveIdentity]. */
    private val identity: java.util.concurrent.ConcurrentHashMap<String, RadarIdentity.Verdict> by lazy {
        java.util.concurrent.ConcurrentHashMap(
            RadarIdentity.read(context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).getStringSet(IDENTITY_KEY, null).orEmpty()),
        )
    }

    /**
     * Row 1266: each channel's own titles, read at most once a pass (only for a store artist with no verdict kept). Review: a read that
     * failed or listed nothing is kept too, as an empty list, for this pass only (the next step does not read it again; no verdict).
     */
    private val channelTitles = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    /** Row 1266: this pass's identity checks — proven, not proven, could not be told, channel pages read (counts only, rule 4). */
    private val identityCounts = java.util.concurrent.atomic.AtomicIntegerArray(4)

    /**
     * Row 1266 (owner 2026-12-14, «sin cosas que nada que ver con el artista»): whether the store's artist [storeArtistId], found by
     * [artist]'s NAME, is him — the artist page's proof ([RadarIdentity.proves]) on [storeTitles] (that store artist's releases) and his
     * channel's own shelves. Null when it cannot be told this pass (no YouTube Music channel, his page did not answer or listed
     * nothing): nothing of that store artist is added then. A kept verdict asks nothing ([RadarIdentity.known]): a store artist proven
     * once keeps his releases also when the page fails later.
     */
    private suspend fun sameArtist(
        store: String,
        storeArtistId: String,
        artist: iad1tya.echo.music.db.entities.ArtistEntity,
        storeTitles: List<String>,
        today: LocalDate,
    ): Boolean? {
        val verdict = if (storeArtistId.isBlank() || !RadarIdentity.checkable(artist.id)) {
            null
        } else {
            val key = RadarIdentity.key(store, storeArtistId, artist.id)
            // Review: with no store title to compare, nothing is decided (a proof of nothing is no «not him»).
            RadarIdentity.known(identity[key], today) ?: if (storeTitles.isEmpty()) null else run {
                val own = (channelTitles[artist.id] ?: YouTube.artist(artist.id).getOrNull()
                    ?.let { iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.ownTitlesOf(it.sections) }
                    .orEmpty()
                    .also {
                        channelTitles[artist.id] = it
                        identityCounts.incrementAndGet(3)
                    })
                    .takeIf { it.isNotEmpty() }
                own?.let { RadarIdentity.proves(storeTitles, it, artist.name) }
                    ?.also { identity[key] = RadarIdentity.Verdict(it, today.toEpochDay()) }
            }
        }
        identityCounts.incrementAndGet(if (verdict == null) 2 else if (verdict) 0 else 1)
        return verdict
    }

    /** Review of row 1266: when the first pass with the store proof began ([IDENTITY_SINCE_KEY], stamped once). */
    private fun identitySince(): LocalDateTime {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val ms = prefs.getLong(IDENTITY_SINCE_KEY, 0L).takeIf { it > 0L }
            ?: System.currentTimeMillis().also { prefs.edit().putLong(IDENTITY_SINCE_KEY, it).apply() }
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault())
    }

    /**
     * Review of row 1266: the rows stored before the store proof by a store artist now known not to be the subscription leave
     * «Estrenos» ([RadarIdentity.unprovenRows]); never an album saved in the library nor a «Guardar al estrenarse» release. Each pass
     * (only those rows; their store artists are checked over the passes), until they have all expired. Second review: set aside, not
     * lost — kept in [PARKED_KEY] (row 1268's «handled» mark stays while they last); an expired one is dropped. Best effort: a failure
     * never fails the pass (rows 969, 1268 after). Fourth review: such a row was stored before the proof, so nothing says which store
     * artist brought it, and no verdict can tell whether to bring it back (one could bring back a namesake's, or keep his own out). The
     * pass forgets that its release was looked up ([LOOKED_UP_KEY]): the next pass searches it again, and only a store artist proven
     * (or followed on Spotify) that has it writes it anew — then its entry here goes. A namesake's never comes back. Fifth review: only
     * while it is still that artist's newest release (a pass writes one release per artist, rows 674 and 968); otherwise it stays aside
     * until it expires.
     */
    private suspend fun pruneUnproven(database: MusicDatabase, before: LocalDateTime, today: LocalDate) {
        try {
            val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            val table = database.releasesByDateDesc().first()
            val tableIds = table.mapTo(HashSet()) { it.id }
            val parked = RadarIdentity.unpark(prefs.getStringSet(PARKED_KEY, null).orEmpty())
            // Written anew by a proven store artist: back in «Estrenos» as a row of its own.
            val stillAside = RadarIdentity.stillAside(parked, tableIds, today)
            val rows = table.filter { it.fetchedAt.isBefore(before) }
            val kept = database.albumsLikedByCreateDateAsc().first().mapTo(HashSet()) { it.album.id }
            database.upcomingReleases().first().filter { it.presaved }.forEach { card ->
                kept += ReleaseRadarMatching.dedupeKey(card.artistName, card.title)
                card.youtubeBrowseId?.let { kept += it }
            }
            val gone = RadarIdentity.unprovenRows(rows, identity, before, kept)
            prefs.edit().putStringSet(PARKED_KEY, RadarIdentity.park(stillAside + gone)).apply()
            if (gone.isNotEmpty()) {
                val goneIds = gone.mapTo(HashSet()) { it.id }
                val lookups = ReleaseRadarRetention.forgetLookups(prefs.getStringSet(LOOKED_UP_KEY, null).orEmpty(), goneIds, today)
                prefs.edit().putStringSet(LOOKED_UP_KEY, lookups).apply()
                database.deleteReleasesByIds(gone.map { it.id })
            }
            // Counts only (rule 4). «back»: written anew since (expired ones are not counted).
            val back = parked.count { it.id in tableIds }
            if (gone.isNotEmpty() || back > 0) Timber.tag(TAG).i("RADAR_IDENTITY_PRUNE rows=%d back=%d", gone.size, back)
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).w("RADAR_IDENTITY_PRUNE failed: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
        }
    }

    /** Row 1266: the verdicts kept, only those of channels still subscribed. */
    private suspend fun saveIdentity(database: MusicDatabase) {
        val channels = database.artistsBookmarkedByNameAsc().first().mapTo(HashSet()) { it.artist.id }
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit()
            .putStringSet(IDENTITY_KEY, RadarIdentity.write(identity, channels)).apply()
    }

    /**
     * Row 968: an [automatic] pass (worker, Novedades' entry) that waited for [PASS_LOCK] behind another one checks the 6 h gate
     * again: on first launch the install seed and the first entry no longer run two full passes back to back.
     */
    suspend fun run(automatic: Boolean = false): Boolean = PASS_LOCK.withLock {
        if (automatic && !isStale(context)) true else runLocked()
    }.also {
        // Review of row 1215: a «Próximamente» check asked while this pass ran (it held back for it) runs now — first, before
        // anything here can be cancelled; a pass cancelled half-way asks for it in [runLocked].
        runPendingDueCheck(context)
        // Registry 998: «Radar de novedades» is rebuilt after the first pass of a Friday week. The worker waits for it; a pass
        // the user is watching ([notify] false) does not keep its spinner on for it.
        if (notify) RadarPlaylist.refreshIfDue(context) else RadarPlaylist.launchIfDue(context)
    }

    private suspend fun runLocked(): Boolean = withContext(Dispatchers.IO + PassCaller(kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job])) {
        // Guest mode: the radar keeps its state in the shared app preferences, so the guest never runs it.
        if (iad1tya.echo.music.utils.GuestProfile.active) return@withContext true
        val database = EntryPointAccessors
            .fromApplication(context.applicationContext, ReleaseRadarEntryPoint::class.java)
            .database()

        try {
            val today = LocalDate.now()
            val windowStart = today.minusDays(WINDOW_DAYS)
            // Review of row 1266: when the store proof began (stamped once, by the first pass with it), read before any row is written.
            val identitySince = identitySince()

            // Row 2355: every subscription's own YouTube Music page, first: what it gives is in the table (and in [known]) for the stores.
            val ownPages = OwnPages.readAll(context, pulled = !isStale(context))
            if (ownPages.answered) sourceAnswered = true
            ownPagesOk = ownPages.ok

            // Snapshot BEFORE writing: the notification counts only releases the table did not hold, and a known
            // release is not searched on YouTube again (its row already has the playable browseId).
            val known = database.releasesByDateDesc().first().associateBy { it.id }
            val existingIds = known.keys
            // Row 969: the «Guardar al estrenarse» cards whose day came, read before this pass rewrites «Próximamente».
            val presavedOut = database.upcomingReleases().first().filter { it.presaved && !AppleReleases.dayOf(it).isAfter(today) }

            val items: List<ReleaseRadarItem>
            // Whether an empty result is a trustworthy "no releases" vs a transient fetch failure.
            // Guards the one-time replacement below so a flaky network never nukes a good list down to empty.
            val emptyIsTrusted: Boolean
            // Apple ids of followed artists the iTunes path's album searches already gave (the Apple step does not search them again).
            var itunesAppleIds: Map<String, String> = emptyMap()
            // Row 1215 (seventh/eighth reviews): the artists iTunes settled this pass (their year-only rows are hidden, below).
            var itunesSettled: Pair<Set<String>, Set<String>> = emptySet<String>() to emptySet()
            // Review of row 1216: every Spotify album id → its date, from the discographies this pass downloads anyway.
            var spotifyDates: Map<String, LocalDate> = emptyMap()
            val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            // Which releases the YouTube searches below answer for THIS pass (the Apple step does not search them again).
            val lookupsAtStart = ReleaseRadarRetention.readLookups(prefs.getStringSet(LOOKED_UP_KEY, null).orEmpty(), today)

            if (ensureSpotifyToken()) {
                if (prefs.getBoolean(SPOTIFY_TOKEN_FAILED_KEY, false)) prefs.edit().remove(SPOTIFY_TOKEN_FAILED_KEY).apply()
                val gathered = gatherSpotify(database, today, windowStart, known)
                items = gathered.items
                spotifyDates = gathered.spotifyDates
                emptyIsTrusted = gathered.feedOk
            } else if (spotifySessionStored() && known.values.any { it.source != ReleaseRadarRetention.SOURCE_YT }) {
                // Review of row 674: a Spotify session exists but its token could not be refreshed (transient). The
                // YouTube fallback would now store a whole year of releases dated 1 January with guessed types next
                // to the good Spotify rows, and keep them for 60 days. Nothing is written this pass.
                // Row 756: only once in a row — a refresh that keeps failing must not freeze Novedades for 60 days.
                val failedLastPass = prefs.getBoolean(SPOTIFY_TOKEN_FAILED_KEY, false)
                prefs.edit().putBoolean(SPOTIFY_TOKEN_FAILED_KEY, true).apply()
                if (ReleaseRadarRetention.skipFallbackOnTokenFailure(failedLastPass)) {
                    items = emptyList()
                    emptyIsTrusted = false
                    // Row 968: the deliberate skip is a finished pass — the 6 h gate closes and the worker does not retry in 30 s
                    // straight into the fallback this skip exists to hold back (rows 674/756).
                    sourceAnswered = true
                } else {
                    items = gatherYouTubeFallback(database, today)
                    emptyIsTrusted = items.isNotEmpty()
                }
            } else {
                // FALLBACK: Spotify not connected → exact dates from iTunes (owner 2026-12-02: «la tarjeta de novedades nunca
                // cambia, ya lleva más de un mes con el mismo álbum»). The YouTube-only path pinned every release of the year to
                // 1 January, so they all tied and the same one stayed first for months; it is used only if iTunes answered for
                // nobody (no network). Row 1215 (sixth review): the year-only rows it left are replaced by the exact-date rows of their
                // releases ([ReleaseRadarRetention.upgradeYtRows]). Seventh/eighth reviews: the others of an artist iTunes settled are
                // HIDDEN, never deleted ([ReleaseRadarRetention.staleYtRows]) — a pass where iTunes failed for everyone no longer leaves up
                // to 80 rows dated 1 January in «Estrenos», and the kept row (seen flag included) stops the fallback from bringing them
                // back as new and notifying them again (row 674); an artist not settled keeps its rows.
                val itunes = gatherItunes(database, today, windowStart, known)
                itunesAppleIds = itunes.appleIds
                if (itunes.feedOk) {
                    items = itunes.items
                    emptyIsTrusted = true
                    itunesSettled = itunes.settledArtistIds to itunes.settledNames
                } else {
                    items = gatherYouTubeFallback(database, today)
                    emptyIsTrusted = items.isNotEmpty()
                }
            }

            // Row 1266: what the identity checks of this gather learned is kept before anything below can be cancelled.
            saveIdentity(database)
            val upgrade = ReleaseRadarRetention.upgradeYtRows(known.values, items)
            val staleYtIds = ReleaseRadarRetention.staleYtRows(
                known.values, itunesSettled.first, itunesSettled.second, upgrade.upserts.mapTo(HashSet()) { it.id } + items.map { it.id }, today,
            )
            var hiddenCount = 0
            // Row 1215 (fourth review): a release whose key («artist|title») holds an OLDER one of that name (the single weeks before
            // the album) takes that row; insert-IGNORE alone kept the single and the album never reached «Estrenos». Fifth review: decided
            // on the table as it is inside the transaction, and counted as news (its album changed).
            var newerOfKey: List<ReleaseRadarItem> = emptyList()
            var migratedNow = false
            // One transaction: a screen reading the table never sees it empty between the clear and the insert
            // (that would flash «Estás al día»), nor a fallback row deleted before its Spotify replacement lands.
            database.withTransaction {
                if (!prefs.getBoolean(CUMULATIVE_MIGRATED_KEY, false)) {
                    // Once, on the first cumulative run: the table still holds the last weekly wipe (rows typed
                    // «Release» before row 653, possibly listened-only artists before row 366). Replace it like the
                    // weekly model did, behind the same guard; from then on rows are only added and pruned.
                    if (items.isNotEmpty() || emptyIsTrusted) {
                        clearReleases()
                        if (items.isNotEmpty()) insertNewReleasesIgnore(items)
                        migratedNow = true
                    }
                } else {
                    // A Spotify row replaces the fallback row of the same release (exact date + real type, row 653).
                    if (upgrade.deleteIds.isNotEmpty()) deleteReleasesByIds(upgrade.deleteIds)
                    if (upgrade.upserts.isNotEmpty()) upsertReleases(upgrade.upserts)
                    // Eighth review: hidden, not deleted — and only rows still year-only fallback rows as the table is now.
                    // Eighth review: never the album of a card a «Próximamente» check found listed under another key (it would vanish with
                    // it). Tenth review: read here, under the marks' lock — a check writes them inside its own transaction.
                    val heldCardAlbums = if (staleYtIds.isEmpty()) emptySet() else synchronized(DUE_MARKS_LOCK) {
                        AppleReleases.readHeldCards(prefs.getStringSet(DUE_HELD_KEY, null).orEmpty()).values.toSet()
                    }
                    val hidden = if (staleYtIds.isEmpty()) emptyList() else ReleaseRadarRetention.hiddenYtRows(releasesByIds(staleYtIds), heldCardAlbums)
                    if (hidden.isNotEmpty()) upsertReleases(hidden)
                    hiddenCount = hidden.size
                    newerOfKey = ReleaseRadarRetention.newerOfHeldKeys(releasesByIds(items.map { it.id }.distinct()), items)
                    if (newerOfKey.isNotEmpty()) upsertReleases(newerOfKey)
                    val toInsert = ReleaseRadarRetention.withoutDuplicateAlbums(known.values, items)
                    if (toInsert.isNotEmpty()) insertNewReleasesIgnore(toInsert)
                }
            }
            if (migratedNow) prefs.edit().putBoolean(CUMULATIVE_MIGRATED_KEY, true).apply()
            database.pruneExpiredReleases(
                threshold = ReleaseRadarRetention.pruneThreshold(today).atStartOfDay(),
                ytThreshold = ReleaseRadarRetention.ytPruneThreshold(today).atStartOfDay(),
            )
            if (items.isNotEmpty()) prefs.edit().putBoolean(HAD_RELEASES_KEY, true).apply()
            // An album the table already held (a fallback row a Spotify row just replaced) is not news.
            val heldAlbums = known.values.mapNotNull { it.playId.takeIf(String::isNotBlank) }.toSet()
            // Row 966: nor is a release hidden with «No recomendar» (its album or its artist); it is stored, Novedades hides it.
            val disliked = runCatching { DislikeStoreEntryPoint.get(context).snapshot() }.getOrDefault(DislikeStore.Disliked())
            // Row 968: a row with no artist id is matched to a hidden artist by name.
            val dislikedNames = runCatching { dislikedArtistNames(database, disliked) }.getOrDefault(emptySet())
            // Row 1215 (fifth review): an album that took an older release's row (the single's key) is news too.
            // Sixth review: so is one that took a year-only row of ANOTHER album ([ReleaseRadarRetention.YtUpgrade.changedIds]).
            val replacedIds = newerOfKey.mapTo(HashSet()) { it.id } + upgrade.changedIds
            val newCount = items.count {
                (it.id !in existingIds || it.id in replacedIds) && it.playId !in heldAlbums && !DislikeMatch.isDisliked(disliked, it, dislikedNames) } +
                ownPages.news.count { !DislikeMatch.isDisliked(disliked, it, dislikedNames) }
            if (newCount > 0 && notify) postNotification(newCount)
            // Counts only (rule 4): which source answered and what the pass changed.
            Timber.tag(TAG).i("RADAR_PASS items=%d new=%d yearOnlyReplaced=%d yearOnlyHidden=%d", items.size, newCount, upgrade.upserts.size, hiddenCount)

            // Record a successful completion so the on-entry opportunistic refresh (refreshIfStale) can
            // gate itself: a run that finished — even with no new drop — resets the 6h staleness clock.
            // Row 968: only when a source answered (or there was nobody to ask). A pass where every request failed (no
            // internet, captive portal) left the 6 h gate closed with nothing refreshed; now the next entry tries again.
            val answeredBeforeLastStep = sourceAnswered
            if (answeredBeforeLastStep) prefs.edit().putLong(LAST_RUN_KEY, System.currentTimeMillis()).apply()

            // Owner 2026-12-03 («Novedades con Apple»): Apple's dates, the same day, and the releases announced for the coming days. Its own
            // step AFTER the pass above is written: a cancellation here (WorkManager, battery saver) no longer loses that, nor LAST_RUN_KEY.
            val apple = try {
                gatherApple(database, today, windowStart, known, items, lookupsAtStart, itunesAppleIds)
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).w("Apple releases failed: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
                AppleGather.NONE
            }
            // Row 1215 (fifth review): the Apple rows the table did not hold, or that took an older release's row — the news of this step.
            val appleNewIds = HashSet<String>()
            database.withTransaction {
                // Apple's releases YouTube Music now has: playable rows like the others (one replaces a year-only fallback row of the
                // same release). Its «Próximamente» / «No disponible aún» cards are replaced as a whole for the artists Apple answered.
                if (apple.rows.isNotEmpty()) {
                    val appleUpgrade = ReleaseRadarRetention.upgradeYtRows(known.values, apple.rows)
                    if (appleUpgrade.deleteIds.isNotEmpty()) deleteReleasesByIds(appleUpgrade.deleteIds)
                    if (appleUpgrade.upserts.isNotEmpty()) upsertReleases(appleUpgrade.upserts)
                    // Row 1215 (fourth review): as in the pass above, a newer release takes the key of an older one of that name. Fifth
                    // review: the rows as they are now — this pass's own rows included (an artist followed today: its single was written above).
                    val heldNow = releasesByIds(apple.rows.map { it.id }.distinct())
                    val appleNewerOfKey = ReleaseRadarRetention.newerOfHeldKeys(heldNow, apple.rows)
                    if (appleNewerOfKey.isNotEmpty()) upsertReleases(appleNewerOfKey)
                    val heldIds = heldNow.mapTo(HashSet()) { it.id }
                    apple.rows.forEach { if (it.id !in heldIds) appleNewIds += it.id }
                    appleNewerOfKey.forEach { appleNewIds += it.id }
                    appleNewIds += appleUpgrade.changedIds
                    insertNewReleasesIgnore(apple.rows)
                }
                if (apple.dropUpcomingIds.isNotEmpty()) deleteUpcomingByIds(apple.dropUpcomingIds)
                if (apple.upcoming.isNotEmpty()) {
                    // Third review of row 1215: a card a «Próximamente» check turned into a radar row while this pass ran is not put back.
                    val out = releasesByIds(apple.upcoming.flatMap { AppleReleases.releaseKeys(it.artistName, it.title) }.distinct())
                    val stillUpcoming = AppleReleases.withoutReleased(apple.upcoming, out)
                    // Seventh review: nor a card a check marked HELD after this step read them (the check writes that mark inside its
                    // own transaction, so it is either seen here or deletes the card after this write).
                    val heldByCheck = synchronized(DUE_MARKS_LOCK) {
                        AppleReleases.readHeldCards(prefs.getStringSet(DUE_HELD_KEY, null).orEmpty()).keys
                    }
                    val toWrite = stillUpcoming.filterNot { it.id in heldByCheck }
                    if (toWrite.isNotEmpty()) upsertUpcomingReleases(toWrite)
                }
            }
            if (apple.rows.isNotEmpty()) prefs.edit().putBoolean(HAD_RELEASES_KEY, true).apply()
            val appleNewCount = apple.rows.count { it.id in appleNewIds && it.playId !in heldAlbums && !DislikeMatch.isDisliked(disliked, it, dislikedNames) }
            // One notification a pass (the same one; it does not say how many).
            if (appleNewCount > 0 && newCount == 0 && notify) postNotification(appleNewCount)
            Timber.tag(TAG).i(
                "RADAR_APPLE rows=%d new=%d upcoming=%d dropped=%d",
                apple.rows.size, appleNewCount, apple.upcoming.size, apple.dropUpcomingIds.size,
            )
            saveIdentity(database)
            // Row 1266: counts only (rule 4) — store artists proven, not proven, not provable this pass, and channel pages read.
            Timber.tag(TAG).i(
                "RADAR_IDENTITY proven=%d notProven=%d unknown=%d pages=%d",
                identityCounts.get(0), identityCounts.get(1), identityCounts.get(2), identityCounts.get(3),
            )
            pruneUnproven(database, identitySince, today)
            // Row 968: Apple alone answered — the pass counts too.
            if (!answeredBeforeLastStep && sourceAnswered) prefs.edit().putLong(LAST_RUN_KEY, System.currentTimeMillis()).apply()

            // Row 969: the presaved releases that are out now go to the library.
            savePresaved(database, presavedOut, known.values + items + apple.rows, today)
            // Review of row 1216: a Spotify «Próximamente» card takes the date its album has in the discographies this pass read (out
            // early or moved), so it never sits beside the same release in «Estrenos»; one presaved and out now is saved too.
            val corrected = AppleReleases.correctedSpotifyCards(database.upcomingReleases().first(), spotifyDates)
            if (corrected.isNotEmpty()) {
                database.upsertUpcomingReleases(corrected)
                val heldOut = presavedOut.mapTo(HashSet()) { it.id }
                savePresaved(
                    database,
                    corrected.filter { it.presaved && it.id !in heldOut && !AppleReleases.dayOf(it).isAfter(today) },
                    known.values + items + apple.rows,
                    today,
                )
            }
            // Row 1268: with «Guardar en mi Biblioteca los estrenos de los artistas que sigo» on, the new releases go to the library. A
            // pass the user is watching ([notify] false: Novedades' refresh) does not keep its spinner on for the album pages it reads.
            val dislikedRelease: (ReleaseRadarItem) -> Boolean = { DislikeMatch.isDisliked(disliked, it, dislikedNames) }
            if (notify) {
                saveFollowedReleases(database, dislikedRelease)
            } else {
                context.applicationScope.launch(Dispatchers.IO) { saveFollowedReleases(database, dislikedRelease) }
            }

            // Row 968: the worker retries a pass no source answered.
            sourceAnswered
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            // Review of row 1266: the verdicts this pass obtained are kept (WorkManager cancels passes often: battery saver).
            withContext(kotlinx.coroutines.NonCancellable) { runCatching { saveIdentity(database) } }
            // Second review of row 1215: WorkManager cancels the pass (battery saver: 6 of 6 in a shared log) and [run]'s `also` never
            // runs: the check asked meanwhile is handed to the app's scope, which waits for the cancelled caller to end (its lock let go).
            runPendingDueCheck(context, after = coroutineContext[PassCaller]?.job)
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Release radar run failed")
            false
        }
    }

    // ── Spotify path (exact dates) ───────────────────────────────────────

    private data class SpotifyGather(
        val items: List<ReleaseRadarItem>,
        val feedOk: Boolean,
        /** Folded artist name → Apple id, from the iTunes album searches ([AppleReleases.artistIdFromAlbums]). */
        val appleIds: Map<String, String> = emptyMap(),
        /** Review of row 1216: Spotify album id → its exact date, every album the pass read (not only the window's). */
        val spotifyDates: Map<String, LocalDate> = emptyMap(),
        /**
         * Row 1215 (seventh/eighth reviews): the iTunes path's settled artists — iTunes answered and its newest release of the window is
         * in [items], or it has none there — by id, and by name in matchTitle form ([ReleaseRadarRetention.staleYtRows]).
         */
        val settledArtistIds: Set<String> = emptySet(),
        val settledNames: Set<String> = emptySet(),
    )

    private data class SpotifyReleaseHit(
        val album: SpotifyAlbum,
        val artistName: String,
        val date: LocalDate,
        val followed: Boolean,
    )

    private suspend fun gatherSpotify(
        database: MusicDatabase,
        today: LocalDate,
        windowStart: LocalDate,
        known: Map<String, ReleaseRadarItem>,
    ): SpotifyGather {
        // 1. Source artists. FOLLOWED (priority) = Spotify follows ∪ app-followed artists
        //    (artistsBookmarkedByNameAsc() now filters on followedByUserAt — registry #154).
        //    LISTENED = Spotify top artists ∪ local most-played artists.
        val followedSpotify = fetchFollowedSpotifyArtists()
        val bookmarked = database.artistsBookmarkedByNameAsc().first().map { it.artist }
        val followedNames = (followedSpotify.map { it.name } + bookmarked.map { it.name })
            .map { it.lowercase() }.toSet()
        val semaphore = Semaphore(MAX_CONCURRENCY)

        // 2. Per-artist discography (exact `date.isoString`). Followed first, capped so a huge library
        //    doesn't fan out into hundreds of requests.
        // Owner (2026-10-13): only artists he FOLLOWS may appear — listened-only artists are not scanned.
        // Owner 2026-12-01: «todo lo que muestra el radar de novedades sea en base a mis suscripciones». Artists subscribed IN AURA
        // only filtered the 50-item «What's new» feed, so their own releases were never scanned; now each is resolved to its Spotify
        // artist (exact name, cached) and its discography scanned too.
        val auraOnSpotify = resolveOnSpotify(bookmarked.map { it.name }, followedSpotify)
        // Row 1266: a Spotify artist found only by an Aura subscription's NAME (not followed on Spotify) adds nothing until his
        // discography proves he is that subscription ([sameArtist]); a namesake's releases were listed as his.
        val followedSpotifyIds = followedSpotify.mapTo(HashSet()) { it.id }
        val byName = auraOnSpotify.filter { it.id !in followedSpotifyIds }
            .associate { found -> found.id to bookmarked.firstOrNull { it.name == found.name } }
        // Aura subscriptions first: with more Spotify follows than MAX_ARTISTS_SCAN they would otherwise never be scanned.
        // Row 968: with more than MAX_ARTISTS_SCAN, each pass scans the next MAX_ARTISTS_SCAN of the list (scanShare).
        val scanArtists = (auraOnSpotify + followedSpotify).map { it to true }
            .distinctBy { it.first.id }
            .filter { it.first.id.isNotBlank() }
            .let { scanShare(it, SCAN_OFFSET_SPOTIFY_KEY) }

        // Auditoría del algoritmo (ronda 9, dueño: "vela que nada sea placebo"): emptyIsTrusted (más
        // abajo) decidía SOLO por el feed suplementario "What's new" (feedResult.isSuccess), nunca por
        // si este escaneo por artista — la fuente PRINCIPAL — de verdad funcionó. Cada llamada
        // individual ya se envolvía en su propio runCatching, así que una racha de fallos de red aquí
        // (rate-limit, token vencido a mitad de corrida) podía dejar `discoReleases` vacío en
        // silencio mientras el feed sí respondía bien — y el guard, leyendo solo el feed, igual
        // confiaba en el vacío y BORRABA un radar bueno de la semana anterior. Contar éxitos reales
        // (no solo intentos) es lo que permite distinguir "escaneamos y no había nada nuevo" de
        // "no pudimos escanear".
        val discoSuccesses = java.util.concurrent.atomic.AtomicInteger(0)
        val spotifyDates = java.util.concurrent.ConcurrentHashMap<String, LocalDate>()
        // Owner 2026-12-21 (collaborations): this pass's share of the artists whose «Aparece en» is read ([MAX_GUEST_SCAN]).
        val guestShare = pickGuestShare(scanArtists.map { it.first.id })
        // By Spotify id (two artists of one name are two artists): his name and YouTube channel (an Aura subscription's), his guest spots.
        val guestHits = java.util.concurrent.ConcurrentHashMap<String, Triple<String, String?, List<GuestHit>>>()
        val discoReleases = coroutineScope {
            scanArtists.map { (artist, followed) ->
                async {
                    semaphore.withPermit {
                        val albums = runCatching { Spotify.artistDiscography(artist.id).getOrThrow() }
                            .onSuccess { discoSuccesses.incrementAndGet() }
                            .onFailure { if (it !is kotlin.coroutines.cancellation.CancellationException) Timber.tag(TAG).w("Discography failed for an artist: %s", iad1tya.echo.music.utils.privacySafeSummary(it)) }
                            .getOrDefault(emptyList())
                            .onEach { album -> if (album.id.isNotBlank()) parseExactDate(album.releaseDate)?.let { spotifyDates[album.id] = it } }
                        // Row 1266: unproven (or not provable this pass), none of his releases.
                        if (artist.id in byName && albums.isNotEmpty() && byName[artist.id]
                                ?.let { sameArtist(RadarIdentity.SPOTIFY, artist.id, it, albums.map { album -> album.name }, today) } != true
                        ) return@withPermit emptyList<SpotifyReleaseHit>()
                        // Only for an artist proven his (above; an unanswered discography proves nothing): the records of other artists he is on, with Spotify's exact day.
                        if (artist.id in guestShare && albums.isNotEmpty() && artist.name.isNotBlank()) {
                            val page = iad1tya.echo.music.spotify.SpotifyArtistInfo.APPEARS_ON_PAGE
                            val appearsOn = runCatching { Spotify.artistAppearsOn(artist.id, page).getOrThrow() }
                                .onFailure { if (it is kotlin.coroutines.cancellation.CancellationException) throw it }
                                .getOrNull()
                                ?.let { iad1tya.echo.music.spotify.SpotifyArtistInfo.appearsOnOf(it) }.orEmpty()
                            guestHits[artist.id] = Triple(artist.name, byName[artist.id]?.id, appearsOn.mapNotNull { item -> spotifyGuest(item, artist.name) })
                        }
                        albums.toReleaseHits(artist.name, followed, today, windowStart)
                    }
                }
            }.awaitAll().flatten()
        }
        // Trusted when there was nothing to scan (not a failure, just no followed/listened artists),
        // or when at least one scan genuinely succeeded — never when every single call failed.
        val discogOk = scanArtists.isEmpty() || discoSuccesses.get() > 0

        // 3. "What's new" feed (exact dates) as a supplementary pool, filtered to followed/listened artists.
        val feedResult = Spotify.newReleases(limit = 50)
        if (feedResult.isSuccess || discoSuccesses.get() > 0) sourceAnswered = true
        val feedReleases = feedResult.getOrNull()?.albums?.items.orEmpty().mapNotNull { album ->
            val artistName = album.artists.firstOrNull()?.name ?: return@mapNotNull null
            if (artistName.lowercase() !in followedNames) return@mapNotNull null
            // Row 1266: the name alone is not the artist — only a Spotify artist he follows there, or one proven his Aura subscription.
            val artistId = album.artists.firstOrNull()?.id.orEmpty()
            val proven = artistId in followedSpotifyIds || byName[artistId]
                ?.let { identity[RadarIdentity.key(RadarIdentity.SPOTIFY, artistId, it.id)]?.proven } == true
            if (!proven) return@mapNotNull null
            val date = parseExactDate(album.releaseDate) ?: return@mapNotNull null
            if (date.isBefore(windowStart) || date.isAfter(today)) return@mapNotNull null
            SpotifyReleaseHit(album, artistName, date, followed = artistName.lowercase() in followedNames)
        }

        // 4. Resolve each Spotify release → a playable YouTube Music album browseId (bounded concurrency).
        //    A release the table already holds reuses its stored browseId: with the 60-day window (row 674) the
        //    same releases come back on every run, and only the new ones cost a YouTube search.
        //    Review of row 674 (battery, rule 7): only the hits that can reach this pass's list are searched (newest
        //    per artist, ranked, capped), and one older than LOOKUP_RETRY_DAYS is searched once, not every pass.
        val allHits = ReleaseRadarMatching.newestPerArtistRanked(
            (discoReleases + feedReleases).distinctBy { it.album.id },
            artist = { it.artistName },
            date = { it.date },
            followed = { it.followed },
            cap = MAX_ITEMS,
        )
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val lookups = java.util.concurrent.ConcurrentHashMap(
            ReleaseRadarRetention.readLookups(prefs.getStringSet(LOOKED_UP_KEY, null).orEmpty(), today),
        )
        val candidates = coroutineScope {
            allHits.map { hit ->
                async {
                    val key = ReleaseRadarMatching.dedupeKey(hit.artistName, hit.album.name)
                    val stored = known[key]
                    // Row 1215 (fifth review): reused only when it is this release — an older single of the album's name is not the album,
                    // and a year-only YouTube row proves neither (it is searched; its album is not excluded).
                    val older = stored?.takeIf { ReleaseRadarRetention.olderHeldRelease(it, hit.date) }
                    if (stored != null && stored.playId.isNotBlank() && ReleaseRadarRetention.sameHeldRelease(stored, hit.date)) {
                        return@async ReleaseCandidate(
                            title = hit.album.name,
                            artist = hit.artistName,
                            date = hit.date,
                            source = "spotify",
                            artworkUri = hit.album.images.firstOrNull()?.url ?: stored.artworkUri,
                            playId = stored.playId,
                            followed = hit.followed,
                            // From Spotify, not the stored row: rows from before row 653 hold «Release».
                            type = ReleaseRadarMatching.releaseType(hit.album.albumType, hit.album.totalTracks, hit.album.name),
                        )
                    }
                    if (!ReleaseRadarRetention.needsLookup(hit.date, today, lookups.containsKey(key))) return@async null
                    semaphore.withPermit {
                        val type = ReleaseRadarMatching.releaseType(hit.album.albumType, hit.album.totalTracks, hit.album.name)
                        // Recorded only when YouTube answered: a failed request is retried next pass.
                        // Fifth review: chosen among ALL the strict matches — not the older single's album, not another year's, an album
                        // never a «Single» ([ReleaseRadarRetention.pickYouTubeAlbum]).
                        val ytMatch = runCatching {
                            matchSpotifyToYoutubeAlbum(hit.album.name, hit.artistName) { lookups[key] = today.toEpochDay() }
                        }.getOrNull()?.let {
                            ReleaseRadarRetention.pickYouTubeAlbum(
                                it, setOfNotNull(older?.playId), hit.date.year, type, hit.album.name, hit.album.totalTracks,
                            )
                        }
                        ytMatch?.let {
                            ReleaseCandidate(
                                title = hit.album.name,
                                artist = hit.artistName,
                                date = hit.date,
                                source = "spotify",
                                artworkUri = hit.album.images.firstOrNull()?.url ?: it.thumbnail,
                                playId = it.id,
                                followed = hit.followed,
                                type = type,
                            )
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        // Owner 2026-12-21: a followed artist's guest spots, the newest per artist ([guestCandidate]); never a record in a followed
        // artist's own discography (a joint album is his own release).
        val ownSpotifyIds = discoReleases.mapTo(HashSet()) { it.album.id }
        val collabs = coroutineScope {
            guestHits.values.map { (name, channelId, guests) ->
                async {
                    semaphore.withPermit {
                        guestCandidate(name, channelId, guests.filter { it.storeId !in ownSpotifyIds }, "spotify", windowStart, today, known, lookups)
                    }
                }
            }.awaitAll().filterNotNull()
        }
        prefs.edit().putStringSet(LOOKED_UP_KEY, ReleaseRadarRetention.writeLookups(lookups)).apply()

        val ranked = ReleaseRadarMatching.rankForRadar(
            ReleaseRadarMatching.onePerArtist(ReleaseRadarMatching.dedupe(withCollabs(candidates, collabs, known))),
            cap = MAX_ITEMS,
        )
        val items = ranked.map { it.toEntity(artistIdFor(it, bookmarked)) }
        // BOTH sources must be trustworthy for an empty result to mean "no releases this week" — the
        // discography scan is the PRIMARY source (see discogOk above); the feed is only supplementary,
        // so its success alone was never enough to justify wiping a good radar.
        feedResult.getOrNull()?.albums?.items.orEmpty().forEach { album -> if (album.id.isNotBlank()) parseExactDate(album.releaseDate)?.let { spotifyDates[album.id] = it } }
        return SpotifyGather(items = items, feedOk = feedResult.isSuccess && discogOk, spotifyDates = HashMap(spotifyDates))
    }

    /**
     * The Spotify artist of each name not already in [already], by exact normalized name. A name's answer (id, or none) is kept in
     * [SPOTIFY_IDS_KEY] so a pass searches each subscribed artist once, not every run (battery, rule 7).
     */
    private suspend fun resolveOnSpotify(names: List<String>, already: List<SpotifyArtist>): List<SpotifyArtist> {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val cache = java.util.concurrent.ConcurrentHashMap<String, String>()
        prefs.getStringSet(SPOTIFY_IDS_KEY, null).orEmpty().forEach { entry ->
            val tab = entry.indexOf('\t')
            if (tab > 0) cache[entry.substring(0, tab)] = entry.substring(tab + 1)
        }
        val have = already.map { normalizeForMatch(it.name) }.toSet()
        val wanted = names.map { it to normalizeForMatch(it) }
            .filter { (_, key) -> key.isNotBlank() && key !in have }
            .distinctBy { it.second }
        // Row 968: every subscribed name is used; only the searches are capped — at most MAX_ARTISTS_SCAN names not resolved
        // yet per pass, so the names past the 80th are resolved over the next passes instead of never.
        val toSearch = wanted.filter { (_, key) -> !cache.containsKey(key) }.take(MAX_ARTISTS_SCAN).mapTo(HashSet()) { it.second }
        val semaphore = Semaphore(MAX_CONCURRENCY)
        val found = coroutineScope {
            wanted.map { (name, key) ->
                async {
                    cache[key]?.let { id -> return@async id.takeIf { it.isNotBlank() }?.let { SpotifyArtist(id = it, name = name) } }
                    if (key !in toSearch) return@async null
                    semaphore.withPermit {
                        val result = Spotify.search(name, types = listOf("artist"), limit = 5).getOrNull() ?: return@withPermit null
                        val match = result.artists?.items.orEmpty().firstOrNull { normalizeForMatch(it.name) == key && it.id.isNotBlank() }
                        cache[key] = match?.id.orEmpty()
                        // Review of row 1266: under the subscription's own name, as a cached answer is (Spotify writes «Beyoncé» or
                        // «AURORA» for «Beyonce» or «Aurora»): gatherSpotify's byName finds the subscription by it.
                        match?.let { SpotifyArtist(id = it.id, name = name) }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        prefs.edit().putStringSet(SPOTIFY_IDS_KEY, cache.map { (k, v) -> "$k\t$v" }.toSet()).apply()
        return found
    }

    /**
     * The radar without Spotify: the artists subscribed in Aura, their releases with an EXACT date from the public iTunes
     * Search API ([iad1tya.echo.music.utils.iTunesDiscography.fetchAlbumMeta], the same source the discographies use), only
     * those inside [windowStart]..[today], the newest per artist, each resolved to a playable YouTube Music album with the
     * same strict match as the Spotify path. A release already stored reuses its album; one older than
     * [ReleaseRadarRetention.LOOKUP_RETRY_DAYS] is searched once. [SpotifyGather.feedOk] is false when iTunes answered for
     * no artist at all (no network): then the caller falls back to YouTube and keeps the table.
     */
    private suspend fun gatherItunes(
        database: MusicDatabase,
        today: LocalDate,
        windowStart: LocalDate,
        known: Map<String, ReleaseRadarItem>,
    ): SpotifyGather {
        val artists = database.artistsBookmarkedByNameAsc().first().map { it.artist }
            .filter { it.name.isNotBlank() }
            .distinctBy { normalizeForMatch(it.name) }
            .let { scanShare(it, SCAN_OFFSET_ITUNES_KEY) }
        if (artists.isEmpty()) {
            sourceAnswered = true // Nobody to ask is an answer: no subscriptions, nothing to retry.
            return SpotifyGather(emptyList(), feedOk = true)
        }
        val semaphore = Semaphore(MAX_CONCURRENCY)
        val answered = java.util.concurrent.atomic.AtomicInteger(0)
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val lookups = java.util.concurrent.ConcurrentHashMap(
            ReleaseRadarRetention.readLookups(prefs.getStringSet(LOOKED_UP_KEY, null).orEmpty(), today),
        )
        val appleIds = java.util.concurrent.ConcurrentHashMap<String, String>()
        // Row 1215 (eighth review): the artists iTunes answered with nothing inside the window (their year-only rows are not this window's).
        val noneInWindow = java.util.concurrent.ConcurrentHashMap.newKeySet<iad1tya.echo.music.db.entities.ArtistEntity>()
        // Owner 2026-12-21: this pass's share of the artists whose «feat.» titles are searched ([MAX_GUEST_SCAN]).
        val featShare = pickGuestShare(artists.map { it.id })
        val candidates = coroutineScope {
            artists.map { artist ->
                async {
                    semaphore.withPermit {
                        // Owner 2026-12-21: the same answer also gives the releases where he is a guest ([guestCandidate]).
                        val split = iad1tya.echo.music.utils.iTunesDiscography.fetchAlbumMetaWithGuestsOrNull(artist.name)
                        val found = split?.first.orEmpty()
                        if (found.isNotEmpty()) answered.incrementAndGet()
                        val appleId = AppleReleases.artistIdFromAlbums(artist.name, found.map { it.artistName to it.artistId })
                        appleId?.let { appleIds[AppleReleases.nameKey(artist.name)] = it }
                        // Row 1266: only the albums of the iTunes artist proven to be this subscription ([sameArtist]); a namesake's, or
                        // an artist not provable this pass, none (and he is not settled: his year-only rows stay).
                        val own = found.filter { it.artistId == appleId }
                        val hits = if (appleId != null && own.isNotEmpty() &&
                            sameArtist(RadarIdentity.APPLE, appleId, artist, own.map { it.title }, today) == true
                        ) own else emptyList()
                        // Only for an artist proven to be this subscription this pass (row 1266): a namesake's guest spots, none.
                        val featured = if (hits.isNotEmpty() && artist.id in featShare) {
                            iad1tya.echo.music.utils.iTunesDiscography.fetchFeaturedInOrNull(artist.name).orEmpty()
                        } else emptyList()
                        val collab = if (hits.isEmpty()) null else guestCandidate(
                            artist.name, artist.id, (split?.second.orEmpty() + featured).mapNotNull { it.asGuest() }, "itunes", windowStart, today, known, lookups,
                        )
                        val newest = hits.mapNotNull { hit -> parseExactDate(hit.releaseDate)?.let { hit to it } }
                            .filter { (_, date) -> !date.isBefore(windowStart) && !date.isAfter(today) }
                            .maxByOrNull { (_, date) -> date }
                            ?: run {
                                if (hits.isNotEmpty()) noneInWindow += artist
                                return@withPermit null to collab
                            }
                        val (hit, date) = newest
                        val title = iad1tya.echo.music.utils.ExternalCatalog.itunesCollectionTitle(hit.title)
                        val type = ReleaseRadarMatching.releaseType(null, hit.trackCount, hit.title)
                        val key = ReleaseRadarMatching.dedupeKey(artist.name, title)
                        val stored = known[key]
                        // Row 1215 (fifth review): only when it is this release, as on the Spotify path.
                        val older = stored?.takeIf { ReleaseRadarRetention.olderHeldRelease(it, date) }
                        if (stored != null && stored.playId.isNotBlank() && ReleaseRadarRetention.sameHeldRelease(stored, date)) {
                            return@withPermit ReleaseCandidate(title, artist.name, date, "itunes", stored.artworkUri, stored.playId, true, type) to collab
                        }
                        if (!ReleaseRadarRetention.needsLookup(date, today, lookups.containsKey(key))) return@withPermit null to collab
                        val yt = runCatching {
                            matchSpotifyToYoutubeAlbum(title, artist.name) { lookups[key] = today.toEpochDay() }
                        }.getOrNull()?.let {
                            ReleaseRadarRetention.pickYouTubeAlbum(
                                it, setOfNotNull(older?.playId), date.year, ReleaseRadarRetention.searchType(type, hit.trackCount),
                                title, hit.trackCount,
                            )
                        }
                            ?: return@withPermit null to collab
                        ReleaseCandidate(title, artist.name, date, "itunes", yt.thumbnail, yt.id, true, type) to collab
                    }
                }
            }.awaitAll().let { pairs -> withCollabs(pairs.mapNotNull { it.first }, pairs.mapNotNull { it.second }, known) }
        }
        prefs.edit().putStringSet(LOOKED_UP_KEY, ReleaseRadarRetention.writeLookups(lookups)).apply()
        if (answered.get() > 0) sourceAnswered = true
        val ranked = ReleaseRadarMatching.rankForRadar(
            ReleaseRadarMatching.onePerArtist(ReleaseRadarMatching.dedupe(candidates)),
            cap = MAX_ITEMS,
        )
        val rows = ranked.map { it.toEntity(artistIdFor(it, artists)) }
        // Eighth review: settled — iTunes gave the artist's newest release of the window and it is in this pass's rows, or it has none.
        return SpotifyGather(
            items = rows,
            feedOk = answered.get() > 0,
            appleIds = appleIds,
            settledArtistIds = (rows.map { it.artistId } + noneInWindow.map { it.id }).filterTo(HashSet()) { it.isNotBlank() },
            settledNames = (rows.map { it.artist } + noneInWindow.map { it.name }).mapNotNullTo(HashSet()) {
                normalizeForMatch(it).takeIf(String::isNotEmpty)
            },
        )
    }

    /** Owner 2026-12-21: one release where a followed artist is a guest — its [credit] (the release's own artists), title and exact day. */
    private data class GuestHit(
        val credit: String,
        val title: String,
        val date: LocalDate,
        val type: String,
        val trackCount: Int,
        val artwork: String? = null,
        /** Spotify's album id, so a release in a followed artist's own discography is not his guest spot too; "" from iTunes. */
        val storeId: String = "",
    )

    /** An iTunes guest hit ([iad1tya.echo.music.utils.iTunesDiscography]) with its exact day and credit; null without them. */
    private fun iad1tya.echo.music.utils.ItunesAlbumHit.asGuest(): GuestHit? {
        val date = parseExactDate(releaseDate) ?: return null
        val credit = artistName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return GuestHit(
            credit, iad1tya.echo.music.utils.ExternalCatalog.itunesCollectionTitle(title), date,
            ReleaseRadarMatching.releaseType(null, trackCount, title), trackCount,
        )
    }

    /**
     * Owner 2026-12-21: [own] and the guest spots ([collabs]). A joint album of two followed artists is the lead's own release: the
     * guest's row of it is not added again (nor one an album already held under another key plays).
     */
    private fun withCollabs(own: List<ReleaseCandidate>, collabs: List<ReleaseCandidate>, known: Map<String, ReleaseRadarItem>): List<ReleaseCandidate> {
        val ownAlbums = own.mapTo(HashSet()) { it.playId } +
            known.values.mapNotNull { it.playId.takeIf(String::isNotBlank) }
        return own + collabs
            .filter { collab -> collab.playId !in ownAlbums || known[ReleaseRadarMatching.dedupeKey(collab)]?.playId == collab.playId }
            .distinctBy { it.playId }
    }

    /**
     * Owner 2026-12-21 («colaboraciones: que entren las canciones donde un artista que sigues sale invitado», as Spotify's Release Radar):
     * the newest release of the window where [followed] is a guest ([guests]: a joint credit or a «feat.» title from iTunes, Spotify's
     * «Aparece en»), as a radar row under its own credit («X & Juan Luis Guerra»). The same rules as his own release: a stored row of it
     * is reused, the YouTube Music album is searched per [ReleaseRadarRetention.needsLookup] and must name HIM among its artists
     * ([matchSpotifyToYoutubeAlbum] with his name; review: never an album naming a namesake, another channel of his name —
     * [ReleaseRadarRetention.withoutNamesakes] with [followedChannelId]), never an older release of that title. Null when there is none,
     * or no album was found.
     */
    private suspend fun guestCandidate(
        followed: String,
        followedChannelId: String?,
        guests: List<GuestHit>,
        source: String,
        windowStart: LocalDate,
        today: LocalDate,
        known: Map<String, ReleaseRadarItem>,
        lookups: MutableMap<String, Long>,
    ): ReleaseCandidate? {
        val hit = guests.filter { !it.date.isBefore(windowStart) && !it.date.isAfter(today) }.maxByOrNull { it.date } ?: return null
        val key = ReleaseRadarMatching.dedupeKey(hit.credit, hit.title)
        val stored = known[key]
        if (stored != null && stored.playId.isNotBlank() && ReleaseRadarRetention.sameHeldRelease(stored, hit.date)) {
            return ReleaseCandidate(hit.title, hit.credit, hit.date, source, hit.artwork ?: stored.artworkUri, stored.playId, true, hit.type)
        }
        if (!ReleaseRadarRetention.needsLookup(hit.date, today, lookups.containsKey(key))) return null
        val older = stored?.takeIf { ReleaseRadarRetention.olderHeldRelease(it, hit.date) }
        val yt = runCatching {
            matchSpotifyToYoutubeAlbum(hit.title, followed) { lookups[key] = today.toEpochDay() }
        }.getOrNull()?.let {
            ReleaseRadarRetention.pickYouTubeAlbum(
                ReleaseRadarRetention.withoutNamesakes(it, followed, followedChannelId), setOfNotNull(older?.playId), hit.date.year,
                ReleaseRadarRetention.searchType(hit.type, hit.trackCount), hit.title, hit.trackCount,
            )
        } ?: return null
        return ReleaseCandidate(hit.title, hit.credit, hit.date, source, hit.artwork ?: yt.thumbnail, yt.id, true, hit.type)
    }

    // ── Apple Music (exact dates the same day, and announced releases) ──────────

    /** What the Apple step adds: playable radar rows, the «Próximamente» cards it keeps, and the ones of its own it removes. */
    private data class AppleGather(
        val rows: List<ReleaseRadarItem>,
        val upcoming: List<UpcomingReleaseEntity>,
        val dropUpcomingIds: List<String>,
    ) {
        companion object {
            val NONE = AppleGather(emptyList(), emptyList(), emptyList())
        }
    }

    /**
     * Owner 2026-12-03 («Novedades con Apple»): the artists subscribed in Aura, as Apple Music lists their releases ([AppleReleases]).
     *  - A release out inside the window that this pass did not bring (no row with its key, no newer release of that artist) is searched
     *    on YouTube Music with the same strict match and the same retry rule as the other paths; found, it is a normal playable row with
     *    Apple's exact date. Not found yet, it is a «No disponible aún» card in «Próximamente» while it is still searched every pass.
     *  - A release announced for after today is a «Próximamente» card with its date; it is not searched until it is out.
     * Bounded (rule 7): the Apple ids are searched once per artist ([AppleReleases.RESOLVE_PER_PASS] new ones a pass) and remembered,
     * then ten artists per request; YouTube searches only for the newest release per artist inside the pass's cap. Never throws.
     */
    private suspend fun gatherApple(
        database: MusicDatabase,
        today: LocalDate,
        windowStart: LocalDate,
        known: Map<String, ReleaseRadarItem>,
        items: List<ReleaseRadarItem>,
        lookupsAtStart: Map<String, Long>,
        itunesAppleIds: Map<String, String>,
    ): AppleGather {
        val followed = database.artistsBookmarkedByNameAsc().first().map { it.artist }
        // Row 366: the cards of an artist no longer subscribed go, also when none is left or Apple does not answer (nothing else prunes them).
        val unfollowed = AppleReleases.unfollowedCards(database.upcomingReleases().first(), followed.mapTo(HashSet()) { it.id })
        val onlyUnfollowed = AppleGather(emptyList(), emptyList(), unfollowed)
        val artists = followed
            .filter { it.name.isNotBlank() }
            .distinctBy { AppleReleases.nameKey(it.name) }
            .let { scanShare(it, SCAN_OFFSET_APPLE_KEY) }
        if (artists.isEmpty()) return onlyUnfollowed
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        // A pass that met the rate limit a moment ago (a pull right after it): nothing is asked, the cards stay as they are.
        if (AppleReleases.coolingDown(prefs.getLong(APPLE_LIMITED_AT_KEY, 0L), System.currentTimeMillis())) return onlyUnfollowed
        val store = iad1tya.echo.music.utils.systemRegionCode()
        val storedIds = prefs.getStringSet(APPLE_IDS_KEY, null).orEmpty().mapNotNull { entry ->
            val tab = entry.indexOf('\t')
            if (tab > 0) entry.substring(0, tab) to entry.substring(tab + 1) else null
        }.toMap()
        // One iTunes session for the pass: the first rate-limit answer stops the Apple step (the next pass asks again).
        val session = AppleReleases.ItunesSession(store)
        val appleIds = AppleReleases.resolveArtistIds(artists.map { it.name }, storedIds + itunesAppleIds, session)
        prefs.edit().putStringSet(APPLE_IDS_KEY, appleIds.map { (k, v) -> "$k\t$v" }.toSet()).apply()
        val noteLimit = { if (session.limited) prefs.edit().putLong(APPLE_LIMITED_AT_KEY, System.currentTimeMillis()).apply() }
        noteLimit()
        val byAppleId = artists.mapNotNull { artist ->
            appleIds[AppleReleases.nameKey(artist.name)]?.takeIf { it.isNotBlank() }?.let { it to artist }
        }.toMap()
        if (byAppleId.isEmpty()) return onlyUnfollowed
        // The artists Apple answered longest ago go first: a rate limit no longer cuts off the same artists on every pass.
        val answeredAt = AppleReleases.readAnsweredAt(prefs.getStringSet(APPLE_ANSWERED_AT_KEY, null).orEmpty())
        val (releases, answered) = AppleReleases.fetchRecent(AppleReleases.oldestAnsweredFirst(byAppleId.keys.toList(), answeredAt), session)
        noteLimit()
        if (answered.isNotEmpty()) {
            val keep = appleIds.values.filterTo(HashSet()) { it.isNotBlank() }
            prefs.edit().putStringSet(APPLE_ANSWERED_AT_KEY, AppleReleases.writeAnsweredAt(answeredAt, answered, System.currentTimeMillis(), keep)).apply()
        }
        if (answered.isEmpty()) return onlyUnfollowed
        sourceAnswered = true
        // Row 1266: Apple's artist was found by the subscription's NAME — only one proven his ([sameArtist]) gives releases and cards. A
        // namesake answered with nothing (his cards go below); one not provable this pass did not answer (his cards stay as they are).
        // Review: checked in parallel, bounded like the other steps (rule 7), not one channel page after another.
        val identityPermits = Semaphore(MAX_CONCURRENCY)
        val sameArtists = coroutineScope {
            answered.map { appleId ->
                async {
                    appleId to byAppleId[appleId]?.let { artist ->
                        identityPermits.withPermit {
                            sameArtist(RadarIdentity.APPLE, appleId, artist, releases.filter { it.artistId == appleId }.map { it.title }, today)
                        }
                    }
                }
            }.awaitAll().toMap()
        }
        val provenIds = sameArtists.filterValues { it == true }.keys
        val split = AppleReleases.split(releases, provenIds, today, windowStart)
        // Row 1215 (fifth review): each Apple card's type, for a «Guardar al estrenarse» card searched on its last day ([savePresaved]).
        appleCardTypes = appleCardTypes + (split.released + split.upcoming).associate { release ->
            AppleReleases.UPCOMING_ID_PREFIX + release.appleId to (
                ReleaseRadarRetention.searchType(ReleaseRadarMatching.releaseType(null, release.trackCount, release.rawTitle), release.trackCount)
                    to release.trackCount
                )
        }

        // Row 1215 (fourth review): a key held by an OLDER release of that name (the single weeks before the album) does not stand for
        // the album: the album is searched, and the single's own album id found again is not it.
        val heldRows = known.filterValues { it.playId.isNotBlank() } + items.associateBy { it.id }
        val newestInPass = items.groupBy { normalizeForMatch(it.artist) }.mapValues { (_, rows) -> rows.maxOf { it.releaseDate.toLocalDate() } }
        // Seventh review (rule 7): the pass's own rows by release ([AppleReleases.releasedOn]: Spotify's single «Instagram» is Apple's
        // «Instagram (feat. Blessd & Wisin)») — such a release of the same days is not searched again on every pass; and a card a
        // «Próximamente» check found already listed under another key ([DUE_HELD_KEY]) is not searched for the 7 days it stays out.
        val passDays = AppleReleases.releasedDays(items)
        val heldBefore = synchronized(DUE_MARKS_LOCK) { AppleReleases.readHeldCards(prefs.getStringSet(DUE_HELD_KEY, null).orEmpty()).keys }
        val lookups = java.util.concurrent.ConcurrentHashMap(
            ReleaseRadarRetention.readLookups(prefs.getStringSet(LOOKED_UP_KEY, null).orEmpty(), today),
        )
        val notOnYouTube = java.util.concurrent.ConcurrentLinkedQueue<AppleReleases.Release>()
        val semaphore = Semaphore(MAX_CONCURRENCY)
        val newest = ReleaseRadarMatching.newestPerArtistRanked(
            split.released,
            artist = { it.artistId },
            date = { it.date },
            followed = { true },
            cap = MAX_ITEMS,
        )
        val found = coroutineScope {
            newest.map { release ->
                async {
                    val artist = byAppleId[release.artistId] ?: return@async null
                    val key = ReleaseRadarMatching.dedupeKey(artist.name, release.title)
                    val heldRow = heldRows[key]
                    if (heldRow != null && ReleaseRadarRetention.sameHeldRelease(heldRow, release.date)) return@async null
                    // Fifth review: only an OLDER release's album is excluded; a year-only row proves nothing (searched, not excluded).
                    val olderId = heldRow?.takeIf { ReleaseRadarRetention.olderHeldRelease(it, release.date) }?.playId
                    val passNewest = newestInPass[normalizeForMatch(artist.name)]
                    // Sixth review of row 1215: only a NEWER release of the pass stands for the artist — the single «X (feat. Y)» of the
                    // album's own day no longer keeps the album «X» from being searched.
                    if (passNewest != null && passNewest.isAfter(release.date)) return@async null
                    if (AppleReleases.releasedOn(artist.name, release.title, passDays)?.let { !it.isBefore(release.date.minusDays(1)) } == true) {
                        return@async null
                    }
                    if (AppleReleases.UPCOMING_ID_PREFIX + release.appleId in heldBefore) return@async null
                    // Searched by this pass's own path a moment ago and not found: YouTube Music does not have it yet.
                    val searchedThisPass = lookups[key] == today.toEpochDay() && lookupsAtStart[key] != today.toEpochDay()
                    val yt = if (searchedThisPass || !ReleaseRadarRetention.needsLookup(release.date, today, lookups.containsKey(key))) {
                        null
                    } else {
                        semaphore.withPermit {
                            runCatching { matchSpotifyToYoutubeAlbum(release.title, artist.name) { lookups[key] = today.toEpochDay() } }.getOrNull()
                                ?.let { matches ->
                                    ReleaseRadarRetention.pickYouTubeAlbum(
                                        matches, setOfNotNull(olderId), release.date.year,
                                        ReleaseRadarRetention.searchType(
                                            ReleaseRadarMatching.releaseType(null, release.trackCount, release.rawTitle), release.trackCount,
                                        ),
                                        release.title, release.trackCount,
                                    )
                                }
                        }
                    }
                    if (yt == null) {
                        notOnYouTube += release
                        return@async null
                    }
                    ReleaseCandidate(
                        title = release.title,
                        artist = artist.name,
                        date = release.date,
                        source = AppleReleases.SOURCE_APPLE,
                        artworkUri = release.artworkUrl ?: yt.thumbnail,
                        playId = yt.id,
                        followed = true,
                        type = ReleaseRadarMatching.releaseType(null, release.trackCount, release.rawTitle),
                    )
                }
            }.awaitAll().filterNotNull()
        }
        prefs.edit().putStringSet(LOOKED_UP_KEY, ReleaseRadarRetention.writeLookups(lookups)).apply()

        val keptSince = AppleReleases.unavailableKeptSince(today)
        val existing = database.upcomingReleases().first()
        // What this step found on YouTube Music, as radar rows (the album of each release it searched).
        val foundAll = found.map { it.toEntity(artistIdFor(it, artists)) }
        val releasedRows = known.values + items + foundAll
        val previous = existing.associateBy { it.id }
        val answeredArtists = sameArtists.filterValues { it != null }.keys.mapNotNullTo(HashSet()) { byAppleId[it]?.id }
        // Row 1215 (fifth/sixth reviews): «Guardar al estrenarse» follows the release when Apple gives it under a new id (a pre-order's
        // id replaced at release): only from a marked card Apple no longer gives at all (its artist answered), to a card of the same
        // release ([AppleReleases.sameCardRelease], one way) on the SAME day — never to the single «X - Single» a week before the marked album «X»,
        // nor to the other edition (explicit / clean) Apple still lists; unmarking the new card then stays (the old one is gone below).
        val splitIds = (split.released + split.upcoming).mapTo(HashSet()) { AppleReleases.UPCOMING_ID_PREFIX + it.appleId }
        val goneMarked = AppleReleases.goneMarkedCards(existing, splitIds, answeredArtists)
        // Sixth review (rule 7): a card whose album a «Próximamente» check found already listed under another key ([UpcomingDueCheck
        // .Slot.HELD]: «&» / «y», «Pa'» / «Pa») is out while that album is in the table — it is not written back for the check to prove
        // again on every pass.
        val releasedPlayIds = releasedRows.filterNot(ReleaseRadarRetention::isHiddenYt).mapNotNullTo(HashSet()) { it.playId.takeIf(String::isNotBlank) }
        val heldOut = synchronized(DUE_MARKS_LOCK) {
            val held = AppleReleases.readHeldCards(prefs.getStringSet(DUE_HELD_KEY, null).orEmpty())
                .filterValues { it in releasedPlayIds }
            prefs.edit().putStringSet(DUE_HELD_KEY, AppleReleases.writeHeldCards(held)).apply()
            held.keys
        }
        val listedCards = (split.upcoming + notOnYouTube.filter { !it.date.isBefore(keptSince) })
            .distinctBy { it.appleId }
            .mapNotNull { release ->
                val artist = byAppleId[release.artistId] ?: return@mapNotNull null
                AppleReleases.upcomingRow(release, artist.id, previous[AppleReleases.UPCOMING_ID_PREFIX + release.appleId])
                    .copy(artistName = artist.name)
                    .let { card ->
                        val carried = !card.presaved && goneMarked.any { AppleReleases.sameCardRelease(it, card) }
                        if (carried) card.copy(presaved = true) else card
                    }
            }
            .filterNot { it.id in heldOut }
        // Row 1215 (fifth review): a release the radar already lists ([AppleReleases.releasedOn]: its key, or Apple's «Instagram (feat.
        // X)» as Spotify's single «Instagram») is out — no «No disponible aún» card for it (rows: the table, this pass's, this step's).
        val cards = AppleReleases.withoutReleased(listedCards, releasedRows)
        val cardIds = cards.mapTo(HashSet()) { it.id }
        // Row 1215 (fifth review): an album the table already lists under another key (Spotify's «Instagram» for Apple's «Instagram (feat.
        // Blessd & Wisin)») is out, and is not written a second time (a year-only row of it is [ReleaseRadarRetention.upgradeYtRows]'s).
        val listedAlbums = (known.values + items).filter { it.source != ReleaseRadarRetention.SOURCE_YT && it.playId.isNotBlank() }
            .groupBy({ it.playId }, { it.id })
        val foundRows = foundAll.filter { row -> listedAlbums[row.playId].orEmpty().all { it == row.id } }
        // Row 1215 (fourth review): a card on its eve, its day or the days after has no release row yet (this pass skipped it as held
        // by an older single, or as not the artist's newest) — it stays for the «Próximamente» check, which proves it; never dropped
        // without its row. Fifth review: only while Apple still gives its id (an id replaced or withdrawn at release goes once its
        // artist answered). Sixth review: nor once a check found its album listed under another key (above).
        val stillListed = split.released.mapTo(HashSet()) { AppleReleases.UPCOMING_ID_PREFIX + it.appleId }
        // Row 969: a presaved card is left to the pass's presave step (savePresaved), which removes it once its album is saved — unless
        // Apple no longer gives it and a card of this pass (a new id of the same release, the same day) carries its «Guardar al estrenarse».
        val drop = existing.filter { row ->
            AppleReleases.isAppleUpcoming(row) && row.id !in cardIds && !row.presaved &&
                (row.artistId in answeredArtists || AppleReleases.dayOf(row).isBefore(keptSince)) &&
                !(row.id in stillListed && row.id !in heldOut && AppleReleases.awaitsItsRow(row, today, releasedRows))
        }.map { it.id } + goneMarked.filter { marked ->
            cards.any { it.presaved && it.id != marked.id && AppleReleases.sameCardRelease(marked, it) }
        }.map { it.id }
        return AppleGather(
            rows = foundRows,
            upcoming = cards,
            dropUpcomingIds = (drop + unfollowed).distinct(),
        )
    }

    /** Pages the user's followed Spotify artists (bounded by [MAX_ARTISTS_SCAN]). */
    private suspend fun fetchFollowedSpotifyArtists(): List<SpotifyArtist> {
        val out = mutableListOf<SpotifyArtist>()
        var offset = 0
        val limit = 50
        while (out.size < MAX_ARTISTS_SCAN) {
            val page = runCatching { Spotify.myArtists(limit = limit, offset = offset).getOrThrow() }
                .getOrNull() ?: break
            if (page.items.isEmpty()) break
            out += page.items
            offset += page.items.size
            if (offset >= page.total || page.items.size < limit) break
        }
        return out
    }

    /**
     * Owner 2026-12-21: one record of Spotify's «Aparece en» of [followed] as a guest spot — credited to the record's own artists, with
     * Spotify's exact day; null without one, or when it is credited to him (his own release).
     */
    private fun spotifyGuest(item: iad1tya.echo.music.spotify.SpotifyArtistInfo.AppearsOn, followed: String): GuestHit? {
        val release = item.release
        // Review: a compilation (a label's «Various Artists») is no guest spot, and its newer date hid his real one.
        if (release.kind.equals("COMPILATION", ignoreCase = true)) return null
        val date = parseExactDate(release.releaseDate) ?: return null
        val artists = item.artists.filter { it.isNotBlank() }
        val him = iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(followed)
        if (artists.isEmpty() || artists.any { iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(it) == him }) return null
        return GuestHit(
            credit = artists.joinToString(", "),
            title = release.name,
            date = date,
            type = ReleaseRadarMatching.releaseType(release.kind, 0, release.name),
            trackCount = 0,
            artwork = release.artwork,
            storeId = release.id,
        )
    }

    /** Keeps only releases whose exact date is inside the [windowStart]..[today] window ([WINDOW_DAYS]). */
    private fun List<SpotifyAlbum>.toReleaseHits(
        artistNameFallback: String,
        followed: Boolean,
        today: LocalDate,
        windowStart: LocalDate,
    ): List<SpotifyReleaseHit> = mapNotNull { album ->
        val date = parseExactDate(album.releaseDate) ?: return@mapNotNull null
        if (date.isBefore(windowStart) || date.isAfter(today)) return@mapNotNull null
        val artistName = album.artists.firstOrNull()?.name?.takeIf { it.isNotBlank() } ?: artistNameFallback
        SpotifyReleaseHit(album, artistName, date, followed)
    }

    /**
     * Searches YouTube Music for a Spotify release and returns a STRICT album match for playback.
     *
     * A candidate is only accepted when BOTH hold (normalized: lowercase, accent- and punctuation-stripped,
     * feat./ft. markers dropped):
     *  - ARTIST matches: one of the candidate's artists equals, contains, or is contained in the expected
     *    Spotify [artistName] (covers collaborations / "Artist & Guest" listings).
     *  - TITLE matches forward only: the candidate title equals or CONTAINS the wanted album name. The old
     *    reverse check (`albumName.contains(item.title)`) is gone, so a short YT title ("Love") no longer
     *    false-matches a longer query ("Love Story").
     *
     * Row 1215 (fifth review): it returns EVERY candidate that passes both checks, in YouTube's order (null only when the search failed),
     * and the caller picks one with [ReleaseRadarRetention.pickYouTubeAlbum] — the year, the type and the albums to exclude decide among
     * all of them, not after the first one was taken (the title single first in the results hid the album). When none fits, the caller
     * DROPS the release (see [gatherSpotify]: `ytMatch?.let { … }` + `filterNotNull()`), so a wrong/similar release is never stored in
     * `playId`.
     */
    private suspend fun matchSpotifyToYoutubeAlbum(
        albumName: String,
        artistName: String,
        onAnswered: () -> Unit = {},
    ): List<AlbumItem>? {
        val query = listOf(albumName, artistName).filter { it.isNotBlank() }.joinToString(" ")
        if (query.isBlank()) return null
        val result = YouTube.search(query, YouTube.SearchFilter.FILTER_ALBUM).getOrNull() ?: return null
        onAnswered()

        // Row 1215 (seventh review): the strict filter is [ReleaseRadarRetention.strictMatches] (the same rules, testable), which also
        // lets the release's own title through when a guest credit is all that differs. Without a usable title AND artist: nothing.
        return ReleaseRadarRetention.strictMatches(result.items.filterIsInstance<AlbumItem>(), albumName, artistName)
    }

    /**
     * Normalizes a title/artist for tolerant-but-safe comparison: strips diacritics (é→e), lowercases,
     * removes feat./ft./featuring markers, and reduces punctuation to single spaces. Used by
     * [matchSpotifyToYoutubeAlbum] so "Beyoncé" ≈ "Beyonce" and "Album (Deluxe)" ≈ "album deluxe". Row 1266: every caller passes an
     * artist's name, so a name in another script keeps its letters ([ReleaseRadarRetention.matchArtist]; it was "" for all of them).
     */
    private fun normalizeForMatch(raw: String): String = ReleaseRadarRetention.matchArtist(raw)

    /**
     * Parses a Spotify release-date string to an exact [LocalDate]. Accepts full ISO datetimes
     * ("2024-06-14T00:00:00Z"), plain dates ("2024-06-14"). Year-only values ("2024") yield null, so
     * non-exact releases are windowed out (they can't be confidently placed in a 7-day window).
     */
    private fun parseExactDate(iso: String?): LocalDate? {
        if (iso.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(iso).toLocalDate() }.getOrNull()
            ?: runCatching { Instant.parse(iso).atZone(ZoneId.systemDefault()).toLocalDate() }.getOrNull()
            ?: runCatching { LocalDate.parse(iso.take(10)) }.getOrNull()
    }

    // ── YouTube fallback (release YEAR only) ─────────────────────────────

    private suspend fun gatherYouTubeFallback(
        database: MusicDatabase,
        today: LocalDate,
    ): List<ReleaseRadarItem> {
        if (ownPagesOk) return emptyList()
        // Only YouTube artists have a browseId we can fetch.
        val artists = database.artistsBookmarkedByNameAsc().first()
            .map { it.artist }
            .filter { it.isYouTubeArtist }
        if (artists.isEmpty()) {
            sourceAnswered = true // Nobody to ask (row 968).
            return emptyList()
        }

        val semaphore = Semaphore(MAX_CONCURRENCY)
        val candidates = coroutineScope {
            artists.map { artist ->
                async {
                    semaphore.withPermit {
                        runCatching { fetchYtCandidates(artist.id, artist.name) }
                            .onFailure { if (it !is kotlin.coroutines.cancellation.CancellationException) Timber.tag(TAG).w("Fetch failed for an artist: %s", iad1tya.echo.music.utils.privacySafeSummary(it)) }
                            .getOrDefault(emptyList())
                    }
                }
            }.awaitAll().flatten()
        }

        // YouTube only exposes release YEAR (pinned to Jan 1), so a strict 7-day window can't apply. Keep
        // this year's releases (bookmarked artists are all "followed") as the best-effort weekly drop, still
        // hard-capped to one release per artist and ~30 total.
        val recent = ReleaseRadarMatching.dedupe(candidates).filter { it.date.year >= today.year }
        val ranked = ReleaseRadarMatching.rankForRadar(
            ReleaseRadarMatching.onePerArtist(recent),
            cap = MAX_ITEMS,
        )
        return ranked.map { it.toEntity(artistIdFor(it, artists)) }
    }

    /** Pull an artist's albums/singles from the artist page and map them to YT candidates. */
    private suspend fun fetchYtCandidates(browseId: String, artistName: String): List<ReleaseCandidate> {
        val page = YouTube.artist(browseId).getOrNull() ?: return emptyList()
        sourceAnswered = true
        // Albums and singles both surface as AlbumItem across the artist sections.
        return page.sections.flatMap { section ->
            section.items.filterIsInstance<AlbumItem>().mapNotNull { album ->
                // YouTube only exposes a release YEAR here, not an exact date, so we pin to Jan 1
                // of that year. Items without any year cannot be windowed, so they are skipped.
                val year = album.year ?: return@mapNotNull null
                ReleaseCandidate(
                    title = album.title,
                    artist = album.artists?.firstOrNull()?.name ?: artistName,
                    date = LocalDate.of(year, 1, 1),
                    source = "yt",
                    artworkUri = album.thumbnail,
                    playId = album.browseId,
                    followed = true,
                    // The artist-page AlbumItem carries no type (ArtistPage parses only the year): title only.
                    type = ReleaseRadarMatching.releaseType(null, 0, album.title),
                )
            }
        }
    }

    // ── Auth + persistence helpers ───────────────────────────────────────

    /**
     * Ensures [Spotify.accessToken] is set for this run. Reuses a still-valid cached token, otherwise
     * refreshes it from the stored sp_dc cookie (same flow the import repository uses). Returns false when
     * no Spotify session exists (or a refresh fails) so the caller uses the YouTube fallback.
     */
    private suspend fun ensureSpotifyToken(): Boolean = spotifyTokenReady(context)

    /** Whether the user connected Spotify (the cookie the token is refreshed from is stored), whatever the token did. */
    private suspend fun spotifySessionStored(): Boolean = runCatching {
        context.dataStore.data.first()[SpotifySpDcKey].orEmpty().isNotBlank()
    }.getOrDefault(false)

    private fun ReleaseCandidate.toEntity(artistId: String) = ReleaseRadarItem(
        id = ReleaseRadarMatching.dedupeKey(this),
        artistId = artistId,
        title = title,
        artist = artist,
        type = type,
        // Exact Spotify date lands in the EXISTING releaseDate column (year-only for the YT fallback).
        releaseDate = date.atStartOfDay(),
        artworkUri = artworkUri,
        source = source,
        playId = playId,
    )

    /** Best-effort mapping of a candidate back to a followed artist id (by name), for grouping.
     *  Falls back to "" on no match so a release is never mis-attributed to an arbitrary artist. */
    private fun artistIdFor(
        candidate: ReleaseCandidate,
        artists: List<iad1tya.echo.music.db.entities.ArtistEntity>,
    ): String = artists.firstOrNull { it.name.equals(candidate.artist, ignoreCase = true) }?.id
        ?: ""

    /**
     * Owner 2026-12-21 (collaborations, rule 7): the at most [MAX_GUEST_SCAN] of this pass's artists ([ids]) whose guest spots were read
     * the longest ago (never read first), stamped now — so with any number of artists each one is read in turn, whatever share of the
     * list the pass scans (review: a rotation of its own over the rotated share skipped some artists for good).
     */
    private fun pickGuestShare(ids: List<String>): Set<String> {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val readAt = AppleReleases.readAnsweredAt(prefs.getStringSet(GUEST_READ_AT_KEY, null).orEmpty())
        val share = AppleReleases.oldestAnsweredFirst(ids.distinct(), readAt).take(MAX_GUEST_SCAN).toSet()
        prefs.edit().putStringSet(
            GUEST_READ_AT_KEY, AppleReleases.writeAnsweredAt(readAt, share, System.currentTimeMillis(), readAt.keys + share),
        ).apply()
        return share
    }

    /**
     * Row 968: this pass's share of an artist list ([ReleaseRadarRetention.scanWindow], at most [MAX_ARTISTS_SCAN]); the next
     * pass starts where this one ended ([key] in `app_prefs`), so with more than 80 artists every one of them is scanned in turn.
     */
    private fun <T> scanShare(all: List<T>, key: String): List<T> {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val offset = prefs.getInt(key, 0)
        prefs.edit().putInt(key, ReleaseRadarRetention.nextScanOffset(all.size, MAX_ARTISTS_SCAN, offset)).apply()
        return ReleaseRadarRetention.scanWindow(all, MAX_ARTISTS_SCAN, offset)
    }

    /**
     * Row 1215 ([UpcomingDueCheck], owner 2026-12-14): the Apple cards whose day came (or comes tomorrow) are looked for on their
     * artist's own YouTube Music page. Review fix: a card leaves only with proof — an album there with its title ([UpcomingDueCheck
     * .titleMatches]) AND Apple's songs ([UpcomingDueCheck.sameSongs]: one iTunes `entity=song` lookup per ten candidates, one album page
     * per candidate). Then it becomes a radar row (Apple's date, that album, Apple's type) and leaves «Próximamente» (a presaved one
     * through [savePresaved]); a radar row of the same key with ANOTHER album keeps the card (no insert, no delete). At most
     * [UpcomingDueCheck.MAX_ARTISTS] pages; a card at most once per [UpcomingDueCheck.RECHECK_MS] unless [force]. No notification.
     */
    internal suspend fun checkDue(force: Boolean): Int = withContext(Dispatchers.IO) {
        try {
            val database = EntryPointAccessors
                .fromApplication(context.applicationContext, ReleaseRadarEntryPoint::class.java)
                .database()
            val today = LocalDate.now()
            val nowMs = System.currentTimeMillis()
            val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            // «Ir al artista» while this check runs wins over the mark it would write ([forgetDueCheck]).
            val startGeneration = dueForgetGeneration.get()
            val checkedAt = AppleReleases.readAnsweredAt(prefs.getStringSet(DUE_CHECKED_AT_KEY, null).orEmpty())
            val cards = database.upcomingReleases().first()
            val radar = database.releasesByDateDesc().first()
            // Fifth review of row 1215 (rule 7): a card whose release the radar already lists ([AppleReleases.withoutReleased], a guest
            // credit apart) is hidden and needs no proof — it is not looked for again every 30 min while it waits for the pass to drop it.
            val byArtist = AppleReleases.withoutReleased(UpcomingDueCheck.due(cards, today, checkedAt, nowMs, force), radar)
                .groupBy { it.artistId }.entries.take(UpcomingDueCheck.MAX_ARTISTS)
            if (byArtist.isEmpty()) return@withContext 0
            val semaphore = Semaphore(MAX_CONCURRENCY)
            val checked = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
            // 1. Candidates by title on the artist's own page.
            val candidates = coroutineScope {
                byArtist.map { (channelId, artistCards) ->
                    async {
                        semaphore.withPermit {
                            val page = YouTube.artist(channelId).getOrNull()
                                ?: return@withPermit emptyList<Pair<UpcomingReleaseEntity, List<AlbumItem>>>()
                            checked += artistCards.map { it.id }
                            artistCards.mapNotNull { card ->
                                UpcomingDueCheck.candidatesOnArtistPage(card, page.sections, UpcomingDueCheck.earlierPlayIds(card, radar))
                                    .takeIf { it.isNotEmpty() }?.let { card to it }
                            }
                        }
                    }
                }.awaitAll().flatten()
            }
            // 2. Apple's songs of each candidate card (and its type). Without Apple's answer there is no proof: the card waits.
            val limited = AppleReleases.coolingDown(prefs.getLong(APPLE_LIMITED_AT_KEY, 0L), nowMs)
            val appleIdOf = { card: UpcomingReleaseEntity -> card.id.removePrefix(AppleReleases.UPCOMING_ID_PREFIX) }
            val releases = HashMap<String, AppleReleases.Release>()
            val tracks = HashMap<String, AppleReleases.Tracks>()
            // Third review of row 1215: the Apple ids no answer came for (cool-down, a failed request) — not those Apple answered without.
            val appleUnanswered = HashSet<String>()
            if (candidates.isNotEmpty() && limited) appleUnanswered += candidates.map { appleIdOf(it.first) }
            if (candidates.isNotEmpty() && !limited) {
                val session = AppleReleases.ItunesSession(iad1tya.echo.music.utils.systemRegionCode())
                for (batch in candidates.map { appleIdOf(it.first) }.distinct().chunked(AppleReleases.LOOKUP_BATCH)) {
                    val body = session.get("lookup", mapOf("id" to batch.joinToString(","), "entity" to "song", "limit" to "200"))
                    val answered = body?.let(AppleReleases::parseLookup)
                    if (body == null || answered == null) {
                        appleUnanswered += batch
                        continue
                    }
                    answered.forEach { releases[it.appleId] = it }
                    AppleReleases.parseTracks(body)?.let { tracks.putAll(it) }
                }
                if (session.limited) prefs.edit().putLong(APPLE_LIMITED_AT_KEY, System.currentTimeMillis()).apply()
            }
            // 3. The proof on the YouTube Music album (one album page per candidate): its songs, none greyed out.
            val albumUnanswered = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
            val found = coroutineScope {
                candidates.map { (card, albums) ->
                    async {
                        val release = releases[appleIdOf(card)] ?: return@async null
                        val apple = tracks[appleIdOf(card)]
                        val day = AppleReleases.dayOf(card)
                        semaphore.withPermit {
                            albums.firstOrNull { yt ->
                                val page = YouTube.album(yt.browseId).getOrNull()
                                if (page == null) {
                                    albumUnanswered += card.id
                                    return@firstOrNull false
                                }
                                UpcomingDueCheck.proves(
                                    card.title, day, release, apple, yt,
                                    page.songs.map { it.duration to it.unavailable }, page.typeText, page.declaredSongCount,
                                )
                            }
                        }?.let { Triple(card, it, release) }
                    }
                }.awaitAll().filterNotNull()
            }
            // Second review of row 1215: a card nobody answered for (its artist page, Apple's cool-down or a failed lookup, an album page
            // that failed) is asked again in a few minutes, not on every entry (row 1102's limit, rule 7) nor 30 min later. Third review:
            // a card Apple answered WITHOUT (an id replaced at release, not sold here) takes the normal mark: asking sooner cannot help.
            val looked = byArtist.flatMap { (_, artistCards) -> artistCards.map { it.id } }.toSet()
            val unanswered = UpcomingDueCheck.unansweredCards(
                looked = looked,
                pageAnswered = checked,
                appleUnanswered = candidates.filter { appleIdOf(it.first) in appleUnanswered }.map { it.first.id },
                albumUnanswered = albumUnanswered - found.mapTo(HashSet()) { it.first.id },
            )
            synchronized(DUE_MARKS_LOCK) {
                val forgotten = dueForgottenAt.filterValues { it > startGeneration }.keys
                val current = AppleReleases.readAnsweredAt(prefs.getStringSet(DUE_CHECKED_AT_KEY, null).orEmpty())
                val keep = cards.mapTo(HashSet()) { it.id }
                // Fourth review (rule 7): a failure that repeats (a page that never parses, a region block) is retried soon only
                // [UpcomingDueCheck.MAX_SHORT_RETRIES] times in a row, then waits the normal interval. In memory: a new process starts afresh.
                val short = (unanswered - forgotten).filterTo(HashSet()) { id ->
                    UpcomingDueCheck.retriesSoon(dueShortStreak.merge(id, 1, Int::plus) ?: 1)
                }
                (checked - unanswered).forEach { dueShortStreak.remove(it) }
                val marked = AppleReleases.writeAnsweredAt(current, (checked + unanswered) - forgotten - short, nowMs, keep)
                val shortMarked = AppleReleases.writeAnsweredAt(
                    AppleReleases.readAnsweredAt(marked), short, UpcomingDueCheck.shortMark(nowMs), keep,
                )
                prefs.edit().putStringSet(DUE_CHECKED_AT_KEY, shortMarked).apply()
                // Checks run one at a time ([drainDueChecks]): every later one starts above this generation, so none needs these.
                dueForgottenAt.clear()
            }
            val proven = found.map { (card, yt, release) ->
                card to ReleaseCandidate(
                    title = card.title,
                    artist = card.artistName,
                    date = AppleReleases.dayOf(card),
                    source = AppleReleases.SOURCE_APPLE,
                    artworkUri = card.artworkUri ?: yt.thumbnail,
                    playId = yt.id,
                    followed = true,
                    type = ReleaseRadarMatching.releaseType(null, release.trackCount, release.rawTitle),
                ).toEntity(card.artistId)
            }
            if (proven.isEmpty()) {
                Timber.tag(TAG).i("RADAR_DUE checked=%d candidates=%d found=0", checked.size, candidates.size)
                return@withContext 0
            }
            // Second review of row 1215: the radar row of the same key. An OLDER album of that name (a single weeks before the album) gives
            // way to the release; another album of the same days keeps the card (no insert, no delete). Third review: decided on the table
            // as it is inside the transaction (a pass may have written meanwhile), and a card goes only if its row really is there after.
            var rows: List<Pair<UpcomingReleaseEntity, ReleaseRadarItem>> = emptyList()
            var heldCards: Map<String, String> = emptyMap()
            database.withTransaction {
                val before = releasesByIds(proven.map { it.second.id }).associateBy { it.id }
                // Fifth review: an album already listed under another key (or claimed by an earlier card of this check) is never a second row.
                // Ninth review: a hidden year-only row ([ReleaseRadarRetention.isHiddenYt]) lists nothing — no screen draws it.
                val listed = releasesByPlayIds(proven.map { it.second.playId }.distinct()).filterNot(ReleaseRadarRetention::isHiddenYt)
                    .groupBy({ it.playId }, { it.id })
                val claimed = HashSet<String>()
                val slots = proven.map { (card, row) ->
                    val elsewhere = listed[row.playId].orEmpty().any { it != row.id } || !claimed.add(row.playId)
                    Triple(
                        card, row,
                        UpcomingDueCheck.slotFor(before[row.id], row.playId, UpcomingDueCheck.earlierPlayIds(card, before.values.toList()), elsewhere),
                    )
                }
                // Only the row of the same key is replaced: no other row's «seen» changes (row 674).
                val replaced = slots.filter { it.third == UpcomingDueCheck.Slot.REPLACE }.map { it.second }
                    .let { ReleaseRadarRetention.keepingYtState(before.values, it) }
                if (replaced.isNotEmpty()) upsertReleases(replaced)
                val inserted = slots.filter { it.third == UpcomingDueCheck.Slot.FREE }.map { it.second }
                if (inserted.isNotEmpty()) insertNewReleasesIgnore(inserted)
                val after = releasesByIds(proven.map { it.second.id }).associateBy { it.id }
                // Fourth review: «Guardar al estrenarse» as it is NOW (tapped, or untapped, during the seconds of network above).
                val fresh = upcomingByIds(proven.map { it.first.id }).associateBy { it.id }
                rows = slots.filter {
                    it.third == UpcomingDueCheck.Slot.HELD ||
                        (it.third != UpcomingDueCheck.Slot.TAKEN && after[it.second.id]?.playId == it.second.playId)
                }.mapNotNull { (card, row, _) -> fresh[card.id]?.let { it to row } }
                val done = rows.map { it.first }.filterNot { it.presaved }.map { it.id }
                if (done.isNotEmpty()) deleteUpcomingByIds(done)
                heldCards = slots.filter { it.third == UpcomingDueCheck.Slot.HELD }.associate { (card, row, _) -> card.id to row.playId }
                // Sixth review (rule 7): the pass's Apple step does not write such a card back while that album is in the table. Seventh
                // review: noted inside this transaction, which deletes the card — the pass's write either sees the mark or comes before.
                if (heldCards.isNotEmpty()) {
                    synchronized(DUE_MARKS_LOCK) {
                        val held = AppleReleases.readHeldCards(prefs.getStringSet(DUE_HELD_KEY, null).orEmpty()) + heldCards
                        prefs.edit().putStringSet(DUE_HELD_KEY, AppleReleases.writeHeldCards(held)).apply()
                    }
                }
            }
            if (rows.isEmpty()) {
                Timber.tag(TAG).i("RADAR_DUE checked=%d candidates=%d found=0", checked.size, candidates.size)
                return@withContext 0
            }
            prefs.edit().putBoolean(HAD_RELEASES_KEY, true).apply()
            savePresaved(database, rows.map { it.first }.filter { it.presaved }, rows.map { it.second }, today)
            // Counts only (rule 4).
            Timber.tag(TAG).i("RADAR_DUE checked=%d candidates=%d found=%d", checked.size, candidates.size, rows.size)
            rows.size
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).w("Release radar due check failed: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
            0
        }
    }

    /**
     * Row 969 (owner's delegated decision 2026-12-06): «Guardar al estrenarse» works like Spotify's pre-save. Once the release
     * is out and its YouTube Music album is known — a radar row of the same artist and title, else the radar's own strict album
     * search — the album is saved to the library ONCE through the album page's «Guardar» ([saveAlbumToLibrary]) and its card goes
     * (its job is done; the release is a normal card in «Estrenos»). Not found [AppleReleases.unavailableKeptSince] after its day,
     * the card goes without saving. Otherwise it waits for the next pass. Owner 2026-12-21: a save is told ([ReleaseAlertWorker.recordSaved]).
     */
    private suspend fun savePresaved(
        database: MusicDatabase,
        presavedOut: List<UpcomingReleaseEntity>,
        rows: Collection<ReleaseRadarItem>,
        today: LocalDate,
    ) {
        if (presavedOut.isEmpty()) return
        val savedNow = ArrayList<ReleaseAlerts.Saved>()
        // Row 1215 (fourth review): the cards as they are now (the list was read before seconds of network: unmarked, or gone).
        val current = database.upcomingReleases().first().associateBy { it.id }
        for (snapshot in presavedOut) {
            val card = current[snapshot.id]?.takeIf { it.presaved } ?: continue
            // Only the album of THIS release: a row of its key from its day − 1 on. An older single of that name is never saved for it;
            // an Apple card is saved from such a row (the «Próximamente» check proves it), a Spotify one may still be searched. Fifth
            // review: an Apple card on its last day is searched too, rather than going unsaved — chosen like the radar's own searches
            // ([ReleaseRadarRetention.pickYouTubeAlbum]: never an older release's album nor another year's, its own title first). Sixth
            // review: its type unknown (Apple did not answer for its artist this pass; a Spotify card), only its exact title, with no type
            // rule — a «Single» is not ruled out for a card that may be a single. Seventh review: and only a result that cannot be older
            // than the card's day ([ReleaseRadarRetention.notOlderThan]) — searched before YouTube Music has the album, the same-title single
            // of earlier that year took the mark. A result gives only its year, so that is proven only for a card of 1 January: any other
            // such card is not searched (rule 7) and waits for the radar row of its release (above); on its last day it goes unsaved.
            val last = AppleReleases.dayOf(card).isBefore(AppleReleases.unavailableKeptSince(today))
            val older = UpcomingDueCheck.olderAlbumIds(card, rows)
            val kind = appleCardTypes[card.id]?.takeIf { it.first != ReleaseRadarMatching.TYPE_UNKNOWN }
            val day = AppleReleases.dayOf(card)
            val albumId = UpcomingDueCheck.presaveAlbumId(card, rows)
                ?: if (AppleReleases.isAppleUpcoming(card) && !last) {
                    null
                } else if (kind == null && day.dayOfYear > 1) {
                    null
                } else {
                    runCatching { matchSpotifyToYoutubeAlbum(card.title, card.artistName) }.getOrNull()?.let {
                        ReleaseRadarRetention.pickYouTubeAlbum(
                            if (kind == null) ReleaseRadarRetention.notOlderThan(it, day) else it,
                            older, AppleReleases.dayOf(card).year, kind?.first, card.title, kind?.second ?: 0,
                        )?.id
                    }
                }
            val saved = albumId != null && runCatching { saveAlbumToLibrary(database, albumId) }.getOrDefault(false)
            if (saved || last) {
                database.deleteUpcomingByIds(listOf(card.id))
            }
            // Owner 2026-12-21: the save is told («Ya salió … está en tu Biblioteca»), the tap opens the album.
            if (saved && albumId != null) savedNow += ReleaseAlerts.Saved(today.toEpochDay(), albumId, card.title, card.artistName)
        }
        ReleaseAlertWorker.recordSaved(context, savedNow)
    }

    /**
     * Row 1268 (owner 2026-12-14, OFF by default): «Guardar en mi Biblioteca los estrenos de los artistas que sigo» — the releases
     * [FollowedReleaseSave.due] gives are saved through «Guardar al estrenarse»'s own save ([saveAlbumToLibrary], without its
     * download-on-like: the owner asked to save, not to download; an album already in the library is left as it is; nothing is ever
     * removed). Called by this pass only, no work of its own; with «Ahorro de datos» on, it waits for an unmetered network (row 994, as
     * [RadarPlaylist]). A release that could not be decided is tried again next pass — fifth review: up to
     * [FollowedReleaseSave.MAX_TRIES] passes (eleventh review: only one where YouTube answered every read and the phone did not fail,
     * at most one a day), then left unsaved (when in doubt, not saved: it stays in Novedades to save by hand). One at a
     * time ([AUTO_SAVE_LOCK]).
     */
    private suspend fun saveFollowedReleases(database: MusicDatabase, disliked: (ReleaseRadarItem) -> Boolean): Unit = try {
        AUTO_SAVE_LOCK.withLock { saveFollowedReleasesLocked(database, disliked) }
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (e: Exception) {
        // Best effort: the pass is not failed for it, and the next pass tries again.
        Timber.tag(TAG).w("RADAR_AUTOSAVE failed: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
    }

    private suspend fun saveFollowedReleasesLocked(database: MusicDatabase, disliked: (ReleaseRadarItem) -> Boolean) {
        val settings = context.dataStore.data.first()
        val sinceMs = settings[iad1tya.echo.music.constants.SaveFollowedReleasesSinceKey] ?: 0L
        if (sinceMs <= 0L) return
        if (settings[iad1tya.echo.music.constants.DataSaverEnabledKey] == true && RadarPlaylist.metered(context)) return
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val rows = database.releasesByDateDesc().first()
        val handled = prefs.getStringSet(AUTO_SAVED_KEY, null).orEmpty()
        val since = LocalDateTime.ofInstant(Instant.ofEpochMilli(sinceMs), ZoneId.systemDefault()).toLocalDate()
        val followedOn = database.artistsBookmarkedByNameAsc().first()
            .mapNotNull { a -> a.artist.followedByUserAt?.let { a.artist.id to it.toLocalDate() } }.toMap()
        // Fourth review: only rows stored once the identity proof existed (row 1266, stamped by this pass's start).
        val provenSinceMs = prefs.getLong(IDENTITY_SINCE_KEY, 0L).takeIf { it > 0L } ?: return
        val provenSince = LocalDateTime.ofInstant(Instant.ofEpochMilli(provenSinceMs), ZoneId.systemDefault())
        // Fourth review: a row row 1266 set aside keeps its «handled» mark while it lasts (put back, it is not saved again).
        val parked = RadarIdentity.unpark(prefs.getStringSet(PARKED_KEY, null).orEmpty()).mapTo(HashSet()) { it.playId }
        // Eleventh review: an album of the device's files keeps no «no artist» filler (the scanner's `unknown_artist`, in any of the
        // app's languages or this one): one without a real artist leaves the row undecided, never saved.
        val unknownArtist = runCatching { context.getString(R.string.unknown_artist) }.getOrNull()
        fun libraryAlbum(a: iad1tya.echo.music.db.entities.Album) = FollowedReleaseSave.LibraryAlbum(
            a.album.id,
            a.album.title,
            FollowedReleaseSave.storedFacts(a.artists.map { it.id to it.name }, a.album.year, a.album.songCount, a.album.isLocal) {
                iad1tya.echo.music.utils.ArtistPhotoByName.isPlaceholderName(it, unknownArtist)
            },
            a.album.isLocal,
        )
        val libraryAlbums = database.albumsLikedByCreateDateAsc().first().mapTo(ArrayList()) { libraryAlbum(it) }
        var library = FollowedReleaseSave.libraryByTitle(libraryAlbums)
        val due = FollowedReleaseSave.due(rows, since, followedOn, handled, provenSince, disliked)
        // Fifth review: YouTube's page of each due album (its title, artists, year, songs; read once, passed on to the save) and of a
        // library copy whose stored facts do not say it all — at most MAX_PAGE_READS a pass (rule 7); the rest wait for the next pass.
        val pages = HashMap<String, AlbumPage?>()
        var reads = 0
        // Eleventh review: only a page or YouTube's «no such album» (HTTP 404) is an answer — the network, a 401/403/429, a 5xx or a
        // page that could not be parsed is not ([unanswered]); the albums each row read (its own and its copies', one read before
        // included), and whether the phone failed it (the stored titles not read, the save failed).
        val unanswered = HashSet<String>()
        val rowReads = HashSet<String>()
        var localFailed = false
        suspend fun page(albumId: String): AlbumPage? {
            rowReads += albumId
            if (pages.containsKey(albumId)) return pages[albumId]
            if (reads >= FollowedReleaseSave.MAX_PAGE_READS) {
                unanswered += albumId
                return null
            }
            reads++
            val result = YouTube.album(albumId)
            val error = result.exceptionOrNull()
            // A cancelled pass (WorkManager) stops here, nothing counted.
            if (error is kotlin.coroutines.cancellation.CancellationException) throw error
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val status = generateSequence(error) { it.cause }.take(8)
                .firstNotNullOfOrNull { (it as? io.ktor.client.plugins.ResponseException)?.response?.status?.value }
            if (error != null && !FollowedReleaseSave.isNotFound(status)) unanswered += albumId
            return result.getOrNull().also { pages[albumId] = it }
        }
        fun factsOf(page: AlbumPage): FollowedReleaseSave.AlbumFacts {
            val artists = page.album.artists.orEmpty()
            return FollowedReleaseSave.AlbumFacts(artists.map { it.name }, artists.mapNotNull { it.id }, page.album.year, page.songs.size)
        }
        // Ninth review: every stored album's id and title, read once a pass and only when a row needs it (a few thousand short rows:
        // one query and one fold each, not per row); null when the read failed.
        var index: Map<String, List<String>>? = null
        suspend fun titleIndex(database: MusicDatabase): Map<String, List<String>>? = index ?: try {
            FollowedReleaseSave.titleIndex(database.albumIdsAndTitles()).also { index = it }
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val tries = FollowedReleaseSave.readTries(prefs.getStringSet(AUTO_SAVE_TRIES_KEY, null).orEmpty()).toMutableMap()
        val saved = ArrayList<String>()
        val setAside = ArrayList<String>()
        var undecided = 0
        // Seventh review: the rows neither saved nor set aside; eleventh review: true when it is a try (FollowedReleaseSave.countsAsTry).
        val failed = ArrayList<Pair<String, Boolean>>()
        // Twelfth review: round-robin — the rows never started first, then the one started longest ago (one that cannot be decided
        // never holds the others back); each row started is stamped with this pass's start.
        val startedAt = System.currentTimeMillis()
        for (row in FollowedReleaseSave.order(due, tries)) {
            // Fifth review (owner's order: an album taken out of the library is never put back): an album stored in the database is
            // one the user had in hand — saved (it is in the library), or opened, played or saved and taken out (Aura keeps no record
            // of which; the radar never stores one it does not save). When in doubt, not saved: it stays in Novedades to save by hand.
            // Seventh review: also one this option stored and then could not tell whether it saved (a cancel between the two).
            if (database.album(row.playId).first() != null) {
                setAside += row.playId
                continue
            }
            // Tenth review: a title with no letter or digit («-», «÷», «+») has no key to compare its other editions by: when in doubt,
            // not saved.
            if (FollowedReleaseSave.titleKey(row.title).isBlank()) {
                setAside += row.playId
                continue
            }
            // Tenth review: a row starts only with all the reads it may take left (its page and its copies'): none is cut halfway.
            if (reads + FollowedReleaseSave.MAX_ROW_READS > FollowedReleaseSave.MAX_PAGE_READS) {
                undecided++
                continue
            }
            rowReads.clear()
            localFailed = false
            tries[row.playId] = (tries[row.playId] ?: FollowedReleaseSave.Tries(0, null)).copy(lastStart = startedAt)
            val rowPage = page(row.playId)
            if (rowPage != null && FollowedReleaseSave.titleKey(rowPage.album.title).isBlank()) {
                setAside += row.playId
                continue
            }
            val have: FollowedReleaseSave.Have? = rowPage?.let { found ->
                val rowAlbum = factsOf(found)
                val songs = if (FollowedReleaseSave.isSingle(rowAlbum)) found.songs.map { it.id } else emptyList()
                // Sixth review: another edition of it stored in the database, saved or not (saved and taken out, it stays out). Ninth
                // review: by title among EVERY stored album (also one without artists or songs, a device sync's shell, or whose songs
                // point elsewhere), with the artist's stored albums; the table's ids and titles are read once a pass. Not readable: the
                // row is undecided — a lookup that could not be complete never lets it be saved.
                val titled = titleIndex(database)?.let { FollowedReleaseSave.storedTitled(row, found.album.title, it) }
                if (songs.isNotEmpty() && database.getSongsByIds(songs).any { it.song.liked || it.song.inLibrary != null }) {
                    FollowedReleaseSave.Have.YES
                } else if (titled == null) {
                    localFailed = true
                    FollowedReleaseSave.Have.UNKNOWN
                } else {
                    val byTitle = titled.mapNotNull { database.album(it).first() }
                    val byArtist = (rowAlbum.artistIds + row.artistId).filter { it.isNotBlank() }.distinct()
                        .flatMap { database.artistAlbumsPreview(it, Int.MAX_VALUE).first() }
                        .filter { FollowedReleaseSave.sameTitle(row, found.album.title, it.album.title) }
                    val stored = (byTitle + byArtist).distinctBy { it.album.id }.filter { it.album.id != row.playId }.map { libraryAlbum(it) }
                    // One stored without its artist is read from YouTube, never taken by its title alone (eighth review); tenth review: one
                    // not read (a 404 too) or more than MAX_COPY_READS to read leave the row undecided.
                    val copies = (FollowedReleaseSave.copiesOf(row, found.album.title, library) + stored).distinctBy { it.id }
                    FollowedReleaseSave.haveCopy(row, rowAlbum, copies) { id -> page(id)?.let { factsOf(it) } }
                }
            }
            // A release already in the library as another copy is remembered too — taken out later, it is not saved again.
            if (have == FollowedReleaseSave.Have.YES) {
                setAside += row.playId
                continue
            }
            if (have == FollowedReleaseSave.Have.NO &&
                try {
                    saveAlbumToLibrary(database, row.playId, download = false, known = rowPage)
                } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    false
                }
            ) {
                saved += row.playId
                tries -= row.playId
                // Seventh review: on disk at once — a pass cancelled at its next row does not lose the mark (taken out of the library,
                // it is not saved again).
                prefs.edit().putStringSet(AUTO_SAVED_KEY, FollowedReleaseSave.keep(handled + saved + setAside, rows, parked)).commit()
                // Fifth review: what this pass saved is in the library for the next rows (one album, two rows).
                rowPage?.let { libraryAlbums += FollowedReleaseSave.LibraryAlbum(row.playId, it.album.title, factsOf(it)) }
                library = FollowedReleaseSave.libraryByTitle(libraryAlbums)
                continue
            }
            // Eleventh review: a save that failed (a full disk, a locked database) is the phone's.
            if (have == FollowedReleaseSave.Have.NO) localFailed = true
            failed += row.playId to FollowedReleaseSave.countsAsTry(unanswered = rowReads.any { it in unanswered }, localFailure = localFailed)
        }
        // A try, then after MAX_TRIES left unsaved for good — eleventh review: at most one a day (refreshes by hand never add up).
        val today = LocalDate.now().toEpochDay()
        for ((playId, isTry) in failed) {
            val next = if (isTry) FollowedReleaseSave.nextTry(tries[playId], today) else null
            if (next == null) {
                undecided++
                continue
            }
            if (next.count >= FollowedReleaseSave.MAX_TRIES) {
                tries -= playId
                setAside += playId
            } else {
                tries[playId] = next
                undecided++
            }
        }
        prefs.edit()
            .putStringSet(AUTO_SAVED_KEY, FollowedReleaseSave.keep(handled + saved + setAside, rows, parked))
            .putStringSet(AUTO_SAVE_TRIES_KEY, FollowedReleaseSave.writeTries(tries, due))
            .apply()
        // Counts only (rule 4).
        if (due.isNotEmpty()) {
            Timber.tag(TAG).i(
                "RADAR_AUTOSAVE due=%d saved=%d had=%d undecided=%d reads=%d", due.size, saved.size, setAside.size, undecided, reads,
            )
        }
    }

    /**
     * The album page's «Guardar» ([iad1tya.echo.music.ui.newui.auraToggleAlbumSaved]: library bookmark, the account save, and
     * download-on-like) on an album that may not be stored yet: its page is stored first, as the album page does. An album already
     * saved is left as it is (the toggle would remove it). False when the album could not be read. Row 1268: [download] false saves
     * it (library bookmark and account save, [iad1tya.echo.music.db.entities.AlbumEntity.toggleLike]) without download-on-like.
     */
    private suspend fun saveAlbumToLibrary(
        database: MusicDatabase,
        albumId: String,
        download: Boolean = true,
        known: AlbumPage? = null,
    ): Boolean {
        var album = database.albumWithSongs(albumId).first()
        if (album == null || album.songs.isEmpty()) {
            val page = known ?: YouTube.album(albumId).getOrNull() ?: return false
            val stored = album
            database.withTransaction { if (stored == null) insert(page) else update(stored.album, page, stored.artists) }
            album = database.albumWithSongs(albumId).first() ?: return false
        }
        if (album.album.bookmarkedAt == null) {
            if (download) {
                iad1tya.echo.music.ui.newui.auraToggleAlbumSaved(album, database, context.applicationScope, context)
            } else {
                val entity = album.album
                database.query { update(entity.toggleLike()) }
            }
        }
        return true
    }

    private fun postNotification(newCount: Int) {
        // Row 1686: the notice is «Avisos de lanzamientos» — one a day, naming the artists, with its own switch in Ajustes (the tap still
        // opens the radar, row 230). It reads the rows this pass just wrote.
        ReleaseAlertWorker.runSoon(context)
    }

    }

    companion object {
        private const val TAG = "ReleaseRadarWorker"
        private const val WORK_NAME = "release_radar_weekly"
        private const val MAX_CONCURRENCY = 4

        /** Hard cap on the visible list (Spotify Release Radar shows ~30 tracks). */
        private const val MAX_ITEMS = 30

        /** Upper bound on how many artists we fan out discography requests to per weekly run. */
        private const val MAX_ARTISTS_SCAN = 80

        /** Fetch window = the cumulative radar's max age (row 674): a release pruned for age can't come back. */
        private const val WINDOW_DAYS = ReleaseRadarRetention.MAX_AGE_DAYS

        /** Re-use a cached Spotify token only if it stays valid at least this long. */
        private const val TOKEN_GRACE_MS = 60_000L

        /** One-time initial-seed guard so a fresh install seeds once, not on every launch. */
        private const val SEED_ONCE_KEY = "release_radar_seeded_once"

        /** Epoch-ms timestamp of the last successful worker run; gates the on-entry opportunistic refresh. */
        const val LAST_RUN_KEY = "release_radar_last_run"

        /** Set once the table has been rebuilt from followed artists only (see [refreshIfStale]). */
        private const val FOLLOWED_ONLY_MIGRATED_KEY = "release_radar_followed_only_v1"

        /** Set once the first cumulative run replaced the old weekly table (see [doWork], row 674). */
        private const val CUMULATIVE_MIGRATED_KEY = "release_radar_cumulative_v1"

        /** Releases already searched on YouTube ("epochDay:dedupeKey", see [ReleaseRadarRetention.readLookups]). */
        private const val LOOKED_UP_KEY = "release_radar_looked_up"

        /** Subscribed-in-Aura artist name (normalized) → Spotify artist id, "" when Spotify has none ([resolveOnSpotify]). */
        private const val SPOTIFY_IDS_KEY = "release_radar_spotify_ids"

        /** Subscribed-in-Aura artist name (folded) → Apple Music artist id, "" when Apple has none ([AppleReleases.resolveArtistIds]). */
        private const val APPLE_IDS_KEY = "release_radar_apple_ids"

        /** Row 1266: the store-artist verdicts of [RadarIdentity] ("store\tstoreArtistId\tchannelId\t1|0\tepochDay"). */
        private const val IDENTITY_KEY = "release_radar_identity"

        /** Review of row 1266: when the first pass with the store proof began (epoch ms); the rows before it are [pruneUnproven]'s. */
        private const val IDENTITY_SINCE_KEY = "release_radar_identity_since"

        /** Second review of row 1266: the rows [pruneUnproven] set aside ([RadarIdentity.park]), put back once proven. */
        private const val PARKED_KEY = "release_radar_identity_parked"

        /** Row 1268: the albums «Guardar en mi Biblioteca los estrenos…» already saved (playIds), so one taken out stays out. */
        private const val AUTO_SAVED_KEY = "release_radar_auto_saved"
        private const val AUTO_SAVE_TRIES_KEY = "release_radar_auto_save_tries"

        /** When the Apple step last met the iTunes rate limit ([AppleReleases.coolingDown]). */
        private const val APPLE_LIMITED_AT_KEY = "release_radar_apple_limited_at"

        /** Apple id → when its lookup was last answered ([AppleReleases.oldestAnsweredFirst]). */
        private const val APPLE_ANSWERED_AT_KEY = "release_radar_apple_answered_at"

        /** The previous pass could not refresh the Spotify token ([ReleaseRadarRetention.skipFallbackOnTokenFailure]). */
        private const val SPOTIFY_TOKEN_FAILED_KEY = "release_radar_spotify_token_failed"

        /** Set once the radar has stored a release: an empty Novedades then says «Estás al día» (row 674). */
        private const val HAD_RELEASES_KEY = "release_radar_had_releases"

        /** Row 968: where the next pass's share of each artist list starts ([Pass.scanShare]). */
        private const val SCAN_OFFSET_SPOTIFY_KEY = "release_radar_scan_offset_spotify"
        private const val SCAN_OFFSET_ITUNES_KEY = "release_radar_scan_offset_itunes"
        private const val SCAN_OFFSET_APPLE_KEY = "release_radar_scan_offset_apple"

        /**
         * Owner 2026-12-21 (collaborations, rule 7): the artists whose guest spots cost a request of their own (iTunes' «feat.» title
         * search, Spotify's «Aparece en») are at most this many a pass: those of the pass's artists read the longest ago ([Pass.pickGuestShare]).
         */
        private const val MAX_GUEST_SCAN = 10

        /** Owner 2026-12-21: when each artist's guest spots were last read ("artistId\tepochMs", [AppleReleases.readAnsweredAt]'s form). */
        private const val GUEST_READ_AT_KEY = "release_radar_guest_read_at"

        private val PASS_LOCK = Mutex()

        /** Row 1268: one «Guardar en mi Biblioteca los estrenos…» save at a time (a watched pass launches it apart). */
        private val AUTO_SAVE_LOCK = Mutex()

        /** Registry 998: a pass is writing the table — its last step (Apple's) runs after [LAST_RUN_KEY] is written. */
        internal fun passRunning(): Boolean = PASS_LOCK.isLocked

        /**
         * Review of row 1215: a check asked while another one runs, or while a pass runs, is not lost — it is left pending (a pull's
         * [force] kept) and the running check, or the pass when it ends, runs it. ONE drain at a time ([dueDrain]), so one
         * [Pass.checkDue] at a time without touching [PASS_LOCK] ([passRunning] keeps meaning «a pass», registry 998): the drain clears
         * itself under [DUE_STATE] only when no request is left, so a request either finds it running or starts a new one.
         */
        private val DUE_STATE = Any()
        private var duePending = false
        private var duePendingForce = false
        private var dueDrain: kotlinx.coroutines.Deferred<Int>? = null

        /** Second review of row 1215: how long a caller (a pull's spinner) waits for the running check before letting go of it. */
        private const val DUE_AWAIT_MS = 45_000L

        /** Review of row 1215: «Ir al artista» during a check wins over the mark that check would write ([Pass.checkDue]). */
        private val DUE_MARKS_LOCK = Any()
        private val dueForgetGeneration = java.util.concurrent.atomic.AtomicLong(0L)
        private val dueForgottenAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

        /** Fourth review of row 1215: card id → short marks in a row ([UpcomingDueCheck.retriesSoon]); in memory, one per due card at most. */
        private val dueShortStreak = java.util.concurrent.ConcurrentHashMap<String, Int>()

        /** Row 1215: when each «Próximamente» card was last looked for on its artist's page ("cardId\tms"). */
        private const val DUE_CHECKED_AT_KEY = "release_radar_due_checked_at"

        /** Row 1215 (sixth review): «Próximamente» card id → the album a check found already listed under another key ([Slot.HELD]). */
        private const val DUE_HELD_KEY = "release_radar_due_held"

        /**
         * Row 1215 (owner 2026-12-14): the «Próximamente» cards whose day came are looked for on their artist's YouTube Music page
         * ([Pass.checkDue]); in the app's scope, so leaving Novedades does not stop it half-way. Nothing while offline. While a pass
         * runs, the request waits for its end ([Pass.run] asks once it has let go of its lock). Second review: while another check
         * runs, the caller waits for that one (it runs this request too), at most [DUE_AWAIT_MS] — a pull's spinner stays until its
         * forced check ran. How many cards left in the checks that drain ran.
         */
        suspend fun checkDueUpcoming(context: Context, force: Boolean = false): Int {
            if (!iad1tya.echo.music.utils.NetworkState.online.value) return 0
            synchronized(DUE_STATE) {
                duePending = true
                duePendingForce = duePendingForce || force
            }
            if (passRunning()) return 0
            val drain = startDrain(context.applicationContext)
            return kotlinx.coroutines.withTimeoutOrNull(DUE_AWAIT_MS) { drain.await() } ?: 0
        }

        /** The running drain, or a new one in the app's scope. */
        private fun startDrain(context: Context): kotlinx.coroutines.Deferred<Int> = synchronized(DUE_STATE) {
            dueDrain?.takeIf { it.isActive } ?: context.applicationScope.async { drainDueChecks(context) }.also { dueDrain = it }
        }

        /**
         * Runs the pending check(s), one after another. The request is written BEFORE looking for a drain, and a drain ends only under
         * [DUE_STATE] with no request left (or a pass running: the pass runs it when it ends). No loop without a request: never a poll.
         */
        private suspend fun drainDueChecks(context: Context): Int {
            var total = 0
            while (true) {
                val force = synchronized(DUE_STATE) {
                    if (!duePending || passRunning() || !iad1tya.echo.music.utils.NetworkState.online.value) {
                        dueDrain = null
                        return total
                    }
                    duePending = false
                    duePendingForce.also { duePendingForce = false }
                }
                total += Pass(context, notify = false).checkDue(force)
            }
        }

        /**
         * Review of row 1215: the end of a pass — a check asked while it ran runs now. Second review: also from a pass cancelled
         * half-way, still holding its lock: the app's scope waits for [after] (the cancelled caller, [PassCaller]) to end, never the
         * cancelled coroutine. Third review: waiting never takes the pass's lock (a pass queued behind runs and asks again itself).
         * Fourth review: the request is read AFTER that wait — one made while the cancelled pass still held its lock is served too.
         */
        internal fun runPendingDueCheck(context: Context, after: kotlinx.coroutines.Job? = null) {
            val app = context.applicationContext
            if (after == null) {
                if (synchronized(DUE_STATE) { duePending }) startDrain(app)
                return
            }
            app.applicationScope.launch {
                after.join()
                if (synchronized(DUE_STATE) { duePending }) startDrain(app)
            }
        }

        /**
         * Third review of row 1215: the job that called [Pass.run], carried into [Pass.runLocked] — it ends only after the pass let go of
         * [PASS_LOCK]. Waiting for it never takes the lock, so [passRunning] (registry 998) never reads «a pass» with no pass.
         */
        private class PassCaller(val job: kotlinx.coroutines.Job?) : kotlin.coroutines.AbstractCoroutineContextElement(PassCaller) {
            companion object Key : kotlin.coroutines.CoroutineContext.Key<PassCaller>
        }

        /** Row 1215: «Ir al artista» on a card — back on Novedades, that card is looked for again whatever [UpcomingDueCheck.RECHECK_MS] says. */
        fun forgetDueCheck(context: Context, cardId: String) {
            synchronized(DUE_MARKS_LOCK) {
                dueForgottenAt[cardId] = dueForgetGeneration.incrementAndGet()
                val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                val stored = prefs.getStringSet(DUE_CHECKED_AT_KEY, null).orEmpty()
                val left = stored.filterNot { it.substringBefore('\t') == cardId }.toSet()
                if (left.size != stored.size) prefs.edit().putStringSet(DUE_CHECKED_AT_KEY, left).apply()
            }
        }

        /**
         * Pull-to-refresh: one pass in the foreground, not a cancellable background job. Row 968 (owner 2026-12-06): it runs
         * in the app's scope and the caller only waits for it, so leaving Novedades (Back destroys its view model) no longer
         * cancels a pass half-way; [automatic] for the entry's stale refresh (see [Pass.run]). Never notifies: the user is
         * looking at the screen the notification would open. No pass without a network (it would only fail everywhere; the
         * Novedades screens also call it past their «Sin conexión» return).
         */
        suspend fun runInForeground(context: Context, automatic: Boolean = false): Boolean {
            if (!iad1tya.echo.music.utils.NetworkState.online.value) return false
            return context.applicationScope.async { Pass(context.applicationContext, notify = false).run(automatic) }.await()
        }

        /**
         * Ensures [Spotify.accessToken] is set: reuses a still-valid cached token, otherwise refreshes it from the stored sp_dc
         * cookie (same flow the import repository uses). False when no Spotify session exists or a refresh fails. Shared by the
         * pass and Novedades' «Próximamente» scan (row 968: after a cold start the token in memory was null and that scan
         * did nothing).
         */
        suspend fun spotifyTokenReady(context: Context): Boolean = runCatching {
            val prefs = context.dataStore.data.first()
            val token = prefs[SpotifyAccessTokenKey].orEmpty()
            val expiresAt = prefs[SpotifyAccessTokenExpiresAtKey] ?: 0L
            if (token.isNotBlank() && expiresAt > System.currentTimeMillis() + TOKEN_GRACE_MS) {
                Spotify.accessToken = token
                return@runCatching true
            }
            val spDc = prefs[SpotifySpDcKey].orEmpty()
            if (spDc.isBlank()) return@runCatching false
            val fresh = SpotifyAuth.fetchAccessToken(spDc = spDc, spKey = prefs[SpotifySpKeyKey].orEmpty()).getOrThrow()
            Spotify.accessToken = fresh.accessToken
            context.dataStore.edit { p ->
                p[SpotifyAccessTokenKey] = fresh.accessToken
                p[SpotifyAccessTokenExpiresAtKey] = fresh.accessTokenExpirationTimestampMs
            }
            true
        }.getOrDefault(false)

        /** Row 674's one-time replacement of the old weekly table, for the first writer that comes (inside its transaction). */
        internal suspend fun dropOldWeeklyTable(context: Context, database: MusicDatabase) {
            val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            if (prefs.getBoolean(CUMULATIVE_MIGRATED_KEY, false)) return
            database.clearReleases()
            prefs.edit().putBoolean(CUMULATIVE_MIGRATED_KEY, true).apply()
        }

        internal fun markStored(context: Context) {
            context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit().putBoolean(HAD_RELEASES_KEY, true).apply()
        }

        fun hadReleases(context: Context): Boolean =
            context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).getBoolean(HAD_RELEASES_KEY, false)

        /** Minimum spacing between opportunistic on-entry refreshes (6h) — keeps network/CPU spam (and
         *  thus battery/thermal) in check while still healing a stale list when MIUI reaps the weekly worker. */
        const val AUTO_REFRESH_MIN_INTERVAL_MS = 6 * 60 * 60 * 1000L

        // Row 1215 (sixth review): the normalization regexes of the strict Spotify→YouTube album matching live in
        // [ReleaseRadarRetention.matchTitle], which the picker shares (see matchSpotifyToYoutubeAlbum).

        /**
         * Schedules the weekly run, aligned to the next Friday ~08:00 local time. Safe to call on
         * every app start: [ExistingPeriodicWorkPolicy.UPDATE] keeps a single unique work item.
         */
        fun schedule(context: Context) {
            val network = iad1tya.echo.music.utils.BackgroundNetwork.periodic()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(network.networkType)
                // Background refresh, not urgent: never on a nearly empty battery (plan B1, row 329).
                .setRequiresBatteryNotLow(true)
                .build()

            val request = PeriodicWorkRequestBuilder<ReleaseRadarWorker>(7, TimeUnit.DAYS)
                .setConstraints(constraints)
                .setInitialDelay(initialDelayToNextFridayMorning(), TimeUnit.MILLISECONDS)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                network.policy,
                request,
            )
        }

        /**
         * Enqueues a one-time run immediately (network required). Used by the manual refresh action and by
         * [seedOnceIfNeeded]. Safe to call while the weekly periodic work is also scheduled — a distinct
         * unique work name keeps the two from interfering.
         */
        fun runNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<ReleaseRadarWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                "release_radar_now",
                ExistingWorkPolicy.KEEP,
                request,
            )
        }

        /**
         * Runs the radar ONCE per install so a fresh install isn't empty before the first Friday drop.
         * Gated by a persisted flag so it does NOT fire on every app launch (real Release Radar only
         * refreshes weekly). After this, the Friday periodic worker takes over.
         */
        fun seedOnceIfNeeded(context: Context) {
            val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            if (prefs.getBoolean(SEED_ONCE_KEY, false)) return
            prefs.edit().putBoolean(SEED_ONCE_KEY, true).apply()
            runNow(context)
        }

        /**
         * Opportunistic staleness-gated refresh, fired when the user OPENS the Release Radar screen. On MIUI
         * the weekly Friday worker is frequently reaped, leaving the list stale; this heals it without waiting
         * for the next drop. Gated by [AUTO_REFRESH_MIN_INTERVAL_MS] (6h) against [LAST_RUN_KEY] so entering
         * the screen repeatedly can't spam network/CPU. A never-run store (last = 0) refreshes immediately.
         * Delegates to [runNow], whose [ExistingWorkPolicy.KEEP] coalesces with any in-flight run.
         */
        fun refreshIfStale(context: Context) {
            if (isStale(context)) runNow(context)
        }

        /** Whether the last successful pass is older than [AUTO_REFRESH_MIN_INTERVAL_MS] (or never ran). */
        fun isStale(context: Context): Boolean {
            val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            // One-time (2026-10-13): rows stored before the radar became followed-only still hold artists the
            // user merely listened to. Forcing the staleness clock open rebuilds the table on the next entry.
            if (!prefs.getBoolean(FOLLOWED_ONLY_MIGRATED_KEY, false)) {
                prefs.edit().putBoolean(FOLLOWED_ONLY_MIGRATED_KEY, true).putLong(LAST_RUN_KEY, 0L).apply()
            }
            return System.currentTimeMillis() - prefs.getLong(LAST_RUN_KEY, 0L) >= AUTO_REFRESH_MIN_INTERVAL_MS
        }

        /** Milliseconds from now until the next Friday at 08:00 local time. */
        private fun initialDelayToNextFridayMorning(): Long {
            val zone = ZoneId.systemDefault()
            val now = LocalDateTime.now(zone)
            var next = now
                .with(TemporalAdjusters.nextOrSame(java.time.DayOfWeek.FRIDAY))
                .withHour(8).withMinute(0).withSecond(0).withNano(0)
            if (!next.isAfter(now)) {
                next = next.plusWeeks(1)
            }
            val nowMillis = now.atZone(zone).toInstant().toEpochMilli()
            val nextMillis = next.atZone(zone).toInstant().toEpochMilli()
            return (nextMillis - nowMillis).coerceAtLeast(0L)
        }
    }
}
