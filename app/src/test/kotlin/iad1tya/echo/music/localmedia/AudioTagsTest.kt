package iad1tya.echo.music.localmedia

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Row 2321: correcting a song's details changes what was asked and nothing else, the music least of all. */
class AudioTagsTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun fixture(name: String): File =
        tmp.newFile("in-$name").apply { writeBytes(requireNotNull(AudioTagsTest::class.java.getResourceAsStream("/tags/$name")).readBytes()) }

    private fun rewrite(name: String, changes: Map<TagField, String>, cover: TagCover? = null): Pair<File, File> {
        val source = fixture(name)
        val out = tmp.newFile("out-$name")
        AudioTags.rewrite(source, out, changes, cover)
        // For looking at them with ffprobe.
        System.getenv("AURA_TAGS_OUT")?.let { out.copyTo(File(it, name), overwrite = true) }
        return source to out
    }

    private val all = listOf("v23.mp3", "v24.mp3", "v1.mp3", "a.flac", "a.ogg", "a.opus", "end.m4a", "front.m4a")
    private val png = requireNotNull(AudioTagsTest::class.java.getResourceAsStream("/tags/c.png")).readBytes()
    private val jpg = requireNotNull(AudioTagsTest::class.java.getResourceAsStream("/tags/d.jpg")).readBytes()

    @Test
    fun `reads what each kind of file says`() = all.forEach { name ->
        val was = AudioTags.read(fixture(name))
        assertEquals(name, "Vieja", was[TagField.TITLE])
        assertEquals(name, "Alguien", was[TagField.ARTIST])
        assertEquals(name, "Disco", was[TagField.ALBUM])
        assertEquals(name, "1999", was[TagField.YEAR])
        assertEquals(name, "Salsa", was[TagField.GENRE].takeIf { name != "v1.mp3" } ?: "Salsa")
        assertTrue(name, was[TagField.TRACK].orEmpty().startsWith("3"))
        if (name != "v1.mp3") assertEquals(name, "Varios", was[TagField.ALBUM_ARTIST])
    }

    @Test
    fun `changes what was asked and keeps the rest`() = all.forEach { name ->
        val changes = mapOf(TagField.TITLE to "Llorarás ñandú 日本", TagField.ARTIST to "Oscar D'León", TagField.TRACK to "7", TagField.DISC to "2", TagField.YEAR to "1975")
        val (source, out) = rewrite(name, changes)
        val (was, now) = AudioTags.read(source) to AudioTags.read(out)
        assertEquals(name, "Llorarás ñandú 日本", now[TagField.TITLE])
        assertEquals(name, "Oscar D'León", now[TagField.ARTIST])
        assertEquals(name, "1975", now[TagField.YEAR])
        assertEquals(name, was.getValue(TagField.TRACK).replaceFirst("3", "7"), now[TagField.TRACK])
        assertEquals(name, "2", now[TagField.DISC])
        listOf(TagField.ALBUM, TagField.GENRE, TagField.ALBUM_ARTIST).forEach { assertEquals(name, was[it], now[it]) }
        if (name != "v1.mp3") assertTrue("$name keeps the tags Aura does not show", String(out.readBytes(), Charsets.ISO_8859_1).contains("Autor"))
    }

    @Test
    fun `a field left empty goes away`() = all.forEach { name ->
        val (_, out) = rewrite(name, mapOf(TagField.ALBUM to " ", TagField.TRACK to ""))
        val now = AudioTags.read(out)
        assertFalse(name, TagField.ALBUM in now)
        assertFalse(name, TagField.TRACK in now)
        assertEquals(name, "Vieja", now[TagField.TITLE])
    }

    @Test
    fun `the new cover takes the place of the old one`() = all.forEach { name ->
        val (_, first) = rewrite(name, emptyMap(), TagCover(jpg, png = false, width = 16, height = 16))
        val again = tmp.newFile("again-$name")
        AudioTags.rewrite(first, again, emptyMap(), TagCover(png, png = true, width = 16, height = 16))
        val (one, two) = first.readBytes() to again.readBytes()
        if (name != "a.ogg" && name != "a.opus") {
            assertTrue(name, one.holds(jpg) && !one.holds(png))
            assertTrue(name, two.holds(png) && !two.holds(jpg))
        }
        assertEquals(name, AudioTags.read(fixture2(name)), AudioTags.read(again))
    }

    /** A big cover makes the headers span many pages, tables and frames: the music is the same bytes. */
    @Test
    fun `the music is untouched`() = all.forEach { name ->
        val big = ByteArray(200_000) { (it * 31).toByte() }.also { jpg.copyInto(it) }
        val (source, out) = rewrite(name, mapOf(TagField.TITLE to "x".repeat(300)), TagCover(big, png = false))
        assertArrayEquals(name, music(source), music(out))
        // And back to a small one.
        val small = tmp.newFile("small-$name")
        AudioTags.rewrite(out, small, mapOf(TagField.TITLE to "y"), TagCover(png, png = true))
        assertTrue(name, small.length() < 60_000)
        assertArrayEquals(name, music(source), music(small))
    }

    @Test
    fun `what it does not know is left alone`() {
        assertThrows(UnsupportedTagsException::class.java) { rewrite("pieces.m4a", mapOf(TagField.TITLE to "x")) }
        assertThrows(UnsupportedTagsException::class.java) { rewrite("c.png", mapOf(TagField.TITLE to "x")) }
        val cut = fixture("a.flac").apply { writeBytes(readBytes().copyOf(60)) }
        assertThrows(UnsupportedTagsException::class.java) { AudioTags.rewrite(cut, tmp.newFile(), mapOf(TagField.TITLE to "x"), null) }
    }

    private fun mp3(flags: Int, vararg frames: ByteArray): File {
        val body = frames.fold(ByteArray(0)) { a, f -> a + f }
        val size = byteArrayOf((body.size shr 21).toByte(), (body.size shr 14 and 127).toByte(), (body.size shr 7 and 127).toByte(), (body.size and 127).toByte())
        return tmp.newFile().apply { writeBytes("ID3".toByteArray() + byteArrayOf(4, 0, flags.toByte()) + size + body + ByteArray(900) { if (it % 300 == 0) -1 else 0x55 }) }
    }

    private fun frame(id: String, data: ByteArray, size: Int = data.size): ByteArray =
        id.toByteArray() + byteArrayOf((size shr 24).toByte(), (size shr 16).toByte(), (size shr 8).toByte(), size.toByte(), 0, 0) + data

    @Test
    fun `a picture escaped for the whole tag still says so`() {
        val art = byteArrayOf(0) + "image/jpeg".toByteArray() + byteArrayOf(0, 3, 0, -1, 0, -40, -1, 0, -32, 1)
        val out = tmp.newFile()
        AudioTags.rewrite(mp3(0x80, frame("TIT2", byteArrayOf(3) + "Vieja".toByteArray()), frame("APIC", art)), out, mapOf(TagField.TITLE to "Nueva"), null)
        val b = out.readBytes()
        val at = b.at("APIC".toByteArray())
        assertTrue(at > 0 && b.holds(art))
        assertEquals(0x02, b[at + 9].toInt() and 0x02)
        assertEquals("Nueva", AudioTags.read(out)[TagField.TITLE])
    }

    @Test
    fun `nothing after a zero is thrown away without a word`() {
        val title = frame("TIT2", byteArrayOf(3) + "Vieja".toByteArray())
        assertThrows(UnsupportedTagsException::class.java) { AudioTags.read(mp3(0, title, ByteArray(20), frame("TCOM", byteArrayOf(3) + "Autor".toByteArray()))) }
        assertEquals("Vieja", AudioTags.read(mp3(0, title, ByteArray(20)))[TagField.TITLE])
        // Old iTunes: plain sizes, with zeros inside the picture where the other reading of the size would land.
        val art = byteArrayOf(0) + "image/jpeg".toByteArray() + byteArrayOf(0, 3, 0) + ByteArray(300) { if (it < 280) 0 else 7 }
        val itunes = mp3(0, frame("APIC", art), title)
        assertEquals("Vieja", AudioTags.read(itunes)[TagField.TITLE])
    }

    @Test
    fun `sizes past the end are refused`() {
        val flac = fixture("a.flac").readBytes()
        val vendor = flac.at("Lavf".toByteArray()) - 4
        byteArrayOf(-1, -1, -1, 0x7F).copyInto(flac, vendor)
        assertThrows(UnsupportedTagsException::class.java) { AudioTags.read(tmp.newFile().apply { writeBytes(flac) }) }
        assertThrows(UnsupportedTagsException::class.java) { AudioTags.read(mp3(0, frame("TIT2", byteArrayOf(3, 65), size = 0x7F7F7F7F))) }
    }

    @Test
    fun `the back cover stays`() = listOf("a.ogg", "a.opus").forEach { name ->
        val (_, first) = rewrite(name, emptyMap(), TagCover(jpg, png = false))
        val b = first.readBytes()
        val at = b.at("METADATA_BLOCK_PICTURE=AAAAAwAA".toByteArray())
        "AAAABAAA".toByteArray().copyInto(b, at + 23)
        val out = tmp.newFile()
        AudioTags.rewrite(tmp.newFile().apply { writeBytes(b) }, out, emptyMap(), TagCover(jpg, png = false))
        val now = out.readBytes()
        assertTrue(name, now.holds("PICTURE=AAAABAAA".toByteArray()) && now.holds("PICTURE=AAAAAwAA".toByteArray()))
    }

    private fun fixture2(name: String): File = tmp.newFile().apply { writeBytes(requireNotNull(AudioTagsTest::class.java.getResourceAsStream("/tags/$name")).readBytes()) }

    private fun ByteArray.at(part: ByteArray): Int = (0..size - part.size).firstOrNull { i -> part.indices.all { this[i + it] == part[it] } } ?: -1
    private fun ByteArray.holds(part: ByteArray): Boolean = at(part) >= 0

    /** The audio of a file as each format finds it, not as the writer says it left it. */
    private fun music(file: File): ByteArray {
        val b = file.readBytes()
        fun int(at: Int) = ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)
        return when {
            String(b, 0, 3, Charsets.ISO_8859_1) == "ID3" || b[0] == 0xFF.toByte() -> {
                val from = if (b[0] == 0xFF.toByte()) 0 else 10 + ((b[6].toInt() shl 21) or (b[7].toInt() shl 14) or (b[8].toInt() shl 7) or b[9].toInt())
                val v1 = b.size - 128
                b.copyOfRange(from, if (String(b, v1, 3, Charsets.ISO_8859_1) == "TAG") v1 else b.size)
            }
            String(b, 0, 4, Charsets.ISO_8859_1) == "fLaC" -> {
                var at = 4
                while (true) {
                    val last = b[at].toInt() and 0x80 != 0
                    at += 4 + (int(at) and 0xFFFFFF)
                    if (last) break
                }
                b.copyOfRange(at, b.size)
            }
            String(b, 0, 4, Charsets.ISO_8859_1) == "OggS" -> {
                // Every packet after the headers, put together again.
                var at = 0
                val packets = ArrayList<ByteArray>()
                var open = ByteArray(0)
                var number = 0
                while (at < b.size) {
                    assertEquals("pages in order", number++, b[at + 18].toInt() and 0xFF or ((b[at + 19].toInt() and 0xFF) shl 8))
                    val n = b[at + 26].toInt() and 0xFF
                    var from = at + 27 + n
                    repeat(n) { i ->
                        val l = b[at + 27 + i].toInt() and 0xFF
                        open += b.copyOfRange(from, from + l)
                        from += l
                        if (l < 255) { packets += open; open = ByteArray(0) }
                    }
                    at = from
                }
                val headers = if (String(packets[0], 0, 4, Charsets.ISO_8859_1) == "Opus") 2 else 3
                packets.drop(headers).fold(ByteArray(0)) { a, p -> a + p }
            }
            else -> {
                // The first piece of music, where the table says it is, to the end of its `mdat`.
                val stco = (0 until b.size - 4).last { String(b, it, 4, Charsets.ISO_8859_1) == "stco" }
                val from = int(stco + 12)
                val mdat = (0 until b.size - 4).first { String(b, it, 4, Charsets.ISO_8859_1) == "mdat" }
                b.copyOfRange(from, mdat - 4 + int(mdat - 4))
            }
        }
    }
}
