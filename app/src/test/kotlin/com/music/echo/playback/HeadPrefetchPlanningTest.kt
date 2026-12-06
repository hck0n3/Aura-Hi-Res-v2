package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ROWN6A (owner 2026-12-06, from Levyra: «que la siguiente canción empiece al instante: se descargan por adelantado los
 * primeros segundos de las 1–3 canciones siguientes»). After the URL preload, the first bytes of the next songs are
 * written into playerCache under the player's own key. Pinned: the 384 / 192 / 64 KB tiers, at most 3 songs and never
 * beyond the preload plan, every skip rule, a listen copy never touched, the head never re-resolving or logging a URL,
 * and «En caché» never listing a song that only has its prefetched head.
 */
class HeadPrefetchPlanningTest {

    private val kb = 1024L

    // ------------------------------------------------------------------ tiers

    @Test
    fun `tiers are 384, 192 and 64 KB`() {
        assertEquals(384 * kb, HeadPrefetchPlanning.headBytes(0))
        assertEquals(192 * kb, HeadPrefetchPlanning.headBytes(1))
        assertEquals(64 * kb, HeadPrefetchPlanning.headBytes(2))
        assertEquals(64 * kb, HeadPrefetchPlanning.headBytes(5))
        assertEquals(0L, HeadPrefetchPlanning.headBytes(-1))
        assertEquals(HeadPrefetchPlanning.NEXT_HEAD_BYTES, HeadPrefetchPlanning.headBytes(0))
    }

    // ------------------------------------------------------------------ gates

    private fun allowed(
        dataSaver: Boolean = false,
        urlOnlyPreload: Boolean = false,
        offline: Boolean = false,
        networkValidated: Boolean = true,
        videoMode: Boolean = false,
        songCacheDisabled: Boolean = false,
    ) = HeadPrefetchPlanning.allowed(dataSaver, urlOnlyPreload, offline, networkValidated, videoMode, songCacheDisabled)

    @Test
    fun `every gate turns the prefetch off`() {
        assertTrue(allowed())
        assertFalse("Data Saver", allowed(dataSaver = true))
        assertFalse("battery saver / High-Performance Mode", allowed(urlOnlyPreload = true))
        assertFalse("offline", allowed(offline = true))
        assertFalse("no validated network", allowed(networkValidated = false))
        assertFalse("video mode", allowed(videoMode = true))
        assertFalse("song cache off", allowed(songCacheDisabled = true))
    }

    // ------------------------------------------------------------------ targets

    private fun yt(itag: String? = "251", clen: Long? = null, asRequested: Boolean = true) =
        HeadPrefetchPlanning.Stream("rr3---sn-abc.googlevideo.com", itag, clen, asRequested)

    private fun targets(
        planned: List<String>,
        local: Set<String> = emptySet(),
        streams: Map<String, HeadPrefetchPlanning.Stream?> = planned.associateWith { yt() },
    ) = HeadPrefetchPlanning.targets(planned, isLocalMediaId = { it in local }) { streams[it] }

    @Test
    fun `at most three songs, in plan order, with their tiers`() {
        val result = targets(listOf("a", "b", "c", "d"))
        assertEquals(listOf("a", "b", "c"), result.map { it.mediaId })
        assertEquals(listOf(384 * kb, 192 * kb, 64 * kb), result.map { it.bytes })
    }

    @Test
    fun `never more songs than the plan (the user's preload limit)`() {
        assertEquals(listOf("a", "b"), targets(listOf("a", "b")).map { it.mediaId })
        assertTrue(targets(emptyList()).isEmpty())
    }

    @Test
    fun `skip rules`() {
        assertTrue("local song", targets(listOf("a"), local = setOf("a")).isEmpty())
        assertTrue("no live URL (never resolved for this)", targets(listOf("a"), streams = mapOf("a" to null)).isEmpty())
        assertTrue("container other than the one asked for", targets(listOf("a"), streams = mapOf("a" to yt(asRequested = false))).isEmpty())
        assertTrue(
            "not a YouTube stream",
            targets(listOf("a"), streams = mapOf("a" to HeadPrefetchPlanning.Stream("streaming-qobuz-std.akamaized.net", "27", null, true))).isEmpty(),
        )
        assertTrue("no itag", targets(listOf("a"), streams = mapOf("a" to yt(itag = null))).isEmpty())
        assertTrue("no host", targets(listOf("a"), streams = mapOf("a" to HeadPrefetchPlanning.Stream(null, "251", null, true))).isEmpty())
    }

    @Test
    fun `a song that fits whole in its head is skipped, a longer one is not`() {
        assertTrue(targets(listOf("a"), streams = mapOf("a" to yt(clen = 300 * kb))).isEmpty())
        assertTrue(targets(listOf("a"), streams = mapOf("a" to yt(clen = 384 * kb))).isEmpty())
        assertEquals(1, targets(listOf("a"), streams = mapOf("a" to yt(clen = 4_000 * kb))).size)
        assertEquals(1, targets(listOf("a"), streams = mapOf("a" to yt(clen = null))).size)
    }

    @Test
    fun `without shuffle the play order is the plan, unchanged`() {
        assertEquals(listOf("a", "b"), HeadPrefetchPlanning.inPlayOrder(listOf("a", "b"), listOf("a", "b", "c", "d"), limit = 2))
        // The next song is downloaded (not planned): the 2nd keeps its place, as in the plan.
        assertEquals(listOf("b"), HeadPrefetchPlanning.inPlayOrder(listOf("b"), listOf("a", "b", "c"), limit = 2))
        assertEquals(listOf("a"), HeadPrefetchPlanning.inPlayOrder(listOf("a"), listOf("a", "a", "b"), limit = 2))
        assertTrue(HeadPrefetchPlanning.inPlayOrder(emptyList(), listOf("a", "b"), limit = 0).isEmpty())
    }

    @Test
    fun `with shuffle only planned songs that play next get a head, in play order`() {
        // Review: the plan follows the queue (index + 1, + 2); with shuffle the next songs are other ones.
        assertTrue(HeadPrefetchPlanning.inPlayOrder(listOf("b", "c"), listOf("q", "f"), limit = 2).isEmpty())
        // «Reproducir a continuación» puts the song next in both orders.
        assertEquals(listOf("b"), HeadPrefetchPlanning.inPlayOrder(listOf("b", "c"), listOf("b", "q"), limit = 2))
        assertEquals(listOf("c", "b"), HeadPrefetchPlanning.inPlayOrder(listOf("b", "c"), listOf("c", "b"), limit = 2))
        // A planned song further than the limit in play order gets nothing.
        assertTrue(HeadPrefetchPlanning.inPlayOrder(listOf("b", "c"), listOf("q", "f", "b"), limit = 2).isEmpty())
    }

    @Test
    fun `a skipped song keeps the tiers of the songs after it`() {
        val result = targets(listOf("a", "b"), local = setOf("a"))
        assertEquals(listOf(HeadPrefetchPlanning.Target("b", 192 * kb)), result)
    }

    // ------------------------------------------------------------------ cache state

    @Test
    fun `writes into an empty key or tops up its own shorter head, never touches a listen copy`() {
        assertTrue(HeadPrefetchPlanning.shouldWrite(cachedFromStart = 0, cachedTotal = 0, marked = false, bytes = 384 * kb))
        assertTrue(HeadPrefetchPlanning.shouldWrite(192 * kb, 192 * kb, marked = true, bytes = 384 * kb))
        assertFalse(HeadPrefetchPlanning.shouldWrite(384 * kb, 384 * kb, marked = true, bytes = 384 * kb))
        assertFalse("listen copy", HeadPrefetchPlanning.shouldWrite(100 * kb, 100 * kb, marked = false, bytes = 384 * kb))
        assertFalse("played past its head", HeadPrefetchPlanning.shouldWrite(0, 5_000 * kb, marked = true, bytes = 384 * kb))
    }

    @Test
    fun `only a key holding just the prefetched head is hidden from En cache`() {
        assertTrue(HeadPrefetchPlanning.headOnly(marked = true, contentLengthKnown = false) { 384 * kb })
        assertTrue(HeadPrefetchPlanning.headOnly(marked = true, contentLengthKnown = false) { 0L })
        assertFalse("played past its head", HeadPrefetchPlanning.headOnly(marked = true, contentLengthKnown = false) { 384 * kb + 1 })
        assertFalse(HeadPrefetchPlanning.headOnly(marked = false, contentLengthKnown = false) { error("bytes are only read for a marked key") })
        // Review: a short song (≤ 384 KB) the player streamed whole has its length recorded — it is a cached song.
        assertFalse("short song played whole", HeadPrefetchPlanning.headOnly(marked = true, contentLengthKnown = true) { 330 * kb })
    }

    // ------------------------------------------------------------------ wiring (guardian)

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")
    }

    private fun main(path: String): String {
        val f = File(repoRoot, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path se movió — actualiza este test", f.isFile)
        return f.readText()
    }

    @Test
    fun `ROWN6A heads run inside the preload job, after the URLs, and never resolve`() {
        val service = main("playback/MusicService.kt")
        val preload = service.substringAfter("private fun preloadUpcomingItems() {").substringBefore("private suspend fun prefetchUpcomingHeads(")
        val call = preload.indexOf("prefetchUpcomingHeads(planned.map { it.mediaId }, preloadLimit, urlOnlyPreload)")
        assertTrue(call > preload.indexOf("preloadJob = scope.launch(kotlinx.coroutines.Dispatchers.IO) {"))
        assertTrue(call > preload.indexOf("Preloaded lyrics for \$mediaId"))
        val heads = service.substringAfter("private suspend fun prefetchUpcomingHeads(").substringBefore("\n    }\n")
        assertFalse("never re-resolves for the prefetch", heads.contains("playerResponseForPlayback"))
        assertTrue(heads.contains("HeadPrefetchPlanning.allowed("))
        assertTrue(heads.contains("HeadPrefetchPlanning.targets("))
        // The song playing now always wins.
        assertTrue(heads.contains("player.playbackState == Player.STATE_READY"))
        assertTrue(heads.contains("audioStreamResolveInFlight.get() > 0 || YTPlayerUtils.isStreamResolveBusy"))
        // Review: targets and the still-ahead check follow the PLAY order (shuffle), never the queue index.
        assertTrue(heads.contains("HeadPrefetchPlanning.inPlayOrder(planned, playOrder, limit)"))
        assertTrue(heads.contains("HeadPrefetchPlanning.targets(nextToPlay,"))
        assertTrue(heads.contains("target.mediaId in upcomingInPlayOrder(PreloadPlanning.MAX_LOOKAHEAD)"))
        assertFalse(heads.contains("getMediaItemAt("))
        val order = service.substringAfter("private fun upcomingInPlayOrder(").substringBefore("\n    }\n")
        assertTrue(order.contains("timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)"))
    }

    @Test
    fun `ROWN6A the head lands under the player's own key and chain, bounded, marked, in one short locked write`() {
        val service = main("playback/MusicService.kt")
        fun body(signature: String) = service.substringAfter(signature).substringBefore("\n    }\n")
        val write = body("private suspend fun writeStreamHead(")
        val download = body("private suspend fun downloadHead(")
        val commit = body("private fun commitHead(")
        // The player's own key: the same factory, fed the mediaId as the player's custom cache key is.
        assertTrue(write.contains("val key = stableStreamCacheKeyFactory.buildCacheKey("))
        assertTrue(write.contains(".setKey(mediaId)"))
        // Never over a range the player is writing, and the network fetch happens with no cache lock held.
        assertTrue(write.indexOf("headRangeFree(key, from, bytes - from)") in 0 until write.indexOf("downloadHead("))
        // A stream that ended before its head (a whole track) is never committed.
        assertTrue(write.contains("if (head.size.toLong() < bytes - from || !commitHead("))
        assertFalse(download.contains("startReadWrite"))
        // The player's network chain, bounded (never whole tracks), cancellable between reads.
        assertTrue(download.contains("ChunkingDataSourceFactory(OkHttpDataSource.Factory(audioOkHttpClient))"))
        assertTrue(download.contains(".setLength(length)"))
        assertTrue(download.contains("if (!coroutineContext.isActive)"))
        // One short locked write into playerCache, always unlocked, marked before the bytes land.
        assertTrue(commit.contains("playerCache.startReadWriteNonBlocking(key, position, data.size.toLong()) ?: return false"))
        assertTrue(commit.contains("} finally {\n            playerCache.releaseHoleSpan(span)"))
        assertTrue(commit.contains("CacheDataSink(\n                playerCache,"))
        val mark = commit.indexOf(".set(HeadPrefetchPlanning.HEAD_MARKER, 1L)")
        assertTrue("marked before the bytes", mark in 0 until commit.indexOf("sink.write("))
        listOf(write, download, commit).forEach { fn ->
            assertFalse("downloads are never written", fn.contains("downloadCache"))
            // AGENTS rule 4: the video id and the reason class only, never the URL.
            Regex("""Timber\.tag\(TAG\)\.[a-z]\((.*)\)""").findAll(fn).forEach {
                assertFalse(it.value, it.value.contains("\$url") || it.value.contains("\${url") || it.value.contains("e.message"))
            }
        }
    }

    @Test
    fun `ROWN6A En cache leaves out keys that only hold a prefetched head`() {
        val vm = main("viewmodels/CachePlaylistViewModel.kt")
        val ids = vm.substringAfter("val cachedIds = playerCache.keys").substringBefore(".toSet()")
        assertTrue(ids.indexOf(".filterNot { key -> isPrefetchedHeadOnly(key) }") in 0 until ids.indexOf(".mapNotNull"))
        assertTrue(vm.contains("HeadPrefetchPlanning.HEAD_MARKER"))
        // Review: a key whose length the player recorded (a short song played whole) is never hidden.
        assertTrue(vm.contains("contentLengthKnown = androidx.media3.datasource.cache.ContentMetadata.getContentLength(metadata) > 0"))
    }
}
