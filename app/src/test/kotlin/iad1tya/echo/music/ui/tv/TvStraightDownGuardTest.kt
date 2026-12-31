package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2377 (owner 2026-12-31): with the player closed, Down from the top bar went to the cover's column and, on an
 * album or a list, never reached the songs. Down leads to the songs, videos or cards on every page of the TV.
 */
class TvStraightDownGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun tv(name: String) = File(root, "app/src/main/kotlin/com/music/echo/ui/tv/$name.kt").readText()

    @Test
    fun `row 2377 - Down from the top bar lands on the page's music`() {
        val entry = tv("TvStraightDown").substringAfter("internal fun Modifier.tvDownTo(music").substringBefore("internal fun Modifier.tvBesideMusic(")
        assertTrue(entry.contains("requestedFocusDirection == FocusDirection.Down && active()) music.request()"))
        for (page in listOf("TvCollectionScreens", "TvArtistScreen", "TvLibraryScreen", "TvHomeScreen", "TvNovedadesScreen", "TvSearchScreens")) {
            assertTrue("$page: the page sends Down to its music", tv(page).contains(".tvDownTo(memory.music)"))
        }
        for (page in listOf("TvCollectionScreens", "TvArtistScreen", "TvLibraryScreen", "TvHomeTop", "TvNovedadesScreen", "TvSearchScreens")) {
            assertTrue("$page: its music is marked", tv(page).contains(".tvMusic(memory.music)"))
        }
    }

    @Test
    fun `row 2377 - the column with the cover never holds the remote`() {
        val column = tv("TvStraightDown").substringAfter("internal fun Modifier.tvBesideMusic(")
        assertTrue(column.contains("moved && !walk.left || memory.music.request()"))
        assertTrue(column.contains("if (requestedFocusDirection == FocusDirection.Left && !(walk.fromChips && chips != null && tvRequestFocus(chips.first))) tvRequestFocus(memory.play.requester)"))
        assertTrue(column.contains("(to.top >= from.bottom || to.bottom <= from.top)) memory.music.request()"))
        assertTrue(tv("TvCollectionScreens").contains(".tvBesideMusic(memory)"))
        assertTrue(tv("TvArtistScreen").contains(".tvBesideMusic(memory, chips)"))
        assertTrue(column.contains("if (memory.play.hasFocus && memory.music.request()) return@onKeyEvent true"))
        assertTrue(tv("TvComponents").contains("if (place != null) Modifier.tvMusic(place) else Modifier"))
        assertEquals("every list's play", 4, Regex("place = memory.play,").findAll(tv("TvCollectionScreens")).count())
        assertTrue(tv("TvArtistScreen").contains("place = memory.play,"))
    }

    @Test
    fun `row 2377 - a list that starts with chips still opens on its first song`() {
        for (page in listOf("TvHistoryScreen", "TvLocalSongsScreen", "TvAutoListScreens")) {
            assertTrue(page, tv(page).contains(".tvFirstSong(memory.music, "))
        }
    }

    @Test
    fun `row 2377 - an artist's chip takes the remote to its shelf`() {
        val artist = tv("TvArtistScreen")
        assertTrue(artist.contains("openChip(sectionKeys[shelf.index], i, scroll)"))
        assertTrue(artist.contains("if (!chips.hasFocus || focusedChip[0] != position || shelfPlaces[shelfKey]?.request() == true) return@launch"))
        assertTrue(artist.contains(".tvMusic(shelfPlaces.getOrPut(sectionKeys[shelf.index]) { TvMusicTarget() })"))
    }

    @Test
    fun `row 2377 - closing the player gives the remote back to the page's music`() {
        assertTrue(tv("TvNowPlaying").contains("snapshotFlow { open }.drop(1).collect { if (!it) currentOnClosed() }"))
        val shell = tv("TvShell")
        assertTrue(shell.contains("if (!focus.onScreens) runCatching { focus.screens.requestFocus(FocusDirection.Down) }"))
        assertTrue(shell.contains(".focusRequester(focus.screens)"))
        val activity = File(root, "app/src/main/kotlin/com/music/echo/MainActivity.kt").readText()
        assertTrue(activity.contains(".then(if (tvTopBar) Modifier.tvScreensReturn(tvShellFocus) else Modifier)"))
    }
}
