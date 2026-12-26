package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1010 (owner 2026-12-08): the TV search results opened on their last card. With nothing focused on screen the
 * remote comes into the «Todo» list going up or left, and Compose then picks the bottom-right card; it now lands on the first
 * shelf ([TvFocusMemory.top]). Going down from the filters and coming back to a remembered card are unchanged.
 */
class TvSearchResultsFocusGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private val search: String by lazy {
        val f = File(root, "app/src/main/kotlin/com/music/echo/ui/tv/TvSearchScreens.kt")
        assertTrue("TvSearchScreens.kt moved: update this test", f.isFile)
        f.readText()
    }

    @Test
    fun `row 1010 - focus entering Todo from below or the right lands on the first shelf`() {
        val start = search.indexOf("searchFilter == null -> Box(")
        assertTrue("the «Todo» results are wrapped in their entry group", start >= 0)
        val entry = search.substring(start, search.indexOf("LazyColumn(", start))
        assertTrue(entry.contains("requestedFocusDirection == FocusDirection.Up"))
        assertTrue(entry.contains("requestedFocusDirection == FocusDirection.Left"))
        assertTrue(entry.contains("requestedFocusDirection == FocusDirection.Previous"))
        assertTrue(entry.contains("tvRequestFocus(memory.top)"))
        assertTrue(entry.contains(".focusGroup()"))
        assertFalse("going down from the filters keeps Compose's own choice", entry.contains("FocusDirection.Down"))
        // The first shelf actually shown is the one marked as the top.
        assertTrue(search.contains("val firstShown = tvArtistsFirst(summary?.summaries.orEmpty()).indexOfFirst { it.items.isNotEmpty() }"))
        assertTrue(search.contains(".tvTop(memory, index == firstShown)"))
        // A remembered card still wins when coming back (the list's own restorer).
        assertTrue(search.contains("modifier = Modifier.fillMaxSize().focusRequester(memory.fallback).focusRestorer(),"))
    }

    @Test
    fun `row 1010 - the filter grids and a podcasts-only Todo enter on their first card too`() {
        val grid = search.indexOf("val firstGridId = itemsPage?.items?.firstOrNull()?.id")
        assertTrue("the filter grid names its first card", grid >= 0)
        val entry = search.substring(grid, search.indexOf("LazyVerticalGrid(", grid))
        assertTrue(entry.contains("requestedFocusDirection == FocusDirection.Up"))
        assertTrue(entry.contains("requestedFocusDirection == FocusDirection.Left"))
        assertTrue(entry.contains("requestedFocusDirection == FocusDirection.Previous"))
        assertTrue(entry.contains("tvRequestFocus(memory.top)"))
        assertTrue(entry.contains(".focusGroup()"))
        assertTrue(search.contains("modifier = Modifier.tvTop(memory, yt.id == firstGridId),"))
        assertTrue("a Todo with only podcasts marks the podcasts shelf as the top", search.contains(".tvTop(memory, firstShown == -1)"))
    }

    /** Row 2298: podcasts answer from another service, often first; alone in the list they held it, and the remote, at its end. */
    @Test
    fun `row 2298 - the podcasts wait for the results they go under`() {
        val shelf = search.indexOf("item(key = \"tv_result_podcasts\")")
        assertTrue("the podcasts shelf moved: update this test", shelf >= 0)
        val gate = search.substring(search.lastIndexOf("val podcasts = viewModel.podcastResults", shelf), shelf)
        assertTrue(gate.contains("if (summary != null && podcasts.isNotEmpty()) {"))
    }

    /** Row 2299: «los títulos no los quiero recortados»: a card's name and its second line shrink, they never end in «…». */
    @Test
    fun `row 2299 - a card and the results title never cut a name`() {
        val components = File(root, "app/src/main/kotlin/com/music/echo/ui/tv/TvComponents.kt").readText()
        val start = components.indexOf("internal fun TvCard(")
        val card = components.substring(start, components.indexOf("internal fun TvIconPlate(", start))
        assertFalse(card.contains("Ellipsis"))
        assertTrue(card.contains("TvFitText(tile.title, TvType.CardTitle, Modifier.fillMaxWidth().heightIn(max = TvLargeCardTitleHeight), min = 8.sp, lines = 3, align = align)"))
        assertFalse(search.contains("Ellipsis"))
    }

    /** Row 2300: the same rule for the names on the list, artist and player pages. */
    @Test
    fun `row 2300 - the pages' names shrink instead of ending in an ellipsis`() {
        fun tv(name: String) = File(root, "app/src/main/kotlin/com/music/echo/ui/tv/$name.kt").readText()
        val list = tv("TvCollectionScreens")
        assertTrue(list.contains("TvFitText(title, TvType.Title, lines = 3)"))
        assertTrue(list.contains("TvFitText(subtitle, TvType.TrackSubtitle, color = TvColors.OnGroundMuted, lines = 2)"))
        assertTrue("a song's title wraps", list.substringAfter("AuraBadgedTitle(").substringBefore("overflow").contains("maxLines = 3,"))
        assertTrue(tv("TvArtistScreen").contains("TvFitText(name, TvType.Title, lines = 2)"))
        assertTrue(tv("TvNowPlaying").contains("TvFitText(\n                        text = meta.title,"))
    }
}
