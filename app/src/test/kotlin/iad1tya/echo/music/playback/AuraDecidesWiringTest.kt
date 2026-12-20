package iad1tya.echo.music.playback

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Owner 2026-12-20 («Aura decide sobre todo»): in the infinite queue's own batches YouTube only proposes; Aura's terms order them,
 * YouTube's rank only breaks ties, Aura's own proposals get a vote, and what Aura sank is dropped while two others are left.
 */
class AuraDecidesWiringTest {
    private val service = File("src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
    private val ordered = service.substringAfter("internal suspend fun List<MediaItem>.orderedByTaste(").substringBefore("private suspend fun hourArtistsNow()")

    @Test
    fun youtubeRankIsOnlyATieBreak() {
        assertTrue(TailRerank.YT_RANK_WEIGHT * 25 < TailRerank.PULL_CAP)
        assertTrue(ordered.contains("val auraDecides = strictNoRepeat && !keepOrder && !usePattern"))
        assertTrue(ordered.contains("auraShift[mi.mediaId] = -index * (1.0 - TailRerank.YT_RANK_WEIGHT) - (if (auraOwn) TailRerank.CO_REL_WEIGHT else 0.0)"))
        assertTrue(ordered.contains(".map { t -> auraShift[t.first.mediaId]?.let { Triple(t.first, t.second + it, t.third) } ?: t }"))
    }

    @Test
    fun auraOwnVoteNeverForAHeldBackSong() {
        assertTrue(ordered.contains("val auraOwn = m != null && !offGenre && !offFaith && soft <= 0.0 && AuraOwnState.wasProposed(mi.mediaId)"))
    }

    @Test
    fun sunkSongsDroppedOnlyWhileTwoOthersAreLeft() {
        assertTrue(ordered.contains("if (kept.size >= 2) kept else fits"))
    }
}
