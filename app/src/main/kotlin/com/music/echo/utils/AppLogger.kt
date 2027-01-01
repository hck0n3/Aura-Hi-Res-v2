package iad1tya.echo.music.utils

import android.content.Context
import android.util.Log
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Persistent app logging for the in-app Logs screen and shareable diagnostics.
 *
 * Plants a Timber [Timber.Tree] that appends INFO+ entries to `filesDir/logs/app.log`,
 * rotating to a single `app.log.1` backup once the file passes [MAX_SIZE]. The crash
 * handler additionally writes the last crash to `last_crash.txt`.
 *
 * Lines are BUFFERED (registry row 731): the file is opened once per [FLUSH_EVERY_LINES] lines or
 * [FLUSH_DELAY_MS] after the first unwritten one, not once per line. Readers ([readRecentLog], the
 * share bundle, the diagnostics upload) and the crash / restart / background paths flush first, so
 * what they see or leave behind is complete. Only a kill the app never hears about (the system's)
 * can lose the last [FLUSH_DELAY_MS] at most.
 */
object AppLogger {

    // 512 KB per file, one backup kept: ~1 MB of history in what the user shares (plan B3, row 329).
    // Was 256 KB; with the noise cut in row 328 the same space already held more, and doubling it keeps
    // a whole listening session for the next report. The Logs SCREEN shows only the tail (see
    // [SCREEN_TAIL_CHARS]) so the bigger file never lands in one Text; Share always sends it whole.
    private const val MAX_SIZE = 512 * 1024

    /** How much of the app log the Logs screen renders and Copy takes; Share sends everything. */
    const val SCREEN_TAIL_CHARS = 160 * 1024
    private const val MAX_EXIT_REASONS_SIZE = 128 * 1024 // 128 KB, oldest entries dropped
    private val timestampFormat = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    // Chosen for this change, not measured: a burst (a resolve, a failing song) costs one file open per 32 lines, and a quiet
    // line waits at most 2 s. The timer exists only while a line is waiting — nothing wakes up while nothing is logged.
    private const val FLUSH_EVERY_LINES = 32
    private const val FLUSH_DELAY_MS = 2_000L

    /** Longest a reader or the crash path waits for the writer; past it they go on with what is on disk. */
    private const val FLUSH_WAIT_MS = 500L

    @Volatile
    private var ioThread: Thread? = null
    private val ioExecutor = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "AppLogger-io").also { ioThread = it }
    }

    // Touched ONLY on [ioExecutor]'s thread.
    private val pending = LogLineBuffer(FLUSH_EVERY_LINES)
    private var pendingContext: Context? = null
    private var flushScheduled = false

    private fun logDir(context: Context): File =
        File(context.filesDir, "logs").apply { mkdirs() }

    fun logFile(context: Context): File = File(logDir(context), "app.log")
    fun backupFile(context: Context): File = File(logDir(context), "app.log.1")
    fun crashFile(context: Context): File = File(logDir(context), "last_crash.txt")

    /**
     * Android's own record of why previous processes died (low memory / ANR / native crash / …),
     * written by [ExitReasonReporter]. Kept in its OWN file, not in `app.log`: a system kill leaves
     * no Java throwable, so this is the only trace of it, and it must not be rotated away by a
     * chatty playback session.
     */
    fun exitReasonsFile(context: Context): File = File(logDir(context), "exit_reasons.txt")

    /** Plant the file tree (call once at startup, in addition to the debug tree). */
    fun plant(context: Context) {
        Timber.plant(FileTree(context.applicationContext))
    }

    /**
     * Recent log text (backup + current), newest at the bottom. Empty string if none.
     *
     * Re-scrubbed on the way OUT as well as on the way in. Writes are redacted from this build on, but
     * a customer who updates still carries an `app.log` written by an older build that predates the
     * chokepoint — and that file is exactly what they are about to send. Reading is already off the
     * main thread at every call site.
     */
    fun readRecentLog(context: Context): String = LogRedaction.redact(
        buildString {
            flushBlocking()
            val backup = backupFile(context)
            val current = logFile(context)
            runCatching { if (backup.exists()) append(backup.readText()) }
            runCatching { if (current.exists()) append(current.readText()) }
        }
    )

    fun readLastCrash(context: Context): String = LogRedaction.redact(
        runCatching { crashFile(context).takeIf { it.exists() }?.readText() }.getOrNull().orEmpty()
    )

    fun writeCrash(context: Context, text: String) {
        // Synchronous on purpose — the caller is the uncaught handler and the process is about to be
        // killed, so an executor hand-off would lose the report. Redacted here rather than at the call
        // site so no future crash-report field can leak by being added upstream.
        runCatching { crashFile(context).writeText(LogRedaction.redact(text)) }
    }

    /** System-exit records, oldest at the top. Empty string if none. */
    fun readExitReasons(context: Context): String = LogRedaction.redact(
        runCatching { exitReasonsFile(context).takeIf { it.exists() }?.readText() }.getOrNull().orEmpty()
    )

    /**
     * Full shareable diagnostics: header + last crash + app log + system exits + recent playback
     * log (in-memory). Used by feedback email, crash share, and Logs ▸ Share so every report
     * carries every log type the owner needs to diagnose "si o no" without asking the user to
     * open three tabs.
     *
     * Still redacted via [LogRedaction] on every section. Never includes song titles/artists or
     * account cookies.
     */
    fun buildFullShareBundle(
        context: Context,
        reason: String = "shared diagnostics",
        prepend: String? = null,
    ): String = buildString {
        if (!prepend.isNullOrBlank()) {
            append(prepend.trimEnd())
            appendLine()
            appendLine()
        }
        append(DiagnosticHeader.build(context, reason))
        appendLine()

        val crash = readLastCrash(context)
        if (crash.isNotBlank()) {
            appendLine("--- LAST CRASH ---")
            appendLine(crash)
            appendLine()
        }

        val appLog = readRecentLog(context)
        if (appLog.isNotBlank()) {
            appendLine("--- APP LOG (recent) ---")
            appendLine(appLog)
            appendLine()
        }

        val exits = readExitReasons(context)
        if (exits.isNotBlank()) {
            appendLine("--- SYSTEM EXITS ---")
            appendLine(exits)
            appendLine()
        }

        val playback = PlaybackLogManager.formatRecent(80)
        if (playback.isNotBlank()) {
            appendLine("--- PLAYBACK LOG (recent, in-memory) ---")
            // These entries live in RAM and never passed the write chokepoint in [append], so they
            // are scrubbed HERE like every other section. A "Playback failed" entry carries the
            // exception message, and an IOException from a stream request embeds the whole URL —
            // including its pot/sig query parameters (see LogRedaction.QUERY_PARAM).
            append(LogRedaction.redact(playback))
        }
    }

    /**
     * Writes the [DiagnosticHeader] block into `app.log` once per launch.
     *
     * Two jobs. It makes the log self-describing — build, flavor, device, battery saver and the
     * behaviour-changing settings, so the owner is not guessing at line one — and it marks where each
     * process START is, which is itself the answer to "se cerró sola": two headers with no shutdown
     * between them means the process died and came back.
     *
     * Called after settings load (not from `onCreate`) so the settings half is populated rather than
     * "not read yet".
     */
    fun logSessionHeader(context: Context) {
        append(context, "\n" + DiagnosticHeader.build(context, "session start") )
    }

    /**
     * Appends already-formatted system-exit lines. Grows by a few lines per app start at most (and
     * usually not at all), so instead of the app.log rotate-to-backup scheme it simply drops the
     * oldest half once past [MAX_EXIT_REASONS_SIZE] — the recent kills are the ones being diagnosed.
     */
    fun appendExitReasons(context: Context, text: String, onWritten: () -> Unit = {}) {
        if (text.isEmpty()) return
        ioExecutor.execute {
            runCatching {
                val file = exitReasonsFile(context)
                if (file.exists() && file.length() > MAX_EXIT_REASONS_SIZE) {
                    val kept = file.readText().takeLast(MAX_EXIT_REASONS_SIZE / 2).substringAfter('\n')
                    file.writeText(kept)
                }
                // An ANR trace is the one exit record that carries app-authored strings (thread names,
                // frames), so it goes through the same scrub as everything else.
                file.appendText(LogRedaction.redact(text))
            }.onSuccess {
                // Runs on the executor thread, AFTER the bytes are on disk. The caller advances its
                // "already imported" watermark here, so a process death between the enqueue and the
                // write can never lose records by marking them seen without having stored them.
                runCatching { onWritten() }
            }
        }
    }

    fun clear(context: Context) {
        ioExecutor.execute {
            runCatching {
                // Lines logged before «Borrar» go with the files instead of reappearing on the next flush.
                pending.drain()
                logFile(context).delete()
                backupFile(context).delete()
                crashFile(context).delete()
                exitReasonsFile(context).delete()
                logFile(context).resolveSibling(iad1tya.echo.music.playback.audio.DjMixTape.FILE_NAME).delete() // row 2404
                // Reset the import watermark TOO. Android still holds ~16 exit records; without this
                // reset, deleting the file destroyed the only copy of the data this feature exists to
                // capture, permanently and with no confirmation. Re-importing on the next launch is
                // harmless — the batch is labelled as pre-existing history.
                ExitReasonReporter.resetWatermark(context)
            }
        }
    }

    /**
     * THE PRIVACY CHOKEPOINT. Every byte that reaches `app.log` passes through here, so redaction is
     * applied once, on the IO executor (never on the caller's thread), and cannot be forgotten by a
     * future call site the way [iad1tya.echo.music.utils.potoken.PoTokenWebView] once forgot it.
     */
    private fun append(context: Context, line: String) {
        ioExecutor.execute {
            runCatching {
                val redacted = LogRedaction.redact(line)
                pendingContext = context
                if (pending.add(redacted)) writePending() else scheduleFlush()
            }
        }
    }

    /** Runs on [ioExecutor]: one timer per burst, so a quiet log never keeps a wake-up scheduled. */
    private fun scheduleFlush() {
        if (flushScheduled) return
        flushScheduled = true
        ioExecutor.schedule(Runnable {
            flushScheduled = false
            runCatching { writePending() }
        }, FLUSH_DELAY_MS, TimeUnit.MILLISECONDS)
    }

    /** Runs on [ioExecutor]. One open/append/close for everything waiting, rotating first exactly as one line used to. */
    private fun writePending() {
        if (pending.isEmpty()) return
        val context = pendingContext ?: return
        val text = pending.drain()
        val file = logFile(context)
        if (file.exists() && file.length() > MAX_SIZE) {
            val backup = backupFile(context)
            backup.delete()
            file.renameTo(backup)
        }
        file.appendText(text)
    }

    /** Writes the waiting lines soon, without waiting for them (the app going to the background). */
    fun flush() {
        runCatching { ioExecutor.execute { runCatching { writePending() } } }
    }

    /**
     * Writes the waiting lines and waits for them, at most [FLUSH_WAIT_MS]: before the log is read, shared or uploaded, and
     * before the process is killed on purpose (crash handler, restore restart). Everything logged before this call is queued
     * ahead of the write on the same single thread, so it lands in the file. On the writer's own thread it writes inline.
     */
    fun flushBlocking() {
        if (Thread.currentThread() === ioThread) {
            runCatching { writePending() }
            return
        }
        runCatching {
            ioExecutor.submit(Runnable { runCatching { writePending() } }).get(FLUSH_WAIT_MS, TimeUnit.MILLISECONDS)
        }
    }

    /** Full-stack-trace emission state for one distinct fault. */
    private class TraceState(var lastFullMs: Long, var repeats: Int)

    /**
     * Faults whose FULL stack trace was recently written. Bounded LRU; eviction only ever causes one
     * extra full trace, never a lost one.
     */
    private val traceSeen = object : LinkedHashMap<String, TraceState>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TraceState>?) = size > 32
    }

    /** One full trace per distinct fault per minute; repeats collapse to a counted one-liner. */
    private const val TRACE_REPEAT_WINDOW_MS = 60_000L

    private class FileTree(private val context: Context) : Timber.Tree() {
        override fun isLoggable(tag: String?, priority: Int): Boolean = priority >= Log.INFO

        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            val level = when (priority) {
                Log.INFO -> "I"
                Log.WARN -> "W"
                Log.ERROR -> "E"
                Log.ASSERT -> "A"
                else -> "D"
            }
            val ts = timestampFormat.format(Date())
            // Row 730: a line written within ActionLog.JOIN_WINDOW_MS of a tap names it (` a=<n>`); the ACT line already does.
            val action = if (tag == ActionLog.TAG) "" else ActionLog.correlationSuffix()
            val builder = StringBuilder()
                .append(ts).append(' ').append(level).append('/')
                .append(tag ?: "App").append(": ").append(message).append(action).append('\n')
            // COLLAPSE REPEATED STACK TRACES. A full trace is 15-40 lines (~2 KB), and the stream
            // resolver logs one per failing client inside a fallback loop of 11 clients that the whole
            // resolve retries ~3 times — up to ~130 KB for ONE unplayable song, against a 256 KB cap.
            // A single failing song could therefore rotate the entire log away, destroying every
            // RESOLVE_TIMING / CROSSFADE_TRACE / NO_REPEAT line in it at exactly the moment the user
            // decides to file a report: the traces built for diagnosis were being erased by the failure
            // they exist to diagnose. Fixed HERE rather than at the noisy call sites so it also covers
            // the ones this agent must not edit (MusicService logs the whole media3 cause chain twice
            // per player error, and its retry ladder re-enters that path every few seconds).
            //
            // The FIRST occurrence of each distinct fault still gets its complete trace — nothing is
            // lost, the repeats are counted, and the count is itself the useful signal ("this failed
            // 47 times" vs "once").
            if (t != null) {
                val signature = runCatching { exceptionSignature(t) }.getOrDefault(t.javaClass.name)
                val now = android.os.SystemClock.elapsedRealtime()
                var writeFull = false
                var repeats = 0
                synchronized(traceSeen) {
                    val state = traceSeen[signature]
                    if (state == null || now - state.lastFullMs > TRACE_REPEAT_WINDOW_MS) {
                        repeats = state?.repeats ?: 0
                        traceSeen[signature] = TraceState(now, 0)
                        writeFull = true
                    } else {
                        state.repeats++
                        repeats = state.repeats
                    }
                }
                if (writeFull) {
                    if (repeats > 0) {
                        builder.append("    (identical trace suppressed ").append(repeats)
                            .append(" times since the last one)\n")
                    }
                    builder.append(Log.getStackTraceString(t)).append('\n')
                } else {
                    // One line instead of ~2 KB. Keeps the exception identity so the entry is still
                    // attributable, and points at the full trace already in the file above.
                    builder.append("    ").append(t.toString().take(200))
                        .append("  [full trace already logged; repeat #").append(repeats).append("]\n")
                }
            }
            append(context, builder.toString())
        }
    }
}
