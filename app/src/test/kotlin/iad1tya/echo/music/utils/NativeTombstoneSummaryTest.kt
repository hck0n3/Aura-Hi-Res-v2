package iad1tya.echo.music.utils

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1264 (owner, 2.0.72-beta19): a native crash (`CRASH_NATIVE status=6`) must say WHERE it died. The tombstone
 * Android hands over for REASON_CRASH_NATIVE is read with a hand-written protobuf reader; field numbers from AOSP
 * `system/core/debuggerd/proto/tombstone.proto`. The fixtures below are built by hand with that schema (no real tombstone,
 * so no user data).
 */
class NativeTombstoneSummaryTest {

    // --- minimal protobuf writer, enough for the fields the reader needs ---
    private fun varint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        while (true) {
            if (v and 0x7FL.inv() == 0L) {
                out.write(v.toInt())
                return
            }
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
    }

    private fun msg(block: ByteArrayOutputStream.() -> Unit): ByteArray = ByteArrayOutputStream().apply(block).toByteArray()
    private fun ByteArrayOutputStream.int(field: Int, value: Long) { varint(this, (field shl 3).toLong()); varint(this, value) }
    private fun ByteArrayOutputStream.bytes(field: Int, value: ByteArray) {
        varint(this, ((field shl 3) or 2).toLong()); varint(this, value.size.toLong()); write(value)
    }
    private fun ByteArrayOutputStream.str(field: Int, value: String) = bytes(field, value.toByteArray())

    private fun frame(relPc: Long, function: String, offset: Long, file: String) = msg {
        int(1, relPc); int(2, relPc + 0x7000000000L); int(3, 0x7fff0000L)
        str(4, function); int(5, offset); str(6, file); int(7, 0); str(8, "0123456789abcdef")
    }

    private fun thread(id: Int, name: String, frames: List<ByteArray>, registers: Int = 0) = msg {
        int(1, id.toLong()); str(2, name)
        repeat(registers) { bytes(3, msg { str(1, "x$it"); int(2, 0x1234L) }) }
        str(7, "note")
        frames.forEach { bytes(4, it) }
    }

    private fun entry(tid: Int, thread: ByteArray) = msg { int(1, tid.toLong()); bytes(2, thread) }

    private val signal = msg { int(1, 6); str(2, "SIGABRT"); int(3, -1L); str(4, "SI_QUEUE"); int(5, 1) }

    private val crashFrames = listOf(frame(0x5e2f8, "abort", 164, "/apex/com.android.runtime/lib64/bionic/libc.so")) +
        (1..13).map { frame(0x1000L * it, "Player::step$it()", it.toLong(), "/data/app/~~abc==/iad1tya.aura.music-x==/base.apk!libsuperpowered-bridge.so") }

    private fun tombstone(threadsFirst: Boolean = false, abort: String = "FORTIFY: pthread_mutex_lock called on a destroyed mutex") = msg {
        val threads = listOf(
            entry(100, thread(100, "main", listOf(frame(0x10, "epoll_wait", 8, "/apex/x/libc.so")))),
            entry(4242, thread(4242, "ExoPlayer:Playb", crashFrames, registers = 30)),
        )
        if (threadsFirst) threads.forEach { bytes(16, it) }
        int(1, 1); str(2, "google/device/fingerprint"); int(5, 100); int(6, 4242); int(7, 10123)
        str(9, "iad1tya.aura.music")
        bytes(10, signal)
        str(14, abort)
        if (!threadsFirst) threads.forEach { bytes(16, it) }
        bytes(17, msg { int(1, 0x1000); str(7, "/data/app/base.apk") })
        bytes(18, msg { str(1, "main"); bytes(2, msg { str(5, "tag"); str(6, "some logcat line") }) })
    }

    @Test
    fun `signal, abort message, crashing thread and its top 12 frames`() {
        val out = NativeTombstoneSummary.summarize(ByteArrayInputStream(tombstone()))!!
        val lines = out.lines().filter { it.isNotEmpty() }
        assertTrue(out, out.startsWith("    --- native crash (Android tombstone) ---\n"))
        assertTrue(out, "    signal 6 (SIGABRT), code -1 (SI_QUEUE)" in lines)
        assertTrue(out, "    abort: FORTIFY: pthread_mutex_lock called on a destroyed mutex" in lines)
        assertTrue(out, "    crashing thread: ExoPlayer:Playb" in lines)
        assertTrue(out, "    #00 libc.so abort+164 (rel_pc 0x5e2f8)" in lines)
        assertTrue(out, "    #01 libsuperpowered-bridge.so Player::step1()+1 (rel_pc 0x1000)" in lines)
        assertTrue(out, "    #11 libsuperpowered-bridge.so Player::step11()+11 (rel_pc 0xb000)" in lines)
        assertFalse(out, out.contains("#12"))
        assertTrue(out, "    (+2 more frames)" in lines)
        // Only the crashing thread, and nothing from the command line, mappings or logcat.
        assertFalse(out, out.contains("epoll_wait"))
        assertFalse(out, out.contains("iad1tya.aura.music"))
        assertFalse(out, out.contains("logcat"))
        assertFalse(out, out.contains("/data/app"))
        assertTrue(out, out.endsWith("\n"))
    }

    @Test
    fun `threads written before the tid are still matched`() {
        val out = NativeTombstoneSummary.summarize(ByteArrayInputStream(tombstone(threadsFirst = true)))!!
        assertTrue(out, out.contains("crashing thread: ExoPlayer:Playb"))
        assertTrue(out, out.contains("#00 libc.so abort+164 (rel_pc 0x5e2f8)"))
    }

    @Test
    fun `a cut stream still reports the signal it read`() {
        val full = tombstone()
        val signalEnd = full.indexOfSequence(signal) + signal.size
        val out = NativeTombstoneSummary.summarize(ByteArrayInputStream(full.copyOf(signalEnd + 5)))!!
        assertTrue(out, out.contains("signal 6 (SIGABRT)"))
        assertTrue(out, out.contains("crashing thread: not found in the tombstone"))
    }

    @Test
    fun `what is not a tombstone gives nothing`() {
        assertNull(NativeTombstoneSummary.summarize(ByteArrayInputStream(ByteArray(0))))
        val anrText = "\n----- pid 4242 at 2026-12-14 -----\nCmd line: iad1tya.aura.music\n\"main\" prio=5 tid=1 Blocked\n"
        assertNull(NativeTombstoneSummary.summarize(ByteArrayInputStream(anrText.toByteArray())))
        assertNull(NativeTombstoneSummary.summarize(ByteArrayInputStream(ByteArray(4096) { 0xFF.toByte() })))
        assertNull(NativeTombstoneSummary.summarize(failingStream()))
    }

    @Test
    fun `stops reading once it has the signal and the crashing thread`() {
        val head = tombstone()
        var served = 0L
        val endless = object : InputStream() {
            override fun read(): Int {
                served++
                return if (served <= head.size) head[(served - 1).toInt()].toInt() and 0xFF else 0x7F // anything after it
            }
        }
        val out = NativeTombstoneSummary.summarize(endless)!!
        assertTrue(out, out.contains("crashing thread: ExoPlayer:Playb"))
        assertTrue("read $served bytes", served < head.size + 64 * 1024)
    }

    @Test
    fun `an endless stream is never read past the scan cap`() {
        var served = 0L
        val zeros = object : InputStream() {
            override fun read(): Int { served++; return 0 } // field 0, varint 0, forever
        }
        assertNull(NativeTombstoneSummary.summarize(zeros))
        assertTrue("read $served bytes", served <= NativeTombstoneSummary.MAX_SCANNED_BYTES + 64 * 1024)
    }

    @Test
    fun `a thread entry over the memory cap is skipped, not kept`() {
        val huge = msg {
            int(6, 4242)
            bytes(10, signal)
            bytes(16, entry(4242, thread(4242, "big", listOf(frame(1, "f", 0, "/x/liba.so")), registers = 80_000)))
        }
        assertTrue(huge.size > NativeTombstoneSummary.MAX_KEPT_BYTES)
        val out = NativeTombstoneSummary.summarize(ByteArrayInputStream(huge))!!
        assertTrue(out, out.contains("crashing thread: not found in the tombstone"))
    }

    @Test
    fun `abort message is one short line with no query, private path or email`() {
        val clean = NativeTombstoneSummary.sanitizeAbortMessage(
            "open failed\nhttps://rr1.googlevideo.com/videoplayback?expire=1&sig=SECRET&pot=TOKEN for " +
                "'/storage/emulated/0/Music/My Artist - My Song.flac': EACCES by someone@example.com " +
                "and /data/user/0/iad1tya.aura.music/files/x y.db",
        )
        assertFalse(clean, clean.contains('\n'))
        assertFalse(clean, clean.contains("SECRET"))
        assertFalse(clean, clean.contains("TOKEN"))
        assertFalse(clean, clean.contains("expire"))
        assertFalse(clean, clean.contains("My Song"))
        assertFalse(clean, clean.contains("My Artist"))
        assertFalse(clean, clean.contains("someone"))
        assertFalse(clean, clean.contains("x y.db"))
        assertTrue(clean, clean.contains("https://rr1.googlevideo.com/videoplayback?<query>"))
        assertTrue(clean, clean.contains("<path>"))
        assertTrue(clean, clean.contains("EACCES"))

        val long = NativeTombstoneSummary.sanitizeAbortMessage("a".repeat(500))
        assertEquals(NativeTombstoneSummary.ABORT_MAX_CHARS + 1, long.length)
        assertTrue(long.endsWith("…"))
    }

    @Test
    fun `quoted text in the abort message is never written - review of row 1264`() {
        val clean = NativeTombstoneSummary.sanitizeAbortMessage(
            "JNI DETECTED ERROR IN APPLICATION: input is not valid Modified UTF-8: illegal start byte 0xf0\n" +
                "    string: 'Mi Canción Favorita 🎵'\n    in call to NewStringUTF from java.lang.String \"Otro Título\" " +
                "terminating due to uncaught exception: std::runtime_error: \"Artista - Canción\"",
        )
        assertFalse(clean, clean.contains("Canción"))
        assertFalse(clean, clean.contains("Título"))
        assertFalse(clean, clean.contains("Artista"))
        assertTrue(clean, clean.contains("string: '<text>'"))
        assertTrue(clean, clean.contains("java.lang.String \"<text>\""))
        assertTrue(clean, clean.startsWith("JNI DETECTED ERROR IN APPLICATION"))
    }

    @Test
    fun `a huge abort message is cut before any regex runs - review of row 1264`() {
        val huge = "a".repeat(NativeTombstoneSummary.MAX_KEPT_BYTES)
        val started = System.nanoTime()
        val clean = NativeTombstoneSummary.sanitizeAbortMessage(huge)
        val ms = (System.nanoTime() - started) / 1_000_000
        assertEquals(NativeTombstoneSummary.ABORT_MAX_CHARS + 1, clean.length)
        assertTrue("took $ms ms", ms < 2_000)
        val src = read("app/src/main/kotlin/com/music/echo/utils/NativeTombstoneSummary.kt")
            .substringAfter("fun sanitizeAbortMessage(raw: String): String {")
        assertTrue(src, src.trimStart().startsWith("var text = raw.take(ABORT_SCAN_MAX_CHARS)"))
        assertTrue(src.indexOf("raw.take(ABORT_SCAN_MAX_CHARS)") < src.indexOf("EMAIL.replace"))

        val cutQuote = NativeTombstoneSummary.sanitizeAbortMessage("JNI string: 'Mi Canción " + "x".repeat(5000) + "'")
        assertFalse(cutQuote, cutQuote.contains("Canción"))
        assertTrue(cutQuote, cutQuote.startsWith("JNI string: '<text>"))
    }

    @Test
    fun `abort message in the tombstone goes through the sanitizer`() {
        val out = NativeTombstoneSummary.summarize(
            ByteArrayInputStream(tombstone(abort = "bad file '/storage/emulated/0/Music/Secret Title.mp3'")),
        )!!
        assertFalse(out, out.contains("Secret Title"))
        assertTrue(out, out.contains("abort: bad file '<path>'"))
    }

    // --- source pins: the reporter really runs this, once per record, and the reader keeps the AOSP field numbers ---

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun read(path: String): String {
        val f = File(root, path)
        assertTrue("$path moved: update this test", f.isFile)
        return f.readText()
    }

    @Test
    fun `ExitReasonReporter reads the tombstone of every new CRASH_NATIVE record and logs it at WARN`() {
        val src = read("app/src/main/kotlin/com/music/echo/utils/ExitReasonReporter.kt")
        val formatRecord = src.substringAfter("private fun formatRecord(").substringBefore("return builder.toString()")
        val branch = formatRecord.substringAfter("if (info.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) {", "")
        assertTrue("formatRecord must branch on REASON_CRASH_NATIVE", branch.isNotEmpty())
        assertTrue(branch, branch.substringBefore("}.onFailure").contains("readNativeTombstone(info)"))
        assertTrue(branch, branch.contains("builder.append(it)"))
        assertTrue(branch, branch.contains("Timber.w(\"CRASH_NATIVE"))
        // Inside formatRecord's runCatching, so a bad tombstone can never cost the record or the launch.
        assertTrue(formatRecord.trimStart().startsWith("info: ApplicationExitInfo"))
        assertTrue(formatRecord.contains("runCatching {"))

        val reader = src.substringAfter("private fun readNativeTombstone(", "")
            .substringBefore("private fun appendStuckThreads")
        assertTrue("readNativeTombstone missing", reader.isNotEmpty())
        assertTrue(reader, reader.contains("= runCatching {"))
        assertTrue(reader, reader.contains("Build.VERSION.SDK_INT < Build.VERSION_CODES.S"))
        assertTrue(reader, reader.contains("stream.use { NativeTombstoneSummary.summarize(it) }"))
        assertTrue(reader, reader.contains(".getOrNull()"))
    }

    @Test
    fun `native crashes listed before this update get their tombstone read once - review of row 1264`() {
        val src = read("app/src/main/kotlin/com/music/echo/utils/ExitReasonReporter.kt")
        val collect = src.substringAfter("private fun collectInternal(").substringBefore("val prefs =")
        // Before the early return on an empty list, so the one-time pass is always marked done on the first start.
        assertTrue(collect, collect.contains("runCatching { rereadListedNativeCrashesOnce(context, records) }"))
        assertTrue(collect.indexOf("rereadListedNativeCrashesOnce") < collect.indexOf("if (records.isEmpty()) return"))

        val once = src.substringAfter("private fun rereadListedNativeCrashesOnce(", "").substringBefore("fun resetWatermark")
        assertTrue("rereadListedNativeCrashesOnce missing", once.isNotEmpty())
        assertTrue(once, once.contains("if (prefs.getBoolean(KEY_TOMBSTONE_REREAD_DONE, false)) return"))
        assertTrue(once, once.contains("it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE && it.timestamp <= lastSeen"))
        assertTrue(once, once.contains("readNativeTombstone(info)"))
        assertTrue(once, once.contains("Timber.w(\"CRASH_NATIVE"))
        // Marked done only once the summaries are on disk (or when there was nothing to write).
        assertTrue(once, once.contains("AppLogger.appendExitReasons(context, text) { markDone() }"))
        assertTrue(once, once.contains("putBoolean(KEY_TOMBSTONE_REREAD_DONE, true)"))
        // The exit line itself is not repeated: no formatRecord here.
        assertFalse(once, once.contains("formatRecord("))
        assertTrue(src.contains("KEY_TOMBSTONE_REREAD_DONE = \"exit_reasons_tombstone_reread_1264\""))
    }

    @Test
    fun `reader keeps the AOSP tombstone field numbers and its bounds`() {
        val src = read("app/src/main/kotlin/com/music/echo/utils/NativeTombstoneSummary.kt")
        for (pin in listOf(
            "TOMBSTONE_TID = 6", "TOMBSTONE_SIGNAL = 10", "TOMBSTONE_ABORT = 14", "TOMBSTONE_THREADS = 16",
            "MAX_KEPT_BYTES = 512 * 1024", "MAX_FRAMES = 12", "ABORT_MAX_CHARS = 200",
        )) assertTrue(pin, src.contains(pin))
        assertEquals(12, NativeTombstoneSummary.MAX_FRAMES)
    }

    private fun failingStream() = object : InputStream() {
        override fun read(): Int = throw java.io.IOException("boom")
    }

    private fun ByteArray.indexOfSequence(needle: ByteArray): Int {
        outer@ for (i in 0..size - needle.size) {
            for (j in needle.indices) if (this[i + j] != needle[j]) continue@outer
            return i
        }
        error("not found")
    }
}
