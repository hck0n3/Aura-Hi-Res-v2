package iad1tya.echo.music.localmedia

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.util.Base64

/** Row 2321: the details of a song the user can correct, as the file itself says them. */
enum class TagField { TITLE, ARTIST, ALBUM_ARTIST, ALBUM, YEAR, GENRE, TRACK, DISC }

/** A new front cover: the bytes of a JPEG or a PNG. */
class TagCover(val bytes: ByteArray, val png: Boolean, val width: Int = 0, val height: Int = 0) {
    val mime: String get() = if (png) "image/png" else "image/jpeg"
}

/** The file is not one of the kinds written here, or is built in a way this does not know: it is left alone. */
class UnsupportedTagsException(message: String) : IOException(message)

/**
 * Row 2323: reads and rewrites the tags of the user's own files (MP3, FLAC, M4A, Ogg Vorbis and Opus). Only the fields that
 * changed are replaced; every other tag, the rest of the pictures and every byte of the audio are copied as they are. It
 * never works in place: [rewrite] makes another file. Pure Kotlin (no Android), tested on the JVM.
 */
object AudioTags {
    fun read(file: File): Map<TagField, String> = RandomAccessFile(file, "r").use { kindOf(it).read(it) }

    /** Write [source] to [out] with [changes] (an empty text takes the field away) and, if given, [cover] as its front cover. */
    fun rewrite(source: File, out: File, changes: Map<TagField, String>, cover: TagCover?) {
        RandomAccessFile(source, "r").use { raf ->
            val kind = kindOf(raf)
            out.outputStream().buffered(COPY).use { kind.write(raf, it, changes.mapValues { (_, v) -> v.trim() }, cover) }
        }
    }

    private fun kindOf(raf: RandomAccessFile): Kind {
        val head = raf.bytes(0, minOf(12, raf.length()).toInt())
        return when {
            head.starts("fLaC") -> Flac
            head.starts("OggS") -> Ogg
            head.size >= 8 && String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp" -> Mp4
            head.starts("ID3") -> {
                // A FLAC with an ID3 tag in front is not an MP3.
                val after = Id3.end(head)
                if (raf.length() > after + 4 && raf.bytes(after, 4).starts("fLaC")) throw UnsupportedTagsException("FLAC behind ID3")
                Id3
            }
            // The start of an MPEG audio frame, layer III.
            head.size >= 2 && head[0] == 0xFF.toByte() && (head[1].toInt() and 0xE6) == 0xE2 -> Id3
            else -> throw UnsupportedTagsException("unknown container")
        }
    }
}

private const val COPY = 1 shl 16

/** Tags and pictures live in memory; more than this is a broken size, not a tag. */
private const val MOST_TAG = 64 shl 20

private interface Kind {
    fun read(raf: RandomAccessFile): Map<TagField, String>
    fun write(raf: RandomAccessFile, out: OutputStream, changes: Map<TagField, String>, cover: TagCover?)
}

private fun RandomAccessFile.bytes(at: Long, size: Int): ByteArray {
    if (size < 0 || size > MOST_TAG || at + size > length()) throw UnsupportedTagsException("broken size")
    seek(at)
    return ByteArray(size).also(::readFully)
}

private fun RandomAccessFile.copyTo(out: OutputStream, from: Long, to: Long = length()) {
    seek(from)
    val buffer = ByteArray(COPY)
    var left = to - from
    while (left > 0) {
        val n = read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
        if (n < 0) throw IOException("the file ended early")
        out.write(buffer, 0, n)
        left -= n
    }
}

private fun ByteArray.starts(ascii: String): Boolean = size >= ascii.length && ascii.indices.all { this[it] == ascii[it].code.toByte() }
private fun ByteArray.u8(at: Int): Int = this[at].toInt() and 0xFF
private fun ByteArray.be32(at: Int): Long = (u8(at).toLong() shl 24) or (u8(at + 1).toLong() shl 16) or (u8(at + 2).toLong() shl 8) or u8(at + 3).toLong()
private fun ByteArray.be24(at: Int): Int = (u8(at) shl 16) or (u8(at + 1) shl 8) or u8(at + 2)
private fun ByteArray.le32(at: Int): Int = u8(at) or (u8(at + 1) shl 8) or (u8(at + 2) shl 16) or (u8(at + 3) shl 24)
private fun be32(v: Long) = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())
private fun le32(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())
private fun bytesOf(block: ByteArrayOutputStream.() -> Unit): ByteArray = ByteArrayOutputStream().apply(block).toByteArray()

/** "3/12" with a new 3 keeps its 12, unless the user wrote a total too. */
private fun numbered(new: String, old: String?): String {
    val total = old?.substringAfter('/', "")?.trim().orEmpty()
    return if (new.isEmpty() || '/' in new || total.isEmpty()) new else "$new/$total"
}

// ---- MP3 (ID3v2) --------------------------------------------------------------------------------------------------------

private object Id3 : Kind {
    private class Frame(val id: String, val flags: Int, val data: ByteArray)
    private class Tag(val version: Int, val frames: List<Frame>, val audioFrom: Long)

    private val names = mapOf(
        TagField.TITLE to "TIT2", TagField.ARTIST to "TPE1", TagField.ALBUM_ARTIST to "TPE2", TagField.ALBUM to "TALB",
        TagField.GENRE to "TCON", TagField.TRACK to "TRCK", TagField.DISC to "TPOS",
    )

    /** ID3v2.2's three letters, of what is worth taking to a tag that can be written. */
    private val old = mapOf(
        "TT2" to "TIT2", "TP1" to "TPE1", "TP2" to "TPE2", "TAL" to "TALB", "TCO" to "TCON", "TRK" to "TRCK", "TPA" to "TPOS",
        "TYE" to "TYER", "TCM" to "TCOM", "TBP" to "TBPM", "TCR" to "TCOP", "TEN" to "TENC", "TT1" to "TIT1", "TT3" to "TIT3",
        "TXX" to "TXXX", "COM" to "COMM", "ULT" to "USLT", "TCP" to "TCMP", "TSA" to "TSOA", "TSP" to "TSOP", "TST" to "TSOT",
    )

    fun end(head: ByteArray): Long =
        10L + syncSafe(head, 6) + if (head.u8(3) == 4 && head.u8(5) and 0x10 != 0) 10 else 0

    private fun syncSafe(b: ByteArray, at: Int): Int =
        ((b.u8(at) and 0x7F) shl 21) or ((b.u8(at + 1) and 0x7F) shl 14) or ((b.u8(at + 2) and 0x7F) shl 7) or (b.u8(at + 3) and 0x7F)

    private fun syncSafe(v: Int) = byteArrayOf((v shr 21 and 0x7F).toByte(), (v shr 14 and 0x7F).toByte(), (v shr 7 and 0x7F).toByte(), (v and 0x7F).toByte())

    private fun resync(b: ByteArray): ByteArray = bytesOf {
        var i = 0
        while (i < b.size) {
            write(b.u8(i))
            i += if (b.u8(i) == 0xFF && i + 1 < b.size && b.u8(i + 1) == 0) 2 else 1
        }
    }

    private fun tag(raf: RandomAccessFile): Tag {
        val head = raf.bytes(0, 10)
        if (!head.starts("ID3")) return Tag(3, emptyList(), 0)
        val version = head.u8(3)
        val flags = head.u8(5)
        if (version !in 2..4 || (version == 2 && flags and 0x40 != 0)) throw UnsupportedTagsException("ID3v2.$version")
        var body = raf.bytes(10, syncSafe(head, 6))
        if (flags and 0x80 != 0 && version < 4) body = resync(body)
        var at = 0
        if (flags and 0x40 != 0 && version > 2) at = if (version == 4) syncSafe(body, 0) else body.be32(0).toInt() + 4
        val frames = ArrayList<Frame>()
        val header = if (version == 2) 6 else 10
        while (at + header <= body.size && body[at] != 0.toByte()) {
            val id = String(body, at, if (version == 2) 3 else 4, Charsets.ISO_8859_1)
            if (!id.all { it in 'A'..'Z' || it in '0'..'9' || it == ' ' }) throw UnsupportedTagsException("broken frame")
            val size = when (version) {
                2 -> body.be24(at + 3)
                3 -> body.be32(at + 4).toInt()
                else -> frameSize(body, at)
            }
            val from = at + header
            if (size < 0 || size > body.size - from) throw UnsupportedTagsException("broken frame size")
            val data = body.copyOfRange(from, from + size)
            if (version == 2) {
                if (id == "PIC") picture2(data)?.let { frames += it } else old[id]?.let { frames += Frame(it, 0, data) }
            } else {
                // ID3v2.4 may say once, for the whole tag, that its frames are escaped; the new tag says it in each one.
                val escaped = if (version == 4 && flags and 0x80 != 0) 0x02 else 0
                frames += Frame(id, (body.u8(at + 8) shl 8) or body.u8(at + 9) or escaped, data)
            }
            at = from + size
        }
        // Not padding: a size was read wrong, or there is something here this does not know.
        if ((at until body.size).any { body[it] != 0.toByte() }) throw UnsupportedTagsException("broken frames")
        return Tag(if (version == 4) 4 else 3, frames, end(head))
    }

    /** Some programs (old iTunes) wrote ID3v2.4 sizes as plain numbers: the one that lands on another frame is right. */
    private fun frameSize(body: ByteArray, at: Int): Int {
        val safe = syncSafe(body, at + 4)
        val plain = body.be32(at + 4).toInt()
        if (safe == plain) return safe
        fun lands(size: Int): Boolean {
            if (size < 0 || size > body.size - at - 10) return false
            val next = at + 10 + size
            return (next until body.size).all { body[it] == 0.toByte() } ||
                (next + 4 <= body.size && (next until next + 4).all { body[it].toInt().toChar().let { c -> c in 'A'..'Z' || c in '0'..'9' } })
        }
        return if (!lands(safe) && lands(plain)) plain else safe
    }

    private fun picture2(data: ByteArray): Frame? {
        if (data.size < 6) return null
        val mime = if (String(data, 1, 3, Charsets.ISO_8859_1).equals("PNG", true)) "image/png" else "image/jpeg"
        return Frame("APIC", 0, bytesOf { write(data.u8(0)); write(mime.toByteArray()); write(0); write(data, 4, data.size - 4) })
    }

    private fun text(tag: Tag, id: String): String? {
        val frame = tag.frames.firstOrNull { it.id == id } ?: return null
        var data = frame.data
        if (tag.version == 4) {
            // Compressed or encrypted: not read (nor touched).
            if (frame.flags and 0x0C != 0) return null
            if (frame.flags and 0x01 != 0 && data.size > 4) data = data.copyOfRange(4, data.size)
            if (frame.flags and 0x02 != 0) data = resync(data)
        } else if (frame.flags and 0xC0 != 0) return null
        if (data.isEmpty()) return null
        val charset = when (data.u8(0)) { 0 -> Charsets.ISO_8859_1; 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; else -> Charsets.UTF_8 }
        return String(data, 1, data.size - 1, charset).split('\u0000').map { it.trim('\uFEFF', ' ') }.filter { it.isNotEmpty() }.joinToString("; ")
    }

    private fun yearFrame(tag: Tag): String? = text(tag, "TDRC") ?: text(tag, "TYER")

    /** The 128 bytes some files still carry at the end. */
    private fun v1(raf: RandomAccessFile): Map<TagField, String>? {
        if (raf.length() < 128) return null
        val b = raf.bytes(raf.length() - 128, 128)
        if (!b.starts("TAG")) return null
        fun part(at: Int, size: Int) = String(b, at, size, Charsets.ISO_8859_1).substringBefore('\u0000').trim()
        return buildMap {
            put(TagField.TITLE, part(3, 30)); put(TagField.ARTIST, part(33, 30)); put(TagField.ALBUM, part(63, 30)); put(TagField.YEAR, part(93, 4))
            if (b[125] == 0.toByte() && b[126] != 0.toByte()) put(TagField.TRACK, b.u8(126).toString())
            GENRES.getOrNull(b.u8(127))?.let { put(TagField.GENRE, it) }
        }.filterValues { it.isNotEmpty() }
    }

    override fun read(raf: RandomAccessFile): Map<TagField, String> = read(raf, tag(raf))

    private fun read(raf: RandomAccessFile, tag: Tag): Map<TagField, String> = v1(raf).orEmpty() + buildMap {
        names.forEach { (field, id) -> text(tag, id)?.takeIf { it.isNotEmpty() }?.let { put(field, if (field == TagField.GENRE) genre(it) else it) } }
        yearFrame(tag)?.takeIf { it.isNotEmpty() }?.let { put(TagField.YEAR, it) }
    }

    /** "(17)" and "17" are Rock. */
    private fun genre(raw: String): String {
        val number = Regex("""^\(?(\d{1,3})\)?$""").find(raw)?.groupValues?.get(1)?.toInt() ?: return raw.replace(Regex("""^\(\d+\)(?=.)"""), "")
        return GENRES.getOrNull(number) ?: raw
    }

    override fun write(raf: RandomAccessFile, out: OutputStream, changes: Map<TagField, String>, cover: TagCover?) {
        val tag = tag(raf)
        val v1 = v1(raf)
        // The old tag at the end would go on saying what was wrong: what only it knew goes to the new one.
        val all = v1.orEmpty().filterKeys { it !in read2(tag) } + changes
        val gone = HashSet<String>()
        val new = ArrayList<Frame>()
        all.forEach { (field, value) ->
            val id = names[field] ?: if (tag.version == 4) "TDRC" else "TYER"
            gone += id
            if (field == TagField.YEAR) gone += listOf("TDRC", "TYER", "TDAT", "TIME")
            val said = if (field == TagField.TRACK || field == TagField.DISC) numbered(value, text(tag, id)) else value
            if (said.isNotEmpty()) new += Frame(id, 0, textData(said, tag.version))
        }
        val kept = tag.frames.filterNot { it.id in gone || (cover != null && isFront(it, tag)) }
        if (cover != null) {
            new += Frame("APIC", 0, bytesOf { write(0); write(cover.mime.toByteArray()); write(0); write(3); write(0); write(cover.bytes) })
        }
        val frames = bytesOf {
            (new + kept).forEach { f ->
                write(f.id.toByteArray(Charsets.ISO_8859_1))
                write(if (tag.version == 4) syncSafe(f.data.size) else be32(f.data.size.toLong()))
                write(f.flags shr 8); write(f.flags and 0xFF)
                write(f.data)
            }
        }
        val size = frames.size + PADDING
        if (size >= 1 shl 28) throw UnsupportedTagsException("too big")
        out.write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), tag.version.toByte(), 0, 0))
        out.write(syncSafe(size)); out.write(frames); out.write(ByteArray(PADDING))
        raf.copyTo(out, tag.audioFrom, raf.length() - if (v1 != null) 128 else 0)
    }

    private fun read2(tag: Tag): Set<TagField> =
        names.filterValues { id -> !text(tag, id).isNullOrEmpty() }.keys + if (yearFrame(tag).isNullOrEmpty()) emptySet() else setOf(TagField.YEAR)

    private fun textData(value: String, version: Int): ByteArray = when {
        value.all { it.code in 0x20..0x7E } -> bytesOf { write(0); write(value.toByteArray(Charsets.ISO_8859_1)) }
        version == 4 -> bytesOf { write(3); write(value.toByteArray()) }
        else -> bytesOf { write(1); write(0xFF); write(0xFE); write(value.toByteArray(Charsets.UTF_16LE)) }
    }

    /** The front cover, or a picture that does not say what it is of. */
    private fun isFront(f: Frame, tag: Tag): Boolean {
        if (f.id != "APIC") return false
        val from = if (tag.version == 4 && f.flags and 0x01 != 0) 4 else 0
        var at = from + 1
        while (at < f.data.size && f.data[at] != 0.toByte()) at++
        return at + 1 >= f.data.size || f.data.u8(at + 1) in listOf(0, 3)
    }

    private const val PADDING = 1024
}

// ---- FLAC ----------------------------------------------------------------------------------------------------------------

/** The comments of FLAC, Vorbis and Opus: who wrote the file, and `NAME=value` lines. */
private class Comments(val vendor: ByteArray, val lines: List<ByteArray>, val after: ByteArray) {
    private fun name(line: ByteArray): String = String(line, Charsets.UTF_8).substringBefore('=').uppercase()
    private fun value(line: ByteArray): String = String(line, Charsets.UTF_8).substringAfter('=', "")

    fun read(): Map<TagField, String> = buildMap {
        NAMES.forEach { (field, names) ->
            names.firstNotNullOfOrNull { n -> lines.filter { name(it) == n }.map(::value).filter { it.isNotBlank() }.takeIf { it.isNotEmpty() } }
                ?.let { put(field, it.joinToString("; ")) }
        }
    }

    fun changed(changes: Map<TagField, String>, picture: ByteArray? = null): Comments {
        val gone = changes.keys.flatMapTo(HashSet()) { NAMES.getValue(it) }
        if (picture != null) gone += setOf("COVERART", "COVERARTMIME")
        val was = read()
        val new = changes.mapNotNull { (field, value) ->
            val said = if (field == TagField.TRACK || field == TagField.DISC) numbered(value, was[field]) else value
            if (said.isEmpty()) null else "${NAMES.getValue(field).first()}=$said".toByteArray()
        }
        val art = listOfNotNull(picture?.let { "$PICTURE=${Base64.getEncoder().encodeToString(it)}".toByteArray() })
        return Comments(vendor, new + lines.filterNot { name(it) in gone || (picture != null && isFront(it)) } + art, after)
    }

    /** The front cover, or a picture that does not say what it is of; the back one stays. */
    private fun isFront(line: ByteArray): Boolean =
        name(line) == PICTURE && runCatching { Base64.getDecoder().decode(value(line).trim()).be32(0) in listOf(0L, 3L) }.getOrDefault(true)

    fun bytes(): ByteArray = bytesOf {
        write(le32(vendor.size)); write(vendor); write(le32(lines.size))
        lines.forEach { write(le32(it.size)); write(it) }
        write(after)
    }

    companion object {
        const val PICTURE = "METADATA_BLOCK_PICTURE"
        val NAMES = mapOf(
            TagField.TITLE to listOf("TITLE"), TagField.ARTIST to listOf("ARTIST"),
            TagField.ALBUM_ARTIST to listOf("ALBUMARTIST", "ALBUM ARTIST", "ALBUM_ARTIST"), TagField.ALBUM to listOf("ALBUM"),
            TagField.YEAR to listOf("DATE", "YEAR"), TagField.GENRE to listOf("GENRE"),
            TagField.TRACK to listOf("TRACKNUMBER", "TRACK"), TagField.DISC to listOf("DISCNUMBER", "DISC"),
        )

        fun parse(b: ByteArray, from: Int = 0): Comments {
            var at = from
            fun piece(): ByteArray {
                if (at + 4 > b.size) throw UnsupportedTagsException("broken comments")
                val size = b.le32(at)
                at += 4
                if (size < 0 || size > b.size - at) throw UnsupportedTagsException("broken comments")
                return b.copyOfRange(at, at + size).also { at += size }
            }
            val vendor = piece()
            if (at + 4 > b.size) throw UnsupportedTagsException("broken comments")
            val count = b.le32(at)
            at += 4
            if (count < 0 || count > b.size / 4) throw UnsupportedTagsException("broken comments")
            val lines = List(count) { piece() }
            return Comments(vendor, lines, b.copyOfRange(at, b.size))
        }

        fun picture(c: TagCover): ByteArray = bytesOf {
            write(be32(3)); write(be32(c.mime.length.toLong())); write(c.mime.toByteArray()); write(be32(0))
            write(be32(c.width.toLong())); write(be32(c.height.toLong())); write(be32(24)); write(be32(0))
            write(be32(c.bytes.size.toLong())); write(c.bytes)
        }
    }
}

private object Flac : Kind {
    private const val PADDING = 1
    private const val COMMENT = 4
    private const val PICTURE = 6
    private const val ROOM = 4096

    private class Block(val type: Int, val data: ByteArray)

    private fun blocks(raf: RandomAccessFile): Pair<List<Block>, Long> {
        val out = ArrayList<Block>()
        var at = 4L
        do {
            val head = raf.bytes(at, 4)
            val size = head.be24(1)
            out += Block(head.u8(0) and 0x7F, raf.bytes(at + 4, size))
            at += 4 + size
        } while (head.u8(0) and 0x80 == 0)
        return out to at
    }

    private fun comments(blocks: List<Block>): Comments =
        blocks.firstOrNull { it.type == COMMENT }?.let { Comments.parse(it.data) } ?: Comments("Aura".toByteArray(), emptyList(), ByteArray(0))

    override fun read(raf: RandomAccessFile) = comments(blocks(raf).first).read()

    override fun write(raf: RandomAccessFile, out: OutputStream, changes: Map<TagField, String>, cover: TagCover?) {
        val (blocks, audio) = blocks(raf)
        val new = ArrayList<Block>()
        // The stream's own description goes first.
        new += blocks.first()
        new += Block(COMMENT, comments(blocks).changed(changes).bytes())
        new += blocks.drop(1).filterNot {
            it.type == COMMENT || it.type == PADDING || (cover != null && it.type == PICTURE && it.data.size >= 4 && it.data.be32(0) in listOf(0L, 3L))
        }
        if (cover != null) new += Block(PICTURE, Comments.picture(cover))
        new += Block(PADDING, ByteArray(ROOM))
        out.write("fLaC".toByteArray())
        new.forEachIndexed { i, b ->
            if (b.data.size >= 1 shl 24) throw UnsupportedTagsException("too big")
            out.write(b.type or if (i == new.lastIndex) 0x80 else 0)
            out.write(be32(b.data.size.toLong()), 1, 3)
            out.write(b.data)
        }
        raf.copyTo(out, audio)
    }
}

// ---- Ogg (Vorbis and Opus) -------------------------------------------------------------------------------------------------

private object Ogg : Kind {
    private class Page(val head: ByteArray, val lacing: ByteArray, val at: Long) {
        val body: Int = lacing.sumOf { it.toInt() and 0xFF }
        val size: Int get() = head.size + lacing.size + body
        val serial: Int get() = head.le32(14)
    }

    /** What comes before the music: the packets, and where the first page of music is. */
    private class Start(val first: Page, val packets: List<ByteArray>, val pages: Int, val audio: Long) {
        val opus: Boolean get() = packets[0].starts("OpusTags")
        fun comments(): Comments = Comments.parse(packets[0], if (opus) 8 else 7)
    }

    private fun page(raf: RandomAccessFile, at: Long): Page {
        val head = raf.bytes(at, 27)
        if (!head.starts("OggS")) throw UnsupportedTagsException("broken page")
        return Page(head, raf.bytes(at + 27, head.u8(26)), at)
    }

    private fun start(raf: RandomAccessFile): Start {
        val first = page(raf, 0)
        val name = raf.bytes(27L + first.lacing.size, minOf(first.body, 8))
        val wanted = when {
            name.starts("OpusHead") -> 1
            name.size >= 7 && name.u8(0) == 1 && String(name, 1, 6, Charsets.ISO_8859_1) == "vorbis" -> 2
            else -> throw UnsupportedTagsException("not Vorbis nor Opus")
        }
        val packets = ArrayList<ByteArray>()
        var open = ByteArrayOutputStream()
        var at = first.size.toLong()
        var pages = 0
        while (packets.size < wanted) {
            val p = page(raf, at)
            // Video, or several songs at once.
            if (p.serial != first.serial) throw UnsupportedTagsException("several streams")
            val body = raf.bytes(at + 27 + p.lacing.size, p.body)
            var from = 0
            p.lacing.forEach { l ->
                val n = l.toInt() and 0xFF
                open.write(body, from, n)
                from += n
                if (n < 255) { packets += open.toByteArray(); open = ByteArrayOutputStream() }
            }
            if (open.size() > MOST_TAG) throw UnsupportedTagsException("too big")
            at += p.size
            pages++
        }
        if (packets.size != wanted || open.size() > 0) throw UnsupportedTagsException("music in the headers' page")
        val c = packets[0]
        if (!c.starts("OpusTags") && !(c.size > 7 && c.u8(0) == 3)) throw UnsupportedTagsException("no comments")
        return Start(first, packets, pages, at)
    }

    override fun read(raf: RandomAccessFile) = start(raf).comments().read()

    override fun write(raf: RandomAccessFile, out: OutputStream, changes: Map<TagField, String>, cover: TagCover?) {
        val start = start(raf)
        val comments = start.comments().changed(changes, cover?.let(Comments::picture)).bytes()
        val name = start.packets[0].copyOfRange(0, if (start.opus) 8 else 7)
        val packets = listOf(name + comments) + start.packets.drop(1)
        raf.copyTo(out, 0, start.first.size.toLong())
        val pages = headers(packets, start.first.serial)
        pages.forEach(out::write)
        val shift = pages.size - start.pages
        if (shift == 0) return raf.copyTo(out, start.audio)
        // The pages are numbered: all of this stream's move.
        var at = start.audio
        val end = raf.length()
        while (at < end) {
            if (end - at < 27) return raf.copyTo(out, at)
            val p = page(raf, at)
            val whole = raf.bytes(at, p.size)
            if (p.serial == start.first.serial) {
                le32(p.head.le32(18) + shift).copyInto(whole, 18)
                seal(whole)
            }
            out.write(whole)
            at += p.size
        }
    }

    private fun headers(packets: List<ByteArray>, serial: Int): List<ByteArray> {
        val lacing = ByteArrayOutputStream()
        packets.forEach { p ->
            repeat(p.size / 255) { lacing.write(255) }
            lacing.write(p.size % 255)
        }
        val all = lacing.toByteArray()
        val body = bytesOf { packets.forEach(::write) }
        val out = ArrayList<ByteArray>()
        var at = 0
        for (from in all.indices step 255) {
            val part = all.copyOfRange(from, minOf(from + 255, all.size))
            val size = part.sumOf { it.toInt() and 0xFF }
            val continued = from > 0 && all[from - 1] == 255.toByte()
            // No packet ends here: its position says so.
            val ends = part.any { it != 255.toByte() }
            out += bytesOf {
                write("OggS".toByteArray()); write(0); write(if (continued) 1 else 0)
                write(ByteArray(8) { if (ends) 0 else -1 })
                write(le32(serial)); write(le32(out.size + 1)); write(ByteArray(4)); write(part.size)
                write(part); write(body, at, size)
            }.also(::seal)
            at += size
        }
        return out
    }

    private val table = IntArray(256) { i ->
        var r = i shl 24
        repeat(8) { r = if (r < 0) (r shl 1) xor 0x04C11DB7 else r shl 1 }
        r
    }

    private fun seal(page: ByteArray) {
        ByteArray(4).copyInto(page, 22)
        var crc = 0
        for (b in page) crc = (crc shl 8) xor table[(crc ushr 24) xor (b.toInt() and 0xFF)]
        le32(crc).copyInto(page, 22)
    }
}

// ---- M4A ------------------------------------------------------------------------------------------------------------------

private object Mp4 : Kind {
    private class Atom(val type: String, val from: Int, val body: Int, val to: Int)

    private val names = mapOf(
        TagField.TITLE to "\u00A9nam", TagField.ARTIST to "\u00A9ART", TagField.ALBUM_ARTIST to "aART", TagField.ALBUM to "\u00A9alb",
        TagField.YEAR to "\u00A9day", TagField.GENRE to "\u00A9gen", TagField.TRACK to "trkn", TagField.DISC to "disk",
    )

    private fun type(b: ByteArray, at: Int) = String(b, at, 4, Charsets.ISO_8859_1)

    private fun atoms(b: ByteArray, from: Int, to: Int): List<Atom> {
        val out = ArrayList<Atom>()
        var at = from
        while (at + 8 <= to) {
            val size = b.be32(at)
            // `udta` may end in four zero bytes.
            if (size == 0L && to - at <= 8) break
            if (size < 8 || at + size > to) throw UnsupportedTagsException("broken atom")
            out += Atom(type(b, at + 4), at, at + 8, (at + size).toInt())
            at += size.toInt()
        }
        return out
    }

    /** The whole `moov`, and where it is. */
    private fun moov(raf: RandomAccessFile): Pair<Long, ByteArray> {
        var at = 0L
        var found: Pair<Long, ByteArray>? = null
        while (at + 8 <= raf.length()) {
            val head = raf.bytes(at, minOf(16, raf.length() - at).toInt())
            val size = when (val s = head.be32(0)) {
                0L -> raf.length() - at
                1L -> (head.be32(8) shl 32) or head.be32(12)
                else -> s
            }
            if (size < 8) throw UnsupportedTagsException("broken atom")
            when (type(head, 4)) {
                // In pieces, each with its own positions.
                "moof" -> throw UnsupportedTagsException("fragmented")
                "moov" -> {
                    if (size > MOST_TAG || head.be32(0) < 8) throw UnsupportedTagsException("too big")
                    found = at to raf.bytes(at, size.toInt())
                }
            }
            at += size
        }
        return found ?: throw UnsupportedTagsException("no moov")
    }

    private fun meta(b: ByteArray, udta: Atom): Atom? = only("meta", atoms(b, udta.body, udta.to))

    /** Two of them, and which one players read is anybody's guess. */
    private fun only(type: String, atoms: List<Atom>): Atom? {
        val these = atoms.filter { it.type == type }
        if (these.size > 1) throw UnsupportedTagsException("two $type")
        return these.firstOrNull()
    }

    /** `meta` has four bytes of version, but not in files made by QuickTime. */
    private fun inside(b: ByteArray, meta: Atom): Int = if (meta.body + 8 <= meta.to && type(b, meta.body + 4) == "hdlr") meta.body else meta.body + 4

    private fun items(b: ByteArray): List<Atom> {
        val udta = only("udta", atoms(b, 8, b.size)) ?: return emptyList()
        val meta = meta(b, udta) ?: return emptyList()
        val ilst = atoms(b, inside(b, meta), meta.to).firstOrNull { it.type == "ilst" } ?: return emptyList()
        return atoms(b, ilst.body, ilst.to)
    }

    private fun values(b: ByteArray, item: Atom): List<ByteArray> =
        atoms(b, item.body, item.to).filter { it.type == "data" && it.to - it.body >= 8 }.map { b.copyOfRange(it.body + 8, it.to) }

    override fun read(raf: RandomAccessFile): Map<TagField, String> {
        val (_, b) = moov(raf)
        val items = items(b)
        return buildMap {
            names.forEach { (field, name) ->
                val said = items.filter { it.type == name }.flatMap { values(b, it) }
                if (field == TagField.TRACK || field == TagField.DISC) {
                    said.firstOrNull { it.size >= 6 }?.let { n ->
                        val (number, total) = ((n.u8(2) shl 8) or n.u8(3)) to ((n.u8(4) shl 8) or n.u8(5))
                        if (number > 0) put(field, if (total > 0) "$number/$total" else "$number")
                    }
                } else {
                    said.map { String(it, Charsets.UTF_8) }.filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }?.let { put(field, it.joinToString("; ")) }
                }
            }
            if (TagField.GENRE !in this) {
                items.firstOrNull { it.type == "gnre" }?.let { values(b, it).firstOrNull() }?.takeIf { it.size >= 2 }
                    ?.let { GENRES.getOrNull(((it.u8(0) shl 8) or it.u8(1)) - 1) }?.let { put(TagField.GENRE, it) }
            }
        }
    }

    private fun atom(type: String, body: ByteArray): ByteArray =
        bytesOf { write(be32(body.size + 8L)); write(type.toByteArray(Charsets.ISO_8859_1)); write(body) }

    private fun data(kind: Int, body: ByteArray): ByteArray = atom("data", be32(kind.toLong()) + be32(0) + body)

    private fun item(field: TagField, value: String): ByteArray? {
        if (value.isEmpty()) return null
        if (field != TagField.TRACK && field != TagField.DISC) return atom(names.getValue(field), data(1, value.toByteArray()))
        val (number, total) = value.split('/').let { (it[0].trim().toIntOrNull() ?: 0) to (it.getOrNull(1)?.trim()?.toIntOrNull() ?: 0) }
        if (number !in 1..0xFFFF) return null
        val pair = byteArrayOf(0, 0, (number shr 8).toByte(), number.toByte(), (total shr 8).toByte(), total.toByte())
        return atom(names.getValue(field), data(0, if (field == TagField.TRACK) pair + byteArrayOf(0, 0) else pair))
    }

    override fun write(raf: RandomAccessFile, out: OutputStream, changes: Map<TagField, String>, cover: TagCover?) {
        val (at, b) = moov(raf)
        val was = read(raf)
        val gone = changes.keys.mapTo(HashSet()) { names.getValue(it) }
        if (TagField.GENRE in changes) gone += "gnre"
        if (cover != null) gone += "covr"
        val ilst = atom("ilst", bytesOf {
            changes.forEach { (field, value) ->
                item(field, if (field == TagField.TRACK || field == TagField.DISC) numbered(value, was[field]) else value)?.let(::write)
            }
            items(b).filterNot { it.type in gone }.forEach { write(b, it.from, it.to - it.from) }
            if (cover != null) write(atom("covr", data(if (cover.png) 14 else 13, cover.bytes)))
        })
        val top = atoms(b, 8, b.size)
        val udta = only("udta", top)
        val meta = udta?.let { meta(b, it) }
        val newMeta = atom("meta", bytesOf {
            if (meta == null) {
                write(ByteArray(4))
                write(atom("hdlr", ByteArray(8) + "mdirappl".toByteArray() + ByteArray(9)))
            } else {
                val from = inside(b, meta)
                write(b, meta.body, from - meta.body)
                atoms(b, from, meta.to).filterNot { it.type == "ilst" || it.type == "free" }.forEach { write(b, it.from, it.to - it.from) }
            }
            write(ilst)
        })
        val newUdta = atom("udta", bytesOf {
            udta?.let { u -> atoms(b, u.body, u.to).filterNot { it.type == "meta" }.forEach { write(b, it.from, it.to - it.from) } }
            write(newMeta)
        })
        val new = atom("moov", bytesOf {
            top.filterNot { it.type == "udta" }.forEach { write(b, it.from, it.to - it.from) }
            write(newUdta)
        })
        move(new, 8, new.size, at, (new.size - b.size).toLong())
        raf.copyTo(out, 0, at)
        out.write(new)
        raf.copyTo(out, at + b.size)
    }

    /** The music after `moov` is now [by] bytes further on, and the tables say where each piece of it is. */
    private fun move(b: ByteArray, from: Int, to: Int, after: Long, by: Long) {
        if (by == 0L) return
        atoms(b, from, to).forEach { a ->
            when (a.type) {
                "trak", "mdia", "minf", "stbl" -> move(b, a.body, a.to, after, by)
                "stco" -> repeat(count(b, a, 4)) { i ->
                    val p = a.body + 8 + i * 4
                    val v = b.be32(p)
                    if (v > after) {
                        if (v + by > 0xFFFFFFFFL) throw UnsupportedTagsException("too big")
                        be32(v + by).copyInto(b, p)
                    }
                }
                "co64" -> repeat(count(b, a, 8)) { i ->
                    val p = a.body + 8 + i * 8
                    val v = (b.be32(p) shl 32) or b.be32(p + 4)
                    if (v > after) { be32((v + by) shr 32).copyInto(b, p); be32((v + by) and 0xFFFFFFFFL).copyInto(b, p + 4) }
                }
            }
        }
    }

    private fun count(b: ByteArray, a: Atom, each: Int): Int {
        if (a.to - a.body < 8) throw UnsupportedTagsException("broken table")
        val n = b.be32(a.body + 4)
        if (a.body + 8 + n * each > a.to) throw UnsupportedTagsException("broken table")
        return n.toInt()
    }
}

/** ID3v1's genres, which MP3 and M4A files still name by their number. */
private val GENRES = (
    "Blues|Classic Rock|Country|Dance|Disco|Funk|Grunge|Hip-Hop|Jazz|Metal|New Age|Oldies|Other|Pop|R&B|Rap|Reggae|Rock|Techno|" +
        "Industrial|Alternative|Ska|Death Metal|Pranks|Soundtrack|Euro-Techno|Ambient|Trip-Hop|Vocal|Jazz+Funk|Fusion|Trance|Classical|" +
        "Instrumental|Acid|House|Game|Sound Clip|Gospel|Noise|Alternative Rock|Bass|Soul|Punk|Space|Meditative|Instrumental Pop|" +
        "Instrumental Rock|Ethnic|Gothic|Darkwave|Techno-Industrial|Electronic|Pop-Folk|Eurodance|Dream|Southern Rock|Comedy|Cult|Gangsta|" +
        "Top 40|Christian Rap|Pop/Funk|Jungle|Native US|Cabaret|New Wave|Psychedelic|Rave|Showtunes|Trailer|Lo-Fi|Tribal|Acid Punk|" +
        "Acid Jazz|Polka|Retro|Musical|Rock & Roll|Hard Rock|Folk|Folk-Rock|National Folk|Swing|Fast Fusion|Bebop|Latin|Revival|Celtic|" +
        "Bluegrass|Avantgarde|Gothic Rock|Progressive Rock|Psychedelic Rock|Symphonic Rock|Slow Rock|Big Band|Chorus|Easy Listening|" +
        "Acoustic|Humour|Speech|Chanson|Opera|Chamber Music|Sonata|Symphony|Booty Bass|Primus|Porn Groove|Satire|Slow Jam|Club|Tango|" +
        "Samba|Folklore|Ballad|Power Ballad|Rhythmic Soul|Freestyle|Duet|Punk Rock|Drum Solo|A Cappella|Euro-House|Dance Hall"
    ).split('|')
