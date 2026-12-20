package iad1tya.echo.music.reco

import android.content.Context
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.sqrt
import timber.log.Timber

/**
 * Row 1689 (owner 2026-12-18, «Que esos números se ajusten solos a ti: si los saltos bajan cuando la hora pesa más, que pese más, y
 * si no, menos. Cada persona acabaría con su propio ajuste»; asked how far: «Hasta la mitad o el doble»): per user, how much each lift
 * of the infinite queue weighs.
 *
 * Five weights ([Weight]): the hour (`TimeOfDayTaste.QUEUE_RANKS`), the chain (`SongChainMemory.SONG_RANKS` / `ARTIST_RANKS`), the
 * kind of output (`RouteTaste.QUEUE_RANKS`), how the queue's own picks fared (`QueueOutcomes.OUTCOME_RANKS`) and, row 1691, how the
 * songs sound (`SoundVectors.QUEUE_RANKS`; the mix of its two models stays fixed). Each is the factory value times a multiplier in
 * [[MIN], [MAX]], 1 out of the box.
 *
 * How it learns (three fresh reviews, 2026-12-18). A weight only reorders the songs of a batch, so what it can change is which songs
 * come FIRST: the honest question is «con la hora pesando más, ¿se saltan menos las primeras que te pone?». So:
 *  · each batch of the infinite queue (not in shuffle) draws, for each weight, an ARM at random ([probed]): UP uses the multiplier
 *    × (1 + [PROBE]), DOWN × (1 − [PROBE]);
 *  · the BATCH is the unit: among its first [FIRST_K] songs, the ones that were played (heard or skipped early), if at least
 *    [MIN_BATCH_PLAYS], give one rate = heard / played ([recordFirstPlay], [Open], [finish]); that rate is added to each weight's
 *    UP or DOWN [Agg] (count, sum, sum of squares), as its batch drew it;
 *  · at most once per ISO week ([current]), a weight whose two arms both hold at least [MIN_BATCHES] batches is looked at ONCE:
 *    Welch's t on the batch rates ([welchT]); |t| ≥ [T_MIN] moves the multiplier one [STEP] towards the better arm; then, moved or
 *    not, that weight's evidence is emptied, so the same batches are never looked at twice ([weeklyCheck]).
 * 24 batches, 3.0, 5 songs, 2 plays, ±20 % and 0.1 are chosen values, not measured. In a simulation (5 batches a week, a batch effect
 * of ±15 points, same true rate in both arms) the chance that any of the four weights moves in half a year is about 4 % (measured
 * before SOUND; with five, `QueueTuningTest` still checks it stays under 10 %); with UP
 * really 20 points better, the hour moves within half a year in about 9 runs of 10 (median 11 weeks); with 10 points, in about 7 of
 * 10 within two years (median 42 weeks); with 5 points, rarely. A ±20 % change of one weight likely makes a smaller difference than
 * that, so in practice the weights will move rarely, and maybe never for someone who listens to the queue little.
 * Everything still sits under the pull's cap (`TailRerank.PULL_CAP`) where the queue reads it. «Volver a los valores de fábrica» in
 * «Mi gusto» puts every multiplier back to 1 and discards all evidence ([reset]). Always on, no switch (owner). Guest mode keeps its
 * own store; the log carries the multipliers and counts only.
 */
object QueueTuning {
    const val PREFS = "queue_tuning"

    /** The owner's bounds: half and double the factory value. */
    const val MIN = 0.5
    const val MAX = 2.0

    /** One step per decision (a tenth of the factory value). A chosen value. */
    const val STEP = 0.1

    /** How far each arm tries the weight from its multiplier (±20 %). A chosen value, not measured. */
    const val PROBE = 0.2

    /** The first songs of a batch whose plays measure it (what a reorder changes). A chosen value. */
    const val FIRST_K = 5

    /** Plays among those a batch needs to give a rate. A chosen value. */
    const val MIN_BATCH_PLAYS = 2

    /** Batches each arm needs before a weight is looked at. A chosen value (see the simulation above). */
    const val MIN_BATCHES = 24

    /** Welch's |t| that moves a weight. A chosen value (see the simulation above). */
    const val T_MIN = 3.0

    /** A batch still open this long after its last play is closed. */
    const val OPEN_MAX_AGE_MS = 24L * 60 * 60 * 1000

    /** Open batches kept at most (the oldest is closed first). */
    const val MAX_OPEN = 8

    enum class Weight(val lift: QueueHitStats.Lift) {
        HOUR(QueueHitStats.Lift.HOUR),
        CHAIN(QueueHitStats.Lift.CHAIN),
        ROUTE(QueueHitStats.Lift.ROUTE),
        OUTCOME(QueueHitStats.Lift.OUTCOME),

        /** Row 1691: the sound lift (added after the first four; a store without it reads 1). */
        SOUND(QueueHitStats.Lift.SOUND),
    }

    data class Multipliers(
        val hour: Double = 1.0,
        val chain: Double = 1.0,
        val route: Double = 1.0,
        val outcome: Double = 1.0,
        val sound: Double = 1.0,
    ) {
        fun of(w: Weight): Double = when (w) {
            Weight.HOUR -> hour
            Weight.CHAIN -> chain
            Weight.ROUTE -> route
            Weight.OUTCOME -> outcome
            Weight.SOUND -> sound
        }

        fun with(w: Weight, v: Double): Multipliers = when (w) {
            Weight.HOUR -> copy(hour = v)
            Weight.CHAIN -> copy(chain = v)
            Weight.ROUTE -> copy(route = v)
            Weight.OUTCOME -> copy(outcome = v)
            Weight.SOUND -> copy(sound = v)
        }

        val isFactory: Boolean get() = Weight.entries.all { of(it) == 1.0 }
    }

    val FACTORY = Multipliers()

    /** Pure: [v] inside the owner's bounds, rounded to the step's grid (no drift from repeated sums). */
    fun clamp(v: Double): Double = (Math.round(v.coerceIn(MIN, MAX) / STEP) * STEP).coerceIn(MIN, MAX)

    /** Pure: the value one arm of a batch uses: [m] × (1 ± [PROBE]), inside the owner's bounds (not rounded). */
    fun armValue(m: Double, up: Boolean): Double = (m * if (up) 1.0 + PROBE else 1.0 - PROBE).coerceIn(MIN, MAX)

    /** Pure: the multipliers one batch uses: [base] tried UP for the weights in [up], DOWN for the others. */
    fun probed(base: Multipliers, up: Set<Weight>): Multipliers =
        Weight.entries.fold(base) { acc, w -> acc.with(w, armValue(base.of(w), w in up)) }

    /** Pure: one bit per weight drawn UP. */
    fun upMask(up: Set<Weight>): Int = up.fold(0) { acc, w -> acc or (1 shl w.ordinal) }

    fun isUp(mask: Int, w: Weight): Boolean = mask and (1 shl w.ordinal) != 0

    /** Row 1691: the weights a batch drew arms for — every one now. */
    val ALL_DRAWN: Int = upMask(Weight.entries.toSet())

    /**
     * Owner 2026-12-20 («Usarlo para probar el modelo», row 1708): the weights above rarely moved, so they stay at the factory value
     * and batches draw no arms for them any more. Each batch the [QueueModel] could move now draws ONE coin instead: the model ON
     * (this bit in the mask) or OFF (the batch keeps the order without it). Both arms' batch rates are kept across weeks (never used
     * up like a weight's), so «Mi gusto» shows with and without the model side by side ([modelTest]).
     */
    const val MODEL_BIT = 1 shl 16
    const val MODEL_ON = "MODEL.ON"
    const val MODEL_OFF = "MODEL.OFF"

    /** Batches each arm needs before «Mi gusto» shows the test (fewer read like a verdict but are noise). A chosen value. */
    const val MODEL_TEST_MIN = 5

    /** Row 1691: what a batch saved before SOUND existed drew (its 4-field record): the first four, never SOUND. */
    val BEFORE_SOUND: Int = upMask(setOf(Weight.HOUR, Weight.CHAIN, Weight.ROUTE, Weight.OUTCOME))

    /** Batch rates of one arm: how many, their sum and the sum of their squares. */
    data class Agg(val n: Int = 0, val sum: Double = 0.0, val sumSq: Double = 0.0) {
        fun plus(rate: Double) = Agg(n + 1, sum + rate, sumSq + rate * rate)
        val mean: Double get() = if (n == 0) 0.0 else sum / n
        val variance: Double get() = if (n < 2) 0.0 else ((sumSq - sum * sum / n) / (n - 1)).coerceAtLeast(0.0)

        fun encode(): String = "$n,$sum,$sumSq"

        companion object {
            fun decode(v: String?): Agg? {
                val p = v?.split(',') ?: return null
                if (p.size != 3) return null
                return Agg(p[0].toIntOrNull() ?: return null, p[1].toDoubleOrNull() ?: return null, p[2].toDoubleOrNull() ?: return null)
            }
        }
    }

    /** Pure: Welch's t of [up]'s batch rates against [down]'s; 0 when it cannot be computed. */
    fun welchT(up: Agg, down: Agg): Double {
        if (up.n < 2 || down.n < 2) return 0.0
        val se = sqrt(up.variance / up.n + down.variance / down.n)
        if (se <= 0.0) return 0.0
        return (up.mean - down.mean) / se
    }

    fun aggKey(w: Weight, up: Boolean): String = w.name + if (up) ".UP" else ".DOWN"

    /** Pure: [stats] with one more batch [rate] under the arm [mask] drew for each weight it drew one for ([drawn]). */
    fun addBatch(stats: Map<String, Agg>, mask: Int, rate: Double, drawn: Int = ALL_DRAWN): Map<String, Agg> {
        val out = HashMap(stats)
        for (w in Weight.entries) {
            if (!isUp(drawn, w)) continue
            val k = aggKey(w, isUp(mask, w))
            out[k] = (out[k] ?: Agg()).plus(rate)
        }
        if (drawn and MODEL_BIT != 0) {
            val k = if (mask and MODEL_BIT != 0) MODEL_ON else MODEL_OFF
            out[k] = (out[k] ?: Agg()).plus(rate)
        }
        return out
    }

    /**
     * Pure: one weekly look. A weight whose two arms both hold [MIN_BATCHES] is decided ([T_MIN]) and its evidence emptied, moved or
     * not. Returns the new multipliers, the stats left, and the weights that were looked at.
     */
    fun weeklyCheck(current: Multipliers, stats: Map<String, Agg>): Triple<Multipliers, Map<String, Agg>, Set<Weight>> {
        var m = current
        val left = HashMap(stats)
        val looked = HashSet<Weight>()
        for (w in Weight.entries) {
            val up = stats[aggKey(w, true)] ?: Agg()
            val down = stats[aggKey(w, false)] ?: Agg()
            if (up.n < MIN_BATCHES || down.n < MIN_BATCHES) continue
            val t = welchT(up, down)
            if (abs(t) >= T_MIN) m = m.with(w, clamp(m.of(w) + if (t > 0) STEP else -STEP))
            left.remove(aggKey(w, true))
            left.remove(aggKey(w, false))
            looked.add(w)
        }
        return Triple(m, left, looked)
    }

    /** Pure: whether the weekly look is due ([lastWeek] = the ISO week of the last one). */
    fun due(lastWeek: String?, today: LocalDate): Boolean = lastWeek != QueueHitStats.weekKey(today)

    /**
     * One batch still being played: the arms it drew, its first-[FIRST_K] songs played and heard, when the last one ended, and (row
     * 1691) which weights it drew arms for ([drawn]; a record saved before SOUND existed has four fields and drew [BEFORE_SOUND]).
     */
    data class Open(val mask: Int, val plays: Int, val hits: Int, val lastMs: Long, val drawn: Int = ALL_DRAWN) {
        fun encode() = "$mask,$plays,$hits,$lastMs,$drawn"

        companion object {
            fun decode(v: String?): Open? {
                val p = v?.split(',') ?: return null
                if (p.size != 4 && p.size != 5) return null
                return Open(
                    p[0].toIntOrNull() ?: return null, p[1].toIntOrNull() ?: return null,
                    p[2].toIntOrNull() ?: return null, p[3].toLongOrNull() ?: return null,
                    if (p.size == 5) p[4].toIntOrNull() ?: return null else BEFORE_SOUND,
                )
            }
        }
    }

    /** Pure: the rate a closed batch gives, or null below [MIN_BATCH_PLAYS]. */
    fun finish(o: Open): Double? = if (o.plays < MIN_BATCH_PLAYS) null else o.hits.toDouble() / o.plays

    /**
     * Pure: which open batches to close now, given the one [currentBatch] just played (null on the weekly look): every older batch,
     * any batch idle for [OPEN_MAX_AGE_MS], and the oldest beyond [MAX_OPEN].
     */
    fun toClose(open: Map<Long, Open>, currentBatch: Long?, now: Long): Set<Long> {
        val out = HashSet<Long>()
        for ((id, o) in open) {
            if ((currentBatch != null && id < currentBatch) || now - o.lastMs >= OPEN_MAX_AGE_MS) out.add(id)
        }
        val kept = open.keys.filterNot { it in out }.sorted()
        if (kept.size > MAX_OPEN) out.addAll(kept.take(kept.size - MAX_OPEN))
        return out
    }

    /**
     * Pure (fourth fresh review): whether a first-K play of batch [batchId] may count. Not a batch already closed (at or below the
     * highest closed id [closedUpTo], so it is never reopened and counted twice; a batch made after the clock went back lands here
     * too and is dropped), and not a batch drawn before the last «Volver a los valores de fábrica» ([resetAt], its arms were around
     * the old multipliers).
     */
    fun accepts(batchId: Long, closedUpTo: Long?, resetAt: Long?): Boolean =
        (closedUpTo == null || batchId > closedUpTo) && (resetAt == null || batchId >= resetAt)

    /** Pure: the highest closed batch id after closing [ids]. */
    fun closedUpTo(before: Long?, ids: Set<Long>): Long? = (listOfNotNull(before) + ids).maxOrNull()

    private const val KEY_WEEK = "adjusted_week"
    private const val KEY_CLOSED = "closed_up_to"
    private const val KEY_RESET = "reset_at"
    private const val AGG = "s."
    private const val OPEN = "o."

    private val lock = Any()

    /** The profile's store name and week [cache] holds; cleared by [reset]. */
    @Volatile
    private var cache: Pair<String, Multipliers>? = null

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(
        iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE,
    )

    private fun read(p: android.content.SharedPreferences): Multipliers =
        Weight.entries.fold(FACTORY) { acc, w -> acc.with(w, clamp(p.getString(w.name, null)?.toDoubleOrNull() ?: 1.0)) }

    private fun readStats(p: android.content.SharedPreferences): Map<String, Agg> =
        p.all.mapNotNull { (k, v) -> if (!k.startsWith(AGG)) null else Agg.decode(v as? String)?.let { k.removePrefix(AGG) to it } }.toMap()

    private fun readOpen(p: android.content.SharedPreferences): Map<Long, Open> =
        p.all.mapNotNull { (k, v) ->
            if (!k.startsWith(OPEN)) null else k.removePrefix(OPEN).toLongOrNull()?.let { id -> Open.decode(v as? String)?.let { id to it } }
        }.toMap()

    private fun closedUpTo(p: android.content.SharedPreferences): Long? = p.getString(KEY_CLOSED, null)?.toLongOrNull()

    /** Closes [ids]: each one's rate joins the stats in [editor], and the closed watermark moves up; returns the stats after. */
    private fun close(
        editor: android.content.SharedPreferences.Editor,
        stats: Map<String, Agg>,
        open: Map<Long, Open>,
        ids: Set<Long>,
        closedBefore: Long?,
    ): Map<String, Agg> {
        var s = stats
        for (id in ids) {
            val o = open[id] ?: continue
            finish(o)?.let { s = addBatch(s, o.mask, it, o.drawn) }
            editor.remove(OPEN + id)
        }
        closedUpTo(closedBefore, ids)?.let { editor.putString(KEY_CLOSED, it.toString()) }
        return s
    }

    private fun writeStats(editor: android.content.SharedPreferences.Editor, before: Map<String, Agg>, after: Map<String, Agg>) {
        for (k in before.keys - after.keys) editor.remove(AGG + k)
        for ((k, a) in after) editor.putString(AGG + k, a.encode())
    }

    /**
     * One play, heard ([hit]) or skipped early, of a song among the first [FIRST_K] of the probed batch [batchId] (which drew [mask]).
     * Off the main thread; one small write per song change at most.
     */
    fun recordFirstPlay(context: Context, batchId: Long, mask: Int, hit: Boolean, now: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val p = prefs(context)
            val closedBefore = closedUpTo(p)
            if (!accepts(batchId, closedBefore, p.getString(KEY_RESET, null)?.toLongOrNull())) return
            val open = readOpen(p)
            val mine = open[batchId] ?: Open(mask, 0, 0, now, MODEL_BIT)
            val updated = mine.copy(plays = mine.plays + 1, hits = mine.hits + if (hit) 1 else 0, lastMs = now)
            val all = open + (batchId to updated)
            val ids = toClose(all, batchId, now)
            val editor = p.edit()
            // Never put back a batch this same edit closes.
            if (batchId !in ids) editor.putString(OPEN + batchId, updated.encode())
            val stats = readStats(p)
            writeStats(editor, stats, close(editor, stats, all, ids, closedBefore))
            editor.apply()
        }
    }

    /**
     * The multipliers to use now. Off the main thread. The first call of a new ISO week closes idle batches and runs [weeklyCheck]
     * once, then saves; every other call is a memory read.
     */
    fun current(context: Context, today: LocalDate = LocalDate.now(), now: Long = System.currentTimeMillis()): Multipliers {
        val week = QueueHitStats.weekKey(today)
        val cacheKey = iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS) + "|" + week
        cache?.takeIf { it.first == cacheKey }?.let { return it.second }
        synchronized(lock) {
            cache?.takeIf { it.first == cacheKey }?.let { return it.second }
            val p = prefs(context)
            var m = read(p)
            if (due(p.getString(KEY_WEEK, null), today)) {
                val editor = p.edit().putString(KEY_WEEK, week)
                val open = readOpen(p)
                val stats = readStats(p)
                val closed = close(editor, stats, open, toClose(open, null, now), closedUpTo(p))
                val (next, left, looked) = weeklyCheck(m, closed)
                m = next
                writeStats(editor, stats, left)
                Weight.entries.forEach { editor.putString(it.name, m.of(it).toString()) }
                editor.apply()
                // Multipliers and counts only (AGENTS.md rule 4).
                Timber.tag("QueueTuning").i(
                    "QUEUE tuning week=%s looked=%d hour=%.1f chain=%.1f route=%.1f outcome=%.1f sound=%.1f",
                    week, looked.size, m.hour, m.chain, m.route, m.outcome, m.sound,
                )
            }
            cache = cacheKey to m
            return m
        }
    }

    /**
     * Row 1708: the batch rates with the model ON and OFF, for «Mi gusto». Off the main thread. Fresh review: batches idle for
     * [OPEN_MAX_AGE_MS] are closed here first ([current], which did it before, is no longer read), so a session's last batch counts.
     */
    fun modelTest(context: Context, now: Long = System.currentTimeMillis()): Pair<Agg, Agg> = synchronized(lock) {
        val p = prefs(context)
        val open = readOpen(p)
        val stats = readStats(p)
        val idle = toClose(open, null, now)
        val s = if (idle.isEmpty()) stats else {
            val editor = p.edit()
            val after = close(editor, stats, open, idle, closedUpTo(p))
            writeStats(editor, stats, after)
            editor.apply()
            after
        }
        (s[MODEL_ON] ?: Agg()) to (s[MODEL_OFF] ?: Agg())
    }

    /**
     * «Volver a los valores de fábrica»: every multiplier back to 1 and all evidence discarded; the next look waits for next week.
     * Batches drawn before [now] (around the old multipliers, maybe still queued) never count afterwards ([accepts]).
     */
    fun reset(context: Context, today: LocalDate = LocalDate.now(), now: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            prefs(context).edit().clear().putString(KEY_WEEK, QueueHitStats.weekKey(today)).putString(KEY_RESET, now.toString()).apply()
            cache = null
        }
    }
}
