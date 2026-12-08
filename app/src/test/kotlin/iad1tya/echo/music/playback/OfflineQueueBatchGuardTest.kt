package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1007 (owner 2026-12-08): a 6000-song queue going offline froze the phone — one removeMediaItems per run of
 * dropped songs, about 1500 timeline changes on the main thread, repeated after every restart. The switch and the way back now
 * plan the final queue ([OfflineQueuePlan.splices], its behaviour pinned in OfflineQueuePlanTest) and apply it in a few player
 * calls; the playability build reads the listen cache's keys once. Source-text checks: the player calls need a real ExoPlayer.
 */
class OfflineQueueBatchGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path moved: update this test", f.isFile)
        return f.readText()
    }

    private val service by lazy { main("playback/MusicService.kt") }

    private fun body(signature: String): String {
        val start = service.indexOf(signature)
        assertTrue("$signature not found", start >= 0)
        return service.substring(start).substringBefore("\n    }\n")
    }

    @Test
    fun `row 1007 - the planned queue is applied in one call per stretch, every item read before the first call`() {
        val apply = body("private fun applyQueueTarget(target: IntArray, newItems: List<MediaItem>): Boolean {")
        // The current song and the next one in play order are the anchors the splices never touch.
        assertTrue(apply.contains("?.getNextWindowIndex(current, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)"))
        assertTrue(apply.contains("val splices = OfflineQueuePlan.splices(player.mediaItemCount, target, listOfNotNull(current, next)) ?: return false"))
        val read = apply.indexOf("val items = splices.map { s -> s.items.map { if (it >= 0) player.getMediaItemAt(it) else newItems[-1 - it] } }")
        val calls = apply.indexOf("splices.forEachIndexed { i, s ->")
        assertTrue("items are read before the first player call", read in 0 until calls)
        assertTrue(apply.contains("items[i].isEmpty() -> player.removeMediaItems(s.from, s.to)"))
        assertTrue(apply.contains("s.from == s.to -> player.addMediaItems(s.from, items[i])"))
        assertTrue(apply.contains("else -> player.replaceMediaItems(s.from, s.to, items[i])"))
    }

    @Test
    fun `row 1007 - the switch and the way back try the planned splices before the old one-call-per-run loop`() {
        val remove = body("private fun removeMediaItemsAt(indices: List<Int>) {")
        val planned = remove.indexOf("if (applyQueueTarget(target, emptyList())) return")
        val loop = remove.indexOf("player.removeMediaItems(from, to)")
        assertTrue("the switch plans first", planned >= 0 && planned < loop)

        val restore = body("private fun applyOfflineQueueOps(ops: List<OfflineQueuePlan.Op>, original: List<MediaItem>) {")
        assertTrue(restore.contains("if (ops.isEmpty()) return"))
        assertTrue(restore.contains("val target = OfflineQueuePlan.targetOf(player.mediaItemCount, ops)"))
        val plannedBack = restore.indexOf("if (target != null && applyQueueTarget(target, original)) return")
        val opLoop = restore.indexOf("while (i < ops.size) {")
        assertTrue("the way back plans first", plannedBack >= 0 && plannedBack < opLoop)

        // Both are the paths the switch and the way back actually take.
        assertTrue(body("private fun applyOfflineSwap(current: MediaItem, upcomingIndices: List<Int>, build: OfflineSwapBuild): Boolean {").contains("removeMediaItemsAt(drop)"))
        assertTrue(body("private fun restoreQueueAfterOffline(): Boolean {").contains("applyOfflineQueueOps(plan.ops, swap.original)"))
    }

    @Test
    fun `row 1007 - one snapshot of the listen cache's keys per build, not one scan per song`() {
        val memo = body("private suspend fun offlinePlayableMemo(): (String) -> Boolean {")
        assertTrue(memo.contains("val keysBySong = runCatching { StreamCacheKeys.bySong(playerCache.keys) }.getOrNull()"))
        assertTrue(memo.contains("offlinePlayableSource(id, exportedUris, keysBySong) != null"))
        val resolver = main("playback/StreamResolution.kt")
        assertTrue(
            resolver.contains(
                "val streamKeys = if (keysBySong != null) keysBySong[mediaId].orEmpty() else StreamCacheKeys.keysOf(playerCache.keys, mediaId)",
            ),
        )
    }

    @Test
    fun `row 1007 - the snapshot gives every song exactly the keys keysOf gives it`() {
        val keys = setOf(
            "yt-stream-abcdefghijk-251", "yt-stream-abcdefghijk-140", "yt-stream-a-b-c-d-e-f-251", "yt-stream-a-b-c-d-e-f",
            "yt-stream-yt-video-abcdefghijk-137", "abcdefghijk", "https://example.invalid/x", "yt-stream-", "yt-stream-zzzzzzzzzzz-18",
        )
        val bySong = StreamCacheKeys.bySong(keys)
        for (id in listOf("abcdefghijk", "a-b-c-d-e-f", "yt-video-abcdefghijk", "zzzzzzzzzzz", "missing")) {
            assertEquals(id, StreamCacheKeys.keysOf(keys, id), bySong[id].orEmpty())
        }
        // Keys that are not listen-cache keys belong to no song.
        assertEquals(setOf("abcdefghijk", "a-b-c-d-e-f", "yt-video-abcdefghijk", "zzzzzzzzzzz"), bySong.keys)
    }
}
