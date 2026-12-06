package iad1tya.echo.music.releaseradar

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row ROWN9C (owner 2026-12-06, «Verifica toda la pantalla de Novedades», part NOVB — the phone screen's controls): a release
 * that takes a slot already on screen is marked seen, the album menu works before its album loaded, no «Aún no hay novedades»
 * before the database answered, a pull during the entry refresh is not dropped, no age pill from YouTube's 1 January, grids
 * not capped at 60, the right log labels, and the genre shelf's loading and failure. Read from the source.
 */
class NovedadesScreenGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun kt(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    private fun res(path: String) = File(root, "app/src/main/res/$path").readText()

    private val screen by lazy { kt("ui/newui/AuraNovedadesScreen.kt") }
    private val vm by lazy { kt("viewmodels/NovedadesViewModel.kt") }

    @Test
    fun `the seen tracking is keyed by the release, in the shelves, the hero, the grids and the wide carousel`() {
        val seen = screen.substringAfter("internal fun SeenWhenVisible(").substringBefore("\n}\n")
        assertTrue(seen.contains("key(id) {\n        Box(Modifier.onVisibilityChanged(minFractionVisible = SEEN_MIN_FRACTION_VISIBLE) { if (it) onShown(id) }) {"))
        val carousel = screen.substringAfter("private fun NovedadesWideCarousel(")
        assertTrue(carousel.contains("if (album != null) key(album.id) {"))
        assertTrue(carousel.contains(".onVisibilityChanged(minFractionVisible = SEEN_MIN_FRACTION_VISIBLE) { if (it) onShown(album.id) }"))
    }

    @Test
    fun `the album menu loads the album on tap instead of doing nothing`() {
        val menu = kt("ui/menu/YouTubeAlbumMenu.kt")
        assertTrue(menu.contains("suspend fun albumNow(): AlbumWithSongs? {"))
        assertTrue(menu.contains("YouTube.album(albumItem.id).onFailure { reportException(it) }.getOrNull()"))
        // A stored album without songs (Spotify import, sync) is updated: insert() ignores the existing row and stored nothing.
        assertTrue(menu.contains("database.withTransaction { if (stored == null) insert(page) else update(stored.album, page, stored.artists) }"))
        assertFalse(menu.contains("database.withTransaction { insert(page) }"))
        assertTrue(menu.contains("Toast.makeText(context, context.getString(R.string.couldnt_load_album), Toast.LENGTH_SHORT).show()"))
        // «Me gusta» on a stored album needs only its row, not its songs; one not stored yet is loaded first.
        val like = menu.substringAfter("ActionLog.tap(ActionId.YTALBUMMENU_LIKE)").substringBefore("\n            )")
        assertTrue(like.contains("database.query { stored.toggleLike().let(::update) }"))
        assertTrue(like.contains("withAlbum(dismiss = false)"))
        for (id in listOf("PLAY", "SHUFFLE", "PLAY_NEXT", "ADD_TO_QUEUE", "EXPORT_ALL_MP3")) {
            val tap = menu.substringAfter("ActionLog.tap(ActionId.YTALBUMMENU_$id)").take(120)
            assertTrue("$id waits for the album", tap.contains("withAlbum(dismiss = "))
        }
        assertTrue(menu.contains("album?.songs?.map { it.id }.orEmpty().ifEmpty { albumNow()?.songs?.map { it.id }.orEmpty() }"))
        // The empty reads that silently did nothing are gone.
        assertFalse(menu.contains("album\n                                    ?.songs\n                                    ?.map { it.toMediaItem() }"))
        assertFalse(menu.contains("exportAlbumMp3((album?.songs.orEmpty())"))
    }

    @Test
    fun `no empty message before the database answered`() {
        assertTrue(vm.contains("private val radarView: StateFlow<RadarView?> =\n        radarFeed.view.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)"))
        assertTrue(vm.contains("combine(radarView, upcomingOrNull) { radar, upcoming -> radar != null && upcoming != null }"))
        assertTrue(screen.contains("if (isRefreshing && allShelvesEmpty || !loaded && allShelvesEmpty) {"))
        assertTrue(screen.contains("if (!isRefreshing && allShelvesEmpty && loaded) {"))
        assertTrue(kt("ui/tv/TvNovedadesScreen.kt").contains("if (releases.isEmpty() && upcomingShown.isEmpty() && !isRefreshing && loaded) {"))
    }

    @Test
    fun `a pull during the entry refresh is answered, not dropped`() {
        val radar = vm.substringAfter("private fun refreshRadar(automatic: Boolean) {").substringBefore("\n    }\n")
        assertTrue("a running radar pass answers the pull", radar.contains("if (_isRefreshing.value && refreshRunsRadar) return"))
        assertFalse(radar.contains("if (_isRefreshing.value) return"))
        val launch = vm.substringAfter("private fun launchRefresh(").substringBefore("\n    }\n\n")
        assertTrue("a running scan gives way", launch.contains("previous?.cancelAndJoin()"))
        assertTrue("only the latest clears the spinner", launch.contains("if (token == refreshToken) {"))
        // Row ROWN9A's wiring stays.
        assertTrue(vm.contains("ReleaseRadarWorker.runInForeground(context, automatic)"))
    }

    @Test
    fun `no age pill for the YouTube rows dated 1 January`() {
        assertTrue(screen.contains("if (r.playId.isBlank() || r.source == ReleaseRadarRetention.SOURCE_YT) return@forEach"))
    }

    @Test
    fun `grids show every card`() {
        assertFalse(screen.contains("NOVEDADES_GRID_CAP"))
        assertTrue(screen.contains("NovedadesShelves.rowCount(count, columns),"))
    }

    @Test
    fun `the hero cover and the wide carousel log their own labels`() {
        val ids = kt("utils/ActionId.kt")
        for (gone in listOf("NOV_UPCOMING_COVER", "NOV_GRID_OPEN", "NOV_GRID_MENU")) {
            assertFalse("$gone was logged by the wrong control", screen.contains(gone) || ids.contains(gone))
        }
        val hero = screen.substringAfter("private fun NovedadesHero(").substringBefore("private fun NovedadesHeroInfo(")
        assertTrue(hero.contains("ActionLog.tap(ActionId.NOV_DETAIL_OPEN); onOpen()"))
        val carousel = screen.substringAfter("private fun NovedadesWideCarousel(")
        assertTrue(carousel.contains("onClick = { ActionLog.tap(ActionId.NOV_OPEN); onOpen(album) },"))
        assertTrue(carousel.contains("onLongClick = { ActionLog.tap(ActionId.NOV_MENU); onMenu(album) },"))
    }

    @Test
    fun `the genre shelf shows a spinner while loading and a retry line when it failed`() {
        val discovery = kt("viewmodels/DiscoveryViewModel.kt")
        val select = discovery.substringAfter("fun selectGenre(genre: DiscoveryParsers.AppleGenre) {").substringBefore("\n    }\n")
        assertTrue(select.contains("_genreFailed.value = false"))
        assertTrue(select.contains("_genreFailed.value = page == null"))
        val shelf = kt("ui/newui/AuraDiscoveryShelves.kt").substringAfter("internal fun LazyListScope.auraGenreReleasesItems(")
        assertTrue(shelf.contains("if (selected != null && releases == null) {"))
        assertTrue(shelf.contains("text = stringResource(R.string.discovery_genre_releases_failed),"))
        assertTrue(shelf.contains(".auraClickableInternal(onClick = { ActionLog.tap(ActionId.NOV_GENRE); onGenre(selected) })"))
        assertTrue(shelf.contains("AuraDiscoverySpinner()"))
        assertTrue(screen.contains("failed = genreFailed,"))
        assertEquals(1, Regex("name=\"discovery_genre_releases_failed\"").findAll(res("values/discovery_strings.xml")).count())
        assertEquals(1, Regex("name=\"discovery_genre_releases_failed\"").findAll(res("values-es/discovery_strings.xml")).count())
    }
}
