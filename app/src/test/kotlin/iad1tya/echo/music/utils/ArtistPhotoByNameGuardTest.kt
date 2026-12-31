package iad1tya.echo.music.utils

import com.music.innertube.models.ArtistItem
import iad1tya.echo.music.spotifyimport.ArtistNameMatching
import iad1tya.echo.music.ui.newui.AuraCoverChain
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1003 — owner 2026-12-06: «Abajo de las playlist donde salen artistas destacados no siempre cargan todas las
 * portadas» and «En cualquier lado que deba cargar portadas de mi app tiene que cargarlas». An artist without a channel id gets a
 * photo by name; a failed lookup or cover is asked again on an event (shown again, network back), once, never in a loop.
 */
class ArtistPhotoByNameGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path se movió: actualiza este test", f.isFile)
        return f.readText()
    }

    @Test
    fun `a failure waits a minute then ten, a network change lets it through, and three failures end it`() {
        val gate = PhotoRetryGate()
        assertTrue(gate.mayTry("a", epoch = 1, nowMs = 0))
        gate.failed("a", epoch = 1, nowMs = 1_000)
        assertFalse(gate.mayTry("a", epoch = 1, nowMs = 30_000))
        assertTrue("the network came back", gate.mayTry("a", epoch = 2, nowMs = 30_000))
        assertTrue("a minute later", gate.mayTry("a", epoch = 1, nowMs = 61_000))
        assertTrue("other keys are not held", gate.mayTry("b", epoch = 1, nowMs = 30_000))
        gate.failed("a", epoch = 1, nowMs = 61_000)
        assertFalse("second wait is ten minutes", gate.mayTry("a", epoch = 1, nowMs = 61_000 + 5 * 60_000))
        assertTrue(gate.mayTry("a", epoch = 1, nowMs = 61_000 + 10 * 60_000))
        gate.failed("a", epoch = 1, nowMs = 700_000)
        assertFalse("given up on this network, whatever the wait", gate.mayTry("a", epoch = 1, nowMs = 100_000_000))
        gate.settled("a")
        assertTrue("an answer clears it", gate.mayTry("a", epoch = 1, nowMs = 700_001))
        assertEquals(60_000L, PhotoRetryGate.RETRY_AFTER_MS)
        assertEquals(3, PhotoRetryGate.MAX_FAILURES)
    }

    @Test
    fun `after three failures a network return always reopens one attempt, and its failure halves the count`() {
        val gate = PhotoRetryGate()
        repeat(3) { gate.failed("a", epoch = 1, nowMs = 0) }
        assertFalse(gate.mayTry("a", epoch = 1, nowMs = 100_000_000))
        // Weak signal, then Wi-Fi: one attempt at once.
        assertTrue(gate.mayTry("a", epoch = 2, nowMs = 10))
        gate.failed("a", epoch = 2, nowMs = 10)
        // Count 3 → 2: the ten-minute wait or the next network change, not a storm.
        assertFalse(gate.mayTry("a", epoch = 2, nowMs = 10 + 5 * 60_000))
        assertTrue(gate.mayTry("a", epoch = 2, nowMs = 10 + 10 * 60_000))
        assertTrue(gate.mayTry("a", epoch = 3, nowMs = 20))
        gate.failed("a", epoch = 2, nowMs = 10 + 10 * 60_000)
        assertFalse(gate.mayTry("a", epoch = 2, nowMs = 100_000_000))
        assertTrue("and the next network change opens it again", gate.mayTry("a", epoch = 3, nowMs = 100_000_000))
    }

    @Test
    fun `when time may not count (a list that only re-emitted), only a network change brings the retry`() {
        val gate = PhotoRetryGate()
        gate.failed("a", epoch = 1, nowMs = 0)
        assertFalse("same network, any wait", gate.mayTry("a", epoch = 1, nowMs = 3_600_000, byTime = false))
        assertTrue("re-shown after the wait", gate.mayTry("a", epoch = 1, nowMs = 60_000, byTime = true))
        assertTrue("network back", gate.mayTry("a", epoch = 2, nowMs = 10, byTime = false))
    }

    @Test
    fun `placeholder names in every language are never looked up`() {
        for (name in listOf(
            "Unknown artist", "  artista desconocido ", "Artiste inconnu", "Неизвестный исполнитель", "不明なアーティスト",
            "알 수 없는 아티스트", "Various Artists", "Varios artistas", "Varios", "Unknown", "<unknown>", "VA",
        )) {
            assertTrue(name, ArtistPhotoByName.isPlaceholderName(name))
        }
        assertTrue(ArtistPhotoByName.isPlaceholderName("Sin artista", localUnknown = "sin artista"))
        for (name in listOf("Bad Bunny", "Vava", "Unknown Mortal Orchestra", "Various Cruelties")) {
            assertFalse(name, ArtistPhotoByName.isPlaceholderName(name))
        }
        // Every translation of R.string.unknown_artist in the app's resources is in the list.
        val res = File(root, "app/src/main/res")
        val values = res.listFiles { f -> f.isDirectory && f.name.startsWith("values") }.orEmpty()
            .flatMap { dir -> dir.listFiles { f -> f.isFile && f.name.endsWith(".xml") }.orEmpty().toList() }
            .mapNotNull { Regex("<string name=\"unknown_artist\">([^<]*)</string>").find(it.readText())?.groupValues?.get(1) }
        assertTrue(values.size >= 51)
        for (v in values) assertTrue(v, ArtistPhotoByName.isPlaceholderName(v.replace("\\'", "'")))
    }

    @Test
    fun `a search with no artist is no answer, one without the exact name is none, the exact one gives its photo`() {
        fun artist(title: String, photo: String?) =
            ArtistItem(id = "UC$title", title = title, thumbnail = photo, shuffleEndpoint = null, radioEndpoint = null)
        val key = ArtistNameMatching.normalize("Beyoncé")
        val same: (String) -> String = { it }
        assertEquals(ArtistPhotoByName.Answer.Failed, ArtistPhotoByName.answerFromSearch(key, emptyList(), same))
        assertEquals(
            ArtistPhotoByName.Answer.None,
            ArtistPhotoByName.answerFromSearch(key, listOf(artist("Beyonce Tribute", "https://p/1")), same),
        )
        assertEquals(ArtistPhotoByName.Answer.None, ArtistPhotoByName.answerFromSearch(key, listOf(artist("Beyonce", " ")), same))
        assertEquals(
            ArtistPhotoByName.Answer.Photo("https://p/2"),
            ArtistPhotoByName.answerFromSearch(key, listOf(artist("Other", "https://p/1"), artist("BEYONCÉ", "https://p/2")), same),
        )
    }

    @Test
    fun `only a photo or a definitive none settles a name`() {
        assertTrue(ArtistPhotoByName.Answer.Photo("x").settles)
        assertTrue(ArtistPhotoByName.Answer.None.settles)
        assertFalse(ArtistPhotoByName.Answer.NotNow.settles)
        assertFalse(ArtistPhotoByName.Answer.Failed.settles)
    }

    @Test
    fun `a second search with no artist counts as none only on another start or another day`() {
        val zone = java.time.ZoneOffset.UTC
        val day = 86_400_000L
        val started = 10 * day + 1_000
        assertFalse("same start, same day", ArtistPhotoByName.noArtistSettles(started + 10, started + 3_600_000, started, zone))
        assertTrue("an earlier start", ArtistPhotoByName.noArtistSettles(started - 10, started + 10, started, zone))
        assertTrue("another day, same start", ArtistPhotoByName.noArtistSettles(started + 10, 11 * day + 5, started, zone))
    }

    @Test
    fun `data saver holds the search back on mobile data only`() {
        assertTrue(ArtistPhotoByName.searchAllowed(dataSaver = false, onMobileData = true))
        assertTrue(ArtistPhotoByName.searchAllowed(dataSaver = true, onMobileData = false))
        assertFalse(ArtistPhotoByName.searchAllowed(dataSaver = true, onMobileData = true))
    }

    @Test
    fun `by name - library first, exact channel name, bounded, kept on disk, nothing offline or with data saver, no logs`() {
        val s = main("utils/ArtistPhotoByName.kt")
        val lookup = s.substringAfter("private suspend fun lookupOnIo(").substringBefore("\n    }\n")
        // The library's own photo first, no request.
        assertTrue(lookup.indexOf("database.artistPhotoByName(trimmed)") < lookup.indexOf("PlayerArtistFollow.canResolveByName(trimmed)"))
        assertTrue(lookup.indexOf("kept(context, key)?.let { return it }") < lookup.indexOf("if (!NetworkState.online.value) return Answer.NotNow"))
        assertTrue(lookup.contains("if (!searchAllowed(dataSaver, dataSaver && onMobileData(context))) return Answer.NotNow"))
        // A placeholder name is settled before anything else, the library's copy included.
        assertTrue(lookup.indexOf("if (isPlaceholderName(trimmed,") in 0 until lookup.indexOf("database.artistPhotoByName(trimmed)"))
        assertTrue(lookup.contains("if (!gate.mayTry(key, NetworkState.epoch.value, SystemClock.elapsedRealtime())) return Answer.NotNow"))
        assertTrue(lookup.contains("searches.withPermit {\n            kept(context, key) ?: search(context, key, trimmed)"))
        assertTrue(s.contains("private const val CONCURRENT = 2"))
        assertTrue(s.contains("private const val TTL_MS = 7L * 24 * 60 * 60 * 1000"))
        assertTrue(s.contains("private const val FILE = \"artist_photo_by_name.json\""))
        // Row 646's rule: EXACTLY that name, never a partial match; a failed search is no answer.
        val search = s.substringAfter("private suspend fun search(").substringBefore("\n    }\n")
        assertTrue(search.contains("answerFromSearch(key, it.items.filterIsInstance<ArtistItem>())"))
        assertTrue(search.contains("if (answer == Answer.Failed) {\n            gate.failed(key, epoch, SystemClock.elapsedRealtime())"))
        assertTrue(search.contains("if (answer == Answer.Failed && found != null && noArtistAgain(context, key)) answer = Answer.None"))
        assertTrue(search.contains("remember(context, key, (answer as? Answer.Photo)?.url)"))
        // The file is replaced whole (side file + rename).
        assertTrue(s.contains("if (!tmp.renameTo(File(dir, FILE))) tmp.delete()"))
        // A row only gets a photo while it has none.
        assertTrue(s.contains("?.takeIf { it.thumbnailUrl.isNullOrBlank() }"))
        assertFalse(s.contains("Timber.") || s.contains("AppLogger"))
        assertTrue(
            main("db/DatabaseDao.kt").contains(
                "SELECT thumbnailUrl FROM artist WHERE name = :name COLLATE NOCASE AND thumbnailUrl IS NOT NULL AND thumbnailUrl != '' LIMIT 1",
            ),
        )
    }

    @Test
    fun `own lists - an artist is settled only by an answer, and asked again when shown or the network changes`() {
        val vm = main("viewmodels/LocalPlaylistViewModel.kt")
        assertFalse("marked as tried before the request", vm.contains("if (!attempted.add(artist.id)) continue"))
        assertTrue(vm.contains("combine(featuredArtists, NetworkState.online, NetworkState.epoch, featuredArtistsShown)"))
        // Owner 2026-12-16: the answer is kept so its photo also reaches an artist the row took from the suggested songs.
        assertTrue(vm.contains("val answer = ArtistPhotoByName.fill(context, database, artist)"))
        assertTrue(vm.contains("if (answer.settles) settled += artist.id"))
        // Owner 2026-12-16: a photo found reaches the row even for an artist taken from the (one-time) suggested songs.
        assertTrue(vm.contains("combine(playlistSongs, sheetSuggestedSongs, featuredPhotos) { songs, suggested, photos ->"))
        assertTrue(vm.contains("if (answer is ArtistPhotoByName.Answer.Photo) featuredPhotos.value = featuredPhotos.value + (artist.id to answer.url)"))
        assertTrue(vm.contains("featuredPhotos.value = featuredPhotos.value + (artist.id to thumbnail)"))
        assertTrue(vm.indexOf("private val featuredPhotos = MutableStateFlow") in 0 until vm.indexOf("val featuredArtists: StateFlow"))
        // Library artists on Inicio and in the pins ask for their photo while shown, as Search does (row 1241).
        assertEquals(
            2,
            Regex(Regex.escape("thumbnailUrl = if (item is Artist) iad1tya.echo.music.utils.rememberLibraryArtistPhoto(item.artist) else auraLocalThumbnail(item),"))
                .findAll(main("ui/newui/AuraHomeScreen.kt")).count(),
        )
        assertTrue(main("ui/newui/AuraLibraryPins.kt").contains("?.let { iad1tya.echo.music.utils.rememberLibraryArtistPhoto(it.artist) },"))
        assertTrue(vm.contains("gate.failed(artist.id, epoch, SystemClock.elapsedRealtime())"))
        val ui = main("ui/screens/playlist/AddMusicComponents.kt")
        assertTrue(ui.contains("LaunchedEffect(viewModel) { viewModel.onFeaturedArtistsShown() }"))
        // The glyph is always under the photo: a failed or missing photo is never an empty circle.
        val item = ui.substringAfter("private fun FeaturedArtistItem(").substringBefore("Spacer(Modifier.height(6.dp))")
        assertTrue(item.indexOf("painterResource(R.drawable.artist)") in 0 until item.indexOf("AuraStableCoverImage("))
        assertFalse(item.contains("} else {"))
    }

    @Test
    fun `other platforms' lists, library artists and stats ask again what failed, and look up by name what has no channel`() {
        val footer = main("viewmodels/ExternalListFooter.kt")
        assertTrue(footer.contains("if (songs == loadedSongs) refillPhotos()"))
        assertTrue(footer.contains("ArtistPhotoByName.lookup(context, database, artist.title)"))
        assertTrue(footer.contains("ArtistPhotoByName.Answer.NotNow, ArtistPhotoByName.Answer.Failed -> null"))
        assertTrue(footer.contains("photoRetries.failed(id, epoch, SystemClock.elapsedRealtime())"))
        assertTrue(footer.contains("combine(NetworkState.online, NetworkState.epoch) { online, _ -> online }.drop(1).collect { online -> if (online) refillPhotos() }"))
        val library = main("viewmodels/LibraryViewModels.kt")
        assertFalse("every candidate marked before take(10)", library.contains("&& refreshedArtistsThisSession.add(it.id)"))
        assertTrue(library.contains("refreshRetries.failed(artist.id, epoch, SystemClock.elapsedRealtime())"))
        // Time counts only when the list is shown again, never on a re-emission; only a request that failed counts as a failure.
        assertTrue(library.contains("refreshRetries.mayTry(it.id, NetworkState.epoch.value, SystemClock.elapsedRealtime(), byTime = reShown)"))
        assertTrue(library.contains("if (answer == ArtistPhotoByName.Answer.Failed) {"))
        assertTrue(main("ui/newui/AuraLibraryTabs.kt").contains("LaunchedEffect(viewModel) { viewModel.onShown() }"))
        assertTrue(main("ui/tv/TvLibraryScreen.kt").contains("LaunchedEffect(artistsViewModel) { artistsViewModel.onShown() }"))
        val stats = main("viewmodels/StatsViewModel.kt")
        assertTrue(stats.contains("for (artist in artists.map { it.artist }.filter { !it.isYouTubeArtist }.take(10)) {"))
    }

    @Test
    fun `the cover chain is one distinct request per step, the original's first, then the fallback's`() {
        // `resize` maps every i.ytimg.com size to hqdefault: those steps are ONE request (Coil would never answer an equal one).
        val ytResize: (String) -> String = { it.replace(Regex("(default|mqdefault|hqdefault|sddefault|maxresdefault)\\.jpg"), "hqdefault.jpg") }
        val lh3 = "https://lh3.googleusercontent.com/abc=w120-h120"
        val video = "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"
        val chain = AuraCoverChain.of(lh3, video, ytResize)
        assertEquals(listOf(lh3, video), chain.steps)
        assertEquals(1, chain.originalCount)
        // Without the rewrite, a YouTube thumbnail steps down hq → mq → default.
        val raw = AuraCoverChain.of(video, null) { it }
        assertEquals(3, raw.steps.size)
        assertEquals(listOf(1, 2, null), listOf(raw.after(0, false), raw.after(1, false), raw.after(2, false)))
        // A fallback equal to the original adds nothing.
        assertEquals(1, AuraCoverChain.of(video, video, ytResize).steps.size)
        assertTrue(AuraCoverChain.of(null, video, ytResize).steps.size == 1)
        assertTrue(AuraCoverChain.of("", null, ytResize).steps.isEmpty())
    }

    @Test
    fun `the fallback is used only while no valid cover is on screen, and the original's end arms the one retry`() {
        val chain = AuraCoverChain.of("https://a/1", "https://b/2") { it }
        assertEquals(1, chain.after(0, painted = false))
        assertEquals("a cover on screen is never swapped for the fallback", null, chain.after(0, painted = true))
        assertEquals(null, chain.after(1, painted = false))
        assertTrue(chain.originalExhaustedAt(0))
        assertFalse(chain.originalExhaustedAt(1))
        assertTrue(AuraCoverChain.retryDue(failedAtMs = 0, failedEpoch = 1, nowMs = 10, epochNow = 2, waitMs = 60_000))
        assertTrue(AuraCoverChain.retryDue(failedAtMs = 0, failedEpoch = 1, nowMs = 60_000, epochNow = 1, waitMs = 60_000))
        assertFalse(AuraCoverChain.retryDue(failedAtMs = 0, failedEpoch = 1, nowMs = 59_999, epochNow = 1, waitMs = 60_000))
    }

    @Test
    fun `every load of a cover, the first included, reports its failure into the chain, and the retry is spent once`() {
        val s = main("ui/newui/AuraContent.kt")
        val image = s.substringAfter("fun AuraStableCoverImage(").substringBefore("/** Upgrade ytimg URLs")
        assertTrue(image.contains("fallbackUrl: String? = null,"))
        assertTrue(image.contains("val chain = remember(url, fallbackUrl, decodeTo, lean, listArt, largeFrame) { AuraCoverChain.of(url, fallbackUrl, ::requestData, asIs = storedListArt, largeFrame = largeFrame) }"))
        // A null URL draws its first step from the start (asked once), never cleared and asked again.
        assertTrue(image.contains("if (url == null && painted != chain.steps.firstOrNull()) {"))
        // The first request is drawn underneath at once, and its failure moves the chain on.
        assertTrue(image.contains("var painted by remember(identity) { mutableStateOf(chain.steps.firstOrNull()) }"))
        val under = image.substringAfter("painted?.let { shown ->").substringBefore("if (current != null && current != painted) {")
        assertTrue(under.contains("if (painted == shown && !paintedOk) {"))
        assertTrue(under.contains("if (chain.steps.getOrNull(attempt) == shown) failed(attempt)"))
        assertTrue(image.contains("onError = { if (attempt == index) failed(index) },"))
        assertTrue(image.contains("attempt = chain.after(index, painted = paintedOk && painted != null) ?: -1"))
        assertTrue(image.contains("if (url != null && failedAtMs != 0L && !retried) {"))
        assertTrue(image.contains("NetworkState.epoch.first { it != failedEpoch }"))
        assertTrue(image.substringAfter("fun retryOriginal() {").substringBefore("}").contains("retried = true"))
        assertTrue(s.contains("fallbackUrl = youtubeCoverOrFallback(seed, null),"))
    }
}
