package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rows 2070 / 2071: the wiring of [HandQueue] and of the smart queue's reserve, read in the code (it needs a real player). */
class HandQueueWiringTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    private val service = main("playback/MusicService.kt")
    private val engine = main("playback/RadioContinuationEngine.kt")
    private val crossfade = main("playback/CrossfadeEngine.kt")

    private fun body(signature: String): String =
        service.substringAfter(signature, "").substringBefore("\n    }\n").also { assertTrue("$signature not found", it.isNotEmpty()) }

    @Test
    fun `every rebuild of the shuffle order ends with his songs in place`() {
        val apply = body("internal fun applyShuffleOrder(")
        assertEquals("both branches", 2, apply.split("HandQueue.pinAfterCurrent(shuffledIndices, handQueuePinnedIndices(").size - 1)
        assertFalse("nothing sets an order without them", apply.contains("DefaultShuffleOrder(shuffledIndices"))
        assertTrue("after the spacing", apply.lastIndexOf("spaceArtists(") < apply.lastIndexOf("HandQueue.pinAfterCurrent("))
        assertTrue(main("ui/newui/AuraQueue.kt").contains("playerConnection.service.keepDraggedOrder(dragged, safeTo)"))
    }

    @Test
    fun `what he queues is remembered and stops being the smart queue's`() {
        for (signature in listOf("fun playNext(items: List<MediaItem>) {", "fun addToQueue(items: List<MediaItem>) {")) {
            assertTrue(signature, body(signature).contains("takeOverFromSmartQueue(items)"))
        }
        assertTrue(body("fun playNext(items: List<MediaItem>) {").contains("handQueue.playNext(items.map { it.mediaId }, queueGeneration)"))
        val add = body("fun addToQueue(items: List<MediaItem>) {")
        assertTrue(add.indexOf("HandQueue.insertPosition(") in 0 until add.indexOf("handQueue.addToQueue("))
        assertTrue(add.contains("if (at != null) player.addMediaItems(at, items) else player.addMediaItems(items)"))
        assertTrue(body("private fun takeOverFromSmartQueue(").let { it.contains("queueAddedIds.remove(") && it.contains("gatedIds.remove(") })
    }

    @Test
    fun `a dragged song is his and shuffling again frees the rest`() {
        assertTrue(body("fun forgetSmartTail(").let { it.contains("queueAddedIds.remove(mediaId)") && it.contains("handQueue.own(mediaId, queueGeneration)") })
        assertTrue(body("fun keepDraggedOrder(").contains("forgetSmartTail(dragged.mediaId)"))
        assertTrue(body("private fun beginShuffleSession(").contains("if (isUserActivation) handQueue.reshuffled()"))
    }

    @Test
    fun `what the app adds by itself is not his`() {
        assertTrue(body("fun extendQueueForContext(").contains("notByHand { addToQueue(items) }"))
        assertTrue(body("fun addNextUnheardAutomix() {").contains("notByHand {\n            if (index >= 0) addToQueueAutomix("))
        assertTrue(body("private fun topUpAutomixThroughGate(").contains("notByHand { addToQueueAutomix("))
    }

    @Test
    fun `no smart batch takes out what he queued`() {
        val append = engine.substringAfter("suspend fun appendSeed(").substringBefore("fun radioSourceFailed(")
        val clear = "replaceableAfter(liveIndex).forEach { player.removeMediaItems(it.first, it.last + 1) }"
        assertTrue(append.contains(clear))
        assertEquals(1, append.split("player.removeMediaItems(").size - 1)
        val chip = body("fun selectAutoplayChip(chip: AutoplayChip) {")
        assertTrue(chip.contains(clear))
        assertEquals(1, chip.split("player.removeMediaItems(").size - 1)
        assertTrue(body("internal fun replaceableAfter(").contains("handQueue.queued(queueGeneration)"))
    }

    @Test
    fun `a batch behind his songs is spaced from the last of them`() {
        val snapshot = body("internal fun liveQueueSnapshot(")
        assertTrue(snapshot.contains("val seam = (listOf(anchor - 1, anchor) + kept).takeLast(2)"))
        assertTrue(snapshot.contains("val tailArtists = seam.") && snapshot.contains("val tailId = seam.last()"))
    }

    @Test
    fun `both ways of changing song feed it, and it is saved with the queue`() {
        assertEquals(1, service.split("        handQueueSongStarted()").size - 1)
        assertTrue(crossfade.indexOf("handQueueSongStarted()") in 0 until crossfade.indexOf("applyShuffleOrder(player.currentMediaItemIndex"))
        assertEquals("both writers", 2, service.split("handAheadIds = ArrayList(handQueue.ahead(queueGeneration).take(SHUFFLE_HEARD_SAVE_LIMIT)),").size - 1)
        assertEquals("both writers", 2, service.split(" smartQueuedIds = smartQueuedIdsToSave(),").size - 1)
        assertTrue(service.contains("queueAddedIds.addAll(playerState.smartQueuedIds.orEmpty())"))
        val restore = service.indexOf("handQueue.restore(playerState.handQueuedIds, playerState.handAheadIds, queueGeneration)")
        assertTrue(restore in 0 until service.indexOf("restoredShuffleHeardIds = playerState.shuffleHeardIds"))
    }

    @Test
    fun `the reserve never touches his list, never relaxes a filter and gives way`() {
        assertTrue(service.contains("if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) maybeKeepSmartReserve()"))
        assertTrue(crossfade.contains("if (player.repeatMode != REPEAT_MODE_ONE) maybeKeepSmartReserve()"))
        val keep = body("internal fun maybeKeepSmartReserve() {")
        assertTrue(keep.contains("if (current !in queueAddedIds || !autoLoadMoreHint || !player.playWhenReady || radioSeedInFlight || offlineQueueModeNow()) return"))
        assertTrue(keep.contains("startRadioSeamlessly(earlyPrime = true, reserve = true)"))
        val stop = engine.indexOf("if (!appended && onlyReserve()) return@launch")
        assertTrue("the list's memory stays at every level", engine.contains("if (originContextId != null && (relaxLevel < 1 || onlyReserve())) {"))
        for (step in listOf("            relaxLevel = 1\n", "exactStyle.styleHoldSpent = true", "relaxLevel = 2\n", "appended = tryYouTubeAutoplay(level = 2)\n", "emptySeedMemory = EmptySeedMemory(")) {
            assertTrue("$step needs the end of the queue", stop in 0 until engine.indexOf(step))
        }
        assertTrue(engine.contains("onlyReserve() && (isCrossfading || secondaryPlayer != null)"))
        assertTrue(engine.contains("if (reserve || !cancelReserveSeed()) return"))
        assertTrue(body("fun selectAutoplayChip(chip: AutoplayChip) {").let { it.indexOf("if (!resumeAfterSeed && !advanceIntoRadioRequested) cancelReserveSeed()") in 0 until it.indexOf("while (radioSeedInFlight") })
        assertTrue(engine.substringAfter("seedJob.invokeOnCompletion {").trimStart().startsWith("if (superseded) return@invokeOnCompletion"))
    }
}
