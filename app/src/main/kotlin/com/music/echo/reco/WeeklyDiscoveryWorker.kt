package iad1tya.echo.music.reco

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import iad1tya.echo.music.R
import iad1tya.echo.music.api.AiPlaylistService
import iad1tya.echo.music.constants.AiProviderKey
import iad1tya.echo.music.constants.AiRecommendedPlaylistKey
import iad1tya.echo.music.constants.DefaultOpenRouterModel
import iad1tya.echo.music.constants.OpenRouterApiKey
import iad1tya.echo.music.constants.OpenRouterBaseUrlKey
import iad1tya.echo.music.constants.OpenRouterModelKey
import iad1tya.echo.music.constants.SongSortType
import iad1tya.echo.music.constants.WeeklyDiscoveryAttemptKey
import iad1tya.echo.music.constants.WeeklyDiscoveryHistoryKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.db.entities.PlaylistSongMap
import iad1tya.echo.music.dislike.DislikeMatch
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.NoRepeatKey
import iad1tya.echo.music.playlistimport.AiPlaylistGenerator
import iad1tya.echo.music.playlistimport.MusicRequestFocusFilter
import iad1tya.echo.music.playlistimport.SongResolver
import iad1tya.echo.music.utils.LibraryPin
import iad1tya.echo.music.utils.LibraryPinKind
import iad1tya.echo.music.utils.LibraryPinsStore
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.privacySafeSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit

/**
 * «Descubrimiento semanal» (owner 2026-12-03): ~30 songs the user does not know yet, rebuilt once per ISO week ([WeekKey]) into ONE
 * fixed-id, read-only playlist. Same shape as [AutoRecoPlaylistWorker]: the database from the Hilt singleton through an EntryPoint
 * (never `newInstance`), found by id, `lastUpdateTime` and `bookmarkedAt` set in the transaction, the last good list kept when a run
 * produces too little.
 *
 * Cost (rule 7): the periodic run is daily, but `doWork` is a DataStore read plus one row read unless the list is older than this
 * week's Monday 00:00 local. A real run reads the «known» sets once, then asks the sources cheapest first and stops as soon as the
 * week is full: YouTube's next + related for [RecoTasteSeeds.FALLBACK_SEEDS] taste seeds (2 requests each); only if that falls short,
 * one hop deeper on YouTube — next + related of up to [SECOND_HOP_SEEDS] of the planned songs by artists the profile does not know;
 * only if still short AND the user already accepted taste AI, one AI ask. No other host is asked (Spotify's anonymous read is not
 * used for this, by the owner's decision). Last.fm `artist.getSimilar` / `track.getSimilar` are not used: Aura's key
 * answers them with error 33 «Pro Required» (measured 2026-12-03). Only counts are logged (AGENTS rule 4).
 */
class WeeklyDiscoveryWorker(
    private val context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WeeklyDiscoveryEntryPoint {
        fun database(): MusicDatabase
        fun dislikeStore(): DislikeStore
    }

    private var requests = 0

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val prefs = applicationContext.dataStore.data.first()
            val force = inputData.getBoolean(KEY_FORCE, false)
            val entryPoint = EntryPointAccessors.fromApplication(context.applicationContext, WeeklyDiscoveryEntryPoint::class.java)
            val database = entryPoint.database()
            val now = LocalDateTime.now()
            if (!force) {
                val last = database.getPlaylistById(PLAYLIST_ID)?.playlist?.lastUpdateTime
                if (!WeekKey.isStale(last, now)) return@withContext Result.success()
                val attempt = prefs[WeeklyDiscoveryAttemptKey] ?: 0L
                if (System.currentTimeMillis() - attempt < RETRY_GAP_MS) return@withContext Result.success()
            }
            val disliked = runCatching { entryPoint.dislikeStore().snapshot() }.getOrDefault(DislikeStore.Disliked())
            refresh(database, prefs, disliked, now)
            // Stamped only once the run has really ended (saved, kept the last list, or had nothing to learn from): a run cut
            // short (network lost, process killed, replaced) leaves no stamp, so the next one is not skipped by the gap.
            stampAttempt()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Best effort: never a crash or a retry storm, and the last good list stays (tomorrow's run tries again).
            Timber.tag(TAG).w("WEEKLY refresh failed: %s", privacySafeSummary(e))
            stampAttempt()
            Result.success()
        }
    }

    private suspend fun stampAttempt() {
        try {
            applicationContext.dataStore.edit { it[WeeklyDiscoveryAttemptKey] = System.currentTimeMillis() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Without the stamp the next non-forced run simply tries again.
        }
    }

    private suspend fun refresh(database: MusicDatabase, prefs: Preferences, disliked: DislikeStore.Disliked, now: LocalDateTime) {
        fun isDisliked(song: iad1tya.echo.music.db.entities.Song) = DislikeMatch.isDisliked(disliked, song)

        // 1. Taste seeds — the same windows as the daily AI list (RecoTasteSeeds).
        suspend fun mostPlayedSince(from: LocalDateTime?) = runCatching {
            database.mostPlayedSongs(
                fromTimeStamp = from?.toInstant(ZoneOffset.UTC)?.toEpochMilli() ?: 0L,
                limit = TASTE_SONGS_PER_SOURCE,
            ).first()
        }.getOrDefault(emptyList()).filterNot(::isDisliked)
        val liked = runCatching {
            database.likedSongs(SongSortType.CREATE_DATE, descending = true).first().take(TASTE_SONGS_PER_SOURCE)
        }.getOrDefault(emptyList()).filterNot(::isDisliked)
        val last2Days = mostPlayedSince(now.minusDays(2))
        val last7Days = mostPlayedSince(now.minusDays(7))
        val last30Days = mostPlayedSince(now.minusDays(30))
        val allTime = mostPlayedSince(null)
        // Row 2160: a song marked «Menos de esto», or of an artist forgotten in «Mi gusto», does not lead the week.
        val marks = TasteInputs.marks(context, database, disliked)
        fun teaching(songs: List<iad1tya.echo.music.db.entities.Song>, from: LocalDateTime?) =
            songs.filter { TasteInputs.mayTeach(it, from?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: 0L, disliked, marks.edits) }
        val seeds = RecoTasteSeeds.select(
            teaching(last2Days, now.minusDays(2)),
            teaching(last7Days, now.minusDays(7)),
            teaching(last30Days, now.minusDays(30)),
            teaching(allTime, null),
            liked.filter { teaching(listOf(it), it.song.likedDate).isNotEmpty() },
        ) { it.id }
        if (seeds.isEmpty()) return // Nothing to learn from yet: no network.

        // 2. What the user already knows — read ONCE per run: the whole history by id and by song identity, liked, library and
        //    saved playlists (the daily AI list included), and the last weeks of this list.
        val knownIds = HashSet<String>()
        knownIds += runCatching { database.recentPlayedSongIds(Int.MAX_VALUE) }.getOrDefault(emptyList())
        knownIds += runCatching { database.weeklyKnownSongIds() }.getOrDefault(emptyList())
        knownIds += RecoTasteSeeds.knownIds(listOf(last2Days, last7Days, last30Days, allTime, liked)) { it.id }
        knownIds += WeeklyDiscoveryPlan.historyIds(prefs[WeeklyDiscoveryHistoryKey])
        val knownKeys = runCatching {
            database.recentPlayedTitleArtists(Int.MAX_VALUE).mapTo(HashSet()) { NoRepeatKey.of(it.title, it.artist) }
        }.getOrDefault(HashSet())
        val taste = runCatching {
            AffinityEngine.buildProfile(
                database.recentEventsWithSong(TASTE_EVENTS).first(),
                disliked,
                artistGenres = GenreCache.snapshot(context),
                // An artist the user saved or follows is not «new» because the last events do not play them.
                librarySongs = runCatching { database.librarySongsForTaste(AffinityEngine.MAX_LIBRARY).first() }.getOrDefault(emptyList()),
                followedArtists = runCatching { database.artistsBookmarkedByCreateDateAsc().first().map { it.artist } }
                    .getOrDefault(emptyList()),
                quickSkips = marks.quickSkips,
                dislikedSongs = marks.dislikedSongs,
                softLikes = marks.softLikes,
                tasteEdits = marks.edits,
            )
        }.getOrNull()
        // A forgotten artist is no longer in the profile, but is not a discovery either.
        val forgotten = marks.edits.forgotten.mapNotNullTo(HashSet()) { ArtistTasteEdits.nameKey(it.name) }
        val isKnownArtist: (String) -> Boolean = { name ->
            MusicRequestFocusFilter.artistVariants(name).any { taste?.hasHeardArtist(it) == true || ArtistTasteEdits.nameKey(it) in forgotten }
        }

        // Row 1412 (owner 2026-12-16: «todas las funciones que tengan que ver con música actúen inteligente así mismo»): what a seed
        // brings keeps that seed's sub-genre, language and faith (SuggestionFit.seedProfile); a seed nothing is known about, the second
        // hop and the AI keep the clusters of the user's recent listening (every style they really play, nothing in between). Stored
        // knowledge only, no network; unknown is never held against a song.
        val fitGenres = runCatching { GenreCache.snapshot(context) }.getOrDefault(emptyMap())
        val fitKnowledge = SuggestionFit.storedKnowledge(context)
        fun metaEntry(meta: MediaMetadata) = SuggestionFit.Entry(meta.title, meta.artists.map { it.name }, meta.album?.title)
        fun songEntry(song: iad1tya.echo.music.db.entities.Song) = SuggestionFit.Entry(song.song.title, song.artists.map { it.name }, song.album?.title)
        val tasteFit = SuggestionFit.profileOf(
            seeds.map { songEntry(it.item) }, fitGenres, knowledge = fitKnowledge, styleShare = SuggestionFit.TASTE_STYLE_SHARE,
            taste = true,
        )
        // Row 1430: a seed nothing is known about keeps only the language(s) and faith of the user's taste, not its style clusters.
        fun seedFit(seed: iad1tya.echo.music.db.entities.Song): SuggestionFit.Profile =
            SuggestionFit.seedOrTaste(SuggestionFit.seedProfile(songEntry(seed), fitGenres, fitKnowledge), tasteFit)

        val candidates = ArrayList<WeeklyDiscoveryPlan.Candidate>()
        val metadata = HashMap<String, MediaMetadata>()
        // Row 1430: what the fit held back, to re-offer when the week would otherwise fall below its minimum.
        val fitDropped = LinkedHashMap<String, Pair<MediaMetadata, SuggestionFit.Profile>>()
        fun offer(meta: MediaMetadata, fit: SuggestionFit.Profile = tasteFit, judged: Boolean = true) {
            if (judged && !SuggestionFit.fits(fit, metaEntry(meta))) {
                fitDropped.putIfAbsent(meta.id, meta to fit)
                return
            }
            if (metadata.putIfAbsent(meta.id, meta) != null) return
            candidates += WeeklyDiscoveryPlan.Candidate(
                id = meta.id,
                title = meta.title,
                artistNames = meta.artists.map { it.name },
                artistIds = meta.artists.map { it.id },
                albumId = meta.album?.id,
            )
        }
        fun plan() = WeeklyDiscoveryPlan.plan(
            candidates,
            knownIds,
            knownKeys,
            isKnownArtist,
            isDisliked = { c -> DislikeMatch.isDisliked(disliked, c.id, c.artistIds, c.albumId, c.title, c.artistNames.firstOrNull()) },
        )

        // 3a. YouTube: next + related of the taste seeds, round-robin so no seed owns the head of the list.
        val perSeed = RecoTasteSeeds.fallbackSeeds(seeds).map { seed -> seedFit(seed) to youTubeRelated(seed.id) }
        val maxRow = perSeed.maxOfOrNull { it.second.size } ?: 0
        for (j in 0 until maxRow) perSeed.forEach { (fit, list) -> list.getOrNull(j)?.let { offer(it.toMediaMetadata(), fit) } }
        val fromYouTube = candidates.size
        var planned = plan()

        // 3b. One hop deeper on YouTube, only when the first hop did not fill the week: the related of the planned songs whose
        //     artists the profile does not know yet (they lead further from the user's circle than the taste seeds do).
        if (planned.size < WeeklyDiscoveryPlan.TARGET) {
            val usedSeeds = seeds.mapTo(HashSet()) { it.item.id }
            val hopSeeds = planned.asSequence()
                .filter { c -> c.id !in usedSeeds && c.artistNames.none(isKnownArtist) }
                .take(SECOND_HOP_SEEDS)
                .toList()
            val perHop = hopSeeds.map { c -> youTubeRelated(c.id) }
            val maxHop = perHop.maxOfOrNull { it.size } ?: 0
            for (j in 0 until maxHop) perHop.forEach { list -> list.getOrNull(j)?.let { offer(it.toMediaMetadata()) } }
            planned = plan()
        }
        val fromSecondHop = candidates.size - fromYouTube

        // 3c. AI, only if still short and the user already accepted sending taste to an AI.
        // Owner 2026-12-18: the daily AI list's switch is gone; a `true` it stored before still counts here as it did (unset never
        // did), and nothing writes it any more, so this gate is unchanged for everyone.
        val aiAllowed = TasteAiGate.accepted(prefs[TasteAiConsentKey]) || prefs[AiRecommendedPlaylistKey] == true
        if (planned.size < WeeklyDiscoveryPlan.TARGET && aiAllowed) {
            val anchors = RecoTasteSeeds.rankArtists(seeds, { song -> song.artists.map { it.name } }, take = 8)
            for (meta in aiSuggestions(database, prefs, anchors, WeeklyDiscoveryPlan.TARGET - planned.size)) offer(meta)
            planned = plan()
        }
        val fromAi = candidates.size - fromYouTube - fromSecondHop

        // Row 1430: still below the minimum — the songs held back only by their LANGUAGE come back (never a known other style or
        // faith), so the filter alone never leaves the user without this week's list.
        if (planned.size < MIN_SONGS) {
            for ((meta, fit) in fitDropped.values) {
                if (SuggestionFit.fits(SuggestionFit.withoutLanguage(fit), metaEntry(meta))) offer(meta, judged = false)
            }
            planned = plan()
        }

        val week = WeekKey.of(now.toLocalDate())
        if (planned.size < MIN_SONGS) {
            // Too little to call it this week's list: keep the last good one.
            Timber.tag(TAG).i(
                "WEEKLY kept_last week=%s planned=%d yt=%d yt_hop2=%d ai=%d requests=%d fit_dropped=%d",
                week, planned.size, fromYouTube, fromSecondHop, fromAi, requests, fitDropped.size,
            )
            return
        }

        // 4. Persist — one transaction, the fixed-id playlist found by id.
        val name = context.getString(R.string.weekly_discovery_title)
        val existing = database.getPlaylistById(PLAYLIST_ID)?.playlist
        database.withTransaction {
            if (existing == null) {
                insert(PlaylistEntity(id = PLAYLIST_ID, name = name, lastUpdateTime = now, isEditable = false, bookmarkedAt = now))
            } else {
                update(existing.copy(name = name, lastUpdateTime = now, bookmarkedAt = existing.bookmarkedAt ?: now))
            }
            clearPlaylist(PLAYLIST_ID)
            planned.forEachIndexed { index, c ->
                insert(metadata.getValue(c.id))
                insert(PlaylistSongMap(playlistId = PLAYLIST_ID, songId = c.id, position = index))
            }
        }
        applicationContext.dataStore.edit {
            it[WeeklyDiscoveryHistoryKey] = WeeklyDiscoveryPlan.pushHistory(it[WeeklyDiscoveryHistoryKey], planned.map { c -> c.id })
        }
        Timber.tag(TAG).i(
            "WEEKLY refreshed week=%s songs=%d new_artists=%d yt=%d yt_hop2=%d ai=%d requests=%d fit_dropped=%d",
            week, planned.size, planned.count { c -> c.artistNames.none(isKnownArtist) }, fromYouTube, fromSecondHop, fromAi, requests,
            fitDropped.size,
        )
        AuraListHomePin.pinOnce(applicationContext, database, PLAYLIST_ID, name)
    }

    /** YouTube's own relatedness for one seed: the watch queue (`next`) and the related shelf. Two requests at most. */
    private suspend fun youTubeRelated(seedId: String): List<SongItem> {
        requests++
        val next = YouTube.next(WatchEndpoint(videoId = seedId)).getOrNull() ?: return emptyList()
        val related = next.relatedEndpoint?.let { endpoint ->
            requests++
            YouTube.related(endpoint).getOrNull()?.songs
        }.orEmpty()
        return (next.items + related).filterNot { it.unavailable }.distinctBy { it.id }
    }

    /** One AI ask for songs by artists near [anchors] that the user does not know; bounded like the daily AI list. */
    private suspend fun aiSuggestions(database: MusicDatabase, prefs: Preferences, anchors: List<String>, missing: Int): List<MediaMetadata> {
        if (anchors.isEmpty() || missing <= 0) return emptyList()
        val prompt = "Canciones de artistas que esta persona probablemente NO conoce, de la misma escena y estilo que: " +
            anchors.joinToString(", ") + ". Nada de esos artistas ni de los más famosos del género; máximo 2 por artista; " +
            "mismo idioma y energía."
        requests++
        val spec = withTimeoutOrNull(AiPlaylistGenerator.AI_BUDGET_MS) {
            AiPlaylistService.generate(
                prompt = prompt,
                count = missing + AiPlaylistGenerator.PAD_OVER_TARGET,
                provider = prefs[AiProviderKey] ?: "OpenRouter",
                apiKey = prefs[OpenRouterApiKey] ?: "",
                baseUrl = prefs[OpenRouterBaseUrlKey] ?: "",
                model = prefs[OpenRouterModelKey] ?: DefaultOpenRouterModel,
            ).getOrNull()
        } ?: return emptyList()
        return spec.tracks.mapNotNull { track ->
            requests++
            SongResolver.resolve(database, track.title, track.artist)
        }
    }

    companion object {
        private const val TAG = "WeeklyDiscoveryWorker"
        private const val WORK_NAME = "weekly_discovery_daily"
        private const val WORK_NAME_NOW = "weekly_discovery_now"
        private const val WORK_NAME_FORCE = "weekly_discovery_force"
        private const val KEY_FORCE = "force"

        /** FIXED id of the single weekly playlist — always looked up by id, never by name. */
        const val PLAYLIST_ID = "AURA_WEEKLY"

        /** Fewer planned songs than this keep last week's list (chosen, not measured). */
        private const val MIN_SONGS = 10

        /** How many songs each taste query reads, as the daily AI list. */
        private const val TASTE_SONGS_PER_SOURCE = 20

        /** Events read for the taste profile — the same bound «Pedir música» uses (MusicRequestViewModel.TASTE_EVENTS). */
        private const val TASTE_EVENTS = 600

        /** Planned songs whose related a short week asks for (2 requests each). Chosen, not measured. */
        private const val SECOND_HOP_SEEDS = 4

        /** A non-forced run that already tried within this gap does nothing (a failing week is not retried on every start). */
        private const val RETRY_GAP_MS = 20L * 60 * 60 * 1000

        /** Daily check (network, battery not low); the run itself is a no-op until the list is from an earlier week. */
        fun schedule(context: Context) {
            val network = iad1tya.echo.music.utils.BackgroundNetwork.periodic()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(network.networkType)
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<WeeklyDiscoveryWorker>(1, TimeUnit.DAYS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, network.policy, request)
        }

        /** A one-time run now; [force] = «Actualizar ahora» (rebuilds even when this week's list exists). */
        fun runNow(context: Context, force: Boolean) {
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val request = OneTimeWorkRequestBuilder<WeeklyDiscoveryWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_FORCE to force))
                .build()
            // A forced run («Actualizar ahora») has its own unique name, so a later cold-start kick cannot replace it with a
            // non-forced one that would no-op on this week's list. The kick ([catchUp]) keeps a pending one instead of restarting it.
            // Row 994: the user's own non-forced run (the switch turned on) REPLACES, so a kick waiting for Wi-Fi never holds it back.
            if (force) {
                WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME_FORCE, ExistingWorkPolicy.REPLACE, request)
            } else {
                WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME_NOW, ExistingWorkPolicy.REPLACE, request)
            }
        }

        /** Row 994: marks the cold-start kick, so [iad1tya.echo.music.utils.BackgroundNetwork.follow] can move a waiting one. */
        const val CATCH_UP_TAG = "weekly_discovery_catch_up"

        /** Row 994: the cold-start kick, on [networkType] (Wi-Fi only with «Ahorro de datos» on). KEEP: never restarts a run. */
        fun catchUp(context: Context, networkType: NetworkType, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
            val request = OneTimeWorkRequestBuilder<WeeklyDiscoveryWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(networkType).build())
                .setInputData(workDataOf(KEY_FORCE to false))
                .addTag(CATCH_UP_TAG)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME_NOW, policy, request)
        }

        /**
         * The setting turned off hides the list from the Library too (no `bookmarkedAt`, which every Library query requires); turned
         * back on, it comes back (re-bookmarked now if it had none). The rows stay, so this week's list is there again at once.
         */
        suspend fun showInLibrary(context: Context, shown: Boolean) {
            // Row 1001: turned back on, a list the user had unpinned from Inicio is pinned there again.
            if (shown) AuraListHomePin.forget(context, PLAYLIST_ID)
            val database = EntryPointAccessors
                .fromApplication(context.applicationContext, WeeklyDiscoveryEntryPoint::class.java)
                .database()
            val existing = database.getPlaylistById(PLAYLIST_ID)?.playlist ?: return
            val bookmarkedAt = if (shown) existing.bookmarkedAt ?: LocalDateTime.now() else null
            if (bookmarkedAt != existing.bookmarkedAt) database.withTransaction { update(existing.copy(bookmarkedAt = bookmarkedAt)) }
            if (shown) AuraListHomePin.pinOnce(context, database, PLAYLIST_ID, existing.name)
        }

        /** Cold-start kick when the list is from an earlier week (Doze can delay the periodic run). Always on since 2026-12-18. */
        suspend fun enqueueIfStale(context: Context) {
            // Row 1001: no Biblioteca ▸ Fijados pin of this list (row 955's or a hand-made one), switch on or off.
            LibraryPinsStore.dropPin(context, LibraryPin.keyOf(LibraryPinKind.PLAYLIST, PLAYLIST_ID))
            val prefs = context.dataStore.data.first()
            val database = EntryPointAccessors
                .fromApplication(context.applicationContext, WeeklyDiscoveryEntryPoint::class.java)
                .database()
            val existing = database.getPlaylistById(PLAYLIST_ID)?.playlist
            // Row 1001: a list that already exists gets its Inicio pin now, not at next Monday's rebuild.
            if (existing != null) AuraListHomePin.pinOnce(context, database, PLAYLIST_ID, existing.name)
            val last = existing?.lastUpdateTime
            // Row 994: an automatic kick: Wi-Fi only with «Ahorro de datos» on.
            val networkType = iad1tya.echo.music.utils.BackgroundNetwork.networkTypeFor(prefs[iad1tya.echo.music.constants.DataSaverEnabledKey] == true)
            if (WeekKey.isStale(last, LocalDateTime.now())) catchUp(context, networkType)
        }
    }
}
