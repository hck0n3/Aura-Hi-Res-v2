package iad1tya.echo.music.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.playback.audio.DjBeatAnalysis
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.floor

/*
 * Row 2396 (owner 2027-01-01: «Aura no detecta el ritmo de las canciones o a la velocidad que van para mezclarlas en conjunto con la que
 * viene»). A song's beat was only known at its two ends, and only when they had been measured before: a song changed by hand in the
 * middle, or one asked for and never heard, was mixed without matching. Now it is heard right where the mix is: of the old song, what
 * just played ([iad1tya.echo.music.playback.audio.DjEar]); of the new one, the seconds it comes in with, as soon as they are on the phone.
 */

/** The beat of a song around where it was heard; [bent]: it speeds up and slows down, and that is its beat only there. */
internal class DjHeardBeat(val pulse: DjBeatPlanning.Pulse, val bent: Boolean) {
    fun near(atMs: Double): Boolean = abs(atMs - pulse.anchorMs) <= if (bent) DjBeatPlanning.NEAR_BENT_MS else DjBeatPlanning.NEAR_START_MS

    companion object {
        /** From what [DjBeatAnalysis] found in levels that start at [fromMs] of the song: its last point before [untilMs]. */
        fun of(beat: DjBeatAnalysis.Beat, fromMs: Double, untilMs: Double): DjHeardBeat {
            val beatMs = 60_000.0 / beat.bpm
            val step = beatMs * if (beat.bar) 4 else 1
            val first = fromMs + beat.firstBeatMs
            val at = if (beat.bent || untilMs < first) first else first + floor((untilMs - first) / step) * step
            return DjHeardBeat(DjBeatPlanning.Pulse(at, beatMs, beat.bar), beat.bent)
        }
    }
}

/** A change by hand that listens before it mixes: the new song, silent, came in at [atMs]. */
internal class DjHearing(val incoming: Player, val inId: String, val atMs: Long) {
    val sinceMs = android.os.SystemClock.elapsedRealtime()
    var job: Job? = null
    fun inTime() = android.os.SystemClock.elapsedRealtime() - sinceMs < HEAR_MOST_MS
}

/** Nobody waits any more for what was being looked for. */
internal fun MusicService.djMixStopHearing() {
    djMix.hearing?.job?.cancel()
    djMix.hearing = null
}

/** The old song goes on for at most this much longer while the beat of the new one is looked for. */
private const val HEAR_MOST_MS = 2_500L

/** With less than this left of the old song there is no time to look for it: a change by hand takes about ten seconds. */
private const val HEAR_LEFT_MS = 12_500L
private const val HEAR_AGAIN_MS = 200L
private const val HEAR_AHEAD_AGAIN_MS = 1_500L
private const val HEAR_OLD_AGAIN_MS = 10_000L

/** How far what is decoded can be ahead of what is heard. */
private const val EAR_AHEAD_MS = 3_000.0
private const val EAR_BEHIND_MS = 250.0

/** Starting this much further on is not worth going back for. */
internal const val HEAR_BACK_MS = 400L

private fun MusicService.djMixCanMatch(outP: Player, inP: Player): Boolean {
    val inOwn = inP.playbackParameters.let { it == PlaybackParameters.DEFAULT || it == djMix.tempoOwned }
    return djMixActive() && !inListenRoom && !_videoMode.value && !float32ProcessingOn && djBeatAllowed() &&
        outP.playbackParameters == PlaybackParameters.DEFAULT && inOwn
}

private fun Player.lengthMs(): Long = duration.takeIf { it != C.TIME_UNSET } ?: currentMediaItem?.metadata?.duration?.times(1_000L)?.coerceAtLeast(0L) ?: 0L

/** The beat of [id] around [atMs]: as it was just heard there, or as its ends say. */
internal fun MusicService.djMixPulseAt(id: String, durationMs: Long, atMs: Double): DjBeatPlanning.Pulse? =
    djMix.heard[id]?.takeIf { it.near(atMs) }?.pulse ?: djMix.facts[id]?.let { DjBeatPlanning.pulse(it, durationMs, atMs) }

private suspend fun MusicService.djMixHearOld(p: Player) {
    val item = p.currentMediaItem ?: return
    val at = p.currentPosition
    val length = p.lengthMs()
    val live = playerDjFilters[p]?.ear?.last()?.takeIf { it.endMs - at in -EAR_BEHIND_MS..EAR_AHEAD_MS }
    val beat = withContext(DjAheadMeasure.nowDispatcher) {
        runCatching {
            if (live != null) {
                DjBeatAnalysis.atEdge(live.bassDb, live.hopMs, live.allDb, live.highDb, tail = true)
                    ?.let { DjHeardBeat.of(it, live.endMs - live.bassDb.size * live.hopMs, live.endMs) }
            } else {
                djMixAround(item, (at - DjAheadMeasure.AROUND_MS).coerceAtLeast(0L), length)?.second
            }
        }.getOrNull()
    }
    if (beat != null) djMix.heard[item.mediaId] = beat
    if (live != null) djMixKnowFormat(item.mediaId, live.hiRes)
    traceCrossfade("dj-hear-old", "live=${if (live != null) 1 else 0} beat=${if (beat != null) 1 else 0}", id = item.mediaId)
}

/** Whether the speed of the song [id] can be changed (row 1479), when it was not known yet. */
private fun MusicService.djMixKnowFormat(id: String, hiRes: Boolean) {
    if (!djMix.factsLoaded) return // never before the saved ones
    val old = djMix.facts[id] ?: DjTrackFactsStore.Facts()
    if (old.hiResA < 0) djMixPut(id, old.copy(hiResA = if (hiRes) 1 else 0))
}

/** Reads the song [item] from [fromMs] on, or null while that is not on the phone. Not on the main thread. */
private fun MusicService.djMixAround(item: MediaItem, fromMs: Long, lengthMs: Long): Pair<DjAheadMeasure.Reading?, DjHeardBeat?>? {
    val uri: Uri? = item.localConfiguration?.uri
    val source = DjAheadMeasure.sources(item.mediaId, uri, downloadCache, playerCache).firstOrNull { DjAheadMeasure.hasAround(it, fromMs, lengthMs) } ?: return null
    val reading = DjAheadMeasure.around(this, source, fromMs)
    return reading to reading?.beat?.let { DjHeardBeat.of(it, reading.startMs, reading.startMs + (reading.result.bassDb?.size ?: 0) * reading.result.hopMs / 2) }
}

/** True once there is no more to find out of how [item] goes from [atMs] on. */
private suspend fun MusicService.djMixHearNew(item: MediaItem, atMs: Long, lengthMs: Long): Boolean {
    val id = item.mediaId
    val (reading, beat) = withContext(DjAheadMeasure.nowDispatcher) { runCatching { djMixAround(item, atMs, lengthMs) }.getOrNull() } ?: return false
    if (beat != null) djMix.heard[id] = beat
    if (reading != null) djMixKnowFormat(id, reading.result.floatInput || reading.result.sampleRate > 48_000)
    traceCrossfade("dj-hear-new", "atMs=$atMs beat=${if (beat != null) 1 else 0}", id = id)
    return true
}

private fun MusicService.djMixHeardNew(id: String, atMs: Long, lengthMs: Long): Boolean =
    (djMix.facts[id]?.hiResA ?: -1) >= 0 && djMixPulseAt(id, lengthMs, atMs.toDouble()) != null

/**
 * From the fade loop, while the old song of a change by hand is held and the new one, silent, already plays: true to go on holding it
 * because the beat they will share is still being looked for. Never for long, and not at all when they could not be matched.
 */
internal fun MusicService.djMixHearing(djOn: Boolean): Boolean {
    val outP = fadingPlayer ?: return false
    val inP = player
    val item = inP.currentMediaItem ?: return false
    djMix.hearing?.takeIf { it.incoming === inP && it.inId == item.mediaId }?.let { h ->
        if (h.job?.isActive == true && h.inTime()) return true
        h.job?.cancel()
        return false
    }
    djMixStopHearing()
    val left = outP.lengthMs().let { if (it > 0L) it - outP.currentPosition else Long.MAX_VALUE }
    if (left < HEAR_LEFT_MS) return false
    if (!djOn || !outP.isPlaying || !djMixCanMatch(outP, inP) || djMix.facts[item.mediaId]?.hiResA == 1) return false
    val h = DjHearing(inP, item.mediaId, inP.currentPosition)
    djMix.hearing = h
    h.job = scope.launch {
        djMixHearOld(outP)
        val outId = outP.currentMediaItem?.mediaId ?: return@launch
        if (djMixPulseAt(outId, outP.lengthMs(), outP.currentPosition.toDouble()) == null) return@launch
        while (isActive && h.inTime() && !djMixHeardNew(h.inId, h.atMs, inP.lengthMs()) && !djMixHearNew(item, h.atMs, inP.lengthMs())) delay(HEAR_AGAIN_MS)
    }
    return true
}

/**
 * From [djMixOnPrepareSecondary]: the same for the mix at the end of a song, when its beats were not matched in time, as with a next
 * song whose start was not on the phone: it is, once its player is loading it ([djMixCue] then puts it on the beat).
 */
internal fun MusicService.djMixHearAhead(sec: Player, item: MediaItem?, startMs: Long) {
    djMix.hearAheadJob?.cancel()
    djMixStopHearing()
    if (item == null || !djMixActive()) return
    djMix.hearAheadJob = scope.launch {
        fun waiting() = isActive && secondaryPlayer === sec && !isCrossfading
        delay(HEAR_AHEAD_AGAIN_MS)
        while (waiting()) {
            if (!player.isPlaying) {
                delay(HEAR_AHEAD_AGAIN_MS)
                continue
            }
            val length = item.metadata?.duration?.times(1_000L)?.coerceAtLeast(0L) ?: 0L
            if (djMix.beatPlan?.inId == item.mediaId || !djMixCanMatch(player, sec)) return@launch
            if (djMixHeardNew(item.mediaId, startMs, length) || djMixHearNew(item, startMs, length)) break
            delay(HEAR_AHEAD_AGAIN_MS)
        }
        while (waiting() && djMixPulseAt(item.mediaId, 0L, startMs.toDouble()) != null) {
            if (player.isPlaying) {
                if (!djMixCanMatch(player, sec)) return@launch
                djMixHearOld(player)
            }
            delay(HEAR_OLD_AGAIN_MS)
        }
    }
}

/** What is being decoded is listened to only on the song that plays, for a DJ mix ([djMixOnSchedule]). */
internal fun MusicService.djMixListen() {
    val listens = djMixActive() && !_videoMode.value && djBeatAllowed()
    playerDjFilters.forEach { (p, filter) -> filter.ear.on = listens && p === player }
}
