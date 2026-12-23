package iad1tya.echo.music.utils

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import timber.log.Timber
import java.util.Locale

/**
 * A battery-relevant timeline in the log the owner shares (battery audit 2026-10-20).
 *
 * WHY: Samsung's battery screen says "33 %" and nothing else. Whether that is the DSP chain playing for hours with
 * the screen off, the display while the app is open, or a burst of background work can only be told apart with
 * numbers taken at the moments the phone changes state. One INFO line (so it lands in `app.log`, the file Ajustes ▸
 * Registros shares) is written when the screen turns on or off, when playback starts or stops, and every
 * [TICK_MS] while music plays. Each line carries the battery level and the PROCESS CPU time spent since the
 * previous line, so the share of CPU the app used in each phase is a subtraction: `cpu=+18.4s/612s (3.0%)` is
 * "3 % of one core over the last ten minutes, screen off, playing".
 *
 * COST / PRIVACY: no loop and no listener of its own — it piggybacks on events the service already handles and on its
 * existing 5 s playing-tick. A sample is one sticky-broadcast read, one network-capabilities lookup and two
 * PowerManager reads. Nothing about WHAT is playing is recorded: no title, artist, id, URL or account.
 */
object PowerTimeline {
    private const val TAG = "PowerTimeline"

    /** Cadence of the "tick" line while music plays. */
    const val TICK_MS = 15 * 60 * 1000L

    /** Playback flips (a crossfade swap, a focus blip) must not flood the log: non-screen events are rate limited. */
    private const val MIN_EVENT_GAP_MS = 20_000L

    data class Sample(
        val elapsedMs: Long,
        /** How long this PROCESS has been alive (not the device uptime). */
        val processAgeMs: Long,
        val cpuMs: Long,
        val batteryPct: Int,
        val charging: Boolean,
        val screenOn: Boolean,
        val playing: Boolean,
        val network: String,
        val thermalStatus: Int,
        val batterySaver: Boolean,
    )

    @Volatile private var previous: Sample? = null
    @Volatile private var previousEvent: String? = null

    /**
     * Writes one line. Safe from any thread; never throws. [screenOn] / [playing] are passed by the caller because it
     * already knows them at the instant of the event (the PowerManager may not have flipped yet inside a broadcast).
     */
    fun log(context: Context, event: String, playing: Boolean, screenOn: Boolean? = null) {
        runCatching {
            val now = SystemClock.elapsedRealtime()
            val last = previous
            val isScreenEvent = event.startsWith("screen_")
            if (!isScreenEvent && event != "tick" && last != null && now - last.elapsedMs < MIN_EVENT_GAP_MS) return
            val sample = sample(context, now, playing, screenOn)
            val line = formatLine(event, sample, last, previousEvent)
            previous = sample
            previousEvent = event
            Timber.tag(TAG).i("%s", line)
            // Owner 2026-12-22 (fluidity before the stable): which of the app's threads spent the CPU of a busy interval.
            val busy = last != null && sample.elapsedMs > last.elapsedMs &&
                (sample.cpuMs - last.cpuMs) * 100 >= BUSY_PERCENT * (sample.elapsedMs - last.elapsedMs)
            threadSnapshot(event, busy)
        }
    }

    /** An interval at or above this share of one core gets a `POWER_THREADS` line. */
    private const val BUSY_PERCENT = 40L

    private val threadReader by lazy {
        java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "PowerThreads").apply { isDaemon = true } }
    }
    @Volatile private var previousThreads: Map<String, Pair<String, Long>>? = null

    /**
     * Off the calling thread (it can be the main one): every thread's CPU ticks from /proc/self/task, grouped by name. Only at the
     * events above (no loop, rule 7). Thread names are the app's and its libraries', never what plays (rule 4).
     */
    private fun threadSnapshot(event: String, busy: Boolean) {
        runCatching {
            threadReader.execute {
                runCatching {
                    val now = threadTicks()
                    val before = previousThreads
                    previousThreads = now
                    if (busy && before != null) {
                        val tickMs = 1000.0 / android.system.Os.sysconf(android.system.OsConstants._SC_CLK_TCK).coerceAtLeast(1L)
                        Timber.tag(TAG).i("POWER_THREADS event=%s top=%s", event, topThreads(now, before, tickMs))
                    }
                }
            }
        }
    }

    /** Thread id → (its group now, its CPU ticks). */
    private fun threadTicks(): Map<String, Pair<String, Long>> {
        val ticks = HashMap<String, Pair<String, Long>>()
        java.io.File("/proc/self/task").listFiles()?.forEach { task ->
            val stat = runCatching { java.io.File(task, "stat").readText() }.getOrNull() ?: return@forEach
            val open = stat.indexOf('(')
            val close = stat.lastIndexOf(')')
            if (open < 0 || close <= open || close + 2 > stat.length) return@forEach
            val fields = stat.substring(close + 2).split(' ')
            // After «pid (comm) »: state is field 3, utime 14 and stime 15 (1-based) → indexes 11 and 12 here.
            val used = (fields.getOrNull(11)?.toLongOrNull() ?: 0L) + (fields.getOrNull(12)?.toLongOrNull() ?: 0L)
            val name = threadGroup(stat.substring(open + 1, close))
            // Keyed by thread id: a thread renamed between two snapshots (OkHttp names its threads after each call) keeps its delta.
            ticks[task.name] = name to used
        }
        return ticks
    }

    /**
     * A pool's threads under one name: «DefaultDispatch», «OkHttp Dispatch», «hwuiTask1» → «hwuiTask». A name holding a host or a
     * URL (OkHttp names a thread after its call: «68.1.20:8096/...») is only «network call» — never a server's name in the log
     * (rule 4). Pure.
     */
    internal fun threadGroup(name: String): String {
        val n = name.trim()
        if (n.startsWith("WM.task")) return "WorkManager"
        if ('/' in n || '.' in n) return "network call"
        // A cut HTTP/2 task name keeps only the host's tail: «lehost1234 ping», «com[5] onStream».
        if (n.endsWith(" ping") || "onStream" in n || n.endsWith("Settings")) return "network call"
        // OkHttp renames a call's thread after its host («OkHttp nas ping»): only its own pools keep their name.
        if (n.startsWith("OkHttp ")) {
            val rest = n.removePrefix("OkHttp ").trim()
            if (!rest.all { it.isDigit() } && OKHTTP_POOLS.none { rest.startsWith(it) }) return "network call"
        }
        return n.trimEnd { it.isDigit() || it == '-' || it == '#' || it == ' ' || it == ':' }.ifEmpty { "?" }
    }

    private val OKHTTP_POOLS = listOf("Dispatch", "TaskRunner", "ConnectionPool")

    /** The busiest thread groups between two snapshots (thread id → group, ticks): «RenderThread=4.1s,DefaultDispatch=2.0s». Pure. */
    internal fun topThreads(now: Map<String, Pair<String, Long>>, before: Map<String, Pair<String, Long>>, tickMs: Double, n: Int = 5): String =
        now.entries
            .groupBy({ it.value.first }) { (it.value.second - (before[it.key]?.second ?: 0L)).coerceAtLeast(0L) }
            .mapValues { it.value.sum() }
            .filterValues { it > 0L }
            .entries.sortedByDescending { it.value }
            .take(n)
            .joinToString(",") { "${it.key}=${seconds((it.value * tickMs).toLong())}s" }
            .ifEmpty { "-" }

    /** The fields for the shared-log header (absolute, no deltas, nothing about playback). Never throws. */
    fun headerLine(context: Context): String = runCatching {
        val now = sample(context, SystemClock.elapsedRealtime(), playing = false, screenOn = null)
        stateFields(now) + totals(now)
    }.getOrDefault("?")

    private fun sample(context: Context, nowMs: Long, playing: Boolean, screenOn: Boolean?): Sample {
        val app = context.applicationContext
        val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val battery = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val plugged = battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        return Sample(
            elapsedMs = nowMs,
            processAgeMs = (nowMs - android.os.Process.getStartElapsedRealtime()).coerceAtLeast(0L),
            cpuMs = android.os.Process.getElapsedCpuTime(),
            batteryPct = if (level >= 0 && scale > 0) level * 100 / scale else -1,
            charging = plugged != 0,
            screenOn = screenOn ?: (pm?.isInteractive != false),
            playing = playing,
            network = networkKind(app),
            thermalStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) pm?.currentThermalStatus ?: -1 else -1,
            batterySaver = pm?.isPowerSaveMode == true,
        )
    }

    private fun networkKind(context: Context): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return "?"
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return "none"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cell"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "eth"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "bt"
            else -> "other"
        }
    }

    /**
     * The whole line, pure so a test can pin the format and the arithmetic. [previous] is the sample of the line
     * before this one ([previousEvent] its name): the CPU share is measured over THAT interval, so it describes the
     * phase that just ended (the interval that began with [previousEvent]).
     */
    internal fun formatLine(event: String, now: Sample, previous: Sample?, previousEvent: String?): String = buildString {
        append("POWER event=").append(event)
        append(" screen=").append(if (now.screenOn) "on" else "off")
        append(" playing=").append(if (now.playing) "yes" else "no")
        append(' ').append(stateFields(now))
        if (previous != null) {
            val wallMs = (now.elapsedMs - previous.elapsedMs).coerceAtLeast(0L)
            val cpuMs = (now.cpuMs - previous.cpuMs).coerceAtLeast(0L)
            append(" | since=").append(previousEvent ?: "?")
            append(" wall=").append(seconds(wallMs)).append("s")
            append(" cpu=+").append(seconds(cpuMs)).append("s")
            append(" (").append(cpuPercent(cpuMs, wallMs)).append("%)")
            if (previous.batteryPct >= 0 && now.batteryPct >= 0) {
                append(" dBatt=").append(now.batteryPct - previous.batteryPct).append("%")
            }
        } else {
            append(" |").append(totals(now))
        }
    }

    private fun stateFields(now: Sample): String =
        "batt=${if (now.batteryPct >= 0) "${now.batteryPct}%" else "?"}" +
            " chg=${if (now.charging) "yes" else "no"}" +
            " net=${now.network}" +
            " thermal=${now.thermalStatus}" +
            " saver=${if (now.batterySaver) "on" else "off"}"

    /** Whole-process totals: the only figure available for the first line of a process (no previous sample to subtract). */
    private fun totals(now: Sample): String =
        " cpuTotal=${seconds(now.cpuMs)}s processAge=${seconds(now.processAgeMs)}s (${cpuPercent(now.cpuMs, now.processAgeMs)}%)"

    /** CPU time as a percentage of ONE core's wall time over the interval (a busy 4-thread process can exceed 100). */
    internal fun cpuPercent(cpuMs: Long, wallMs: Long): String =
        if (wallMs <= 0L) "?" else String.format(Locale.US, "%.1f", cpuMs * 100.0 / wallMs)

    private fun seconds(ms: Long): String = String.format(Locale.US, "%.1f", ms / 1000.0)
}
