package iad1tya.echo.music.utils

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2030 — Aura's red dots go off: no permanent one in Ajustes, and her notices leave the shade on open or after a day. */
class TemporaryNoticesGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `no settings row carries a dot that never goes off`() {
        val lit = File(root, "app/src/main/kotlin").walkTopDown().filter { it.extension == "kt" }
            .filter { it.readText().contains(Regex("""showBadge\s*=\s*true""")) }.map { it.name }.toList()
        assertEquals("un punto fijo en el código no se apaga nunca", emptyList<String>(), lit)
    }

    @Test
    fun `opening Aura clears the notices the app already tells`() {
        val onStart = main("MainActivity.kt").substringAfter("override fun onStart() {").substringBefore("\n    }\n")
        assertTrue(onStart.contains("TemporaryNotices.clearOnOpen(this)"))
        val clear = main("utils/TemporaryNotices.kt").substringAfter("fun clearOnOpen(")
        listOf("RELEASE_ALERT_ID", "UPDATED_ID", "WEEKLY_SUMMARY_ID", "RELEASE_SAVED_ID", "IMPORT_RESULT_ID").forEach { assertTrue(it, clear.contains(it)) }
    }

    @Test
    fun `every notice that waits for a tap also expires`() {
        listOf(
            "MainActivity.kt",
            "releaseradar/ReleaseAlertWorker.kt",
            "stats/WeeklySummaryWorker.kt",
            "echomusic/updater/UpdateCheckWorker.kt",
            "echomusic/updater/UpdateSessionInstaller.kt",
            "spotifyimport/SpotifyImportManager.kt",
            "echomusic/updater/downloadmanager/downloadnotificationmanager.kt",
        ).forEach { path ->
            val text = main(path)
            val waits = Regex("""\.setAutoCancel\(true\)""").findAll(text).count()
            val expires = Regex("""\.setAutoCancel\(true\)\s*\.setTimeoutAfter\(iad1tya\.echo\.music\.utils\.TemporaryNotices\.LIFETIME_MS\)""").findAll(text).count()
            assertTrue(path, waits > 0)
            assertEquals(path, waits, expires)
        }
        assertTrue(main("recognition/RecognitionForegroundService.kt").contains(".setTimeoutAfter(if (isTerminal) iad1tya.echo.music.utils.TemporaryNotices.LIFETIME_MS else 0L)"))
        // A running import never loses its notice when Aura opens.
        val import = main("spotifyimport/SpotifyImportManager.kt")
        assertTrue(import.substringAfter("private fun showOngoing(").substringBefore("\n    }").contains("notify(NOTIF_ID, n)"))
        listOf("showComplete(", "showFailed(").forEach { assertTrue(it, import.substringAfter("private fun $it").substringBefore("\n    }").contains("notifyResult(n, context.getString(R.string.spotify_import_")) }
        assertEquals(24 * 60 * 60 * 1000L, TemporaryNotices.LIFETIME_MS)
    }

    @Test
    fun `no two notices share an id`() {
        val update = Regex("""const val UPDATE_NOTIFICATION_ID = (\d+)""").find(main("echomusic/updater/echomusicupdater.kt"))!!.groupValues[1].toInt()
        val still = Regex("""STILL_LISTENING_NOTIFICATION_ID = (\d+)""").find(main("playback/MusicService.kt"))!!.groupValues[1].toInt()
        val ids = listOf(
            TemporaryNotices.RELEASE_ALERT_ID,
            TemporaryNotices.UPDATED_ID,
            TemporaryNotices.WEEKLY_SUMMARY_ID,
            TemporaryNotices.RELEASE_SAVED_ID,
            TemporaryNotices.IMPORT_RESULT_ID,
            update,
            still,
        )
        assertEquals(ids.size, ids.toSet().size)
        assertFalse(main("releaseradar/ReleaseAlertWorker.kt").contains(Regex("""NOTIFICATION_ID = \d""")))
    }
}
