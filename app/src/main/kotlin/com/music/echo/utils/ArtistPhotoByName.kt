package iad1tya.echo.music.utils

import android.content.Context
import android.os.SystemClock
import com.music.innertube.YouTube
import com.music.innertube.models.ArtistItem
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.spotifyimport.ArtistNameMatching
import iad1tya.echo.music.ui.newui.PlayerArtistFollow
import iad1tya.echo.music.ui.utils.resize
import java.io.File
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * A photo lookup that failed for a reason that is not the artist's (no network, a request error) is asked again only once the
 * network changed ([NetworkState.epoch]) or [retryAfterMs] went by: never in a loop, never on a timer. Pure; keys are ids or names.
 */
class PhotoRetryGate(private val retryAfterMs: Long = RETRY_AFTER_MS) {
    private class Failure(val epoch: Long, val atMs: Long)

    private val failures = HashMap<String, Failure>()

    @Synchronized
    fun mayTry(key: String, epoch: Long, nowMs: Long): Boolean {
        val failure = failures[key] ?: return true
        return failure.epoch != epoch || nowMs - failure.atMs >= retryAfterMs
    }

    @Synchronized
    fun failed(key: String, epoch: Long, nowMs: Long) {
        if (failures.size >= MAX_KEYS) failures.clear()
        failures[key] = Failure(epoch, nowMs)
    }

    @Synchronized
    fun settled(key: String) {
        failures.remove(key)
    }

    companion object {
        const val RETRY_AFTER_MS = 60_000L
        private const val MAX_KEYS = 500
    }
}

/**
 * Row ROWNE7 (owner 2026-12-06: «Abajo de las playlist donde salen artistas destacados no siempre cargan todas las portadas» and
 * «En cualquier lado que deba cargar portadas de mi app tiene que cargarlas»). An artist with no YouTube channel id (a song credit
 * stored under a generated `LA…` id, an artist of the phone's files) never got a photo: every lookup asked `YouTube.artist(UC…)`.
 * Its photo is found by NAME:
 *  1. a library artist of the same name that already has one (no request);
 *  2. else ONE artist search, matched by EXACT name ([ArtistNameMatching.normalize], the rule of row 646).
 * The answer — a photo or a definitive «none» — is kept [TTL_MS] in memory and in `filesDir/[FILE]`, so no screen repeats it.
 * Nothing is asked offline nor with «Ahorro de datos» (only the library match), at most [CONCURRENT] searches at a time, and a
 * failed search waits for [PhotoRetryGate]. Nothing is logged.
 */
object ArtistPhotoByName {
    sealed interface Answer {
        data class Photo(val url: String) : Answer

        /** Settled: no channel carries this exact name, it has no photo, or the name is too short to search by. */
        data object None : Answer

        /** Not asked or not answered (offline, «Ahorro de datos», a failed search): ask again later. */
        data object NotNow : Answer
    }

    @Serializable
    private data class Stored(val photo: String? = null, val savedAtMs: Long)

    private const val FILE = "artist_photo_by_name.json"
    private const val TTL_MS = 7L * 24 * 60 * 60 * 1000
    private const val MAX_ENTRIES = 500
    private const val CONCURRENT = 2

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val answers = LinkedHashMap<String, Stored>(64, 0.75f, true)
    private var loaded = false
    private val searches = Semaphore(CONCURRENT)
    private val gate = PhotoRetryGate()

    /** The photo for an artist called [name] (see the class comment). Runs on IO. */
    suspend fun lookup(context: Context, database: MusicDatabase, name: String): Answer = withContext(Dispatchers.IO) {
        lookupOnIo(context, database, name)
    }

    private suspend fun lookupOnIo(context: Context, database: MusicDatabase, name: String): Answer {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return Answer.None
        database.artistPhotoByName(trimmed)?.let { return Answer.Photo(it) }
        if (!PlayerArtistFollow.canResolveByName(trimmed)) return Answer.None
        val key = ArtistNameMatching.normalize(trimmed)
        kept(context, key)?.let { return it }
        if (!NetworkState.online.value) return Answer.NotNow
        val dataSaver = PrefsBridge.peek(DataSaverEnabledKey) ?: context.dataStore.data.first()[DataSaverEnabledKey]
        if (dataSaver == true) return Answer.NotNow
        if (!gate.mayTry(key, NetworkState.epoch.value, SystemClock.elapsedRealtime())) return Answer.NotNow
        return searches.withPermit {
            kept(context, key) ?: search(context, key, trimmed)
        }
    }

    /** [lookup] for a library row without a photo: a photo found is stored on the row (only while it still has none). */
    suspend fun fill(context: Context, database: MusicDatabase, artist: ArtistEntity): Answer {
        val answer = lookup(context, database, artist.name)
        if (answer is Answer.Photo) {
            database.query {
                getArtistById(artist.id)
                    ?.takeIf { it.thumbnailUrl.isNullOrBlank() }
                    ?.let { update(it.copy(thumbnailUrl = answer.url, lastUpdateTime = LocalDateTime.now())) }
            }
        }
        return answer
    }

    private suspend fun search(context: Context, key: String, name: String): Answer {
        val epoch = NetworkState.epoch.value
        val found = YouTube.search(name, YouTube.SearchFilter.FILTER_ARTIST)
            .getOrElse {
                gate.failed(key, epoch, SystemClock.elapsedRealtime())
                return Answer.NotNow
            }
        gate.settled(key)
        // Row 646's rule: EXACTLY that name (any artist result, a photo needs no channel id), never a partial match.
        val photo = found.items.filterIsInstance<ArtistItem>()
            .firstOrNull { ArtistNameMatching.normalize(it.title) == key }
            ?.thumbnail?.takeIf { it.isNotBlank() }?.resize(544, 544)
        remember(context, key, photo)
        return photo?.let { Answer.Photo(it) } ?: Answer.None
    }

    @Synchronized
    private fun kept(context: Context, key: String, now: Long = System.currentTimeMillis()): Answer? {
        ensureLoaded(context)
        val stored = answers[key] ?: return null
        if (now - stored.savedAtMs !in 0 until TTL_MS) {
            answers.remove(key)
            return null
        }
        return stored.photo?.let { Answer.Photo(it) } ?: Answer.None
    }

    @Synchronized
    private fun remember(context: Context, key: String, photo: String?, now: Long = System.currentTimeMillis()) {
        ensureLoaded(context)
        answers[key] = Stored(photo, now)
        while (answers.size > MAX_ENTRIES) {
            val oldest = answers.entries.iterator()
            if (!oldest.hasNext()) break
            oldest.next()
            oldest.remove()
        }
        val dir = context.applicationContext.filesDir
        writer.launch {
            writeLock.withLock {
                val copy = synchronized(this@ArtistPhotoByName) { answers.toMap() }
                runCatching { File(dir, FILE).writeText(json.encodeToString<Map<String, Stored>>(copy)) }
            }
        }
    }

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        runCatching {
            val file = File(context.applicationContext.filesDir, FILE)
            if (file.isFile) {
                json.decodeFromString<Map<String, Stored>>(file.readText()).entries.sortedBy { it.value.savedAtMs }
                    .forEach { (k, v) -> answers[k] = v }
            }
        }
    }

    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Mutex()
}
