package iad1tya.echo.music.playback

import com.music.innertube.YouTube
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.playback.MusicService.Companion.TAG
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

    /** Asked, or known to play without YouTube. */
    private val known = HashSet<String>()
    private val unanswered = HashMap<String, Int>()
    private val verdicts = HashMap<String, Verdict>()

    /** Failed for their content when they were reached; those that ended skipped with the reason said; those YouTube confirms. */
    private val failed = HashSet<String>()
    private val skipped = LinkedHashSet<String>()
    private val skippedForGood = HashSet<String>()
    private var epoch = 0L

    private fun follow(networkEpoch: Long) {
        if (epoch == networkEpoch) return
        epoch = networkEpoch
        known.clear()
        unanswered.clear()
        verdicts.clear()
        failed.clear()
        skipped.clear()
        skippedForGood.clear()
    }

    /** False while the next [NEAR] are known and no skipped song waits for its answer: most song changes ask nothing. */
    @Synchronized
    fun needsAsking(upcoming: List<String>, networkEpoch: Long): Boolean {
        follow(networkEpoch)
        return skipped.isNotEmpty() || upcoming.take(NEAR).any { it !in known }
    }

    /** Songs to ask about in one request. */
    @Synchronized
    fun toAsk(upcoming: List<String>, networkEpoch: Long, playsAnyway: (String) -> Boolean): List<String> {
        if (!needsAsking(upcoming, networkEpoch)) return emptyList()
        upcoming.filterTo(known) { it !in known && playsAnyway(it) }
        return (skipped + upcoming.filter { it !in known }).distinct().take(WINDOW)
    }

    /** YouTube answered about [ids], [blocked] among them. Returns the blocked ones that still need a second opinion. */
    @Synchronized
    fun answered(ids: List<String>, blocked: Set<String>): List<String> {
        known += ids
        val confirmed = ids.filter { it in skipped && it in blocked }.toSet()
        skippedForGood += confirmed
        skipped -= ids.toSet()
        return ids.filter { it in blocked && it !in confirmed }
    }

    /** No answer about [ids]: asked about again with the next song, [TRIES] times per network. */
    @Synchronized
    fun unanswered(ids: Collection<String>) {
        ids.forEach { id ->
            val times = (unanswered[id] ?: 0) + 1
            unanswered[id] = times
            if (times < TRIES) known -= id else {
                known += id
                skipped -= id
            }
        }
    }

    /** [id] was not looked at in this pass: it waits for the next one. */
    @Synchronized
    fun later(id: String) {
        known -= id
    }

    @Synchronized
    fun judged(id: String, twin: MediaMetadata?) {
        known += id
        verdicts[id] = Verdict(twin)
    }

    /** Reached and played from its other link. Only a failure of its content keeps it that way: after a passing one it plays itself. */
    @Synchronized
    fun rescued(id: String, twin: MediaMetadata) {
        if (id in failed) judged(id, twin)
    }

    /** The other link of a song died too: another one is looked for. */
    @Synchronized
    fun twinDied(twinId: String) {
        val of = verdicts.filterValues { it.twin?.id == twinId }.keys
        known -= of
        verdicts -= of
    }

    @Synchronized
    fun failedForContent(id: String) {
        failed += id
    }

    /** Aura moved on from [id] and said why. Only a song that failed for its content is asked about. */
    @Synchronized
    fun skippedWithNotice(id: String) {
        if (id in failed) skipped += id
    }

    /**
     * What changes in the queue [ids]. The song at [current] is never touched. A song in [byHand] is replaced, but never leaves
     * without a word: with no other link it stays and he is told why when it is reached. [ahead]: the places still to play.
     */
    @Synchronized
    fun plan(ids: List<String>, current: Int, ahead: Set<Int>, byHand: Set<String>, networkEpoch: Long): Edit {
        follow(networkEpoch)
        if (verdicts.isEmpty() && skippedForGood.isEmpty()) return Edit(emptyMap(), emptyList())
        val present = ids.filterIndexedTo(HashSet()) { i, _ -> i == current || i in ahead }
        val replace = LinkedHashMap<Int, MediaMetadata>()
        val drop = ArrayList<Int>()
        ids.forEachIndexed { i, id ->
            if (i == current) return@forEachIndexed
            val verdict = verdicts[id]
            val twin = verdict?.twin
            if (twin != null && (present.add(twin.id) || id in byHand)) {
                replace[i] = twin
            } else if (id !in byHand && (verdict != null || id in skippedForGood)) {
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

        /** With the data or battery saver on. */
        const val JUDGED_PER_PASS_SAVING = 1

        const val TRIES = 2
    }
}

private val YOUTUBE_ID = Regex("[A-Za-z0-9_-]{11}")

/**
 * Asks YouTube in one small request (about 2 KB for [DeadSongsAhead.WINDOW] songs) which of the next ones are blocked. A blocked one
 * must also fail in Aura's own resolver for its content before anything is done with it; then the same song is looked for under
 * another link. [apply] runs on the main thread after each one, so the nearest is mended first.
 */
internal suspend fun MusicService.judgeSongsAhead(
    upcoming: List<String>,
    saving: Boolean,
    offlinePlayable: suspend () -> (String) -> Boolean,
    apply: () -> Unit,
) {
    val networkEpoch = NetworkState.epoch.value
    if (!deadAhead.needsAsking(upcoming, networkEpoch) || YTPlayerUtils.identityRejections.isIdentityShaped) return
    val ask = withContext(Dispatchers.IO) {
        val playable = offlinePlayable()
        deadAhead.toAsk(upcoming, networkEpoch) { it.isLocalMediaId() || !YOUTUBE_ID.matches(it) || playable(it) }
    }
    if (ask.isEmpty()) return
    val blocked = withContext(Dispatchers.IO) { YouTube.blockedAmong(ask) }.getOrNull()
    if (NetworkState.epoch.value != networkEpoch) return
    if (blocked == null) {
        deadAhead.unanswered(ask)
        return
    }
    val suspects = deadAhead.answered(ask, blocked)
    if (blocked.isNotEmpty()) Timber.tag(TAG).i("DEAD_AHEAD blocked=%s of=%d", blocked, ask.size)
    apply()
    val now = if (saving) DeadSongsAhead.JUDGED_PER_PASS_SAVING else DeadSongsAhead.JUDGED_PER_PASS
    suspects.drop(now).forEach(deadAhead::later)
    for (id in suspects.take(now)) {
        val song = metadataInQueue(id)
        if (song == null) {
            deadAhead.later(id)
            continue
        }
        if (song.isVideoSong || song.podcastVideoUrl != null) continue // a video has its own way out, the video mode
        val wanted = SameSongTwin.Wanted(id, song.title, song.artists.firstOrNull()?.name, song.duration)
        val dead = withContext(Dispatchers.IO) { playsNowhere(song) }
        if (NetworkState.epoch.value != networkEpoch) return
        if (dead == null) deadAhead.unanswered(listOf(id))
        if (dead != true) continue
        val saved = sameSongTwins[id]?.id ?: sameSongTwinMemory[id]
        val (twinId, searchFailed) = if (saved != null && saved !in sameSongTwinTried) saved to false else {
            val search = withContext(Dispatchers.IO) { searchSameSongTwin(wanted, anonymous = true) }
            search.twin?.let { twin ->
                sameSongTwins[id] = twin
                sameSongTwinMemory.put(id, twin.id)
                withContext(Dispatchers.IO) { sameSongTwinMemory.save() }
            }
            search.twin?.id to search.failed
        }
        if (twinId == null && searchFailed) {
            deadAhead.unanswered(listOf(id))
            continue
        }
        if (NetworkState.epoch.value != networkEpoch) return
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
