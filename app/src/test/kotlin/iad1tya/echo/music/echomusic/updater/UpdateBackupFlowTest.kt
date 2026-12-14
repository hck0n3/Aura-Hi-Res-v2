package iad1tya.echo.music.echomusic.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1244 (tenth review): the whole write-then-rotate of the pre-update copy, run against a fake folder that behaves like
 * the providers that bit us — no rename, no size, a copy cut short — so what is kept and what is deleted is checked as it
 * happens, not as text. Row 1176: the last full copy is never lost to a shrunk library, and nothing piles up either.
 */
class UpdateBackupFlowTest {

    private class FakeFolder(
        val canRename: Boolean = true,
        val reportsSize: Boolean = true,
        val exportFails: Boolean = false,
        /** Bytes the byte copy writes before failing; null = the whole file. */
        val copyCutAt: Int? = null,
    ) : UpdateBackupFlow.Folder {
        val files = linkedMapOf<String, ByteArray>()

        override fun names(): List<String> = files.keys.toList()

        override fun create(name: String): String? {
            if (name in files) return null
            files[name] = ByteArray(0)
            return name
        }

        override fun export(name: String): Boolean {
            if (exportFails) return false
            files[name] = ByteArray(5000) { 7 }
            return true
        }

        override fun rename(from: String, to: String): String? {
            if (!canRename || to in files) return null
            files[to] = files.remove(from) ?: return null
            return to
        }

        override fun copy(from: String, to: String): Long {
            val bytes = files[from] ?: return -1L
            val n = copyCutAt ?: bytes.size
            files[to] = bytes.copyOf(n)
            return if (copyCutAt != null) -1L else n.toLong()
        }

        override fun size(name: String): Long = if (reportsSize) (files[name]?.size ?: 0).toLong() else 0L

        override fun delete(name: String) {
            files.remove(name)
        }

        override fun exists(name: String): Boolean = name in files

        fun complete(name: String) = files[name]?.size == 5000
    }

    private fun name(day: Int) = UpdateBannerRules.backupFileName("202612%02d120000".format(day))
    private fun part(day: Int) = UpdateBannerRules.partialBackupName(name(day))

    @Test
    fun `a provider that cannot rename nor report a size keeps the previous copy and the complete part`() {
        val folder = FakeFolder(canRename = false, reportsSize = false)
        folder.files[name(1)] = ByteArray(5000) { 7 }
        val result = UpdateBackupFlow.write(folder, name(2), shrunk = false, anchor = null)
        assertEquals(name(2), result.copy)
        assertFalse("nothing to check the copy against", result.verified)
        assertTrue("the previous good copy stays", folder.complete(name(1)))
        assertTrue("the complete .part stays", folder.complete(part(2)))
    }

    @Test
    fun `a size-checked byte copy is verified, and only then do the older copies and the part go`() {
        val folder = FakeFolder(canRename = false, reportsSize = true)
        folder.files[name(1)] = ByteArray(5000) { 7 }
        val result = UpdateBackupFlow.write(folder, name(2), shrunk = false, anchor = null)
        assertTrue(result.verified)
        assertEquals(listOf(name(2)), folder.names())
    }

    @Test
    fun `a byte copy cut short keeps the complete part and every older copy`() {
        val folder = FakeFolder(canRename = false, reportsSize = true, copyCutAt = 100)
        folder.files[name(1)] = ByteArray(5000) { 7 }
        val result = UpdateBackupFlow.write(folder, name(2), shrunk = false, anchor = null)
        assertNull(result.copy)
        assertFalse(result.verified)
        assertTrue(folder.complete(name(1)))
        assertTrue(folder.complete(part(2)))
        assertFalse("the cut target goes", name(2) in folder.files)
    }

    @Test
    fun `a failed export touches nothing but its own part`() {
        val folder = FakeFolder(exportFails = true)
        folder.files[name(1)] = ByteArray(5000) { 7 }
        val result = UpdateBackupFlow.write(folder, name(2), shrunk = false, anchor = null)
        assertNull(result.copy)
        assertEquals(listOf(name(1)), folder.names())
    }

    @Test
    fun `a truncated final copy next to its complete part goes only after a verified copy`() {
        // Aura was closed in the middle of the byte copy: B3 cut, B3.part complete (fix 4).
        val folder = FakeFolder(canRename = true)
        folder.files[name(1)] = ByteArray(5000) { 7 }
        folder.files[name(3)] = ByteArray(100)
        folder.files[part(3)] = ByteArray(5000) { 7 }
        UpdateBackupFlow.write(folder, name(4), shrunk = false, anchor = null)
        assertEquals(listOf(name(4)), folder.names())
    }

    @Test
    fun `parts do not pile up on a provider whose copies always fail`() {
        val folder = FakeFolder(canRename = false, reportsSize = true, copyCutAt = 10)
        folder.files[name(1)] = ByteArray(5000) { 7 }
        for (day in 2..9) UpdateBackupFlow.write(folder, name(day), shrunk = false, anchor = null)
        assertEquals("the newest three complete parts", listOf(part(7), part(8), part(9)), folder.names())
        assertTrue(listOf(7, 8, 9).all { folder.complete(part(it)) })
    }

    @Test
    fun `copies do not pile up on a provider that never renames nor reports a size`() {
        val folder = FakeFolder(canRename = false, reportsSize = false)
        for (day in 1..9) UpdateBackupFlow.write(folder, name(day), shrunk = false, anchor = null)
        assertEquals(listOf(name(7), part(7), name(8), part(8), name(9), part(9)).sorted(), folder.names().sorted())
    }

    @Test
    fun `after unverified copies the last full copy and everything newer stay`() {
        val folder = FakeFolder(canRename = false, reportsSize = false)
        folder.files[name(1)] = ByteArray(5000) { 7 }
        for (day in 2..6) UpdateBackupFlow.write(folder, name(day), shrunk = false, anchor = name(1))
        assertTrue(folder.complete(name(1)))
        assertTrue((2..6).all { folder.complete(part(it)) })
    }

    @Test
    fun `a shrunk library never loses a bigger copy newer than the last full one`() {
        // Eleventh review's case: A verified (1000 songs); B (1100) ends as a complete part with a cut final copy (Aura
        // closed during the byte copy); the user deletes 700; the next copy is verified and shrunk.
        val folder = FakeFolder()
        folder.files[name(1)] = ByteArray(5000) { 7 }
        folder.files[name(2)] = ByteArray(100)
        folder.files[part(2)] = ByteArray(5000) { 7 }
        val result = UpdateBackupFlow.write(folder, name(3), shrunk = true, anchor = name(1))
        assertTrue(result.verified)
        assertEquals(listOf(name(1), name(2), part(2), name(3)), folder.names())
        assertTrue("the 1100-song state is still there", folder.complete(part(2)))
    }

    @Test
    fun `a shrunk library keeps the last full copy and rotates the rest, never piling up`() {
        val folder = FakeFolder()
        folder.files[name(1)] = ByteArray(5000) { 7 }
        var previous: String? = null
        for (day in 2..9) {
            val result = UpdateBackupFlow.write(folder, name(day), shrunk = true, anchor = name(1), previousShrunk = previous)
            if (result.verified) previous = result.copy
        }
        assertEquals(listOf(name(1), name(9)), folder.names())
    }

    @Test
    fun `a shrunk library with no known full copy deletes nothing`() {
        val folder = FakeFolder()
        folder.files[name(1)] = ByteArray(5000) { 7 }
        folder.files[part(2)] = ByteArray(5000) { 7 }
        UpdateBackupFlow.write(folder, name(3), shrunk = true, anchor = null)
        assertEquals(listOf(name(1), part(2), name(3)), folder.names())
    }

    @Test
    fun `a shrunk library whose last full copy is not in this folder deletes nothing`() {
        val folder = FakeFolder()
        folder.files[name(1)] = ByteArray(5000) { 7 }
        UpdateBackupFlow.write(folder, name(3), shrunk = true, anchor = name(0))
        assertEquals(listOf(name(1), name(3)), folder.names())
    }

    @Test
    fun `an unverified copy of a shrunk library never touches the last full copy`() {
        val folder = FakeFolder(canRename = false, reportsSize = false)
        folder.files[name(1)] = ByteArray(5000) { 7 }
        folder.files[name(2)] = ByteArray(5000) { 7 }
        folder.files[part(2)] = ByteArray(5000) { 7 }
        UpdateBackupFlow.write(folder, name(3), shrunk = true, anchor = name(1))
        assertTrue(folder.complete(name(1)))
        assertTrue("finished copies stay after an unverified one", folder.complete(name(2)))
        assertTrue(folder.complete(part(3)))
        assertTrue("a part newer than the last full copy stays", folder.complete(part(2)))
    }
}
