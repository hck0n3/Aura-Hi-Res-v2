package iad1tya.echo.music.echomusic.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1244 (tenth and twelfth reviews): the whole write-then-rotate of the pre-update copy, run against a fake folder that
 * behaves like the providers that bit us — no rename, no size, a copy cut short — so what is kept and what is deleted is
 * checked as it happens, not as text. Rotation as the «Copia automática» (row 1176): the five newest copies, the largest one
 * and the last full one stay, whatever the library did; at most three `.part` files with no finished copy.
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

        /** The size of the next library ZIP (it follows the library's size). */
        var librarySize = 5000

        override fun names(): List<String> = files.keys.toList()

        override fun create(name: String): String? {
            if (name in files) return null
            files[name] = ByteArray(0)
            return name
        }

        override fun export(name: String): Boolean {
            if (exportFails) return false
            files[name] = ByteArray(librarySize) { 7 }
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

        fun complete(name: String, size: Int = 5000) = files[name]?.size == size

        fun finished() = files.keys.filter(UpdateBannerRules::isPreUpdateBackup)

        fun orphanParts() = files.keys.filter { UpdateBannerRules.isPartialBackup(it) && it.removeSuffix(UpdateBannerRules.PARTIAL_SUFFIX) !in files }
    }

    private fun name(day: Int) = UpdateBannerRules.backupFileName("202612%02d120000".format(day))
    private fun part(day: Int) = UpdateBannerRules.partialBackupName(name(day))

    @Test
    fun `a provider that cannot rename nor report a size keeps the previous copy and the complete part`() {
        val folder = FakeFolder(canRename = false, reportsSize = false)
        folder.files[name(1)] = ByteArray(5000) { 7 }
        val result = UpdateBackupFlow.write(folder, name(2), anchor = null)
        assertEquals(name(2), result.copy)
        assertFalse("nothing to check the copy against", result.verified)
        assertTrue("the previous good copy stays", folder.complete(name(1)))
        assertTrue("the complete .part stays", folder.complete(part(2)))
    }

    @Test
    fun `a size-checked byte copy is verified, its own part goes and the older copies stay`() {
        val folder = FakeFolder(canRename = false, reportsSize = true)
        folder.files[name(1)] = ByteArray(5000) { 7 }
        val result = UpdateBackupFlow.write(folder, name(2), anchor = null)
        assertTrue(result.verified)
        assertEquals(listOf(name(1), name(2)), folder.names())
    }

    @Test
    fun `a byte copy cut short keeps the complete part and every older copy`() {
        val folder = FakeFolder(canRename = false, reportsSize = true, copyCutAt = 100)
        folder.files[name(1)] = ByteArray(5000) { 7 }
        val result = UpdateBackupFlow.write(folder, name(2), anchor = null)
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
        val result = UpdateBackupFlow.write(folder, name(2), anchor = null)
        assertNull(result.copy)
        assertEquals(listOf(name(1)), folder.names())
    }

    @Test
    fun `a failed copy never deletes a finished copy`() {
        val folder = FakeFolder(canRename = false, reportsSize = true, copyCutAt = 10)
        for (day in 1..9) folder.files[name(day)] = ByteArray(5000) { 7 }
        UpdateBackupFlow.write(folder, name(20), anchor = null)
        assertTrue((1..9).all { folder.complete(name(it)) })
    }

    @Test
    fun `a cut copy stays with its complete part`() {
        // Aura was closed in the middle of the byte copy: B3 cut, B3.part complete.
        val folder = FakeFolder(canRename = true)
        folder.files[name(1)] = ByteArray(5000) { 7 }
        folder.files[name(3)] = ByteArray(100)
        folder.files[part(3)] = ByteArray(5000) { 7 }
        UpdateBackupFlow.write(folder, name(4), anchor = null)
        assertTrue(folder.complete(part(3)))
        assertEquals(listOf(name(1), name(3), part(3), name(4)), folder.names())
    }

    @Test
    fun `ten updates with any provider keep at most five copies, the largest and the last full one, and three orphan parts`() {
        val providers = listOf(
            FakeFolder(),
            FakeFolder(canRename = false, reportsSize = true),
            FakeFolder(canRename = false, reportsSize = false),
            FakeFolder(canRename = false, reportsSize = true, copyCutAt = 10),
            FakeFolder(canRename = false, reportsSize = false, copyCutAt = 10),
        )
        for (folder in providers) {
            folder.files[name(1)] = ByteArray(5000) { 7 }
            for (day in 2..12) {
                folder.librarySize = 3000 + 100 * day
                UpdateBackupFlow.write(folder, name(day), anchor = name(1))
            }
            assertTrue(folder.names().toString(), folder.finished().size <= UpdateBannerRules.BACKUP_KEEP + 2)
            assertTrue(folder.names().toString(), folder.orphanParts().size <= UpdateBannerRules.ORPHAN_PARTS_KEEP)
            assertTrue("the last full copy stays", folder.complete(name(1)))
        }
    }

    @Test
    fun `a library trimmed and then wiped keeps its earlier copies and the biggest one`() {
        // Twelfth review, finding 1: 1000 songs (A), trimmed to 450, months later 490 (C490), then a wipe to 30 (C30).
        val folder = FakeFolder()
        folder.librarySize = 10_000
        UpdateBackupFlow.write(folder, name(1), anchor = null)
        folder.librarySize = 4_500
        UpdateBackupFlow.write(folder, name(2), anchor = name(1))
        folder.librarySize = 4_900
        UpdateBackupFlow.write(folder, name(3), anchor = name(1))
        folder.librarySize = 300
        UpdateBackupFlow.write(folder, name(4), anchor = name(1))
        assertTrue("C490 is still there", folder.complete(name(3), 4_900))
        // Ten more updates of the wiped library: the 1000-song copy is the largest; it stays even with no anchor known.
        for (day in 5..14) UpdateBackupFlow.write(folder, name(day), anchor = null)
        assertTrue(folder.complete(name(1), 10_000))
        assertEquals(UpdateBannerRules.BACKUP_KEEP + 1, folder.finished().size)
    }

    @Test
    fun `a provider whose copies always fail keeps its biggest library through a wipe`() {
        // Finding 2: such a provider never verifies (no reference size, no anchor); 2000 songs, then a wipe to 50.
        val folder = FakeFolder(canRename = false, reportsSize = true, copyCutAt = 10)
        folder.librarySize = 20_000
        for (day in 1..3) UpdateBackupFlow.write(folder, name(day), anchor = null)
        folder.librarySize = 500
        for (day in 4..12) UpdateBackupFlow.write(folder, name(day), anchor = null)
        assertTrue("one 2000-song copy remains", folder.files.values.any { it.size == 20_000 })
        assertTrue(folder.orphanParts().size <= UpdateBannerRules.ORPHAN_PARTS_KEEP)
    }

    @Test
    fun `with no stored reference the first small copy never deletes the big one`() {
        // Finding 5: a reinstall (or Android 8–9's public folder) finds older copies and knows nothing about them.
        val folder = FakeFolder()
        folder.files[name(1)] = ByteArray(20_000) { 7 }
        for (day in 2..8) folder.files[name(day)] = ByteArray(1_000) { 7 }
        folder.librarySize = 500
        UpdateBackupFlow.write(folder, name(9), anchor = null)
        assertTrue(folder.complete(name(1), 20_000))
        assertEquals(listOf(name(1), name(5), name(6), name(7), name(8), name(9)), folder.names())
    }

    @Test
    fun `names out of order after a clock change still keep the largest copy`() {
        // A copy named in local time ahead of UTC looks newer than later UTC-named ones; the big one stays regardless.
        val folder = FakeFolder()
        folder.files[UpdateBannerRules.backupFileName("20261231235959")] = ByteArray(1_000) { 7 }
        folder.files[name(1)] = ByteArray(20_000) { 7 }
        folder.librarySize = 500
        for (day in 2..12) UpdateBackupFlow.write(folder, name(day), anchor = null)
        assertTrue(folder.complete(name(1), 20_000))
        assertTrue(folder.finished().size <= UpdateBannerRules.BACKUP_KEEP + 1)
    }

    @Test
    fun `a provider with no sizes keeps the biggest library through a wipe, by the reference written as beforeInstall does`() {
        // Thirteenth review: such a provider never verifies and no copy can be the «largest»; the reference (anchor and
        // library size) is written after any finished copy of a library that did not shrink, as UpdateBackup.beforeInstall.
        val folder = FakeFolder(canRename = false, reportsSize = false)
        var lastSize = 0
        var anchor: String? = null
        fun update(day: Int, songs: Int) {
            folder.librarySize = songs * 10
            val shrunk = UpdateBannerRules.libraryShrunk(songs, lastSize)
            val result = UpdateBackupFlow.write(folder, name(day), anchor)
            if (UpdateBannerRules.becomesReference(result.copy, shrunk)) {
                lastSize = songs
                anchor = result.copy
            }
        }
        update(1, 2_000)
        for (day in 2..9) update(day, 50)
        assertEquals(name(1), anchor)
        assertTrue("a complete 20 000 file remains", folder.files.values.any { it.size == 20_000 })
        assertTrue(folder.complete(part(1), 20_000))
    }

    @Test
    fun `a bigger orphan part never takes the largest copy's place`() {
        // Thirteenth review: an orphan part may be an export cut short; the biggest finished copy stays anyway.
        val folder = FakeFolder()
        folder.files[name(1)] = ByteArray(10_000) { 7 }
        folder.files[part(2)] = ByteArray(12_000) { 7 }
        folder.librarySize = 1_000
        for (day in 3..9) UpdateBackupFlow.write(folder, name(day), anchor = null)
        assertTrue(folder.complete(name(1), 10_000))
        assertTrue("and the orphan part keeps its own place", part(2) in folder.files)
    }

    @Test
    fun `a provider with no sizes keeps the largest library's copy when a smaller one becomes the reference`() {
        // Fourteenth review: 2000 songs, then 1200 (not «shrunk», so the reference moves), then ten more updates.
        val folder = FakeFolder(canRename = false, reportsSize = false)
        var lastSize = 0
        var anchor: String? = null
        var biggestSize = 0
        var biggest: String? = null
        fun update(day: Int, songs: Int) {
            folder.librarySize = songs * 10
            val shrunk = UpdateBannerRules.libraryShrunk(songs, lastSize)
            val result = UpdateBackupFlow.write(folder, name(day), anchor, biggest)
            if (UpdateBannerRules.becomesReference(result.copy, shrunk)) {
                lastSize = songs
                anchor = result.copy
            }
            if (UpdateBannerRules.becomesBiggest(result.copy, songs, biggestSize)) {
                biggestSize = songs
                biggest = result.copy
            }
        }
        update(1, 2_000)
        update(2, 1_200)
        for (day in 3..12) update(day, 1_200)
        assertEquals(name(1), biggest)
        assertTrue("the 2000-song copy remains", name(1) in folder.files)
        assertTrue("with its complete part", folder.complete(part(1), 20_000))
    }
}
