package iad1tya.echo.music.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.playback.audio.DjBeatAnalysis
import iad1tya.echo.music.playback.audio.DjRhythm
import iad1tya.echo.music.playback.audio.DjTrainedEar
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.floor

/*
 * Row 2396 (owner 2027-01-01: «Aura no detecta el ritmo de las canciones o a la velocidad que van para mezclarlas en conjunto con la que
 * viene»). A song's beat was only known at its two ends, and only when they had been measured before: a song changed by hand in the
 * middle, or one asked for and never heard, was mixed without matching. Now it is heard right where the mix is: of the old song, what
 * just played ([iad1tya.echo.music.playback.audio.DjEar]); of the new one, the seconds it comes in with, as soon as they are on the phone.
 */

/** The beat of a song around where it was heard; [bent]: it speeds up and slows down, and that is its beat only there; [trained] (row 2401): [DjTrainedEar] heard it. */
internal class DjHeardBeat(val pulse: DjBeatPlanning.Pulse, val bent: Boolean, val trained: Boolean = false) {
    fun near(atMs: Double): Boolean = abs(atMs - pulse.anchorMs) <= if (bent) DjBeatPlanning.NEAR_BENT_MS else DjBeatPlanning.NEAR_START_MS

    companion object {
        /** From what [DjBeatAnalysis] found in levels that start at [fromMs] of the song: its last point before [untilMs]. */
        fun of(beat: DjBeatAnalysis.Beat, fromMs: Double, untilMs: Double, trained: Boolean = false): DjHeardBeat {
            val beatMs = 60_000.0 / beat.bpm
            val step = beatMs * if (beat.bar) 4 else 1
            val first = fromMs + beat.firstBeatMs
            val at = if (beat.bent || untilMs < first) first else first + floor((untilMs - first) / step) * step
            return DjHeardBeat(DjBeatPlanning.Pulse(at, beatMs, beat.bar), beat.bent, trained)
        }
    }

    /** Row 2425: with what its drums draw in the first [size] of [samples], which start at [fromMs] of the song. A beat that moves is not told by a straight bar. */
    fun withDrums(samples: ShortArray, size: Int, rate: Double, fromMs: Double): DjHeardBeat {
        if (bent || size == 0) return this
        val first = (pulse.anchorMs - fromMs).mod(4.0 * pulse.beatMs)
        val figure = DjRhythm.figure(samples, size, rate) { (first + it * pulse.beatMs / 4.0) / 1_000.0 }
        return DjHeardBeat(DjBeatPlanning.Pulse(pulse.anchorMs, pulse.beatMs, pulse.bar, figure), bent, trained)
    }
}

/** A change by hand that listens before it mixes: the new song, silent, came in at [atMs]. */
internal class DjHearing(val incoming: Player, val inId: String, var atMs: Long) {
    val sinceMs = android.os.SystemClock.elapsedRealtime()
    var job: Job? = null

    /** Row 2421: until when it listens, and since when it waits for the new song to load where its rhythm is under way (0 = it does not). */
    var untilMs = sinceMs + HEAR_MOST_MS
    var movedMs = 0L
    fun inTime() = android.os.SystemClock.elapsedRealtime() < untilMs

    /** The new song is where it was left: the user has not moved along it meanwhile. */
    fun untouched() = incoming.currentPosition - atMs in -100L..(android.os.SystemClock.elapsedRealtime() - sinceMs + 500L)
    fun loads() = movedMs > 0L && !incoming.isPlaying && incoming.playWhenReady && android.os.SystemClock.elapsedRealtime() - movedMs < LOADS_MOST_MS
}

/** Nobody waits any more for what was being looked for. */
internal fun MusicService.djMixStopHearing() {
    djMix.hearing?.job?.cancel()
    djMix.hearing = null
}

/** The old song goes on for at most this much longer while the beat of the new one is looked for. */
internal const val HEAR_MOST_MS = 2_500L

/** Row 2421: and this much more while where the rhythm of a song nobody has measured begins is looked for, and then while it loads there. */
internal const val ENTRANCE_MOST_MS = 6_000L
private const val LOADS_MOST_MS = 4_000L

/** How long a search that is given up takes to stop. */
private const val STOPS_MS = 500L

private const val HEAR_AGAIN_MS = 200L
private const val HEAR_AHEAD_AGAIN_MS = 1_500L
private const val HEAR_OLD_AGAIN_MS = 10_000L

/** How far what is decoded can be ahead of what is heard. */
private const val EAR_AHEAD_MS = 3_000.0
private const val EAR_BEHIND_MS = 250.0

/** Starting this much further on is not worth going back for. */
internal const val HEAR_BACK_MS = 400L

internal fun MusicService.djMixCanMatch(outP: Player, inP: Player): Boolean {
    val inOwn = inP.playbackParameters.let { it == PlaybackParameters.DEFAULT || it == djMix.tempoOwned }
    return djMixActive() && !inListenRoom && !_videoMode.value && !float32ProcessingOn && djBeatAllowed() &&
        outP.playbackParameters == PlaybackParameters.DEFAULT && inOwn
}

private fun Player.lengthMs(): Long = duration.takeIf { it != C.TIME_UNSET } ?: currentMediaItem?.metadata?.duration?.times(1_000L)?.coerceAtLeast(0L) ?: 0L

/** The beat of [id] around [atMs]: as it was just heard there, or as its ends say. */
internal fun MusicService.djMixPulseAt(id: String, durationMs: Long, atMs: Double): DjBeatPlanning.Pulse? =
    djMix.heard[id]?.takeIf { it.near(atMs) }?.pulse ?: djMix.facts[id]?.let { DjBeatPlanning.pulse(it, durationMs, atMs) }

internal suspend fun MusicService.djMixHearOld(p: Player) {
    val item = p.currentMediaItem ?: return
    val at = p.currentPosition
    val length = p.lengthMs()
    val live = playerDjFilters[p]?.ear?.last()?.takeIf { it.endMs - at in -EAR_BEHIND_MS..EAR_AHEAD_MS }
    val known = djMix.heard[item.mediaId]?.near(at.toDouble()) == true
    val around = if (live != null) null else withContext(DjAheadMeasure.nowDispatcher) {
        runCatching { djMixAround(item, (at - DjAheadMeasure.AROUND_MS).coerceAtLeast(0L), length)?.reading }.getOrNull()
    }
    // Row 2401: first what the levels say, at once, and then what somebody who knows hears, who is believed.
    fun find(heard: DjTrainedEar.Heard?): DjHeardBeat? =
        if (live != null) {
            DjBeatAnalysis.atEdge(live.bassDb, live.hopMs, live.allDb, live.highDb, tail = true, heard = heard)
                ?.let { beat ->
                    val from = live.endMs - live.bassDb.size * live.hopMs
                    DjHeardBeat.of(beat, from, live.endMs, trained = heard != null).withDrums(live.sound, live.sound.size, live.soundRate, from + live.soundMs)
                }
        } else around?.let { djMixHeardAround(it, heard) }
    if (!known || !DjTrainedEar.works) withContext(DjAheadMeasure.nowDispatcher) { runCatching { find(null) }.getOrNull() }?.let { djMix.heard[item.mediaId] = it }
    val better = withContext(DjAheadMeasure.nowDispatcher) {
        runCatching {
            val heard = if (live != null) {
                DjTrainedEar.listen(this@djMixHearOld, live.sound, live.sound.size, live.soundRate, soon = true)?.part(-live.soundMs, Double.MAX_VALUE)
            } else around?.heard(this@djMixHearOld, tail = false, soon = true)
            heard?.let { it to find(it) }
        }.getOrNull()
    }
    better?.let { (_, beat) -> if (beat != null) djMix.heard[item.mediaId] = beat else djMix.heard.remove(item.mediaId) }
    val beat = djMix.heard[item.mediaId]
    if (live != null) djMixKnowFormat(item.mediaId, live.hiRes)
    traceCrossfade("dj-hear-old", "live=${if (live != null) 1 else 0} beat=${if (beat != null) 1 else 0} trained=${if (better != null) 1 else 0}", id = item.mediaId)
}

/** Whether the speed of the song [id] can be changed (row 1479), when it was not known yet. */
internal fun MusicService.djMixKnowFormat(id: String, hiRes: Boolean) {
    if (!djMix.factsLoaded) return // never before the saved ones
    val old = djMix.facts[id] ?: DjTrackFactsStore.Facts()
    if (old.hiResA < 0) djMixPut(id, old.copy(hiResA = if (hiRes) 1 else 0))
}

/** The song [item] read from [fromMs] on. */
private class DjAround(val reading: DjAheadMeasure.Reading?)

/** Reads the song [item] from [fromMs] on, or null while that is not on the phone. Not on the main thread. */
private fun MusicService.djMixAround(item: MediaItem, fromMs: Long, lengthMs: Long): DjAround? {
    val uri: Uri? = item.localConfiguration?.uri
    val source = djMixSources(item.mediaId, uri).firstOrNull { DjAheadMeasure.hasAround(it, fromMs, lengthMs) } ?: return null
    val reading = DjAheadMeasure.around(this, source, fromMs)
    return if (reading == null && source.fill?.failed == true) null else DjAround(reading)
}

/** The beat of [reading]: that of its levels or, row 2401, the one of who [heard] it. */
private fun djMixHeardAround(reading: DjAheadMeasure.Reading, heard: DjTrainedEar.Heard?): DjHeardBeat? {
    val r = reading.result
    val bass = r.bassDb ?: return null
    val beat = if (heard == null) reading.beat else DjBeatAnalysis.atEdge(bass, r.hopMs, r.allDb, r.highDb, tail = false, heard = heard)
    val found = beat?.let { DjHeardBeat.of(it, reading.startMs, reading.startMs + bass.size * r.hopMs / 2, trained = heard != null) } ?: return null
    return reading.mono?.let { found.withDrums(it.samples, it.size, it.rate, reading.startMs) } ?: found
}

/** True once there is no more to find out of how [item] goes from [atMs] on. */
private suspend fun MusicService.djMixHearNew(item: MediaItem, atMs: Long, lengthMs: Long): Boolean {
    val id = item.mediaId
    val around = withContext(DjAheadMeasure.nowDispatcher) { runCatching { djMixAround(item, atMs, lengthMs) }.getOrNull() } ?: return false
    val reading = around.reading ?: return true
    djMixKnowFormat(id, reading.result.floatInput || reading.result.sampleRate > 48_000)
    withContext(DjAheadMeasure.nowDispatcher) { runCatching { djMixHeardAround(reading, null) }.getOrNull() }?.let { djMix.heard[id] = it } // for when there is no time for more
    val better = withContext(DjAheadMeasure.nowDispatcher) {
        runCatching { reading.heard(this@djMixHearNew, tail = false, soon = true)?.let { it to djMixHeardAround(reading, it) } }.getOrNull()
    }
    better?.let { (_, beat) -> if (beat != null) djMix.heard[id] = beat else djMix.heard.remove(id) } // row 2401
    traceCrossfade("dj-hear-new", "atMs=$atMs beat=${if (djMix.heard[id] != null) 1 else 0} trained=${if (better != null) 1 else 0}", id = id)
    return true
}

private fun MusicService.djMixHeardNew(id: String, atMs: Long, lengthMs: Long): Boolean =
    (djMix.facts[id]?.hiResA ?: -1) >= 0 && djMixSure(id, lengthMs, atMs.toDouble())

/** Row 2401: the beat of [id] around [atMs] is known from [DjTrainedEar], or from the levels where it cannot run: nothing more to look for. */
private fun MusicService.djMixSure(id: String, durationMs: Long, atMs: Double): Boolean {
    if (!DjTrainedEar.works) return djMixPulseAt(id, durationMs, atMs) != null
    if (djMix.heard[id]?.let { it.trained && it.near(atMs) } == true) return true
    val f = djMix.facts[id] ?: return false
    val trained = f.copy(bpmA = if (f.earA == 1) f.bpmA else -1.0, bpmZ = if (f.earZ == 1) f.bpmZ else -1.0)
    return DjBeatPlanning.pulse(trained, durationMs, atMs) != null
}

/**
 * From the fade loop, while the old song of a change by hand is held and the new one, silent, already plays: true to go on holding it
 * because the beat they will share is still being looked for. Never for long, and not at all when they could not be matched.
 */
internal fun MusicService.djMixHearing(djOn: Boolean): Boolean {
    val outP = fadingPlayer ?: return false
    val inP = player
    val item = inP.currentMediaItem ?: return false
    djMix.hearing?.takeIf { it.incoming === inP && it.inId == item.mediaId }?.let { h ->
        if (h.untouched() && (h.job?.isActive == true && h.inTime() || h.loads())) return true
        h.job?.cancel()
        return false
    }
    djMixStopHearing()
    val left = outP.lengthMs().let { if (it > 0L) it - outP.currentPosition else Long.MAX_VALUE }
    if (left < manualCrossfadeMs + HEAR_MOST_MS) return false // the old song would end before the mix does
    if (!djOn || !outP.isPlaying) return false
    fun matches() = djMixCanMatch(outP, inP) && djMix.facts[item.mediaId]?.hiResA != 1
    val enters = left >= manualCrossfadeMs + HEAR_MOST_MS + ENTRANCE_MOST_MS + LOADS_MOST_MS && djMixProUnknown(item)
    if (!enters && !matches()) return false
    val h = DjHearing(inP, item.mediaId, inP.currentPosition)
    djMix.hearing = h
    if (enters) h.untilMs += ENTRANCE_MOST_MS + STOPS_MS
    h.job = scope.launch {
        if (enters) {
            djMixFindEntrance(h, item)
            h.untilMs = android.os.SystemClock.elapsedRealtime() + HEAR_MOST_MS
            if (!matches()) return@launch
        }
        // Row 2401: at once, so that both are first known from their levels, for when there is no time for more.
        val new = launch { while (isActive && h.inTime() && !djMixHeardNew(h.inId, h.atMs, inP.lengthMs()) && !djMixHearNew(item, h.atMs, inP.lengthMs())) delay(HEAR_AGAIN_MS) }
        val outId = outP.currentMediaItem?.mediaId
        // Row 2427: heard already while the entrance was looked for.
        if (djMix.entrance?.id != h.inId || outId == null || !djMixSure(outId, outP.lengthMs(), outP.currentPosition.toDouble())) djMixHearOld(outP)
        if (outId == null || djMixPulseAt(outId, outP.lengthMs(), outP.currentPosition.toDouble()) == null) new.cancel()
    }
    return true
}

/** Row 2421: the silent new song is moved to where its rhythm is under way, as soon as its start says where; the old one plays on meanwhile. */
private suspend fun MusicService.djMixFindEntrance(h: DjHearing, item: MediaItem) {
    val at = withTimeoutOrNull(ENTRANCE_MOST_MS) { djMix.entrance?.takeIf { it.id == h.inId }?.let { runCatching { it.found.await() }.getOrDefault(-1L) } ?: djMixProEntrance(item) } ?: -1L
    val p = h.incoming
    val moves = at >= 0L && djMix.hearing === h && player === p && p.currentMediaItem?.mediaId == h.inId && h.untouched()
    traceCrossfade("dj-pro-entrance", "atMs=$at moved=${if (moves) 1 else 0} waitMs=${android.os.SystemClock.elapsedRealtime() - h.sinceMs} ${djMix.entrance?.takeIf { it.id == h.inId }?.took.orEmpty()}", id = h.inId)
    if (!moves) return
    h.atMs = at
    h.movedMs = android.os.SystemClock.elapsedRealtime()
    djMix.cameIn = h.inId to at
    internalSeek { p.seekTo(at) } // row 1180: not a user seek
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
            // Row 2408: after a jump near its end, what was heard of it is too little the first time, and its next turn was after the mix.
            val known = player.currentMediaItem?.let { djMixPulseAt(it.mediaId, player.lengthMs(), player.currentPosition.toDouble()) } != null
            delay(if (known) HEAR_OLD_AGAIN_MS else HEAR_AHEAD_AGAIN_MS)
        }
    }
}

/** What is being decoded is listened to only on the song that plays, for a DJ mix ([djMixOnSchedule]). */
internal fun MusicService.djMixListen() {
    val listens = djMixActive() && !_videoMode.value && djBeatAllowed()
    playerDjFilters.forEach { (p, filter) -> filter.ear.on = listens && p === player }
}
