package iad1tya.echo.music.reco

import android.content.Context
import java.time.LocalDate
import kotlin.math.sqrt
import timber.log.Timber

/**
 * Row 1689 (owner 2026-12-18, «Que esos números se ajusten solos a ti: si los saltos bajan cuando la hora pesa más, que pese más, y
 * si no, menos. Cada persona acabaría con su propio ajuste»; asked how far: «Hasta la mitad o el doble»): per user, how much each lift
 * of the infinite queue weighs, learned from [QueueHitStats] (row 1688).
 *
 * Four weights ([Weight]): the hour (`TimeOfDayTaste.QUEUE_RANKS`), the chain (`SongChainMemory.SONG_RANKS` / `ARTIST_RANKS`), the
 * kind of output (`RouteTaste.QUEUE_RANKS`) and how the queue's own picks fared (`QueueOutcomes.OUTCOME_RANKS`). Each is the factory
 * value times a multiplier in [[MIN], [MAX]], 1 out of the box.
 *
 * Fresh reviews 2026-12-18: comparing songs WITH a lift against songs WITHOUT it only climbed (the lifted songs are the ones he
 * already likes: a placebo), and comparing only lifted songs between arms compared like with like. Now it is a randomised factorial
 * comparison of the whole queue: each batch of the infinite queue draws, for each weight, an ARM at random ([probed]): UP uses the
 * multiplier × (1 + [PROBE]), DOWN × (1 − [PROBE]); EVERY play of that batch, heard or skipped, counts under the four arms it drew
 * ([QueueHitStats.withArms]). The arms differ only by chance, so «se salta menos cuando la hora pesa más» is UP's hit rate against
 * DOWN's.
 *
 * At most once per ISO week ([current], read lazily by the first batch of a new week), per weight, over the complete weeks AFTER that
 * weight last moved or was reset ([window] with its `since` week: a step consumes its evidence), each arm with at least [MIN_SAMPLES]
 * plays: when the two-proportion z-score ([zScore]) says UP is heard more by at least [Z_MIN], the multiplier goes one [STEP] up;
 * DOWN by [Z_MIN], one step down; otherwise it stays. With no real difference each weekly check moves it by chance about 5 % of the
 * time; since the evidence keeps adding up until a move, over many weeks a chance step of 0.1 can happen, and later evidence can
 * take it back. How long a real move takes: at about 100 queue songs a week (about 50 plays per arm: each play counts in one arm of
 * each weight), a 10-point difference needs some 170 plays per arm (3–4 weeks), a 5-point one some 670 (about 3 months); a ±20 %
 * change of one weight likely makes a small difference, so most weights will move rarely. Everything still sits under the pull's cap (`TailRerank.PULL_CAP`) where the queue reads
 * it. «Volver a los valores de fábrica» in «Mi gusto» puts every multiplier back to 1 and discards the evidence gathered so far
 * ([reset]). Always on, no switch (owner). Guest mode keeps its own store; the log carries the multipliers and counts only.
 */
object QueueTuning {
    const val PREFS = "queue_tuning"

    /** The owner's bounds: half and double the factory value. */
    const val MIN = 0.5
    const val MAX = 2.0

    /** One step a week at most (a tenth of the factory value). A chosen value. */
    const val STEP = 0.1

    /** How far each arm tries the weight from its multiplier (±20 %). A chosen value, not measured. */
    const val PROBE = 0.2

    /** Plays each arm (UP / DOWN) needs in the window before the weight may move. A chosen value, not measured. */
    const val MIN_SAMPLES = 40

    /** The two-proportion z-score a difference between the arms needs to move a weight (about 95 % two-sided). Not measured. */
    const val Z_MIN = 2.0

    enum class Weight(val lift: QueueHitStats.Lift) {
        HOUR(QueueHitStats.Lift.HOUR),
        CHAIN(QueueHitStats.Lift.CHAIN),
        ROUTE(QueueHitStats.Lift.ROUTE),
        OUTCOME(QueueHitStats.Lift.OUTCOME),
    }

    data class Multipliers(val hour: Double = 1.0, val chain: Double = 1.0, val route: Double = 1.0, val outcome: Double = 1.0) {
        fun of(w: Weight): Double = when (w) {
            Weight.HOUR -> hour
            Weight.CHAIN -> chain
            Weight.ROUTE -> route
            Weight.OUTCOME -> outcome
        }

        fun with(w: Weight, v: Double): Multipliers = when (w) {
            Weight.HOUR -> copy(hour = v)
            Weight.CHAIN -> copy(chain = v)
            Weight.ROUTE -> copy(route = v)
            Weight.OUTCOME -> copy(outcome = v)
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

    /** Pure: the two-proportion z-score of [up]'s hit rate against [down]'s (pooled); 0 when either is empty or all rates agree. */
    fun zScore(up: QueueHitStats.Tally, down: QueueHitStats.Tally): Double {
        if (up.total == 0 || down.total == 0) return 0.0
        val pooled = (up.hits + down.hits).toDouble() / (up.total + down.total)
        val se = sqrt(pooled * (1 - pooled) * (1.0 / up.total + 1.0 / down.total))
        if (se <= 0.0) return 0.0
        return (up.hits.toDouble() / up.total - down.hits.toDouble() / down.total) / se
    }

    /** Pure: [current] after one weekly check, from every play under the UP arm and under the DOWN arm. */
    fun step(current: Double, up: QueueHitStats.Tally, down: QueueHitStats.Tally): Double {
        if (up.total < MIN_SAMPLES || down.total < MIN_SAMPLES) return clamp(current)
        val z = zScore(up, down)
        return when {
            z >= Z_MIN -> clamp(current + STEP)
            z <= -Z_MIN -> clamp(current - STEP)
            else -> clamp(current)
        }
    }

    /** Pure: [w]'s new multiplier from [window]'s arms (weeks without arms add nothing). */
    fun stepped(current: Multipliers, w: Weight, window: QueueHitStats.Week): Double = step(
        current.of(w),
        window.arms[QueueHitStats.armKey(w.lift, up = true)] ?: QueueHitStats.Tally(),
        window.arms[QueueHitStats.armKey(w.lift, up = false)] ?: QueueHitStats.Tally(),
    )

    /** Pure: the complete weeks before [today]'s that come after the week [since] (null = all of them), summed. */
    fun window(weeks: Map<String, QueueHitStats.Week>, today: LocalDate, since: String?): QueueHitStats.Week =
        weeks.entries.fold(QueueHitStats.Week()) { acc, (k, w) ->
            val ago = QueueHitStats.weeksAgo(k, today) ?: return@fold acc
            if (ago >= 1 && (since == null || k > since)) acc + w else acc
        }

    /**
     * Pure: one weekly check. Each weight reads the weeks after its own `since`; a weight that moves gets `since` = last week (the
     * evidence it moved on is used up). Returns the new multipliers and the new `since` of the weights that moved.
     */
    fun weekly(
        current: Multipliers,
        weeks: Map<String, QueueHitStats.Week>,
        today: LocalDate,
        since: Map<Weight, String?>,
    ): Pair<Multipliers, Map<Weight, String>> {
        var m = current
        val moved = HashMap<Weight, String>()
        val lastWeek = QueueHitStats.weekKey(today.minusWeeks(1))
        for (w in Weight.entries) {
            val next = stepped(current, w, window(weeks, today, since[w]))
            if (next != current.of(w)) moved[w] = lastWeek
            m = m.with(w, next)
        }
        return m to moved
    }

    private const val KEY_WEEK = "adjusted_week"
    private const val SINCE = "since."

    private val lock = Any()

    /** The profile's store name and week [cache] holds; cleared by [reset]. */
    @Volatile
    private var cache: Pair<String, Multipliers>? = null

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(
        iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE,
    )

    private fun read(p: android.content.SharedPreferences): Multipliers =
        Weight.entries.fold(FACTORY) { acc, w -> acc.with(w, clamp(p.getString(w.name, null)?.toDoubleOrNull() ?: 1.0)) }

    /**
     * The multipliers to use now. Off the main thread. The first call of a new ISO week runs [weekly] once and saves the result;
     * every other call is a memory read.
     */
    fun current(context: Context, today: LocalDate = LocalDate.now()): Multipliers {
        val week = QueueHitStats.weekKey(today)
        val cacheKey = iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS) + "|" + week
        cache?.takeIf { it.first == cacheKey }?.let { return it.second }
        synchronized(lock) {
            cache?.takeIf { it.first == cacheKey }?.let { return it.second }
            val p = prefs(context)
            var m = read(p)
            if (p.getString(KEY_WEEK, null) != week) {
                val since = Weight.entries.associateWith { p.getString(SINCE + it.name, null) }
                val (next, moved) = weekly(m, QueueHitStats.weeks(context), today, since)
                m = next
                val editor = p.edit().putString(KEY_WEEK, week)
                Weight.entries.forEach { editor.putString(it.name, m.of(it).toString()) }
                moved.forEach { (w, k) -> editor.putString(SINCE + w.name, k) }
                editor.apply()
                // Multipliers and counts only (AGENTS.md rule 4).
                Timber.tag("QueueTuning").i(
                    "QUEUE tuning week=%s moved=%d hour=%.1f chain=%.1f route=%.1f outcome=%.1f",
                    week, moved.size, m.hour, m.chain, m.route, m.outcome,
                )
            }
            cache = cacheKey to m
            return m
        }
    }

    /**
     * «Volver a los valores de fábrica»: every multiplier back to 1, and every weight only reads weeks after this one (nothing gathered
     * before the reset counts); the next check waits for next week. Off the main thread.
     */
    fun reset(context: Context, today: LocalDate = LocalDate.now()) {
        val week = QueueHitStats.weekKey(today)
        synchronized(lock) {
            val editor = prefs(context).edit().clear().putString(KEY_WEEK, week)
            Weight.entries.forEach { editor.putString(SINCE + it.name, week) }
            editor.apply()
            cache = null
        }
    }
}
