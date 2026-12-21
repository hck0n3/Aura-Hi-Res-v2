package iad1tya.echo.music.backup

import iad1tya.echo.music.edge.BackupCrypto
import iad1tya.echo.music.edge.BackupParts
import iad1tya.echo.music.utils.LibraryPin
import iad1tya.echo.music.utils.LibraryPinKind
import iad1tya.echo.music.utils.LibraryPins
import iad1tya.echo.music.viewmodels.BackupRestoreViewModel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry rows 1827–1832 (owner 2026-12-21: «revisa que todo lo que tenga que ver con copias de seguridad local y nube estén
 * funcionando bien y la sincronización de biblioteca, todo es importante»).
 */
class BackupSyncReviewTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    // ── row 1827: a failed pins read is not «unpin everything» ────────────────────────────────────────────────────────────────

    @Test
    fun `row 1827 - a pins read that fails fails the whole library read`() {
        val adapter = main("devicesync/LibrarySyncAdapter.kt")
        assertTrue(adapter.contains("pins?.let { facts.putAll(it.readLocal(keyOfRow)) }"))
        assertFalse("swallowing it turned every pin into an unpin on every device", adapter.contains("runCatching { it.readLocal(keyOfRow) }"))
    }

    // ── row 1828: a change made while its previous value was in flight goes out after the ack ───────────────────────────────

    @Test
    fun `row 1828 - the ack kicks a push for a key changed again while it travelled`() {
        val sync = main("devicesync/LibrarySync.kt")
        val ack = sync.substringAfter("private suspend fun onAckLocked(").substringBefore("// ── outgoing")
        assertTrue(ack.contains("} else if (now != null && now.pending) {"))
        assertTrue(ack.contains("changedMeanwhile = true"))
        assertTrue(ack.contains("if (changedMeanwhile) kick(fast = true)"))
        // and a failed re-read of the baseline never aborts a page already applied (review of row 1827)
        assertTrue(sync.contains("if (runCatching { readBaselineLocked() }.isFailure) dropBaseline()"))
    }

    // ── row 1829: no plain copy stays in the cache ───────────────────────────────────────────────────────────────────────────

    @Test
    fun `row 1829 - the cloud copy's temp files are deleted, old leftovers only`() {
        val screen = main("ui/screens/settings/BackupAndRestore.kt")
        assertTrue(screen.contains("} finally {\n                                                tmp.delete()"))
        val sweep = screen.substringAfter("private fun deleteCloudTemps(").substringBefore("\n}")
        assertTrue("a copy still in use keeps its file", sweep.contains("f.lastModified() < cutoff"))
        assertEquals(2, Regex("""deleteCloudTemps\(context\)""").findAll(screen).count())
    }

    // ── row 1830: Biblioteca ▸ Fijados travels in the copy ───────────────────────────────────────────────────────────────────

    private fun pin(id: String, local: Boolean = false, kind: LibraryPinKind = LibraryPinKind.PLAYLIST) =
        LibraryPin(kind, id, "t-$id", local = local)

    @Test
    fun `row 1830 - the copy holds the pins as their own last entry`() {
        val dir = Files.createTempDirectory("aura-pins-test").toFile().also { it.deleteOnExit() }
        val db = File(dir, "snapshot.db").apply { writeBytes(ByteArray(1024) { it.toByte() }) }
        val prefs = File(dir, "shared_prefs").apply { mkdirs() }
        val json = LibraryPins.encode(listOf(pin("PL1"), pin("UCx", kind = LibraryPinKind.ARTIST)))
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { BackupRestoreViewModel.LibraryBackupZip.writeEntries(it, db, prefs, null, pinsJson = json) }
        val names = ArrayList<String>()
        var got: String? = null
        ZipInputStream(ByteArrayInputStream(bytes.toByteArray())).use { input ->
            var e = input.nextEntry
            while (e != null) {
                names += e.name
                if (e.name == BackupRestoreViewModel.PINS_FILENAME) got = input.readBytes().toString(Charsets.UTF_8)
                e = input.nextEntry
            }
        }
        assertEquals(BackupRestoreViewModel.PINS_FILENAME, names.last())
        assertEquals(json, got)
        assertTrue(BackupExclusions.allows(BackupRestoreViewModel.PINS_FILENAME))
        val vm = main("viewmodels/BackupRestoreViewModel.kt")
        assertTrue("the guest's copy carries none", vm.contains("val pins = if (!owner) null else runCatching {"))
        assertTrue(vm.contains("PinsBackup.merged(p[iad1tya.echo.music.constants.LibraryPinsKey], json, dbClosedForRestore)"))
    }

    @Test
    fun `row 1830 - restoring keeps the backup's pins and this device's own, but not its local lists of a replaced library`() {
        val device = LibraryPins.encode(listOf(pin("row7", local = true), pin("PLdev"), pin("PL1")))
        val backup = LibraryPins.encode(listOf(pin("PL1"), pin("row3", local = true)))
        val replaced = LibraryPins.parse(PinsBackup.merged(device, backup, dbReplaced = true)).map { it.id }
        assertEquals(listOf("PL1", "row3", "PLdev"), replaced)
        val kept = LibraryPins.parse(PinsBackup.merged(device, backup, dbReplaced = false)).map { it.id }
        assertEquals(listOf("PL1", "row3", "row7", "PLdev"), kept)
        assertEquals("an unreadable entry changes nothing", device, PinsBackup.merged(device, "not json", dbReplaced = true))
        val many = LibraryPins.encode((1..LibraryPins.MAX_PINS).map { pin("PL$it") })
        assertEquals(LibraryPins.MAX_PINS, LibraryPins.parse(PinsBackup.merged(LibraryPins.encode(listOf(pin("extra"))), many, true)).size)
    }

    // ── row 1831: every license finds its copies after typing a code ─────────────────────────────────────────────────────────

    @Test
    fun `row 1831 - the license fallback is not limited to a master key`() {
        val screen = main("ui/screens/settings/BackupAndRestore.kt")
        val fallback = screen.substringAfter("private fun licenseSecret(").substringBefore("\n}")
        assertFalse(fallback.contains("isMasterKey"))
        assertTrue(screen.contains("if (download.exceptionOrNull()?.message == \"no-backup\" && older != null && older != secret) {"))
    }

    // ── row 1832: a big library goes to the cloud in parts ───────────────────────────────────────────────────────────────────

    @Test
    fun `row 1832 - a copy that fits stays one old-style copy, a bigger one becomes parts`() {
        assertEquals(1, BackupParts.count(10L))
        assertEquals(1, BackupParts.count(BackupParts.CHUNK_BYTES.toLong()))
        assertEquals(2, BackupParts.count(BackupParts.CHUNK_BYTES + 1L))
        assertEquals(3, BackupParts.count(BackupParts.CHUNK_BYTES * 3L))
        // a part with its header and the encryption still fits one Worker copy (24 MB, the app's own check keeps 1 KB aside)
        assertTrue(BackupParts.HEADER_BYTES + BackupParts.CHUNK_BYTES + 50 <= 24 * 1024 * 1024 - 1024)
        // each upload's token has its own tail addresses: no other upload (a second tap, another phone) writes or deletes them
        val a = ByteArray(BackupParts.TOKEN_BYTES) { 1 }
        val b = ByteArray(BackupParts.TOKEN_BYTES) { 2 }
        assertTrue(BackupCrypto.backupId(BackupParts.tailSecret("s", a, 1)) != BackupCrypto.backupId("s"))
        assertTrue(BackupCrypto.backupId(BackupParts.tailSecret("s", a, 1)) != BackupCrypto.backupId(BackupParts.tailSecret("s", b, 1)))
        assertArrayEquals(a, BackupParts.unhex(BackupParts.hex(a)))
        val signed = ByteArray(BackupParts.TOKEN_BYTES) { (-it - 1).toByte() }
        assertArrayEquals("negative bytes too", signed, BackupParts.unhex(BackupParts.hex(signed)))
        assertNull(BackupParts.unhex("zz"))
    }

    @Test
    fun `row 1832 - parts frame, encrypt and come back to the same bytes, and a stray part is told apart`() {
        val zip = ByteArray(70_000) { (it * 31 % 251).toByte() }
        val token = ByteArray(BackupParts.TOKEN_BYTES) { it.toByte() }
        val slices = listOf(zip.copyOfRange(0, 30_000), zip.copyOfRange(30_000, 60_000), zip.copyOfRange(60_000, 70_000))
        val stored = slices.mapIndexed { i, slice ->
            // every part is encrypted with the user's own secret (only its address differs), exactly as EdgeClient.backupUpload does
            BackupCrypto.encrypt("code:ABC", BackupParts.frame(token, i, slices.size, slice))
        }
        val head = BackupParts.parse(BackupCrypto.decrypt("code:ABC", stored[0])!!)!!
        assertEquals(3, head.number)
        val out = ByteArrayOutputStream().apply { write(head.slice) }
        for (i in 1 until head.number) {
            val part = BackupParts.parse(BackupCrypto.decrypt("code:ABC", stored[i])!!)!!
            assertTrue(BackupParts.belongs(part, head.token, i))
            out.write(part.slice)
        }
        assertArrayEquals(zip, out.toByteArray())
        val other = BackupParts.parse(BackupParts.frame(ByteArray(BackupParts.TOKEN_BYTES) { 9 }, 1, 3, ByteArray(4)))!!
        assertFalse("a tail of another upload", BackupParts.belongs(other, head.token, 1))
        assertNull("an old single copy is the ZIP itself", BackupParts.parse("PK\u0003\u0004 old zip".toByteArray()))
    }

    @Test
    fun `row 1832 - the head goes up last, a failed upload deletes its parts, a restore falls back only on a missing part`() {
        val client = main("edge/EdgeClient.kt")
        val upload = client.substringAfter("suspend fun backupUpload(").substringBefore("suspend fun backupDownload(")
        assertTrue(upload.contains("for (index in (1 until total) + 0) {"))
        assertTrue("the same key as the download", upload.contains("val bytes = BackupCrypto.encrypt(secret, BackupParts.frame(token, index, total, slice))"))
        assertTrue(upload.contains("tailIds.forEach { deleteCopies(s.base, it) }"))
        assertTrue(upload.contains("if (!isActive) return@use \"cancelled\""))
        assertTrue("its parts live at its own token's addresses", upload.contains("BackupParts.tailSecret(secret, token, it)"))
        val download = client.substringAfter("suspend fun backupDownload(").substringBefore("/** PUT one encrypted copy")
        assertTrue(download.contains("BackupCrypto.decrypt(secret, partRaw)"))
        assertFalse(download.contains("decrypt(BackupParts"))
        assertTrue(download.contains("for (n in numbers) {"))
        assertTrue("a server error is reported, not an older copy restored", download.contains("if (code != 200) return@withContext Result.failure(IllegalStateException(\"status-\$code\"))"))
        assertTrue(download.contains("if (partCode != 200 && partCode != 404) serverError = partCode"))
        assertTrue(client.contains("if (total > BackupParts.MAX_PARTS) return@withContext Result.failure(IllegalStateException(\"too-big\"))"))
    }
}
