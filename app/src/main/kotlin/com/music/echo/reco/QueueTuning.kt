package iad1tya.echo.music.reco

import android.content.Context
import java.time.LocalDate
import timber.log.Timber

/**
 * Row 1689 (owner 2026-12-18, «Que esos números se ajusten solos a ti: si los saltos bajan cuando la hora pesa más, que pese más, y
 * si no, menos. Cada persona acabaría con su propio ajuste»; asked how far: «Hasta la mitad o el doble»): per user, how much each lift
 * of the infinite queue weighs, learned from [QueueHitStats] (row 1688).
 *
 * Four weights ([Weight]): the hour (`TimeOfDayTaste.QUEUE_RANKS`), the chain (`SongChainMemory.SONG_RANKS` / `ARTIST_RANKS`), the
 * kind of output (`RouteTaste.QUEUE_RANKS`) and how the queue's own picks fared (`QueueOutcomes.OUTCOME_RANKS`). Each is the factory
 * value times a multiplier in [[MIN], [MAX]], 1 out of the box. At most once per ISO week ([current], read lazily by the first batch
 * of a new week), each multiplier moves one [STEP] at most: over the [WINDOW_WEEKS] complete weeks before this one, the songs that had
 * that lift against the songs that did not, each side with at least [MIN_SAMPLES] plays; heard to the end more often by at least
 * [MARGIN] → one step up, less often by [MARGIN] → one step down, otherwise it stays. Everything still sits under the pull's cap
 * (`TailRerank.PULL_CAP`) where the queue reads it. «Volver a los valores de fábrica» in «Mi gusto» puts every multiplier back to 1
 * ([reset]). Always on, no switch (owner). Guest mode keeps its own store; the log carries the multipliers and a count only.
 */
object QueueTuning {
    const val PREFS = "queue_tuning"

    /** The owner's bounds: half and double the factory value. */
    const val MIN = 0.5
    const val MAX = 2.0

    /** One step a week at most (a tenth of the factory value): 10 weeks to reach double, 5 to reach half. A chosen value. */
    const val STEP = 0.1

    /** Plays each side (with the lift / without it) needs in the window before the weight moves. A chosen value. */
    const val MIN_SAMPLES = 20

    /** The complete weeks before this one that are compared. A chosen value. */
    const val WINDOW_WEEKS = 4

    /** The smallest difference in the share heard to the end that moves a weight (5 points). A chosen value. */
    const val MARGIN = 0.05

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

    /** Pure: [current] after one week, from the plays [with] the lift and [without] it. */
    fun step(current: Double, with: QueueHitStats.Tally, without: QueueHitStats.Tally): Double {
        if (with.total < MIN_SAMPLES || without.total < MIN_SAMPLES) return clamp(current)
        val diff = with.hits.toDouble() / with.total - without.hits.toDouble() / without.total
        return when {
            diff >= MARGIN -> clamp(current + STEP)
            diff <= -MARGIN -> clamp(current - STEP)
            else -> clamp(current)
        }
    }

    /** Pure: every weight after one week, from [window] (the weeks compared, summed). */
    fun adjusted(current: Multipliers, window: QueueHitStats.Week): Multipliers =
        Weight.entries.fold(current) { acc, w ->
            val with = window.lifts[w.lift] ?: QueueHitStats.Tally()
            val without = QueueHitStats.Tally(
                (window.all.hits - with.hits).coerceAtLeast(0), (window.all.skips - with.skips).coerceAtLeast(0),
            )
            acc.with(w, step(acc.of(w), with, without))
        }

    /** Pure: the [WINDOW_WEEKS] complete weeks before [today]'s, summed. */
    fun window(weeks: Map<String, QueueHitStats.Week>, today: LocalDate): QueueHitStats.Week =
        weeks.entries.fold(QueueHitStats.Week()) { acc, (k, w) ->
            val ago = QueueHitStats.weeksAgo(k, today) ?: return@fold acc
            if (ago in 1..WINDOW_WEEKS) acc + w else acc
        }

    private const val KEY_WEEK = "adjusted_week"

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
     * The multipliers to use now. Off the main thread. The first call of a new ISO week adjusts them once ([adjusted]) and saves them;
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
                val window = window(QueueHitStats.weeks(context), today)
                m = adjusted(m, window)
                val editor = p.edit().putString(KEY_WEEK, week)
                Weight.entries.forEach { editor.putString(it.name, m.of(it).toString()) }
                editor.apply()
                // Multipliers and a count only (AGENTS.md rule 4).
                Timber.tag("QueueTuning").i(
                    "QUEUE tuning week=%s plays=%d hour=%.1f chain=%.1f route=%.1f outcome=%.1f",
                    week, window.all.total, m.hour, m.chain, m.route, m.outcome,
                )
            }
            cache = cacheKey to m
            return m
        }
    }

    /** «Volver a los valores de fábrica»: every multiplier back to 1; the next adjustment waits for next week. Off the main thread. */
    fun reset(context: Context, today: LocalDate = LocalDate.now()) {
        synchronized(lock) {
            prefs(context).edit().clear().putString(KEY_WEEK, QueueHitStats.weekKey(today)).apply()
            cache = null
        }
    }
}
