package iad1tya.echo.music.ui

import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.ui.newui.PlayerPlaylistRoute
import iad1tya.echo.music.ui.newui.PlayerPlaylistRoute.Door
import java.io.File
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry rows 445, 671 and ROWNE3. Row 445 (owner 2026-10-18) added «Ir a la lista» to the player's hidden artist row; row 671 (owner
 * 2026-11-22) changed WHEN it shows: only while the song is in at least one of the user's playlists, wherever it plays from.
 * Row ROWNE3 (owner 2026-12-06) widened it: the chip stays, and the header's «Reproduciendo desde» opens the list the queue was
 * started from, the user's or not.
 */
class PlayerPlaylistRouteTest {
    private val saved = LocalDateTime.of(2026, 11, 1, 12, 0)

    private fun own(id: String) = PlaylistEntity(id = id, name = id, bookmarkedAt = saved)
    private fun ownUnbookmarked(id: String) = PlaylistEntity(id = id, name = id, bookmarkedAt = null)
    private fun savedYouTube(id: String) = PlaylistEntity(id = id, name = id, browseId = "PL$id", bookmarkedAt = saved)
    private fun removedYouTube(id: String) = PlaylistEntity(id = id, name = id, browseId = "PL$id", bookmarkedAt = null)

    @Test
    fun `your lists are exactly the ones the Library shows`() {
        assertTrue(PlayerPlaylistRoute.isUsersPlaylist(own("a")))
        assertFalse("an unbookmarked local row is not in the Library", PlayerPlaylistRoute.isUsersPlaylist(ownUnbookmarked("a")))
        assertTrue(PlayerPlaylistRoute.isUsersPlaylist(savedYouTube("b")))
        assertFalse("a removed YouTube list is a tombstone, not yours", PlayerPlaylistRoute.isUsersPlaylist(removedYouTube("c")))
        for (generated in listOf("AURA_AI_RECS", "LP_LIKED", "LP_DOWNLOADED")) {
            assertFalse("$generated is generated, not yours", PlayerPlaylistRoute.isUsersPlaylist(own(generated)))
        }
        assertEquals(Door.None, PlayerPlaylistRoute.door(listOf(own("AURA_AI_RECS"), ownUnbookmarked("x"))))
    }

    @Test
    fun `no list of yours means no chip`() {
        assertEquals(Door.None, PlayerPlaylistRoute.door(emptyList()))
        assertEquals("only browsed or removed YouTube lists", Door.None, PlayerPlaylistRoute.door(listOf(removedYouTube("c"), removedYouTube("d"))))
    }

    @Test
    fun `one list opens it, several ask which`() {
        assertEquals(Door.Open("local_playlist/a"), PlayerPlaylistRoute.door(listOf(own("a"), removedYouTube("c"))))
        assertEquals("a saved YouTube list opens its library page", Door.Open("local_playlist/b"), PlayerPlaylistRoute.door(listOf(savedYouTube("b"))))
        // Built once: the entity's default timestamps make two calls unequal.
        val a = own("a")
        val b = savedYouTube("b")
        assertEquals(Door.Choose(listOf(a, b)), PlayerPlaylistRoute.door(listOf(a, removedYouTube("c"), b)))
        assertEquals("the same row twice is one list", Door.Open("local_playlist/a"), PlayerPlaylistRoute.door(listOf(own("a"), own("a"))))
    }

    @Test
    fun `the list the queue was started from has its page, yours or not`() {
        val top = "100"
        assertEquals("local_playlist/abc", PlayerPlaylistRoute.sourceRoute("PL:abc", top))
        assertEquals("a YouTube list never saved still opens", "online_playlist/PLxyz", PlayerPlaylistRoute.sourceRoute("OL:PLxyz", top))
        assertEquals("album/MPREb_1", PlayerPlaylistRoute.sourceRoute("AL:MPREb_1", top))
        assertEquals("artist/UC123", PlayerPlaylistRoute.sourceRoute("AR:UC123", top))
        for (auto in listOf("liked", "downloaded", "exported", "exported_videos")) {
            assertEquals("auto_playlist/$auto", PlayerPlaylistRoute.sourceRoute("AP:$auto", top))
        }
        assertEquals("cache_playlist/cached", PlayerPlaylistRoute.sourceRoute("AP:cached", top))
        assertEquals("«Mi top» at the user's size, whatever the period", "top_playlist/100", PlayerPlaylistRoute.sourceRoute("AP:top:WEEK", top))
    }

    @Test
    fun `no list to go back to means no door`() {
        val top = "50"
        for (none in listOf(null, "", "PL:", "OL:", "AP:taste-mix", "MR:123e4567", "LIB:LIBRARY", "LIB:LIBRARY:NX", "local:music", "AP:LP_LIKED")) {
            assertEquals("$none", null, PlayerPlaylistRoute.sourceRoute(none, top))
        }
    }

    @Test
    fun `the source line opens the queue's list on the phone and the TV`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
        // The radio that carries on after the list drops the shuffle context; the origin is what remembers the list.
        assertTrue(main("playback/PlayerConnection.kt").contains("service.currentShuffleContextId ?: service.radioOriginContextId"))
        val player = main("ui/newui/AuraPlayer.kt")
        assertTrue(player.contains("PlayerPlaylistRoute.sourceRoute(playerConnection.sourceContextId, topSize)"))
        assertTrue("not in Listen Together nor while mirroring another device (row 537)",
            player.contains("listenTogetherRole == RoomRole.NONE && !remoteActive && !queueTitle.isNullOrBlank()"))
        assertTrue("the line names the list it opens",
            player.contains("else -> (if (sourceDoor != null) queueTitle else (mediaMetadata?.album?.title ?: queueTitle))?.takeIf { it.isNotBlank() }"))
        val open = player.substringAfter("ActionLog.tap(ActionId.PLR_SOURCE_LIST)").substringBefore("AuraTechnicalText(")
        assertTrue("row 445: no page stacked on itself", open.contains("sourceDoor?.let { navController.navigateOnce(it) }"))
        assertTrue("row 390: the split player stays open", open.contains("state.collapseAfterNavigate()"))
        assertTrue(player.contains(".unstealableClick(openSource)"))
        val shell = main("ui/tv/TvShell.kt")
        assertTrue(shell.contains("val source = playerConnection?.takeIf { RemotePlayback.target.value == null }"))
        assertTrue(shell.contains("?.let { PlayerPlaylistRoute.sourceRoute(it.sourceContextId, topSize) }"))
        assertTrue(shell.contains("playerState.collapseSoft()\n                    source?.let { navController.navigateOnce(it) }"))
        assertTrue(File(root, "docs/ACTION_LOG_CODES.md").readText().contains("`UI.PLR.SOURCE_LIST`"))
    }

    @Test
    fun `the chip follows the song's lists, not the playing context, and is wired to the player`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val player = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraPlayer.kt").readText()
        assertFalse("the context rule is gone", player.contains("PlayerPlaylistRoute.of("))
        assertTrue(player.contains("database.playlistsContainingSong(meta.id)"))
        assertTrue(player.contains("when (val door = PlayerPlaylistRoute.door(songPlaylists)) {"))
        assertTrue(player.contains("navigateFromPlayer(door.route)"))
        assertTrue(player.contains("showSongPlaylistChooser = true"))
        assertTrue("the chooser lists only your lists", player.contains("items(items = PlayerPlaylistRoute.usersPlaylists(songPlaylists), key = { it.id })"))
        assertTrue("row 445: the chooser does not stack a page on itself", player.contains("navController.navigateOnce(PlayerPlaylistRoute.route(playlist.id))"))
        assertTrue(player.contains("R.string.go_to_playlist"))
        // Row 445: every door out of the player goes through the one helper that does not stack a page on itself.
        assertTrue(player.contains("navigateFromPlayer(\"album/\$browseId\")"))
        assertTrue(player.contains("navigateFromPlayer(\"artist/\$browseId\")"))
        val menu = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraPlayerMenu.kt").readText()
        assertTrue(menu.contains("navController.navigateOnce(\"artist/\$browseId\")"))
        assertTrue(menu.contains("navController.navigateOnce(\"album/\$browseId\")"))
        assertTrue(File(root, "app/src/main/kotlin/com/music/echo/ui/newui/NavigateOnce.kt").readText().contains("fun NavController.navigateOnce"))
        // A reactive Room read (no polling), and no schema change: a plain JOIN over existing tables.
        val dao = File(root, "app/src/main/kotlin/com/music/echo/db/DatabaseDao.kt").readText()
        assertTrue(dao.contains("fun playlistsContainingSong(songId: String): Flow<List<PlaylistEntity>>"))
        for (dir in listOf("values", "values-es", "values-es-rUS")) {
            assertTrue("$dir lacks go_to_playlist", File(root, "app/src/main/res/$dir/strings.xml").readText().contains("name=\"go_to_playlist\""))
        }
    }
}
