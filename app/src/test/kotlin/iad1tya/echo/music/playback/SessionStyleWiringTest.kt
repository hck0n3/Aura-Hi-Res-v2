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
        val record = hook.indexOf("st.recentPlays.add(Triple(previous, reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO, chosen))")
        assertTrue(record > 0)
        // Row 1414: a song the infinite queue or the gate added is never the user's choice.
        assertTrue(hook.contains("val chosen = previous.id !in queueAddedIds && previous.id !in st.gatedIds"))
        assertTrue(gate.contains("iad1tya.echo.music.reco.SessionStyle.Play(m.id, ArtistStyleMemory.key(t.primary), style, familyFor(t, style), kept, chosen)"))
        assertTrue("before the early return for songs the gate did not add", record < hook.indexOf("if (previous == null || previous.id == newItem?.mediaId || previous.id !in st.gatedIds) return"))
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
        assertTrue(gate.contains("iad1tya.echo.music.reco.ListenBrainzSimilar.ensureStyles(service, ask) { queueGeneration == generation }"))
        // Row 1418: the seed's own lookup stops too once its queue is gone; answered artists take no slot of the budget.
        assertTrue(gate.contains("iad1tya.echo.music.reco.ListenBrainzSimilar.ensureStyles(this@startSeedArtistStudy, listOf(seed.name)) {\n                                    queueGeneration == generation"))
        assertTrue(gate.contains("iad1tya.echo.music.reco.ListenBrainzSimilar.unansweredStyles(\n                service,"))
        val drop = gate.substringAfter("private suspend fun MusicService.dropQueuedOffStyle(").substringBefore("\n}\n")
        // Only songs the gate added, never the next one (preload / crossfade), only for this queue, counts in the log.
        assertTrue(drop.contains("filter { it.mediaId in st.gatedIds }"))
        assertTrue(drop.contains("player.currentMediaItemIndex + 2 until player.mediaItemCount"))
        assertTrue(drop.contains("downTo player.currentMediaItemIndex + 2"))
        // Row 1416: in shuffle the next song is the player's next index, spared too; the session's styles are read when the answer lands.
        assertTrue(drop.contains("(player.currentMediaItemIndex + 2 until player.mediaItemCount).filter { it != next }"))
        assertTrue(drop.contains("if (i != next && player.getMediaItemAt(i).mediaId in drop) {"))
        assertTrue(drop.contains("val next = player.nextMediaItemIndex"))
        assertTrue(drop.contains("val styles = st.lockedStyles?.takeIf { it.isNotEmpty() }?.let {"))
        assertTrue(drop.contains("StyleContinuity.applyOverride(StyleContinuity.Target(it, null, false), st.override).styles"))
        assertTrue(gate.contains("if (learned > 0) dropQueuedOffStyle(generation, ownArtists)"))
        assertTrue(drop.contains("if (queueGeneration != generation) return@withContext"))
        assertTrue(drop.contains("\"STYLE_GATE off-style queued songs left the queue: removed=%d of %d\""))
        assertFalse(drop.contains("YouTube."))
        val lb = main("reco/ListenBrainzSimilar.kt").substringAfter("suspend fun ensureStyles(").substringBefore("\n    }\n\n")
        assertTrue(lb.contains(".take(MAX_BATCH)"))
        assertTrue(lb.contains("if (pending.isEmpty() || !GenreCache.mayUseNetwork(context)) return@withContext 0"))
        assertFalse(lb.contains("Timber"))
        assertTrue(lb.contains("if (!stillWanted()) return@withContext learned"))
        assertTrue(lb.contains("} catch (e: CancellationException) {\n                    throw e"))
        assertFalse(lb.contains("runCatching { searchBody(name) }"))
    }

    @Test
    fun `re-seeds grow from kept songs that fit the session, not from the filler playing now`() {
        val gate = main("playback/ExactStyleGate.kt")
        assertTrue(gate.contains("val seeds = iad1tya.echo.music.reco.SessionStyle.keptSeeds("))
        assertTrue(gate.contains("st.writeFor(generation) { st.keptSeeds = seeds }"))
        val engine = main("playback/RadioContinuationEngine.kt")
        assertTrue(engine.contains("current = if (inCollection()) seedVideoId else iad1tya.echo.music.reco.SessionStyle.driftProofSeed("))
        assertTrue(engine.contains("if (inCollection() || seed in exactStyle.keptSeeds) contextSeedHistory.add(seed)"))
        // Row 1415: never a kept seed already spent (the anchor among them); the history starts afresh with every queue.
        assertTrue(engine.contains("val radioSeed = iad1tya.echo.music.reco.SessionStyle.driftProofSeed(\n            seedVideoId, exactStyle.keptSeeds, contextSeedHistory + listOfNotNull(radioAnchorId),"))
        assertTrue(engine.contains("                    seedVideoId, exactStyle.keptSeeds, contextSeedHistory + listOfNotNull(radioAnchorId),"))
        assertTrue(engine.split("if (contextSeedHistoryPool !== radioSeedPool || contextSeedHistoryGeneration != queueGeneration) {").size == 3)
        assertFalse(engine.contains("if (contextSeedHistoryPool !== radioSeedPool) {"))
    }

    @Test
    fun `the queue's RELACIONADOS reads the same stored knowledge as Mejorar lista and the smart mix`() {
        val service = main("playback/MusicService.kt")
        val fit = service.substringAfter("private suspend fun fitAutomix(items: List<MediaItem>): List<MediaItem> {").substringBefore("\n    }\n")
        // Row 1417: read off the main thread.
        assertTrue(fit.contains("val knowledge = withContext(Dispatchers.IO) { iad1tya.echo.music.reco.SuggestionFit.storedKnowledge(this@MusicService) }"))
        assertTrue(fit.contains("val genres = withContext(Dispatchers.IO) { iad1tya.echo.music.reco.GenreCache.snapshot(this@MusicService) }"))
        assertTrue(fit.contains("SuggestionFit.profileOf(seed, genres, knowledge = knowledge)"))
        assertTrue(fit.contains("SuggestionFit.profileOf(queued, genres, knowledge = knowledge)"))
    }

    // Row 1412 (owner 2026-12-16: «todas las funciones que tengan que ver con música actúen inteligente así mismo»).
    @Test
    fun `Para ti, the daily mixes, the weekly discovery and the AI list judge what they pick by its context's profile`() {
        val home = main("viewmodels/HomeViewModel.kt")
        val mixes = home.substringAfter("private suspend fun getDailyMixes() {").substringBefore("private suspend fun getQuickPicks() {")
        assertTrue(mixes.contains("val seedFit = iad1tya.echo.music.reco.SuggestionFit.seedProfile("))
        assertTrue(mixes.contains("iad1tya.echo.music.reco.SuggestionFit.fits(\n                                        seedFit,"))
        val picks = home.substringAfter("private suspend fun getQuickPicks() {").substringBefore("private suspend fun communityWanted()")
        assertTrue(picks.contains("val seedFit = iad1tya.echo.music.reco.SuggestionFit.seedProfile("))
        assertTrue(picks.contains("if (!iad1tya.echo.music.reco.SuggestionFit.fits(\n                                        seedFit,"))
        val weekly = main("reco/WeeklyDiscoveryWorker.kt")
        assertTrue(weekly.contains("styleShare = SuggestionFit.TASTE_STYLE_SHARE"))
        assertTrue(weekly.contains("if (!SuggestionFit.fits(fit, metaEntry(meta))) return"))
        assertTrue(weekly.contains("val perSeed = RecoTasteSeeds.fallbackSeeds(seeds).map { seed -> seedFit(seed) to youTubeRelated(seed.id) }"))
        val ai = main("reco/AutoRecoPlaylistWorker.kt")
        assertTrue(ai.contains("if (!SuggestionFit.fits(tasteFit, metaEntry(metadata))) continue"))
        assertTrue(ai.contains("if (!SuggestionFit.fits(fit, SuggestionFit.Entry(item.title, item.artists.map { it.name }, item.album?.name))) continue"))
        // None of them asks the network for it: stored knowledge only.
        for (src in listOf(weekly, ai)) assertFalse(src.contains("ensureStyles("))
        assertFalse(home.contains("ensureStyles("))
    }

    @Test
    fun `the artist radio's pages and first list go through the same gate`() {
        val service = main("playback/MusicService.kt")
        // Its pages: a shaped page keeps its order and gets no searched songs, every other filter (the exact style) applies.
        assertTrue(service.contains("val shapedPage = (currentQueue as? YouTubeQueue)?.isShaped == true"))
        assertTrue(service.contains("allowSearch = !shapedPage,"))
        assertTrue(service.contains("(radioAnchorId != null && q.metricsPlaylistId.let { it == null || it.startsWith(\"RD\") })"))
        // Its first list: only a playlist that is not a radio («RD…») is left unjudged.
        assertTrue(service.contains("val playlistTap = (queue as? YouTubeQueue)?.metricsPlaylistId?.let { !it.startsWith(\"RD\") } == true"))
    }
}
