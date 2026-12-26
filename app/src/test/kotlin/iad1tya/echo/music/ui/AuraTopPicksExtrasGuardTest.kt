package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1054, second part (owner 2026-12-09, approved: BitChord's missing Top Picks cards — mood, «& Similar Artists»,
 * featured artist with its full-card video, New Release Mix, discovery — with YouTube Music data). This replaces, for these
 * cards only, the row's old «no new request on Inicio» rule with a still strict one, pinned as source text:
 *  · the network lives in AuraTopPicksSource.kt only (AuraTopPicks.kt still asks for nothing: AuraTopPickCanvasGuardTest);
 *  · building the row asks for three artist pages at most, off the main thread; every other request (a mood's playlists, a
 *    discovery station) waits for a tap;
 *  · row 1621 (owner 2026-12-18, «Renovar a diario y reintentar», replacing «once per app session»): once a day, a new day
 *    renews it, and a row back without cards is tried again a bounded few spaced times, never offline;
 *  · Inicio asks only in the new design with its top row drawn, and never with Ahorro de datos, Performance mode or offline;
 *  · a failure is silent and nothing is logged (no titles, no artists);
 *  · a drawn card moves only while it holds the row's one motion slot, at BitChord's ~30 fps cap;
 *  · a mix the row shows is not repeated in the mixes shelf (row 928).
 */
class AuraTopPicksExtrasGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the row is built once a day, retried a bounded few times, off the main thread, from three artist pages at most`() {
        val source = main("ui/newui/AuraTopPicksSource.kt")
        val load = source.substringAfter("suspend fun load(").substringBefore("\n    }\n")
        // Row 1621 (owner 2026-12-18): once a day — a new day starts the tries again — and retried while it has no cards.
        assertTrue("one at a time", load.contains("loading.withLock {") && source.contains("private val loading = Mutex()"))
        assertTrue("a new day renews it", load.contains("if (today != day) {\n                    day = today\n                    tries = 0"))
        assertTrue("done for the day once it has its cards", load.contains("if (fullDay == today) return"))
        assertTrue(load.contains("if (full) fullDay = today"))
        assertTrue("bounded tries", load.contains("val wait = auraTopPicksWaitMs(tries, SystemClock.elapsedRealtime() - lastTryAt) ?: return"))
        assertTrue("nothing offline", load.contains("if (!NetworkState.online.value) return"))
        assertTrue("a thinner row never replaces one with cards",
            load.contains("if (built != null && (full || !auraTopPicksHasCards(_row.value))) _row.value = built"))
        assertEquals("no other wait, no loop of its own", 1, Regex("""\bdelay\(""").findAll(source).count())
        assertTrue("off the main thread", load.contains("withContext(Dispatchers.IO) { build("))
        assertTrue("a cancelled build is not a try", load.indexOf("throw e") in 0 until load.indexOf("tries++"))
        assertTrue("a failure is silent", load.contains("} catch (_: Exception) {"))
        assertFalse(source.contains("loadOnce("))
        // Building asks only for the artist pages (BitChord's three), the chart comes from the database.
        val build = source.substringAfter("private suspend fun build(").substringBefore("\n    }\n")
        assertEquals(listOf("YouTube.artist("), Regex("""YouTube\.[a-zA-Z]+\(""").findAll(build).map { it.value }.toList())
        assertTrue(build.contains("database.mostPlayedArtists(since, limit = ARTIST_POOL).first()"))
        assertTrue(source.contains("private const val ARTISTS = 3"))
        // Review item 4: the page Aura already keeps on disk first, when younger than a day; YouTube only on a miss.
        assertTrue(build.contains("async { keptPage(context, artist.id) ?: runCatching { YouTube.artist(artist.id).getOrNull() }.getOrNull() }"))
        val kept = source.substringAfter("private suspend fun keptPage(").substringBefore("\n    }\n")
        assertTrue(kept.contains("ArtistPageCache.savedAt(context, artistId)") && kept.contains("ArtistPageCache.load(context, artistId)"))
        assertTrue(kept.contains("!in 0 until ArtistCompletedData.CHECK_EVERY_MS) return null"))
        // Every other request waits for a tap, but the page of «Tu sonido de hoy»'s artist (row 2305): kept on disk first, read once.
        val dayArtist = source.substringAfter("suspend fun dayArtistMotion(").substringBefore("\n    }\n")
        assertTrue(dayArtist.contains("keptPage(context, id) ?: runCatching { YouTube.artist(id).getOrNull() }"))
        val beforeQueue = source.substringBefore("suspend fun queue(").replace(dayArtist, "")
        assertEquals(1, Regex("""YouTube\.[a-zA-Z]+\(""").findAll(beforeQueue).count())
        val queue = source.substringAfter("suspend fun queue(")
        assertTrue(queue.startsWith("pick: AuraTopPickExtra, title: String, database: MusicDatabase): Queue? = withContext(Dispatchers.IO) {"))
        assertTrue("a failed tap plays nothing, silently", queue.contains("} catch (_: Exception) {\n            null\n        }"))
        // Review item 7: the discovery station leaves its seed artist out by channel id, never by a piece of the name
        // («Eve» would drop «Steve Lacy»).
        val discovery = source.substringAfter("private suspend fun discoveryQueue(").substringBefore("\n    }\n")
        assertTrue(discovery.contains("song.id !in heard && (seed == null || song.artists.none { it.id == seed })"))
        assertFalse(discovery.contains(".contains(seed)"))
        assertTrue(source.contains("return AuraTopPickExtra.Discovery(radio, mix = null, seedArtistId = id)"))
        assertTrue(source.contains("discovery(found, artists.firstOrNull()?.let { (entity, page) -> entity.id to page })"))
        // Nothing logged: no titles, no artists, no list names in the shared log.
        for (source2 in listOf(source, main("ui/newui/AuraTopPickMoodArt.kt"))) {
            for (gone in listOf("AppLogger", "Timber", "println", "ActionLog")) assertFalse(gone, source2.contains(gone))
            assertFalse("android Log", Regex("""\bLog\.""").containsMatchIn(source2))
        }
    }

    @Test
    fun `Inicio asks only in the new design, never with data saver, Performance mode or offline`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("val topPicksDataSaver by rememberPreference(DataSaverEnabledKey, false)"))
        assertTrue(home.contains(
            "val topPicksExtrasOn = phoneBitChord && !perfOn && !offlineMode && !topPicksDataSaver && !heroCarouselSongs.isNullOrEmpty()",
        ))
        // Review item 3: the owner's scope is the phone — never a tablet, an unfolded foldable or landscape.
        assertTrue(home.contains(
            "val phoneBitChord = newHome && homeWindow.widthClass == AuraWidthClass.Compact && !homeWindow.isCompactHeight",
        ))
        assertTrue(home.indexOf("val phoneBitChord = ") in 0 until home.indexOf("val topPicksExtrasOn = "))
        assertTrue(home.contains("val topPicksExtras = topPicksRow.takeIf { topPicksExtrasOn }"))
        // Row 1621: asked on every return to Inicio (a new day renews it), only after Inicio's own shelves, and stopped when Inicio
        // leaves, so the retries run only while it is in view.
        assertTrue("after Inicio's own shelves, on every return", home.contains(
            "androidx.lifecycle.compose.LifecycleResumeEffect(topPicksExtrasOn, homeReady) {\n" +
                "        val loading = if (topPicksExtrasOn && homeReady) {\n" +
                "            scope.launch { AuraTopPicksSource.load(context, database) { topPicksMixes.value } }\n" +
                "        } else {\n            null\n        }\n        onPauseOrDispose { loading?.cancel() }\n    }",
        ))
        assertTrue(home.contains("val topPicksMixes = androidx.compose.runtime.rememberUpdatedState(feed.mixesYt.orEmpty())"))
        assertEquals("one place asks", 1, Regex(Regex.escape("AuraTopPicksSource.load(")).findAll(home).count())
        val callers = File(root, "app/src/main/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("AuraTopPicksSource.") }.map { it.name }.toSet()
        assertEquals(setOf("AuraHomeScreen.kt", "AuraTopPicks.kt", "TvHomeScreen.kt", "AuraHomeHeroMotion.kt"), callers)
        // Owner 2026-12-26 (row 2288): the TV has the row too, with the same limits.
        val tv = main("ui/tv/TvHomeScreen.kt")
        assertTrue(tv.contains("val picksOn = !perfOn && !dataSaver && !feed.hero.isNullOrEmpty()"))
        assertTrue("offline, its own Inicio returns before", tv.indexOf("DownloadedOnlyView(") in 0 until tv.indexOf("AuraTopPicksSource.load("))
        assertTrue("stopped when Inicio leaves", tv.contains("onPauseOrDispose { loading?.cancel() }"))
        // Off: the row is exactly as before (release, Aura's station, the songs).
        val shelf = main("ui/newui/AuraTopPicks.kt")
        assertTrue(shelf.contains("(extras ?: listOf(AuraTopPickExtra.Station)).forEach { extra ->"))
        assertTrue(home.contains("extras = topPicksExtras,"))
        // A tap logs the Home tap (row 823) and plays the card's queue, fetched then, on the app's scope so leaving Inicio does not
        // drop it (review item 6). Re-review item 1: the last tap wins (a newer one cancels the pending fetch), the fetch is bounded,
        // and a queue the user started meanwhile (MusicService.queueGeneration moved) wins over the late one.
        val tap = home.substringAfter("onPlayExtra = { pick, shown ->").substringBefore("\n                                    },")
        assertTrue(tap.contains("ActionLog.tap(ActionId.HOME_ITEM)\n                                        AuraTopPicksSource.tap("))
        assertTrue(tap.contains("scope = context.applicationScope,"))
        // I8 item 2: queueGeneration moves on a new queue only; a skip or a tap on another queue song also beats the late queue.
        assertTrue(tap.contains("generation = playerConnection.service.queueGeneration,"))
        assertTrue(tap.contains("mediaId = playerConnection.player.currentMediaItem?.mediaId,"))
        assertTrue(tap.contains("index = playerConnection.player.currentMediaItemIndex,"))
        assertTrue(main("ui/newui/AuraTopPicksSource.kt").contains(
            "data class TapMoment(val generation: Int, val mediaId: String?, val index: Int)",
        ))
        // I8 item 1: a queue sent to a controlled device does not move queueGeneration (MusicService.playQueue returns first), so,
        // as the smart mix (AuraLocalPlaylistScreen), no late queue while RemotePlayback is active, at the tap or on arrival.
        assertTrue(tap.contains("remote = { iad1tya.echo.music.devicesync.RemotePlayback.active },"))
        assertTrue(tap.contains("fetch = { AuraTopPicksSource.queue(pick, shown, database) },"))
        assertTrue(tap.contains("play = { playerConnection.playQueue(it) },"))
        assertFalse("not on Inicio's own scope", tap.contains("scope.launch {"))
        assertFalse("the comment says what the tap does", home.contains("a second tap while one is being fetched is"))
        assertFalse("played only through the checked path", tap.contains("launch("))
        val tapSource = main("ui/newui/AuraTopPicksSource.kt").substringAfter("fun tap(").substringBefore("\n    }\n")
        assertTrue(main("ui/newui/AuraTopPicksSource.kt").contains("private const val TAP_WAIT_MS = 15_000L"))
        assertTrue(tapSource.contains(
            "pendingTap?.cancel()\n        pendingTap = null\n        if (remote()) return\n        val momentAtTap = moment()\n" +
                "        pendingTap = scope.launch(Dispatchers.Main) {",
        ))
        assertTrue(tapSource.contains("val queue = withTimeoutOrNull(TAP_WAIT_MS) { fetch() } ?: return@launch"))
        assertTrue(tapSource.contains("if (!remote() && moment() == momentAtTap) play(queue)"))
        assertEquals("plays in one place", 1, Regex(Regex.escape("play(")).findAll(tapSource.substringAfter("{")).count())
        // Inicio repeats nothing (row 928): a mix the row shows leaves the mixes shelf.
        assertTrue(home.contains("val topPickMixIds = AuraTopPicksSource.mixIds(topPicksExtras)"))
        assertTrue(home.contains("feed.mixesYt?.filter { it.id !in topPickMixIds }"))
    }

    @Test
    fun `a drawn card moves only while it holds the one slot, and the artist video only in view at rest`() {
        val art = main("ui/newui/AuraTopPickMoodArt.kt")
        assertTrue(art.contains("private const val AURA_MOOD_FRAME_GAP_MS = 25L"))
        assertEquals("one loop", 1, Regex(Regex.escape("LaunchedEffect(")).findAll(art).count())
        // Row 1383: also still on a «light effects» phone.
        assertTrue(art.contains("val moving = animate && !iad1tya.echo.music.utils.rememberAuraLightTier()"))
        assertTrue("stops when not animating", art.contains("LaunchedEffect(key, moving) {\n        if (!moving) return@LaunchedEffect"))
        assertTrue(art.contains("delay(AURA_MOOD_FRAME_GAP_MS)"))
        assertFalse(art.contains("rememberInfiniteTransition"))
        val picks = main("ui/newui/AuraTopPicks.kt")
        val drawn = picks.substringAfter("private fun auraTopPickDrawnMotion(").substringBefore("\n}\n")
        assertTrue(drawn.contains("return moving && slot.mayPlay && slot.shown && !slot.scrolling()"))
        assertTrue(picks.contains("moving = songMotion && slots.looked[extra.key] == true,"))
        // The featured artist's video: looked up only once its card was in view at rest, played through the row's one slot.
        val card = picks.substringAfter("private fun AuraTopPickExtraCard(").substringBefore("\n}\n")
        assertTrue(card.contains("if (moving) {\n                    val motion by produceState<CanvasArtwork?>(null, artist.id) {"))
        assertTrue(card.contains("AuraTopPickCanvas(motion, slot)"))
        assertTrue(card.contains("value = AuraTopPicksSource.featuredMotion(artist, canvasStorefront())"))
        // Re-review item 3: the proof is the featured card's only. Its video is never matched by name alone (homonyms, row 1039),
        // and the row never calls the by-name lookup itself. The release card's moving sleeve keeps the player's own fallback
        // (rememberAlbumCanvas with artistFallback, by name, row 1038): the same video the player shows for that album, in one place.
        assertFalse("the featured card is never matched by name alone (homonyms, row 1039)",
            card.contains("artistMotionCanvas(") || card.contains("getByArtistName(") || card.contains("rememberAlbumCanvas("))
        assertFalse("the row never calls the by-name lookup itself", picks.contains("artistMotionCanvas(") || picks.contains("getByArtistName("))
        assertEquals("the player's by-name fallback only on the release card's sleeve", 1,
            Regex(Regex.escape("artistFallback = true")).findAll(picks).count())
        assertTrue(picks.contains("rememberAlbumCanvas(album.title, album.artists?.firstOrNull()?.name, rememberNone = true, artistFallback = true),"))
        assertTrue(main("ui/screens/CanvasAlbum.kt").contains("private suspend fun artistMotionCanvas(artistName: String, storefront: String): CanvasArtwork? {"))
        // BitChord's shade on the photo and its eyebrows / texts.
        assertTrue(card.contains("eyebrowColor = DiscoveryEyebrow,") && picks.contains("private val DiscoveryEyebrow = Color(0xFFCDBDFF)"))
        assertTrue(picks.contains("0.72f to Color.Black.copy(alpha = 0.45f),") && picks.contains("1f to Color.Black.copy(alpha = 0.82f),"))
        // A New Release Mix gets the release card's blurred foot (BitChord's), and no moving sleeve.
        assertTrue(card.contains("AuraTopPickReleaseArt(mix.thumbnail)\n"))
    }

    /**
     * Review item 1 (row 1054): the featured artist's video comes only from the Apple artist proven to be them, as BitChord's
     * `AppleArtistArtRepository.artFor` checks it — same name and a title in common with the YouTube page's own songs / releases.
     */
    @Test
    fun `the featured artist's video is proven by name and catalogue, never by name alone`() {
        val source = main("ui/newui/AuraTopPicksSource.kt")
        val motion = source.substringAfter("suspend fun featuredMotion(").substringBefore("\n    }\n")
        // Re-review: row 1039's homonym rule, not one shared title — two in common, or one when a side has three or fewer.
        assertTrue(motion.contains("if (artist.catalogue.isEmpty()) {\n                null"))
        assertTrue(motion.contains("AppleMusicArtistBackgroundProvider.getVerifiedByArtist(artist.id, artist.name, storefront) { appleTitles ->"))
        assertTrue(motion.contains("ArtistExtraSources.sameArtistCatalog(appleTitles, artist.catalogue)"))
        assertFalse(source.contains("getByArtistName("))
        // The YouTube side: the page's own shelves only, never a guest shelf («Aparece en», «Featured on»).
        assertTrue(source.contains("private fun catalogueOf(page: ArtistPage): List<String> = ArtistExtraSources.ownTitlesOf(page.sections).distinct()"))
        assertTrue(source.contains("catalogue = catalogueOf(page),"))
        val rule = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistExtraSources.kt").readText()
        assertTrue(rule.contains("return shared >= 2 || (shared == 1 && minOf(source.size, own.size) <= 3)"))
        assertTrue(rule.contains("sections.filterNot { isArtistGuestSectionTitle(it.title) }"))
        val provider = File(root, "canvas/src/main/kotlin/com/music/echo/canvas/AppleMusicArtistBackgroundProvider.kt").readText()
        val verified = provider.substringAfter("suspend fun getVerifiedByArtist(").substringBefore("    /**\n     * Apple's answer for one artist")
        assertTrue("kept per YouTube channel, not per name", verified.contains("remembered(cacheKey(\"verified\", channelId, storefront))"))
        assertTrue("exact name only", verified.contains("if (matchKey(name) != key) continue"))
        assertTrue("the app's proof", verified.contains("if (!sameArtist(artist.second)) continue"))
        assertFalse("no partial-name score", verified.contains("score"))
        assertFalse("an album's name in a top song proves nothing (compilations)", verified.contains("albumName"))
        // Re-review item 4: the old lookup's error rules — a rejected token dropped on both requests, a refused search kept an hour.
        assertEquals("both requests drop a rejected token", 2, Regex(Regex.escape("AppleMusicTokenProvider.invalidate()")).findAll(verified).count())
        assertTrue(verified.contains(
            "if (response.status == HttpStatusCode.BadRequest || response.status == HttpStatusCode.NotFound) {\n                    return@runCatching Verdict(null, SEARCH_REJECTED_TTL_MS)",
        ))
        assertTrue(provider.contains("parameter(\"include\", \"albums\")") && provider.contains("parameter(\"views\", \"top-songs\")"))
    }

    /** Row 1621 (owner 2026-12-18): the day's tries — the first at once, then three spaced retries, then none until the next day. */
    @Test
    fun `the day's retries are few, spaced and bounded`() {
        assertEquals(0L, iad1tya.echo.music.ui.newui.auraTopPicksWaitMs(0, 0L))
        assertEquals(3, iad1tya.echo.music.ui.newui.AURA_TOP_PICKS_RETRY_GAPS_MS.size)
        assertEquals(60_000L, iad1tya.echo.music.ui.newui.auraTopPicksWaitMs(1, 0L))
        assertEquals(20_000L, iad1tya.echo.music.ui.newui.auraTopPicksWaitMs(1, 40_000L))
        assertEquals("back on Inicio after the gap: at once", 0L, iad1tya.echo.music.ui.newui.auraTopPicksWaitMs(2, 10 * 60_000L))
        assertEquals(15 * 60_000L, iad1tya.echo.music.ui.newui.auraTopPicksWaitMs(3, 0L))
        assertEquals("spent until the next day", null, iad1tya.echo.music.ui.newui.auraTopPicksWaitMs(4, 0L))
        assertFalse(iad1tya.echo.music.ui.newui.auraTopPicksHasCards(null))
        assertFalse("the station alone is not the cards", iad1tya.echo.music.ui.newui.auraTopPicksHasCards(
            listOf(iad1tya.echo.music.ui.newui.AuraTopPickExtra.Station),
        ))
        val has = main("ui/newui/AuraTopPicksSource.kt").substringAfter("internal fun auraTopPicksHasCards(").substringBefore("\n}\n")
        assertTrue(has.contains(
            "it is AuraTopPickExtra.Similar || it is AuraTopPickExtra.Featured || it is AuraTopPickExtra.NewReleaseMix || it is AuraTopPickExtra.Discovery",
        ))
    }
}
