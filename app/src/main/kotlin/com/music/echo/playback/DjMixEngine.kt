package iad1tya.echo.music.playback

import android.os.Build
import android.os.PowerManager
import androidx.media3.common.Player
import iad1tya.echo.music.playback.MusicService.Companion.TAG
import iad1tya.echo.music.playback.audio.DjAudioProbe
import iad1tya.echo.music.utils.DeviceCapabilities
import iad1tya.echo.music.utils.DeviceTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Row 1470 — the professional «Transición DJ» (owner, 2026-12-16: «Estoy muy interesado en esto y doy el permiso … has
 * que esto vaya en la beta»), on top of rows 1180/1206/1256/1355. Everything here runs only while «Transición DJ» is on
 * and «Modo Fidelidad» is off ([djMixActive]); with it off the crossfade is exactly the one before this row.
 *
 * Punto 1 — the mix starts where the song really ends and the next one really starts:
 *  - the incoming song starts past its leading DIGITAL silence (measured on an earlier play, [DjAudioProbe]);
 *  - the outgoing song's music end is measured relative to its own level ([iad1tya.echo.music.playback.audio.DjEdgeAnalysis])
 *    and joins the per-song tail memory (rows 1260/208), so the next fade ends where the music does, not on its noise.
 * Each song is measured once and kept on disk ([DjTrackFactsStore]); measures are skipped under battery saver, a severe
 * thermal state, «Alto rendimiento» and on low-end devices. Main thread only.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal class DjMixState {
    class Armed(val id: String, val generation: Int, val mode: DjAudioProbe.Mode)

    val facts = HashMap<String, DjTrackFactsStore.Facts>()
    var factsLoaded = false
    var factsLoadStarted = false
    val writeDispatcher = Dispatchers.IO.limitedParallelism(1)

    /** The measure each player was armed with (weak keys: a released player needs no teardown). */
    val armed = java.util.WeakHashMap<Player, Armed>()
    var tailArmJob: Job? = null
}

internal fun MusicService.djMixActive(): Boolean = crossfadeDjHint && !fidelityModeHint

/** Rule 7: no measuring under battery saver, a severe thermal state, «Alto rendimiento» or on a low-end phone. */
internal fun MusicService.djAnalysisAllowed(): Boolean {
    if (highPerformanceModeHint) return false
    val pm = getSystemService(android.content.Context.POWER_SERVICE) as? PowerManager
    if (pm?.isPowerSaveMode == true) return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
        (pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) >= PowerManager.THERMAL_STATUS_SEVERE
    ) {
        return false
    }
    val tier = DeviceCapabilities.tier(this)
    return tier != DeviceTier.LOW && tier != DeviceTier.ULTRA
}

/** Reads the saved measures once; a value measured live before they land wins. */
internal fun MusicService.djMixEnsureLoaded() {
    if (djMix.factsLoadStarted) return
    djMix.factsLoadStarted = true
    val file = filesDir.resolve(DjTrackFactsStore.FILE_NAME)
    scope.launch {
        val saved = withContext(Dispatchers.IO) {
            runCatching { DjTrackFactsStore.read(file) }.getOrDefault(emptyMap())
        }
        for ((id, f) in saved) {
            if (djMix.facts.size > 400) break
            if (!djMix.facts.containsKey(id)) djMix.facts[id] = f
        }
        djMix.factsLoaded = true
    }
}

private fun MusicService.djMixPut(id: String, f: DjTrackFactsStore.Facts) {
    if (djMix.facts.size > 400) djMix.facts.clear()
    if (djMix.facts.put(id, f) == f) return
    if (!djMix.factsLoaded) return // never over the saved file before it is read
    val snapshot = HashMap(djMix.facts)
    val file = filesDir.resolve(DjTrackFactsStore.FILE_NAME)
    scope.launch(djMix.writeDispatcher) {
        runCatching { DjTrackFactsStore.write(file, snapshot) }
            .onFailure { Timber.tag(TAG).d(it, "dj track facts not saved (non-fatal)") }
    }
}

/** Takes a finished measure of [p] (if any) into the song's facts. */
internal fun MusicService.djMixCollect(p: Player) {
    val armed = djMix.armed[p] ?: return
    val r = playerDjFilters[p]?.probe?.result ?: return
    if (r.generation != armed.generation) return
    djMix.armed.remove(p)
    val dur = if (p.currentMediaItem?.mediaId == armed.id) p.duration.coerceAtLeast(0L) else 0L
    val old = djMix.facts[armed.id]
        ?.takeIf { dur == 0L || it.durationMs == 0L || TailSilenceHintStore.durationMatches(it.durationMs, dur) }
        ?: DjTrackFactsStore.Facts()
    val f = when (armed.mode) {
        DjAudioProbe.Mode.INTRO -> if (r.leadSilenceMs >= 0L) old.copy(leadMs = r.leadSilenceMs) else return
        DjAudioProbe.Mode.TAIL -> if (r.relativeTailMs >= 0L) old.copy(relTailMs = r.relativeTailMs, hard = r.hardEnding) else return
        DjAudioProbe.Mode.OFF -> return
    }.let { if (dur > 0L) it.copy(durationMs = dur) else it }
    djMixPut(armed.id, f)
    traceCrossfade("dj-learn", "leadMs=${f.leadMs} relTailMs=${f.relTailMs} hard=${f.hard} durMs=${f.durationMs}", id = armed.id)
}

/**
 * From [scheduleCrossfade]: arm the playing song's tail measure [DjMixPlanning.TAIL_ARM_LEAD_MS] before its fade,
 * unless it was measured already on this duration.
 */
internal fun MusicService.djMixOnSchedule(currentId: String?, triggerDelayMs: Long) {
    djMix.tailArmJob?.cancel()
    djMix.tailArmJob = null
    djMixEnsureLoaded()
    val p = player
    djMixCollect(p)
    if (currentId == null || !djMixActive() || !djMix.factsLoaded) return
    val known = djMix.facts[currentId]
    if (known != null && known.relTailMs >= 0L && TailSilenceHintStore.durationMatches(known.durationMs, p.duration)) return
    val armed = djMix.armed[p]
    if (armed != null && armed.id == currentId && armed.mode == DjAudioProbe.Mode.TAIL) return
    val wait = (triggerDelayMs - DjMixPlanning.TAIL_ARM_LEAD_MS).coerceAtLeast(0L)
    djMix.tailArmJob = scope.launch {
        delay(wait)
        if (player !== p || p.currentMediaItem?.mediaId != currentId || isCrossfading || !djMixActive()) return@launch
        if (!djAnalysisAllowed()) return@launch
        djMixCollect(p)
        val probe = playerDjFilters[p]?.probe ?: return@launch
        probe.arm(DjAudioProbe.Mode.TAIL)
        djMix.armed[p] = DjMixState.Armed(currentId, probe.generation, DjAudioProbe.Mode.TAIL)
    }
}

/** From [prepareSecondaryPlayer]: where the incoming song starts (past a measured leading digital silence), or 0. */
internal fun MusicService.djMixIncomingStartMs(incomingId: String?): Long {
    if (incomingId == null || !djMixActive()) return 0L
    val start = DjMixPlanning.incomingStartMs(djMix.facts[incomingId]?.leadMs ?: -1L)
    if (start > 0L) traceCrossfade("dj-lead", "startMs=$start", id = incomingId)
    return start
}

/** From [prepareSecondaryPlayer], before it decodes: measure the incoming song's lead silence if it never was. */
internal fun MusicService.djMixOnPrepareSecondary(sec: Player, incomingId: String?, startMs: Long) {
    if (incomingId == null || startMs != 0L || !djMixActive() || !djMix.factsLoaded) return
    if ((djMix.facts[incomingId]?.leadMs ?: -1L) >= 0L) return
    if (!djAnalysisAllowed()) return
    val probe = playerDjFilters[sec]?.probe ?: return
    probe.arm(DjAudioProbe.Mode.INTRO)
    djMix.armed[sec] = DjMixState.Armed(incomingId, probe.generation, DjAudioProbe.Mode.INTRO)
}

/**
 * From [cleanupCrossfade], before the outgoing player stops: keep what both players measured, and give the tail memory
 * the song's measured music end when it is longer than its exact silent tail ([trailingUs], -1 = unknown).
 */
internal fun MusicService.djMixOnRetire(fp: Player, trailingUs: Long): Long {
    djMixCollect(fp)
    djMixCollect(player)
    if (!djMixActive()) return trailingUs
    val f = fp.currentMediaItem?.mediaId?.let { djMix.facts[it] } ?: return trailingUs
    if (!TailSilenceHintStore.durationMatches(f.durationMs, fp.duration)) return trailingUs
    return DjMixPlanning.anchoredTailUs(trailingUs, f.relTailMs)
}

/**
 * Row 1471 — from [performCrossfadeSwap], once per natural crossfade: what this blend does, and one log line with it
 * (ids and numbers only). Punto 2, the bass swap, runs in the fade loop whenever the DJ filters do ([djOn]); punto 3
 * (row 1472) trims a louder incoming song to the outgoing one's level while nothing else levels them; punto 5 (row 1473)
 * puts an echo on an outgoing song that ends abruptly.
 */
internal fun MusicService.djMixOnFadeStart(djOn: Boolean): DjFadePlan {
    if (!djOn) return DjFadePlan()
    val outId = fadingPlayer?.currentMediaItem?.mediaId
    val inId = player.currentMediaItem?.mediaId
    val trimDb = DjMixPlanning.incomingTrimDb(
        outLoudnessDb = outId?.let { loudnessHintCache[it] },
        inLoudnessDb = inId?.let { loudnessHintCache[it] },
        levelled = safeVolumeEnabledHint,
        unknownDb = iad1tya.echo.music.eq.audio.DEFAULT_UNKNOWN_LOUDNESS_DB,
    )
    // Row 1473 (punto 5): a song measured to end abruptly leaves on an echo instead of just stopping.
    val outFacts = outId?.let { djMix.facts[it] }
    val hard = outFacts != null && outFacts.hard == 1 &&
        TailSilenceHintStore.durationMatches(outFacts.durationMs, fadingPlayer?.duration ?: 0L)
    val echoMs = if (hard) DjMixPlanning.echoDelayMs(bpm = 0f) else 0
    traceCrossfade("dj-mix", "in=$inId bassSwap=1 trimDb=$trimDb echoOut=${if (hard) 1 else 0} echoMs=$echoMs", id = outId ?: "?")
    return DjFadePlan(incomingTrimDb = trimDb, echoDelayMs = echoMs)
}
