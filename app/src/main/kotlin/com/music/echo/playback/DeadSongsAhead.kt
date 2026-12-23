package iad1tya.echo.music.playback

import com.music.innertube.YouTube
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.utils.NetworkState
import iad1tya.echo.music.utils.UnavailableSongs
import iad1tya.echo.music.utils.YTPlayerUtils
import iad1tya.echo.music.utils.isLocalMediaId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Row 2210 (owner 2026-12-23, «la canción la volví a poner y se la salta. Necesito que ahora pueda reproducir todo»): the queue
 * held songs YouTube had blocked; each was skipped when reached, and «Anterior» fell on it again. This remembers what was asked
 * about the songs ahead and what to do with the dead ones: another link of the same song in its place, or out of this queue
 * (never out of a list of his). Pure, thread safe; what it knows is of one network (a new one can be another country).
 */
class DeadSongsAhead {
    /** [twin] null: the song plays from nowhere. */
    private data class Verdict(val twin: MediaMetadata?)

    data class Edit(val replace: Map<Int, MediaMetadata>, val drop: List<Int>) {
        val isEmpty get() = replace.isEmpty() && drop.isEmpty()
    }

    private val asked = HashSet<String>()
    private val verdicts = HashMap<String, Verdict>()

    /** Songs that failed for their content when they were reached: once YouTube confirms the block they leave the queue wherever they are. */
    private val skipped = LinkedHashSet<String>()
    private val skippedForGood = HashSet<String>()
    private var epoch = 0L

    /** Songs to ask about in one request, or none while the next [NEAR] are known and no skipped song waits for its answer. */
    @Synchronized
    fun toAsk(upcoming: List<String>, networkEpoch: Long, playsAnyway: (String) -> Boolean): List<String> {
        if (epoch != networkEpoch) {
            epoch = networkEpoch
            asked.clear()
            verdicts.clear()
            skippedForGood.clear()
        }
        fun open(id: String) = id !in asked && !playsAnyway(id)
        if (skipped.isEmpty() && upcoming.take(NEAR).none(::open)) return emptyList()
        return (skipped + upcoming.filter(::open)).distinct().take(WINDOW)
    }

    /** YouTube answered about [ids], [blocked] among them. Returns the blocked ones that still need a second opinion. */
    @Synchronized
    fun answered(ids: List<String>, blocked: Set<String>): List<String> {
        asked += ids
        skippedForGood += ids.filter { it in skipped && it in blocked }
        skipped -= ids.toSet()
        return ids.filter { it in blocked && it !in skippedForGood }
    }

    /** A blocked song could not be judged now: it is asked about again. */
    @Synchronized
    fun askAgain(id: String) {
        asked -= id
    }

    @Synchronized
    fun judged(id: String, twin: MediaMetadata?) {
        verdicts[id] = Verdict(twin)
    }

    @Synchronized
    fun skippedWithNotice(id: String) {
        skipped += id
    }

    /**
     * What changes in the queue [ids]. The song at [current] is never touched, and a song in [byHand] without another link stays:
     * he is told why when it is reached.
     */
    @Synchronized
    fun plan(ids: List<String>, current: Int, byHand: Set<String>): Edit {
        if (verdicts.isEmpty() && skippedForGood.isEmpty()) return Edit(emptyMap(), emptyList())
        val present = ids.toHashSet()
        val replace = LinkedHashMap<Int, MediaMetadata>()
        val drop = ArrayList<Int>()
        ids.forEachIndexed { i, id ->
            if (i == current) return@forEachIndexed
            val verdict = verdicts[id]
            val twin = verdict?.twin
            if (twin != null && present.add(twin.id)) {
                replace[i] = twin
            } else if (twin != null || id in skippedForGood || (verdict != null && id !in byHand)) {
                drop.add(i)
            }
        }
        return Edit(replace, drop)
    }

    companion object {
        const val NEAR = 5
        const val WINDOW = 20

        /** Second opinions of one pass: a whole answer of «blocked» is YouTube failing, not twenty dead songs. */
        const val JUDGED_PER_PASS = 6
    }
}

private val YOUTUBE_ID = Regex("[A-Za-z0-9_-]{11}")

/**
 * Asks YouTube in one small request (about 2 KB for [DeadSongsAhead.WINDOW] songs) which of the next ones are blocked. A blocked one
 * must also fail in Aura's own resolver for its content before anything is done with it; then the same song is looked for under
 * another link. [apply] runs on the main thread after each one, so the nearest is mended first.
 */
internal suspend fun MusicService.judgeSongsAhead(upcoming: List<String>, apply: () -> Unit) {
    val networkEpoch = NetworkState.epoch.value
    val ask = withContext(Dispatchers.IO) {
        deadAhead.toAsk(upcoming, networkEpoch) { it.isLocalMediaId() || !YOUTUBE_ID.matches(it) || isSongFullyCached(it) }
    }
    if (ask.isEmpty() || PlaybackOfflineSession.isActive || YTPlayerUtils.identityRejections.isIdentityShaped) return
    val blocked = withContext(Dispatchers.IO) { YouTube.blockedAmong(ask) }.getOrNull() ?: return
    if (NetworkState.epoch.value != networkEpoch) return
    val suspects = deadAhead.answered(ask, blocked)
    if (blocked.isNotEmpty()) Timber.tag(TAG).i("DEAD_AHEAD blocked=%s of=%d", blocked, ask.size)
    apply()
    suspects.drop(DeadSongsAhead.JUDGED_PER_PASS).forEach(deadAhead::askAgain)
    for (id in suspects.take(DeadSongsAhead.JUDGED_PER_PASS)) {
        val song = metadataInQueue(id)
        if (song == null) {
            deadAhead.askAgain(id)
            continue
        }
        if (song.isVideoSong || song.podcastVideoUrl != null) continue // a video has its own way out, the video mode
        val wanted = SameSongTwin.Wanted(id, song.title, song.artists.firstOrNull()?.name, song.duration)
        val dead = withContext(Dispatchers.IO) { playsNowhere(song) }
        if (dead == null || NetworkState.epoch.value != networkEpoch) deadAhead.askAgain(id)
        if (dead != true || NetworkState.epoch.value != networkEpoch) continue
        val known = sameSongTwins[id]?.id ?: sameSongTwinMemory[id]
        val (twinId, searchFailed) = if (known != null && known !in sameSongTwinTried) known to false else {
            val search = withContext(Dispatchers.IO) { searchSameSongTwin(wanted, anonymous = true) }
            search.twin?.let { twin ->
                sameSongTwins[id] = twin
                sameSongTwinMemory.put(id, twin.id)
                withContext(Dispatchers.IO) { sameSongTwinMemory.save() }
            }
            search.twin?.id to search.failed
        }
        if (twinId == null && searchFailed) {
            deadAhead.askAgain(id)
            continue
        }
        sameSongTwinTried.add(id)
        // Owner 2026-12-15: only a song that plays from nowhere is hidden from the lists.
        if (twinId == null) UnavailableSongs.markBlocked(id) else UnavailableSongs.forgetFailure(id)
        deadAhead.judged(id, twinId?.let { twinMetadata(song, it) })
        Timber.tag(TAG).i("DEAD_AHEAD id=%s -> %s", id, twinId ?: "none")
        apply()
    }
}

/** True: Aura's own resolver (every source it plays from) fails for the song's content. Null: it could not tell. */
private suspend fun MusicService.playsNowhere(song: MediaMetadata): Boolean? {
    val error = withContext(YTPlayerUtils.BackgroundResolve()) {
        YTPlayerUtils.playerResponseForPlayback(
            videoId = song.id,
            audioQuality = audioQuality,
            connectivityManager = connectivityManager,
            context = this@playsNowhere,
            knownArtist = song.artists.joinToString(", ") { it.name }.replace(" - Topic", "").ifBlank { null },
            knownTitle = song.title,
            knownDurationMs = song.duration.takeIf { it > 0 }?.let { it * 1000L },
        )
    }.exceptionOrNull() ?: return false
    currentCoroutineContext().ensureActive()
    val verdict = error as? YTPlayerUtils.StreamResolutionException ?: return null
    if (!verdict.contentLevel) return null
    return !isAgeGateReason(verdict.reason)
}
