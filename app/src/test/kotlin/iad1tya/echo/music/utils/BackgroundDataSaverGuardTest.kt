package iad1tya.echo.music.utils

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 994 — owner 2026-12-06 («…si no los usuarios que utilizan datos se quedarán sin su plan o recarga rápido»): with
 * «Ahorro de datos» on, the periodic background refreshes wait for Wi-Fi; re-scheduled when the switch changes, never polled.
 */
class BackgroundDataSaverGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    private val periodic = listOf(
        "releaseradar/ReleaseRadarWorker.kt" to "PeriodicWorkRequestBuilder<ReleaseRadarWorker>",
        // Row 1686: «Avisos de lanzamientos» runs the radar pass once a day.
        "releaseradar/ReleaseAlertWorker.kt" to "PeriodicWorkRequestBuilder<ReleaseAlertWorker>",
        "reco/AutoRecoPlaylistWorker.kt" to "PeriodicWorkRequestBuilder<AutoRecoPlaylistWorker>",
        "reco/WeeklyDiscoveryWorker.kt" to "PeriodicWorkRequestBuilder<WeeklyDiscoveryWorker>",
        "reco/ListenBrainzTasteWorker.kt" to "PeriodicWorkRequestBuilder<ListenBrainzTasteWorker>",
        "utils/YtmAutoSyncWorker.kt" to "PeriodicWorkRequestBuilder<YtmAutoSyncWorker>",
        "spotifyimport/SpotifyAutoSyncWorker.kt" to "PeriodicWorkRequestBuilder<SpotifyAutoSyncWorker>",
    )

    @Test
    fun `Wi-Fi only with the switch on, any network with it off, and nothing overwritten before it is read`() {
        val n = main("utils/BackgroundNetwork.kt")
        assertTrue(n.contains("if (dataSaverOn) NetworkType.UNMETERED else NetworkType.CONNECTED"))
        // ONE read of the switch per schedule call: the constraint and the policy can never disagree.
        val oneRead = n.substringAfter("fun periodic(): Periodic {").substringBefore("\n    }")
        assertTrue(oneRead.contains("val on = dataSaver"))
        assertTrue(oneRead.contains("networkTypeFor(on == true),"))
        assertTrue(oneRead.contains("if (on == null) ExistingPeriodicWorkPolicy.KEEP else ExistingPeriodicWorkPolicy.UPDATE,"))
        assertEquals("dataSaver read once", 1, Regex("dataSaver\\b").findAll(oneRead).count())
        assertTrue(n.contains(".map { it[DataSaverEnabledKey] ?: false }\n                    .distinctUntilChanged()"))
        // A DataStore failure does not end the follow for good (PrefsBridge C3 pattern); bounded, not polling.
        assertTrue(n.contains("if (failure is kotlinx.coroutines.CancellationException) throw failure"))
        assertTrue(n.contains("if (attempt >= 5) break"))
        assertEquals("the only delay is the bounded retry", 1, Regex("delay\\(").findAll(n).count())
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
            assertEquals(file, 1, Regex("BackgroundNetwork\\.periodic\\(\\)").findAll(schedule).count())
            assertTrue(file, schedule.contains(".setRequiredNetworkType(network.networkType)"))
            assertTrue(file, schedule.contains("network.policy"))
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
        assertTrue(daily.contains("if (stale) catchUp(context, iad1tya.echo.music.utils.BackgroundNetwork.networkTypeFor(prefs[iad1tya.echo.music.constants.DataSaverEnabledKey] == true))"))
        val weekly = main("reco/WeeklyDiscoveryWorker.kt").substringAfter("suspend fun enqueueIfStale(")
        assertTrue(weekly.contains("BackgroundNetwork.networkTypeFor(prefs[iad1tya.echo.music.constants.DataSaverEnabledKey] == true)"))
        assertTrue(weekly.contains("if (WeekKey.isStale(last, LocalDateTime.now())) catchUp(context, networkType)"))
        // The kick is tagged, KEEPs (never restarts or downgrades a run) and shares the user's unique name...
        for (file in listOf("reco/AutoRecoPlaylistWorker.kt", "reco/WeeklyDiscoveryWorker.kt")) {
            val kick = main(file).substringAfter("fun catchUp(")
            assertTrue(file, kick.contains("policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP"))
            assertTrue(file, kick.contains(".addTag(CATCH_UP_TAG)"))
            assertTrue(file, kick.contains("enqueueUniqueWork(WORK_NAME_NOW, policy, request)"))
        }
        // ...while the user's own runs REPLACE on any network, so a kick waiting for Wi-Fi never holds them back.
        val dailyNow = main("reco/AutoRecoPlaylistWorker.kt").substringAfter("fun runNow(context: Context) {").substringBefore("fun enqueueIfStale(")
        assertTrue(dailyNow.contains(".setRequiredNetworkType(NetworkType.CONNECTED)"))
        assertTrue(dailyNow.contains("ExistingWorkPolicy.REPLACE"))
        val weeklyNow = main("reco/WeeklyDiscoveryWorker.kt").substringAfter("fun runNow(context: Context, force: Boolean) {").substringBefore("fun catchUp(")
        assertTrue(weeklyNow.contains("setRequiredNetworkType(NetworkType.CONNECTED)"))
        assertTrue(weeklyNow.contains("enqueueUniqueWork(WORK_NAME_NOW, ExistingWorkPolicy.REPLACE, request)"))
        // A switch change moves a kick still waiting to the new rule.
        val n = main("utils/BackgroundNetwork.kt")
        assertTrue(n.contains("getWorkInfosByTag(tag).get().any { it.state == WorkInfo.State.ENQUEUED }"))
        assertTrue(n.contains("iad1tya.echo.music.reco.AutoRecoPlaylistWorker.catchUp(app, type, ExistingWorkPolicy.REPLACE)"))
        assertTrue(n.contains("iad1tya.echo.music.reco.WeeklyDiscoveryWorker.catchUp(app, type, ExistingWorkPolicy.REPLACE)"))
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
