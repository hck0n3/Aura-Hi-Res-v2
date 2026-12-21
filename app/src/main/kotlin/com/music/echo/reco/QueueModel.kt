package iad1tya.echo.music.reco

import android.content.Context
import kotlin.math.exp

/**
 * Owner 2026-12-20, on the comparison with Spotify/YouTube/Apple Music: «2. Un modelo que aprenda de verdad». The hand-set weights
 * of the infinite queue (and [QueueTuning], which by its own measure rarely moves) never learn WHICH signals predict this user's
 * listening. This is a small model that does: a logistic regression on the phone, one step per song of the queue that he heard to
 * its end or skipped early (not in shuffle), predicting «heard» from what the queue knew of the song when it placed it ([Feature]).
 *
 * Its answer is one more term of the order ([ranks]): the predicted chance against his own average, at most [MAX_RANKS] places up
 * (inside what is left of the pull's cap, like every lift) or down; nothing until it has learned from [MIN_EXAMPLES] songs.
 * Learning rate, regularisation, [MIN_EXAMPLES], [SCALE] and [MAX_RANKS] are chosen values, not measured. Always on (owner). Guest
 * mode keeps its own store; «Volver a los valores de fábrica» in «Mi gusto» forgets it ([reset]); it travels in the backup
 * (`LearnedBackup`). Nothing but numbers is stored or logged.
 */
object QueueModel {
    const val PREFS = "queue_model"

    /**
     * What the model reads of a song, each in about [-1, 1]. The order is the store's: add new ones at the end only. [Feature.USER]
     * (row 1906): a song he chose, not one the queue added, so his own picks never read as the queue's hits. [Feature.SEQUENCE]
     * (row 1907): how close the song is to where he is in his own sessions ([SongMap]).
     */
    enum class Feature { BIAS, TASTE, CO_REL, VOTES, CHAIN, ROUTE, HOUR, MOMENT, SOUND, OUTCOME, SOFT, SKIPPED_ARTIST, KNOWN, AURA, VERSION, USER, SEQUENCE }

    val SIZE = Feature.entries.size

    const val LEARNING_RATE = 0.05
    const val L2 = 0.001
    const val MIN_EXAMPLES = 40
    const val SCALE = 10.0
    const val MAX_RANKS = 4.0

    /**
     * The model: its weights, the songs it learned from and how many of them were heard. [trusted] (row 1908): false while its own
     * measure ([Check]) says it errs more than without it; it then moves no song ([ranks]) but keeps learning.
     */
    data class State(val weights: DoubleArray, val examples: Int, val heard: Int, val trusted: Boolean = true) {
        val baseRate: Double get() = if (examples == 0) 0.5 else heard.toDouble() / examples
    }

    /** Row 1908 (owner 2026-12-21, «5. El modelo se mide solo»): the songs measured, the owner's «~200». */
    const val CHECK_WINDOW = 200

    /**
     * Row 1908 — progressive validation, the measure of models that learn online: before learning each song, the log loss of what
     * the model predicted and of «sin él», his own hit rate so far ([State.baseRate]: what anyone would guess knowing nothing of the
     * song), over the last [CHECK_WINDOW] songs. Measured only from songs that ended, with what the model predicted before any like
     * or «No me gusta» of that song taught it (fresh review: never a prediction made after seeing the answer).
     */
    data class Check(val modelLoss: Double, val baseLoss: Double, val n: Int) {
        /** How much less it errs than without it, in % (negative: more). */
        val gainPercent: Double get() = if (baseLoss <= 0.0) 0.0 else (baseLoss - modelLoss) / baseLoss * 100.0

        /** Trusted until [MIN_EXAMPLES] songs are measured; then only while it errs no more than without it. */
        val trusted: Boolean get() = n < MIN_EXAMPLES || modelLoss <= baseLoss
    }

    /** Pure: the log loss of predicting [p] for [heard]. */
    fun logLoss(p: Double, heard: Boolean): Double = -kotlin.math.ln((if (heard) p else 1.0 - p).coerceIn(1e-6, 1.0))

    /** Pure: what the model and «sin él» ([State.baseRate]) predict for [x] before learning from it. */
    fun predictions(s: State, x: DoubleArray): Pair<Double, Double> = predict(s, x) to s.baseRate

    /** Pure: [losses] (model, base) pairs, the newest last, with one more from [predicted] ([predictions]), at most [CHECK_WINDOW]. */
    fun checked(losses: List<Pair<Double, Double>>, predicted: Pair<Double, Double>, heard: Boolean): List<Pair<Double, Double>> =
        (losses + (logLoss(predicted.first, heard) to logLoss(predicted.second, heard))).takeLast(CHECK_WINDOW)

    fun checkOf(losses: List<Pair<Double, Double>>): Check =
        if (losses.isEmpty()) Check(0.0, 0.0, 0) else Check(losses.sumOf { it.first } / losses.size, losses.sumOf { it.second } / losses.size, losses.size)

    fun encodeLosses(losses: List<Pair<Double, Double>>): String = losses.joinToString(";") { "%.4f:%.4f".format(java.util.Locale.ROOT, it.first, it.second) }

    fun decodeLosses(value: String?): List<Pair<Double, Double>> = value.orEmpty().split(';').mapNotNull { pair ->
        val p = pair.split(':')
        if (p.size != 2) null else (p[0].toDoubleOrNull() ?: return@mapNotNull null) to (p[1].toDoubleOrNull() ?: return@mapNotNull null)
    }.takeLast(CHECK_WINDOW)

    fun empty() = State(DoubleArray(SIZE), 0, 0)

    /** A song's features, [Feature.BIAS] set to 1; [values] by feature, missing ones 0, each kept within [-1, 1]. */
    fun features(values: Map<Feature, Double>): DoubleArray = DoubleArray(SIZE) { i ->
        if (i == Feature.BIAS.ordinal) 1.0 else (values[Feature.entries[i]] ?: 0.0).let { if (it.isNaN()) 0.0 else it.coerceIn(-1.0, 1.0) }
    }

    fun predict(s: State, x: DoubleArray): Double {
        var z = 0.0
        for (i in 0 until minOf(SIZE, x.size)) z += s.weights[i] * x[i]
        return 1.0 / (1.0 + exp(-z.coerceIn(-30.0, 30.0)))
    }

    /**
     * Pure: one step of stochastic gradient descent on the log loss, towards [heard]; [weight] scales the step (row 1905: a try while
     * browsing half, the song he stops at double, [BrowseBurst.weightOf]).
     */
    fun trained(s: State, x: DoubleArray, heard: Boolean, weight: Double = 1.0): State {
        val err = (if (heard) 1.0 else 0.0) - predict(s, x)
        val w = DoubleArray(SIZE) { i ->
            val reg = if (i == Feature.BIAS.ordinal) 0.0 else L2 * s.weights[i]
            s.weights[i] + weight * LEARNING_RATE * (err * x.getOrElse(i) { 0.0 } - reg)
        }
        return State(w, s.examples + 1, s.heard + if (heard) 1 else 0)
    }

    /**
     * Pure: the places the model moves a song, + up, − down; 0 until it learned from [MIN_EXAMPLES] songs. Measured against the
     * model's own guess for a song with no signal at all (its bias alone; second fresh review: against his lifetime average, a bias
     * still catching up moved every song alike), so only what the signals say moves a song.
     */
    fun ranks(s: State, x: DoubleArray): Double {
        if (s.examples < MIN_EXAMPLES || !s.trusted) return 0.0
        val plain = DoubleArray(SIZE).also { it[Feature.BIAS.ordinal] = 1.0 }
        return ((predict(s, x) - predict(s, plain)) * SCALE).coerceIn(-MAX_RANKS, MAX_RANKS)
    }

    fun encode(s: State): String = (listOf(s.examples.toString(), s.heard.toString()) + s.weights.map { it.toString() }).joinToString(",")

    fun decode(value: String?): State? {
        val p = value?.split(',') ?: return null
        if (p.size < 2) return null
        val examples = p[0].toIntOrNull() ?: return null
        val heard = p[1].toIntOrNull() ?: return null
        val stored = p.drop(2).map { it.toDoubleOrNull() ?: return null }
        // A store from a model with fewer features keeps what it learned; the new ones start at 0.
        return State(DoubleArray(SIZE) { stored.getOrElse(it) { 0.0 } }, examples, heard)
    }

    private const val KEY = "state"
    private const val CHECK_KEY = "check"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(
        iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE,
    )

    @Volatile private var cached: Pair<String, State>? = null

    /** Row 1908: per song still playing (its features, by identity), what was predicted before a strong sign taught it. Locked. */
    private val predictedBefore = java.util.WeakHashMap<DoubleArray, Pair<Double, Double>>()

    /** The model as stored (in memory after the first read). Locked with [learn] and [reset], so a reset is never undone. */
    @Synchronized
    fun current(context: Context): State {
        val name = iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS)
        cached?.takeIf { it.first == name }?.let { return it.second }
        val p = prefs(context)
        val s = (decode(p.getString(KEY, null)) ?: empty()).copy(trusted = checkOf(decodeLosses(p.getString(CHECK_KEY, null))).trusted)
        cached = name to s
        return s
    }

    /** Row 1908: the model's own measure over the last songs. Off the main thread. */
    @Synchronized
    fun check(context: Context): Check = checkOf(decodeLosses(prefs(context).getString(CHECK_KEY, null)))

    /**
     * One song learned from. [measured] (row 1908): a song that ended is measured first, before it teaches (a like or a «No me
     * gusta» while it plays is not: the song is measured once, when it ends).
     */
    @Synchronized
    fun learn(context: Context, x: DoubleArray, heard: Boolean, weight: Double = 1.0, measured: Boolean = true) {
        val before = current(context)
        val p = prefs(context)
        // Fresh review: a like or a «No me gusta» teaches before the song ends; its measure keeps what was predicted before that.
        if (!measured && x !in predictedBefore) predictedBefore[x] = predictions(before, x)
        val predicted = (if (measured) predictedBefore.remove(x) else null) ?: predictions(before, x)
        val losses = decodeLosses(p.getString(CHECK_KEY, null)).let { if (measured) checked(it, predicted, heard) else it }
        val next = trained(before, x, heard, weight).copy(trusted = checkOf(losses).trusted)
        val editor = p.edit().putString(KEY, encode(next))
        if (measured) editor.putString(CHECK_KEY, encodeLosses(losses))
        editor.apply()
        cached = iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS) to next
    }

    /** «Volver a los valores de fábrica»: the model forgets everything. */
    @Synchronized
    fun reset(context: Context) {
        prefs(context).edit().clear().apply()
        cached = null
        predictedBefore.clear()
    }
}
