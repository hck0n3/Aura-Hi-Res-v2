package iad1tya.echo.music.playback

import kotlin.random.Random

/**
 * Owner (2.0.69-beta2): «el modo sin conexión no reemplaza la cola por la cola que está disponible sin conexión». When the
 * player's offline session starts, what comes after the current song is REPLACED by what plays with zero network: first the
 * rest of the queue that does ([OfflinePlayability], the one test), in its order; then, up to [BATCH], the offline library —
 * same album as the current song first, then same artist, then the rest. At the end of that queue more offline songs follow
 * (never the radio: it is network), and with nothing new left the library loops instead of stopping. When the session ends
 * the original upcoming songs that did not play come back, only if no other queue started meanwhile (owner 2026-12-06: the
 * user's own edits stay).
 *
 * The pure decisions, so they are testable on the JVM. Every playability answer comes in as a lambda, asked lazily (a
 * listen-cache scan is not free), and memoised by the caller.
 */
internal object OfflineQueuePlan {
    /** Songs per batch: the switch fills the queue up to this, and each top-up at the end adds this many. Chosen, not measured. */
    const val BATCH = 20

    /** How long the library read once is reused (row 717: a re-entry or a top-up never reads it again). Chosen, not measured. */
    const val LIBRARY_CACHE_MS = 10 * 60_000L

    class Candidate(val id: String, val albumId: String?, val artistIds: Set<String>)

    /** Same album as [albumId] first, then any of [artistIds], then the rest — shuffled inside each group, each song once. */
    fun contextOrder(candidates: List<Candidate>, albumId: String?, artistIds: Set<String>, random: Random): List<Candidate> {
        val unique = candidates.distinctBy { it.id }
        val (album, others) = unique.partition { albumId != null && it.albumId == albumId }
        val (artist, rest) = others.partition { candidate -> candidate.artistIds.any { it in artistIds } }
        return album.shuffled(random) + artist.shuffled(random) + rest.shuffled(random)
    }

    /**
     * Up to [count] ids from [ordered] that play offline. Never one in [ahead] (the current song and what is queued after it).
     *  1. Songs not heard this session ([heard]) and not anywhere in the queue ([lastIndexInQueue]), in [ordered] order.
     *  2. Not enough: the library loops — songs heard or queued before, the ones that played LONGEST ago first (lowest index in
     *     the queue; a song not in the queue counts as oldest).
     *  3. Only with [lastResort] (the end of the queue) and still nothing: a song in [ahead] repeats rather than the music stopping.
     */
    fun fill(
        ordered: List<Candidate>,
        count: Int,
        ahead: Set<String>,
        lastIndexInQueue: Map<String, Int>,
        heard: (String) -> Boolean,
        playable: (String) -> Boolean,
        lastResort: Boolean,
    ): List<String> {
        if (count <= 0) return emptyList()
        val picked = LinkedHashSet<String>()
        for (candidate in ordered) {
            if (picked.size >= count) break
            val id = candidate.id
            if (id in picked || id in ahead || id in lastIndexInQueue || heard(id)) continue
            if (playable(id)) picked.add(id)
        }
        if (picked.size < count) {
            ordered
                .filter { it.id !in picked && it.id !in ahead }
                .sortedBy { lastIndexInQueue[it.id] ?: -1 }
                .forEach { candidate ->
                    if (picked.size < count && candidate.id !in picked && playable(candidate.id)) picked.add(candidate.id)
                }
        }
        if (picked.isEmpty() && lastResort) {
            ordered.firstOrNull { it.id in ahead && playable(it.id) }?.let { picked.add(it.id) }
        }
        return picked.toList()
    }

    // ---- the way back (row 717) ----------------------------------------------------------------------------

    /**
     * What each queue item is to the switch: left in place (history, the current song), kept from the queue, or library fill.
     * [USER]: queued by the user himself while offline (owner 2026-12-06: his edit stays) — never removed, never moved.
     */
    enum class Role { PREFIX, KEPT, FILL, USER }

    class Entry(val id: String, val role: Role)

    /** [entries] matched to the live queue; [removed]: the switch's songs (not fill) the user took out of it. */
    class Reconciled(val entries: List<Entry>, val removed: List<String>)

    /**
     * Owner 2026-12-06 («que cuando venga el internet vuelva a la anterior como estaba»): the user edited the queue while it
     * was offline. The switch's [entries] are matched to the [live] queue by song id, in order (each entry once): a live song
     * with no entry is his ([Role.USER]); an entry with no live song was taken out by him and does not come back.
     */
    fun reconcile(entries: List<Entry>, live: List<String>): Reconciled {
        val byId = HashMap<String, ArrayDeque<Int>>()
        entries.forEachIndexed { i, entry -> byId.getOrPut(entry.id) { ArrayDeque() }.addLast(i) }
        val used = BooleanArray(entries.size)
        val matched = ArrayList<Entry>(live.size)
        for (id in live) {
            val i = byId[id]?.removeFirstOrNull()
            if (i == null) {
                matched.add(Entry(id, Role.USER))
            } else {
                used[i] = true
                matched.add(Entry(id, entries[i].role))
            }
        }
        val removed = entries.indices
            .filter { !used[it] && entries[it].role != Role.FILL && entries[it].role != Role.USER }
            .map { entries[it].id }
        return Reconciled(matched, removed)
    }

    /** The roles as one character each, for the file the switch is saved in (never enum names: R8 may rename them). */
    fun encodeRoles(entries: List<Entry>): String = buildString(entries.size) {
        for (entry in entries) {
            append(
                when (entry.role) {
                    Role.PREFIX -> 'P'
                    Role.KEPT -> 'K'
                    Role.FILL -> 'F'
                    Role.USER -> 'U'
                },
            )
        }
    }

    /** [encodeRoles] read back; null when the saved switch is not readable (nothing is restored from it). */
    fun decodeEntries(ids: List<String>, roles: String): List<Entry>? {
        if (ids.size != roles.length) return null
        return ids.indices.map { i ->
            val role = when (roles[i]) {
                'P' -> Role.PREFIX
                'K' -> Role.KEPT
                'F' -> Role.FILL
                'U' -> Role.USER
                else -> return null
            }
            Entry(ids[i], role)
        }
    }

    /**
     * The queue a saved switch belongs to: its song ids, in order (size and List.hashCode, both fixed by the Java spec, so
     * the same in every process). A switch saved with another queue (two saves out of order, a kill between the two writes)
     * never matches the restored one, and is never taken back onto it.
     */
    fun queueFingerprint(ids: List<String>): Long = (ids.size.toLong() shl 32) or (ids.hashCode().toLong() and 0xFFFFFFFFL)

    /** One player edit, applied in order: media3's removeMediaItem / moveMediaItem (index after the move) / addMediaItem. */
    sealed interface Op {
        data class Remove(val index: Int) : Op
        data class Move(val from: Int, val to: Int) : Op
        data class Insert(val index: Int, val originalIndex: Int) : Op
    }

    /** [order]: with shuffle and a [restorePlan] play order, the play order after the ops (the shuffle order to set). */
    class Restore(val ops: List<Op>, val entries: List<Entry>, val restored: Int, val removed: Int, val order: IntArray? = null)

    private class Slot(val id: String, val role: Role, var placed: Boolean = false, var rank: Int = -1, var wanted: Int = -1)

    /**
     * How the queue goes back when the network returns. [entries] is the live queue as the switch sees it ([reconcile]),
     * [heard] what played or was passed during the session (never a song the offline skip jumped away from because it could
     * not play) and what the user took out, [original] the upcoming songs the switch replaced, in order.
     *  1. The library fill nobody heard goes, always — with nothing to restore too (C2); with repeat-all every fill but the
     *     current song goes, or the loop would keep it.
     *  2. The original songs not heard come back after the current one, in their order. One still in the queue is never added
     *     twice: kept in place, moved forward from behind the current song (skipped by the error path), or left where it is
     *     when it already plays later (a wrapped repeat-all, the user went back). In linear play what sits before the current
     *     song counts as passed; shuffle reads only [heard].
     *  3. Owner 2026-12-06: what the user queued himself ([Role.USER]) stays where he put it — the ones right after the current
     *     song (his «reproducir a continuación») stay next — and an original song he queued again is his, never added twice.
     *  4. With shuffle and the live [playOrder] (every index once, in play order), [Restore.order] is the order as it was: what
     *     played before the current song, the current song, his songs next, the originals in their own play order, the rest.
     */
    fun restorePlan(
        entries: List<Entry>,
        currentIndex: Int,
        heard: Set<String>,
        original: List<String>,
        shuffle: Boolean,
        repeatAll: Boolean,
        playOrder: List<Int>? = null,
    ): Restore {
        val list = entries.map { Slot(it.id, it.role) }.toMutableList()
        var c = currentIndex
        val currentId = list[c].id
        val ranked = shuffle && playOrder != null && playOrder.size == list.size && run {
            val seen = BooleanArray(list.size)
            playOrder.all { it in list.indices && !seen[it] && run { seen[it] = true; true } }
        }
        if (ranked) playOrder.forEachIndexed { rank, i -> list[i].rank = rank }
        val userIds = list.filter { it.role == Role.USER }.mapTo(HashSet()) { it.id }
        val userNext = ArrayList<Slot>()
        if (ranked) {
            val byRank = playOrder.map { list[it] }
            var r = list[c].rank + 1
            while (r < byRank.size && byRank[r].role == Role.USER) userNext.add(byRank[r++])
        } else if (!shuffle) {
            var i = c + 1
            while (i < list.size && list[i].role == Role.USER) userNext.add(list[i++])
        }
        val gone = HashSet(heard)
        gone.add(currentId)
        if (!shuffle) for (i in 0 until c) if (list[i].role != Role.PREFIX) gone.add(list[i].id)
        val ops = ArrayList<Op>()
        var removed = 0
        for (i in list.indices.reversed()) {
            val slot = list[i]
            if (i != c && slot.role == Role.FILL && (repeatAll || slot.id !in gone)) {
                ops += Op.Remove(i)
                list.removeAt(i)
                removed++
                if (i < c) c--
            }
        }
        val wanted = original.indices.filter { original[it] !in gone && original[it] !in userIds }
        // Free copies per id (not the current song, never fill, never his): a song with none is inserted without any scan.
        val available = HashMap<String, Int>()
        for (i in list.indices) {
            if (i != c && list[i].role != Role.FILL && list[i].role != Role.USER) available[list[i].id] = (available[list[i].id] ?: 0) + 1
        }
        fun free(i: Int, id: String) =
            !list[i].placed && list[i].id == id && list[i].role != Role.FILL && list[i].role != Role.USER && i != c
        fun take(slot: Slot) {
            slot.placed = true
            available[slot.id] = (available[slot.id] ?: 1) - 1
        }
        if (shuffle) {
            // The free copies of each id in index order, found once (a 6000-song queue is never scanned per song). Only appends
            // follow, so these indices stay valid.
            val freeAt = HashMap<String, ArrayDeque<Int>>()
            for (i in list.indices) if (free(i, list[i].id)) freeAt.getOrPut(list[i].id) { ArrayDeque() }.addLast(i)
            for (k in wanted) {
                val j = freeAt[original[k]]?.removeFirstOrNull()
                if (j != null) {
                    take(list[j])
                    list[j].wanted = k
                } else {
                    ops += Op.Insert(list.size, k)
                    list.add(Slot(original[k], Role.KEPT, placed = true, wanted = k))
                }
            }
            val order = if (ranked) shuffleOrderAsItWas(list, c, userNext) else null
            return Restore(ops, list.map { Entry(it.id, it.role) }, wanted.size, removed, order)
        }
        val ownedStart = list.indices.firstOrNull { list[it].role != Role.PREFIX } ?: list.size
        val lastHeardAhead = (c + 1 until list.size).lastOrNull { list[it].role != Role.PREFIX && list[it].id in gone } ?: -1
        var cursor = maxOf(c + 1 + userNext.size, ownedStart, lastHeardAhead + 1)
        for (k in wanted) {
            val id = original[k]
            if ((available[id] ?: 0) <= 0) {
                ops += Op.Insert(cursor, k)
                list.add(cursor, Slot(id, Role.KEPT, placed = true))
                cursor++
                continue
            }
            if (cursor < list.size && free(cursor, id)) {
                take(list[cursor])
                cursor++
                continue
            }
            val laterInPlace = (c + 1 until minOf(cursor, list.size)).firstOrNull { free(it, id) }
            if (laterInPlace != null) {
                take(list[laterInPlace])
                continue
            }
            val ahead = (cursor + 1 until list.size).firstOrNull { free(it, id) }
            if (ahead != null) {
                ops += Op.Move(ahead, cursor)
                val slot = list.removeAt(ahead)
                list.add(cursor, slot)
                take(slot)
                cursor++
                continue
            }
            val behind = (0 until c).lastOrNull { free(it, id) }
            if (behind != null) {
                ops += Op.Move(behind, cursor - 1)
                val slot = list.removeAt(behind)
                list.add(cursor - 1, slot)
                take(slot)
                c--
                continue
            }
            ops += Op.Insert(cursor, k)
            list.add(cursor, Slot(id, Role.KEPT, placed = true))
            cursor++
        }
        return Restore(ops, list.map { Entry(it.id, it.role) }, wanted.size, removed)
    }

    /** Point 4 of [restorePlan]: indices of the final [list], in play order. Null if a slot cannot be placed (never expected). */
    private fun shuffleOrderAsItWas(list: List<Slot>, c: Int, userNext: List<Slot>): IntArray? {
        val index = java.util.IdentityHashMap<Slot, Int>()
        list.forEachIndexed { i, slot -> index[slot] = i }
        val current = list[c]
        val taken = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Slot, Boolean>())
        taken.add(current)
        val next = userNext.filter { it in index && taken.add(it) }
        val originals = list.filter { it.wanted >= 0 && taken.add(it) }.sortedBy { it.wanted }
        val rest = list.filter { it.rank >= 0 && it !in taken }.sortedBy { it.rank }
        val ordered = rest.filter { it.rank < current.rank } + current + next + originals + rest.filter { it.rank > current.rank }
        if (ordered.size != list.size) return null
        return IntArray(ordered.size) { index.getValue(ordered[it]) }
    }

    /**
     * C4: when the session only timed out, the queue stays offline and ONE network song is resolved in the background as the
     * probe — never played, so a failure cuts nothing. It is the first original song that needs the network and was not
     * heard; null when there is none.
     */
    fun probeTarget(original: List<String>, needsNetwork: Set<Int>, heard: Set<String>, currentId: String?): Int? =
        original.indices.firstOrNull { it in needsNetwork && original[it] !in heard && original[it] != currentId }

    /** One player call: the queue's items [from, to) become [items] (each an index of the queue as read, or -1-k: new item k). */
    class Splice(val from: Int, val to: Int, val items: IntArray)

    /**
     * Owner 2026-12-08 (a 6000-song queue froze the phone): the few player calls that turn a queue of [size] items into
     * [target] (each slot an index of the queue as read, or -1-k for the k-th new item), instead of one call per run of
     * removals. [anchors] are indices left as they are — the first (the current song) always, the others (the next one in
     * play order, which keeps its preload) only while they keep their order in [target]. Between two anchors one call at most,
     * trimmed of what stays at both ends. Highest first, so every index is still the one read when its call is made. Null
     * when the first anchor is not in [target].
     */
    fun splices(size: Int, target: IntArray, anchors: List<Int>): List<Splice>? {
        val at = HashMap<Int, Int>(target.size * 2)
        target.forEachIndexed { p, v -> if (v >= 0) at[v] = p }
        val first = anchors.firstOrNull()?.takeIf { it in 0 until size && at[it] != null } ?: return null
        var kept = listOf(first)
        for (a in anchors.drop(1)) {
            if (a !in 0 until size || a in kept || at[a] == null) continue
            val trial = (kept + a).sorted()
            if (trial.zipWithNext().all { (x, y) -> at.getValue(x) < at.getValue(y) }) kept = trial
        }
        val out = ArrayList<Splice>()
        var oldFrom = 0
        var newFrom = 0
        for (k in 0..kept.size) {
            var oldTo = if (k < kept.size) kept[k] else size
            var newTo = if (k < kept.size) at.getValue(kept[k]) else target.size
            var o = oldFrom
            var n = newFrom
            while (o < oldTo && n < newTo && target[n] == o) { o++; n++ }
            while (oldTo > o && newTo > n && target[newTo - 1] == oldTo - 1) { oldTo--; newTo-- }
            if (o < oldTo || n < newTo) out.add(Splice(o, oldTo, target.copyOfRange(n, newTo)))
            if (k < kept.size) {
                oldFrom = kept[k] + 1
                newFrom = at.getValue(kept[k]) + 1
            }
        }
        return out.asReversed()
    }

    /** The queue [restorePlan]'s ops leave, as [splices] reads it: indices of the queue as read, -1-k for original song k. */
    fun targetOf(size: Int, ops: List<Op>): IntArray? = runCatching {
        val list = ArrayList<Int>(size + ops.size)
        for (i in 0 until size) list.add(i)
        for (op in ops) when (op) {
            is Op.Remove -> list.removeAt(op.index)
            is Op.Move -> list.add(op.to, list.removeAt(op.from))
            is Op.Insert -> list.add(op.index, -1 - op.originalIndex)
        }
        list.toIntArray()
    }.getOrNull()
}
