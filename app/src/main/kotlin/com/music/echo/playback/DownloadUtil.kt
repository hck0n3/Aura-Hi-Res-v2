

package iad1tya.echo.music.playback

import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.size.Precision

import android.content.Context
import android.net.ConnectivityManager
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import com.music.innertube.YouTube
import iad1tya.echo.music.constants.AudioQuality
import iad1tya.echo.music.constants.AudioQualityKey
import iad1tya.echo.music.constants.IpVersionKey
import com.music.innertube.models.IpVersion
import okhttp3.Dns
import java.net.InetAddress
import java.net.Inet4Address
import java.net.Inet6Address
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.FormatEntity
import iad1tya.echo.music.db.entities.SongEntity
import iad1tya.echo.music.di.DownloadCache
import iad1tya.echo.music.di.PlayerCache
import iad1tya.echo.music.ui.utils.COVER_LIST_BUCKET
import iad1tya.echo.music.ui.utils.listCoverUrl
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.utils.YTPlayerUtils
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.enumPreference
import iad1tya.echo.music.utils.DeviceTier
import iad1tya.echo.music.utils.PerformanceMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The `codecs` value to persist for a FormatEntity, derived from the stream mimeType.
 *
 * NEVER returns "" when the container is knowable. An empty codec is read by the format-fallback
 * guard as OPUS (`codecs == "flac"` / `"mp4a.40.2"` both false), so on a LOSSLESS/SAAVN preference it
 * would look like a mismatch on EVERY open → purge the playing bytes + full re-resolve mid-song, i.e.
 * exactly the #57 micro-cut this whole line of work is chasing (and registry #40's 33s-stall/loop).
 * The three call sites used `mimeType.split("codecs=")[1]`, which also threw IndexOutOfBounds for a
 * mimeType with no codecs parameter. Prefer the explicit codecs= token; else map the container; else
 * keep the row's previous codec; only "" as a last resort when nothing is knowable.
 */
/**
 * Nombre legible del estado de una descarga de media3, para el log compartido.
 *
 * `Download.state` es un entero y en un registro que lee una persona "state=5" no dice nada; el
 * dueño comparte estos logs para que se le diga QUÉ pasó con sus descargas, no para descifrar
 * constantes.
 */
internal fun downloadStateName(state: Int): String = when (state) {
    Download.STATE_QUEUED -> "QUEUED"
    Download.STATE_STOPPED -> "STOPPED"
    Download.STATE_DOWNLOADING -> "DOWNLOADING"
    Download.STATE_COMPLETED -> "COMPLETED"
    Download.STATE_FAILED -> "FAILED"
    Download.STATE_REMOVING -> "REMOVING"
    Download.STATE_RESTARTING -> "RESTARTING"
    else -> "UNKNOWN($state)"
}

internal fun codecsFromMimeType(mimeType: String, existingCodecs: String? = null): String {
    mimeType.substringAfter("codecs=", "").takeIf { it.isNotBlank() }?.let { return it.removeSurrounding("\"") }
    return when {
        mimeType.contains("flac", ignoreCase = true) -> "flac"
        mimeType.contains("mp4", ignoreCase = true) || mimeType.contains("m4a", ignoreCase = true) -> "mp4a.40.2"
        mimeType.contains("webm", ignoreCase = true) || mimeType.contains("opus", ignoreCase = true) -> "opus"
        else -> existingCodecs ?: ""
    }
}

@Singleton
class DownloadUtil
@Inject
constructor(
    @ApplicationContext context: Context,
    val database: MusicDatabase,
    val databaseProvider: DatabaseProvider,
    @DownloadCache val downloadCache: SimpleCache,
    @PlayerCache val playerCache: SimpleCache,
) {
    private val connectivityManager = context.getSystemService<ConnectivityManager>()!!
    private val downloadQuality by enumPreference(context, iad1tya.echo.music.constants.DownloadQualityKey, iad1tya.echo.music.constants.DownloadQuality.YOUTUBE)
    private val ipVersion by enumPreference(context, IpVersionKey, IpVersion.AUTO)
    private val songUrlCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Refetch: drop the memoised stream URL for [songId] so a re-enqueued download RE-RESOLVES instead of
     * pulling the same stale stream again. This cache is private to the download factory — clearing
     * MusicService's songUrlCache does not reach it, so a refetch that skipped this would silently
     * re-download the very bytes the user asked to replace. In-memory only: nothing to persist.
     */
    fun invalidateSongUrl(songId: String) {
        songUrlCache.remove(songId)
        songUrlCache.remove(videoDownloadMediaId(songId))
    }

    private val LIKE_DEDUPE_MS = 5_000L

    /**
     * Row 1715 (owner 2026-12-20, «cuando está descargando después de tocar el me gusta y está por Bluetooth hay cortes»; he chose
     * «Descargar al acabar la canción»): the song that is playing now, set by [MusicService] (player thread) when playback starts,
     * stops or moves on. A like of that song does not download it while it plays: Wi-Fi at full speed shares the radio with Bluetooth
     * on many phones. It is held in [heldWhilePlaying] and runs once it stops being the one playing ([releaseHeldLikeDownloads]),
     * by then usually complete in the listen cache, so it is adopted with no network.
     */
    @Volatile
    var playingNowId: String? = null

    /** Row 1715: id → (title, companion video, audio still to download). In memory: a restart drops it (the like stays). */
    private val heldWhilePlaying = java.util.concurrent.ConcurrentHashMap<String, Triple<String, Boolean, Boolean>>()

    /** Row 1715: songs whose download bytes are their listen copy: the download never rewrites their format row (it describes them). */
    private val adoptedIds: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** Row 505: at most two listen-cache copies are being copied at once (a whole list asks for many). */
    private val adoptGate = kotlinx.coroutines.sync.Semaphore(2)

    /**
     * Row 505 (owner 2026-10-29: «si la canción ya está en caché que la tome de ahí… para que no repita el proceso, no gaste
     * doble almacenamiento y no gaste más datos»): copies the COMPLETE listen-cache copy of [songId], if there is one, into the
     * download cache — on disk, no network — and then runs [then], which is the normal enqueue. With every byte already
     * there Media3 completes that download without opening the network. When there is no complete copy (or anything in the
     * way, see [ListenCacheAdoption]) it simply runs [then]: exactly the download of before. Runs on the util's own scope,
     * so closing the sheet that asked for it never cancels it.
     */
    fun reuseListenCopyThen(songId: String, then: () -> Unit) {
        scope.launch {
            try {
                noteGuestDownload(songId)
                adoptGate.withPermit {
                    val itag = database.format(songId).first()?.itag
                    if (ListenCacheAdoption.adopt(downloadCache, playerCache, songId, itag)) adoptedIds += songId else adoptedIds -= songId
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                timber.log.Timber.tag("DOWNLOAD").w("LISTEN_ADOPT skipped: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
            }
            then()
        }
    }

    /**
     * Owner 2026-12-21 («verifica si se puede acelerar la descarga de los videos»): a video watched to the end already sits
     * complete in the listen cache; its offline download used to fetch it all again from the network. When such a copy
     * exists ([ListenCacheAdoption.pickVideoKey]: H.264 video-only, at least as tall as the network download's cap — 720 on
     * Wi-Fi, 360 on mobile data, as [YTPlayerUtils.adaptiveVideoStreamNewPipe] picks) it is copied on disk into the
     * download key first, and Media3 then completes the download without the network. With no such copy [enqueue] runs
     * at once, exactly as before.
     */
    fun enqueueVideoReusingListenCopy(songId: String, enqueue: () -> Unit) {
        val minHeight = if (runCatching { connectivityManager.isActiveNetworkMetered }.getOrDefault(true)) 360 else 720
        val hasCopy = runCatching {
            val prefix = "${StreamCacheKeys.PREFIX}yt-video-$songId-"
            val complete = playerCache.keys.filter { it.startsWith(prefix) && OfflineIntegrity.isFullyOnDisk(playerCache, it) }
            ListenCacheAdoption.pickVideoKey(complete, songId, minHeight) != null
        }.getOrDefault(false)
        if (!hasCopy) {
            enqueue()
            return
        }
        val videoKey = videoDownloadMediaId(songId)
        scope.launch {
            var adopted = false
            try {
                // Guest mode: the copied bytes are the guest's, like any download it adds (same as reuseListenCopyThen).
                noteGuestDownload(videoKey)
                adopted = adoptGate.withPermit { ListenCacheAdoption.adoptVideo(downloadCache, playerCache, songId, minHeight) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                timber.log.Timber.tag("DOWNLOAD").w("LISTEN_ADOPT_VIDEO skipped: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
            }
            try {
                enqueue()
            } catch (e: Exception) {
                // No download request means no download: copied bytes alone must not read as a downloaded video.
                if (adopted && downloads.value[videoKey] == null) runCatching { downloadCache.removeResource(videoKey) }
                timber.log.Timber.tag("DOWNLOAD").w("video enqueue failed: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
            }
        }
    }

    private val appContext: Context = context

    /**
     * Guest mode: records a song the guest brings into the shared download cache (not already the owner's: not in the index,
     * not complete on disk), so the owner's next start removes it again ([iad1tya.echo.music.utils.GuestProfile]).
     */
    fun noteGuestDownload(songId: String) {
        if (iad1tya.echo.music.utils.GuestProfile.active && songId !in downloads.value &&
            !OfflineIntegrity.isFullyOnDisk(downloadCache, songId)
        ) {
            iad1tya.echo.music.utils.GuestProfile.recordGuestDownload(appContext, songId)
        }
    }
    private val recentLikeDownloads = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * Row 519 (owner 2026-10-29: «cuando toque me gusta tiene que descargar la canción automáticamente… y si ya se descargó en
     * la caché que indique que ya está descargada y que no la tenga que descargar dos veces»). Called by EVERY like path (the
     * player heart and [iad1tya.echo.music.utils.SyncUtils.likeSong]).
     *  · A complete copy in the listen cache is adopted (disk to disk, no network), so the song counts as downloaded even on
     *    mobile data and nothing is fetched twice.
     *  · Otherwise Wi-Fi/unmetered downloads it now (HALLAZGO-037's no-surprise-data rule stays), and on mobile data the
     *    request is kept in [PendingLikeDownloads] and runs when an unmetered network returns — before, it was dropped.
     * The two callers fire for the same tap, so the second one inside [LIKE_DEDUPE_MS] is ignored.
     */
    fun downloadOnLike(songId: String, title: String, isVideoSong: Boolean, deferWhileLiveVideo: Boolean = false) {
        if (songId.isBlank()) return
        val now = System.currentTimeMillis()
        val last = recentLikeDownloads.put(songId, now)
        if (last != null && now - last < LIKE_DEDUPE_MS) return
        scope.launch {
            try {
                if (!appContext.dataStore.data.map { it[iad1tya.echo.music.constants.AutoDownloadOnLikeKey] ?: true }.first()) return@launch
                likeDownloadNow(songId, title, isVideoSong, deferWhileLiveVideo)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                timber.log.Timber.tag("DOWNLOAD").w("LIKE_DOWNLOAD skipped: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
            }
        }
    }

    /** Row 519's decision for one liked song; row 1715: held while it is the song playing (not in video mode: that defers on its own). */
    private suspend fun likeDownloadNow(songId: String, title: String, isVideoSong: Boolean, deferWhileLiveVideo: Boolean) {
        noteGuestDownload(songId)
        val itag = database.format(songId).first()?.itag
        val adopted = adoptGate.withPermit { ListenCacheAdoption.adopt(downloadCache, playerCache, songId, itag) }
        if (adopted) adoptedIds += songId else adoptedIds -= songId
        val metered = connectivityManager.isActiveNetworkMetered
        timber.log.Timber.tag("DOWNLOAD").i("LIKE_DOWNLOAD adopted=%b metered=%b video=%b", adopted, metered, isVideoSong)
        if (!deferWhileLiveVideo && songId == playingNowId && !metered && (!adopted || isVideoSong)) {
            // Row 1715: nothing over the network while this very song plays. An adopted audio is enqueued now (no network);
            // what still needs the network waits for the song to stop or change.
            if (adopted) enqueueSongDownloads(appContext, songId, title, isVideoSong = false, wifiOnly = false)
            heldWhilePlaying[songId] = Triple(title, isVideoSong, !adopted)
            timber.log.Timber.tag("DOWNLOAD").i("LIKE_DOWNLOAD held while playing (audio=%b)", !adopted)
            // The song may have changed between the check and the hold: the player thread's release then found nothing.
            if (songId != playingNowId) releaseHeldLikeDownloads()
            return
        }
        if (!adopted && metered) {
            PendingLikeDownloads.add(appContext, PendingLikeDownloads.Entry(songId, title, isVideoSong))
            timber.log.Timber.tag("DOWNLOAD").i("LIKE_DOWNLOAD waiting for Wi-Fi (pending=%d)", PendingLikeDownloads.count(appContext))
            return
        }
        enqueueSongDownloads(
            context = appContext,
            songId = songId,
            title = title,
            // The audio is already on disk: the companion VIDEO would still cost mobile data.
            isVideoSong = isVideoSong && !(adopted && metered),
            deferWhileLiveVideo = deferWhileLiveVideo,
            wifiOnly = false,
        )
    }

    /**
     * Row 1715: runs the like downloads held while their song played, for every song that is not the one playing now. Called by
     * [MusicService] when playback stops or moves to another song. The audio is adopted from the listen cache when it is complete
     * there by then (no network); only the rest uses the network, under row 519's Wi-Fi rule. Cheap no-op when nothing is held.
     */
    fun releaseHeldLikeDownloads(repeatedId: String? = null) {
        if (heldWhilePlaying.isEmpty()) return
        val playing = playingNowId
        for (id in heldWhilePlaying.keys.toList()) {
            if (id == playing && id != repeatedId) continue
            val (title, video, audio) = heldWhilePlaying.remove(id) ?: continue
            scope.launch {
                try {
                    // Unliked while held: nothing to download any more.
                    if (database.getSongById(id)?.song?.liked != true) return@launch
                    if (audio) likeDownloadNow(id, title, video, deferWhileLiveVideo = false)
                    // The video alone still needs the network: never while its song is on (it came back, or repeats).
                    else if (video && id == playingNowId) heldWhilePlaying.putIfAbsent(id, Triple(title, true, false))
                    else if (video && !connectivityManager.isActiveNetworkMetered) enqueueVideoCompanionDownload(appContext, id, title)
                    else if (video) PendingLikeDownloads.add(appContext, PendingLikeDownloads.Entry(id, title, true))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    timber.log.Timber.tag("DOWNLOAD").w("LIKE_DOWNLOAD held skipped: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
                }
            }
        }
    }

    /** Row 519: runs the downloads that were waiting for an unmetered network. Cheap no-op when nothing waits. */
    fun flushPendingLikeDownloads() {
        if (PendingLikeDownloads.count(appContext) == 0) return
        if (runCatching { connectivityManager.isActiveNetworkMetered }.getOrDefault(true)) return
        scope.launch {
            val entries = PendingLikeDownloads.drain(appContext)
            timber.log.Timber.tag("DOWNLOAD").i("LIKE_DOWNLOAD flushing %d waiting for Wi-Fi", entries.size)
            entries.forEach { e ->
                try {
                    enqueueSongDownloads(appContext, e.id, e.title, e.isVideoSong, wifiOnly = false)
                } catch (ex: Exception) {
                    // A foreground-service start refused from the background: keep it for the next unmetered moment.
                    PendingLikeDownloads.add(appContext, e)
                }
            }
        }
    }

    val downloads = MutableStateFlow<Map<String, Download>>(emptyMap())

    /**
     * Live `mediaId -> percentDownloaded` (0–100, or [C.PERCENTAGE_UNSET] / negative while unknown).
     * [downloads] only refreshes on *state* changes; this map is polled from
     * [DownloadManager.getCurrentDownloads] while anything is queued/downloading so UI arcs can
     * fill like Apple Music instead of spinning forever.
     */
    val liveProgress = MutableStateFlow<Map<String, Float>>(emptyMap())

    /** True while offline downloads are paused for live video playback. */
    val downloadsPaused = MutableStateFlow(false)

    private var progressPollJob: Job? = null

    private fun hasActiveTransfers(): Boolean {
        if (downloadsPaused.value) return false
        if (downloads.value.values.any {
                it.state == Download.STATE_DOWNLOADING || it.state == Download.STATE_QUEUED
            }
        ) {
            return true
        }
        return runCatching { downloadManager.currentDownloads.isNotEmpty() }.getOrDefault(false)
    }

    /** Start/stop the 500 ms poller based on whether anything is actually transferring. */
    private fun syncProgressPolling() {
        if (!hasActiveTransfers()) {
            progressPollJob?.cancel()
            progressPollJob = null
            liveProgress.value = emptyMap()
            return
        }
        if (progressPollJob?.isActive == true) return
        progressPollJob = scope.launch {
            while (isActive) {
                liveProgress.value = runCatching {
                    downloadManager.currentDownloads.associate { d ->
                        d.request.id to d.percentDownloaded
                    }
                }.getOrDefault(emptyMap())
                if (!hasActiveTransfers()) {
                    liveProgress.value = emptyMap()
                    break
                }
                delay(500)
            }
        }
    }

    // Factory order matters: resolver OUTSIDE, chunker INSIDE. ResolvingDataSource resolves the
    // stream URL (cipher/PoToken + FormatEntity/SongEntity upserts) ONCE per download, then the
    // ChunkingDataSource re-opens the RESOLVED googlevideo URL every 5MB via Range headers (the
    // throttling bypass). Swapping the order would re-run the whole resolution per chunk.
    private val dataSourceFactory =
        ResolvingDataSource.Factory(
            // Row 893: a resolved cloud serve URL (127.0.0.1) is fetched over the loopback client with its credentials;
            // every other URL goes to the chunked OkHttp path below, unchanged.
            iad1tya.echo.music.cloud.CloudLoopbackDataSource.Factory(ChunkingDataSourceFactory(
                OkHttpDataSource.Factory(
                        OkHttpClient.Builder()
                            .dns(object : Dns {
                                override fun lookup(hostname: String): List<InetAddress> {
                                    val addresses = Dns.SYSTEM.lookup(hostname)
                                    return when (this@DownloadUtil.ipVersion) {
                                        IpVersion.IPV4 -> addresses.filter { it is Inet4Address }.ifEmpty { addresses }
                                        IpVersion.IPV6 -> addresses.filter { it is Inet6Address }.ifEmpty { addresses }
                                        IpVersion.AUTO -> addresses
                                    }
                                }
                            })
                            .proxy(YouTube.proxy)
                            .proxyAuthenticator { _, response ->
                                YouTube.proxyAuth?.let { auth ->
                                    response.request.newBuilder()
                                        .header("Proxy-Authorization", auth)
                                        .build()
                                } ?: response.request
                            }
                            // HALLAZGO-019 (FASE 22): per-phase timeouts, no callTimeout (downloads
                            // stream for minutes; the 30s read bound caps packet stalls only).
                            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                            .build(),
                    ),
            ), forPlayer = false),
        ) { dataSpec ->
            val mediaId = dataSpec.key ?: error("No media id")

            // Row 893: a cloud song downloads through the same loopback serve its playback uses (the URL is resolved
            // per download, in memory). The bytes land under the song id in the download cache, like any download.
            if (iad1tya.echo.music.cloud.CloudSongIds.isCloud(mediaId)) {
                return@Factory iad1tya.echo.music.cloud.CloudPlayback.resolve(context, dataSpec, mediaId)
            }

            if (isVideoDownloadId(mediaId)) {
                val songId = baseSongIdFromVideoDownload(mediaId)
                songUrlCache[mediaId]?.takeIf { it.second > System.currentTimeMillis() }?.let {
                    return@Factory dataSpec.withUri(it.first.toUri())
                }
                val fromPlayer = MusicService.videoUrlCache[songId]?.takeIf { it.second > System.currentTimeMillis() }?.first
                val videoUrl = fromPlayer ?: runBlocking(Dispatchers.IO) {
                    // HALLAZGO-035: NewPipe-first shared chain (the burned TVHTML5 diag alone made
                    // video downloads fail); the old InnerTube path stays as the last resort.
                    var url = YTPlayerUtils.videoStreamUrlForExport(songId, connectivityManager, null).getOrNull()
                    if (url.isNullOrEmpty()) {
                        url = runCatching {
                            YTPlayerUtils.videoStreamUrl(songId, connectivityManager, null)
                        }.getOrNull()
                    }
                    url
                } ?: error("No video stream for $songId")
                songUrlCache[mediaId] = videoUrl to (System.currentTimeMillis() + 5 * 60 * 1000L)
                return@Factory dataSpec.withUri(videoUrl.toUri())
            }

            songUrlCache[mediaId]?.takeIf { it.second > System.currentTimeMillis() }?.let {
                return@Factory dataSpec.withUri(it.first.toUri())
            }

            val playbackData = runBlocking(Dispatchers.IO) {
                YTPlayerUtils.playerResponseForPlayback(
                    mediaId,
                    audioQuality = when (downloadQuality) {
                        iad1tya.echo.music.constants.DownloadQuality.LOSSLESS -> AudioQuality.LOSSLESS
                        iad1tya.echo.music.constants.DownloadQuality.SAAVN -> AudioQuality.SAAVN
                        else -> AudioQuality.OPUS
                    },
                    connectivityManager = connectivityManager,
                    context = context,
                    isDownload = true
                )
            }.getOrThrow()
            val format = playbackData.format

            // PRESERVE any loudness already stored for this track. The download is a SEPARATE fetch (logged-in,
            // different quality) that can return a DIFFERENT loudness or null; the playback fetch already stored
            // the right value. Overwriting it changed the CURRENTLY-PLAYING track's normalization (currentFormat
            // is a Room Flow) → the volume audibly ROSE when the user liked a song (auto-download) and fell back
            // on unlike. Mirror the playback factory's loudness-preservation so a download never re-levels the
            // playing track. MusicService also FREEZES the live gain for the rest of this play, so even a first
            // fill (existing was null) is cached for the NEXT play only.
            val existingFmt = runBlocking(Dispatchers.IO) { database.format(mediaId).first() }

            database.query {
                // Row 1715: an adopted download's bytes ARE the listen copy the stored format describes: rewriting it with the
                // download quality's format made the playing song's stream check see another format and drop what it had loaded.
                if (mediaId !in adoptedIds || existingFmt == null) upsert(
                    FormatEntity(
                        id = mediaId,
                        itag = format.itag,
                        mimeType = format.mimeType.split(";")[0],
                        codecs = codecsFromMimeType(format.mimeType, existingFmt?.codecs),
                        bitrate = format.bitrate,
                        sampleRate = format.audioSampleRate,
                        contentLength = format.contentLength ?: 0L,
                        // Prefer the loudness already stored from stream playback. A download fetch can
                        // return a different (or null) value; overwriting re-levels the playing track and
                        // made downloads sound quieter than the same song while streaming.
                        loudnessDb = existingFmt?.loudnessDb ?: playbackData.audioConfig?.loudnessDb,
                        perceptualLoudnessDb = existingFmt?.perceptualLoudnessDb
                            ?: playbackData.audioConfig?.perceptualLoudnessDb,
                        // Preserve a cached per-play measurement so a like/auto-download doesn't force a re-measure.
                        measuredLoudnessDb = existingFmt?.measuredLoudnessDb,
                        playbackUrl = playbackData.playbackTracking?.videostatsPlaybackUrl?.baseUrl
                    ),
                )

                val now = LocalDateTime.now()
                val existing = getSongByIdBlocking(mediaId)?.song

                val updatedSong = if (existing != null) {
                    if (existing.dateDownload == null) {
                        existing.copy(dateDownload = now)
                    } else {
                        existing
                    }
                } else {
                    SongEntity(
                        id = mediaId,
                        title = playbackData.videoDetails?.title ?: "Unknown",
                        duration = playbackData.videoDetails?.lengthSeconds?.toIntOrNull() ?: 0,
                        thumbnailUrl = playbackData.videoDetails?.thumbnail?.thumbnails?.lastOrNull()?.url?.resize(1200, 1200),
                        dateDownload = now,
                        isDownloaded = false
                    )
                }

                upsert(updatedSong)

                
                updatedSong.thumbnailUrl?.let { url ->
                    val request = ImageRequest.Builder(context)
                        .data(url.listCoverUrl())
                        .size(COVER_LIST_BUCKET)
                        .precision(Precision.INEXACT)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .build()
                    SingletonImageLoader.get(context).enqueue(request)
                }
            }

            // Plain URL for ALL qualities. The old &range=0-N URL-param throttling bypass is REPLACED
            // by the ChunkingDataSource above — the two tricks are mutually exclusive: googlevideo
            // gives the range= URL param precedence over Range headers, so stacking them would serve
            // every 5MB chunk from byte 0 (per-chunk prefix re-downloads) and break resume.
            val streamUrl = playbackData.streamUrl

            // An expiry TIME (it was the bare duration, always in the past): each open of a download re-resolved the song, and
            // the parallel parts (ParallelProgressiveDownloader) must all fetch the one stream the first open resolved.
            songUrlCache[mediaId] = streamUrl to (System.currentTimeMillis() + playbackData.streamExpiresInSeconds * 1000L)
            dataSpec.withUri(streamUrl.toUri())
        }

    /**
     * Connections per download (owner 2026-12-21, faster downloads): 3, as NewPipe's downloader; one where a download must
     * stay light — Performance Mode or a low-end device (rows 395/1380, the same tiers that lower [DownloadManager.maxParallelDownloads]),
     * and while a song plays over Bluetooth (row 1715: Wi-Fi at full speed shares the radio with Bluetooth on many phones).
     */
    private fun downloadParts(): Int {
        val tier = PerformanceMode.effectiveTier(appContext)
        if (tier == DeviceTier.ULTRA || tier == DeviceTier.LOW) return 1
        if (playingNowId != null && runCatching { iad1tya.echo.music.echomusic.isBluetoothHeadphoneConnected(appContext) }.getOrDefault(true)) return 1
        return 3
    }

    val downloadNotificationHelper =
        DownloadNotificationHelper(context, ExoDownloadService.CHANNEL_ID)

    @OptIn(DelicateCoroutinesApi::class)
    val downloadManager: DownloadManager =
        DownloadManager(
            context,
            androidx.media3.exoplayer.offline.DefaultDownloadIndex(databaseProvider),
            // Owner 2026-12-21 (faster downloads): what the 5-argument constructor built (the same cache chain and the same
            // index), with progressive downloads split over several connections (ParallelProgressiveDownloader).
            ParallelDownloaderFactory(
                CacheDataSource.Factory().setCache(downloadCache).setUpstreamDataSourceFactory(dataSourceFactory),
                dataSourceFactory,
                parts = { downloadParts() },
                // Each attempt resolves afresh, as every retry did before: a stream that died (a network change, a 403) or
                // another download quality is never reused by the next attempt.
                onAttemptStart = { key -> songUrlCache.remove(key) },
                isResolved = { key -> songUrlCache.containsKey(key) },
            ),
        ).apply {
            // Concurrent downloads hammer a weak device with parallel network + transcode/mux work (CPU/RAM/heat/
            // data-contention). Throttle ONLY on the weak paths; capable devices are BYTE-IDENTICAL to before (3).
            // effectiveTier() is synchronous/cached and returns ULTRA when Performance Mode is ON (perf-mode), else
            // the real DeviceCapabilities tier — so this is strictly gated to perf-mode / LOW-tier. Downloads are a
            // separate pipeline from playback: this never touches the 9s crossfade, playback buffers, or effects.
            maxParallelDownloads = when (PerformanceMode.effectiveTier(context)) {
                DeviceTier.ULTRA -> 1   // Performance Mode ON: one transfer at a time, minimal contention.
                DeviceTier.LOW -> 2     // Genuinely low-end hardware: halve the concurrency.
                else -> 3               // MID / HIGH (capable): unchanged.
            }
            addListener(
                object : DownloadManager.Listener {
                    override fun onDownloadsPausedChanged(
                        downloadManager: DownloadManager,
                        downloadsPaused: Boolean,
                    ) {
                        this@DownloadUtil.downloadsPaused.value = downloadsPaused
                        syncProgressPolling()
                    }

                    override fun onDownloadChanged(
                        downloadManager: DownloadManager,
                        download: Download,
                        finalException: Exception?,
                    ) {
                        downloads.update { map ->
                            map.toMutableMap().apply {
                                set(download.request.id, download)
                            }
                        }
                        syncProgressPolling()

                        // media3 hands us the cause of the failure and it used to be dropped on the
                        // floor: the DB simply recorded "not downloaded". The user then reports a song
                        // that never finishes downloading and later "doesn't play offline", and there
                        // was no record anywhere of whether it was a 403, a full disk, or a dead
                        // network. `failureReason` distinguishes a genuine failure from a user pause.
                        if (download.state == Download.STATE_FAILED) {
                            timber.log.Timber.tag("DOWNLOAD").e(
                                "failed id=${download.request.id} reason=${download.failureReason} " +
                                    "bytes=${download.bytesDownloaded} " +
                                    "${finalException?.javaClass?.simpleName}: ${finalException?.message?.take(180)}"
                            )
                        } else if (download.state != Download.STATE_DOWNLOADING) {
                            // EL HUECO QUE DEJÓ UNA PREGUNTA SIN RESPUESTA (dueño, 2026-09-17: "verifica en el
                            // log por qué las descargas para escuchar offline fallaron"). Su registro compartido
                            // no tenía NI UNA línea de descarga: solo se escribía en STATE_FAILED, así que una
                            // descarga que se queda en cola para siempre, que se detiene sola o que nunca
                            // arranca no dejaba rastro ninguno — indistinguible de "no la pidió".
                            // Sin títulos ni artistas (regla 4 de AGENTS.md); solo el id y el estado.
                            timber.log.Timber.tag("DOWNLOAD").i(
                                "state=${downloadStateName(download.state)} id=${download.request.id} " +
                                    "stopReason=${download.stopReason} bytes=${download.bytesDownloaded}"
                            )
                        }

                        scope.launch {
                            when (download.state) {
                                Download.STATE_COMPLETED -> {
                                    // Keep the date a song was FIRST downloaded: a COMPLETED download that is merely
                                    // re-confirmed (a re-add that finds every byte on disk) must not move it to the top of
                                    // "Descargadas", which is ordered by that date.
                                    database.markDownloadedKeepingDate(download.request.id, LocalDateTime.now())
                                }
                                Download.STATE_FAILED,
                                Download.STATE_STOPPED -> {
                                    // A failed or stopped ATTEMPT is not the loss of the file: a re-add of a song whose bytes
                                    // were already complete (auto-download, "download all") passes through here when it
                                    // cannot resolve, and used to un-list a song that still plays offline. Only an attempt
                                    // that leaves the bytes incomplete un-lists it.
                                    if (!OfflineIntegrity.isFullyOnDisk(downloadCache, download.request.id)) {
                                        database.updateDownloadedInfo(download.request.id, false, null)
                                    }
                                }
                                Download.STATE_REMOVING -> {
                                    database.updateDownloadedInfo(download.request.id, false, null)
                                }
                                else -> {
                                }
                            }
                        }
                    }

                    override fun onDownloadRemoved(
                        downloadManager: DownloadManager,
                        download: Download,
                    ) {
                        downloads.update { map ->
                            map.toMutableMap().apply { remove(download.request.id) }
                        }
                        syncProgressPolling()
                    }
                }
            )
        }

    init {
        // Synchronous index scan. DownloadUtil is now constructed OFF the main thread (App.onCreate warms it
        // on Dispatchers.IO via dagger.Lazy), so this disk/DB scan runs off-main anyway — no cold-start freeze.
        // Keeping it synchronous means `downloads` is fully populated the instant construction returns, so
        // Android Auto / media-browser clients never see 0 downloaded songs during the first moments (an async
        // fill would also have to reconcile removals that arrive mid-scan, which the merge did not handle).
        val result = mutableMapOf<String, Download>()
        downloadManager.downloadIndex.getDownloads().use { cursor ->
            while (cursor.moveToNext()) {
                result[cursor.download.request.id] = cursor.download
            }
        }
        downloads.value = result
        downloadsPaused.value = downloadManager.downloadsPaused
        syncProgressPolling()

        // Guest mode: what the last guest downloaded into the shared index and cache is not the owner's: removed (on the main
        // looper, the thread the download manager answers on; this constructor runs off it), and never listed as downloaded
        // in the owner's library.
        val guestDownloads = iad1tya.echo.music.utils.GuestProfile.takeGuestDownloads(context)
        if (guestDownloads.isNotEmpty()) android.os.Handler(android.os.Looper.getMainLooper()).post {
            guestDownloads.filter { it in result }.forEach { downloadManager.removeDownload(it) }
        }

        // Reconcile the library's "downloaded" flag with the bytes on disk, and record (counts only) what an app update did
        // to the caches. Off the constructing thread: it walks the cache index and writes a few Room rows.
        scope.launch {
            guestDownloads.filter { it !in result }.forEach { runCatching { downloadCache.removeResource(it) } }
            OfflineIntegrity.run(context, database, downloadCache, playerCache, downloads.value)
            guestDownloads.forEach { runCatching { database.setDownloadedFlag(it, false) } }
        }
    }

    fun getDownload(songId: String): Flow<Download?> = downloads.map { it[songId] }

    fun release() {
        scope.cancel()
    }
}
