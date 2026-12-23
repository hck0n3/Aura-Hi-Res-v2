package iad1tya.echo.music.playback

/**
 * Row 2136 (owner 2026-12-23: «¿o sea que la cola inteligente se apaga en algún momento? Eso tampoco me gusta») — the smart queue ended
 * with nothing to play (the connection failed at that moment, or no song fitted) and the music stopped for good, even when the
 * connection came back seconds later. How long to wait before each new look; a few, further apart each time (rule 7), and all of them
 * again once music plays. Main thread. Pure.
 */
internal class EndedQueueRetry {
    private var generation = -1
    private var used = 0
    private var stoppedAtMs = 0L

    /** The queue [generation] stands stopped at its end with nothing to play. */
    fun noteStopped(generation: Int, nowMs: Long) {
        if (generation == this.generation) return
        this.generation = generation
        used = 0
        stoppedAtMs = nowMs
    }

    /** The wait before the next look, or null when there are none left. */
    fun nextWaitMs(): Long? = WAITS_MS.getOrNull(used)

    /** A look is being made. */
    fun spend() {
        used++
    }

    /** Whether [generation] stopped at its end with nothing. */
    fun stopped(generation: Int): Boolean = generation == this.generation

    /** Whether a returning connection may start the music again: never hours later, by surprise (row 800's [windowMs]). */
    fun resumesOnReturn(generation: Int, nowMs: Long, windowMs: Long): Boolean =
        stopped(generation) && nowMs - stoppedAtMs <= windowMs

    /** Music plays again. */
    fun reset() {
        generation = -1
        used = 0
    }

    companion object {
        val WAITS_MS = longArrayOf(15_000L, 60_000L, 180_000L)
    }
}
