package iad1tya.echo.music.playback

/**
 * Row 2070 (owner 2026-12-22: «verifica y compara nuestra cola de Aura»): the songs the user queued by hand in the LIVE queue and has
 * not heard yet. They keep the place he gave them when the shuffle order is drawn again (with crossfade on, at the next song), and
 * no smart batch ever takes them out. Pure (no Android, no player); player thread only.
 */
class HandQueue {
    private val queued = LinkedHashSet<String>()
    private val ahead = ArrayList<String>()

    /** Of [ahead], what only sat before a song he dragged: he saw it there, he never placed it. */
    private val seenOnly = HashSet<String>()
    private var generation = NO_GENERATION

    /** Every song queued by hand and still to be heard, in the order it was queued. */
    fun queued(queueGeneration: Int): Set<String> = if (generation == queueGeneration) queued else emptySet()

    /** The songs that go right after the playing one under shuffle, in this order. */
    fun ahead(queueGeneration: Int): List<String> = if (generation == queueGeneration) ahead else emptyList()

    /** «Reproducir a continuación»: before everything else he queued. */
    fun playNext(ids: List<String>, queueGeneration: Int) {
        follow(queueGeneration)
        queued.addAll(ids)
        ahead.removeAll(ids.toHashSet())
        ahead.addAll(0, ids.distinct())
        seenOnly.removeAll(ids.toHashSet())
    }

    /**
     * «Añadir a la cola». One song goes behind the ones already waiting; a whole list keeps being mixed with the rest under shuffle
     * (its artists spaced), so it gets no place of its own.
     */
    fun addToQueue(ids: List<String>, queueGeneration: Int) {
        follow(queueGeneration)
        queued.addAll(ids)
        ahead.removeAll(ids.toHashSet())
        seenOnly.removeAll(ids.toHashSet())
        if (ids.size == 1) ahead.addAll(ids)
    }

    /** He dragged a song under shuffle: [upcoming] is what he sees after the playing song, [upTo] how many of them keep their place. */
    fun dragged(upcoming: List<String>, upTo: Int, queueGeneration: Int) {
        follow(queueGeneration)
        val keep = maxOf(upTo, upcoming.indexOfLast { it in ahead } + 1).coerceIn(0, upcoming.size)
        val kept = upcoming.take(keep).distinct()
        val draggedId = upcoming.getOrNull(upTo - 1)
        val placed = ahead.filterTo(HashSet()) { it !in seenOnly }
        seenOnly.clear()
        kept.filterTo(seenOnly) { it != draggedId && it !in placed }
        ahead.clear()
        ahead.addAll(kept)
    }

    /** He shuffled again: only the songs he placed himself keep their place. */
    fun reshuffled() {
        ahead.removeAll(seenOnly)
        seenOnly.clear()
    }

    /** He moved [id] by hand: it is his, wherever it came from. */
    fun own(id: String, queueGeneration: Int) {
        follow(queueGeneration)
        queued.add(id)
    }

    /** Row 2210: [id] is the same song under [twinId] now, in the same place. */
    fun sameSong(id: String, twinId: String) {
        if (id in queued) {
            val inOrder = queued.map { if (it == id) twinId else it }
            queued.clear()
            queued.addAll(inOrder)
        }
        val at = ahead.indexOf(id)
        if (at >= 0) if (twinId in ahead) ahead.removeAt(at) else ahead[at] = twinId
        if (seenOnly.remove(id)) seenOnly.add(twinId)
    }

    /** [id] started to sound. */
    fun started(id: String?) {
        if (id == null) return
        queued.remove(id)
        ahead.remove(id)
        seenOnly.remove(id)
    }

    /** The same queue goes on under another generation number (the switch to its offline songs). */
    fun sameQueue(from: Int, to: Int) {
        if (generation == from) generation = to
    }

    /** What was saved with the queue, back after the app was closed. */
    fun restore(queuedIds: List<String>?, aheadIds: List<String>?, queueGeneration: Int) {
        if (queuedIds.isNullOrEmpty() && aheadIds.isNullOrEmpty()) return
        follow(queueGeneration)
        queued.addAll(queuedIds.orEmpty())
        aheadIds.orEmpty().forEach { if (it !in ahead) ahead.add(it) }
        ahead.filterTo(seenOnly) { it !in queued }
    }

    /** A new queue starts with nothing queued by hand. */
    private fun follow(queueGeneration: Int) {
        if (generation == queueGeneration) return
        queued.clear()
        ahead.clear()
        seenOnly.clear()
        generation = queueGeneration
    }

    companion object {
        private const val NO_GENERATION = -1

        /**
         * [order] (a shuffle order with the playing song first) with the timeline indices [pinned] right after it, in their order;
         * everything else keeps its relative order. Always a permutation of [order].
         */
        fun pinAfterCurrent(order: IntArray, pinned: List<Int>): IntArray {
            if (order.size < 2 || pinned.isEmpty()) return order
            val present = order.toHashSet()
            val first = pinned.distinct().filter { it != order[0] && it in present }
            if (first.isEmpty()) return order
            val moved = first.toHashSet()
            val out = IntArray(order.size)
            out[0] = order[0]
            var pos = 1
            first.forEach { out[pos++] = it }
            for (i in 1 until order.size) if (order[i] !in moved) out[pos++] = order[i]
            return out
        }

        /** The index ranges of [from] until [size] without the songs [isHand] names, last range first (safe to remove one by one). */
        inline fun rangesToClear(from: Int, size: Int, isHand: (Int) -> Boolean): List<IntRange> {
            val ranges = ArrayList<IntRange>()
            var end = -1
            for (i in size - 1 downTo from) {
                if (isHand(i)) {
                    if (end >= 0) ranges.add(i + 1..end)
                    end = -1
                } else if (end < 0) {
                    end = i
                }
            }
            if (end >= 0) ranges.add(from..end)
            return ranges
        }

        /**
         * Where «Añadir a la cola» puts a song in a queue played in order: before the first upcoming song the smart queue added by
         * itself, so the user's own list and what he queued sound first. Null = at the end (nothing of the smart queue ahead).
         */
        inline fun insertPosition(currentIndex: Int, size: Int, isSmart: (Int) -> Boolean): Int? {
            if (currentIndex < 0) return null
            for (i in currentIndex + 1 until size) if (isSmart(i)) return i
            return null
        }
    }
}
