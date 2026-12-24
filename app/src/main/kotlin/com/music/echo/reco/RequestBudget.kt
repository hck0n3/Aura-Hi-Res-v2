package iad1tya.echo.music.reco

/**
 * Owner 2026-12-18 («Más artistas por tanda»): at most [limit] requests in any [windowMs], shared by every caller. A request that
 * finds the window full is not made (never waited for, never counted as a failure), so its artist stays eligible for a later run.
 * Pure apart from [clock]; thread-safe.
 */
internal class RequestBudget(
    private val limit: Int,
    private val windowMs: Long,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private val times = ArrayDeque<Long>()

    /** True and counted when a request may go now, leaving [reserve] of the window to the others. */
    fun tryTake(reserve: Int = 0): Boolean = synchronized(times) {
        val now = clock()
        while (times.isNotEmpty() && now - times.first() >= windowMs) times.removeFirst()
        if (times.size + reserve >= limit) return false
        times.addLast(now)
        true
    }
}
