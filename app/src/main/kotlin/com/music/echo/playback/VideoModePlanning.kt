package iad1tya.echo.music.playback

import iad1tya.echo.music.utils.DeviceTier

/**
 * Pure decision core for video mode extracted from [MusicService] (HALLAZGO-021, RONDA 3 FASE B
 * paso 2). Video mode is INTEGRATED into the main player (one engine): videoMode = sticky on/off
 * intent; the current track's source flips between its audio stream and its muxed/merged video
 * stream without ever pausing the music.
 *
 * The service keeps every side effect (flipping _videoMode, swapToVideo, toasts, disarming,
 * launching the live resolve, the URL cache map itself, the stuck-recovery job); this object only
 * decides WHAT to do given a snapshot of the state, so the decision tree that accumulated the
 * podcast/exported/offline/sticky-video fixes can be characterized without a device.
 *
 * The decisions pinned here:
 *  1. entry gate — High-Performance Mode blocks implicit entries but NEVER an explicit user tap,
 *     and TV/car devices are exempt from the block.
 *  2. TV bandwidth-aware height — 1080 only for a genuinely strong MEASURED link (≥8 Mbps; the
 *     cold synthetic estimate is ~4-8 Mbps and must land ≤720), ceiling 1080 — except a Full HD (or bigger) TV on an
 *     unmetered link, which always asks for 1080 ([tvVideoTargetHeight]).
 *  3. tier maxVideoDim — aligned with (2): TV ULTRA/LOW raise the cap to 1920 so the 1080 track
 *     (1920 wide) is never silently REJECTED by the track selector (looked like an endless stall).
 *  4. applyVideoToCurrent tree — podcast → exported → missing-exported-file → http/local →
 *     not-a-video-song → offline/downloaded → URL cache → live resolve, each with its exact
 *     arm/NoOp/disarm semantics.
 *  5. error classification — a failure of the video track drops the stale URL and falls back to
 *     AUDIO instead of hitting retry-limit/stopOnError.
 *  6. stuck recovery — re-prepare at most once per 30s per id, ONLY in STATE_IDLE (BUFFERING is a
 *     normal rebuffer, not stuck — 0.6.161 "se traba y al rato continúa").
 */
object VideoModePlanning {

    // Mirror the media3 constant by value so the core stays Android-free in unit tests.
    const val LENGTH_UNSET = -1L // C.LENGTH_UNSET

    /** Resolved video URLs stay valid this long (stream expiry). */
    const val URL_CACHE_TTL_MS = 5 * 60 * 1000L

    /** Stuck-video recovery: at most one re-prepare per id per this window. */
    const val STUCK_RECOVERY_DEBOUNCE_MS = 30_000L

    /** Idle-only recovery waits this long for a transient IDLE→BUFFERING transition after a swap. */
    const val STUCK_RECOVERY_CHECK_DELAY_MS = 5_000L

    /** TV video-only request ceiling. */
    const val TV_HEIGHT_CEILING = 1080

    /** Region 1 — entry gate for [MusicService.enterVideoModeIfNeeded]. */
    fun videoEntryAllowed(
        forceFromUserTap: Boolean,
        performanceModeOn: Boolean,
        isTvOrCar: Boolean,
    ): Boolean = forceFromUserTap || !performanceModeOn || isTvOrCar

    /**
     * Region 2 — TV bandwidth-aware video-only target height. DefaultBandwidthMeter.bitrateEstimate
     * never returns 0 — before any real transfer it hands back a synthetic INITIAL estimate
     * (~4-8 Mbps), so the 1080 gate is raised to 8 Mbps: only a genuinely strong, measured
     * estimate yields 1080; a cold synthetic estimate lands ≤720 (safe).
     */
    fun bandwidthAwareVideoHeight(estimateBps: Long): Int = when {
        estimateBps >= 8_000_000L -> 1080
        estimateBps >= 3_500_000L -> 720
        estimateBps >= 1_500_000L -> 480
        else -> 360
    }.coerceAtMost(TV_HEIGHT_CEILING)

    /**
     * Region 2b — owner 2026-12-05: «Modo TV: cuando las pantallas son grandes, reproducir los vídeos en 1080p FHD».
     * A TV whose panel is Full HD or more ([displayShortSidePx] ≥ [TV_HEIGHT_CEILING]) on an unmetered link
     * (Wi-Fi/Ethernet) asks for 1080: [bandwidthAwareVideoHeight] alone kept it at 720 or lower, because before a
     * real measurement media3 1.11.1 hands back its synthetic per-country Wi-Fi estimate (0.86-4.3 Mbps), far below
     * the 8 Mbps gate. A metered link or a smaller/unknown panel keeps [bandwidthAwareVideoHeight] exactly as before.
     */
    fun tvVideoTargetHeight(estimateBps: Long, metered: Boolean, displayShortSidePx: Int): Int =
        if (tvAsksFullHd(metered, displayShortSidePx)) TV_HEIGHT_CEILING else bandwidthAwareVideoHeight(estimateBps)

    /** Region 2b — where [tvVideoTargetHeight] asks 1080 whatever the estimate: a Full HD (or bigger) panel on Wi-Fi/Ethernet. */
    fun tvAsksFullHd(metered: Boolean, displayShortSidePx: Int): Boolean =
        !metered && displayShortSidePx >= TV_HEIGHT_CEILING

    /** The video-only itags that are 1080 tall: avc 137, VP9 248, AV1 399 (the height maps of YTPlayerUtils). */
    val FULL_HD_VIDEO_ITAGS = setOf(137, 248, 399)

    /**
     * Region 2c — which complete listen-cache copy the cache-first path may serve. Where the TV asks 1080 ([fullHdOnly])
     * only a 1080 copy: one saved while the TV still asked 720/480 would keep that video at its old height for good (the
     * cache-first path runs before any resolve). Everywhere else any copy, exactly as before. A height chosen on the phone
     * ([wantedHeight]) takes a copy of that height, or of [resolvedHeight]: what this video gave when that height was asked.
     */
    fun listenCacheCopyServes(itag: Int, fullHdOnly: Boolean, wantedHeight: Int? = null, resolvedHeight: Int? = null): Boolean =
        (!fullHdOnly || itag in FULL_HD_VIDEO_ITAGS) &&
            (wantedHeight == null || VIDEO_ITAG_HEIGHTS[itag].let { it == wantedHeight || (it != null && it == resolvedHeight) })

    /**
     * Region 2d — row 1964 (owner 2026-12-21, data saving): with no copy of the height chosen on the phone ([wantedHeight]), a
     * complete taller one plays instead of downloading the video again, up to [deviceCap] (a taller one would be black).
     */
    fun tallerCopyServes(itag: Int, wantedHeight: Int, deviceCap: Int): Boolean =
        VIDEO_ITAG_HEIGHTS[itag].let { it != null && it > wantedHeight && it <= deviceCap }

    /** Regions 2c and 2d together: which of the complete copies [onDisk] (itags) plays, the closest taller one last; null = none.
     *  Between equals never a muxed 18/22: its sound is worse than the song's own, and leaving it rebuilds the track. */
    fun diskCopyItag(onDisk: Collection<Int>, fullHdOnly: Boolean, wantedHeight: Int?, resolvedHeight: Int?, deviceCap: Int): Int? =
        onDisk.filter { listenCacheCopyServes(it, fullHdOnly, wantedHeight, resolvedHeight) }.minByOrNull { it == 18 || it == 22 }
            ?: wantedHeight?.let { wanted ->
                onDisk.filter { tallerCopyServes(it, wanted, deviceCap) }
                    .minWithOrNull(compareBy<Int>({ VIDEO_ITAG_HEIGHTS.getValue(it) }, { it == 18 || it == 22 }))
            }

    /** Owner 2026-12-08, the phone's «Calidad de vídeo»: the heights it can offer, tallest first. */
    val VIDEO_QUALITY_HEIGHTS = listOf(2160, 1440, 1080, 720, 480, 360, 240, 144)

    /** The H.264 video-only itags the phone picks first (YTPlayerUtils.adaptiveVideoStreamNewPipe) → height. */
    val AVC_VIDEO_ITAG_HEIGHTS = mapOf(138 to 2160, 137 to 1080, 136 to 720, 135 to 480, 134 to 360, 133 to 240, 160 to 144)

    /** Every itag the ladder can pick (H.264, VP9, AV1 and the muxed 18/22) → height. */
    val VIDEO_ITAG_HEIGHTS = AVC_VIDEO_ITAG_HEIGHTS + mapOf(
        18 to 360, 22 to 720,
        278 to 144, 242 to 240, 243 to 360, 244 to 480, 247 to 720, 248 to 1080, 271 to 1440, 313 to 2160,
        394 to 144, 395 to 240, 396 to 360, 397 to 480, 398 to 720, 399 to 1080, 400 to 1440, 401 to 2160,
    )

    /**
     * Row 1048: YouTube's audio-only itags (the app's pickers: AAC 139/140/141, Opus 249/250/251/774, Vorbis 171/172,
     * surround 256/258/327/328/338/380/325, low-rate 599/600, IAMF 773, HLS 233/234). The merged video's audio sub-source
     * shares the `yt-video-<id>` cache key, so such a copy under that prefix is the song's sound, never the picture.
     */
    val AUDIO_ONLY_ITAGS = setOf(139, 140, 141, 171, 172, 233, 234, 249, 250, 251, 256, 258, 325, 327, 328, 338, 380, 599, 600, 773, 774)

    /** The tallest height whose 16:9 frame the track selector's [maxVideoDim] accepts: a taller one would be rejected (black). */
    fun heightCapForDim(maxVideoDim: Int): Int =
        VIDEO_QUALITY_HEIGHTS.firstOrNull { (it.toLong() * 16 + 8) / 9 <= maxVideoDim } ?: VIDEO_QUALITY_HEIGHTS.last()

    /**
     * The phone's video height: the one the user chose ([chosenHeight] > 0), never above what this device's track selector
     * shows; «Auto» — as YouTube — what the measured link sustains ([bandwidthAwareVideoHeight]), on Wi-Fi never below the
     * 720 it had, up to the screen's own height ([displayShortSidePx], 0 = unknown) and the device's cap; on mobile data
     * ([metered]) with the data saver on ([dataSaver]), the 360 it had.
     */
    fun phoneVideoHeight(
        chosenHeight: Int,
        estimateBps: Long,
        metered: Boolean,
        dataSaver: Boolean,
        displayShortSidePx: Int,
        maxVideoDim: Int,
    ): Int {
        val deviceCap = heightCapForDim(maxVideoDim)
        if (chosenHeight > 0) return minOf(chosenHeight, deviceCap)
        if (metered && dataSaver) return minOf(PHONE_METERED_HEIGHT, deviceCap)
        val screenCap = if (displayShortSidePx > 0) {
            VIDEO_QUALITY_HEIGHTS.firstOrNull { it <= displayShortSidePx } ?: VIDEO_QUALITY_HEIGHTS.last()
        } else {
            deviceCap
        }
        val floor = if (metered) 0 else PHONE_WIFI_FLOOR_HEIGHT
        return minOf(maxOf(bandwidthAwareVideoHeight(estimateBps), floor), screenCap, deviceCap)
    }

    /** «Auto» on mobile data with the data saver, and the least it asks on Wi-Fi: the phone's heights before «Calidad de vídeo». */
    const val PHONE_METERED_HEIGHT = 360
    const val PHONE_WIFI_FLOOR_HEIGHT = 720

    /** The menu's rows: the heights this video has ([available]) that this device shows, tallest first. */
    fun videoQualityChoices(available: Collection<Int>, maxVideoDim: Int): List<Int> {
        val deviceCap = heightCapForDim(maxVideoDim)
        return available.filter { it in VIDEO_QUALITY_HEIGHTS && it <= deviceCap }.distinct().sortedDescending()
    }

    /** The quality of a decoded frame of [width]×[height], either way up: 1920×800 is 1080p, as YouTube names it. 0 = none yet. */
    fun videoFrameQualityHeight(width: Int, height: Int): Int {
        if (width <= 0 || height <= 0) return 0
        val frame = maxOf(minOf(width, height), maxOf(width, height) * 9 / 16)
        return VIDEO_QUALITY_HEIGHTS.minBy { kotlin.math.abs(it - frame) }
    }

    /** The name of a height, as the chip and the menu show it: 4K, 2K, FullHD, HD, else «480p». */
    fun videoQualityName(height: Int): String = when {
        height >= 2160 -> "4K"
        height >= 1440 -> "2K"
        height >= 1080 -> "FullHD"
        height >= 720 -> "HD"
        else -> "${height}p"
    }

    /**
     * Region 3 — maxVideoDim for the video track selector. On TV the video path can request up to
     * 1080p (1920 wide); a 1280 cap would silently REJECT that track → no video renders and it
     * looks like an endless network stall. So on TV, ULTRA/LOW raise to 1920; non-TV low tiers
     * keep the tighter 1280 cap. HIGH is uncapped.
     */
    fun maxVideoDimForTier(tier: DeviceTier, isTv: Boolean): Int = when (tier) {
        DeviceTier.ULTRA -> if (isTv) 1920 else 1280
        DeviceTier.LOW -> if (isTv) 1920 else 1280
        DeviceTier.MID -> 1920
        DeviceTier.HIGH -> Int.MAX_VALUE
    }

    /**
     * Video → Song WITHOUT rebuilding the track (owner 2026-10-15, third report of «cambiar entre música y vídeo
     * no es tan rápido como YouTube Music»): the video renderer is switched off and the merged source keeps playing.
     *
     * Allowed ONLY when every one of these holds — each is a case where the rebuild is the safe or the correct exit:
     *  · [enabled] — the kill switch;
     *  · the audio sub-source is the app's OWN ([hasSeparateAudioSource], not a muxed podcast, not a muxed stream):
     *    a muxed file carries LOWER-quality audio than the normal stream, and Song must restore the real one;
     *  · EXCEPTION [isLocalExportedFile] (owner 2026-10-18: «descargo un vídeo, voy a Vídeos exportados y lo reproduzco
     *    con el wifi apagado: al cambiar entre canción y vídeo hay un leve corte»): an EXPORTED video is a local MP4 whose
     *    audio IS the best audio (the export mux keeps the separate higher-quality track), so there is no worse audio to
     *    swap back to — switching the picture off is enough and nothing needs rebuilding;
     *  · [onlyCurrentItemTracked] — the playing item is the single tracked video item (nothing pre-built);
     *  · no crossfade machinery is live ([crossfadeLive]) — two players, one of them about to be released;
     *  · not casting ([casting]) — the receiver is fed from the item;
     *  · the player is READY ([playerReady]) — a buffering / idle / errored player is when a rebuild is right.
     */
    fun softExitAllowed(
        enabled: Boolean,
        isMuxedPodcast: Boolean,
        hasSeparateAudioSource: Boolean,
        isMuxedStream: Boolean,
        onlyCurrentItemTracked: Boolean,
        crossfadeLive: Boolean,
        casting: Boolean,
        playerReady: Boolean,
        isLocalExportedFile: Boolean = false,
    ): Boolean = enabled &&
        (isLocalExportedFile || (!isMuxedPodcast && !isMuxedStream)) &&
        hasSeparateAudioSource &&
        onlyCurrentItemTracked &&
        !crossfadeLive &&
        !casting &&
        playerReady

    /** Region 4a — the video URL cache read: an entry is a hit only while its expiry is in the future. */
    fun cachedVideoUrl(entry: Pair<String, Long>?, nowMs: Long): String? =
        entry?.takeIf { it.second > nowMs }?.first

    /** Region 4a — the video URL cache write expiry. */
    fun videoUrlCacheExpiry(resolvedAtMs: Long): Long = resolvedAtMs + URL_CACHE_TTL_MS

    /**
     * Region 5 — error classification. The failing item is the video track when video mode is on,
     * OR the id is the one currently swapped to video, OR it is a tracked/pre-built video item.
     * Such failures fall back to audio; they must never hit retry-limit/stopOnError.
     */
    fun isVideoFailure(
        mediaId: String?,
        videoModeOn: Boolean,
        videoModeMediaId: String?,
        isTrackedVideoItem: Boolean,
    ): Boolean = videoModeOn ||
        (videoModeMediaId != null && mediaId == videoModeMediaId) ||
        (mediaId != null && isTrackedVideoItem)

    /**
     * ¿Se queda el modo vídeo al cambiar de pista, o se vuelve a audio?
     *
     * 🔴 Reporte del dueño (2026-09-17): *"las playlist que solo contienen video, cuando intento
     * cambiar al siguiente no me cambia al siguiente video que sigue dentro de la playlist, como si la
     * cola estuviera mala […] veo que me los agarra como canción independiente como si no detectara
     * las colas"*.
     *
     * La cola estaba perfecta: lo que pasaba es que **cada** cambio de pista salía de modo vídeo. En
     * una lista donde TODO es vídeo, eso significa tocar "siguiente" y caer en audio, tocar Vídeo otra
     * vez, siguiente, audio, Vídeo otra vez… y por eso se siente como si cada elemento fuera
     * independiente y la cola no existiera.
     *
     * ## Esto MATIZA la directiva "la música primero" del 2026-09-14, no la deshace
     * Esa directiva (*"la prioridad del reproductor sea sí o sí la música primero antes que el
     * vídeo"*) existía para un caso concreto: estás escuchando música, pones Vídeo en una canción
     * suelta, y la SIGUIENTE no debe secuestrarte a vídeo. Eso se conserva entero: si la pista a la
     * que se va **no es** un vídeo, se vuelve a audio igual que hoy.
     *
     * Lo que cambia es solo el caso que él nombra: si ya estás viendo vídeo y la pista siguiente
     * TAMBIÉN es un vídeo, seguir en vídeo es lo que cualquiera espera. En una lista mixta el
     * comportamiento sigue siendo el de antes — la pista sin vídeo baja a audio.
     *
     * @param incomingIsVideoSong la pista que pasa a ser actual tiene rendición de vídeo.
     * @param sameTrack la transición no cambió de pista (un re-prepare del mismo id): nunca se sale.
     */
    fun keepVideoOnTrackChange(incomingIsVideoSong: Boolean, sameTrack: Boolean): Boolean =
        sameTrack || incomingIsVideoSong

    /** Region 4b — download-cache completeness (the isCached range check stays in the service). */
    fun videoDownloadCacheComplete(cachedLength: Long): Boolean =
        cachedLength != LENGTH_UNSET && cachedLength > 0

    /** Region 4c — TV robustness: a failed height-capped selection retries with the default cap. */
    fun shouldRetryWithoutHeightCap(maxHeight: Int?, resolvedUrl: String?): Boolean =
        maxHeight != null && resolvedUrl.isNullOrEmpty()

    /** Region 4d — muxed-flag bookkeeping after a successful resolve. InnerTube (video-only merge
     *  path) must clear a stale muxed flag; PipePipe reports the truth. */
    fun muxedFlagAfterResolve(fromPipePipe: Boolean, pipePipeMuxed: Boolean): Boolean =
        if (fromPipePipe) pipePipeMuxed else false

    /** Region 6 — stuck-video recovery gate. BUFFERING is deliberately NOT stuck (0.6.161). */
    fun stuckVideoShouldReprepare(
        videoModeOn: Boolean,
        videoUrlPresent: Boolean,
        playWhenReady: Boolean,
        isStateIdle: Boolean,
        currentIdMatchesVideoMediaId: Boolean,
        msSinceLastAttempt: Long,
    ): Boolean = videoModeOn && videoUrlPresent && playWhenReady && isStateIdle &&
        currentIdMatchesVideoMediaId && msSinceLastAttempt >= STUCK_RECOVERY_DEBOUNCE_MS

    /**
     * Region 4e — the [MusicService.applyVideoToCurrent] decision tree. Snapshot of everything the
     * tree reads; [offlineCacheUri] is the pure `echo-cache-video://<id>` construction.
     */
    data class ApplySnapshot(
        val podcastVideoUrl: String?,
        val exportedVideoUri: String?,
        val registeredExportedMissingFile: Boolean,
        val isHttpOrLocalId: Boolean,
        val forceExplicit: Boolean,
        val isVideoSong: Boolean,
        val offlineOnly: Boolean,
        val videoDownloaded: Boolean,
        val cachedUrl: String?,
        val armModeWhenReady: Boolean,
        val videoModeOn: Boolean,
        val muxedFlagForId: Boolean,
        val offlineCacheUri: String,
    )

    sealed interface ApplyAction {
        /** Flip the source to [url]. [armModeFirst] = set videoMode=true before swapping. */
        data class Swap(val url: String, val isMuxed: Boolean, val armModeFirst: Boolean) : ApplyAction

        /** Silent disarm: no video possible for this item; keep playing audio, no toast. */
        data object DisarmKeepAudio : ApplyAction

        /** The id IS a registered exported video but its file is gone — honest outcome, no online resolve. */
        data class DisarmMissingExportedFile(val showToast: Boolean) : ApplyAction

        /** Offline-only (or downloaded-flag path) but the video is not actually downloaded. */
        data class DisarmOfflineNotDownloaded(val showToast: Boolean) : ApplyAction

        /** Nothing cached — go resolve the video URL live (audio keeps playing during resolve). */
        data object LiveResolve : ApplyAction

        /** Early return: the lazy-arm path found no reason to act (video mode off, nothing to do). */
        data object NoOp : ApplyAction
    }

    fun decideApply(s: ApplySnapshot): ApplyAction {
        // Video PODCAST episode: it already carries a direct video stream — swap immediately, no
        // YouTube resolution (the id here is an http audio URL, which the resolver can't handle).
        // Deliberately the ONLY branch with no videoModeOn gate.
        if (!s.podcastVideoUrl.isNullOrEmpty()) {
            return ApplyAction.Swap(s.podcastVideoUrl, isMuxed = true, armModeFirst = s.armModeWhenReady)
        }
        // Exported MP4 (Vídeos exportados): local muxed file — offline video without YT resolve.
        // Must run BEFORE the isVideoSong gate: library rows often lack that flag after export.
        if (!s.exportedVideoUri.isNullOrEmpty()) {
            if (!s.armModeWhenReady && !s.videoModeOn) return ApplyAction.NoOp
            return ApplyAction.Swap(s.exportedVideoUri, isMuxed = true, armModeFirst = s.armModeWhenReady)
        }
        // Listed as an exported video but the file is missing/moved — do NOT fall through to an
        // online resolve (that produced a confusing container-parse failure, owner CONTAINER_3003).
        if (s.registeredExportedMissingFile) {
            return ApplyAction.DisarmMissingExportedFile(showToast = s.armModeWhenReady || s.videoModeOn)
        }
        // A direct/local track with no video stream (audio-only podcast reached while sticky video
        // is still armed) can't show video — disarm silently (no stuck spinner over the cover).
        if (s.isHttpOrLocalId) return ApplyAction.DisarmKeepAudio
        // A YouTube track that is NOT a video song can't show video → sticky-video drops to audio
        // cleanly (no resolution attempt, no "Video falló" toast). An explicit user tap overrides.
        if (!s.forceExplicit && !s.isVideoSong) return ApplyAction.DisarmKeepAudio
        if (s.offlineOnly || s.videoDownloaded) {
            if (!s.videoDownloaded) {
                return ApplyAction.DisarmOfflineNotDownloaded(
                    showToast = !s.armModeWhenReady && s.videoModeOn
                )
            }
            if (!s.armModeWhenReady && !s.videoModeOn) return ApplyAction.NoOp
            return ApplyAction.Swap(s.offlineCacheUri, isMuxed = false, armModeFirst = s.armModeWhenReady)
        }
        // Verbatim dead branch (the block above returns on every offlineOnly path) — kept so the
        // characterization matches the service line for line.
        if (s.offlineOnly) return ApplyAction.NoOp
        if (!s.cachedUrl.isNullOrEmpty()) {
            if (!s.armModeWhenReady && !s.videoModeOn) return ApplyAction.NoOp
            return ApplyAction.Swap(s.cachedUrl, isMuxed = s.muxedFlagForId, armModeFirst = s.armModeWhenReady)
        }
        return ApplyAction.LiveResolve
    }
}
