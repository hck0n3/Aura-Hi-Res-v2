package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** Owner 2026-12-04: what Apple says about an album or a song (notes, credits, label, date, Hi-Res / Atmos) stays on the phone. */
class AppleInfoDiskTest {

    private val album = AppleInfoDisk.Album(
        appleId = "1787022393",
        releaseDate = "2025-01-05",
        copyright = "℗ 2025 Rimas Entertainment",
        notes = "Notas del editor",
        notesLanguage = "es-MX",
        url = "https://music.apple.com/mx/album/x/1787022393",
        lossless = true,
        dolbyAtmos = true,
    )

    @Test
    fun `an answer survives a new store and is read only by its own name`() {
        val dir = Files.createTempDirectory("apple").toFile()
        val name = AppleInfoDisk.albumFile("MPREb_abc", "es-MX")!!
        AppleInfoDisk.write(CompletedDataStore(dir), name, AppleInfoDisk.Album.serializer(), album, null) { it.appleId.isEmpty() }
        val kept = AppleInfoDisk.read(CompletedDataStore(dir), name, AppleInfoDisk.Album.serializer())
        assertEquals(album, kept?.value)
        assertTrue(kept!!.fresh(System.currentTimeMillis()))
        val text = AppleInfoDisk.encode(AppleInfoDisk.Album.serializer(), name, album, 1L)
        assertNull(AppleInfoDisk.decode(AppleInfoDisk.Album.serializer(), "album~other~es", text))
        assertNull(AppleInfoDisk.decode(AppleInfoDisk.Album.serializer(), name, text.dropLast(4)))
        dir.deleteRecursively()
    }

    @Test
    fun `row 1039 - an album kept before the song-count check reads as unchecked, one kept after as checked`() {
        val name = AppleInfoDisk.albumFile("MPREb_abc", "es-MX")!!
        assertFalse(album.countChecked)
        assertFalse(AppleInfoDisk.decode(AppleInfoDisk.Album.serializer(), name, AppleInfoDisk.encode(AppleInfoDisk.Album.serializer(), name, album, 1L))!!.value.countChecked)
        val checked = album.copy(countChecked = true)
        assertTrue(AppleInfoDisk.decode(AppleInfoDisk.Album.serializer(), name, AppleInfoDisk.encode(AppleInfoDisk.Album.serializer(), name, checked, 1L))!!.value.countChecked)
    }

    @Test
    fun `a day old answer is only shown until the live one, which never replaces it with nothing`() {
        val kept = AppleInfoDisk.Kept(album, at = 1_000L)
        assertTrue(kept.fresh(1_000L + AppleInfoDisk.CHECK_EVERY_MS - 1))
        assertFalse(kept.fresh(1_000L + AppleInfoDisk.CHECK_EVERY_MS))
        val none = AppleInfoDisk.Album(appleId = "")
        assertFalse(AppleInfoDisk.replaces(none, kept) { it.appleId.isEmpty() })
        assertTrue(AppleInfoDisk.replaces(none, null) { it.appleId.isEmpty() })
        assertTrue(AppleInfoDisk.replaces(album.copy(notes = "Nuevas"), kept) { it.appleId.isEmpty() })
    }

    @Test
    fun `the album page and the player share the notes of one Apple album and language`() {
        assertEquals("1787022393", AppleInfoDisk.appleIdOf("https://music.apple.com/mx/album/kloufrens/1787022393"))
        assertNull(AppleInfoDisk.appleIdOf("https://music.apple.com/mx/album/kloufrens/"))
        assertEquals(AppleInfoDisk.notesFile("1787022393", "es-MX"), AppleInfoDisk.notesFile("1787022393", "es"))
        assertEquals("credits~abcdefghijk~en", AppleInfoDisk.creditsFile("abcdefghijk", "en-US"))
        assertNull(AppleInfoDisk.albumFile("bad/id", "es"))
        // Review fix: Chinese and Portuguese keep their script / region (their texts differ).
        assertEquals("credits~abcdefghijk~zh-tw", AppleInfoDisk.creditsFile("abcdefghijk", "zh-TW"))
        assertEquals("credits~abcdefghijk~pt-br", AppleInfoDisk.creditsFile("abcdefghijk", "pt_BR"))
        assertTrue(AppleInfoDisk.creditsFile("abcdefghijk", "pt-BR") != AppleInfoDisk.creditsFile("abcdefghijk", "pt-PT"))
    }

    @Test
    fun `an empty live answer keeps the stored one and renews its time, so it is asked at most once a day`() {
        val dir = Files.createTempDirectory("apple").toFile()
        val disk = CompletedDataStore(dir)
        val name = AppleInfoDisk.albumFile("MPREb_abc", "es")!!
        disk.write(name, AppleInfoDisk.encode(AppleInfoDisk.Album.serializer(), name, album, 1_000L))
        val old = AppleInfoDisk.read(disk, name, AppleInfoDisk.Album.serializer())
        AppleInfoDisk.write(disk, name, AppleInfoDisk.Album.serializer(), AppleInfoDisk.Album(appleId = ""), old) { it.appleId.isEmpty() }
        val kept = AppleInfoDisk.read(disk, name, AppleInfoDisk.Album.serializer())!!
        assertEquals(album, kept.value)
        assertTrue(kept.fresh(System.currentTimeMillis()))
        dir.deleteRecursively()
    }
}
