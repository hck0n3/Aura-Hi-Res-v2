package iad1tya.echo.music.cloud

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-22: «la sincronización de las nubes tiene que continuar en segundo plano», and «las canciones de la nube nunca
 * empiezan a reproducir» while it runs.
 */
class CloudBackgroundSyncTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `a running index is held in the foreground and only while it runs`() {
        val indexer = main("cloud/CloudLibraryIndexer.kt")
        val index = indexer.substringAfter("suspend fun index(trigger: Trigger): Summary = mutex.withLock {").substringBefore("\n    }\n")
        assertTrue("started under the lock, once running", index.indexOf("_running.value = true") < index.indexOf("CloudIndexKeepAlive.start(context)"))
        assertTrue(index.contains("CloudIndexKeepAlive.mark(context, trigger)"))
        assertTrue("done: no resume", index.contains("runRestarting(trigger) }.also { CloudIndexKeepAlive.clear(context) }"))
        assertTrue("the process going away keeps the mark", index.contains("} catch (e: CancellationException) {\n            // The app's process is going away: the mark stays and the next app start resumes this index.\n            throw e"))

        val keepAlive = main("cloud/CloudIndexKeepAlive.kt")
        assertTrue(keepAlive.contains("ExistingWorkPolicy.REPLACE"))
        assertTrue("never starts an index or the daemon", !keepAlive.contains(".index(") && !keepAlive.contains("RcloneDaemon"))
        assertTrue("nothing to hold: done at once", keepAlive.contains("if (!indexer.running.value) return Result.success()"))
        assertTrue("ends with the index", keepAlive.contains("indexer.running.first { !it }"))
        assertTrue(keepAlive.contains("ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC"))
        assertTrue("silent", keepAlive.contains("NotificationManager.IMPORTANCE_LOW") && keepAlive.contains(".setSilent(true)"))
        assertTrue("rule 7: not one update per progress step", keepAlive.contains(".sample(NOTIFICATION_EVERY_MS)"))
        assertFalse("rule 4: counts only", Regex("""Timber[^\n]*(path|title|artist|remote)""").containsMatchIn(keepAlive))
        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android.permission.FOREGROUND_SERVICE_DATA_SYNC"))
        assertTrue(manifest.contains("android:foregroundServiceType=\"dataSync\""))
        for (dir in listOf("values", "values-es")) {
            assertTrue(dir, File(root, "app/src/main/res/$dir/strings.xml").readText().contains("name=\"cloud_sync_notification_title\""))
        }
    }

    @Test
    fun `a cut index goes on - the daemon again mid-run, the next start after the process died`() {
        val indexer = main("cloud/CloudLibraryIndexer.kt")
        val restarting = indexer.substringAfter("private suspend fun runRestarting(").substringBefore("\n    }\n")
        assertTrue(restarting.contains("for (restart in 0 until MAX_DAEMON_RESTARTS)"))
        assertTrue("only when the daemon went away", restarting.contains("if (RcloneDaemon.isAlive()) throw e"))
        assertEquals("after the listing and after a batch of reads", 2, Regex("""!RcloneDaemon\.isAlive\(\)\) throw DaemonLostException\(\)""").findAll(indexer).count())
        val auto = indexer.substringAfter("suspend fun indexIfStale() {").substringBefore("\n    suspend fun index(")
        assertTrue(auto.contains("val unfinished = CloudIndexKeepAlive.unfinished(context)"))
        assertTrue("still Wi-Fi only", auto.contains("if (metered != false) return"))
    }

    @Test
    fun `the player opens a cloud song ahead of the index reads`() {
        val indexer = main("cloud/CloudLibraryIndexer.kt")
        assertTrue(indexer.contains("CloudStreams.awaitPlayerOpened()\n                            readOne("))
        val playback = main("cloud/CloudPlayback.kt")
        assertTrue(playback.contains("CloudStreams.whilePlayerOpens { runBlocking(Dispatchers.IO) { CloudStreams.target(context, songId) } }"))
        assertTrue(playback.contains("CloudStreams.whilePlayerOpens { target.open(dataSpec) }"))
        val streams = main("cloud/CloudStreams.kt")
        assertTrue("the count always comes back", streams.contains("} finally {\n            playerOpening.update { it - 1 }"))
        assertTrue("no polling", streams.contains("playerOpening.first { it == 0 }"))
    }
}
