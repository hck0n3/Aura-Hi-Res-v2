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
    fun `a wanted index is held in the foreground and only while one is wanted`() {
        val indexer = main("cloud/CloudLibraryIndexer.kt")
        val index = indexer.substringAfter("suspend fun index(trigger: Trigger): Summary {").substringBefore("\n    }\n")
        assertTrue("counted before it waits for the lock", index.indexOf("_wanted.update { it + 1 }") < index.indexOf("mutex.withLock"))
        assertTrue(index.indexOf("CloudIndexKeepAlive.start(context)") < index.indexOf("mutex.withLock"))
        assertTrue("always counted down", index.contains("} finally {\n            _wanted.update { it - 1 }"))
        val locked = indexer.substringAfter("private suspend fun indexLocked(trigger: Trigger): Summary {").substringBefore("\n    }\n")
        assertTrue(locked.contains("CloudIndexKeepAlive.mark(context, userAsked = trigger != Trigger.APP_START)"))
        assertTrue("done: no resume", locked.contains("if (stoppedForData) CloudIndexKeepAlive.resumed(context, 0) else if (!readsFailed) CloudIndexKeepAlive.clear(context)"))
        assertTrue("the process going away keeps the mark", locked.contains("} catch (e: CancellationException) {\n            // The app's process is going away: the mark stays and the next app start resumes this index.\n            throw e"))
        assertTrue("any other end clears it, errors too (but a daemon lost too often)", locked.contains("} catch (e: Throwable) {\n            // The daemon lost more times than it is started again: the next opening goes on (resumes counted).\n            if (e !is DaemonLostException && !(underUse && daemonLost())) CloudIndexKeepAlive.clear(context)"))

        val keepAlive = main("cloud/CloudIndexKeepAlive.kt")
        assertTrue("a running job is never cut by the next index", keepAlive.contains("ExistingWorkPolicy.APPEND_OR_REPLACE"))
        assertFalse(keepAlive.contains("ExistingWorkPolicy.REPLACE,"))
        assertTrue("never starts an index or the daemon", !keepAlive.contains(".index(") && !keepAlive.contains("RcloneDaemon"))
        assertTrue("nothing to hold: done at once", keepAlive.contains("if (indexer.wanted.value == 0) return Result.success()"))
        assertTrue("ends with the indexes", keepAlive.contains("indexer.wanted.first { it == 0 }"))
        assertTrue(keepAlive.contains("ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC"))
        assertTrue("silent", keepAlive.contains("NotificationManager.IMPORTANCE_LOW") && keepAlive.contains(".setSilent(true)"))
        assertTrue("rule 7: not one update per progress step", keepAlive.contains(".sample(NOTIFICATION_EVERY_MS)"))
        assertFalse("row 1166: R8 renames classes", keepAlive.contains("javaClass.simpleName"))
        assertFalse("rule 4: counts only", Regex("""Timber[^\n]*(path|title|artist|remote)""").containsMatchIn(keepAlive))
        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android.permission.FOREGROUND_SERVICE_DATA_SYNC"))
        assertTrue(manifest.contains("android:foregroundServiceType=\"dataSync\""))
        for (dir in listOf("values", "values-es")) {
            assertTrue(dir, File(root, "app/src/main/res/$dir/strings.xml").readText().contains("name=\"cloud_sync_notification_title\""))
        }
    }

    @Test
    fun `a cut index goes on - the daemon again mid-run, the app opened after the process died`() {
        val indexer = main("cloud/CloudLibraryIndexer.kt")
        val restarting = indexer.substringAfter("private suspend fun runRestarting(").substringBefore("\n    }\n")
        assertTrue(restarting.contains("for (restart in 0 until MAX_DAEMON_RESTARTS)"))
        assertTrue("only a failure under the daemon's use", restarting.contains("if (e !is DaemonLostException && !(underUse && daemonLost())) throw e"))
        assertTrue(indexer.contains("            underUse = false\n        }\n\n        // Step 2b"))
        assertTrue("bounded", indexer.contains("const val MAX_DAEMON_RESTARTS = 2\n") && indexer.contains("const val MAX_RESUMES = 2\n"))
        assertTrue("a daemon the player started in its place counts as lost", indexer.contains("!RcloneDaemon.isAlive() || RcloneDaemon.generation != daemonOfRun"))
        assertTrue(indexer.contains("RcloneDaemon.use(context) { client ->\n            underUse = true\n            daemonOfRun = RcloneDaemon.generation"))
        assertEquals("after the listing and after a batch of reads", 2, Regex("""daemonLost\(\)\) throw DaemonLostException\(\)""").findAll(indexer).count())
        val auto = indexer.substringAfter("suspend fun indexIfStale() {").substringBefore("\n    suspend fun index(")
        assertTrue("a few times", auto.contains("val resume = resumes != null && resumes < MAX_RESUMES"))
        assertTrue("row 891: only once the user opens the app, any automatic run", auto.contains("CloudIndexKeepAlive.awaitAppOnScreen(context)\n"))
        assertTrue(auto.indexOf("CloudIndexKeepAlive.awaitAppOnScreen(context)") < auto.indexOf("index(Trigger.APP_START)"))
        assertTrue("one running carries on", auto.contains("if (_wanted.value > 0) return\n        val resumesNow = if (resume) CloudIndexKeepAlive.resumes(context) ?: return else null"))
        val keepAlive = main("cloud/CloudIndexKeepAlive.kt")
        assertTrue("registered before looking", keepAlive.indexOf("app.registerActivityLifecycleCallbacks(callbacks)") < keepAlive.indexOf("if (onScreen()) {"))
        assertEquals("resumed once", 2, Regex("""if \(once\.compareAndSet\(false, true\)\) cont\.resume\(Unit\)""").findAll(keepAlive).count())
        assertTrue("then given up", auto.contains("if (resumes != null && resumes >= MAX_RESUMES) CloudIndexKeepAlive.clear(context)"))
        assertTrue("as an automatic run: never deletes a song (rows 881, 891)", auto.contains("index(Trigger.APP_START)") && !auto.contains("Trigger.USER"))
        assertTrue("still Wi-Fi only", auto.contains("if (metered != false) return"))
    }

    @Test
    fun `the player opens a cloud song ahead of the index's cloud requests`() {
        val indexer = main("cloud/CloudLibraryIndexer.kt")
        assertTrue("reads", indexer.contains("CloudStreams.awaitPlayerOpened()\n                            readOne("))
        assertTrue("listing", indexer.contains("runBlocking { CloudStreams.awaitPlayerOpened() }\n                                        RcResponses.entries("))
        val playback = main("cloud/CloudPlayback.kt")
        assertTrue(playback.contains("CloudStreams.whilePlayerOpens { runBlocking(Dispatchers.IO) { CloudStreams.target(context, songId) } }"))
        val routing = playback.substringAfter("class CloudRoutingDataSource(").substringBefore("class Factory(")
        assertTrue("until the first bytes", routing.contains(".read(buffer, offset, length).also { opened() }"))
        assertTrue("a failed open counts down", routing.contains("} catch (e: Throwable) {\n            opened()\n            throw e"))
        assertTrue("so does close", routing.substringAfter("override fun close() {").contains("opened()"))
        // The cloud itself is reached in the loopback source, also when a song's cached start runs out mid-read.
        val loopback = playback.substringAfter("class CloudLoopbackDataSource(").substringBefore("class Factory(")
        assertTrue("the player's only", loopback.contains("if (forPlayer) {\n            CloudStreams.beginPlayerOpen()\n            opening = true"))
        assertTrue("a share does not hold the index", main("cloud/CloudShare.kt").contains("CloudLoopbackDataSource.Factory(forPlayer = false)"))
        assertTrue("nor a download", main("playback/DownloadUtil.kt").contains("), forPlayer = false),\n        ) { dataSpec ->"))
        assertTrue("the player's chain is the default", playback.contains("class CloudLoopbackDataSource(private val upstream: DataSource?, private val forPlayer: Boolean = true)"))
        assertTrue("each run starts outside the daemon's use", indexer.contains("private suspend fun run(trigger: Trigger): Summary {\n        underUse = false\n"))
        assertTrue(loopback.contains(".read(buffer, offset, length).also { opened() }"))
        assertTrue(loopback.substringAfter("override fun close() {").contains("opened()"))
        assertTrue("why it did not open, in the shared log", loopback.contains("} catch (e: Throwable) {\n            opened()\n            if (forPlayer) CloudPlayLog.openFailed(e, System.currentTimeMillis() - startedAt)"))
        val log = main("cloud/CloudPlayLog.kt")
        assertTrue("the error under media3's wrapper", log.contains("generateSequence(e) { it.cause?.takeIf { cause -> cause !== it } }"))
        assertTrue("label, HTTP code and wait only", log.contains("Timber.tag(\"Cloud\").w(\"CLOUD_OPEN_FAIL %s http=%d ms=%d\", CloudLogLabel.of(root), http, waitedMs)"))
        assertTrue("a skip is not a failure", log.contains("if (chain.any { it is InterruptedIOException && it !is SocketTimeoutException }) return"))
        val streams = main("cloud/CloudStreams.kt")
        assertTrue("the count always comes back", streams.contains("} finally {\n            endPlayerOpen()"))
        assertTrue("no polling, and never forever", streams.contains("withTimeoutOrNull(PLAYER_FIRST_MAX_MS) { playerOpening.first { it == 0 } }"))
    }

    @Test
    fun `a resumed import goes on where it was - all it has left, and the progress counts the whole library`() {
        val indexer = main("cloud/CloudLibraryIndexer.kt")
        val auto = indexer.substringAfter("suspend fun indexIfStale() {").substringBefore("\n    suspend fun index(")
        assertTrue("only a run the user started loses the caps", auto.contains("resumeNext = resumesNow != null && CloudIndexKeepAlive.userRun(context)\n        try {\n            index(Trigger.APP_START)"))
        val keepAlive = main("cloud/CloudIndexKeepAlive.kt")
        assertTrue("the mark says who started it", keepAlive.contains("if (userAsked) file.writeText(\"0 \$USER_RUN\") else if (!file.isFile) file.writeText(\"0\")"))
        assertTrue("and a resume keeps it", keepAlive.contains("writeText(if (userRun(context)) \"\$count \$USER_RUN\" else count.toString())"))
        assertTrue(keepAlive.contains("it.substringBefore(' ').toIntOrNull() ?: 0"))
        assertTrue("only an automatic run takes it", indexer.contains("resuming = trigger == Trigger.APP_START && resumeNext && CloudIndexKeepAlive.userRun(context)\n        if (trigger == Trigger.APP_START) resumeNext = false"))
        assertTrue("reads all it has left", indexer.contains("tagReadLimit(userAsked = trigger != Trigger.APP_START || resuming)"))
        assertTrue("and asks the internet like one", indexer.contains("webLookupLimit(userAsked = trigger != Trigger.APP_START || resuming)"))
        assertTrue("rows 891/1986: a run nobody asked for stops reading on mobile data",
            indexer.contains("if (trigger == Trigger.APP_START && isMetered()) {\n                    pending += toRead.drop(batchIndex * CloudIndexPolicy.TAG_BATCH).count { it.id !in readEarly || it.id in first.map(CloudFileRecord::id) }\n                    stoppedForData = true\n                    break"))
        assertTrue("what it read is written", indexer.contains("// Stopped early (mobile data): what was read is written now"))
        assertTrue("stopped for data is not done: the mark stays", indexer.contains("if (stoppedForData) CloudIndexKeepAlive.resumed(context, 0) else if (!readsFailed) CloudIndexKeepAlive.clear(context)"))
        assertTrue("nor is its date moved", indexer.contains("lastIndexAtMs = if (stoppedForData) it.lastIndexAtMs else System.currentTimeMillis()"))
        assertTrue(indexer.contains("stoppedForData = true\n                    break"))
        assertTrue("each run starts clean", indexer.contains("underUse = false\n        stoppedForData = false\n        readsFailed = false\n"))
        val index = indexer.substringAfter("suspend fun index(trigger: Trigger): Summary {").substringBefore("\n    }\n")
        assertTrue("the user's ask is marked while it waits for the lock",
            index.indexOf("if (trigger != Trigger.APP_START) CloudIndexKeepAlive.mark(context, userAsked = true)") in 0 until index.indexOf("mutex.withLock"))
        assertTrue("still never deletes (row 881)", indexer.contains("mayDelete = trigger != Trigger.APP_START)"))
        // Owner 2026-12-22 («no continúa por donde iba»): «0 de 8264» read like starting over.
        assertTrue(indexer.contains("val readBefore = seenAll.size - candidates.size\n            val readTotal = readBefore + toRead.size"))
        assertTrue("each file as it is read, not each batch of 120", indexer.contains("val read = readBefore + readNow.incrementAndGet()"))
        assertTrue("never stepping back", indexer.contains("if (shown != null && shown.step == Step.READING && shown.read >= read) shown"))
        assertFalse(indexer.contains("Progress(Step.READING, songs = seenAll.size, read = tagReads"))
    }

    @Test
    fun `an import cut short again and again resumes while it keeps saving`() {
        // Owner 2026-12-24: «si las cargas de la nube quedan por la mitad, que sea capaz de reanudarlas, de toda la biblioteca y de
        // sus portadas, para que no tenga que iniciar cada vez».
        val indexer = main("cloud/CloudLibraryIndexer.kt")
        assertTrue(indexer.contains("if ((CloudIndexKeepAlive.resumes(context) ?: 0) > 0) CloudIndexKeepAlive.resumed(context, 0)"))
        assertTrue("after a batch write that saved something new", indexer.contains("CloudLibraryStore.update(context) { it.copy(files = snapshot) }\n                    if (changed) madeProgress()"))
        assertTrue("after the covers' write", indexer.contains("CloudLibraryStore.update(context) { it.copy(files = snapshot) }\n                madeProgress()"))
        assertTrue("files the network did not let it read: not finished", indexer.contains("if (stoppedForData) CloudIndexKeepAlive.resumed(context, 0) else if (!readsFailed) CloudIndexKeepAlive.clear(context)"))
        assertTrue("the daemon lost too often: not finished", indexer.contains("if (e !is DaemonLostException && !(underUse && daemonLost())) CloudIndexKeepAlive.clear(context)"))
    }
}
