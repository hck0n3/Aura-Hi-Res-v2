package iad1tya.echo.music.dislike

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** «Mejorar lista»: a song, artist or album marked «No me gusta» is never suggested for a playlist. */
class DislikeMatchTest {
    private val d = DislikeStore.Disliked(songs = setOf("s1"), artists = setOf("UCa"), albums = setOf("MPREb1"))

    @Test
    fun `the song, any of its artists or its album is enough`() {
        assertTrue(DislikeMatch.isDisliked(d, "s1", emptyList(), null))
        assertTrue(DislikeMatch.isDisliked(d, "s2", listOf("UCb", "UCa"), null))
        assertTrue(DislikeMatch.isDisliked(d, "s2", listOf(null), "MPREb1"))
        assertFalse(DislikeMatch.isDisliked(d, "s2", listOf("UCb", null), "MPREb2"))
        assertFalse(DislikeMatch.isDisliked(DislikeStore.Disliked(), "s1", listOf("UCa"), "MPREb1"))
    }

    @Test
    fun `a stored song without an album relation is matched by its own albumId`() {
        val song = iad1tya.echo.music.db.entities.Song(
            song = iad1tya.echo.music.db.entities.SongEntity(id = "s9", title = "T", albumId = "MPREb1"),
            artists = emptyList(),
            album = null,
        )
        assertTrue(DislikeMatch.isDisliked(d, song))
        assertFalse(DislikeMatch.isDisliked(d, song.copy(song = song.song.copy(albumId = "MPREb2"))))
    }

    @Test
    fun `every stored-song check reads the album fallback`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        fun src(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
        assertTrue(src("viewmodels/LocalPlaylistViewModel.kt").contains("fun isDisliked(song: Song) = iad1tya.echo.music.dislike.DislikeMatch.isDisliked(disliked, song)"))
        assertTrue(src("reco/WeeklyDiscoveryWorker.kt").contains("= DislikeMatch.isDisliked(disliked, song)"))
        assertTrue(src("reco/AutoRecoPlaylistWorker.kt").contains("iad1tya.echo.music.dislike.DislikeMatch.isDisliked(d, this)"))
    }

    /** Row 966 (owner 2026-12-06): «No recomendar» on a Novedades card left the release there; it must go now and for good. */
    @Test
    fun `966 a release hidden with No recomendar leaves Novedades, Home and the notification`() {
        fun release(artistId: String = "") = iad1tya.echo.music.db.entities.ReleaseRadarItem(
            id = "artist|title", artistId = artistId, title = "t", artist = "a", type = "album",
            releaseDate = java.time.LocalDateTime.of(2026, 12, 6, 0, 0), source = "spotify", playId = "MPREb_new",
        )
        // The Novedades album card's id is the row's playId (the browseId); the row's own id is a dedupe key.
        assertTrue(DislikeMatch.isDisliked(DislikeStore.Disliked(albums = setOf("MPREb_new")), release()))
        assertTrue(DislikeMatch.isDisliked(DislikeStore.Disliked(albums = setOf("artist|title")), release()))
        assertTrue(DislikeMatch.isDisliked(DislikeStore.Disliked(songs = setOf("MPREb_new")), release()))
        assertTrue(DislikeMatch.isDisliked(DislikeStore.Disliked(artists = setOf("UCa")), release(artistId = "UCa")))
        assertFalse(DislikeMatch.isDisliked(DislikeStore.Disliked(artists = setOf("UCa")), release()))
        assertFalse(DislikeMatch.isDisliked(d, release(artistId = "UCb")))
        assertFalse(
            "«Menos de esto» is a demotion, not a drop",
            DislikeMatch.isDisliked(DislikeStore.Disliked(softSongs = setOf("MPREb_new"), softArtists = setOf("UCa")), release(artistId = "UCa")),
        )
        // Everything left hidden: «Estás al día», not «Aún no hay novedades».
        val rows = listOf(release())
        val left = rows.filterNot { DislikeMatch.isDisliked(DislikeStore.Disliked(albums = setOf("MPREb_new")), it) }
        assertTrue(iad1tya.echo.music.releaseradar.ReleaseRadarRetention.caughtUp(rows, left, hadReleases = false))

        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        fun src(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
        // One live filter for every radar screen: phone and TV Novedades (NovedadesViewModel) and the classic radar screen. It runs
        // after the «shown this visit» exception (a hidden card goes at once) and before «Estás al día» is decided.
        val view = src("releaseradar/ReleaseRadarFeed.kt").substringAfter("val view: Flow<RadarView> = combine(").substringBefore("init {")
        // Row 968 added the hidden artists' names (a radar row with no artist id); the live filter is the same one.
        val filter = ".filterNot { DislikeMatch.isDisliked(disliked, it, dislikedNames) }"
        // Rule 7: only a change of the hidden sets recomputes the radar, not every other preference write.
        assertTrue(view.contains("DislikeStoreEntryPoint.get(context).disliked.distinctUntilChanged()"))
        assertTrue(view.indexOf("ReleaseRadarRetention.visible(rows, retired.toSet(), shown, LocalDate.now())") in 0 until view.indexOf(filter))
        assertTrue(view.indexOf(filter) < view.indexOf("ReleaseRadarRetention.caughtUp(rows, visible,"))
        for (vm in listOf("viewmodels/NovedadesViewModel.kt", "viewmodels/ReleaseRadarViewModel.kt")) {
            assertTrue(vm, src(vm).contains("ReleaseRadarFeed(context, database, viewModelScope)"))
        }
        for (screen in listOf("ui/newui/AuraNovedadesScreen.kt", "ui/tv/TvNovedadesScreen.kt")) {
            assertTrue(screen, src(screen).contains("val radar by viewModel.radarReleases.collectAsState()"))
        }
        // TV: the hero and the backdrop follow the focused card; the hidden card leaves them too, not only its shelf.
        val tv = src("ui/tv/TvNovedadesScreen.kt")
        assertTrue(tv.contains("LaunchedEffect(releases, upcomingShown) {"))
        assertTrue(tv.contains("if (releases.none { it.id == key } && upcomingShown.none { it.id == key }) focus.value = null"))
        // Row 674: Inicio («Novedades de tus artistas») keeps showing the same set.
        val home = src("viewmodels/HomeViewModel.kt").substringAfter("private suspend fun getNewFromArtists()").substringBefore("newFromArtists.value = albums")
        assertTrue(home.contains(".filterNot { iad1tya.echo.music.dislike.DislikeMatch.isDisliked(disliked, it, dislikedNames) }"))
        // The radar notification does not count it; the row is still stored, so undoing it in Ocultos brings it back at once.
        val worker = src("releaseradar/ReleaseRadarWorker.kt")
        assertEquals(2, Regex("""it\.playId !in heldAlbums && !DislikeMatch\.isDisliked\(disliked, it, dislikedNames\) }""").findAll(worker).count())
        assertTrue(worker.contains("if (toInsert.isNotEmpty()) insertNewReleasesIgnore(toInsert)"))
    }

    @Test
    fun `soft dislikes are a demotion, not a drop`() {
        val soft = DislikeStore.Disliked(softSongs = setOf("s1"), softArtists = setOf("UCa"))
        assertFalse(DislikeMatch.isDisliked(soft, "s1", listOf("UCa"), null))
    }

    @Test
    fun `the playlist suggestions check it in the local, online and both fill layers`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        val src = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/LocalPlaylistViewModel.kt").readText()
        val compute = src.substringAfter("private suspend fun computeSuggestions(").substringBefore("private fun recordBatchShown(")
        assertEquals("one snapshot per computation", 1, Regex("""dislikeStore\.snapshot\(\)""").findAll(compute).count())
        assertTrue("local layer", compute.contains("if (song.id in excluded || isDisliked(song)) return"))
        assertTrue("online layer", compute.contains("if (item.id in excluded || isDisliked(item)) return"))
        assertEquals(
            "recently played and library fills",
            2,
            Regex("""it\.id !in chosenSet && !isDisliked\(it\) && fitsPlaylist\(it\)""").findAll(compute).count(),
        )
    }

    @Test
    fun `a queued song's artist without an id is matched by its name, one with an id only by the id`() {
        val ids = setOf("UCa")
        val names = setOf("artista marcado")
        assertTrue(DislikeMatch.artistBlocked(ids, names, "UCa", "Otro nombre"))
        assertTrue("no id: by name, trimmed and case-blind", DislikeMatch.artistBlocked(ids, names, null, " Artista Marcado "))
        assertTrue("a blank id is no id", DislikeMatch.artistBlocked(ids, names, "", "Artista Marcado"))
        assertFalse("another artist of the same name keeps its own id", DislikeMatch.artistBlocked(ids, names, "UCb", "Artista Marcado"))
        assertFalse(DislikeMatch.artistBlocked(ids, names, null, "Artista Querido"))
        assertFalse(DislikeMatch.artistBlocked(ids, emptySet(), null, "Artista Marcado"))
        assertFalse(DislikeMatch.artistBlocked(emptySet(), emptySet(), null, null))
    }
}
