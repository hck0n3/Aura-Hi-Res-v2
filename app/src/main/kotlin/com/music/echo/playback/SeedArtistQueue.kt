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
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.reco.ArtistFaith
import iad1tya.echo.music.reco.LiveVersion
import iad1tya.echo.music.reco.MusicStyle
import iad1tya.echo.music.reco.SeedArtistFirst
import iad1tya.echo.music.reco.SeedArtistStudy
import iad1tya.echo.music.reco.SeedSongFaith
import iad1tya.echo.music.utils.AppleMusicArtistPage
import iad1tya.echo.music.utils.UnavailableSongs
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.utils.iTunesDiscography
import iad1tya.echo.music.utils.privacySafeSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/** The list of a singer's songs holds a hundred; the next pages are asked for only while fewer than [ENOUGH] are new for him. */
private const val MORE_PAGES = 2
private const val ENOUGH = 40

/** How long the songs wait for a crossfade that already holds a copy of the queue (as the reserve batch does). */
private const val FADE_WAIT_MS = 10 * 60_000L

// Row 2192: how long the singer's songs wait for the page, the rest of the study and iTunes' albums; then what is known decides.
private const val PAGE_WAIT_MS = 3_000L
private const val STUDY_WAIT_MS = 3_000L
private const val ALBUMS_WAIT_MS = 4_000L

/** Row 2192: whether [landSeedArtistSongs] can ask for a singer's songs now: online, no Data Saver, «keep the style» and autoplay on. */
internal suspend fun MusicService.canLandSeedArtistSongs(): Boolean = keepGenreLaneHint && isNetworkConnected.value &&
    !PlaybackOfflineSession.isActive && !runCatching { listenTogetherManager.shouldBlockPlaybackChanges() }.getOrDefault(false) && withContext(Dispatchers.IO) {
        !dataStore.get(DataSaverEnabledKey, false) && dataStore.get(iad1tya.echo.music.constants.AutoLoadMoreKey, true)
    }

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
internal suspend fun MusicService.landSeedArtistSongs(chosen: MediaMetadata, generation: Int, fromSearch: Set<String> = emptySet()) {
    fun stillHere() = queueGeneration == generation && !exactStyle.chipSteered && activeMoodParams == null
    if (!stillHere() || runCatching { listenTogetherManager.shouldBlockPlaybackChanges() }.getOrDefault(false)) return
    val anchor = withContext(Dispatchers.IO) { withSingerChannel(chosen) }
    val browseId = anchor.artists.firstOrNull()?.id?.takeIf { it.startsWith("UC") }
    if ((browseId == null && fromSearch.isEmpty()) || !stillHere()) return
    if (anchor !== chosen && radioAnchorId == chosen.id) radioAnchorMetadata = anchor
    // The study says the singer's faith and reads their page, which the songs come from too; the rest of it runs next to them.
    val study = startSeedArtistStudy(anchor, emptyList(), collection = false, generation = generation)
    withTimeoutOrNull(PAGE_WAIT_MS) { while (study?.isActive == true && exactStyle.seedArtistPage == null) delay(100) }
    val songs = if (browseId == null) emptyList() else withContext(Dispatchers.IO) { seedArtistSongs(browseId, generation) }
    withTimeoutOrNull(STUDY_WAIT_MS) { study?.join() }
    if ((songs.isEmpty() && fromSearch.isEmpty()) || !stillHere()) return
    val given = if (fromSearch.isEmpty()) emptyList() else (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }.filter { it.mediaId in fromSearch }
    val faith = withContext(Dispatchers.IO) { seedFaithRule(anchor, songs.map { it.toMediaMetadata() } + given.mapNotNull { it.metadata }) }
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
    if (!stillHere() || player.mediaItemCount == 0) return
    // Row 2192: the singer's songs the car's search brought stay behind the new ones, those that keep the queue's faith.
    val unfit = given.filter { mi ->
        val m = mi.metadata
        m != null && (!faith(m) || disliked.songDisliked(mi.mediaId, m.title, m.artists.firstOrNull()?.name))
    }.mapTo(HashSet()) { it.mediaId }
    if (unfit.isNotEmpty()) takeOutOfQueue(unfit)
    exactStyle.seedArtistSongIds.addAll(given.map { it.mediaId }.filterNot { it in unfit })
    if (anchor.artists.any { it.id != null && it.id in disliked.artists }) return
    val seedStyles = MusicStyle.fromText(listOfNotNull(anchor.title, anchor.album?.title).joinToString(" "))?.let { setOf(it) }
        ?: exactStyle.lockedStyles?.filterNotTo(HashSet()) { MusicStyle.isLearned(it) }.orEmpty()
    val seedLive = LiveVersion.isLive(anchor.title, anchor.album?.title)
    val seedBacking = SeedArtistFirst.isBackingTrack(anchor.title, anchor.album?.title)
    val era = exactStyle.lockedEra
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
                !faith(m) || // Row 2192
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

/** [chosen] with its singer's channel id, asked for by the song's id when its row came without it (a saved song, a voice request). IO. */
private suspend fun MusicService.withSingerChannel(chosen: MediaMetadata): MediaMetadata {
    if (chosen.artists.firstOrNull()?.id?.startsWith("UC") == true) return chosen
    if (!isNetworkConnected.value || PlaybackOfflineSession.isActive || dataStore.get(DataSaverEnabledKey, false)) return chosen
    val full = YouTube.queue(listOf(chosen.id)).getOrNull()?.firstOrNull()?.toMediaMetadata()
    return anchorWithArtistIds(iad1tya.echo.music.utils.ArtistCreditRepair.credited(chosen, full), full)
}

/** Row 2192: the albums iTunes knows of a singer, asked for once per singer while the app is open. Guarded by itself. */
private val seedAlbums = LinkedHashMap<String, List<SeedSongFaith.Album>>()

private const val SEED_ALBUMS_KEPT = 40

private suspend fun albumsOf(singer: String): List<SeedSongFaith.Album> {
    synchronized(seedAlbums) { seedAlbums[singer] }?.let { return it }
    val answer = withContext(AppleMusicArtistPage.ItunesCaller(urgent = true)) {
        AppleMusicArtistPage.inItunesTurn { iTunesDiscography.fetchAlbumMetaOrNull(singer) }
    } ?: return emptyList()
    val albums = answer.map { SeedSongFaith.Album(it.title, it.primaryGenre, it.releaseDate) }
    synchronized(seedAlbums) {
        seedAlbums[singer] = albums
        if (seedAlbums.size > SEED_ALBUMS_KEPT) seedAlbums.remove(seedAlbums.keys.first())
    }
    return albums
}

/**
 * Row 2192 — which songs of the singer keep this queue's faith ([SeedSongFaith]). iTunes is asked for the singer's albums at most once,
 * never for a singer who is Christian without a secular past, and never waited for longer than [ALBUMS_WAIT_MS] (then unknown). IO.
 */
private suspend fun MusicService.seedFaithRule(anchor: MediaMetadata, songs: List<MediaMetadata>): (MediaMetadata) -> Boolean {
    val service = this
    val singer = anchor.artists.firstOrNull() ?: return { true }
    val genres = runCatching { iad1tya.echo.music.reco.GenreCache.snapshot(service) }.getOrDefault(emptyMap())
    val tags = runCatching { iad1tya.echo.music.reco.ArtistTagStyles.christianSnapshot(service) }.getOrDefault(emptyMap())
    val sources = ArtistFaith.stored(service, genres)
    val evidence = ArtistFaith.evidence(sources, tags, singer.name)
    val voted = ArtistFaith.vote(evidence)
    val secularPast = SeedSongFaith.secularPast(exactStyle.seedArtistPage?.takeIf { it.first == singer.id }?.second?.description)
    val albums = if ((voted == true && !secularPast) || !queueExternalSourcesHint) {
        emptyList()
    } else {
        // In the service's scope: an answer that comes late still serves the singer's next queue.
        val asked = scope.async(Dispatchers.IO) { runCatching { albumsOf(singer.name) }.getOrDefault(emptyList()) }
        withTimeoutOrNull(ALBUMS_WAIT_MS) { asked.await() }.orEmpty()
    }
    val rule = SeedSongFaith(
        corrected = exactStyle.faithOverride,
        queueFaith = exactStyle.seedFaith,
        voted = voted,
        hintOnly = ArtistFaith.onlyHints(evidence),
        chosenTitle = anchor.title,
        chosenAlbum = anchor.album?.title,
        secularPast = secularPast,
        albums = albums,
    )
    // A guest's faith counts only when proven: an ordinary iTunes genre is a hint (row 1720).
    val guests = songs.flatMap { it.artists }.map { it.name }.distinct().associateWith { name ->
        val theirs = ArtistFaith.evidence(sources, tags, name)
        ArtistFaith.vote(theirs).takeIf { it == true || !ArtistFaith.onlyHints(theirs) }
    }
    return { m -> rule.fits(m.title, m.album?.title, m.artists.filter { it.id != singer.id && it.name != singer.name }.map { guests[it.name] }) }
}

/** The singer's own songs, most played first; empty when nothing may be asked or YouTube did not answer. IO. */
private suspend fun MusicService.seedArtistSongs(browseId: String, generation: Int): List<SongItem> {
    if (!isNetworkConnected.value || PlaybackOfflineSession.isActive || dataStore.get(DataSaverEnabledKey, false)) return emptyList()
    return try {
        val page = exactStyle.seedArtistPage?.takeIf { it.first == browseId }?.second
            ?: iad1tya.echo.music.utils.ArtistPageCache.load(this, browseId)
            ?: YouTube.artist(browseId).getOrThrow()
        if (queueGeneration == generation) exactStyle.seedArtistPage = browseId to page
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
