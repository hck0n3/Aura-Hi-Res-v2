package iad1tya.echo.music.playback

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.playback.MusicService.Companion.TAG
import iad1tya.echo.music.utils.isLocalMediaId
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import timber.log.Timber

/*
 * Row 2366 (owner 2026-12-31, «Canciones que combinen»: yes to «¿Pongo en Aura el orden que combina?», without spoiling the infinite
 * queue): with «Transición DJ» or «DJ Pro» on, the ends of the next few songs are heard before their turn and those songs, which the
 * queue already chose, are put in the order in which each goes well with the one before ([MatchOrder]). Each song is heard once ever
 * and put in order once; the one that comes next stays. Same as `match_ahead.rs` in Aura PC.
 *
 * Rule 7: one song at a time at the lowest priority, with the gates of every other DJ measure ([djAnalysisAllowed]). What is on the
 * phone is read from there; the rest only over a network that is not metered, in memory. On mobile data the queue stays as it was.
 */

private const val MATCH_FIRST_MS = 25_000L
private const val MATCH_AGAIN_MS = 20_000L
private const val MATCH_TRIES = 4
private const val MATCH_MIN_MS = 60_000L
private const val MATCH_MAX_MS = 20 * 60_000L

private fun MusicService.djMatchOn(): Boolean =
    djMixActive() && !_videoMode.value && djMix.factsLoaded && djAnalysisAllowed()

private fun MusicService.djMatchGroup(): List<Pair<Int, MediaItem>>? {
    if (djMix.matchedGeneration != queueGeneration) {
        djMix.matched.clear()
        djMix.matchedGeneration = queueGeneration
    }
    return songsToMatch { it !in djMix.matched }
}

private fun MusicService.djMatchNetwork(): Boolean = !dataSaverEnabled && !PlaybackOfflineSession.isActive &&
    !runCatching { connectivityManager.isActiveNetworkMetered }.getOrDefault(true)

/** The songs whose links the preload resolves too, so they can be heard: none when they would not be. Player thread. */
internal fun MusicService.djMatchLinksWanted(): List<String> =
    if (!djMatchOn() || !djMatchNetwork()) emptyList()
    else djMatchGroup().orEmpty().map { it.second.mediaId }.filter { !djMatchKnown(it) && it !in djMix.matchTried && !it.isLocalMediaId() }

/** The live link of [id], with its length and how long it lasts, or null. */
internal fun MusicService.djMatchLink(id: String): Uri? =
    songUrlCache[id]?.takeIf { it.expiresAt > System.currentTimeMillis() }?.url?.toUri()
        ?.takeIf { it.host?.endsWith("googlevideo.com") == true && (it.getQueryParameter("clen")?.toLongOrNull() ?: 0L) > 0L }

/** From [djMixOnSchedule], at each plan of a song's mix: once per song that plays. */
internal fun MusicService.djMatchAhead(currentId: String?) {
    if (currentId == null || djMix.matchFor == currentId && djMix.matchJob?.isActive == true) return
    djMix.matchJob?.cancel()
    djMix.matchFor = currentId
    if (!djMixActive()) return
    djMix.matchJob = scope.launch {
        delay(MATCH_FIRST_MS)
        repeat(MATCH_TRIES) { attempt ->
            if (player.currentMediaItem?.mediaId != currentId) return@launch
            if (player.isPlaying && djMatchOn()) {
                if (djMatchOnce(currentId, last = attempt == MATCH_TRIES - 1)) return@launch
                if (attempt == 0 && djMatchLinksWanted().any { djMatchLink(it) == null }) preloadToMatch()
            }
            delay(MATCH_AGAIN_MS)
        }
    }
}

/** True when there is nothing left to do while this song plays. */
private suspend fun MusicService.djMatchOnce(currentId: String, last: Boolean): Boolean {
    // A mix about to start, or under way, has the queue as it is.
    if (secondaryPlayer != null || isCrossfading) return false
    val found = djMatchGroup() ?: return false
    val ids = found.map { it.second.mediaId }
    fun same() = player.currentMediaItem?.mediaId == currentId && djMatchGroup()?.map { it.second.mediaId } == ids
    var missing = false
    for ((_, item) in found) {
        if (djMatchKnown(item.mediaId) || item.mediaId in djMix.matchTried) continue
        if (!djMatchHear(item)) missing = true
        if (!same() || !djMatchOn()) return false // what was heard stays known
    }
    if (missing && !last || secondaryPlayer != null || isCrossfading) return false
    // Their places as they are now: a song that already played may have left the queue meanwhile. Nothing waits from here on.
    val songs = djMatchGroup() ?: return false
    if (songs.map { it.second.mediaId } != ids) return false
    val at = songs[1].first
    fun artist(mi: MediaItem) = mi.metadata?.artists?.firstOrNull()?.name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
    fun ends(mi: MediaItem) = djMix.facts[mi.mediaId].let { f ->
        MatchOrder.Ends(f?.keyA?.coerceAtLeast(0) ?: 0, f?.keyZ?.coerceAtLeast(0) ?: 0, f?.paceA ?: 0.0, f?.paceZ ?: 0.0, artist(mi))
    }
    val moment = listenLearning.moment.moment
    val order = MatchOrder.arrange(
        songs = songs.drop(1).map { ends(it.second) },
        before = listOfNotNull(player.currentMediaItem, songs[0].second).map(::ends),
        after = (at + songs.size - 1 until minOf(at + songs.size - 1 + ArtistSpacing.WINDOW, player.mediaItemCount)).map { artist(player.getMediaItemAt(it)) },
        slowerFirst = (QueueEnergy.isNight(java.time.LocalTime.now().hour) && moment?.fast != true) || moment?.fast == false, // row 1690
    )
    val known = ids.drop(1).count(::djMatchKnown)
    if (known < 2) return true // nothing to compare: they can still be heard while the next song plays
    val moved = order.withIndex().count { (place, song) -> place != song }
    if (moved > 0 && !putInOrder(at, order)) return true
    djMix.matched.addAll(ids.drop(1))
    Timber.tag(TAG).i("QUEUE matched=%d known=%d", moved, known) // counts only
    return true
}

private fun MusicService.djMatchKnown(id: String): Boolean = djMix.facts[id]?.let { it.keyA >= 0 && it.keyZ >= 0 } == true

/** Hears both ends of [item] and keeps what they are; false when its bytes cannot be reached now, so it is worth another try. */
private suspend fun MusicService.djMatchHear(item: MediaItem): Boolean {
    val id = item.mediaId
    val link = djMatchLink(id)?.takeIf { djMatchNetwork() }
    // To the millisecond in the link; the metadata only knows the second.
    val durationMs = link?.getQueryParameter("dur")?.toDoubleOrNull()?.let { (it * 1_000).toLong() }
        ?: item.metadata?.duration?.times(1_000L) ?: 0L
    if (durationMs !in MATCH_MIN_MS..MATCH_MAX_MS) return durationMs > 0L // a jingle or a mix: it keeps its place
    val uri = item.localConfiguration?.uri
    val job = currentCoroutineContext().job // a skip stops the reading too, which others wait for (row 2338)
    val remote = link?.let {
        DjAheadMeasure.RemoteBytes(it.getQueryParameter("clen")!!.toLong()) { from, size ->
            runCatching { runBlocking(job) { runCatching { streamPiece(it, from, size) }.getOrNull() } }.getOrNull()?.takeIf { b -> b.size.toLong() == size }
        }
    }
    var tried = false
    val heard = withContext(DjAheadMeasure.dispatcher) {
        val here = runCatching {
            DjAheadMeasure.sources(id, uri, downloadCache, playerCache).firstOrNull { DjAheadMeasure.headBytes(it) > 0L && DjAheadMeasure.hasTail(it, durationMs) }
        }.getOrNull()
        listOfNotNull(here, remote?.let { DjAheadMeasure.Source(null, id, null, it) }).firstNotNullOfOrNull { source ->
            if (!job.isActive) return@firstNotNullOfOrNull null
            tried = true
            runCatching {
                DjAheadMeasure.ends(this@djMatchHear, source)?.let { head ->
                    if (!job.isActive) null else DjAheadMeasure.ends(this@djMatchHear, source, durationMs)?.let { head to it }
                }
            }.getOrNull()
        }
    }
    if (heard == null || remote?.failed == true) {
        if (!tried || remote?.failed == true) return false
        djMix.matchTried += id
        return true
    }
    val (head, tail) = heard
    val old = djMix.facts[id] ?: DjTrackFactsStore.Facts()
    djMixPut(id, old.copy(keyA = head.key, keyZ = tail.key, paceA = head.bpm, paceZ = tail.bpm))
    return true
}
