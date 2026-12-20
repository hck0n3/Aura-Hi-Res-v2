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
 * measure) and under the reason «¿Por qué suena esta?» showed (row 1681). This store is for «Mi gusto» only: the self-tuning of row
 * 1689 keeps its own per-batch evidence ([QueueTuning]); older weeks that still hold per-arm entries (`a.…`) are read without them.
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

    /** What lifted (or moved) a song in the batch that brought it. SOUND (row 1691) last: stored weeks keep their names. */
    enum class Lift { HOUR, CHAIN, ROUTE, OUTCOME, ENERGY, TASTE, GENRE, SOUND }

    fun bit(lift: Lift): Int = 1 shl lift.ordinal

    fun has(flags: Int, lift: Lift): Boolean = flags and bit(lift) != 0

    /**
     * Row 1703: where the song came from, not what lifted it: Aura proposed it (not the radio). A bit of its own, far above every
     * [Lift], so the lifts' list and their stored names stay as they were.
     */
    const val AURA_BIT = 1 shl 30

    fun hasAura(flags: Int): Boolean = flags and AURA_BIT != 0

    /** Pure: the flags of one song from the terms `orderedByTaste` gave it. */
    fun flags(
        hour: Boolean, chain: Boolean, route: Boolean, outcome: Boolean, taste: Boolean, genre: Boolean, sound: Boolean = false,
        aura: Boolean = false,
    ): Int {
        var f = 0
        if (hour) f = f or bit(Lift.HOUR)
        if (chain) f = f or bit(Lift.CHAIN)
        if (route) f = f or bit(Lift.ROUTE)
        if (outcome) f = f or bit(Lift.OUTCOME)
        if (taste) f = f or bit(Lift.TASTE)
        if (genre) f = f or bit(Lift.GENRE)
        if (sound) f = f or bit(Lift.SOUND)
        if (aura) f = f or AURA_BIT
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
        /** Row 1703: the plays of the songs Aura proposed. */
        val aura: Tally = Tally(),
    ) {
        operator fun plus(o: Week) = Week(
            all + o.all,
            (lifts.keys + o.lifts.keys).associateWith { (lifts[it] ?: Tally()) + (o.lifts[it] ?: Tally()) },
            (reasons.keys + o.reasons.keys).associateWith { (reasons[it] ?: Tally()) + (o.reasons[it] ?: Tally()) },
            aura + o.aura,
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
        return Week(base.all.plus(hit), lifts, reasons, if (hasAura(flags)) base.aura.plus(hit) else base.aura)
    }

    private const val ALL = "all"
    private const val LIFT = "l."
    private const val REASON = "r."
    private const val AURA = "aura"

    fun encode(w: Week): String = buildList {
        add("$ALL=${w.all.hits},${w.all.skips}")
        for ((l, t) in w.lifts.toSortedMap()) add("$LIFT${l.name}=${t.hits},${t.skips}")
        for ((r, t) in w.reasons.toSortedMap()) add("$REASON$r=${t.hits},${t.skips}")
        if (w.aura.total > 0) add("$AURA=${w.aura.hits},${w.aura.skips}")
    }.joinToString(";")

    fun decode(value: String?): Week? {
        if (value.isNullOrEmpty()) return null
        var all: Tally? = null
        val lifts = HashMap<Lift, Tally>()
        val reasons = HashMap<String, Tally>()
        var aura = Tally()
        for (part in value.split(';')) {
            val name = part.substringBefore('=', "")
            val nums = part.substringAfter('=', "").split(',')
            if (name.isEmpty() || nums.size != 2) continue
            val t = Tally(nums[0].toIntOrNull()?.coerceAtLeast(0) ?: continue, nums[1].toIntOrNull()?.coerceAtLeast(0) ?: continue)
            when {
                name == ALL -> all = t
                name == AURA -> aura = t
                name.startsWith(LIFT) -> Lift.entries.firstOrNull { it.name == name.removePrefix(LIFT) }?.let { lifts[it] = t }
                name.startsWith(REASON) -> reasons[name.removePrefix(REASON)] = t
            }
        }
        return Week(all ?: return null, lifts, reasons, aura)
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

    /**
     * One week of «Mi gusto». Row 1703 (owner 2026-12-20, «Medir Aura vs YouTube»): [auraHits] / [auraTotal] are the songs Aura
     * proposed; the rest of the week's songs came from YouTube's radio.
     */
    data class Row(val weeksAgo: Int, val hits: Int, val total: Int, val auraHits: Int = 0, val auraTotal: Int = 0) {
        val percent: Int get() = pct(hits, total)
        val auraPercent: Int get() = pct(auraHits, auraTotal)
        val youTubeHits: Int get() = (hits - auraHits).coerceAtLeast(0)
        val youTubeTotal: Int get() = (total - auraTotal).coerceAtLeast(0)
        val youTubePercent: Int get() = pct(youTubeHits, youTubeTotal)

        private fun pct(h: Int, t: Int): Int = if (t <= 0) 0 else Math.round(h * 100.0 / t).toInt()
    }

    /** Pure: «Mi gusto»'s list, newest first: the last [max] weeks with at least one play, this week included. */
    fun rows(weeks: Map<String, Week>, today: LocalDate, max: Int = WEEKS_SHOWN): List<Row> =
        weeks.mapNotNull { (k, w) ->
            val ago = weeksAgo(k, today) ?: return@mapNotNull null
            if (ago < 0 || w.all.total <= 0) null else Row(ago, w.all.hits, w.all.total, w.aura.hits, w.aura.total)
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
