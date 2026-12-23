package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.dislike.DislikeMatch
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.NoRepeatKey
import iad1tya.echo.music.playback.SmartMix
import iad1tya.echo.music.playback.SmartMixWeave
import iad1tya.echo.music.reco.AiMusic
import iad1tya.echo.music.reco.GenreCache
import iad1tya.echo.music.reco.SuggestionFit
import iad1tya.echo.music.reco.SuggestionMemory
import iad1tya.echo.music.utils.UnavailableSongs
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.isLocalMediaId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.random.Random

/**
 * Registry row 2082 — «Mezcla inteligente» of «Me gusta»: the same rules as an own list's mix
 * ([LocalPlaylistViewModel.buildSmartMix], [SmartMixWeave]) for a list with no playlist row. It has no suggestions of its own
 * on screen to start from, so it takes the songs related to a random handful of liked ones, stored first and online after.
 */
@HiltViewModel
class LikedSmartMixViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val dislikeStore: DislikeStore,
) : ViewModel() {
    private val _building = MutableStateFlow(false)

    /** True while [build] works: «Aleatorio» shows it and takes no second request. */
    val building: StateFlow<Boolean> = _building

    /** As [LocalPlaylistViewModel.buildSmartMix]: [onReady] gets the queue and how many of it are suggestions. */
    fun build(
        songs: List<Song>,
        heardIds: Set<String>,
        isFullyCached: (String) -> Boolean,
        onReady: (items: List<MediaItem>, suggestions: Int) -> Unit,
    ) {
        if (_building.value) return
        _building.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val prefs = context.dataStore.data.first()
                val hideVideos = (prefs[HideVideoSongsKey] ?: false) || (prefs[DataSaverEnabledKey] ?: false)
                val hideExplicit = prefs[HideExplicitKey] ?: false
                val unavailableIds = UnavailableSongs.ids.value
                val playable = SmartMixWeave.playableOwn(
                    songs,
                    id = { it.id },
                    isHidden = { hideVideos && it.song.isVideo },
                    isUnavailable = { it in unavailableIds && !isFullyCached(it) },
                )
                val own = SmartMixWeave.orderOwn(
                    playable,
                    heard = { it.id in heardIds },
                    artistOf = { song -> song.artists.firstOrNull()?.let { it.id.ifBlank { it.name } } },
                    random = Random.Default,
                )
                val allHeard = own.isEmpty() && playable.isNotEmpty()
                val k = if (allHeard) SmartMixWeave.MAX_SUGGESTIONS else SmartMixWeave.suggestionCount(own.size)
                val suggestions = if (k == 0) {
                    emptyList()
                } else {
                    try {
                        val found = suggestions(songs, k, hideVideos, hideExplicit)
                        AiMusic.without(context, found, "liked_mix", AI_NOTES_WAIT_MS) { mi -> mi.metadata?.let { AiMusic.track(it) } }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        emptyList()
                    }
                }
                val items = if (allHeard) {
                    suggestions
                } else {
                    val tempos = measuredTempos(context)
                    SmartMixWeave.smoothTempo(
                        SmartMixWeave.weave(own.map { it.toMediaItem() }, suggestions),
                        tempoOf = { if (SmartMix.isSuggestion(it)) null else tempos[it.mediaId] },
                        artistOf = { it.metadata?.artists?.firstOrNull()?.name?.lowercase() },
                    )
                }
                withContext(Dispatchers.Main) { onReady(items, items.size - own.size) }
            } finally {
                _building.value = false
            }
        }
    }

    /**
     * Up to [limit] new songs marked as suggestions: related to [LOCAL_SEEDS] random liked songs (stored relations, then what
     * this process already fetched), and only when those fall short at most [ONLINE_SEEDS] more lookups. Never a liked, library
     * or heard song, one turned down for «Me gusta», «No me gusta», unavailable, or one the liked songs say does not fit.
     */
    private suspend fun suggestions(liked: List<Song>, limit: Int, hideVideos: Boolean, hideExplicit: Boolean): List<MediaItem> {
        val disliked = runCatching { dislikeStore.snapshot() }.getOrDefault(DislikeStore.Disliked())
        val rejected = runCatching { SuggestionMemory.rejected(SuggestionMemory.read(context), PlaylistEntity.LIKED_PLAYLIST_ID) }
            .getOrDefault(emptySet())
        val excluded = liked.mapTo(HashSet()) { it.id } + rejected
        val titles = liked.associate { it.id to it.song.title }
        // What the user likes is a taste, not one style: every style and language really present is kept (rows 1412, 1430).
        val profile = runCatching {
            SuggestionFit.profileOf(
                liked.map(::songFitEntry),
                GenreCache.snapshot(context),
                knowledge = SuggestionFit.storedKnowledge(context),
                styleShare = SuggestionFit.TASTE_STYLE_SHARE,
                taste = true,
            )
        }.getOrNull()?.takeIf { it.judges }
        val takenKeys = liked.mapTo(HashSet()) { NoRepeatKey.queueOf(it.song.title, it.artists.firstOrNull()?.name) }
        val picked = ArrayList<MediaItem>()
        // Row 2140: a mix brings no AI-generated music.
        var aiMusic = AiMusic.knowledge(context)

        fun <T> pick(
            bySeed: Map<String, List<T>>,
            id: (T) -> String,
            artistOf: (T) -> String?,
            key: (T) -> String,
            fits: (T) -> Boolean,
            isOwned: (T) -> Boolean,
            isDisliked: (T) -> Boolean,
            isHidden: (T) -> Boolean,
            toItem: (T) -> MediaItem,
        ) {
            val candidates = SmartMixWeave.blend(bySeed.values.toList(), id, artistOf)
                .filter { key(it) !in takenKeys }
                .distinctBy(key)
                .filter(fits)
            val more = SmartMixWeave.pickSuggestions(
                candidates = candidates,
                limit = limit - picked.size,
                id = id,
                excludedIds = excluded + picked.map { it.mediaId },
                isOwned = isOwned,
                isDisliked = isDisliked,
                isUnavailable = { UnavailableSongs.isUnavailable(it) },
                isHidden = isHidden,
            )
            more.forEach {
                takenKeys += key(it)
                picked += toItem(it)
            }
            SmartMix.rememberReasons(
                more.map(id),
                more.mapNotNull { song ->
                    bySeed.entries.firstOrNull { (_, list) -> list.any { id(it) == id(song) } }
                        ?.let { titles[it.key] }
                        ?.let { id(song) to it }
                }.toMap(),
            )
        }

        fun pickOnline(bySeed: Map<String, List<SongItem>>) = pick(
            bySeed,
            id = { it.id },
            artistOf = { it.artists.firstOrNull()?.name },
            key = { NoRepeatKey.queueOf(it.title, it.artists.firstOrNull()?.name) },
            fits = { profile == null || SuggestionFit.fits(profile, songFitEntry(it)) },
            isOwned = { item ->
                database.getSongByIdBlocking(item.id)?.song?.let { it.liked || it.inLibrary != null || it.totalPlayTime > 0 } == true
            },
            isDisliked = { item ->
                aiMusic.isAi(item) || DislikeMatch.isDisliked(disliked, item.id, item.artists.map { it.id }, item.album?.id, item.title, item.artists.firstOrNull()?.name)
            },
            isHidden = { (hideVideos && it.toMediaMetadata().isVideoSong) || (hideExplicit && it.explicit) },
            toItem = { it.toMediaMetadata().copy(smartMixSuggestion = true).toMediaItem() },
        )

        // A file on the phone or in the cloud has no related songs.
        val seeds = liked.map { it.id }.filterNot { it.isLocalMediaId() }.shuffled()
        pick(
            seeds.take(LOCAL_SEEDS).associateWith { database.relatedSongs(it) },
            id = { it.id },
            artistOf = { it.artists.firstOrNull()?.name },
            key = { NoRepeatKey.queueOf(it.song.title, it.artists.firstOrNull()?.name) },
            fits = { profile == null || SuggestionFit.fits(profile, songFitEntry(it)) },
            isOwned = { it.song.liked || it.song.inLibrary != null || it.song.totalPlayTime > 0 },
            isDisliked = { aiMusic.isAi(AiMusic.track(it)) || DislikeMatch.isDisliked(disliked, it) },
            isHidden = { (hideVideos && it.song.isVideo) || (hideExplicit && it.song.explicit) },
            toItem = { it.toMediaMetadata().copy(smartMixSuggestion = true).toMediaItem() },
        )
        if (picked.size >= limit) return picked
        val known = LinkedHashMap<String, List<SongItem>>()
        seeds.forEach { seed -> RelatedSeedMemo.get(seed)?.let { known[seed] = it } }
        pickOnline(known)
        if (picked.size >= limit) return picked
        // Bounded: the user is waiting for music. What has not arrived by then is simply not used.
        val fetched = java.util.concurrent.ConcurrentHashMap<String, List<SongItem>>()
        withTimeoutOrNull(ONLINE_TIMEOUT_MS) {
            coroutineScope {
                seeds.filter { it !in known }.take(ONLINE_SEEDS).map { seed ->
                    async { fetched[seed] = runCatching { related(seed) }.getOrDefault(emptyList()) }
                }.awaitAll()
            }
        }
        aiMusic = AiMusic.learn(context, fetched.values.flatten().map { AiMusic.track(it) }, AI_NOTES_WAIT_MS)
        pickOnline(fetched.toMap())
        return picked
    }

    /** YouTube's related songs of [seedId]; only a complete answer is kept for the process ([RelatedSeedMemo]). */
    private suspend fun related(seedId: String): List<SongItem> {
        val next = YouTube.next(WatchEndpoint(videoId = seedId)).getOrNull()
        val endpoint = next?.relatedEndpoint
        val related = endpoint?.let { YouTube.related(it).getOrNull() }
        val items = (next?.items.orEmpty() + related?.songs.orEmpty()).distinctBy { it.id }
        AiMusic.prefetch(context, items.map { AiMusic.track(it) })
        if (next != null && (endpoint == null || related != null)) RelatedSeedMemo.put(seedId, items)
        return items
    }

    private companion object {
        const val LOCAL_SEEDS = 12
        const val ONLINE_SEEDS = 3
        const val AI_NOTES_WAIT_MS = 1_000L
        const val ONLINE_TIMEOUT_MS = 5_000L
    }
}
