package iad1tya.echo.music.viewmodels

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards for docs/REGRESSION_REGISTRY.md rows 14, 16/292 and 20 (ArtistItemsViewModel.kt, a shared file).
 * Row 16 already came back once (row 292): these tests make that impossible to repeat silently.
 */
class ArtistItemsRegistryGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private val source: String by lazy {
        val f = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/ArtistItemsViewModel.kt")
        assertTrue("ArtistItemsViewModel.kt se movió: actualiza este test", f.isFile)
        f.readText()
    }

    @Test
    fun `row 14 - the completion cache is keyed by artist AND section, so Albums and Singles never collide`() {
        assertTrue(source.contains("val cacheKey = \"\${artistId ?: \"\"}:\$browseId\""))
        // Row 1286 review: and by params — his Albums and Singles share the browse id (row 1239 M3), as do their repairs and builds.
        assertTrue(source.contains("val cacheKey = \"\${artistId ?: \"\"}:\$browseId\" + listParams\n"))
        assertTrue(source.contains("params?.takeUnless { it == \"null\" || it.isEmpty() }?.let { \":\" + ArtistSectionBuffer.percentDecoded(it) }.orEmpty()"))
        assertFalse(source.contains("ArtistReleaseBuilds.ownList(id, browseId)"))
    }

    @Test
    fun `row 14 - the Singles and EP section is recognised and completed too`() {
        assertTrue(source.contains("Regex(\"(?i)single|sencillo|\\\\bep\\\\b\").containsMatchIn(pageTitle ?: \"\")"))
    }

    @Test
    fun `rows 16 and 292 - the Albums screen completes against the WHOLE iTunes catalog`() {
        val missingAll = source.substringAfter("val missingAll = itunes").substringBefore("val missing = missingAll")
        // The only allowed EP/Single filter is the one that applies to the Singles screen itself.
        assertTrue(missingAll.contains(".filter { !isSinglesSection || isEpOrSingle(it) }"))
        // Owner 2026-12-08 («EP repetidos donde están todos los álbumes»): the Albums list leaves the EPs/singles to the Singles & EP
        // «Ver todos» ONLY when the artist page has that shelf (singlesShelfIds, filled from YouTube's own shelf). Without it the
        // Albums list stays their only screen and completes them (rows 16 and 292): no other form of the filter is allowed.
        val conditional = ".filter { isSinglesSection || singlesShelfIds.isEmpty() || !isEpOrSingle(it) }"
        assertTrue(missingAll.contains(conditional))
        assertFalse(
            "la pantalla de Álbumes no debe excluir EPs/sencillos (regresión 866b4c8)",
            missingAll.replace(conditional, "").contains("!isEpOrSingle(it)") || missingAll.contains("isEpOrSingle(it) == isSinglesSection"),
        )
        val screen = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraArtistScreen.kt").readText()
        assertTrue(
            "the Singles shelf ids come only from YouTube's own Singles & EP shelf of the page",
            screen.contains("pageSections.firstOrNull { ArtistExtraSources.isSinglesShelf(it.title) }"),
        )
        assertTrue("el tope de lanzamientos buscados sigue en 80", source.contains("missingReleaseCap: Int = 80"))
    }

    @Test
    fun `row 20 - a truncated upload is not a complete album`() {
        val ok = AlbumQuality(songCount = 12, basicOk = true)
        assertTrue(isComplete(ok, floor = 12))
        assertTrue("60 % del iTunes es suficiente", isComplete(AlbumQuality(songCount = 8, basicOk = true), floor = 13))
        assertFalse("menos del 60 % es un álbum cortado", isComplete(AlbumQuality(songCount = 3, basicOk = true), floor = 13))
        assertFalse("mediana demasiado corta", isComplete(AlbumQuality(songCount = 12, basicOk = false), floor = 12))
        assertFalse("sin sondeo no hay veredicto", isComplete(null, floor = 12))
    }

    @Test
    fun `row 20 - one short track among normal ones marks the album as truncated`() {
        assertTrue(hasTruncatedTrack(listOf(200, 210, 45, 190), median = 200))
        assertFalse("un álbum de temas cortos de verdad no se rechaza", hasTruncatedTrack(listOf(50, 55, 58), median = 55))
    }

    @Test
    fun `row 20 - the merge drops a stale playlist copy once the real album is shown`() {
        val merge = source.substringAfter("private fun mergeDiscography(").substringBefore("fun loadMore()")
        assertTrue(merge.contains("reconKey(item.title) !in albumNorms"))
    }

    @Test
    fun `row 2361 - Ver todos lists what the page already shows too, on phone and TV`() {
        assertTrue(source.contains("if (artistId != null && pageShelf && ArtistSectionBuffer.liveAlbumsArtistId == artistId) ArtistSectionBuffer.shelfShown else emptyList()"))
        assertTrue(source.substringAfter("private fun published(").substringBefore("val title = ").contains("ArtistExtraSources.withShelf(listed, shelf)"))
        // Neither the live albums nor the Singles & EP shelf take anything out of the list any more.
        assertFalse(source.contains("withoutLiveAlbums"))
        assertFalse(source.contains("it.id !in singlesShelfIds"))
        val screen = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraArtistScreen.kt").readText()
        val open = screen.substringAfter("internal fun auraArtistOpenSectionAll(").substringBefore("val more = section.moreEndpoint")
        assertTrue(open.contains("ArtistMusicVideos.isVideosShelf(section.title, sectionItems)) sectionItems"))
        assertTrue(open.contains("ArtistSectionBuffer.liveAlbums.takeIf { ArtistExtraSources.isAlbumsShelf(section.title) }"))
    }

    @Test
    fun `row 1039 - the artist page (phone and TV) and its Ver todos hide the same namesake albums, held only while waiting`() {
        // Every publish of «Ver todos» goes through the shared rule; the first one adds its releases (2026-12-22: a singles list's too).
        assertTrue(source.substringAfter("private fun published(").substringBefore("val title = ").contains("withoutNamesakes(items),"))
        assertTrue(source.contains("if (baseItems.any { it is AlbumItem }) holdNamesakes(baseItems, isSinglesSection)\n                    itemsPage.value = ItemsPage(items = published(baseItems)"))
        // Review 2: the list asks the shared catalogue read itself, holds the suspects at most HOLD_MS, and from then on follows every
        // change of the rule (a late «not his» takes an album away; what it lets go comes back through the list's own filters).
        assertTrue(source.contains("resolveArtistName()?.let { ArtistHomonyms.requestCatalogue(id, it) }"))
        assertTrue(source.contains("withTimeoutOrNull(ArtistHomonyms.HOLD_MS) { ArtistHomonyms.all.first { it[id]?.verdict()?.pending != true } }"))
        assertTrue(source.contains("ArtistHomonyms.all.combine(namesakeHolding) { all, holding -> all[id] to holding }.collect { refilterNamesakes() }"))
        assertTrue(source.contains("items = distinctReleases(ArtistHomonyms.restore(current.items.filterNot { it.id in hidden }, namesakeBase, returning)),"))
        // The catalogue is read in ArtistHomonyms' own scope (never parked behind a covered page); the completion waits for it a
        // bounded time.
        assertTrue(source.contains("self = scope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) {"))
        assertTrue(source.contains("withTimeoutOrNull(ArtistHomonyms.CATALOGUE_WAIT_MS) { ArtistHomonyms.catalogue(artistName, store, paced = false) }.orEmpty()"))
        // A failing base album that lost to a real one is that one on the artist page too — only the same release.
        assertTrue(source.contains("AlbumEditions.record(item, winner)"))
        assertTrue(source.contains("if (replacement.browseId == failing.browseId || !sameRelease(failing, replacement)) return"))
        for (screen in listOf("ui/newui/AuraArtistScreen.kt", "ui/tv/TvArtistScreen.kt")) {
            val text = File(root, "app/src/main/kotlin/com/music/echo/$screen").readText()
            assertTrue(screen, text.contains("viewModel.checkNamesakes(allOnline"))
            assertTrue(screen, text.contains("iad1tya.echo.music.viewmodels.ArtistHomonyms.withoutHidden("))
            assertTrue(screen, text.contains("namesakeAnswers[viewModel.artistId], namesakeHolding, artistPage?.artist?.title,"))
            assertTrue(screen, text.contains("iad1tya.echo.music.viewmodels.AlbumEditions.withBetterSections("))
            assertTrue(screen, text.contains("viewModel.probeEditions(online"))
        }
        val page = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/ArtistViewModel.kt").readText()
        // The hold always ends in «show»: 8 s after the first albums, or when the catalogue read ends.
        assertTrue(page.contains("kotlinx.coroutines.delay(ArtistHomonyms.HOLD_MS)\n                _namesakeHolding.value = false"))
        assertTrue(page.contains("reading.join()\n            } finally {\n                _namesakeHolding.value = false"))
        assertTrue(page.contains("ArtistHomonyms.note(artistId, own, ArtistHomonyms.othersOf(sections, name), page = true)"))
        assertTrue(page.contains("async { ArtistHomonyms.catalogue(name, store, paced = false).orEmpty() }"))
        // Review 2 + owner 2026-12-10: repeated titles and lone shelved titles iTunes already floors, every read within one page budget.
        // Row 1222 (review): still one page budget, but a candidate past the cap is no longer counted against it.
        assertTrue(page.contains("if (editionReads.incrementAndGet() > MAX_EDITION_READS) {\n                    editionReads.decrementAndGet()\n                    break"))
        assertTrue(page.contains("it.browseId in repeatedIds || it.browseId in flooredIds"))
        // Row 1222: each better-edition search reads with its own budget — sharing the probes' one, a page with four floored albums
        // (Lauren Daigle's) left the search for her bundle's real edition no read at all.
        // Row 1222 (fourth review): the answer itself, so an album with none yet is asked again.
        assertTrue(page.contains("ArtistItemsViewModel.betterEditionAnswer(album, quality, name, artistId, searchReads, BETTER_EDITION_READS)"))
        assertFalse(page.contains("ArtistItemsViewModel.betterEdition(album, quality, name, artistId, editionReads, MAX_EDITION_READS)"))
        assertTrue(page.contains("?.let { AlbumEditions.record(album, it) }"))
    }

    @Test
    fun `row 1039 - the album page opens a failing album's better edition on the first tap`() {
        val vm = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/AlbumViewModel.kt").readText()
        // Review 4: only a bundle of clips is looked at (a real album of short songs costs nothing), at most one look at a time, and
        // it is spent only by a definite answer — a look cut off (the page left, no network) is tried again on a later open.
        // Review 5: an album opened as itself carries it in its own route (it survives the process; later taps still swap).
        assertTrue(vm.contains("private val asIs = savedStateHandle.get<String>(\"asIs\") == \"true\""))
        assertTrue(vm.contains("if (asIs || !looksLikeClipBundle(songs.map { it.first })) return false"))
        assertTrue(vm.contains("if (!AlbumEditions.startLook(albumId, android.os.SystemClock.elapsedRealtime(), retry)) return false"))
        assertTrue(vm.contains("answered = answer.isSuccess"))
        assertTrue(vm.contains("} finally {\n                shown?.cancel()\n                AlbumEditions.endLook(albumId, answered, android.os.SystemClock.elapsedRealtime(), cutOff = !isActive)"))
        // Review 5: YouTube's answer looks once more in the same load when the phone's songs' look got no answer.
        assertTrue(vm.contains("lookedFromPhone = lookForBetterEdition(stored, songs.map { song -> song.song.duration to song.song.title })"))
        assertTrue(vm.contains("                        retry = lookedFromPhone,\n"))
        // The page loads at most BETTER_EDITION_WAIT_MS; an edition found later is only remembered.
        assertTrue(vm.contains("kotlinx.coroutines.delay(BETTER_EDITION_WAIT_MS)\n                lookingForBetterEdition.value = false"))
        // Review 7: only while the page still loads; later (the second look included) it is only remembered for the next tap.
        assertTrue(vm.contains("AlbumEditions.record(current, found)\n                    if (lookingForBetterEdition.value) betterEdition.value = found"))
        assertFalse(vm.contains("if (retry || lookingForBetterEdition.value) betterEdition.value = found"))
        // Review 6: the second look of one load (after the page showed the album) never brings the loading state back.
        assertTrue(vm.contains("if (!retry) lookingForBetterEdition.value = true"))
        assertTrue(vm.contains("val shown = if (retry) null else launch {\n                kotlinx.coroutines.delay(BETTER_EDITION_WAIT_MS)"))
        assertTrue(vm.contains("if (!retry) lookingForBetterEdition.value = false"))
        assertTrue(vm.contains("AlbumEditions.all.value[albumId]?.takeUnless { asIs }?.let {"))
        // Judged before YouTube's answer is stored and shown.
        val success = vm.substringAfter(".onSuccess {")
        assertTrue(success.indexOf("lookForBetterEdition(") in 0 until success.indexOf("database.transaction {"))
        val items = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/ArtistItemsViewModel.kt").readText()
        assertTrue(items.contains("return timed.count { it < 65 } * 4 >= timed.size * 3 && timed.sum() < timed.size * 90"))
        assertTrue(items.contains("if (answered || misses > MAX_UNANSWERED_RETRIES) {"))
        assertFalse("no global as-is set (lost with the process)", items.contains("fun openAsIs("))
        // Review 4: the swap is tried whenever the page is on top; while it cannot happen the page shows its album, never a skeleton.
        for (screen in listOf("ui/newui/AuraAlbumScreen.kt", "ui/tv/TvCollectionScreens.kt")) {
            val text = File(root, "app/src/main/kotlin/com/music/echo/$screen").readText()
            assertTrue(screen, text.contains("val swapping = rememberAlbumSwap(navController, viewModel.albumId, betterEdition)"))
            assertTrue(screen, text.contains("albumWithSongs.takeUnless { lookingForBetterEdition || swapping }"))
        }
        val phone = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraAlbumScreen.kt").readText()
        assertTrue(phone.contains("val top by navController.currentBackStackEntryAsState()"))
        // Review 5: only on a RESUMED entry (a predictive back gesture holds it at STARTED).
        assertTrue(phone.contains("entry.lifecycle.currentStateAsState().value.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)"))
        assertTrue(phone.contains("LaunchedEffect(better, onTop && resumed) {\n        if (better != null && onTop && resumed && !swapped) swapped = navController.replaceAlbum(albumId, better.browseId)"))
        // Review 6: never a skeleton while the entry only waits at STARTED — review 7: once it has been RESUMED (an entering entry,
        // at STARTED for its enter animation, keeps the loading state: no flash of the bundle).
        assertTrue(phone.contains("LaunchedEffect(onTop && resumed) { if (onTop && resumed) wasResumed = true }"))
        assertTrue(phone.contains("return better != null && (swapped || (onTop && (resumed || !wasResumed)))"))
        // Another version picked by hand opens as itself, on the phone and on TV — in its route.
        assertTrue(phone.contains("navController.navigateOnce(\"album/\${item.id}?asIs=true\")"))
        val tv = File(root, "app/src/main/kotlin/com/music/echo/ui/tv/TvCollectionScreens.kt").readText()
        assertTrue(tv.contains("onOpen = { yt -> if (yt is com.music.innertube.models.AlbumItem) navController.navigateOnce(\"album/\${yt.id}?asIs=true\") else actions.openYt(yt) },"))
        assertTrue(tv.contains("onClick = { ActionLog.tap(ActionId.TV_COL_RELATED); onOpen(yt) },"))
        // Review 6: its long-press menu's «Ver álbum» too (without it the page below closed it at once).
        assertTrue(tv.contains("onLongClick = { ActionLog.tap(ActionId.TV_COL_RELATED_MENU); onMenu(yt) },"))
        assertTrue(tv.contains("iad1tya.echo.music.ui.menu.YouTubeAlbumMenu(albumItem = yt, navController = navController, onDismiss = menuState::dismiss, asIs = true)"))
        assertTrue(phone.contains("onDismiss = menuState::dismiss,\n                                                asIs = true,\n"))
        assertTrue(File(root, "app/src/main/kotlin/com/music/echo/ui/menu/YouTubeAlbumMenu.kt").readText()
            .contains("navController.navigate(\"album/\${albumItem.id}\" + if (asIs) \"?asIs=true\" else \"\")"))
        val routes = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/NavigationBuilder.kt").readText()
        assertTrue(routes.contains("route = iad1tya.echo.music.ui.newui.ALBUM_ROUTE,"))
        assertTrue(routes.contains("navArgument(\"asIs\") {"))
        val nav = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/NavigateOnce.kt").readText()
        assertTrue(nav.contains("internal const val ALBUM_ROUTE = \"album/{albumId}?asIs={asIs}\""))
        assertTrue(nav.contains("navigate(\"album/\$albumId\") { popUpTo(here.destination.id) { inclusive = true } }"))
        assertTrue(nav.contains("route == ALBUM_ROUTE && albumIdArg == albumId"))
        // Review 5: the page below already is the better edition — this one is only closed.
        assertTrue(nav.contains("if (below != null && isAlbumPage(below.destination.route, below.arguments?.getString(\"albumId\"), albumId)) return popBackStack()"))
        // Review 4: the player's album doors open the known better edition, so «no page on itself» compares with the page on top.
        // Row 2320: of a cloud song, that album or its own page.
        for ((file, own) in listOf("newui/AuraPlayer.kt" to "meta.id.isCloudMediaId() }, meta.artists", "newui/AuraPlayerMenu.kt" to "mediaMetadata.id.isCloudMediaId() }, artists", "menu/SongMenu.kt" to "song.id.isCloudMediaId() }, song.artists")) {
            val text = File(root, "app/src/main/kotlin/com/music/echo/ui/$file").readText()
            assertTrue(file, text.contains("resolveOnlineAlbumBrowseId(query, album.takeIf { $own.map { it.name })?.let(iad1tya.echo.music.viewmodels.AlbumEditions::openId)"))
        }
        assertTrue(File(root, "app/src/main/kotlin/com/music/echo/ui/menu/SongMenu.kt").readText().contains("iad1tya.echo.music.viewmodels.AlbumEditions.openId(album.id)"))
        // Review 6: the player's own album (its queue started from it, row 995) opens as itself — the bundle the user is playing.
        for (file in listOf("AuraPlayer.kt", "AuraPlayerMenu.kt")) {
            val text = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/$file").readText()
            assertTrue(file, text.contains("iad1tya.echo.music.viewmodels.AlbumEditions.playerPath(album.id, playerConnection.sourceRoute)"))
            assertFalse(file, text.contains("iad1tya.echo.music.viewmodels.AlbumEditions.openId(album.id)"))
        }
        // Review 7: only an album the user opened as itself (every album play sets `AL:`); plain `AL:` goes through openId.
        // Review 8: the as-is choice travels with the queue (its saved `sourceRoute`), so it survives the
        // long-press menu's «Reproducir» and process death; no in-memory set.
        assertTrue(items.contains("fun asIsSourceRoute(browseId: String): String = \"album/\$browseId?asIs=true\""))
        assertTrue(items.contains("if (queueSourceRoute == asIsSourceRoute(browseId)) \"\$browseId?asIs=true\" else openId(browseId)"))
        assertFalse(items.contains("openedAsIs"))
        assertFalse(vm.contains("noteOpenedAsIs"))
        val source = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/PlayerPlaylistRoute.kt").readText()
        assertTrue(source.contains("after(\"AL:\")?.let { return \"album/\" + iad1tya.echo.music.viewmodels.AlbumEditions.openId(it) }"))
        // Every queue started from an as-is page or an as-is menu carries the marker…
        val albumScreen = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraAlbumScreen.kt").readText()
        assertTrue(albumScreen.contains("internal fun rememberAlbumQueueSourceRoute(albumId: String): String?"))
        assertTrue(albumScreen.contains("args?.getString(\"asIs\") == \"true\" && args.getString(\"albumId\") == albumId"))
        assertTrue(albumScreen.contains("LocalAlbumRadio(album, contextId = albumShuffleContextId, sourceRoute = rememberedSourceRoute)"))
        assertTrue(albumScreen.contains("sourceRoute = albumSourceRoute"))
        val tvAlbum = File(root, "app/src/main/kotlin/com/music/echo/ui/tv/TvCollectionScreens.kt").readText()
        assertTrue(tvAlbum.contains("iad1tya.echo.music.ui.newui.rememberAlbumQueueSourceRoute(album.album.id)"))
        assertTrue(tvAlbum.contains("sourceRoute = albumSourceRoute"))
        assertTrue(File(root, "app/src/main/kotlin/com/music/echo/ui/menu/AlbumMenu.kt").readText().contains("sourceRoute = sourceRoute"))
        val ytAlbumMenu = File(root, "app/src/main/kotlin/com/music/echo/ui/menu/YouTubeAlbumMenu.kt").readText()
        assertTrue(ytAlbumMenu.contains("if (asIs) iad1tya.echo.music.viewmodels.AlbumEditions.asIsSourceRoute(albumItem.id) else null"))
        assertTrue(ytAlbumMenu.contains("sourceRoute = asIsSourceRoute"))
        // …the album queues hold it, the service keeps it as the queue's route and the saved queue brings it back.
        for (queue in listOf("LocalAlbumRadio.kt", "YouTubeAlbumRadio.kt")) {
            assertTrue(queue, File(root, "app/src/main/kotlin/com/music/echo/playback/queues/$queue").readText()
                .contains("val sourceRoute: String? = null"))
        }
        assertTrue(File(root, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
            .contains("?: (queue as? LocalAlbumRadio)?.sourceRoute ?: (queue as? YouTubeAlbumRadio)?.sourceRoute"))
        val restore = File(root, "app/src/main/kotlin/com/music/echo/extensions/QueueExt.kt").readText()
            .substringAfter("fun PersistQueue.toQueue(): Queue")
        for (type in listOf("QueueType.LIST ->", "QueueType.YOUTUBE_ALBUM_RADIO ->", "QueueType.LOCAL_ALBUM_RADIO ->")) {
            assertTrue(type, restore.substringAfter(type).substringBefore("is QueueType.").contains("sourceRoute = sourceRoute,"))
        }
        // An album page is the same page with or without `asIs`: «no page on itself» holds for it.
        assertTrue(nav.contains("if (route.startsWith(\"album/\") && '?' in route) return isAlreadyAt(route.substringBefore('?'))"))
        // Review 7: the full-screen lyrics' title too.
        assertTrue(File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraLyricsScreen.kt").readText()
            .contains("\"album/\" + iad1tya.echo.music.viewmodels.AlbumEditions.playerPath(album.id, playerConnection.sourceRoute),"))
        // Review 5: and the queue's and YouTube song menu's «Ver álbum» (review 6: the queue's, its own album as itself).
        assertTrue(File(root, "app/src/main/kotlin/com/music/echo/ui/menu/QueueMenu.kt").readText()
            .contains("navController.navigateOnce(\"album/\" + iad1tya.echo.music.viewmodels.AlbumEditions.playerPath(album.id, playerConnection.sourceRoute))"))
        assertTrue(File(root, "app/src/main/kotlin/com/music/echo/ui/menu/YouTubeSongMenu.kt").readText()
            .contains("navController.navigateOnce(\"album/\" + iad1tya.echo.music.viewmodels.AlbumEditions.openId(album.id))"))
    }

    @Test
    fun `row 1286 - Ver todo completes from Spotify's whole discography and Deezer's, only proven his, whatever screen opened it`() {
        // The page's additions come with the very list it opened knowing them; any other opening reads the page's own (kept on the phone).
        assertTrue(source.contains("ArtistSectionBuffer.liveAlbumsArtistId == artistId && ArtistSectionBuffer.additionsKnown && pageShelf"))
        // Review: that very list by browse id AND params — the page's Albums buffers never go with his Singles opened from elsewhere
        // (rows 16 and 292), nor its Singles shelf strip the singles of that list ([singlesShelfIds]); the same for its live albums and views.
        assertTrue(source.contains("private val pageShelf: Boolean = ArtistSectionBuffer.isShelfList(browseId, params)"))
        assertTrue(source.contains("if (artistId != null && pageShelf && ArtistSectionBuffer.liveAlbumsArtistId == artistId) ArtistSectionBuffer.liveAlbums else emptyList()"))
        assertTrue(source.contains("if (artistId != null && pageShelf && ArtistSectionBuffer.liveAlbumsArtistId == artistId) ArtistSectionBuffer.shelfViewCounts else emptyMap()"))
        assertTrue(source.contains("if (artistId != null && pageShelf && ArtistSectionBuffer.liveAlbumsArtistId == artistId) {\n            ArtistSectionBuffer.singlesShelf"))
        val buffer = iad1tya.echo.music.ui.screens.artist.ArtistSectionBuffer
        val (keptId, keptParams) = buffer.shelfBrowseId to buffer.shelfParams
        try {
            // The page opened his Albums (the review's example: his Albums and Singles share the browse id, their params differ).
            buffer.shelfBrowseId = "MPADUCr_iyUANcn9OX_yy9piYoLw"
            buffer.shelfParams = "ggMIegYIARoCAQI%3D"
            assertTrue(buffer.isShelfList("MPADUCr_iyUANcn9OX_yy9piYoLw", "ggMIegYIARoCAQI="))
            assertFalse("his Singles & EP", buffer.isShelfList("MPADUCr_iyUANcn9OX_yy9piYoLw", "ggMIegYIAhoCAQI%3D"))
            assertFalse(buffer.isShelfList("MPADUCother", "ggMIegYIARoCAQI="))
            buffer.shelfBrowseId = "aura_discography_buffer_0"
            buffer.shelfParams = null
            assertTrue(buffer.isShelfList("aura_discography_buffer_0", null))
            assertFalse(buffer.isShelfList("aura_discography_buffer_1", null))
        } finally {
            buffer.shelfBrowseId = keptId
            buffer.shelfParams = keptParams
        }
        val opened = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraArtistScreen.kt").readText()
        assertTrue(opened.contains("ArtistSectionBuffer.shelfParams = section.moreEndpoint?.params"))
        val loaded = source.substringAfter("private suspend fun onItemsLoaded(").substringBefore("holdNamesakes(baseItems, isSinglesSection)")
        assertTrue(loaded.contains("if (!additionsFromPage && !guestList && ownId != null && baseItems.any { it is AlbumItem }) {"))
        // Owner 2026-12-16: read once for the additions and Apple's order of the list ([ArtistExtraSources.appleOrderFor]).
        assertTrue(loaded.contains("val pageExtras = ArtistViewModel.extrasOf(context, ownId)"))
        // The stores' titles: only through the proven read, never a compilation, bounded as iTunes' own.
        val complete = source.substringAfter("private suspend fun buildCompleteDiscography(").substringBefore("val missingAll = itunes")
        assertTrue(complete.contains("async { ArtistViewModel.storeReleases(context, id, artistName, ownTitles) }"))
        assertTrue(complete.contains("val storeReleases = storeAnswer?.releases.orEmpty().filter { it.release.kind != \"COMPILATION\" }"))
        // Review: a store that did not answer, or Spotify cut short, is a degraded run — never cached as a clean list.
        assertTrue(complete.contains("if (storeAnswer != null && !storeAnswer.complete) degraded.set(true)"))
        assertTrue(complete.contains("val itunes = (itunesMeta.map { it.title } + storeTitles).distinct()"))
        val vm = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/ArtistViewModel.kt").readText()
        val stores = vm.substringAfter("internal suspend fun storeReleases(").substringBefore("private suspend fun spotifyDiscographyOf(")
        assertTrue(stores.contains("releases?.takeIf { ArtistExtraSources.provenSameArtist(it.map { release -> release.name }, ownTitles, artistName) }"))
        assertTrue(stores.contains("proven(spotifyRead?.releases)") && stores.contains("proven(deezerRead)"))
        assertTrue(stores.contains("complete = spotifyRead?.complete == true && deezerRead != null,"))
        // Review: each source under its own bound, in parallel — a slow Spotify never costs Deezer's answer.
        assertTrue(stores.contains("val spotify = async { withTimeoutOrNull(ArtistHomonyms.CATALOGUE_WAIT_MS) { spotifyDiscographyOf(context, artistId, artistName) } }"))
        assertTrue(stores.contains("val deezer = async {\n                    withTimeoutOrNull(ArtistHomonyms.CATALOGUE_WAIT_MS) {"))
        // Only a complete read is kept a day.
        assertTrue(vm.contains("if (read.complete) keepSpotifyDiscography(context, artistId, ArtistCompletedData.StoreDiscography(info.spotifyId, read.releases))"))
        // The artist page's own pass never reads the whole discography (battery): only the «Ver todo» lists ask for it.
        val page = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistExtraSources.kt").readText()
        assertFalse(page.contains("fetchDiscography(") || page.contains("storeReleases("))
        assertFalse(vm.substringBefore("companion object").contains("storeReleases(") || vm.substringBefore("companion object").contains("fetchDiscography("))
        val screen = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraArtistScreen.kt").readText()
        assertFalse(screen.contains("storeReleases(") || screen.contains("fetchDiscography("))
    }
}
