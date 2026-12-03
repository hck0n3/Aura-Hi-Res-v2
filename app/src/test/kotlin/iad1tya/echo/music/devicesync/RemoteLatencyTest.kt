package iad1tya.echo.music.devicesync

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03: «en la TV, cuando se vincula por el QR y quiero cambiar la canción desde el cel, reacciona muy lento». Orders and
 * reports no longer wait behind the library, the song is told the moment it changes and its length the moment it is known.
 */
class RemoteLatencyTest {
    private val engine: String = run {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        File(root, "app/src/main/kotlin/com/music/echo/devicesync/DeviceSyncEngine.kt").readText()
    }

    private fun now(device: String, at: Long, song: String = "s") =
        NowState(listOf(NowItem(song, "t", "a", "")), 0, 0L, true, device, device, at)

    @Test
    fun `orders and reports are handled at once, the library and the shuffle keep their turn`() {
        listOf("cmd", "cmd_fail", "now").forEach { assertTrue(it, RemotePlayback.handledAtOnce(it)) }
        listOf("hello_ok", "devices", "lib_state", "lib_ops", "lib_ack", "shuffle", "shuffle_full", "library", "cmd_ok", "", null)
            .forEach { assertFalse("$it", RemotePlayback.handledAtOnce(it)) }
    }

    @Test
    fun `hello_ok keeps a report heard after it, and drops what was heard before`() {
        val listed = listOf(now("tv", 1_000, "old"))
        val kept = RemotePlayback.nowsAfterHello(listed, listOf(now("tv", 2_500, "new"), now("tab", 900)), helloAtMs = 2_000)
        assertEquals("new", kept["tv"]?.current?.id)
        assertFalse("heard before this hello: the previous connection's", "tab" in kept)
    }

    @Test
    fun `hello_ok alone is what it always was`() {
        val listed = listOf(now("tv", 1_000), now("tab", 1_500))
        assertEquals(listed.associateBy { it.deviceId }, RemotePlayback.nowsAfterHello(listed, emptyList(), 2_000))
        assertEquals("no serverTime: nothing heard is kept", listed.associateBy { it.deviceId }, RemotePlayback.nowsAfterHello(listed, listOf(now("tv", 9_000)), null))
        assertEquals("the list's own newer report wins", 3_000L, RemotePlayback.nowsAfterHello(listOf(now("tv", 3_000)), listOf(now("tv", 2_500)), 2_000)["tv"]?.atMs)
        assertEquals("a report heard after hello while the list is empty", setOf("tv"), RemotePlayback.nowsAfterHello(emptyList(), listOf(now("tv", 2_500)), 2_000).keys)
    }

    @Test
    fun `of several reports heard from one device, the newest stays`() {
        assertEquals(3_000L, RemotePlayback.nowsAfterHello(emptyList(), listOf(now("tv", 3_000), now("tv", 2_500)), 2_000)["tv"]?.atMs)
        assertEquals(3_000L, RemotePlayback.nowsAfterHello(emptyList(), listOf(now("tv", 2_500), now("tv", 3_000)), 2_000)["tv"]?.atMs)
        assertEquals(3_000L, RemotePlayback.nowsAfterHello(listOf(now("tv", 1_000)), listOf(now("tv", 3_000), now("tv", 2_500)), 2_000)["tv"]?.atMs)
    }

    @Test
    fun `the length is told once, when it becomes known`() {
        assertTrue(NowSync.durationLearned(0L, 215_000L))
        assertFalse("still unknown", NowSync.durationLearned(0L, 0L))
        assertFalse("already told", NowSync.durationLearned(215_000L, 215_000L))
        assertFalse("a refined length is not news", NowSync.durationLearned(215_000L, 214_000L))
    }

    @Test
    fun `the engine wiring`() {
        val start = engine.substringAfter("fun start() {").substringBefore("fun onAppForegrounded()")
        assertTrue(start.contains("if (RemotePlayback.handledAtOnce(it.str(\"t\"))) handleSafely(it) else inTurn.send(it)"))
        assertTrue("one queue keeps the library in its order", start.contains("scope.launch { for (msg in inTurn) handleSafely(msg) }"))
        assertTrue(engine.contains("if (library?.handle(msg) == true) return"))
        assertTrue(engine.contains("val kept = RemotePlayback.nowsAfterHello(nows, heard, msg.long(\"serverTime\"))"))
        assertTrue(engine.contains("override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = publishSoon()"))
        assertTrue(engine.contains("if (playbackState == Player.STATE_READY) publishSoon()"))
        assertTrue(engine.contains("NowSync.durationLearned(lastPublishedDuration, duration)"))
        val publish = engine.substringAfter("private suspend fun publishNow(force: Boolean) {").substringBefore("// ── shuffle progress")
        assertTrue("a mirror never announces itself (row 662)", publish.indexOf("if (RemotePlayback.active) return") in 0 until publish.indexOf("client.send"))
        assertTrue(publish.indexOf("if (mirrorHeld) return") in 0 until publish.indexOf("client.send"))
        val run = engine.substringAfter("private suspend fun runCommand(").substringBefore("when (cmd) {")
        assertTrue(run.contains("attachPlayerListener()"))
    }

    @Test
    fun `reports of several devices heard before the hello is handled are all kept`() {
        val kept = RemotePlayback.nowsAfterHello(emptyList(), listOf(now("tv", 2_500), now("tab", 2_600)), 2_000)
        assertEquals(setOf("tv", "tab"), kept.keys)
    }

    /** Row 603: `hello_ok` (in turn) and `now` (at once) run on two coroutines; what was heard changes under one lock only. */
    @Test
    fun `what was heard changes under one lock`() {
        val hello = engine.substringAfter("\"hello_ok\" -> {").substringBefore("onConnected()")
        val locked = hello.substringAfter("synchronized(nowLock) {")
        listOf("serverOffsetMs = it - System.currentTimeMillis()", "perDeviceNow = msg[\"nows\"] is JsonArray", "remoteNows.clear()", "remoteNows.putAll(kept)", "showRemoteNow(")
            .forEach { assertTrue(it, locked.contains(it)) }
        val set = engine.substringAfter("private fun setRemoteNow(state: JsonObject) {").substringBefore("private fun showRemoteNow(")
        val setLocked = set.substringAfter("synchronized(nowLock) {")
        assertTrue("every report is kept per device, before the first hello too", setLocked.indexOf("remoteNows[now.deviceId] = now") in 0 until setLocked.indexOf("if (perDeviceNow) {"))
        val collect = engine.substringAfter("client.state.collect {").substringBefore("when (it) {")
        assertFalse("a drop keeps what was heard until the next hello drops what is older than itself", collect.contains("remoteNows.clear()"))
        val stop = engine.substringAfter("fun stop() {").substringBefore("// ── configuration")
        assertTrue(stop.substringAfter("synchronized(nowLock) {").contains("remoteNows.clear()"))
        val config = engine.substringAfter("private suspend fun configLoop() {").substringBefore("private suspend fun ensureDeviceId()")
        assertTrue(config.substringAfter("synchronized(nowLock) {").contains("remoteNows.clear()"))
        // A new writer must take the lock too: these are all of them (stop, configuration, hello / stop, configuration, show).
        assertEquals(3, Regex.fromLiteral("remoteNows.clear()").findAll(engine).count())
        assertEquals(3, Regex.fromLiteral("DeviceSyncHub.remoteNow.value = ").findAll(engine).count())
    }

    /**
     * Rows 603/745: after a drop, the reports of the last connection stay until this connection's hello. A third device that reports
     * (paused) before that hello is handled is not the only candidate: the device that plays stays shown.
     */
    @Test
    fun `a drop does not let a third device win before the hello`() {
        val playing = now("tv", 10_000)
        val pausedTab = NowState(listOf(NowItem("x", "t", "a", "")), 0, 0L, false, "tab", "tab", 12_000)
        assertEquals("tv", RemotePlayback.pickRemote(listOf(playing, pausedTab), "phone", 13_000)?.deviceId)
        assertEquals("the hello drops what is older than itself", setOf("tab"), RemotePlayback.nowsAfterHello(emptyList(), listOf(playing, pausedTab), 11_000).keys)
    }

    /** Row 603: a song change, the stream ready, the report after an order, the tick and a connection all publish from the IO pool. */
    @Test
    fun `what this device plays is built and sent one at a time`() {
        assertTrue(engine.contains("private suspend fun publishNow(force: Boolean) { publishLock.withLock {"))
        val publish = engine.substringAfter("private suspend fun publishNow(force: Boolean) { publishLock.withLock {").substringBefore("// ── shuffle progress")
        assertTrue(publish.indexOf("val state = buildNow() ?: return") in 0 until publish.indexOf("val signature"))
        assertTrue(publish.indexOf("lastSignature = signature") in 0 until publish.indexOf("client.send(buildJsonObject { put(\"t\", \"now\"); put(\"state\", state) })"))
        assertTrue(publish.trimEnd().endsWith("} }"))
    }

    /** Row 603: one evaluation per report; an older report must never be applied (shown, mirrored) after a newer one. */
    @Test
    fun `the remote is evaluated one report at a time`() {
        val header = "private suspend fun evaluateRemote() { evaluateLock.withLock {"
        assertTrue(engine.contains(header))
        val body = engine.substringAfter(header).substringBefore("     * So this device's player has something to show")
        assertTrue("the report is read once the lock is held", body.trimStart().startsWith("val remote = DeviceSyncHub.remoteNow.value"))
        assertTrue(body.trimEnd().removeSuffix("/**").trimEnd().endsWith("} }"))
        assertEquals("taken only here", 2, Regex.fromLiteral("evaluateLock").findAll(engine).count())
        listOf("publishLock", "nowLock", "evaluateRemote()").forEach { assertFalse("no nesting: $it", body.contains(it)) }
    }

    /** With crossfade on (the default) an automatic change swaps the player and skips onMediaItemTransition. */
    @Test
    fun `a crossfade swap is told at once`() {
        val start = engine.substringAfter("fun start() {").substringBefore("fun onAppForegrounded()")
        val follow = start.substringAfter("service.playerFlow.collect { p ->")
        assertTrue(follow.indexOf("attachPlayerListener()") in 0 until follow.indexOf("publishSoon()"))
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val swap = File(root, "app/src/main/kotlin/com/music/echo/playback/CrossfadeEngine.kt").readText()
            .substringAfter("internal fun MusicService.performCrossfadeSwap() {").substringBefore("crossfadeJob = scope.launch {")
        assertTrue("the swap publishes the new player", swap.indexOf("player = nextPlayer") in 0 until swap.indexOf("_playerFlow.value = player"))
    }
}
