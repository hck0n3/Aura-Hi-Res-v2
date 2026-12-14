package iad1tya.echo.music.utils

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.music.innertube.YouTube
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.ui.utils.resize
import java.io.File
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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
 * Registry row 1241 — owner (beta 19): «Cuando le di a buscar algo en el apartado de búsqueda, casi a todo le puso portada menos
 * algunos artistas.» A library artist stored from a song credit has no photo (`DatabaseDao.insert`) and only the Library's Artists
 * tab asked for it; a YouTube Music artist result may also come without one (the parsers turn a missing photo into ""). Search asks
 * for the photo of an artist it SHOWS, once: a real channel or an uploads artist by its artist page, a library artist without a
 * channel by name ([ArtistPhotoByName.fill], row 1003); a YouTube result only by its channel. By channel: the artist page kept on
 * the phone first (row 992: also offline and with «Ahorro de datos»), then the answer kept [LibraryArtistPhotoRules.TTL_MS] in
 * `filesDir/[FILE]` (a photo, «none», or a failure seen again on another start or day), then one request. At most [CONCURRENT]
 * at a time, only the request itself runs to the end once started (a cancelled one would count as a failure), nothing offline
 * nor on mobile data with «Ahorro de datos», a failure waits for [PhotoRetryGate]. A photo found is written on the library row
 * only while it still has none; no photo keeps the placeholder (row 61). Nothing is logged.
 */
object LibraryArtistPhoto {
    private const val CONCURRENT = 2
    private const val FILE = "artist_photo_by_channel.json"
    private const val MAX_ENTRIES = 500

    /** [failedOnce] = not an answer: the first failed request for this channel, kept to compare. */
    @Serializable
    private data class Stored(val photo: String? = null, val savedAtMs: Long, val failedOnce: Boolean = false)

    private val asks = Semaphore(CONCURRENT)
    private val found = ConcurrentHashMap<String, String>()
    private val settled = ConcurrentHashMap.newKeySet<String>()
    private val gate = PhotoRetryGate()
    private val startedAtMs = System.currentTimeMillis()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val answers = LinkedHashMap<String, Stored>(64, 0.75f, true)
    private var loaded = false
    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Mutex()

    /** The photo found for [id] in this run, if any. */
    fun foundFor(id: String): String? = found[id]

    /** The photo of library [artist], asked for if it has none and may be asked now (see the class comment); null = none yet. */
    suspend fun ask(context: Context, database: MusicDatabase, artist: ArtistEntity): String? = withContext(Dispatchers.IO) {
        when (LibraryArtistPhotoRules.route(artist.id, artist.thumbnailUrl)) {
            null -> null
            LibraryArtistPhotoRules.Route.Channel -> askChannel(context, database, artist.id)
            LibraryArtistPhotoRules.Route.Name -> {
                found[artist.id]?.let { return@withContext it }
                if (artist.id in settled || !NetworkState.online.value) return@withContext null
                val answer = asks.withPermit { ArtistPhotoByName.fill(context, database, artist) }
                if (answer is ArtistPhotoByName.Answer.Photo) found[artist.id] = answer.url
                if (answer.settles) settled += artist.id
                found[artist.id]
            }
        }
    }

    /** The photo of the artist of channel [id] (see the class comment); null = none yet. */
    suspend fun askChannel(context: Context, database: MusicDatabase, id: String): String? = withContext(Dispatchers.IO) {
        found[id]?.let { return@withContext it }
        if (id in settled) return@withContext null
        when (val kept = kept(context, id)) {
            is LibraryArtistPhotoRules.Kept.Photo -> return@withContext settle(database, id, kept.url)
            LibraryArtistPhotoRules.Kept.None -> {
                settled += id
                return@withContext null
            }
            null -> Unit
        }
        ArtistPageCache.load(context, id)?.let { page ->
            LibraryArtistPhotoRules.photo(page.artist.thumbnail) { it.resize(544, 544) }?.let { photo ->
                store(context, id, Stored(photo, System.currentTimeMillis()))
                return@withContext settle(database, id, photo)
            }
        }
        if (!NetworkState.online.value) return@withContext null
        val dataSaver = PrefsBridge.peek(DataSaverEnabledKey) ?: context.dataStore.data.first()[DataSaverEnabledKey] ?: false
        if (!ArtistPhotoByName.searchAllowed(dataSaver, dataSaver && ArtistPhotoByName.onMobileData(context))) return@withContext null
        asks.withPermit {
            // Checked holding the permit: a second row of the same artist waits for the first one's answer.
            found[id]?.let { return@withPermit it }
            if (id in settled) return@withPermit null
            val epoch = NetworkState.epoch.value
            if (!gate.mayTry(id, epoch, SystemClock.elapsedRealtime())) return@withPermit null
            val result = withContext(NonCancellable) { YouTube.artist(id) }
            val page = result.getOrElse {
                gate.failed(id, epoch, SystemClock.elapsedRealtime())
                failed(context, id)
                return@withPermit null
            }
            gate.settled(id)
            val photo = LibraryArtistPhotoRules.photo(page.artist.thumbnail) { it.resize(544, 544) }
            store(context, id, Stored(photo, System.currentTimeMillis()))
            val answer = photo?.let { settle(database, id, it) }
            settled += id
            // Row 992: the page downloaded is kept, so the artist screen opened next does not ask for it again.
            ArtistPageCache.save(context, id, page)
            answer
        }
    }

    /** [photo] is [id]'s: kept for this run and written on its library row while that row still has none. */
    private fun settle(database: MusicDatabase, id: String, photo: String): String {
        found[id] = photo
        settled += id
        database.query {
            getArtistById(id)
                ?.takeIf { it.thumbnailUrl.isNullOrBlank() }
                ?.let { update(it.copy(thumbnailUrl = photo, lastUpdateTime = LocalDateTime.now())) }
        }
        return photo
    }

    @Synchronized
    private fun kept(context: Context, id: String): LibraryArtistPhotoRules.Kept? {
        ensureLoaded(context)
        val stored = answers[id] ?: return null
        return LibraryArtistPhotoRules.kept(stored.photo, stored.savedAtMs, stored.failedOnce, System.currentTimeMillis())
    }

    /** A failed request: «none» when an earlier one failed on another start or day ([ArtistPhotoByName.noArtistSettles]). */
    @Synchronized
    private fun failed(context: Context, id: String, now: Long = System.currentTimeMillis()) {
        ensureLoaded(context)
        val first = answers[id]?.takeIf { it.failedOnce && now - it.savedAtMs in 0 until LibraryArtistPhotoRules.TTL_MS }
        when {
            first == null -> store(context, id, Stored(savedAtMs = now, failedOnce = true))
            ArtistPhotoByName.noArtistSettles(first.savedAtMs, now, startedAtMs) -> {
                store(context, id, Stored(savedAtMs = now))
                settled += id
            }
        }
    }

    @Synchronized
    private fun store(context: Context, id: String, stored: Stored) {
        ensureLoaded(context)
        answers[id] = stored
        while (answers.size > MAX_ENTRIES) {
            val oldest = answers.entries.iterator()
            if (!oldest.hasNext()) break
            oldest.next()
            oldest.remove()
        }
        val dir = context.applicationContext.filesDir
        val copy = answers.toMap()
        writer.launch {
            writeLock.withLock {
                // Written whole to a side file, then renamed over the old one: a crash mid-write never leaves half a file.
                runCatching {
                    val tmp = File(dir, "$FILE.tmp")
                    tmp.writeText(json.encodeToString<Map<String, Stored>>(copy))
                    if (!tmp.renameTo(File(dir, FILE))) tmp.delete()
                }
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
}

/** The photo a Search row draws for library [artist]: its own, else one [LibraryArtistPhoto] finds while the row is shown. */
@Composable
fun rememberLibraryArtistPhoto(artist: ArtistEntity): String? {
    val own = artist.thumbnailUrl?.takeIf { it.isNotBlank() }
    val context = LocalContext.current
    val database = LocalDatabase.current
    var photo by remember(artist.id) { mutableStateOf(LibraryArtistPhoto.foundFor(artist.id)) }
    if (own == null && photo == null) {
        LaunchedEffect(artist.id) {
            // Asked when shown, and again on each network change while it stays shown: no timer, no loop.
            NetworkState.epoch.collect { LibraryArtistPhoto.ask(context, database, artist)?.let { photo = it } }
        }
    }
    return own ?: photo
}

/** The photo a Search row draws for YouTube Music [item]: its own; an artist result without one, the one its channel gives. */
@Composable
fun rememberSearchArtistPhoto(item: YTItem): String? {
    val asks = LibraryArtistPhotoRules.asksResult(item is ArtistItem, item.id, item.thumbnail)
    val context = LocalContext.current
    val database = LocalDatabase.current
    var photo by remember(item.id) { mutableStateOf(if (asks) LibraryArtistPhoto.foundFor(item.id) else null) }
    if (asks && photo == null) {
        LaunchedEffect(item.id) {
            NetworkState.epoch.collect { LibraryArtistPhoto.askChannel(context, database, item.id)?.let { photo = it } }
        }
    }
    return photo ?: item.thumbnail
}
