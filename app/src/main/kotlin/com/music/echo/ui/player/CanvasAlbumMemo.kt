package iad1tya.echo.music.ui.player

import android.content.Context
import iad1tya.echo.music.canvas.CanvasArtwork
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Row 523 (owner 2026-10-29: «las portadas animadas de los álbumes se tienen que aplicar a todas las canciones del mismo
 * álbum sin estar descargando de nuevo cada portada por canción… una vez que se descargue, sea animada o no, de largo se aplica
 * a todas… y las animadas se guardan en el caché para reutilizarse y ahorrar datos»).
 *
 * The player looked a motion cover up PER SONG: [CanvasArtworkPlaybackCache] is keyed by media id, so every song of an album
 * ran the whole provider chain again (up to a dozen searches when the album has none), and nothing survived a restart. This
 * remembers the ANSWER PER ALBUM instead (artist + album; artist + song when the song has no album):
 *  · a found cover is kept 7 days, in memory and in `filesDir/canvas_album_memo.json`, so after the first song of an album the
 *    rest — and the next day's session — need no request at all. The video itself is already kept by [CanvasVideoCache];
 *  · «this album has none» is kept 20 minutes in memory only, because a lookup that failed (offline, expired Apple key) looks the
 *    same and must retry soon. Two songs of the same album in a row cost ONE lookup between them.
 * Only names are keyed (lower-case letters and digits); the file holds the cover URLs the providers returned, nothing else.
 */
object CanvasAlbumMemo {
    sealed interface Answer {
        data class Hit(val artwork: CanvasArtwork) : Answer
        /** [lasting] = the 24 h answer kept on disk (row ROWND4A), found with «Canvas de Spotify» off: it says nothing about Spotify. */
        data class None(val lasting: Boolean = false) : Answer
    }

    @Serializable
    private data class Stored(val artwork: CanvasArtwork, val savedAtMs: Long)

    private const val FILE = "canvas_album_memo.json"
    private const val MAX_ENTRIES = 300
    private const val HIT_TTL_MS = 7L * 24 * 60 * 60 * 1000
    private const val NONE_TTL_MS = 20L * 60 * 1000
    /**
     * Row ROWND4A (owner 2026-12-06: «que se quede en caché a menos que algo cambie»): «this album has none» from a lookup that
     * every provider answered (no timeout, no error, no offline, Spotify off) is kept a day, on disk in [LASTING_FILE], so an album
     * without one stops repeating its dozen searches every 20 minutes and after every restart. Anything less stays 20 min in memory.
     */
    private const val LASTING_FILE = "canvas_album_none.json"
    private const val LASTING_NONE_TTL_MS = 24L * 60 * 60 * 1000
    /** A lookup that ran out of time is no answer: kept this long only, so the album's other songs do not repeat it each time. */
    const val TIMED_OUT_TTL_MS = 3L * 60 * 1000

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val hits = LinkedHashMap<String, Stored>(64, 0.75f, true)
    private val nones = HashMap<String, Long>()
    /** Key → when the lasting «none» was saved, oldest first; at most [MAX_ENTRIES]. */
    private val lastingNones = LinkedHashMap<String, Long>()
    private var loaded = false

    private val artistSeparators = Regex("\\s*(?:,|&|;|/|\\bfeat\\.?(?=\\s)|\\bft\\.?(?=\\s)|\\bfeaturing\\b)\\s*", RegexOption.IGNORE_CASE)

    /**
     * Row 562 — the FIRST credited artist of [raw] («A, B», «A & B», «A feat. B» → «A»). The album page keys its animated cover by the
     * album's artist while the player has the song's full credit line, so a song with a guest never found what the page had found.
     */
    fun firstArtist(raw: String?): String = raw.orEmpty().split(artistSeparators, limit = 2).first().trim()

    /** The key for [artist] + [album] (or + [song] when there is no album), or null when there is nothing to key on. */
    fun key(artist: String?, album: String?, song: String?): String? {
        val a = norm(firstArtist(artist))
        if (a.isEmpty()) return null
        val al = norm(album)
        if (al.isNotEmpty()) return "al|$a|$al"
        val s = norm(song)
        return if (s.isEmpty()) null else "so|$a|$s"
    }

    @Synchronized
    fun lookup(context: Context, key: String, now: Long = System.currentTimeMillis()): Answer? {
        ensureLoaded(context)
        hits[key]?.let { stored ->
            if (now - stored.savedAtMs < HIT_TTL_MS) return Answer.Hit(stored.artwork)
            hits.remove(key)
        }
        nones[key]?.let { until ->
            if (now < until) return Answer.None()
            nones.remove(key)
        }
        lastingNones[key]?.let { savedAt ->
            if (now - savedAt in 0 until LASTING_NONE_TTL_MS) return Answer.None(lasting = true)
            lastingNones.remove(key)
        }
        return null
    }

    /**
     * [artwork] null = the lookup ANSWERED «none» (never call this for a timeout). [lasting] = every provider asked answered «none»
     * (row ROWND4A): kept on disk a day instead of 20 min in memory. The files are written later, on IO ([writeLater]).
     */
    @Synchronized
    fun remember(
        context: Context,
        key: String,
        artwork: CanvasArtwork?,
        now: Long = System.currentTimeMillis(),
        noneTtlMs: Long = NONE_TTL_MS,
        lasting: Boolean = false,
    ) {
        ensureLoaded(context)
        if (artwork == null || artwork.preferredAnimationUrl.isNullOrBlank()) {
            if (lasting) {
                nones.remove(key)
                lastingNones.remove(key)
                lastingNones[key] = now
                while (lastingNones.size > MAX_ENTRIES) {
                    val oldest = lastingNones.entries.iterator()
                    if (!oldest.hasNext()) break
                    oldest.next()
                    oldest.remove()
                }
                persistNones(context)
            } else {
                nones[key] = now + noneTtlMs
            }
            return
        }
        nones.remove(key)
        if (lastingNones.remove(key) != null) persistNones(context)
        hits[key] = Stored(artwork, now)
        while (hits.size > MAX_ENTRIES) {
            val oldest = hits.entries.iterator()
            if (!oldest.hasNext()) break
            oldest.next()
            oldest.remove()
        }
        persist(context)
    }

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        runCatching {
            val file = File(context.applicationContext.filesDir, FILE)
            if (file.isFile) {
                json.decodeFromString<Map<String, Stored>>(file.readText()).forEach { (k, v) -> hits[k] = v }
            }
        }
        runCatching {
            val file = File(context.applicationContext.filesDir, LASTING_FILE)
            if (file.isFile) {
                json.decodeFromString<Map<String, Long>>(file.readText()).entries.sortedBy { it.value }.forEach { (k, v) -> lastingNones[k] = v }
            }
        }
    }

    private fun persistNones(context: Context) =
        writeLater(context, LASTING_FILE) { val copy = lastingNones.toMap(); { json.encodeToString<Map<String, Long>>(copy) } }

    private fun persist(context: Context) =
        writeLater(context, FILE) { val copy = hits.toMap(); { json.encodeToString<Map<String, Stored>>(copy) } }

    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Mutex()

    /**
     * Row ROWND4A: the memo files are written on IO, never on the caller's thread (the player and the album page call from Main)
     * and never while holding this object's lock. One write at a time; each copies the map under the lock WHEN IT RUNS, so the last
     * write always carries the latest state, whatever order the writes were asked in.
     */
    private fun writeLater(context: Context, name: String, copyUnderLock: () -> () -> String) {
        val dir = context.applicationContext.filesDir
        writer.launch {
            writeLock.withLock {
                val encode = synchronized(this@CanvasAlbumMemo) { copyUnderLock() }
                runCatching { File(dir, name).writeText(encode()) }
            }
        }
    }

    private fun norm(s: String?): String =
        s.orEmpty().lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
}
