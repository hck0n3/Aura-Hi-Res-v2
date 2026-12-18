package iad1tya.echo.music.reco

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Row 1678 (owner 2026-12-18, «Inicio que no se repite: lo que te muestra muchas veces y nunca tocas va bajando»): what Inicio
 * showed and the user never touched.
 *
 * An item counts as shown once per visit to Inicio ([newVisit]) when at least half of it is on screen once nothing scrolls ([shown],
 * [mostlyVisible]; fresh review: not every item of a composed shelf), and as touched when
 * it is played or opened from Inicio ([tapped]), which forgets its count. Shown at least [SINK_SHOWS] times on at least [SINK_DAYS]
 * different days and never touched, it goes to the end of its shelf ([sinkLast]); it is never removed. At most [CAP] items (the ones
 * shown longest ago leave first), in the app's private preferences (the guest keeps his own, [iad1tya.echo.music.utils.GuestProfile]),
 * written at most once every [WRITE_DELAY_MS], off the main thread. Ids only; nothing here is logged.
 */
object HomeImpressions {
    const val PREFS = "home_impressions"

    /** Owner's rule: shown this many times… */
    const val SINK_SHOWS = 5

    /** …on at least this many different days, and never touched. */
    const val SINK_DAYS = 3

    /** Items kept at most. */
    const val CAP = 1000

    /** A change is written this long after the last one (one write for a whole visit to Inicio). */
    const val WRITE_DELAY_MS = 5_000L

    /** [shows]: visits that showed it; [days]: different days among them; [lastDay]: the last one (epoch day). */
    data class Entry(val shows: Int, val days: Int, val lastDay: Long)

    /** Pure: [entries] after one more showing of each of [ids] on [day]. */
    fun withShown(entries: Map<String, Entry>, ids: Collection<String>, day: Long, cap: Int = CAP): Map<String, Entry> {
        if (ids.isEmpty()) return entries
        val next = HashMap(entries)
        for (id in ids) {
            if (id.isBlank()) continue
            val e = next[id]
            next[id] = if (e == null) Entry(1, 1, day) else Entry(e.shows + 1, if (e.lastDay == day) e.days else e.days + 1, day)
        }
        return capped(next, cap)
    }

    /** Pure: at most [cap] entries, the ones shown longest ago dropped first. */
    fun capped(entries: Map<String, Entry>, cap: Int = CAP): Map<String, Entry> {
        if (entries.size <= cap) return entries
        val drop = entries.entries.sortedBy { it.value.lastDay }.take(entries.size - cap).map { it.key }.toHashSet()
        return entries.filterKeys { it !in drop }
    }

    /** Pure: a touch forgets the item's count. */
    fun withTap(entries: Map<String, Entry>, id: String): Map<String, Entry> = if (id in entries) entries - id else entries

    fun sinks(e: Entry): Boolean = e.shows >= SINK_SHOWS && e.days >= SINK_DAYS

    /** Pure: the ids that go to the end of their shelf. */
    fun sunk(entries: Map<String, Entry>): Set<String> = entries.filterValues(::sinks).keys

    /** Pure: [items] with the [sunk] ones moved to the end, each group in its own order; the same list when none is sunk. */
    fun <T> sinkLast(items: List<T>, sunk: Set<String>, id: (T) -> String): List<T> {
        if (sunk.isEmpty() || items.none { id(it) in sunk }) return items
        val (down, up) = items.partition { id(it) in sunk }
        return up + down
    }

    /**
     * Pure (fresh review): at least half of an item ([offset], [size] along its shelf) lies inside the shelf's viewport [[start], [end]).
     * Only such items count as shown: a shelf's later cards or pages, off screen, never do.
     */
    fun mostlyVisible(offset: Int, size: Int, start: Int, end: Int): Boolean {
        if (size <= 0) return false
        return (minOf(offset + size, end) - maxOf(offset, start)) * 2 >= size
    }

    /**
     * Pure (fresh review 2): of [count] items laid [columns] a row in a block whose rows share its [height] evenly from [top] (window
     * pixels), the indexes of the rows at least half inside [[visibleTop], [visibleBottom]) (the block's part on screen).
     */
    fun visibleRowIndexes(count: Int, columns: Int, top: Float, height: Float, visibleTop: Float, visibleBottom: Float): List<Int> {
        if (count <= 0 || columns <= 0 || height <= 0f || visibleBottom <= visibleTop) return emptyList()
        val rows = (count + columns - 1) / columns
        val band = height / rows
        val out = ArrayList<Int>()
        for (r in 0 until rows) {
            val start = top + r * band
            if ((minOf(start + band, visibleBottom) - maxOf(start, visibleTop)) * 2 >= band) {
                for (i in r * columns until minOf(count, (r + 1) * columns)) out += i
            }
        }
        return out
    }

    /** Pure (fresh review): the ids of [ids] (one per row, in order) on the visible [pages] of [pageSize] rows each. */
    fun pageIds(ids: List<String>, pages: Collection<Int>, pageSize: Int): List<String> = pages.flatMap { page ->
        ids.subList((page * pageSize).coerceIn(0, ids.size), ((page + 1) * pageSize).coerceIn(0, ids.size))
    }

    /** Pure (fresh review): what to count now: [seen] on screen, held by a shelf Inicio counts ([countable]), not [counted] yet. */
    fun toCount(countable: Set<String>, seen: Set<String>, counted: Set<String>): List<String> =
        seen.filter { it in countable && it !in counted }

    fun encode(e: Entry): String = "${e.shows},${e.days},${e.lastDay}"

    fun decode(value: String?): Entry? {
        val p = value?.split(',') ?: return null
        if (p.size != 3) return null
        val shows = p[0].toIntOrNull() ?: return null
        val days = p[1].toIntOrNull() ?: return null
        val lastDay = p[2].toLongOrNull() ?: return null
        if (shows < 0 || days < 0) return null
        return Entry(shows, days, lastDay)
    }

    // ── The store ────────────────────────────────────────────────────────────────────────────────

    private val lock = Any()
    private var cache: Map<String, Entry>? = null
    private val countedThisVisit = HashSet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var writeJob: Job? = null

    /** Inicio came on screen again: each item may count once more. */
    fun newVisit() {
        synchronized(lock) { countedThisVisit.clear() }
    }

    /** The items of a shelf Inicio just composed. Off the main thread; ids already counted in this visit are skipped. */
    fun shown(context: Context, ids: List<String>) {
        if (ids.isEmpty()) return
        val app = context.applicationContext
        scope.launch {
            synchronized(lock) {
                val fresh = ids.filter { it.isNotBlank() && countedThisVisit.add(it) }
                if (fresh.isNotEmpty()) {
                    cache = withShown(loaded(app), fresh, LocalDate.now().toEpochDay())
                    scheduleWrite(app)
                }
            }
        }
    }

    /** An item played or opened from Inicio. Off the main thread. */
    fun tapped(context: Context, id: String?) {
        if (id.isNullOrBlank()) return
        val app = context.applicationContext
        scope.launch {
            synchronized(lock) {
                val before = loaded(app)
                val after = withTap(before, id)
                if (after !== before) {
                    cache = after
                    scheduleWrite(app)
                }
            }
        }
    }

    /** The ids that go last now. Reads the store once per process; call off the main thread. */
    fun sunkNow(context: Context): Set<String> =
        synchronized(lock) { sunk(loaded(context.applicationContext)) }.also { lastSunk = it }

    /** Fresh review: the last [sunkNow], kept for the process, so Inicio's first frame on a return already orders by it. */
    @Volatile
    var lastSunk: Set<String> = emptySet()
        private set

    private fun prefs(context: Context) = context.getSharedPreferences(
        iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE,
    )

    private fun loaded(context: Context): Map<String, Entry> = cache ?: run {
        val read = runCatching {
            prefs(context).all.mapNotNull { (k, v) -> decode(v as? String)?.let { k to it } }.toMap()
        }.getOrDefault(emptyMap())
        capped(read).also { cache = it }
    }

    private fun scheduleWrite(context: Context) {
        writeJob?.cancel()
        writeJob = scope.launch {
            delay(WRITE_DELAY_MS)
            val snapshot = synchronized(lock) { cache } ?: return@launch
            runCatching {
                val editor = prefs(context).edit().clear()
                snapshot.forEach { (k, v) -> editor.putString(k, encode(v)) }
                editor.apply()
            }
        }
    }
}
