package iad1tya.echo.music.ui.screens.artist

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1239 (owner, beta 19: «La sección de cada artista "Aparece en" no la estás llenando como se debe… las comparo con el contenido de
 * Apple Music y las de Spotify y nada que ver. Quiero que las autocompletes de verdad sin poner repetidas»). Source pins of the wiring
 * the pure tests (ArtistExtraSourcesTest, SpotifyArtistInfoTest) cannot see.
 */
class AppearsOnCompletionGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun read(path: String): String {
        val file = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path moved: update this test", file.isFile)
        return file.readText()
    }

    @Test
    fun `Spotify's Aparece en is read page by page, not only the overview's first records`() {
        val info = read("spotify/SpotifyArtistInfo.kt")
        assertTrue(
            info.contains("val appearsOn = allAppearsOn(info.appearsOn, notServed = { (firstFailure as? Spotify.SpotifyException)?.statusCode == 412 })"),
        )
        assertTrue(info.contains("Spotify.artistAppearsOn(id, APPEARS_ON_PAGE, offset).onFailure { if (offset == 0) firstFailure = it }.getOrNull()"))
        // Review M1: a read whose later pages went unanswered is marked partial — never kept on the phone as complete for a day.
        assertTrue(info.contains("failed = false, partial = !appearsOn.complete)"))
        // Second review (M-a): the first page unanswered is final only when Spotify refused the query (412), not on a 429 or the network.
        assertTrue(info.contains("                complete = offset == 0 && notServed()\n"))
        // The old gate read the query only when the overview carried none (it carries the first records alone).
        assertFalse(info.contains("info.appearsOn.isNotEmpty() || Spotify.accessToken == null"))
        // Never a fresh token for it: only the one already in hand.
        assertTrue(info.contains("if (!withAppearsOn || info == null || Spotify.accessToken == null) {"))
        val spotify = read("spotify/Spotify.kt")
        assertTrue(spotify.contains("suspend fun artistAppearsOn(artistId: String, limit: Int = 50, offset: Int = 0): Result<JsonObject> ="))
        assertTrue(spotify.contains("put(\"offset\", offset)"))
        val page = read("viewmodels/ArtistViewModel.kt")
        assertTrue(page.contains("SpotifyArtistInfo.fetch(context, name, withAppearsOn = true)"))
        assertTrue(page.contains("val outcome = earlier?.takeUnless { it.partial }"))
        assertTrue(page.contains("                    if (!it.partial) noteAnswer(PART_SPOTIFY)\n"))
        assertTrue(page.contains("val spotifyRead = spotifyInfoCache[artistId]?.partial == false"))
    }

    @Test
    fun `the stores' guests are capped by Apple's own lookup bound, not 15`() {
        val sources = read("ui/screens/artist/ArtistExtraSources.kt")
        assertTrue(sources.contains("const val MAX_SPOTIFY_APPEARS_ON = AppleMusicArtistPage.LOOKUP_CAP"))
        assertTrue(sources.contains("            if (added.size >= MAX_SPOTIFY_APPEARS_ON) break\n"))
    }

    @Test
    fun `review D2 - the page searches a few guests, after its other matching, never holding its other shelves back`() {
        val sources = read("ui/screens/artist/ArtistExtraSources.kt")
        assertTrue(sources.contains("const val APPEARS_PAGE_BUDGET = 12"))
        // The shelves' signal (similar artists, music videos, Populares, the lists' preload wait for it) never counts the guests.
        assertTrue(sources.contains("val mainLeft = AtomicInteger(releaseWanted.size + liveWanted.size + similarWanted.size)"))
        assertTrue(
            sources.contains("val appearsLeft = appearsWanted.take(appearsBudget.coerceAtLeast(0)).filterNot { appears.containsKey(it.appleId) }"),
        )
        // Launched after the similar artists, each waiting for its turn first.
        val similar = sources.indexOf("        jobs += similarWanted.map { artist ->")
        val guests = sources.indexOf("        jobs += appearsLeft.map { album ->")
        assertTrue(similar in 0 until guests)
        assertTrue(sources.contains("                guestsTurn?.await()\n"))
        val page = read("viewmodels/ArtistViewModel.kt")
        assertTrue(page.contains("appearsBudget = ArtistExtraSources.APPEARS_PAGE_BUDGET,"))
        assertTrue(page.contains("beforeGuests = { awaitGuestsTurn() },"))
        assertTrue(
            page.contains(
                "        withTimeoutOrNull(GUESTS_WAIT_MS) {\n            appleShelvesDone.join()\n            spotifySimilarFirstPass.join()\n" +
                    "            popularOrderDone.join()\n        }",
            ),
        )
        assertTrue(page.contains("            val firstComplete = pass()\n            spotifySimilarFirstPass.complete()\n"))
        // The rest only in «Ver todo», a page at a time, its answers kept a week (restored before any search).
        assertTrue(page.contains("onGuestBacklog = { pending -> offerGuestBacklog(artistId, context, guestStore, name, pending) },"))
        assertTrue(page.contains("ArtistListResolver.backgroundSearches.withPermit {"))
        assertTrue(page.contains("appleMatchMemo.restoreAnswers(guestAnswers.mapValues { it.value.match })"))
        assertTrue(page.contains("guestAnswers = guestAnswersToKeep(id, kept, System.currentTimeMillis()),"))
        val items = read("viewmodels/ArtistItemsViewModel.kt")
        assertTrue(items.contains("onItemsLoaded(artistItemsPage.title, artistItemsPage.items, artistItemsPage.continuation ?: guestMore())"))
        assertTrue(items.contains("continuation = artistItemsContinuationPage.continuation ?: guestMore(),"))
        assertTrue(items.contains("                if (continuation == ArtistGuestBacklog.MORE) {\n                    loadGuestMore()\n"))
        val grid = read("ui/newui/AuraAlbumGridScreens.kt")
        assertTrue(grid.contains("            if (token == ArtistGuestBacklog.MORE) {"))
        assertTrue(grid.contains("val page = section.guestArtistId?.let { ArtistGuestBacklog.next(it) }"))
        assertTrue(
            read("ui/newui/AuraArtistScreen.kt").contains(
                "if (ArtistExtraSources.isRecordsGuestShelf(section) && ArtistGuestBacklog.hasMore(artistId)) {",
            ),
        )
    }

    @Test
    fun `the artist page joins Spotify's Aparece en only from a proven profile and logs counts only`() {
        val page = read("viewmodels/ArtistViewModel.kt")
        assertTrue(page.contains("?.takeIf { ArtistExtraSources.provenSameArtist(ArtistExtraSources.catalogTitles(it), ownTitles, name) }"))
        assertTrue(page.contains("spotifyOwn?.appearsOn.orEmpty(),"))
        assertTrue(page.contains("apple = stores,"))
        assertTrue(page.contains("\"APPEARS_ON apple=%d spotify=%d merged=%d matched=%d\","))
        assertTrue(
            page.contains(
                "appleOwn.appearsOn.size, spotifyOwn?.appearsOn?.size ?: 0, stores.appearsOn.size, resolved.extras.appearsOn.size,",
            ),
        )
    }

    @Test
    fun `Ver todo of Aparece en shows the stores' guests and is never completed as his discography`() {
        val screen = read("ui/newui/AuraArtistScreen.kt")
        // Review D1: his own shelves' additions as before row 1239; the guests only with the guest list (YouTube Music's own, and only
        // for a shelf that has one), never in his Songs / Albums / Singles reopened by «Reproduciendo desde» or the search pane.
        assertTrue(
            screen.contains(
                "ArtistSectionBuffer.appleAdditions = ArtistExtraSources.additionsFor(section.title, artistExtras).takeIf { ownShelf }.orEmpty()",
            ),
        )
        assertTrue(screen.contains("val guestMore = section.moreEndpoint?.takeIf { guestShelf }"))
        assertTrue(screen.contains("guestMore.browseId, guestMore.params, sectionItems.filter { it.id in storeGuests },"))
        assertFalse(screen.contains("guestShelf -> sectionItems.filter { it.id in storeGuests }"))
        val buffer = read("ui/screens/artist/ArtistAlbumsGridScreen.kt")
        assertFalse(buffer.contains("var guestBrowseId"))
        // Review M3: known by browse id AND params, per artist. Second review (B1): compared percent-decoded (YouTube's «%3D», the route's «=»).
        assertTrue(buffer.contains("percentDecoded(browseId) == percentDecoded(this.browseId) && sameParams(params, this.params)"))
        assertTrue(
            buffer.contains("a.takeUnless { it == \"null\" }?.let(::percentDecoded) == b.takeUnless { it == \"null\" }?.let(::percentDecoded)"),
        )
        val items = read("viewmodels/ArtistItemsViewModel.kt")
        assertTrue(items.contains("artistId?.let { ArtistSectionBuffer.guestListOf(it) }?.takeIf { it.isList(browseId, params) }"))
        assertTrue(items.contains("                    if (guestList) guestAdditions else appleAdditions,\n"))
        assertTrue(items.contains("                    if (!guestList) guestList = guestListFromKeptPage()\n"))
        assertTrue(items.contains("        val id = artistId ?: return\n        if (guestList) return\n"))
        assertTrue(items.contains("if (baseItems.any { it is AlbumItem } && !guestList) {\n                        // Key by artist AND browse:"))
    }

    @Test
    fun `second review - the guest list survives a restart, goes on when its end stays in sight, and is known after another shelf`() {
        // D2: the records the page listed are kept with its answers, and a page not matched again offers those left to «Ver todo».
        val page = read("viewmodels/ArtistViewModel.kt")
        assertTrue(page.contains("noteGuestRecords(artistId, guestStore, stores.appearsOn)"))
        assertTrue(page.contains("kept.guestRecords?.let { guestRecordsByArtist.putIfAbsent(id, it) }"))
        assertTrue(page.contains("guestRecords = guestRecordsByArtist[id] ?: kept?.guestRecords,"))
        val cached = page.indexOf("        if (cached != null && !artistExtrasRetryOwed.remove(artistId)) {\n")
        val offer = page.indexOf("page.artist.title.trim().takeIf { it.isNotEmpty() }?.let(::offerKeptGuestBacklog)")
        assertTrue(cached in 0 until offer && offer - cached < 300)
        assertTrue(page.contains(".filter { appleMatchMemo.lookup(ArtistExtraSources.appearsMemoKey(kept.store, it.appleId)) == null }"))
        // D3: the lists' end is watched with their size and next page, so a list that fits the screen asks for the next page.
        val key = "itemsPage?.items?.size, itemsPage?.continuation)"
        val aura = read("ui/newui/AuraArtistItemsScreen.kt")
        assertTrue(aura.contains("Triple(lazyListState.layoutInfo.visibleItemsInfo.any { it.key == \"loading\" }, $key"))
        assertTrue(aura.contains("Triple(lazyGridState.layoutInfo.visibleItemsInfo.any { it.key == \"loading\" }, $key"))
        assertTrue(read("ui/tv/TvArtistItemsScreen.kt").contains("Triple(gridState.layoutInfo.visibleItemsInfo.any { it.key == \"loading\" }, $key"))
        val items = read("viewmodels/ArtistItemsViewModel.kt")
        assertTrue(items.contains("            if (added || !page.more) return\n"))
        // M-c: another shelf of the same artist opened since the restart no longer hides the guest list from «Reproduciendo desde».
        assertTrue(items.contains("        if (ArtistSectionBuffer.guestListOf(id) != null) return false\n"))
        assertFalse(items.contains("if (ArtistSectionBuffer.liveAlbumsArtistId == id || ArtistSectionBuffer.guestListOf(id) != null) return false"))
        assertTrue(items.contains("val kept = ArtistViewModel.sessionPageOf(id)\n"))
    }

    @Test
    fun `third review - Ver todo keeps what it found, a sighting is capped, the kept backlog is the pass's`() {
        // D1: the finds of the kept records (memo answers with an album) come back when the list or the grid is opened again.
        val page = read("viewmodels/ArtistViewModel.kt")
        assertTrue(page.contains("return guestRecordsByArtist[artistId]?.foundIn(appleMatchMemo).orEmpty().filterNot { it.id in placed }"))
        // A record the pass placed (on the shelf, or left out on purpose as one of his own) never comes back through this way.
        assertTrue(page.contains("val placed = artistExtrasCache[artistId]?.appearsOn.orEmpty().mapTo(HashSet()) { it.id }"))
        // ...and what it finds after a restart with no pass is kept on the phone too (only [guestKeys]' answers are written).
        assertTrue(page.contains("noteGuestKeys(artistId, pending.map { ArtistExtraSources.appearsMemoKey(kept.store, it.appleId) })"))
        val items = read("viewmodels/ArtistItemsViewModel.kt")
        assertTrue(
            items.contains(
                "(guestEntry?.additions.orEmpty() + guestEntry?.takeIf { it.records }?.let { guestRule() }?.let { rule -> artistId?.let { ArtistViewModel.guestFindsOf(it, rule) } }.orEmpty())",
            ),
        )
        val screen = read("ui/newui/AuraArtistScreen.kt")
        assertTrue(screen.contains("val guestFinds = guestSections?.let { ArtistViewModel.guestFindsOf(artistId, ArtistViewModel.guestRuleOf(artistId, it)) }.orEmpty()"))
        assertTrue(screen.contains("ArtistExtraSources.withAdditions(gridItems, guestFinds),"))
        // Fourth review: never one the page keeps off its guest shelf — brought back, or found as the list / grid is scrolled.
        assertTrue(page.contains("                .filter(rule::admits)\n"))
        assertTrue(screen.contains("ArtistExtraSources.isRecordsGuestShelf(section),\n                pageSections,\n"))
        assertTrue(screen.contains("val guestSections = pageSections.takeIf { ArtistExtraSources.isRecordsGuestShelf(section) }"))
        assertTrue(screen.contains("                guestSections = guestSections,\n"))
        assertTrue(items.contains("val found = page.found.filterNot { hideExplicit && it.explicit }.filter { rule?.admits(it) != false }"))
        val grid = read("ui/newui/AuraAlbumGridScreens.kt")
        assertTrue(grid.contains("val guestSections: List<ArtistSection>? = ArtistSectionBuffer.guestSections"))
        assertTrue(grid.contains("admits = { !(hideExplicit && it.explicit) && rule?.admits(it) != false },"))
        // Fifth review: the rule is read when used — the page's shelves as drawn plus the releases its pass added since (no snapshot).
        assertTrue(items.contains("return guestEntry?.sections?.let { ArtistViewModel.guestRuleOf(id, it) }"))
        assertTrue(items.contains("        val rule = guestRule()\n        var batches = 0\n"))
        assertTrue(grid.contains("iad1tya.echo.music.viewmodels.ArtistViewModel.guestRuleOf(id, drawn)"))
        assertTrue(page.contains("val own = listOfNotNull(artistExtrasCache[artistId], progressExtras[artistId])"))
        assertTrue(page.contains("                        noteProgressExtras(artistId, partial)\n"))
        // Sixth review: the stores' own releases leave their «Aparece en» before any record is noted, kept, searched or queued.
        val filter = page.indexOf(").let { ArtistExtraSources.withoutOwnStoreGuests(it, name) }")
        assertTrue(filter in 0 until page.indexOf("noteGuestRecords(artistId, guestStore, stores.appearsOn)"))
        assertTrue(filter < page.indexOf("noteGuestKeys(artistId, stores.appearsOn.map {"))
        // Fifth review: the grid goes on past finds it turns away, within the cap, and its end is watched with its size.
        assertTrue(grid.contains("ArtistGuestBacklog.goOn("))
        assertTrue(grid.contains("Triple(nearEnd, continuation, loadingMore) to (if (section.guestArtistId != null) items.size else 0)"))
        // merge keeps its guests off the shelves with the very same rule.
        assertTrue(read("ui/screens/artist/ArtistExtraSources.kt").contains("val appearsOn = extras.appearsOn.filter(GuestShelfRule(out)::admits)"))
        // D2 (rule 7): the list's end in sight runs at most MAX_EMPTY_BATCHES batches with nothing new, then stops.
        val load = items.substring(items.indexOf("    private suspend fun loadGuestMore() {"), items.indexOf("    private suspend fun guestListFromKeptPage()"))
        assertFalse(load.contains("while (true)"))
        assertTrue(load.contains("        while (batches < ArtistGuestBacklog.MAX_EMPTY_BATCHES) {\n"))
        assertTrue(load.contains("val page = ArtistGuestBacklog.next(id, ArtistGuestBacklog.MAX_EMPTY_BATCHES - batches)"))
        assertTrue(load.contains("val more = page.more && (added || batches < ArtistGuestBacklog.MAX_EMPTY_BATCHES)"))
        assertTrue(read("ui/screens/artist/ArtistGuestBacklog.kt").contains("val cap = minOf(maxBatches, MAX_EMPTY_BATCHES)"))
        // M3: the backlog restored from the phone skips what the page's guest shelves show, as the pass does.
        assertTrue(page.contains(".let { ArtistExtraSources.appearsCandidates(it, artistPage?.sections.orEmpty()) }"))
        assertTrue(read("ui/screens/artist/ArtistExtraSources.kt").contains("val appearsWanted = appearsCandidates(apple.appearsOn, sections)"))
    }
}
