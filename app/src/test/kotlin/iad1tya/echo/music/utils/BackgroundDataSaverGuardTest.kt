package iad1tya.echo.music.utils

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row ROWND4B — owner 2026-12-06 («…si no los usuarios que utilizan datos se quedarán sin su plan o recarga rápido»): with
 * «Ahorro de datos» on, the periodic background refreshes wait for Wi-Fi; re-scheduled when the switch changes, never polled.
 */
class BackgroundDataSaverGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    private val periodic = listOf(
        "releaseradar/ReleaseRadarWorker.kt" to "PeriodicWorkRequestBuilder<ReleaseRadarWorker>",
        "reco/AutoRecoPlaylistWorker.kt" to "PeriodicWorkRequestBuilder<AutoRecoPlaylistWorker>",
        "reco/WeeklyDiscoveryWorker.kt" to "PeriodicWorkRequestBuilder<WeeklyDiscoveryWorker>",
        "reco/ListenBrainzTasteWorker.kt" to "PeriodicWorkRequestBuilder<ListenBrainzTasteWorker>",
        "utils/YtmAutoSyncWorker.kt" to "PeriodicWorkRequestBuilder<YtmAutoSyncWorker>",
        "spotifyimport/SpotifyAutoSyncWorker.kt" to "PeriodicWorkRequestBuilder<SpotifyAutoSyncWorker>",
    )

    @Test
    fun `Wi-Fi only with the switch on, any network with it off, and nothing overwritten before it is read`() {
        val n = main("utils/BackgroundNetwork.kt")
        assertTrue(n.contains("fun networkType(): NetworkType = networkTypeFor(dataSaver == true)"))
        assertTrue(n.contains("if (dataSaverOn) NetworkType.UNMETERED else NetworkType.CONNECTED"))
        assertTrue(n.contains("if (dataSaver == null) ExistingPeriodicWorkPolicy.KEEP else ExistingPeriodicWorkPolicy.UPDATE"))
        assertTrue(n.contains(".map { it[DataSaverEnabledKey] ?: false }\n            .distinctUntilChanged()"))
        assertFalse("event-driven, no polling", n.contains("delay(") || n.contains("while (true)"))
        for ((file, _) in periodic) {
            assertTrue(file, n.contains(file.substringAfterLast('/').removeSuffix(".kt") + "."))
        }
    }

    @Test
    fun `every periodic refresh follows the switch and keeps the battery rule (row 329)`() {
        for ((file, builder) in periodic) {
            val src = main(file)
            val at = src.indexOf(builder)
            val enqueue = src.indexOf("enqueueUniquePeriodicWork", at)
            assertTrue(file, enqueue > at)
            val schedule = src.substring(src.lastIndexOf("fun schedule(", at), src.indexOf("\n", src.indexOf("request", enqueue + 30)))
            assertTrue(file, schedule.contains("BackgroundNetwork.networkType()"))
            assertTrue(file, schedule.contains("BackgroundNetwork.policy()"))
            assertTrue(file, schedule.contains("setRequiresBatteryNotLow(true)"))
            assertFalse(file, schedule.contains("NetworkType.CONNECTED"))
        }
        // The runs the user asks for by hand keep any network; the update check stays as row 329 left it.
        assertTrue(main("releaseradar/ReleaseRadarWorker.kt").substringAfter("fun runNow(").contains("NetworkType.CONNECTED"))
        assertTrue(main("reco/AutoRecoPlaylistWorker.kt").substringAfter("fun runNow(").contains("NetworkType.CONNECTED"))
        assertTrue(main("echomusic/updater/UpdateCheckWorker.kt").contains(".setRequiredNetworkType(NetworkType.CONNECTED)"))
    }

    @Test
    fun `the cold-start kicks that stand in for a missed daily run follow the switch too`() {
        val daily = main("reco/AutoRecoPlaylistWorker.kt").substringAfter("suspend fun enqueueIfStale(")
        assertTrue(daily.contains("if (stale) runNow(context, iad1tya.echo.music.utils.BackgroundNetwork.networkTypeFor(prefs[iad1tya.echo.music.constants.DataSaverEnabledKey] == true))"))
        val weekly = main("reco/WeeklyDiscoveryWorker.kt").substringAfter("suspend fun enqueueIfStale(")
        assertTrue(weekly.contains("BackgroundNetwork.networkTypeFor(prefs[iad1tya.echo.music.constants.DataSaverEnabledKey] == true)"))
        assertTrue(weekly.contains("runNow(context, force = false, networkType = networkType)"))
    }

    @Test
    fun `the main process follows the switch from the start`() {
        val app = main("App.kt")
        val work = app.substringAfter("private fun scheduleNonCriticalWork() {")
        val guard = work.indexOf("if (!isDefaultProcess()) return")
        val follow = work.indexOf("iad1tya.echo.music.utils.BackgroundNetwork.follow(this@App)")
        assertTrue(guard in 0 until follow)
        assertTrue(follow < work.indexOf("ReleaseRadarWorker.schedule(this)"))
    }
}
