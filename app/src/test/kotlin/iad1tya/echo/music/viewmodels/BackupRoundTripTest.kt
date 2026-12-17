package iad1tya.echo.music.viewmodels

import iad1tya.echo.music.backup.AutoBackupPolicy
import iad1tya.echo.music.edge.BackupCrypto
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.time.LocalDateTime
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1179 (owner 2026-12-13: «no quiero placebos» in backups): RUNS the real archive writer of the local, automatic
 * and cloud copies ([BackupRestoreViewModel.LibraryBackupZip.writeEntries]) and reads the archive back with the restore's own
 * rule ([BackupRestoreViewModel.restorablePrefFile]), so what a copy holds is what comes back, byte for byte, and nothing else.
 */
class BackupRoundTripTest {
    private val whitelist = listOf("nanosonic_eq_profiles", "echo_eq_prefs", "eq_device_profiles", "echomusic_settings")
    private val neverInACopy = listOf("jr_license", "aura_edge", "tidal_tokens", "amazon_music_session", "device_sync_state", "aura_live_radio")

    private fun tempDir(): File = Files.createTempDirectory("aura-backup-test").toFile().also { it.deleteOnExit() }

    /** A fake data dir: song.db snapshot bytes and a shared_prefs folder with the whitelist and files that must never travel. */
    private fun dataDir(present: List<String> = whitelist): Pair<File, File> {
        val dir = tempDir()
        val db = File(dir, "snapshot.db").apply { writeBytes(ByteArray(4096) { (it % 251).toByte() }) }
        val prefs = File(dir, "shared_prefs").apply { mkdirs() }
        (present + neverInACopy).forEach { File(prefs, "$it.xml").writeText("<map><string name=\"k\">$it</string></map>") }
        return db to prefs
    }

    private fun archive(db: File, prefs: File): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { BackupRestoreViewModel.LibraryBackupZip.writeEntries(it, db, prefs) }
        return bytes.toByteArray()
    }

    private fun entries(zip: ByteArray): LinkedHashMap<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zip)).use { input ->
            var e = input.nextEntry
            while (e != null) {
                out[e.name] = input.readBytes()
                e = input.nextEntry
            }
        }
        return out
    }

    @Test
    fun `a copy holds the database and the whitelisted prefs, and restoring it gives the same files back`() {
        val (db, prefs) = dataDir()
        val got = entries(archive(db, prefs))
        assertEquals(listOf("song.db") + whitelist.map { "shared_prefs/$it.xml" }, got.keys.toList())
        assertArrayEquals("the database comes back byte for byte", db.readBytes(), got.getValue("song.db"))
        for ((name, bytes) in got) {
            if (name == "song.db") continue
            val target = BackupRestoreViewModel.restorablePrefFile(name)
            assertEquals("$name is restored to its own file", name.substringAfter("shared_prefs/"), target)
            assertArrayEquals(name, File(prefs, target!!).readBytes(), bytes)
        }
    }

    @Test
    fun `row 1605 - the hidden lists travel in the copy as their own entry, last`() {
        val (db, prefs) = dataDir()
        val json = """{"artists":["UCabc"],"songs":["xyz12345678"]}"""
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { BackupRestoreViewModel.LibraryBackupZip.writeEntries(it, db, prefs, json) }
        val got = entries(bytes.toByteArray())
        assertEquals(BackupRestoreViewModel.DISLIKES_FILENAME, got.keys.last())
        assertEquals(json, got.getValue(BackupRestoreViewModel.DISLIKES_FILENAME).toString(Charsets.UTF_8))
        // Not a pref file: it is never written into shared_prefs.
        assertEquals(null, BackupRestoreViewModel.restorablePrefFile(BackupRestoreViewModel.DISLIKES_FILENAME))
    }

    @Test
    fun `the session, the licence, tokens and other app files never enter a copy`() {
        val (db, prefs) = dataDir()
        val names = entries(archive(db, prefs)).keys
        for (name in neverInACopy) assertFalse(name, names.any { name in it })
        assertFalse("the settings DataStore (cookie, visitorData, account)", names.contains(BackupRestoreViewModel.SETTINGS_FILENAME))
    }

    @Test
    fun `a missing pref is simply not in the copy`() {
        val (db, prefs) = dataDir(present = listOf("echo_eq_prefs"))
        assertEquals(listOf("song.db", "shared_prefs/echo_eq_prefs.xml"), entries(archive(db, prefs)).keys.toList())
    }

    @Test
    fun `the restore writes only whitelisted prefs, by their own name, whatever path the archive gives`() {
        assertNull(BackupRestoreViewModel.restorablePrefFile("shared_prefs/jr_license.xml"))
        assertNull(BackupRestoreViewModel.restorablePrefFile(BackupRestoreViewModel.SETTINGS_FILENAME))
        assertNull(BackupRestoreViewModel.restorablePrefFile("shared_prefs/../../databases/song.xml"))
        assertNull(BackupRestoreViewModel.restorablePrefFile("files/shared_prefs/echo_eq_prefs.xml"))
        assertNull(BackupRestoreViewModel.restorablePrefFile("shared_prefs/echo_eq_prefs.json"))
        assertEquals("a traversal is cut to its basename", "echo_eq_prefs.xml", BackupRestoreViewModel.restorablePrefFile("shared_prefs/../../echo_eq_prefs.xml"))
    }

    @Test
    fun `a cloud copy is the same archive, encrypted, and opens only with its own secret`() {
        val (db, prefs) = dataDir()
        val zip = archive(db, prefs)
        val secret = BackupCrypto.secretFor("ABCDEFGHJKMNPQRSTUVW", null, null)!!
        val sealed = BackupCrypto.encrypt(secret, zip)
        assertTrue(String(zip, Charsets.ISO_8859_1).contains("song.db"))
        assertFalse("the server never sees what is inside", String(sealed, Charsets.ISO_8859_1).contains("song.db"))
        assertArrayEquals(zip, BackupCrypto.decrypt(secret, sealed))
        assertNull(BackupCrypto.decrypt(BackupCrypto.secretFor("ABCDEFGHJKMNPQRSTUVX", null, null)!!, sealed))
        assertEquals(entries(zip).keys, entries(BackupCrypto.decrypt(secret, sealed)!!).keys)
    }

    @Test
    fun `an automatic copy is named so the restore picker and the rotation both find it`() {
        val name = AutoBackupPolicy.fileName(LocalDateTime.of(2026, 12, 13, 9, 0, 0))
        assertTrue(name.endsWith(".backup"))
        assertTrue(AutoBackupPolicy.isAutoBackup(name))
    }
}
