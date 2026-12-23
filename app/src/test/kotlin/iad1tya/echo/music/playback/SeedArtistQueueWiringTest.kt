package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 2191 — the watchers of «lo que él quiere escuchar, eso va a estar sonando hasta que él lo decida cambiar»: the queue of a tapped
 * song goes on with that singer first, nothing but the user puts the singer out, and the faith found by the study reaches the queue.
 */
class SeedArtistQueueWiringTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
    private fun source(name: String) = File(root, "app/src/main/kotlin/com/music/echo/playback/$name").readText()
    private fun body(source: String, start: String, end: String = "\n}\n"): String {
        assertEquals(start, 2, source.split(start).size)
        return source.substringAfter(start).substringBefore(end)
    }

    private val service = source("MusicService.kt")
    private val gate = source("ExactStyleGate.kt")
    private val land = body(source("SeedArtistQueue.kt"), "internal suspend fun MusicService.landSeedArtistSongs(")

    @Test
    fun `a tapped song's queue asks for the singer's songs once its list landed`() {
        val load = service.substringAfter("val initialLoadJob = scope.launch(SilentHandler) {").substringBefore("initialLoadJob.invokeOnCompletion")
        val call = load.indexOf("landSeedArtistSongs(seed, myGeneration)")
        assertTrue(call > load.indexOf("radioAnchorMetadata = if (radioAnchorId != null)"))
        val gateText = load.substring(load.lastIndexOf("if (", call), call)
        listOf("keepGenreLaneHint", "!isRestore", "queue.isSongRadio", "!queue.isShaped", "!queue.similarRadio", "radioAnchorId != null").forEach {
            assertTrue(it, gateText.contains(it))
        }
    }

    @Test
    fun `a song tapped at home counts, only «start radio» asks for similar music`() {
        val home = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraHomeScreen.kt").readText()
        assertTrue(home.contains("playerConnection.playQueue(YouTubeQueue.radio(song.toMediaMetadata()))"))
        listOf("SongMenu.kt", "YouTubeSongMenu.kt", "QueueMenu.kt").forEach {
            val menu = File(root, "app/src/main/kotlin/com/music/echo/ui/menu/$it").readText()
            assertTrue(it, menu.contains("similar = true)") && !Regex("YouTubeQueue\\.radio\\([^,]*\\)\\s*\\)").containsMatchIn(menu))
        }
    }

    @Test
    fun `they land right after the song playing, after what he queued by hand, and only in their own queue`() {
        assertTrue(land.contains("var index = (player.currentMediaItemIndex + 1)"))
        assertTrue(land.indexOf("isQueuedByHand(") in land.indexOf("var index =")..land.indexOf("player.addMediaItems(index, landed)"))
        assertTrue("a queue he left takes nothing", land.lastIndexOf("!stillHere()") > land.indexOf("delay(1_000)"))
        assertTrue("never under a loaded crossfade", land.contains("if (isCrossfading || secondaryPlayer != null) return"))
        assertTrue("no repeats", land.contains("mi.isHeardForSmartQueue(queued)") && land.contains("sessionPlayedIds.addAll("))
        assertTrue("never what he does not like", land.contains("disliked.songDisliked(") && land.contains("in disliked.artists"))
        assertFalse("no cap on the singer he chose", land.contains("capPerArtist") || land.contains(".take("))
        assertTrue("a batch still being looked for goes behind them", land.contains("lateFillGeneration = generation"))
        assertTrue("only the songs of the queue's own faith", land.contains("!faith(m) ||"))
        assertTrue("their order is kept", land.contains("rememberSmartTail(landed, keepOrder = true)"))
    }

    @Test
    fun `the car's voice and its search start the singer's queue too`() {
        val callback = source("MediaLibrarySessionCallback.kt")
        val search = callback.substringAfter("MusicService.SEARCH -> run {").substringBefore("else -> defaultResult")
        assertTrue(search.contains("SpokenSong.find(") && search.contains("if (more) followsSinger = named.singer"))
        assertTrue("the singer's songs of the search stay, heard or not", search.contains("SpokenSong.queueFrom(named.index, named.singer, searchResults, singersOf)"))
        assertTrue("and are judged too", land.contains("if (unfit.isNotEmpty()) takeOutOfQueue(unfit)") && land.contains("!faith(m) || disliked.songDisliked("))
        assertTrue(callback.contains("followsSinger = followsSinger,"))
        val landed = service.substringAfter("override fun onTimelineChanged(").substringBefore("if (pendingExternalShuffle) {")
        val follow = landed.substringAfter("externalFollowsSinger?.let { singer ->")
        assertTrue(landed.indexOf("externalFollowsSinger?.let { singer ->") > landed.indexOf("runCatching { player.getMediaItemAt(0).mediaId }.getOrNull() == externalExpectedFirstId"))
        assertTrue(follow.contains("radioAnchorId = song.id") && follow.contains("landSeedArtistSongs(song, generation, fromSearch = others)"))
        assertTrue("another list from the car does not follow a song", service.contains("externalFollowsSinger = followsSinger"))
    }

    @Test
    fun `the queue's faith is known before the singer's songs are chosen`() {
        assertTrue(land.indexOf("study?.join()") in 0 until land.indexOf("seedFaithRule("))
        val rule = body(source("SeedArtistQueue.kt"), "private suspend fun MusicService.seedFaithRule(")
        assertTrue(rule.contains("corrected = exactStyle.faithOverride") && rule.contains("queueFaith = exactStyle.seedFaith"))
        assertTrue("a slow iTunes never holds the singer's songs", rule.contains("withTimeoutOrNull(ALBUMS_WAIT_MS)"))
    }

    @Test
    fun `shuffle keeps the singer first too`() {
        val apply = service.substringAfter("internal fun applyShuffleOrder(").substringBefore("override fun onPlaybackParametersChanged(")
        assertEquals("both branches", 2, apply.split("withSeedArtistFirst(it,").size - 1)
        val order = body(source("SeedArtistQueue.kt"), "internal fun MusicService.withSeedArtistFirst(")
        assertTrue("row 2070: what he dragged keeps its place", order.contains("hand = handQueuePinnedIndices(order[0], mediaIds)"))
    }

    @Test
    fun `skipping one of the singer's songs does not put the singer out`() {
        val hook = body(gate, "internal fun MusicService.exactStyleOnTransition(")
        val exempt = hook.indexOf("if (isSeedArtist(previous.artists.firstOrNull())) return")
        assertTrue(exempt in 0 until hook.indexOf("st.skippedArtists.add("))
        assertTrue(hook.indexOf("if (!isSeedArtist(previous.artists.firstOrNull())) {") in 0 until hook.indexOf("st.quickSkips.record("))
    }

    @Test
    fun `the study's faith reaches the queue and the label, never over the user`() {
        val start = body(gate, "private suspend fun MusicService.startFaithFromSeed(")
        assertTrue(start.contains("st.faithOverride != null) return@writeFor false"))
        assertTrue(start.contains("st.follow.value?.copy(christian = true)"))
        assertTrue(start.contains("dropQueuedProvenSecular(generation)"))
        assertTrue(start.contains("st.chipSteered || activeMoodParams != null || requested != null"))
        val study = body(gate, "internal fun MusicService.startSeedArtistStudy(")
        assertTrue(study.indexOf("startFaithFromSeed(") > study.indexOf("studySeedArtist(seed.name"))
    }

    @Test
    fun `every lane filter reads the faith of all the sources, not iTunes alone`() {
        assertTrue(service.contains("anchorLanePartition(tail, tappedAnchor, laneGenresOf(genres, tail, tappedAnchor), \"playQueue\")"))
        assertTrue(source("RadioContinuationEngine.kt").contains("laneGenresOf(genres, items, radioAnchorMetadata), \"appendSeed\")"))
        assertTrue(service.contains("ArtistFaith.laneGenres(known, faith, tags, next.mapNotNull { it.metadata?.artists?.firstOrNull()?.name }, curArtists.firstOrNull())"))
    }

    @Test
    fun `the queue's own copy names the singer a search result came without`() {
        val load = service.substringAfter("val initialLoadJob = scope.launch(SilentHandler) {").substringBefore("initialLoadJob.invokeOnCompletion")
        assertTrue(load.indexOf("ArtistCreditRepair.credited(tapped,") in 0 until load.indexOf("startSeedArtistStudy("))
    }
}
