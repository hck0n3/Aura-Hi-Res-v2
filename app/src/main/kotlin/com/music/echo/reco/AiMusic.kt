package iad1tya.echo.music.reco

import android.content.Context
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.dislike.SoftDislikeUndoRule
import iad1tya.echo.music.models.MediaMetadata
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * Registry row 2140 (owner 2026-12-23: «Necesito que no salga tanta música hecha con IA»): the songs Aura chooses by itself leave
 * out AI-generated music. What the user searches, opens or keeps is never judged.
 *
 *  - The proof is YouTube's own «How this was made» note of each song ([YouTube.madeWithAi]), asked once per song and stored.
 *  - YouTube does not mark every song of an AI artist, so an artist is left out too when `assets/ai_artists.txt` lists its channel
 *    (built by `scripts/update_ai_artists.py`; ids only, never names) or when most of its songs seen here carry the note.
 *  - An artist the user follows, likes or saved is never left out, nor is a song that credits one.
 */
object AiMusic {
    private const val TAG = "AiMusic"
    private const val LIST_ASSET = "ai_artists.txt"
    private const val NOTES_FILE = "ai_music_notes.txt"

    /** YouTube is still adding notes to older songs: «no note» is asked again after this many days. */
    const val CLEAN_DAYS = 14L

    /** Notes kept; the oldest go first. */
    const val MAX_NOTES = 6_000

    /** One or two marked songs may be a human artist's AI visuals: an artist is judged from this many on. */
    const val ARTIST_MIN_MARKED = 3

    /** One answer is about 1 KB; a batch asks for at most this many songs. */
    const val MAX_ASKED = 60

    /** One answer takes about 0.7 s (measured 2026-12-23): 60 songs in about two rounds. InnerTube lets this many through at once. */
    private const val PARALLEL = 30
    private const val OWN_ARTISTS_TTL_MS = 60_000L
    private const val PAUSE_AFTER_FAILURES_MS = 60_000L
    private const val FAILURES_TO_PAUSE = PARALLEL

    /** Bounded: the music, or the screen, waits for it. What arrives later is stored for the next time. */
    const val WAIT_MS = 2_500L

    /** Where nothing sounds until the answer comes. */
    const val SILENT_WAIT_MS = 800L

    data class Artist(val id: String?, val name: String)

    data class Track(val id: String, val artists: List<Artist>)

    data class Note(val ai: Boolean, val artistId: String?, val day: Long)

    fun track(m: MediaMetadata) = Track(m.id, m.artists.map { Artist(it.id, it.name) })

    fun track(s: SongItem) = Track(s.id, s.artists.map { Artist(it.id, it.name) })

    fun track(s: iad1tya.echo.music.db.entities.Song) = Track(s.id, s.artists.map { Artist(it.id, it.name) })

    /** What is known now. Pure: no network, no disk. */
    class Knowledge(
        private val listed: Set<String>,
        private val notes: Map<String, Note>,
        private val ownIds: Set<String>,
        private val ownNames: Set<String>,
        private val ownNamesWithoutChannel: Set<String> = emptySet(),
    ) {
        private val learned: Set<String> = notes.values
            .filter { it.artistId != null }
            .groupBy { it.artistId!! }
            .filterValues { all -> all.count { it.ai }.let { it >= ARTIST_MIN_MARKED && it * 2 > all.size } }
            .keys

        private fun isOwn(a: Artist): Boolean =
            a.name.trim().lowercase().let { name ->
                if (a.id.isNullOrBlank()) name in ownNames else a.id in ownIds || name in ownNamesWithoutChannel
            }

        fun spares(artists: List<Artist>): Boolean = artists.any(::isOwn)

        fun isAiArtist(id: String?): Boolean = id != null && (id in listed || id in learned)

        /** Judged by the note of the song itself, then by its main artist. */
        fun isAi(t: Track): Boolean =
            !spares(t.artists) && (notes[t.id]?.ai == true || isAiArtist(t.artists.firstOrNull()?.id))

        /** YouTube answered for this song, or it is of an artist of his. */
        fun isAnswered(t: Track): Boolean = t.id in notes || spares(t.artists)

        fun isAi(item: YTItem): Boolean = when (item) {
            is SongItem -> isAi(track(item))
            is AlbumItem -> item.artists.orEmpty().map { Artist(it.id, it.name) }.let { !spares(it) && isAiArtist(it.firstOrNull()?.id) }
            is ArtistItem -> !spares(listOf(Artist(item.id, item.title))) && isAiArtist(item.id)
            else -> false
        }

        /** The songs only YouTube's note can decide. */
        fun toAsk(tracks: Collection<Track>, today: Long): List<Track> = tracks.filter { t ->
            SoftDislikeUndoRule.isYouTubeCatalogueSong(t.id, false) && !spares(t.artists) && !isAi(t) &&
                notes[t.id].let { it == null || today - it.day !in 0 until CLEAN_DAYS }
        }.distinctBy { it.id }.take(MAX_ASKED)

        companion object {
            val EMPTY = Knowledge(emptySet(), emptyMap(), emptySet(), emptySet())
        }
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface AiMusicEntryPoint {
        fun database(): MusicDatabase
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The songs being asked about now, so two callers never ask twice. Under its own lock. */
    private val asking = HashMap<String, Job>()

    /** Answers not stored yet, shared so whoever waited for another caller's question sees its answer too. */
    private val answered = java.util.concurrent.ConcurrentHashMap<String, Note>()
    private val mutex = Mutex()
    private val gate = Semaphore(PARALLEL)
    private var listed: Set<String>? = null
    private var notes: LinkedHashMap<String, Note>? = null
    private var ownIds: Set<String> = emptySet()
    private var ownNames: Set<String> = emptySet()

    /** Saved under an id Aura made up («LA…»: local files, credits with no channel), so only the name can match. */
    private var ownNamesWithoutChannel: Set<String> = emptySet()
    private var ownReadAt = 0L

    private val failures = java.util.concurrent.atomic.AtomicInteger()

    @Volatile
    private var pausedUntil = 0L

    @Volatile
    private var latest = Knowledge.EMPTY

    /** The last [knowledge] read, for code that cannot wait; nothing is AI until the first read. */
    fun current(): Knowledge = latest

    /** The list, the stored notes and the user's own artists. No network. */
    suspend fun knowledge(context: Context): Knowledge = withContext(Dispatchers.IO) {
        mutex.withLock {
            var changed = false
            if (listed == null) {
                listed = runCatching {
                    context.assets.open(LIST_ASSET).bufferedReader().useLines { lines -> lines.filter { it.isNotBlank() }.toHashSet() }
                }.getOrDefault(emptySet())
                changed = true
            }
            if (notes == null) {
                notes = decode(runCatching { File(context.filesDir, NOTES_FILE).readText() }.getOrDefault(""))
                changed = true
            }
            val now = System.currentTimeMillis()
            if (now - ownReadAt !in 0 until OWN_ARTISTS_TTL_MS) {
                try {
                    val own = EntryPointAccessors.fromApplication(context.applicationContext, AiMusicEntryPoint::class.java)
                        .database().ownArtists()
                    ownIds = own.mapTo(HashSet()) { it.id }
                    ownNames = own.mapTo(HashSet()) { it.name.trim().lowercase() }
                    ownNamesWithoutChannel = own.filterNot { it.id.startsWith("UC") }.mapTo(HashSet()) { it.name.trim().lowercase() }
                    ownReadAt = now
                    changed = true
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The artists read before still hold; with none read yet nothing is judged, never a favourite left out.
                }
            }
            if (ownReadAt == 0L) return@withLock Knowledge.EMPTY
            if (changed) publish()
            latest
        }
    }

    private fun publish() {
        latest = Knowledge(listed.orEmpty(), HashMap(notes.orEmpty()), ownIds, ownNames, ownNamesWithoutChannel)
    }

    /** [knowledge] after asking YouTube about the [tracks] nothing is known of, waiting at most [waitMs]. */
    suspend fun learn(context: Context, tracks: Collection<Track>, waitMs: Long = WAIT_MS): Knowledge {
        // What another batch still on its way was already told, or it would be asked again.
        if (notes != null) store(context)
        val before = knowledge(context)
        if (tracks.isEmpty() || before === Knowledge.EMPTY || System.currentTimeMillis() < pausedUntil) return before
        val today = today()
        val ask = before.toAsk(tracks, today)
        if (ask.isEmpty()) return before
        val jobs = synchronized(asking) {
            ask.map { t ->
                asking[t.id] ?: scope.launch { ask(t, today) }.also { job ->
                    asking[t.id] = job
                    job.invokeOnCompletion { synchronized(asking) { asking.remove(t.id, job) } }
                }
            }
        }
        val all = scope.launch {
            jobs.joinAll()
            store(context)
        }
        if (withTimeoutOrNull(waitMs) { all.join() } == null) store(context)
        return knowledge(context)
    }

    /** [learn] without waiting: the answers are there for whoever reads [knowledge] or waits with [learn] later. */
    fun prefetch(context: Context, tracks: Collection<Track>) {
        val app = context.applicationContext
        scope.launch { runCatching { learn(app, tracks) } }
    }

    private suspend fun ask(t: Track, today: Long) = gate.withPermit {
        if (System.currentTimeMillis() < pausedUntil) return@withPermit
        val ai = YouTube.madeWithAi(t.id).getOrNull()
        if (ai == null) {
            if (failures.incrementAndGet() >= FAILURES_TO_PAUSE) {
                failures.set(0)
                pausedUntil = System.currentTimeMillis() + PAUSE_AFTER_FAILURES_MS
            }
        } else {
            failures.set(0)
            answered[t.id] = Note(ai, t.artists.firstOrNull()?.id, today)
        }
    }

    private suspend fun store(context: Context) = withContext(Dispatchers.IO) {
        if (answered.isEmpty()) return@withContext
        mutex.withLock {
            val kept = notes ?: return@withLock
            answered.forEach { (id, note) ->
                answered.remove(id, note)
                kept.remove(id)
                kept[id] = note
            }
            val extra = kept.size - MAX_NOTES
            if (extra > 0) kept.keys.take(extra).forEach(kept::remove)
            publish()
            runCatching {
                val file = File(context.filesDir, NOTES_FILE)
                val part = File(context.filesDir, "$NOTES_FILE.part")
                part.writeText(encode(kept))
                if (!part.renameTo(file)) part.delete()
            }
        }
    }

    /**
     * [items] without AI-generated music. An item [trackOf] gives nothing for stays, and so does one [spare] names (what the user
     * asked for). [keepIfNothingLeft]: with nothing else to offer, the items come back as they were.
     */
    suspend fun <T> without(
        context: Context,
        items: List<T>,
        site: String,
        waitMs: Long = WAIT_MS,
        keepIfNothingLeft: Boolean = false,
        spare: (T) -> Boolean = { false },
        trackOf: (T) -> Track?,
    ): List<T> {
        if (items.isEmpty()) return items
        return try {
            leaveOut(learn(context, items.filterNot(spare).mapNotNull(trackOf), waitMs), items, site, keepIfNothingLeft, spare, trackOf)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            items
        }
    }

    /** [without] with what is already [known]: asks nothing. */
    fun <T> leaveOut(
        known: Knowledge,
        items: List<T>,
        site: String,
        keepIfNothingLeft: Boolean,
        spare: (T) -> Boolean,
        trackOf: (T) -> Track?,
    ): List<T> {
        val kept = items.filter { item -> spare(item) || trackOf(item)?.let { known.isAi(it) } != true }
        if (kept.size == items.size) return items
        val back = kept.isEmpty() && keepIfNothingLeft
        // Counts only (AGENTS.md rule 4).
        Timber.tag(TAG).i("AI_MUSIC %s dropped=%d of %d kept_all=%b", site, items.size - kept.size, items.size, back)
        return if (back) items else kept
    }

    private const val AI_WORDS = """(ia|ai|suno|udio|inteligencia artificial|artificial intelligence)(?![\p{L}\p{N}])"""
    private val ASKS_FOR_AI = Regex("(?i)(?<![\\p{L}\\p{N}])$AI_WORDS")
    private val REFUSES_AI = Regex(
        "(?i)(?<![\\p{L}\\p{N}])(sin|nada|no|ni|excepto|menos|without|not|except)\\s+(\\p{L}+\\s+){0,4}$AI_WORDS",
    )

    /** «Pedir música» with the words «IA», «AI», Suno…: he wants exactly that music. «Sin IA» is the opposite. */
    fun asksForAi(prompt: String): Boolean = ASKS_FOR_AI.containsMatchIn(prompt) && !REFUSES_AI.containsMatchIn(prompt)

    private fun today(): Long = System.currentTimeMillis() / 86_400_000L

    fun encode(notes: Map<String, Note>): String =
        notes.entries.joinToString("\n") { (id, n) -> "$id ${if (n.ai) 1 else 0} ${n.day} ${n.artistId.orEmpty()}".trimEnd() }

    fun decode(text: String): LinkedHashMap<String, Note> {
        val out = LinkedHashMap<String, Note>()
        text.lineSequence().forEach { line ->
            val p = line.split(' ')
            val day = p.getOrNull(2)?.toLongOrNull() ?: return@forEach
            out[p[0]] = Note(p[1] == "1", p.getOrNull(3)?.takeIf { it.isNotBlank() }, day)
        }
        return out
    }
}
