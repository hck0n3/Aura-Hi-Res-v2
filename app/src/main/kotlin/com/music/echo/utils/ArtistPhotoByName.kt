package iad1tya.echo.music.utils

import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import com.music.innertube.YouTube
import com.music.innertube.models.ArtistItem
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.playback.NetworkStreamQuality
import iad1tya.echo.music.spotifyimport.ArtistNameMatching
import iad1tya.echo.music.ui.newui.PlayerArtistFollow
import iad1tya.echo.music.ui.utils.resize
import java.io.File
import java.time.LocalDateTime
import java.util.Locale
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
 * A photo lookup that failed for a reason that is not the artist's (no network, a request error) is asked again only after a wait
 * that grows with each failure ([backoffMs]: a minute, then ten) and never after [MAX_FAILURES] failures in the session. Without
 * [needsNetworkChange] a network change ([NetworkState.epoch]) also lets it be asked before the wait is over; with it, only a
 * network change can bring a retry (a list that re-emits on every database write never does). Never a loop, never a timer. Pure.
 */
class PhotoRetryGate(
    private val needsNetworkChange: Boolean = false,
    private val backoffMs: List<Long> = listOf(RETRY_AFTER_MS, 10 * RETRY_AFTER_MS),
) {
    private class Failure(val count: Int, val epoch: Long, val atMs: Long)

    private val failures = HashMap<String, Failure>()

    @Synchronized
    fun mayTry(key: String, epoch: Long, nowMs: Long): Boolean {
        val failure = failures[key] ?: return true
        if (failure.count >= MAX_FAILURES) return false
        val waited = nowMs - failure.atMs >= backoffMs[(failure.count - 1).coerceIn(0, backoffMs.lastIndex)]
        val networkChanged = failure.epoch != epoch
        return if (needsNetworkChange) networkChanged && waited else networkChanged || waited
    }

    @Synchronized
    fun failed(key: String, epoch: Long, nowMs: Long) {
        if (failures.size >= MAX_KEYS) failures.clear()
        failures[key] = Failure((failures[key]?.count ?: 0) + 1, epoch, nowMs)
    }

    @Synchronized
    fun settled(key: String) {
        failures.remove(key)
    }

    companion object {
        const val RETRY_AFTER_MS = 60_000L
        const val MAX_FAILURES = 3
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
 * A placeholder name («Artista desconocido» in any language, «Various Artists»…: [isPlaceholderName]) is never looked up: it would
 * get a stranger's photo. The answer — a photo, or «none» from a search that returned artists — is kept [TTL_MS] in memory and in
 * `filesDir/[FILE]`, so no screen repeats it. Nothing is asked offline nor on mobile data with «Ahorro de datos» (row 992; only the
 * library match), at most [CONCURRENT] searches at a time, and a failed search waits for [PhotoRetryGate]. Nothing is logged.
 */
object ArtistPhotoByName {
    sealed interface Answer {
        data class Photo(val url: String) : Answer

        /** Settled: no artist carries this exact name, it has no photo, or the name is a placeholder or too short to search by. */
        data object None : Answer

        /** Not asked or not answered (offline, «Ahorro de datos» on mobile data, a failed or empty search): ask again later. */
        data object NotNow : Answer
    }

    @Serializable
    private data class Stored(val photo: String? = null, val savedAtMs: Long)

    private const val FILE = "artist_photo_by_name.json"
    private const val TTL_MS = 7L * 24 * 60 * 60 * 1000
    private const val MAX_ENTRIES = 500
    private const val CONCURRENT = 2

    /**
     * Names that stand for «no artist»: every translation of `R.string.unknown_artist` in this app's resources (a row may keep the
     * one of the language it was written in) and the usual compilation and tag-less names. Compared trimmed and lower-cased.
     */
    private val PLACEHOLDER_NAMES: Set<String> = setOf(
        "unknown artist", "artis tidak diketahui", "artist enkoni", "artist necunoscut", "artista desconegut",
        "artista desconhecido", "artista desconocido", "artista ezezaguna", "artista sconosciuto", "artiste inconnu",
        "bilinmeyen sanatçı", "hindi kilalang artista", "ismeretlen előadó", "không rõ nghệ sĩ", "naməlum ifaçı",
        "nepoznat izvođač", "nepoznati izvođač", "nepoznati umjetnik", "neznani izvajalec", "neznámy skladateľ",
        "neznámý umělec", "nežinomas atlikėjas", "nieznany wykonawca", "okänd artist", "onbekende artiest", "tundmatu esitaja",
        "ukjend artist", "ukjent artist", "unbekannter künstler", "άγνωστος καλλιτέχνης", "невядомы артыст",
        "невідомий виконавець", "неизвестный исполнитель", "непознат артист", "אמן לא ידוע", "فنان غير معروف",
        "هنرمند ناشناس", "अज्ञात संगीतकार", "অচিনাকি শিল্পী", "আর্টিস্ট অজানা", "தெரியாத கலைஞர்", "తెలియని గాయకుడు",
        "ไม่ทราบศิลปิน", "សិល្បករមិនស្គាល់", "不明なアーティスト", "未知藝術家", "未知音乐人", "알 수 없는 아티스트",
        "various artists", "varios artistas", "varios", "unknown", "<unknown>", "va",
    )

    /** A name that stands for «no artist» ([PLACEHOLDER_NAMES], or [localUnknown] = this language's `unknown_artist`). Pure. */
    fun isPlaceholderName(name: String, localUnknown: String? = null): Boolean {
        val folded = name.trim().lowercase(Locale.ROOT)
        return folded in PLACEHOLDER_NAMES || (localUnknown != null && folded == localUnknown.trim().lowercase(Locale.ROOT))
    }

    /**
     * What one artist search says about [key] (an [ArtistNameMatching.normalize]d name): the photo of the first result of exactly that
     * name, «none» when artists came back and none has it with a photo, and NotNow when no artist came back at all — a degraded
     * answer (row 61), not a fact about the artist. Pure but for [resizedPhoto].
     */
    fun answerFromSearch(
        key: String,
        artists: List<ArtistItem>,
        resizedPhoto: (String) -> String = { it.resize(544, 544) },
    ): Answer {
        if (artists.isEmpty()) return Answer.NotNow
        val photo = artists.firstOrNull { ArtistNameMatching.normalize(it.title) == key }?.thumbnail?.takeIf { it.isNotBlank() }
        return photo?.let { Answer.Photo(resizedPhoto(it)) } ?: Answer.None
    }

    /** Row 992's rule: «Ahorro de datos» holds a search back on mobile data only. Pure. */
    fun searchAllowed(dataSaver: Boolean, onMobileData: Boolean): Boolean = !(dataSaver && onMobileData)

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
        if (isPlaceholderName(trimmed, runCatching { context.getString(R.string.unknown_artist) }.getOrNull())) return Answer.None
        database.artistPhotoByName(trimmed)?.let { return Answer.Photo(it) }
        if (!PlayerArtistFollow.canResolveByName(trimmed)) return Answer.None
        val key = ArtistNameMatching.normalize(trimmed)
        kept(context, key)?.let { return it }
        if (!NetworkState.online.value) return Answer.NotNow
        val dataSaver = PrefsBridge.peek(DataSaverEnabledKey) ?: context.dataStore.data.first()[DataSaverEnabledKey] ?: false
        if (!searchAllowed(dataSaver, dataSaver && onMobileData(context))) return Answer.NotNow
        if (!gate.mayTry(key, NetworkState.epoch.value, SystemClock.elapsedRealtime())) return Answer.NotNow
        return searches.withPermit {
            kept(context, key) ?: search(context, key, trimmed)
        }
    }

    private fun onMobileData(context: Context): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.let {
            NetworkStreamQuality.currentNetwork(it) == NetworkStreamQuality.Network.MOBILE
        } == true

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
        val found = YouTube.search(name, YouTube.SearchFilter.FILTER_ARTIST).getOrNull()
        val answer = found?.let { answerFromSearch(key, it.items.filterIsInstance<ArtistItem>()) } ?: Answer.NotNow
        if (answer == Answer.NotNow) {
            gate.failed(key, epoch, SystemClock.elapsedRealtime())
            return answer
        }
        gate.settled(key)
        remember(context, key, (answer as? Answer.Photo)?.url)
        return answer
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

    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Mutex()
}
