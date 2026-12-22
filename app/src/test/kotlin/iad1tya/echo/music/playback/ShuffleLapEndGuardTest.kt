package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 2050 (owner 2026-12-22: «cuando la lista termina me repite las canciones, y luego de que las repite sigue la cola
 * inteligente»): the wiring of the end of a shuffled lap, read in the code (it needs a real player). The order itself is in
 * EnhancedShuffleCycleTest.
 */
class ShuffleLapEndGuardTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    private val service = main("playback/MusicService.kt")

    private fun body(signature: String, next: String): String =
        service.substringAfter(signature, "").substringBefore(next).also { assertTrue("$signature not found", it.isNotEmpty()) }

    @Test
    fun `the end of a lap needs no list and never touches repeat`() {
        val finish = body("internal fun finishShuffleLap(natural: Boolean): Boolean {", "private var restoredShuffleHeardIds")
        assertTrue(finish.contains("if (!player.shuffleModeEnabled || player.repeatMode != Player.REPEAT_MODE_OFF) return false"))
        assertTrue(finish.contains("if (!player.hasNextMediaItem() || !lapEndsQueue()) return false"))
        assertFalse("a queue without a list ends too", finish.substringBefore("applyLapEndOrder(").contains("shuffleContextId"))
        val order = finish.indexOf("applyLapEndOrder(player.currentMediaItemIndex)")
        val seed = finish.indexOf("startRadioSeamlessly()")
        assertTrue("nothing stays ahead before the continuation is asked for", order in 0 until seed)
        assertTrue(finish.contains("if (natural && autoLoadMoreHint && player.playWhenReady && !radioSeedInFlight && !currentQueue.hasNextPage()) {"))
    }

    @Test
    fun `both ways of changing song finish the lap`() {
        assertTrue(service.contains("if (firstTimeHeard || natural) scope.launch { finishShuffleLap(natural) }"))
        val engine = main("playback/CrossfadeEngine.kt")
        assertEquals("handed off or not", 2, engine.split("finishShuffleLap(natural = true)").size - 1)
        assertTrue(engine.contains("} else if (!finishShuffleLap(natural = true)) {"))
    }

    @Test
    fun `a rebuild of the order never starts another lap with repeat off`() {
        val apply = service.substringAfter("internal fun applyShuffleOrder(")
        val end = apply.indexOf("if (totalCount == player.mediaItemCount && lapEndsQueue()) {")
        assertTrue(end > 0)
        assertTrue("before the scores and the old reset", end < apply.indexOf("val applyStartNs = System.nanoTime()"))
        assertTrue(apply.substring(end).substringBefore("val applyStartNs").contains("applyLapEndOrder(currentIndex)\n            return"))
    }

    @Test
    fun `heard songs are not songs left to play when more pages are due`() {
        assertTrue(service.contains("val heardAreDone = player.shuffleModeEnabled && player.repeatMode == Player.REPEAT_MODE_OFF"))
        assertTrue(service.contains("if (heardAreDone && player.getMediaItemAt(idx).mediaId in shufflePlayedIds) continue"))
    }

    @Test
    fun `the smart queue's songs are not filed under the finished list`() {
        val engine = main("playback/RadioContinuationEngine.kt")
        val detach = engine.indexOf("if (player.shuffleModeEnabled && lapEndsQueue()) handContextToSmartQueue()")
        assertTrue(detach > 0 && detach < engine.indexOf("player.addMediaItems(liveIndex + 1, toAppend)"))
        assertTrue(service.contains("if (player.shuffleModeEnabled && (shuffleContextId == null || currentQueue.contextId == null)) {"))
    }

    @Test
    fun `the rest of a requested list still arrives after its first songs were all heard`() {
        val hand = body("internal fun handContextToSmartQueue() {", "\n    }")
        assertTrue(hand.indexOf("handedOffContext = it to queueGeneration") in 0 until hand.indexOf("shuffleContextId = null"))
        val fill = body("fun extendQueueForContext(contextId: String, items: List<MediaItem>) {", "\n    }")
        assertTrue("only in the same queue", fill.contains("(shuffleContextId == null && handedOffContext == contextId to queueGeneration)"))
        assertTrue(fill.contains("if (!live || contextCoverageId != contextId) return"))
        assertTrue("a search in flight keeps it", fill.contains("if (shuffleContextId == null) lateFillGeneration = queueGeneration"))
        val engine = main("playback/RadioContinuationEngine.kt")
        assertTrue("only during that search", engine.contains("val lateFill = !filledBefore && lateFillGeneration == seedGeneration"))
        assertTrue(engine.contains("val liveIndex = if (earlyPrime || lateFill) player.mediaItemCount - 1 else player.currentMediaItemIndex"))
        assertTrue(engine.contains("player.nextMediaItemIndex.takeIf { lateFill && it != C.INDEX_UNSET } ?: (liveIndex + 1)"))
        assertTrue(main("playback/CrossfadeEngine.kt").contains("handContextToSmartQueue()\n            startRadioSeamlessly()"))
        assertEquals("the three handoffs of the service", 3, Regex("handContextToSmartQueue\\(\\)[^\n]*\n\\s+startRadioSeamlessly\\(\\)").findAll(service).count())
    }

    @Test
    fun `offline the library still loops and repeat never ends a queue`() {
        val rule = body("internal fun lapEndsQueue(): Boolean =", "/**")
        assertTrue(rule.contains("player.repeatMode == Player.REPEAT_MODE_OFF && allQueueHeardInLap() && !offlineQueueModeNow()"))
    }

    @Test
    fun `a heard song queued by hand sounds again`() {
        assertEquals("play next and add to queue", 2, service.split("        rememberQueuedItems(items)\n        countAsUnheard(items)\n").size - 1)
        assertTrue(service.contains("items.forEach { if (it.mediaId != playing) shufflePlayedIds.remove(it.mediaId) }"))
    }

    @Test
    fun `repeat all starts a new lap when it goes round`() {
        val lap = body("if (natural && playedId != null && !firstTimeHeard && player.repeatMode == REPEAT_MODE_ALL && allQueueHeardInLap()) {", "}")
        assertTrue(lap.contains("shufflePlayedIds.clear()\n                shufflePlayedIds.add(playedId)"))
    }

    @Test
    fun `what was heard survives a restart when no list keeps it`() {
        assertEquals("both writers save it", 2, service.split("shuffleHeardIds = shuffleHeardIdsToSave(),").size - 1)
        val restored = service.indexOf("restoredShuffleHeardIds = playerState.shuffleHeardIds.takeIf { wanted }")
        assertTrue(restored > 0 && restored < service.indexOf("player.shuffleModeEnabled = wanted", restored))
        assertTrue(service.contains("if (!isUserActivation && shuffleContextId == null) shufflePlayedIds.addAll(heard)"))
        assertTrue(main("models/PersistPlayerState.kt").contains("val shuffleHeardIds: ArrayList<String>? = null,"))
    }

    @Test
    fun `the shared log says whether repeat was on`() {
        assertTrue(service.contains("cover=%d done=%b loop=%s\""))
        assertTrue(service.contains("\"NO_REPEAT lap-end size=%d natural=%b seeding=%b\""))
    }
}
