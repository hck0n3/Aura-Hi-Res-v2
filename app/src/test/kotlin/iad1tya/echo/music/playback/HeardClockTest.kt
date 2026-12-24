package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry rows 2250-2253 and 2255 (registro of 2026-12-24, 2.0.79): a pause counted as listening, a like followed by «Siguiente» was
 * learned as a rejection, opening the app counted as a skip, «Anterior» was undone by the non-music rule, and cancelled work and a
 * repeated sync line filled the shared log.
 */
class HeardClockTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    private val service = main("playback/MusicService.kt")
    private val learn = main("playback/ListenLearning.kt")
    private val transition = service.substringAfter("override fun onMediaItemTransition(").substringBefore("qualityPinnedMediaId?.let { pinned ->")

    @Test
    fun `a pause is not listening`() {
        val clock = HeardClock()
        val start = clock.read(1_000L, playing = true)
        clock.read(4_000L, playing = false) // paused after 3 s
        clock.read(484_000L, playing = true) // 8 minutes later
        assertEquals("3 s before the pause and 1 s after it", 4_000L, clock.read(485_000L, playing = true) - start)
    }

    @Test
    fun `a song that never played was heard for nothing, and reading twice adds nothing`() {
        val clock = HeardClock()
        assertEquals(0L, clock.read(1_000L, playing = false))
        assertEquals(0L, clock.read(90_000L, playing = true))
        assertEquals(5_000L, clock.read(95_000L, playing = true))
        assertEquals(5_000L, clock.read(95_000L, playing = true))
        assertEquals("a clock that goes back adds nothing", 5_000L, clock.read(94_000L, playing = false))
    }

    @Test
    fun `every learner of a skip reads the music heard, not the wall clock`() {
        assertTrue(learn.contains("val heardMs = heardSoFar - s.startedHeardMs"))
        assertFalse(learn.contains("now - s.startedAt"))
        val gate = main("playback/ExactStyleGate.kt").substringAfter("internal fun MusicService.exactStyleOnTransition(").substringBefore("\n}\n")
        assertTrue(gate.contains("val now = heardSoFarMs()"))
        assertFalse(gate.contains("elapsedRealtime"))
        assertTrue(service.contains("heardMs = heardSoFarMs() - listenLearning.startedHeardMs,"))
        assertTrue(
            "what sounds on a Cast device counts",
            main("playback/HeardClock.kt").contains("player.isPlaying || onCast") &&
                service.contains("playing.collect { heardSoFarMs() }") && service.contains("casting.collect { heardSoFarMs() }"),
        )
        assertTrue(
            "a pause and a play move the clock",
            service.substringAfter("override fun onIsPlayingChanged(isPlaying: Boolean) {\n").trimStart().startsWith("heardSoFarMs()"),
        )
    }

    @Test
    fun `a song just liked or never heard teaches no skip`() {
        val rule = learn.substringAfter("fun MusicService.skipIsNoJudgement(").substringBefore("\n}\n")
        assertTrue(rule.contains("s.current?.id != endedId) return false"))
        assertTrue(rule.contains("return s.favouredId == endedId || (!player.playWhenReady && heardSoFarMs() - s.startedHeardMs <= 0L)"))
        assertTrue(learn.contains("if (mediaId != null && s.current?.id == mediaId) s.favouredId = if (liked) mediaId else null"))
        assertTrue("kept only while a change can be undone", learn.contains("if (s.favouredId != ended?.id && s.favouredId != newId) s.favouredId = null"))
        assertTrue(service.contains("before.second && listenLearning.favouredId == id) listenLearning.favouredId = null"))

        val at = transition.indexOf("reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && skipIsNoJudgement(previousMediaId)")
        assertTrue(at in transition.indexOf("val learnReason") until transition.indexOf("exactStyleOnTransition("))
        val quick = service.substringAfter("private fun recordQuickSkip(").substringBefore("historyPaused =")
        assertTrue(quick.contains("skipIsNoJudgement(old.mediaId)"))
    }

    @Test
    fun `the non-music rule never undoes a song the user asked for`() {
        assertTrue(transition.contains("val askedForByUser = reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && !movedOnFrom(previousMediaId) &&"))
        assertTrue("the app's own jumps are not his", transition.contains("consecutivePlaybackErr == 0 && previousMediaId?.let { it in notRecommendedSkipped } != true"))
        val rule = transition.substringAfter("val askedForByUser").substringBefore("NO_MUSIC skip automatic-radio")
        assertTrue(rule.contains("autoRadio &&\n                !askedForByUser &&"))
        assertTrue("the skip-storm guard stays", rule.contains("consecutiveNoMusicSkips < MAX_CONSECUTIVE_NO_MUSIC_SKIPS"))
        val moved = service.substringAfter("private fun movedOnFrom(endedId: String?): Boolean {").substringBefore("\n    }\n")
        assertTrue(moved.contains("val before = player.previousMediaItemIndex"))
    }

    @Test
    fun `cancelled work and an unchanged hold are not repeated in the shared log`() {
        val sync = main("utils/SyncUtils.kt")
        assertTrue(sync.split("if (e !is CancellationException) Timber.e(e, ").size - 1 == 7)
        assertFalse(Regex("""(?m)^\s*Timber\.e\(e, "(\w+: )?Failed to fetch (?!artist image)""").containsMatchIn(sync))
        val worker = main("reco/AutoRecoPlaylistWorker.kt").substringAfter("override suspend fun doWork()").substringBefore("private suspend fun refresh(")
        assertTrue(worker.indexOf("catch (e: kotlinx.coroutines.CancellationException)") in 0 until worker.indexOf("catch (e: Exception)"))
        val engine = main("devicesync/DeviceSyncEngine.kt")
        assertTrue(engine.contains("if (holding && !heldBackLogged) Timber.tag(TAG).i(\"DEVICE_SYNC remote control held back"))
        assertTrue(engine.contains("heldBackLogged = holding"))
    }
}
