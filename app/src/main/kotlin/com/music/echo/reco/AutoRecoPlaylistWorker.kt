package iad1tya.echo.music.reco

import android.content.Context
import androidx.datastore.preferences.core.Preferences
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
import com.music.innertube.models.WatchEndpoint
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import iad1tya.echo.music.api.AiPlaylistService
import iad1tya.echo.music.constants.AiProviderKey
import iad1tya.echo.music.constants.DefaultOpenRouterModel
import iad1tya.echo.music.constants.OpenRouterApiKey
import iad1tya.echo.music.constants.OpenRouterBaseUrlKey
import iad1tya.echo.music.constants.OpenRouterModelKey
import iad1tya.echo.music.constants.SongSortType
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.db.entities.PlaylistSongMap
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.NoRepeatKey
import iad1tya.echo.music.playlistimport.AiPlaylistGenerator
import iad1tya.echo.music.playlistimport.SongResolver
import iad1tya.echo.music.utils.LibraryPin
import iad1tya.echo.music.utils.LibraryPinKind
import iad1tya.echo.music.utils.LibraryPinsStore
import iad1tya.echo.music.utils.dataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit

/**
 * Daily background worker that rebuilds the ONE persistent "Recomendado para ti (IA)" playlist from the
 * user's listening history (recent most-played first + liked songs, fully on-device input —
 * [RecoTasteSeeds]). Always on since 2026-12-18 (owner: no switch; a stored OFF of the old toggle is ignored).
 * Scheduling shape: daily, network required, schedule-always / gate-in-doWork.
 *
 * The AI ask goes through the exact same keyless chain as "Lista AI" ([AiPlaylistService]: user key →
 * Aura Worker /ai), bounded by [AiPlaylistGenerator.AI_BUDGET_MS] so a stuck cascade can
 * never hold the modem for minutes (battery/heat rule). If the whole chain fails — or nothing resolves —
 * we fall back to YouTube related/radio from taste seeds (same spirit as [AiPlaylistGenerator]'s non-AI
 * path) so the shelf still rotates; only if THAT also fails do we keep the last good playlist.
 *
 * Persistence invariants (learned the hard way — see the regression registry):
 *  - The playlist has a FIXED id ([PLAYLIST_ID]) and is always found BY ID, never by name (a rename
 *    must not fork a duplicate playlist).
 *  - Every refresh updates `lastUpdateTime` (upstream Echo-Music forgot this — its "Last updated" label
 *    froze at creation time forever).
 *  - `bookmarkedAt` is set on creation: every Library query filters `WHERE bookmarkedAt IS NOT NULL`,
 *    so without it the playlist would be invisible.
 *  - The database comes from the Hilt singleton via an EntryPoint — NEVER `newInstance` (that dead
 *    second-instance path has no migrations and caused the 0.6.117 universal crash).
 *  - Previous playlist song ids are EXCLUDED from the next generation so assertive "same artists"
 *    prompts cannot republish an identical batch for days.
 */
class AutoRecoPlaylistWorker(
    private val context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {

    /** Hilt entry point so a plain CoroutineWorker can reach the singleton [MusicDatabase]. */
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface AutoRecoEntryPoint {
        fun database(): MusicDatabase
        fun dislikeStore(): DislikeStore
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val prefs = applicationContext.dataStore.data.first()

            val entryPoint = EntryPointAccessors
                .fromApplication(context.applicationContext, AutoRecoEntryPoint::class.java)
            val database = entryPoint.database()
            // Auditoría del algoritmo (ronda 9, dueño: "vela que nada sea placebo"): este era el
            // ÚNICO camino de recomendación de toda la app que no consultaba DislikeStore — ni el
            // prompt de referencia a la IA, ni sus candidatas resueltas, ni el fallback local se
            // cruzaban contra "No me gusta". Un artista marcado seguía pudiendo aparecer al día
            // siguiente en este estante de Home ("Recomendado para ti (IA)"), justo lo que el resto
            // del motor de afinidad (AffinityEngine, AiPlaylistGenerator, HomeViewModel) ya garantiza.
            val disliked = runCatching { entryPoint.dislikeStore().snapshot() }.getOrDefault(DislikeStore.Disliked())

            refresh(database, prefs, disliked)
            Result.success()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e // Row 2255: stopped by the system or replaced by a newer run: no failure
        } catch (e: Exception) {
            // Best-effort refresh: a failure must never crash, retry-storm, or wipe the last good
            // playlist (the daily run retries by itself tomorrow).
            Timber.tag(TAG).w(e, "AI recommended playlist refresh failed")
            Result.success()
        }
    }

    /** One full refresh: taste → AI (or YT fallback) → resolve → persist. Keeps last good on total failure. */
    private suspend fun refresh(
        database: MusicDatabase,
        prefs: Preferences,
        disliked: DislikeStore.Disliked,
    ) {
        // 1. TASTE INPUT — fully on-device, weighted to RECENT listening (RecoTasteSeeds): the most played
        //    of the last 2 days, then of the last 7 and 30 days, the all-time top only when that history
        //    is thin, and the most recent likes as a smaller signal.
        //
        // Filtered against DislikeStore here too: a disliked song/artist must not feed the "anchor"
        // reasoning below either (topArtists/topGenres are derived from tasteSongs) — otherwise a
        // disliked artist could still dominate the prompt's anchor list even though no disliked
        // SONG survives resolution later.
        //
        // Event timestamps are stored as the LOCAL wall clock encoded as UTC (Converters + MusicService's
        // LocalDateTime.now()), the same convention as mostPlayedSongs' default toTimeStamp.
        val nowLocal = LocalDateTime.now()
        suspend fun mostPlayedSince(from: LocalDateTime?) = runCatching {
            database.mostPlayedSongs(
                fromTimeStamp = from?.toInstant(ZoneOffset.UTC)?.toEpochMilli() ?: 0L,
                limit = TASTE_SONGS_PER_SOURCE,
            ).first()
        }.getOrDefault(emptyList()).filterNot { it.isDisliked(disliked) }
        val liked = runCatching {
            database.likedSongs(SongSortType.CREATE_DATE, descending = true).first()
                .take(TASTE_SONGS_PER_SOURCE)
        }.getOrDefault(emptyList()).filterNot { it.isDisliked(disliked) }

        val last2Days = mostPlayedSince(nowLocal.minusDays(2))
        val last7Days = mostPlayedSince(nowLocal.minusDays(7))
        val last30Days = mostPlayedSince(nowLocal.minusDays(30))
        val allTime = mostPlayedSince(null)
        // Row 2160: «Olvidar» and «Menos de esto» count for what leads the list.
        val seeds = TasteInputs.seeds(last2Days, last7Days, last30Days, allTime, liked, nowLocal, disliked, ArtistTasteEdits.read(context))
        val tasteSongs = seeds.map { it.item }
        if (tasteSongs.isEmpty()) return // Nothing to learn from yet — keep whatever exists.
        // Every song READ above is known to the user, even past a seed cap (all-time top, older likes):
        // none of them may come back as "new".
        val knownIds = RecoTasteSeeds.knownIds(listOf(last2Days, last7Days, last30Days, allTime, liked)) { it.id }
        // Exclude the CURRENT playlist so a refresh cannot republish the same 20 songs when AI
        // sticks to the same assertive artist circle (the "3 days same recommendations" bug).
        val previousSongs = runCatching {
            database.playlistSongs(PLAYLIST_ID).first()
        }.getOrDefault(emptyList())
        val previousIds = previousSongs.map { it.song.id }.toSet()
        val previousTitles = previousSongs.take(24).joinToString(", ") { it.song.title }
        // «Descubrimiento semanal» already offers its songs this week: the daily list does not repeat them.
        val weeklyIds = runCatching { database.playlistSongs(WeeklyDiscoveryWorker.PLAYLIST_ID).first().map { it.song.id } }.getOrDefault(emptyList())
        val excludeIds = knownIds + previousIds + weeklyIds
        // Row 2161: a song heard, liked or saved before is not «new», under any of its ids (as the weekly discovery).
        fun keyOf(meta: MediaMetadata) = NoRepeatKey.of(meta.title, meta.artists.firstOrNull()?.name)
        val heardIds = runCatching { database.recentPlayedSongIds(Int.MAX_VALUE) }.getOrDefault(emptyList()).toHashSet()
        heardIds += runCatching { database.weeklyKnownSongIds() }.getOrDefault(emptyList())
        val heardKeys = runCatching {
            database.recentPlayedTitleArtists(Int.MAX_VALUE).mapTo(HashSet()) { NoRepeatKey.of(it.title, it.artist) }
        }.getOrDefault(HashSet())
        previousSongs.mapTo(heardKeys) { NoRepeatKey.of(it.song.song.title, it.song.artists.firstOrNull()?.name) }
        fun isHeard(meta: MediaMetadata) = meta.id in heardIds || keyOf(meta) in heardKeys

        val promptSeeds = RecoTasteSeeds.forPrompt(seeds)
        fun linesOf(vararg tiers: RecoTasteSeeds.Tier) = promptSeeds
            .filter { it.tier in tiers }
            .map { seed -> "${seed.item.song.title} — ${seed.item.artists.joinToString(", ") { it.name }}" }
        val last2DaysLines = linesOf(RecoTasteSeeds.Tier.LAST_2_DAYS)
        val last7DaysLines = linesOf(RecoTasteSeeds.Tier.LAST_7_DAYS)
        val backgroundLines = linesOf(RecoTasteSeeds.Tier.LAST_30_DAYS, RecoTasteSeeds.Tier.ALL_TIME)
        val likedLines = linesOf(RecoTasteSeeds.Tier.LIKED)
        // Anchor artists / genres so the model stays assertive instead of "vaguely similar".
        // Weighted by recency: an artist heard in the last days outranks one from the all-time top.
        val topArtists = RecoTasteSeeds.rankArtists(seeds, { song -> song.artists.map { it.name } }, take = 8)
        val genreSnap = GenreCache.snapshot(context)
        // Row 1412 (owner 2026-12-16: «todas las funciones que tengan que ver con música actúen inteligente así mismo»): what the AI
        // proposes keeps the clusters of the user's recent listening (every style they really play, their language and faith; nothing
        // in between), and the YouTube fallback keeps each seed's own profile. Stored knowledge only; unknown is never held against a song.
        val fitKnowledge = SuggestionFit.storedKnowledge(context)
        val tasteFit = SuggestionFit.profileOf(
            tasteSongs.map { songEntry(it) }, genreSnap, knowledge = fitKnowledge, styleShare = SuggestionFit.TASTE_STYLE_SHARE,
            taste = true,
        )
        val topGenres = topArtists
            .mapNotNull { genreSnap[it.lowercase()] }
            .distinct()
            .take(5)

        // 2. AI ASK — assertive curator prompt: same keyless chain as "Lista AI".
        val prompt = buildString {
            append("Canciones NUEVAS que esta persona casi seguro amará. Sé ASERTIVO, no genérico. ")
            if (topArtists.isNotEmpty()) {
                append("Artistas ancla (prioridad máxima, mismo círculo/escena): ")
                append(topArtists.joinToString(", "))
                append(". ")
            }
            if (topGenres.isNotEmpty()) {
                append("Géneros dominantes OBLIGATORIOS (cero deriva): ")
                append(topGenres.joinToString(", "))
                append(". ")
            }
            if (last2DaysLines.isNotEmpty()) {
                append("Lo que escuchó en los últimos 2 días (manda sobre todo lo demás): ")
                append(last2DaysLines.joinToString("; "))
                append(". ")
            }
            if (last7DaysLines.isNotEmpty()) {
                append("También esta semana: ")
                append(last7DaysLines.joinToString("; "))
                append(". ")
            }
            if (backgroundLines.isNotEmpty()) {
                append("Gusto de fondo (menos peso): ")
                append(backgroundLines.joinToString("; "))
                append(". ")
            }
            if (likedLines.isNotEmpty()) {
                append("Le gustaron hace poco: ")
                append(likedLines.joinToString("; "))
                append(". ")
            }
            append("Reglas duras: mismo idioma y energía dominante; prioriza colaboradores y artistas ")
            append("del mismo estilo que los ancla; NO mezcles géneros ajenos; NO incluyas las canciones ")
            append("listadas ni covers/regrabaciones de ellas; variedad de artistas SIN salir del estilo.")
            if (previousTitles.isNotBlank()) {
                append(" PROHIBIDO repetir este lote anterior (elige otras del mismo círculo): ")
                append(previousTitles)
                append(".")
            }
        }
        // Thin pad (owner directive 2026-08-31, same rationale as AiPlaylistGenerator): the old 1.5×
        // pad bought extra Worker output tokens (~seconds) to pre-absorb resolver misses that the
        // row-198 prompt no longer produces in bulk. This worker has NO AI top-up — its refill is
        // the local buildTasteFallback — so +2 absorbs the odd miss and the rest of the shortfall
        // lands in that fallback, which runs after this AI phase and costs no extra Worker round trip.
        val requestCount = TARGET_SONGS + AiPlaylistGenerator.PAD_OVER_TARGET
        val spec = withTimeoutOrNull(AiPlaylistGenerator.AI_BUDGET_MS) {
            AiPlaylistService.generate(
                prompt = prompt,
                count = requestCount,
                provider = prefs[AiProviderKey] ?: "OpenRouter",
                apiKey = prefs[OpenRouterApiKey] ?: "",
                baseUrl = prefs[OpenRouterBaseUrlKey] ?: "",
                model = prefs[OpenRouterModelKey] ?: DefaultOpenRouterModel,
            ).getOrNull()
        }

        // 3. RESOLVE — same shared resolver; exclude taste + previous playlist ids; prefer anchor artists.
        //    Disliked candidates are dropped here too — the AI is only ASKED to avoid the user's taste,
        //    never told what they disliked, so a resolved suggestion needs its own check (same reasoning
        //    as the taste-input filter above).
        val topArtistLower = topArtists.map { it.lowercase() }.toSet()
        val candidates = ArrayList<MediaMetadata>()
        // Row 1437: what the fit held back, with the profile that held it, to re-offer when the list would fall below MIN_SONGS.
        val fitDropped = LinkedHashMap<String, Pair<MediaMetadata, SuggestionFit.Profile>>()
        if (spec != null) {
            for (track in spec.tracks) {
                val metadata = SongResolver.resolve(database, track.title, track.artist) ?: continue
                if (metadata.id in excludeIds) continue
                if (metadata.isDisliked(disliked)) continue
                if (!SuggestionFit.fits(tasteFit, metaEntry(metadata))) {
                    fitDropped.putIfAbsent(metadata.id, metadata to tasteFit)
                    continue
                }
                if (candidates.any { it.id == metadata.id }) continue
                candidates += metadata
            }
        }
        candidates.sortByDescending { meta ->
            val name = meta.artists.firstOrNull()?.name?.lowercase().orEmpty()
            when {
                name.isNotEmpty() && name in topArtistLower -> 3
                name.isNotEmpty() && topArtistLower.any { it.contains(name) || name.contains(it) } -> 2
                topGenres.isNotEmpty() &&
                    genreSnap[name]?.let { g -> topGenres.any { it.equals(g, true) } } == true -> 1
                else -> 0
            }
        }
        fun isSoft(meta: MediaMetadata) =
            SoftDislikeRank.matches(disliked, meta.id, meta.artists.map { it.id }, meta.artists.map { it.name })
        fun fill(chosen: List<MediaMetadata>, from: List<MediaMetadata>, limit: Int, maxPerArtist: Int = Int.MAX_VALUE) =
            DailyListPlan.fill(
                chosen, from.sortedBy { isSoft(it) }, limit, ::keyOf,
                artistOf = { NoRepeatKey.normalizeArtist(it.artists.firstOrNull()?.name).ifEmpty { "#" + it.id } }, maxPerArtist = maxPerArtist,
            )
        // Row 2140: a recommendation is never AI-generated music.
        val (heard, fresh) = AiMusic.without(context, candidates, "daily", WORKER_AI_WAIT_MS) { AiMusic.track(it) }.partition(::isHeard).let { (h, f) -> ArrayList(h) to ArrayList(f) }
        val resolved = ArrayList<MediaMetadata>(TARGET_SONGS)

        // 4. NON-AI FALLBACK — AI timeout / empty resolve used to `return` and leave the SAME playlist
        //    for days. Fill from YouTube related/radio of the most recent taste seeds, shuffled (still
        //    assertive to the user's circle; no genre-drift placebo).
        if (fill(emptyList(), fresh, TARGET_SONGS, maxPerArtist = DailyListPlan.PER_ARTIST).size < TARGET_SONGS) {
            val fallback = buildTasteFallback(
                RecoTasteSeeds.fallbackSeeds(seeds),
                excludeIds + candidates.map { it.id }.toSet(),
                disliked,
                fitDropped,
            ) { seed -> SuggestionFit.seedOrTaste(SuggestionFit.seedProfile(songEntry(seed), genreSnap, fitKnowledge), tasteFit) }
            for (meta in fallback) {
                if (isHeard(meta)) heard += meta else fresh += meta
            }
        }
        resolved += fill(emptyList(), fresh, TARGET_SONGS)
        val languageHeld: List<Pair<MediaMetadata, SuggestionFit.Profile>> = if (resolved.size >= MIN_SONGS) emptyList() else {
            AiMusic.without(context, fitDropped.values.toList(), "daily", WORKER_AI_WAIT_MS) { AiMusic.track(it.first) }
        }
        // Row 1437 (owner 2026-12-16: nothing comes out thin because of the filter): below MIN_SONGS, the songs held back only by
        // their LANGUAGE come back (never a known other style or faith), as in the weekly list (row 1430).
        if (resolved.size < MIN_SONGS) {
            val own = resolved.toList()
            for ((meta, fit) in languageHeld) {
                if (isHeard(meta)) continue
                if (SuggestionFit.fits(SuggestionFit.withoutLanguage(fit), metaEntry(meta))) resolved += meta
            }
            val filled = fill(own, resolved.drop(own.size), TARGET_SONGS)
            resolved.clear()
            resolved += filled
        }
        // Row 2161: only a list still below MIN_SONGS takes back songs he already knows, those held back only by their language last.
        if (resolved.size < MIN_SONGS) {
            for ((meta, fit) in languageHeld) {
                if (isHeard(meta) && SuggestionFit.fits(SuggestionFit.withoutLanguage(fit), metaEntry(meta))) heard += meta
            }
        }
        if (resolved.size < MIN_SONGS) resolved += fill(resolved, heard, MIN_SONGS).drop(resolved.size)
        if (resolved.isEmpty()) return // Total failure — keep the last good playlist.

        // 5. PERSIST — one transaction: upsert the fixed-id playlist entity (ALWAYS bumping
        //    lastUpdateTime), wipe the old mapping, insert the new songs in order.
        val now = LocalDateTime.now()
        val existing = database.getPlaylistById(PLAYLIST_ID)?.playlist
        database.withTransaction {
            if (existing == null) {
                insert(
                    PlaylistEntity(
                        id = PLAYLIST_ID,
                        name = PLAYLIST_NAME,
                        lastUpdateTime = now,
                        isEditable = false,
                        bookmarkedAt = now,
                    ),
                )
            } else {
                update(
                    existing.copy(
                        name = PLAYLIST_NAME,
                        lastUpdateTime = now,
                        // Re-bookmark if the user somehow un-bookmarked it, or it vanishes from Library.
                        bookmarkedAt = existing.bookmarkedAt ?: now,
                    ),
                )
            }
            clearPlaylist(PLAYLIST_ID)
            resolved.forEachIndexed { index, metadata ->
                insert(metadata)
                insert(
                    PlaylistSongMap(
                        playlistId = PLAYLIST_ID,
                        songId = metadata.id,
                        position = index,
                    ),
                )
            }
        }
        Timber.tag(TAG).d("AI recommended playlist refreshed with ${resolved.size} songs")
        AuraListHomePin.pinOnce(context, database, PLAYLIST_ID, PLAYLIST_NAME)
    }

    /**
     * YouTube related/radio from taste seeds. Used when AI is unavailable OR resolved fewer than
     * [TARGET_SONGS] after excluding the previous batch. Never logs titles/ids (user data).
     */
    private suspend fun buildTasteFallback(
        tasteSongs: List<iad1tya.echo.music.db.entities.Song>,
        excludeIds: Set<String>,
        disliked: DislikeStore.Disliked,
        /** Row 1437: what the fit held back here, with the profile that held it. */
        fitDropped: MutableMap<String, Pair<MediaMetadata, SuggestionFit.Profile>>,
        /** Row 1412: the profile the songs a seed brings must fit (its own, else the user's recent listening). */
        fitOf: (iad1tya.echo.music.db.entities.Song) -> SuggestionFit.Profile,
    ): List<MediaMetadata> {
        val out = LinkedHashMap<String, MediaMetadata>()
        // Row 2161: one song of each seed in turn, so no single seed fills the list.
        val perSeed = tasteSongs.map { seed ->
            fitOf(seed) to runCatching {
                YouTube.next(WatchEndpoint(videoId = seed.id)).getOrNull()?.items
            }.getOrNull().orEmpty().let { items -> AiMusic.without(context, items, "daily", WORKER_AI_WAIT_MS) { AiMusic.track(it) } }
        }
        for (j in 0 until (perSeed.maxOfOrNull { it.second.size } ?: 0)) {
            for ((fit, items) in perSeed) {
                val item = items.getOrNull(j) ?: continue
                if (item.id in excludeIds) continue
                if (disliked.songDisliked(item.id, item.title, item.artists.firstOrNull()?.name) || item.artists.any { it.id != null && it.id in disliked.artists }) continue
                if (!SuggestionFit.fits(fit, SuggestionFit.Entry(item.title, item.artists.map { it.name }, item.album?.name))) {
                    fitDropped.putIfAbsent(item.id, item.toMediaMetadata() to fit)
                    continue
                }
                out.putIfAbsent(item.id, item.toMediaMetadata())
            }
        }
        return out.values.toList()
    }

    /** Row 1412: a song as [SuggestionFit] reads it. */
    private fun songEntry(song: iad1tya.echo.music.db.entities.Song) =
        SuggestionFit.Entry(song.song.title, song.artists.map { it.name }, song.album?.title)

    private fun metaEntry(meta: MediaMetadata) = SuggestionFit.Entry(meta.title, meta.artists.map { it.name }, meta.album?.title)

    /** Song/artist/album marked "No me gusta" — same three-way check as [iad1tya.echo.music.viewmodels.HomeViewModel]'s filterDisliked, for a DB [Song]. */
    private fun iad1tya.echo.music.db.entities.Song.isDisliked(d: DislikeStore.Disliked): Boolean =
        iad1tya.echo.music.dislike.DislikeMatch.isDisliked(d, this)

    /** Same check for an already-resolved [MediaMetadata] candidate. */
    private fun MediaMetadata.isDisliked(d: DislikeStore.Disliked): Boolean =
        d.songDisliked(id, title, artists.firstOrNull()?.name) ||
            artists.any { it.id != null && it.id in d.artists } ||
            album?.id?.let { it in d.albums } == true

    companion object {
        private const val TAG = "AutoRecoPlaylistWorker"
        private const val WORK_NAME = "ai_reco_playlist_daily"
        private const val WORK_NAME_NOW = "ai_reco_playlist_now"

        /** FIXED id of the single persistent playlist — always looked up by id, never by name. */
        const val PLAYLIST_ID = "AURA_AI_RECS"

        /** Display name (the entity's name is re-asserted on every refresh). */
        const val PLAYLIST_NAME = "Recomendado para ti (IA)"

        /** Nobody waits for this worker: YouTube's notes of a whole answer have time to come. */
        private const val WORKER_AI_WAIT_MS = 20_000L

        /** Size of the rebuilt playlist. */
        private const val TARGET_SONGS = 20

        /** Row 1437: below this many songs the list takes back what only its language held out (the weekly list's minimum). */
        private const val MIN_SONGS = 10

        /** How many songs each DB query (a window's most played / liked) reads before [RecoTasteSeeds] caps them. */
        private const val TASTE_SONGS_PER_SOURCE = 20

        /** Stale threshold for cold-start kick (slightly under 1 day so Doze delay still refreshes). */
        private const val STALE_HOURS = 20L

        /**
         * Schedules the daily run (network required). Safe to call on every app start:
         * [ExistingPeriodicWorkPolicy.UPDATE] keeps the unique work and refreshes constraints/class.
         */
        fun schedule(context: Context) {
            val network = iad1tya.echo.music.utils.BackgroundNetwork.periodic()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(network.networkType)
                // Background refresh, not urgent: never on a nearly empty battery (plan B1, row 329).
                .setRequiresBatteryNotLow(true)
                .build()

            val request = PeriodicWorkRequestBuilder<AutoRecoPlaylistWorker>(1, TimeUnit.DAYS)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                network.policy,
                request,
            )
        }

        /**
         * Enqueues a one-time run immediately (network required). Used when the user flips the toggle
         * ON (so the playlist appears without waiting a day) and by the "Refrescar ahora" settings row.
         * [ExistingWorkPolicy.REPLACE] so a stuck/failed prior one-shot cannot block "Refrescar ahora"
         * forever ([ExistingWorkPolicy.KEEP] was the silent stall).
         */
        fun runNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<AutoRecoPlaylistWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME_NOW,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }

        /**
         * Cold-start kick: if the playlist is missing or older than [STALE_HOURS],
         * enqueue [runNow]. Best-effort; never throws. Call from [iad1tya.echo.music.App] on IO.
         */
        suspend fun enqueueIfStale(context: Context) {
            // Row 1001: no Biblioteca ▸ Fijados pin of this list (row 955's or a hand-made one), opt-in on or off.
            LibraryPinsStore.dropPin(context, LibraryPin.keyOf(LibraryPinKind.PLAYLIST, PLAYLIST_ID))
            val prefs = context.dataStore.data.first()
            val database = EntryPointAccessors
                .fromApplication(context.applicationContext, AutoRecoEntryPoint::class.java)
                .database()
            val existing = database.getPlaylistById(PLAYLIST_ID)?.playlist
            // Row 1001: a list that already exists gets its Inicio pin now, not at the next daily rebuild.
            if (existing != null) AuraListHomePin.pinOnce(context, database, PLAYLIST_ID, PLAYLIST_NAME)
            val last = existing?.lastUpdateTime
            val stale = last == null || last.isBefore(LocalDateTime.now().minusHours(STALE_HOURS))
            // Row 994: an automatic kick, not the user's «Refrescar ahora»: Wi-Fi only with «Ahorro de datos» on.
            if (stale) catchUp(context, iad1tya.echo.music.utils.BackgroundNetwork.networkTypeFor(prefs[iad1tya.echo.music.constants.DataSaverEnabledKey] == true))
        }

        /** Row 994: marks the cold-start kick, so [iad1tya.echo.music.utils.BackgroundNetwork.follow] can move a waiting one. */
        const val CATCH_UP_TAG = "ai_reco_playlist_catch_up"

        /**
         * Row 994: the cold-start kick, on [networkType], under the same unique name as [runNow]: «Refrescar ahora» (REPLACE)
         * always takes over a kick waiting for Wi-Fi, and the kick (KEEP) never downgrades or restarts the user's run.
         */
        fun catchUp(context: Context, networkType: NetworkType, policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
            val request = OneTimeWorkRequestBuilder<AutoRecoPlaylistWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(networkType).build())
                .addTag(CATCH_UP_TAG)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME_NOW, policy, request)
        }
    }
}
