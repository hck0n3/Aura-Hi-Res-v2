package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1218 — the wiring of the instant re-rank ([TailRerank]): which songs are the smart queue's, what triggers it and
 * how it touches the player. Source-text checks on purpose: these paths need a real player and media3's callbacks.
 */
class TasteReactWiringGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path moved: update this test", f.isFile)
        return f.readText()
    }

    private val service by lazy { main("playback/MusicService.kt") }

    @Test
    fun `only songs the smart queue appended are re-ranked, never what the user queued or dragged`() {
        val engine = main("playback/RadioContinuationEngine.kt")
        assertTrue("appendSeed", engine.contains("rememberSmartTail(toAppend) // Row 1218"))
        assertTrue("autoplay chip", service.contains("rememberSmartTail(toAppend) // Row 1218"))
        assertTrue("smart radio pages only", service.contains("if (styleGateQueue) rememberSmartTail(mediaItems, keepOrder = shapedPage)"))
        val remember = service.substringAfter("private fun rememberQueuedItems(items: List<MediaItem>) {").substringBefore("\n    }\n")
        assertTrue(remember.contains("items.forEach { smartTailIds.remove(it.mediaId) }"))
        assertTrue("a new queue starts empty", service.contains("if (smartTailGeneration != queueGeneration) {\n            smartTailIds.clear()"))
        val queue = main("ui/newui/AuraQueue.kt")
        assertTrue("a drag makes the song the user's", queue.indexOf("playerConnection.service.forgetSmartTail(") in 0 until queue.indexOf("playerConnection.player.moveMediaItem(safeFrom, safeTo)"))
    }

    @Test
    fun `likes, dislikes, soft dislikes and artist blocks trigger it, debounced, with the caches invalidated`() {
        assertTrue(service.contains("watchSyncedDislikes()\n        watchTasteReactions()"))
        val watch = service.substringAfter("private fun watchTasteReactions() {").substringBefore("\n    }\n")
        assertTrue(watch.contains("database.likedSongIds()"))
        assertTrue(watch.contains("dislikeStore.disliked.distinctUntilChanged().flowOn(Dispatchers.IO)"))
        assertTrue("the liked set is built off the main thread", watch.contains(".flowOn(Dispatchers.IO)"))
        val schedule = service.substringAfter("private fun scheduleTasteReaction(").substringBefore("\n    }\n")
        assertTrue(schedule.contains("tasteInvalidatedAt = System.currentTimeMillis()"))
        assertTrue(schedule.contains("tasteReactJob?.cancel()"))
        assertTrue(schedule.contains("delay(TASTE_REACT_DEBOUNCE_MS)"))
        assertTrue("taste cache", service.contains("cachedTasteAt > iad1tya.echo.music.reco.QuickSkipLog.clearedAtMs && cachedTasteAt > tasteInvalidatedAt) return it"))
        assertTrue("co-relation cache", service.contains("now - cachedCoRelAt < 5 * 60_000L && cachedCoRelAt > tasteInvalidatedAt) return it"))
    }

    @Test
    fun `one bulk change, the next song kept, counts only in the log`() {
        val react = service.substringAfter("private suspend fun reactToTasteChange() {").substringBefore("\n    }\n")
        assertTrue(react.contains("TailRerank.plan(player.mediaItemCount, slots, reorder = !player.shuffleModeEnabled)"))
        assertTrue("row 1007: bulk, not one call per song", react.contains("applyQueueTarget(plan.target, emptyList())"))
        assertFalse(react.contains("removeMediaItem("))
        assertTrue(react.contains("fixed = i == next"))
        assertTrue("never under the crossfade that is fading the next song in", react.contains("!(i == next && isCrossfading)"))
        assertTrue("«Menos de esto» moves, never drops", react.contains("val drop = (m.id in disliked.songs || m.artists.any { it.id != null && it.id in disliked.artists })"))
        assertTrue(react.contains("Timber.tag(TAG).i(\"TASTE_REACT reordered=%d dropped=%d\", plan.reordered, plan.dropped)"))
        assertTrue("no rebuild when the queue has nothing of the smart queue", react.indexOf("smartTailIds.isEmpty()") in 0 until react.indexOf("tasteProfile()"))
    }

    @Test
    fun `orderedByTaste and the re-rank share the same pull and soft demotion`() {
        assertTrue(service.contains("val pull = TailRerank.pull(taste, coRel)"))
        assertTrue(service.contains("val soft = if (m != null && softMarked(m, disliked)) TailRerank.SOFT_DEMOTION else 0.0"))
    }

    /** Review 2026-12-14: what a second tap, the shuffle order, the crossfade preload and the main thread need. */
    @Test
    fun `a running re-rank finishes, caches never keep a cancelled build, nothing blocks the main thread`() {
        val schedule = service.substringAfter("private fun scheduleTasteReaction(").substringBefore("\n    }\n")
        assertTrue(schedule.indexOf("if (!tasteReactGate.onChange()) return") in 0 until schedule.indexOf("tasteReactJob?.cancel()"))
        assertTrue(schedule.contains("tasteReactGate.onRunStart()"))
        assertTrue(schedule.contains("if (tasteReactGate.onRunEnd()) {"))
        val taste = service.substringAfter("internal suspend fun tasteProfile(): iad1tya.echo.music.reco.TasteProfile? {").substringBefore("\n    }\n")
        assertTrue(taste.contains("}.onFailure { if (it is CancellationException) throw it }.getOrNull()"))
        assertTrue(taste.indexOf("if (!kotlinx.coroutines.currentCoroutineContext().isActive) throw CancellationException") in 0 until taste.indexOf("cachedTaste = it"))
        val coRel = service.substringAfter("private suspend fun coRelMap(): Map<String, Int> {").substringBefore("\n    }\n")
        assertTrue(coRel.contains("}.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyMap())"))
        assertTrue(coRel.indexOf("if (!kotlinx.coroutines.currentCoroutineContext().isActive) throw CancellationException") in 0 until coRel.indexOf("cachedCoRel = map"))

        val react = service.substringAfter("private suspend fun reactToTasteChange() {").substringBefore("\n    }\n")
        assertFalse("no DataStore runBlocking on the main thread", react.contains("dislikeStore.snapshot()"))
        assertTrue(react.contains("val disliked = tasteReactDisliked"))
        assertTrue(react.contains("withContext(Dispatchers.IO) { tasteProfile() to coRelMap() }"))
        // the crossfade preload of an unchanged next song is never thrown away: wait for the song change
        assertTrue(react.indexOf("if (!nextLeaves && secondaryPlayer != null) {") in 0 until react.indexOf("applyQueueTarget(plan.target, emptyList())"))
        assertTrue(service.contains("resumeDeferredTasteReaction() // Row 1218\n"))
        assertTrue(service.substringAfter("override fun onMediaItemTransition(").substringBefore("\n    }\n").contains("resumeDeferredTasteReaction()"))
        assertTrue(service.substringAfter("internal fun applyAutoAdvanceSideEffects() {").substringBefore("\n    }\n").contains("resumeDeferredTasteReaction()"))
        // shuffle: the order is set back as it was, minus the dropped songs
        assertTrue(react.contains("keepShuffleOrderAfterDrops(shuffleOrderBefore, plan.target)"))
        assertTrue(service.substringAfter("private fun keepShuffleOrderAfterDrops(").substringBefore("\n    }\n").contains("setShuffleOrderAsItWas(order.toIntArray())"))
        // songs appended while it waited were ordered with the new taste already: they never move twice
        assertTrue(react.contains("val shift = if (mi.mediaId in settled) 0.0 else soft - pullDelta + focusDelta"))
    }

    /** Second review 2026-12-14: the shuffle re-draw mark survives a drop; a batch ordered with the OLD taste is not «settled». */
    @Test
    fun `a drop keeps the re-shuffle mark and only batches ordered after the change are settled`() {
        val react = service.substringAfter("private suspend fun reactToTasteChange() {").substringBefore("\n    }\n")
        val staleAt = react.indexOf("val shuffleStaleBefore = shuffleOrderStale")
        assertTrue(staleAt in 0 until react.indexOf("applyQueueTarget(plan.target, emptyList())"))
        assertTrue(react.contains("if (keepShuffleOrderAfterDrops(shuffleOrderBefore, plan.target)) shuffleOrderStale = shuffleStaleBefore"))
        val keep = service.substringAfter("private fun keepShuffleOrderAfterDrops(").substringBefore("\n    }\n")
        assertTrue("true only when the order was set back", keep.contains("setShuffleOrderAsItWas(order.toIntArray())\n        return true"))

        val ordering = service.substringAfter("internal suspend fun List<MediaItem>.orderedByTaste(").substringBefore("\n    }\n")
        val stamp = ordering.indexOf("val orderStartedAt = System.currentTimeMillis()")
        assertTrue("stamped before the marks and the taste are read", stamp in 0 until ordering.indexOf("val disliked = runCatching { dislikeStore.snapshot() }"))
        assertTrue(stamp < ordering.indexOf("val p = tasteProfile()"))
        assertTrue(ordering.contains("unheard.forEach { if (it.mediaId.isNotEmpty()) smartOrderStartedAt[it.mediaId] = orderStartedAt }"))
        val remember = service.substringAfter("internal fun rememberSmartTail(").substringBefore("\n    }\n")
        assertTrue(remember.contains("if (tasteReactBaseline != null && startedAt > tasteChangedAt && mi.mediaId.isNotEmpty()) smartTailSettled.add(mi.mediaId)"))
        val watch = service.substringAfter("private fun watchTasteReactions() {").substringBefore("\n    }\n")
        assertTrue("only a real change moves the mark", watch.contains("tasteChangedAt = System.currentTimeMillis()"))
        assertFalse(service.substringAfter("private fun scheduleTasteReaction(").substringBefore("\n    }\n").contains("tasteChangedAt ="))
    }
}
