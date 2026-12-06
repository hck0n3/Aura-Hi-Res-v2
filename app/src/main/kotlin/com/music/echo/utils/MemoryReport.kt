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

    /** Row 995: the periodic line is due on elapsed time — the 5 s tick restarts on every pause or rebuffer. */
    const val REPORT_EVERY_MS = REPORT_EVERY_TICKS * 5_000L

    private const val MB = 1024L * 1024L

    /** The last MEM line written (row 995), for the crash report: an OOM may leave no app.log to read. */
    @Volatile
    var lastLine: String? = null

    /** True when the periodic line is due: none written yet, or [REPORT_EVERY_MS] since the last one. */
    fun tickDue(nowMs: Long, lastMs: Long?): Boolean = lastMs == null || nowMs - lastMs !in 0 until REPORT_EVERY_MS

    /** Crash-report lines: a fresh heap reading and the last MEM line. String concatenation only (it runs during an OOM). */
    fun crashLines(usedBytes: Long, maxBytes: Long): String =
        "Heap: " + usedBytes / MB + "/" + maxBytes / MB + "MB (" + percent(usedBytes, maxBytes) + "%)\n" +
            "Last MEM: " + (lastLine ?: "none") + "\n"

    /**
     * Row 995: connected media-session controllers as counts — all of them, those from another package, and the
     * remote ones by kind. Never a package name in the line.
     */
    fun controllerCounts(packages: List<String>, ownPackage: String): List<Pair<String, Int>> {
        var remote = 0
        var bt = 0
        var sysui = 0
        var auto = 0
        var other = 0
        for (raw in packages) {
            val pkg = raw.lowercase()
            if (pkg == ownPackage.lowercase()) continue
            remote++
            when {
                pkg.contains("bluetooth") -> bt++
                pkg == "com.android.systemui" -> sysui++
                // Same package patterns as MusicService.isAndroidAutoControllerConnected.
                pkg.contains("android.projection") || pkg.contains("gearhead") || pkg.contains("android.auto") ||
                    pkg.contains("car.apps") || pkg.endsWith(".car") -> auto++
                else -> other++
            }
        }
        return listOf(
            "ctl" to packages.size,
            "ctlRemote" to remote,
            "ctlBt" to bt,
            "ctlSysui" to sysui,
            "ctlAuto" to auto,
            "ctlOther" to other,
        )
    }

    // Row 995: every MainActivity this process created, held WEAKLY — a count that stays above 1 is a leaked activity.
    private val activityRefs = ArrayList<java.lang.ref.WeakReference<Any>>()
    private var activitiesCreated = 0

    @Synchronized
    fun onActivityCreated(activity: Any) {
        activitiesCreated++
        activityRefs.add(java.lang.ref.WeakReference(activity))
    }

    /** `alive/created`: instances not collected yet / created in this process. Drops the cleared references. */
    @Synchronized
    fun activityCounts(): String {
        activityRefs.removeAll { it.get() == null }
        return "${activityRefs.size}/$activitiesCreated"
    }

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
        counts: List<Pair<String, Any>>,
    ): String = buildString {
        append("MEM event=").append(event)
        append(" heap=").append(usedBytes / MB).append('/').append(maxBytes / MB).append("MB")
        append(" (").append(percent(usedBytes, maxBytes)).append("%)")
        append(" native=").append(nativeBytes / MB).append("MB")
        append(" threads=").append(threads)
        for ((name, value) in counts) append(' ').append(name).append('=').append(value)
    }
}
