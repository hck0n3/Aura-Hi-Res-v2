package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Owner 2026-12-04: what Aura completed from other platforms stays on the phone, within about 30 MB, the least recently opened going first. */
class CompletedDataStoreTest {

    private fun dir(): File = Files.createTempDirectory("completed").toFile()

    @Test
    fun `an entry survives a new store over the same folder`() {
        val dir = dir()
        assertTrue(CompletedDataStore(dir).write("list~sp~-~abc", "hola ñandú"))
        assertEquals("hola ñandú", CompletedDataStore(dir).read("list~sp~-~abc"))
        assertNull(CompletedDataStore(dir).read("other"))
        dir.deleteRecursively()
    }

    @Test
    fun `a cut or damaged file is ignored and removed`() {
        val dir = dir()
        val store = CompletedDataStore(dir)
        store.write("a", "x".repeat(500))
        val file = File(dir, "a")
        file.writeBytes(file.readBytes().copyOf(200))
        assertNull(store.read("a"))
        assertFalse(file.exists())
        store.write("b", "texto completo")
        val bytes = File(dir, "b").readBytes()
        bytes[bytes.size - 1] = 'X'.code.toByte()
        File(dir, "b").writeBytes(bytes)
        assertNull(store.read("b"))
        File(dir, "c").writeText("{\"not\":\"ours\"}")
        assertNull(store.read("c"))
        dir.deleteRecursively()
    }

    @Test
    fun `past the size the least recently opened go first`() {
        val dir = dir()
        var now = 1_000_000L
        val entry = "y".repeat(1_000)
        val size = CompletedDataStore.encode(entry).size.toLong()
        val store = CompletedDataStore(dir, maxBytes = size * 3, nowMs = { now })
        for (name in listOf("one", "two", "three")) {
            now += 10_000
            store.write(name, entry)
        }
        now += 10_000
        assertEquals(entry, store.read("one"))
        now += 10_000
        store.write("four", entry)
        assertNull(store.read("two"))
        assertEquals(entry, store.read("one"))
        assertEquals(entry, store.read("three"))
        assertEquals(entry, store.read("four"))
        assertTrue(store.sizeBytes() <= size * 3)
        assertFalse(store.write("huge", "z".repeat(size.toInt() * 4)))
        dir.deleteRecursively()
    }

    @Test
    fun `a name that is not a plain file name is refused`() {
        val dir = dir()
        val store = CompletedDataStore(dir)
        assertFalse(store.write("../escape", "x"))
        assertNull(store.read("../escape"))
        dir.deleteRecursively()
    }
}
