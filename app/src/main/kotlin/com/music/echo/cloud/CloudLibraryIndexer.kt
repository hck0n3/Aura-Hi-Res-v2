package iad1tya.echo.music.cloud

import android.content.Context
import android.net.ConnectivityManager
import com.music.innertube.YouTube
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.LocalArtistNameExceptionsKey
import iad1tya.echo.music.constants.LocalArtistSeparatorsKey
import iad1tya.echo.music.constants.OfflineModeKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.AlbumArtistMap
import iad1tya.echo.music.db.entities.AlbumEntity
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.FormatEntity
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.db.entities.SongAlbumMap
import iad1tya.echo.music.db.entities.SongArtistMap
import iad1tya.echo.music.db.entities.SongEntity
import iad1tya.echo.music.di.ApplicationScope
import iad1tya.echo.music.extensions.isInternetConnected
import iad1tya.echo.music.localmedia.LocalArtistSplitRules
import iad1tya.echo.music.localmedia.localArtistId
import iad1tya.echo.music.localmedia.matchMovedLocalSongs
import iad1tya.echo.music.localmedia.splitArtistNames
import iad1tya.echo.music.playback.AuraOwnState
import iad1tya.echo.music.utils.AppleMusicAlbumPage
import iad1tya.echo.music.utils.dataStore
import java.io.IOException
import java.time.Instant
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Registry row 891 — indexes the folders the user chose in each connected cloud into the library.
 *
 * WHEN: only when the user asks («Actualizar» on the cloud page), right after choosing folders, and at most once per app
 * start when the last index is older than [CloudIndexPolicy.STALE_AFTER_MS] — and that automatic one only on an
 * unmetered network (the automatic-downloads rule, HALLAZGO-037). Never on a timer, never while nobody asked.
 *
 * HOW: a bounded, cancellable walk ([CloudFolderWalk]); a file whose size and date did not change keeps the tags read
 * last time, the others are read through the serve with Range requests of their header only ([CloudTagReader]): all of
 * them when the user asked, at most [CloudIndexPolicy.MAX_TAG_READS_PER_RUN] in the automatic run (the rest keep their
 * file name until the next run). See [run] for the three steps.
 *
 * DATA SAFETY (rows 694, 881-882): a cloud that is disconnected or cannot be listed changes nothing; a folder that could
 * not be listed completely keeps every song it had; a file moved or renamed in the cloud (same size, title, album and
 * duration, one-to-one) takes its likes, playlist entries, history and play counts to its new id; a song that went away
 * is deleted only when nothing of the user's hangs on it (no like, no play time, no playlist, no history, no download).
 *
 * Logs: counts only (rule 4) — never a path, a file name, a title or an artist.
 */
@Singleton
class CloudLibraryIndexer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    @ApplicationScope private val appScope: CoroutineScope,
) {
    /**
     * Songs played still to be looked at ([lookNow]): one at a time, between indexes; an index running reads them first, in
     * its next batch ([run]), and they are looked at once it ends.
     */
    private val played = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** The last song looked at: a seek opens it again. */
    @Volatile
    private var lastLooked: String? = null

    /**
     * Owner 2026-12-24 («desde que le dé reproducir tiene que leer la portada de lo que tenga si no la ha cargado; y si no
     * buscarla en la carpeta, y si no, identificar de qué álbum es y, si no, la del artista desde YouTube»): the song played
     * gets now what the index would give it later: its own cover and tags, its folder's cover, then the internet's (Wi-Fi
     * only, like every lookup). Once per song played (a seek opens it again).
     */
    private fun onPlayed(songId: String) {
        if (songId == lastLooked) return
        played += songId
        lookPlayed()
    }

    /** Looks at the songs played, if no index (nor another look) holds the lock; whoever holds it calls this when done. */
    private fun lookPlayed() {
        if (played.isEmpty() || !mutex.tryLock()) return
        appScope.launch(Dispatchers.IO) {
            try {
                var next = played.firstOrNull()
                while (next != null) {
                    val songId: String = next
                    played.remove(songId)
                    try {
                        if (lookNow(songId)) lastLooked = songId
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        Timber.tag(TAG).w("cloud: cover on play not found (%s)", CloudLogLabel.of(e))
                    }
                    next = played.firstOrNull()
                }
            } finally {
                mutex.unlock()
            }
            // Played while the lock was let go.
            lookPlayed()
        }
    }

    /** False: not looked at now (offline, no network), so played again it is tried again. */
    private suspend fun lookNow(songId: String): Boolean {
        if (context.dataStore.data.first()[OfflineModeKey] == true || !context.isInternetConnected()) return false
        val before = CloudLibraryStore.read(context).files
        val record = before.firstOrNull { it.id == songId } ?: return true
        var now = record
        var failed = false
        // On mobile data a song whose tags were read is not read again only for its cover (as in the index, step 2): played
        // again on Wi-Fi it is.
        val artOnly = !CloudIndexPolicy.needsTagRead(record, record.size, record.modTimeMs) && CloudIndexPolicy.needsArtLook(record)
        if (artOnly && isMetered()) failed = true
        if (CloudIndexPolicy.needsTagRead(record, record.size, record.modTimeMs) || (artOnly && !failed)) {
            now = RcloneDaemon.use(context) { client ->
                // The player first: its own open goes ahead of this listing and read.
                CloudStreams.awaitPlayerOpened()
                val serve = CloudStreams.ensureServe(client, record.remote)
                // Its folder's cover: that one folder listed (the index lists them all only when it runs).
                val folderArt = runCatching {
                    CloudFolderWalk.walk(
                        listOf(record.folder),
                        list = { dir -> RcResponses.entries(client.call(RcRequests.list(record.remote, dir))) },
                        maxDepth = 0,
                    ).folderArt
                }.getOrDefault(emptyMap())
                readOne(record, serve, folderArt, java.util.concurrent.ConcurrentHashMap())
            } ?: record.also { failed = true }
        }
        val rules = splitRules()
        val known = CloudTagFallback.knownArtists(before) { splitArtistNames(it, rules) }
        if (!isMetered() && CloudIndexPolicy.needsWebLook(now, known)) {
            val asked = lookOnline(listOf(now), known, limit = 1, ytmLimit = 1, stillUnmetered = { !isMetered() }) { _, _ -> }
            asked.updated.firstOrNull()?.let { now = it }
            // Nothing answered (Deezer's answer still waiting for YouTube Music is an answer: asked again by the index).
            if (asked.updated.isEmpty()) failed = true
        }
        if (now == record) return !failed
        val found = now
        val after = CloudLibraryStore.update(context) { state -> state.copy(files = state.files.map { if (it.id == songId) found else it }) }
        apply(listOf(found), after.files, before, settled = emptySet(), mayDelete = false)
        return !failed
    }

    enum class Trigger { USER, FOLDERS_CHOSEN, APP_START }

    data class Summary(
        val songs: Int,
        val tagsRead: Int,
        val tagsPending: Int,
        val removed: Int,
        val kept: Int,
        val moved: Int,
        val complete: Boolean,
    )

    /** Where a running index is, for the progress the cloud pages draw. Counts only. */
    enum class Step { LISTING, READING, ONLINE, SAVING }

    data class Progress(val step: Step, val folders: Int = 0, val songs: Int = 0, val read: Int = 0, val toRead: Int = 0)

    private val mutex = Mutex()

    init {
        appScope.launch { CloudNowPlaying.opened.collect { onPlayed(it) } }
    }
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress.asStateFlow()

    @Volatile
    private var autoChecked = false

    /** Once per app process: indexes when something is chosen, the index is stale and the network is unmetered. */
    suspend fun indexIfStale() {
        if (autoChecked) return
        autoChecked = true
        val state = CloudLibraryStore.read(context)
        if (state.folders.values.all { it.isEmpty() }) return
        // An index the app's process did not live to finish goes on when the user opens the app, stale or not, as an
        // automatic one (it never deletes a song), at most [MAX_RESUMES] times in a row.
        val resumes = CloudIndexKeepAlive.resumes(context)
        if (resumes != null && resumes >= MAX_RESUMES) CloudIndexKeepAlive.clear(context)
        val resume = resumes != null && resumes < MAX_RESUMES
        if (!resume && !CloudIndexPolicy.isStale(state.lastIndexAtMs, System.currentTimeMillis())) return
        // Row 891: «once per app start» means the user opening the app, never a process Android started in the background
        // (a job, the player): it waits here for an activity of the app to start.
        CloudIndexKeepAlive.awaitAppOnScreen(context)
        // The wait can be long: an index the user ran meanwhile carries on, or has finished (and cleared the mark).
        if (_wanted.value > 0) return
        val resumesNow = if (resume) CloudIndexKeepAlive.resumes(context) ?: return else null
        if (RcloneBinary.path(context) == null || !context.isInternetConnected()) return
        val metered = runCatching { context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered }.getOrNull()
        if (metered != false) return
        if (resumesNow != null) CloudIndexKeepAlive.resumed(context, resumesNow + 1)
        // Owner 2026-12-22 («no continúa por donde iba»): a resumed import the user had started reads all it has left, like
        // that one; the daily automatic one keeps its caps. Both stay automatic runs (they never delete a song).
        resumeNext = resumesNow != null && CloudIndexKeepAlive.userRun(context)
        try {
            index(Trigger.APP_START)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).w("cloud: automatic index not applied (%s)", CloudLogLabel.of(e))
        }
    }

    private val _wanted = MutableStateFlow(0)

    /** Indexes running or waiting for the one running: the foreground job ([CloudIndexKeepAlive]) lasts while above 0. */
    val wanted: StateFlow<Int> = _wanted.asStateFlow()

    suspend fun index(trigger: Trigger): Summary {
        _wanted.update { it + 1 }
        // Asked by the user while another index holds the lock: if the app dies while this one waits, it is still the
        // user's own that the next opening resumes.
        if (trigger != Trigger.APP_START) CloudIndexKeepAlive.mark(context, userAsked = true)
        // Owner 2026-12-22: the import goes on with the app left or the screen locked (a foreground job holds the process).
        CloudIndexKeepAlive.start(context)
        try {
            return mutex.withLock { indexLocked(trigger) }
        } finally {
            _wanted.update { it - 1 }
            // The songs played during it that it did not finish (the internet's covers, those past its batches).
            lookPlayed()
        }
    }

    private suspend fun indexLocked(trigger: Trigger): Summary {
        // Looked at again under the lock: a user's index that ran meanwhile may have finished it (and cleared the mark).
        resuming = trigger == Trigger.APP_START && resumeNext && CloudIndexKeepAlive.userRun(context)
        if (trigger == Trigger.APP_START) resumeNext = false
        _running.value = true
        _progress.value = Progress(Step.LISTING)
        CloudIndexKeepAlive.mark(context, userAsked = trigger != Trigger.APP_START)
        try {
            // Stopped for mobile data: not done, so the next opening on Wi-Fi goes on with it (the mark stays).
            // Its resumes are for runs the app did not live through: one that ended on mobile data starts them again.
            return withContext(Dispatchers.IO) { runRestarting(trigger) }.also {
                // Owner 2026-12-24 («que sea capaz de reanudar las cargas»): files the network did not let it read are
                // not a finished import either: the mark stays as it is, so the next opening goes on (resumes counted).
                if (stoppedForData) CloudIndexKeepAlive.resumed(context, 0) else if (!readsFailed) CloudIndexKeepAlive.clear(context)
            }
        } catch (e: CancellationException) {
            // The app's process is going away: the mark stays and the next app start resumes this index.
            throw e
        } catch (e: Throwable) {
            // The daemon lost more times than it is started again: the next opening goes on (resumes counted).
            if (e !is DaemonLostException && !(underUse && daemonLost())) CloudIndexKeepAlive.clear(context)
            throw e
        } finally {
            _progress.value = null
            _running.value = false
        }
    }

    /**
     * The rclone daemon stopped under a running index (Android stops a background app's child processes): it is started
     * again and the index goes on, up to [MAX_DAEMON_RESTARTS] times. What was read and saved before is not read again.
     */
    private suspend fun runRestarting(trigger: Trigger): Summary {
        for (restart in 0 until MAX_DAEMON_RESTARTS) {
            try {
                return run(trigger)
            } catch (e: IOException) {
                // Only a failure under the daemon's use can be the daemon going away (Android stops a background app's
                // child processes); a failed start or a later step goes up as it is.
                if (e !is DaemonLostException && !(underUse && daemonLost())) throw e
                Timber.tag(TAG).w("cloud: rclone daemon lost mid-index, starting it again (%s)", CloudLogLabel.of(e))
            }
        }
        return run(trigger)
    }

    /**
     * Owner 2026-12-21 («importar sin descargar la biblioteca»): three steps, so an 80 GB library shows up at once and
     * fills in while the import goes on.
     *  1. LIST every chosen folder ([CloudIndexPolicy.LIST_PARALLELISM] at once) and write the songs straight away: a
     *     new file shows with its file name, a known one keeps the tags read last time.
     *  2. READ the tags (and the cover) of the new and changed files, [CloudIndexPolicy.TAG_READ_PARALLELISM] at once,
     *     only the header bytes of each ([CloudTagReader]); every [CloudIndexPolicy.TAG_BATCH] the songs read are written.
     *     A run the user asked for reads them all; the automatic one at most [CloudIndexPolicy.MAX_TAG_READS_PER_RUN].
     *  3. Only then the gone files of the clouds listed completely (moved, deleted or kept, rows 881-882), with the tags
     *     of the new files read, so a moved file is still recognised.
     * Nothing of a song is downloaded: playing it streams it (row 892).
     */
    private suspend fun run(trigger: Trigger): Summary {
        underUse = false
        stoppedForData = false
        readsFailed = false
        val ctx = currentCoroutineContext()
        val state = CloudLibraryStore.read(context)
        val stored = state.files
        var records = stored
        val seenAll = ArrayList<CloudFileRecord>()
        // Clouds listed completely this run (or with nothing chosen any more): only their vanished songs may go.
        val settled = HashSet<String>()
        // Cloud -> folder -> the path of its cover image.
        val folderArt = HashMap<String, Map<String, String>>()
        var tagReads = 0
        val startedAt = System.currentTimeMillis()
        var pending = 0
        var complete = true
        var outcome = Outcome(removed = 0, kept = 0, moved = 0)
        var metered = true
        var toReadCount = 0
        // Internet lookups this run may still make (step 2's batches, then step 2b).
        var webBudget = CloudIndexPolicy.webLookupLimit(userAsked = trigger != Trigger.APP_START || resuming)
        val webRules = splitRules()
        // Deezer refused for now, or did not answer: no more lookups this run (the next one asks again).
        var webStopped = false
        RcloneDaemon.use(context) { client ->
            underUse = true
            daemonOfRun = RcloneDaemon.generation
            val configured = RcResponses.remotes(client.call(RcRequests.listRemotes())).toSet()
            val remotes = (state.folders.keys + records.map { it.remote }).distinct()
            val pool = Executors.newFixedThreadPool(CloudIndexPolicy.LIST_PARALLELISM)
            try {
                for (remote in remotes) {
                    // A disconnected cloud is never touched: its songs, likes and lists wait for it to be connected again.
                    if (remote !in configured) {
                        if (state.folders[remote].orEmpty().isNotEmpty()) complete = false
                        continue
                    }
                    val chosen = CloudIndexPolicy.outermost(state.folders[remote].orEmpty())
                    val foldersBefore = _progress.value?.folders ?: 0
                    val songsBefore = seenAll.size
                    val walk = CloudFolderWalk.walk(
                        chosen = chosen,
                        list = { dir -> RcResponses.entries(client.call(RcRequests.list(remote, dir))) },
                        checkActive = { ctx.ensureActive() },
                        parallelism = CloudIndexPolicy.LIST_PARALLELISM,
                        listWave = { dirs ->
                            pool.invokeAll(
                                dirs.map { dir ->
                                    Callable {
                                        // The player first: a cloud song being opened goes ahead of the listing too.
                                        runBlocking { CloudStreams.awaitPlayerOpened() }
                                        RcResponses.entries(client.call(RcRequests.list(remote, dir)))
                                    }
                                },
                            )
                                .map { future ->
                                    try {
                                        kotlin.Result.success(future.get())
                                    } catch (e: ExecutionException) {
                                        kotlin.Result.failure(e.cause ?: e)
                                    }
                                }
                        },
                        onProgress = { listed, found ->
                            _progress.value = Progress(Step.LISTING, folders = foldersBefore + listed, songs = songsBefore + found)
                        },
                    )
                    if (walk.completeFolders.size < chosen.size) complete = false else settled += remote
                    folderArt[remote] = walk.folderArt
                    val previousById = records.associateBy { it.id }
                    // A file moved or renamed in the cloud is not a new one.
                    val moved = CloudIndexPolicy.movedFrom(
                        previous = records.filter { it.remote == remote },
                        now = walk.files.associate { CloudSongIds.of(remote, it.path) to (it.size to it.modTimeMs) },
                    )
                    val firstImport = state.files.isEmpty()
                    val seen = walk.files.map { entry ->
                        val id = CloudSongIds.of(remote, entry.path)
                        val previous = previousById[id]
                        CloudFileRecord(
                            id, remote, entry.path, entry.size, entry.modTimeMs, previous?.tags, previous?.tagsFor, previous?.art, previous?.artFor,
                            // The same file elsewhere keeps what the internet said of it (its album, which row 882 compares).
                            (previous ?: moved[id])?.web, (previous ?: moved[id])?.webFor,
                            addedMs = if (firstImport) {
                                null
                            } else {
                                (previous ?: moved[id])
                                    .let { if (it == null) startedAt else it.addedMs }
                            },
                        )
                    }
                    records = CloudIndexPolicy.merge(records, remote, chosen, walk.completeFolders, seen).records
                    seenAll += seen
                }
            } finally {
                pool.shutdownNow()
            }
            // A listing cut by the daemon going away is not a complete one: start again rather than go on without it.
            if (daemonLost()) throw DaemonLostException()

            // Step 1: the songs show now (file names for the new ones), before a single tag is read.
            ctx.ensureActive()
            _progress.value = Progress(Step.SAVING, folders = _progress.value?.folders ?: 0, songs = seenAll.size)
            apply(seenAll, records, stored, settled = emptySet(), mayDelete = false)
            val listedRecords = records
            CloudLibraryStore.update(context) { it.copy(files = listedRecords) }

            // Step 2: tags and covers of the new and changed files (new ones first), a batch at a time. On mobile data a
            // file whose tags were already read is not read again only to look for its cover: that waits for Wi-Fi.
            metered = runCatching { context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered }.getOrNull() != false
            val candidates = seenAll.filter {
                CloudIndexPolicy.needsTagRead(it, it.size, it.modTimeMs) || (!metered && CloudIndexPolicy.needsArtLook(it))
            }.sortedBy { if (it.tags == null) 0 else 1 }
            val limit = CloudIndexPolicy.tagReadLimit(userAsked = trigger != Trigger.APP_START || resuming)
            val toRead = candidates.take(limit)
            toReadCount = toRead.size
            pending += candidates.size - toRead.size
            // The progress counts the whole library: what earlier runs read already, then each file as it is read.
            val readBefore = seenAll.size - candidates.size
            val readTotal = readBefore + toRead.size
            val readNow = java.util.concurrent.atomic.AtomicInteger(0)
            val serves = HashMap<String, CloudStreams.Serve>()
            val artLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()
            val readers = Dispatchers.IO.limitedParallelism(CloudIndexPolicy.TAG_READ_PARALLELISM)
            var lastWriteAt = System.currentTimeMillis()
            // Read since the last write: the library and the index on disk are written together, at most every
            // STORE_EVERY_MS (each write goes over the whole index, so not once per batch).
            val unwritten = LinkedHashMap<String, CloudFileRecord>()
            var unwrittenBase = records
            // Songs played meanwhile, read ahead of their turn (and not again in it).
            val readEarly = HashSet<String>()
            for ((batchIndex, planned) in toRead.chunked(CloudIndexPolicy.TAG_BATCH).withIndex()) {
                ctx.ensureActive()
                // Of this run's reads only (its cap, its Wi-Fi rule): the rest of them is looked at once it ends.
                val playedNow = played.toSet()
                val due = planned.filter { it.id !in readEarly }
                val first = toRead.drop((batchIndex + 1) * CloudIndexPolicy.TAG_BATCH).filter { it.id in playedNow && it.id !in readEarly }
                first.mapTo(readEarly) { it.id }
                val batch = first + due
                // Rows 891/1986 (HALLAZGO-037): a run nobody asked for now reads on Wi-Fi only, also when the phone moves
                // to mobile data mid-run; what is left waits for the next one.
                if (trigger == Trigger.APP_START && isMetered()) {
                    pending += toRead.drop(batchIndex * CloudIndexPolicy.TAG_BATCH).count { it.id !in readEarly || it.id in first.map(CloudFileRecord::id) }
                    stoppedForData = true
                    break
                }
                _progress.value = Progress(Step.READING, songs = seenAll.size, read = readBefore + readNow.get(), toRead = readTotal)
                for (remote in batch.map { it.remote }.distinct()) {
                    if (remote !in serves) serves[remote] = CloudStreams.ensureServe(client, remote)
                }
                val read = coroutineScope {
                    batch.map { record ->
                        async(readers) {
                            // The player first: a cloud song being opened goes ahead of the reads (same cloud, same limits).
                            CloudStreams.awaitPlayerOpened()
                            readOne(record, serves.getValue(record.remote), folderArt[record.remote].orEmpty(), artLocks).also {
                                val read = readBefore + readNow.incrementAndGet()
                                // Four readers at once: a count never steps back.
                                _progress.update { shown ->
                                    if (shown != null && shown.step == Step.READING && shown.read >= read) shown
                                    else Progress(Step.READING, songs = seenAll.size, read = read, toRead = readTotal)
                                }
                            }
                        }
                    }.awaitAll()
                }
                // Nothing read because the daemon went away: start again (the reads saved so far are kept).
                if (read.all { it == null } && daemonLost()) throw DaemonLostException()
                tagReads += batch.size
                val updated = read.filterNotNull()
                pending += read.count { it == null }
                if (read.any { it == null }) readsFailed = true
                if (updated.isNotEmpty()) {
                    val byId = updated.associateBy(CloudFileRecord::id)
                    records = records.map { byId[it.id] ?: it }
                    for (i in seenAll.indices) byId[seenAll[i].id]?.let { seenAll[i] = it }
                    updated.forEach { unwritten[it.id] = it }
                }
                // Owner 2026-12-23 («lo de mi nube sale sin portada»): a song with no cover in the cloud asks the internet
                // as the import goes, this batch's songs first, then those read in earlier runs — not only once all
                // 8000 are read (an import cut before that never got there). Wi-Fi only; Deezer, not the cloud.
                if (!metered && !webStopped && webBudget > 0 && !isMetered()) {
                    val known = CloudTagFallback.knownArtists(records) { splitArtistNames(it, webRules) }
                    val fresh = updated.mapTo(HashSet(), CloudFileRecord::id)
                    // An album folder with files still to read waits for them: its lookup is made once, with all of them.
                    val unreadFolders = toRead.drop((batchIndex + 1) * CloudIndexPolicy.TAG_BATCH).filter { it.id !in readEarly }
                        .mapTo(HashSet()) { it.remote to it.folder }
                    // A song playing does not wait for its album's other files.
                    val wanting = seenAll.filter {
                        CloudIndexPolicy.needsWebLook(it, known) && (it.id in played || (it.remote to it.folder) !in unreadFolders)
                    }
                        .sortedBy { if (it.id in played) 0 else if (it.id in fresh) 1 else 2 }
                    // Deezer only here (fast): YouTube Music, paced (row 1702), is asked in step 2b, with tag reading done.
                    val asked = lookOnline(wanting, known, minOf(webBudget, CloudIndexPolicy.TAG_BATCH), ytmLimit = 0, stillUnmetered = { !isMetered() }) { done, total ->
                        _progress.value = Progress(Step.ONLINE, songs = seenAll.size, read = done, toRead = total)
                    }
                    webBudget -= asked.asked
                    webStopped = asked.stopped
                    if (asked.updated.isNotEmpty()) {
                        val byId = asked.updated.associateBy(CloudFileRecord::id)
                        records = records.map { byId[it.id] ?: it }
                        for (i in seenAll.indices) byId[seenAll[i].id]?.let { seenAll[i] = it }
                        asked.updated.forEach { unwritten[it.id] = it }
                    }
                }
                val now = System.currentTimeMillis()
                val last = (batchIndex + 1) * CloudIndexPolicy.TAG_BATCH >= toRead.size
                if (unwritten.isNotEmpty() && (last || now - lastWriteAt >= STORE_EVERY_MS)) {
                    lastWriteAt = now
                    // Something new saved (not a read that found what was known): see [madeProgress].
                    val base = unwrittenBase.associateBy(CloudFileRecord::id)
                    val changed = unwritten.values.any { it != base[it.id] }
                    apply(unwritten.values.toList(), records, unwrittenBase, settled = emptySet(), mayDelete = false)
                    unwritten.clear()
                    unwrittenBase = records
                    val snapshot = records
                    CloudLibraryStore.update(context) { it.copy(files = snapshot) }
                    if (changed) madeProgress()
                }
                _progress.value = Progress(Step.READING, songs = seenAll.size, read = readBefore + readNow.get(), toRead = readTotal)
            }
            // Stopped early (mobile data): what was read is written now, not left for the next run to skip unshown.
            if (unwritten.isNotEmpty()) {
                apply(unwritten.values.toList(), records, unwrittenBase, settled = emptySet(), mayDelete = false)
                unwritten.clear()
                val snapshot = records
                CloudLibraryStore.update(context) { it.copy(files = snapshot) }
            }
            underUse = false
        }

        // Step 2b: the songs the cloud has no cover for (not in the file, not in its folder) ask the internet, on Wi-Fi only,
        // with the rclone daemon already let go (it is not needed for this nor for step 3).
        val rules = splitRules()
        val knownArtists = CloudTagFallback.knownArtists(records) { splitArtistNames(it, rules) }
        if (!metered && !webStopped && !isMetered()) {
            // Written every [STORE_EVERY_MS] too: a long run cut short keeps what it was told.
            val store: suspend (List<CloudFileRecord>) -> Unit = { answered ->
                val byId = answered.associateBy(CloudFileRecord::id)
                val before = records
                records = records.map { byId[it.id] ?: it }
                for (i in seenAll.indices) byId[seenAll[i].id]?.let { seenAll[i] = it }
                apply(answered, records, before, settled = emptySet(), mayDelete = false)
                val snapshot = records
                CloudLibraryStore.update(context) { it.copy(files = snapshot) }
                madeProgress()
            }
            val asked = lookOnline(
                seenAll.filter { CloudIndexPolicy.needsWebLook(it, knownArtists) },
                knownArtists,
                webBudget,
                ytmLimit = YTM_GROUPS_PER_RUN,
                stillUnmetered = { !isMetered() },
                storeSome = store,
            ) { done, total ->
                _progress.value = Progress(Step.ONLINE, songs = seenAll.size, read = done, toRead = total)
            }
            pending += asked.pending
            if (asked.updated.isNotEmpty()) store(asked.updated)
        }

        // Step 3: the files that went away, only for the clouds listed completely (rows 881-882).
        ctx.ensureActive()
        _progress.value = Progress(Step.SAVING, songs = seenAll.size, read = tagReads, toRead = toReadCount)
        outcome = apply(seenAll, records, records, settled, mayDelete = trigger != Trigger.APP_START)
        // Covers no file of the index points to any more (songs gone, folders unchosen) go with them.
        if (complete) CloudArtStore.prune(context, records.mapNotNullTo(HashSet()) { it.art })
        ctx.ensureActive()
        // A run stopped for mobile data is not an index done: its date stays, so the rest is not left for a day.
        CloudLibraryStore.update(context) {
            it.copy(files = records, lastIndexAtMs = if (stoppedForData) it.lastIndexAtMs else System.currentTimeMillis())
        }
        val summary = Summary(
            songs = records.size,
            tagsRead = tagReads,
            tagsPending = pending,
            removed = outcome.removed,
            kept = outcome.kept,
            moved = outcome.moved,
            complete = complete,
        )
        Timber.tag(TAG).i(
            "cloud: index %s songs=%d read=%d pending=%d removed=%d kept=%d moved=%d complete=%b",
            trigger.name, summary.songs, summary.tagsRead, summary.tagsPending, summary.removed, summary.kept, summary.moved,
            summary.complete,
        )
        return summary
    }

    /**
     * The tags and the cover of one file, through [serve]: the header bytes only ([CloudTagReader]), then the folder's
     * cover image when the file has none embedded and no song of its album folder brought one yet. Null = not read
     * (the next run tries again).
     */
    private fun readOne(
        record: CloudFileRecord,
        serve: CloudStreams.Serve,
        folderArt: Map<String, String>,
        artLocks: java.util.concurrent.ConcurrentHashMap<String, Any>,
    ): CloudFileRecord? {
        val fingerprint = CloudIndexPolicy.fingerprint(record.size, record.modTimeMs)
        val read = CloudTagReader.read(serveUrl(serve, record.path), serve.authorization, record.size) ?: return null
        // A file read with no tags at all never wipes the tags an earlier read found for the same version of it.
        val tags = if (read.tags == CloudTags() && record.tags != null && record.tagsFor == fingerprint) record.tags else read.tags
        val key = CloudArtStore.keyOf(record.remote, record.folder, tags.album)
        // One file of an album folder at a time looks for its cover; the others then find it stored.
        var art: String? = null
        var looked = true
        synchronized(artLocks.getOrPut(key) { Any() }) {
            val picture = read.picture
            when {
                CloudArtStore.exists(context, key) -> art = key
                picture != null && CloudArtStore.save(context, key, picture) -> art = key
                else -> {
                    val image = folderArt[record.folder]
                    if (image != null) {
                        val bytes = CloudTagReader.fetchSmall(serveUrl(serve, image), serve.authorization, CloudIndexPolicy.MAX_FOLDER_ART_BYTES)
                        when {
                            bytes != null && CloudArtStore.save(context, key, bytes) -> art = key
                            // Not fetched (the network): looked for again next time, not taken as «no cover».
                            bytes == null -> looked = false
                        }
                    }
                }
            }
        }
        return record.copy(
            tags = tags,
            tagsFor = fingerprint,
            art = art,
            artFor = if (looked) CloudIndexPolicy.artLookKey(record.size, record.modTimeMs) else null,
        )
    }

    /** An album is looked up by its album artist when tagged (a compilation's «Various Artists»), a song by its artist. */
    private fun lookupArtist(record: CloudFileRecord, byAlbum: Boolean, knownArtists: Map<String, String>): String {
        val albumArtist = record.tags?.albumArtist?.trim()?.takeIf { it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true) }
        return (if (byAlbum) albumArtist else null) ?: CloudTagFallback.named(record, knownArtists).artist.orEmpty()
    }

    /**
     * Owner 2026-12-24 («si las cargas de la nube quedan por la mitad, que sea capaz de reanudarlas, de toda la biblioteca y
     * de sus portadas, para que no tenga que iniciar cada vez»): a run that saved songs or covers was not a crash loop, so
     * its resumes count from 0 again; only one cut [MAX_RESUMES] times in a row without saving anything stops resuming.
     */
    private fun madeProgress() {
        if ((CloudIndexKeepAlive.resumes(context) ?: 0) > 0) CloudIndexKeepAlive.resumed(context, 0)
    }

    /** Whether the active network is metered now (unknown counts as metered: no data spent on a guess). */
    private fun isMetered(): Boolean =
        runCatching { context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered }.getOrNull() != false

    /** [asked]: the lookups made (against the run's budget). */
    private class Asked(val updated: List<CloudFileRecord>, val pending: Int, val asked: Int = 0, val stopped: Boolean = false)

    /**
     * Owner 2026-12-21 (cover and missing details from the internet, only for the songs the cloud has none for): one lookup per
     * album (artist + album tag) or per song without an album tag, one at a time ([CloudWebLookup]). A lookup not answered leaves
     * its songs to be asked next run; a refusal Deezer keeps after waiting ([CloudWebLookup]) stops the rest until then. At most [limit] lookups.
     */
    private suspend fun lookOnline(
        wanting: List<CloudFileRecord>,
        knownArtists: Map<String, String>,
        limit: Int,
        /** Groups that ask YouTube Music too (the rest, Deezer only; one Deezer already answered is then left as it is). */
        ytmLimit: Int,
        stillUnmetered: () -> Boolean,
        /** Given what was answered so far (then not in [Asked.updated]) every [STORE_EVERY_MS]; null = all at the end. */
        storeSome: (suspend (List<CloudFileRecord>) -> Unit)? = null,
        onProgress: (Int, Int) -> Unit,
    ): Asked {
        if (wanting.isEmpty()) return Asked(emptyList(), 0)
        val groups = wanting.groupBy { r ->
            val tags = r.tags!!
            val album = tags.album?.trim()?.takeIf { it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true) }
            val artist = CloudWebLookup.fold(CloudWebLookup.primaryArtist(lookupArtist(r, album != null, knownArtists)))
            if (album != null) "A|$artist|${CloudWebLookup.fold(album)}" else "S|$artist|${CloudWebLookup.fold(CloudTagFallback.named(r, knownArtists).title)}"
        }.values.toList()
        val asking = ArrayList<Pair<List<CloudFileRecord>, Boolean>>()
        var ytmLeft = ytmLimit
        for (group in groups) {
            if (asking.size >= limit) break
            val withYtm = ytmLeft > 0
            if (!withYtm && CloudIndexPolicy.webDeezerOnly(group.first())) continue
            if (withYtm) ytmLeft--
            asking += group to withYtm
        }
        val updated = ArrayList<CloudFileRecord>()
        val fetch: CloudWebFetch = { url, params -> AppleMusicAlbumPage.getWithStatus(url, params) }
        // YouTube Music did not answer a search of the group being asked (a refusal, no network). innertube's runCatching
        // swallows a cancellation, so it is checked after every answer.
        var ytmUnanswered = false
        val ytm = object : CloudYtmSearch {
            override suspend fun songs(query: String): List<YtmSong>? =
                YouTube.search(query, YouTube.SearchFilter.FILTER_SONG, anonymous = true).getOrNull().also {
                    currentCoroutineContext().ensureActive()
                    if (it == null) ytmUnanswered = true
                }?.items?.filterIsInstance<SongItem>()?.map { YtmSong(it.title, it.artists.map { a -> a.name }, it.album?.name, it.thumbnail) }

            override suspend fun artists(query: String): List<YtmArtist>? =
                YouTube.search(query, YouTube.SearchFilter.FILTER_ARTIST, anonymous = true).getOrNull().also {
                    currentCoroutineContext().ensureActive()
                    if (it == null) ytmUnanswered = true
                }?.items?.filterIsInstance<ArtistItem>()?.map { YtmArtist(it.title, it.thumbnail) }

            // Half of the app's 12 searches a minute is left to the smart queue (row 1702).
            override fun mayAsk(): Boolean = synchronized(AuraOwnState) { AuraOwnState.budget.tryTake(reserve = YTM_RESERVE) }
        }
        var done = 0
        var failedInARow = 0
        var settled = 0
        // Three groups in a row YouTube Music did not answer: Deezer alone for the rest of the run.
        var ytmFailedInARow = 0
        var storedAt = System.currentTimeMillis()
        var stopped = false
        onProgress(0, asking.size)
        for ((group, withYtm) in asking) {
            currentCoroutineContext().ensureActive()
            // The phone moved to mobile data, or the internet / Deezer is down: the rest waits for the next run.
            if (done % CHECK_NETWORK_EVERY == 0 && done > 0 && !stillUnmetered()) break
            if (failedInARow >= MAX_FAILED_IN_A_ROW) {
                stopped = true
                break
            }
            val first = group.first()
            // YouTube Music is off for this run: what Deezer already answered is not asked again.
            if (ytmFailedInARow >= MAX_FAILED_IN_A_ROW && CloudIndexPolicy.webDeezerOnly(first)) continue
            val tags = first.tags!!
            val album = tags.album?.trim()?.takeIf { it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true) }
            val artist = lookupArtist(first, album != null, knownArtists)
            val needYear = group.any { it.tags?.year == null }
            val title = CloudTagFallback.named(first, knownArtists).title
            // Owner 2026-12-24: YouTube Music's cover of the song first; then Deezer's album or song, then the artist's picture
            // (YouTube Music's first). Deezer still fills the album and the year (row 1982). Nothing of the song is downloaded.
            ytmUnanswered = false
            val asksYtm = withYtm && ytmFailedInARow < MAX_FAILED_IN_A_ROW
            val info = try {
                val onYtm = if (asksYtm) CloudWebLookup.songOnYouTubeMusic(ytm, artist, title, album) else null
                val deezerAsked = onYtm == null || album == null || needYear
                val deezer = if (!deezerAsked) {
                    null
                } else if (album != null) {
                    CloudWebLookup.forAlbum(fetch, artist, album, needYear, ytm.takeIf { asksYtm && onYtm == null && !ytmUnanswered })
                } else {
                    CloudWebLookup.forSong(fetch, artist, title, needYear, ytm.takeIf { asksYtm && onYtm == null && !ytmUnanswered })
                }
                when {
                    onYtm == null -> deezer
                    // Deezer did not answer: the album and year it fills wait for a run it answers.
                    deezerAsked && deezer == null -> null
                    // A song filed under Deezer's album shows that album's cover, like the album's other songs.
                    deezer?.album != null && deezer.cover != null -> deezer
                    else -> onYtm.copy(album = deezer?.album, year = deezer?.year)
                }
            } catch (e: CloudWebLookup.Limited) {
                stopped = true
                break
            }
            done++
            onProgress(done, asking.size)
            if (info == null) {
                failedInARow++
                continue
            }
            failedInARow = 0
            if (asksYtm) ytmFailedInARow = if (ytmUnanswered) ytmFailedInARow + 1 else 0
            // Deezer's answer is shown at once. Final once YouTube Music answered, or after [CloudIndexPolicy.WEB_TRIES] runs it
            // did not (one search it can never answer must not keep a song asking forever); until then asked again next run.
            val tries = CloudIndexPolicy.webTries(first) + if (asksYtm) 1 else 0
            val final = (asksYtm && !ytmUnanswered) || tries >= CloudIndexPolicy.WEB_TRIES
            if (final) settled += group.size
            group.forEach { r ->
                val key = when {
                    !final -> CloudIndexPolicy.webDeezerKey(r.size, r.modTimeMs, tries)
                    info.cover != null -> CloudIndexPolicy.fingerprint(r.size, r.modTimeMs)
                    else -> CloudIndexPolicy.webNoneKey(r.size, r.modTimeMs)
                }
                updated += r.copy(web = info, webFor = key)
            }
            val now = System.currentTimeMillis()
            if (storeSome != null && updated.isNotEmpty() && now - storedAt >= STORE_EVERY_MS) {
                storedAt = now
                storeSome(updated.toList())
                updated.clear()
            }
        }
        return Asked(updated, wanting.size - settled, asked = done, stopped = stopped)
    }

    /** The one place the index builds a serve URL (a file, or a folder's cover image). In memory only, never logged. */
    private fun serveUrl(serve: CloudStreams.Serve, path: String): String = CloudStreams.url(serve, path)

    private suspend fun splitRules(): LocalArtistSplitRules = context.dataStore.data.first().let { prefs ->
        LocalArtistSplitRules.fromPreferences(prefs[LocalArtistSeparatorsKey], prefs[LocalArtistNameExceptionsKey])
    }

    private data class Outcome(val removed: Int, val kept: Int, val moved: Int)

    /**
     * One transaction. [seen] = every file listed this run; only those new to the database or changed since [previous]
     * are written. [all] = the whole index after this run (album counts and order come from it). A cloud song row whose
     * file is not in the index any more (an ORPHAN) is looked at only for the [settled] clouds: moved to its new file when
     * the match is one-to-one (row 882), deleted when nothing of the user's hangs on it and [mayDelete] (a run nobody
     * asked for never deletes, row 881), otherwise kept.
     */
    private suspend fun apply(
        seen: List<CloudFileRecord>,
        all: List<CloudFileRecord>,
        previous: List<CloudFileRecord>,
        settled: Set<String>,
        mayDelete: Boolean,
    ): Outcome {
        val rules = splitRules()
        val unknownArtist = context.getString(R.string.unknown_artist)
        val unknownId = localArtistId(unknownArtist)
        // A cover's file is looked up once per key (one per album folder), not once per song.
        val artUris = HashMap<String, String?>()
        val artUri: (String?) -> String? = { key -> key?.let { artUris.getOrPut(it) { CloudArtStore.uriOf(context, it) } } }
        val knownArtists = CloudTagFallback.knownArtists(all) { splitArtistNames(it, rules) }
        val allTracks = all.map { CloudLibraryTracks.track(it, rules, unknownArtist, knownArtists, artUri) }
        val trackById = allTracks.associateBy(CloudTrack::id)
        val albumIndexes = CloudLibraryTracks.albumIndexes(allTracks)
        val albums = CloudLibraryTracks.albums(allTracks).associateBy(CloudAlbum::id)
        val previousById = previous.associateBy(CloudFileRecord::id)
        val seenIds = seen.map(CloudFileRecord::id)
        val existing = loadSongs(seenIds)
        val changedIds = seen.filter {
            it.id !in existing || previousById[it.id] != it ||
                // Its name (or the rest of the cloud) says now who sings a song the library has as unknown, or under a folder's name.
                existing[it.id]?.artists?.singleOrNull().let { had ->
                    had != null && trackById[it.id]?.artists?.none { artist -> artist.id == had.id } == true &&
                        (had.id == unknownId || CloudTagFallback.mayHaveGiven(it, had.name))
                }
        }.mapTo(LinkedHashSet(), CloudFileRecord::id)
        // While tags are read (no cloud settled) nothing can be an orphan: the library's ids are not even read.
        val orphanIds = if (settled.isEmpty()) emptyList() else database.localSongIds().filter { id ->
            id.isCloudSongId() && id !in trackById && CloudSongIds.remoteOf(id) in settled
        }
        val orphans = loadSongs(orphanIds)
        var removed = 0
        var kept = 0
        var moved = 0
        database.withTransaction {
            // Row 882: an orphan whose file reappeared under another path (same size, title, album, duration; one-to-one)
            // hands its likes, play time, playlist entries, history, play counts and lyrics to the new row. A row that
            // already exists only receives when nothing of the user's hangs on it yet. Row 893: a DOWNLOADED orphan never
            // moves — its bytes are keyed by its own id in the download cache, so it stays (and plays offline) where it is.
            val fileTitle = CloudLibraryTracks.movedTitles(if (orphans.isEmpty()) emptyList() else seen)
            val missing = orphans.values.filterNot { it.song.isDownloaded || it.song.dateDownload != null }.map { old ->
                iad1tya.echo.music.localmedia.LocalSongIdentity(
                    id = old.song.id,
                    isVideo = false,
                    sizeBytes = old.format?.contentLength ?: 0L,
                    durationSeconds = old.song.duration,
                    title = fileTitle(old.format?.contentLength ?: 0L, old.song.title),
                    albumName = old.song.albumName,
                )
            }
            val appeared = seenIds.mapNotNull(trackById::get).map(CloudLibraryTracks::identity)
            val candidates = iad1tya.echo.music.localmedia.movedSongCandidateIds(missing, appeared)
            val takenRows = loadSongs(candidates.filter { it in existing })
            val unusedTaken = unusedIds(takenRows.values)
            val verdict = matchMovedLocalSongs(missing, appeared) { id -> id !in takenRows || id in unusedTaken }
            verdict.moves.forEach { (oldId, newId) ->
                val old = orphans.getValue(oldId).song
                val receiving = takenRows[newId]?.song
                // A receiving row is one nothing of the user's hangs on (the match allows no other): usually the one the
                // first step of this run wrote under the file name. It gives way to the old row whole (library flags
                // included); its title, album and artists are written again from the file below.
                if (receiving != null) deleteSongsByIds(listOf(newId))
                insert(old.copy(id = newId))
                moveLocalSongPlaylistEntries(oldId, newId)
                moveLocalSongEvents(oldId, newId)
                moveLocalSongPlayCounts(oldId, newId)
                moveLocalSongLyrics(oldId, newId)
                changedIds += newId
            }
            moved = verdict.moves.size
            val unmoved = orphans.values.filterNot { it.song.id in verdict.moves }
            val deletable = if (mayDelete) {
                val unused = unusedIds(unmoved)
                unmoved.map { it.song.id }.filter { it in unused && it !in verdict.ambiguous }
            } else {
                emptyList()
            }
            kept = unmoved.size - deletable.size
            removed = deletable.size
            (verdict.moves.keys + deletable).chunked(SQL_BATCH).forEach(::deleteSongsByIds)

            val writeTracks = changedIds.mapNotNull(trackById::get)
            val artistRefs = writeTracks.flatMap { it.artists + it.albumArtists }.distinctBy(CloudArtistRef::id)
            val existingArtists = artistRefs.map(CloudArtistRef::id).chunked(SQL_BATCH)
                .flatMap { artistEntitiesByIdsInTransaction(it) }.associateBy(ArtistEntity::id)
            artistRefs.forEach { ref ->
                val old = existingArtists[ref.id]
                if (old == null) {
                    insert(ArtistEntity(id = ref.id, name = ref.name, isLocal = true))
                } else if (old.isLocal && old.name != ref.name) {
                    update(old.copy(name = ref.name))
                }
            }
            val writeAlbums = writeTracks.mapNotNullTo(LinkedHashSet()) { it.albumId }.mapNotNull(albums::get)
            val existingAlbums = writeAlbums.map(CloudAlbum::id).chunked(SQL_BATCH)
                .flatMap { getAlbumEntitiesByIds(it) }.associateBy(AlbumEntity::id)
            writeAlbums.forEach { album ->
                val old = existingAlbums[album.id]
                if (old == null) {
                    insert(
                        AlbumEntity(
                            id = album.id,
                            title = album.title,
                            year = album.year,
                            songCount = album.songCount,
                            duration = album.durationSeconds,
                            thumbnailUrl = album.thumbnailUrl,
                            isLocal = true,
                        ),
                    )
                } else if (old.isLocal) {
                    // The phone's scanner may share this album (same id): neither side shrinks the other's count.
                    update(
                        old.copy(
                            title = album.title,
                            year = album.year ?: old.year,
                            songCount = maxOf(old.songCount, album.songCount),
                            duration = maxOf(old.duration, album.durationSeconds),
                            thumbnailUrl = old.thumbnailUrl ?: album.thumbnailUrl,
                        ),
                    )
                }
                // The unknown artist is not one more next to the real ones, nor stays from before they were known.
                val named = album.artistIds.filter { it != unknownId }.ifEmpty { album.artistIds }
                if (old != null && old.isLocal && unknownId !in named) delete(AlbumArtistMap(albumId = album.id, artistId = unknownId, order = 0))
                named.forEachIndexed { index, artistId -> insert(AlbumArtistMap(albumId = album.id, artistId = artistId, order = index)) }
            }
            writeTracks.forEach { track ->
                val modified = track.modTimeMs?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()) }
                // A row that just received a moved song's data is read again: the copy loaded before the move is stale.
                val old = (if (track.id in verdict.moves.values) null else existing[track.id]?.song) ?: getSongByIdBlocking(track.id)?.song
                if (old != null) {
                    update(
                        old.copy(
                            title = track.title,
                            duration = track.durationSeconds,
                            albumId = track.albumId,
                            albumName = track.albumName,
                            year = track.year ?: old.year,
                            dateModified = modified ?: old.dateModified,
                            thumbnailUrl = track.thumbnailUrl ?: old.thumbnailUrl,
                            isLocal = true,
                        ),
                    )
                } else {
                    insert(
                        SongEntity(
                            id = track.id,
                            title = track.title,
                            duration = track.durationSeconds,
                            albumId = track.albumId,
                            albumName = track.albumName,
                            year = track.year,
                            dateModified = modified,
                            thumbnailUrl = track.thumbnailUrl,
                            isLocal = true,
                        ),
                    )
                }
                upsert(
                    FormatEntity(
                        id = track.id,
                        itag = -1,
                        mimeType = track.mimeType,
                        codecs = "",
                        bitrate = 0,
                        sampleRate = null,
                        contentLength = track.sizeBytes,
                        loudnessDb = null,
                        measuredLoudnessDb = measuredLoudnessDbForId(track.id),
                        playbackUrl = null,
                    ),
                )
                deleteSongArtistMaps(track.id)
                track.artists.forEachIndexed { index, artist -> insert(SongArtistMap(songId = track.id, artistId = artist.id, position = index)) }
                deleteSongAlbumMaps(track.id)
                track.albumId?.let { albumId ->
                    insert(SongAlbumMap(songId = track.id, albumId = albumId, index = albumIndexes[track.id] ?: 0))
                }
            }
            if (verdict.moves.isNotEmpty() || deletable.isNotEmpty() || writeTracks.isNotEmpty()) {
                pruneLocalAlbums()
                pruneLocalArtists()
                pruneFormats()
                prunePlayCounts()
            }
        }
        return Outcome(removed = removed, kept = kept, moved = moved)
    }

    /** Rows 881-882: the gone songs nothing of the user's hangs on (no like, play time, download, playlist, history, count). */
    private fun MusicDatabase.unusedIds(rows: Collection<Song>): Set<String> {
        val candidates = rows.filter {
            !it.song.liked && it.song.likedDate == null && it.song.totalPlayTime == 0L && !it.song.isDownloaded && it.song.dateDownload == null
        }.map { it.song.id }
        if (candidates.isEmpty()) return emptySet()
        val used = candidates.chunked(SQL_BATCH).flatMapTo(HashSet()) { chunk ->
            localSongIdsInPlaylists(chunk) + localSongIdsWithEvents(chunk) + localSongIdsWithPlayCounts(chunk)
        }
        return candidates.filterNotTo(HashSet(), used::contains)
    }

    private suspend fun loadSongs(ids: List<String>): Map<String, Song> =
        ids.chunked(SQL_BATCH).flatMap { database.getSongsByIds(it) }.associateBy { it.song.id }

    private class DaemonLostException : IOException("rclone daemon lost")

    /** The daemon of this run's use: gone, or another one started since (by the player) in its place. */
    @Volatile
    private var daemonOfRun = 0

    /** The next automatic run resumes an import cut short ([indexIfStale]); [resuming] is that run's own. */
    @Volatile
    private var resumeNext = false

    @Volatile
    private var resuming = false

    /** This run could not read some files (the network, the cloud): [indexLocked] keeps its mark to go on next time. */
    @Volatile
    private var readsFailed = false

    /** This run left tags unread because the phone moved to mobile data (an automatic run reads on Wi-Fi only). */
    @Volatile
    private var stoppedForData = false

    /** This run is inside its daemon use (from the first line of it to the last). */
    @Volatile
    private var underUse = false

    private fun daemonLost(): Boolean = !RcloneDaemon.isAlive() || RcloneDaemon.generation != daemonOfRun

    private companion object {
        /** Restarts of the daemon within one index before it gives up (the next index goes on from what was saved). */
        const val MAX_DAEMON_RESTARTS = 2

        /** App starts in a row that resume an index cut short before it is left for the next one asked or due. */
        const val MAX_RESUMES = 2

        const val TAG = "Cloud"
        const val SQL_BATCH = 900

        /** While tags are read, the index on disk is rewritten at most this often (it is written whole). */
        const val STORE_EVERY_MS = 20_000L

        /**
         * Groups that ask YouTube Music in one run: 6 searches a minute at most (row 1702), so 5–10 minutes. The rest show
         * Deezer's answer meanwhile and ask in the next runs.
         */
        const val YTM_GROUPS_PER_RUN = 30

        /** YouTube searches a minute the index leaves to the smart queue's budget (row 1702). */
        const val YTM_RESERVE = 6

        /** Internet lookups in a row with no answer (no network, Deezer down) that end the pass until the next run. */
        const val MAX_FAILED_IN_A_ROW = 3

        /** The network is looked at again every this many lookups (Wi-Fi only, row of the owner's 2026-12-21 order). */
        const val CHECK_NETWORK_EVERY = 10
    }
}
