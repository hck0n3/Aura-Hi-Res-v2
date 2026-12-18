package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.backup.LearnedBackup
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1686 — «Aviso de lanzamientos» only works if the daily worker is scheduled, runs the radar's own detection, posts one
 * notification a day that opens the radar, stays silent for the guest / with the switch off / without permission (never asking for
 * it), and the radar's old notice now goes through it. Pinned in source.
 */
class ReleaseAlertsWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val worker by lazy { main("releaseradar/ReleaseAlertWorker.kt") }

    @Test
    fun `the daily run checks guest, switch and permission before the radar pass, then announces`() {
        val work = worker.substringAfter("override suspend fun doWork(): Result {").substringBefore("\n    companion object")
        val guest = work.indexOf("if (iad1tya.echo.music.utils.GuestProfile.active) return Result.success()")
        val gate = work.indexOf("if (!enabled(context) || !canNotify(context)) return Result.success()")
        val pass = work.indexOf("ReleaseRadarWorker.Pass(context).run(automatic = true)")
        assertTrue(guest in 0 until gate)
        assertTrue(gate in 0 until pass)
        assertTrue(pass < work.indexOf("announce(context)"))
        assertTrue(worker.contains("context.dataStore.data.first()[ReleaseAlertsKey] != false"))
        assertTrue(worker.contains("NotificationManagerCompat.from(context).areNotificationsEnabled()"))
        assertFalse("never asks for the permission", worker.contains("requestPermissions"))
    }

    @Test
    fun `one notification a day, by day and hour, with the radar's dislikes and what Novedades shows`() {
        val announce = worker.substringAfter("suspend fun announce(context: Context): Unit = ANNOUNCE_LOCK.withLock {")
            .substringBefore("private suspend fun favoriteRank(")
        assertTrue(announce.contains("if (iad1tya.echo.music.utils.GuestProfile.active || !enabled(context) || !canNotify(context)) return"))
        assertTrue(announce.contains("if (ReleaseAlerts.isQuietHour(LocalDateTime.now().hour)) return deferToMorning(context)")) // deferred, never dropped
        assertTrue(announce.contains("if (!ReleaseAlerts.mayPostToday(prefs.getLong(ReleaseAlerts.KEY_LAST_POSTED_DAY, Long.MIN_VALUE), today)) return"))
        assertTrue(announce.contains("ReleaseRadarRetention.visible("))
        assertTrue(announce.contains(".filterNot { DislikeMatch.isDisliked(disliked, it, dislikedNames) }"))
        assertTrue(announce.contains("yearOnly = it.source == ReleaseRadarRetention.SOURCE_YT,"))
        // Marked announced only once it was really posted.
        val posted = announce.indexOf("if (!post(context, title, ReleaseAlerts.body(picked))) return")
        assertTrue(posted in 0 until announce.indexOf("ReleaseAlerts.writeAnnounced(announced, picked.map { it.id }, today)"))
        assertTrue(announce.contains(".putLong(ReleaseAlerts.KEY_LAST_POSTED_DAY, today.toEpochDay())"))
        // Rule 4: counts only.
        assertTrue(announce.contains("Timber.tag(TAG).i(\"RELEASE_ALERT posted releases=%d artists=%d\", picked.size, names.size)"))
        assertEquals(0, Regex("""Timber[^\n]*(names\[|title\.first|\.artistName|\.title\b)""").findAll(worker).count())
    }

    @Test
    fun `the tap opens the radar on the radar's channel, and the radar's notice goes through this one`() {
        val post = worker.substringAfter("private fun post(").substringBefore("private fun initialDelayToNextMorning(")
        assertTrue(post.contains("route = NotificationTapIntents.ROUTE_RELEASE_RADAR,"))
        assertTrue(post.contains("Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED"))
        assertTrue(worker.contains("private const val CHANNEL_ID = \"release_radar\""))
        val radar = main("releaseradar/ReleaseRadarWorker.kt")
        val old = radar.substringAfter("private fun postNotification(newCount: Int) {").substringBefore("\n    }\n")
        assertTrue(old.contains("ReleaseAlertWorker.runSoon(context)"))
        assertFalse("one kind of release notice", radar.contains("NotificationCompat"))
        val soon = worker.substringAfter("fun runSoon(context: Context) {").substringBefore("\n        }\n")
        assertTrue(soon.contains("workDataOf(KEY_ANNOUNCE_ONLY to true)"))
        assertTrue(soon.contains("ExistingWorkPolicy.KEEP"))
    }

    @Test
    fun `scheduled every start and with Data Saver, switch in Ajustes, store in the backup`() {
        assertTrue(main("App.kt").contains("iad1tya.echo.music.releaseradar.ReleaseAlertWorker.schedule(this)"))
        assertTrue(main("utils/BackgroundNetwork.kt").contains("iad1tya.echo.music.releaseradar.ReleaseAlertWorker.schedule(app)"))
        val schedule = worker.substringAfter("fun schedule(context: Context) {").substringBefore("\n        }\n")
        assertTrue(schedule.contains("PeriodicWorkRequestBuilder<ReleaseAlertWorker>(1, TimeUnit.DAYS)\n")) // no flex (fresh review)
        assertTrue(worker.contains("if (!inputData.getBoolean(KEY_ANNOUNCE_ONLY, false) && !activeNetworkMetered(context)) {"))
        assertTrue(schedule.contains("setRequiresBatteryNotLow(true)"))
        val settings = main("ui/screens/settings/ContentSettings.kt")
        assertTrue(settings.contains("iad1tya.echo.music.constants.ReleaseAlertsKey,\n        defaultValue = true"))
        assertTrue(settings.contains("title = { Text(stringResource(R.string.release_alerts_title)) },"))
        assertTrue(main("ui/screens/settings/SearchableSettings.kt").contains("Triple(stringResource(R.string.release_alerts_title), \"Contenido\", \"settings/content\")"))
        assertTrue("release_alerts" in LearnedBackup.PREFS)
        for (dir in listOf("values", "values-es", "values-es-rUS")) {
            val xml = File(root, "app/src/main/res/$dir/strings.xml").readText()
            for (id in listOf("release_alerts_title", "release_alerts_desc", "release_alert_title_one", "release_alert_title_two", "release_alert_title_more")) {
                assertTrue("$dir $id", xml.contains("<string name=\"$id\">"))
            }
        }
    }
}
