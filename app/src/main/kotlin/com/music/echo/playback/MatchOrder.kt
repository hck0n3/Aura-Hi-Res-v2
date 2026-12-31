package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjKey
import kotlin.math.abs

/**
 * Row 2366 (owner 2026-12-31, «Canciones que combinen», «no arruinará la cola infinita inteligente»): the order of a few songs the
 * infinite queue ALREADY chose, so each goes well with the one before: close in tempo and in key. Nothing comes in, leaves or
 * repeats. Pure. Same numbers as `match_order.rs` in Aura PC.
 */
internal object MatchOrder {
    /** Songs put in order at a time, each one once: so none moves further than three places ([QueueEnergy.MAX_SHIFT]). */
    const val GROUP = 4

    /** Beats per minute that a step further on the wheel of keys is worth. */
    private const val KEY_STEP = 8.0

    /** What was measured of a song: keys as [DjKey] says them, 0 = none or not measured; tempos, 0 = no steady beat. */
    data class Ends(
        val startKey: Int = 0,
        val endKey: Int = 0,
        val startBpm: Double = 0.0,
        val endBpm: Double = 0.0,
        val artist: String? = null,
    ) {
        val known: Boolean get() = startKey > 0 && endKey > 0

        fun costInto(next: Ends): Double {
            val out = if (endBpm > 0.0) endBpm else startBpm
            val into = if (next.startBpm > 0.0) next.startBpm else next.endBpm
            val jump = if (out > 0.0 && into > 0.0) abs(out - into) else 0.0
            val apart = if (endKey > 0 && next.startKey > 0) (DjKey.distance(endKey, next.startKey) - 1).coerceAtLeast(0) else 0
            return jump + KEY_STEP * apart
        }
    }

    /**
     * The new order of [songs], as their old places. [before]: the songs they follow, the last of them next to the first. [after]:
     * who sings what comes behind. A song not measured keeps its place, the same singer never gets closer
     * ([ArtistSpacing.WINDOW]), and with [slowerFirst] (at night, row 1682) the tempo rises no more than it did.
     */
    fun arrange(songs: List<Ends>, before: List<Ends>, after: List<String?>, slowerFirst: Boolean): List<Int> {
        val asIs = songs.indices.toList()
        if (songs.size > GROUP) return asIs
        fun line(order: List<Int>) = listOfNotNull(before.lastOrNull()) + order.map { songs[it] }
        fun cost(order: List<Int>) = line(order).zipWithNext { a, b -> a.costInto(b) }.sum()
        fun rises(order: List<Int>) = line(order).mapNotNull { QueueEnergy.tempoOf(it.startBpm, it.endBpm) }
            .zipWithNext { a, b -> (b - a).coerceAtLeast(0.0) }.sum()
        fun near(order: List<Int>): Pair<Int, Int> {
            val singers = before.takeLast(ArtistSpacing.WINDOW).map { it.artist } + order.map { songs[it].artist } +
                after.take(ArtistSpacing.WINDOW)
            fun same(gap: Int) = (0 until singers.size - gap).count { singers[it] != null && singers[it] == singers[it + gap] }
            return same(1) to (1..ArtistSpacing.WINDOW).sumOf(::same)
        }
        val nearNow = near(asIs)
        val risesNow = rises(asIs)
        var best = asIs
        var bestCost = cost(asIs)
        for (order in orders(asIs)) {
            if (order.withIndex().any { (place, song) -> place != song && !songs[song].known }) continue
            val cost = cost(order)
            if (cost >= bestCost - 1e-9) continue
            val near = near(order)
            if (near.first > nearNow.first || near.second > nearNow.second) continue
            if (slowerFirst && rises(order) > risesNow + 1e-9) continue
            best = order
            bestCost = cost
        }
        return best
    }

    private fun orders(of: List<Int>): List<List<Int>> =
        if (of.size < 2) listOf(of) else of.flatMap { first -> orders(of - first).map { listOf(first) + it } }
}
