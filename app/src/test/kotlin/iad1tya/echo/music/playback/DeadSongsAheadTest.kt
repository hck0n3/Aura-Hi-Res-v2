package iad1tya.echo.music.playback

import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import com.music.innertube.pages.readBlockedInQueue
import iad1tya.echo.music.models.MediaMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 2210. Owner 2026-12-23: «hay cosas que no me está reproduciendo… la canción la volví a poner y se la salta. Necesito que ahora
 * pueda reproducir todo». A blocked song never stays in the queue waiting to be skipped, and a failure that says nothing about the
 * song is tried again.
 */
class DeadSongsAheadTest {
    private fun twin(id: String) = MediaMetadata(id = id, title = "t", artists = listOf(MediaMetadata.Artist(null, "A")), duration = 200)

    private fun plan(d: DeadSongsAhead, ids: List<String>, current: Int, byHand: Set<String>, epoch: Long = 0L) =
        d.plan(ids, current, (current + 1 until ids.size).toSet(), byHand, epoch)

    private val queue = listOf("s0", "s1", "s2", "s3", "s4", "s5", "s6", "s7")

    @Test
    fun `the next songs are asked about once, in one go`() {
        val d = DeadSongsAhead()
        assertEquals(queue, d.toAsk(queue, 1L) { false })
        assertEquals("no answer yet: asked again", queue, d.toAsk(queue, 1L) { false })
        d.answered(queue, emptySet())
        assertTrue(d.toAsk(queue, 1L) { false }.isEmpty())
        // A song further on than the near ones waits for company.
        val longer = queue + "s8"
        assertTrue(d.toAsk(longer, 1L) { false }.isEmpty())
        assertEquals(listOf("s8"), d.toAsk(longer.drop(5), 1L) { false })
    }

    @Test
    fun `what plays without YouTube is never asked about, and a request stays small`() {
        val d = DeadSongsAhead()
        assertEquals(queue - "s1", d.toAsk(queue, 1L) { it == "s1" })
        assertEquals(DeadSongsAhead.WINDOW, d.toAsk((0 until 100).map { "x$it" }, 1L) { false }.size)
    }

    @Test
    fun `YouTube alone never condemns a song`() {
        val d = DeadSongsAhead()
        assertEquals(listOf("s2"), d.answered(queue, setOf("s2")))
        assertTrue("blocked, not yet judged by Aura's own resolver", plan(d, queue, 0, emptySet()).isEmpty)
        d.unanswered(listOf("s2"))
        assertEquals(listOf("s2"), d.toAsk(queue, 0L) { false })
        d.unanswered(listOf("s2"))
        assertTrue("no answer twice: no more until the network changes", d.toAsk(queue, 0L) { false }.isEmpty())
    }

    @Test
    fun `a dead song plays from its other link, or leaves the queue`() {
        val d = DeadSongsAhead()
        d.judged("s2", twin("T2"))
        d.judged("s5", null)
        val edit = plan(d, queue, 0, emptySet())
        assertEquals(mapOf(2 to twin("T2")), edit.replace)
        assertEquals(listOf(5), edit.drop)
        assertEquals("its other link is still to play", listOf(2, 5), plan(d, queue + "T2", 0, emptySet()).drop)
        val played = listOf("T2", "s1", "s2")
        assertEquals("its other link already played", setOf(2), plan(d, played, 1, emptySet()).replace.keys)
        assertEquals("he asked for it by hand", setOf(2), plan(d, queue + "T2", 0, setOf("s2")).replace.keys)
    }

    @Test
    fun `the playing song is never touched, nor one he queued by hand that has no other link`() {
        val d = DeadSongsAhead()
        d.judged("s2", null)
        d.judged("s3", null)
        d.judged("s4", twin("T4"))
        val edit = plan(d, queue, 2, setOf("s3", "s4"))
        assertTrue(edit.drop.isEmpty())
        assertEquals(setOf(4), edit.replace.keys)
    }

    @Test
    fun `a song skipped with its reason leaves the queue once YouTube confirms it, so going back does not fall on it`() {
        val d = DeadSongsAhead()
        d.answered(queue, emptySet())
        d.failedForContent("s3")
        d.skippedWithNotice("s3")
        assertEquals("asked again although it was known", listOf("s3"), d.toAsk(queue.drop(5), 0L) { false })
        assertTrue("already failed in Aura: no second opinion", d.answered(listOf("s3"), setOf("s3")).isEmpty())
        assertEquals(listOf(3), plan(d, queue, 4, emptySet()).drop)
        assertTrue("he queued it by hand again: he is told again", plan(d, queue, 4, setOf("s3")).isEmpty)
        assertTrue(plan(d, queue, 3, emptySet()).isEmpty)
    }

    @Test
    fun `a skipped song YouTube does not call blocked stays`() {
        val d = DeadSongsAhead()
        d.failedForContent("s3")
        d.skippedWithNotice("s3")
        d.answered(queue, emptySet())
        assertTrue(plan(d, queue, 4, emptySet()).isEmpty)
        assertTrue(d.toAsk(queue, 0L) { false }.isEmpty())
    }

    @Test
    fun `a failure that was not for its content never takes a song out`() {
        val d = DeadSongsAhead()
        d.answered(queue, emptySet())
        d.skippedWithNotice("s3")
        assertFalse(d.needsAsking(queue, 0L))
    }

    @Test
    fun `a song that failed when reached but has another link is swapped, not dropped`() {
        val d = DeadSongsAhead()
        d.failedForContent("s3")
        d.skippedWithNotice("s3")
        d.answered(queue, setOf("s3"))
        d.judged("s3", twin("T3"))
        val edit = plan(d, queue, 0, emptySet())
        assertEquals(setOf(3), edit.replace.keys)
        assertTrue(edit.drop.isEmpty())
    }

    @Test
    fun `blocked songs left for the next pass are still judged, though they are all it asks about`() {
        val d = DeadSongsAhead()
        assertEquals(listOf("s1", "s2", "s3"), d.answered(queue, setOf("s1", "s2", "s3")))
        d.judged("s1", null)
        d.later("s2")
        d.later("s3")
        assertEquals(listOf("s2", "s3"), d.toAsk(queue, 0L) { false })
        assertEquals(listOf("s2", "s3"), d.answered(listOf("s2", "s3"), setOf("s2", "s3")))
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "innertube/src/main/kotlin").isDirectory }
        val youTube = File(root, "innertube/src/main/kotlin/com/music/innertube/YouTube.kt").readText()
        assertTrue("a few songs all blocked is an answer", youTube.contains("check(ids.size < ALL_BLOCKED_DOUBTFUL || it.size < ids.size)"))
    }

    @Test
    fun `after a passing failure the song he chose is not swapped again`() {
        val d = DeadSongsAhead()
        d.rescued("s2", twin("T2"))
        assertTrue(plan(d, queue, 0, emptySet()).isEmpty)
        d.failedForContent("s2")
        d.rescued("s2", twin("T2"))
        assertEquals(setOf(2), plan(d, queue, 0, emptySet()).replace.keys)
    }

    @Test
    fun `when the other link dies too, another one is looked for`() {
        val d = DeadSongsAhead()
        d.answered(queue, setOf("s2"))
        d.judged("s2", twin("T2"))
        d.twinDied("T2")
        assertTrue(plan(d, queue, 0, emptySet()).isEmpty)
        assertEquals(listOf("s2"), d.toAsk(queue, 0L) { false })
    }

    @Test
    fun `another network may be another country - everything is asked again`() {
        val d = DeadSongsAhead()
        d.toAsk(queue, 1L) { false }
        d.answered(queue, setOf("s2"))
        d.judged("s2", null)
        assertEquals(listOf(2), plan(d, queue, 0, emptySet(), epoch = 1L).drop)
        assertTrue("before anything is asked on the new one", plan(d, queue, 0, emptySet(), epoch = 2L).isEmpty)
        assertEquals(queue, d.toAsk(queue, 2L) { false })
    }

    @Test
    fun `a confirmed block hides the song at once, and playing it brings it back`() {
        val registry = iad1tya.echo.music.utils.UnavailableRegistry { 1_000L }
        assertTrue(registry.confirmFailure("s2"))
        assertTrue(registry.isUnavailable("s2"))
        assertTrue(registry.recordSuccess("s2"))
        assertFalse(registry.isUnavailable("s2"))
    }

    /** The masked answer YouTube gave on 2026-12-23 for a song of his queue. */
    @Test
    fun `YouTube's own mark is read`() {
        val answer = """{"queueDatas":[{"content":{"playlistPanelVideoRenderer":{"unplayableText":{"runs":[{"text":"[Vídeo bloqueado en el país]"}]},""" +
            """"videoId":"365IDM4yiq4"}}},{"content":{"playlistPanelVideoRenderer":{"videoId":"dQw4w9WgXcQ"}}},{"content":{}}]}"""
        assertEquals(setOf("365IDM4yiq4"), readBlockedInQueue(answer))
        assertNull("no answer about the songs is not «all fine»", readBlockedInQueue("{}"))
    }

    private fun song(id: String, title: String, artist: String, seconds: Int?) =
        SongItem(id = id, title = title, artists = listOf(Artist(name = artist, id = null)), duration = seconds, thumbnail = "")

    /** His song, and the artist's own upload of it that the first rule does not recognise. */
    @Test
    fun `the artist's own upload with a tail in its title is the same song`() {
        val wanted = SameSongTwin.Wanted("365IDM4yiq4", "Cuando DIOS me hablo en el campo", "Alientto Musical", 165)
        val title = "🌾🔥 CUANDO DIOS ME HABLÓ EN EL CAMPO | Testimonio Musical Norteño Cristiano"
        val upload = song("ayGI1mszhoA", title, "Alientto musical", 164)
        assertNull(SameSongTwin.pick(wanted, listOf(upload)))
        assertEquals("the item as it came", upload, SameSongTwin.pickUpload(wanted, listOf(upload)))

        fun rejected(c: SongItem) = assertNull(c.title, SameSongTwin.pickUpload(wanted, listOf(c)))
        rejected(song("a", title, "Otro cantante", 164))
        rejected(song("b", title, "Alientto musical", 300))
        rejected(song("c", title, "Alientto musical", null))
        rejected(song("d", "Cuando Dios me habló en el campo | En vivo", "Alientto musical", 164))
        rejected(song("e", "Cuando Dios me habló en el campo | Karaoke", "Alientto musical", 164))
        rejected(song("f", "Otra canción | Cuando Dios me habló en el campo", "Alientto musical", 164))
        assertNull(SameSongTwin.pickUpload(wanted, listOf(upload), exclude = setOf("ayGI1mszhoA")))
    }

    // --- SecondLook ---

    @Test
    fun `a failure without a verdict is tried again, at most twice, and never in a loop`() {
        val s = SecondLook()
        assertEquals(0L, s.take("a", 1_000L))
        assertEquals(SecondLook.WAIT_MS, s.take("a", 2_000L))
        assertNull(s.take("a", 3_000L))
        assertNull("also when it sounded in between", s.take("a", 9 * 60_000L))
        assertEquals("another song has its own", 0L, s.take("b", 3_000L))
        assertEquals("later it may have changed", 0L, s.take("a", 1_000L + SecondLook.WINDOW_MS))
    }

    @Test
    fun `after a slow failure there is no second wait`() {
        val s = SecondLook()
        assertEquals(0L, s.take("a", 0L))
        assertNull(s.take("a", SecondLook.QUICK_MS))
    }

    @Test
    fun `a song given up on that he starts again begins from zero`() {
        val s = SecondLook()
        s.take("a", 0L)
        s.take("a", 1L)
        assertFalse("Aura had not given it up", s.startedByHim("a"))
        assertNull(s.take("a", 2L))
        s.gaveUp("a")
        assertTrue(s.startedByHim("a"))
        assertEquals(0L, s.take("a", 3L))
        assertFalse(s.startedByHim("a"))
    }

    // --- wiring ---

    private fun main(path: String): String {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/kotlin").isDirectory }
        return File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
    }

    private val service by lazy { main("playback/MusicService.kt") }
    private val recovery by lazy { main("playback/PlaybackErrorRecovery.kt") }

    @Test
    fun `the queue ahead is mended with the preload's own triggers, only in his own queue and with the network`() {
        val preload = service.substringAfter("private fun preloadUpcomingItems() {").substringBefore("preloadJob?.cancel()")
        assertTrue(preload.contains("healQueueAhead()"))
        val heal = service.substringAfter("private fun healQueueAhead() {").substringBefore("\n    }\n")
        assertTrue(heal.contains("if (!offlineQueueEditable() || offlineQueueModeNow()) return@launch"))
        assertFalse("no timer", heal.contains("delay("))
        val apply = service.substringAfter("private fun applyDeadAhead() {").substringBefore("\n    }\n")
        assertTrue(apply.contains("if (isCrossfading || !offlineQueueEditable() || offlineQueueModeNow()) return"))
        assertTrue(apply.contains("handQueue.queued(queueGeneration)"))
        assertTrue(apply.contains("if (secondaryPlayer != null && !nextChanges) return"))
        assertTrue("the shuffle order is kept", apply.contains("setShuffleOrderAsItWas(orderBefore.toIntArray())") && apply.contains("keepShuffleOrderAfterDrops(orderBefore, target)"))
    }

    @Test
    fun `a song ahead is judged by Aura's own resolver, without touching what the player learnt`() {
        val judge = main("playback/DeadSongsAhead.kt")
        assertTrue(judge.contains("withContext(YTPlayerUtils.BackgroundResolve())"))
        assertTrue(judge.contains("if (!verdict.contentLevel) return null"))
        assertTrue("an age gate is not a dead song", judge.contains("return !isAgeGateReason(verdict.reason)"))
        assertTrue("not in his search history", judge.contains("searchSameSongTwin(wanted, anonymous = true)"))
        assertTrue(judge.contains("identityRejections.isIdentityShaped) return"))
        assertTrue("an exported or downloaded song plays anyway", service.contains("judgeSongsAhead(upcomingInPlayOrder(DeadSongsAhead.WINDOW), saving, ::offlinePlayableMemo, ::applyDeadAhead)"))
        assertTrue("a cut search does not take the song out", recovery.contains("giveUpUnresolvableSong(mediaId, reason, searched = !search.failed)"))
    }

    @Test
    fun `a failure without a verdict looks again before the song is skipped`() {
        val noStream = service.substringAfter("PlaybackErrorClassifier.isNoStreamError(error) && isNetworkConnected.value &&").substringBefore("PlaybackErrorClassifier.isAudioRendererError(error) -> {")
        val again = noStream.indexOf("lookAgain(mediaId)")
        assertTrue(again > 0 && again < noStream.indexOf("handleUnresolvableSong("))
        assertTrue(noStream.contains("if (!PlaybackErrorClassifier.isContentLevelNoStream(error) &&"))
        assertTrue("known refusals ask nothing (row 1490)", noStream.contains("ClientRefusals.allAudioClientsRefused(mediaId)"))
        assertEquals("the retry limits too", 3, Regex("""logErrorBranch\("second_look", mediaId, error\)""").findAll(service).count())
        val look = recovery.substringAfter("internal fun MusicService.lookAgain(").substringBefore("\n}\n")
        assertTrue(look.contains("!isNetworkConnected.value) return false"))
        assertTrue(look.contains("if (player.currentMediaItem?.mediaId != mediaId) return@launch"))
    }

    @Test
    fun `starting again a song Aura gave up on asks every source, unless the start is the error skip's own`() {
        assertTrue(recovery.substringAfter("internal fun MusicService.markSongAsFailed(").substringBefore("\n}\n").contains("secondLook.gaveUp(mediaId)"))
        val transition = service.substringAfter("override fun onMediaItemTransition(").substringBefore("// Row 1675")
        assertTrue(transition.contains("val movedByError = errorSkipTargetId == mediaItem.mediaId"))
        assertTrue(transition.contains("secondLook.startedByHim(mediaItem.mediaId)"))
        assertTrue(transition.contains("YTPlayerUtils.forgetRefusalsOf(mediaItem.mediaId)"))
        val skip = service.substringAfter("internal fun skipOnError(").substringBefore("\n    }\n")
        assertTrue(skip.indexOf("errorSkipTargetId = ") in 1 until skip.indexOf("player.seekTo(nextWindowIndex"))
        assertTrue("a search the network cut is not «there is none»", recovery.contains("if (twin == null && search.failed) sameSongTwinTried.remove(mediaId)"))
    }
}
