package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry rows 1678 / 1679 / 1680, fresh review (2026-12-18). Pinned in source:
 *  - the day mix is named from the songs a shelf shows (hero and shelf, phone and TV), with no field shared between loads, and a slot
 *    left with too few songs after the filters falls back to the hour's part;
 *  - Inicio counts only what was really on screen (each of its shelf kinds reports what is at least half inside it, once nothing
 *    scrolls; nothing per frame), counts the seasonal and community lists as touched, and starts each visit in the last sunk order;
 *  - the time capsule's day cache goes when the history is cleared or Inicio is emptied for a cold start, and a read begun before
 *    never fills it again.
 */
class InicioFreshReviewWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun fn(text: String, head: String) = text.substringAfter(head).substringBefore("\n    }\n")

    @Test
    fun `the day mix is named from what each shelf shows`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        val feed = home.substringAfter("internal fun buildAuraHomeFeed(").substringBefore("return AuraHomeFeed(")
        assertTrue(feed.contains(
            "val named = iad1tya.echo.music.reco.DayMixName.named(mix.slot, mix.songs.filter { it.id !in shown }.distinctBy { it.id }) { it.id }",
        ))
        assertTrue(feed.contains("return shown.claim(named.songs) { it.id }?.let { dayMixClaimed = true; iad1tya.echo.music.reco.DayMixName.Named(named.label, it) }"))
        assertTrue(feed.contains("?: claimDayMix()?.also { heroKind = AuraHeroKind.TIME_OF_DAY; heroDayMix = it }?.songs"))
        assertFalse("the whole mix is never claimed as it is", feed.contains("shown.claim(timeOfDayMix?.songs)"))
        assertTrue(home.contains("heroDayMixLabel = heroDayMix?.label,") && home.contains("dayMixLabel = dayMixShown?.label,"))
        assertTrue(home.contains("val dayMixTitle = auraDayMixTitle(timeOfDayMix, feed.dayMixLabel)"))
        val tv = main("ui/tv/TvHomeScreen.kt")
        assertTrue("the TV hero says it too", tv.contains(
            "val forYouTitle = if (feed.heroKind == AuraHeroKind.TIME_OF_DAY) {\n        iad1tya.echo.music.ui.newui.auraDayMixTitle(timeOfDayMix, feed.heroDayMixLabel)",
        ))
        assertTrue(tv.contains("val dayMixTitle = iad1tya.echo.music.ui.newui.auraDayMixTitle(timeOfDayMix, feed.dayMixLabel)"))
        val vm = main("viewmodels/HomeViewModel.kt")
        val build = fn(vm, "private suspend fun buildTimeOfDayMix(pick: HourFavorites, hour: Int)")
        assertTrue("every song the mix may hold is described", build.contains("dayMixSlot(weekday, part, (pick.songs + pool).distinctBy { it.id })"))
        assertTrue(build.contains("buildTimeOfDayMix(pick.songs, hour, slot, slotPool = if (slot != null) pool else null)"))
        val favorites = fn(vm, "private suspend fun hourFavorites(hour: Int)")
        assertTrue(favorites.indexOf("HourFavorites(bySlot, weekday, part)") < favorites.indexOf("TimeOfDayTaste.topIds("))
        assertEquals("one filter for both", 1, Regex(Regex.escape(".rested(\"timeOfDayHour\")")).findAll(favorites).count())
        // Each KDoc on its own class.
        assertTrue(vm.contains("/** Row 1680: «Tus favoritas de [year]». */\ndata class YearFavorites("))
        assertTrue(vm.contains("the user plays at those hours (row 1622, [iad1tya.echo.music.reco.TimeOfDayTaste]).\n */\ndata class TimeOfDayMix("))
    }

    @Test
    fun `only what was on screen counts, read when a scroll stops`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        val seen = home.substringAfter("internal fun rememberAuraHomeSeen(").substringBefore("\n}\n")
        assertTrue(seen.contains("val sink = LocalAuraHomeSeen.current ?: return Modifier"))
        assertTrue(seen.contains("if (!place.placed || sink.outerScrolling() || scrolling()) {"))
        assertTrue(seen.contains("coords.auraHalfOnScreen() -> ids"))
        // Fresh review 2: rows blocks count their rows on screen; a look waits for things to settle, once, never per frame.
        assertTrue(seen.contains("rows -> coords.auraVisibleRowIds(ids, twoColumnsPx, rowsPadPx)"))
        // the epoch is part of the emitted value, or a move with the same ids would be dropped as equal
        assertTrue(seen.contains("sink.layoutEpoch to visibleIds()"))
        assertTrue(seen.contains("}.collectLatest { look ->"))
        assertTrue(home.contains("positionInWindow().y + padPx, size.height - 2 * padPx, bounds.top, bounds.bottom,"))
        assertTrue(seen.contains("kotlinx.coroutines.delay(AURA_HOME_SEEN_SETTLE_MS)"))
        for (gone in listOf("withFrameNanos", "onGloballyPositioned", "while (")) assertFalse(gone, seen.contains(gone))
        assertTrue(home.contains("iad1tya.echo.music.reco.HomeImpressions.mostlyVisible(it.offset, it.size, info.viewportStartOffset, info.viewportEndOffset)"))
        val sink = home.substringAfter("internal class AuraHomeSeenSink(").substringBefore("\n}\n")
        assertTrue(sink.contains("val fresh = iad1tya.echo.music.reco.HomeImpressions.toCount(countable, seen, counted)"))
        assertTrue(sink.contains("iad1tya.echo.music.reco.HomeImpressions.shown(context, fresh)"))
        // Both Inicios give their shelves the visit's record, phone and TV.
        assertTrue(home.contains("val homeSeen = remember(homeVisit) { AuraHomeSeenSink(context) { listState.isScrollInProgress } }"))
        assertTrue(home.contains("CompositionLocalProvider(LocalAuraHomeSeen provides homeSeen) {\n            LazyColumn("))
        val tv = main("ui/tv/TvHomeScreen.kt")
        assertTrue(tv.contains("CompositionLocalProvider(iad1tya.echo.music.ui.newui.LocalAuraHomeSeen provides homeSeen, LocalTvLargeCards provides true) {"))
        assertTrue("its list is inside", tv.indexOf("LocalAuraHomeSeen provides homeSeen") < tv.indexOf("            LazyColumn(\n                state = listState,"))
        // Every kind of shelf reports what it shows.
        val shelf = home.substringAfter("internal fun AuraShelf(").substringBefore("\n}\n")
        assertTrue(shelf.contains("rememberAuraHomeSeen(listState, { listState.isScrollInProgress }) { listState.auraSeenKeys() }") && shelf.contains(".then(seen)"))
        val pages = main("ui/newui/AuraContent.kt").substringAfter("fun AuraSongPages(").substringBefore("\n}\n")
        assertTrue(pages.contains("iad1tya.echo.music.reco.HomeImpressions.pageIds(rowIds, listState.auraSeenIndexes(), AuraSongPageSize)"))
        assertTrue(pages.contains("seenIds = rowIds,"))
        val columns = main("ui/newui/AuraBitChordArtist.kt").substringAfter("internal fun AuraBitChordSongColumns(").substringBefore("\n}\n")
        assertTrue(columns.contains("HomeImpressions.pageIds(seenIds, listState.auraSeenIndexes(), AURA_BITCHORD_SONGS_PER_COLUMN)"))
        assertTrue(main("ui/newui/AuraAlbumScreen.kt").contains("rememberAuraHomeSeen(gridState, { gridState.isScrollInProgress }) { gridState.auraSeenKeys() }"))
        assertTrue(main("ui/newui/AuraTopPicks.kt").contains("key.removePrefix(\"top_pick_song_\").takeIf { it != key }?.substringAfter('_')"))
        assertTrue(home.contains("songs.drop(carouselState.currentItem).take(largeCards).map { it.id }"))
        assertTrue(home.contains(".then(rememberAuraHomeSeen(communityState, { communityState.isScrollInProgress }) { communityState.auraSeenKeys() })"))
        assertEquals("forgotten favourites and feed rows of the old design", 2,
            Regex(Regex.escape("modifier = rememberAuraHomeSeen(songRows, rows = true) { songRows.map { it.id } }")).findAll(home).count())
        assertTrue(home.contains("LocalAuraSongPagesSeenIds provides newHomeSongs.map { it.id },"))
        for (ids in listOf("listenAgain", "items", "mixSongs")) {
            assertTrue(ids, home.contains("seenIds = $ids.map { it.id }) { index ->"))
        }
        assertEquals(2, Regex(Regex.escape("seenIds = songRows.map { it.id }, itemContent = songRow)")).findAll(home).count())
        assertTrue(main("ui/tv/TvComponents.kt").contains("rememberAuraHomeSeen(rowState, { rowState.isScrollInProgress }) { rowState.auraSeenKeys() }"))
    }

    @Test
    fun `lists opened or played count as touched, and a return starts in the last order`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        val seasonal = home.substringAfter("val playSeasonalList: (YTItem) -> Unit = { item ->").substringBefore("\n    }\n")
        assertTrue(seasonal.contains("HomeImpressions.tapped(context, item.id)"))
        val community = home.substringAfter("HomeSection.FromTheCommunity -> {").substringBefore("is HomeSection.HomePageSection")
        assertEquals("open and play", 2, Regex(Regex.escape("HomeImpressions.tapped(context, item.playlist.id)")).findAll(community).count())
        val tv = main("ui/tv/TvHomeScreen.kt")
        assertTrue(tv.contains("ActionLog.tap(ActionId.TV_HOME_SEASONAL)\n                                iad1tya.echo.music.reco.HomeImpressions.tapped(context, yt.id)"))
        for (screen in listOf(home, tv)) {
            assertTrue(screen.contains("var sunkIds by remember { mutableStateOf(iad1tya.echo.music.reco.HomeImpressions.lastSunk) }"))
        }
        assertTrue(main("reco/HomeImpressions.kt").contains("synchronized(lock) { sunk(loaded(context.applicationContext)) }.also { lastSunk = it }"))
    }

    @Test
    fun `the capsule's cache goes with the history`() {
        val vm = main("viewmodels/HomeViewModel.kt")
        val forget = vm.substringAfter("fun forgetTimeCapsule() {").substringBefore("\n        }\n")
        assertTrue(forget.contains("capsuleGeneration.incrementAndGet()") && forget.contains("capsuleCache = null"))
        val cold = fn(vm, "private fun clearTasteShelvesForColdHome()")
        assertTrue(cold.contains("forgetTimeCapsule()"))
        val watch = fn(vm, "private fun watchOnRepeat()")
        assertTrue(watch.contains("val dropped = last?.let { count < it } == true"))
        assertTrue(watch.contains("forgetTimeCapsule()\n                    loadTimeCapsule()"))
        val load = fn(vm, "private suspend fun loadTimeCapsule()")
        assertTrue(load.contains("val generation = capsuleGeneration.get()"))
        assertTrue(load.contains("synchronized(capsuleLock) { if (capsuleGeneration.get() == generation) capsuleCache = read }"))
        assertTrue(load.contains("if (capsuleGeneration.get() != generation) return"))
        val privacy = main("ui/screens/settings/PrivacySettings.kt")
        assertTrue(privacy.indexOf("iad1tya.echo.music.viewmodels.HomeViewModel.forgetTimeCapsule()") > privacy.indexOf("clearListenHistory()"))
    }

    @Test
    fun `fresh review 2 - the day mix once, its facts from the pool shown, shelves look again after a move`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        val claim = home.substringAfter("fun claimDayMix(): iad1tya.echo.music.reco.DayMixName.Named<Song>? {").substringBefore("\n    }\n")
        assertTrue(claim.contains("if (dayMixClaimed) return null"))
        assertTrue(claim.contains("?.let { dayMixClaimed = true;"))
        assertTrue(home.contains("LaunchedEffect(homeSeen, feed) { homeSeen.layoutChanged() }"))
        // Row 2288: the TV's hero no longer folds, so only a new feed moves its shelves without a scroll.
        assertTrue(main("ui/tv/TvHomeScreen.kt").contains("LaunchedEffect(homeSeen, feed) { homeSeen.layoutChanged() }"))
        assertFalse(main("ui/tv/TvHomeScreen.kt").contains("heroOpen"))
        val vm = main("viewmodels/HomeViewModel.kt")
        assertTrue(vm.contains("buildTimeOfDayMix(pick.songs, hour, slot, slotPool = if (slot != null) pool else null)"))
        assertTrue(vm.contains("val pool = (slotPool ?: (quickPicks.value.orEmpty() +"))
    }
}
