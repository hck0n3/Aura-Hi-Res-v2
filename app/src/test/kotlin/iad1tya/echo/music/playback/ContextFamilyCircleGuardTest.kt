package iad1tya.echo.music.playback

import java.io.File
import iad1tya.echo.music.reco.ContextLane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-21 (registro31: a Christian reggaetón album by an artist iTunes files only as «Cristiana» drifted to tropical, then to
 * Kike Pavón; chose «Preguntar el estilo y no adivinar»). Read in the code (no Android here):
 *  - the batch's family vote counts only the songs of the context's own artists and of the artists stored as related to them;
 *  - a list whose songs say no style asks MusicBrainz about its most frequent artists, within the per-queue budget.
 */
class ContextFamilyCircleGuardTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private val gate = File(root, "app/src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText()

    @Test
    fun `only the context's circle votes the family`() {
        assertTrue(gate.contains("val contextCircle: Set<String> = ownArtists + runCatching {"))
        assertTrue(gate.contains("iad1tya.echo.music.reco.DeezerRelated.relatedOf(service, names) + iad1tya.echo.music.reco.ListenBrainzSimilar.relatedOf(service, names)"))
        val fn = gate.substringAfter("fun consensusFamilies(batch: List<MediaItem>): Set<String> {").substringBefore("    val inferredFamilies")
        assertTrue(fn.contains("return ContextLane.circleFamilies(songs, contextCircle, CONSENSUS_WINDOW, CONSENSUS_MIN_KNOWN, CONSENSUS_SHARE)"))
        // Row 580 stays: the first family decided is kept for the whole queue.
        assertTrue(gate.contains("iad1tya.echo.music.reco.ContextLane.lockedConsensus(st.lockedFamilies, consensusFamilies(items))"))
    }

    @Test
    fun `a list with no style asks about its artists within the budget`() {
        val block = gate.substringAfter("if (queueExternalSourcesHint && !dataSaver && !styleFree && requested == null && sessionTarget.isNullOrEmpty() && collection) {")
            .substringBefore("    val faithRoom = minOf(")
        assertTrue(block.contains("seedArtists.none {"))
        assertTrue(block.contains("val room = (STYLE_LOOKUPS_PER_QUEUE / 2 - st.styleLookupsAsked.size).coerceAtMost(iad1tya.echo.music.reco.SessionStyle.STYLE_LOOKUPS_PER_BATCH)"))
        assertTrue(block.contains("iad1tya.echo.music.reco.SessionStyle.styleLookups(unanswered, st.styleLookupsAsked, room)"))
        assertTrue(block.contains("ensureStyles(service, ask) { queueGeneration == generation }"))
        assertTrue(block.contains("Timber.tag(TAG).i(\"STYLE_GATE %s: list style asked for artists=%d\", site, ask.size)"))
    }

    @Test
    fun `the listener's general taste no longer picks the family`() {
        val circle = setOf("manny montes", "redimi2")
        // registro31: most of the batch is tropical, by artists outside the album's circle; the circle's songs say no family.
        val batch = List(8) { listOf("Cumbia Band $it") to "tropical" } +
            listOf(listOf("Manny Montes") to null, listOf("Redimi2", "Otro") to null)
        assertTrue(ContextLane.circleFamilies(batch, circle, 15, 4, 0.6).isEmpty())
        // The circle's own songs, once known, decide as before (row 527).
        val known = List(4) { listOf(" Manny Montes ") to "urbano" } + List(8) { listOf("Cumbia Band $it") to "tropical" }
        assertEquals(setOf("urbano"), ContextLane.circleFamilies(known, circle, 15, 4, 0.6))
        // Only the first [window] songs of the circle count.
        val late = List(2) { listOf("Redimi2") to "urbano" } + List(4) { listOf("Redimi2") to "tropical" }
        assertTrue(ContextLane.circleFamilies(late, circle, 3, 4, 0.6).isEmpty())
    }
}
