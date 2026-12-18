package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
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
        // Only songs the gate added, never the next one while preloaded or in a crossfade, only for this queue, counts in the log.
        assertTrue(drop.contains("filter { it.mediaId in st.gatedIds }"))
        // Row 1423 (replaces row 1416's index walk): the songs in PLAY order (shuffle-aware). Row 1460 (replaces row 1423's «always
        // spared»): the next one is spared only while the crossfade has it preloaded or is fading into it, as the user's correction.
        assertTrue(drop.contains("val spareNext = isCrossfading || fadingPlayer != null || secondaryPlayer != null"))
        assertTrue(drop.contains("indicesInPlayOrder(forward = true).orEmpty().drop(if (spareNext) 1 else 0)"))
        assertTrue(drop.contains("val removed = removeQueuedAfterCurrent(drop, spareNext = isCrossfading || fadingPlayer != null || secondaryPlayer != null)"))
        assertFalse(drop.contains("spareNext = true"))
        assertTrue(drop.contains("} else if (removed > 0 && nextAfter != nextBefore) {\n            scheduleCrossfade()\n        }"))
        // Row 1468 (narrows row 1460): the queue never ends, but not while one song repeats nor past a radio with pages left.
        assertTrue("the queue never ends", drop.contains("val emptied = removed > 0 && !player.hasNextMediaItem() && player.repeatMode != Player.REPEAT_MODE_ONE\n"))
        // Row 1458: an emptied queue with pages left loads its next page here, before (instead of) scheduleCrossfade's re-seed.
        val page = drop.indexOf("if (emptied && currentQueue.hasNextPage()) {\n            maybeLoadMoreQueuePages(isRepeatTransition = false)\n        } else if (emptied) {\n            startRadioSeamlessly()\n        }")
        assertTrue(page >= 0 && page < drop.indexOf("scheduleCrossfade()"))
        assertFalse(drop.contains("player.currentMediaItemIndex + 2"))
        // Row 1424 (replaces row 1416's guard): the session's styles are read when the answer lands, and an exact correction of the
        // user judges even when the queue locked no style yet.
        assertTrue(drop.contains("StyleContinuity.Target(st.lockedStyles?.takeIf { it.isNotEmpty() }, null, false),\n        st.override,"))
        assertFalse(drop.contains("val styles = st.lockedStyles?.takeIf { it.isNotEmpty() }?.let {"))
        val remove = gate.substringAfter("private fun MusicService.removeQueuedAfterCurrent(").substringBefore("\n}\n")
        assertTrue(remove.contains("val upcoming = indicesInPlayOrder(forward = true) ?: return 0"))
        assertTrue(remove.contains("upcoming.filter { !(spareNext && it == next) && player.getMediaItemAt(it).mediaId in ids }.sortedDescending()"))
        assertTrue(main("playback/MusicService.kt").contains("internal fun indicesInPlayOrder(forward: Boolean): List<Int>? {"))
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
        // Row 1462: a seed spent again moves to the end of the history, which keeps the order spent.
        assertTrue(engine.contains("if (inCollection() || seed in exactStyle.keptSeeds) contextSeedHistory.apply { remove(seed); add(seed) }"))
        assertTrue(main("playback/MusicService.kt").contains("internal val contextSeedHistory = LinkedHashSet<String>()"))
        // Row 1415: never a kept seed already spent (the anchor among them); the history starts afresh with every queue.
        // Row 1462: the anchor first, then the seeds in the order spent (oldest first).
        assertTrue(engine.contains("var radioSeed = iad1tya.echo.music.reco.SessionStyle.driftProofSeed(\n            seedVideoId, exactStyle.keptSeeds, listOfNotNull(radioAnchorId) + contextSeedHistory,"))
        assertTrue(engine.contains("                    seedVideoId, exactStyle.keptSeeds, listOfNotNull(radioAnchorId) + contextSeedHistory,"))
        assertTrue(engine.split("if (contextSeedHistoryPool !== radioSeedPool || contextSeedHistoryGeneration != queueGeneration) {").size == 3)
        assertFalse(engine.contains("if (contextSeedHistoryPool !== radioSeedPool) {"))
    }

    // Row 1419 (owner 2026-12-16: «que no se desvíe nunca»): only what the USER chose may lock or widen the session's styles.
    @Test
    fun `only the user's own songs heard to the end lock the queue's styles`() {
        val gate = main("playback/ExactStyleGate.kt")
        assertTrue(gate.contains("val heardToTheEnd = sessionPlays.filter { it.kept && it.chosen }.mapNotNullTo(HashSet()) { p ->"))
        assertTrue(gate.contains("p.style?.takeIf { it !in MusicStyle.YIELDING }"))
        assertTrue(gate.contains("heardToTheEnd = heardToTheEnd,"))
        assertFalse(gate.contains("heardToTheEnd = st.confirmedStyles"))
        assertTrue("the plays are read before the lock", gate.indexOf("val sessionPlays = st.recentPlays.map {") < gate.indexOf("val stable = if (requested != null) null"))
        // confirmedStyles keeps only its skip-rejection exemption.
        assertTrue(gate.contains("known !in st.confirmedStyles"))
    }

    // Row 1423.
    @Test
    fun `the user's correction re-judges the queue in play order and spares a preloaded next song`() {
        val gate = main("playback/ExactStyleGate.kt")
        val set = gate.substringAfter("internal fun MusicService.setExactStyleOverride(").substringBefore("\n}\n")
        assertTrue(set.contains("val tail = indicesInPlayOrder(forward = true).orEmpty()"))
        assertTrue(set.contains("val removed = removeQueuedAfterCurrent(drop, spareNext = isCrossfading || fadingPlayer != null || secondaryPlayer != null)"))
        assertTrue(set.contains("if (removed > 0 && nextAfter != nextBefore) scheduleCrossfade()"))
        assertFalse(set.contains("downTo player.currentMediaItemIndex + 1"))
    }

    // Rows 1422, 1425 and 1427.
    @Test
    fun `every song the queue itself picks is marked, and an offline switch keeps the spent seeds`() {
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("queueAddedIds.addAll(build.fill.mapNotNull { it.mediaId })"))
        assertTrue(service.contains("queueAddedIds.addAll(items.mapNotNull { it.mediaId }) // Row 1425: the queue's pick, not the user's"))
        assertTrue(service.contains("(queue.automaticRadio || queue.isSongRadio || mixFromSong)"))
        // Row 1429 (narrows row 1425): only a mix started from a song the user tapped, never a curated list or a mix he opened.
        assertTrue(service.contains("                queue.preloadItem != null &&\n                (queue as? YouTubeQueue)?.metricsPlaylistId?.let { it.startsWith(\"RD\") && !it.startsWith(\"RDCLAK\") && !it.startsWith(\"RDTMAK\") } == true"))
        assertFalse(service.contains("(queue as? YouTubeQueue)?.metricsPlaylistId?.startsWith(\"RD\") == true"))
        val swap = service.substringAfter("private fun applyOfflineSwap(").substringBefore("\n    }\n")
        assertTrue(swap.contains("val historyKept = contextSeedHistoryGeneration == queueGeneration"))
        assertTrue(swap.contains("if (historyKept) contextSeedHistoryGeneration = queueGeneration"))
        val engine = main("playback/RadioContinuationEngine.kt")
        assertTrue(engine.contains("radioSeed?.let { contextSeedHistory.apply { remove(it); add(it) } }"))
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
        // Row 1433 (review of row 1431): an unknown seed keeps the taste's language and faith, as in «Para ti».
        assertTrue(mixes.contains("val seedFit = iad1tya.echo.music.reco.SuggestionFit.seedOrTaste(\n                                iad1tya.echo.music.reco.SuggestionFit.seedProfile(QuickPicksFit.entryOf(seed), fitBase.genres, fitBase.knowledge),\n                                fitTaste,"))
        assertTrue(mixes.contains("iad1tya.echo.music.reco.SuggestionFit.fits(\n                                        seedFit,"))
        val picks = home.substringAfter("private suspend fun getQuickPicks() {").substringBefore("private suspend fun communityWanted()")
        // Row 1431 (review of row 1412): the seed's profile now comes through QuickPicksFit (its own, else the taste's language and faith).
        assertTrue(picks.contains("iad1tya.echo.music.reco.SuggestionFit.seedProfile(entryOf(seed), genres, knowledge),"))
        assertTrue(picks.contains("val seedFit = fit.seedFit(seed)"))
        assertTrue(picks.contains("if (!iad1tya.echo.music.reco.SuggestionFit.fits(\n                                        seedFit,"))
        val weekly = main("reco/WeeklyDiscoveryWorker.kt")
        assertTrue(weekly.contains("styleShare = SuggestionFit.TASTE_STYLE_SHARE"))
        assertTrue(weekly.contains("if (judged && !SuggestionFit.fits(fit, metaEntry(meta))) {"))
        assertTrue(weekly.contains("val perSeed = RecoTasteSeeds.fallbackSeeds(seeds).map { seed -> seedFit(seed) to youTubeRelated(seed.id) }"))
        val ai = main("reco/AutoRecoPlaylistWorker.kt")
        // Row 1437: what they hold back is kept to re-offer below the minimum.
        assertTrue(ai.contains("if (!SuggestionFit.fits(tasteFit, metaEntry(metadata))) {\n                    fitDropped.putIfAbsent(metadata.id, metadata to tasteFit)\n                    continue"))
        assertTrue(ai.contains("if (!SuggestionFit.fits(fit, SuggestionFit.Entry(item.title, item.artists.map { it.name }, item.album?.name))) {\n                    fitDropped.putIfAbsent(item.id, item.toMediaMetadata() to fit)\n                    continue"))
        // None of them asks the network for it: stored knowledge only.
        for (src in listOf(weekly, ai)) assertFalse(src.contains("ensureStyles("))
        assertFalse(home.contains("ensureStyles("))
    }

    // Row 1430 (review of row 1413; owner 2026-12-16: keep real mixed tastes, unknown never counts against a song, nothing comes
    // out empty because of the filter).
    @Test
    fun `the weekly discovery and the AI list read the taste as a taste and never judge an unknown seed by its style clusters`() {
        val weekly = main("reco/WeeklyDiscoveryWorker.kt")
        val ai = main("reco/AutoRecoPlaylistWorker.kt")
        for (src in listOf(weekly, ai)) {
            assertTrue(src.contains("styleShare = SuggestionFit.TASTE_STYLE_SHARE,\n            taste = true,"))
            assertFalse(src.contains("takeIf { it.judges } ?: tasteFit"))
        }
        assertTrue(weekly.contains("SuggestionFit.seedOrTaste(SuggestionFit.seedProfile(songEntry(seed), fitGenres, fitKnowledge), tasteFit)"))
        assertTrue(ai.contains("SuggestionFit.seedOrTaste(SuggestionFit.seedProfile(songEntry(seed), genreSnap, fitKnowledge), tasteFit)"))
        // The weekly list below its minimum takes back what only its language held out, and logs a count only.
        assertTrue(weekly.contains("if (SuggestionFit.fits(SuggestionFit.withoutLanguage(fit), metaEntry(meta))) offer(meta, judged = false)"))
        assertTrue(weekly.contains("fitDropped.putIfAbsent(meta.id, meta to fit)"))
        assertTrue(weekly.contains("fit_dropped=%d"))
    }

    // Row 1431 (review of row 1412; owner 2026-12-16: keep the user's genre, language and faith in every feature that picks
    // music, keep real mixed tastes, unknown never counts against a song, nothing comes out empty because of the filter).
    @Test
    fun `Para ti judges its whole shelf, an unknown seed keeps only the taste's language and faith, and nothing goes empty`() {
        val home = main("viewmodels/HomeViewModel.kt")
        val picks = home.substringAfter("private suspend fun getQuickPicks() {").substringBefore("private suspend fun communityWanted()")
        // The local pool (related_song_map) by the seed each song came from, else the taste; the forgotten favourites by the taste.
        assertTrue(picks.contains("val fit = quickPicksFit(relatedSongs.map { it.id })"))
        assertTrue(picks.contains("val related = relatedSongs.filter { fit.keeps(it) }"))
        // Row 1432: the forgotten favourites are judged by the faith only (was the whole taste, row 1431).
        assertTrue(picks.contains("val old = forgottenAll.filter { fit.keepsFaith(it) }.take(8)"))
        // Row 1437: the shelf below its minimum takes back what only the language held out (was: related to old).
        assertTrue(picks.contains("if (relatedFull.isEmpty() && old.isEmpty()) relatedSongs to forgottenAll.take(8) else relatedFull to old"))
        assertTrue(picks.contains("val combinedPool = (relatedSongs + forgotten + ytSimilar)\n                            .filter { it.id !in heldOut }"))
        assertTrue(picks.contains("val localPool = (relatedKept + forgotten).distinctBy { it.id }"))
        assertTrue(picks.contains("return seeds.any { iad1tya.echo.music.reco.SuggestionFit.fits(seedFit(it), entry) }"))
        assertTrue(picks.contains("val seedsOf = maps.groupBy({ it.relatedSongId }, { seeds[it.songId] })"))
        assertTrue(picks.contains("styleShare = iad1tya.echo.music.reco.SuggestionFit.TASTE_STYLE_SHARE, taste = true,"))
        // «Lo último que escuchaste»: the last song's related keep its profile; never blank.
        assertTrue(picks.contains("related.filter { iad1tya.echo.music.reco.SuggestionFit.fits(seedFit, QuickPicksFit.entryOf(it)) }"))
        assertTrue(picks.contains("quickPicks.value = fitted.ifEmpty { related }.take(20)"))
        // Off the main thread.
        assertTrue(picks.contains("private suspend fun quickPicksFit(relatedIds: List<String>): QuickPicksFit = kotlinx.coroutines.withContext(Dispatchers.IO) {"))
        val dao = File(root, "app/src/main/kotlin/com/music/echo/db/DatabaseDao.kt").readText()
        assertTrue(dao.contains("@Query(\"SELECT * FROM related_song_map WHERE relatedSongId IN (:relatedIds)\")"))
        // «Mix diario»: a seed whose picks all fall to the filter keeps its related as they came.
        val mixes = home.substringAfter("private suspend fun getDailyMixes() {").substringBefore("private suspend fun getQuickPicks() {")
        // Row 1435: the fitting songs without the 48 h rule come before the unfiltered ones (was: pick(fitting).ifEmpty { pick(recommendations) }).
        assertTrue(mixes.contains("val picks = pick(fitting).ifEmpty { pick(fitting, fresh = false) }.ifEmpty { pick(recommendations) }"))
    }

    // Rows 1432-1437 (review of rows 1430-1431; owner 2026-12-16: keep the user's genre, languages and faith, keep real mixed tastes,
    // unknown never counts against a song, nothing comes out empty or thin because of the filter, battery and heat matter).
    @Test
    fun `Inicio paints before it judges, shares one cached taste, and its lists never go thin by the fit`() {
        val home = main("viewmodels/HomeViewModel.kt")
        val picks = home.substringAfter("private suspend fun getQuickPicks() {").substringBefore("private suspend fun communityWanted()")
        // 1432: the forgotten favourites by the faith only.
        assertTrue(picks.contains("private val tasteFaith by lazy { iad1tya.echo.music.reco.SuggestionFit.faithOnly(taste) }"))
        assertFalse(picks.contains("forgottenAll.filter { fit.keepsTaste(it) }"))
        // 1434: a first load paints the local lists before the fit is read.
        val firstPaint = picks.indexOf("if (quickPicks.value == null) {\n                    val firstPool = (relatedSongs + forgottenAll.take(8)).distinctBy { it.id }.rankedByTaste().take(48)")
        assertTrue(firstPaint >= 0 && firstPaint < picks.indexOf("val fit = quickPicksFit(relatedSongs.map { it.id })"))
        // 1433-1434: knowledge and taste read once, kept a while in the process, shared by «Para ti» and «Mix diario».
        assertTrue(home.contains("private const val HOME_FIT_TTL_MS = 15 * 60_000L"))
        assertTrue(picks.contains("homeFit?.takeIf { now - it.readAtMs in 0L until HOME_FIT_TTL_MS } ?: HomeFitBase("))
        assertTrue(picks.contains("base.taste ?: kotlinx.coroutines.withContext(Dispatchers.IO) {"))
        assertEquals(1, Regex(Regex.escape("database.mostPlayedSongs(0L, limit = 40)")).findAll(home).count())
        assertEquals(1, Regex(Regex.escape("iad1tya.echo.music.reco.SuggestionFit.storedKnowledge(context)")).findAll(home).count())
        val mixes = home.substringAfter("private suspend fun getDailyMixes() {").substringBefore("private suspend fun getQuickPicks() {")
        assertTrue(mixes.contains("val fitBase = homeFitBase()\n        val fitTaste = homeTaste(fitBase)"))
        // 1434: only the seeds most of the pool came from are read.
        assertTrue(picks.contains(".sortedByDescending { it.value }.take(QUICK_PICKS_SEED_CAP).map { it.key }"))
        // 1434: «Lo último que escuchaste» reads the taste only when the last song says nothing itself.
        assertTrue(picks.contains("val seedFit = if (own.active) own else iad1tya.echo.music.reco.SuggestionFit.seedOrTaste(own, homeTaste(fitBase))"))
        // 1437: never thin — the language alone gives back songs below the minimum, in «Para ti», its last-song mode and the AI list.
        assertTrue(picks.contains("relatedSongs.asSequence().filter { it.id !in keptIds && fit.keepsWithoutLanguage(it) }.take(short)"))
        assertTrue(picks.contains("val withoutLanguage = iad1tya.echo.music.reco.SuggestionFit.withoutLanguage(seedFit)"))
        assertTrue(home.contains("private const val QUICK_PICKS_MIN = 10"))
        val ai = main("reco/AutoRecoPlaylistWorker.kt")
        assertTrue(ai.contains("if (SuggestionFit.fits(SuggestionFit.withoutLanguage(fit), metaEntry(meta))) resolved += meta"))
        assertTrue(ai.indexOf("if (resolved.size < MIN_SONGS) {") > ai.indexOf("for (meta in fallback) {"))
        assertTrue(ai.indexOf("if (resolved.size < MIN_SONGS) {") < ai.indexOf("if (resolved.isEmpty()) return"))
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

    // Row 1428: the crossfade's preloaded incoming player copies the whole queue and becomes the live one at the swap, so the songs
    // the gate removes leave that copy too (else they came back after the swap), and the preload stays reusable (row 1260).
    @Test
    fun `songs the gate removes also leave the crossfade's preloaded copy of the queue`() {
        val gate = main("playback/ExactStyleGate.kt")
        val remove = gate.substringAfter("private fun MusicService.removeQueuedAfterCurrent(").substringBefore("\n}\n")
        assertTrue(remove.contains("val sec = secondaryPlayer?.takeIf { s ->"))
        assertTrue(remove.contains("!isCrossfading && secondaryTimelineVersion == timelineVersion && s.mediaItemCount == player.mediaItemCount &&"))
        assertTrue(remove.contains("s.currentMediaItemIndex !in targets && targets.all { s.getMediaItemAt(it).mediaId == player.getMediaItemAt(it).mediaId }"))
        assertTrue(remove.contains("targets.forEach { sec.removeMediaItem(it) }"))
        assertTrue(remove.contains("secondaryTimelineVersion = timelineVersion"))
        assertTrue("the live queue first, then the copy", remove.indexOf("targets.forEach { player.removeMediaItem(it) }") < remove.indexOf("targets.forEach { sec.removeMediaItem(it) }"))
        // The reuse check it keeps passing, and the swap that makes the copy the live queue.
        val engine = main("playback/CrossfadeEngine.kt")
        assertTrue(engine.contains("timelineVersionUnchanged = secondaryTimelineVersion == timelineVersion,"))
        assertTrue(engine.contains("    secondaryTimelineVersion = timelineVersion\n"))
        assertTrue(engine.contains("    player = nextPlayer\n"))
    }

    // Row 1461: the gate's removals keep the shuffle order, as TASTE_REACT (row 1218) does: only the removal's own mark goes.
    @Test
    fun `the gate's removals do not re-draw the shuffle order at the next song`() {
        val gate = main("playback/ExactStyleGate.kt")
        val remove = gate.substringAfter("private fun MusicService.removeQueuedAfterCurrent(").substringBefore("\n}\n")
        assertTrue(remove.contains("val shuffleStaleBefore = shuffleOrderStale\n    targets.forEach { player.removeMediaItem(it) }\n    if (targets.isNotEmpty()) shuffleOrderStale = shuffleStaleBefore"))
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("if (keepShuffleOrderAfterDrops(shuffleOrderBefore, plan.target)) shuffleOrderStale = shuffleStaleBefore"))
        assertTrue(service.contains("@Volatile internal var shuffleOrderStale = true"))
    }

    // Row 1463: with the session's style unknown, the anchor (the one song the user chose) is looked up first, so its style can lock.
    @Test
    fun `with the session's style unknown the anchor's artist is asked first`() {
        val gate = main("playback/ExactStyleGate.kt")
        val first = gate.indexOf("if (queueExternalSourcesHint && !dataSaver && !styleFree && requested == null && sessionTarget.isNullOrEmpty() &&\n        anchorText != null && anchorArtist != null && styleOf(anchorText) == null && anchorRoom > 0\n    ) {")
        val fillers = gate.indexOf("if (queueExternalSourcesHint && !dataSaver && !styleFree && requested == null && !sessionTarget.isNullOrEmpty()) {")
        assertTrue(first > 0 && first < fillers)
        // Row 1465 (narrows row 1463): only the song the user started from, never the filler playing now, within the queue's budget.
        assertTrue(gate.contains("val anchorText = if (collection) null else radioAnchorMetadata?.trackText()"))
        assertFalse(gate.contains("val anchorText = if (collection) null else anchor?.trackText()"))
        assertTrue(gate.contains("val anchorRoom = (STYLE_LOOKUPS_PER_QUEUE - st.styleLookupsAsked.size).coerceIn(0, 1)"))
        val block = gate.substring(first, fillers)
        assertTrue(block.contains("iad1tya.echo.music.reco.ListenBrainzSimilar.unansweredStyles(service, listOf(anchorArtist))"))
        assertTrue(block.contains("iad1tya.echo.music.reco.SessionStyle.styleLookups(unanswered, st.styleLookupsAsked, anchorRoom)"))
        assertTrue(block.contains("st.styleLookupsAsked.add(iad1tya.echo.music.reco.DeezerRelated.key(it))"))
        assertTrue(block.contains("iad1tya.echo.music.reco.ListenBrainzSimilar.ensureStyles(service, ask) { queueGeneration == generation }"))
        assertFalse("no log of a name", block.contains("Timber"))
        // The learned style is read back through the artist's style, and the first styles known lock the queue (row 599).
        assertTrue(gate.contains("?: ArtistStyleMemory.key(artist)?.let { tagStyles[it] }"))
        assertTrue(gate.contains("styles = styleOrLearned(t)?.let { setOf(it) },"))
    }

    // Row 1464: the songs admitted while the queue's styles were unknown are judged once, the moment they become known.
    @Test
    fun `the queue re-judges what it admitted while its styles were unknown once they lock`() {
        val gate = main("playback/ExactStyleGate.kt")
        val before = gate.indexOf("val stylesUnknownBefore = st.lockedStyles == null")
        val lock = gate.indexOf("st.writeFor(generation) { if (stable != null && st.lockedStyles == null) st.lockedStyles = stable }")
        val joined = gate.indexOf("st.writeFor(generation) { st.lockedStyles = sessionStyles }")
        val launch = gate.indexOf("if (stylesUnknownBefore && st.lockedStyles != null && !styleFree && requested == null) scope.launch(Dispatchers.IO + SilentHandler) { dropQueuedOffStyle(generation, ownArtists) }")
        assertTrue(before > 0 && before < lock && lock < joined && joined < launch)
        // The drop itself still leaves unknown styles and the user's own songs alone (stored data only).
        assertTrue(gate.contains("val drop = iad1tya.echo.music.reco.SessionStyle.offStyleQueued(queued, styles)"))
    }

    // Row 1466: a preloaded crossfade copy that no longer mirrors the queue is dropped at once, never during a fade.
    @Test
    fun `a stale preloaded copy is re-scheduled away after the gate's removals`() {
        val gate = main("playback/ExactStyleGate.kt")
        val remove = gate.substringAfter("private fun MusicService.removeQueuedAfterCurrent(").substringBefore("\n}\n")
        val line = remove.indexOf("if (sec == null && targets.isNotEmpty() && secondaryPlayer != null && !isCrossfading) scheduleCrossfade()")
        assertTrue(line > remove.indexOf("targets.forEach { player.removeMediaItem(it) }"))
        assertTrue(line < remove.indexOf("return targets.size"))
    }

    // Row 1469: a seed counts as spent once its radio was fetched, landed or not, so re-seeds rotate.
    @Test
    fun `a seed moves to the end of the history when it is tried, not only when it lands`() {
        val engine = main("playback/RadioContinuationEngine.kt")
        val radio = engine.substringAfter("suspend fun tryRadio(): Boolean = runCatching {").substringBefore("radioSourceFailed(\"radio\"")
        val spent = radio.indexOf("if (inCollection() || seed in exactStyle.keptSeeds) contextSeedHistory.apply { remove(seed); add(seed) }")
        assertTrue(spent > 0 && spent < radio.indexOf("if (appendSeed(items)) {"))
        val yt = engine.substringAfter("suspend fun tryYouTubeAutoplay(level: Int): Boolean = runCatching {").substringBefore("radioSourceFailed(\"youtube autoplay\"")
        val ytSpent = yt.indexOf("radioSeed?.let { contextSeedHistory.apply { remove(it); add(it) } }")
        assertTrue(ytSpent > yt.indexOf("val items = radioPage(n) ?: break") && ytSpent < yt.indexOf("if (items.isNotEmpty() && appendSeed(items)) {"))
    }
}
