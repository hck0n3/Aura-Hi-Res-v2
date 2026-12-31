

package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.models.YTItem
import com.music.innertube.models.filterExplicit
import iad1tya.echo.music.dislike.withoutNotRecommended
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import com.music.innertube.models.filterVideoSongs
import com.music.innertube.models.filterYoutubeShorts
import com.music.innertube.pages.ExplorePage
import com.music.innertube.pages.HomePage
import com.music.innertube.utils.completed
import iad1tya.echo.music.constants.AccountNameKey
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.HideYoutubeShortsKey
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.constants.OnboardingArtistsDoneKey
import iad1tya.echo.music.constants.QuickPicks
import iad1tya.echo.music.constants.QuickPicksKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.LocalItem
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.db.entities.SpeedDialItem
import iad1tya.echo.music.extensions.filterVideoSongs
import iad1tya.echo.music.extensions.toEnum
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.GenreMix
import iad1tya.echo.music.models.SimilarRecommendation
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.utils.RelatedPageCache
import iad1tya.echo.music.utils.SyncUtils
import iad1tya.echo.music.utils.anySyncActive
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.filterToSubscribedArtists
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.utils.reportException
import iad1tya.echo.music.utils.subscribedArtistKeys
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlin.random.Random

data class DailyDiscoverItem(
    val seed: Song,
    val recommendation: YTItem,
    val relatedEndpoint: BrowseEndpoint?
)

/** One "Mix diario N" shelf: a single seed song and its taste-picked related recommendations. */
data class DailyMix(
    val seed: Song,
    val items: List<DailyDiscoverItem>
)

/** Row 1680: «Tus favoritas de [year]». */
data class YearFavorites(val year: Int, val songs: List<Song>)

/**
 * "Mix de la mañana / tarde / noche": bucket 0 = morning (5-11h), 1 = afternoon (12-18h), 2 = night. [byHour]: leaned on what
 * the user plays at those hours (row 1622, [iad1tya.echo.music.reco.TimeOfDayTaste]).
 */
data class TimeOfDayMix(
    val bucket: Int,
    val songs: List<Song>,
    val byHour: Boolean = false,
    /** The day of year it was built for: a restored mix leaned on the hour is kept only on that same day. */
    val day: Int = LocalDate.now().dayOfYear,
    /**
     * Row 1679: its day-of-week + part-of-day slot and what is known of its songs; null = the old title (too few plays in the slot).
     * The name is read from the songs a shelf shows ([iad1tya.echo.music.reco.DayMixName.named]).
     */
    val slot: iad1tya.echo.music.reco.DayMixName.Slot? = null,
)

/**
 * The signed-in home feed's shelves that Inicio draws under its own titles: the songs grid as the «Para ti» hero (already
 * resolved to [Song] rows so the hero card is the same), the listen-again shelf, the mixes shelf and up to two discover
 * shelves (without songs in the library or played in the last 48 h). [usedSections] are their indexes in `homePage.sections`.
 */
data class YtmHomeShelves(
    val forYou: List<Song>,
    val listenAgain: List<YTItem>,
    val mixes: List<YTItem>,
    val discover: List<List<YTItem>>,
    val usedSections: Set<Int>,
)

data class CommunityPlaylistItem(
    val playlist: PlaylistItem,
    val songs: List<SongItem>
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext val context: Context,
    val database: MusicDatabase,
    val syncUtils: SyncUtils,
    podcastRepository: iad1tya.echo.music.podcast.PodcastRepository,
    private val dislikeStore: iad1tya.echo.music.dislike.DislikeStore,
) : ViewModel() {
    /** Saved/pinned podcasts, surfaced on the home for quick access. */
    val pinnedPodcasts: StateFlow<List<iad1tya.echo.music.podcast.PodcastShow>> =
        podcastRepository.pinnedShows.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val isRefreshing = MutableStateFlow(false)
    val isLoading = MutableStateFlow(false)
    val isRandomizing = MutableStateFlow(false)
    /**
     * True once the user has at least one play event. Cold home (onboarding done, never played)
     * keeps taste shelves empty until the first listen — gate on history only, not license.
     */
    val hasPlayHistory = MutableStateFlow(true)

    /** Artist ids newly followed this session — pinned into similar-artist sampling. */
    @Volatile
    private var pinnedBookmarkArtistIds: Set<String> = emptySet()
    @Volatile
    private var previousBookmarkIds: Set<String> = emptySet()
    @Volatile
    private var bookmarkBaselineReady: Boolean = false

    /**
     * Seeds for YouTube next/related must be real video ids. Local content:// / file:// URIs
     * (and isLocal rows) fail silently and leave Home taste shelves empty.
     */
    private fun Song.isYouTubeSeedable(): Boolean {
        if (song.isLocal) return false
        val id = id
        if (id.isBlank()) return false
        if (id.startsWith("content:", ignoreCase = true)) return false
        if (id.startsWith("file:", ignoreCase = true)) return false
        if (id.startsWith("android.resource:", ignoreCase = true)) return false
        if (id.startsWith("http", ignoreCase = true)) return false
        return !id.contains('/')
    }

    private fun Album.isYouTubeSeedable(): Boolean {
        if (album.isLocal) return false
        val id = id
        if (id.isBlank()) return false
        if (id.startsWith("content:", ignoreCase = true)) return false
        if (id.startsWith("file:", ignoreCase = true)) return false
        return !id.contains('/')
    }

    private val quickPicksEnum = context.dataStore.data.map {
        it[QuickPicksKey].toEnum(QuickPicks.QUICK_PICKS)
    }.distinctUntilChanged()

    val quickPicks = MutableStateFlow<List<Song>?>(null)
    // "Mix diario N" (up to 3): the old single Daily Discover carousel split into one shelf per seed,
    // each keeping its own "Porque escuchas X" line. Same network calls (next+related per seed).
    val dailyMixes = MutableStateFlow<List<DailyMix>?>(null)
    // "Reproducido recientemente": strict chronological history (most recent listen first).
    val recentlyPlayed = MutableStateFlow<List<Song>?>(null)
    // «Lo más escuchado este mes» (owner 2026-12-02: no repeated shelves): the most-played songs of the last 30 days. It
    // replaces «Top diario» (all time) and «Canciones del momento» (7 days), which repeated each other and «Para ti».
    // Row 1673 (owner 2026-12-18, «Canciones en repetición»): this shelf is now «En repetición» — the songs the user repeats,
    // ranked by full listens, repeats, likes and how recent they are ([iad1tya.echo.music.reco.OnRepeat], [loadOnRepeat]), not by
    // the minutes summed. Computed once per Inicio load/refresh from the local history, no network, no polling.
    val monthTop = MutableStateFlow<List<Song>>(emptyList())
    // Row 1680 (owner 2026-12-18, «Cápsula del tiempo»): «Hace un año escuchabas» and «Tus favoritas de <año pasado>», from the local
    // history only, once per load ([loadTimeCapsule]); empty = hidden.
    val oneYearAgo = MutableStateFlow<List<Song>>(emptyList())
    val lastYearFavorites = MutableStateFlow<YearFavorites?>(null)
    // "Mix de la mañana/tarde/noche": taste pool reshuffled with a time-bucket-stable seed. No network.
    val timeOfDayMix = MutableStateFlow<TimeOfDayMix?>(null)
    val forgottenFavorites = MutableStateFlow<List<Song>?>(null)
    val keepListening = MutableStateFlow<List<LocalItem>?>(null)
    val similarRecommendations = MutableStateFlow<List<SimilarRecommendation>?>(null)
    val accountPlaylists = MutableStateFlow<List<PlaylistItem>?>(null)
    val homePage = MutableStateFlow<HomePage?>(null)
    /** NetworkState.epoch when the last feed load failed for lack of internet (a connectivity cause, never a timeout, off a VPN). */
    val feedLackedInternetEpoch = MutableStateFlow<Long?>(null)
    val explorePage = MutableStateFlow<ExplorePage?>(null)
    val communityPlaylists = MutableStateFlow<List<CommunityPlaylistItem>?>(null)
    // "Novedades de tus artistas": new releases from followed/most-played artists, surfaced from the
    // already-built weekly Release Radar store (windowed + deduped), rendered as an album shelf on Home.
    val newFromArtists = MutableStateFlow<List<AlbumItem>?>(null)
    // "Tu mix de [Género]": your own songs from your top genre (via on-device GenreCache), ranked by taste.
    val genreMix = MutableStateFlow<GenreMix?>(null)
    // Owner 2026-12-08 («que en inicio hayan videos musicales»): music videos of the artists the user plays and follows, for the
    // new Inicio ([iad1tya.echo.music.constants.AuraNewDesignKey]). Null = not loaded.
    val musicVideos = MutableStateFlow<List<SongItem>?>(null)
    // Whether a screen that draws «Videos musicales» is showing Inicio right now: set by the new Inicio itself with the UI's
    // own rule ([iad1tya.echo.music.ui.utils.rememberIsTvOrCar] — boxes without touch and «Tipo de aparato ▸ TV» included).
    // The TV's Inicio, which shares this view model, never sets it, so it never pays for the searches.
    private val musicVideosShelfShown = MutableStateFlow(false)
    // One load at a time, whichever asked (the network phase or the screen turning the shelf on).
    private val musicVideosLoading = java.util.concurrent.atomic.AtomicBoolean(false)
    // One try per Inicio load, found or not: an empty answer must not repeat the searches on every return to Inicio.
    private val musicVideosTried = java.util.concurrent.atomic.AtomicBoolean(false)
    // Row 1141: one «De la comunidad» load at a time, whichever asked (the network phase or the switch to «Todo»).
    private val communityLoading = java.util.concurrent.atomic.AtomicBoolean(false)
    private val loadRunning = MutableStateFlow(false)
    // Owner 2026-12-02: the signed-in home feed's shelves by role (see [planYtmHome]); null when signed out, in lean
    // mode or when the feed failed — Inicio then uses its own local shelves.
    val ytmShelves = MutableStateFlow<YtmHomeShelves?>(null)
    val selectedChip = MutableStateFlow<HomePage.Chip?>(null)
    private val previousHomePage = MutableStateFlow<HomePage?>(null)
    val isChipLoading = MutableStateFlow(false)
    val chipError = MutableStateFlow<String?>(null)

    // On-device taste model (see AffinityEngine). Rebuilt once per load/refresh and reused to RANK every
    // shelf by how much you'd actually like each candidate — instead of the old plain .shuffled().
    @Volatile
    private var tasteProfile: iad1tya.echo.music.reco.TasteProfile? = null
        set(value) {
            field = value
            if (value != null) iad1tya.echo.music.reco.TasteProfile.home = value // Row 2182
        }

    // Row 1677 (owner 2026-12-18, «Gusto según dónde escuchas»): the lean of the kind of output playing now, read with the taste.
    @Volatile
    private var routeBias: iad1tya.echo.music.reco.RouteTaste.Bias? = null

    /** Row 1677: at most [iad1tya.echo.music.reco.RouteTaste.HOME_WEIGHT] of a taste score; 0 with nothing learned on this output. */
    private fun routeTerm(artistName: String?, title: String?, album: String?): Double =
        routeBias?.let { it.lean(artistName, title, album) * iad1tya.echo.music.reco.RouteTaste.HOME_WEIGHT } ?: 0.0

    // Row 2162: what he is listening to now, in the map of his own sessions; read with the taste.
    @Volatile
    private var sequenceHere: iad1tya.echo.music.reco.SongMap.Here? = null

    private fun sequenceTerm(songId: String?, artistName: String?): Double = sequenceHere?.homeLift(songId, artistName) ?: 0.0

    // Owner 2026-12-02: the mixes and «Descubre» never offer what was played in the last 48 h.
    @Volatile
    private var played48hIds: Set<String> = emptySet()

    // Row 1674 (owner 2026-12-18, «Cansancio de canciones»): the songs resting now ([iad1tya.echo.music.reco.SongFatigue]),
    // read once per Inicio load ([refreshTiredSongs]); the suggestion shelves leave them out ([rested]).
    @Volatile
    private var tiredIds: Set<String> = emptySet()

    /** Event timestamps are local wall-clock time, so they are compared with the local now. */
    private fun played48hFrom(events: List<iad1tya.echo.music.db.entities.EventWithSong>): Set<String> {
        val since = java.time.LocalDateTime.now().minusHours(48)
        return events.asSequence().filter { it.event.timestamp.isAfter(since) }.mapTo(HashSet()) { it.event.songId }
    }

    /** Songs «Descubre» must not offer: played in the last 48 h, or already in the library (one bounded id lookup). */
    private suspend fun discoverExclusions(songIds: Collection<String>): Set<String> {
        val ids = songIds.distinct()
        if (ids.isEmpty()) return played48hIds
        val inLibrary = ids.chunked(900)
            .flatMap { runCatching { database.getSongsByIds(it) }.getOrDefault(emptyList()) }
            .filter { it.song.inLibrary != null }
            .mapTo(HashSet()) { it.id }
        return played48hIds + inLibrary
    }

    // When the feed shelves were last (re)loaded; 0 = not yet. Drives [reloadFeedIfStale].
    @Volatile
    private var feedLoadedAtMs = 0L

    @Volatile
    private var feedReloading = false

    /** Rebuild the taste profile from the latest listening history + dislikes. Cheap, fully on-device. */
    private suspend fun refreshTasteProfile() {
        val events = runCatching { database.recentEventsWithSong(3000).first() }.getOrDefault(emptyList())
        played48hIds = played48hFrom(events)
        val library = runCatching {
            database.librarySongsForTaste(iad1tya.echo.music.reco.AffinityEngine.MAX_LIBRARY).first()
        }.getOrDefault(emptyList())
        val followed = runCatching {
            database.artistsBookmarkedByCreateDateAsc().first().map { it.artist }
        }.getOrDefault(emptyList())
        val disliked = runCatching { dislikeStore.snapshot() }
            .getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
        runCatching {
            val genres = iad1tya.echo.music.reco.GenreCache.snapshot(context)
            val onboarding = iad1tya.echo.music.reco.OnboardingGenres.itunesGenres(context)
            // SECONDARY, opt-in ListenBrainz taste seed. Only when the switch is ON and a token is set, otherwise
            // emptyMap => zero change. Reads the daily worker's cache only (no network).
            val listenBrainz = if (
                context.dataStore.get(iad1tya.echo.music.constants.UseListenBrainzTasteKey, false) &&
                context.dataStore.get(iad1tya.echo.music.constants.ListenBrainzTokenKey, "").isNotBlank()
            ) iad1tya.echo.music.reco.ListenBrainzTasteSource.cached(context) else emptyMap()
            val quickSkips = runCatching { iad1tya.echo.music.reco.QuickSkipLog.read(context) }.getOrDefault(emptyList())
            val dislikedSongs = runCatching {
                disliked.songs.toList().chunked(900).flatMap { database.getSongsByIds(it) }
            }.getOrDefault(emptyList())
            val softLikes = runCatching { iad1tya.echo.music.reco.SoftLikeLog.read(context) }.getOrDefault(emptyList())
            // Row 1684: the artists pinned or forgotten in «Mi gusto».
            val tasteEdits = iad1tya.echo.music.reco.ArtistTasteEdits.read(context)
            // buildProfile is CPU-bound (genre/lane scans over events + library) — run it on Default (not the
            // IO dispatcher this is called on) to free IO threads, matching MusicService.tasteProfile().
            tasteProfile = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                iad1tya.echo.music.reco.AffinityEngine.buildProfile(events, disliked, artistGenres = genres, onboardingGenres = onboarding, librarySongs = library, followedArtists = followed, externalArtistWeights = listenBrainz, quickSkips = quickSkips, dislikedSongs = dislikedSongs, softLikes = softLikes, tasteEdits = tasteEdits).forHome()
            }
            routeBias = runCatching { iad1tya.echo.music.reco.RouteTaste.biasNow(context, genres) }.getOrNull()
        }
        sequenceHere = runCatching {
            iad1tya.echo.music.reco.SongMap.here(
                iad1tya.echo.music.reco.SongMap.current(context),
                events.sortedByDescending { it.event.timestamp }.take(50).map { it.song.id to it.song.artists.firstOrNull()?.name },
            )
        }.getOrNull()
        // Learn the real genres of your FOLLOWED artists too (not just played ones), so a followed artist's
        // genre affinity works even before you play them — WiFi only, same as the events enrichment below.
        if (followed.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    iad1tya.echo.music.reco.GenreCache.enrich(context, followed.map { it.name }, onlyWifi = true)
                }
            }
        }
        // Learn the real genres of your most-heard artists for next time — WiFi only (your choice).
        if (events.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    val names = events.asSequence().take(400)
                        .flatMap { it.song.artists.asSequence().map { a -> a.name } }.toList()
                    iad1tya.echo.music.reco.GenreCache.enrich(context, names, onlyWifi = true)
                }
            }
        }
        // Phase B #5 — learn the SONG-similarity graph of your most-recent liked songs (their YouTube-related
        // ids) so radio can prefer candidates co-related to MULTIPLE things you liked. WiFi only, best-effort,
        // bounded (~20), and only alongside the GenreCache enrich above — no new work on the playback path.
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                // The 50 most-recent liked songs = the graph's bounded anchor/keep set (enrich prunes anything
                // no longer here, so the graph can't grow forever). Each call fetches only a few uncached ones.
                val likedIds = database.likedSongs(
                    iad1tya.echo.music.constants.SongSortType.CREATE_DATE,
                    descending = true,
                ).first().take(50).map { it.id }
                if (likedIds.isNotEmpty()) {
                    iad1tya.echo.music.reco.SongGraphCache.enrich(context, likedIds, onlyWifi = true)
                }
            }
        }
    }

    private suspend fun List<Song>.withoutDisliked(): List<Song> {
        val disliked = runCatching { dislikeStore.snapshot() }.getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
        return filter { s ->
            !disliked.songDisliked(s.id, s.song.title, s.artists.firstOrNull()?.name) &&
                (s.song.albumId == null || s.song.albumId !in disliked.albums) &&
                s.artists.none { it.id in disliked.artists }
        }
    }

    /** Row 2140: only for what Home suggests, never for the user's own songs («Seguir escuchando», the forgotten favourites). */
    private fun List<Song>.withoutKnownAi(): List<Song> {
        val aiMusic = iad1tya.echo.music.reco.AiMusic.current()
        return filterNot { aiMusic.isAi(iad1tya.echo.music.reco.AiMusic.track(it)) }
    }

    /** Rank songs by taste, with a little jitter so refreshes vary instead of being identical. */
    private fun List<Song>.rankedByTaste(): List<Song> {
        val p = tasteProfile ?: return shuffled()
        val rnd = java.util.Random()
        // Precompute the key ONCE per item — rnd inside the comparator would be inconsistent between
        // comparisons and crash TimSort ("Comparison method violates its general contract").
        val scored = map {
            it to (p.score(it) - p.softPenalty(it.id, it.artists.map { a -> a.id }, it.artists.map { a -> a.name }) +
                routeTerm(it.artists.firstOrNull()?.name, it.title, it.song.albumName) +
                sequenceTerm(it.id, it.artists.firstOrNull()?.name) + rnd.nextDouble() * 0.08)
        }.sortedByDescending { it.second }
        // Diversity re-rank (MMR-lite): keep taste order but greedily spread artists so a shelf doesn't tunnel
        // into a single artist/genre (filter-bubble). Each already-placed artist adds a penalty to its next
        // song. O(n^2) — only worth it for shelf-sized lists; large lists keep the plain taste sort.
        if (scored.size !in 2..120) return scored.map { it.first }
        val diversityPenalty = 0.4
        val artistSeen = HashMap<String, Int>()
        val remaining = scored.toMutableList()
        val out = ArrayList<Song>(scored.size)
        while (remaining.isNotEmpty()) {
            var bestIdx = 0
            var bestAdj = Double.NEGATIVE_INFINITY
            for (i in remaining.indices) {
                val (song, base) = remaining[i]
                val key = song.artists.firstOrNull()?.id ?: ""
                // Don't penalize artist-less songs (empty id) against each other — they aren't the same artist.
                val adj = if (key.isEmpty()) base else base - (artistSeen[key] ?: 0) * diversityPenalty
                if (adj > bestAdj) { bestAdj = adj; bestIdx = i }
            }
            val chosen = remaining.removeAt(bestIdx)
            out.add(chosen.first)
            val k = chosen.first.artists.firstOrNull()?.id ?: ""
            if (k.isNotEmpty()) artistSeen[k] = (artistSeen[k] ?: 0) + 1
        }
        return out
    }

    private fun tasteScoreYt(item: com.music.innertube.models.YTItem): Double {
        val p = tasteProfile ?: return 0.0
        return when (item) {
            is com.music.innertube.models.SongItem -> p.scoreNames(item.artists.map { it.name }, item.title) -
                p.softPenalty(item.id, item.artists.map { it.id }, item.artists.map { it.name }) +
                routeTerm(item.artists.firstOrNull()?.name, item.title, item.album?.name) +
                sequenceTerm(item.id, item.artists.firstOrNull()?.name)
            is com.music.innertube.models.AlbumItem -> p.scoreNames(item.artists?.map { it.name } ?: emptyList(), item.title) -
                p.softPenalty(null, item.artists?.map { it.id } ?: emptyList(), item.artists?.map { it.name } ?: emptyList()) +
                routeTerm(item.artists?.firstOrNull()?.name, null, item.title) +
                sequenceTerm(null, item.artists?.firstOrNull()?.name)
            else -> 0.0
        }
    }

    /** Order a YouTube item list by taste (songs/albums scored; artists/playlists neutral) with a little
     *  jitter — replaces the old plain .shuffled() so the best-fit songs/albums surface first in each row. */
    private fun List<com.music.innertube.models.YTItem>.rankedByTasteYt(): List<com.music.innertube.models.YTItem> {
        if (tasteProfile == null) return shuffled()
        val rnd = java.util.Random()
        return map { it to (tasteScoreYt(it) + rnd.nextDouble() * 0.08) }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    val allLocalItems = MutableStateFlow<List<LocalItem>>(emptyList())
    val allYtItems = MutableStateFlow<List<YTItem>>(emptyList())

    /**
     * Playlists the user pinned to Home ("Fijar playlist al inicio").
     *
     * Previously this shelf was a song "speed dial" that DROPPED pinned playlists
     * (`as? SongItem`) and back-filled from Keep Listening / Quick Picks — so pinning a
     * playlist never appeared. The Home slot now shows exactly the playlists the user pinned,
     * in pin order, matching the playlist widget which already reads the same table.
     */
    val speedDialItems: StateFlow<List<YTItem>> =
        database.speedDialDao.getAll()
            .map { pinned ->
                pinned
                    .asSequence()
                    .filter { it.type == "PLAYLIST" || it.type == "LOCAL_PLAYLIST" || it.type == "EXTERNAL_LIST" }
                    .sortedBy { it.createDate }
                    .map { item ->
                        ArtistLists.parseKey(item.id)?.takeIf { item.type == "EXTERNAL_LIST" }?.let { ArtistLists.tile(it, item.title, null, item.thumbnailUrl) }
                            ?: PlaylistItem(
                            id = item.id,
                            title = item.title,
                            author = item.subtitle?.let { Artist(name = it, id = null) },
                            songCountText = null,
                            thumbnail = item.thumbnailUrl,
                            playEndpoint = null,
                            shuffleEndpoint = null,
                            radioEndpoint = null,
                        )
                    }
                    .toList()
            }
            .withoutNotRecommended { hides(it) }
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // Cross-shelf dedupe lives in Inicio itself now (owner 2026-12-02: one «already shown» set for the whole screen, see
    // AuraHomeShown); the per-pair filters that brought the duplicates back with `ifEmpty` are gone.

    // ---- "Recomendado para ti (IA)" ------------------------------------------------------------
    // The ONE persistent AI-recommendations playlist (fixed id), rebuilt daily by the opt-in
    // AutoRecoPlaylistWorker. Reactive DB flows only — zero network from the Home path; the section
    // simply doesn't exist until the worker has produced a non-empty playlist.

    /** Its songs in playlist order (the DAO query already sorts by position). */
    val aiRecommendedSongs: StateFlow<List<Song>?> =
        database.playlistSongs(iad1tya.echo.music.reco.AutoRecoPlaylistWorker.PLAYLIST_ID)
            .map { playlistSongs -> playlistSongs.map { it.song } }
            .withoutNotRecommended { hides(it) }
            .stateIn(viewModelScope, SharingStarted.Lazily, null)

    // «Descubrimiento semanal» (WeeklyDiscoveryWorker): the same shape — DB flows only, no network from Inicio.
    val weeklyDiscoveryPlaylist: StateFlow<Playlist?> =
        database.playlist(iad1tya.echo.music.reco.WeeklyDiscoveryWorker.PLAYLIST_ID)
            .stateIn(viewModelScope, SharingStarted.Lazily, null)

    val weeklyDiscoverySongs: StateFlow<List<Song>?> =
        database.playlistSongs(iad1tya.echo.music.reco.WeeklyDiscoveryWorker.PLAYLIST_ID)
            .map { playlistSongs -> playlistSongs.map { it.song } }
            .withoutNotRecommended { hides(it) }
            .stateIn(viewModelScope, SharingStarted.Lazily, null)

    suspend fun getRandomItem(): YTItem? {
        try {
            isRandomizing.value = true
            
            kotlinx.coroutines.delay(1000)

            val userSongs = mutableListOf<YTItem>()
            val otherSources = mutableListOf<YTItem>()

            quickPicks.value?.let { songs ->
                userSongs.addAll(songs.map { song ->
                    SongItem(
                        id = song.id,
                        title = song.title,
                        artists = song.artists.map { Artist(name = it.name, id = it.id) },
                        thumbnail = song.thumbnailUrl ?: "",
                        explicit = false
                    )
                })
            }

            keepListening.value?.let { items ->
                items.forEach { item ->
                    when (item) {
                        is Song -> userSongs.add(SongItem(
                            id = item.id,
                            title = item.title,
                            artists = item.artists.map { Artist(name = it.name, id = it.id) },
                            thumbnail = item.thumbnailUrl ?: "",
                            explicit = false
                        ))
                        is Album -> otherSources.add(AlbumItem(
                            browseId = item.id,
                            playlistId = item.album.playlistId ?: "",
                            title = item.title,
                            artists = item.artists.map { Artist(name = it.name, id = it.id) },
                            year = item.album.year,
                            thumbnail = item.thumbnailUrl ?: ""
                        ))
                        else -> {}
                    }
                }
            }

            otherSources.addAll(allYtItems.value)

            
            val item = if (userSongs.isNotEmpty() && (otherSources.isEmpty() || Random.nextFloat() < 0.8f)) {
                userSongs.distinctBy { it.id }.shuffled().firstOrNull()
            } else {
                otherSources.distinctBy { it.id }.shuffled().firstOrNull()
            } ?: userSongs.firstOrNull() ?: otherSources.firstOrNull()

            return item
        } finally {
            isRandomizing.value = false
        }
    }

    // ── «Aleatorio» tile of the quick access: «Mezcla de tu gusto» ────────────────────────────────────────────────────
    // Owner 2026-10-20: *«lo vuelvo a tocar y repite el contenido… no sé cómo estará funcionando bien el gusto mío ahí…
    // no me gusta que salga nada repetido»*. [getRandomItem] (kept as the fallback) picks ONE song of the ~20 «Para ti»
    // picks and starts its radio: tiny fixed pool, no taste weighting, no memory. This builds a real queue instead; the
    // rules live in [iad1tya.echo.music.reco.TasteMixPlanner].

    /** Songs in the last mix this tile built (0 = none yet this session). Drives the tile's honest subtitle. */
    val tasteMixCount = MutableStateFlow(0)

    /** The library was too small for a mix, so the tile fell back to «one random song + its radio». */
    val tasteMixFallback = MutableStateFlow(false)

    /** A mix ready to play. [ids] are committed to the no-repeat memory by [commitTasteMix] once it is playing. */
    class TasteMix(
        val queue: iad1tya.echo.music.playback.queues.ListQueue,
        val ids: List<String>,
        val cycleReset: Boolean,
    )

    private suspend fun <T> readOr(default: T, block: suspend () -> T): T =
        try {
            block()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            default
        }

    /**
     * Builds the queue for one tap of the tile, or null when the library is too small to mix (the caller falls back to
     * [getRandomItem]). Read-only apart from wiping the memory on an exhausted lap. Bounded: one library read (the same
     * bounded query the taste model uses), 150 most played songs and one small memory table, all on IO; the planning
     * itself is CPU work on Default. No network, nothing is logged.
     */
    suspend fun buildTasteMix(currentSongId: String?): TasteMix? {
        isRandomizing.value = true
        try {
            val ctx = iad1tya.echo.music.playback.ShuffleContexts.TASTE_MIX
            val pool = kotlinx.coroutines.withContext(Dispatchers.IO) {
                val hideVideos = context.dataStore.get(HideVideoSongsKey, false)
                val library = readOr(emptyList<Song>()) {
                    database.librarySongsForTaste(iad1tya.echo.music.reco.AffinityEngine.MAX_LIBRARY).first()
                }
                val mostPlayed = readOr(emptyList<Song>()) { database.mostPlayedSongs(0L, limit = 150).first() }
                val disliked = readOr(iad1tya.echo.music.dislike.DislikeStore.Disliked()) { dislikeStore.snapshot() }
                val heardRows = readOr(emptyList<iad1tya.echo.music.db.entities.EnhancedPlayedAt>()) {
                    database.playedAtForContext(ctx)
                }
                Triple(
                    (library + mostPlayed).distinctBy { it.id }.filter { s ->
                        s.id != currentSongId &&
                            !(hideVideos && s.song.isVideo) &&
                            !disliked.songDisliked(s.id, s.song.title, s.artists.firstOrNull()?.name) &&
                            (s.song.albumId == null || s.song.albumId !in disliked.albums) &&
                            s.artists.none { it.id in disliked.artists }
                    },
                    heardRows,
                    disliked,
                )
            }
            val (songs, heardRows, _) = pool
            if (songs.size < MIN_TASTE_MIX_POOL) return fallToRandom()

            val profile = tasteProfile
            val byId = HashMap<String, Song>(songs.size)
            val candidates = songs.map { s ->
                byId[s.id] = s
                iad1tya.echo.music.reco.TasteMixPlanner.Candidate(
                    id = s.id,
                    title = s.song.title,
                    artist = s.artists.firstOrNull()?.name,
                    // No profile yet (cold start): likes still count, everything else is neutral.
                    affinity = profile?.score(s) ?: if (s.song.liked) 0.35 else 0.0,
                    liked = s.song.liked,
                    playTimeMs = s.song.totalPlayTime,
                )
            }
            val memory = HashMap<String, Long>()
            heardRows.forEach { memory[it.songId] = it.playedAt }
            iad1tya.echo.music.reco.TasteMixSession.snapshot().forEach { (id, at) -> memory.merge(id, at) { a, b -> maxOf(a, b) } }

            val plan = kotlinx.coroutines.withContext(Dispatchers.Default) {
                iad1tya.echo.music.reco.TasteMixPlanner.plan(candidates, memory)
            }
            if (plan.picks.size < MIN_TASTE_MIX_POOL) return fallToRandom()
            if (plan.cycleReset) {
                // Every song was heard: a clear new lap (the least recently heard come back first, see the planner).
                kotlinx.coroutines.withContext(Dispatchers.IO) { database.clearEnhancedContext(ctx) }
                iad1tya.echo.music.reco.TasteMixSession.clear()
            }
            val picked = plan.picks.mapNotNull { byId[it.id] }
            val queue = iad1tya.echo.music.playback.queues.ListQueue(
                title = context.getString(iad1tya.echo.music.R.string.home_quick_surprise_hint),
                items = picked.map { it.toMediaItem() },
                contextId = ctx,
            )
            return TasteMix(queue, picked.map { it.id }, plan.cycleReset)
        } finally {
            isRandomizing.value = false
        }
    }

    private fun fallToRandom(): TasteMix? {
        tasteMixCount.value = 0
        tasteMixFallback.value = true
        return null
    }

    /** Call right after the mix started playing: what it served must not come back on the next tap. */
    fun commitTasteMix(mix: TasteMix) {
        iad1tya.echo.music.reco.TasteMixSession.remember(mix.ids, System.currentTimeMillis())
        tasteMixCount.value = mix.ids.size
        tasteMixFallback.value = false
    }

    val accountName = MutableStateFlow("Guest")
    val accountImageUrl = MutableStateFlow<String?>(null)

    fun togglePin(item: YTItem) {
        viewModelScope.launch(Dispatchers.IO) {
            // Home pins are playlists only — songs/albums/artists are ignored.
            if (item !is PlaylistItem) return@launch
            val speedDialItem = SpeedDialItem.fromYTItem(item)
            val isPinned = database.speedDialDao.isPinned(speedDialItem.id).first()
            if (isPinned) {
                database.speedDialDao.delete(speedDialItem.id)
            } else {
                database.speedDialDao.insert(speedDialItem)
            }
        }
    }

    /**
     * Pinned playlists (Speed Dial + the playlist widget, which observes the same table) snapshot a
     * SINGLE thumbnailUrl at pin time and never refresh it — a playlist pinned while empty, or whose
     * cover later changed or died, keeps a stale/blank tile forever. On every Home load, re-align
     * each pinned playlist's stored URL with the playlist's LIVE cover from the DB (custom cover >
     * first song cover). DB-only, no network; REPLACE insert keeps id/createDate so tile order never
     * moves. Pins of online playlists that were never saved locally have no DB row to read — their
     * URL can only rot with YouTube; refreshing those would need a network fetch (deliberately
     * skipped here, the mosaic fallback in PlaylistThumbnail covers the Library surfaces).
     */
    private fun refreshSpeedDialThumbnails() {
        viewModelScope.launch(Dispatchers.IO) {
            // Row 1652: only in the instance a screen draws (see [shelvesShown]), not in the activity's avatar-only one.
            quickPicks.subscriptionCount.first { it > 0 }
            runCatching {
                database.speedDialDao.getAll().first()
                    .filter { it.type == "PLAYLIST" || it.type == "LOCAL_PLAYLIST" }
                    .forEach { item ->
                        val live = database.playlist(item.id).first()
                            ?: database.playlistByBrowseId(item.id).first()
                            ?: return@forEach
                        // Null fresh cover (empty playlist, no songs yet) keeps the stored URL: a
                        // possibly-alive snapshot beats wiping the tile.
                        val freshUrl = live.thumbnails.firstOrNull() ?: return@forEach
                        if (freshUrl != item.thumbnailUrl) {
                            database.speedDialDao.insert(item.copy(thumbnailUrl = freshUrl))
                        }
                    }
            }.onFailure { reportException(it) }
        }
    }
    
    private var lastProcessedCookie: String? = null
    
    private var isProcessingAccountData = false

    /**
     * "Mix diario 1..3" — the old single Daily Discover carousel split into up to 3 per-seed mixes.
     * Same network shape as before (one next+related fetch per seed, now 3 seeds instead of 5); each
     * mix takes its seed's top taste-ranked related songs instead of collapsing every seed into one row.
     */
    private suspend fun getDailyMixes() {
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
        val likedSongs = database.likedSongsByCreateDateAsc().first()
        // Cold-start: a heavy listener who never taps "like" would otherwise get EMPTY daily mixes.
        // Fall back to their most-played songs (all-time) as seeds so discovery still works from real habits.
        val seedPool = likedSongs.ifEmpty {
            runCatching { database.mostPlayedSongs(0L, limit = 20).first() }.getOrDefault(emptyList())
        }.filter { it.isYouTubeSeedable() }
        if (seedPool.isEmpty()) return

        // One seed per main artist and the same seeds all day (RecoTasteSeeds.dailyMixSeeds): ranked here without the jitter
        // of rankedByTaste, which changed them on every load and could give three mixes of one artist.
        val daySeed = LocalDate.now().toEpochDay()
        val profile = tasteProfile
        val seedOrder = seedPool.distinctBy { it.id }.let { pool ->
            if (profile == null) {
                pool.shuffled(Random(daySeed))
            } else {
                pool.map { it to (profile.score(it) - profile.softPenalty(it.id, it.artists.map { a -> a.id }, it.artists.map { a -> a.name })) }
                    .sortedByDescending { it.second }
                    .map { it.first }
            }
        }
        val seeds = iad1tya.echo.music.reco.RecoTasteSeeds.dailyMixSeeds(
            seedOrder, daySeed, idOf = { it.id }, artistOf = { it.artists.firstOrNull()?.id },
        )
        // Row 1205 (review 1): since the Related tab is found again these mixes are filled for the first time, so they drop
        // «No me gusta» like every other related shelf of Inicio (explicit content is never hidden, row 486).
        val dislikedNow = runCatching { dislikeStore.snapshot() }.getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())

        val mixes = java.util.Collections.synchronizedList(mutableListOf<DailyMix>())
        // Row 1412: each mix keeps its seed's sub-genre, language and faith (SuggestionFit.seedProfile, stored knowledge only).
        // Row 1433 (review of row 1431): a seed nothing is known about keeps the language(s) and faith of the user's taste, as in
        // «Para ti» (SuggestionFit.seedOrTaste). Knowledge and taste are read once and shared with «Para ti» (row 1434).
        val fitBase = homeFitBase()
        val fitTaste = homeTaste(fitBase)

        kotlinx.coroutines.coroutineScope {
            seeds.map { seed ->
                launch(Dispatchers.IO) {
                    // Row 1205 (review 1): one read per seed and session, under the shared cap of RelatedPageCache.
                    val answer = RelatedPageCache.related(seed.id)
                    val endpoint = answer?.endpoint
                    if (endpoint != null) {
                        answer?.page?.let { page ->
                            val seedFit = iad1tya.echo.music.reco.SuggestionFit.seedOrTaste(
                                iad1tya.echo.music.reco.SuggestionFit.seedProfile(QuickPicksFit.entryOf(seed), fitBase.genres, fitBase.knowledge),
                                fitTaste,
                            )
                            val recommendations = page.songs.filterDisliked(dislikedNow).filterIsInstance<SongItem>()
                                .filter { item -> !(hideVideoSongs && item.isVideoSong) }
                                .rested("dailyMix") { it.id }
                            val fitting = recommendations
                                .filter { item ->
                                    iad1tya.echo.music.reco.SuggestionFit.fits(
                                        seedFit,
                                        iad1tya.echo.music.reco.SuggestionFit.Entry(item.title, item.artists.map { it.name }, item.album?.name),
                                    )
                                }

                            // Keep the related songs that best fit your taste (with a little jitter for
                            // variety). Precompute the key once per item (rnd inside the comparator
                            // would crash TimSort).
                            val rndPick = java.util.Random()
                            fun pick(from: List<SongItem>, fresh: Boolean = true) = from
                                .filter { it.id != seed.id && (!fresh || it.id !in played48hIds) }
                                .distinctBy { it.id }
                                .map { it to (tasteScoreYt(it) + rndPick.nextDouble() * 0.15) }
                                .sortedByDescending { it.second }
                                .take(5)
                                .map { DailyDiscoverItem(seed = seed, recommendation = it.first, relatedEndpoint = endpoint) }
                            // Row 1431: the filter never takes a mix away — nothing of the seed's profile left = its related as they came.
                            // Row 1435: when only the «played in the last 48 h» rule empties it, the fitting songs come back first.
                            val picks = pick(fitting).ifEmpty { pick(fitting, fresh = false) }.ifEmpty { pick(recommendations) }

                            if (picks.isNotEmpty()) {
                                mixes.add(DailyMix(seed = seed, items = picks))
                            }
                        }
                    }
                }
            }.forEach { it.join() }
        }

        // Keep the taste-ranked seed order, and dedup ACROSS mixes so the same recommendation never
        // shows in two "Mix diario" shelves. Never wipe a populated shelf on a transient empty result.
        val seen = HashSet<String>()
        val ordered = seeds
            .mapNotNull { s -> mixes.firstOrNull { it.seed.id == s.id } }
            .mapNotNull { mix ->
                val items = mix.items.filter { seen.add(it.recommendation.id) }
                if (items.isEmpty()) null else mix.copy(items = items)
            }
        if (ordered.isNotEmpty() || dailyMixes.value == null) dailyMixes.value = ordered
    }

    private suspend fun getQuickPicks() {
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
        when (quickPicksEnum.first()) {
            QuickPicks.QUICK_PICKS -> {
                // Row 1205 (review 1): «No me gusta» is dropped here too, as in «forgotten» below; the related songs of the user's
                // plays fill this pool for the first time since the Related tab is found again.
                val relatedSongs = database.quickPicks().first().filterVideoSongs(hideVideoSongs).withoutDisliked()
                    .rested("quickPicks") { it.id }.withoutKnownAi()
                iad1tya.echo.music.reco.AiMusic.prefetch(context, relatedSongs.map { iad1tya.echo.music.reco.AiMusic.track(it) })
                val forgottenAll = database.forgottenFavorites().first().filterVideoSongs(hideVideoSongs).withoutDisliked()
                    .rested("quickPicksForgotten") { it.id }
                val daySeed = LocalDate.now().toEpochDay()
                // Row 1434 (review of row 1431): on a first load the shelf is painted from the local lists before the fit is read, so
                // «Para ti» never waits on it; a shelf already shown stays until the judged one below replaces it.
                if (quickPicks.value == null) {
                    val firstPool = (relatedSongs + forgottenAll.take(8)).distinctBy { it.id }.rankedByTaste().take(48)
                    quickPicks.value = if (firstPool.size <= 20) firstPool else firstPool.shuffled(Random(daySeed)).take(20)
                }
                // Row 1431 (review of row 1412): the local pool (YouTube's related songs of the user's plays, related_song_map) keeps
                // the profile of the seed each song came from, else the user's taste. Off the main thread, stored knowledge only.
                // Never blanks the shelf: an empty result falls back to the lists as they came.
                val fit = quickPicksFit(relatedSongs.map { it.id })
                val (relatedKept, forgotten) = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    val related = relatedSongs.filter { fit.keeps(it) }
                    // Row 1432: the forgotten favourites are the user's own past taste — judged only by the faith, when the taste is
                    // clearly one way; never by the styles or languages they play now.
                    val old = forgottenAll.filter { fit.keepsFaith(it) }.take(8)
                    // Row 1437: never thin — below QUICK_PICKS_MIN, the songs only their language held out come back, in their order.
                    val keptIds = related.mapTo(HashSet()) { it.id }
                    val short = QUICK_PICKS_MIN - (related.size + old.size)
                    if (short > 0) {
                        relatedSongs.asSequence().filter { it.id !in keptIds && fit.keepsWithoutLanguage(it) }.take(short)
                            .forEach { keptIds += it.id }
                    }
                    val relatedFull = relatedSongs.filter { it.id in keptIds }
                    if (relatedFull.isEmpty() && old.isEmpty()) relatedSongs to forgottenAll.take(8) else relatedFull to old
                }
                val heldOut = relatedSongs.mapTo(HashSet()) { it.id }.apply { removeAll(relatedKept.map { it.id }.toSet()) }

                // Paint quick picks from LOCAL data immediately so the home appears fast — don't block the
                // first paint on a YouTube "related" network call. Guard against blanking a populated
                // shelf on a transient empty read (the "home went empty" bug); empty only on first load.
                // Day-stable rotate over a wider taste pool so "Para ti" changes across days even when
                // the underlying history barely moved (was: same ranked top-20 for days/weeks).
                val localPool = (relatedKept + forgotten).distinctBy { it.id }.rankedByTaste().take(48)
                val localQuick = if (localPool.size <= 20) {
                    localPool
                } else {
                    localPool.shuffled(Random(daySeed)).take(20)
                }
                if (localQuick.isNotEmpty() || quickPicks.value == null) quickPicks.value = localQuick

                // Enrich with YouTube related songs. IMPORTANT: persist + resolve SongItems — previously
                // we only kept related ids that were ALREADY in the local DB, so the enrich path was a
                // silent no-op for discovery and "Para ti" froze on the same local top forever.
                val recentSong = database.lastEvent().first()?.song
                val recentYtFallback = if (recentSong?.isYouTubeSeedable() == true) {
                    recentSong
                } else {
                    // Last play may be local — walk recent events for a YouTube-seedable id.
                    runCatching {
                        database.recentEventsWithSong(200).first()
                            .asSequence()
                            .map { it.song }
                            .firstOrNull { it.isYouTubeSeedable() }
                    }.getOrNull()
                }
                val seedCandidates = (
                    listOfNotNull(recentYtFallback) + relatedKept.take(12) + forgotten
                    ).filter { it.isYouTubeSeedable() }
                    .distinctBy { it.id }
                if (seedCandidates.isNotEmpty()) {
                    viewModelScope.launch(Dispatchers.IO) {
                        val seeds = seedCandidates.shuffled(Random(daySeed)).take(3)
                        val ytSimilarSongs = ArrayList<Song>(24)
                        val seen = HashSet<String>()
                        // Row 1412 (owner 2026-12-16: «todas las funciones que tengan que ver con música actúen inteligente así
                        // mismo»): a seed's related songs keep that seed's sub-genre, language and faith (SuggestionFit.seedProfile,
                        // stored knowledge only, no network).
                        for (seed in seeds) {
                            // Row 1205 (review 1): one read per seed and session, under the shared cap of RelatedPageCache.
                            val page = RelatedPageCache.related(seed.id)?.page ?: continue
                            // Row 1431: an unknown seed keeps only the language(s) and faith of the user's taste.
                            val seedFit = fit.seedFit(seed)
                            for (ytSong in page.songs.take(10)) {
                                if (!seen.add(ytSong.id)) continue
                                if (!iad1tya.echo.music.reco.SuggestionFit.fits(
                                        seedFit,
                                        iad1tya.echo.music.reco.SuggestionFit.Entry(ytSong.title, ytSong.artists.map { it.name }, ytSong.album?.name),
                                    )
                                ) continue
                                if (hideExplicit && ytSong.explicit) continue
                                if (hideVideoSongs && ytSong.isVideoSong) continue
                                // IGNORE-on-conflict insert: never clobbers liked/library flags.
                                runCatching { database.insert(ytSong.toMediaMetadata()) }
                                val resolved = database.song(ytSong.id).first() ?: continue
                                if (hideVideoSongs && resolved.song.isVideo) continue
                                ytSimilarSongs += resolved
                                if (ytSimilarSongs.size >= 18) break
                            }
                            if (ytSimilarSongs.size >= 18) break
                        }
                        // Row 2140: asked before they are offered; the local list asked about above is read again too.
                        iad1tya.echo.music.reco.AiMusic.learn(context, ytSimilarSongs.map { iad1tya.echo.music.reco.AiMusic.track(it) })
                        ytSimilarSongs.retainAll(ytSimilarSongs.withoutKnownAi().toSet())
                        heldOut += relatedSongs.map { it.id } - relatedSongs.withoutKnownAi().map { it.id }.toSet()
                        val ytSimilar = ytSimilarSongs.withoutDisliked().rested("quickPicksSimilar") { it.id }
                        if (ytSimilar.isEmpty()) return@launch
                        val combinedPool = (relatedSongs + forgotten + ytSimilar)
                            .filter { it.id !in heldOut }
                            .distinctBy { it.id }.rankedByTaste().take(48)
                        val combined = if (combinedPool.size <= 20) {
                            combinedPool
                        } else {
                            combinedPool.shuffled(Random(daySeed * 31L + 17L)).take(20)
                        }
                        if (combined.isNotEmpty()) quickPicks.value = combined
                    }
                }
            }
            QuickPicks.LAST_LISTEN -> {
                val song = database.lastEvent().first()?.song
                if (song != null && database.hasRelatedSongs(song.id)) {
                    val daySeed = LocalDate.now().toEpochDay()
                    val related = database.getRelatedSongs(song.id).first()
                        .filterVideoSongs(hideVideoSongs)
                        .withoutDisliked()
                        .rested("quickPicksLastListen") { it.id }
                        .shuffled(Random(daySeed))
                        .withoutKnownAi()
                    // Row 1431: the last song's related keep that song's profile (else the taste's language and faith); never blank.
                    // Row 1434: the taste is read only when the last song says nothing itself.
                    val fitBase = homeFitBase()
                    val fitted = kotlinx.coroutines.withContext(Dispatchers.IO) {
                        val own = iad1tya.echo.music.reco.SuggestionFit.seedProfile(QuickPicksFit.entryOf(song), fitBase.genres, fitBase.knowledge)
                        val seedFit = if (own.active) own else iad1tya.echo.music.reco.SuggestionFit.seedOrTaste(own, homeTaste(fitBase))
                        val kept = related.filter { iad1tya.echo.music.reco.SuggestionFit.fits(seedFit, QuickPicksFit.entryOf(it)) }
                        // Row 1437: never thin — below QUICK_PICKS_MIN, what only its language held out comes back, in its order.
                        if (kept.size >= QUICK_PICKS_MIN) {
                            kept
                        } else {
                            val keptIds = kept.mapTo(HashSet()) { it.id }
                            val withoutLanguage = iad1tya.echo.music.reco.SuggestionFit.withoutLanguage(seedFit)
                            related.asSequence()
                                .filter { it.id !in keptIds && iad1tya.echo.music.reco.SuggestionFit.fits(withoutLanguage, QuickPicksFit.entryOf(it)) }
                                .take(QUICK_PICKS_MIN - kept.size)
                                .forEach { keptIds += it.id }
                            related.filter { it.id in keptIds }
                        }
                    }
                    quickPicks.value = fitted.ifEmpty { related }.take(20)
                }
            }
        }
    }

    /**
     * Row 1431 (review of row 1412): how «Para ti» judges a song — by the profile of the user's song(s) it is related to
     * ([iad1tya.echo.music.reco.SuggestionFit.seedOrTaste]: the seed's own, else only the language(s) and faith of the taste), or by
     * the taste ([taste]: what the user played this month and of all time, every style and language they really play) when no
     * seed is known. Unknown is never held against a song.
     */
    private class QuickPicksFit(
        val taste: iad1tya.echo.music.reco.SuggestionFit.Profile,
        private val genres: Map<String, String>,
        private val knowledge: iad1tya.echo.music.reco.SuggestionFit.Knowledge,
        private val seedsOf: Map<String, List<Song>>,
    ) {
        private val bySeed = java.util.concurrent.ConcurrentHashMap<String, iad1tya.echo.music.reco.SuggestionFit.Profile>()

        fun seedFit(seed: Song): iad1tya.echo.music.reco.SuggestionFit.Profile = bySeed.getOrPut(seed.id) {
            iad1tya.echo.music.reco.SuggestionFit.seedOrTaste(
                iad1tya.echo.music.reco.SuggestionFit.seedProfile(entryOf(seed), genres, knowledge),
                taste,
            )
        }

        fun keepsTaste(song: Song): Boolean = iad1tya.echo.music.reco.SuggestionFit.fits(taste, entryOf(song))

        /** Row 1432: the user's own forgotten favourites — only a clear faith of the taste judges them. */
        private val tasteFaith by lazy { iad1tya.echo.music.reco.SuggestionFit.faithOnly(taste) }

        fun keepsFaith(song: Song): Boolean = iad1tya.echo.music.reco.SuggestionFit.fits(tasteFaith, entryOf(song))

        /** Row 1437: [keeps] without the language — what a shelf below [QUICK_PICKS_MIN] takes back. */
        fun keepsWithoutLanguage(song: Song): Boolean {
            val entry = entryOf(song)
            val seeds = seedsOf[song.id].orEmpty()
            if (seeds.isEmpty()) return iad1tya.echo.music.reco.SuggestionFit.fits(iad1tya.echo.music.reco.SuggestionFit.withoutLanguage(taste), entry)
            return seeds.any { iad1tya.echo.music.reco.SuggestionFit.fits(iad1tya.echo.music.reco.SuggestionFit.withoutLanguage(seedFit(it)), entry) }
        }

        fun keeps(song: Song): Boolean {
            val seeds = seedsOf[song.id].orEmpty()
            if (seeds.isEmpty()) return keepsTaste(song)
            val entry = entryOf(song)
            return seeds.any { iad1tya.echo.music.reco.SuggestionFit.fits(seedFit(it), entry) }
        }

        companion object {
            fun entryOf(song: Song) =
                iad1tya.echo.music.reco.SuggestionFit.Entry(song.song.title, song.artists.map { it.name }, song.album?.title)
        }
    }

    /** Row 1431 — everything [QuickPicksFit] needs, read once on IO: stored knowledge, the taste and the seeds of [relatedIds]. */
    private suspend fun quickPicksFit(relatedIds: List<String>): QuickPicksFit = kotlinx.coroutines.withContext(Dispatchers.IO) {
        // Row 1434: knowledge and taste shared with «Mix diario» and kept for HOME_FIT_TTL_MS.
        val base = homeFitBase()
        val taste = homeTaste(base)
        val maps = relatedIds.distinct().chunked(500).flatMap { ids ->
            runCatching { database.relatedSeedMaps(ids) }.getOrDefault(emptyList())
        }
        // Row 1434: only the QUICK_PICKS_SEED_CAP seeds most of the pool came from are read (the pool is the related songs of about 20
        // of the user's songs, DatabaseDao.quickPicks); a song none of them is read for is judged by the taste.
        val seedIds = maps.groupingBy { it.songId }.eachCount().entries
            .sortedByDescending { it.value }.take(QUICK_PICKS_SEED_CAP).map { it.key }
        val seeds = seedIds.chunked(500).flatMap { ids ->
            runCatching { database.getSongsByIds(ids) }.getOrDefault(emptyList())
        }.associateBy { it.id }
        val seedsOf = maps.groupBy({ it.relatedSongId }, { seeds[it.songId] })
            .mapValues { (_, list) -> list.filterNotNull().distinctBy { it.id } }
        QuickPicksFit(taste, base.genres, base.knowledge, seedsOf)
    }

    /**
     * Row 1434 (review of row 1431): what Inicio's fit reads from disk — the artists' genres and the stored knowledge — read once and
     * kept in this process for [HOME_FIT_TTL_MS], shared by «Para ti» and «Mix diario»; [HomeFitBase.taste] is read only when a shelf
     * needs it ([homeTaste]).
     */
    private class HomeFitBase(
        val genres: Map<String, String>,
        val knowledge: iad1tya.echo.music.reco.SuggestionFit.Knowledge,
        val readAtMs: Long,
    ) {
        @Volatile
        var taste: iad1tya.echo.music.reco.SuggestionFit.Profile? = null
    }

    private suspend fun homeFitBase(): HomeFitBase = kotlinx.coroutines.withContext(Dispatchers.IO) {
        homeFitLock.withLock {
            val now = System.currentTimeMillis()
            homeFit?.takeIf { now - it.readAtMs in 0L until HOME_FIT_TTL_MS } ?: HomeFitBase(
                runCatching { iad1tya.echo.music.reco.GenreCache.snapshot(context) }.getOrDefault(emptyMap()),
                iad1tya.echo.music.reco.SuggestionFit.storedKnowledge(context),
                now,
            ).also { homeFit = it }
        }
    }

    /** Row 1434 — the user's taste (this month and all time, every style and language they really play), read once per [HomeFitBase]. */
    private suspend fun homeTaste(base: HomeFitBase): iad1tya.echo.music.reco.SuggestionFit.Profile =
        base.taste ?: kotlinx.coroutines.withContext(Dispatchers.IO) {
            homeFitLock.withLock {
                base.taste ?: run {
                    val month = System.currentTimeMillis() - 86400000L * 30
                    val tasteSongs = (
                        runCatching { database.mostPlayedSongs(month, limit = 40).first() }.getOrDefault(emptyList()) +
                            runCatching { database.mostPlayedSongs(0L, limit = 40).first() }.getOrDefault(emptyList())
                        ).distinctBy { it.id }
                    iad1tya.echo.music.reco.SuggestionFit.profileOf(
                        tasteSongs.map { QuickPicksFit.entryOf(it) }, base.genres, knowledge = base.knowledge,
                        styleShare = iad1tya.echo.music.reco.SuggestionFit.TASTE_STYLE_SHARE, taste = true,
                    ).also { base.taste = it }
                }
            }
        }

    /** Row 1141: «De la comunidad» was drawn only in «Todo»; owner 2026-12-18: «Todo» is gone (Inicio always taste-based), so never. */
    private suspend fun communityWanted(): Boolean = false

    /**
     * Row 1141 (review): called by the Inicio that draws the shelf with «is «Todo» on». When the home has no community lists
     * (the mode was switched to «Todo», or a same-day snapshot came back without them) they load once after any running load,
     * and the snapshot is saved again. Only the screen calls it, so the activity's own view model never fetches a copy.
     */
    fun setCommunityShelfShown(shown: Boolean) {
        if (!shown || iad1tya.echo.music.utils.LeanMode.isOn()) return
        viewModelScope.launch(Dispatchers.IO) {
            loadRunning.first { !it }
            if (!communityPlaylists.value.isNullOrEmpty() || !hasPlayHistory.value) return@launch
            runCatching { loadCommunityPlaylists() }.onFailure { reportException(it) }
            if (!communityPlaylists.value.isNullOrEmpty()) saveSnapshot()
        }
    }

    private suspend fun loadCommunityPlaylists() {
        if (!communityLoading.compareAndSet(false, true)) return
        try {
            getCommunityPlaylists()
        } finally {
            communityLoading.set(false)
        }
    }

    private suspend fun getCommunityPlaylists() {
        val fromTimeStamp = System.currentTimeMillis() - 86400000L * 7 * 4
        // Seed from BOTH most-played AND followed/synced artists, so artists brought in by a YouTube
        // Music / Spotify sync (which have no play history yet) also shape the home — not only the few
        // artists picked at onboarding.
        val artistSeeds = (
            database.mostPlayedArtists(fromTimeStamp, limit = 10).first() +
                database.artistsBookmarkedByCreateDateAsc().first()
            )
            .distinctBy { it.id }
            .filter { it.artist.isYouTubeArtist }
            .shuffled().take(3)
        val songSeeds = database.mostPlayedSongs(fromTimeStamp, limit = 5).first()
            .filter { it.isYouTubeSeedable() }
            .shuffled().take(2)

        val candidatePlaylists = java.util.Collections.synchronizedList(mutableListOf<PlaylistItem>())

        kotlinx.coroutines.coroutineScope {
            artistSeeds.map { seed ->
                launch(Dispatchers.IO) {
                    YouTube.artist(seed.id).onSuccess { page ->
                        page.sections.forEach { section ->
                            section.items.filterIsInstance<PlaylistItem>().forEach { playlist ->
                                if (playlist.author?.name != "YouTube Music" &&
                                    playlist.author?.name != "YouTube" &&
                                    playlist.author?.name != "Playlist" &&
                                    playlist.author?.name != seed.artist.name &&
                                    !playlist.id.startsWith("RD") &&
                                    !playlist.id.startsWith("OLAK")
                                ) {
                                    candidatePlaylists.add(playlist)
                                }
                            }
                        }
                    }
                }
            }

            songSeeds.map { seed ->
                launch(Dispatchers.IO) {
                    // Row 1205 (review 1): one read per seed and session, under the shared cap of RelatedPageCache.
                    val answer = RelatedPageCache.related(seed.id)
                    if (answer?.endpoint != null) {
                        answer?.page?.let { page ->
                            page.playlists.forEach { playlist ->
                                if (playlist.author?.name != "YouTube Music" &&
                                    playlist.author?.name != "YouTube" &&
                                    playlist.author?.name != "Playlist" &&
                                    !playlist.id.startsWith("RD") &&
                                    !playlist.id.startsWith("OLAK")
                                ) {
                                    candidatePlaylists.add(playlist)
                                }
                            }
                        }
                    }
                }
            }
        }

        val uniqueCandidates = candidatePlaylists.distinctBy { it.id }.shuffled().take(5)

        val playlists = java.util.Collections.synchronizedList(mutableListOf<CommunityPlaylistItem>())

        kotlinx.coroutines.coroutineScope {
            uniqueCandidates.map { playlist ->
                launch(Dispatchers.IO) {
                    YouTube.playlist(playlist.id).onSuccess { page ->
                        val songs = page.songs.take(10)
                        if (songs.isNotEmpty()) {
                            
                            val songCountText = page.playlist.songCountText ?: playlist.songCountText
                            val updatedPlaylist = playlist.copy(songCountText = songCountText)
                            playlists.add(CommunityPlaylistItem(updatedPlaylist, songs))
                        }
                    }
                }
            }.forEach { it.join() }
        }

        // Audit phase 2 (2026-12-17): a community playlist marked «No recomendar» stays off Inicio.
        val dislikedPlaylists = runCatching { dislikeStore.snapshot().playlists }.getOrDefault(emptySet())
        val shown = playlists.filter { it.playlist.id !in dislikedPlaylists }
        // The lists keep the language(s) and faith of the user's taste, as «Para ti» does for a song with no seed (row 1430): a
        // song known to be of another one leaves its list, a list left with none leaves the shelf. Unknown is never held against
        // a song, and the fit never empties the shelf (row 1431).
        val fit = iad1tya.echo.music.reco.SuggestionFit.languageAndFaith(homeTaste(homeFitBase()))
        val fitting = shown.mapNotNull { item ->
            val songs = item.songs.filter { song ->
                iad1tya.echo.music.reco.SuggestionFit.fits(
                    fit,
                    iad1tya.echo.music.reco.SuggestionFit.Entry(song.title, song.artists.map { it.name }, song.album?.name),
                )
            }
            if (songs.isEmpty()) null else item.copy(songs = songs)
        }
        communityPlaylists.value = fitting.ifEmpty { shown }.shuffled()
    }

    
    private suspend fun loadLocalDataPhase() {
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)

        // Build the taste model first so every shelf below can rank by it.
        refreshTasteProfile()
        refreshTiredSongs()

        getQuickPicks()

        // "Reproducido recientemente": pure chronological history (latest listen first), one bounded
        // SELECT. Over-fetch then trim so hideVideoSongs filters BEFORE the shelf cap (filtering after
        // a LIMIT 15 shrank/hid the shelf on video-heavy history). Same empty-guard as every shelf: a
        // transient empty read must not wipe a populated row.
        val newRecentlyPlayed = runCatching { database.recentlyPlayedSongs(40).first() }
            .getOrDefault(emptyList())
            .filterVideoSongs(hideVideoSongs)
            .take(15)
        if (newRecentlyPlayed.isNotEmpty() || recentlyPlayed.value == null) recentlyPlayed.value = newRecentlyPlayed

        val forgottenRead = database.forgottenFavorites().first()
        val newForgotten = forgottenRead
            .filterVideoSongs(hideVideoSongs).withoutDisliked().rankedByTaste().take(20)
        // Same guard, on the read itself: a list its filters emptied (every song «No me gusta») is published.
        if (forgottenRead.isNotEmpty() || forgottenFavorites.value == null) forgottenFavorites.value = newForgotten

        val fromTimeStamp = System.currentTimeMillis() - 86400000L * 7 * 2
        // Audit phase 2 (2026-12-17): «No me gusta» / «No recomendar» also apply to «Seguir escuchando» (it feeds the
        // time-of-day mix and the random fallback too).
        val dislikedNow = runCatching { dislikeStore.snapshot() }.getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
        val keepListeningSongs = database.mostPlayedSongs(fromTimeStamp, limit = 15, offset = 5).first()
            .filterVideoSongs(hideVideoSongs).withoutDisliked().shuffled().take(10)
        val keepListeningAlbums = database.mostPlayedAlbums(fromTimeStamp, limit = 8, offset = 2).first()
            .filter { it.album.thumbnailUrl != null && it.album.id !in dislikedNow.albums && it.artists.none { a -> a.id in dislikedNow.artists } }
            .shuffled().take(5)
        val keepListeningArtists = database.mostPlayedArtists(fromTimeStamp).first()
            .filter { it.artist.isYouTubeArtist && it.artist.thumbnailUrl != null && it.artist.id !in dislikedNow.artists }
            .shuffled().take(5)
        val newKeepListening = (keepListeningSongs + keepListeningAlbums + keepListeningArtists).shuffled()
        // Same guard: a transient empty read must not wipe a populated "keep listening" shelf.
        if (newKeepListening.isNotEmpty() || keepListening.value == null) keepListening.value = newKeepListening

        allLocalItems.value = (quickPicks.value.orEmpty() + forgottenFavorites.value.orEmpty() + keepListening.value.orEmpty())
            .filter { it is Song || it is Album }

        // "Mix de la mañana/tarde/noche": reuses the shelves loaded above plus, row 1622, one bounded read of what was
        // played at these hours. Computed once per load/refresh — NO clock polling, NO background work (heat/battery
        // rule). The mix is stable within a time bucket + day (seeded shuffle) and changes between buckets/days on the
        // next load.
        val mixHour = java.time.LocalTime.now().hour
        buildTimeOfDayMix(hourFavorites(mixHour), mixHour)
        // Row 1673: «En repetición», from one bounded read of the last month's listens.
        loadOnRepeat(monthPlays())
        // Row 1680: the time capsule, two bounded reads once a day.
        loadTimeCapsule()
        // NOTE: the new taste shelves (getNewFromArtists / getGenreMix) are intentionally NOT called here.
        // They run isolated + guarded in load() so a failure in them can never abort this phase and, worse,
        // skip the network phase that loads the "Similar/Community/Daily Discover/YouTube" carousels.
    }

    /**
     * "Mix de la mañana / de la tarde / de la noche" — a LIGHT shelf built from the taste-ranked local
     * pool the home already computed (quick picks + forgotten favorites + keep-listening songs). No new
     * queries, no network: just a seeded reshuffle where seed = dayOfYear*10 + timeBucket, so the mix is
     * stable within a bucket (morning 5-11h / afternoon 12-18h / night otherwise) and rotates between them.
     * Row 1622 (owner 2026-12-18, «Mix según la hora»): with enough of [hourSongs] (what was played at these hours,
     * [hourFavorites]) most of the mix is those; with too few, the mix is exactly as before.
     */
    private fun buildTimeOfDayMix(
        hourSongs: List<Song> = emptyList(),
        hour: Int = java.time.LocalTime.now().hour,
        slot: iad1tya.echo.music.reco.DayMixName.Slot? = null,
        /** Fresh review 2: the pool [slot]'s facts were read for, so no song of the mix is left without them. */
        slotPool: List<Song>? = null,
    ) {
        val pool = (slotPool ?: (quickPicks.value.orEmpty() +
            forgottenFavorites.value.orEmpty() +
            keepListening.value.orEmpty().filterIsInstance<Song>()))
            .distinctBy { it.id }
            .rested("timeOfDay") { it.id }
        val bucket = iad1tya.echo.music.reco.TimeOfDayTaste.bucketOf(hour)
        val seed = (LocalDate.now().dayOfYear * 10 + bucket).toLong()
        iad1tya.echo.music.reco.TimeOfDayTaste.mix(hourSongs, pool, seed) { it.id }?.let { songs ->
            timeOfDayMix.value = TimeOfDayMix(bucket = bucket, songs = songs, byHour = true, slot = slot)
            return
        }
        if (pool.size < 4) return // too little history for a meaningful mix — shelf stays hidden
        timeOfDayMix.value = TimeOfDayMix(
            bucket = bucket,
            songs = pool.shuffled(Random(seed)).take(12),
        )
    }

    /** Row 1679: what [hourFavorites] found; [weekday] and [part] only when the songs are that day-of-week slot's. */
    private class HourFavorites(
        val songs: List<Song>,
        val weekday: java.time.DayOfWeek? = null,
        val part: iad1tya.echo.music.reco.DayMixName.Part? = null,
    )

    /**
     * Row 1679 (fresh review): the mix of [hour] from [pick]. Leaned on its day-of-week slot, it carries the slot and what is known of
     * every song it may hold (the slot's and the whole pool's, [dayMixSlot]), read before the mix is shown, so each shelf names it from
     * the songs it really shows ([iad1tya.echo.music.reco.DayMixName.named]). Nothing is shared between calls.
     */
    private suspend fun buildTimeOfDayMix(pick: HourFavorites, hour: Int) {
        val weekday = pick.weekday
        val part = pick.part
        // Fresh review 2: the pool is read once, before the suspend read of the facts, and the mix is built from that same pool.
        val pool = quickPicks.value.orEmpty() + forgottenFavorites.value.orEmpty() + keepListening.value.orEmpty().filterIsInstance<Song>()
        val slot = if (weekday != null && part != null) {
            dayMixSlot(weekday, part, (pick.songs + pool).distinctBy { it.id })
        } else null
        buildTimeOfDayMix(pick.songs, hour, slot, slotPool = if (slot != null) pool else null)
    }

    /**
     * Row 1622: the songs played most at [hour]'s part of the day over the last [iad1tya.echo.music.reco.TimeOfDayTaste.DAYS]
     * days (one read of that window of `event`, then at most [iad1tya.echo.music.reco.TimeOfDayTaste.CANDIDATES] songs by id),
     * with the same filters as the mix's pool (hidden videos, «No me gusta» / «No recomendar»). Empty with too few or on a failure.
     * Suspends on Room's own threads, never blocks the main thread. Nothing is logged.
     */
    private suspend fun hourFavorites(hour: Int): HourFavorites = try {
        val from = iad1tya.echo.music.stats.ListeningStats.storedMillis(
            java.time.LocalDateTime.now().minusDays(iad1tya.echo.music.reco.TimeOfDayTaste.DAYS),
        )
        val plays = database.statsPlaysInRange(from, iad1tya.echo.music.stats.ListeningStats.ALL_TIME.endStored)
        suspend fun usable(ids: List<String>): List<Song> {
            val byId = database.getSongsByIds(ids).associateBy { it.id }
            return ids.mapNotNull { byId[it] }.filterVideoSongs(context.dataStore.get(HideVideoSongsKey, false)).withoutDisliked()
                .rested("timeOfDayHour") { it.id }
        }
        // Row 1679: this day of the week at this part of the day first, when enough of its songs are left after the filters (fresh
        // review: not just enough ids); else the hour's part, as before (row 1622).
        val weekday = LocalDate.now().dayOfWeek
        val part = iad1tya.echo.music.reco.DayMixName.partOf(hour)
        val slot = iad1tya.echo.music.reco.DayMixName.slotIds(plays, weekday, part)
        val bySlot = if (slot.size >= iad1tya.echo.music.reco.TimeOfDayTaste.MIN_SONGS) {
            usable(slot).takeIf { it.size >= iad1tya.echo.music.reco.TimeOfDayTaste.MIN_SONGS }
        } else null
        if (bySlot != null) {
            HourFavorites(bySlot, weekday, part)
        } else {
            val ids = iad1tya.echo.music.reco.TimeOfDayTaste.topIds(plays, iad1tya.echo.music.reco.TimeOfDayTaste.bucketOf(hour))
            HourFavorites(if (ids.size < iad1tya.echo.music.reco.TimeOfDayTaste.MIN_SONGS) emptyList() else usable(ids))
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        HourFavorites(emptyList())
    }

    /**
     * Row 1679: what is stored about each of [songs] — its style as the smart queue reads it (its own words, the artist's learned
     * style, the iTunes genre), its artist's faith ([iad1tya.echo.music.reco.ArtistFaith]) and the DJ transition's tempo readings
     * ([iad1tya.echo.music.playback.DjTrackFactsStore]) — for the slot's name. Disk only, off the main thread; null on a failure (the
     * mix then keeps its old title). Nothing logged.
     */
    private suspend fun dayMixSlot(
        weekday: java.time.DayOfWeek,
        part: iad1tya.echo.music.reco.DayMixName.Part,
        songs: List<Song>,
    ): iad1tya.echo.music.reco.DayMixName.Slot? = try {
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            val genres = iad1tya.echo.music.reco.GenreCache.snapshot(context)
            val tags = iad1tya.echo.music.reco.ArtistTagStyles.snapshot(context)
            val memory = iad1tya.echo.music.reco.ArtistStyleMemory.snapshot(context)
            val tagStyles = iad1tya.echo.music.reco.ListenBrainzSimilar.styleSnapshot(context)
            val faith = iad1tya.echo.music.reco.ArtistFaith.stored(context, genres)
            val lastFm = iad1tya.echo.music.reco.ArtistTagStyles.christianSnapshot(context)
            val tempo = iad1tya.echo.music.playback.DjTrackFactsStore.read(
                iad1tya.echo.music.utils.GuestProfile.dir(context.filesDir).resolve(iad1tya.echo.music.playback.DjTrackFactsStore.FILE_NAME),
            )
            val facts = songs.associate { s ->
                val artist = s.artists.firstOrNull()?.name
                val key = iad1tya.echo.music.reco.ArtistStyleMemory.key(artist)
                val learned = key?.let { tags[it] } ?: iad1tya.echo.music.reco.ArtistStyleMemory.styleOf(memory, artist)
                    ?: key?.let { tagStyles[it] }
                val genre = iad1tya.echo.music.reco.GenreLane.lookupGenre(genres, artist)
                val text = listOfNotNull(s.song.title, s.album?.title).joinToString(" ")
                val measured = tempo[s.id]
                s.id to iad1tya.echo.music.reco.DayMixName.SongFacts(
                    style = iad1tya.echo.music.reco.StyleContinuity.trackStyle(text, learned, genre)
                        ?: iad1tya.echo.music.reco.MusicStyle.learnedFromGenre(genre),
                    christian = iad1tya.echo.music.reco.ArtistFaith.of(faith, lastFm, artist),
                    slow = measured != null && iad1tya.echo.music.reco.DayMixName.isSlow(measured.bpmA, measured.bpmZ),
                )
            }
            iad1tya.echo.music.reco.DayMixName.Slot(weekday, part, facts)
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /**
     * Row 1673: the listens of the last [iad1tya.echo.music.reco.OnRepeat.DAYS] days (one bounded read of `event`, on Room's own
     * threads). Null on a failure, so a shelf already shown stays as it is. Nothing is logged.
     */
    private suspend fun monthPlays(): List<iad1tya.echo.music.stats.StatsPlayRow>? = try {
        database.statsPlaysInRange(
            iad1tya.echo.music.stats.ListeningStats.storedMillis(
                java.time.LocalDateTime.now().minusDays(iad1tya.echo.music.reco.OnRepeat.DAYS),
            ),
            iad1tya.echo.music.stats.ListeningStats.ALL_TIME.endStored,
        )
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Row 1673 (fresh review): keeps «En repetición» live — see the call in `init`. */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun watchOnRepeat() {
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(
                database.eventCount().distinctUntilChanged(),
                context.dataStore.data.map { it[HideVideoSongsKey] ?: false }.distinctUntilChanged(),
            ) { count, hideVideos -> count to hideVideos }
                .distinctUntilChanged()
                .debounce(ON_REPEAT_REFRESH_DEBOUNCE_MS)
                .collect { loadOnRepeat(monthPlays()) }
        }
        // Row 1680 (fresh review): fewer listens than before (the history, or part of it, was deleted): the capsule's day cache goes
        // and the capsule is read again, so it never shows what was deleted. One count per change, no polling.
        viewModelScope.launch(Dispatchers.IO) {
            var last: Int? = null
            database.eventCount().distinctUntilChanged().collect { count ->
                val dropped = last?.let { count < it } == true
                last = count
                if (dropped) {
                    forgetTimeCapsule()
                    loadTimeCapsule()
                }
            }
        }
    }

    /**
     * Row 1673 (owner 2026-12-18, «Canciones en repetición»): «En repetición» — the songs of [plays] the user repeats, in
     * [iad1tya.echo.music.reco.OnRepeat]'s order (full listens, repeats, likes, recency), at most
     * [iad1tya.echo.music.reco.OnRepeat.CANDIDATES] songs read by id, with the filters of the other shelves (hidden videos,
     * «No me gusta» / «No recomendar»). The guest profile has its own database, so it only sees its own listens. Nothing is logged.
     */
    private suspend fun loadOnRepeat(plays: List<iad1tya.echo.music.stats.StatsPlayRow>?) {
        if (plays == null) return
        try {
            val ids = iad1tya.echo.music.reco.OnRepeat.candidates(plays)
            val songs = if (ids.isEmpty()) emptyList() else database.getSongsByIds(ids)
            val byId = songs.associateBy { it.id }
            val info = songs.associate { it.id to iad1tya.echo.music.reco.OnRepeat.Info(it.song.duration, it.song.liked) }
            val now = iad1tya.echo.music.stats.ListeningStats.storedMillis(java.time.LocalDateTime.now())
            monthTop.value = iad1tya.echo.music.reco.OnRepeat.rank(plays, info, now).mapNotNull { byId[it] }
                .filterVideoSongs(context.dataStore.get(HideVideoSongsKey, false)).withoutDisliked()
                .take(iad1tya.echo.music.reco.OnRepeat.SIZE)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // A failed read keeps the shelf as it was.
        }
    }

    /**
     * Row 1680 (owner 2026-12-18, «Cápsula del tiempo»): the two shelves of [iad1tya.echo.music.reco.TimeCapsule] — one bounded read of
     * `event` each (`mostPlayedSongs` over the window, at most [iad1tya.echo.music.reco.TimeCapsule.FETCH] songs), made once per day
     * ([capsuleCache]), then the filters of the other shelves (hidden videos, «No me gusta» / «No recomendar»). A failed read keeps the
     * shelves as they were. Suspends on Room's own threads. Nothing is logged.
     */
    private suspend fun loadTimeCapsule() {
        try {
            val today = LocalDate.now()
            val generation = capsuleGeneration.get()
            val raw = capsuleCache?.takeIf { it.day == today } ?: run {
                val (aFrom, aTo) = iad1tya.echo.music.reco.TimeCapsule.oneYearAgo(today)
                val (bFrom, bTo) = iad1tya.echo.music.reco.TimeCapsule.lastYear(today)
                CapsuleCache(
                    day = today,
                    oneYearAgo = database.mostPlayedSongs(
                        iad1tya.echo.music.stats.ListeningStats.storedMillis(aFrom),
                        limit = iad1tya.echo.music.reco.TimeCapsule.FETCH,
                        toTimeStamp = iad1tya.echo.music.stats.ListeningStats.storedMillis(aTo) - 1,
                    ).first(),
                    lastYear = database.mostPlayedSongs(
                        iad1tya.echo.music.stats.ListeningStats.storedMillis(bFrom),
                        limit = iad1tya.echo.music.reco.TimeCapsule.FETCH,
                        toTimeStamp = iad1tya.echo.music.stats.ListeningStats.storedMillis(bTo) - 1,
                    ).first(),
                ).also { read -> synchronized(capsuleLock) { if (capsuleGeneration.get() == generation) capsuleCache = read } }
            }
            if (capsuleGeneration.get() != generation) return // the history was cleared meanwhile: never shown again from before
            val hide = context.dataStore.get(HideVideoSongsKey, false)
            oneYearAgo.value = iad1tya.echo.music.reco.TimeCapsule.shelf(
                raw.oneYearAgo.filterVideoSongs(hide).withoutDisliked(), iad1tya.echo.music.reco.TimeCapsule.ONE_YEAR_MIN,
            )
            lastYearFavorites.value = iad1tya.echo.music.reco.TimeCapsule.shelf(
                raw.lastYear.filterVideoSongs(hide).withoutDisliked(), iad1tya.echo.music.reco.TimeCapsule.YEAR_MIN,
            ).takeIf { it.isNotEmpty() }?.let { YearFavorites(today.year - 1, it) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // A failed read keeps the shelves as they were.
        }
    }

    /**
     * Row 1674 (owner 2026-12-18, «Cansancio de canciones»): which songs rest now — one bounded read of the last
     * [iad1tya.echo.music.reco.SongFatigue.WINDOW_DAYS] days of `event`, then the length of the few songs heard that often (by
     * id). A failed read keeps the last set. Nothing is logged.
     */
    private suspend fun refreshTiredSongs() {
        try {
            val now = java.time.LocalDateTime.now()
            val plays = database.statsPlaysInRange(
                iad1tya.echo.music.stats.ListeningStats.storedMillis(now.minusDays(iad1tya.echo.music.reco.SongFatigue.WINDOW_DAYS)),
                iad1tya.echo.music.stats.ListeningStats.ALL_TIME.endStored,
            )
            val ids = iad1tya.echo.music.reco.SongFatigue.candidates(plays)
            val durations = if (ids.isEmpty()) emptyMap() else database.getSongsByIds(ids).associate { it.id to it.song.duration }
            tiredIds = iad1tya.echo.music.reco.SongFatigue.tired(plays, durations, iad1tya.echo.music.stats.ListeningStats.storedMillis(now))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // A failed read keeps the last set.
        }
    }

    /**
     * Row 1674: this suggestion shelf's songs without the resting ones ([tiredIds]); when that would leave fewer than half, the
     * shelf as it was ([iad1tya.echo.music.reco.SongFatigue.rest]) and one INFO line with the shelf's name and counts only.
     */
    private fun <T> List<T>.rested(shelf: String, id: (T) -> String): List<T> {
        val tired = tiredIds
        val out = iad1tya.echo.music.reco.SongFatigue.rest(this, tired, id)
        if (out === this && tired.isNotEmpty()) {
            val resting = count { id(it) in tired }
            if (resting > 0) timber.log.Timber.tag("SongFatigue").i("kept %s as it was: %d of %d resting", shelf, resting, size)
        }
        return out
    }

    /**
     * "Tu mix de [Género]" — build a shelf of the user's OWN songs (history + library) from their single
     * top genre, derived on-device via [GenreCache] (artist → genre) and ranked by the taste model. Fully
     * local, no network. Hidden until enough of the user's songs share a known genre (a real cluster).
     */
    private suspend fun getGenreMix() {
        val genres = runCatching { iad1tya.echo.music.reco.GenreCache.snapshot(context) }.getOrDefault(emptyMap())
        if (genres.isEmpty()) return // genres not learned yet (enriched over WiFi) → shelf stays hidden this pass
        val fromTimeStamp = System.currentTimeMillis() - 86400000L * 30
        val played = runCatching { database.mostPlayedSongs(fromTimeStamp, limit = 100).first() }.getOrDefault(emptyList())
        val library = runCatching { database.librarySongsForTaste(400).first() }.getOrDefault(emptyList())
        val hideVideoSongs = runCatching { context.dataStore.get(HideVideoSongsKey, false) }.getOrDefault(false)
        val candidates = (played + library).distinctBy { it.id }.filterVideoSongs(hideVideoSongs)
            .filter { it.id !in played48hIds }
            .withoutDisliked() // Audit phase 2 (2026-12-17)
            .rested("genreMix") { it.id }
        if (candidates.isEmpty()) return
        // Group each song under the genre of its first artist we know a genre for.
        val byGenre = HashMap<String, MutableList<Song>>()
        candidates.forEach { s ->
            val g = s.artists.firstNotNullOfOrNull { a -> genres[a.name.lowercase()]?.takeIf { it.isNotBlank() } }
                ?: return@forEach
            byGenre.getOrPut(g) { mutableListOf() }.add(s)
        }
        // Pick the top genre by summed TASTE WEIGHT, not raw song count — otherwise a big imported discography
        // wins on bulk over what the user actually plays/likes (a fresh reggaeton import would beat the jazz you
        // actually listen to). This mirrors AffinityEngine's LIBRARY_*_CAP anti-domination intent. Clamp per-song
        // scores at 0 so disliked/neutral songs never pull a genre negative. Keep the >= 4 cluster gate so the mix
        // is substantial. Fall back to count if the taste model isn't built yet. Never null out an existing mix on
        // a transient empty read — only overwrite with a good one.
        val p = tasteProfile?.plain()
        val top = byGenre.entries
            .filter { it.value.size >= 4 }
            .maxByOrNull { e ->
                if (p == null) e.value.size.toDouble()
                else e.value.sumOf { p.score(it).coerceAtLeast(0.0) }
            } ?: return
        val songs = top.value.rankedByTaste().distinctBy { it.id }.take(12)
        if (songs.size >= 4) genreMix.value = GenreMix(top.key, songs)
    }

    /**
     * "Novedades de tus artistas" — surface this week's Release Radar (new releases from artists you follow /
     * play most) as an album shelf on Home. Reads the already-built, windowed, deduped Release Radar store
     * (no extra network); each [ReleaseRadarItem] becomes an [AlbumItem] whose tap opens the album page.
     */
    private suspend fun getNewFromArtists() {
        // Read the already-pruned radar table directly. The weekly wipe/prune in ReleaseRadarWorker
        // already enforces "this week only", so an extra fetchedAt >= currentWindowStart() filter here
        // was redundant AND hid a valid drop whenever the last successful fetch landed outside the
        // current Friday window (once-per-install seed, or a Doze-deferred Friday worker) — the classic
        // "Release Radar always empty even though I follow artists" bug.
        // Owner 2026-11-23 (row 674): the radar is cumulative; Home shows the same releases as Novedades (seen there
        // and played = gone, older than 60 days = gone). Home does not mark anything seen: that is Novedades' card.
        val releases = runCatching {
            iad1tya.echo.music.releaseradar.ReleaseRadarRetention.visible(
                rows = database.releasesByDateDesc().first(),
                retiredIds = database.retiredReleaseIds().first().toSet(),
                shownThisVisit = emptySet(),
                today = LocalDate.now(),
            )
        }.getOrNull() ?: return // A failed read keeps the shelf as it was.
        // Row 966: still the same set as Novedades — a release hidden with «No recomendar» is not shown here either.
        val disliked = runCatching { dislikeStore.snapshot() }.getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
        // Row 968: a row with no artist id is matched to a hidden artist by name, as in Novedades.
        val dislikedNames = runCatching { iad1tya.echo.music.releaseradar.dislikedArtistNames(database, disliked) }.getOrDefault(emptySet())
        val albums = releases
            .filterNot { iad1tya.echo.music.dislike.DislikeMatch.isDisliked(disliked, it, dislikedNames) }
            .sortedByDescending { it.releaseDate }
            .distinctBy { it.playId.ifBlank { it.id } }
            .mapNotNull { r ->
                val browse = r.playId.ifBlank { return@mapNotNull null }
                AlbumItem(
                    browseId = browse,
                    playlistId = "",
                    title = r.title,
                    artists = listOf(Artist(name = r.artist, id = r.artistId.ifEmpty { null })),
                    year = runCatching { r.releaseDate.year }.getOrNull(),
                    thumbnail = r.artworkUri ?: "",
                )
            }
            .take(20)
        // Row 674: with the cumulative radar an empty list is the goal (everything seen and played), not a transient
        // failure — a successful read that leaves nothing hides the shelf. Only the failed read above keeps it.
        newFromArtists.value = albums
    }

    
    /** Row 2181: best fit first, «Menos de esto» taken off; [this] order breaks ties, and is kept while there is no taste yet. */
    private fun <T> List<T>.bestFitFirst(score: (iad1tya.echo.music.reco.TasteProfile, T) -> Double): List<T> {
        val p = tasteProfile ?: return this
        return map { it to score(p, it) }.sortedByDescending { it.second }.map { it.first }
    }

    private suspend fun loadSimilarRecommendations() {
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
        val fromTimeStamp = System.currentTimeMillis() - 86400000L * 7 * 2

        coroutineScope {
            // Seed from most-played artists PLUS followed/bookmarked. Callers with no play history
            // never reach here (load() cold-home gate) — onboarding-only artists must not fill Home.
            val playedArtists = database.mostPlayedArtists(fromTimeStamp, limit = 15).first()
            val bookmarkedArtists = database.artistsBookmarkedByCreateDateAsc().first()
            val artistPool = (playedArtists + bookmarkedArtists.shuffled())
                .filter { it.artist.isYouTubeArtist }
                .distinctBy { it.id }
            val pinned = pinnedBookmarkArtistIds
            val artistOrdered = (
                artistPool.filter { it.id in pinned } +
                    iad1tya.echo.music.reco.RecoTasteSeeds.similarSeeds(
                        artistPool.filter { it.id !in pinned }.bestFitFirst { p, a ->
                            iad1tya.echo.music.reco.TasteProfile.artistShare(p.learnedArtistWeight(a.id, a.artist.name)) -
                                p.softPenalty(null, listOf(a.id), listOf(a.artist.name))
                        },
                        count = 6, idOf = { it.id }, artistOf = { it.id },
                    )
                ).take(6)
            val artistDeferreds = artistOrdered
                .map { artist ->
                    async(Dispatchers.IO) {
                        val items = mutableListOf<YTItem>()
                        YouTube.artist(artist.id).onSuccess { page ->
                            page.sections.takeLast(3).forEach { section -> items += section.items }
                        }
                        SimilarRecommendation(
                            title = artist,
                            items = items
                                .distinctBy { item -> item.id }
                                .filterExplicit(hideExplicit)
                                .filterVideoSongs(hideVideoSongs)
                                .rankedByTasteYt()
                                .take(12)
                                .ifEmpty { return@async null }
                        )
                    }
                }

            // Seed from the user's most-played AND liked (favourite) songs — including everything
            // imported from Spotify, which lands as liked songs — so the "mix"-style recommendations
            // reflect the music they actually love, not just recent plays.
            val playedSongs = database.mostPlayedSongs(fromTimeStamp, limit = 15).first().filter { it.album != null }
            val likedSongs = database.likedSongsByCreateDateAsc().first()
            val songSeeds = (playedSongs + likedSongs.shuffled())
                .filter { it.isYouTubeSeedable() }
                .distinctBy { it.id }
                .bestFitFirst { p, s -> p.score(s) - p.softPenalty(s.id, s.artists.map { it.id }, s.artists.map { it.name }) }
            val songDeferreds = iad1tya.echo.music.reco.RecoTasteSeeds
                .similarSeeds(songSeeds, count = 5, idOf = { it.id }, artistOf = { it.artists.firstOrNull()?.id })
                .map { song ->
                    async(Dispatchers.IO) {
                        // Row 1205 (review 1): one read per seed and session, under the shared cap of RelatedPageCache.
                        val page = RelatedPageCache.related(song.id)?.page ?: return@async null
                        SimilarRecommendation(
                            title = song,
                            items = (page.songs.shuffled().take(10) +
                                    page.albums.shuffled().take(5) +
                                    page.artists.shuffled().take(3) +
                                    page.playlists.shuffled().take(3))
                                .distinctBy { it.id }
                                .filterExplicit(hideExplicit)
                                .filterVideoSongs(hideVideoSongs)
                                .rankedByTasteYt()
                                .ifEmpty { return@async null }
                        )
                    }
                }

            // Seed from most-played albums PLUS the user's favourite (bookmarked) albums, so
            // recommendations also reflect albums they explicitly saved.
            val playedAlbums = database.mostPlayedAlbums(fromTimeStamp, limit = 10).first()
            val likedAlbums = database.albumsLikedByCreateDateAsc().first()
            val albumSeeds = (playedAlbums + likedAlbums.shuffled())
                .filter { it.album.thumbnailUrl != null && it.isYouTubeSeedable() }
                .distinctBy { it.id }
                .bestFitFirst { p, a ->
                    p.scoreNames(a.artists.map { it.name }, a.album.title) - p.softPenalty(null, a.artists.map { it.id }, a.artists.map { it.name })
                }
            val albumDeferreds = iad1tya.echo.music.reco.RecoTasteSeeds
                .similarSeeds(albumSeeds, count = 3, idOf = { it.id }, artistOf = { it.artists.firstOrNull()?.id })
                .map { album ->
                    async(Dispatchers.IO) {
                        val items = mutableListOf<YTItem>()
                        YouTube.album(album.id).onSuccess { page ->
                            page.otherVersions.let { items += it }
                        }
                        album.artists.firstOrNull()?.id?.let { artistId ->
                            YouTube.artist(artistId).onSuccess { page ->
                                page.sections.lastOrNull()?.items?.let { items += it }
                            }
                        }
                        SimilarRecommendation(
                            title = album,
                            items = items
                                .distinctBy { it.id }
                                .filterExplicit(hideExplicit)
                                .filterVideoSongs(hideVideoSongs)
                                .shuffled()
                                .take(10)
                                .ifEmpty { return@async null }
                        )
                    }
                }

            val results = (artistDeferreds + songDeferreds + albumDeferreds).awaitAll()
            val fitBase = homeFitBase()
            val fitTaste = homeTaste(fitBase)
            val dislikedNow = runCatching { dislikeStore.snapshot() }.getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
            // These rows are «Descubre»'s fallback: nothing already in the library or played in the last 48 h.
            val excluded = discoverExclusions(
                results.filterNotNull().flatMap { it.items }.filterIsInstance<SongItem>().map { it.id },
            )
            similarRecommendations.value = results.filterNotNull()
                .filterNot { rec ->
                    // Drop a whole "Similar a X" row if its seed is something the user disliked.
                    when (val t = rec.title) {
                        is iad1tya.echo.music.db.entities.Song -> dislikedNow.songDisliked(t.id, t.song.title, t.artists.firstOrNull()?.name)
                        is iad1tya.echo.music.db.entities.Album -> t.id in dislikedNow.albums
                        is iad1tya.echo.music.db.entities.Artist -> t.id in dislikedNow.artists
                        else -> false
                    }
                }
                .mapNotNull { rec ->
                    val items = rec.items.filterDisliked(dislikedNow).filterNot { it is SongItem && it.id in excluded }
                    if (items.isEmpty()) null else rec.copy(items = items)
                }
                .map { rec ->
                    // Each row keeps its seed's sub-genre, language and faith, as «Mix diario» does (rows 1412 and 1430); unknown is
                    // never held against an item and the fit never takes a row away (row 1431).
                    val seedFit = similarSeedEntry(rec.title)?.let { seed ->
                        iad1tya.echo.music.reco.SuggestionFit.seedOrTaste(
                            iad1tya.echo.music.reco.SuggestionFit.seedProfile(seed, fitBase.genres, fitBase.knowledge),
                            fitTaste,
                        )
                    } ?: return@map rec
                    val fitting = rec.items.filter { item ->
                        similarItemEntry(item)?.let { iad1tya.echo.music.reco.SuggestionFit.fits(seedFit, it) } != false
                    }
                    if (fitting.isEmpty()) rec else rec.copy(items = fitting)
                }
                .shuffled()
        }
    }

    
    /** The seed of a «Similares a X» row as [iad1tya.echo.music.reco.SuggestionFit] reads it; an artist is read by what is known of it, never by its name. */
    private fun similarSeedEntry(seed: LocalItem): iad1tya.echo.music.reco.SuggestionFit.Entry? = when (seed) {
        is Song -> QuickPicksFit.entryOf(seed)
        is Album -> iad1tya.echo.music.reco.SuggestionFit.Entry(seed.title, seed.artists.map { it.name })
        is iad1tya.echo.music.db.entities.Artist -> iad1tya.echo.music.reco.SuggestionFit.Entry("", listOf(seed.artist.name))
        is Playlist -> null
    }

    /** A suggested item of such a row: its songs, albums and artists are judged; a playlist is not. */
    private fun similarItemEntry(item: YTItem): iad1tya.echo.music.reco.SuggestionFit.Entry? = when (item) {
        is SongItem -> iad1tya.echo.music.reco.SuggestionFit.Entry(item.title, item.artists.map { it.name }, item.album?.name)
        is AlbumItem -> iad1tya.echo.music.reco.SuggestionFit.Entry(item.title, item.artists?.map { it.name }.orEmpty())
        is com.music.innertube.models.ArtistItem -> iad1tya.echo.music.reco.SuggestionFit.Entry("", listOf(item.title))
        else -> null
    }

    private fun Song.dislikedIn(d: iad1tya.echo.music.dislike.DislikeStore.Disliked): Boolean =
        d.songDisliked(id, song.title, artists.firstOrNull()?.name) ||
            (song.albumId != null && song.albumId in d.albums) || artists.any { it.id in d.artists }

    private fun LocalItem.dislikedIn(d: iad1tya.echo.music.dislike.DislikeStore.Disliked): Boolean = when (this) {
        is Song -> dislikedIn(d)
        is iad1tya.echo.music.db.entities.Album -> id in d.albums || artists.any { it.id in d.artists }
        is iad1tya.echo.music.db.entities.Artist -> id in d.artists
        is iad1tya.echo.music.db.entities.Playlist -> id in d.playlists
    }

    /** Owner 2026-12-17: what Home shows now, without what [d] dislikes. */
    private fun pruneDisliked(d: iad1tya.echo.music.dislike.DislikeStore.Disliked) {
        quickPicks.value = quickPicks.value?.filterNot { it.dislikedIn(d) }
        recentlyPlayed.value = recentlyPlayed.value?.filterNot { it.dislikedIn(d) }
        forgottenFavorites.value = forgottenFavorites.value?.filterNot { it.dislikedIn(d) }
        keepListening.value = keepListening.value?.filterNot { it.dislikedIn(d) }
        timeOfDayMix.value = timeOfDayMix.value?.let { it.copy(songs = it.songs.filterNot { s -> s.dislikedIn(d) }) }
        genreMix.value = genreMix.value?.let { it.copy(songs = it.songs.filterNot { s -> s.dislikedIn(d) }) }
        monthTop.value = monthTop.value.filterNot { it.dislikedIn(d) } // Row 1673
        oneYearAgo.value = oneYearAgo.value.filterNot { it.dislikedIn(d) } // Row 1680
        lastYearFavorites.value = lastYearFavorites.value?.let { it.copy(songs = it.songs.filterNot { s -> s.dislikedIn(d) }) }
        similarRecommendations.value = similarRecommendations.value
            ?.filterNot { it.title.dislikedIn(d) }
            ?.map { it.copy(items = it.items.filterDisliked(d)) }
            ?.filter { it.items.isNotEmpty() }
        // Sections keep their places (ytmShelves.usedSections indexes them); an emptied one shows nothing.
        homePage.value = homePage.value?.let { page -> page.copy(sections = page.sections.map { it.copy(items = it.items.filterDisliked(d)) }) }
        previousHomePage.value = previousHomePage.value?.let { page ->
            page.copy(sections = page.sections.map { it.copy(items = it.items.filterDisliked(d)) })
        }
        ytmShelves.value = ytmShelves.value?.let { y ->
            y.copy(
                forYou = y.forYou.filterNot { it.dislikedIn(d) },
                listenAgain = y.listenAgain.filterDisliked(d, judgeAi = false),
                mixes = y.mixes.filterDisliked(d),
                discover = y.discover.map { it.filterDisliked(d) },
            )
        }
        dailyMixes.value = dailyMixes.value
            ?.filterNot { it.seed.dislikedIn(d) }
            ?.map { mix -> mix.copy(items = mix.items.filterNot { listOf(it.recommendation).filterDisliked(d).isEmpty() }) }
            ?.filter { it.items.isNotEmpty() }
        newFromArtists.value = newFromArtists.value?.filterDisliked(d)?.filterIsInstance<AlbumItem>()
        musicVideos.value = musicVideos.value?.filterDisliked(d)?.filterIsInstance<SongItem>()
        accountPlaylists.value = accountPlaylists.value?.filterNot { it.id in d.playlists }
        communityPlaylists.value = communityPlaylists.value?.filterNot { it.playlist.id in d.playlists }
    }

    /** Drop anything the user marked "No me gusta" (the song, its artist, its album, or the item id). */
    private fun List<com.music.innertube.models.YTItem>.filterDisliked(
        d: iad1tya.echo.music.dislike.DislikeStore.Disliked,
        judgeAi: Boolean = true,
    ): List<com.music.innertube.models.YTItem> {
        // Row 2140: Home offers no artist, album or song already known to be AI-generated (no request here), except in what the
        // user already listened to ([judgeAi] = false).
        val aiMusic = if (judgeAi) iad1tya.echo.music.reco.AiMusic.current() else iad1tya.echo.music.reco.AiMusic.Knowledge.EMPTY
        return filterNot { item ->
            aiMusic.isAi(item) || when (item) {
                is com.music.innertube.models.SongItem ->
                    d.songDisliked(item.id, item.title, item.artists.firstOrNull()?.name) || item.artists.any { it.id != null && it.id in d.artists }
                is com.music.innertube.models.AlbumItem ->
                    item.id in d.albums || (item.artists?.any { it.id != null && it.id in d.artists } == true)
                is com.music.innertube.models.ArtistItem -> item.id in d.artists
                is com.music.innertube.models.PlaylistItem -> item.id in d.playlists
                else -> false
            }
        }
    }

    /** Whether "not VALIDATED" may be read as "no internet" on the active network: never on a VPN (see NetworkState), nor unread. */
    private fun unvalidatedMeansNoInternet(): Boolean = runCatching {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return@runCatching false
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) == false
    }.getOrDefault(false)

    private fun feedLacksInternet(): Boolean = feedLackedInternetEpoch.value != null ||
        iad1tya.echo.music.utils.NetworkState.lackedInternetEpoch.value == iad1tya.echo.music.utils.NetworkState.epoch.value

    /**
     * The home feed (personalised when the account cookie is set). Kept as [homePage] (chips, the raw shelves) — or as the
     * page a mood chip goes back to when one is open — and, signed in, split by role into [ytmShelves].
     */
    private suspend fun fetchYouTubeHome() {
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
        val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
        val dislikedNow = runCatching { dislikeStore.snapshot() }.getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
        val page = YouTube.home().onFailure {
            reportException(it)
            val noInternet = iad1tya.echo.music.playback.PlaybackErrorClassifier.isConnectivityCause(it)
            feedLackedInternetEpoch.value =
                if (noInternet && unvalidatedMeansNoInternet()) iad1tya.echo.music.utils.NetworkState.epoch.value else null
            if (noInternet) iad1tya.echo.music.playback.PlaybackOfflineSession.noteScreenConnectivityFailure()
            // Asked outside this load's 25 s ceiling too: a failure that is slow to arrive still gets its second look.
            if (noInternet) iad1tya.echo.music.utils.NetworkState.checkInternet()
            // On a network Android still calls VALIDATED, Android is asked to check it again (never on a VPN, rate-limited).
            if (noInternet) iad1tya.echo.music.utils.NetworkState.reportNoInternet()
        }.getOrNull() ?: run {
            val epoch = feedLackedInternetEpoch.value ?: return
            delay(iad1tya.echo.music.utils.AutoOfflinePolicy.OFFLINE_DEBOUNCE_MS)
            YouTube.home().onFailure {
                if (iad1tya.echo.music.playback.PlaybackErrorClassifier.isConnectivityCause(it) && unvalidatedMeansNoInternet() &&
                    epoch == iad1tya.echo.music.utils.NetworkState.epoch.value
                ) {
                    iad1tya.echo.music.utils.NetworkState.noteLackedInternet(epoch)
                }
            }.getOrNull() ?: return
        }
        feedLackedInternetEpoch.value = null
        iad1tya.echo.music.utils.NetworkState.noteLackedInternet(null)
        val filtered = page.copy(
            sections = page.sections.mapNotNull { section ->
                val filteredItems = section.items
                    .filterExplicit(hideExplicit)
                    .filterVideoSongs(hideVideoSongs)
                    .filterYoutubeShorts(hideYoutubeShorts)
                    .filterDisliked(dislikedNow, judgeAi = false)
                if (filteredItems.isEmpty()) null else section.copy(items = filteredItems)
            }
        )
        // The shelves are built before either value is published, and published first: the screen never pairs a new page
        // with the indexes of the old one. A chip that is open OR still loading keeps the feed in [previousHomePage] (the
        // page it goes back to), so the feed never lands under a mood's title or gets overwritten by the chip page.
        val shelves = if (YouTube.cookie != null) buildYtmShelves(filtered) else null
        // Row 2140: after the shelves, so «Volver a escuchar» keeps what the user played; the sections keep their places.
        val offered = filtered.copy(sections = filtered.sections.map { it.copy(items = it.items.filterDisliked(dislikedNow)) })
        ytmShelves.value = shelves
        if (selectedChip.value != null || isChipLoading.value) previousHomePage.value = offered else homePage.value = offered
    }

    private fun YTItem.ytmKind(): YtmItemKind = when (this) {
        is SongItem -> YtmItemKind.SONG
        is AlbumItem -> YtmItemKind.ALBUM
        is PlaylistItem -> YtmItemKind.PLAYLIST
        is com.music.innertube.models.ArtistItem -> YtmItemKind.ARTIST
        else -> YtmItemKind.OTHER
    }

    private suspend fun buildYtmShelves(page: HomePage): YtmHomeShelves {
        val sections = page.sections
        val plan = planYtmHome(sections.map { s -> YtmShelfShape(s.items.map { it.ytmKind() }, s.items.map { it.id }) })
        val forYou = plan.forYou?.let { i -> resolveFeedSongs(sections[i].items.filterIsInstance<SongItem>()) }.orEmpty()
        val excluded = discoverExclusions(
            plan.discover.flatMap { sections[it].items }.filterIsInstance<SongItem>().map { it.id },
        )
        val nothing = iad1tya.echo.music.dislike.DislikeStore.Disliked()
        return YtmHomeShelves(
            forYou = forYou.withoutKnownAi(),
            listenAgain = plan.listenAgain?.let { sections[it].items }.orEmpty(),
            mixes = plan.mixes?.let { sections[it].items }.orEmpty(),
            discover = plan.discover.map { i -> sections[i].items.filterNot { it is SongItem && it.id in excluded }.filterDisliked(nothing) },
            usedSections = plan.used,
        )
    }

    /** The hero card draws a [Song] row: store the feed's songs the same way the «Para ti» enrichment does (IGNORE insert). */
    private suspend fun resolveFeedSongs(items: List<SongItem>): List<Song> {
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
        val out = ArrayList<Song>(items.size)
        for (yt in items.distinctBy { it.id }) {
            if (yt.unavailable) continue
            runCatching { database.insert(yt.toMediaMetadata()) }
            val resolved = runCatching { database.song(yt.id).first() }.getOrNull() ?: continue
            if (hideVideoSongs && resolved.song.isVideo) continue
            out += resolved
        }
        return out
    }

    /**
     * «Videos musicales» of the new Inicio: up to four of the user's most-played or followed YouTube artists, each searched for its
     * videos without the user's account (a search he did not type, as row 997), interleaved one per artist so no artist fills the
     * shelf. Explicit and «No me gusta» apply as on every other shelf. Loaded once per Inicio load, by the network phase or by
     * the screen turning the shelf on, kept in the snapshot; a failed or empty search keeps what was there.
     */
    private suspend fun loadMusicVideos(hideExplicit: Boolean) {
        val fromTimeStamp = System.currentTimeMillis() - 86400000L * 30
        val artists = (database.mostPlayedArtists(fromTimeStamp, limit = 8).first() + database.artistsBookmarkedByCreateDateAsc().first())
            .filter { it.artist.isYouTubeArtist && it.artist.name.isNotBlank() }
            .distinctBy { it.id }
            .take(4)
        if (artists.isEmpty()) return
        val perArtist = coroutineScope {
            artists.map { artist ->
                async(Dispatchers.IO) {
                    YouTube.search(artist.artist.name, YouTube.SearchFilter.FILTER_VIDEO, anonymous = true).getOrNull()
                        ?.items.orEmpty()
                        .filterIsInstance<SongItem>()
                        // A result with no music-video type would draw as a square song card on a video shelf.
                        .filter { it.isVideoSong }
                        .filter { song -> song.artists.any { it.name.equals(artist.artist.name, ignoreCase = true) } }
                        .take(6)
                }
            }.awaitAll()
        }
        val dislikedNow = runCatching { dislikeStore.snapshot() }.getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
        val videos = buildList<SongItem> {
            for (i in 0 until (perArtist.maxOfOrNull { it.size } ?: 0)) perArtist.forEach { list -> list.getOrNull(i)?.let(::add) }
        }
            .filterExplicit(hideExplicit)
            .filterDisliked(dislikedNow)
            .filterIsInstance<SongItem>()
            .distinctBy { it.id }
            .take(20)
        if (videos.isNotEmpty()) musicVideos.value = videos
    }

    /** The new Inicio is showing (it says so itself, see [musicVideosShelfShown]) and videos are not hidden. */
    private suspend fun musicVideosWanted(): Boolean =
        musicVideosShelfShown.value && !context.dataStore.get(HideVideoSongsKey, false)

    /**
     * Called by the new Inicio with its own «is the shelf drawn» rule. The first time it turns true with nothing loaded (the
     * network phase may have run before the screen said so), the videos load once; later loads ride the network phase.
     */
    fun setMusicVideosShelfShown(shown: Boolean) {
        musicVideosShelfShown.value = shown
        if (!shown || musicVideos.value != null || iad1tya.echo.music.utils.LeanMode.isOn()) return
        viewModelScope.launch(Dispatchers.IO) {
            if (musicVideosWanted()) loadMusicVideosOnce(context.dataStore.get(HideExplicitKey, false))
        }
    }

    private suspend fun loadMusicVideosOnce(hideExplicit: Boolean) {
        if (musicVideosTried.get()) return
        if (!musicVideosLoading.compareAndSet(false, true)) return
        try {
            musicVideosTried.set(true)
            runCatching { loadMusicVideos(hideExplicit) }.onFailure { reportException(it) }
        } finally {
            musicVideosLoading.set(false)
        }
    }

    private suspend fun loadNetworkDataPhase() {
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)

        // Hard ceiling so a throttled/hung YouTube call (e.g. while a big Spotify import is hammering
        // the network) can NEVER leave the home stuck "loading forever" — whatever arrived in time is
        // shown, the rest is cancelled and the refresh spinner clears.
        //
        // Lean mode (registry 395): with the Performance mode the Home draws only SpeedDial, QuickPicks, the time-of-day
        // mix and the FIRST daily mix (`computeHomeSections`) — the community, similar-artist, YouTube-home and
        // new-release shelves are hidden, yet this phase still fetched all of them in parallel (network, CPU and the
        // RAM of the pages kept alive) at cold start, the worst moment on a weak phone. The three light shelves are
        // local; the daily mixes and the account playlists are kept.
        val lean = iad1tya.echo.music.utils.LeanMode.isOn()
        withTimeoutOrNull(25_000) {
        coroutineScope {
            launch(Dispatchers.IO) { getDailyMixes() }
            if (!lean && communityWanted()) launch(Dispatchers.IO) { loadCommunityPlaylists() }
            if (!lean) launch(Dispatchers.IO) { loadSimilarRecommendations() }
            if (!lean) launch(Dispatchers.IO) { fetchYouTubeHome() }
            if (!lean) launch(Dispatchers.IO) {
                YouTube.explore().onSuccess { page ->
                    // Owner: "Álbumes recién lanzados" must only show releases from subscribed /
                    // followed artists — not the global YTM explore dump.
                    val subscribed = database.subscribedArtistKeys()
                    explorePage.value = page.copy(
                        newReleaseAlbums = page.newReleaseAlbums
                            .filterExplicit(hideExplicit)
                            .filterToSubscribedArtists(subscribed),
                    )
                }.onFailure { reportException(it) }
            }
            if (YouTube.cookie != null) {
                launch(Dispatchers.IO) { loadAccountPlaylists() }
            }
            if (!lean && musicVideosWanted()) launch(Dispatchers.IO) { loadMusicVideosOnce(hideExplicit) }
        }
        }


        allYtItems.value = similarRecommendations.value?.flatMap { it.items }.orEmpty() +
                homePage.value?.sections?.flatMap { it.items }.orEmpty()
    }

    // The activity (and the accounts screen) hold their own instance only for the account name and photo: it never draws a shelf,
    // yet it ran this whole load beside Inicio's on every cold start. The shelves load once a screen collects them.
    @Volatile
    private var shelvesShown = false

    private suspend fun load() {
        if (!shelvesShown) {
            quickPicks.subscriptionCount.first { it > 0 }
            shelvesShown = true
        }
        iad1tya.echo.music.reco.AiMusic.knowledge(context)
        loadRunning.value = true
        try {
            loadFeed()
        } finally {
            loadRunning.value = false
        }
    }

    private suspend fun loadFeed() {
        isLoading.value = true
        feedLoadedAtMs = System.currentTimeMillis()
        musicVideosTried.set(false)
        val hasHistory = database.lastEvent().first() != null
        hasPlayHistory.value = hasHistory

        // Cold home: never played. Followed YouTube artists ARE a taste signal — seed similar shelves
        // from those bookmarks instead of staying empty until the first play.
        if (!hasHistory) {
            val bookmarkedYt = database.artistsBookmarkedByCreateDateAsc().first()
                .filter { it.artist.isYouTubeArtist }
            clearTasteShelvesForColdHome()
            isLoading.value = false
            if (YouTube.cookie != null) {
                runCatching { loadAccountPlaylists() }.onFailure { reportException(it) }
            }
            if (bookmarkedYt.isNotEmpty()) {
                // Prefer newly followed ids when the bookmark collector armed them.
                runCatching { loadSimilarRecommendations() }.onFailure { reportException(it) }
                runCatching { getNewFromArtists() }.onFailure { reportException(it) }
                allYtItems.value = similarRecommendations.value?.flatMap { it.items }.orEmpty()
            } else {
                allYtItems.value = emptyList()
            }
            saveSnapshot()
            return
        }

        // Guard EACH phase independently: a throw in the local phase must never skip the network phase (that
        // would drop the Similar/Community/Daily Discover/YouTube carousels — a regression). reportException
        // surfaces the failure without killing the load.
        runCatching { loadLocalDataPhase() }.onFailure { reportException(it) }
        isLoading.value = false

        runCatching { loadNetworkDataPhase() }.onFailure { reportException(it) }

        // The new taste shelves run LAST and fully isolated, so they can never delay or break the core load.
        // Lean mode: both feed shelves the Performance mode hides.
        if (!iad1tya.echo.music.utils.LeanMode.isOn()) {
            runCatching { getNewFromArtists() }.onFailure { reportException(it) }
            runCatching { getGenreMix() }.onFailure { reportException(it) }
        }

        saveSnapshot()
    }

    /** Empty every shelf that would otherwise be filled from onboarding/follows without play history. */
    private fun clearTasteShelvesForColdHome() {
        quickPicks.value = emptyList()
        dailyMixes.value = emptyList()
        recentlyPlayed.value = emptyList()
        timeOfDayMix.value = null
        forgottenFavorites.value = emptyList()
        keepListening.value = emptyList()
        similarRecommendations.value = emptyList()
        communityPlaylists.value = emptyList()
        homePage.value = null
        explorePage.value = null
        newFromArtists.value = emptyList()
        genreMix.value = null
        monthTop.value = emptyList() // Row 1673: no history, no «En repetición»
        oneYearAgo.value = emptyList() // Row 1680
        lastYearFavorites.value = null
        forgetTimeCapsule() // Row 1680 (fresh review): nor refilled from the day's cache
        musicVideos.value = null
        ytmShelves.value = null
        allLocalItems.value = emptyList()
        allYtItems.value = emptyList()
    }

    /**
     * Owner 2026-12-02: returning to Inicio more than [AURA_HOME_FEED_STALE_MS] after the last load reloads the feed shelves
     * (the personalised feed and the mixes); the rest stays as it is until a pull to refresh. Called when Inicio resumes:
     * one check per return, no timer.
     */
    fun reloadFeedIfStale() {
        // Also with the Performance mode on, a loaded feed or no play history: none of them loads the feed here.
        iad1tya.echo.music.utils.NetworkState.checkInternet()
        if (feedLacksInternet() && !iad1tya.echo.music.utils.NetworkState.validated.value) {
            refresh()
            return
        }
        val now = System.currentTimeMillis()
        if (!auraHomeFeedIsStale(feedLoadedAtMs, now)) return
        if (feedReloading || isLoading.value || isRefreshing.value || !hasPlayHistory.value) return
        feedReloading = true
        feedLoadedAtMs = now
        viewModelScope.launch(Dispatchers.IO) {
            try {
                runCatching { reloadFeedShelves() }.onFailure { reportException(it) }
                saveSnapshot()
            } finally {
                feedReloading = false
            }
        }
    }

    private suspend fun reloadFeedShelves() {
        played48hIds = played48hFrom(runCatching { database.recentEventsWithSong(3000).first() }.getOrDefault(emptyList()))
        refreshTiredSongs()
        val lean = iad1tya.echo.music.utils.LeanMode.isOn()
        withTimeoutOrNull(25_000) {
            coroutineScope {
                launch(Dispatchers.IO) { getDailyMixes() }
                if (!lean) launch(Dispatchers.IO) { fetchYouTubeHome() }
            }
        }
        if (!lean) runCatching { getGenreMix() }.onFailure { reportException(it) }
    }

    /** Cache the loaded home at process level so returning to Home / resuming restores it instantly. */
    private fun saveSnapshot() {
        val tasteEmpty = quickPicks.value.isNullOrEmpty() &&
            similarRecommendations.value.isNullOrEmpty() &&
            dailyMixes.value.isNullOrEmpty()
        // A failed enrichment with play history must not freeze an empty Home for the rest of the day.
        if (hasPlayHistory.value && tasteEmpty) {
            snapshot = null
            return
        }
        snapshot = HomeSnapshot(
            savedAtMs = System.currentTimeMillis(),
            quickPicks = quickPicks.value,
            dailyMixes = dailyMixes.value,
            recentlyPlayed = recentlyPlayed.value,
            timeOfDayMix = timeOfDayMix.value,
            forgottenFavorites = forgottenFavorites.value,
            keepListening = keepListening.value,
            similarRecommendations = similarRecommendations.value,
            accountPlaylists = accountPlaylists.value,
            homePage = homePage.value,
            explorePage = explorePage.value,
            communityPlaylists = communityPlaylists.value,
            newFromArtists = newFromArtists.value,
            genreMix = genreMix.value,
            musicVideos = musicVideos.value,
            ytmShelves = ytmShelves.value,
            allLocalItems = allLocalItems.value,
            allYtItems = allYtItems.value,
            tasteProfile = tasteProfile,
        )
    }

    companion object {
        /** Row 1673: how long «En repetición» waits for the history to settle before it reads it again. */
        private const val ON_REPEAT_REFRESH_DEBOUNCE_MS = 2_000L

        /** The account request's waits between tries (null: the last try), owner 2026-12-17 («solo dice Guest»). */
        private val ACCOUNT_INFO_RETRY_MS: List<Long?> = listOf(3_000L, 10_000L, 30_000L, 60_000L, null)

        /** Row 1434: how long Inicio's fit knowledge and taste ([homeFitBase]) are reused before they are read again. */
        private const val HOME_FIT_TTL_MS = 15 * 60_000L

        @Volatile
        private var homeFit: HomeFitBase? = null
        private val homeFitLock = kotlinx.coroutines.sync.Mutex()

        /** Row 1437: «Para ti» below this many songs takes back the ones only their language held out. */
        private const val QUICK_PICKS_MIN = 10

        /** Row 1434: the most seeds «Para ti» reads to judge its local pool. */
        private const val QUICK_PICKS_SEED_CAP = 40

        // Process-level snapshot of the loaded home. A recreated ViewModel (returning to the Home tab
        // or resuming the app from the background) restores from this INSTANTLY and does NOT auto-reload
        // — after that, refreshing is manual (pull to refresh). Only a cold app start (fresh process =
        // null snapshot) loads from scratch. Exception: if the snapshot is from a PREVIOUS calendar
        // day, treat it as missing so "Para ti" / mixes rotate without requiring pull-to-refresh
        // (Xiaomi/etc. keep the process alive for days with a frozen snapshot). Owner 2026-12-02: the feed shelves (the
        // personalised feed and the mixes) also reload when Inicio comes back after 4 h ([reloadFeedIfStale]).
        @Volatile
        private var snapshot: HomeSnapshot? = null

        // Row 1680: the time capsule's two reads, kept for the day they were made (filtered again on each load).
        private class CapsuleCache(val day: LocalDate, val oneYearAgo: List<Song>, val lastYear: List<Song>)

        @Volatile
        private var capsuleCache: CapsuleCache? = null

        // Row 1680 (fresh review): moves on each [forgetTimeCapsule]; a read begun before it never fills the cache or the shelves.
        private val capsuleGeneration = java.util.concurrent.atomic.AtomicInteger()
        private val capsuleLock = Any()

        /** Row 1680 (fresh review): the listening history was cleared (or Inicio emptied for a cold start): the day's capsule goes too. */
        fun forgetTimeCapsule() {
            synchronized(capsuleLock) {
                capsuleGeneration.incrementAndGet()
                capsuleCache = null
            }
        }

        private class HomeSnapshot(
            val savedAtMs: Long,
            val quickPicks: List<Song>?,
            val dailyMixes: List<DailyMix>?,
            val recentlyPlayed: List<Song>?,
            val timeOfDayMix: TimeOfDayMix?,
            val forgottenFavorites: List<Song>?,
            val keepListening: List<LocalItem>?,
            val similarRecommendations: List<SimilarRecommendation>?,
            val accountPlaylists: List<PlaylistItem>?,
            val homePage: HomePage?,
            val explorePage: ExplorePage?,
            val communityPlaylists: List<CommunityPlaylistItem>?,
            val newFromArtists: List<AlbumItem>?,
            val genreMix: GenreMix?,
            val musicVideos: List<SongItem>?,
            val ytmShelves: YtmHomeShelves?,
            val allLocalItems: List<LocalItem>,
            val allYtItems: List<YTItem>,
            val tasteProfile: iad1tya.echo.music.reco.TasteProfile?,
        ) {
            fun isSameLocalDay(nowMs: Long = System.currentTimeMillis()): Boolean {
                val zone = ZoneId.systemDefault()
                val savedDay = java.time.Instant.ofEpochMilli(savedAtMs).atZone(zone).toLocalDate()
                val today = java.time.Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
                return savedDay == today
            }
        }
    }

    private val _isLoadingMore = MutableStateFlow(false)
    fun loadMoreYouTubeItems(continuation: String?) {
        if (continuation == null || homePage.value?.continuation != continuation) return
        if (!_isLoadingMore.compareAndSet(expect = false, update = true)) return

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
                val dislikedNow = runCatching { dislikeStore.snapshot() }.getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
                val nextSections = YouTube.home(continuation).getOrNull() ?: return@launch
                if (homePage.value?.continuation != continuation) return@launch

                val published = homePage.value?.sections.orEmpty()
                homePage.value = nextSections.copy(
                    chips = homePage.value?.chips,
                    sections = (published + nextSections.sections).mapIndexedNotNull { index, section ->
                        val filteredItems = section.items.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs).filterYoutubeShorts(hideYoutubeShorts)
                            .let { if (index < published.size) it else it.filterDisliked(dislikedNow) }
                        // Row 2140 review: a published section keeps its place even when empty (YtmHomeShelves.usedSections are indexes).
                        if (filteredItems.isEmpty() && (index >= published.size || selectedChip.value != null)) null else section.copy(items = filteredItems)
                    }
                )
            } finally {
                _isLoadingMore.value = false
            }
        }
    }

    fun toggleChip(chip: HomePage.Chip?) {
        if (chip == null || chip == selectedChip.value && previousHomePage.value != null) {
            homePage.value = previousHomePage.value
            previousHomePage.value = null
            selectedChip.value = null
            chipError.value = null
            isChipLoading.value = false
            return
        }

        if (selectedChip.value == null) {
            previousHomePage.value = homePage.value
        }

        // Set before the coroutine starts: a feed reload that lands meanwhile already sees a chip on its way.
        isChipLoading.value = true
        viewModelScope.launch(Dispatchers.IO) {
            chipError.value = null
            try {
                val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
                val dislikedNow = runCatching { dislikeStore.snapshot() }.getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
                val result = YouTube.home(params = chip.endpoint?.params)
                val nextSections = result.getOrNull()
                if (nextSections == null) {
                    chipError.value = result.exceptionOrNull()?.message ?: "Could not load mood"
                    reportException(result.exceptionOrNull() ?: IllegalStateException("Mood home failed"))
                    return@launch
                }

                val chipPage = nextSections.copy(
                    chips = (previousHomePage.value ?: homePage.value)?.chips,
                    sections = nextSections.sections.map { section ->
                        section.copy(
                            items = section.items.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs).filterYoutubeShorts(hideYoutubeShorts)
                                .filterDisliked(dislikedNow),
                        )
                    }
                )
                // The chip first, then its page: the screen never draws a mood page as the feed.
                selectedChip.value = chip
                homePage.value = chipPage
            } finally {
                isChipLoading.value = false
            }
        }
    }

    private suspend fun loadAccountPlaylists() {
        val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
        YouTube.library("FEmusic_liked_playlists").completed().onSuccess {
            accountPlaylists.value = it.items.filterIsInstance<PlaylistItem>()
                .filterNot { it.id == "SE" }
                .filterYoutubeShorts(hideYoutubeShorts)
        }.onFailure {
            reportException(it)
        }
    }

    fun refresh() {
        if (isRefreshing.value) return
        // Audit phase 2 (2026-12-17): a failed first chip tap leaves its message on the normal home; a refresh clears it.
        if (selectedChip.value == null) chipError.value = null
        viewModelScope.launch(Dispatchers.IO) {
            try {
                isRefreshing.value = true
                // Guard like the init-block load: a throw here must not kill the manual refresh silently.
                runCatching { load() }.onFailure { reportException(it) }
            } finally {
                isRefreshing.value = false
            }
        }
        
        viewModelScope.launch(Dispatchers.IO) {
            // Row 1652: the activity's instance also refreshes when the network comes back; only a drawn one syncs.
            quickPicks.subscriptionCount.first { it > 0 }
            syncUtils.tryAutoSync()
        }
    }

    init {

        // Row 1673 (fresh review): «En repetición» stays live like the shelf it replaced — recomputed when a listen is added, the
        // history is cleared or «ocultar vídeos» changes, also after a same-day snapshot restore (which does not reload). One
        // bounded read per change, debounced; no polling.
        watchOnRepeat()

        // Runs on BOTH paths (snapshot restore and cold load): the stale-tile fix must not depend
        // on which way the home came up.
        refreshSpeedDialThumbnails()

        // Owner 2026-12-17 («soluciónalo también»): a «No me gusta» takes its song, album, artist or list off Home at
        // once, from what is already on screen (no reload, no network).
        viewModelScope.launch {
            dislikeStore.disliked.distinctUntilChanged().collect { d -> if (!d.isEmpty) pruneDisliked(d) }
        }

        val restored = snapshot?.takeIf { it.isSameLocalDay() }
        if (restored != null) {
            // Returning to Home / resuming the app: restore the already-loaded home instantly and DON'T
            // auto-reload (the user refreshes manually). Only a cold app start — or a snapshot from a
            // previous calendar day — loads from scratch so recommendations actually rotate.
            quickPicks.value = restored.quickPicks
            dailyMixes.value = restored.dailyMixes
            recentlyPlayed.value = restored.recentlyPlayed
            timeOfDayMix.value = restored.timeOfDayMix
            forgottenFavorites.value = restored.forgottenFavorites
            keepListening.value = restored.keepListening
            similarRecommendations.value = restored.similarRecommendations
            accountPlaylists.value = restored.accountPlaylists
            homePage.value = restored.homePage
            explorePage.value = restored.explorePage
            communityPlaylists.value = restored.communityPlaylists
            newFromArtists.value = restored.newFromArtists
            genreMix.value = restored.genreMix
            musicVideos.value = restored.musicVideos
            ytmShelves.value = restored.ytmShelves
            feedLoadedAtMs = restored.savedAtMs
            allLocalItems.value = restored.allLocalItems
            allYtItems.value = restored.allYtItems
            tasteProfile = restored.tasteProfile
            // Row 1680: the time capsule is not in the snapshot; the day's cache makes this free after the first read.
            viewModelScope.launch(Dispatchers.IO) { loadTimeCapsule() }
            // Stale process snapshot may still hold onboarding-seeded taste from before cold-home.
            // Re-check lastEvent: no history → wipe taste shelves (keep account/speed-dial bits).
            viewModelScope.launch(Dispatchers.IO) {
                val hasHistory = database.lastEvent().first() != null
                hasPlayHistory.value = hasHistory
                if (!hasHistory) {
                    val hasBookmarks = database.artistsBookmarkedByCreateDateAsc().first()
                        .any { it.artist.isYouTubeArtist }
                    if (!hasBookmarks) {
                        clearTasteShelvesForColdHome()
                        snapshot = HomeSnapshot(
                            savedAtMs = System.currentTimeMillis(),
                            quickPicks = quickPicks.value,
                            dailyMixes = dailyMixes.value,
                            recentlyPlayed = recentlyPlayed.value,
                            timeOfDayMix = timeOfDayMix.value,
                            forgottenFavorites = forgottenFavorites.value,
                            keepListening = keepListening.value,
                            similarRecommendations = similarRecommendations.value,
                            accountPlaylists = accountPlaylists.value,
                            homePage = homePage.value,
                            explorePage = explorePage.value,
                            communityPlaylists = communityPlaylists.value,
                            newFromArtists = newFromArtists.value,
                            genreMix = genreMix.value,
                            musicVideos = musicVideos.value,
                            ytmShelves = ytmShelves.value,
                            allLocalItems = allLocalItems.value,
                            allYtItems = allYtItems.value,
                            tasteProfile = tasteProfile,
                        )
                    } else if (similarRecommendations.value.isNullOrEmpty()) {
                        snapshot = null
                        runCatching { load() }.onFailure { reportException(it) }
                    }
                }
            }
            // The snapshot can carry a stale time-of-day bucket ("Mix de la mañana" restored at 22:00
            // and kept indefinitely, since restore skips the auto-reload). Recompute bucket + seed for
            // the current hour/day from the pools just restored above — pure in-memory reshuffle, no
            // queries/network. If the restored pool is too small, the guard inside keeps the old mix.
            // Row 1622: a mix already leaned on this part of the day's listening is kept as it is (same day, same bucket, same
            // seed); otherwise it is rebuilt at once as before, then leaned on the hour's listening once that is read (IO).
            val mixHour = java.time.LocalTime.now().hour
            val restoredMix = restored.timeOfDayMix
            if (restoredMix?.byHour != true || restoredMix.bucket != iad1tya.echo.music.reco.TimeOfDayTaste.bucketOf(mixHour) ||
                restoredMix.day != LocalDate.now().dayOfYear
            ) {
                buildTimeOfDayMix(hour = mixHour)
                viewModelScope.launch(Dispatchers.IO) {
                    val hourSongs = hourFavorites(mixHour)
                    if (hourSongs.songs.isNotEmpty()) buildTimeOfDayMix(hourSongs, mixHour)
                }
            }
        } else {
            if (snapshot != null && restored == null) snapshot = null
            feedLoadedAtMs = System.currentTimeMillis()
            viewModelScope.launch(Dispatchers.IO) {
                context.dataStore.data
                    .map { it[InnerTubeCookieKey] }
                    .distinctUntilChanged()
                    .first()

                // Guard the initial load so a transient exception (e.g. a throttled DB/network read)
                // can't silently kill the coroutine and leave the home blank until the app is restarted.
                runCatching { load() }.onFailure { reportException(it) }
            }
        }

        // Onboarding completing used to reload so picked artists seeded Home immediately. That was a
        // placebo for users who never played: taste shelves now require play history (see load()).
        // Still reload once so cold-home empties / account bits settle after onboarding writes bookmarks.
        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.data
                .map { it[OnboardingArtistsDoneKey] ?: false }
                .distinctUntilChanged()
                .drop(1) // ignore the current value; only react to onboarding completing this session
                .filter { it }
                .collect {
                    snapshot = null
                    runCatching { load() }.onFailure { reportException(it) }
                }
        }

        // Rebuild Home when followed/subscribed artists change (subscribe is a taste signal even
        // before the first play). Pin newly added ids so similar shelves prefer them.
        viewModelScope.launch(Dispatchers.IO) {
            database.artistsBookmarkedByCreateDateAsc()
                .map { artists -> artists.map { it.id }.toSet() }
                .distinctUntilChanged()
                .collectLatest { newIds ->
                    val prev = previousBookmarkIds
                    val added = newIds - prev
                    previousBookmarkIds = newIds
                    // Baseline the first emission without a reload storm (even if empty).
                    if (!bookmarkBaselineReady) {
                        bookmarkBaselineReady = true
                        return@collectLatest
                    }
                    if (added.isNotEmpty()) pinnedBookmarkArtistIds = added
                    // HALLAZGO-060: during the post-login sync storm each 300-row block mutates
                    // this flow, and the reload used to land MID-sync — a full home rebuild
                    // fighting the sync's own DB writes + Room invalidations for the main thread
                    // (owner read it as "todo trabado" right after signing in). Wait until no
                    // sync is active before rebuilding; suspending on the StateFlow costs zero
                    // CPU, and collectLatest still collapses any further bookmark emissions into
                    // this same wait so exactly one reload runs once the sync settles.
                    if (anySyncActive(syncUtils.syncState.value)) {
                        syncUtils.syncState.first { !anySyncActive(it) }
                    }
                    delay(600)
                    snapshot = null
                    runCatching { load() }.onFailure { reportException(it) }
                }
        }

        // After the first play (and a few follow-ups while quickPicks stays empty), reload so taste
        // shelves fill even when the first seed was local or the first network call failed.
        viewModelScope.launch(Dispatchers.IO) {
            var emptyRetries = 0
            database.lastEvent()
                .map { it?.song?.id }
                .distinctUntilChanged()
                .drop(1)
                .collect { songId ->
                    if (songId == null) return@collect
                    hasPlayHistory.value = true
                    if (!quickPicks.value.isNullOrEmpty()) {
                        emptyRetries = 0
                        return@collect
                    }
                    if (emptyRetries >= 3) return@collect
                    emptyRetries++
                    delay(600)
                    snapshot = null
                    runCatching { load() }.onFailure { reportException(it) }
                }
        }

        viewModelScope.launch(Dispatchers.IO) {
            // Row 1652: only in the instance a screen draws (see [shelvesShown]), not in the activity's avatar-only one.
            quickPicks.subscriptionCount.first { it > 0 }
            syncUtils.tryAutoSync()
        }

        viewModelScope.launch {
            iad1tya.echo.music.utils.NetworkState.validated.drop(1).collect { validated ->
                if (validated && feedLacksInternet()) refresh()
            }
        }

        // The screens went back online by another proof (a song resolved, the check was answered, «Reintentar en línea»): the
        // feed that failed is asked again.
        viewModelScope.launch {
            iad1tya.echo.music.utils.NetworkState.lackedInternetEpoch.drop(1).collect { lacked ->
                if (lacked == null && feedLackedInternetEpoch.value != null) refresh()
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.data
                .map { it[InnerTubeCookieKey] }
                // Audit phase 2 (2026-12-17): every DataStore write (volume, shuffle, any setting) re-emitted the same
                // cookie and fired an account request; only a changed cookie needs one.
                .distinctUntilChanged { old, new -> iad1tya.echo.music.utils.isSameSession(old, new) }
                // Owner 2026-12-17 (stable 2.0.76: «me dejó a todos como invitados… solo dice Guest, pero en Cuentas sale
                // logueado»): with one request per cookie, a first request that failed (no network yet at launch) left
                // «Guest» for good. The stored name shows at once, the request is retried, and a new cookie cancels it.
                .collectLatest { cookie ->

                    lastProcessedCookie = cookie
                    isProcessingAccountData = true

                    try {
                        if (cookie != null && cookie.isNotEmpty()) {

                            
                            YouTube.cookie = cookie

                            if (accountName.value == "Guest") {
                                runCatching { context.dataStore.get(AccountNameKey, "") }.getOrDefault("")
                                    .takeIf { it.isNotBlank() }?.let { accountName.value = it }
                            }
                            for (wait in ACCOUNT_INFO_RETRY_MS) {
                                val result = YouTube.accountInfo()
                                result.onSuccess { info ->
                                    accountName.value = info.name
                                    accountImageUrl.value = info.thumbnailUrl
                                }
                                if (result.isSuccess) break
                                result.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it }
                                if (wait == null) {
                                    result.exceptionOrNull()?.let { reportException(it) }
                                    break
                                }
                                delay(wait)
                            }
                        } else {
                            accountName.value = "Guest"
                            accountImageUrl.value = null
                            accountPlaylists.value = null
                        }
                    } finally {
                        isProcessingAccountData = false
                    }
                }
        }

        
        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.data
                .map { it[HideYoutubeShortsKey] ?: false }
                .distinctUntilChanged()
                .collect {
                    if (YouTube.cookie != null && accountPlaylists.value != null) {
                        loadAccountPlaylists()
                    }
                }
        }
    }
}

/** Fewer songs than this in the library: no mix to speak of, the tile falls back to one random song + its radio. */
private const val MIN_TASTE_MIX_POOL = 10
