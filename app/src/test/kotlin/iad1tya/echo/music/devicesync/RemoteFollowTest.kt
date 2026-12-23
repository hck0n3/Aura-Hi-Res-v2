package iad1tya.echo.music.devicesync

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 2112: the controls of the other device do not jump back, and its queue is seen, handed over and told as it will sound. */
class RemoteFollowTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun source(name: String) = File(root, "app/src/main/kotlin/com/music/echo/devicesync/$name.kt").readText()

    private fun report(atMs: Long, positionMs: Long = 5_000, playing: Boolean = true) = NowState(
        items = listOf(NowItem("a", "t", "x", "")), index = 0, positionMs = positionMs, playing = playing,
        deviceId = "tv", deviceName = "TV", atMs = atMs, durationMs = 200_000, shuffle = false,
    )

    @After
    fun off() = RemotePlayback.update(null, 0L)

    @Test
    fun `a seek stays where it was put until the other device answers`() {
        RemotePlayback.update(report(1_000_000), 1_001_000)
        RemotePlayback.seekTo(100_000)
        RemotePlayback.tick(1_002_000)
        assertTrue("the old report says 7 s", RemotePlayback.position.value >= 100_000)
        RemotePlayback.update(report(1_000_000), 1_003_000)
        assertTrue("the same report again changes nothing", RemotePlayback.position.value >= 100_000)
        RemotePlayback.update(report(1_004_000, positionMs = 100_500), 1_004_000)
        assertEquals("its answer decides", 100_500L, RemotePlayback.position.value)
    }

    @Test
    fun `the pause button and the shuffle switch do not flip back on the old report`() {
        RemotePlayback.update(report(1_000_000), 1_001_000)
        RemotePlayback.pause()
        RemotePlayback.setShuffle(true)
        RemotePlayback.update(report(1_000_000), 1_003_000)
        assertFalse(RemotePlayback.playing.value)
        assertTrue(RemotePlayback.shuffle.value)
        assertEquals("the bar stopped with the button", 6_000L, RemotePlayback.position.value)
        RemotePlayback.update(report(1_004_000), 1_004_000)
        assertTrue("it did not obey: the truth shows", RemotePlayback.playing.value)
        assertFalse(RemotePlayback.shuffle.value)
    }

    @Test
    fun `an order is held only for its own report and only for a while`() {
        assertTrue(RemotePlayback.stillAsked(10, 10, 0))
        assertFalse("answered", RemotePlayback.stillAsked(10, 11, 100))
        assertFalse("nobody answered", RemotePlayback.stillAsked(10, 10, RemotePlayback.ANSWER_WAIT_MS))
        assertFalse("the clock went back", RemotePlayback.stillAsked(10, 10, -1))
    }

    @Test
    fun `the window is told in the order it will sound`() {
        val shuffled = listOf(3, 0, 4, 1, 2)
        val next = { i: Int -> shuffled.getOrElse(shuffled.indexOf(i) + 1) { -1 } }
        val previous = { i: Int -> shuffled.getOrElse(shuffled.indexOf(i) - 1) { -1 } }
        assertEquals(listOf(0, 4, 1, 2) to 1, NowSync.playOrder(5, 4, behind = 1, ahead = 10, next = next, previous = previous))
        assertEquals("a window", listOf(1, 2, 3, 4) to 1, NowSync.playOrder(9, 2, 1, 2, { it + 1 }, { it - 1 }))
        assertEquals("the first one", listOf(0, 1) to 0, NowSync.playOrder(2, 0, 5, 60, { if (it < 1) it + 1 else -1 }, { it - 1 }))
        assertEquals(emptyList<Int>() to 0, NowSync.playOrder(0, 0, 5, 60, { -1 }, { -1 }))
    }

    @Test
    fun `the queue seen here follows the other device's`() {
        assertNull("the same", NowSync.mirrorEdit(listOf("b", "c"), listOf("b", "c")))
        assertNull("a longer list here is not cut by a window", NowSync.mirrorEdit(listOf("b", "c", "d", "e"), listOf("b", "c")))
        assertNull("nothing after it", NowSync.mirrorEdit(emptyList(), emptyList()))
        assertEquals("the window moved on", NowSync.MirrorEdit(2, 0, 1), NowSync.mirrorEdit(listOf("b", "c"), listOf("b", "c", "d")))
        assertEquals("put next; what goes on after the window stays", NowSync.MirrorEdit(0, 2, 3), NowSync.mirrorEdit(listOf("b", "c", "d"), listOf("n", "b", "c")))
        assertEquals("taken out of the end there", NowSync.MirrorEdit(1, 2, 0), NowSync.mirrorEdit(listOf("b", "c", "d"), listOf("b"), complete = true))
        assertEquals("nothing left after the song", NowSync.MirrorEdit(0, 1, 0), NowSync.mirrorEdit(listOf("b"), emptyList(), complete = true))
        assertNull("the same, whole", NowSync.mirrorEdit(listOf("b"), listOf("b"), complete = true))
        assertEquals("another list altogether", NowSync.MirrorEdit(0, 2, 2), NowSync.mirrorEdit(listOf("b", "c"), listOf("x", "y")))
    }

    private val engine by lazy { source("DeviceSyncEngine") }

    @Test
    fun `the mirror is edited without preparing it, and never while this device plays or shuffles`() {
        val follow = engine.substringAfter("private fun followQueue(").substringBefore("\n    }\n")
        assertTrue(follow.contains("if (p.playWhenReady || p.shuffleModeEnabled) return"))
        for (call in listOf("prepare()", "play()", "seekTo", "setMediaItem")) assertFalse(call, follow.contains(call))
        val mirror = engine.substringAfter("private suspend fun mirrorRemote(").substringBefore("private fun NowItem.toMirrorItem")
        assertTrue("his own shuffle does not reorder it", mirror.indexOf("service.setShuffleForRoom(false)") > mirror.indexOf("service.playQueue("))
        assertEquals("both ways of already being on its song", 2, Regex.fromLiteral("followQueue(p, state)").findAll(engine).count())
    }

    @Test
    fun `a queue handed over travels whole and every message fits the room`() {
        assertEquals("hand-over and send", 2, Regex.fromLiteral("buildNow(TAKE_AHEAD, TAKE_ITEMS_CHARS)").findAll(engine).count())
        assertTrue(engine.contains("nowItems(status.items.drop(first).asSequence().take(WINDOW_BEHIND + TAKE_AHEAD + 1), TAKE_ITEMS_CHARS)"))
        val worker = File(root, "docs/worker/sync/src/index.js").readText()
        assertTrue("22_000 + the rest", worker.contains("const MAX_NOW_BYTES = 24 * 1024;") && engine.contains("const val NOW_ITEMS_CHARS = 22_000"))
        assertTrue(worker.contains("const MAX_MESSAGE_BYTES = 128 * 1024;") && engine.contains("const val TAKE_ITEMS_CHARS = 100_000"))
        val signature = engine.substringAfter("val signature = ").substringBefore("\n")
        for (part in listOf("playing", "\"shuf\"", "\"vol\"", "\"items\"")) assertTrue(part, signature.contains(part))
    }

    @Test
    fun `a guest of a room does not obey what the room would undo, and a player that goes away says so`() {
        val run = engine.substringAfter("private suspend fun runCommand(").substringBefore("when (cmd) {")
        val gate = run.indexOf("if (cmd in ROOM_OWNED_COMMANDS && ")
        assertTrue("the controller still hears where it is", run.indexOf("publishNow(force = true)") in 0 until gate)
        assertTrue(engine.contains("setOf(\"next\", \"prev\", \"seek\", \"playitem\", \"shuffle\", \"take\")"))
        assertTrue("whoever sent a song that cannot play here is told", run.substring(gate).contains("refuseTake(from)") && engine.contains("} else refuseTake(from)"))
        val orders = Regex("\n {12}(\"\\w+\"|CMD_QUEUE) ->").findAll(engine.substringAfter("private suspend fun runCommand(").substringBefore("private suspend fun giveWayTo("))
            .map { it.groupValues[1] }.toSet()
        val known = engine.substringAfter("val KNOWN_ORDERS = setOf(").substringBefore("\n        )").split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        assertEquals("an unknown order does nothing, a known one is not lost", orders, known)
        assertTrue(run.indexOf("if (cmd !in KNOWN_ORDERS) return") in 0 until run.indexOf("lastOrderHereAt ="))
        val refused = run.substringAfter("if (cmd == CMD_TAKE_NO) {").substringBefore("return")
        assertTrue("and plays on", refused.contains("to == from") && refused.contains("resumePlayback(service.player)"))
        assertEquals("both ways of giving it away", 2, Regex("\\n\\s+giveWayTo\\(").findAll(engine).count())
        val take = engine.substringAfter("override fun takeOverFrom(").substringBefore("\n    }\n")
        assertTrue("a guest does not stop the other for nothing", take.indexOf("shouldBlockPlaybackChanges()") in 0 until take.indexOf("\"handoff\""))
        val stop = engine.substringAfter("fun stop() {").substringBefore("\n    }\n")
        assertTrue(stop.indexOf("sayStopped()") in 0 until stop.indexOf("client.stop()"))
    }

    @Test
    fun `a link the room closed is noticed at once and a stopped one never says it is connected`() {
        val c = source("DeviceSyncClient")
        assertTrue(c.substringAfter("override fun onClosing(").substringBefore("override fun onClosed(").contains("webSocket.close(1000, null)"))
        val open = c.substringAfter("override fun onOpen(").substringBefore("override fun onMessage(")
        assertTrue(open.indexOf("if (!isActive) {") in 0 until open.indexOf("Connection.Connected"))
        assertTrue("two devices with one id do not take turns", c.contains("attempt = REPLACED_ATTEMPT"))
    }
}
