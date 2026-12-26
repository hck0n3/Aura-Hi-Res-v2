package iad1tya.echo.music.backup

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Review of registry rows 1176-1177 (owner 2026-12-13: «no quiero placebos allí»): a wiped or half-wiped library never pushes
 * the last full copy out, a second run next to a copy writes nothing, and the settings row names what really happened.
 */
class AutoBackupReviewPolicyTest {
    @Test
    fun `a library under half the last full copy is shrunk`() {
        assertFalse("no full copy yet: nothing to compare", AutoBackupPolicy.isShrunk(1, 0))
        assertFalse(AutoBackupPolicy.isShrunk(500, 1000))
        assertFalse(AutoBackupPolicy.isShrunk(1200, 1000))
        assertTrue(AutoBackupPolicy.isShrunk(499, 1000))
        assertTrue(AutoBackupPolicy.isShrunk(0, 1))
        assertFalse("no overflow on huge libraries", AutoBackupPolicy.isShrunk(Int.MAX_VALUE, Int.MAX_VALUE))
    }

    @Test
    fun `the anchor is never in what rotation deletes`() {
        val gone = listOf("Aura_auto_20261101120000.backup", "Aura_auto_20261102120000.backup")
        assertEquals(gone, AutoBackupPolicy.protecting(gone, null))
        assertEquals(listOf("Aura_auto_20261102120000.backup"), AutoBackupPolicy.protecting(gone, "Aura_auto_20261101120000.backup"))
        assertEquals(gone, AutoBackupPolicy.protecting(gone, "Aura_auto_20251231120000.backup"))
    }

    /** The worker's rotation step, run over days: a wipe on day 3 and a copy every day after it. */
    @Test
    fun `days of copies over a wiped library keep the last full copy`() {
        val folder = mutableListOf<String>()
        var lastFullSize = 0
        var anchor: String? = null
        fun run(day: Int, size: Int) {
            if (size == 0) return // empty: nothing written, nothing deleted
            val name = AutoBackupPolicy.fileName(LocalDateTime.of(2026, 11, day, 3, 0, 0))
            folder += name
            val shrunk = AutoBackupPolicy.isShrunk(size, lastFullSize)
            folder -= AutoBackupPolicy.protecting(AutoBackupPolicy.toDelete(folder), if (shrunk) anchor else null).toSet()
            if (!shrunk) {
                lastFullSize = size
                anchor = name
            }
        }
        run(1, 1000)
        run(2, 1010)
        for (day in 3..20) run(day, 40) // a sync left 40 of 1010 items
        val full = AutoBackupPolicy.fileName(LocalDateTime.of(2026, 11, 2, 3, 0, 0))
        assertTrue("the last full copy survives 18 shrunk copies", full in folder)
        assertEquals(AutoBackupPolicy.KEEP + 1, folder.size)
        for (day in 21..25) run(day, 0)
        assertTrue("an empty library deletes nothing", full in folder)
        run(26, 900) // the library is back: that copy becomes the new anchor and rotation resumes
        assertEquals(AutoBackupPolicy.fileName(LocalDateTime.of(2026, 11, 26, 3, 0, 0)), anchor)
        assertFalse("with a full copy written again, the old one rotates out as usual", full in folder)
        assertEquals(AutoBackupPolicy.KEEP, folder.size)
    }

    @Test
    fun `a run minutes after a copy is skipped, later ones are not`() {
        val ok = 1_000_000_000L
        assertFalse("never copied", AutoBackupPolicy.writtenRecently(0L, ok))
        assertTrue(AutoBackupPolicy.writtenRecently(ok, ok + 60_000L))
        assertFalse(AutoBackupPolicy.writtenRecently(ok, ok + AutoBackupPolicy.RECENT_MS))
        assertFalse("a clock set back does not block copies", AutoBackupPolicy.writtenRecently(ok, ok - 1))
    }

    @Test
    fun `the settings row names the latest outcome`() {
        fun s(lastOk: Long = 0, failed: Long = 0, db: Long = 0, empty: Long = 0, shrunk: Boolean = false, elsewhere: Boolean = false) =
            AutoBackupPolicy.status(lastOk, failed, db, empty, shrunk, elsewhere)
        assertEquals("row 2303", AutoBackupStatus.OK_ELSEWHERE, s(lastOk = 5, elsewhere = true))
        assertEquals(AutoBackupStatus.FOLDER_FAILED, s(lastOk = 5, failed = 6, elsewhere = true))
        assertEquals(AutoBackupStatus.PENDING, s())
        assertEquals(AutoBackupStatus.OK, s(lastOk = 5, failed = 3, db = 2, empty = 1))
        assertEquals(AutoBackupStatus.OK_SHRUNK, s(lastOk = 5, shrunk = true))
        assertEquals("not «choose the folder again»", AutoBackupStatus.DB_FAILED, s(lastOk = 5, db = 6))
        assertEquals("not «the first copy is made as soon as…»", AutoBackupStatus.EMPTY, s(empty = 6))
        assertEquals(AutoBackupStatus.EMPTY, s(lastOk = 5, empty = 6, shrunk = true))
        assertEquals(AutoBackupStatus.FOLDER_FAILED, s(lastOk = 5, failed = 6, db = 4))
        assertEquals("a copy after a failure clears it", AutoBackupStatus.OK, s(lastOk = 7, failed = 6))
    }
}
