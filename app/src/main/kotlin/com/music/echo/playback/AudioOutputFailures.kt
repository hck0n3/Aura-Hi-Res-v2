package iad1tya.echo.music.playback

/**
 * Row 2270: a broken audio output fails again on every song, often just after the song was ready, which clears the per-song retry
 * count. This one is not cleared: [MAX] failures within [WINDOW_MS] and Aura stops instead of trying every 3 s forever. Pure.
 */
class AudioOutputFailures {
    private val at = ArrayDeque<Long>()

    /** Notes a failure at [nowMs]. False when there were too many: stop trying (the next play starts from zero). */
    @Synchronized
    fun mayRetry(nowMs: Long): Boolean {
        while (at.isNotEmpty() && nowMs - at.first() >= WINDOW_MS) at.removeFirst()
        at.addLast(nowMs)
        if (at.size <= MAX) return true
        at.clear()
        return false
    }

    companion object {
        const val MAX = 6
        const val WINDOW_MS = 2 * 60_000L
    }
}
