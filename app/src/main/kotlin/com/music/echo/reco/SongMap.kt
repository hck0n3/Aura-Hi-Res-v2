package iad1tya.echo.music.reco

import android.content.Context
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Row 1907 (owner 2026-12-21, «Las 5, en ese orden» and «Sí, con esos números»: «3. Aprender tus secuencias»). [SongChainMemory]
 * remembers exact pairs («after X you put Y», twice); this map generalises them: songs he plays in the same sessions end up close,
 * even if he never chained them. Item2vec (Barkan & Koenigstein 2016, arXiv 1603.04259): skip-gram with negative sampling over his
 * own listening sessions, trained on the phone, with no server.
 *
 * The owner's numbers: a session ends after [SESSION_GAP_MS] without listening; his [MAX_SONGS] most recent songs, [DIM] numbers
 * each. A song he skipped early inside a session ([QuickSkipLog]) is pushed away from what he heard in it. The training values
 * ([WINDOW], [NEGATIVES], [ALPHA]) are word2vec's usual defaults, not measured on him ([EPOCHS]: see there). Trained by the sound worker
 * (charging, never while music plays), at most once per [TRAIN_EVERY_MS]. A song the map does not know (the queue's songs are new
 * to him by design) is read through its primary artist: the mean of that artist's songs. Guest mode keeps its own file; it travels
 * in the backup; «Volver a los valores de fábrica» and «Borrar historial de escucha» forget it. Nothing is logged but counts.
 */
object SongMap {
    const val FILE_NAME = "song_map.bin"
    const val SESSION_GAP_MS = 20 * 60_000L
    const val MAX_SONGS = 2_000
    const val DIM = 16
    const val WINDOW = 5
    const val NEGATIVES = 5
    const val SKIP_NEGATIVES = 2
    /**
     * word2vec's default of 5 passes is meant for big corpora: on a synthetic history of two styles in 40 sessions (400 plays) it
     * left the two apart by 0.03 in cosine, 20 passes by 1.9 (measured 2026-12-21 with the same steps). One person's history is
     * small, so 20.
     */
    const val EPOCHS = 20
    const val ALPHA = 0.025
    const val MIN_ALPHA = 0.0001

    /** Below this many songs heard in sessions of two or more, nothing is trained (too little to say anything). Not measured. */
    const val MIN_SONGS = 50

    /** The most plays read for training (the newest). Not measured. */
    const val MAX_PLAYS = 20_000

    const val TRAIN_EVERY_MS = 20 * 60 * 60_000L

    /** The most places the map lifts a song in an infinite-queue batch: the same as the other taste nudges ([RouteTaste.QUEUE_RANKS]). */
    const val QUEUE_RANKS = RouteTaste.QUEUE_RANKS

    private const val MAGIC = 0x534d4150 // "SMAP"
    private const val VERSION = 1

    /** One play from the history: the song, when it ended and how long it played (the same clock for every play). */
    data class Play(val songId: String, val endMs: Long, val playMs: Long)

    /** One early skip, on the plays' clock. */
    data class Skip(val songId: String, val atMs: Long)

    /** Pure: the sessions of [plays] (any order): a new one when the next play starts [SESSION_GAP_MS] after the last ended. */
    fun sessions(plays: List<Play>): List<Session> {
        val sorted = plays.sortedBy { it.endMs }
        val out = ArrayList<Session>()
        var songs = ArrayList<String>()
        var from = 0L
        var lastEnd = Long.MIN_VALUE
        for (p in sorted) {
            val start = p.endMs - p.playMs.coerceAtLeast(0)
            if (songs.isNotEmpty() && start - lastEnd > SESSION_GAP_MS) {
                out += Session(songs, from, lastEnd)
                songs = ArrayList()
            }
            if (songs.isEmpty()) from = start
            songs += p.songId
            lastEnd = p.endMs
        }
        if (songs.isNotEmpty()) out += Session(songs, from, lastEnd)
        return out
    }

    data class Session(val songs: List<String>, val fromMs: Long, val toMs: Long)

    /** Pure: the [MAX_SONGS] songs played most recently, in [plays]. */
    fun vocabulary(plays: List<Play>, max: Int = MAX_SONGS): List<String> {
        val seen = LinkedHashSet<String>()
        for (p in plays.sortedByDescending { it.endMs }) {
            seen += p.songId
            if (seen.size >= max) break
        }
        return seen.toList()
    }

    /**
     * Pure: trains the map from [plays] and [skips]. Deterministic for the same input ([seed]). Null below [MIN_SONGS] songs in
     * sessions of two or more.
     */
    fun train(plays: List<Play>, skips: List<Skip>, artistOf: Map<String, String>, seed: Long = 1907L): Vectors? {
        val vocab = vocabulary(plays)
        val index = HashMap<String, Int>(vocab.size * 2).apply { vocab.forEachIndexed { i, id -> put(id, i) } }
        val sessions = sessions(plays.filter { it.songId in index }).filter { it.songs.size >= 2 }
        val inSessions = sessions.flatMapTo(HashSet()) { it.songs }
        if (inSessions.size < MIN_SONGS) return null
        val rnd = java.util.Random(seed)
        val n = vocab.size
        val input = Array(n) { FloatArray(DIM) { ((rnd.nextFloat() - 0.5f) / DIM) } }
        val output = Array(n) { FloatArray(DIM) }
        // Negatives drawn by count^0.75, as word2vec does.
        val counts = IntArray(n)
        sessions.forEach { s -> s.songs.forEach { counts[index.getValue(it)]++ } }
        val table = negativeTable(counts, rnd)
        val sortedSkips = skips.sortedBy { it.atMs }
        val sessionSkips = sessions.map { s ->
            sortedSkips.filter { it.atMs in s.fromMs..(s.toMs + SESSION_GAP_MS) }.mapNotNull { index[it.songId] }.distinct()
        }
        val total = EPOCHS.toLong() * sessions.sumOf { it.songs.size }
        var done = 0L
        val grad = FloatArray(DIM)
        repeat(EPOCHS) {
            sessions.forEachIndexed { si, s ->
                val ids = s.songs.map { index.getValue(it) }
                val negs = sessionSkips[si]
                for (c in ids.indices) {
                    val alpha = (ALPHA - (ALPHA - MIN_ALPHA) * done.toDouble() / total).toFloat()
                    done++
                    val center = ids[c]
                    for (o in maxOf(0, c - WINDOW)..minOf(ids.lastIndex, c + WINDOW)) {
                        if (o == c || ids[o] == center) continue
                        grad.fill(0f)
                        step(input[center], output[ids[o]], 1f, alpha, grad)
                        repeat(NEGATIVES) {
                            val neg = table[rnd.nextInt(table.size)]
                            if (neg != ids[o]) step(input[center], output[neg], 0f, alpha, grad)
                        }
                        // What he skipped in this session moves away from what he heard in it.
                        if (negs.isNotEmpty()) repeat(SKIP_NEGATIVES) {
                            val neg = negs[rnd.nextInt(negs.size)]
                            if (neg != center && neg != ids[o]) step(input[center], output[neg], 0f, alpha, grad)
                        }
                        for (d in 0 until DIM) input[center][d] += grad[d]
                    }
                }
            }
        }
        // Centred before the unit length: every vector shares a direction that says nothing (the same measure as above: without
        // centring all songs read ~0.99 alike).
        val mean = FloatArray(DIM)
        for (id in inSessions) input[index.getValue(id)].forEachIndexed { d, x -> mean[d] += x / inSessions.size }
        val vectors = HashMap<String, FloatArray>()
        for (id in inSessions) {
            val v = input[index.getValue(id)]
            vectors[id] = normalised(FloatArray(DIM) { v[it] - mean[it] }) ?: continue
        }
        return Vectors(vectors, artistOf.filterKeys { it in vectors })
    }

    private fun step(v: FloatArray, u: FloatArray, label: Float, alpha: Float, grad: FloatArray) {
        var dot = 0.0
        for (d in 0 until DIM) dot += v[d] * u[d]
        val g = ((label - 1.0 / (1.0 + exp(-dot.coerceIn(-6.0, 6.0)))) * alpha).toFloat()
        for (d in 0 until DIM) {
            grad[d] += g * u[d]
            u[d] += g * v[d]
        }
    }

    private fun negativeTable(counts: IntArray, rnd: java.util.Random, size: Int = 100_000): IntArray {
        val weights = counts.map { Math.pow(it.toDouble(), 0.75) }
        val sum = weights.sum()
        if (sum <= 0.0) return IntArray(1)
        val out = IntArray(size)
        var i = 0
        var acc = weights[0] / sum
        for (k in 0 until size) {
            out[k] = i
            if ((k + 1).toDouble() / size > acc && i < weights.lastIndex) {
                i++
                acc += weights[i] / sum
            }
        }
        out.shuffle(rnd)
        return out
    }

    private fun IntArray.shuffle(rnd: java.util.Random) {
        for (k in lastIndex downTo 1) {
            val j = rnd.nextInt(k + 1)
            val t = this[k]; this[k] = this[j]; this[j] = t
        }
    }

    private fun normalised(v: FloatArray): FloatArray? {
        var s = 0.0
        for (x in v) s += x * x
        if (s <= 0.0 || s.isNaN()) return null
        val n = sqrt(s).toFloat()
        return FloatArray(v.size) { v[it] / n }
    }

    /** The map: a unit vector per song and its primary artist (lower-cased), and per artist the mean of its songs. */
    class Vectors(val songs: Map<String, FloatArray>, val artistOf: Map<String, String>) {
        private val artists: Map<String, FloatArray> by lazy {
            artistOf.entries.groupBy({ it.value }, { songs.getValue(it.key) }).mapNotNull { (a, vs) ->
                val m = FloatArray(DIM)
                vs.forEach { v -> for (d in 0 until DIM) m[d] += v[d] }
                normalised(m)?.let { a to it }
            }.toMap()
        }

        val size: Int get() = songs.size

        /** The song's vector, or its primary artist's when the map does not know the song. */
        fun of(id: String?, artistName: String?): FloatArray? =
            id?.let { songs[it] } ?: artistKey(artistName)?.let { artists[it] }

        /** The direction of where he is: the mean of [items] he played last that the map knows. */
        fun query(items: List<Pair<String?, String?>>): FloatArray? {
            val known = items.mapNotNull { (id, artist) -> of(id, artist) }
            if (known.isEmpty()) return null
            val m = FloatArray(DIM)
            known.forEach { v -> for (d in 0 until DIM) m[d] += v[d] }
            return normalised(m)
        }

        /** -1 … 1: how close a song (or its artist) is to [query]; null when the map knows neither. */
        fun similarity(query: FloatArray, id: String?, artistName: String?): Double? {
            val v = of(id, artistName) ?: return null
            var dot = 0.0
            for (d in 0 until DIM) dot += query[d] * v[d]
            return dot.coerceIn(-1.0, 1.0)
        }
    }

    fun artistKey(name: String?): String? = name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    /** Pure: [lift] in places for a [similarity]: only a positive one, at most [QUEUE_RANKS]. */
    fun ranks(similarity: Double?): Double = if (similarity == null || similarity <= 0.0) 0.0 else similarity * QUEUE_RANKS

    fun encode(v: Vectors, trainedAtMs: Long, out: DataOutputStream) {
        out.writeInt(MAGIC)
        out.writeInt(VERSION)
        out.writeLong(trainedAtMs)
        out.writeInt(v.songs.size)
        for ((id, vec) in v.songs) {
            out.writeUTF(id)
            out.writeUTF(v.artistOf[id].orEmpty())
            for (x in vec) out.writeFloat(x)
        }
    }

    fun decode(input: DataInputStream): Pair<Long, Vectors>? {
        if (input.readInt() != MAGIC || input.readInt() != VERSION) return null
        val trainedAt = input.readLong()
        val n = input.readInt()
        if (n !in 0..MAX_SONGS) return null
        val songs = HashMap<String, FloatArray>(n * 2)
        val artistOf = HashMap<String, String>(n * 2)
        repeat(n) {
            val id = input.readUTF()
            val artist = input.readUTF()
            val vec = FloatArray(DIM) { input.readFloat() }
            if (vec.any { it.isNaN() || it.isInfinite() }) return null
            songs[id] = vec
            if (artist.isNotEmpty()) artistOf[id] = artist
        }
        return trainedAt to Vectors(songs, artistOf)
    }

    private val lock = Any()

    @Volatile
    private var cached: Triple<String, Long, Vectors>? = null

    fun file(context: Context) = File(iad1tya.echo.music.utils.GuestProfile.dir(context.applicationContext.filesDir), FILE_NAME)

    /** Writes the map through a temporary file, so a crash mid-write never leaves half of one. */
    fun store(context: Context, v: Vectors, trainedAtMs: Long) {
        synchronized(lock) {
            val f = file(context)
            f.parentFile?.mkdirs()
            val tmp = File(f.parentFile, f.name + ".tmp")
            DataOutputStream(tmp.outputStream().buffered()).use { encode(v, trainedAtMs, it) }
            if (!tmp.renameTo(f)) {
                f.delete()
                tmp.renameTo(f)
            }
            cached = null
        }
    }

    /** When the map was last trained (0: never). Off the main thread. */
    fun trainedAt(context: Context): Long = load(context)?.first ?: 0L

    /** The map in use, read again only when its file changed. Off the main thread; null before the first training. */
    fun current(context: Context): Vectors? = load(context)?.second

    /** The map last read, memory only (null before). */
    fun cachedNow(): Vectors? = cached?.third

    private fun load(context: Context): Pair<Long, Vectors>? {
        val f = file(context)
        if (!f.isFile) return null
        val key = "${f.path}|${f.lastModified()}|${f.length()}"
        cached?.takeIf { it.first == key }?.let { return it.second to it.third }
        val read = synchronized(lock) {
            runCatching { DataInputStream(f.inputStream().buffered()).use { decode(it) } }.getOrNull()
        } ?: return null
        cached = Triple(key, read.first, read.second)
        return read
    }

    /** «Volver a los valores de fábrica» and «Borrar historial de escucha». */
    fun clear(context: Context) {
        synchronized(lock) {
            val f = file(context)
            f.delete()
            File(f.parentFile, f.name + ".tmp").delete()
            cached = null
        }
    }
}
