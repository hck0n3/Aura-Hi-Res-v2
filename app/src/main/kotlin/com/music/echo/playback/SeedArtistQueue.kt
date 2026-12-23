package iad1tya.echo.music.playback

import androidx.media3.common.Player
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.ShufflePlaylistFirstKey
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.queues.filterVideoSongs
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.reco.LiveVersion
import iad1tya.echo.music.reco.MusicStyle
import iad1tya.echo.music.reco.SeedArtistFirst
import iad1tya.echo.music.reco.SeedArtistStudy
import iad1tya.echo.music.utils.UnavailableSongs
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.utils.privacySafeSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import timber.log.Timber

/** The list of a singer's songs holds a hundred; the next pages are asked for only while fewer than [ENOUGH] are new for him. */
private const val MORE_PAGES = 2
private const val ENOUGH = 40

/** How long the songs wait for a crossfade that already holds a copy of the queue (as the reserve batch does). */
private const val FADE_WAIT_MS = 10 * 60_000L

/** Whether [artist] is the one the queue was started from (one tapped song), so skipping one of their songs only asks for another. */
internal fun MusicService.isSeedArtist(artist: MediaMetadata.Artist?): Boolean {
    if (artist == null || exactStyle.chipSteered || radioAnchorId == null || radioSeedPool.size > 1) return false
    val seed = radioAnchorMetadata?.artists?.firstOrNull() ?: return false
    return (seed.id != null && seed.id == artist.id) || seed.name.trim().equals(artist.name.trim(), ignoreCase = true)
}

/**
 * Row 2191 — the queue of one tapped song goes on with that singer: their songs he has not heard lately land right after the song
 * playing (after what he queued by hand), and YouTube's radio, already judged by the exact gate, waits behind them for when they run
 * out. At most the singer's page and their song list are asked for, once per queue (three pages for a singer he has heard a lot);
 * nothing with Data Saver on, offline or with «keep the style» off. Main thread, after the queue landed. Logs counts only.
 */
internal suspend fun MusicService.landSeedArtistSongs(anchor: MediaMetadata, generation: Int) {
    val browseId = anchor.artists.firstOrNull()?.id?.takeIf { it.startsWith("UC") } ?: return
    fun stillHere() = queueGeneration == generation && !exactStyle.chipSteered && activeMoodParams == null
    if (!stillHere()) return
    val songs = withContext(Dispatchers.IO) { seedArtistSongs(browseId, generation) }
    if (songs.isEmpty() || !stillHere()) return
    val hideVideos = withContext(Dispatchers.IO) { dataStore.get(HideVideoSongsKey, false) }
    val disliked = runCatching { withContext(Dispatchers.IO) { dislikeStore.snapshot() } }
        .getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
    // The player that takes over at the end of a loaded crossfade holds its own copy of the queue: what lands before it would be lost.
    var waited = 0L
    while (stillHere() && waited < FADE_WAIT_MS && (isCrossfading || secondaryPlayer != null)) {
        delay(1_000)
        waited += 1_000
    }
    if (isCrossfading || secondaryPlayer != null) return
    if (!stillHere() || player.mediaItemCount == 0 || anchor.artists.any { it.id != null && it.id in disliked.artists }) return
    val seedStyles = MusicStyle.fromText(listOfNotNull(anchor.title, anchor.album?.title).joinToString(" "))?.let { setOf(it) }
        ?: exactStyle.lockedStyles?.filterNotTo(HashSet()) { MusicStyle.isLearned(it) }.orEmpty()
    val seedLive = LiveVersion.isLive(anchor.title, anchor.album?.title)
    val seedBacking = SeedArtistFirst.isBackingTrack(anchor.title, anchor.album?.title)
    val era = exactStyle.lockedEra
    val secular = exactStyle.seedFaith == false
    val queued = liveQueueSnapshot(afterCurrent = false)
    val ids = HashSet<String>()
    val keys = HashSet<String>()
    val landed = SeedArtistFirst.pick(
        songs = songs.map { it.toMediaItem() }.filterVideoSongs(hideVideos),
        seedStyles = seedStyles,
        styleOf = { mi -> SeedArtistFirst.styleNamed(mi.metadata?.title, mi.metadata?.album?.title, seedStyles) },
        sameKind = { mi ->
            val m = mi.metadata
            val year = songEraYear(
                m?.album?.title,
                iad1tya.echo.music.playlistimport.MusicRequestEraYears.yearOf(mi.mediaId, m?.album?.id, m?.album?.title),
            )
            LiveVersion.isLive(m?.title, m?.album?.title) == seedLive && (era == null || year == null || year in era)
        },
        leaveOut = { mi ->
            val m = mi.metadata
            m == null || UnavailableSongs.isUnavailable(mi.mediaId) || mi.isHeardForSmartQueue(queued) ||
                disliked.songDisliked(mi.mediaId, m.title, m.artists.firstOrNull()?.name) ||
                // A secular queue stays so with a singer who also recorded Christian music.
                (secular && SeedArtistStudy.ownWordsChristian(listOfNotNull(m.title, m.album?.title).joinToString(" "))) ||
                (!seedBacking && SeedArtistFirst.isBackingTrack(m.title, m.album?.title))
        },
    ).filter { mi -> ids.add(mi.mediaId) && mi.noRepeatLookupKey().let { it == null || keys.add(it) } }
    Timber.tag(MusicService.TAG).i("SEED_ARTIST_FIRST songs=%d landed=%d styles=%d", songs.size, landed.size, seedStyles.size)
    if (landed.isEmpty()) return
    var index = (player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount)
    // Row 2070: what he queued by hand stays first.
    while (index < player.mediaItemCount && isQueuedByHand(player.getMediaItemAt(index).mediaId)) index++
    player.addMediaItems(index, landed)
    sessionPlayedIds.addAll(landed.map { it.mediaId })
    queueAddedIds.addAll(landed.map { it.mediaId })
    sessionPlayedDedupKeys.addAll(landed.mapNotNull { it.dedupKeyOrNull() })
    sessionPlayedDedupKeys.addAll(landed.mapNotNull { it.versionKeyOrNull() })
    lateFillGeneration = generation // Row 2050: a smart batch still being looked for goes behind them, never in their place.
    exactStyle.seedArtistSongIds.addAll(landed.map { it.mediaId })
    rememberSmartTail(landed, keepOrder = true)
    _mixActive.value = true
    if (player.shuffleModeEnabled) {
        applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, dataStore.get(ShufflePlaylistFirstKey, false))
    }
    if (player.repeatMode != Player.REPEAT_MODE_ONE) scheduleCrossfade()
}

/**
 * Under shuffle too: in [order] (timeline indices, the playing song first) the singer's songs not heard yet go before everything but
 * the songs with a place given by hand (row 2070), which already open it.
 */
internal fun MusicService.withSeedArtistFirst(order: IntArray, mediaIds: List<String?>): IntArray {
    val singer = exactStyle.seedArtistSongIds
    if (singer.isEmpty() || exactStyle.chipSteered || order.isEmpty()) return order
    val hand = handQueuePinnedIndices(order[0], mediaIds)
    return HandQueue.pinAfterCurrent(order, hand + order.filter { i -> mediaIds.getOrNull(i)?.let { it in singer && it !in shufflePlayedIds } == true })
}

/** The singer's own songs, most played first; empty when nothing may be asked or YouTube did not answer. IO. */
private suspend fun MusicService.seedArtistSongs(browseId: String, generation: Int): List<SongItem> {
    if (!isNetworkConnected.value || PlaybackOfflineSession.isActive || dataStore.get(DataSaverEnabledKey, false)) return emptyList()
    return try {
        val page = exactStyle.seedArtistPage?.takeIf { it.first == browseId }?.second
            ?: iad1tya.echo.music.utils.ArtistPageCache.load(this, browseId)
            ?: YouTube.artist(browseId).getOrThrow()
        val shelf = page.sections.firstOrNull { s -> s.items.isNotEmpty() && s.items.all { it is SongItem } && s.items.any { it is SongItem && !it.isVideoSong } } ?: return emptyList()
        fun own(items: List<Any>) = items.filterIsInstance<SongItem>().filter { song -> !song.unavailable && song.artists.any { it.id == browseId } }
        val songs = LinkedHashMap<String, SongItem>()
        own(shelf.items).forEach { songs[it.id] = it }
        val endpoint = shelf.moreEndpoint ?: return songs.values.toList()
        val list = YouTube.artistItems(endpoint).getOrNull() ?: return songs.values.toList()
        own(list.items).forEach { songs.putIfAbsent(it.id, it) }
        var continuation = list.continuation
        var pages = 0
        while (continuation != null && pages < MORE_PAGES && queueGeneration == generation &&
            songs.values.count { song -> !song.toMediaItem().isHeardForSmartQueue(null) } < ENOUGH
        ) {
            val next = YouTube.artistItemsContinuation(continuation).getOrNull() ?: break
            own(next.items).forEach { songs.putIfAbsent(it.id, it) }
            continuation = next.continuation
            pages++
        }
        songs.values.toList()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.tag(MusicService.TAG).w("SEED_ARTIST_FIRST failed: %s", privacySafeSummary(e))
        emptyList()
    }
}
