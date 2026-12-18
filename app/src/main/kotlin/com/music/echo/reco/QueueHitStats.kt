package iad1tya.echo.music.reco

import android.content.Context
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.util.Locale

/**
 * Row 1688 (owner 2026-12-18, «Medir si acierta: un contador privado en el teléfono con cuántas canciones de la cola oyes enteras y
 * cuántas saltas, semana a semana»): per ISO week, the songs the infinite queue or its style gate added (never one he chose) that
 * he listened to ([hit]: heard to its end or for `SongChainMemory.MIN_HEARD_MS`, the rule Aura already uses for «heard») or skipped
 * early ([skip]: within those same 30 s, the queue's quick-skip rule). For «Mi gusto», each play also counts under every [Lift] the
 * queue gave the song a positive term for when it ordered it (the shared pull's cap may have cut that term; an indication, not a
 * measure) and under the reason «¿Por qué suena esta?» showed (row 1681). Row 1689 (second fresh review): a play from a batch that
 * drew arms ([PROBED_BIT]) counts, whatever its lifts, under the arm its batch drew for EACH of the four tuned weights ([TUNED]: a
 * weight tried a little higher, UP, or a little lower, DOWN; [withArms]), so [QueueTuning] compares the whole queue's hit rate under
 * each arm. Older weeks without arms are shown, never tuned on.
 *
 * Counts only: no song, artist or id is stored or logged. At most [WEEKS_KEPT] weeks. Written once per song change at most, off the
 * main thread; history paused, casting, a Listen Together guest and the app's own moves count nothing (the caller's `allowed`).
 * Guest mode keeps its own store ([iad1tya.echo.music.utils.GuestProfile.prefsName]).
 */
object QueueHitStats {
    const val PREFS = "queue_hit_stats"

    /** About half a year of weeks. */
    const val WEEKS_KEPT = 26

    /** Weeks «Mi gusto» lists. */
    const val WEEKS_SHOWN = 8

    /** What lifted (or moved) a song in the batch that brought it. */
    enum class Lift { HOUR, CHAIN, ROUTE, OUTCOME, ENERGY, TASTE, GENRE }

    fun bit(lift: Lift): Int = 1 shl lift.ordinal

    fun has(flags: Int, lift: Lift): Boolean = flags and bit(lift) != 0

    /** Row 1689: the lifts [QueueTuning] tunes, each tried UP or DOWN per batch. */
    val TUNED: List<Lift> = listOf(Lift.HOUR, Lift.CHAIN, Lift.ROUTE, Lift.OUTCOME)

    /** Set on a song whose batch drew arms; without it the arm bits mean nothing (and nothing is counted per arm). */
    const val PROBED_BIT = 1 shl 15

    fun armBit(lift: Lift): Int = 1 shl (8 + lift.ordinal)

    /** Pure: [flags] of a song whose batch drew arms, with the UP arm marked for each tuned weight in [up] (DOWN otherwise). */
    fun withArms(flags: Int, up: Set<Lift>): Int {
        var f = flags or PROBED_BIT
        for (l in up) if (l in TUNED) f = f or armBit(l)
        return f
    }

    fun armKey(lift: Lift, up: Boolean): String = lift.name + if (up) ".UP" else ".DOWN"

    /** Pure: the flags of one song from the terms `orderedByTaste` gave it. */
    fun flags(hour: Boolean, chain: Boolean, route: Boolean, outcome: Boolean, taste: Boolean, genre: Boolean): Int {
        var f = 0
        if (hour) f = f or bit(Lift.HOUR)
        if (chain) f = f or bit(Lift.CHAIN)
        if (route) f = f or bit(Lift.ROUTE)
        if (outcome) f = f or bit(Lift.OUTCOME)
        if (taste) f = f or bit(Lift.TASTE)
        if (genre) f = f or bit(Lift.GENRE)
        return f
    }

    data class Tally(val hits: Int = 0, val skips: Int = 0) {
        val total: Int get() = hits + skips

        fun plus(hit: Boolean) = if (hit) copy(hits = hits + 1) else copy(skips = skips + 1)

        operator fun plus(o: Tally) = Tally(hits + o.hits, skips + o.skips)
    }

    data class Week(
        val all: Tally = Tally(),
        val lifts: Map<Lift, Tally> = emptyMap(),
        val reasons: Map<String, Tally> = emptyMap(),
        /** Row 1689: per [armKey] (a tuned weight and the arm its batch drew), every play of a batch that drew arms. */
        val arms: Map<String, Tally> = emptyMap(),
    ) {
        operator fun plus(o: Week) = Week(
            all + o.all,
            (lifts.keys + o.lifts.keys).associateWith { (lifts[it] ?: Tally()) + (o.lifts[it] ?: Tally()) },
            (reasons.keys + o.reasons.keys).associateWith { (reasons[it] ?: Tally()) + (o.reasons[it] ?: Tally()) },
            (arms.keys + o.arms.keys).associateWith { (arms[it] ?: Tally()) + (o.arms[it] ?: Tally()) },
        )
    }

    /** Pure: [w] after one more play, [hit] or skipped, of a song with [flags] and [reason] (a `QueueReason.Kind` name, or null). */
    fun withPlay(w: Week?, hit: Boolean, flags: Int, reason: String?): Week {
        val base = w ?: Week()
        val lifts = HashMap(base.lifts)
        for (l in Lift.entries) if (has(flags, l)) lifts[l] = (lifts[l] ?: Tally()).plus(hit)
        val reasons = HashMap(base.reasons)
        val r = reason?.takeIf { it.isNotBlank() && it.all { c -> c.isLetterOrDigit() || c == '_' } }
        if (r != null) reasons[r] = (reasons[r] ?: Tally()).plus(hit)
        val arms = HashMap(base.arms)
        if (flags and PROBED_BIT != 0) {
            for (l in TUNED) {
                val k = armKey(l, flags and armBit(l) != 0)
                arms[k] = (arms[k] ?: Tally()).plus(hit)
            }
        }
        return Week(base.all.plus(hit), lifts, reasons, arms)
    }

    private const val ALL = "all"
    private const val LIFT = "l."
    private const val REASON = "r."
    private const val ARM = "a."

    fun encode(w: Week): String = buildList {
        add("$ALL=${w.all.hits},${w.all.skips}")
        for ((l, t) in w.lifts.toSortedMap()) add("$LIFT${l.name}=${t.hits},${t.skips}")
        for ((r, t) in w.reasons.toSortedMap()) add("$REASON$r=${t.hits},${t.skips}")
        for ((a, t) in w.arms.toSortedMap()) add("$ARM$a=${t.hits},${t.skips}")
    }.joinToString(";")

    fun decode(value: String?): Week? {
        if (value.isNullOrEmpty()) return null
        var all: Tally? = null
        val lifts = HashMap<Lift, Tally>()
        val reasons = HashMap<String, Tally>()
        val arms = HashMap<String, Tally>()
        for (part in value.split(';')) {
            val name = part.substringBefore('=', "")
            val nums = part.substringAfter('=', "").split(',')
            if (name.isEmpty() || nums.size != 2) continue
            val t = Tally(nums[0].toIntOrNull()?.coerceAtLeast(0) ?: continue, nums[1].toIntOrNull()?.coerceAtLeast(0) ?: continue)
            when {
                name == ALL -> all = t
                name.startsWith(LIFT) -> Lift.entries.firstOrNull { it.name == name.removePrefix(LIFT) }?.let { lifts[it] = t }
                name.startsWith(REASON) -> reasons[name.removePrefix(REASON)] = t
                name.startsWith(ARM) -> arms[name.removePrefix(ARM)] = t
            }
        }
        return Week(all ?: return null, lifts, reasons, arms)
    }

    /** Pure: the ISO week of [date], as «2026-W51» (sorts in time order). */
    fun weekKey(date: LocalDate): String = String.format(
        Locale.ROOT, "%04d-W%02d", date.get(IsoFields.WEEK_BASED_YEAR), date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR),
    )

    private val KEY = Regex("""(\d{4})-W(\d{2})""")

    /** Pure: the Monday of the week [key] names, or null when it is not a week key. */
    fun mondayOf(key: String): LocalDate? {
        val m = KEY.matchEntire(key) ?: return null
        return runCatching {
            LocalDate.of(m.groupValues[1].toInt(), 1, 4)
                .with(IsoFields.WEEK_OF_WEEK_BASED_YEAR, m.groupValues[2].toLong())
                .with(DayOfWeek.MONDAY)
        }.getOrNull()
    }

    /** Pure: how many weeks before [today]'s week the week [key] is (0 = this week), or null. */
    fun weeksAgo(key: String, today: LocalDate): Int? {
        val monday = mondayOf(key) ?: return null
        return ChronoUnit.WEEKS.between(monday, today.with(DayOfWeek.MONDAY)).toInt()
    }

    /** Pure: the week keys to drop so that the newest [keep] stay (anything that is not a week key goes too). */
    fun evicted(keys: Collection<String>, keep: Int = WEEKS_KEPT): Set<String> {
        val weeks = keys.filter { KEY.matches(it) }.sortedDescending()
        return (keys.filterNot { KEY.matches(it) } + weeks.drop(keep)).toSet()
    }

    data class Row(val weeksAgo: Int, val hits: Int, val total: Int) {
        val percent: Int get() = if (total <= 0) 0 else Math.round(hits * 100.0 / total).toInt()
    }

    /** Pure: «Mi gusto»'s list, newest first: the last [max] weeks with at least one play, this week included. */
    fun rows(weeks: Map<String, Week>, today: LocalDate, max: Int = WEEKS_SHOWN): List<Row> =
        weeks.mapNotNull { (k, w) ->
            val ago = weeksAgo(k, today) ?: return@mapNotNull null
            if (ago < 0 || w.all.total <= 0) null else Row(ago, w.all.hits, w.all.total)
        }.sortedBy { it.weeksAgo }.take(max)

    private val lock = Any()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(
        iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE,
    )

    /** One play of a queue song. Off the main thread; one small write per song change at most. */
    fun record(context: Context, hit: Boolean, flags: Int, reason: String?, today: LocalDate = LocalDate.now()) {
        val key = weekKey(today)
        synchronized(lock) {
            val p = prefs(context)
            val editor = p.edit().putString(key, encode(withPlay(decode(p.getString(key, null)), hit, flags, reason)))
            evicted(p.all.keys + key).forEach { if (it != key) editor.remove(it) }
            editor.apply()
        }
    }

    /** Every week kept, by key. Off the main thread: one store read. */
    fun weeks(context: Context): Map<String, Week> =
        prefs(context).all.mapNotNull { (k, v) -> decode(v as? String)?.let { k to it } }.toMap()
}
