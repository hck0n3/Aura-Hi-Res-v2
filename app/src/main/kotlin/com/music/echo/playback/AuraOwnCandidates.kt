package iad1tya.echo.music.playback

import androidx.media3.common.MediaItem
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.queues.filterExplicit
import iad1tya.echo.music.playback.queues.filterNonMusicForAutoQueue
import iad1tya.echo.music.playback.queues.filterVideoSongs
import iad1tya.echo.music.reco.AuraCandidates
import iad1tya.echo.music.reco.DeezerRelated
import iad1tya.echo.music.reco.ListenBrainzSimilar
import iad1tya.echo.music.reco.RequestBudget
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/** The longest a batch waits for Aura's own songs; past it, the batch goes on with what YouTube gave. */
private const val OWN_WAIT_MS = 4_000L

/** Artists whose song search is kept for the session (each is one request the first time only). */
private const val OWN_CACHE_ARTISTS = 60

/**
 * Owner 2026-12-20 («Aura propone la mitad», «siempre, también con datos»): what the smart queue remembers for Aura's own half of
 * each batch. One player service, so one state.
 */
internal object AuraOwnState {
    /** Each artist's song search (key → songs), for the session. */
    val songsByArtist = object : LinkedHashMap<String, List<MediaItem>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<MediaItem>>?) = size > OWN_CACHE_ARTISTS
    }

    /** Artists searched for the latest batches, most recent last (the rotation). */
    val recentArtists = ArrayList<String>()

    /** Ids Aura already offered in this queue: never offered twice. */
    val offered = HashSet<String>()
    var generation = -1

    /** At most 12 song searches a minute, whatever asks. */
    val budget = RequestBudget(limit = 12, windowMs = 60_000L)

    @Synchronized
    fun forGeneration(g: Int) {
        if (g != generation) {
            generation = g
            offered.clear()
            recentArtists.clear()
        }
    }
}

/**
 * [theirs] (a batch of YouTube's radio for the queue that follows [seedArtists]) with Aura's own proposals woven in one and one
 * ([AuraCandidates.interleave]). Nothing is woven in for a batch that does not follow a single style of its own: a Home mood,
 * an autoplay chip, or a «Pedir música» list of one artist. Every gate after this one still applies to all of it. Never logs a
 * name: only counts.
 */
internal suspend fun MusicService.withAuraOwnCandidates(
    theirs: List<MediaItem>,
    seedArtists: List<String>,
    originContextId: String?,
    site: String,
): List<MediaItem> {
    if (activeMoodParams != null || exactStyle.chipSteered) return theirs
    if (iad1tya.echo.music.playlistimport.RequestArtistTargets.get(originContextId) != null) return theirs
    val seeds = seedArtists.map { it.trim() }.filter { it.isNotBlank() }.distinct()
    if (seeds.isEmpty()) return theirs
    val ours = try {
        withTimeoutOrNull(OWN_WAIT_MS) { auraOwnSongs(seeds, theirs) }.orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }
    if (ours.isEmpty()) {
        Timber.tag(MusicService.TAG).i("AURA_OWN site=%s own=0 theirs=%d", site, theirs.size)
        return theirs
    }
    synchronized(AuraOwnState) { ours.forEach { AuraOwnState.offered.add(it.mediaId) } }
    Timber.tag(MusicService.TAG).i("AURA_OWN site=%s own=%d theirs=%d", site, ours.size, theirs.size)
    return AuraCandidates.interleave(theirs, ours) { it.mediaId }
}

/** Aura's proposals for one batch: songs of artists similar to [seeds] (liked ones first), unheard and not offered yet. */
private suspend fun MusicService.auraOwnSongs(seeds: List<String>, theirs: List<MediaItem>): List<MediaItem> = withContext(Dispatchers.IO) {
    AuraOwnState.forGeneration(queueGeneration)
    // The answers stored before are read now; the ones missing are asked here, so even a new artist's first batch has them.
    runCatching { DeezerRelated.ensure(this@auraOwnSongs, seeds) }
    runCatching { ListenBrainzSimilar.ensure(this@auraOwnSongs, seeds) }
    val related = (DeezerRelated.relatedOf(this@auraOwnSongs, seeds) + ListenBrainzSimilar.relatedOf(this@auraOwnSongs, seeds)).toList()
    if (related.isEmpty()) return@withContext emptyList()
    val profile = runCatching { tasteProfile() }.getOrNull()
    val recent = synchronized(AuraOwnState) { AuraOwnState.recentArtists.toList() }
    val artists = AuraCandidates.pickArtists(
        related = related.sorted(),
        seeds = seeds,
        weight = { name -> profile?.artistWeight(name) ?: 0.0 },
        recent = recent,
    )
    if (artists.isEmpty()) return@withContext emptyList()
    val hideExplicit = dataStore.get(HideExplicitKey, false)
    val hideVideos = dataStore.get(HideVideoSongsKey, false) || dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)
    val theirIds = theirs.mapTo(HashSet()) { it.mediaId }
    val queued = withContext(Dispatchers.Main) { liveQueueSnapshot(afterCurrent = false) }
    val out = ArrayList<MediaItem>()
    for (artist in artists) {
        val songs = synchronized(AuraOwnState) { AuraOwnState.songsByArtist[artist] } ?: run {
            if (!AuraOwnState.budget.tryTake()) return@run null
            val found = YouTube.search(artist, YouTube.SearchFilter.FILTER_SONG).getOrNull()?.items.orEmpty()
                .filterIsInstance<SongItem>()
                .filter { s -> !s.unavailable && s.artists.any { DeezerRelated.key(it.name) == artist } }
                .map { it.toMediaItem() }
            synchronized(AuraOwnState) { AuraOwnState.songsByArtist[artist] = found }
            found
        } ?: continue
        synchronized(AuraOwnState) {
            AuraOwnState.recentArtists.remove(artist)
            AuraOwnState.recentArtists.add(artist)
        }
        val offered = synchronized(AuraOwnState) { AuraOwnState.offered.toSet() }
        songs.filterExplicit(hideExplicit)
            .filterVideoSongs(hideVideos)
            .filterNonMusicForAutoQueue()
            .filter { mi ->
                mi.mediaId !in theirIds && mi.mediaId !in offered && mi.mediaId !in out.map { it.mediaId } &&
                    !iad1tya.echo.music.utils.UnavailableSongs.isUnavailable(mi.mediaId) && !mi.isHeardForSmartQueue(queued)
            }
            .take(AuraCandidates.SONGS_PER_ARTIST)
            .let(out::addAll)
    }
    // One artist after another would come in a row: spread them, one song of each in turn.
    out.groupBy { it.metadata?.artists?.firstOrNull()?.name?.lowercase() }.values
        .let { groups -> (0 until (groups.maxOfOrNull { it.size } ?: 0)).flatMap { i -> groups.mapNotNull { it.getOrNull(i) } } }
}
