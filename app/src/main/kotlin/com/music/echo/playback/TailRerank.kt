package iad1tya.echo.music.playback

/**
 * Registry row 1218 (owner 2026-12-14, «la sensibilidad explícita de Apple Music ante tus favoritos y bloqueos para refinar
 * la cola al instante»): when the user likes or unlikes a song, marks «No me gusta» / «Menos de esto» or blocks an artist,
 * the songs the SMART QUEUE already put after the playing one are re-ordered at once, instead of only the next batch.
 *
 * Pure, no Android types: the service reads the queue and the taste signals, this decides the new order.
 *
 *  · Only the smart queue's own songs move, and only among the places smart-queue songs already hold: what the user queued
 *    by hand, the playing song and what already played keep their exact places.
 *  · A song moves by how much ITS ranking terms changed ([Slot.shift], same units as the `orderedByTaste` key: lower =
 *    earlier); a song whose terms did not change keeps its order relative to the others (stable), so a tap never reshuffles.
 *  · A [Slot.drop] song (hard «No me gusta» song or artist) leaves the queue; «Menos de esto» is a shift, never a drop
 *    (rows 721/803).
 */
internal object TailRerank {

    /** The `orderedByTaste` pull: taste nudges, co-relation to liked songs, capped so a favourite cannot scramble a page. */
    const val TASTE_WEIGHT = 5.5
    const val CO_REL_WEIGHT = 2.5
    const val PULL_CAP = 10.0

    /**
     * Owner 2026-12-20 («Aura decide sobre todo»): in the infinite queue's own batches one place of YouTube's rank weighs this much
     * against Aura's terms — a 25-song page spans 6 places, under [PULL_CAP], so YouTube's order only breaks ties.
     */
    const val YT_RANK_WEIGHT = 0.25

    /** «Menos de esto» (row 721): about six places later, never removed. */
    const val SOFT_DEMOTION = 6.0

    fun pull(taste: Double, coRel: Int): Double = (taste * TASTE_WEIGHT + coRel * CO_REL_WEIGHT).coerceAtMost(PULL_CAP)

    /**
     * How much a song's pull changed between the taste the queue was ordered with and the new one (positive = it should come
     * earlier). Zero when either taste is unknown: nothing to compare. The co-relation counts are capped at 3 as in
     * `orderedByTaste`. A marked artist scores `TasteProfile.AVOID` (−1 000 000); here it counts as −[PULL_CAP], below any real song's
     * pull, so a block by NAME sinks it without throwing the rest of the order away (a block by id drops it).
     */
    fun pullDelta(oldTaste: Double?, newTaste: Double?, oldCoRel: Int, newCoRel: Int): Double {
        if (oldTaste == null || newTaste == null) return 0.0
        fun bounded(taste: Double, coRel: Int) = pull(taste, coRel.coerceAtMost(3)).coerceAtLeast(-PULL_CAP)
        return bounded(newTaste, newCoRel) - bounded(oldTaste, oldCoRel)
    }

    /**
     * One song after the playing one, in play order.
     * @param index its index in the queue (timeline).
     * @param smart the smart queue appended it (only these move or leave).
     * @param fixed keeps its place even if smart (the next song). Keeping it is not enough to keep its crossfade preload: any
     *   queue change makes the service rebuild that preload, so the service holds the whole re-rank back while one is loaded.
     * @param drop leaves the queue (only honoured for a smart song).
     * @param shift change of its ranking key since the queue was ordered (negative = earlier).
     */
    class Slot(val index: Int, val smart: Boolean, val fixed: Boolean, val drop: Boolean, val shift: Double)

    /** [target]: the queue's indices in their new order (as `OfflineQueuePlan.splices` reads it). */
    class Plan(val target: IntArray, val reordered: Int, val dropped: Int)

    /**
     * The new queue for a queue of [size] songs whose songs after the playing one are [upcoming] (play order). With
     * [reorder] false (shuffle: the timeline is not the play order) only drops are planned. Null when nothing changes.
     */
    fun plan(size: Int, upcoming: List<Slot>, reorder: Boolean): Plan? {
        val dropped = upcoming.filter { it.smart && it.drop && it.index in 0 until size }.mapTo(HashSet()) { it.index }
        val movable = if (reorder) upcoming.filter { it.smart && !it.fixed && it.index !in dropped && it.index in 0 until size } else emptyList()
        // The places smart songs hold, in queue order, and who fills them now: rank among them + shift, ties keep their order.
        val places = movable.map { it.index }.sorted()
        val rankOf = HashMap<Int, Int>(places.size * 2)
        places.forEachIndexed { rank, index -> rankOf[index] = rank }
        val ordered = movable.sortedWith(
            compareBy<Slot>({ rankOf.getValue(it.index) + it.shift }, { rankOf.getValue(it.index) }),
        ).map { it.index }
        val fill = HashMap<Int, Int>(places.size * 2)
        var reordered = 0
        places.forEachIndexed { k, place ->
            fill[place] = ordered[k]
            if (ordered[k] != place) reordered++
        }
        if (reordered == 0 && dropped.isEmpty()) return null
        val target = IntArray(size - dropped.size)
        var p = 0
        for (i in 0 until size) {
            if (i in dropped) continue
            target[p++] = fill[i] ?: i
        }
        return Plan(target, reordered, dropped.size)
    }
}

/**
 * Row 1218, review 2026-12-14: when a new taste change may cancel the pending re-rank. Only one still WAITING out its debounce is
 * cancelled and started again; one already rebuilding the taste runs to its end (cancelling it mid-rebuild left the caches
 * empty and the queue unordered) and then runs once more for what changed meanwhile. Player thread only; pure.
 */
internal class TasteReactGate {
    private var running = false
    private var again = false

    /** A taste change. True: (re)start the debounce wait. False: a re-rank is running; it runs once more when it ends. */
    fun onChange(): Boolean {
        if (running) {
            again = true
            return false
        }
        return true
    }

    fun onRunStart() {
        running = true
        again = false
    }

    /** True when a change arrived while it ran: schedule one more re-rank. */
    fun onRunEnd(): Boolean {
        running = false
        return again.also { again = false }
    }

    /** A change arrived while this re-rank runs (it will run once more). */
    val followUpPending: Boolean get() = running && again

    val isRunning: Boolean get() = running
}
