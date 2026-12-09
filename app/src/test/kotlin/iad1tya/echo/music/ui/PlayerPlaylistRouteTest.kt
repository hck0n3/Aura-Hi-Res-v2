package iad1tya.echo.music.ui

import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.ui.newui.PlayerPlaylistRoute
import iad1tya.echo.music.ui.newui.PlayerPlaylistRoute.Door
import iad1tya.echo.music.ui.newui.sameQueryRoute
import iad1tya.echo.music.playback.queues.ListQueue
import kotlinx.coroutines.runBlocking
import iad1tya.echo.music.extensions.toPersistQueue
import iad1tya.echo.music.extensions.toQueue
import iad1tya.echo.music.models.PersistQueue
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.File
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry rows 445, 671 and 995. Row 445 (owner 2026-10-18) added «Ir a la lista» to the player's hidden artist row; row 671 (owner
 * 2026-11-22) changed WHEN it shows: only while the song is in at least one of the user's playlists, wherever it plays from.
 * Row 995 (owner 2026-12-06) widened it: the chip stays, and the header's «Reproduciendo desde» opens the list the queue was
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

    /** The database as [PlayerPlaylistRoute.sourceRoute] sees it: [existing] local rows, [saved] YouTube lists by browseId. */
    private class FakeLookup(
        val existing: Set<String> = emptySet(),
        val saved: Map<String, PlayerPlaylistRoute.SavedList> = emptyMap(),
    ) : PlayerPlaylistRoute.Lookup {
        override suspend fun playlistExists(id: String) = id in existing
        override suspend fun savedPlaylistFor(browseId: String) = saved[browseId]
    }

    private fun savedList(id: String, songCount: Int = 12, remoteSongCount: Int? = 12, isEditable: Boolean = false) =
        PlayerPlaylistRoute.SavedList(id, isEditable, songCount, remoteSongCount)

    private fun source(contextId: String?, explicit: String? = null, top: String = "50", lookup: FakeLookup = FakeLookup()) =
        runBlocking { PlayerPlaylistRoute.sourceRoute(explicit, contextId, top, lookup) }

    @Test
    fun `the list the queue was started from has its page, yours or not`() {
        assertEquals("local_playlist/abc", source("PL:abc", lookup = FakeLookup(existing = setOf("abc"))))
        assertEquals("a YouTube list never saved still opens", "online_playlist/PLxyz", source("OL:PLxyz"))
        assertEquals("a saved YouTube list opens its library page, like «Ir a la lista» (works offline)",
            "local_playlist/row1", source("OL:PLxyz", lookup = FakeLookup(saved = mapOf("PLxyz" to savedList("row1")))))
        assertEquals("album/MPREb_1", source("AL:MPREb_1"))
        // Row 1039 (review 7): as itself only when the user had opened it so («Otras versiones»); every album play sets `AL:`.
        // Review 8: that choice is carried by the queue itself (its saved route), not remembered apart.
        val asIs = iad1tya.echo.music.viewmodels.AlbumEditions.asIsSourceRoute("MPREb_asIs")
        assertEquals("album/MPREb_asIs?asIs=true", source("AL:MPREb_asIs", explicit = asIs))
        // …and it survives a restart: an album radio started as itself is saved and restored with its page.
        val savedAlbum = iad1tya.echo.music.playback.queues.YouTubeAlbumRadio("OLAK5row1039", contextId = "AL:MPREb_asIs", sourceRoute = asIs)
            .toPersistQueue(title = "T", items = emptyList(), mediaItemIndex = 0, position = 0L, sourceRoute = asIs)
        val backAlbum = ObjectInputStream(ByteArrayInputStream(
            ByteArrayOutputStream().also { out -> ObjectOutputStream(out).use { it.writeObject(savedAlbum) } }.toByteArray(),
        )).use { it.readObject() as PersistQueue }
        assertEquals(asIs, (backAlbum.toQueue() as ListQueue).sourceRoute)
        assertEquals("artist/UC123", source("AR:UC123"))
        for (auto in listOf("liked", "downloaded", "exported", "exported_videos")) {
            assertEquals("auto_playlist/$auto", source("AP:$auto"))
        }
        assertEquals("cache_playlist/cached", source("AP:cached"))
        assertEquals("«Mi top» at the user's size, whatever the period", "top_playlist/100", source("AP:top:WEEK", top = "100"))
        val external = "artist/aura_discovery/items?browseId=artist_section_buffer_playlist&params=sp~-~37i9dQZF1DZ06evO4tYhX2"
        assertEquals("a list of another platform: the page it was played from", external, source(null, explicit = external))
        assertEquals("the explicit page wins over the context", external, source("PL:abc", explicit = external, lookup = FakeLookup(existing = setOf("abc"))))
    }

    @Test
    fun `a saved YouTube list whose songs were never fetched opens online, as in the Library`() {
        // H3: the Library's rule (AuraLibraryTabs.kt): not editable, no local songs, and YouTube says it has some.
        assertEquals("online_playlist/PLxyz", source("OL:PLxyz", lookup = FakeLookup(saved = mapOf("PLxyz" to savedList("row1", songCount = 0)))))
        assertEquals("an empty list is empty online too", "local_playlist/row1",
            source("OL:PLxyz", lookup = FakeLookup(saved = mapOf("PLxyz" to savedList("row1", songCount = 0, remoteSongCount = 0)))))
        assertEquals("count unknown: online, as the Library", "online_playlist/PLxyz",
            source("OL:PLxyz", lookup = FakeLookup(saved = mapOf("PLxyz" to savedList("row1", songCount = 0, remoteSongCount = null)))))
        assertEquals("an editable list is always local", "local_playlist/row1",
            source("OL:PLxyz", lookup = FakeLookup(saved = mapOf("PLxyz" to savedList("row1", songCount = 0, isEditable = true)))))
        val library = File(generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile },
            "app/src/main/kotlin/com/music/echo/ui/newui/AuraLibraryTabs.kt").readText()
        assertTrue("the Library rule this copies is still the Library's",
            library.contains("if (!playlist.playlist.isEditable &&\n                        playlist.songCount == 0 &&\n                        playlist.playlist.remoteSongCount != 0"))
    }

    @Test
    fun `the source page survives a restart and an undo`() {
        // H4: the explicit page (a list of another platform, or none for another device's queue) is saved with the queue.
        val external = "artist/aura_discovery/items?browseId=artist_section_buffer_playlist&params=sp~-~37i9"
        for (route in listOf(external, ListQueue.NO_SOURCE_ROUTE)) {
            val saved = ListQueue(title = "T", items = emptyList(), contextId = "OL:PL1", sourceRoute = route)
                .toPersistQueue(title = "T", items = emptyList(), mediaItemIndex = 0, position = 0L, sourceRoute = route)
            val back = ObjectInputStream(ByteArrayInputStream(
                ByteArrayOutputStream().also { out -> ObjectOutputStream(out).use { it.writeObject(saved) } }.toByteArray(),
            )).use { it.readObject() as PersistQueue }
            assertEquals(route, (back.toQueue() as ListQueue).sourceRoute)
            assertEquals("OL:PL1", back.toQueue().contextId)
        }
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
        assertTrue(main("playback/MusicService.kt").contains("position = player.currentPosition,\n                sourceRoute = queueSourceRoute,\n            )"))
        val undo = main("playback/DismissedQueueUndo.kt")
        assertTrue(undo.contains("sourceRoute = service.queueSourceRoute,") && undo.contains("sourceRoute = snap.sourceRoute,"))
    }

    @Test
    fun `no list to go back to means no door`() {
        for (none in listOf(null, "", "PL:", "OL:", "AP:taste-mix", "MR:123e4567", "LIB:LIBRARY", "LIB:LIBRARY:NX", "local:music", "AP:LP_LIKED")) {
            assertEquals("$none", null, source(none))
        }
        assertEquals("a list deleted since", null, source("PL:gone"))
        assertEquals("another device's queue (row 602: its PL: ids are its own)", null,
            source("PL:abc", explicit = ListQueue.NO_SOURCE_ROUTE, lookup = FakeLookup(existing = setOf("abc"))))
    }

    @Test
    fun `the door shows only for the queue this player shows, with a title to name it`() {
        assertTrue(PlayerPlaylistRoute.sourceDoorShown(inRoom = false, mirroringAnotherDevice = false, queueTitle = "Mi lista"))
        assertFalse("Listen Together", PlayerPlaylistRoute.sourceDoorShown(inRoom = true, mirroringAnotherDevice = false, queueTitle = "Mi lista"))
        assertFalse("another device (row 537)", PlayerPlaylistRoute.sourceDoorShown(inRoom = false, mirroringAnotherDevice = true, queueTitle = "Mi lista"))
        assertFalse("a queue still loading has no title", PlayerPlaylistRoute.sourceDoorShown(inRoom = false, mirroringAnotherDevice = false, queueTitle = null))
        assertFalse(PlayerPlaylistRoute.sourceDoorShown(inRoom = false, mirroringAnotherDevice = false, queueTitle = " "))
    }

    @Test
    fun `a page with a query is recognised so the door does not stack it on itself`() {
        // Row 445 for the list pages of another platform: `navigateOnce` compares the screen's own arguments.
        val pattern = "artist/{artistId}/items?browseId={browseId}&params={params}"
        val args = mapOf("artistId" to "aura_discovery", "browseId" to "artist_section_buffer_playlist", "params" to "sp~-~37i9")
        val here = "artist/aura_discovery/items?browseId=artist_section_buffer_playlist&params=sp~-~37i9"
        assertTrue(sameQueryRoute(pattern, args::get, here))
        assertFalse(sameQueryRoute(pattern, args::get, here.replace("37i9", "99")))
        val yt = mapOf("artistId" to "UC1", "browseId" to "MPAD", "params" to "ggM=")
        assertTrue("encoded values", sameQueryRoute(pattern, yt::get, "artist/UC1/items?browseId=MPAD&params=ggM%3D"))
        assertTrue("an empty argument is no argument", sameQueryRoute(pattern, mapOf("artistId" to "UC1", "browseId" to "MPAD")::get, "artist/UC1/items?browseId=MPAD"))
    }

    @Test
    fun `the source line opens the queue's list on the phone and the TV`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
        // The origin is set with every new queue (playQueue and both adopt functions) and outlives the radio that follows the list.
        val connection = main("playback/PlayerConnection.kt")
        assertTrue(connection.contains("get() = runCatching { service.radioOriginContextId }.getOrNull()"))
        assertTrue(connection.contains("get() = runCatching { service.queueSourceRoute }.getOrNull()"))
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("radioOriginContextId = queue.contextId\n        queueSourceRoute = (queue as? ListQueue)?.sourceRoute"))
        val adopt = service.substringAfter("fun adoptDirectQueue(").substringBefore("currentQueue = ListQueue(")
        assertTrue("an adopted queue (Listen Together, «a continuación») drops the previous list", adopt.contains("queueSourceRoute = null"))
        assertTrue("…and its no-repeat bucket (row 102)", adopt.contains("shuffleContextId = contextId"))
        // H1: songs added to an empty player (the queue closed by swiping the player away) bring back no title nor door.
        val add = service.substringAfter("fun addToQueue(items: List<MediaItem>) {").substringBefore("player.addMediaItems(items)")
        assertTrue(add.contains("if (player.mediaItemCount == 0) {\n            queueTitle = null\n            queueSourceRoute = ListQueue.NO_SOURCE_ROUTE\n        }"))
        // H2: an autoplay chip replaces the continuation: the line names its radio, with no door to the list.
        assertTrue(service.substringAfter("fun selectAutoplayChip(").contains("currentQueue = chipQueue\n                // Row 995: the tail is now the chip's radio, named by its title — no door to the list it replaced.\n                queueSourceRoute = ListQueue.NO_SOURCE_ROUTE"))
        assertTrue("another device's queue opens no page (row 602)",
            main("devicesync/DeviceSyncEngine.kt").contains("contextId = state.contextId, sourceRoute = ListQueue.NO_SOURCE_ROUTE)"))
        // Lists of another platform carry their page, without a shuffle memory.
        val vm = main("viewmodels/ArtistItemsViewModel.kt")
        assertTrue(vm.contains("listKey != null -> \"artist/\$artistId/items?browseId=\$browseId&params=\${listKey.value}\""))
        assertTrue(vm.contains("isSongPlaylist || browseId.startsWith(ArtistSectionBuffer.DISCOGRAPHY_BUFFER_BROWSE_ID) -> null"))
        val external = main("ui/newui/AuraExternalListScreen.kt")
        assertEquals(2, Regex("""sourceRoute = viewModel\.sourceRoute""").findAll(external).count())
        assertTrue(external.contains("startShuffled = true,\n            sourceRoute = sourceRoute,"))
        assertTrue(main("ui/newui/AuraArtistItemsScreen.kt").contains("sourceRoute = sourceRoute,"))
        assertFalse("no shuffle memory for them", external.contains("contextId ="))
        assertTrue(main("ui/newui/NavigateOnce.kt").contains("return sameQueryRoute(pattern, { name -> args.get(name)?.toString() }, route)"))
        val player = main("ui/newui/AuraPlayer.kt")
        assertTrue(player.contains("val sourceRoute by produceState<String?>(null, queueWindowsForShuffle, topSize) {"))
        assertTrue(player.contains("playerConnection.sourceRoute, playerConnection.sourceContextId, topSize, PlayerPlaylistRoute.DatabaseLookup(database),"))
        assertTrue(player.contains("PlayerPlaylistRoute.sourceDoorShown(listenTogetherRole != RoomRole.NONE, remoteActive, queueTitle)"))
        assertTrue("the line names the list it opens",
            player.contains("else -> (if (sourceDoor != null) queueTitle else (mediaMetadata?.album?.title ?: queueTitle))?.takeIf { it.isNotBlank() }"))
        val open = player.substringAfter("ActionLog.tap(ActionId.PLR_SOURCE_LIST)").substringBefore("AuraTechnicalText(")
        assertTrue("row 445: no page stacked on itself", open.contains("sourceDoor?.let { navController.navigateOnce(it) }"))
        assertTrue("row 390: the split player stays open", open.contains("state.collapseAfterNavigate()"))
        assertTrue(player.contains(".unstealableClick(openSource)"))
        // H5: the line keeps beta3's size with or without the door — no padding, no clip.
        val line = player.substringAfter("text = contextLine,").substringBefore("// Row 537: above the cover")
        assertTrue(line.contains(".clickable(role = Role.Button, onClick = openSource),\n                        )"))
        assertFalse(line.contains(".padding(") || line.contains(".clip("))
        val shell = main("ui/tv/TvShell.kt")
        assertTrue(shell.contains("inRoom = listenTogetherManager?.role?.value.let { it != null && it != RoomRole.NONE },"))
        assertTrue(shell.contains("mirroringAnotherDevice = RemotePlayback.target.value != null,"))
        assertTrue(shell.contains("queueTitle = it.queueTitle.value,"))
        assertTrue(shell.contains("PlayerPlaylistRoute.sourceRoute(explicitRoute, contextId, topSize, PlayerPlaylistRoute.DatabaseLookup(database))\n                                ?.let { navController.navigateOnce(it) }"))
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
