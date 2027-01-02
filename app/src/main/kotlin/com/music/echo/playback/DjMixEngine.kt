package iad1tya.echo.music.playback

import android.os.Build
import android.os.PowerManager
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import iad1tya.echo.music.playback.audio.DjMixShape
import iad1tya.echo.music.playback.audio.DjOutFx
import iad1tya.echo.music.playback.audio.DjOutStyle
import iad1tya.echo.music.playback.audio.DjTail
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.playback.MusicService.Companion.TAG
import iad1tya.echo.music.playback.audio.DjAudioProbe
import iad1tya.echo.music.playback.audio.DjBeatAnalysis
import iad1tya.echo.music.playback.audio.DjEdgeAnalysis
import iad1tya.echo.music.playback.audio.DjTrainedEar
import iad1tya.echo.music.playback.audio.DjLiveKind
import iad1tya.echo.music.playback.audio.DjRhythm
import iad1tya.echo.music.reco.ArtistStyleMemory
import iad1tya.echo.music.reco.ArtistTagStyles
import iad1tya.echo.music.reco.GenreCache
import iad1tya.echo.music.reco.GenreLane
import iad1tya.echo.music.reco.MusicStyle
import iad1tya.echo.music.reco.StyleContinuity
import iad1tya.echo.music.utils.DeviceCapabilities
import iad1tya.echo.music.utils.DeviceTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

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
    /**
     * [startMs]: where the measured stream started (INTRO); [expectMinMs]: the least audio a TAIL measure must see to be
     * the song's real end, not a drain mid-song (row 1474: media3 drains the chain on every speed change).
     */
    class Armed(
        val id: String,
        val generation: Int,
        val mode: DjAudioProbe.Mode,
        val startMs: Long = 0L,
        val expectMinMs: Long = 0L,
        // Row 1486: a song measured at a tempo other than 1.0 reaches the probe through Sonic on the int16 chain
        // (row 903), so its real format (hi-res or not) cannot be read from that measure.
        val learnFormat: Boolean = true,
    ) {
        var leadTaken = false
    }

    /** Row 1485: least recently used first; past [MAX_FACTS] the oldest song is dropped (never the whole memory). */
    val facts: LinkedHashMap<String, DjTrackFactsStore.Facts> =
        object : LinkedHashMap<String, DjTrackFactsStore.Facts>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DjTrackFactsStore.Facts>?): Boolean =
                size > MAX_FACTS
        }
    var factsLoaded = false
    var factsLoadStarted = false
    val writeDispatcher = Dispatchers.IO.limitedParallelism(1)

    /** The measure each player was armed with (weak keys: a released player needs no teardown). */
    val armed = java.util.WeakHashMap<Player, Armed>()
    var tailArmJob: Job? = null

    companion object {
        /** Row 1485: the songs kept (the file holds at most [DjTrackFactsStore.CAP]). */
        const val MAX_FACTS = 400

        /** Row 1588: songs whose genre class is kept (the playing one, the next and some history is all it needs). */
        const val MAX_GENRES = 64
    }

    /** Row 2338: the songs measured before they sound ([djMixMeasureAhead]), and what was tried already. */
    var aheadJob: Job? = null
    var aheadWork: kotlinx.coroutines.Deferred<Boolean>? = null // goes on when the job is planned again: nothing is decoded twice
    var aheadLearnt = false // since the last plan
    val aheadHeads = HashMap<String, Long>() // the bytes there were of its start
    val aheadTails = HashSet<String>()

    /** Row 2366: the job that puts the next songs in order, the song it is for, and those already put in order ([djMatchAhead]). */
    var matchJob: Job? = null
    var matchFor: String? = null
    val matched = HashSet<String>()
    val matchTried = HashSet<String>() // heard whole and it said nothing: not again in this session
    var matchedGeneration = -1

    /** Row 2338: how late the new song starts to sound after a natural trigger and after a manual cue (ms), learnt from each mix. */
    var startLagMs = 0.0
    var cueLagMs = 0.0

    /** Row 2396: the beats heard where a song is mixed ([djMixPulseAt]), the change by hand that waits for one, and the next song's. */
    val heard = object : LinkedHashMap<String, DjHeardBeat>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DjHeardBeat>?): Boolean = size > 8
    }
    var hearing: DjHearing? = null
    var hearAheadJob: Job? = null

    /** Row 1474: the beat-matched blend planned for the coming transition, or null. */
    var beatPlan: BeatPlan? = null

    /** Row 2405: how the incoming player was prepared to be put on the beat unheard, or null. */
    var lead: DjLead? = null
    var noLead = false // the plan being made starts at once
    var proLeadMs = 0L // of [pro]

    class DjLead(val outId: String, val inId: String, val ms: Long, val startMs: Long, val heardMs: Long, val outStartMs: Double)

    /** Row 2370: the coming mix, or the one under way, when it is one of «DJ Pro» ([djMixPlanPro]). */
    var pro: DjProPlan? = null

    /** Row 2370: the one the incoming player was prepared for, or null: it starts far into its song only for that mix. */
    var preparedPro: DjProPlan? = null

    /** Row 2371: the song of the last change by hand, when «DJ Pro» let it in already under way ([djMixProEnter]). */
    var manualPro: String? = null

    /** Row 2413: and the least that change lasts. */
    var manualMs = DjProPlanning.MIN_MANUAL_MS
    var manualFadeMs = 0.0 // row 2421: as it was worked out when it came in
    var entranceVol: Pair<String, Double>? = null // row 2422: how loud the song is that was listened to for that change

    /** Row 2371: the song «DJ Pro» let in already under way, and where (ms), until it is sought or left ([djMixHeardMs]). */
    var cameIn: Pair<String, Long>? = null

    /** Row 2370: what was tried already of each end ([djMixMeasurePro]). */
    val proHeads = HashMap<String, Long>()
    val proTails = HashSet<String>()

    /** Row 2420: what was read of the last streams to measure them ([djMixSources]). */
    val remotes = LinkedHashMap<String, DjAheadMeasure.RemoteBytes>()

    /** Row 2391: the last starts and ends measured, until both of a song are known ([djMixMeasurePro]). */
    val proHeadBands = lastFew()
    val proTailBands = lastFew()

    private fun lastFew() = object : LinkedHashMap<String, iad1tya.echo.music.playback.audio.DjSections.Bands>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, iad1tya.echo.music.playback.audio.DjSections.Bands>?): Boolean = size > 4
    }

    /** Row 2363: what the coming mix gives up of the soft start of [inId], by [djMixPlanSoftStart]; one per prepared player. */
    class SoftStart(val outId: String, val inId: String, val ms: Long)

    var softStart: SoftStart? = null

    /**
     * Owner 2026-12-21: how much earlier [djMixAlignedDelayMs] may start the coming blend to land on a phrase, set by
     * scheduleCrossfade right before it calls it and read once (0 = bar alignment only).
     */
    var phraseRoomMs: Long = 0L

    /** Row 2318: how long the mix out of each of the last songs planned lasts ([djMixPlanLength]), by its id. */
    val lengths: LinkedHashMap<String, Float> = object : LinkedHashMap<String, Float>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Float>?): Boolean = size > 4
    }
    var tempoJob: Job? = null

    /**
     * Row 2397: how fast the old song goes now in a mix whose tempo moves, how far that mix is and where in it the songs change hands
     * (the fade loop tells). Everything in the mix is told in the old song's own time, so the loop's clock goes at this speed.
     */
    var ride = 1.0

    /** Row 2397: the old song of a mix whose tempo moves, and the speed it was given. */
    var ridden: Pair<Player, PlaybackParameters>? = null
    var mixShare = 0f
    var mixChangeAt = 0.6f

    /** Row 1474: the tempo the beat match last set on a player (null = it owns none): never taken for the user's. */
    var tempoOwned: PlaybackParameters? = null

    /** Row 1587/1588: picks the outgoing style of each DJ transition (memory only). */
    val styles = DjStylePicker()

    /**
     * Row 1588: each song's genre class ([DjGenreTable]), read once off the main thread from what Aura already keeps of
     * its artist (no network); least recently used first, at most [MAX_GENRES]. [genrePending]: lookups under way.
     */
    val genreClass: LinkedHashMap<String, DjGenreTable.GenreClass> =
        object : LinkedHashMap<String, DjGenreTable.GenreClass>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DjGenreTable.GenreClass>?): Boolean =
                size > MAX_GENRES
        }
    val genrePending = HashSet<String>()

    /** Row 2413: what music each song is, read with [genreClass] and kept as long. */
    val kinds: LinkedHashMap<String, DjGenreTable.Kind> = object : LinkedHashMap<String, DjGenreTable.Kind>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DjGenreTable.Kind>?): Boolean = size > MAX_GENRES
    }

    /** Row 1481: how the swap about to run got its incoming player («preloaded» = ready on time); read once. */
    var swapVia: String? = null

    /**
     * Row 1475: the song whose speed this engine changed on each player. Every speed change drains media3's chain to a
     * mid-song end of stream, where the silence detector reads a trailing silence of about 0: that reading is not the
     * song's end and must never clear its learned silent tail (rows 208/1260).
     */
    val speedChanged = java.util.WeakHashMap<Player, String>()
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

/**
 * Row 2396: what the beats of the two songs of a mix need, a few seconds of work per song, is done under battery saver and on a
 * modest phone or TV too: without it two drum kits would play against each other. Not in «Alto rendimiento» nor on a hot phone.
 */
internal fun MusicService.djBeatAllowed(): Boolean {
    if (highPerformanceModeHint) return false
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
    val pm = getSystemService(android.content.Context.POWER_SERVICE) as? PowerManager
    return (pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) < PowerManager.THERMAL_STATUS_SEVERE
}

/** Reads the saved measures once; a value measured live before they land wins. */
internal fun MusicService.djMixEnsureLoaded() {
    if (djMix.factsLoadStarted) return
    djMix.factsLoadStarted = true
    val file = iad1tya.echo.music.utils.GuestProfile.dir(filesDir).resolve(DjTrackFactsStore.FILE_NAME)
    scope.launch {
        val saved = withContext(Dispatchers.IO) {
            runCatching { DjTrackFactsStore.read(file) }.getOrDefault(emptyMap())
        }
        for ((id, f) in saved) {
            if (djMix.facts.size >= DjMixState.MAX_FACTS) break
            if (!djMix.facts.containsKey(id)) djMix.facts[id] = f
        }
        djMix.factsLoaded = true
        // The last effects used survive a restart, so the first transitions of a new session do not repeat them.
        val memory = withContext(Dispatchers.IO) {
            runCatching { iad1tya.echo.music.utils.GuestProfile.dir(filesDir).resolve(DjStylePicker.MEMORY_FILE).takeIf { it.isFile }?.readText() }.getOrNull()
        }
        memory?.let { djMix.styles.restore(it) }
    }
}

/** Keeps what [DjMixState.styles] remembers after each pick (one short line, single-lane writer). */
private fun MusicService.djMixSaveStyles() {
    val text = djMix.styles.encode()
    val file = iad1tya.echo.music.utils.GuestProfile.dir(filesDir).resolve(DjStylePicker.MEMORY_FILE)
    scope.launch(djMix.writeDispatcher) {
        runCatching {
            val tmp = java.io.File(file.parentFile, file.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }.onFailure { Timber.tag(TAG).d(it, "dj style memory not saved (non-fatal)") }
    }
}

internal fun MusicService.djMixPut(id: String, f: DjTrackFactsStore.Facts) {
    if (djMix.facts.put(id, f) == f) return
    if (!djMix.factsLoaded) return // never over the saved file before it is read
    val snapshot = LinkedHashMap(djMix.facts)
    val file = iad1tya.echo.music.utils.GuestProfile.dir(filesDir).resolve(DjTrackFactsStore.FILE_NAME)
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
    if (armed.mode == DjAudioProbe.Mode.INTRO && !r.final) {
        // Row 1474: the lead silence is final, the beats are still being recorded: take the lead once, keep the arm.
        if (armed.leadTaken) return
        armed.leadTaken = true
    } else {
        djMix.armed.remove(p)
    }
    if (armed.mode == DjAudioProbe.Mode.TAIL && r.measuredMs < armed.expectMinMs) return // row 1474: a drain, not the end
    val dur = if (p.currentMediaItem?.mediaId == armed.id) p.duration.coerceAtLeast(0L) else 0L
    val old = djMix.facts[armed.id]
        ?.takeIf { dur == 0L || it.durationMs == 0L || TailSilenceHintStore.durationMatches(it.durationMs, dur) }
        ?: DjTrackFactsStore.Facts()
    val f = when (armed.mode) {
        // A stream started past its lead silence (row 1470) measures only what is left of it: that is not the lead.
        DjAudioProbe.Mode.INTRO -> (if (r.leadSilenceMs >= 0L && armed.startMs == 0L) old.copy(leadMs = r.leadSilenceMs) else old)
            .let { if (r.sampleRate > 0 && armed.learnFormat) it.copy(hiResA = if (r.floatInput || r.sampleRate > 48_000) 1 else 0) else it } // rows 1479, 1486
        DjAudioProbe.Mode.TAIL -> if (r.relativeTailMs >= 0L) old.copy(relTailMs = r.relativeTailMs, hard = r.hardEnding)
            .let { if (old.fallsZ < 0L && r.measuredMs >= FALLS_HEARD_MS) it.copy(fallsZ = r.fallsMs) else it } else return // row 2392
        DjAudioProbe.Mode.OFF -> return
    }.let { if (dur > 0L) it.copy(durationMs = dur) else it }
    djMixPut(armed.id, f)
    traceCrossfade("dj-learn", "leadMs=${f.leadMs} relTailMs=${f.relTailMs} hard=${f.hard} durMs=${f.durationMs}", id = armed.id)
    r.bassDb?.let { djMixAnalyseBeats(armed, it, r) }
}

/**
 * Row 1474: the song's tempo and beat grid from a finished measure, analysed once, off the main and audio threads
 * ([DjBeatAnalysis], bounded), kept with its facts. INTRO: a beat in media ms from the start; TAIL: the last beat of the
 * measure in ms before the end of the stream (the one exact point a tail measure knows).
 */
private fun MusicService.djMixAnalyseBeats(armed: DjMixState.Armed, bass: FloatArray, r: DjAudioProbe.Result) {
    scope.launch {
        val beat = withContext(Dispatchers.Default) {
            runCatching { DjBeatAnalysis.atEdge(bass, r.hopMs, r.allDb, r.highDb, tail = armed.mode == DjAudioProbe.Mode.TAIL) }.getOrNull()
        }
        val old = djMix.facts[armed.id] ?: DjTrackFactsStore.Facts()
        if ((if (armed.mode == DjAudioProbe.Mode.INTRO) old.earA else old.earZ) == 1) return@launch // row 2401
        val bar = if (beat?.bar == true) 1 else 0
        val bent = if (beat?.bent == true) 1 else 0 // row 2393
        val f = when {
            armed.mode == DjAudioProbe.Mode.INTRO && beat == null -> old.copy(bpmA = 0.0)
            armed.mode == DjAudioProbe.Mode.INTRO && beat != null ->
                old.copy(bpmA = beat.bpm, beatA = armed.startMs + beat.firstBeatMs.roundToLong(), barA = bar, bentA = bent)
            beat == null -> old.copy(bpmZ = 0.0)
            else -> old.copy(
                bpmZ = beat.bpm,
                beatZ = DjBeatPlanning.lastBeatBeforeEndMs(beat, bass.size, r.hopMs, r.endAfterLastHopMs).roundToLong(),
                barZ = bar,
                bentZ = bent,
            )
        }
        djMixPut(armed.id, f)
        val side = if (armed.mode == DjAudioProbe.Mode.INTRO) "A" else "Z"
        traceCrossfade("dj-beat-learn-$side", "bpm=${fmt(beat?.bpm ?: 0.0)} bar=$bar", id = armed.id)
    }
}

private fun fmt(v: Double, decimals: Int = 2): String = String.format(Locale.ROOT, "%.${decimals}f", v)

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
    if (djMixActive()) djMixLearnGenres(p) // row 1588
    djMixListen() // row 2396
    djMixMeasureAhead(currentId, triggerDelayMs) // row 2338
    djMatchAhead(currentId) // row 2366
    if (currentId == null || !djMixActive() || !djMix.factsLoaded) return
    val known = djMix.facts[currentId]
    val beatsKnown = (known?.bpmZ ?: -1.0) >= 0.0 // row 1474
    if (known != null && known.relTailMs >= 0L && beatsKnown && TailSilenceHintStore.durationMatches(known.durationMs, p.duration)) return
    val armed = djMix.armed[p]
    if (armed != null && armed.id == currentId && armed.mode == DjAudioProbe.Mode.TAIL) return
    val wait = (triggerDelayMs - DjMixPlanning.TAIL_ARM_LEAD_MS).coerceAtLeast(0L)
    djMix.tailArmJob = scope.launch {
        delay(wait)
        if (player !== p || p.currentMediaItem?.mediaId != currentId || isCrossfading || !djMixActive()) return@launch
        if (!djAnalysisAllowed()) return@launch
        djMixCollect(p)
        val probe = playerDjFilters[p]?.probe ?: return@launch
        probe.arm(DjAudioProbe.Mode.TAIL, withBeats = !beatsKnown)
        val left = if (p.duration == C.TIME_UNSET) 0L else p.duration - p.currentPosition
        djMix.armed[p] = DjMixState.Armed(
            currentId,
            probe.generation,
            DjAudioProbe.Mode.TAIL,
            expectMinMs = (left - DjMixPlanning.TAIL_AHEAD_SLACK_MS).coerceAtLeast(0L),
        )
    }
}

/** Row 2338: from the schedule of a song's mix: its first try, the ones after it, and how long before the mix it stops planning. */
private const val AHEAD_FIRST_MS = 3_000L // row 2410
private const val AHEAD_AGAIN_MS = 5_000L
private const val AHEAD_STOP_MS = 20_000L

/**
 * Row 2338: the start of the next song and the end of the one that plays, measured before the mix that needs them
 * ([DjAheadMeasure]), as soon as their bytes are on the phone: playback has the end of a streamed song minutes before it sounds, and
 * the start of the next one is prefetched. Once per song (its facts are kept), with the gates of every other measure (rule 7);
 * then the mix is planned again with what was learnt.
 */
private fun MusicService.djMixMeasureAhead(currentId: String?, triggerDelayMs: Long) {
    djMix.aheadJob?.cancel()
    djMix.aheadJob = null
    djMix.aheadLearnt = false
    if (currentId == null || !djMixActive() || _videoMode.value) return
    val p = player
    val stopAt = android.os.SystemClock.elapsedRealtime() + triggerDelayMs - AHEAD_STOP_MS
    djMix.aheadJob = scope.launch {
        delay(AHEAD_FIRST_MS)
        while (android.os.SystemClock.elapsedRealtime() < stopAt) {
            // Row 2410: also while the mix into this song goes on, or whoever skips again soon would find the next one not measured.
            if (player !== p || !p.isPlaying || p.currentMediaItem?.mediaId != currentId || !djMixActive()) return@launch
            if (djMix.factsLoaded && djBeatAllowed()) {
                val index = CrossfadePlanning.crossfadeTargetIndex(p.repeatMode == Player.REPEAT_MODE_ONE, p.currentMediaItemIndex, p.nextMediaItemIndex)
                val next = if (index == C.INDEX_UNSET || index >= p.mediaItemCount) null else p.getMediaItemAt(index)
                val uri = p.currentMediaItem?.localConfiguration?.uri
                val durationMs = p.duration
                val work = djMix.aheadWork?.takeIf { it.isActive } ?: scope.async {
                    val pro = djMixMeasurePro(currentId, uri, durationMs, next) // row 2370; first (row 2401): what it hears is also the two ends
                    val head = next?.let { djMixMeasureHead(it) } == true
                    (djMixMeasureTail(currentId, uri, durationMs) || head || pro).also { if (it) djMix.aheadLearnt = true }
                }.also { djMix.aheadWork = it }
                work.await()
                if (djMix.aheadLearnt && player === p && p.isPlaying && !isCrossfading && secondaryPlayer == null &&
                    p.currentMediaItem?.mediaId == currentId && android.os.SystemClock.elapsedRealtime() < stopAt
                ) {
                    scheduleCrossfade() // measures on what is still missing, in a new job
                    return@launch
                }
            }
            delay(AHEAD_AGAIN_MS)
        }
    }
}

/** Row 2338: where the music of the song [id] that plays ends, before the end of its file, as measured on this length, or null. */
internal fun MusicService.djMixMeasuredTailMs(id: String): Long? = djMix.facts[id]
    ?.takeIf { djMixActive() && it.relTailMs >= 0L && TailSilenceHintStore.durationMatches(it.durationMs, player.duration) }?.relTailMs

/** Row 2392: this much of the end of a song has to be heard to know that it goes down by itself. */
private const val FALLS_HEARD_MS = 45_000L

/** Row 2392: how much sooner than [triggerMs] the mix out of [id] starts, for a song that goes down by itself; not for «DJ Pro», which leaves it whole. */
internal fun MusicService.djMixFallsEarlierMs(id: String?, triggerMs: Long): Long {
    val f = id?.let { djMix.facts[it] } ?: return 0L
    if (!djMixActive() || djMix.pro != null || !TailSilenceHintStore.durationMatches(f.durationMs, player.duration)) return 0L
    // One that jumps or is learnt this late still leaves time to load the next song; with it loaded, there is nothing to wait for.
    val roomMs = if (secondaryPlayer != null) Long.MAX_VALUE else triggerMs - player.currentPosition - MusicService.CROSSFADE_PRELOAD_LEAD_MS
    return DjMixPlanning.fallsEarlierMs(triggerMs, player.duration, f.fallsZ, crossfadeDuration.toLong()).coerceAtMost(roomMs.coerceAtLeast(0L))
}

/** Row 2401: nothing more to find out of a tempo ([bpm]) than what is known: [DjTrainedEar] heard it ([ear]), or cannot here. */
private fun djMixBeatKnown(bpm: Double?, ear: Int?): Boolean = (bpm ?: -1.0) >= 0.0 && (ear == 1 || !DjTrainedEar.works)

/** Row 2338: true when something new is known of how [item] starts. */
private suspend fun MusicService.djMixMeasureHead(item: MediaItem): Boolean {
    val id = item.mediaId
    if (id.isEmpty() || djMix.facts[id].let { djMixBeatKnown(it?.bpmA, it?.earA) && (it?.loudA ?: -1L) >= 0L && (it?.hiResA ?: -1) >= 0 }) return false // rows 2363, 2406
    val uri = item.localConfiguration?.uri
    val tried = djMix.aheadHeads[id] ?: 0L
    var bytes = 0L
    var loudMs = -1L // row 2363
    val reading: DjAheadMeasure.Reading? = withContext(DjAheadMeasure.dispatcher) {
        runCatching {
            val best = djMixSources(id, uri).maxByOrNull { DjAheadMeasure.headBytes(it) }
            // Again only once there is twice as much: too little of it said nothing.
            val there = best?.let { DjAheadMeasure.headBytes(it) }?.takeIf { it > 0L && it / 2 >= tried }
            if (best == null || there == null) null
            else {
                val head = DjAheadMeasure.head(this@djMixMeasureHead, best)
                if (best.fill?.failed != true) bytes = there // row 2420
                head?.takeIf { bytes > 0L }?.also { loudMs = djMixLoudMs(it.result, it.startMs) }
            }
        }.getOrNull()
    }
    if (bytes == 0L) return false
    djMix.aheadHeads[id] = bytes
    // Few seconds without a beat say nothing of the rest of its start: that is for playback to measure, as before.
    val learnt = reading != null && (reading.beat != null || (reading.result.bassDb?.size ?: 0) >= DjAudioProbe.INTRO_BEAT_HOPS)
    val before = djMix.facts[id] ?: DjTrackFactsStore.Facts()
    val loudLearnt = loudMs >= 0L && before.loudA < 0L
    if (loudLearnt) djMixPut(id, before.copy(loudA = loudMs))
    if (reading != null && learnt) {
        val r = reading.result
        val old = djMix.facts[id] ?: DjTrackFactsStore.Facts()
        val hiRes = if (old.hiResA >= 0) old.hiResA else if (r.floatInput || r.sampleRate > 48_000) 1 else 0
        if (old.bpmA >= 0.0 && (old.earA == 1 || !reading.trained)) { // it played meanwhile, or only this was missing (row 2406)
            if (old.hiResA < 0) djMixPut(id, old.copy(hiResA = hiRes))
            return loudLearnt || old.hiResA < 0
        }
        djMixPut(
            id,
            old.copy(
                bpmA = reading.beat?.bpm ?: 0.0,
                beatA = reading.beat?.let { (reading.startMs + it.firstBeatMs).roundToLong() } ?: -1L,
                barA = if (reading.beat?.bar == true) 1 else 0,
                bentA = if (reading.beat?.bent == true) 1 else 0,
                earA = if (reading.trained) 1 else 0,
                hiResA = hiRes,
            ),
        )
    }
    traceCrossfade("dj-ahead-A", "ok=${if (learnt) 1 else 0} bpm=${fmt(reading?.beat?.bpm ?: 0.0)} loudMs=$loudMs", id = id)
    return learnt || loudLearnt
}

/** Row 2363: what a measure of a song's start says of [DjTrackFactsStore.Facts.loudA]: -1 when it heard too little to say. */
private fun djMixLoudMs(r: DjAudioProbe.Result, startMs: Double): Long {
    val levels = r.allDb ?: return -1L
    val hop = DjEdgeAnalysis.loudStartHop(levels)
    return if (hop >= 0) (startMs + hop * r.hopMs).roundToLong() else if (levels.size >= DjEdgeAnalysis.LOUD_WHOLE_HOPS) 0L else -1L
}

/** Row 2338: true when something new is known of how the song [id], [durationMs] long, ends. */
private suspend fun MusicService.djMixMeasureTail(id: String, uri: android.net.Uri?, durationMs: Long): Boolean {
    if (durationMs == C.TIME_UNSET || durationMs <= 0L || id in djMix.aheadTails) return false
    fun known() = djMix.facts[id]?.takeIf { TailSilenceHintStore.durationMatches(it.durationMs, durationMs) }
    if (known().let { djMixBeatKnown(it?.bpmZ, it?.earZ) && (it?.fallsZ ?: -1L) >= 0L }) return false
    var tried = false
    val reading: DjAheadMeasure.Reading? = withContext(DjAheadMeasure.dispatcher) {
        runCatching {
            val best = djMixSources(id, uri).firstOrNull { DjAheadMeasure.hasTail(it, durationMs) }
            if (best == null) null
            else {
                tried = true
                DjAheadMeasure.tail(this@djMixMeasureTail, best, durationMs).also { tried = best.fill?.failed != true } // row 2420
            }
        }.getOrNull()
    }
    if (!tried) return false
    djMix.aheadTails += id
    if (reading != null) {
        val r = reading.result
        // The start was measured on no duration (the head alone does not say it), or on this one: another version's is dropped.
        val old = known() ?: djMix.facts[id]?.takeIf { it.durationMs == 0L } ?: DjTrackFactsStore.Facts()
        if (old.bpmZ >= 0.0 && (old.earZ == 1 || !reading.trained)) { // row 2392: only this was missing
            if (old.fallsZ < 0L && r.fallsMs >= 0L) djMixPut(id, old.copy(durationMs = durationMs, fallsZ = r.fallsMs))
            return r.fallsMs > 0L
        }
        val beforeEnd = durationMs - (reading.startMs + r.measuredMs) // the player's length against what came out
        val bass = r.bassDb
        djMixPut(
            id,
            old.copy(
                durationMs = durationMs,
                relTailMs = if (old.relTailMs >= 0L) old.relTailMs else r.relativeTailMs,
                hard = if (old.hard >= 0) old.hard else r.hardEnding,
                fallsZ = r.fallsMs, // row 2392
                bpmZ = reading.beat?.bpm ?: 0.0,
                beatZ = if (reading.beat == null || bass == null) -1L
                else (beforeEnd + DjBeatPlanning.lastBeatBeforeEndMs(reading.beat, bass.size, r.hopMs, r.endAfterLastHopMs)).roundToLong().coerceAtLeast(0L),
                barZ = if (reading.beat?.bar == true) 1 else 0,
                bentZ = if (reading.beat?.bent == true) 1 else 0,
                earZ = if (reading.trained) 1 else 0,
            ),
        )
    }
    traceCrossfade("dj-ahead-Z", "ok=${if (reading != null) 1 else 0} bpm=${fmt(reading?.beat?.bpm ?: 0.0)}", id = id)
    return reading != null
}

/** Row 1588: what [genreClassesOf] reads of one song: its id, primary artist and the words of its title and album. */
internal fun genreQueryOf(item: MediaItem): Triple<String, String?, String> {
    val m = item.metadata
    val artist = m?.artists?.firstOrNull()?.name
        ?: item.mediaMetadata.artist?.toString()?.split(',', '&')?.firstOrNull()?.trim()
    val text = listOfNotNull(m?.title ?: item.mediaMetadata.title?.toString(), m?.album?.title ?: item.mediaMetadata.albumTitle?.toString())
        .joinToString(" ")
    return Triple(item.mediaId, artist, text)
}

/**
 * Row 1588: each song's genre class from what Aura already stores of its artist. Off the main thread (reads the stores once per
 * call), no network, nothing logged. Row 1710: the queue's moment lift and energy pass read it too, so they work without «Transición DJ».
 */
internal fun genreClassesOf(ctx: android.content.Context, wanted: List<Triple<String, String?, String>>): Map<String, DjGenreTable.GenreClass> =
    genreStylesOf(ctx, wanted).mapValues { (_, it) -> DjGenreTable.classOf(it.first, it.second) }

/** The style and the family of each song, as [genreClassesOf] reads them. */
private fun genreStylesOf(ctx: android.content.Context, wanted: List<Triple<String, String?, String>>): Map<String, Pair<String?, String?>> {
    val genres = GenreCache.snapshot(ctx)
    val tags = ArtistTagStyles.snapshot(ctx)
    val lanes = ArtistTagStyles.laneSnapshot(ctx)
    val memory = ArtistStyleMemory.snapshot(ctx)
    return wanted.associate { (id, artist, text) ->
        val key = ArtistStyleMemory.key(artist)
        val genre = GenreLane.lookupGenre(genres, artist)
        val learned = key?.let { tags[it] } ?: ArtistStyleMemory.styleOf(memory, artist)
        val style = StyleContinuity.trackStyle(text, learned, genre)
        val family = MusicStyle.familyOf(style) ?: MusicStyle.fromGenre(genre).family ?: key?.let { lanes[it]?.family }
        id to (style to family)
    }
}

/**
 * Row 1588: the genre class of the playing song and the next one, once each, from what Aura already stores of their
 * artist (the iTunes genre cache, Last.fm tags, the learned style; the same sources as ExactStyleGate's `familyFor`).
 * Read on the IO dispatcher, no network, nothing logged (the track's words only feed the style reading).
 */
private fun MusicService.djMixLearnGenres(p: Player) {
    val next = p.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }?.let { runCatching { p.getMediaItemAt(it) }.getOrNull() }
    val wanted = listOfNotNull(p.currentMediaItem, next)
        .filter { it.mediaId.isNotEmpty() && it.mediaId !in djMix.genreClass && it.mediaId !in djMix.genrePending }
        .map(::genreQueryOf)
    if (wanted.isEmpty()) return
    wanted.forEach { djMix.genrePending += it.first }
    scope.launch {
        val read = withContext(Dispatchers.IO) {
            runCatching { genreStylesOf(this@djMixLearnGenres, wanted) }.getOrNull()
        }
        val told = read.orEmpty().any { (id, it) -> it.second != null && id !in djMix.kinds }
        read?.forEach { (id, it) -> if (it.second != null) djMix.kinds[id] = DjGenreTable.Kind(it.first?.takeIf { s -> MusicStyle.familyOf(s) != null }, it.second) }
        val found = read?.mapValues { (_, it) -> DjGenreTable.classOf(it.first, it.second) }
        wanted.forEach { djMix.genrePending -= it.first }
        // An unknown reading is not kept: the artist's genre may be learnt minutes later, and the next schedule reads again.
        found?.let { djMix.genreClass.putAll(it.filterValues { cls -> cls != DjGenreTable.GenreClass.UNKNOWN }) }
        if (told && djMixProOn() && !isCrossfading) runCatching { scheduleCrossfade() } // row 2413: how long their mix lasts depends on it
    }
}

/**
 * Row 1690: the session's moment reads each song's genre class with or without «Transición DJ» (crossfade off by default), so the
 * playing and next songs are classed at every song change too. Same cheap reading as row 1588 (stores already on disk, no network).
 */
internal fun MusicService.djMixLearnGenresForMoment() = djMixLearnGenres(player)

/** Row 1588: the genre class learned for [id], or UNKNOWN (never looked up on the spot). */
internal fun MusicService.djMixGenreOf(id: String?): DjGenreTable.GenreClass =
    id?.let { djMix.genreClass[it] }?.takeIf { it != DjGenreTable.GenreClass.UNKNOWN }
        ?: id?.let { djMix.facts[it] }?.let { DjGenreTable.fromMeasuredTempo(it.bpmZ, it.bpmA) } // row 1598
        ?: DjGenreTable.GenreClass.UNKNOWN

/** Rows 2413, 2416: whether these two are together only for a moment in a mix of «DJ Pro». */
internal fun MusicService.djMixBrief(outId: String?, inId: String?): Boolean {
    fun kind(id: String?) = id?.let { djMix.kinds[it] } ?: DjGenreTable.Kind(null, null)
    return DjRhythm.brief(djMix.facts[outId], kind(outId), djMix.facts[inId], kind(inId))
}

/** Row 2425: whether only one of them is heard with its drums in a mix of «DJ Pro», even on one beat. */
internal fun MusicService.djMixOneDrum(outId: String?, inId: String?): Boolean {
    fun kind(id: String?) = id?.let { djMix.kinds[it] } ?: DjGenreTable.Kind(null, null)
    return DjRhythm.oneDrum(djMix.facts[outId], kind(outId), djMix.facts[inId], kind(inId))
}

/** Row 2425: whether the bars of these two can be half a bar away from where they were heard. */
internal fun MusicService.djMixByHalves(outId: String?, inId: String?): Boolean {
    fun kind(id: String?) = id?.let { djMix.kinds[it] } ?: DjGenreTable.Kind(null, null)
    return DjRhythm.byHalves(djMix.facts[outId], kind(outId), djMix.facts[inId], kind(inId))
}

/** Row 2413: what the song asked for by hand is was only learnt while it loaded: its mix is short after all. */
internal fun MusicService.djMixManualBrief(): Boolean {
    val inId = player.currentMediaItem?.mediaId
    if (inId == null || djMix.manualPro != inId || !djMixBrief(fadingPlayer?.currentMediaItem?.mediaId, inId)) return false
    djMix.manualMs = DjProPlanning.MIN_MANUAL_BRIEF_MS
    return true
}

/** Row 2412: a beat of the old song in its media ms, the one the two share if they do; 0 = unknown. */
private fun MusicService.djMixBeatOf(outId: String?, inId: String?, bpm: Float): Double =
    djMix.beatPlan?.takeIf { it.outId == outId && it.inId == inId }?.outBeatMs ?: if (bpm > 0f) 60_000.0 / bpm else 0.0

/**
 * Rows 2394, 2413: whose turn it is, and whether the old song goes in an echo; two rhythms that do not go together are joined by one.
 * Row 2416: as it was decided when the mix was given its length, whatever was learnt since.
 */
private fun MusicService.djMixKind(outId: String?, inId: String?, manual: Boolean = false): Pair<DjLiveKind, Boolean> {
    val brief = if (manual) djMix.manualMs == DjProPlanning.MIN_MANUAL_BRIEF_MS && !(djMixOneDrum(outId, inId) && !djMixBrief(outId, inId)) // row 2425: learnt since
    else djMixProOf(outId)?.takeIf { it.inId == inId }?.brief ?: djMixBrief(outId, inId)
    val (kind, _) = DjLiveKind.ofTurn(djMix.styles.turn)
    return (if (brief) kind.inBrief else kind) to brief
}

/**
 * Row 1588 (loop roll): the beat of the outgoing song the roll starts on, in its media ms, or -1 — only on its measured
 * grid (a steady 60–200 BPM, the last beat known, on this very stream), at its natural tempo (the roll is placed by the
 * processor's media time) and inside the fade ([DjMixPlanning.loopRollStartMs]).
 */
private fun MusicService.djMixLoopRollStartMs(f: DjTrackFactsStore.Facts?, fadeMs: Long, leadMs: Long = 0L): Double {
    val fp = fadingPlayer ?: return -1.0
    val dur = fp.duration.takeIf { it != C.TIME_UNSET } ?: return -1.0
    if (f == null || f.bpmZ !in 60.0..200.0 || f.beatZ < 0L || !TailSilenceHintStore.durationMatches(f.durationMs, dur)) return -1.0
    if (fp.playbackParameters != PlaybackParameters.DEFAULT) return -1.0
    val from = fp.currentPosition + leadMs // row 2405
    val left = (dur - from).coerceAtLeast(0L)
    return DjMixPlanning.loopRollStartMs(
        positionMs = from,
        durOutMs = CrossfadePlanning.outgoingFadeDurationMs(fadeMs, left),
        anchorMs = (dur - f.beatZ).toDouble(),
        beatMs = 60_000.0 / f.bpmZ,
        durationMs = dur,
    ) ?: -1.0
}

/** From [prepareSecondaryPlayer]: where the incoming song starts (past a measured leading digital silence), or 0. */
internal fun MusicService.djMixIncomingStartMs(incomingId: String?, itemSeconds: Int?): Long {
    djMix.preparedPro = djMix.pro?.takeIf { it.outId == player.currentMediaItem?.mediaId && it.inId == incomingId } // row 2370
    djMix.lead = null // row 2405
    djMix.preparedPro?.let {
        val heard = it.inStartMs.roundToLong()
        val at = heard - (djMix.proLeadMs * (it.ratio ?: 1.0)).roundToLong()
        if (at < heard) djMix.lead = DjMixState.DjLead(it.outId, it.inId, djMix.proLeadMs, at, heard, it.startMs)
        traceCrossfade("dj-lead", "startMs=$at pro=1", id = it.inId)
        return at
    }
    val start = djMixSilentStart(incomingId, djMixLeadSkipMs(incomingId, itemSeconds) + djMixSoftStartMs(player.currentMediaItem?.mediaId, incomingId))
    if (start > 0L) traceCrossfade("dj-lead", "startMs=$start", id = incomingId ?: "?")
    return start
}

/** Row 2405: [inStartMs], or where the song starts to play unheard to be on the beat by then, when the coming mix is planned so. */
private fun MusicService.djMixSilentStart(inId: String?, inStartMs: Long): Long {
    val plan = djMix.beatPlan?.takeIf { it.leadMs > 0L && it.inId == inId && it.outId == player.currentMediaItem?.mediaId && it.inStartMs == inStartMs } ?: return inStartMs
    val at = DjBeatPlanning.silentStartMs(inStartMs.toDouble(), plan.ratio, 4 * plan.inBeatMediaMs)
    djMix.lead = DjMixState.DjLead(plan.outId, plan.inId, plan.leadMs, at.roundToLong(), (at + plan.leadMs * plan.ratio).roundToLong(), plan.outStartMs)
    return at.roundToLong()
}

/** Row 2405: how long before its mix the new song starts: what the player already prepared for it was given, if there is one. */
internal fun MusicService.djMixLeadFor(outId: String, inId: String, fits: Boolean): Long = when {
    djMix.noLead -> 0L
    secondaryPlayer != null -> djMix.lead?.takeIf { it.outId == outId && it.inId == inId }?.ms ?: 0L
    fits -> DjBeatPlanning.LEAD_MS
    else -> 0L
}

/** Row 2405: until where the old song stays whole while the new one, which starts before it is heard, loads; 0 = it does not wait. */
internal fun MusicService.djMixLeadHoldMs(): Long =
    djMix.lead?.takeIf { secondaryPlayer != null && it.outId == player.currentMediaItem?.mediaId }?.outStartMs?.roundToLong() ?: 0L

/**
 * Row 2405 — from [djMixOnFadeStart]: how long the new song is not to be heard yet. One that had to be waited for, or a jump of the
 * old one, leaves less: the new one is moved to where it would be by now. Never over a silence, nor ahead of the plan.
 */
private fun MusicService.djMixLeadLeftMs(outId: String?, inId: String?): Long {
    val lead = djMix.lead?.takeIf { it.outId == outId && it.inId == inId } ?: return 0L
    val plan = djMix.beatPlan?.takeIf { it.outId == outId && it.inId == inId && it.leadMs > 0L }
    if (plan == null && djMix.preparedPro?.takeIf { it === djMix.pro && it.ratio == null } == null) return 0L
    val outP = fadingPlayer ?: return 0L
    if (playerSilenceProcessors[outP]?.isCurrentlySilent() == true) return 0L
    val left = ((plan?.outStartMs ?: lead.outStartMs) - outP.currentPosition).roundToLong()
    if (left !in DjBeatPlanning.LEAD_LEAST_MS..lead.ms + DjBeatPlanning.LEAD_OFF_MS) return 0L
    if (djMix.swapVia != "preloaded" || abs(left - lead.ms) > DjBeatPlanning.LEAD_OFF_MS) {
        if (plan == null) return 0L // it is moved when its beat is looked for
        internalSeek { player.seekTo((lead.heardMs - left * plan.ratio).roundToLong().coerceAtLeast(0L)) } // row 1180: not a user seek
        djMix.swapVia = "preloaded" // it is where a ready one would be
    }
    return left
}

/**
 * Row 1480: the lead skip itself, shared with the beat planner so both start the song at the same point — only on the
 * stream it was measured on ([DjMixPlanning.sameStream]) and never in a Listen Together room (everyone starts at 0).
 */
private fun MusicService.djMixLeadSkipMs(incomingId: String?, itemSeconds: Int?): Long {
    if (incomingId == null || !djMixActive() || inListenRoom) return 0L
    val f = djMix.facts[incomingId] ?: return 0L
    if (!DjMixPlanning.sameStream(f.durationMs, itemSeconds)) return 0L
    return DjMixPlanning.incomingStartMs(f.leadMs)
}

/**
 * Row 2363 — from [scheduleCrossfade], once the coming mix is planned: how much of a long soft start of the next song it gives up,
 * by its length. Kept as it is while the incoming player prepared with it is. Only ahead of an automatic mix at 1.0×, and never
 * when the song repeats itself.
 */
internal fun MusicService.djMixPlanSoftStart() {
    if (isCrossfading || djMix.softStart != null || secondaryPlayer != null || djMix.pro != null) return
    if (!djMixActive() || inListenRoom || player.playbackParameters != PlaybackParameters.DEFAULT) return
    val outId = player.currentMediaItem?.mediaId ?: return
    val index = CrossfadePlanning.crossfadeTargetIndex(player.repeatMode == Player.REPEAT_MODE_ONE, player.currentMediaItemIndex, player.nextMediaItemIndex)
    if (index == C.INDEX_UNSET || index >= player.mediaItemCount) return
    val next = player.getMediaItemAt(index)
    val f = djMix.facts[next.mediaId] ?: return
    if (next.mediaId == outId) return
    // Measured ahead (no duration yet), it was from the bytes that will play.
    if (f.durationMs != 0L && !DjMixPlanning.sameStream(f.durationMs, next.metadata?.duration)) return
    val plan = djMix.beatPlan?.takeIf { it.outId == outId && it.inId == next.mediaId }
    val fadeMs = djMix.lengths[outId] ?: return
    val lead = djMixLeadSkipMs(next.mediaId, next.metadata?.duration)
    val soft = DjMixPlanning.softStartSkipMs(f.loudA, lead, fadeMs * (plan?.ratio ?: 1.0), f.bpmA)
    djMix.softStart = DjMixState.SoftStart(outId, next.mediaId, soft)
    plan?.let { it.inStartMs += soft }
}

/** Row 2363: what [djMixPlanSoftStart] planned for this pair, or 0. */
private fun MusicService.djMixSoftStartMs(outId: String?, inId: String?): Long =
    djMix.softStart?.takeIf { it.outId == outId && it.inId == inId && !djMixSoftStartGone() }?.ms ?: 0L

/** Row 2363: the player prepared past a soft start is no longer for a DJ mix: a plain crossfade starts the song at its beginning. */
internal fun MusicService.djMixSoftStartGone(): Boolean = (djMix.preparedPro != null && djMix.preparedPro !== djMix.pro) || ((djMix.softStart?.ms ?: 0L) > 0L || (djMix.lead?.startMs ?: 0L) > 0L) && // rows 2370, 2405
    (!djMixActive() || inListenRoom || djUserPlaybackParameters(player.playbackParameters) != PlaybackParameters.DEFAULT)

/** From [prepareSecondaryPlayer], before it decodes: measure the incoming song's lead silence if it never was. */
internal fun MusicService.djMixOnPrepareSecondary(sec: Player, incomingId: String?, startMs: Long) {
    djMixHearAhead(sec, sec.currentMediaItem?.takeIf { it.mediaId == incomingId }, startMs) // row 2396
    if (incomingId == null || !djMixActive() || !djMix.factsLoaded) return
    val known = djMix.facts[incomingId]
    val needLead = startMs == 0L && (known?.leadMs ?: -1L) < 0L
    val needBeats = (known?.bpmA ?: -1.0) < 0.0 // row 1474: its tempo from its first 30 s
    val needFormat = (known?.hiResA ?: -1) < 0 // row 1479: read with the first sound
    if (!needLead && !needBeats && !needFormat) return
    if (!djAnalysisAllowed()) return
    val probe = playerDjFilters[sec]?.probe ?: return
    probe.arm(DjAudioProbe.Mode.INTRO, withBeats = needBeats)
    djMix.armed[sec] = DjMixState.Armed(
        incomingId, probe.generation, DjAudioProbe.Mode.INTRO, startMs = startMs,
        learnFormat = sec.playbackParameters == PlaybackParameters.DEFAULT, // row 1486
    )
}

/**
 * Owner 2026-12-17, from [MusicService.onMediaItemTransition] (a crossfade swap never fires it): the intro tempo and beat
 * of a song that starts on the main player, so the beat match works the next time a crossfade brings it in. Same probe,
 * same facts and same gates as [djMixOnPrepareSecondary]; when to measure is [DjMixPlanning.measureIntroOnMainPlayer].
 * An intro measure still armed on this player is taken if it finished and dropped otherwise, at every song change: it
 * is never credited with another song's audio.
 */
internal fun MusicService.djMixOnMainTransition(id: String?, reason: Int) {
    val p = player
    val probe = playerDjFilters[p]?.probe ?: return
    djMixCollect(p)
    djMixDropMainIntro()
    djMixEnsureLoaded()
    if (id == null || !djMixActive() || !djMix.factsLoaded || _videoMode.value) return
    val measure = DjMixPlanning.measureIntroOnMainPlayer(
        flushedStart = p.playWhenReady &&
            (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK || reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED),
        positionMs = p.currentPosition,
        naturalSpeed = p.playbackParameters == PlaybackParameters.DEFAULT,
        bpmA = djMix.facts[id]?.bpmA,
    )
    if (!measure || !djAnalysisAllowed()) return
    probe.arm(DjAudioProbe.Mode.INTRO, withBeats = true)
    djMix.armed[p] = DjMixState.Armed(id, probe.generation, DjAudioProbe.Mode.INTRO)
}

/**
 * An intro measure armed on the main player is dropped: after a song change or a seek inside the song it would not
 * begin on the song's first frame (one already running is ended by the flush itself, [DjAudioProbe.onFlush]).
 */
internal fun MusicService.djMixDropMainIntro() {
    val p = player
    if (djMix.armed[p]?.mode != DjAudioProbe.Mode.INTRO) return
    playerDjFilters[p]?.probe?.arm(DjAudioProbe.Mode.OFF)
    djMix.armed.remove(p)
}

/**
 * From [cleanupCrossfade], before the outgoing player stops: keep what both players measured, and give the tail memory
 * the song's measured music end when it is longer than its exact silent tail ([trailingUs], -1 = unknown).
 */
internal fun MusicService.djMixOnRetire(fp: Player, trailingUs: Long): Long {
    djMixCollect(fp)
    djMixCollect(player)
    val id = fp.currentMediaItem?.mediaId
    val f = id?.let { djMix.facts[it] }?.takeIf { TailSilenceHintStore.durationMatches(it.durationMs, fp.duration) }
    // Row 1475: a near-zero reading left by one of this engine's speed changes says nothing about the song's end.
    val speedDrained = id != null && djMix.speedChanged.remove(fp) == id
    val trailing = if (DjMixPlanning.drainedTrailing(speedDrained, trailingUs, f?.relTailMs ?: -1L)) -1L else trailingUs
    if (!djMixActive() || f == null || id == null) return trailing
    // Row 1476: the tail already learned for this song (on this duration), so a shorter measure never replaces it.
    val storedHintMs = tailSilenceHintMs[id]
        ?.takeIf { TailSilenceHintStore.durationMatches(tailSilenceHintDurationMs[id], fp.duration) } ?: 0L
    return DjMixPlanning.anchoredTailUs(trailing, f.relTailMs, storedHintMs)
}

/**
 * Row 1471 — from [performCrossfadeSwap], once per natural crossfade: what this blend does, and one log line with it
 * (ids and numbers only). Punto 2, the bass swap, runs in the fade loop whenever the DJ filters do ([djOn]); punto 3
 * (row 1472) trims a louder incoming song to the outgoing one's level while nothing else levels them; punto 5 (row 1473)
 * puts an echo on an outgoing song that ends abruptly.
 */
internal fun MusicService.djMixOnFadeStart(djOn: Boolean): DjFadePlan {
    if (!djOn) {
        djMixStartTempo(null, null) // row 1474: a stretch prepared before the switch went off is undone
        return DjFadePlan()
    }
    val outId = fadingPlayer?.currentMediaItem?.mediaId
    val inId = player.currentMediaItem?.mediaId
    val leadMs = djMixLeadLeftMs(outId, inId) // row 2405
    val (trimDb, dropDb) = djMixLevels(outId, inId)
    // Row 1473 (punto 5): a song measured to end abruptly leaves on an echo instead of just stopping.
    val outFacts = outId?.let { djMix.facts[it] }
    val hard = outFacts != null && outFacts.hard == 1 &&
        TailSilenceHintStore.durationMatches(outFacts.durationMs, fadingPlayer?.duration ?: 0L)
    // Rows 1587/1588: this transition's outgoing style, by the two songs' genres and what the last ones used (an abrupt
    // ending always leaves on an echo); a loop roll only where the outgoing beat grid places one inside the fade.
    val outCls = djMixGenreOf(outId)
    val inCls = djMixGenreOf(inId)
    val rollMs = djMixLoopRollStartMs(outFacts, crossfadeDurationOf(fadingPlayer).toLong(), leadMs)
    // Owner 2026-12-21: how the two beats meet — matched only as djMixStartTempo will run it: the plan of this pair, arrived on
    // time, and the incoming player really at the planned tempo (a preload made before the plan, or refused by it, is not).
    val outBpm = DjMixPlanning.steadyTempo(outFacts?.bpmZ, outFacts?.bpmA).toFloat() // row 2101
    // Row 2405: prepared to play unheard first, and there is no time for that: it is heard from where it was to be.
    val heardFrom = djMix.lead?.takeIf { it.outId == outId && it.inId == inId && leadMs == 0L }?.heardMs
    val onBeat = heardFrom == null && djMix.beatPlan?.let { plan ->
        plan.outId == outId && plan.inId == inId &&
            (plan.ratio == 1.0 || djMix.tempoOwned?.let { player.playbackParameters == it } == true)
    } == true && djMix.swapVia == "preloaded"
    val cued = !onBeat && djMixCue((heardFrom ?: player.currentPosition).toDouble()) // row 2396
    if (!cued && heardFrom != null) internalSeek { player.seekTo(heardFrom) } // row 1180: not a user seek
    djMixTraceBeats(matched = onBeat || cued)
    val pair = DjPairFit.of(
        beatMatched = onBeat || cued,
        bpmOut = outFacts?.bpmZ, // row 2101 review: the near readings only (a fallback reading made almost every pair a clash)
        bpmIn = inId?.let { djMix.facts[it] }?.bpmA,
    )
    val apart = DjPairFit.apart(pair) // row 2338
    val style = djMix.styles.next(
        eligible = djMixPlayable(DjGenreTable.withEffect(DjGenreTable.eligible(outCls, inCls))), // rows 2231, 2312
        hardEnding = hard,
        manual = false,
        nowMs = android.os.SystemClock.elapsedRealtime(),
        loopRollPossible = rollMs >= 0.0,
        energetic = outCls == DjGenreTable.GenreClass.ENERGETIC,
        pair = pair,
        fadeMs = crossfadeDurationOf(fadingPlayer).toLong(), // row 2312
        apart = apart,
        pro = crossfadeDjProHint, // row 2418
    )
    val flavor = djMix.styles.flavorFor(style, bpm = outBpm, fadeOutMs = crossfadeDurationOf(fadingPlayer).toLong()) // row 2100
    djMixSaveStyles()
    val (kind, echoes) = djMixKind(outId, inId) // row 2394
    val echoMs = if (style.echo) DjMixPlanning.echoDelayMs(bpm = outBpm, beats = flavor.echoBeats) else 0 // row 1474: on its tempo
    traceCrossfade(
        "dj-mix",
        "in=$inId bassSwap=1 trimDb=$trimDb dropDb=$dropDb echoOut=${if (hard) 1 else 0} echoMs=$echoMs style=${style.log} fam=${outCls.log}+${inCls.log} pair=${pair.log} apart=${if (apart) 1 else 0} kind=${kind.log} " +
            "flavor=${iad1tya.echo.music.playback.audio.DjFlavor.ALL.indexOf(flavor)}",
        id = outId ?: "?",
    )
    val pro = djMixProHandover(outId, inId, leadMs) // row 2370
    djMixStartTempo(outId, inId, leadMs) // row 1474
    val roll = style == iad1tya.echo.music.playback.audio.DjOutStyle.LOOP_ROLL
    return DjFadePlan(
        incomingTrimDb = trimDb,
        outgoingDropDb = dropDb,
        echoDelayMs = echoMs,
        style = style,
        rollStartMs = if (roll) rollMs else -1.0,
        rollBeatMs = if (roll) 60_000.0 / (outFacts?.bpmZ ?: 120.0) else 0.0,
        beatMs = if (outBpm > 0f) 60_000.0 / outBpm else 0.0, // row 2312
        beatMediaMs = djMixBeatMediaMs(outFacts),
        tapeMs = DjMixPlanning.echoDelayMs(bpm = outBpm, beats = flavor.echoBeats).toDouble(), // row 2317
        inBeatMs = djMixIntroBeatMs(inId),
        apart = apart,
        gentle = djMixGentle(outCls, inCls), // row 2398
        live = pro?.let { plan -> // row 2391
            // On its beat; or, when the mix could not start in time, together with the new song.
            val late = (fadingPlayer?.currentPosition ?: 0L) + leadMs - plan.startMs
            DjProMix(plan.live.copy(apart = apart || !echoes && djMixOneDrum(outId, inId), kind = kind, gentle = djMixGentle(outCls, inCls), echoes = echoes).withRoom(plan.fadeMs), plan.startMs + if (kotlin.math.abs(late) > DjBeatPlanning.LAG_MAX_MS + 50.0) late else 0.0, if (cued) player.currentPosition + leadMs * djMixInSpeed().toDouble() else plan.inStartMs, djMixBeatOf(outId, inId, outBpm))
        },
        flavor = flavor,
        leadMs = leadMs,
    )
}

/** Row 2403: what the log the user shares says of a mix as it starts: the beat heard in each song, and how they meet or why they do not. */
private fun MusicService.djMixTraceBeats(matched: Boolean) {
    val outP = fadingPlayer
    val outId = outP?.currentMediaItem?.mediaId ?: return
    val inId = player.currentMediaItem?.mediaId ?: return
    fun pulse(p: Player, id: String) = djMixPulseAt(id, p.duration.takeIf { it != C.TIME_UNSET } ?: 0L, p.currentPosition.toDouble())
    val out = pulse(outP, outId)
    val inc = pulse(player, inId)
    fun say(p: Player, id: String, pulse: DjBeatPlanning.Pulse?): String {
        val here = djMix.heard[id]?.takeIf { it.near(p.currentPosition.toDouble()) }
        val ear = here?.trained ?: djMix.facts[id].let { it?.earA == 1 || it?.earZ == 1 }
        return "bpm:${fmt(pulse?.let { 60_000.0 / it.beatMs } ?: 0.0)},one:${if (pulse?.bar == true) 1 else 0},heard:${if (here != null) 1 else 0},trained:${if (ear) 1 else 0},atMs:${p.currentPosition}"
    }
    val plan = djMix.beatPlan?.takeIf { matched && it.outId == outId && it.inId == inId }
    val why = when {
        matched -> "matched"
        !djMixActive() || inListenRoom || _videoMode.value -> "not-here"
        !DjMixPlanning.stretchAllowedFormat(djMix.facts[inId]?.hiResA ?: -1, float32ProcessingOn) -> "format"
        !djBeatAllowed() -> "hot-or-saving"
        out == null -> "no-beat-old"
        inc == null -> "no-beat-new"
        DjBeatPlanning.stretchRatio(60_000.0 / out.beatMs, 60_000.0 / inc.beatMs, djMixBothMove(outId)) == null -> "too-far"
        else -> "no-time-or-own-speed"
    }
    traceCrossfade("dj-beats", "in=$inId old=${say(outP, outId, out)} new=${say(player, inId, inc)} speed=${fmt(plan?.ratio ?: 1.0, 4)} both=${if (plan?.ride == true) 1 else 0} why=$why", id = outId)
}

/** Row 1472: how much quieter a louder new song comes in. Row 2422: and how far down a louder old one goes to meet it. */
private fun MusicService.djMixLevels(outId: String?, inId: String?): Pair<Float, Float> {
    val unknown = iad1tya.echo.music.eq.audio.DEFAULT_UNKNOWN_LOUDNESS_DB
    fun level(id: String?): Double = id?.let { evenLevelDb(loudnessHintCache[it] ?: unknown) } ?: 0.0 // row 2424: counted once
    fun heard(id: String?): Double? = id?.let { loudnessHintCache[it] }?.let { if (it == unknown) it else it + level(id) }
    val out = heard(outId)
    val inc = heard(inId)
    val louder = djMixLouderDb(outId, inId)?.let { it + level(inId) - level(outId) }
    fun trim(from: Double?, to: Double?, by: Double?) = DjMixPlanning.incomingTrimDb(from, to, levelled = safeVolumeEnabledHint, unknownDb = iad1tya.echo.music.eq.audio.DEFAULT_UNKNOWN_LOUDNESS_DB, louderDb = by)
    return trim(out, inc, louder) to trim(inc, out, louder?.let { -it })
}

/** Row 2394: whether one of the two songs is soft music, as far as is known. */
private fun djMixGentle(vararg classes: DjGenreTable.GenreClass): Boolean = classes.any { it == DjGenreTable.GenreClass.SOFT || it == DjGenreTable.GenreClass.UNKNOWN }

/**
 * Row 2312: [styles] without those the outgoing song cannot play now: the spin needs two channels, the loop roll the stream's
 * clock, and a song that already started falling (its new one was late) has no room left for an effect with a moment of its own.
 */
private fun MusicService.djMixPlayable(styles: Set<DjOutStyle>, fadeMs: Float = crossfadeDurationOf(fadingPlayer)): Set<DjOutStyle> {
    val filter = fadingPlayer?.let { playerDjFilters[it] }
    val out = mutableSetOf<DjOutStyle>()
    if (filter?.stereo != true) out += setOf(DjOutStyle.PAN, DjOutStyle.CURTAIN, DjOutStyle.WAVE) // row 2360: they work with the sides
    if (filter?.knowsStreamTime != true) out += DjOutStyle.LOOP_ROLL
    if (crossfadeDjProHint) out += DjGenreTable.CHOSEN - DjGenreTable.CHOSEN_PRO // row 2398: it plays them in its own way
    // Row 2317: their volumes need the leaving song nearly whole ([DjFadePlan.shape]).
    val left = fadingPlayer?.let { p -> p.duration.takeIf { it != C.TIME_UNSET }?.let { it - p.currentPosition } }
    if (left != null && left < DjMixShape.MIN_OVERLAP * fadeMs) out += DjTail.STYLES
    // A song that is already silent leaves nothing to hear: the new one must not wait behind an effect.
    if (fadingPlayer?.let { playerSilenceProcessors[it] }?.isCurrentlySilent() == true) out += styles - DjOutStyle.LOW_PASS
    if (earlyOutHandover) out += DjOutFx.STYLES + DjOutStyle.TAPE_STOP + DjOutStyle.LOOP_ROLL
    return (styles - out).ifEmpty { styles }
}

/** Row 2312: how fast the outgoing song is played (read only: its effects are timed in what is heard). */
internal fun MusicService.djMixOutSpeed(): Float = fadingPlayer?.playbackParameters?.speed?.takeIf { it > 0f } ?: 1f

/** Row 2397: whether the speed of the old song can be changed too: not on a float route, where it would lose it (row 1479), nor if it began on one (row 2406). */
internal fun MusicService.djMixBothMove(outId: String): Boolean = djMix.facts[outId]?.hiResA == 0 &&
    listOfNotNull(player, fadingPlayer).none { it.currentMediaItem?.mediaId == outId && playerDjFilters[it]?.onFloat == true }

/** Row 2317: and the incoming one (read only). */
internal fun MusicService.djMixInSpeed(): Float = player.playbackParameters.speed.takeIf { it > 0f } ?: 1f

/** Row 2312: one beat of the outgoing song in its media ms, on the grid measured at its end; NaN when it has none. */
private fun MusicService.djMixBeatMediaMs(f: DjTrackFactsStore.Facts?): Double {
    val dur = fadingPlayer?.duration?.takeIf { it != C.TIME_UNSET } ?: return Double.NaN
    if (f == null || f.bpmZ <= 0.0 || f.beatZ < 0L || !TailSilenceHintStore.durationMatches(f.durationMs, dur)) return Double.NaN
    return (dur - f.beatZ).toDouble()
}

/**
 * Row 1502 — from [performCrossfadeSwap], once per manual change (ManualCrossfadeEngine.kt), when its held old song is
 * released (the new song sounds, or the 30 s cap): what [djMixOnFadeStart] does for a natural crossfade, made only now
 * because at the swap both players still hold the old song (the incoming id, the trim and the echo were the old song's
 * against itself). Punto 3: the same trim, now between the two songs really in the blend. Punto 5: the echo only when
 * the fade reaches the old song's end ([tailReached]); a song left mid-song just fades. Punto 4 (row 2338): [matched] when
 * [djMixManualCue] put the new song on the old one's beat right before this.
 */
internal fun MusicService.djMixManualFadePlan(djOn: Boolean, tailReached: Boolean, matched: Boolean = false, fadeMs: Long = manualCrossfadeMs.toLong()): DjFadePlan {
    if (!djOn) return DjFadePlan()
    val outId = fadingPlayer?.currentMediaItem?.mediaId
    val inId = player.currentMediaItem?.mediaId
    val (trimDb, dropDb) = djMixLevels(outId, inId)
    val outFacts = outId?.let { djMix.facts[it] }
    val hard = tailReached && outFacts != null && outFacts.hard == 1 &&
        TailSilenceHintStore.durationMatches(outFacts.durationMs, fadingPlayer?.duration ?: 0L)
    // Rows 1587/1588: the same picker as a natural crossfade (rapid skipping plays no turntable stop; no loop roll, a
    // manual change is rarely on the outgoing grid's last beats); the echo of an abrupt ending only when the fade reaches it.
    val outCls = djMixGenreOf(outId)
    val inCls = djMixGenreOf(inId)
    djMixTraceBeats(matched)
    // Owner 2026-12-21: without a match two steady tempos clash.
    val outBpm = DjMixPlanning.steadyTempo(outFacts?.bpmZ, outFacts?.bpmA).toFloat() // row 2101
    val pair = DjPairFit.of(beatMatched = matched,
        bpmOut = outFacts?.bpmZ, // row 2101 review: the near readings only (a fallback reading made almost every pair a clash)
        bpmIn = inId?.let { djMix.facts[it] }?.bpmA,
    )
    val apart = DjPairFit.apart(pair) // row 2338
    val style = djMix.styles.next(
        eligible = djMixPlayable(DjGenreTable.withEffect(DjGenreTable.eligible(outCls, inCls)), manualCrossfadeMs), // rows 2231, 2312
        hardEnding = hard,
        manual = true,
        nowMs = android.os.SystemClock.elapsedRealtime(),
        loopRollPossible = false,
        energetic = outCls == DjGenreTable.GenreClass.ENERGETIC,
        pair = pair,
        fadeMs = manualCrossfadeMs.toLong(), // rows 2312, 2317
        apart = apart,
        pro = crossfadeDjProHint, // row 2418
    )
    val flavor = djMix.styles.flavorFor(style, bpm = outBpm, fadeOutMs = manualCrossfadeMs.toLong()) // row 2100
    djMixSaveStyles()
    val (kind, echoes) = djMixKind(outId, inId, manual = true) // row 2394
    val echoMs = if (style.echo) DjMixPlanning.echoDelayMs(bpm = outBpm, beats = flavor.echoBeats) else 0
    traceCrossfade(
        "manual-dj-mix",
        "in=$inId bassSwap=1 trimDb=$trimDb dropDb=$dropDb echoOut=${if (hard) 1 else 0} echoMs=$echoMs tail=${if (tailReached) 1 else 0} " +
            "style=${style.log} fam=${outCls.log}+${inCls.log} pair=${pair.log} apart=${if (apart) 1 else 0} kind=${kind.log} flavor=${iad1tya.echo.music.playback.audio.DjFlavor.ALL.indexOf(flavor)}",
        id = outId ?: "?",
    )
    return DjFadePlan(
        incomingTrimDb = trimDb, outgoingDropDb = dropDb, echoDelayMs = echoMs,
        beatMs = if (outBpm > 0f) 60_000.0 / outBpm else 0.0, // row 2312
        tapeMs = DjMixPlanning.echoDelayMs(bpm = outBpm, beats = flavor.echoBeats).toDouble(), // row 2317
        inBeatMs = djMixIntroBeatMs(inId),
        apart = apart,
        gentle = djMixGentle(outCls, inCls), // row 2398
        live = if (inId != null && djMix.manualPro == inId) DjProMix( // rows 2371, 2391
            DjProPlanning.manual(fadeMs.toDouble()).copy(apart = apart || !echoes && djMixOneDrum(outId, inId), kind = kind, gentle = djMixGentle(outCls, inCls), echoes = echoes).withRoom(fadeMs.toDouble()),
            (fadingPlayer?.currentPosition ?: 0L).toDouble(), player.currentPosition.toDouble(), djMixBeatOf(outId, inId, outBpm),
        ) else null,
        style = style, flavor = flavor)
}

/**
 * Row 2338 — as a mix starts (row 2396: any that was not matched when it was planned; [djMixManualCue] for a change by hand): the new
 * song, still silent, moved on from [inAt] to where its beat falls on the old one's (up to a bar of its start is given up; nobody waits),
 * at the old one's tempo. False when their beats are not known there or cannot meet, or anything of row 1474 keeps the tempo as it is:
 * nothing is touched then.
 */
internal fun MusicService.djMixCue(inAt: Double): Boolean {
    val outP = fadingPlayer ?: return false
    val inP = player
    if (!djMixActive() || inListenRoom || _videoMode.value || !inP.isPlaying || !outP.isPlaying) return false
    if (outP.playbackParameters != PlaybackParameters.DEFAULT || inP.playbackParameters.let { it != PlaybackParameters.DEFAULT && it != djMix.tempoOwned }) return false
    val outId = outP.currentMediaItem?.mediaId ?: return false
    val inId = inP.currentMediaItem?.mediaId ?: return false
    if (!DjMixPlanning.stretchAllowedFormat(djMix.facts[inId]?.hiResA ?: -1, float32ProcessingOn) || !djBeatAllowed()) return false
    val outAt = outP.currentPosition.toDouble()
    val outBeat = djMixPulseAt(outId, outP.duration.takeIf { it != C.TIME_UNSET } ?: 0L, outAt) ?: return false
    val inBeat = djMixPulseAt(inId, inP.duration.takeIf { it != C.TIME_UNSET } ?: 0L, inAt) ?: return false
    val both = djMixBothMove(outId)
    val ratio = DjBeatPlanning.stretchRatio(60_000.0 / outBeat.beatMs, 60_000.0 / inBeat.beatMs, both) ?: return false
    val pro = djMix.preparedPro?.let { it.outId == outId && it.inId == inId } == true
    val (out, inc) = if (pro || djMix.manualPro == inId) DjBeatPlanning.onDrums(outBeat, inBeat, ratio, djMixByHalves(outId, inId)) else outBeat to inBeat // row 2425
    val lag = djMix.cueLagMs // how long it takes to sound again from there
    val skip = DjBeatPlanning.skipToBeatMs(out, outAt + lag, inc, inAt, ratio, mostMs = (inP.totalBufferedDuration - 1_000L).toDouble())
    djMix.beatPlan = BeatPlan(
        outId = outId, inId = inId, ratio = ratio, bpmOut = 60_000.0 / out.beatMs, bpmIn = 60_000.0 / inc.beatMs,
        outAnchorMs = out.anchorMs, outBeatMs = out.beatMs, inStartMs = (inAt + skip).roundToLong(),
        inAnchorMs = inc.anchorMs, inBeatMediaMs = inc.beatMs, alignPeriodMs = if (pro) 4 * out.beatMs else out.beatMs, shiftMs = 0L, manual = true, pro = pro,
        ride = both && DjBeatPlanning.rides(ratio),
    )
    val params = PlaybackParameters(ratio.toFloat(), 1f)
    if (inP.playbackParameters != params) {
        djMix.speedChanged[inP] = inId // row 1475
        inP.playbackParameters = params
    }
    djMix.tempoOwned = params.takeIf { it != PlaybackParameters.DEFAULT }
    internalSeek { inP.seekTo((inAt + skip).roundToLong()) } // row 1180: not a user seek
    djMix.swapVia = "preloaded" // on the beat, as a natural one that was ready on time
    return true
}

/** From the release of a held change: on the beat when it can be, or else from where the new song was let in. */
internal fun MusicService.djMixManualCue(djOn: Boolean): Boolean {
    val inP = player
    val heard = djMix.hearing?.takeIf { it.incoming === inP && it.inId == inP.currentMediaItem?.mediaId }
    djMixStopHearing()
    // Not when the user has moved along it meanwhile.
    val played = heard?.let { android.os.SystemClock.elapsedRealtime() - it.sinceMs } ?: 0L
    val from = heard?.atMs?.takeIf { inP.currentPosition - it in -100L..played + 500L } ?: inP.currentPosition
    if (djOn && djMixCue(from.toDouble())) {
        djMixStartTempo(fadingPlayer?.currentMediaItem?.mediaId, inP.currentMediaItem?.mediaId)
        return true
    }
    if (fadingPlayer?.isPlaying == true && inP.currentPosition - from > HEAR_BACK_MS) internalSeek { inP.seekTo(from) } // row 1180: not a user seek
    return false
}

/**
 * From [revertManualCrossfade]: the old song of a change by hand stays after all. What was looked for and the tempo of the new one are
 * given up, and [back] goes back to its own speed little by little, as any song that stays (row 2397).
 */
internal fun MusicService.djMixComeBack(back: Player) {
    djMixStopHearing()
    val ridden = djMix.ridden?.takeIf { it.first === back && it.second == back.playbackParameters }?.second
    djMix.ridden = null
    val theirs = djMix.tempoOwned == null || djMix.tempoOwned != fadingPlayer?.playbackParameters
    if (ridden == null && theirs) return
    djMix.tempoJob?.cancel()
    djMix.tempoOwned = ridden?.takeIf { it != PlaybackParameters.DEFAULT }
    if (djMix.tempoOwned == null) return
    val id = back.currentMediaItem?.mediaId ?: return
    djMix.tempoJob = scope.launch {
        while (player === back && back.playbackParameters == djMix.tempoOwned) {
            delay(DjBeatPlanning.EASE_STEP_MS)
            if (player !== back || back.playbackParameters != djMix.tempoOwned) break
            val same = back.currentMediaItem?.mediaId == id
            val next = if (same) DjBeatPlanning.easeStep(back.playbackParameters.speed) else 1f
            back.currentMediaItem?.mediaId?.let { djMix.speedChanged[back] = it } // row 1475
            val params = PlaybackParameters(next, 1f)
            djMix.tempoOwned = params.takeIf { it != PlaybackParameters.DEFAULT }
            back.playbackParameters = params
            if (next == 1f) {
                if (!isCrossfading) runCatching { scheduleCrossfade() } // row 1477
                break
            }
        }
    }
}

/** Row 2317: the beat [id] starts with, in its own ms, or 0. */
private fun MusicService.djMixIntroBeatMs(id: String?): Double =
    id?.let { djMix.facts[it] }?.bpmA?.takeIf { it > 0.0 }?.let { 60_000.0 / it } ?: 0.0

/**
 * Row 2318 — from [scheduleCrossfade]: how long the mix out of the song that plays lasts, by the song that comes next. Kept until
 * the next plan, so the fade that starts is the one that was waited for.
 */
internal fun MusicService.djMixPlanLength() {
    if (!djMixActive()) return
    val p = player
    val outId = p.currentMediaItem?.mediaId ?: return
    val index = CrossfadePlanning.crossfadeTargetIndex(
        p.repeatMode == Player.REPEAT_MODE_ONE,
        p.currentMediaItemIndex,
        p.nextMediaItemIndex,
    )
    val next = if (index == C.INDEX_UNSET || index >= p.mediaItemCount) null else p.getMediaItemAt(index)
    val inId = next?.mediaId
    djMix.lengths[outId] = DjMixPlanning.mixMs(
        crossfadeSettingMs, p.duration,
        inBpm = inId?.let { djMix.facts[it] }?.bpmA ?: 0.0,
        outBpm = djMix.facts[outId]?.bpmZ ?: 0.0,
        nextMs = (next?.metadata?.duration ?: 0).coerceAtLeast(0) * 1_000L,
    )
}

/**
 * Row 1474 (punto 4) — from [scheduleCrossfade]: the trigger delay, moved by at most half a bar (or half a beat) so the
 * incoming song's first downbeat lands on one of the outgoing song's, when both songs' tempos and grids are known, the
 * stretch is within ±8 % and nothing else owns the tempo (the user's own tempo/pitch, a Listen Together room, «Modo
 * Fidelidad»), and the phone is not saving battery or hot (Sonic costs CPU). Otherwise [delayMs] as it was and no plan.
 */
internal fun MusicService.djMixAlignedDelayMs(delayMs: Long): Long {
    // Owner 2026-12-21: the room scheduleCrossfade gave for a phrase start, for this call only (the recheck path gives none).
    val phraseRoomMs = djMix.phraseRoomMs
    djMix.phraseRoomMs = 0L
    if (isCrossfading) return delayMs // the plan of the blend under way stays; the next one is made after it
    djMix.beatPlan = null
    djMix.pro?.let { return djMixProDelayMs(it) } // row 2370
    if (!djMixActive() || delayMs < MIN_ALIGN_DELAY_MS) return delayMs
    val p = player
    if (p.playbackParameters != PlaybackParameters.DEFAULT || inListenRoom) return delayMs
    val outId = p.currentMediaItem?.mediaId ?: return delayMs
    val index = CrossfadePlanning.crossfadeTargetIndex(
        p.repeatMode == Player.REPEAT_MODE_ONE,
        p.currentMediaItemIndex,
        p.nextMediaItemIndex,
    )
    if (index == C.INDEX_UNSET || index >= p.mediaItemCount) return delayMs
    val inId = p.getMediaItemAt(index).mediaId
    val out = djMix.facts[outId] ?: return delayMs
    val inc = djMix.facts[inId] ?: return delayMs
    if (out.bpmZ <= 0.0 || out.beatZ < 0L || inc.bpmA <= 0.0 || inc.beatA < 0L) return delayMs
    val dur = p.duration
    if (dur == C.TIME_UNSET || !TailSilenceHintStore.durationMatches(out.durationMs, dur)) return delayMs
    val both = djMixBothMove(outId)
    val ratio = DjBeatPlanning.stretchRatio(out.bpmZ, inc.bpmA, both) ?: return delayMs
    if (!DjMixPlanning.stretchAllowedFormat(inc.hiResA, float32ProcessingOn)) return delayMs // row 1479
    if (!djBeatAllowed()) return delayMs
    val outBeat = 60_000.0 / out.bpmZ
    val inBeatMedia = 60_000.0 / inc.bpmA
    val sameOctave = abs(out.bpmZ / (inc.bpmA * ratio) - 1.0) < 0.01
    val bars = sameOctave && out.barZ == 1 && inc.barA == 1
    val align = if (bars) 4 * outBeat else minOf(outBeat, inBeatMedia / ratio)
    val inStart = djMixLeadSkipMs(inId, p.getMediaItemAt(index).metadata?.duration) // row 1480
    val t0 = (p.currentPosition + delayMs).toDouble()
    val outAnchor = (dur - out.beatZ).toDouble()
    var shift = DjBeatPlanning.triggerShiftMs(
        t0Ms = t0,
        outAnchorMs = outAnchor,
        alignPeriodMs = align,
        inStartMs = inStart.toDouble(),
        inAnchorMs = inc.beatA.toDouble(),
        inPeriodMs = if (bars) 4 * inBeatMedia else inBeatMedia,
        ratio = ratio,
    )
    if (delayMs + shift < 0.0) shift += align
    if (t0 + shift > dur - MIN_ALIGN_DELAY_MS) return delayMs
    // Row 2393: a beat that moves is only known where it was measured, over about a mix.
    if (out.bentZ == 1 && t0 + shift !in outAnchor - 1.5 * DjBeatPlanning.NEAR_BENT_MS..outAnchor) return delayMs
    // Owner 2026-12-21 («Pareja + frases»): on a phrase start when both bars are known and it is at most half a phrase earlier.
    // Phrases are counted from the song's last downbeat at or before its measured music end (the grid's own last point can
    // fall in a silent or quiet tail); without that end, or for a song known to be soft (row 1586: its farewell stays whole),
    // the bar alone.
    val phraseAnchor = if (!bars || out.relTailMs < 0L || djMixGenreOf(outId) == DjGenreTable.GenreClass.SOFT) -1.0
    else DjBeatPlanning.lastGridPointAtOrBefore(outAnchor, 4 * outBeat, (dur - out.relTailMs).toDouble())
    val phraseEarly = if (phraseAnchor < 0.0) 0L else DjBeatPlanning.phraseEarlyMs(
        t0Ms = t0,
        outAnchorMs = phraseAnchor,
        barMs = 4 * outBeat,
        inStartMs = inStart.toDouble(),
        inAnchorMs = inc.beatA.toDouble(),
        inBarMediaMs = 4 * inBeatMedia,
        ratio = ratio,
        shiftMs = shift,
        roomMs = phraseRoomMs,
    ).takeIf { delayMs + shift - it >= MIN_ALIGN_DELAY_MS } ?: 0L
    shift -= phraseEarly
    // Row 2405: also with the time it plays unheard, the start must be ahead of now.
    val leadMs = djMixLeadFor(outId, inId, fits = delayMs + shift - DjBeatPlanning.LEAD_MS >= MIN_ALIGN_DELAY_MS)
    val shiftMs = (shift - djMix.startLagMs).roundToLong() // row 2338: the new song sounds this much after its trigger
    djMix.beatPlan = BeatPlan(
        outId = outId,
        inId = inId,
        ratio = ratio,
        bpmOut = out.bpmZ,
        bpmIn = inc.bpmA,
        outAnchorMs = outAnchor,
        outBeatMs = outBeat,
        inStartMs = inStart + djMixSoftStartMs(outId, inId), // row 2363: whole bars, so the beats stay as aligned
        inAnchorMs = inc.beatA.toDouble(),
        inBeatMediaMs = inBeatMedia,
        alignPeriodMs = align,
        shiftMs = shiftMs,
        phraseEarlyMs = phraseEarly,
        ride = both && DjBeatPlanning.rides(ratio),
        leadMs = leadMs,
        outStartMs = t0 + shift,
    )
    return (delayMs + shiftMs - leadMs).coerceAtLeast(0L)
}

/** Row 2397: how often the tempo of a mix is looked at, and how far off the beat is pulled in at once. */
private const val RIDE_CHECK_MS = 120L
private const val RIDE_PULL_MS = 230.0

/** Row 1474: closer than this to the fade (or to the song's end) the trigger is not moved. */
private const val MIN_ALIGN_DELAY_MS = 2_000L

/**
 * Row 1482: [params] as the USER's playback parameters — a stretch this engine set (and has not eased back yet) reads
 * as 1.0. For every path that remembers or shows the user's tempo: the Tempo dialog, Listen Together's tempo before a
 * room, «Modo Fidelidad»'s saved tempo.
 */
fun MusicService.djUserPlaybackParameters(params: PlaybackParameters): PlaybackParameters {
    val owned = djMix.tempoOwned
    return if (owned != null && params == owned) PlaybackParameters.DEFAULT else params
}

/**
 * Row 1474 — from [prepareSecondaryPlayer], before the incoming player is prepared (so media3 routes it through its
 * int16 chain, where Sonic stretches without touching the pitch): the planned stretch for [incomingId] started at
 * [startMs], else the user's own playback parameters [user] — never a stretch this engine set and has not eased back
 * yet, which is not the user's.
 */
internal fun MusicService.djMixIncomingParameters(incomingId: String?, startMs: Long, user: PlaybackParameters): PlaybackParameters {
    val base = djUserPlaybackParameters(user)
    val plan = djMix.beatPlan ?: return base
    if (plan.inId != incomingId || (djMix.lead?.startMs ?: plan.inStartMs) != startMs || base != PlaybackParameters.DEFAULT || plan.ratio == 1.0) return base
    if (!djMixActive() || inListenRoom || float32ProcessingOn) return base // row 1479
    val stretched = PlaybackParameters(plan.ratio.toFloat(), 1f)
    djMix.tempoOwned = stretched
    return stretched
}

/**
 * Row 1474 — from [djMixOnFadeStart]: the planned blend's phase check (one small, short tempo nudge if the incoming
 * beat is a little off), then, once the outgoing song is quiet or gone, the incoming song's tempo back to 1.0 in steps of at most 2 %.
 * Stops (and gives the song back its 1.0 at once) on a song change; stops without touching anything once the tempo is
 * no longer the one it set (the user's dialog, Listen Together, «Modo Fidelidad»). Never inside the fade loop.
 */
private fun MusicService.djMixStartTempo(outId: String?, inId: String?, leadMs: Long = 0L) {
    djMix.tempoJob?.cancel()
    djMix.tempoJob = null
    djMix.ride = 1.0
    djMix.mixShare = 0f
    val inP = player
    val outP = fadingPlayer
    // Row 1487: the outgoing volume at the fade's start (it already carries the in-app volume and a sleep-timer fade),
    // so "no longer heard" below is relative to it, not an absolute 0.1.
    val outStartVolume = outP?.volume ?: 1f
    val plan = djMix.beatPlan?.takeIf { it.outId == outId && it.inId == inId }
    val owned = djMix.tempoOwned
    val stretched = owned != null && inP.playbackParameters == owned
    // Row 1481: an incoming player that was late (built late, waited for) did not start on the planned beat.
    val onTime = djMix.swapVia == "preloaded"
    djMix.swapVia = null
    if (plan == null || !onTime || (!stretched && plan.ratio != 1.0) || outP == null) {
        if (stretched) {
            inP.currentMediaItem?.mediaId?.let { djMix.speedChanged[inP] = it } // row 1475: this drains too
            djMix.tempoOwned = null
            inP.playbackParameters = PlaybackParameters.DEFAULT
        }
        return
    }
    traceCrossfade(
        "dj-beat",
        "in=$inId bpmOut=${fmt(plan.bpmOut)} bpmIn=${fmt(plan.bpmIn)} stretch=${fmt(plan.ratio, 4)} shiftMs=${plan.shiftMs} phraseEarlyMs=${plan.phraseEarlyMs}",
        id = outId ?: "?",
    )
    fun owns(): Boolean {
        val o = djMix.tempoOwned
        return inP.currentMediaItem?.mediaId == plan.inId &&
            (if (o == null) inP.playbackParameters == PlaybackParameters.DEFAULT else inP.playbackParameters == o)
    }
    fun set(factor: Double) {
        djMix.speedChanged[inP] = plan.inId // row 1475
        val speed = factor * djMix.ride
        // Row 2397: at the end of its way it is the song's own.
        val params = PlaybackParameters(if (abs(speed - 1.0) < 1e-4) 1f else speed.toFloat(), 1f)
        djMix.tempoOwned = if (params == PlaybackParameters.DEFAULT) null else params
        inP.playbackParameters = params
    }
    val songChange = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            val o = djMix.tempoOwned ?: return
            if (inP.playbackParameters == o) {
                mediaItem?.mediaId?.let { djMix.speedChanged[inP] = it } // row 1475: the new song's chain drains
                djMix.tempoOwned = null
                inP.playbackParameters = PlaybackParameters.DEFAULT
            }
        }
    }
    inP.addListener(songChange)
    djMix.tempoJob = scope.launch {
        try {
            delay(if (leadMs > 0L) DjBeatPlanning.LEAD_CHECK_MS else DjBeatPlanning.PHASE_CHECK_MS) // row 2405
            var waits = 0
            while (!inP.isPlaying && waits++ < 20) delay(150L) // row 2396: it may have to load where it goes back to
            var errMs = Double.NaN
            var firstMs = Double.NaN // row 2405
            var aligned = 0
            var checks = 0
            fun mixing() = owns() && inP === player && fadingPlayer === outP && inP.isPlaying && outP.isPlaying
            var nudged = 1.0
            val ride = if (!plan.ride) null else launch { // row 2397
                while (owns() && inP === player && fadingPlayer === outP) {
                    val speed = DjBeatPlanning.rideSpeed(plan.ratio, djMix.mixShare.toDouble(), djMix.mixChangeAt.toDouble())
                    if (abs(speed - djMix.ride) > 1e-6) {
                        djMix.ride = speed
                        djMix.speedChanged[outP] = plan.outId // row 1475
                        val params = PlaybackParameters(speed.toFloat(), 1f)
                        djMix.ridden = outP to params
                        outP.playbackParameters = params
                        set(plan.ratio * nudged)
                    }
                    delay(RIDE_CHECK_MS)
                }
            }
            val mostChecks = if (plan.ride) 2 * DjBeatPlanning.PHASE_CHECKS else DjBeatPlanning.PHASE_CHECKS
            while (checks < mostChecks && mixing()) {
                val readings = List(DjBeatPlanning.PHASE_READINGS) { n -> // row 2345 (was a single one)
                    if (n > 0) delay(DjBeatPlanning.PHASE_READING_GAP_MS)
                    DjBeatPlanning.phaseErrorMs(
                        outPosMs = outP.currentPosition.toDouble(),
                        outAnchorMs = plan.outAnchorMs,
                        outBeatMs = plan.outBeatMs,
                        inPosMs = inP.currentPosition.toDouble(),
                        inAnchorMs = plan.inAnchorMs,
                        inBeatMediaMs = plan.inBeatMediaMs,
                        ratio = plan.ratio,
                    )
                }
                if (!mixing()) break
                errMs = readings.sorted()[DjBeatPlanning.PHASE_READINGS / 2]
                if (checks == 0) firstMs = errMs
                val okMs = if (checks == 0) DjBeatPlanning.PHASE_OK_MS else DjBeatPlanning.PHASE_STAY_MS
                if (checks == 0 && plan.manual) djMix.cueLagMs = DjBeatPlanning.learnLag(djMix.cueLagMs, errMs)
                if (checks == 0 && !plan.manual) djMix.startLagMs = DjBeatPlanning.learnLag(djMix.startLagMs, errMs)
                val nudge = (if (checks == 0 && leadMs > 0L) DjBeatPlanning.silentNudge(errMs, leadMs) else null) ?: DjBeatPlanning.nudge(errMs, quiet = checks == 0, okMs) ?: DjBeatPlanning.nudge(errMs, quiet = true, okMs) // row 2338
                    ?: if (plan.ride) DjBeatPlanning.nudge(errMs.coerceIn(-RIDE_PULL_MS, RIDE_PULL_MS), quiet = true, okMs) else null // the rest at the next check
                aligned = if (nudge != null || abs(errMs) < okMs) 1 else 0
                if (nudge != null) {
                    nudged = nudge.first
                    set(plan.ratio * nudged)
                    delay(nudge.second)
                    nudged = 1.0
                    if (owns()) set(plan.ratio)
                } else if (aligned == 0) {
                    // Row 1481: too far off to pull in — a stretch held at a constant offset is a flam for the whole
                    // blend; the song goes back to its own tempo at once instead.
                    set(1.0)
                    break
                }
                checks++
                delay(ManualDjTransition.SINK_LATENCY_MS + DjBeatPlanning.PHASE_AGAIN_MS)
            }
            traceCrossfade("dj-beat-phase", "errMs=${if (errMs.isNaN()) "na" else fmt(errMs, 0)} aligned=$aligned checks=$checks firstMs=${if (firstMs.isNaN()) "na" else fmt(firstMs, 0)} leadMs=$leadMs", id = plan.inId)
            // Row 1483: from the moment the outgoing beat is no longer heard (bounded by the fade itself).
            while (isCrossfading && fadingPlayer === outP && outP.volume >= DjBeatPlanning.EASE_START_OUT_VOLUME * outStartVolume) delay(250L)
            ride?.cancel()
            djMix.ride = 1.0 // from here on the new song goes on alone, from the speed it has
            var eased = false
            if (plan.ride && djMix.tempoOwned == null && inP === player) eased = true
            while (owns() && djMix.tempoOwned != null && (inP === player || inP === fadingPlayer)) { // row 2338: a manual change can be undone
                val next = DjBeatPlanning.easeStep(inP.playbackParameters.speed)
                set(next.toDouble())
                if (next == 1f) {
                    eased = true
                    break
                }
                if (plan.pro) delay(DjProPlanning.easeStepMs(plan.ratio, plan.alignPeriodMs)) else delay(DjBeatPlanning.EASE_STEP_MS) // row 2370
            }
            if (inP !== player && inP !== fadingPlayer && djMix.tempoOwned == inP.playbackParameters) djMix.tempoOwned = null
            // Row 1477: the schedule for the NEXT transition was made while this song was still stretched, when
            // [djMixAlignedDelayMs] plans nothing (and its timing assumed 1.0): made again now that it plays at 1.0.
            if (eased && inP === player && !isCrossfading) runCatching { scheduleCrossfade() }
        } finally {
            djMix.ride = 1.0
            runCatching { inP.removeListener(songChange) }
        }
    }
}
