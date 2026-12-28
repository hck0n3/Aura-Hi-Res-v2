package iad1tya.echo.music.cloud

import android.content.Context
import android.net.Uri
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Credentials
import okhttp3.Request

/*
 * Registry rows 891-892 — one read-only HTTP server per connected cloud (`rclone serve http` started through rc), on
 * 127.0.0.1:<random free port> behind a random user/password pair (16 + 32 random bytes), started on demand inside a
 * daemon use and gone with the daemon when it idles out (row 888). The tag reader of the index and the player read
 * files through it with HTTP Range requests; media3's cache keeps the bytes (no rclone VFS cache).
 *
 * The URL carries the file's path, so it lives in memory only: never persisted, never logged. The credentials never
 * leave this object: [authorizationFor] hands the header to the loopback data source at open time.
 */
object CloudStreams {
    /** A serve of one remote on one daemon run ([client] identifies the run: a new daemon means a new serve). */
    class Serve internal constructor(
        internal val client: RcClient,
        val port: Int,
        internal val authorization: String,
    ) {
        override fun toString() = "Serve(port=$port)"
    }

    private val serves = ConcurrentHashMap<String, Serve>()
    private val lock = Mutex()

    /** Cloud songs the player is opening now (resolve and first bytes): the index's reads wait for them. */
    private val playerOpening = MutableStateFlow(0)

    /** Media3's loader thread: [block] resolves a cloud song for the player. */
    fun <T> whilePlayerOpens(block: () -> T): T {
        beginPlayerOpen()
        try {
            return block()
        } finally {
            endPlayerOpen()
        }
    }

    /** The player starts opening a cloud song; one [endPlayerOpen] for each, always. */
    fun beginPlayerOpen() {
        playerOpening.update { it + 1 }
    }

    fun endPlayerOpen() {
        playerOpening.update { it - 1 }
    }

    /**
     * Suspends while the player is opening a cloud song (no polling: it waits for the count to come back to 0), at most
     * [PLAYER_FIRST_MAX_MS]: an open that long has failed anyway ([CloudLoopbackHttp]'s read timeout).
     */
    suspend fun awaitPlayerOpened() {
        withTimeoutOrNull(PLAYER_FIRST_MAX_MS) { playerOpening.first { it == 0 } }
    }

    private val answering = ConcurrentHashMap<String, Boolean>()

    /** Row 2193: whether [remote] opened a song the last time it was asked in this process; null when nobody asked it yet. */
    fun answers(remote: String): Boolean? = answering[remote]

    /** The serve URL [uri] opened, or its cloud refused it. */
    internal fun noteAnswer(uri: Uri, ok: Boolean) {
        serves.entries.firstOrNull { it.value.port == uri.port || isFileOf(it.value, it.key, uri) }?.let { answering[it.key] = ok }
    }

    private const val PLAYER_FIRST_MAX_MS = 30_000L

    /** Inside [RcloneDaemon.use]: this run's serve of [remote], started when there is none yet. */
    suspend fun ensureServe(client: RcClient, remote: String): Serve = lock.withLock {
        serves[remote]?.takeIf { it.client === client }?.let { return@withLock it }
        var failure: IOException? = null
        // The free port is probed and released before rclone binds it: if another app took it meanwhile, once more.
        repeat(2) {
            val port = RcloneDaemon.freeLoopbackPort()
            val user = RcloneDaemon.randomToken(16)
            val pass = RcloneDaemon.randomToken(32)
            try {
                withContext(Dispatchers.IO) { client.call(RcRequests.serveStart(remote, port, user, pass)) }
                val serve = Serve(client, port, Credentials.basic(user, pass))
                serves[remote] = serve
                return@withLock serve
            } catch (e: RcException) {
                failure = e
            }
        }
        throw failure ?: IOException("cloud serve did not start")
    }

    /** `http://127.0.0.1:<port>/<path, percent-encoded>`. In memory only. */
    fun url(serve: Serve, path: String): String = "http://127.0.0.1:${serve.port}/${CloudPaths.encode(path)}"

    /**
     * Row 2319: the same file asked for directly to the daemon (`--rc-serve`). The serve lists every folder on a song's path
     * before opening it (OneDrive, 605 songs a folder: 15.7 s to the first byte against 1.85 s); this asks for the one file.
     */
    internal fun fileUrl(serve: Serve, remote: String, path: String): String =
        "http://127.0.0.1:${serve.client.port}/%5B$remote:%5D/${CloudPaths.encode(path)}"

    private fun isFileOf(serve: Serve, remote: String, uri: Uri): Boolean =
        uri.port == serve.client.port && uri.pathSegments.firstOrNull() == "[$remote:]"

    /** The Authorization header for a URL of a serve of this process, or null (not a serve URL, or a serve now gone). */
    fun authorizationFor(uri: Uri): String? {
        if (uri.scheme != "http" || uri.host != "127.0.0.1") return null
        val port = uri.port
        return serves.values.firstOrNull { it.port == port }?.authorization
            ?: serves.entries.firstOrNull { isFileOf(it.value, it.key, uri) }?.value?.client?.authorization
    }

    /** What the player (row 892) or the downloader (row 893) gets for a cloud song id. */
    sealed interface Target {
        /** [url] carries the path: never log it ([toString] leaves it out). */
        class Ready(val url: String) : Target {
            override fun toString() = "Ready"
        }

        /** The song is not in the index (the cloud's folder was unchosen, or the file went away). */
        data object NotIndexed : Target

        data class Failed(val failure: CloudFailure) : Target
    }

    /**
     * Starts the daemon and the serve if needed (blocking up to the daemon's start). Off the main thread. Row 2319: [direct] starts
     * sooner, but a read cut halfway is the caller's to resume (media3 does); the serve resumes it itself.
     */
    suspend fun target(context: Context, songId: String, direct: Boolean = true): Target {
        // A song new to the index may be in the library before the index file being written: then it waits for that write.
        val record = CloudLibraryStore.current(context).files.firstOrNull { it.id == songId }
            ?: CloudLibraryStore.read(context).files.firstOrNull { it.id == songId } ?: return Target.NotIndexed
        return try {
            RcloneDaemon.use(context) { client ->
                val serve = ensureServe(client, record.remote)
                Target.Ready(if (direct) fileUrl(serve, record.remote, record.path) else url(serve, record.path))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Target.Failed(
                failureOf(e).also { if (it == CloudFailure.RECONNECT || it == CloudFailure.DENIED) answering[record.remote] = false },
            )
        }
    }

    /**
     * Owner 2026-12-24 («le cuesta bastante en empezar a reproducir»): Biblioteca ▸ Nube is open, so a song may be tapped. The
     * daemon and each cloud's serve start now (the account's sign-in and drive are reached once here, not after the tap); with
     * nothing played they stop on their own after the daemon's idle time (row 888). Never on mobile data's index rules: this
     * is a few small requests, like opening the page of a streaming app.
     *
     * Row 2334: a cloud is asked for every folder of a song's path, one after another, before the song itself, and the daemon remembers
     * them while it runs. The folder all the songs share is asked for now; with [songIds] (an album's page), the folders of those songs.
     */
    suspend fun prewarm(context: Context, songIds: Set<String>? = null) {
        // A daemon already up is kept up a while more and its serves started (one already started costs nothing). A cloud
        // that refused last time is not waited on (a tap would wait behind its serve start).
        val files = CloudLibraryStore.current(context).files.filter { songIds == null || it.id in songIds }
        val remotes = files.mapTo(LinkedHashSet()) { it.remote }.filter { answers(it) != false }
        if (remotes.isEmpty()) return
        try {
            // A cloud that does not answer (disconnected) does not keep the others cold.
            RcloneDaemon.use(context) { client ->
                for (remote in remotes) {
                    try {
                        val serve = ensureServe(client, remote)
                        val paths = files.filter { it.remote == remote }.map { it.path }
                        for (folder in foldersToWarm(paths, each = songIds != null)) reachFolder(serve, remote, folder)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // The tap resolves again and says why.
        }
    }

    /** Pure: the deepest folder all [paths] share, or with [each] the folders they are in ([FOLDERS_AT_ONCE] at most). Never the root. */
    internal fun foldersToWarm(paths: List<String>, each: Boolean): List<String> {
        val folders = paths.mapTo(LinkedHashSet()) { it.trim('/').substringBeforeLast('/', "") }
        if (each) return folders.filter { it.isNotEmpty() }.take(FOLDERS_AT_ONCE)
        val shared = folders.map { it.split('/') }.reduceOrNull { a, b -> a.zip(b).takeWhile { (x, y) -> x == y }.map { it.first } }
        return listOfNotNull(shared?.joinToString("/")?.takeIf { it.isNotEmpty() })
    }

    /** A name that is not there costs one look inside [folder]: no list, no song (as Aura PC does). The answer does not matter. */
    private suspend fun reachFolder(serve: Serve, remote: String, folder: String) = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(fileUrl(serve, remote, "$folder/aura")).head().header("Authorization", serve.client.authorization).build()
        CloudLoopbackHttp.client.newCall(request).execute().close()
    }

    private const val FOLDERS_AT_ONCE = 3

    internal fun failureOf(e: Throwable): CloudFailure = when (e) {
        is RcloneDaemon.NoBinaryException -> CloudFailure.NO_BINARY
        // The account was disconnected (fs/fs.go ErrorNotFoundInConfigFile): its songs stay, they need it connected again.
        is RcException -> if (NOT_CONFIGURED in e.rcError) CloudFailure.RECONNECT else CloudLoginPolicy.classify(e.rcError)
        else -> CloudFailure.OTHER
    }

    private const val NOT_CONFIGURED = "didn't find section in config file"
}
