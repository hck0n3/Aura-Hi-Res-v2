package iad1tya.echo.music.cloud

import android.content.Context
import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.okhttp.OkHttpDataSource
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient

/*
 * Registry row 892 — playing a cloud song: «streaming por HTTP en 127.0.0.1 hacia la caché de media3».
 *
 *  1. The stream resolver (StreamResolution.kt) sees a cloud id ([isCloudSongId]). Every byte already on disk (a
 *     download, or a complete copy in the listen cache) plays as is: no daemon, no network. Otherwise the app's offline
 *     rules apply exactly as for a direct URL (Modo sin conexión, no network, the offline session: the offline queue
 *     takes over). Otherwise [resolve] starts the daemon and that cloud's read-only serve (on demand, [CloudStreams]) and
 *     hands media3 `http://127.0.0.1:<port>/<path>`: the URL lives in that DataSpec only, never persisted or logged.
 *  2. [CloudRoutingDataSource] sends a cloud song (its cache key is its id) through [cacheChain]: the downloads cache
 *     read-only, then the listen cache keyed by the song id (so a replay or a seek back is served from disk), then
 *     [CloudLoopbackDataSource], which adds the Authorization header at open time (from [CloudStreams], never in the
 *     DataSpec media3 keeps) through a client that never uses a proxy (row 864).
 *  3. While a resolved stream is open the daemon is held ([RcloneDaemon.retainForStream]) — from [CloudRoutingDataSource]'s
 *     open, right after the resolve, so a song partly in the listen cache still has its serve when the cached part ends —
 *     and released on close; the daemon's idle stop (row 888) then ends the serve with it.
 * A dead end says why and the song is skipped: «Vuelve a conectar tu nube» (the account was disconnected or its
 * permission expired), «Esta canción ya no está en tu nube» (not in the index any more).
 */

/** A cloud song that cannot be streamed: [reason] null = not in the index. Carries no path or URL. */
class CloudPlaybackException(val reason: CloudFailure?) : IOException("cloud stream ${reason?.name ?: "NOT_INDEXED"}") {
    /** The account must be connected again (disconnected, permission withdrawn or expired). */
    val needsReconnect: Boolean get() = reason == CloudFailure.RECONNECT || reason == CloudFailure.DENIED
}

object CloudPlayback {
    /** Every byte of [id] is in [cache] (a complete download or listen-cache copy): it plays with no network. */
    fun isComplete(cache: Cache, id: String): Boolean = runCatching {
        val length = ContentMetadata.getContentLength(cache.getContentMetadata(id))
        length > 0 && cache.isCached(id, 0, length)
    }.getOrDefault(false)

    /** Loader thread (it already blocks on resolves): the serve URL of [songId], starting the daemon if needed. */
    fun resolve(context: Context, dataSpec: DataSpec, songId: String): DataSpec {
        val startedAt = System.currentTimeMillis()
        return when (val target = CloudStreams.whilePlayerOpens { runBlocking(Dispatchers.IO) { CloudStreams.target(context, songId) } }) {
            is CloudStreams.Target.Ready -> dataSpec.withUri(Uri.parse(target.url)).also { CloudPlayLog.resolved(System.currentTimeMillis() - startedAt) }
            CloudStreams.Target.NotIndexed -> throw CloudPlaybackException(null)
            is CloudStreams.Target.Failed -> throw CloudPlaybackException(target.failure)
        }
    }

    /** Row 2334: the first bytes of a cloud song and the whole file's length. */
    class Head(val data: ByteArray, val total: Long)

    /** Row 2334: up to [bytes] from the start of [songId], or null when its cloud does not give them or the file is no longer than that. Off the main thread. */
    suspend fun head(context: Context, songId: String, bytes: Long): Head? = withContext(Dispatchers.IO) {
        val target = CloudStreams.target(context, songId) as? CloudStreams.Target.Ready ?: return@withContext null
        // The song playing goes first, if it is opening its own cloud now.
        CloudStreams.awaitPlayerOpened()
        val source = CloudLoopbackDataSource(null, forPlayer = false)
        try {
            source.open(DataSpec.Builder().setUri(Uri.parse(target.url)).setLength(bytes).build())
            val total = source.responseHeaders.entries.firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
                ?.value?.firstOrNull()?.substringAfterLast('/')?.toLongOrNull()?.takeIf { it > bytes } ?: return@withContext null
            val data = ByteArray(bytes.toInt())
            var at = 0
            while (at < data.size) {
                ensureActive()
                val read = source.read(data, at, data.size - at)
                if (read < 0) break
                at += read
            }
            if (at == data.size) Head(data, total) else null
        } finally {
            runCatching { source.close() }
        }
    }

    /** The cloud songs' cache chain (see the file comment, step 2). */
    fun cacheChain(downloadCache: Cache, playerCache: Cache): DataSource.Factory =
        CacheDataSource.Factory()
            .setCache(downloadCache)
            .setCacheWriteDataSinkFactory(null)
            .setUpstreamDataSourceFactory(
                CacheDataSource.Factory()
                    .setCache(playerCache)
                    .setUpstreamDataSourceFactory(CloudLoopbackDataSource.Factory()),
            )
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /** [default] for every song but a cloud one, which goes through [cacheChain]. */
    fun routing(default: DataSource.Factory, downloadCache: Cache, playerCache: Cache): DataSource.Factory =
        CloudRoutingDataSource.Factory(default, cacheChain(downloadCache, playerCache))
}

/** Loopback only, never through a proxy the user set for the catalog (row 864), so the credentials stay on the phone. */
internal object CloudLoopbackHttp {
    val client: OkHttpClient = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        // Row 2055: a kept connection the daemon had already closed failed the next song's open at once (EOFException in 0-2 ms), and
        // with no retry that open was lost. A new loopback connection costs nothing.
        .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
        .build()
}

/**
 * Opens a serve URL of this process with its Authorization header and holds the daemon while it is open. Any other URI
 * goes to [upstream]; with none (the playback chain), it is refused: a cloud song never reaches another network.
 */
/** [forPlayer]: the player's chain (the index waits for it, and why it failed goes to the log); a download or a share not. */
class CloudLoopbackDataSource(private val upstream: DataSource?, private val forPlayer: Boolean = true) : DataSource {
    private val loopback: DataSource =
        OkHttpDataSource.Factory(if (forPlayer) CloudHedgedCalls(CloudLoopbackHttp.client) else CloudLoopbackHttp.client).createDataSource()
    private var current: DataSource? = null
    private var retained = false
    private var opening = false

    override fun addTransferListener(transferListener: TransferListener) {
        loopback.addTransferListener(transferListener)
        upstream?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val authorization = CloudStreams.authorizationFor(dataSpec.uri)
        if (authorization == null) {
            // Row 1987 review: thrown before the logged open, so said here.
            val other = upstream ?: throw IOException("cloud stream not resolved").also { if (forPlayer) CloudPlayLog.notOpened("not_resolved") }
            current = other
            return other.open(dataSpec)
        }
        retained = RcloneDaemon.retainForStream()
        // The daemon (and so this serve) is gone: never dial a dead port (a ConnectException reads as «no internet»).
        if (!retained) throw IOException("cloud stream ended").also { if (forPlayer) CloudPlayLog.notOpened("daemon_gone") }
        current = loopback
        // The cloud itself is reached here, also when the cached start of a song runs out mid-read: the index's cloud
        // requests wait from here to the first bytes, and a failure says why in the shared log.
        if (forPlayer) {
            CloudStreams.beginPlayerOpen()
            opening = true
        }
        val startedAt = System.currentTimeMillis()
        return try {
            loopback.open(dataSpec.withAdditionalHeaders(mapOf("Authorization" to authorization)))
                .also {
                    CloudStreams.noteAnswer(dataSpec.uri, ok = true)
                    if (forPlayer) CloudPlayLog.opened(System.currentTimeMillis() - startedAt)
                }
        } catch (e: Throwable) {
            opened()
            if (forPlayer) CloudPlayLog.openFailed(e, System.currentTimeMillis() - startedAt)
            // 404 and 416 are about this file, not about its cloud.
            if (e is HttpDataSource.InvalidResponseCodeException && e.responseCode != 404 && e.responseCode != 416) {
                CloudStreams.noteAnswer(dataSpec.uri, ok = false)
            }
            throw e
        }
    }

    private fun opened() {
        if (opening) {
            opening = false
            CloudStreams.endPlayerOpen()
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        (current ?: throw IOException("not open")).read(buffer, offset, length).also { opened() }

    override fun getUri(): Uri? = current?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = current?.responseHeaders ?: emptyMap()

    override fun close() {
        val source = current
        current = null
        try {
            source?.close()
        } finally {
            opened()
            if (retained) {
                retained = false
                RcloneDaemon.releaseStream()
            }
        }
    }

    class Factory(private val upstream: DataSource.Factory? = null, private val forPlayer: Boolean = true) : DataSource.Factory {
        override fun createDataSource(): DataSource = CloudLoopbackDataSource(upstream?.createDataSource(), forPlayer)
    }
}

/** Above the caches: a cloud song (its key is its id) goes to [cloud], every other song to [default], untouched. */
class CloudRoutingDataSource(private val default: DataSource, private val cloud: DataSource) : DataSource {
    private var current: DataSource? = null
    private var retained = false
    private var opening = false

    override fun addTransferListener(transferListener: TransferListener) {
        default.addTransferListener(transferListener)
        cloud.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val target = if (dataSpec.key?.isCloudSongId() == true) cloud else default
        // A song resolved to its serve holds the daemon for the whole stream, the cached part included (bytes on disk
        // keep their own URI and hold nothing).
        if (target === cloud && CloudStreams.authorizationFor(dataSpec.uri) != null) retained = RcloneDaemon.retainForStream()
        current = target
        if (target !== cloud) return target.open(dataSpec)
        // Owner 2026-12-24: the song playing gets its cover looked for now, if the index has none for it yet.
        dataSpec.key?.let(CloudNowPlaying::opened)
        // The index's cloud requests wait from here to the song's first bytes (or its close): the player goes first.
        CloudStreams.beginPlayerOpen()
        opening = true
        return try {
            target.open(dataSpec)
        } catch (e: Throwable) {
            opened()
            throw e
        }
    }

    private fun opened() {
        if (opening) {
            opening = false
            CloudStreams.endPlayerOpen()
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        (current ?: throw IOException("not open")).read(buffer, offset, length).also { opened() }

    override fun getUri(): Uri? = current?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = current?.responseHeaders ?: emptyMap()

    override fun close() {
        val source = current
        current = null
        try {
            source?.close()
        } finally {
            opened()
            if (retained) {
                retained = false
                RcloneDaemon.releaseStream()
            }
        }
    }

    class Factory(private val default: DataSource.Factory, private val cloud: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = CloudRoutingDataSource(default.createDataSource(), cloud.createDataSource())
    }
}
