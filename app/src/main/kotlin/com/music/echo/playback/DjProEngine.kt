package iad1tya.echo.music.playback

import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.playback.audio.DjBeatAnalysis
import iad1tya.echo.music.playback.audio.DjSections
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToLong

/*
 * Row 2370 («DJ Pro», owner 2026-12-31: «que sea como los DJ de verdad y mezcle como ellos»): the automatic mix of «Transición DJ» made
 * as a live DJ does. The song that ends leaves when a phrase of it ends; the next one comes in already under way, so that its strong part
 * lands right there; how the two are mixed is in [iad1tya.echo.music.playback.audio.DjLive] (row 2391). A mode of its own, off by default. Row 2371: never at once
 * with «Transición DJ», and it acts without its measures, after a jump near the end and on a change by hand too; only a song too
 * short, or a jump to the very last seconds, is mixed as «Transición DJ» does.
 * Main thread only, but for the measures. The same numbers as in Aura for PC.
 */

internal fun MusicService.djMixProOn(): Boolean = crossfadeDjProHint && djMixActive()

/** The «DJ Pro» mix planned (or under way) out of the song [outId]. */
internal fun MusicService.djMixProOf(outId: String?): DjProPlan? = djMix.pro?.takeIf { it.outId == outId }

/**
 * From [scheduleCrossfade]: the coming mix, or none. An incoming player already prepared for one keeps it while it can still be
 * done, and one prepared for a usual mix is never given another start. The plan of a mix under way stays.
 */
internal fun MusicService.djMixPlanPro() {
    if (isCrossfading) return
    val plan = djMixProNow()
    if (secondaryPlayer == null) {
        djMix.preparedPro = null
        djMix.pro = plan
        return
    }
    val prepared = djMix.preparedPro
    djMix.pro = prepared?.takeIf { plan != null && it.outId == plan.outId && it.inId == plan.inId && player.currentPosition <= it.startMs + 50.0 }
}

/** What the plan was made for no longer holds, with nothing that planned it again: the speed, a room, a song on repeat. */
internal fun MusicService.djMixProStale(targetId: String?): Boolean = djMixProOf(player.currentMediaItem?.mediaId)?.let {
    it.inId != targetId || !djMixProOn() || inListenRoom || player.playbackParameters != PlaybackParameters.DEFAULT
} == true

/**
 * How long a song whose «DJ Pro» mix waits for the next one stays whole, in its own ms: that mix starts well before the end, and
 * falling from there it would be silent long before it. It leaves as late as in a usual mix instead. 0 = it was not to be mixed so.
 */
internal fun MusicService.djMixProHoldMs(): Long {
    val p = player
    val id = p.currentMediaItem?.mediaId
    if (djMixProOf(id) == null || p.duration == C.TIME_UNSET) return 0L
    return p.duration - (djMix.facts[id]?.relTailMs ?: 0L).coerceAtLeast(0L) - crossfadeDjDurationOf(p).toLong()
}

private fun MusicService.djMixProNow(): DjProPlan? {
    val p = player
    if (!djMixProOn() || inListenRoom || _videoMode.value || p.playbackParameters != PlaybackParameters.DEFAULT) return null
    val durationMs = p.duration
    if (durationMs == C.TIME_UNSET) return null
    val outId = p.currentMediaItem?.mediaId ?: return null
    val index = CrossfadePlanning.crossfadeTargetIndex(p.repeatMode == Player.REPEAT_MODE_ONE, p.currentMediaItemIndex, p.nextMediaItemIndex)
    if (index == C.INDEX_UNSET || index >= p.mediaItemCount) return null
    val next = p.getMediaItemAt(index)
    if (next.mediaId == outId || isNotRecommendedArtistItem(next)) return null // the second one is never mixed into
    val seconds = next.metadata?.duration
    if (!djMixProSong(p.currentMediaItem) || !djMixProSong(next)) return null
    // Row 2371: not measured, or on another version of it: planned without.
    val out = djMix.facts[outId]?.takeIf { TailSilenceHintStore.durationMatches(it.durationMs, durationMs) } ?: DjTrackFactsStore.Facts()
    val inc = djMix.facts[next.mediaId]?.takeIf { it.durationMs == 0L || DjMixPlanning.sameStream(it.durationMs, seconds) } ?: DjTrackFactsStore.Facts()
    return DjProPlanning.plan(
        outId, next.mediaId,
        nowMs = p.currentPosition.toDouble(),
        durationMs = durationMs.toDouble(),
        nextMs = (seconds ?: 0).coerceAtLeast(0) * 1_000.0,
        out = out,
        inc = inc,
        // Row 1479, and rule 7: a stretch costs a little of the processor.
        matchable = DjMixPlanning.stretchAllowedFormat(inc.hiResA, float32ProcessingOn) && djBeatAllowed(),
        both = djMixBothMove(outId),
        brief = djMixBrief(outId, next.mediaId),
        oneDrum = djMixOneDrum(outId, next.mediaId),
        halves = djMixByHalves(outId, next.mediaId),
    )
}

/** Row 2371: a podcast (one of YouTube's is known by its length), a long session or a radio station is always heard whole. */
private fun djMixProSong(item: MediaItem?): Boolean {
    val id = item?.mediaId ?: return false
    if ((item.metadata?.duration ?: 0) > DjProPlanning.MAX_SONG_MS / 1_000L) return false
    return !id.startsWith("http://", ignoreCase = true) && !id.startsWith("https://", ignoreCase = true)
}

/**
 * Row 2371 — from [tryManualCrossfade], once the change ran on the new player and before it loads: with «DJ Pro» the song asked for
 * comes in already under way. Not the one gone back to ([wentBack]), the same song again ([fromId]), one that was given its own
 * start, a podcast or one of unknown length.
 */
internal fun MusicService.djMixProEnter(incoming: Player, fromId: String?, wentBack: Boolean) {
    djMix.manualPro = null
    djMix.entrance?.found?.cancel()
    djMix.entrance = null
    val item = incoming.currentMediaItem ?: return
    if (!djMixProOn() || inListenRoom || _videoMode.value || wentBack || item.mediaId == fromId || !djMixProSong(item)) return
    if (incoming.currentPosition > 0L) return
    val seconds = item.metadata?.duration ?: 0
    val facts = djMix.facts[item.mediaId]?.takeIf { it.durationMs == 0L || DjMixPlanning.sameStream(it.durationMs, seconds) }
    // Row 2409: with little left of the old song the mix is shorter, and its strong part comes sooner.
    val left = fadingPlayer?.let { out -> out.duration.takeIf { it != C.TIME_UNSET }?.let { it - out.currentPosition } }
    djMix.manualMs = if (djMixBrief(fromId, item.mediaId)) DjProPlanning.MIN_MANUAL_BRIEF_MS else DjProPlanning.MIN_MANUAL_MS // row 2413
    val fadeMs = CrossfadePlanning.outgoingFadeDurationMs(maxOf(crossfadeSettingMs, djMix.manualMs).toLong(), left)
    djMix.manualFadeMs = fadeMs.toDouble()
    val at = DjProPlanning.manualEnterMs(facts, seconds * 1_000.0, fadeMs.toDouble())?.roundToLong() ?: return
    djMix.manualPro = item.mediaId
    djMix.cameIn = item.mediaId to at
    internalSeek { incoming.seekTo(at) } // row 1180: not a user seek
    traceCrossfade("dj-pro-enter", "startMs=$at measured=${if ((facts?.takeA ?: -1L) >= 0L) 1 else 0}", id = item.mediaId)
    // Row 2427: looked for from this moment on, and not once the new player sounds: most of it is done by then.
    val enough = left == null || left >= fadeMs + HEAR_MOST_MS + ENTRANCE_MOST_MS
    if (!enough || !djMixProUnknown(item)) return
    fadingPlayer?.takeIf { djMixCanMatch(it, incoming) }?.let { out -> scope.launch { djMixHearOld(out) } }
    val entrance = DjEntrance(item.mediaId, scope.async { runCatching { djMixProEntrance(item) }.getOrDefault(-1L) })
    djMix.entrance = entrance
    scope.launch {
        val found = runCatching { entrance.found.await() }.getOrDefault(-1L)
        // Before it has sounded it is simply loaded from there; once it does, [djMixFindEntrance] takes it there.
        if (found < 0L || djMix.entrance !== entrance || djMix.hearing != null || player !== incoming || incoming.isPlaying || manualHold?.blending == true) return@launch
        if (incoming.currentMediaItem?.mediaId != item.mediaId || abs(incoming.currentPosition - at) > 100L) return@launch
        entrance.entered = true
        djMix.cameIn = item.mediaId to found
        internalSeek { incoming.seekTo(found) } // row 1180: not a user seek
        traceCrossfade("dj-pro-entrance", "atMs=$found moved=1 waitMs=0 ${entrance.took}", id = item.mediaId)
    }
}

/** Row 2427: where the song [id] asked for by hand comes in, being looked for. [entered]: it was taken there before it sounded. [took]: how long each part of it was. */
internal class DjEntrance(val id: String, val found: Deferred<Long>) {
    var entered = false
    @Volatile var took = ""
}

/** Row 2421: whether the song [item] of a change by hand was let in without anybody knowing where its rhythm begins. */
internal fun MusicService.djMixProUnknown(item: MediaItem): Boolean =
    djMix.factsLoaded && djMix.manualPro == item.mediaId && djBeatAllowed() && (djMix.facts[item.mediaId]?.takeA ?: -1L) == -1L &&
        djMix.entrance?.let { it.id == item.mediaId && it.entered } != true

/**
 * Row 2421: where that song comes in, from the levels of its start alone ([DjTrainedEar] takes longer, and hears it when it is measured
 * ahead). -1 = it does not say, or is not at hand.
 */
internal suspend fun MusicService.djMixProEntrance(item: MediaItem): Long {
    val id = item.mediaId
    val lengthMs = (item.metadata?.duration ?: 0) * 1_000L
    val sinceMs = SystemClock.elapsedRealtime()
    fun spent() = SystemClock.elapsedRealtime() - sinceMs
    suspend fun best() = withContext(DjAheadMeasure.entranceDispatcher) {
        djMixSources(id, item.localConfiguration?.uri).maxByOrNull { DjAheadMeasure.headBytes(it) }?.takeIf { DjAheadMeasure.headBytes(it) >= DjAheadMeasure.PRO_HEAD_BYTES }
    }
    // Row 2427: its address is being asked for, when it is not on the phone.
    var from = best()
    while (from?.let { DjAheadMeasure.sayEntrance(it, lengthMs) } != true && djMatchLink(id) == null && spent() < LINK_MOST_MS) {
        delay(LINK_AGAIN_MS)
        from = best()
    }
    val source = from ?: return -1L
    if (player.currentMediaItem?.mediaId != id) return -1L // another one was asked for meanwhile
    val linkMs = spent()
    var lastsMs = 0L
    // Row 2427: its first 90 s at once, and not piece after piece as they are read.
    val lacks = withContext(DjAheadMeasure.entranceDispatcher) { DjAheadMeasure.proHeadLacks(source, lengthMs) }
    val brought = lacks.map { scope.launch(bringDispatcher) { runCatching { source.fill?.bring(it) } } }
    try {
        withTimeoutOrNull(BRING_MOST_MS) { brought.joinAll() }
    } catch (e: CancellationException) {
        brought.forEach { it.cancel() }
        throw e
    }
    val bytesMs = spent() - linkMs
    val side = withContext(DjAheadMeasure.entranceDispatcher) {
        val job = currentCoroutineContext().job
        runCatching {
            source.let { DjAheadMeasure.proSide(this@djMixProEntrance, it, soon = true, going = { job.isActive }) }
                ?.also { lastsMs = (it.bands.all.size * it.bands.hopMs).roundToLong() }
                ?.let { s ->
                    DjSections.takeoff(DjSections.entering(s.bands))?.let {
                        DjTrackFactsStore.Facts(takeA = (s.fromMs + it.ms).roundToLong(), hiResA = if (s.hiRes) 1 else 0, volA = s.bands.mono?.loudness(s.bands.monoMs + it.ms) ?: 0.0)
                    }
                }
        }.getOrNull()
    }
    djMix.entrance?.takeIf { it.id == id }?.took = "linkMs=$linkMs bytesMs=$bytesMs pieces=${lacks.size} readMs=${spent() - linkMs - bytesMs} ofMs=$lastsMs"
    if (side == null) return -1L
    djMixKnowFormat(id, side.hiResA == 1)
    djMix.entranceVol = id to side.volA
    return DjProPlanning.manualEnterMs(side, lengthMs.toDouble(), djMix.manualFadeMs)?.roundToLong() ?: -1L
}

/** Row 2422: a song is as loud as in its last 20 s while it is whole. */
private const val LOUD_BEFORE_MS = 20_000.0

/**
 * Row 2422: how many dB louder [inId] is than [outId] where they meet in a mix of «DJ Pro», or null when that was not measured: then
 * what YouTube says of each whole song is all there is.
 */
internal fun MusicService.djMixLouderDb(outId: String?, inId: String?): Double? {
    if (!djMixProOn() || outId == null || inId == null) return null
    val out = djMix.facts[outId]?.volZ?.takeIf { it < 0.0 } ?: return null
    val inc = djMix.facts[inId]?.volA?.takeIf { it < 0.0 } ?: djMix.entranceVol?.takeIf { it.first == inId }?.second?.takeIf { it < 0.0 } ?: return null
    return inc - out
}

/**
 * Row 2420: where the bytes of [id] can be, with what is missing from its stream: the start of a song let in under way never reaches
 * the phone, and without it nothing of that song could be read, not even its end. Only what a measure asks for is brought, never with
 * the data saver on or offline; a song that is downloaded needs none. Not on the main thread.
 */
internal fun MusicService.djMixSources(id: String, uri: Uri?): List<DjAheadMeasure.Source> {
    val here = DjAheadMeasure.sources(id, uri, downloadCache, playerCache)
    if (!djMixProOn() || here.any { it.uri != null } || dataSaverEnabled || PlaybackOfflineSession.isActive || runCatching { downloadCache.isCached(id, 0L, 1L) }.getOrDefault(true)) return here
    val link = djMatchLink(id) ?: return here
    val key = "${StreamCacheKeys.PREFIX}$id-${link.getQueryParameter("itag") ?: return here}"
    val length = link.getQueryParameter("clen")?.toLongOrNull() ?: return here
    val far = synchronized(djMix.remotes) {
        djMix.remotes[key] ?: DjAheadMeasure.RemoteBytes(length, REMOTE_PIECE) { from, size ->
            runCatching { runBlocking { streamPiece(link, from, size) } }.getOrNull()?.takeIf { it.size.toLong() == size }
        }.also {
            djMix.remotes[key] = it
            if (djMix.remotes.size > REMOTES_KEPT) djMix.remotes.remove(djMix.remotes.keys.first())
        }
    }
    if (!far.ready(REMOTE_AGAIN_MS)) return here
    return here.filter { it.key != key } + DjAheadMeasure.Source(playerCache, key, null, fill = far)
}

/** Row 2427: the address of a song asked for is waited for this long, and then its pieces, four at once. */
private const val LINK_MOST_MS = 4_000L
private const val LINK_AGAIN_MS = 100L
private const val BRING_MOST_MS = 2_500L
private val bringDispatcher = Dispatchers.IO.limitedParallelism(4)

private const val REMOTE_AGAIN_MS = 20_000L
private const val REMOTE_PIECE = 256L * 1024L
private const val REMOTES_KEPT = 2

/**
 * Row 2371: how much of [id] was heard when it is at [positionMs]. «Anterior» (rows 988/1505) and the taste (rows 720/1675) read the
 * position as that, and a song let in at its second 30 would restart instead of going back, and never count as skipped.
 */
internal fun MusicService.djMixHeardMs(id: String?, positionMs: Long): Long {
    val at = djMix.cameIn?.takeIf { it.first == id }?.second ?: 0L
    return if (positionMs >= at) positionMs - at else positionMs
}

internal fun MusicService.djMixHeardMs(p: Player = player): Long = djMixHeardMs(p.currentMediaItem?.mediaId, p.currentPosition)

/** From [djMixAlignedDelayMs]: how long until the mix [plan] starts, and how its beats meet. */
internal fun MusicService.djMixProDelayMs(plan: DjProPlan): Long {
    // Row 2405: also when their beats are only matched as it starts ([djMixCue]).
    val leadMs = djMixLeadFor(plan.outId, plan.inId, fits = plan.startMs - player.currentPosition >= 2 * DjBeatPlanning.LEAD_MS && plan.inStartMs >= DjBeatPlanning.LEAD_MS * (plan.ratio ?: 1.0))
    if (!djMix.noLead) djMix.proLeadMs = leadMs
    if (plan.ratio != null) {
        djMix.beatPlan = BeatPlan(
            outId = plan.outId,
            inId = plan.inId,
            ratio = plan.ratio,
            bpmOut = plan.bpmOut,
            bpmIn = plan.bpmIn,
            outAnchorMs = plan.leaveMs,
            outBeatMs = 60_000.0 / plan.bpmOut,
            inStartMs = plan.inStartMs.roundToLong(),
            inAnchorMs = plan.takeoffMs,
            inBeatMediaMs = 60_000.0 / plan.bpmIn,
            alignPeriodMs = 240_000.0 / plan.bpmOut,
            shiftMs = 0L,
            pro = true,
            ride = djMixBothMove(plan.outId) && DjBeatPlanning.rides(plan.ratio),
            leadMs = leadMs,
            outStartMs = plan.startMs,
        )
    }
    // Row 2338: the new song sounds this much after its trigger.
    return (plan.startMs - leadMs - djMix.startLagMs - player.currentPosition).roundToLong().coerceAtLeast(0L)
}

/** From [djMixOnFadeStart]: the plan of this pair, or null when the mix did not start where it was planned. */
internal fun MusicService.djMixProHandover(outId: String?, inId: String?, leadMs: Long): DjProPlan? {
    val plan = djMixProOf(outId)?.takeIf { it.inId == inId } ?: return null
    if (djMix.preparedPro === plan) djMix.cameIn = plan.inId to (djMix.lead?.takeIf { it.inId == plan.inId }?.startMs ?: plan.inStartMs.roundToLong())
    val offMs = (fadingPlayer?.currentPosition ?: return null) + leadMs - plan.startMs
    val ok = djMix.preparedPro === plan && abs(offMs) <= (if (plan.ratio != null) DjProPlanning.LATE_MS else DjProPlanning.LATE_APART_MS)
    traceCrossfade(
        "dj-pro",
        "in=$inId ok=${if (ok) 1 else 0} offMs=${offMs.roundToLong()} fadeMs=${plan.fadeMs.roundToLong()} matched=${if (plan.ratio != null) 1 else 0} bars=${plan.live.before}+${plan.live.after}",
        id = plan.outId,
    )
    return plan.takeIf { ok }
}

/**
 * With the measures made ahead ([djMixMeasureAhead]): the last 90 s of the song [id] that plays and the first 90 of the [next] one,
 * once each and only while «DJ Pro» is on. True when something new is known.
 */
internal suspend fun MusicService.djMixMeasurePro(id: String, uri: Uri?, durationMs: Long, next: MediaItem?): Boolean {
    if (!djMixProOn()) return false
    val head = next?.let { djMixMeasureProHead(it) } == true
    val tail = djMixMeasureProTail(id, uri, durationMs)
    val kept = listOfNotNull(id, next?.mediaId).count { djMixMeasureProKept(it) } > 0
    return tail || head || kept
}

/**
 * Row 2391: what the two ends of a song say of each other ([DjSections.agree]). They are measured at different moments: each is
 * remembered until the other is known.
 */
private suspend fun MusicService.djMixMeasureProKept(id: String): Boolean {
    val f = djMix.facts[id] ?: return false
    if (f.takeA < 0L || f.solidZ < 0L) return false // one is still to come
    val head = djMix.proHeadBands.remove(id)
    val tail = djMix.proTailBands.remove(id)
    if (head == null && tail == null) return false
    val (keptA, keptZ) = withContext(DjAheadMeasure.dispatcher) {
        runCatching { DjSections.agree(head, f.takeBpmA, tail, f.exitBpmZ) }.getOrDefault(false to false)
    }
    if (!keptA && !keptZ) return false
    val now = djMix.facts[id] ?: return false
    djMixPut(id, if (keptZ) now.copy(exitBpmZ = 0.0, keptZ = 1, leavesZ = "") else now.copy(takeBpmA = 0.0, keptA = 1, takesA = ""))
    return true
}

private suspend fun MusicService.djMixMeasureProHead(item: MediaItem): Boolean {
    val id = item.mediaId
    val seconds = item.metadata?.duration ?: 0
    if (id.isEmpty() || (djMix.facts[id]?.takeA ?: -1L) != -1L || seconds in 1 until (DjProPlanning.MIN_SONG_MS / 1_000L).toInt()) return false
    val uri = item.localConfiguration?.uri
    val tried = djMix.proHeads[id] ?: 0L
    var bytes = 0L
    var levels: DjSections.Bands? = null
    var latin = -1.0
    var loud = 0.0 // row 2422
    var hiRes: Boolean? = null
    val found: DjSections.Takeoff? = withContext(DjAheadMeasure.dispatcher) {
        runCatching {
            val best = djMixSources(id, uri).maxByOrNull { DjAheadMeasure.headBytes(it) }
            val there = best?.let { DjAheadMeasure.headBytes(it) } ?: 0L
            // Again only once there is half as much more: what there was did not reach 90 s.
            if (best == null || there < DjAheadMeasure.PRO_HEAD_BYTES || there / 3 * 2 < tried) return@runCatching null
            val side = DjAheadMeasure.proSide(this@djMixMeasureProHead, best)
            if (best.fill?.failed == true) return@runCatching null // row 2420: the network, and not the song: another time
            bytes = there
            if (side == null) return@runCatching null
            hiRes = side.hiRes
            latin = side.latin(this@djMixMeasureProHead)
            val bands = DjSections.entering(side.bands)
            val at = DjSections.takeoff(bands)
            levels = bands.levels()
            if (at != null) loud = side.bands.mono?.loudness(side.bands.monoMs + at.ms) ?: 0.0
            DjSections.Takeoff(if (at == null) -2.0 else side.fromMs + at.ms, at?.bpm ?: 0.0, at?.bent == true, at?.figure.orEmpty())
        }.getOrNull()
    }
    if (bytes == 0L) return false
    djMix.proHeads[id] = bytes
    hiRes?.let { djMixKnowFormat(id, it) } // row 2420: without it no mix into this song would be matched
    if (found != null) djMixPut(id, (djMix.facts[id] ?: DjTrackFactsStore.Facts()).copy(takeA = found.ms.roundToLong(), takeBpmA = found.bpm, takeBent = if (found.bent) 1 else 0, keptA = 0, takesA = found.figure, latinA = latin, volA = loud))
    levels?.let { djMix.proHeadBands[id] = it }
    traceCrossfade("dj-pro-A", "takeMs=${found?.ms?.roundToLong() ?: -1L} beat=${if ((found?.bpm ?: 0.0) > 0.0) 1 else 0} latin=${(100 * latin).toInt()}", id = id)
    return found != null
}

private suspend fun MusicService.djMixMeasureProTail(id: String, uri: Uri?, durationMs: Long): Boolean {
    if (durationMs == C.TIME_UNSET || durationMs < DjProPlanning.MIN_SONG_MS || id in djMix.proTails) return false
    fun known() = djMix.facts[id]?.takeIf { TailSilenceHintStore.durationMatches(it.durationMs, durationMs) }
    if ((known()?.solidZ ?: -1L) != -1L) return false
    var tried = false
    var levels: DjSections.Bands? = null
    var latin = -1.0
    var loud = 0.0 // row 2422
    val found: DjSections.Exit? = withContext(DjAheadMeasure.dispatcher) {
        runCatching {
            val best = djMixSources(id, uri)
                .firstOrNull { DjAheadMeasure.hasTail(it, durationMs, DjAheadMeasure.PRO_TAIL_MS) } ?: return@runCatching null
            tried = true
            val side = DjAheadMeasure.proSide(this@djMixMeasureProTail, best, durationMs)
            tried = best.fill?.failed != true // row 2420
            if (side == null) return@runCatching null
            latin = side.latin(this@djMixMeasureProTail)
            val bands = DjSections.leaving(side.bands)
            val at = DjSections.exit(bands)
            levels = bands.levels()
            if (at != null) loud = side.bands.mono?.loudness(side.bands.monoMs + at.solidMs - LOUD_BEFORE_MS) ?: 0.0
            fun beforeEnd(ms: Double) = (durationMs - side.fromMs - ms).coerceAtLeast(0.0)
            if (at == null) DjSections.Exit(-2.0, 0.0, 0.0)
            else DjSections.Exit(beforeEnd(at.solidMs), at.bpm, if (at.bpm > 0.0) beforeEnd(at.phraseMs) else 0.0, at.figure)
        }.getOrNull()
    }
    if (!tried) return false
    djMix.proTails += id
    if (found != null) {
        // Its start was measured on no duration, or on this one: another version's is dropped (as djMixMeasureTail).
        val old = known() ?: djMix.facts[id]?.takeIf { it.durationMs == 0L } ?: DjTrackFactsStore.Facts()
        djMixPut(
            id,
            old.copy(durationMs = durationMs, solidZ = found.solidMs.roundToLong(), exitZ = found.phraseMs.roundToLong(), exitBpmZ = found.bpm, keptZ = 0, leavesZ = found.figure, latinZ = latin, volZ = loud),
        )
        levels?.let { djMix.proTailBands[id] = it }
    }
    traceCrossfade("dj-pro-Z", "solidMs=${found?.solidMs?.roundToLong() ?: -1L} beat=${if ((found?.bpm ?: 0.0) > 0.0) 1 else 0} latin=${(100 * latin).toInt()}", id = id)
    return found != null
}
