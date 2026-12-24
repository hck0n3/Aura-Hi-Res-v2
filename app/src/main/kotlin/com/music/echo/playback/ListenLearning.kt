package iad1tya.echo.music.playback

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.playback.MusicService.Companion.TAG
import iad1tya.echo.music.reco.BrowseBurst
import iad1tya.echo.music.reco.QueueHitStats
import iad1tya.echo.music.reco.QueueModel
import iad1tya.echo.music.reco.QueueTuning
import iad1tya.echo.music.reco.QuickSkipLog
import iad1tya.echo.music.reco.RouteTaste
import iad1tya.echo.music.utils.isLocalMediaId
import iad1tya.echo.music.reco.SongChainMemory
import iad1tya.echo.music.sound.SoundStore
import iad1tya.echo.music.utils.isLocalMediaId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Row 1688/1689: what one smart batch's song carries until it plays: what lifted it ([QueueHitStats.flags]), the batch it came in
 * ([batch], when it was ordered), its place in that batch ([position], from 0), the arms the batch drew ([upMask],
 * [iad1tya.echo.music.reco.QueueTuning.upMask]) and whether the batch drew them at all ([probed]: not in shuffle).
 */
internal class SmartLift(val flags: Int, val batch: Long, val position: Int, val upMask: Int, val probed: Boolean) {
    /** Owner 2026-12-20 («Un modelo que aprenda de verdad»): what [iad1tya.echo.music.reco.QueueModel] read of the song. */
    var features: DoubleArray? = null
}

/** What [learnListening] remembers between song changes. Player (main) thread only. */
internal class ListenLearningState {
    /** The song playing now and, read when it started, whether the smart queue had added it and the queue it started in. */
    var current: iad1tya.echo.music.models.MediaMetadata? = null
    var currentSmart = false
    var currentRequest = false

    /** Fresh review: the song started in shuffle — the order was chance, not the user's choice. */
    var currentShuffled = false
    var startedAt = 0L

    /** Row 2250: [heardSoFarMs] when the song playing now started. */
    var startedHeardMs = 0L

    /** Row 1677: the kind of output when the song playing now started. */
    var currentRoute: RouteTaste.Route? = null

    /** Row 1688: what lifted the song playing now in its batch ([SmartLift]) and its «¿Por qué suena esta?» kind. */
    var currentLift: SmartLift? = null
    var currentReason: String? = null

    /** The last song the user HEARD (an early skip after it does not replace it): X of the next pair. */
    var lastHeard: iad1tya.echo.music.models.MediaMetadata? = null

    /** Row 1690: the session's moment (exercise, focus, party, relax), read by the queue and its chip. Memory only. */
    val moment = SessionMoment.Tracker()

    /** Row 1905: the quick skips in a row — trying songs out is not «no me gusta». Memory only. */
    val burst = BrowseBurst.Tracker()

    /** Row 1906: what the model read of the song playing now when he chose it ([MusicService.userSongFeatures]); null until read. */
    var currentUserFeatures: DoubleArray? = null

    /** Row 1906: the strong signs already taught for the song playing now (true: a like, a list…; false: «No me gusta»). */
    val strongTaught = HashSet<Boolean>()

    /**
     * Row 2251: the song he liked, added to a list or downloaded while it played: leaving it is no rejection. Kept one song longer, for
     * a change that is undone.
     */
    var favouredId: String? = null
}

/**
 * Row 1676 — learns, at each song change, the pair «last heard song → the song that just ended» when the user chose the latter
 * ([SongChainMemory.counts]). Field reads on the player thread; the small write runs on IO, once per song change at most. [allowed]:
 * history not paused, not casting, not a Listen Together guest; [appMovedOn]: an error, a failed song, a «No me gusta» skip or the
 * offline session moved on, not the user. Nothing is logged here (ids and names stay in the private store).
 */
internal fun MusicService.learnListening(newItem: MediaItem?, reason: Int, allowed: Boolean, appMovedOn: Boolean) {
    val s = listenLearning
    val now = SystemClock.elapsedRealtime()
    val heardSoFar = heardSoFarMs()
    val ended = s.current
    val heardMs = heardSoFar - s.startedHeardMs
    val endedSmart = s.currentSmart
    val endedRequest = s.currentRequest
    val endedRoute = s.currentRoute
    val endedShuffled = s.currentShuffled
    val endedLift = s.currentLift
    val endedReason = s.currentReason
    val endedUserFeatures = s.currentUserFeatures
    val newId = newItem?.mediaId
    // The same song again (the crossfade path after the transition, a rebuilt item): nothing changes, its start time stays.
    if (ended != null && ended.id == newId) return
    s.current = newItem?.metadata
    s.currentSmart = newId != null && (newId in queueAddedIds || newId in exactStyle.gatedIds)
    // Row 1688 (fresh review): read once and removed, so the map only holds songs not yet started.
    s.currentLift = (if (newId != null) smartLiftFlags.remove(newId) else null)?.takeIf { s.currentSmart }
    s.currentReason = if (s.currentSmart && newId != null) queueReasons.value[newId]?.kind?.name else null
    s.currentRequest = QuickSkipLog.isMusicRequestContext(radioOriginContextId)
    s.currentRoute = RouteTaste.current
    s.currentShuffled = player.shuffleModeEnabled
    shuffleOnNow = s.currentShuffled
    s.startedAt = now
    s.startedHeardMs = heardSoFar
    // Row 1906: a song he chose (the queue did not add it), not in shuffle: what the model reads of it, read once off the main
    // thread; learned from when it ends, like the queue's songs (and from a like or a «No me gusta» while it plays).
    s.currentUserFeatures = null
    s.strongTaught.clear()
    if (s.favouredId != ended?.id && s.favouredId != newId) s.favouredId = null
    val started = newItem?.metadata
    if (started != null && !s.currentSmart && !s.currentShuffled && !s.currentRequest && allowed && !started.id.isLocalMediaId()) {
        scope.launch {
            // Runs after this change is learned (the player thread), so the last song he heard is already the one before it.
            val x = runCatching { userSongFeatures(started, s.lastHeard) }.getOrNull()
            if (s.current?.id == started.id && s.startedAt == now) s.currentUserFeatures = x
        }
    }
    if (ended == null || !allowed) s.burst.forget()
    if (ended == null) return
    // Row 1905: a try while browsing teaches what lasts at half weight, the song he stops at double (with the history paused,
    // casting or as a guest nothing is counted, as below).
    val burstBefore = s.burst.streakBefore(ended.id)
    val kind = if (!allowed) BrowseBurst.Kind.NORMAL else s.burst.onEnded(
        ended.id,
        userSkip = reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && !appMovedOn,
        natural = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
        heardMs = heardMs,
        neutral = appMovedOn || (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && reason != Player.MEDIA_ITEM_TRANSITION_REASON_SEEK),
    )
    val times = when (kind) {
        BrowseBurst.Kind.BURST_SKIP -> if (BrowseBurst.keepsHalf(burstBefore)) 1 else 0
        BrowseBurst.Kind.STOP -> 2
        BrowseBurst.Kind.NORMAL -> 1
    }
    if (allowed && kind == BrowseBurst.Kind.BURST_SKIP) QueueTrace.noteBrowse()
    // Row 1722 (owner 2026-12-20, «medirlo todo como se debe»): each song that sounded, where it came from and how it ended; with
    // the history paused, casting or as a guest, nothing (the same rule as every count below). Ids and counts only.
    if (allowed) traceEnded(ended, heardMs, reason, appMovedOn, endedSmart, endedLift, endedReason, endedShuffled)
    if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
        reason != Player.MEDIA_ITEM_TRANSITION_REASON_SEEK &&
        reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
    ) return
    val step = SongChainMemory.Step(
        heardMs = heardMs,
        endedNaturally = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
        userChosen = !endedSmart && !endedShuffled,
        allowed = allowed && !appMovedOn && !endedRequest,
    )
    if (!step.allowed) return
    // Row 1677: on the output it played on, a song heard to its end or skipped early (in 30 s) — any song, the queue's too.
    val early = reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && heardMs in 0L until SongChainMemory.MIN_HEARD_MS
    if (endedRoute != null && (step.endedNaturally || early)) {
        val artistName = ended.artists.firstOrNull()?.name
        scope.launch(Dispatchers.IO) { runCatching { repeat(times) { RouteTaste.record(this@learnListening, endedRoute, artistName, step.endedNaturally) } } }
    }
    // Row 1691 («Similitud por sonido»): the same song, heard to its end or skipped early, feeds his sound taste (any song; ids only).
    if (step.endedNaturally || early) {
        val heardToEnd = step.endedNaturally
        // Fresh review: never a song of his own files or cloud (no catalogue id the analysis could fetch).
        if (!ended.id.isLocalMediaId()) {
            scope.launch(Dispatchers.IO) { runCatching { repeat(times) { SoundStore.recordTaste(this@learnListening, ended.id, heardToEnd) } } }
        }
    }
    // Row 1690: the same heard-to-its-end / skipped-early song tells the session's moment (memory only, no I/O).
    if (step.endedNaturally || early) noteMomentSong(ended.id, step.endedNaturally, endedRoute, now)
    // Row 1688: a song the queue added, listened to (heard, as below) or skipped early; counts only, per week.
    if (endedSmart && (SongChainMemory.heard(step) || early)) {
        val hit = SongChainMemory.heard(step)
        scope.launch(Dispatchers.IO) { runCatching { QueueHitStats.record(this@learnListening, hit, endedLift?.flags ?: 0, endedReason) } }
        // Owner 2026-12-20 («Un modelo que aprenda de verdad»): the model learns from the same song, not played in shuffle.
        val features = endedLift?.features
        if (features != null && !endedShuffled) {
            val weight = BrowseBurst.weightOf(kind)
            scope.launch(Dispatchers.IO) { runCatching { QueueModel.learn(this@learnListening, features, hit, weight) } }
        }
        // Row 1689 (third fresh review): one of the first songs of a batch that drew arms, not played in shuffle: its batch's rate.
        if (endedLift != null && endedLift.probed && endedLift.position < QueueTuning.FIRST_K && !endedShuffled) {
            scope.launch(Dispatchers.IO) {
                runCatching { QueueTuning.recordFirstPlay(this@learnListening, endedLift.batch, endedLift.upMask, hit) }
            }
        }
    }
    // Row 1906: a song he chose, heard or skipped early, teaches the model too ([QueueModel.Feature.USER] tells them apart).
    if (!endedSmart && endedUserFeatures != null && !endedShuffled && (SongChainMemory.heard(step) || early)) {
        val heard = SongChainMemory.heard(step)
        val weight = BrowseBurst.weightOf(kind)
        scope.launch(Dispatchers.IO) { runCatching { QueueModel.learn(this@learnListening, endedUserFeatures, heard, weight) } }
    }
    if (!SongChainMemory.heard(step)) return
    val x = s.lastHeard
    s.lastHeard = ended
    if (x == null || !SongChainMemory.counts(step)) return
    val xArtist = x.artists.firstOrNull()?.name
    val yArtist = ended.artists.firstOrNull()
    scope.launch(Dispatchers.IO) {
        runCatching { SongChainMemory.record(this@learnListening, x.id, xArtist, ended.id, yArtist?.name, yArtist?.id) }
    }
}

/**
 * Row 1906 (owner 2026-12-21, «Sí, con esos números»): a like, adding the song to a list, downloading it or playing it again
 * teaches the model as two songs heard; «No me gusta» as two skips. Only the song playing now, once per kind while it plays, with
 * what the model read of it (the queue's or his own choice), and never with the history paused, casting, as a guest or in shuffle.
 * The player thread only; the small write runs on IO.
 */
internal fun MusicService.learnStrongSign(mediaId: String?, liked: Boolean, allowed: Boolean) {
    val s = listenLearning
    if (mediaId != null && s.current?.id == mediaId) s.favouredId = if (liked) mediaId else null
    if (!allowed || mediaId == null || s.current?.id != mediaId || s.currentShuffled || s.currentRequest) return
    val x = s.currentLift?.features ?: s.currentUserFeatures ?: return
    if (!s.strongTaught.add(liked)) return
    scope.launch(Dispatchers.IO) { runCatching { QueueModel.learn(this@learnStrongSign, x, liked, STRONG_SIGN_WEIGHT, measured = false) } }
}

/**
 * Rows 2251/2252: leaving [endedId] is no judgement on it — he liked it while it played, or it never sounded (the queue restored when
 * the app opens starts on its first song and moves to the saved one; a paused song he passes over). Player thread, field reads only.
 */
internal fun MusicService.skipIsNoJudgement(endedId: String?): Boolean {
    val s = listenLearning
    if (endedId == null || s.current?.id != endedId) return false
    return s.favouredId == endedId || (!player.playWhenReady && heardSoFarMs() - s.startedHeardMs <= 0L)
}

/** Row 1906: the owner's number — a strong sign teaches as two songs. */
internal const val STRONG_SIGN_WEIGHT = 2.0

/**
 * Row 1677 — reads the kind of output the music goes to ([RouteTaste.routeOf]) on an audio-device event and when playback starts;
 * never polled. Logs the kind only (`TASTE route=car`), never a device name.
 */
internal fun MusicService.refreshListeningRoute(androidAuto: Boolean) {
    val route = runCatching {
        RouteTaste.routeOf(iad1tya.echo.music.eq.audio.OutputClassifier.detect(this), androidAuto)
    }.getOrNull() ?: return
    if (RouteTaste.current == route) return
    RouteTaste.current = route
    if (listenLearning.current != null && listenLearning.currentRoute == null) listenLearning.currentRoute = route
    Timber.tag(TAG).i("TASTE route=%s", route.key)
}

/** Row 1722: the «QUEUE_SONG» line of the song that ended, its repeat, and every [QueueTrace.SUMMARY_EVERY] songs the summary. */
private fun MusicService.traceEnded(
    ended: iad1tya.echo.music.models.MediaMetadata,
    heardMs: Long,
    reason: Int,
    appMovedOn: Boolean,
    smart: Boolean,
    lift: SmartLift?,
    why: String?,
    shuffled: Boolean,
) {
    val source = when {
        smart && (lift?.flags?.let(QueueHitStats::hasAura) == true || iad1tya.echo.music.playback.AuraOwnState.wasProposed(ended.id)) ->
            QueueTrace.Source.AURA
        // Review: offline, the queue is filled from the library, not by YouTube.
        smart && PlaybackOfflineSession.isActive -> QueueTrace.Source.LIBRARY
        smart -> QueueTrace.Source.YOUTUBE
        else -> QueueTrace.Source.USER
    }
    val end = QueueTrace.endOf(
        natural = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
        userSkip = reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && !appMovedOn,
        heardMs = heardMs,
        earlyMs = SongChainMemory.MIN_HEARD_MS,
    )
    val artist = ended.artists.firstOrNull()
    val artistKey = artist?.id?.takeIf { it.isNotBlank() } ?: artist?.name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
    val repeat = QueueTrace.repeatOf(ended.id, artistKey)
    Timber.tag(TAG).i(
        "QUEUE_SONG id=%s src=%s batch=%s pos=%s why=%s end=%s heard=%ds shuffle=%b rep=%s",
        // Review: a local or cloud song's id is a path (and a cloud remote's name): never written.
        if (ended.id.isLocalMediaId()) "local" else ended.id, source.key, lift?.batch?.takeIf { it > 0 }?.toString() ?: "-", lift?.position?.takeIf { it >= 0 }?.toString() ?: "-",
        why ?: "-", end.name.lowercase(), (heardMs / 1000).coerceAtLeast(0), shuffled, repeat,
    )
    QueueTrace.noteEnded(ended.id, artistKey, source, end, repeat)?.let {
        Timber.tag(TAG).i("QUEUE_SUMMARY %s", it)
        logLearnHealth() // Row 1909: with the same cadence, every 10 songs
    }
}


/**
 * Row 1909 (owner 2026-12-21, «4. Vigilante del aprendizaje … En el registro: cada 10 canciones, una línea LEARN_HEALTH solo con
 * números»): so his shared log shows whether Aura learns. The model's songs and how many were heard, its own measure against «sin
 * él» (row 1908) and whether it moves the queue, today's quick skips and soft likes, and the songs his sessions' map knows (row
 * 1907). Numbers only (AGENTS.md rule 4); read off the main thread once per 10 songs, with the queue summary.
 */
internal fun MusicService.logLearnHealth() {
    scope.launch(Dispatchers.IO) {
        runCatching {
            val ctx = this@logLearnHealth
            val model = QueueModel.current(ctx)
            val check = QueueModel.check(ctx)
            val zone = java.time.ZoneId.systemDefault()
            val today = java.time.LocalDate.now(zone)
            fun isToday(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalDate() == today
            Timber.tag(TAG).i(
                "LEARN_HEALTH model=%d heard=%d check=%.1f%% checked=%d moves=%b skipsToday=%d softLikesToday=%d map=%d",
                model.examples, model.heard, check.gainPercent, check.n,
                model.examples >= QueueModel.MIN_EXAMPLES && model.trusted,
                QuickSkipLog.read(ctx).count { isToday(it.atMs) },
                iad1tya.echo.music.reco.SoftLikeLog.read(ctx).count { isToday(it.atMs) },
                iad1tya.echo.music.reco.SongMap.current(ctx)?.size ?: 0,
            )
        }
    }
}
