package iad1tya.echo.music.utils

import java.io.BufferedInputStream
import java.io.EOFException
import java.io.InputStream

/**
 * Registry row 1264 (owner, 2.0.72-beta19): «cuando Aura se cierra sola sin mostrar error, lee el informe del sistema
 * para saber exactamente dónde falló». His log only had `CRASH_NATIVE … status=6` (SIGABRT): where it died was missing.
 *
 * For a REASON_CRASH_NATIVE exit, Android 12+ hands the app its tombstone through
 * `ApplicationExitInfo.getTraceInputStream()` as a protobuf. This reads the few fields that say WHERE — the signal, the
 * abort message and the top frames of the crashing thread — with a hand-written reader (no protobuf dependency).
 *
 * Field numbers from AOSP `system/core/debuggerd/proto/tombstone.proto` (read 2026-12-14): Tombstone tid = 6,
 * signal_info = 10, abort_message = 14, threads = 16 (map<uint32, Thread>: key = 1, value = 2); Signal number = 1,
 * name = 2, code = 3, code_name = 4; Thread name = 2, current_backtrace = 4; BacktraceFrame rel_pc = 1,
 * function_name = 4, function_offset = 5, file_name = 6. Every other field is skipped unread.
 *
 * Bounded: at most [MAX_KEPT_BYTES] of the stream is held in memory and at most [MAX_SCANNED_BYTES] is read; it stops
 * as soon as it has the signal and the crashing thread. Never throws: anything unexpected yields null or what was read.
 * Nothing user-authored is written: the abort message goes through [sanitizeAbortMessage].
 */
internal object NativeTombstoneSummary {

    const val MAX_KEPT_BYTES = 512 * 1024
    const val MAX_SCANNED_BYTES = 4L * 1024 * 1024
    const val MAX_FRAMES = 12
    const val ABORT_MAX_CHARS = 200

    private const val TOMBSTONE_TID = 6
    private const val TOMBSTONE_SIGNAL = 10
    private const val TOMBSTONE_ABORT = 14
    private const val TOMBSTONE_THREADS = 16

    private const val WIRE_VARINT = 0
    private const val WIRE_FIXED64 = 1
    private const val WIRE_LEN = 2
    private const val WIRE_FIXED32 = 5

    private class Signal(val number: Long, val name: String, val code: Long, val codeName: String)

    private class Frame(val relPc: Long, val function: String, val offset: Long, val file: String)

    private class CrashThread(val name: String, val frames: List<Frame>, val totalFrames: Int)

    /** The summary block (4-space indented lines, ending in a newline), or null when the stream is not a tombstone. */
    fun summarize(input: InputStream): String? = runCatching {
        var tid: Long? = null
        var signal: Signal? = null
        var abort: String? = null
        var crashThread: CrashThread? = null
        val unmatched = ArrayList<ByteArray>()
        var kept = 0
        // A cut or malformed stream ends the scan; whatever was read before it is still reported.
        runCatching {
            val stream = CountingStream(BufferedInputStream(input))
            while ((signal == null || crashThread == null) && stream.count < MAX_SCANNED_BYTES) {
                val tag = stream.readVarintOrNull() ?: break
                val field = (tag ushr 3).toInt()
                when ((tag and 7).toInt()) {
                    WIRE_VARINT -> {
                        val value = stream.readVarint()
                        if (field == TOMBSTONE_TID) tid = value
                    }
                    WIRE_FIXED64 -> stream.skipFully(8)
                    WIRE_FIXED32 -> stream.skipFully(4)
                    WIRE_LEN -> {
                        val length = stream.readVarint()
                        if (length < 0 || stream.count + length > MAX_SCANNED_BYTES) break
                        val wanted = field == TOMBSTONE_SIGNAL || field == TOMBSTONE_ABORT || field == TOMBSTONE_THREADS
                        if (!wanted || length > MAX_KEPT_BYTES - kept) {
                            stream.skipFully(length)
                            continue
                        }
                        val bytes = stream.readFully(length.toInt())
                        when (field) {
                            TOMBSTONE_SIGNAL -> {
                                kept += bytes.size
                                signal = runCatching { parseSignal(bytes) }.getOrNull()
                            }
                            TOMBSTONE_ABORT -> {
                                kept += bytes.size
                                abort = String(bytes, Charsets.UTF_8)
                            }
                            else -> {
                                val known = tid
                                if (known == null) {
                                    // tid normally precedes the threads (fields go out in number order); kept only if not.
                                    unmatched.add(bytes)
                                    kept += bytes.size
                                } else if (runCatching { threadKey(bytes) }.getOrNull() == known) {
                                    crashThread = runCatching { parseThreadEntry(bytes) }.getOrNull()
                                }
                            }
                        }
                    }
                    else -> break
                }
            }
        }
        val known = tid
        if (crashThread == null && known != null) {
            crashThread = unmatched.firstOrNull { runCatching { threadKey(it) }.getOrNull() == known }
                ?.let { runCatching { parseThreadEntry(it) }.getOrNull() }
        }
        format(signal ?: return@runCatching null, abort, crashThread)
    }.getOrNull()

    private fun format(signal: Signal, abort: String?, thread: CrashThread?): String? {
        // A stream that is not a tombstone (e.g. an old ANR text trace on the same record) can still decode as
        // "something"; only a real signal is reported.
        if (signal.number !in 1L..64L || !signal.name.startsWith("SIG")) return null
        val out = StringBuilder("    --- native crash (Android tombstone) ---\n")
        out.append("    signal ").append(signal.number).append(" (").append(printable(signal.name, 16)).append(')')
            .append(", code ").append(signal.code)
        if (signal.codeName.isNotBlank()) out.append(" (").append(printable(signal.codeName, 24)).append(')')
        out.append('\n')
        val cleanAbort = abort?.let { sanitizeAbortMessage(it) }
        if (!cleanAbort.isNullOrBlank()) out.append("    abort: ").append(cleanAbort).append('\n')
        if (thread == null) {
            out.append("    crashing thread: not found in the tombstone\n")
            return out.toString()
        }
        out.append("    crashing thread: ").append(printable(thread.name, 32).ifBlank { "?" }).append('\n')
        thread.frames.forEachIndexed { index, frame -> out.append("    ").append(formatFrame(index, frame)).append('\n') }
        if (thread.totalFrames > thread.frames.size) {
            out.append("    (+").append(thread.totalFrames - thread.frames.size).append(" more frames)\n")
        }
        return out.toString()
    }

    /** `#nn <lib file basename> <function>+<offset> (rel_pc 0x…)`. */
    private fun formatFrame(index: Int, frame: Frame): String {
        val number = index.toString().padStart(2, '0')
        val function = printable(frame.function, 120)
        val symbol = when {
            function.isEmpty() -> "???"
            frame.offset != 0L -> "$function+${frame.offset}"
            else -> function
        }
        return "#$number ${libraryName(frame.file)} $symbol (rel_pc 0x${java.lang.Long.toHexString(frame.relPc)})"
    }

    /** Only the file name: `/data/app/~~…/base.apk!libfoo.so` → `libfoo.so`, `/apex/…/libc.so` → `libc.so`. */
    private fun libraryName(path: String): String {
        val name = path.substringAfterLast('!').substringAfterLast('/')
        return printable(name, 64).ifBlank { "<unknown>" }
    }

    private val EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val URL_QUERY = Regex("(\\b[A-Za-z][A-Za-z0-9+.-]{0,15}://[^\\s?#\"'<>]*)[?#][^\\s\"'<>]*")
    private val PRIVATE_PATH = Regex(
        "/(?:data/user(?:_de)?/\\d+|data/data|data/media|storage|sdcard|mnt/media_rw|mnt/user)/[^\"'<>]+?(?=: |[\"'<>]|\\z)",
    )

    /** Quoted text: an ART/JNI abort (`string: '…'`, `java.lang.String "…"`) or a C++ `what()` can quote a song title. */
    private val QUOTED = Regex("'[^']*'|\"[^\"]*\"")
    private val PLACEHOLDER = Regex("<(?:path|email|query|text)>")
    private val UNCLOSED_QUOTE = Regex("(['\"])[^'\"]*\\z")

    /** The regexes below never see more than this, so a huge abort message costs nothing (row 1264, review). */
    const val ABORT_SCAN_MAX_CHARS = 4096

    /**
     * One line, no URL query, no private file path, no email, no quoted text, at most [ABORT_MAX_CHARS] characters. A
     * path in shared storage carries folder and file names (song titles), so the whole path goes, spaces included.
     */
    fun sanitizeAbortMessage(raw: String): String {
        var text = raw.take(ABORT_SCAN_MAX_CHARS).replace('\r', ' ').replace('\n', ' ').replace('\t', ' ')
        text = text.filter { it >= ' ' }
        text = EMAIL.replace(text, "<email>")
        text = URL_QUERY.replace(text, "$1?<query>")
        text = PRIVATE_PATH.replace(text, "<path>")
        text = QUOTED.replace(text) { match ->
            val inner = match.value.substring(1, match.value.length - 1)
            if (PLACEHOLDER.matches(inner)) match.value else "${match.value[0]}<text>${match.value[0]}"
        }
        // Cut at ABORT_SCAN_MAX_CHARS, a quote whose closing mark was past the cut still hides what follows it.
        if (raw.length > ABORT_SCAN_MAX_CHARS) text = UNCLOSED_QUOTE.replace(text, "$1<text>")
        text = text.trim()
        return if (text.length > ABORT_MAX_CHARS) text.take(ABORT_MAX_CHARS) + "…" else text
    }

    private fun printable(value: String, max: Int): String = value.filter { it >= ' ' && it != '\u007f' }.take(max)

    private fun parseSignal(bytes: ByteArray): Signal {
        val cursor = Cursor(bytes)
        var number = 0L
        var name = ""
        var code = 0L
        var codeName = ""
        while (cursor.hasMore()) {
            val tag = cursor.varint()
            val field = (tag ushr 3).toInt()
            val wire = (tag and 7).toInt()
            when {
                field == 1 && wire == WIRE_VARINT -> number = cursor.varint().toInt().toLong()
                field == 2 && wire == WIRE_LEN -> name = cursor.string()
                field == 3 && wire == WIRE_VARINT -> code = cursor.varint().toInt().toLong()
                field == 4 && wire == WIRE_LEN -> codeName = cursor.string()
                else -> cursor.skip(wire)
            }
        }
        return Signal(number, name, code, codeName)
    }

    /** The map key (field 1) of a `threads` entry: the thread's tid. */
    private fun threadKey(entry: ByteArray): Long? {
        val cursor = Cursor(entry)
        while (cursor.hasMore()) {
            val tag = cursor.varint()
            val wire = (tag and 7).toInt()
            if ((tag ushr 3).toInt() == 1 && wire == WIRE_VARINT) return cursor.varint()
            cursor.skip(wire)
        }
        return null
    }

    private fun parseThreadEntry(entry: ByteArray): CrashThread? {
        val cursor = Cursor(entry)
        while (cursor.hasMore()) {
            val tag = cursor.varint()
            val wire = (tag and 7).toInt()
            if ((tag ushr 3).toInt() == 2 && wire == WIRE_LEN) return parseThread(cursor.bytes())
            cursor.skip(wire)
        }
        return null
    }

    private fun parseThread(bytes: ByteArray): CrashThread {
        val cursor = Cursor(bytes)
        var name = ""
        val frames = ArrayList<Frame>(MAX_FRAMES)
        var total = 0
        while (cursor.hasMore()) {
            val tag = cursor.varint()
            val field = (tag ushr 3).toInt()
            val wire = (tag and 7).toInt()
            when {
                field == 2 && wire == WIRE_LEN -> name = cursor.string()
                field == 4 && wire == WIRE_LEN -> {
                    total++
                    if (frames.size < MAX_FRAMES) {
                        val frame = cursor.bytes()
                        runCatching { parseFrame(frame) }.getOrNull()?.let { frames.add(it) }
                    } else {
                        cursor.skip(wire)
                    }
                }
                else -> cursor.skip(wire)
            }
        }
        return CrashThread(name, frames, maxOf(total, frames.size))
    }

    private fun parseFrame(bytes: ByteArray): Frame {
        val cursor = Cursor(bytes)
        var relPc = 0L
        var function = ""
        var offset = 0L
        var file = ""
        while (cursor.hasMore()) {
            val tag = cursor.varint()
            val field = (tag ushr 3).toInt()
            val wire = (tag and 7).toInt()
            when {
                field == 1 && wire == WIRE_VARINT -> relPc = cursor.varint()
                field == 4 && wire == WIRE_LEN -> function = cursor.string()
                field == 5 && wire == WIRE_VARINT -> offset = cursor.varint()
                field == 6 && wire == WIRE_LEN -> file = cursor.string()
                else -> cursor.skip(wire)
            }
        }
        return Frame(relPc, function, offset, file)
    }

    /** Protobuf reader over one already bounded message. Throws on malformed input; callers wrap it. */
    private class Cursor(private val data: ByteArray) {
        private var pos = 0

        fun hasMore(): Boolean = pos < data.size

        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (shift < 64) {
                if (pos >= data.size) throw EOFException()
                val b = data[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
            throw IllegalStateException("varint too long")
        }

        fun bytes(): ByteArray {
            val length = varint()
            if (length < 0 || length > data.size - pos) throw EOFException()
            val out = data.copyOfRange(pos, pos + length.toInt())
            pos += length.toInt()
            return out
        }

        fun string(): String = String(bytes(), Charsets.UTF_8)

        fun skip(wire: Int) {
            when (wire) {
                WIRE_VARINT -> varint()
                WIRE_FIXED64 -> advance(8)
                WIRE_LEN -> {
                    val length = varint()
                    if (length < 0 || length > data.size - pos) throw EOFException()
                    advance(length.toInt())
                }
                WIRE_FIXED32 -> advance(4)
                else -> throw IllegalStateException("unsupported wire type $wire")
            }
        }

        private fun advance(n: Int) {
            if (n > data.size - pos) throw EOFException()
            pos += n
        }
    }

    /** Top-level reader straight off the stream, counting every byte it consumes. */
    private class CountingStream(private val input: InputStream) {
        var count = 0L
            private set

        fun readVarintOrNull(): Long? {
            val first = input.read()
            if (first < 0) return null
            count++
            return continueVarint(first)
        }

        fun readVarint(): Long {
            val first = input.read()
            if (first < 0) throw EOFException()
            count++
            return continueVarint(first)
        }

        private fun continueVarint(first: Int): Long {
            var result = (first and 0x7F).toLong()
            if (first and 0x80 == 0) return result
            var shift = 7
            while (shift < 64) {
                val b = input.read()
                if (b < 0) throw EOFException()
                count++
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
            throw IllegalStateException("varint too long")
        }

        fun readFully(length: Int): ByteArray {
            val out = ByteArray(length)
            var read = 0
            while (read < length) {
                val n = input.read(out, read, length - read)
                if (n < 0) throw EOFException()
                read += n
            }
            count += length
            return out
        }

        fun skipFully(length: Long) {
            var left = length
            while (left > 0) {
                val skipped = input.skip(left)
                if (skipped > 0) {
                    left -= skipped
                } else {
                    if (input.read() < 0) throw EOFException()
                    left--
                }
            }
            count += length
        }
    }
}
