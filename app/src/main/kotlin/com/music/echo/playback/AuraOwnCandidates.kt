package iad1tya.echo.music.playback

import androidx.media3.common.MediaItem
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.extensions.SilentHandler
import iad1tya.echo.music.extensions.currentMetadata
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.queues.filterExplicit
import iad1tya.echo.music.playback.queues.filterNonMusicForAutoQueue
import iad1tya.echo.music.playback.queues.filterVideoSongs
import iad1tya.echo.music.reco.AuraCandidates
import iad1tya.echo.music.reco.DeezerRelated
import iad1tya.echo.music.reco.ListenBrainzSimilar
import iad1tya.echo.music.reco.ListenBrainzTracks
import iad1tya.echo.music.reco.RequestBudget
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.utils.isLocalMediaId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * The longest a batch waits for Aura's own songs; past it, the batch goes on with what YouTube gave (the lookups go on). With the
 * similar artists of a new artist asked first ([RELATED_WAIT_MS]), at most 6.5 s in all.
 */
private const val OWN_WAIT_MS = 4_000L

/** The longest a batch waits for the similar artists of an artist never asked about before. */
private const val RELATED_WAIT_MS = 2_500L

/** Similar songs looked for on YouTube per batch (the next ones of the list not looked for yet). */
private const val TRACK_SEARCHES = 6

/** Songs kept ready for the next batches sent to the sound worker per batch (its list keeps the newest 400). */
private const val READY_FOR_SOUND = 24

/** An anchor whose similar songs could not be asked is asked again after this long. */
private const val SIMILAR_RETRY_MS = 10 * 60_000L

/** Artists whose song search is kept for the session (each is one request the first time only). */
private const val OWN_CACHE_ARTISTS = 80

/** Row 1721: where Aura's songs of one batch were lost, as counts for the log (never a name). */
internal class AuraOwnStats {
    var related = 0
    var artists = 0
    var searched = 0
    /** Deeper searches that ended within this batch's wait (those of a batch that does not wait count for none). */
    var deeper = 0
    var found = 0
    var heard = 0
    var dropped = 0
    var exhausted = 0
    var failed = false
}

/**
 * Owner 2026-12-20 («Aura propone la mitad», «siempre, también con datos»): what the smart queue remembers for Aura's own songs of
 * each batch (first in the batch since 2026-12-21, «Aura primero»). One player service, so one state; every access under its lock.
 */
internal object AuraOwnState {
    /** Each artist's song search (key → songs), for the session. Only an answer is kept, never a failed search. */
    val songsByArtist = object : LinkedHashMap<String, List<MediaItem>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<MediaItem>>?) = size > OWN_CACHE_ARTISTS
    }

    /** Artists searched for the latest batches, most recent last (the rotation). */
    val recentArtists = ArrayList<String>()

    /** Owner 2026-12-20 («Canciones parecidas»): each anchor song's similar songs (anchor key → songs), for the session. */
    val similarByAnchor = object : LinkedHashMap<String, List<ListenBrainzTracks.Track>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<ListenBrainzTracks.Track>>?) = size > 40
    }

    /** When an anchor's similar songs could not be asked (anchor key → time), so it is asked again only after a while. */
    val similarFailedAt = HashMap<String, Long>()

    /** Each similar song's YouTube match (track key → the song, or an empty list when the search found none), for the session. */
    val songByTrack = object : LinkedHashMap<String, List<MediaItem>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<MediaItem>>?) = size > 300
    }

    /**
     * Row 1721 (owner 2026-12-20, registro27: Aura proposed 0 songs in every batch; chose «Buscar más a fondo + medir»): artists
     * whose songs found are all heard already, for the session, so the next batches pick the similar artists heard less.
     */
    val exhausted = object : LinkedHashMap<String, Boolean>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > 200
    }

    /** Searches running now (key), so two batches never ask for the same artist twice. */
    val inFlight = HashSet<String>()
    var generation = -1

    /** Row 1703: the songs Aura proposed lately (most recent last), so «Mi gusto» can tell its songs from YouTube's. */
    private val proposed = LinkedHashSet<String>()

    @Synchronized
    fun markProposed(ids: Collection<String>) {
        for (id in ids) { proposed.remove(id); proposed.add(id) }
        while (proposed.size > 600) proposed.remove(proposed.first())
    }

    @Synchronized
    fun wasProposed(id: String): Boolean = id in proposed

    /** At most 12 song searches a minute, whatever asks. */
    val budget = RequestBudget(limit = 12, windowMs = 60_000L)

    @Synchronized
    fun forGeneration(g: Int) {
        if (g != generation) {
            generation = g
            recentArtists.clear()
        }
    }

    /** Row 1712, fresh review: «Borrar historial de escucha» empties the session's similar songs too (each anchor was a song played). */
    @Synchronized
    fun clearSimilar() {
        similarByAnchor.clear()
        similarFailedAt.clear()
        songByTrack.clear()
    }
}

/**
 * Owner 2026-12-21 («Aura primero, YouTube rellena»): the artists Aura's proposals grow from: those of the song the queue started from,
 * else the song playing ([fallback]) while it is one of the collection's artists, else the collection's last song (its tail, as
 * `tryContextRadio` seeds from, row #34). A collection that ended never grows from a song the queue added after it, which may already
 * have drifted. Reads only volatile fields: any thread.
 */
internal fun MusicService.auraSeedArtists(fallback: List<String>): List<String> {
    radioAnchorMetadata?.let { anchor -> return anchor.artists.map { it.name } }
    val pool = radioSeedPool
    if (pool.size > 1) {
        val poolArtists = pool.flatMapTo(HashSet()) { m -> m.artists.map { it.name.trim().lowercase() } }
        if (fallback.any { it.trim().lowercase() in poolArtists }) return fallback
        pool.lastOrNull { m -> m.artists.any { it.name.isNotBlank() } }?.let { tail -> return tail.artists.map { it.name } }
    }
    return fallback
}

/**
 * [theirs] (a batch of YouTube's radio for the queue that follows [seedArtists]) with Aura's own proposals FIRST and YouTube's after
 * them ([AuraCandidates.balance]): songs of artists similar to the one the queue follows, liked ones first. With [theirs] empty
 * (YouTube brought nothing) the batch is Aura's alone. Nothing is woven in for a
 * batch that does not follow a single style of its own: a Home mood, an autoplay chip, or a «Pedir música» list of one artist.
 * Every gate after this one still applies to all of it. With [wait] false (the player is parked waiting for this very batch)
 * only what was already looked up is used, and the lookups for the next batch start in the background. «Ahorro de datos» asks
 * nothing new. Never logs a name: only counts.
 */
internal suspend fun MusicService.withAuraOwnCandidates(
    theirs: List<MediaItem>,
    seedArtists: List<String>,
    originContextId: String?,
    site: String,
    wait: Boolean = true,
): List<MediaItem> {
    if (activeMoodParams != null || exactStyle.chipSteered) return theirs
    if (iad1tya.echo.music.playlistimport.RequestArtistTargets.get(originContextId) != null) return theirs
    val seeds = auraSeedArtists(seedArtists).map { it.trim() }.filter { it.isNotBlank() }.distinct()
    if (seeds.isEmpty()) return theirs
    val stats = AuraOwnStats()
    val ours = try {
        // The anchor song whose artists are [seeds] (the radio's anchor, else the song playing): its title, for similar songs.
        val seedTitle = withContext(Dispatchers.Main) {
            listOfNotNull(radioAnchorMetadata, player.currentMetadata)
                .firstOrNull { m -> m.artists.map { it.name.trim() }.filter { it.isNotBlank() }.distinct() == seeds }
                ?.title?.trim()?.takeIf { it.isNotEmpty() }
        }
        // Fresh review: off the main thread (its DataStore reads block), as it ran first.
        withContext(Dispatchers.IO) { auraOwnSongs(seeds, seedTitle, theirs, wait, stats) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Row 1721: that it failed only (the log line carries counts only, AuraCandidatesTest).
        stats.failed = true
        emptyList()
    }
    Timber.tag(MusicService.TAG).i(
        "AURA_OWN site=%s own=%d theirs=%d wait=%b related=%d artists=%d searched=%d deeper=%d found=%d heard=%d dropped=%d exhausted=%d failed=%b",
        site, ours.size, theirs.size, wait, stats.related, stats.artists, stats.searched, stats.deeper, stats.found, stats.heard,
        stats.dropped, stats.exhausted, stats.failed,
    )
    if (ours.isEmpty()) return theirs
    AuraOwnState.markProposed(ours.map { it.mediaId })
    return AuraCandidates.balance(theirs, ours) { it.mediaId }
}

/**
 * Aura's proposals for one batch, at most [AuraCandidates.MAX_OWN_PER_BATCH]: unheard songs people play around the anchor song [seedTitle] (ListenBrainz),
 * one by one with unheard songs of artists similar to [seeds] (liked ones first).
 */
private suspend fun MusicService.auraOwnSongs(
    seeds: List<String>,
    seedTitle: String?,
    theirs: List<MediaItem>,
    wait: Boolean,
    stats: AuraOwnStats,
): List<MediaItem> {
    val target = AuraCandidates.MAX_OWN_PER_BATCH
    AuraOwnState.forGeneration(queueGeneration)
    val network = !dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)
    // Row 1725 (owner 2026-12-20, «La mitad de Aura sigue tu corrección»): in a Christian queue (detected, remembered or corrected by
    // the user) the similar artists also grow from the Christian artists this queue played to the end, and never include an artist
    // the stored sources prove secular — the gate would turn every song of theirs away. Stored data only.
    val faith = if (exactStyle.seedFaith != true) null else runCatching {
        val genres = iad1tya.echo.music.reco.GenreCache.snapshot(this)
        iad1tya.echo.music.reco.ArtistFaith.stored(this, genres) to iad1tya.echo.music.reco.ArtistTagStyles.christianSnapshot(this)
    }.getOrNull()
    val christianSeeds = faith?.let { (sources, lastFm) -> christianPlayedArtists(sources, lastFm).take(CHRISTIAN_FILL_SEEDS).map { it.first.trim() } }.orEmpty()
    // Review: the Christian artists' neighbours first.
    val relatedSeeds = (christianSeeds + seeds).distinctBy { it.lowercase() }
    fun related(): List<String> =
        (DeezerRelated.relatedOrdered(this, relatedSeeds) + ListenBrainzSimilar.relatedOrdered(this, relatedSeeds))
            .map { it.trim().lowercase() }.distinct()
    var related = withContext(Dispatchers.IO) { related() }
    // The similar artists missing are asked on the service's scope: a batch that stops waiting never cuts an answer short
    // (a cut one would be stored as a failure for the session, as the gate's own lookup avoids).
    var waited = false
    var timedOut = false
    if (network) {
        val ask = scope.launch(Dispatchers.IO + SilentHandler) {
            runCatching { DeezerRelated.ensure(this@auraOwnSongs, relatedSeeds) }
            runCatching { ListenBrainzSimilar.ensure(this@auraOwnSongs, relatedSeeds) }
        }
        if (related.isEmpty() && wait) {
            waited = true
            timedOut = withTimeoutOrNull(RELATED_WAIT_MS) { ask.join() } == null
            related = withContext(Dispatchers.IO) { related() }
        }
    }
    // Owner 2026-12-20 (registro29, «Medir por qué Aura no encuentra parecidos»): per source, how many seed artists have an answer,
    // an empty answer, a recent failure, a request on its way or none yet (answered/empty/failed/asking/unasked). Counts only.
    runCatching {
        val (dz, lb) = withContext(Dispatchers.IO) { DeezerRelated.status(this@auraOwnSongs, relatedSeeds) to ListenBrainzSimilar.status(this@auraOwnSongs, relatedSeeds) }
        Timber.tag(MusicService.TAG).i(
            "AURA_RELATED seeds=%d anchored=%b network=%b waited=%b timedOut=%b related=%d dz=%s lb=%s",
            relatedSeeds.size, radioAnchorId != null, network, waited, timedOut, related.size,
            dz, lb,
        )
    }
    val disliked = runCatching { dislikeStore.snapshot() }.getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
    val dislikedNames = if (disliked.artists.isEmpty()) emptySet() else runCatching {
        withContext(Dispatchers.IO) { iad1tya.echo.music.releaseradar.dislikedArtistNames(database, disliked) }
    }.getOrDefault(emptySet())
    val profile = runCatching { tasteProfile() }.getOrNull()
    val recent = synchronized(AuraOwnState) { AuraOwnState.recentArtists.toList() }
    // Row 1721: the similar artists whose songs are all heard wait until every other has been tried.
    val worn = synchronized(AuraOwnState) { AuraOwnState.exhausted.keys.toSet() }
    stats.related = related.size
    val secular = faith?.let { (sources, lastFm) ->
        related.filterTo(HashSet()) { iad1tya.echo.music.reco.ArtistFaith.of(sources, lastFm, it) == false }
    }.orEmpty()
    if (faith != null) {
        // Counts only (AGENTS.md rule 4).
        Timber.tag(MusicService.TAG).i("AURA_OWN_FAITH christian=true extraSeeds=%d secularSkipped=%d of %d", christianSeeds.size, secular.size, related.size)
    }
    // Owner 2026-12-21 («arregla todos los fallos»): a similar artist the queue's gate would turn away is never searched — one the user
    // skipped in this queue or lately, or one whose known style is not among the styles this queue follows (an unknown style stays, as
    // in the gate's own fill, `relatedOk`). The user's style correction counts, as in the gate. Stored data only.
    val lockedStyles = iad1tya.echo.music.reco.StyleContinuity.applyOverride(
        iad1tya.echo.music.reco.StyleContinuity.Target(exactStyle.lockedStyles, null, false), exactStyle.override,
    ).styles?.takeIf { it.isNotEmpty() }
    val offStyle = runCatching {
        val rejected = iad1tya.echo.music.reco.ContinuationSkipMemory.rejectedArtists(this) + exactStyle.skippedArtists
        val tags: Map<String, String> = if (lockedStyles == null) emptyMap() else iad1tya.echo.music.reco.ArtistTagStyles.snapshot(this)
        val memory: iad1tya.echo.music.reco.ArtistStyleMemory.Memory = if (lockedStyles == null) emptyMap() else iad1tya.echo.music.reco.ArtistStyleMemory.snapshot(this)
        val tagStyles: Map<String, String> = if (lockedStyles == null) emptyMap() else iad1tya.echo.music.reco.ListenBrainzSimilar.styleSnapshot(this)
        related.filterTo(HashSet()) { name ->
            val key = iad1tya.echo.music.reco.ArtistStyleMemory.key(name) ?: return@filterTo false
            if (key in rejected) return@filterTo true
            val styles = lockedStyles ?: return@filterTo false
            val style = tags[key] ?: iad1tya.echo.music.reco.ArtistStyleMemory.styleOf(memory, name) ?: tagStyles[key]
            style != null && style !in styles
        }
    }.getOrDefault(emptySet())
    if (offStyle.isNotEmpty()) related = related.filterNot { it in offStyle }
    // Review: in a Christian queue the artists proven Christian come first (the order is kept otherwise).
    if (faith != null) related = related.sortedByDescending { name -> iad1tya.echo.music.reco.ArtistFaith.of(faith.first, faith.second, name) == true }
    val artists = AuraCandidates.pickArtists(
        related = related.filter { it !in worn }.ifEmpty { related },
        seeds = seeds,
        weight = { name -> profile?.artistWeight(name) ?: 0.0 },
        recent = recent,
        count = AuraCandidates.artistsFor(target),
        excluded = dislikedNames + secular,
    )
    synchronized(AuraOwnState) {
        artists.forEach { AuraOwnState.recentArtists.remove(it); AuraOwnState.recentArtists.add(it) }
    }
    stats.artists = artists.size
    // Each artist not searched yet is searched on the service's scope (never cancelled by this batch); this batch waits for them
    // a bounded time, unless it may not wait at all.
    val searches = ArrayList<Job>()
    if (network) for (artist in artists) {
        val start = synchronized(AuraOwnState) {
            artist !in AuraOwnState.songsByArtist && artist !in AuraOwnState.inFlight && AuraOwnState.budget.tryTake() &&
                AuraOwnState.inFlight.add(artist)
        }
        if (!start) continue
        stats.searched++
        searches += scope.launch(Dispatchers.IO + SilentHandler) {
            try {
                val result = YouTube.search(artist, YouTube.SearchFilter.FILTER_SONG).getOrNull()
                if (result != null) {
                    fun matching(items: List<com.music.innertube.models.YTItem>) = items.filterIsInstance<SongItem>()
                        .filter { s -> !s.unavailable && s.artists.any { DeezerRelated.key(it.name) == artist } }
                        .map { it.toMediaItem() }
                    var found = matching(result.items)
                    // Row 1721 («Buscar más a fondo»): the artist's best-known songs all heard → the next page of the search too.
                    val more = result.continuation
                    if (more != null && found.isNotEmpty() && found.count { !it.isHeardForSmartQueue(null) } < AuraCandidates.SONGS_PER_ARTIST &&
                        synchronized(AuraOwnState) { AuraOwnState.budget.tryTake() }
                    ) {
                        YouTube.searchContinuation(more).getOrNull()?.let { page ->
                            found = (found + matching(page.items)).distinctBy { it.mediaId }
                            synchronized(stats) { stats.deeper++ }
                        }
                    }
                    synchronized(AuraOwnState) { AuraOwnState.songsByArtist[artist] = found }
                }
            } finally {
                synchronized(AuraOwnState) { AuraOwnState.inFlight.remove(artist) }
            }
        }
    }
    // Owner 2026-12-20 («Canciones parecidas, no solo artistas»): the songs people play around the anchor song, other artists only
    // (YouTube's radio already brings the anchor's own), each found on YouTube once, a few per batch, under the same budget.
    val anchorKey = seedTitle?.let { ListenBrainzTracks.Track(seeds.first(), it).key }
    fun eligibleTracks(): List<ListenBrainzTracks.Track> {
        val all = anchorKey?.let { k -> synchronized(AuraOwnState) { AuraOwnState.similarByAnchor[k] } }.orEmpty()
        return all.filter { t ->
            seeds.none { ListenBrainzTracks.creditNames(t.artist, it) } && dislikedNames.none { ListenBrainzTracks.creditNames(t.artist, it) }
        }
    }
    if (network && anchorKey != null && seedTitle != null) {
        val start = synchronized(AuraOwnState) {
            val failedAt = AuraOwnState.similarFailedAt[anchorKey]
            val retry = failedAt == null || System.currentTimeMillis() - failedAt > SIMILAR_RETRY_MS
            val todo = anchorKey !in AuraOwnState.similarByAnchor ||
                eligibleTracks().any { it.key !in AuraOwnState.songByTrack }
            retry && todo && AuraOwnState.inFlight.add("track:$anchorKey")
        }
        if (start) searches += scope.launch(Dispatchers.IO + SilentHandler) {
            try {
                // Fresh review: a «Borrar historial de escucha» that runs while this search does wins: nothing it found is kept after it,
                // on the phone or in the session's copy; with «Pausar historial de escucha» nothing is written to the phone at all.
                val clearedBefore = ListenBrainzTracks.clears
                val paused = dataStore.get(iad1tya.echo.music.constants.PauseListenHistoryKey, false)
                if (synchronized(AuraOwnState) { anchorKey !in AuraOwnState.similarByAnchor }) {
                    // Row 1712: an answer kept on the phone first; ListenBrainz is asked only for an anchor never answered.
                    val kept = runCatching {
                        ListenBrainzTracks.stored(this@auraOwnSongs, anchorKey) { !paused && ListenBrainzTracks.clears == clearedBefore }
                    }.getOrNull()
                    val found = kept ?: ListenBrainzTracks.similarTo(seeds.first(), seedTitle)
                    // Never an empty answer (a song too new for ListenBrainz is asked again later).
                    if (kept == null && !found.isNullOrEmpty() && ListenBrainzTracks.clears == clearedBefore && !paused) {
                        runCatching { ListenBrainzTracks.store(this@auraOwnSongs, anchorKey, found) }
                    }
                    if (ListenBrainzTracks.clears == clearedBefore) synchronized(AuraOwnState) {
                        if (found == null) AuraOwnState.similarFailedAt[anchorKey] = System.currentTimeMillis()
                        else { AuraOwnState.similarByAnchor[anchorKey] = found; AuraOwnState.similarFailedAt.remove(anchorKey) }
                    }
                }
                val todo = synchronized(AuraOwnState) {
                    // Fresh review: the next ones not looked for yet, so the list goes on past the first songs batch after batch.
                    eligibleTracks().filter { it.key !in AuraOwnState.songByTrack }.take(TRACK_SEARCHES)
                }
                val lookups = todo.map { t ->
                    launch {
                        if (!synchronized(AuraOwnState) { AuraOwnState.budget.tryTake() }) return@launch
                        val result = YouTube.search("${t.artist} ${t.title}", YouTube.SearchFilter.FILTER_SONG).getOrNull()
                            ?: return@launch
                        val song = result.items.filterIsInstance<SongItem>().firstOrNull { s ->
                            !s.unavailable && ListenBrainzTracks.norm(s.title) == ListenBrainzTracks.norm(t.title) &&
                                s.artists.any { ListenBrainzTracks.creditNames(t.artist, it.name) }
                        }
                        if (ListenBrainzTracks.clears == clearedBefore) {
                            synchronized(AuraOwnState) { AuraOwnState.songByTrack[t.key] = listOfNotNull(song?.toMediaItem()) }
                        }
                    }
                }
                lookups.joinAll()
            } finally {
                synchronized(AuraOwnState) { AuraOwnState.inFlight.remove("track:$anchorKey") }
            }
        }
    }
    if (wait && searches.isNotEmpty()) withTimeoutOrNull(OWN_WAIT_MS) { searches.joinAll() }
    val hideExplicit = dataStore.get(HideExplicitKey, false)
    val hideVideos = dataStore.get(HideVideoSongsKey, false) || dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)
    val theirIds = theirs.mapTo(HashSet()) { it.mediaId }
    val queued = withContext(Dispatchers.Main) { liveQueueSnapshot(afterCurrent = false) }
    val picked = HashSet<String>()
    val fits: (MediaItem) -> Boolean = { mi ->
        val artistsOf = mi.metadata?.artists.orEmpty()
        mi.mediaId !in theirIds && mi.mediaId !in disliked.songs &&
            artistsOf.none { a -> (a.id != null && a.id in disliked.artists) || a.name.trim().lowercase() in dislikedNames } &&
            !iad1tya.echo.music.utils.UnavailableSongs.isUnavailable(mi.mediaId) && !mi.isHeardForSmartQueue(queued) &&
            picked.add(mi.mediaId)
    }
    val trackSongs = synchronized(AuraOwnState) { eligibleTracks().mapNotNull { AuraOwnState.songByTrack[it.key]?.firstOrNull() } }
        .filterExplicit(hideExplicit)
        .filterVideoSongs(hideVideos)
        .filterNonMusicForAutoQueue()
        .filter(fits)
    // Owner 2026-12-21: with the player parked waiting for this very batch nothing is waited for, so the songs already found for the
    // other similar artists (earlier batches) are offered too, after this batch's own artists.
    val offered = if (wait) artists else artists + synchronized(AuraOwnState) {
        val seedKeys = seeds.mapTo(HashSet()) { it.lowercase() }
        related.filter { it !in artists && it !in seedKeys && it !in dislikedNames && it !in secular && it in AuraOwnState.songsByArtist }
    }
    val perArtist = offered.map { artist ->
        val songs = synchronized(AuraOwnState) { AuraOwnState.songsByArtist[artist] }
        val unheard = songs?.count { !it.isHeardForSmartQueue(queued) } ?: 0
        if (songs != null) {
            // Row 1721: counts for the log, and an artist with nothing unheard left waits behind the others.
            stats.found += songs.size
            stats.heard += songs.size - unheard
            // Review: an answer with none of the artist's songs is worn out too.
            if (unheard == 0) {
                synchronized(AuraOwnState) { AuraOwnState.exhausted[artist] = true }
                stats.exhausted++
            }
        }
        val kept = songs.orEmpty().filterExplicit(hideExplicit)
            .filterVideoSongs(hideVideos)
            .filterNonMusicForAutoQueue()
            .filter(fits)
        stats.dropped += (unheard - kept.size).coerceAtLeast(0)
        kept.take(AuraCandidates.SONGS_PER_ARTIST)
    }
    // One song of each artist in turn, so one artist never comes in a row; similar songs and similar artists one and one; at
    // most [AuraCandidates.MAX_OWN_PER_BATCH].
    val byArtist = (0 until (perArtist.maxOfOrNull { it.size } ?: 0)).flatMap { i -> perArtist.mapNotNull { it.getOrNull(i) } }
    val ours = AuraCandidates.interleave(trackSongs, byArtist) { it.mediaId }.take(target)
    // Owner 2026-12-20 («Sonido de las canciones nuevas»): the songs Aura keeps ready for the next batches (what it found and did
    // not use now) go to the sound worker's list, so they are analysed while charging BEFORE they are proposed; the songs of
    // this batch were sent already by the ordering, too late to count for them. Not while «Pausar historial de escucha» is on.
    val oursIds = ours.mapTo(HashSet()) { it.mediaId }
    val ready = synchronized(AuraOwnState) {
        eligibleTracks().mapNotNull { AuraOwnState.songByTrack[it.key]?.firstOrNull() } +
            artists.flatMap { AuraOwnState.songsByArtist[it].orEmpty() }
    }.filterNot { it.isHeardForSmartQueue(queued) }
        // Second fresh review: only songs Aura could still propose (the same filters as its proposals), so no clip is fetched in vain.
        .filterExplicit(hideExplicit)
        .filterVideoSongs(hideVideos)
        .filterNonMusicForAutoQueue()
        .filter { mi ->
            mi.mediaId !in disliked.songs && !iad1tya.echo.music.utils.UnavailableSongs.isUnavailable(mi.mediaId) &&
                mi.metadata?.artists.orEmpty().none { a ->
                    (a.id != null && a.id in disliked.artists) || a.name.trim().lowercase() in dislikedNames
                }
        }
        .map { it.mediaId }.filter { it.isNotEmpty() && it !in oursIds && !it.isLocalMediaId() }.distinct().take(READY_FOR_SOUND)
    if (ready.isNotEmpty() && !dataStore.get(iad1tya.echo.music.constants.PauseListenHistoryKey, false)) {
        scope.launch(Dispatchers.IO + SilentHandler) {
            runCatching {
                val index = iad1tya.echo.music.sound.SoundStore.snapshot(this@auraOwnSongs)?.index
                val todo = ready.filter { index?.contains(it) != true }
                iad1tya.echo.music.sound.SoundStore.addPending(iad1tya.echo.music.sound.SoundStore.pendingFile(this@auraOwnSongs), todo)
            }
        }
    }
    return ours
}
