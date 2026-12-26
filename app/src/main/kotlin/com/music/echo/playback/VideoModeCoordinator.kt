package iad1tya.echo.music.playback

import android.widget.Toast
import androidx.datastore.preferences.core.edit
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.offline.DownloadService
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.ExportedFileUrisKey
import iad1tya.echo.music.constants.ExportedVideoIdsKey
import iad1tya.echo.music.constants.OfflineModeKey
import iad1tya.echo.music.constants.VideoQualityHeightKey
import iad1tya.echo.music.extensions.currentMetadata
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.utils.HardwareVideoDecoders
import iad1tya.echo.music.utils.YTPlayerUtils
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.exportedFileUriExists
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.utils.getNonBlocking
import iad1tya.echo.music.utils.isLocalMediaId
import iad1tya.echo.music.utils.parseExportedFileUriMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Stateful video-mode collaborator extracted verbatim from [MusicService] (HALLAZGO-021, RONDA 3
 * FASE B paso 3). Owns the video-mode state (tracked items, muxed flags, swap generation,
 * stuck-recovery bookkeeping, speculative-prefetch budget, per-song tail of the exported registry)
 * and its orchestration: toggle/enter/apply/swap/disarm/exit, the auto-advance prebuild, the
 * speculative prefetch and the stuck recovery.
 *
 * Every DECISION is delegated to the pure [VideoModePlanning] core (characterization-locked in
 * VideoModePlanningTest); every side effect runs through [service]. The coordinator never
 * reassigns the main player: the dual-player instant-swap publish, the media-source factory and
 * the swap-perf instrumentation stay in the service — they are the player-swap heart and read
 * this coordinator's state directly.
 */
class VideoModeCoordinator(private val service: MusicService) {

    /**
     * Bumped on every enter/exit so an in-flight video URL resolve from a previous toggle cannot
     * swap the source after the user has already left (or re-entered) video mode.
     */
    internal val videoSwapGeneration = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * Session cap for ALL speculative video-URL prefeches (audio-only mode). Always bounded — never
     * uncapped after first video use — so cipher/PoToken contention cannot hammer every video-capable
     * track transition and cut audible audio (heat/battery + stutter rule).
     */
    private val speculativeVideoBudget = VideoPrefetchBudget()

    private companion object {
        const val MAX_PREFETCH_RETRIES = 3
        const val PREFETCH_RETRY_STEP_MS = 2_000L
    }

    /**
     * YouTube Music's Song/Video switch is a PREFERENCE, not a per-track state (owner directive
     * 2026-09-13: "la lógica entre cambiar de música a video y viceversa, igual que YouTube Music").
     * Once the user picks Video it sticks: a track with no video plays as audio with its cover, and
     * the next track that HAS a video comes back in video automatically. Only an explicit switch back
     * to Song ([exitVideoMode]) clears it. Before, the first audio-only track disarmed video mode for
     * good and every later video played as audio.
     */
    @Volatile
    internal var stickyVideoPreferred = false

    internal val preloadedVideoOriginalUris = mutableMapOf<String, String>()

    // Ids whose cached/resolved video URL is a MUXED stream (audio embedded in the video file):
    // createMediaSource must NOT merge a separate audio source for them (double audio). Mirrors the
    // entries in [MusicService.videoUrlCache] that came from YTPlayerUtils.adaptiveVideoStreamNewPipe
    // reporting isMuxed=true (the adaptive video-only picks are NOT in this set — they get the audio merge).
    internal val newPipeMuxedVideoIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    // Multi-item video tracking (generalizes the single videoModeMediaId). Every mediaId here has its player
    // MediaItem URI currently set to a VIDEO stream — the playing video track AND any UPCOMING item that was
    // pre-built for a seamless auto-advance (see prebuildNextVideoItem). createMediaSource is authoritative
    // off this map: any id present → it builds the MergingMediaSource (video-only + merged audio), so an item
    // can become a video source BEFORE it is current and the transition needs no swap on the running track.
    // ConcurrentHashMap because createMediaSource may be invoked off the main thread.
    internal data class VideoTrackState(
        val videoUrl: String,
        val originalAudioUri: String?,
        val isMuxedPodcast: Boolean,
    )
    internal val videoModeItems = java.util.concurrent.ConcurrentHashMap<String, VideoTrackState>()
    // Ids with a video-URL resolve currently in flight (dedupe; cleared in a finally / on exit).
    private val prebuildingIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    // ESCALERA DE FORMATOS (registro del dueño 2026-09-16, `f6f0dqs4Ax4`). El modo video elegía
    // itag 136, el contenedor no se dejaba leer (`NoDeclaredBrand`) y los tres reintentos pedían
    // EXACTAMENTE el mismo itag — tres veces el mismo intento — hasta que la canción se saltaba. Estos
    // tres mapas son la memoria que faltaba: qué formato está puesto, cuáles ya reventaron y por qué
    // peldaño de [VideoFormatFallback] vamos. Las EXCLUSIONES duran toda la sesión (un itag que no se
    // deja leer hoy no se va a dejar leer dentro de tres canciones); el contador de intentos se
    // reinicia al salir de modo video, para que volver a entrar empiece la escalera de nuevo pero ya
    // sin los formatos malos.
    private val videoItagForId = java.util.concurrent.ConcurrentHashMap<String, Int>()
    internal val excludedVideoItags = java.util.concurrent.ConcurrentHashMap<String, Set<Int>>()
    private val videoFormatAttempts = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** Ids con un peldaño de la escalera en marcha: el eco del mismo fallo no arranca un segundo. */
    private val videoFallbackInFlight = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /**
     * Ids que AGOTARON la escalera: para ellos el modo vídeo no se vuelve a intentar solo.
     *
     * 🔴 REGRESIÓN MÍA, encontrada en su log del 2026-09-17 07:51 (beta 2.0.44): *"empieza a fallar el
     * programa de forma que nunca se detiene"*. Con la escalera de formatos recién puesta, el vídeo
     * `f6f0dqs4Ax4` entraba en un **bucle infinito** de 3003 — decenas de vueltas por segundo — y el
     * log deja las tres causas a la vista, las tres mías:
     *
     *  1. `retryVideoWithAnotherFormat` marcaba `stickyVideoPreferred = true`, así que al agotarse la
     *     escalera y salir a audio algo volvía a armar vídeo enseguida;
     *  2. `exitVideoMode` **limpia `videoFormatAttempts`**, con lo que esa re-entrada empezaba en
     *     `attempt=1` otra vez — en el log se ve el contador reiniciarse a 1 una y otra vez;
     *  3. y el camino de caché de disco (*"served from listen cache (no resolve)"*) se salta la
     *     escalera ENTERA, así que cada vuelta volvía a servir los MISMOS bytes malos y `failedItag`
     *     salía `null` — las exclusiones no aprendían nada.
     *
     * Las tres juntas son un ciclo perfecto. Este conjunto lo corta: es la memoria que sobrevive a
     * `exitVideoMode` y que hace que "agotado" signifique agotado.
     *
     * Se limpia en dos sitios, y ninguno es automático: al cambiar de pista (otra canción, otra
     * historia) y cuando el usuario **toca Vídeo a mano** — si lo pide explícitamente tiene derecho a
     * que se reintente, aunque la vez anterior fallara.
     */
    private val videoFallbackGaveUp = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /**
     * Intentos TOTALES de la escalera por id, sin reiniciarse nunca dentro de la sesión.
     *
     * El contador de peldaños ([videoFormatAttempts]) se limpia al salir de modo vídeo, y eso es
     * correcto para que volver a entrar empiece por el camino rápido. Este NO se limpia: es el que
     * cuenta cuántas veces se ha intentado en total, y con [VideoFormatFallback.HARD_TRY_CAP] hace
     * que un bucle sea imposible aunque el resto del estado se reinicie por un camino que no haya
     * previsto. Solo un toque explícito del usuario lo pone a cero.
     */
    private val videoFallbackTotalTries = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /**
     * Ronda 2, punto 6 del dueño: una vez que la escalera de formatos se agota de verdad para [id], no
     * se vuelve a ofrecer el botón de cambiar a vídeo — ni ahora ni en futuros encuentros con esa
     * canción (otra sesión de "pedir música", la cola, la biblioteca). Dos capas, deliberadamente
     * distintas de [videoFallbackGaveUp] (que SÍ se olvida con un toque explícito, ver
     * [clearVideoGiveUp] — esta marca no, el dueño pidió "sin poderse cambiar" sin excepción):
     *  - [VideoCompatibility]: en memoria, cubre YA MISMO cualquier otra fila en pantalla con este id
     *    (listas de "pedir música"/búsqueda construidas desde SongItem, que no tienen fila en Room).
     *  - `song.videoFormatIncompatible`: persistido, para que una canción que SÍ está en la base local
     *    (biblioteca, playlist, ya reproducida) lo recuerde también tras reiniciar la app.
     */
    private fun markVideoFormatIncompatible(id: String) {
        VideoCompatibility.markIncompatible(id)
        service.database.query {
            getSongByIdBlocking(id)?.let { song ->
                if (!song.song.videoFormatIncompatible) {
                    update(song.song.copy(videoFormatIncompatible = true))
                }
            }
        }
    }

    /** Olvida el "me rendí" de [id] (o de todos con null): un toque explícito o un cambio de pista. */
    internal fun clearVideoGiveUp(id: String?) {
        if (id == null) {
            videoFallbackGaveUp.clear()
            videoFormatAttempts.clear()
            videoFallbackTotalTries.clear()
        } else {
            videoFallbackGaveUp.remove(id)
            videoFormatAttempts.remove(id)
            videoFallbackTotalTries.remove(id)
        }
    }

    /** One re-prepare per [mediaId] when video stalls in BUFFERING/IDLE (debounced). */
    private val videoStuckRecoveryAttemptedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    internal var videoStuckRecoveryJob: Job? = null

    // Best VIDEO-ONLY height to request for video mode. On Android TV (big screen, detected server-side via
    // UiModeManager in DeviceForm.isTelevision) we derive the target height from a LIVE bandwidth estimate so
    // video STARTS at a sustainable resolution instead of always demanding 1080p — the root cause of TV video
    // stalling like the network is failing (a single fixed-resolution ProgressiveMediaSource can't drop). The
    // chosen video-only stream is MERGED with a separate audio track (see createMediaSourceFactory). Phones/
    // tablets get VideoModePlanning.phoneVideoHeight (the chosen quality, or Auto).
    // Exception (owner 2026-12-05): a Full HD (or bigger) TV on an unmetered link always asks for 1080 — see
    // VideoModePlanning.tvVideoTargetHeight; the format ladder below still catches a 1080 stream that fails.
    // Owner 2026-12-08: phones and tablets ask the «Calidad de vídeo» height ([phoneVideoHeight]); the TV keeps its own.
    private val videoModeMaxHeight: Int?
        get() = if (iad1tya.echo.music.utils.DeviceForm.isTelevision(service)) bandwidthAwareVideoHeight() else phoneVideoHeight()

    /** Per video: the height chosen on the phone → the height its resolve gave (lower when the video has no such height). */
    private val phoneResolvedHeights = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Int>>()

    /** Bumped by every «Calidad de vídeo» pick: a speculative resolve started before it does not cache its old-height URL. */
    @Volatile private var videoQualityStamp = 0

    /** The height just chosen in the menu, ahead of the settings snapshot that publishes it a moment later. */
    @Volatile private var chosenVideoHeight: Int? = null

    private fun chosenPhoneVideoHeight(): Int = chosenVideoHeight ?: service.dataStore.getNonBlocking(VideoQualityHeightKey, 0)

    /** The track selector's cap on this phone (MusicService.createExoPlayer): a taller video would not be shown. */
    internal fun phoneMaxVideoDim(): Int =
        VideoModePlanning.maxVideoDimForTier(iad1tya.echo.music.utils.PerformanceMode.effectiveTier(service), isTv = false)

    /** Owner 2026-12-08: the height chosen in «Calidad de vídeo», or «Auto» from the measured link and this screen (as YouTube). */
    private fun phoneVideoHeight(): Int {
        val estimate = runCatching {
            androidx.media3.exoplayer.upstream.DefaultBandwidthMeter.getSingletonInstance(service).bitrateEstimate
        }.getOrDefault(0L)
        return VideoModePlanning.phoneVideoHeight(
            chosenPhoneVideoHeight(), estimate, activeLinkMetered(), service.dataSaverEnabled, defaultDisplayShortSidePx(),
            phoneMaxVideoDim(),
        )
    }

    /**
     * Owner 2026-12-08: a height picked in the phone's «Calidad de vídeo» ([height] 0 = Auto) is kept for every video, and the
     * video playing now is loaded again at it, from the same second (the URLs resolved at the old height are dropped).
     */
    fun setVideoQuality(height: Int) {
        chosenVideoHeight = height
        videoQualityStamp++
        MusicService.videoUrlCache.clear()
        service.scope.launch {
            service.dataStore.edit { it[VideoQualityHeightKey] = height }
            val id = service.player.currentMediaItem?.mediaId ?: return@launch
            val shown = videoModeItems[id] ?: return@launch
            // A downloaded, exported or muxed video has one height of its own, and a local file, «Solo sin conexión» or
            // Cast nothing to resolve here: nothing to load again. The video on screen was the user's: it stays if the reload fails.
            if (service._videoMode.value && !isCastingNow() && !shown.isMuxedPodcast && exportedMuxedVideoUri(id) == null &&
                !isVideoDownloadComplete(id) && !id.startsWith("http", ignoreCase = true) && !id.isLocalMediaId() &&
                !service.dataStore.get(OfflineModeKey, false)
            ) {
                // Kept only if a picture is on screen: one still loading gets the usual failure handling.
                val keep = !service._videoUrl.value.isNullOrEmpty()
                // Row 1964: the copy on disk that plays now is the one this pick would load: nothing to reload.
                val copyItag = videoCopyOnDiskNow(id)?.first?.substringAfter("itag=")
                if (keep && copyItag != null && copyItag == android.net.Uri.parse(shown.videoUrl).getQueryParameter("itag")) {
                    videoSwapGeneration.incrementAndGet() // an earlier pick still resolving must not land over this one
                    return@launch
                }
                applyVideoToCurrent(swapGeneration = videoSwapGeneration.incrementAndGet(), forceExplicit = true, keepVideoOnFailure = keep)
            }
        }
    }

    // Map the current downstream bandwidth estimate to a TV video-only target height. Capped at the TV 1080
    // ceiling. NOTE: DefaultBandwidthMeter.bitrateEstimate never actually returns 0 — before any real transfer
    // it hands back a synthetic country/network INITIAL estimate (~4-8 Mbps), so a cold TV must not read that
    // as "fast enough for 1080". The 1080 gate is therefore raised to 8 Mbps so only a genuinely strong,
    // measured estimate yields 1080; a cold synthetic estimate now yields <=720 (safe). The tier's maxVideoDim
    // is aligned in createExoPlayer to allow up to 1080 (1920 wide) on TV so the chosen track is never silently
    // rejected. The existing 720p (null) fallback in the resolve paths still covers a failed selection.
    private fun bandwidthAwareVideoHeight(): Int {
        val estimate = runCatching {
            androidx.media3.exoplayer.upstream.DefaultBandwidthMeter.getSingletonInstance(service).bitrateEstimate
        }.getOrDefault(0L)
        val metered = activeLinkMetered()
        val displayShortSidePx = defaultDisplayShortSidePx()
        // Tier table characterization-locked in VideoModePlanning.bandwidthAwareVideoHeight / tvVideoTargetHeight
        // (a Full HD TV on Wi-Fi/Ethernet asks for 1080 — owner 2026-12-05, «en pantallas grandes, vídeo en 1080p»).
        return VideoModePlanning.tvVideoTargetHeight(estimate, metered, displayShortSidePx)
    }

    private fun activeLinkMetered(): Boolean =
        runCatching { service.connectivityManager.isActiveNetworkMetered }.getOrDefault(true)

    /** Short side of the default display's physical mode; 0 if unreadable. */
    private fun defaultDisplayShortSidePx(): Int = runCatching {
        val mode = service.getSystemService(android.hardware.display.DisplayManager::class.java)!!
            .getDisplay(android.view.Display.DEFAULT_DISPLAY)!!.mode
        minOf(mode.physicalWidth, mode.physicalHeight)
    }.getOrDefault(0)

    /** Row 936: a television where [VideoModePlanning.tvVideoTargetHeight] asks 1080 — Full HD (or bigger) panel, Wi-Fi/Ethernet. */
    private fun tvAsksFullHd(): Boolean =
        iad1tya.echo.music.utils.DeviceForm.isTelevision(service) &&
            VideoModePlanning.tvAsksFullHd(activeLinkMetered(), defaultDisplayShortSidePx())

    /** True while a Cast session owns playback: the picture then goes to the TV, never to this phone. */
    private fun isCastingNow(): Boolean = service.castConnectionHandler?.isCasting?.value == true

    /**
     * Cast + Video: the switch is ON but nothing is decoded here. The Cast handler reacts to
     * [MusicService.videoMode] and tells the TV to play the video rendition; the phone keeps its cover.
     * Downloads are NOT paused (no video stream is being pulled on this device).
     */
    private fun armVideoForCast() {
        service.teardownInstantVideoSwap("video mode for Cast")
        videoSwapGeneration.incrementAndGet()
        service._videoMode.value = true
        service._videoUrl.value = null
        castVideoMediaId = service.player.currentMediaItem?.mediaId
    }

    /**
     * The track whose VIDEO the TV is showing (or about to). Under Cast the phone decodes nothing, so
     * [MusicService.videoModeMediaId] is null — and the track-change rule «music first» (video belongs only to the track
     * the user switched to Video) mistook the local player's own re-prepare of that SAME track (after
     * [releaseLocalVideoForCast]) for a track change, left video mode, and the TV flipped back to audio.
     * Owner 2026-10-18: «el tv hace el cambio… luego hace otro cambio y lo vuelve a poner en modo música» (registry row 446).
     */
    @Volatile
    internal var castVideoMediaId: String? = null

    /** True while casting and [mediaId] is the track the TV is showing as video. */
    internal fun isCastVideoTrack(mediaId: String?): Boolean =
        mediaId != null && mediaId == castVideoMediaId && isCastingNow()

    /**
     * A Cast session started (or the track changed under it) with video mode ON: the TV now shows the
     * video, so give back the local video source/decoder and its network. Video mode stays ON.
     */
    internal fun releaseLocalVideoForCast() {
        videoSwapGeneration.incrementAndGet()
        videoStuckRecoveryJob?.cancel()
        service.teardownInstantVideoSwap("Cast took over the picture")
        restoreVideoTracksExcept(null)
        service._videoUrl.value = null
        resumeOfflineDownloadsAfterVideoPlayback()
    }

    /** The Cast session ended while video mode was ON: show that video on the phone again (paused, same spot). */
    internal fun reapplyVideoAfterCast() {
        castVideoMediaId = null
        if (!service._videoMode.value || isCastingNow()) return
        applyVideoToCurrent(swapGeneration = videoSwapGeneration.incrementAndGet(), forceExplicit = true)
    }

    /** Ids whose failed song audio already got ONE automatic video attempt this session (no song→video→song loop). */
    internal val songFallbackTried = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /**
     * Owner 2026-10-20 (artist «Videos»): the song audio of this VIDEO was refused by the content verdict. Instead
     * of «Canción no disponible» + skip, start it in video mode (muxed stream only, see [SongModePlanning]). Once per
     * id: if the video does not resolve either, the failure takes its usual road. Silent: the player sheet is NOT
     * expanded for it (music first, row 219 / R10 #8), the picture is one tap away.
     * Returns true when video mode took over and the caller must not skip.
     */
    internal fun fallBackToVideoForUnresolvableSong(id: String): Boolean {
        if (!MusicService.VIDEO_PROVIDERS_ENABLED || isCastingNow()) return false
        if (id.isEmpty() || id.isLocalMediaId() || id.startsWith("http", ignoreCase = true)) return false
        if (id in videoFallbackGaveUp) return false
        if (!songFallbackTried.add(id)) return false
        Timber.tag(MusicService.TAG).i("SONG_MODE_FALLBACK song audio refused -> video mode (muxed only)")
        service.silentVideoEntry = true
        runCatching { Toast.makeText(service, R.string.song_mode_unavailable_playing_video, Toast.LENGTH_SHORT).show() }
        enterVideoModeInternal(forceExplicit = true)
        return true
    }

    fun toggleVideoMode() {
        // High-Performance Mode defaults to audio-only, but if the user explicitly taps the Video toggle,
        // we should respect their intent and let them switch. We no longer block it here.
        if (service._videoMode.value) {
            // Video → Song the way YouTube Music does it: switch the picture off and keep the audio running.
            // Falls back to the full rebuild ([exitVideoMode]) whenever the soft gates do not hold.
            if (!softExitToSong()) exitVideoMode()
        } else {
            enterVideoModeInternal(forceExplicit = true)
        }
    }

    /** User tapped Song while watching: no rebuild — see [MusicService.trySoftVideoExit]. */
    private fun softExitToSong(): Boolean {
        service.swapLogStart("video->audio")
        if (!service.trySoftVideoExit()) return false
        service.userExplicitlyExitedVideo = true
        stickyVideoPreferred = false
        videoSwapGeneration.incrementAndGet()
        videoStuckRecoveryJob?.cancel()
        service.teardownInstantVideoSwap("soft exit video mode")
        service._videoMode.value = false
        service._videoUrl.value = null
        prebuildingIds.clear()
        videoFormatAttempts.clear()
        videoFallbackInFlight.clear()
        // The video no longer loads: hand the network back to the downloads, as the old exit did.
        resumeOfflineDownloadsAfterVideoPlayback()
        runCatching { flushAllPendingSongDownloads(service) }
            .onFailure { Timber.tag(MusicService.TAG).w(it, "flush all pending song downloads failed") }
        service.swapLogDone("video->audio", "soft")
        return true
    }

    /**
     * Force video mode ON for the current item (no-op if already on). Used when opening from
     * Vídeos exportados — playback should start in video; the user can still exit later.
     *
     * [forceFromUserTap] bypasses the High-Performance Mode block: a deliberate tap on a video
     * poster is an explicit user request and must always work, even on low-end devices.
     */
    fun enterVideoModeIfNeeded(forceFromUserTap: Boolean = false) {
        // Pure gate in VideoModePlanning.videoEntryAllowed: High-Performance Mode blocks implicit
        // entries but never an explicit user tap, and TV/car devices are exempt from the block.
        if (!VideoModePlanning.videoEntryAllowed(
                forceFromUserTap = forceFromUserTap,
                performanceModeOn = iad1tya.echo.music.utils.PerformanceMode.isOn(service),
                isTvOrCar = iad1tya.echo.music.utils.DeviceForm.isTvOrCar(service)
            )
        ) {
            return
        }
        if (service._videoMode.value) return
        enterVideoModeInternal(forceExplicit = forceFromUserTap)
    }

    private fun enterVideoModeInternal(forceExplicit: Boolean = false) {
        // 2026-08-23 owner directive: only SimpMusic providers are allowed. Video mode resolves
        // muxed streams via TVHTML5 (not a SimpMusic provider), so every entry point is gated here.
        if (!MusicService.VIDEO_PROVIDERS_ENABLED) {
            Timber.tag(MusicService.TAG).i("Video mode disabled: only SimpMusic providers are allowed")
            return
        }
        service.userExplicitlyExitedVideo = false
        service.userHasUsedVideo = true
        // 🔴 Un toque EXPLÍCITO borra el "me rendí": si lo pide a mano tiene derecho a que se
        // reintente aunque la vez anterior se agotara la escalera. Las EXCLUSIONES no se borran —
        // sobreviven a propósito, así que el reintento arranca sin los formatos que ya se sabe que
        // revientan y sin volver a servir los bytes malos del disco. Ver [videoFallbackGaveUp].
        service.player.currentMediaItem?.mediaId?.let { clearVideoGiveUp(it) }
        // MUSIC FIRST (owner directive 2026-09-14): video is never carried to the next track.
        stickyVideoPreferred = false
        service.player.currentMediaItem?.mediaId?.let { service.resetRetryCount(it) }
        if (isCastingNow()) {
            armVideoForCast()
            return
        }
        scheduleNextVideoPrefetch()
        service.videoSwapMeasureStart()
        service.swapLogStart("audio->video")
        val gen = videoSwapGeneration.incrementAndGet()
        // Still the same item with its video renderer merely switched off: switch it back on, audio never stops.
        if (service.trySoftVideoReenter()) return
        val normalPath = {
            service.teardownInstantVideoSwap("video mode on via normal path")
            service._videoMode.value = true
            // Do NOT pause downloads until swapToVideo actually commits. Pausing here and then
            // early-outing (no video / resolve fail) left Exo downloads frozen and the player
            // download icon stuck with no tap response.
            applyVideoToCurrent(swapGeneration = gen, forceExplicit = forceExplicit)
        }
        val tookOver = service.beginInstantVideoSwap {
            if (videoSwapGeneration.get() == gen && service._videoMode.value) normalPath()
        }
        if (!tookOver) normalPath()
        // No pre-built next video: with music first the next track always starts as music.
    }

    // NOTE (historical): a prior attempt "pre-swapped" the next item's URI to the video stream while the
    // single videoModeMediaId still pointed at the CURRENT track. Because that id wasn't recognised as a
    // video item, createMediaSource built it via the DEFAULT factory, whose audio ResolvingDataSource (keyed
    // on the mediaId) overrode the pre-set video URI back to the AUDIO stream → the next item played
    // audio-only, and swapToVideo then saw uri == url and returned WITHOUT prepare() → blank/frozen video.
    // The fix (prebuildNextVideoItem + the videoModeItems map read in createMediaSource) marks the upcoming
    // id as a video item FIRST, so its source is built through videoFactory (which honours the video URI
    // directly) and the ResolvingDataSource only ever touches the SEPARATE merged audio sub-source.

    private fun isVideoDownloadComplete(songId: String): Boolean {
        val vidKey = videoDownloadMediaId(songId)
        val cachedLength = androidx.media3.datasource.cache.ContentMetadata
            .getContentLength(service.downloadCache.getContentMetadata(vidKey))
        // Pure length semantics in VideoModePlanning.videoDownloadCacheComplete; the byte-range
        // isCached check (stateful, needs the cache) stays here.
        return VideoModePlanning.videoDownloadCacheComplete(cachedLength) &&
            service.downloadCache.isCached(vidKey, 0, cachedLength)
    }

    /**
     * Local MP4 from AudioExportService (Vídeos exportados). Muxed A+V — play offline with
     * [swapToVideo] `isMuxed = true`, never YouTube resolve.
     */
    internal fun exportedMuxedVideoUri(songId: String): String? {
        if (songId.isBlank()) return null
        if (songId !in exportedVideoIds()) return null
        val raw = runBlocking(Dispatchers.IO) {
            service.dataStore.data.first()[ExportedFileUrisKey].orEmpty()
        }
        val uri = parseExportedFileUriMap(raw)[songId] ?: return null
        return uri.takeIf { exportedFileUriExists(service, it) }
    }

    private fun exportedVideoIds(): List<String> =
        service.dataStore.get(ExportedVideoIdsKey, "")
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    /**
     * True when [songId] is LISTED as an exported video but [exportedMuxedVideoUri] came back null —
     * i.e. its file mapping was never saved, or the file was since moved/deleted. Distinguishing this
     * from "never was an exported video" matters: [applyVideoToCurrent] used to treat both cases the
     * same and fall through to an ONLINE YouTube video resolve for an id whose whole reason for being
     * in "Vídeos exportados" is that it is a private/offline export — that resolve would either fail
     * outright or, worse, succeed against an audio-only stream that the muxed-video playback path then
     * fails to read as a container (owner-reported CONTAINER_3003 / "video no encontrado"). Callers use
     * this to short-circuit with an honest "file missing" outcome instead of a confusing network retry.
     */
    private fun isRegisteredExportedVideoMissingFile(songId: String): Boolean =
        songId.isNotBlank() && songId in exportedVideoIds() && exportedMuxedVideoUri(songId) == null

    internal fun scheduleVideoStuckRecoveryCheck() {
        videoStuckRecoveryJob?.cancel()
        if (!service._videoMode.value || service._videoUrl.value.isNullOrEmpty()) return
        videoStuckRecoveryJob = service.scope.launch {
            // Idle-only recovery waits a beat for a transient IDLE→BUFFERING transition after a swap.
            delay(5_000)
            withContext(Dispatchers.Main) { maybeRecoverStuckVideo() }
        }
    }

    /**
     * Re-prepare once when video mode is on but the pipeline is dead ([Player.STATE_IDLE]) while the
     * user still wants playback. **Must not treat [Player.STATE_BUFFERING] as stuck** — normal video
     * rebuffers often last several seconds; calling `prepare()` there forced a full restart and looked
     * exactly like "se traba y al rato continúa" (0.6.161).
     */
    private fun maybeRecoverStuckVideo() {
        if (!service._videoMode.value || service._videoUrl.value.isNullOrEmpty()) return
        if (!service.player.playWhenReady) return
        val state = service.player.playbackState
        val id = service.player.currentMediaItem?.mediaId ?: return
        val now = System.currentTimeMillis()
        val last = videoStuckRecoveryAttemptedAt[id] ?: 0L
        // Pure gate in VideoModePlanning.stuckVideoShouldReprepare (characterization-locked):
        // ONLY STATE_IDLE counts as stuck — BUFFERING is a normal rebuffer (0.6.161) — and at most
        // one re-prepare per id per 30s.
        if (!VideoModePlanning.stuckVideoShouldReprepare(
                videoModeOn = service._videoMode.value,
                videoUrlPresent = !service._videoUrl.value.isNullOrEmpty(),
                playWhenReady = service.player.playWhenReady,
                isStateIdle = state == Player.STATE_IDLE,
                currentIdMatchesVideoMediaId = id == service.videoModeMediaId,
                msSinceLastAttempt = now - last
            )
        ) return
        videoStuckRecoveryAttemptedAt[id] = now
        Timber.tag(MusicService.TAG).w("Video stuck in IDLE — re-preparing $id")
        val playing = service.player.playWhenReady
        service.player.prepare()
        service.player.playWhenReady = playing
    }

    /** Resolve the current track's muxed video URL and swap its source in-place (audio is never stopped). */
    internal fun applyVideoToCurrent(
        armModeWhenReady: Boolean = false,
        swapGeneration: Int = videoSwapGeneration.get(),
        forceExplicit: Boolean = false,
        keepVideoOnFailure: Boolean = false,
    ) {
        val item = service.player.currentMediaItem ?: return
        val id = item.mediaId
        // Casting: the TV plays the video; never build a second, local video pipeline on the phone.
        if (isCastingNow()) {
            if (armModeWhenReady || forceExplicit) armVideoForCast()
            return
        }
        // 🔴 Un id que ya agotó la escalera NO se reintenta solo: se queda en audio y listo, que es
        // exactamente lo que él pidió (*"si detecta el error en video que pase al modo música y
        // listo"*). Sin esta guarda, cualquier re-armado — el sticky, un cambio de pista, el
        // pre-build — vuelve a arrancar el ciclo. Ver [videoFallbackGaveUp].
        if (id in videoFallbackGaveUp) {
            Timber.tag(MusicService.TAG).d("Video gave up for ${id.take(11)} — staying on audio")
            disarmVideoModeKeepAudio()
            return
        }
        // Restore any OTHER tracked video items (the previous track, or a stale pre-built one) to audio;
        // the current id is about to be (re)swapped to video below.
        restoreVideoTracksExcept(id)

        // Decision tree lives in VideoModePlanning (RONDA 3 FASE B paso 2): the service snapshots
        // everything the tree reads, the pure core picks the branch, the service runs the effects.
        val snapshot = VideoModePlanning.ApplySnapshot(
            podcastVideoUrl = service.player.currentMetadata?.podcastVideoUrl,
            exportedVideoUri = exportedMuxedVideoUri(id),
            registeredExportedMissingFile = isRegisteredExportedVideoMissingFile(id),
            isHttpOrLocalId = id.startsWith("http", ignoreCase = true) || id.isLocalMediaId(),
            forceExplicit = forceExplicit,
            isVideoSong = service.player.currentMetadata?.isVideoSong == true,
            offlineOnly = service.dataStore.get(OfflineModeKey, false),
            videoDownloaded = isVideoDownloadComplete(id),
            // Owner 2026-10-20: a video-only URL (the speculative prefetch) cannot be used for an id whose song audio
            // is refused — the merged audio half would fail again. Only a muxed (picture + sound) URL survives.
            cachedUrl = VideoModePlanning.cachedVideoUrl(MusicService.videoUrlCache[id], System.currentTimeMillis())
                ?.takeIf { SongModePlanning.cachedVideoUsable(SongModeAvailability.isBlocked(id), id in newPipeMuxedVideoIds) },
            armModeWhenReady = armModeWhenReady,
            videoModeOn = service._videoMode.value,
            muxedFlagForId = id in newPipeMuxedVideoIds,
            offlineCacheUri = offlineVideoCacheUri(id),
        )
        // CACHE-FIRST VIDEO (owner directive 2026-09-13): a video already COMPLETE in the listen cache
        // plays from disk — no PipePipe/InnerTube resolve, no network, works offline — whenever this
        // call would show video at all. Downloads, exports and podcast videos keep their own branches.
        val wouldShowVideo = snapshot.videoModeOn || armModeWhenReady || forceExplicit
        // Row 936: where the TV asks 1080, only a 1080 copy stands in for the resolve — not one saved while it asked
        // 720/480; that one is still played if no stream resolves (below). Offline-only mode and the data saver keep
        // serving any copy, as before.
        val fullHdOnly = wouldShowVideo && !snapshot.offlineOnly && !service.dataSaverEnabled && tvAsksFullHd()
        // Owner 2026-12-08: a height chosen on the phone is served from disk in that height, else in a taller one (row 1964);
        // Auto: any copy, as before.
        val chosenHeightOnly = if (wouldShowVideo && !snapshot.offlineOnly && !service.dataSaverEnabled &&
            !iad1tya.echo.music.utils.DeviceForm.isTelevision(service) && chosenPhoneVideoHeight() > 0
        ) {
            phoneVideoHeight()
        } else {
            null
        }
        if (wouldShowVideo &&
            snapshot.podcastVideoUrl.isNullOrEmpty() &&
            snapshot.exportedVideoUri.isNullOrEmpty() &&
            !snapshot.videoDownloaded &&
            !snapshot.isHttpOrLocalId
        ) {
            // ⚠️ Y SOLO si este id no ha fallado ya. Los bytes en disco son un CONTENEDOR concreto: si
            // reventaron una vez, volver a servirlos es repetir el intento — y este camino corre ANTES
            // de la escalera, así que era la tercera pata del bucle infinito de su log. Además no
            // conoce el itag, con lo que ni siquiera dejaba aprender la exclusión (`failedItag=null`
            // en cada vuelta). Ver [videoFallbackGaveUp].
            videoCopyOnDisk(id, fullHdOnly, chosenHeightOnly)?.let { (diskUrl, muxed) ->
                Timber.tag(MusicService.TAG).i("Video mode: served from listen cache (no resolve)")
                noteDiskCopy(id, diskUrl, muxed)
                if (armModeWhenReady) service._videoMode.value = true
                swapToVideo(id, diskUrl, isMuxed = muxed)
                return
            }
        }
        when (val action = VideoModePlanning.decideApply(snapshot)) {
            VideoModePlanning.ApplyAction.NoOp -> return
            VideoModePlanning.ApplyAction.DisarmKeepAudio -> {
                // No video possible for this item (direct/local track, or a YouTube track that is
                // not a video song while sticky video is armed): drop to audio cleanly — no failed
                // resolution toast and no stuck spinner over the cover.
                disarmVideoModeKeepAudio()
                return
            }
            is VideoModePlanning.ApplyAction.DisarmMissingExportedFile -> {
                Timber.tag(MusicService.TAG).w("Exported video file missing/moved for $id — not attempting online resolve")
                if (action.showToast) {
                    Toast.makeText(service, "Video no encontrado — puede que se haya movido o eliminado", Toast.LENGTH_SHORT).show()
                }
                disarmVideoModeKeepAudio()
                return
            }
            is VideoModePlanning.ApplyAction.DisarmOfflineNotDownloaded -> {
                if (action.showToast) {
                    Toast.makeText(
                        service,
                        service.getString(R.string.error_offline_not_downloaded),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                disarmVideoModeKeepAudio()
                return
            }
            is VideoModePlanning.ApplyAction.Swap -> {
                if (action.armModeFirst) {
                    service._videoMode.value = true
                }
                if (action.url == snapshot.cachedUrl) {
                    service.videoSwapMark("applyVideoToCurrent: URL cache HIT")
                }
                swapToVideo(id, action.url, isMuxed = action.isMuxed)
                return
            }
            VideoModePlanning.ApplyAction.LiveResolve -> {
                // Fall through to the live resolve below — audio keeps playing during resolve.
            }
        }
        service.videoSwapMark("applyVideoToCurrent: URL cache MISS → live resolve")
        service.swapLogPath("rebuild+resolve")
        // Keep playing audio during resolve when arming lazily; spinner only if already in video mode.
        if (!armModeWhenReady && !keepVideoOnFailure) {
            service._videoUrl.value = null  // spinner while resolving
        }
        service.scope.launch(Dispatchers.IO) {
            val maxH = videoModeMaxHeight
            val attemptBefore = videoFormatAttempts[id]
            val attempt = attemptBefore ?: 0
            // T14: the first try of an id the next video's prefetch is resolving right now takes that prefetch's URL.
            val prefetched = if (attempt == 0) awaitNextVideoPrefetch(id) else null
            // Row 1272 (third review): a speculative resolve that found nothing does NOT shorten the ladder — it starts at
            // `attempt` (0 on a first try) as always: the best picture and a video never lost outweigh the seconds saved.
            val outcome = prefetched?.let { LadderOutcome(it, null) } ?: resolveVideoDownTheLadder(id, maxH, attempt)
            val resolved = outcome.resolved
            withContext(Dispatchers.Main) {
                videoFallbackInFlight.remove(id)
                if (videoSwapGeneration.get() != swapGeneration) return@withContext
                if (service.player.currentMediaItem?.mediaId != id) return@withContext
                if (resolved == null && keepVideoOnFailure) {
                    if (attemptBefore == null) videoFormatAttempts.remove(id) else videoFormatAttempts[id] = attemptBefore
                    return@withContext
                }
                if (resolved == null) {
                    // Row 936: the smaller listen-cache copy a Full HD TV passed over above still plays — the video is
                    // never given up for good while a copy of it sits on disk (a video-only one only if the song's own
                    // audio is not refused, as for the URL cache).
                    val listenCopy = if (fullHdOnly || chosenHeightOnly != null) {
                        service.fullyCachedVideoUri(id) { itag -> itag !in excludedVideoItags[id].orEmpty() }
                            ?.takeIf { SongModePlanning.cachedVideoUsable(SongModeAvailability.isBlocked(id), it.second) }
                    } else {
                        null
                    }
                    if (listenCopy != null) {
                        if (armModeWhenReady || service._videoMode.value) {
                            val (diskUrl, muxed) = listenCopy
                            Timber.tag(MusicService.TAG).i("Video mode: no stream resolved — served the smaller listen-cache copy")
                            noteDiskCopy(id, diskUrl, muxed)
                            if (armModeWhenReady) service._videoMode.value = true
                            swapToVideo(id, diskUrl, isMuxed = muxed)
                        }
                        return@withContext
                    }
                    // The ladder was exhausted on the FIRST-EVER attempt for this id (as opposed to
                    // retryVideoWithAnotherFormat below, which handles a mid-playback failure) — either
                    // way, no source has a usable format, so remember it the same way.
                    // Row 1048: not when the network failed — that says nothing about this video's formats.
                    // InnerTube's «no internet» arrives as a StreamResolutionException whose CAUSE is the connectivity error.
                    val networkFailed = !service.hasLiveInternetConnection() || outcome.innerTubeError is java.io.IOException ||
                        outcome.innerTubeError?.let { PlaybackErrorClassifier.isConnectivityCause(it) } == true
                    // The TV keeps its previous behaviour in this beta (owner's rule).
                    if (!networkFailed || iad1tya.echo.music.utils.DeviceForm.isTelevision(service)) markVideoFormatIncompatible(id)
                    // The TV keeps its previous behaviour in this beta (owner's rule).
                    if (armModeWhenReady && snapshot.videoModeOn && !iad1tya.echo.music.utils.DeviceForm.isTelevision(service)) {
                        // Row 1048: the next video of a list (video mode already on) found no stream — back to the song
                        // with the usual notice, never video mode with no picture for good.
                        disarmVideoModeKeepAudio()
                        Toast.makeText(service, service.getString(R.string.video_unavailable_back_to_audio), Toast.LENGTH_SHORT).show()
                    }
                    if (!armModeWhenReady) {
                        disarmVideoModeKeepAudio()
                        if (SongModeAvailability.isBlocked(id)) {
                            // Owner 2026-10-20: the song audio was refused AND no muxed video exists: this one is really
                            // unplayable. Same road as before the fallback existed (one notice + skip), not «Video falló».
                            service.silentVideoEntry = false
                            iad1tya.echo.music.utils.UnavailableSongs.recordFailure(id)
                            service.handleUnresolvableSong(id, null)
                            return@withContext
                        }
                        val ex = outcome.innerTubeError
                        val reason = ex?.let { "${it.javaClass.simpleName}: ${it.message}" } ?: "sin formato de video"
                        Toast.makeText(service, "Video falló — $reason", Toast.LENGTH_LONG).show()
                    }
                    return@withContext
                }
                MusicService.videoUrlCache[id] = resolved.url to VideoModePlanning.videoUrlCacheExpiry(System.currentTimeMillis())
                if (chosenHeightOnly != null) {
                    resolved.itag?.let { VideoModePlanning.VIDEO_ITAG_HEIGHTS[it] }?.let { phoneResolvedHeights[id] = chosenHeightOnly to it }
                }
                if (armModeWhenReady) {
                    service._videoMode.value = true
                } else if (!service._videoMode.value) {
                    return@withContext
                }
                swapToVideo(id, resolved.url, isMuxed = resolved.isMuxed)
            }
        }
    }

    /**
     * The complete listen-cache copy that plays [id] with no resolve (its never-fetched URL, muxed or not); null = none serves.
     * Never one whose format already failed (attempt 0 is the resolve that worked), nor a video-only one with the song's audio refused.
     */
    private fun videoCopyOnDisk(id: String, fullHdOnly: Boolean, chosenHeightOnly: Int?): Pair<String, Boolean>? {
        if ((videoFormatAttempts[id] ?: 0) > 0 || !excludedVideoItags[id].isNullOrEmpty()) return null
        val resolvedHeight = phoneResolvedHeights[id]?.takeIf { it.first == chosenHeightOnly }?.second
        val songRefused = SongModeAvailability.isBlocked(id)
        val onDisk = service.fullyCachedVideoItags(id)
            .filter { SongModePlanning.cachedVideoUsable(songRefused, it in MusicService.MUXED_VIDEO_ITAGS) }
        val deviceCap = VideoModePlanning.heightCapForDim(phoneMaxVideoDim())
        val itag = VideoModePlanning.diskCopyItag(onDisk, fullHdOnly, chosenHeightOnly, resolvedHeight, deviceCap) ?: return null
        return "${MusicService.LISTEN_CACHE_VIDEO_URL}$itag" to (itag in MusicService.MUXED_VIDEO_ITAGS)
    }

    /**
     * Row 1964: the disk copy [diskUrl] is what plays [id] now. If it fails, its format is the one excluded (not the last one
     * resolved), and the muxed flag is its own: a URL of the other kind is dropped so the flag is never read for it.
     */
    internal fun noteDiskCopy(id: String, diskUrl: String, muxed: Boolean) {
        diskUrl.substringAfter("itag=").toIntOrNull()?.let { videoItagForId[id] = it }
        MusicService.videoUrlCache.remove(id)
        if (muxed) newPipeMuxedVideoIds.add(id) else newPipeMuxedVideoIds.remove(id)
    }

    /** Row 1964: [videoCopyOnDisk] under the settings of this moment, as [applyVideoToCurrent] would take it. */
    internal fun videoCopyOnDiskNow(id: String): Pair<String, Boolean>? {
        val anyCopy = service.dataSaverEnabled || service.dataStore.getNonBlocking(OfflineModeKey, false)
        val chosen = !anyCopy && !iad1tya.echo.music.utils.DeviceForm.isTelevision(service) && chosenPhoneVideoHeight() > 0
        return videoCopyOnDisk(id, !anyCopy && tvAsksFullHd(), if (chosen) phoneVideoHeight() else null)
    }

    /** Un formato de video resuelto. [itag] es null cuando la fuente (InnerTube) no lo expone. */
    internal data class ResolvedVideo(val url: String, val isMuxed: Boolean, val itag: Int?)

    private class LadderOutcome(val resolved: ResolvedVideo?, val innerTubeError: Throwable?)

    /**
     * Baja por la escalera de [VideoFormatFallback] desde [startAttempt] hasta que un peldaño devuelva
     * URL, y deja anotado en qué peldaño se quedó — para que el siguiente fallo siga bajando en vez de
     * repetir el mismo formato, que es justo lo que hacía antes.
     *
     * Bloquea: llámese solo desde [Dispatchers.IO].
     */
    private suspend fun resolveVideoDownTheLadder(id: String, maxH: Int?, startAttempt: Int): LadderOutcome {
        var innerTubeError: Throwable? = null

        fun pipePipe(exclude: Set<Int>, forceMuxed: Boolean): ResolvedVideo? =
            YTPlayerUtils.adaptiveVideoStreamNewPipe(id, service.connectivityManager, maxH, exclude, forceMuxed)
                .getOrNull()
                ?.takeIf { it.url.isNotEmpty() }
                ?.let { ResolvedVideo(it.url, it.isMuxed, it.itag) }

        fun pipePipeBroadFormat(exclude: Set<Int>): ResolvedVideo? {
            val hasHardwareDecoder = HardwareVideoDecoders.supportsHardwareDecode(HardwareVideoDecoders.MIME_VP9) ||
                HardwareVideoDecoders.supportsHardwareDecode(HardwareVideoDecoders.MIME_AV1)
            if (!hasHardwareDecoder) return null
            return YTPlayerUtils.adaptiveVideoStreamNewPipeBroadFormat(id, service.connectivityManager, maxH, exclude)
                .getOrNull()
                ?.takeIf { it.url.isNotEmpty() }
                ?.let { ResolvedVideo(it.url, it.isMuxed, it.itag) }
        }

        suspend fun innerTube(): ResolvedVideo? {
            var result = runCatching { YTPlayerUtils.videoStreamUrlDiag(id, service.connectivityManager, maxH) }
                .getOrElse { Result.failure(it) }
            // TV robustness: if 1080p video-only selection failed at runtime, fall back to the default
            // (720p) resolution so video mode never black-screens (no regression vs. phone/tablet).
            if (VideoModePlanning.shouldRetryWithoutHeightCap(maxH, result.getOrNull())) {
                result = runCatching { YTPlayerUtils.videoStreamUrlDiag(id, service.connectivityManager, null) }
                    .getOrElse { Result.failure(it) }
            }
            result.exceptionOrNull()?.let { innerTubeError = it }
            // InnerTube devuelve video-only mezclable: un muxed heredado envenenaría la mezcla de audio.
            return result.getOrNull()?.takeIf { it.isNotEmpty() }?.let { ResolvedVideo(it, isMuxed = false, itag = null) }
        }

        var attempt = startAttempt
        val songBlocked = SongModeAvailability.isBlocked(id)
        while (true) {
            val source = VideoFormatFallback.sourceForAttempt(attempt) ?: break
            // Owner 2026-10-20: with the song audio of this id refused by the music clients, every video-only rung
            // would merge back the SAME broken audio (the log's endless «ladder exhausted» loop). Only the
            // progressive rung (audio inside the file) can work, so the others are skipped without a request.
            if (!SongModePlanning.ladderSourceAllowed(source, songBlocked)) {
                attempt++
                continue
            }
            val excluded = excludedVideoItags[id].orEmpty()
            val resolved = when (source) {
                // El camino rápido de siempre — PipePipe/ANDROID_VR, sin quemar, una sola extracción —
                // pero YA respetando los itags que reventaron en plays anteriores de esta sesión.
                VideoFormatFallback.Source.PIPEPIPE_ADAPTIVE -> pipePipe(excluded, forceMuxed = false) ?: innerTube()
                VideoFormatFallback.Source.PIPEPIPE_ADAPTIVE_EXCLUDING -> pipePipe(excluded, forceMuxed = false)
                VideoFormatFallback.Source.INNERTUBE -> innerTube()
                VideoFormatFallback.Source.PIPEPIPE_MUXED -> pipePipe(excluded, forceMuxed = true)
                VideoFormatFallback.Source.PIPEPIPE_VP9_AV1 -> pipePipeBroadFormat(excluded)
            }
            if (resolved != null) {
                videoFormatAttempts[id] = attempt
                val pickedItag = resolved.itag
                if (pickedItag != null) videoItagForId[id] = pickedItag else videoItagForId.remove(id)
                if (resolved.isMuxed) newPipeMuxedVideoIds.add(id) else newPipeMuxedVideoIds.remove(id)
                Timber.tag(MusicService.TAG).i(
                    "Video mode: resolved via $source muxed=${resolved.isMuxed} itag=${resolved.itag} attempt=$attempt",
                )
                return LadderOutcome(resolved, innerTubeError)
            }
            attempt++
        }
        videoFormatAttempts[id] = VideoFormatFallback.MAX_ATTEMPTS
        Timber.tag(MusicService.TAG).w("Video mode: no format left for ${id.take(11)} (ladder exhausted)")
        return LadderOutcome(null, innerTubeError)
    }

    /**
     * El modo video acaba de reventar en [mediaId]: prueba OTRO formato en vez de dar la canción por
     * perdida. Devuelve `true` si hay un peldaño más (el audio vuelve a sonar al instante mientras el
     * siguiente formato se resuelve), `false` si la escalera se agotó y el llamante debe quedarse en
     * audio.
     *
     * Nunca salta de canción y nunca la marca como fallida: el audio de esta canción está perfecto —
     * lo único roto era el contenedor del video.
     */
    internal fun retryVideoWithAnotherFormat(mediaId: String): Boolean {
        if (!videoFallbackInFlight.add(mediaId)) {
            // El eco del mismo fallo (la fuente de video y la de audio del merge reportan por separado).
            Timber.tag(MusicService.TAG).d("Video fallback already in flight for ${mediaId.take(11)} — ignoring echo")
            return true
        }
        // Row 1964: a disk copy whose bytes were evicted says nothing against its format; the network may still give it.
        val evictedCopy = videoModeItems[mediaId]?.videoUrl?.startsWith(MusicService.LISTEN_CACHE_VIDEO_URL) == true &&
            videoItagForId[mediaId] !in service.fullyCachedVideoItags(mediaId)
        val failedItag = if (evictedCopy) null else videoItagForId[mediaId]
        val nextAttempt = (videoFormatAttempts[mediaId] ?: 0) + 1
        // RED DURA, independiente del peldaño: ver [VideoFormatFallback.HARD_TRY_CAP]. Esto es lo que
        // hace imposible el bucle de su log aunque el resto del estado se reinicie por un camino que
        // no haya previsto.
        val totalTries = videoFallbackTotalTries.merge(mediaId, 1, Int::plus) ?: 1
        if (totalTries > VideoFormatFallback.HARD_TRY_CAP) {
            videoFallbackInFlight.remove(mediaId)
            videoFallbackGaveUp.add(mediaId)
            markVideoFormatIncompatible(mediaId)
            Timber.tag(MusicService.TAG).w(
                "Video fallback HARD CAP for ${mediaId.take(11)} ($totalTries tries) — staying on audio",
            )
            return false
        }
        // Song audio refused for this id (SongModeAvailability): only the progressive rung can still work, so "is there a
        // next rung" must count only the allowed ones — otherwise the ladder would spin through rungs that are skipped.
        val songBlocked = SongModeAvailability.isBlocked(mediaId)
        val rungLeft = if (songBlocked) {
            (nextAttempt until VideoFormatFallback.MAX_ATTEMPTS).any {
                VideoFormatFallback.sourceForAttempt(it)?.let { src -> SongModePlanning.ladderSourceAllowed(src, true) } == true
            }
        } else {
            VideoFormatFallback.hasNextSource(nextAttempt)
        }
        if (!rungLeft) {
            videoFallbackInFlight.remove(mediaId)
            // AGOTADO de verdad: se RECUERDA. `exitVideoMode` limpia el contador de intentos, así que
            // sin esta marca la siguiente re-entrada empezaría en attempt=1 — el bucle infinito de su
            // log. Ver [videoFallbackGaveUp].
            videoFallbackGaveUp.add(mediaId)
            markVideoFormatIncompatible(mediaId)
            Timber.tag(MusicService.TAG).w("Video fallback exhausted for ${mediaId.take(11)} — staying on audio")
            return false
        }
        val excluded = VideoFormatFallback.exclusionsAfter(excludedVideoItags[mediaId].orEmpty(), failedItag)
        excludedVideoItags[mediaId] = excluded
        videoFormatAttempts[mediaId] = nextAttempt
        Timber.tag(MusicService.TAG).i(
            "VIDEO_FALLBACK id=${mediaId.take(11)} failedItag=$failedItag excluded=$excluded " +
                "next=${VideoFormatFallback.sourceForAttempt(nextAttempt)} attempt=$nextAttempt",
        )
        MusicService.videoUrlCache.remove(mediaId)
        // T21 (registry row 983, part 1): the next rung extracts afresh, as before the shared extraction existed.
        YTPlayerUtils.forgetNewPipeStreams(mediaId)
        newPipeMuxedVideoIds.remove(mediaId)
        videoItagForId.remove(mediaId)
        service.resetRetryCount(mediaId)
        // Volver a AUDIO ya mismo: la canción no puede callarse mientras se busca otro formato.
        // (Salvo si el audio de canción de este id está rechazado: volver a él solo repetiría el error.)
        if (!songBlocked) restoreVideoTracksExcept(null)
        // Seguimos armados — el usuario pidió video y lo va a tener en cuanto un formato entre.
        //
        // `stickyVideoPreferred` NO se toca aquí: ponerlo a true era la primera pata del bucle
        // infinito de su log — al agotarse la escalera y salir a audio, el sticky volvía a armar vídeo
        // enseguida. El sticky existe para que una pista intermedia SIN vídeo no rompa la cadena de
        // una lista de vídeos; no tiene nada que ver con reintentar la MISMA pista, que es lo de aquí.
        // Row 566: a retry with another format is automatic, so it must not pop the full player open again (owner 2026-10-31: «de la nada
        // se abre el reproductor»; tablet/phone log: four PLAYER_EXPAND videoModeOn in six seconds inside a video-fallback loop). The user's
        // own tap on Video already opened it once.
        service.silentVideoEntry = true
        service._videoMode.value = true
        service._videoUrl.value = null
        val generation = videoSwapGeneration.incrementAndGet()
        applyVideoToCurrent(armModeWhenReady = false, swapGeneration = generation, forceExplicit = true)
        return true
    }

    /** Drop video chrome and keep audio. Safe to call when downloads were never paused. */
    private fun disarmVideoModeKeepAudio() {
        videoFallbackInFlight.clear()
        service._videoMode.value = false
        service._videoUrl.value = null
        resumeOfflineDownloadsAfterVideoPlayback()
        if (!service.isCrossfading) service.scheduleCrossfade() // row 2284: aligning the video called it off
    }

    /** Swap the current item's source URI to [url] (the muxed stream) so the factory builds a video source
     * rendered on the main player. Keeps position + play state. */
    private fun swapToVideo(id: String, url: String, isMuxed: Boolean = false) {
        videoFallbackInFlight.remove(id)
        // The FIRST entry (the item still plays plain audio): keep the audio running while a pre-player buffers the video,
        // and publish it when ready — no halt. A retry / re-swap of an item that already is a video item rebuilds, as before.
        if (!videoModeItems.containsKey(id)) {
            val gen = videoSwapGeneration.get()
            val tookOver = service.beginSeamlessVideoSwap(id, url, isMuxed) {
                if (videoSwapGeneration.get() == gen &&
                    service._videoMode.value &&
                    service.player.currentMediaItem?.mediaId == id
                ) {
                    if (url.startsWith("http", ignoreCase = true) && !url.startsWith(MusicService.LISTEN_CACHE_VIDEO_URL) &&
                        (service.seamlessEntryLostNetwork() || !service.hasLiveInternetConnection()) &&
                        !iad1tya.echo.music.utils.DeviceForm.isTelevision(service)
                    ) {
                        // Row 1048: music first — with no network, the rebuild onto a stream that cannot load would stop the song.
                        disarmVideoModeKeepAudio()
                        Toast.makeText(service, service.getString(R.string.video_unavailable_back_to_audio), Toast.LENGTH_SHORT).show()
                    } else {
                        swapToVideoRebuild(id, url, isMuxed)
                    }
                }
            }
            if (tookOver) return
        }
        swapToVideoRebuild(id, url, isMuxed)
    }

    /** The rebuild: replace the item's source in place and prepare — the audio refills its start gate (a short cut). */
    private fun swapToVideoRebuild(id: String, url: String, isMuxed: Boolean) {
        videoFallbackInFlight.remove(id)
        service.videoSwapMark("swapToVideo entry")
        val idx = service.player.currentMediaItemIndex
        val item = service.player.currentMediaItem ?: return
        if (item.mediaId != id) return
        // Prefer a previously-captured original audio URI (pre-built entry or preload map) so we never store
        // the video URL itself as the "audio" URI for an item that is already showing video.
        val origUri = videoModeItems[id]?.originalAudioUri
            ?.takeUnless { it.contains("googlevideo.com", ignoreCase = true) }
            ?: preloadedVideoOriginalUris.remove(id)
                ?.takeUnless { it.contains("googlevideo.com", ignoreCase = true) }
            ?: item.localConfiguration?.uri?.toString()
                ?.takeUnless { it.contains("googlevideo.com", ignoreCase = true) }
            ?: id
        service.videoModeOriginalUri = origUri
        service.videoModeMediaId = id
        // Podcast video is a single muxed stream (has audio) → don't merge a 2nd audio; YouTube is video-only.
        service.videoModeIsMuxedPodcast = isMuxed
        // Register in the shared map so createMediaSource builds this item's video+audio source (the map, not
        // the single id, is now authoritative there).
        videoModeItems[id] = VideoTrackState(url, origUri, isMuxed)

        val playing = service.player.playWhenReady
        val sameUri = item.localConfiguration?.uri?.toString() == url

        // Muxed local/export: audio path often already points at this same file via ResolvingDataSource.
        // Early-return without rebuild left videoModeItems set but the player still on the audio factory
        // → surface stayed black / toggle looked like "needs internet". Always rebuild for muxed.
        if (sameUri && !isMuxed) {
            service._videoUrl.value = url
            if (playing) service.player.playWhenReady = true
            // Only re-prepare from IDLE. Calling prepare() while BUFFERING restarts the pipeline and
            // looks like "se traba / buffering y al rato sigue" (same class of bug as maybeRecoverStuckVideo).
            if (playing && service.player.playbackState == Player.STATE_IDLE) {
                service.player.prepare()
                service.player.playWhenReady = true
            }
            pauseOfflineDownloadsForVideoPlayback()
            scheduleVideoStuckRecoveryCheck()
            return
        }

        val pos = service.player.currentPosition
        // Tag forces MediaItem inequality when URI is unchanged (muxed export already playing as audio).
        // For muxed swaps this used to be a bare string, which made MediaItem.metadata (tag as? MediaMetadata)
        // return null downstream — the queue list, mini player and QueueMenu all read that accessor for
        // title/artist/thumbnail/duration, so they went blank/crashed. Force inequality via a nonce on the
        // REAL metadata object instead, so every real field stays intact.
        val videoItem = item.buildUpon()
            .setUri(url)
            // VIDEO CACHE KEY (2026-09-05, the "No media id" crash from the owner's log): the
            // old setCustomCacheKey(null) kept the video out of the audio's downloadCache key
            // (audit FASE 2-B #1) but ALSO killed the resolver's identity — dataSpec.key was
            // null and the load crashed with IllegalStateException: No media id, which is what
            // broke video mode on the S26 (log 13:40/15:06 "Instant-video pre-player error").
            // The dedicated "yt-video-<videoId>" key keeps the bytes OUT of the audio key
            // (different namespace) while giving the resolver a stable id (the resolver strips
            // the prefix — see createDataSourceFactory) AND making the video cache actually
            // readable on replay (the 2026-09-04 audit found the old rotating-URL keys were a
            // write-only ghost: every view re-downloaded the whole video).
            .setCustomCacheKey("yt-video-${item.mediaId}")
            .setTag(
                if (isMuxed) item.metadata?.copy(videoSwapNonce = System.nanoTime()) ?: item.localConfiguration?.tag
                else item.localConfiguration?.tag
            )
            .build()
        service.markSourceSwap()
        service.player.replaceMediaItem(idx, videoItem)
        // Video swap: seek keyframe-aligned (CLOSEST_SYNC) so the first video frame decodes sooner — an EXACT
        // seek must decode every frame from the previous keyframe up to pos before it can show anything.
        // Restored to DEFAULT (EXACT) immediately so ONLY this swap seek is keyframe-aligned; all audio seeks
        // stay exact. In practice capable-only: video mode is force-off in High-Performance Mode. Audio-only
        // playback never reaches swapToVideo, so the audio path is byte-identical.
        service.player.setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
        service.player.seekTo(idx, pos)
        service.player.setSeekParameters(androidx.media3.exoplayer.SeekParameters.DEFAULT)
        // Muxed same-URI rebuild must prepare even from READY so ProgressiveMediaSource takes over.
        // YouTube (different URI, same tag/mediaId) also requires prepare() so ExoPlayer actually
        // recreates the MediaPeriod instead of ignoring the URI change on the active window.
        service.player.prepare()
        service._videoUrl.value = url
        pauseOfflineDownloadsForVideoPlayback()
        scheduleVideoStuckRecoveryCheck()
        // Keep playWhenReady as the user left it. A previous "wait for 2.5s buffered" gate set
        // playWhenReady=false, which (a) stopped playback for several seconds on every enter and
        // (b) was then captured by exitVideoMode as "user paused" so the next enter never resumed
        // and the cover overlay never received onRenderedFirstFrame.
        if (playing) {
            service.player.playWhenReady = true
        }
    }

    /**
     * Restore tracked video items (wherever they sit in the queue) back to their normal audio source,
     * EXCEPT [keepId] (the one that should stay a video source). Pass null to restore ALL (leaving video
     * mode). Only the CURRENT item, if restored, does a prepare(); non-current items are replaced in place
     * with no effect on the running track. Keeps the single-field bookkeeping consistent with what remains.
     */
    internal fun restoreVideoTracksExcept(keepId: String?) {
        val toRestore = videoModeItems.keys.filter { it != keepId }
        for (vid in toRestore) {
            val state = videoModeItems.remove(vid) ?: continue
            // YouTube audio items use the mediaId as URI. If we lost originalAudioUri (rapid
            // toggles storing the video URL as "original"), fall back to the id so restore still
            // leaves a resolvable audio source instead of a googlevideo URI with videoMode off.
            val origUri = state.originalAudioUri
                ?.takeUnless { it.contains("googlevideo.com", ignoreCase = true) }
                ?: vid.takeUnless { it.startsWith("http", ignoreCase = true) || it.isLocalMediaId() }
                ?: continue
            for (i in 0 until service.player.mediaItemCount) {
                val it = runCatching { service.player.getMediaItemAt(i) }.getOrNull() ?: continue
                if (it.mediaId == vid) {
                    val isCurrent = i == service.player.currentMediaItemIndex
                    val pos = if (isCurrent) service.player.currentPosition else 0L
                    val playing = service.player.playWhenReady
                    if (isCurrent) service.markSourceSwap()
                    service.player.replaceMediaItem(i, it.buildUpon().setUri(origUri).build())
                    if (isCurrent) {
                        service.player.seekTo(i, pos)
                        service.player.playWhenReady = playing
                        service.player.prepare()
                    }
                    break
                }
            }
        }
        val kept = keepId?.let { videoModeItems[it] }
        if (kept != null) {
            service.videoModeMediaId = keepId
            service.videoModeOriginalUri = kept.originalAudioUri
            service.videoModeIsMuxedPodcast = kept.isMuxedPodcast
        } else {
            service.videoModeMediaId = null
            service.videoModeOriginalUri = null
            service.videoModeIsMuxedPodcast = false
        }
    }

    /**
     * AUTO-ADVANCE fast path: pre-build the UPCOMING item ([nextIdx]/[nextId]) as a video (Merging) source
     * BEFORE it becomes current, so the auto-advance transition needs NO replaceMediaItem/prepare on the
     * running track (that in-place rebuild forced STATE_BUFFERING → the brief stop). We resolve the next
     * track's video URL (reusing videoUrlCache) and, on the main thread, replace ONLY the next (non-current)
     * item's URI with the video URL + register it in [videoModeItems] so createMediaSource builds video+audio
     * directly when media3 preloads/plays that window.
     *
     * Fully guarded so it can never regress audio or the on-demand toggle: only genuine YouTube video songs,
     * NEVER the current/running item, and a graceful no-op if resolution fails or the queue moved — in which
     * case the transition simply falls back to the on-demand swap (applyVideoToCurrent → brief spinner).
     */
    internal fun prebuildNextVideoItem(nextIdx: Int, nextId: String) {
        if (nextId.isEmpty() || nextId.isLocalMediaId() || nextId.startsWith("http", ignoreCase = true)) return
        if (videoModeItems.containsKey(nextId)) return // already pre-built as video
        // Local exported MP4 — no network; register as muxed before the YT path.
        val exportedNext = exportedMuxedVideoUri(nextId)
        if (!exportedNext.isNullOrEmpty()) {
            val item = runCatching { service.player.getMediaItemAt(nextIdx) }.getOrNull() ?: return
            if (item.mediaId != nextId) return
            val origUri = item.localConfiguration?.uri?.toString()
            videoModeItems[nextId] = VideoTrackState(exportedNext, origUri, true)
            if (origUri != exportedNext) {
                service.player.replaceMediaItem(
                    nextIdx,
                    item.buildUpon()
                        .setUri(exportedNext)
                        .setTag(item.metadata?.copy(videoSwapNonce = System.nanoTime()) ?: item.localConfiguration?.tag)
                        .build(),
                )
            }
            return
        }
        // Only genuine YouTube VIDEO songs can be shown as merged video-only + audio. Anything else
        // (audio-only song, podcast, non-video) falls back to the on-demand path at its own transition.
        val nextMeta = runCatching { service.player.getMediaItemAt(nextIdx).metadata }.getOrNull()
        if (nextMeta?.isVideoSong != true) return
        if (!prebuildingIds.add(nextId)) return // a resolve for this id is already in flight
        service.scope.launch(Dispatchers.IO) {
            try {
                val maxH = videoModeMaxHeight
                var muxed = nextId in newPipeMuxedVideoIds
                var url = MusicService.videoUrlCache[nextId]?.takeIf { it.second > System.currentTimeMillis() }?.first
                if (url.isNullOrEmpty()) {
                    // PipePipe FIRST (mirrors applyVideoToCurrent): the fast, unburned SimpMusic
                    // provider — InnerTube only as fallback for devices where it still resolves.
                    val picked = YTPlayerUtils
                        .adaptiveVideoStreamNewPipe(
                            nextId,
                            service.connectivityManager,
                            maxH,
                            // El pre-build tampoco puede volver a elegir un formato que ya reventó:
                            // sería dejar armada la misma bomba para el auto-avance.
                            excludeItags = excludedVideoItags[nextId].orEmpty(),
                        )
                        .getOrNull()
                    if (picked != null && picked.url.isNotEmpty()) {
                        url = picked.url
                        muxed = picked.isMuxed
                        videoItagForId[nextId] = picked.itag
                        if (muxed) newPipeMuxedVideoIds.add(nextId) else newPipeMuxedVideoIds.remove(nextId)
                    } else {
                        url = runCatching { YTPlayerUtils.videoStreamUrl(nextId, service.connectivityManager, maxH) }.getOrNull()
                        // TV robustness: if 1080p came back empty, fall back to the default resolution.
                        if (url.isNullOrEmpty() && maxH != null) {
                            url = runCatching { YTPlayerUtils.videoStreamUrl(nextId, service.connectivityManager, null) }.getOrNull()
                        }
                        if (!url.isNullOrEmpty()) {
                            muxed = false
                            newPipeMuxedVideoIds.remove(nextId)
                        }
                    }
                }
                val resolved = url
                if (resolved.isNullOrEmpty()) return@launch
                MusicService.videoUrlCache[nextId] = resolved to VideoModePlanning.videoUrlCacheExpiry(System.currentTimeMillis())
                withContext(Dispatchers.Main) {
                    // Re-validate on the main thread: still in video mode, the target is still the NEXT item
                    // (never the current/running one — that would re-introduce the stall), not already built.
                    if (!service._videoMode.value) return@withContext
                    if (videoModeItems.containsKey(nextId)) return@withContext
                    val idx = service.player.nextMediaItemIndex
                    if (idx == C.INDEX_UNSET || idx == service.player.currentMediaItemIndex) return@withContext
                    val item = runCatching { service.player.getMediaItemAt(idx) }.getOrNull() ?: return@withContext
                    if (item.mediaId != nextId) return@withContext
                    val origUri = item.localConfiguration?.uri?.toString()
                    // Register FIRST so the createMediaSource triggered by replaceMediaItem sees the video
                    // state and builds video+audio (not audio-only — the earlier pre-swap failure).
                    videoModeItems[nextId] = VideoTrackState(resolved, origUri, muxed)
                    if (origUri != resolved) {
                        // Replace ONLY the upcoming (non-current) item → no STATE_BUFFERING on the running track.
                        // Dedicated yt-video-<id> key (2026-09-05 "No media id" crash + ghost video
                        // cache — same cure as swapToVideo: stable identity for the resolver, video
                        // bytes under their own readable cache key, never the audio downloadCache one).
                        service.player.replaceMediaItem(
                            idx,
                            item.buildUpon().setUri(resolved).setCustomCacheKey("yt-video-$nextId").build(),
                        )
                    }
                }
            } finally {
                prebuildingIds.remove(nextId)
            }
        }
    }

    /**
     * Speculatively resolve the CURRENT track's video URL into [MusicService.videoUrlCache] so the first
     * toggle is instant. NEVER touches the player/audio graph — a failed resolve is swallowed and the toggle
     * still falls back to the live resolve exactly as today. Gated to avoid rate-limit / mid-song stutter:
     *   - video mode currently OFF
     *   - at most 8 speculative resolves per session (ALWAYS — never uncapped after first video use)
     *   - before first video use: capable devices only (not High-Performance / LOW / ULTRA), or a TV on an unmetered
     *     link with its player open (T14: there «Vídeo» is one press away; before, every start's first toggle was cold)
     *   - skip when audio stream resolve or cipher/PoToken is busy (mutex contention cuts audio)
     *   - skip when [iad1tya.echo.music.utils.ThermalManager.isHot]
     *   - a genuine YouTube VIDEO song (isVideoSong == true)
     */
    /** Postponed prefetch attempts per id (audio resolve was busy). Bounded: [MAX_PREFETCH_RETRIES] per id. */
    private val prefetchRetries = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /**
     * The audio resolve was busy: try the speculative video resolve again in a moment, 2 s / 4 s / 6 s later, at
     * most three times per id, and only while that track is still the current one in audio mode. Every guard of
     * [prefetchCurrentVideoUrl] runs again on each retry, so heat / data-saver / budget still win.
     */
    private fun schedulePrefetchRetry(id: String) {
        val attempt = prefetchRetries.merge(id, 1) { old, one -> old + one } ?: 1
        if (attempt > MAX_PREFETCH_RETRIES) return
        service.scope.launch {
            delay(PREFETCH_RETRY_STEP_MS * attempt)
            if (service.player.currentMediaItem?.mediaId == id && !service._videoMode.value) {
                prefetchCurrentVideoUrl()
            }
        }
    }

    /**
     * T21 (registry row 983, part 2 — owner 2026-12-06 «cuando pongo otra canción cuesta que empiece»): main thread.
     * The current song whose speculative video resolve waits for its first READY; null = nothing waits.
     */
    @Volatile private var prefetchAwaitsReadyId: String? = null

    /**
     * T21 (row 983, part 2): the track-change trigger of [prefetchCurrentVideoUrl]. A song that is not READY yet is
     * still starting: its video resolve (an extraction, cipher work and network) waits for [onCurrentTrackReady] instead
     * of competing with that start. Event-driven: no timer, no polling.
     */
    internal fun prefetchCurrentVideoUrlAfterReady(alreadyReady: Boolean) {
        if (alreadyReady) {
            prefetchAwaitsReadyId = null
            prefetchCurrentVideoUrl()
        } else {
            prefetchAwaitsReadyId = service.player.currentMediaItem?.mediaId
        }
    }

    /** T21 (row 983, part 2): main thread, on STATE_READY. Runs the video resolve that waited for this song to start. */
    internal fun onCurrentTrackReady() {
        val waiting = prefetchAwaitsReadyId ?: return
        prefetchAwaitsReadyId = null
        if (service.player.currentMediaItem?.mediaId == waiting) prefetchCurrentVideoUrl()
    }

    /** Row 1272: at most one waiter; it parks on the visibility flag (no polling) and re-runs every guard. */
    private var visibleWaiter: Job? = null

    /** Row 1272: [afterNextStop] = the screen went off while the activity is still started, so wait for the next onStart. */
    private fun prefetchWhenVisible(afterNextStop: Boolean = false) {
        if (visibleWaiter?.isActive == true) return
        visibleWaiter = service.scope.launch {
            if (afterNextStop) iad1tya.echo.music.utils.AppForeground.visible.first { !it }
            iad1tya.echo.music.utils.AppForeground.visible.first { it }
            // Done waiting: free the slot first, so a guard below that needs to wait again can leave a new waiter.
            visibleWaiter = null
            prefetchCurrentVideoUrl()
        }
    }

    internal fun prefetchCurrentVideoUrl() {
        // A toggle-to-video is only possible from audio; when already in video mode the swap has run.
        if (service._videoMode.value) return
        // DATA SAVER: no speculative video-URL resolves — the toggle resolves on demand instead.
        if (service.dataSaverEnabled) return
        // Heat: never start speculative cipher work on a thermally throttled device.
        if (iad1tya.echo.music.utils.ThermalManager.isHot.value) return
        // Row 1272: no toggle is possible with the app off screen; the current song is resolved when it comes back.
        if (!iad1tya.echo.music.utils.AppForeground.visible.value) {
            prefetchWhenVisible()
            return
        }
        if ((service.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager)?.isInteractive == false) {
            prefetchWhenVisible(afterNextStop = true)
            return
        }
        // Do not contend with the live audio resolve (loader thread) for shared WebView mutexes. A busy audio
        // resolve used to END the attempt for this track for good (the only trigger was the track transition,
        // which is exactly when the next song's audio is resolving) — so the toggle later paid a cold,
        // multi-second resolve. Now it only POSTPONES it (see [schedulePrefetchRetry]); decided below, once we
        // know the track is eligible at all.
        val audioBusy = service.audioStreamResolveInFlight.get() > 0 || YTPlayerUtils.isStreamResolveBusy
        // Cheap in-memory checks FIRST: bail on a non-video / local / direct-URL track BEFORE paying for the
        // PerformanceMode reads in the first-toggle gate below (those only matter for a genuine video song).
        val id = service.player.currentMediaItem?.mediaId ?: return
        // T21 (row 983, part 2): this song is still starting; its first READY runs this (other triggers included).
        if (id == prefetchAwaitsReadyId) return
        if (id.isEmpty() || id.isLocalMediaId() || id.startsWith("http", ignoreCase = true)) return
        if (service.player.currentMetadata?.isVideoSong != true) return
        // Owner 2026-10-20: a song-refused id needs a MUXED stream, which the toggle resolves on demand; the
        // speculative video-only URL would only be thrown away (and costs a resolve while music plays).
        if (SongModeAvailability.isBlocked(id)) return
        // Before the user has opened video once: only capable devices pay the speculative cipher cost.
        if (!service.userHasUsedVideo) {
            val perfMode = iad1tya.echo.music.utils.PerformanceMode.isOn(service)
            val tier = iad1tya.echo.music.utils.PerformanceMode.effectiveTier(service)
            val capable = !perfMode &&
                tier != iad1tya.echo.music.utils.DeviceTier.LOW &&
                tier != iad1tya.echo.music.utils.DeviceTier.ULTRA
            if (!capable && !tvPlayerOpenOnUnmeteredLink()) return
        }
        // Already resolved and still fresh → the toggle is already instant; nothing to do.
        val cached = MusicService.videoUrlCache[id]?.takeIf { it.second > System.currentTimeMillis() }?.first
        if (!cached.isNullOrEmpty()) {
            prefetchRetries.remove(id)
            return
        }
        if (audioBusy) {
            schedulePrefetchRetry(id)
            return
        }
        // Row 1964: a copy on disk plays with no URL; resolving one would only pre-load the same video from the network.
        if (videoCopyOnDiskNow(id) != null) {
            prefetchRetries.remove(id)
            if (service.playerSheetExpanded) service.scheduleInstantVideoPrepare(MusicService.INSTANT_VIDEO_PREPARE_DELAY_MS)
            return
        }
        if (!prebuildingIds.add(id)) return // a resolve for this id is already in flight (dedupe)
        // Speculative resolves stay capped — in a BURST, which is what protects the audio resolve from
        // WebView mutex contention. The budget refills over time instead of being spent for the life of
        // the process (owner: "siento que tarda entre cambiar música y vídeo"). Consumed HERE, past every
        // other guard, so a token is never lost on a call that was going to return anyway.
        if (!speculativeVideoBudget.tryConsume(System.currentTimeMillis())) {
            prebuildingIds.remove(id)
            return
        }
        // Row 1272: kept so a «Vídeo» pressed while this runs waits for it instead of extracting the same id twice.
        currentVideoResolve = id to service.scope.launch(Dispatchers.IO) {
            try {
                // Bail if audio resolve grabbed the locks while we were queued — and try again shortly.
                if (service.audioStreamResolveInFlight.get() > 0 || YTPlayerUtils.isStreamResolveBusy) {
                    withContext(Dispatchers.Main) { schedulePrefetchRetry(id) }
                    return@launch
                }
                if (iad1tya.echo.music.utils.ThermalManager.isHot.value) return@launch
                val stamp = videoQualityStamp
                val maxH = videoModeMaxHeight
                var url: String? = null
                // PipePipe FIRST (mirrors applyVideoToCurrent): the fast, unburned SimpMusic
                // provider — InnerTube only as fallback for devices where it still resolves.
                val picked = YTPlayerUtils
                    .adaptiveVideoStreamNewPipe(
                        id,
                        service.connectivityManager,
                        maxH,
                        excludeItags = excludedVideoItags[id].orEmpty(),
                    )
                    .getOrNull()
                if (stamp != videoQualityStamp) return@launch
                if (picked != null && picked.url.isNotEmpty()) {
                    url = picked.url
                    videoItagForId[id] = picked.itag
                    if (picked.isMuxed) newPipeMuxedVideoIds.add(id) else newPipeMuxedVideoIds.remove(id)
                } else {
                    url = runCatching { YTPlayerUtils.videoStreamUrl(id, service.connectivityManager, maxH) }.getOrNull()
                    // TV robustness: if 1080p came back empty, fall back to the default resolution (matches
                    // applyVideoToCurrent / prebuildNextVideoItem) so the pre-resolved URL is never black-screened.
                    if (url.isNullOrEmpty() && maxH != null) {
                        url = runCatching { YTPlayerUtils.videoStreamUrl(id, service.connectivityManager, null) }.getOrNull()
                    }
                    if (!url.isNullOrEmpty()) {
                        newPipeMuxedVideoIds.remove(id)
                    }
                }
                val resolved = url
                // Same TTL as the on-demand resolve → applyVideoToCurrent's cache read accepts it as fresh.
                if (!resolved.isNullOrEmpty() && stamp == videoQualityStamp) {
                    MusicService.videoUrlCache[id] = resolved to VideoModePlanning.videoUrlCacheExpiry(System.currentTimeMillis())
                    prefetchRetries.remove(id)
                    // If the user is looking at the expanded player right now, also warm the connection
                    // (fully re-gated inside: unmetered + capable + video song + once per URL) and attempt
                    // the instant-swap pre-prepare (same trigger moment; delayed so it never competes with
                    // the just-started track's own buffering; every hard gate re-checked at fire time).
                    if (service.playerSheetExpanded) {
                        withContext(Dispatchers.Main) {
                            service.maybeWarmVideoConnection()
                            service.scheduleInstantVideoPrepare(MusicService.INSTANT_VIDEO_PREPARE_DELAY_MS)
                        }
                    }
                }
            } finally {
                prebuildingIds.remove(id)
            }
        }
    }

    /** T14: a television on Wi-Fi/Ethernet with its player open — plugged in, and «Vídeo» is one press away. */
    private fun tvPlayerOpenOnUnmeteredLink(): Boolean =
        service.playerSheetExpanded &&
            iad1tya.echo.music.utils.DeviceForm.isTelevision(service) &&
            !runCatching { service.connectivityManager.isActiveNetworkMetered }.getOrDefault(true)

    /** T14: the wait for this track's picture before the next video's URL is resolved; replaced on every new schedule. */
    private var nextVideoPrefetchJob: Job? = null

    /** T14: the next video's URL resolve last launched (its id and job), so the live resolve of that id waits for it. */
    @Volatile private var nextVideoResolve: Pair<String, Job>? = null

    /** Row 1272: the current song's speculative URL resolve last launched ([prefetchCurrentVideoUrl]). */
    @Volatile private var currentVideoResolve: Pair<String, Job>? = null

    /**
     * T14: a skip to the next video while its prefetch is still resolving would extract the same video twice at once. Waits
     * for that prefetch instead and hands back its URL — read as [applyVideoToCurrent]'s cache HIT reads it — or null (other
     * id, or nothing usable came of it) so the ladder runs as before.
     */
    private suspend fun awaitNextVideoPrefetch(id: String): ResolvedVideo? {
        // Row 1272: the current song's own speculative resolve too. Review: the RUNNING one first — a finished next-video
        // prefetch of this id (it found nothing) must not hide the current song's resolve still under way. A finished one is
        // still joined (at once): the cache read below takes what it left, closing the gap after the planning's cache read.
        val jobs = listOfNotNull(nextVideoResolve, currentVideoResolve).filter { it.first == id }.map { it.second }
        val job = jobs.firstOrNull { it.isActive } ?: jobs.firstOrNull() ?: return null
        job.join()
        val url = VideoModePlanning.cachedVideoUrl(MusicService.videoUrlCache[id], System.currentTimeMillis())
            ?.takeIf { SongModePlanning.cachedVideoUsable(SongModeAvailability.isBlocked(id), id in newPipeMuxedVideoIds) }
            ?: return null
        return ResolvedVideo(url, isMuxed = id in newPipeMuxedVideoIds, itag = videoItagForId[id])
    }

    /**
     * T14 (owner 2026-12-05, «Modo TV: cuando elijo el modo vídeo le cuesta cargar»): on a television, once THIS track's
     * video is up (its own resolve is over, so the two never run at once) and the next track starts within
     * [VideoModePlanning.URL_CACHE_TTL_MS] (so the URL is still fresh then), resolve the next video's URL
     * ([prefetchNextVideoUrl]). Suspended on the picture flow, nothing per frame. Called on entering video and on every
     * track change that stays in video; phones and tablets return at once.
     */
    internal fun scheduleNextVideoPrefetch() {
        nextVideoPrefetchJob?.cancel()
        nextVideoPrefetchJob = null
        if (!iad1tya.echo.music.utils.DeviceForm.isTelevision(service)) return
        val currentId = service.player.currentMediaItem?.mediaId ?: return
        nextVideoPrefetchJob = service.scope.launch {
            service._videoUrl.first { !it.isNullOrEmpty() && service.videoModeMediaId == currentId }
            // The time left is read again after every wait: a rebuilt source has no duration until its header is read (the
            // song's own length stands in; neither known → no prefetch), and a pause stops the clock (then it looks again
            // only once a URL's life has passed, never in a tight loop).
            while (service.player.currentMediaItem?.mediaId == currentId) {
                val duration = service.player.duration.takeIf { it != C.TIME_UNSET }
                    ?: service.player.currentMetadata?.duration?.takeIf { it > 0 }?.let { it * 1000L }
                    ?: return@launch
                val wait = duration - service.player.currentPosition - VideoModePlanning.URL_CACHE_TTL_MS
                if (wait <= 0) {
                    prefetchNextVideoUrl()
                    return@launch
                }
                delay(if (service.player.isPlaying) wait else maxOf(wait, VideoModePlanning.URL_CACHE_TTL_MS))
            }
        }
    }

    /**
     * T14: the NEXT track's video URL into [MusicService.videoUrlCache] while video mode plays this one, so the auto-advance
     * of a list of videos takes [applyVideoToCurrent]'s URL cache HIT instead of a cold extraction. The URL only, like
     * [prefetchCurrentVideoUrl]: the queue and the player are never touched ([prebuildNextVideoItem] stays unwired — its
     * second tracked item would turn the soft «Música» exit of row 389 back into a rebuild). The same guards as that
     * prefetch (data saver, heat, a busy audio resolve, a song-refused id, the speculative budget of row 247) and the same
     * format exclusions of the ladder (row 263).
     */
    private fun prefetchNextVideoUrl() {
        if (!service._videoMode.value || isCastingNow()) return
        if (service.dataSaverEnabled) return
        if (iad1tya.echo.music.utils.ThermalManager.isHot.value) return
        if (service.audioStreamResolveInFlight.get() > 0 || YTPlayerUtils.isStreamResolveBusy) return
        val idx = service.player.nextMediaItemIndex
        if (idx == C.INDEX_UNSET || idx == service.player.currentMediaItemIndex) return
        val item = runCatching { service.player.getMediaItemAt(idx) }.getOrNull() ?: return
        val id = item.mediaId
        if (id.isEmpty() || id.isLocalMediaId() || id.startsWith("http", ignoreCase = true)) return
        if (item.metadata?.isVideoSong != true) return
        if (SongModeAvailability.isBlocked(id)) return
        val now = System.currentTimeMillis()
        if (VideoModePlanning.cachedVideoUrl(MusicService.videoUrlCache[id], now) != null) return
        if (videoCopyOnDiskNow(id) != null) return // row 1964: it plays from disk, with no URL
        if (!prebuildingIds.add(id)) return
        if (!speculativeVideoBudget.tryConsume(now)) {
            prebuildingIds.remove(id)
            return
        }
        nextVideoResolve = id to service.scope.launch(Dispatchers.IO) {
            try {
                val stamp = videoQualityStamp
                val maxH = videoModeMaxHeight
                var url: String? = null
                // PipePipe FIRST, InnerTube as fallback — as prefetchCurrentVideoUrl.
                val picked = YTPlayerUtils
                    .adaptiveVideoStreamNewPipe(
                        id,
                        service.connectivityManager,
                        maxH,
                        excludeItags = excludedVideoItags[id].orEmpty(),
                    )
                    .getOrNull()
                if (stamp != videoQualityStamp) return@launch
                if (picked != null && picked.url.isNotEmpty()) {
                    url = picked.url
                    videoItagForId[id] = picked.itag
                    if (picked.isMuxed) newPipeMuxedVideoIds.add(id) else newPipeMuxedVideoIds.remove(id)
                } else {
                    url = runCatching { YTPlayerUtils.videoStreamUrl(id, service.connectivityManager, maxH) }.getOrNull()
                    if (url.isNullOrEmpty() && maxH != null) {
                        url = runCatching { YTPlayerUtils.videoStreamUrl(id, service.connectivityManager, null) }.getOrNull()
                    }
                    if (!url.isNullOrEmpty()) {
                        newPipeMuxedVideoIds.remove(id)
                    }
                }
                val resolved = url
                if (!resolved.isNullOrEmpty() && stamp == videoQualityStamp) {
                    MusicService.videoUrlCache[id] = resolved to VideoModePlanning.videoUrlCacheExpiry(System.currentTimeMillis())
                }
            } finally {
                prebuildingIds.remove(id)
            }
        }
    }

    /** Leaves video mode: restore the current track to audio (playback continues at the same position).
     *  The video→audio path itself is UNTOUCHED by the instant-swap feature; the teardown below only
     *  releases a speculative pre-player (normally none exists while video mode is on — defensive), and
     *  the trailing schedule merely re-arms the speculative pre-prepare for a possible re-toggle. */
    fun exitVideoMode() {
        castVideoMediaId = null
        if (!service._videoMode.value && service.videoModeMediaId == null && videoModeItems.isEmpty()) return
        // The rebuild below makes the soft state moot: re-enable the video track type, forget the flag.
        service.clearSoftVideoState()
        service.userExplicitlyExitedVideo = true
        stickyVideoPreferred = false
        videoSwapGeneration.incrementAndGet()
        videoStuckRecoveryJob?.cancel()
        service.teardownInstantVideoSwap("exit video mode")
        val leavingId = service.player.currentMediaItem?.mediaId
        leavingId?.let { service.resetRetryCount(it) }
        service._videoMode.value = false
        service._videoUrl.value = null
        prebuildingIds.clear()
        // El contador de la escalera vuelve a cero para que el próximo "ver video" empiece por el camino
        // rápido; las EXCLUSIONES se quedan, así ese camino rápido ya no puede reelegir el formato malo.
        videoFormatAttempts.clear()
        videoFallbackInFlight.clear()
        restoreVideoTracksExcept(null)   // restore ALL tracked video items (current + any pre-built) to audio
        // Resume offline pipeline + flush any download deferred while watching.
        resumeOfflineDownloadsAfterVideoPlayback()
        runCatching { flushAllPendingSongDownloads(service) }
            .onFailure { Timber.tag(MusicService.TAG).w(it, "flush all pending song downloads failed") }
        // Re-arm the instant-swap pre-prepare (fully re-gated inside) so toggling video back on soon after
        // is instant again; delayed so it never competes with the audio restore's own re-prepare.
        if (service.playerSheetExpanded) service.scheduleInstantVideoPrepare(MusicService.INSTANT_VIDEO_PREPARE_DELAY_MS)
    }

    /**
     * Offline Exo downloads share the same network as the live video+audio merge. Pause them for the
     * whole video session so they cannot 403/bandwidth-fight the playing mux (owner hitch reports).
     */
    internal fun pauseOfflineDownloadsForVideoPlayback() {
        runCatching {
            DownloadService.sendPauseDownloads(service, ExoDownloadService::class.java, false)
        }.onFailure { Timber.tag(MusicService.TAG).w(it, "pause downloads for video failed") }
    }

    private fun resumeOfflineDownloadsAfterVideoPlayback() {
        runCatching {
            DownloadService.sendResumeDownloads(service, ExoDownloadService::class.java, false)
        }.onFailure { Timber.tag(MusicService.TAG).w(it, "resume downloads after video failed") }
    }
}
