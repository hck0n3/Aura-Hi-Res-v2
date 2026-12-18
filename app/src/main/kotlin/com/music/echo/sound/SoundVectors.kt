package iad1tya.echo.music.sound

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Row 1691 («Similitud por sonido»): what the two audio models learned of each song, and the user's sound taste built from it.
 * Pure (no Android): the files are read and written by [SoundStore] / [SoundTasteLog].
 *
 * Per song ([Entry]): the averaged musicnn embedding (style and mood, 200), the averaged EfficientAT embedding (how it sounds,
 * 480), each quantised to 8 bits with its own scale, and musicnn's [TOP_TAGS] strongest tags (indices into its 50 MSD tags).
 *
 * The taste ([Taste]): two centroids per model, «liked» (songs heard to their end, replays counting again, and liked songs) and
 * «skipped» (songs skipped early), over the embeddings minus the store's mean (a centred cosine: musicnn's embedding is a
 * BatchNorm output with a common offset that would make every song look alike). A candidate's score is
 * `cos(liked) − cos(skipped)` per model, mixed [MUSICNN_SHARE] / (1 − share). Unknown embedding → no score.
 */
object SoundVectors {
    const val MUSICNN_DIM = 200
    const val EFFICIENTAT_DIM = 480
    const val TOP_TAGS = 3

    /** At most this many songs in the store; the least recently analysed or heard go first (LRU). */
    const val MAX_SONGS = 3000

    /** Share of musicnn (style and mood) in the mixed score; EfficientAT (how it sounds) has the rest. Chosen, not measured. */
    const val MUSICNN_SHARE = 0.5

    /** Songs with an embedding the «liked» side needs before there is a taste at all. Chosen, not measured. */
    const val MIN_LIKED = 5

    /** The newest taste events read for the centroids. Chosen, not measured. */
    const val TASTE_EVENTS = 300

    /** A score at or above this lifts a song by the full [QUEUE_RANKS]; below it, in proportion; at or below 0, nothing. Chosen. */
    const val SCORE_FULL = 0.5

    /**
     * The most places a song that sounds like what he likes moves up in an infinite-queue batch, inside what is left of
     * `TailRerank.PULL_CAP` (the same order as `RouteTaste.QUEUE_RANKS`), at the factory strength: the queue multiplies it by this
     * user's tuned SOUND weight (`QueueTuning.Weight.SOUND`, `strength = tune.sound`, half to double; rows 1689/1691). Chosen, not
     * measured.
     */
    const val QUEUE_RANKS = 3.0

    class Quantized(val scale: Float, val data: ByteArray) {
        fun toFloats(): FloatArray = FloatArray(data.size) { data[it] * scale }
    }

    /** Pure (fresh review): every value is a number (a model that returns NaN or ∞ for a patch must not reach [quantize]). */
    fun finite(v: FloatArray): Boolean = v.all { it.isFinite() }

    fun quantize(v: FloatArray): Quantized {
        var m = 0f
        for (x in v) m = maxOf(m, abs(x))
        val scale = if (m == 0f) 1f else m / 127f
        return Quantized(scale, ByteArray(v.size) { (v[it] / scale).roundToInt().coerceIn(-127, 127).toByte() })
    }

    class Entry(val id: String, val atMs: Long, val tags: ByteArray, val musicnn: Quantized, val eat: Quantized) {
        fun touched(now: Long) = Entry(id, now, tags, musicnn, eat)
    }

    /** Pure: the per-dimension mean of [vectors] (zeros when empty). */
    fun mean(vectors: List<FloatArray>, dim: Int): FloatArray {
        val out = FloatArray(dim)
        if (vectors.isEmpty()) return out
        for (v in vectors) for (i in 0 until dim) out[i] += v[i]
        for (i in 0 until dim) out[i] /= vectors.size
        return out
    }

    /** Pure: the indices of the [k] largest values of [v], largest first. */
    fun topIndices(v: FloatArray, k: Int = TOP_TAGS): ByteArray =
        v.indices.sortedByDescending { v[it] }.take(k).map { it.toByte() }.toByteArray()

    fun cosine(a: FloatArray, b: FloatArray): Double {
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in a.indices) {
            dot += a[i].toDouble() * b[i]
            na += a[i].toDouble() * a[i]
            nb += b[i].toDouble() * b[i]
        }
        return if (na <= 0.0 || nb <= 0.0) 0.0 else dot / (sqrt(na) * sqrt(nb))
    }

    private fun minus(v: FloatArray, m: FloatArray) = FloatArray(v.size) { v[it] - m[it] }

    /** One taste event, newest last: [heard] = heard to its end or liked; false = skipped early. */
    data class Event(val id: String, val heard: Boolean)

    class Taste(
        val meanM: FloatArray,
        val meanE: FloatArray,
        val likedM: FloatArray,
        val likedE: FloatArray,
        val skippedM: FloatArray?,
        val skippedE: FloatArray?,
    )

    /**
     * The store in memory once per store version, kept 8-bit (≈ 2 MB for [MAX_SONGS]); a vector is dequantised only when read
     * ([musicnnOf] / [eatOf]: the taste's songs and one batch's candidates).
     */
    class Index(entries: Collection<Entry>) {
        private val byId: Map<String, Entry> = entries.associateBy { it.id }
        val meanM: FloatArray = streamingMean(entries.map { it.musicnn }, MUSICNN_DIM)
        val meanE: FloatArray = streamingMean(entries.map { it.eat }, EFFICIENTAT_DIM)
        val size: Int get() = byId.size

        operator fun contains(id: String): Boolean = id in byId
        fun musicnnOf(id: String): FloatArray? = byId[id]?.musicnn?.toFloats()
        fun eatOf(id: String): FloatArray? = byId[id]?.eat?.toFloats()

        private fun streamingMean(vectors: List<Quantized>, dim: Int): FloatArray {
            val acc = DoubleArray(dim)
            for (q in vectors) for (i in 0 until dim) acc[i] += q.data[i] * q.scale.toDouble()
            return FloatArray(dim) { if (vectors.isEmpty()) 0f else (acc[it] / vectors.size).toFloat() }
        }
    }

    /**
     * Pure: the taste from the newest [TASTE_EVENTS] [events] whose song is in [index]; null until [MIN_LIKED] distinct liked
     * songs have an embedding. A skipped side with no song stays null (its term is then 0).
     */
    fun taste(index: Index, events: List<Event>): Taste? {
        val recent = events.takeLast(TASTE_EVENTS).filter { it.id in index }
        val liked = recent.filter { it.heard }
        if (liked.map { it.id }.distinct().size < MIN_LIKED) return null
        val skipped = recent.filterNot { it.heard }
        fun centroid(list: List<Event>, of: (String) -> FloatArray?, m: FloatArray, dim: Int) =
            mean(list.mapNotNull { e -> of(e.id)?.let { minus(it, m) } }, dim)
        return Taste(
            meanM = index.meanM,
            meanE = index.meanE,
            likedM = centroid(liked, index::musicnnOf, index.meanM, MUSICNN_DIM),
            likedE = centroid(liked, index::eatOf, index.meanE, EFFICIENTAT_DIM),
            skippedM = if (skipped.isEmpty()) null else centroid(skipped, index::musicnnOf, index.meanM, MUSICNN_DIM),
            skippedE = if (skipped.isEmpty()) null else centroid(skipped, index::eatOf, index.meanE, EFFICIENTAT_DIM),
        )
    }

    /** Pure: `cos(liked) − cos(skipped)` per model, mixed; null when the song has no embedding. */
    fun score(taste: Taste, index: Index, id: String): Double? {
        val m = index.musicnnOf(id) ?: return null
        val e = index.eatOf(id) ?: return null
        val cm = minus(m, taste.meanM)
        val ce = minus(e, taste.meanE)
        val sm = cosine(cm, taste.likedM) - (taste.skippedM?.let { cosine(cm, it) } ?: 0.0)
        val se = cosine(ce, taste.likedE) - (taste.skippedE?.let { cosine(ce, it) } ?: 0.0)
        return MUSICNN_SHARE * sm + (1.0 - MUSICNN_SHARE) * se
    }

    /** Pure: the places a [score] lifts a song, before the pull's cap: 0 for an unknown or non-positive score. */
    fun ranks(score: Double?, strength: Double = 1.0): Double =
        if (score == null || score <= 0.0) 0.0 else (score / SCORE_FULL).coerceAtMost(1.0) * QUEUE_RANKS * strength

    /** Pure: [entries] plus [added] (replacing the same ids), the least recently used dropped beyond [cap]. */
    fun merged(entries: Collection<Entry>, added: Collection<Entry>, cap: Int = MAX_SONGS): List<Entry> {
        val byId = LinkedHashMap<String, Entry>()
        for (e in entries) byId[e.id] = e
        for (e in added) byId[e.id] = e
        return byId.values.sortedByDescending { it.atMs }.take(cap)
    }

    private const val MAGIC = 0x41534E44 // "ASND"
    private const val VERSION = 1

    fun encode(entries: Collection<Entry>): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(MAGIC)
            out.writeInt(VERSION)
            out.writeInt(entries.size)
            for (e in entries) {
                out.writeUTF(e.id)
                out.writeLong(e.atMs)
                out.writeByte(e.tags.size)
                out.write(e.tags)
                out.writeFloat(e.musicnn.scale)
                out.write(e.musicnn.data)
                out.writeFloat(e.eat.scale)
                out.write(e.eat.data)
            }
        }
        return bytes.toByteArray()
    }

    /** Pure: the entries of [bytes]; empty for anything that is not this format (a foreign or cut file never throws). */
    fun decode(bytes: ByteArray): List<Entry> = runCatching {
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            if (input.readInt() != MAGIC || input.readInt() != VERSION) return emptyList()
            val n = input.readInt()
            if (n < 0 || n > MAX_SONGS * 2) return emptyList()
            List(n) {
                val id = input.readUTF()
                val at = input.readLong()
                val tags = ByteArray(input.readUnsignedByte().coerceAtMost(50)).also { input.readFully(it) }
                val sm = input.readFloat()
                val m = ByteArray(MUSICNN_DIM).also { input.readFully(it) }
                val se = input.readFloat()
                val e = ByteArray(EFFICIENTAT_DIM).also { input.readFully(it) }
                Entry(id, at, tags, Quantized(sm, m), Quantized(se, e))
            }
        }
    }.getOrDefault(emptyList())
}
