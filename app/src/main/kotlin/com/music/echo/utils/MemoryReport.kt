package iad1tya.echo.music.utils

/**
 * The «MEM» line of the shared log (OutOfMemoryError on 2.0.69-beta38 after 83 min of playback, CRASH_REPORTS.md).
 *
 * The crash report only says the Java heap was full at the end; nothing showed how it got there. Written from the
 * service's existing 5 s playback tick (no loop of its own): every [REPORT_EVERY_TICKS] ticks, plus once when the heap
 * crosses [WARN_PERCENT] of its limit (re-armed below [REARM_PERCENT]). Sizes and counts only — never a title, artist,
 * id or URL (AGENTS.md rule 4). Pure, so the format and the hysteresis are unit-tested without Android.
 */
internal object MemoryReport {
    /** 120 × 5 s = one line every 10 minutes of playback. */
    const val REPORT_EVERY_TICKS = 120

    const val WARN_PERCENT = 85
    const val REARM_PERCENT = 70

    private const val MB = 1024L * 1024L

    /** Heap use as a whole percentage of the heap limit; -1 when the limit is unknown. */
    fun percent(usedBytes: Long, maxBytes: Long): Int =
        if (maxBytes <= 0L) -1 else (usedBytes.coerceAtLeast(0L) * 100L / maxBytes).toInt()

    /** True when this sample writes the one-shot warning: armed, and at or above [WARN_PERCENT]. */
    fun crossesWarn(percent: Int, armed: Boolean): Boolean = armed && percent >= WARN_PERCENT

    /** True when a later crossing may warn again: the heap went back below [REARM_PERCENT]. */
    fun rearms(percent: Int): Boolean = percent in 0 until REARM_PERCENT

    /** `MEM event=tick heap=312/512MB (60%) native=88MB threads=97 players=1 queue=143 …` — counts are written in order. */
    fun line(
        event: String,
        usedBytes: Long,
        maxBytes: Long,
        nativeBytes: Long,
        threads: Int,
        counts: List<Pair<String, Int>>,
    ): String = buildString {
        append("MEM event=").append(event)
        append(" heap=").append(usedBytes / MB).append('/').append(maxBytes / MB).append("MB")
        append(" (").append(percent(usedBytes, maxBytes)).append("%)")
        append(" native=").append(nativeBytes / MB).append("MB")
        append(" threads=").append(threads)
        for ((name, value) in counts) append(' ').append(name).append('=').append(value)
    }
}
