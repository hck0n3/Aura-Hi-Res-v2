package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.dislike.DislikeMatch
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.ui.newui.NovedadesShelves
import iad1tya.echo.music.utils.discovery.DiscoveryRepository
import java.io.File
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rows 968 / 969 (owner 2026-12-06, «Verifica toda la pantalla de Novedades»): when the radar refreshes, what a pass
 * that nobody answered does, the classic screen the notification opens, the artists past the 80th, the hidden artists by
 * name, the genre shelf against the radar, and «Guardar al estrenarse». Pure rules plus the wiring, read from the source.
 */
class NovedadesRefreshGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun kt(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    private fun res(path: String) = File(root, "app/src/main/res/$path").readText()

    private val worker by lazy { kt("releaseradar/ReleaseRadarWorker.kt") }

    // ── #11: every artist is scanned in turn ─────────────────────────────────────────────────────────────

    @Test
    fun `with more artists than the cap each pass scans the next share, wrapping round`() {
        val all = (0 until 200).toList()
        assertEquals(all.take(80), ReleaseRadarRetention.scanWindow(all, 80, 0))
        assertEquals(80, ReleaseRadarRetention.nextScanOffset(200, 80, 0))
        assertEquals((80 until 160).toList(), ReleaseRadarRetention.scanWindow(all, 80, 80))
        assertEquals(160, ReleaseRadarRetention.nextScanOffset(200, 80, 80))
        // The third pass takes the last 40 and the first 40.
        assertEquals((160 until 200).toList() + (0 until 40).toList(), ReleaseRadarRetention.scanWindow(all, 80, 160))
        assertEquals(40, ReleaseRadarRetention.nextScanOffset(200, 80, 160))
        // A stored offset past a shrunk list still lands inside it.
        assertEquals(80, ReleaseRadarRetention.scanWindow((0 until 100).toList(), 80, 180).size)
        // The same cap per pass: never more than 80.
        for (offset in 0 until 200) assertEquals(80, ReleaseRadarRetention.scanWindow(all, 80, offset).size)
    }

    @Test
    fun `with the cap or fewer every artist is scanned every pass, as before`() {
        val few = (0 until 80).toList()
        assertEquals(few, ReleaseRadarRetention.scanWindow(few, 80, 37))
        assertEquals(0, ReleaseRadarRetention.nextScanOffset(80, 80, 37))
        assertEquals(emptyList<Int>(), ReleaseRadarRetention.scanWindow(emptyList<Int>(), 80, 5))
    }

    @Test
    fun `the Proximamente scan pages through every followed artist, a page per scan`() {
        // 30 followed artists, 12 a scan: 0 → 12 → 24 → back to 0.
        assertEquals(12, ReleaseRadarRetention.nextPageOffset(0, 12, 30))
        assertEquals(24, ReleaseRadarRetention.nextPageOffset(12, 12, 30))
        assertEquals(0, ReleaseRadarRetention.nextPageOffset(24, 6, 30))
        // Past a shrunk list (unfollows) the page is empty: the next scan starts again at 0.
        assertEquals(0, ReleaseRadarRetention.nextPageOffset(36, 0, 20))
        // No total from Spotify: it goes on until a page comes back empty.
        assertEquals(24, ReleaseRadarRetention.nextPageOffset(12, 12, 0))
        assertEquals(0, ReleaseRadarRetention.nextPageOffset(24, 0, 0))

        // Wiring: one page of 12 from the stored offset (no longer always the first 12), advanced only when a discography answered.
        val scan = kt("viewmodels/NovedadesViewModel.kt").substringAfter("private suspend fun scanUpcoming()")
        assertFalse("the first 12 only", scan.contains("take(12)") || scan.contains("offset = 0)"))
        assertTrue(scan.contains("Spotify.myArtists(limit = UPCOMING_SCAN_ARTISTS, offset = offset)"))
        assertTrue(scan.contains("ReleaseRadarRetention.nextPageOffset(offset, page.rawCount, page.total)"))
        assertTrue(scan.contains("if (scanned.any { it != null }) prefs.edit().putInt(UPCOMING_SCAN_OFFSET_KEY, next).apply()"))
        assertTrue(scan.contains("const val UPCOMING_SCAN_ARTISTS = 12"))
    }

    @Test
    fun `an open Novedades turns the day at midnight and on resume, phone and TV`() {
        val screen = kt("ui/newui/AuraNovedadesScreen.kt")
        val day = screen.substringAfter("internal fun rememberNovedadesToday(): LocalDate {").substringBefore("\n}\n")
        // One wait until midnight (again if the clock moved back), never a poll; a fresh read on every resume.
        val turn = day.substringAfter("LaunchedEffect(day) {").substringBefore("\n    }\n")
        assertTrue(turn.contains("while (today == day) {"))
        assertTrue(turn.contains("delay(Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).toMillis().coerceAtLeast(1L))"))
        assertEquals("one delay only", 1, Regex("""\bdelay\(""").findAll(turn).count())
        assertTrue(day.contains("LifecycleResumeEffect(Unit) {\n        day = LocalDate.now().toEpochDay()"))
        val tv = kt("ui/tv/TvNovedadesScreen.kt")
        for (src in listOf(screen, tv)) {
            assertTrue(src.contains("val today = rememberNovedadesToday()\n    LaunchedEffect(today) { viewModel.onDayChanged(today) }"))
            assertTrue("the card's label is asked again on a new day", src.contains("val status = key(today) { upcomingStatusLabel(item) }"))
        }
        // «Hoy» / «Ayer» pills: computed again on a new day, from that day.
        assertTrue(screen.contains("val ages: Map<String, ReleaseAge> = remember(radar, today) {"))
        assertTrue(screen.contains("NovedadesShelves.ageOf(r.releaseDate.toLocalDate(), today)"))
        // «Próximamente» is filtered again on a new day, not only when a table changes.
        val vm = kt("viewmodels/NovedadesViewModel.kt")
        assertTrue(vm.contains("combine(database.upcomingReleases(), database.releasesByDateDesc(), dayTick) { upcoming, radar, _ ->"))
        assertTrue(vm.contains("dayTick.value = day.toEpochDay()"))
    }

    @Test
    fun `the three artist lists rotate, persisted, and nothing else trims them to the first 80`() {
        for (key in listOf("SCAN_OFFSET_SPOTIFY_KEY", "SCAN_OFFSET_ITUNES_KEY", "SCAN_OFFSET_APPLE_KEY")) {
            assertTrue(key, worker.contains(".let { scanShare(it, $key) }"))
        }
        assertTrue(worker.contains("prefs.edit().putInt(key, ReleaseRadarRetention.nextScanOffset(all.size, MAX_ARTISTS_SCAN, offset)).apply()"))
        assertFalse("an artist list cut to the first 80 again", worker.contains(".take(MAX_ARTISTS_SCAN)\n"))
        // resolveOnSpotify: every subscribed name is used; only its searches are capped.
        assertTrue(worker.contains("val toSearch = wanted.filter { (_, key) -> !cache.containsKey(key) }.take(MAX_ARTISTS_SCAN)"))
    }

    // ── #1 / #2 / #10: when a pass runs, and what it writes ──────────────────────────────────────────────

    @Test
    fun `a pass nobody answered leaves the 6 h gate open and the worker retries`() {
        val pass = worker.substringAfter("private suspend fun runLocked()").substringBefore("private suspend fun gatherSpotify(")
        assertTrue(pass.contains("if (answeredBeforeLastStep) prefs.edit().putLong(LAST_RUN_KEY, System.currentTimeMillis()).apply()"))
        assertTrue(pass.contains("if (!answeredBeforeLastStep && sourceAnswered) prefs.edit().putLong(LAST_RUN_KEY"))
        assertFalse("LAST_RUN_KEY written unconditionally again", pass.contains("\n            prefs.edit().putLong(LAST_RUN_KEY"))
        assertTrue(pass.trimEnd().contains("            sourceAnswered\n        } catch (e: kotlin.coroutines.cancellation.CancellationException) {"))
        assertTrue(worker.contains("override suspend fun doWork(): Result = if (Pass(applicationContext).run(automatic = true)) Result.success() else Result.retry()"))
        // Every source marks itself, and «nobody to ask» counts as answered (no subscriptions: nothing to retry).
        assertTrue(worker.contains("if (feedResult.isSuccess || discoSuccesses.get() > 0) sourceAnswered = true"))
        assertTrue(worker.contains("if (answered.get() > 0) sourceAnswered = true"))
        assertTrue(worker.contains("val page = YouTube.artist(browseId).getOrNull() ?: return emptyList()\n        sourceAnswered = true"))
        assertEquals(2, Regex("""sourceAnswered = true // Nobody to ask""").findAll(worker).count())
        // Rows 674/756: the deliberate skip after a Spotify token failure is a finished pass (gate closed, no 30 s retry into the fallback).
        val skip = pass.substringAfter("if (ReleaseRadarRetention.skipFallbackOnTokenFailure(failedLastPass)) {").substringBefore("} else {")
        assertTrue("the token-failure skip does not count as a pass", skip.contains("sourceAnswered = true"))
    }

    @Test
    fun `an automatic pass checks the gate again once it has the lock, and the foreground one outlives the screen`() {
        assertTrue(worker.contains("suspend fun run(automatic: Boolean = false): Boolean = PASS_LOCK.withLock {\n        if (automatic && !isStale(context)) true else runLocked()"))
        val foreground = worker.substringAfter("suspend fun runInForeground(").substringBefore("suspend fun spotifyTokenReady(")
        assertTrue(foreground.contains("if (!iad1tya.echo.music.utils.NetworkState.online.value) return false"))
        assertTrue(foreground.contains("context.applicationScope.async { Pass(context.applicationContext, notify = false).run(automatic) }.await()"))
        // No system notification about the screen the user is looking at.
        assertTrue(worker.contains("if (newCount > 0 && notify) postNotification(newCount)"))
        assertTrue(worker.contains("if (appleNewCount > 0 && newCount == 0 && notify) postNotification(appleNewCount)"))
        assertEquals("only the two gated calls post", 2, Regex("""\) postNotification\(""").findAll(worker).count())
    }

    @Test
    fun `Reintentar runs the radar, and the Proximamente scan prunes and loads its own token`() {
        val screen = kt("ui/newui/AuraNovedadesScreen.kt")
        assertTrue(screen.contains("onClick = { ActionLog.tap(ActionId.NOV_RETRY); viewModel.refreshByUser() },"))
        val vm = kt("viewmodels/NovedadesViewModel.kt")
        val scan = vm.substringAfter("private suspend fun scanUpcoming()")
        // Row 1217: by the user's date (AppleReleases.pruneBefore), no longer the instant — still before (and without) the token.
        val prune = scan.indexOf("database.prunePastUpcoming(AppleReleases.pruneBefore(LocalDate.now()))")
        val token = scan.indexOf("if (!ReleaseRadarWorker.spotifyTokenReady(context)) return")
        assertTrue("pruned before (and without) the token", prune in 0 until token)
        assertEquals("pruned once", 1, Regex("""prunePastUpcoming\(""").findAll(vm).count())
        assertTrue(worker.contains("private suspend fun ensureSpotifyToken(): Boolean = spotifyTokenReady(context)"))
        // A presaved card is not pruned: the pass saves its album first.
        assertTrue(kt("db/DatabaseDao.kt").contains("@Query(\"DELETE FROM upcoming_release WHERE releaseEpochMs < :nowMs AND id NOT LIKE 'apple:%' AND presaved = 0\")"))
    }

    @Test
    fun `the TV says Estas al dia only when the radar is caught up`() {
        val tv = kt("ui/tv/TvNovedadesScreen.kt")
        assertTrue(tv.contains("val radarCaughtUp by viewModel.radarCaughtUp.collectAsState()"))
        // Row 2288: on the first page, under its buttons; still never before the database's first answer (row 970).
        val gate = "if (releases.isEmpty() && upcomingShown.isEmpty() && !isRefreshing && loaded) {"
        assertTrue(tv.contains(gate))
        val empty = tv.substringAfter(gate).substringBefore("item(key = TV_NOV_UPCOMING)")
        assertTrue(empty.contains("if (radarCaughtUp) {\n                                    TvMessage(stringResource(R.string.novedades_caught_up))\n                                } else {"))
        assertTrue(empty.contains("TvMessage(stringResource(R.string.release_radar_empty))"))
        assertTrue(empty.contains("TvMessage(stringResource(R.string.novedades_empty_hint))"))
    }

    @Test
    fun `the classic radar screen runs the pass in the foreground and keeps its place`() {
        val vm = kt("viewmodels/ReleaseRadarViewModel.kt")
        assertTrue(vm.contains("pass = viewModelScope.launch { ReleaseRadarWorker.runInForeground(context, automatic) }"))
        assertTrue(vm.contains("if (pass?.isActive == true) return"))
        assertFalse("the WorkManager run this screen enqueued was cancelled (6 of 6)", vm.contains("refreshIfStale(") || vm.contains("runNow("))
        val screen = kt("ui/screens/library/ReleaseRadarScreen.kt")
        assertFalse(screen.contains("ReleaseRadarWorker.runNow(context)"))
        assertFalse("the visit ended when an album was opened on top", screen.contains("DisposableEffect(Unit) { onDispose { viewModel.endRadarVisit() } }"))
    }

    // ── Dislikes by name (rows with no artist id) ────────────────────────────────────────────────────────

    private fun row(artistId: String, artist: String) = ReleaseRadarItem(
        id = "k", artistId = artistId, title = "T", artist = artist, type = "album",
        releaseDate = LocalDateTime.of(2026, 12, 1, 0, 0), source = "spotify", playId = "MPREb_x",
    )

    @Test
    fun `a radar row with no artist id is matched to a hidden artist by name`() {
        val d = DislikeStore.Disliked(artists = setOf("UCa"))
        val names = setOf("bad bunny")
        assertTrue(DislikeMatch.isDisliked(d, row("", "  Bad Bunny "), names))
        assertFalse(DislikeMatch.isDisliked(d, row("", "Karol G"), names))
        // With an artist id the id decides, as before (a namesake is not hidden).
        assertFalse(DislikeMatch.isDisliked(d, row("UCother", "Bad Bunny"), names))
        assertTrue(DislikeMatch.isDisliked(d, row("UCa", "Whoever"), emptySet()))
    }

    @Test
    fun `Novedades, the notification and Inicio all match hidden artists by name`() {
        assertTrue(kt("releaseradar/ReleaseRadarFeed.kt").contains(".filterNot { DislikeMatch.isDisliked(disliked, it, dislikedNames) }"))
        assertEquals(2, Regex("""!DislikeMatch\.isDisliked\(disliked, it, dislikedNames\)""").findAll(worker).count())
        assertTrue(kt("viewmodels/HomeViewModel.kt").contains("iad1tya.echo.music.dislike.DislikeMatch.isDisliked(disliked, it, dislikedNames)"))
    }

    // ── #8: the genre shelf against the radar ────────────────────────────────────────────────────────────

    private fun genre(title: String, artist: String) = DiscoveryRepository.GenreItem(appleId = title, title = title, artist = artist, artworkUrl = null)

    @Test
    fun `a genre release the radar shows is not drawn twice`() {
        val radarKeys = setOf(ReleaseRadarMatching.dedupeKey("Rosalía", "Lux"))
        val releases = DiscoveryRepository.GenreReleases(
            albums = listOf(genre("LUX - Single", "ROSALÍA"), genre("Otro", "Rosalía")),
            songs = listOf(genre("Lux", "Rosalía"), genre("Berghain", "Rosalía")),
        )
        val shown = NovedadesShelves.withoutRadarReleases(releases, radarKeys)!!
        assertEquals(listOf("Otro"), shown.albums.map { it.title })
        assertEquals(listOf("Berghain"), shown.songs.map { it.title })
        assertFalse(NovedadesShelves.allShownAbove(releases, shown))
        assertNull(NovedadesShelves.withoutRadarReleases(null, radarKeys))
        assertEquals(releases, NovedadesShelves.withoutRadarReleases(releases, emptySet()))
    }

    @Test
    fun `when every genre release is above the shelf says so, not none of your artists`() {
        val releases = DiscoveryRepository.GenreReleases(albums = listOf(genre("Lux", "Rosalía")), songs = emptyList())
        val shown = NovedadesShelves.withoutRadarReleases(releases, setOf(ReleaseRadarMatching.dedupeKey("Rosalía", "Lux")))
        assertTrue(NovedadesShelves.allShownAbove(releases, shown))
        val none = DiscoveryRepository.GenreReleases(emptyList(), emptyList())
        assertFalse("Apple had nothing by the user's artists", NovedadesShelves.allShownAbove(none, none))
        val screen = kt("ui/newui/AuraNovedadesScreen.kt")
        assertTrue(screen.contains("releases = genreShown,"))
        assertTrue(screen.contains("allShownAbove = NovedadesShelves.allShownAbove(genreReleases, genreShown),"))
        assertTrue(kt("ui/newui/AuraDiscoveryShelves.kt").contains("if (allShownAbove) R.string.discovery_genre_releases_all_above else R.string.discovery_genre_releases_none"))
        assertTrue(res("values-es/discovery_strings.xml").contains("name=\"discovery_genre_releases_all_above\""))
        assertTrue(res("values/discovery_strings.xml").contains("name=\"discovery_genre_releases_all_above\""))
    }

    // ── 969: «Guardar al estrenarse» and the «Próximamente» card ──────────────────────────────────────

    @Test
    fun `Guardar al estrenarse saves the album once through the album page's Guardar, with no notification`() {
        val save = worker.substringAfter("private suspend fun savePresaved(").substringBefore("private fun postNotification(")
        assertTrue(save.contains("iad1tya.echo.music.ui.newui.auraToggleAlbumSaved(album, database, context.applicationScope, context)"))
        assertTrue("an album already saved is not toggled off", save.contains("if (album.album.bookmarkedAt == null) {"))
        assertTrue("the flag goes once the album is saved", save.contains("database.deleteUpcomingByIds(listOf(card.id))"))
        assertFalse(save.contains("postNotification("))
        val pass = worker.substringAfter("private suspend fun runLocked()").substringBefore("private suspend fun gatherSpotify(")
        assertTrue(pass.contains("savePresaved(database, presavedOut, known.values + items + apple.rows, today)"))
        // Apple's step does not drop a presaved card before it is saved.
        assertTrue(worker.contains("AppleReleases.isAppleUpcoming(row) && row.id !in cardIds && !row.presaved &&"))
        assertTrue(res("values-es/echo_strings.xml").contains("<string name=\"action_presave\">Guardar al estrenarse</string>"))
        assertTrue(res("values-es/echo_strings.xml").contains("<string name=\"action_presaved\">Guardado para el estreno</string>"))
    }

    @Test
    fun `the Proximamente card is not a button, its presave stays`() {
        val phone = kt("ui/newui/AuraNovedadesScreen.kt")
        val card = phone.substringAfter("private fun UpcomingCard(").substringBefore("internal fun upcomingStatusLabel(")
        assertTrue(card.contains("onClick = null,"))
        assertTrue(card.contains("ActionLog.tap(ActionId.NOV_PRESAVE); onPresave()"))
        assertFalse(phone.contains("NOV_UPCOMING_OPEN"))
        val tv = kt("ui/tv/TvNovedadesScreen.kt")
        assertFalse(tv.contains("NOV_UPCOMING_OPEN") || tv.contains("youtubeBrowseId"))
        assertTrue(tv.contains("onLongClick = { ActionLog.tap(ActionId.NOV_PRESAVE); viewModel.togglePresave(item) },"))
        assertFalse("the TV comment promised OK opens the album", tv.contains("OK\n * opens the album"))
        assertFalse(kt("utils/ActionId.kt").contains("UI.NOV.UPCOMING_OPEN"))
        assertFalse(File(root, "docs/UI_INVENTORY.md").readText().contains("«Próximamente» (OK abre el álbum;"))
    }

    @Test
    fun `About describes the cumulative radar, not the weekly batch`() {
        val about = kt("ui/screens/settings/AboutScreen.kt")
        assertFalse(about.contains("las anteriores desaparecen"))
        assertTrue(about.contains("Estrenos de los últimos 60 días de los artistas que sigues. Se acumulan"))
        assertTrue(about.contains("con «Guardar al estrenarse», el álbum se guarda solo en tu biblioteca el día que sale"))
    }
}
