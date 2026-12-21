package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-20 (registro29, «Reintentar si falla»): a failed related-artists lookup is asked again after a few minutes. */
class FailedRecentlyTest {
    @Test
    fun failedKeyIsRetriedAfterItsWait() {
        var now = 1_000L
        val failed = FailedRecently(retryMs = 300_000L) { now }
        failed.add("a")
        assertTrue("a" in failed)
        now += 299_999L
        assertTrue("a" in failed)
        now += 1L
        assertFalse("a" in failed)
        assertFalse("b" in failed)
    }

    @Test
    fun statusCountsEachSeedOnce() {
        val failed = FailedRecently(retryMs = 300_000L) { 0L }
        failed.add("f")
        val stored = mapOf("a" to "x\ny", "e" to "")
        val st = RelatedLookupStatus.of(listOf("a", "a", "e", "f", "q", "u"), { stored[it] }, failed, setOf("q"))
        assertEquals(RelatedLookupStatus(answered = 1, empty = 1, failed = 1, asking = 1, unasked = 1), st)
        assertEquals("1/1/1/1/1", st.toString())
    }

    @Test
    fun relatedSourcesRetryInsteadOfWaitingForTheNextSession() {
        listOf("DeezerRelated.kt", "ListenBrainzSimilar.kt").forEach { name ->
            val src = java.io.File("src/main/kotlin/com/music/echo/reco/$name").readText()
            assertTrue(name, src.contains("private val failedThisSession = FailedRecently(FailedRecently.RELATED_RETRY_MS)"))
        }
        val own = java.io.File("src/main/kotlin/com/music/echo/playback/AuraOwnCandidates.kt").readText()
        assertTrue(own.contains("\"AURA_RELATED seeds=%d anchored=%b network=%b waited=%b timedOut=%b related=%d dz=%s lb=%s\""))
    }
}
