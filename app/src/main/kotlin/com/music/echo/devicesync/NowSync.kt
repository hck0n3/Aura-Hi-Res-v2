package iad1tya.echo.music.devicesync

import kotlin.math.abs

/** Row 534 — pure rules for publishing what this device plays, so the others' timeline follows it (a seek, a pause, a skip). */
object NowSync {
    /** How far the real position may stray from "where it should be by now" before it counts as a jump worth telling the others. */
    const val DRIFT_TOLERANCE_MS = 2_500L

    /**
     * True when the position moved by something other than normal playback: the user dragged the bar, a skip landed mid-song, a seek
     * came from another device. [lastPositionMs] was published at [lastAtMs] (local wall clock); while playing the position should
     * have advanced by the time elapsed since; paused, it should not have moved at all.
     */
    fun jumped(lastPositionMs: Long, lastAtMs: Long, wasPlaying: Boolean, positionMs: Long, nowMs: Long): Boolean {
        val expected = if (wasPlaying) lastPositionMs + (nowMs - lastAtMs).coerceAtLeast(0L) else lastPositionMs
        return abs(positionMs - expected) > DRIFT_TOLERANCE_MS
    }

    /**
     * Owner 2026-12-03 («reacciona muy lento»): a song is published the moment it changes, before its stream is ready, so without its
     * length. The length becoming known is worth telling at once (the other device's bar has no end until then), once per song.
     */
    fun durationLearned(lastPublishedDurationMs: Long, durationMs: Long): Boolean = lastPublishedDurationMs <= 0L && durationMs > 0L

    /**
     * Row 2102: the indices of the queue in the order they will SOUND, up to [behind] before [cursor] and [ahead] after it, and where the
     * cursor is among them. [next]/[previous] walk the timeline (-1 at its ends) and follow the shuffle: in the list's own order, the
     * device that took a shuffled queue over went on with other songs.
     */
    fun playOrder(count: Int, cursor: Int, behind: Int, ahead: Int, next: (Int) -> Int, previous: (Int) -> Int): Pair<List<Int>, Int> {
        if (cursor !in 0 until count) return emptyList<Int>() to 0
        fun walk(limit: Int, step: (Int) -> Int): List<Int> = generateSequence(step(cursor)) { step(it) }.takeWhile { it in 0 until count }.take(limit).toList()
        val before = walk(behind, previous).reversed()
        return (before + cursor + walk(ahead, next)) to before.size
    }

    /** What to change in the songs after the current one of a mirror: keep [keep], take out the [remove] after them, put in [add]. */
    data class MirrorEdit(val keep: Int, val remove: Int, val add: Int)

    /**
     * Row 2102: the songs after the current one HERE ([local]) against what the other device says will sound ([report], a window: its queue
     * may go on). Null when they already agree. What follows the window's last song here is kept, unless the report is [complete]:
     * then the queue really ends there (songs were taken out of it).
     */
    fun mirrorEdit(local: List<String>, report: List<String>, complete: Boolean = false): MirrorEdit? {
        val keep = local.zip(report).takeWhile { (mine, theirs) -> mine == theirs }.size
        if (complete && local.size > keep) return MirrorEdit(keep, remove = local.size - keep, add = report.size - keep)
        if (keep == report.size) return null
        val last = local.lastIndexOf(report.last())
        return MirrorEdit(keep, remove = (if (last >= keep) last + 1 else local.size) - keep, add = report.size - keep)
    }
}
