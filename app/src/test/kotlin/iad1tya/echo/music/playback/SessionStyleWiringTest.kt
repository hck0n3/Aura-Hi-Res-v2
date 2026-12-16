package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1410 (owner 2026-12-16: «escuchando merengue se me desvía por ratos a salsa, bachata y cumbia… en general para todos los que
 * detecte»): the wiring of [iad1tya.echo.music.reco.SessionStyle] into the smart queue, read in the code (no Android here).
 */
class SessionStyleWiringTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the gate follows the session's clusters and keeps the locked styles otherwise`() {
        val gate = main("playback/ExactStyleGate.kt")
        // Row 599 stays: the first styles known lock the queue.
        assertTrue(gate.contains("st.writeFor(generation) { if (stable != null && st.lockedStyles == null) st.lockedStyles = stable }"))
        // The user's kept songs add clusters, never under a request, an override, a chip or a mood.
        assertTrue(gate.contains("val joinedStyles = if (requested != null || st.override != null || styleFree) {"))
        assertTrue(gate.contains("iad1tya.echo.music.reco.SessionStyle.joined(sessionPlays, stable)"))
        assertTrue(gate.contains("?: (if (sessionStyles != null) detected.copy(styles = sessionStyles) else detected).copy(excluded = requestTarget?.excluded.orEmpty())"))
        assertTrue(gate.contains("Timber.tag(TAG).i(\"STYLE_GATE session follows the listener: styles=%s\""))
    }

    @Test
    fun `the transition hook records kept and skipped songs outside the context, bounded and cleared per queue`() {
        val gate = main("playback/ExactStyleGate.kt")
        val hook = gate.substringAfter("internal fun MusicService.exactStyleOnTransition(")
        val record = hook.indexOf("st.recentPlays.add(previous to (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO))")
        assertTrue(record > 0)
        assertTrue("before the early return for songs the gate did not add", record < hook.indexOf("previous.id !in st.gatedIds"))
        assertTrue(hook.contains("radioSeedPool.none { it.id == previous.id }"))
        assertTrue(hook.contains("while (st.recentPlays.size > iad1tya.echo.music.reco.SessionStyle.RECENT_PLAYS) st.recentPlays.poll()"))
        val reset = gate.substringAfter("fun resetForNewQueue() {").substringBefore("\n    }\n")
        assertTrue(reset.contains("recentPlays.clear()"))
        assertTrue(reset.contains("keptSeeds = emptyList()"))
        assertTrue(reset.contains("styleLookupsAsked.clear()"))
    }

    @Test
    fun `unknown sub-genres are looked up bounded, in the background, and proven off-style queued songs leave`() {
        val gate = main("playback/ExactStyleGate.kt")
        assertTrue(gate.contains("if (queueExternalSourcesHint && !dataSaver && !styleFree && requested == null && !sessionTarget.isNullOrEmpty()) {"))
        assertTrue(gate.contains("iad1tya.echo.music.reco.SessionStyle.styleLookups(unknownArtists, st.styleLookupsAsked, room)"))
        assertTrue(gate.contains("scope.launch(Dispatchers.IO + SilentHandler) {\n                val learned = runCatching { iad1tya.echo.music.reco.ListenBrainzSimilar.ensureStyles(service, ask) }"))
        val drop = gate.substringAfter("private suspend fun MusicService.dropQueuedOffStyle(").substringBefore("\n}\n")
        // Only songs the gate added, never the next one (preload / crossfade), only for this queue, counts in the log.
        assertTrue(drop.contains("filter { it.mediaId in st.gatedIds }"))
        assertTrue(drop.contains("player.currentMediaItemIndex + 2 until player.mediaItemCount"))
        assertTrue(drop.contains("downTo player.currentMediaItemIndex + 2"))
        assertTrue(drop.contains("if (queueGeneration != generation) return@withContext"))
        assertTrue(drop.contains("\"STYLE_GATE off-style queued songs left the queue: removed=%d of %d\""))
        assertFalse(drop.contains("YouTube."))
        val lb = main("reco/ListenBrainzSimilar.kt").substringAfter("suspend fun ensureStyles(").substringBefore("\n    }\n\n")
        assertTrue(lb.contains(".take(MAX_BATCH)"))
        assertTrue(lb.contains("if (pending.isEmpty() || !GenreCache.mayUseNetwork(context)) return@withContext 0"))
        assertFalse(lb.contains("Timber"))
    }

    @Test
    fun `re-seeds grow from kept songs that fit the session, not from the filler playing now`() {
        val gate = main("playback/ExactStyleGate.kt")
        assertTrue(gate.contains("val seeds = iad1tya.echo.music.reco.SessionStyle.keptSeeds("))
        assertTrue(gate.contains("st.writeFor(generation) { st.keptSeeds = seeds }"))
        val engine = main("playback/RadioContinuationEngine.kt")
        assertTrue(engine.contains("current = if (inCollection()) seedVideoId else iad1tya.echo.music.reco.SessionStyle.driftProofSeed("))
        assertTrue(engine.contains("if (inCollection() || seed in exactStyle.keptSeeds) contextSeedHistory.add(seed)"))
        assertTrue(engine.contains("val radioSeed = iad1tya.echo.music.reco.SessionStyle.driftProofSeed(seedVideoId, exactStyle.keptSeeds, emptySet())"))
    }

    @Test
    fun `the queue's RELACIONADOS reads the same stored knowledge as Mejorar lista and the smart mix`() {
        val service = main("playback/MusicService.kt")
        val fit = service.substringAfter("private suspend fun fitAutomix(items: List<MediaItem>): List<MediaItem> {").substringBefore("\n    }\n")
        assertTrue(fit.contains("val knowledge = iad1tya.echo.music.reco.SuggestionFit.storedKnowledge(this)"))
        assertTrue(fit.contains("SuggestionFit.profileOf(seed, genres, knowledge = knowledge)"))
        assertTrue(fit.contains("SuggestionFit.profileOf(queued, genres, knowledge = knowledge)"))
    }
}
