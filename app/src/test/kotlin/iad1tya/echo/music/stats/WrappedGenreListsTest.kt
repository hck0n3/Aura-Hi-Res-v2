package iad1tya.echo.music.stats

import iad1tya.echo.music.stats.ListeningStats.ArtistInfo
import iad1tya.echo.music.stats.ListeningStats.Play
import iad1tya.echo.music.stats.ListeningStats.SongInfo
import iad1tya.echo.music.ui.newui.AuraWrappedListPicture
import iad1tya.echo.music.ui.newui.auraWrappedListPicture
import java.io.File
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 967. Owner 2026-12-06: «En tu año en Aura quiero una lista por cada género más escuchado y que esa lista
 * tenga las canciones que más haya escuchado de ese género también». The hub (phone and TV) gets «Tus listas por género»:
 * one list per genre it shows, with that genre's most listened songs, playable, shuffleable and saveable like «Tus canciones
 * más escuchadas»; the genre tiles keep opening the genres story.
 */
class WrappedGenreListsTest {
    private val min = 60_000L

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    private fun code(src: String) = src.lines().filterNot { val t = it.trimStart(); t.startsWith("//") || t.startsWith("*") || t.startsWith("/*") }
        .joinToString("\n") { it.substringBefore("// ") }

    private val genres = listOf("Rock", "Pop", "Jazz", "Latin", "Blues", "Soul", "Funk")

    /** Rock: 55 songs (r1 … r55, rN listened N minutes); every other genre 3 songs, less time the later it comes. */
    private fun summary(): ListeningStats.Summary {
        val songs = HashMap<String, SongInfo>()
        val plays = ArrayList<Play>()
        fun add(id: String, genre: String, minutes: Long, seconds: Int) {
            songs[id] = SongInfo(id, "Song $id", listOf(ArtistInfo("UC_$genre", "Artist $genre")), null, null, seconds, "https://c/$id")
            plays += Play(id, LocalDateTime.of(2026, 3, 1 + seconds % 25, 12, 0), minutes * min)
        }
        for (i in 1..55) add("r$i", "Rock", i.toLong(), 100 + i)
        genres.drop(1).forEachIndexed { g, genre ->
            for (i in 1..3) add("${genre.lowercase()}$i", genre, 100L - g * 10 - i, 300 + g * 10 + i)
        }
        return ListeningStats.summarize(
            ListeningStats.year(2026),
            plays,
            songs,
            genreByArtistName = genres.associate { "artist ${it.lowercase()}" to it },
            limit = WrappedHub.LIST_LIMIT,
        )
    }

    @Test
    fun `one list per genre the hub shows, each with that genre's most listened songs first`() {
        val summary = summary()
        assertEquals(genres, summary.topGenres.map { it.name })
        val lists = WrappedHub.genreLists(summary)
        assertEquals("as many lists as the hub shows genres", genres.take(WrappedBuilder.CARD_TOP), lists.map { it.genre.name })

        val rock = lists.first().songs
        assertEquals("capped like «Tus canciones más escuchadas»", WrappedHub.LIST_LIMIT, rock.size)
        assertEquals("most listened first", (55 downTo 6).map { "r$it" }, rock.map { it.id })
        assertEquals("the genre's own ranking", summary.genreSongs.getValue("rock").take(WrappedHub.LIST_LIMIT), rock.map { it.id })
        assertEquals("rows the list can draw", "Song r55", rock.first().name)
        assertEquals(55 * min, rock.first().playTimeMs)
        for (list in lists.drop(1)) {
            assertEquals(list.genre.name, summary.genreSongs.getValue(list.genre.key), list.songs.map { it.id })
            assertTrue(list.songs.all { it.id.startsWith(list.genre.key) })
        }

        val noPop = summary.copy(genreSongEntries = summary.genreSongEntries - "pop")
        assertFalse("a genre with no song makes no list", WrappedHub.genreLists(noPop).any { it.genre.key == "pop" })
        val unknown = ListeningStats.summarize(ListeningStats.year(2026), listOf(Play("x", LocalDateTime.of(2026, 3, 1, 12, 0), min)), emptyMap())
        assertTrue("no genre known, no list", WrappedHub.genreLists(unknown).isEmpty())
    }

    @Test
    fun `the view model loads, plays and saves each genre list like the top songs, the top songs list unchanged`() {
        val vm = code(main("viewmodels/WrappedViewModel.kt"))
        assertTrue(
            "the genre lists' library rows are loaded with the top songs'",
            vm.contains("val songIds = (summary.topSongs + WrappedHub.genreLists(summary).flatMap { it.songs }).map { it.id }.distinct()"),
        )
        val save = vm.substringAfter("fun saveGenreSongs(genreKey: String, name: String) {").substringBefore("private suspend fun summarize(")
        assertTrue("once per list and visit", save.contains("if (genreKey in _savedGenrePlaylists.value) return"))
        assertTrue("one save at a time per list", save.contains("if (genreKey in savingGenres) return"))
        assertTrue("that genre's own songs", save.contains("WrappedHub.genreLists(summary).firstOrNull { it.genre.key == genreKey }?.songs.orEmpty()"))
        assertTrue("only songs with a library row", save.contains(".filter { it in known }"))
        assertTrue("never an empty playlist", save.contains("if (ids.isEmpty()) return"))
        assertTrue("an Aura list (row 961)", save.contains("id = PlaylistEntity.generateAuraPlaylistId(),"))
        assertTrue("a local list, never a YouTube one", save.contains("isLocal = true,"))
        assertTrue("in the list's order", save.contains("insert(PlaylistSongMap(playlistId = playlist.id, songId = id, position = index))"))
        assertTrue("a failed write is not swallowed", save.contains("database.withTransaction {"))
        assertTrue(
            "saving again on another opening opens the list already saved",
            save.contains("firstOrNull { it.playlist.name == name && it.playlist.isLocal && it.playlist.browseId == null }"),
        )
        assertTrue("«Guardada» only once the row is there", save.contains("database.getPlaylistById(playlist.id)?.id"))
        assertTrue(save.contains("if (stored != null) _savedGenrePlaylists.update { it + (genreKey to stored) }"))
        assertTrue("logs the class name only", save.contains("Timber.w(\"Wrapped genre save failed: %s\", e.javaClass.simpleName)"))
        val top = vm.substringAfter("fun saveTopSongs(name: String) {").substringBefore("fun saveGenreSongs(")
        assertTrue("the top songs list keeps its own save", top.contains("if (_savedPlaylistId.value != null) return"))
        assertTrue(top.contains("val ids = summary.topSongs.map { it.id }.filter { it in known }"))
    }

    @Test
    fun `the phone hub shows the lists after the top songs and opens each in the list page`() {
        val screen = code(main("ui/newui/AuraWrappedScreen.kt"))
        val songs = screen.indexOf("item(key = \"wrapped_hub_songs\"")
        val lists = screen.indexOf("item(key = \"wrapped_hub_genre_lists\", contentType = \"wrapped_hub_shelf\")")
        val artists = screen.indexOf("item(key = \"wrapped_hub_artists\"")
        assertTrue("right after the top songs shelf", songs in 0 until lists && lists < artists)
        assertTrue(screen.contains("AuraSectionHeader(title = stringResource(R.string.wrapped_genre_lists))"))
        assertTrue("one card per list", screen.contains("items(genreLists, key = { \"genre_list_\" + it.genre.key }) { list ->"))
        // Row 1237: its ONE cover, the genre's own first one (nothing fetched), in the frame every list Aura makes wears.
        assertTrue("its cover from the genre's own covers", screen.contains("cover = auraWrappedListPicture(list.songs, summary.genreCovers[list.genre.key]),"))
        val pick = screen.substringAfter("internal fun auraWrappedListPicture(").substringBefore("\n}\n")
        assertTrue("nothing fetched", pick.contains("genreCovers.orEmpty().firstOrNull { it.isNotBlank() }?.let { return AuraWrappedListPicture(it, null) }"))
        assertTrue("a card opens its list", screen.contains("ActionLog.tap(ActionId.WRAPPED_LIST_OPEN)\n                                openGenre = it"))
        assertTrue("the same list page as the top songs", screen.contains("entries = genreList.songs,"))
        assertEquals(2, Regex("""AuraWrappedTopSongs\(\n""").findAll(screen).count())
        assertTrue("its own save", screen.contains("onSave = { name -> viewModel.saveGenreSongs(key, name) },"))
        assertTrue("then opens what was saved", screen.contains("onOpenSaved = { savedGenrePlaylists[key]?.let { navController.navigateOnce(\"local_playlist/\$it\") } },"))
        assertTrue("Back closes the list before the screen", screen.contains("BackHandler {\n                            ActionLog.tap(ActionId.WRAPPED_LIST_CLOSE)\n                            openGenre = null"))
        assertTrue("the genre tiles still open the genres story", screen.contains("onStories(WrappedHub.storyIndex(cards, WrappedHub.Tile.TOP_GENRES))"))
        assertTrue("the top songs list is unchanged", screen.contains("entries = summary.topSongs,\n                            songs = songs,\n                            saved = savedPlaylistId != null,"))

        val page = code(main("ui/newui/AuraWrappedTopSongs.kt"))
        assertTrue("the list's cover takes the genre's cover", page.contains("AuraWrappedListCover(title = title, cover = cover, size = 220.dp)"))
        assertTrue("the genre's page passes it", screen.contains("cover = auraWrappedListPicture(genreList.songs, summary.genreCovers[genreList.genre.key]),"))
        assertTrue("any other list: its first song's", page.contains("val listCover = cover ?: auraWrappedListPicture(entries)"))
    }

    @Test
    fun `a list's one picture is its genre's first cover, else its first song's with that song's id`() {
        fun e(id: String, thumb: String?) = ListeningStats.Entry(key = id, id = id, name = id, subtitle = null, thumbnailUrl = thumb, playTimeMs = 0, plays = 0)
        val songs = listOf(e("aaaaaaaaaaa", null), e("bbbbbbbbbbb", "https://lh3.googleusercontent.com/b"), e("ccccccccccc", "https://lh3.googleusercontent.com/c"))
        assertEquals(AuraWrappedListPicture("https://g/1", null), auraWrappedListPicture(songs, listOf(" ", "https://g/1")))
        assertEquals("row 1237 review: its song's id, for row 1003's fallback", AuraWrappedListPicture("https://lh3.googleusercontent.com/b", "bbbbbbbbbbb"), auraWrappedListPicture(songs, emptyList()))
        assertEquals("no picture stored: the song's id still finds its YouTube one", AuraWrappedListPicture(null, "aaaaaaaaaaa"), auraWrappedListPicture(listOf(e("aaaaaaaaaaa", ""))))
        assertEquals(AuraWrappedListPicture(null, null), auraWrappedListPicture(emptyList()))
        assertEquals("Lista", AuraWrappedListPicture(null, null).seed("Lista"))
        assertEquals("aaaaaaaaaaa", AuraWrappedListPicture(null, "aaaaaaaaaaa").seed("Lista"))
    }

    @Test
    fun `the TV page has the same lists, in the TV list page, through the phone page's queue`() {
        val tv = code(main("ui/tv/TvWrappedScreen.kt"))
        val songs = tv.indexOf("item(key = \"tv_wrapped_songs\")")
        val lists = tv.indexOf("item(key = \"tv_wrapped_genre_lists\")")
        val artists = tv.indexOf("item(key = \"tv_wrapped_artists\")")
        assertTrue("right after the top songs shelf", songs in 0 until lists && lists < artists)
        assertTrue(tv.contains("TvWrappedShelf(title = stringResource(R.string.wrapped_genre_lists)) {"))
        assertTrue("a card per list, remembered by the remote", tv.contains("key = \"genre_list_\" + list.genre.key,"))
        assertTrue(tv.contains("onClick = { onOpenGenreList(list.genre.key) },"))
        assertTrue("the TV list page", tv.contains("entries = genreList.songs,"))
        assertTrue(tv.contains("onSave = { name -> viewModel.saveGenreSongs(key, name) },"))
        assertTrue(tv.contains("cover = auraWrappedListPicture(genreList.songs, summary.genreCovers[genreList.genre.key]),"))
        assertTrue("its card wears the lists' frame", tv.contains("generated = auraWrappedListFrame(stringResource(R.string.wrapped_genre_list, list.genre.name, periodLabel)),"))
        assertTrue(tv.contains("cover = { size -> AuraWrappedListCover(title = title, cover = listCover, size = size) },"))
        assertTrue("Back closes the list before the page", tv.contains("BackHandler {\n                            ActionLog.tap(ActionId.WRAPPED_LIST_CLOSE)\n                            openGenre = null"))
        assertTrue("the list page's queue is the phone page's", tv.contains("val play = rememberAuraWrappedPlay(title = title, entries = entries, songs = songs)"))
        assertFalse("never a queue of its own", tv.contains("ListQueue(") || tv.contains("playQueue("))
        assertEquals("the page and the list each land the remote", 2, Regex("""memory\.RestoreFocus\(ready = true\)""").findAll(tv).count())
        assertTrue("the genre tiles still open the genres story", tv.contains("onStories(WrappedHub.storyIndex(cards, WrappedHub.Tile.TOP_GENRES))"))
    }
}
