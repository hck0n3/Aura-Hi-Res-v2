package iad1tya.echo.music.utils

import com.music.innertube.models.ArtistItem
import com.music.innertube.pages.ArtistPage
import iad1tya.echo.music.spotify.models.SpotifyArtist
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 997 (owner 2026-12-06): «Siempre abajo de los nombres de los artistas quiero saber sus oyentes mensuales» and, with none on
 * YouTube, «busca los de Spotify o los de Apple, y si en ninguno de esos se encuentra, pues allí no pongas nada». One resolver
 * ([ArtistMonthlyListeners]): YouTube's monthly audience (the card's own line when it is that, else the artist page's), then Spotify,
 * then nothing — never the subscribers. One wording, «N oyentes mensuales». Cached on disk, two lookups at a time, none with
 * «Ahorro de datos» on or offline.
 */
class ArtistMonthlyListenersGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun innertube(path: String) =
        File(root, "innertube/src/main/kotlin/com/music/innertube/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val nbsp = ' '

    @Test
    fun `the monthly audience is read in YouTube's own words, as music youtube com sent them`() {
        // Real lines of 2026-12-06 (artist search and artist page header, «Coldplay»), one per language.
        val samples = mapOf(
            "489M monthly audience" to "489M",
            "489m monthly audience" to "489m",
            "48.9${nbsp}crore monthly audience" to "48.9${nbsp}crore",
            "489${nbsp}M usuarios mensuales" to "489${nbsp}M",
            "Público mensual: 489${nbsp}M usuarios" to "489${nbsp}M",
            "489${nbsp}mi ouvintes mensais" to "489${nbsp}mi",
            "489${nbsp}M visitantes por mês" to "489${nbsp}M",
            "489${nbsp}M${nbsp}auditeurs/mois" to "489${nbsp}M",
            "489${nbsp}Mio.${nbsp}Zuschauer/Monat" to "489${nbsp}Mio.",
            "489${nbsp}Mln ascoltatori mensili" to "489${nbsp}Mln",
            "489${nbsp}млн слушателей в месяц" to "489${nbsp}млн",
            "‫489${nbsp}مليون مشاهد شهريًا" to "489${nbsp}مليون",
            "Aylık kitle: 489${nbsp}Mn" to "489${nbsp}Mn",
            "月間視聴者数: 4.89億 人" to "4.89億",
            "월간 시청자 4.89억명" to "4.89억",
            "每月听众：4.89亿" to "4.89亿",
            "4.89億位每月觀眾" to "4.89億",
            "每月 489M 位觀眾" to "489M",
            "Maandelijks publiek van 489${nbsp}mln." to "489${nbsp}mln.",
            "489${nbsp}mil. de ascultători lunari" to "489${nbsp}mil.",
            "489${nbsp}mln${nbsp}odbiorców miesięcznie" to "489${nbsp}mln",
            "Κοινό 489${nbsp}εκ.${nbsp}ατόμων τον μήνα" to "489${nbsp}εκ.",
            "48.9${nbsp}কো জন মাসিক দর্শক" to "48.9${nbsp}কো",
        )
        for ((text, count) in samples) assertEquals(text, count, ArtistMonthlyListeners.youTubeMonthlyCount(text))
    }

    @Test
    fun `subscribers, views and bare types are never taken for listeners`() {
        for (text in listOf(
            "28,7${nbsp}M de suscriptores", "28.7M subscribers", "1382${nbsp}M de visualizaciones", "1.3B views", "Artista", "Artist", "", null,
        )) {
            assertNull(text, ArtistMonthlyListeners.youTubeMonthlyCount(text))
        }
    }

    @Test
    fun `a card counts only a wording it knows, a header keeps the number it already showed`() {
        fun page(text: String?, count: String?) = ArtistPage(
            artist = ArtistItem(id = "UCx", title = "x", thumbnail = null, shuffleEndpoint = null, radioEndpoint = null),
            sections = emptyList(),
            description = null,
            subscriberCountText = "28,7",
            monthlyListenerCount = count,
            monthlyListenerText = text,
        )
        // The old cut count («489» of «489 M») gives way to the header's own text.
        assertEquals("489${nbsp}M", ArtistMonthlyListeners.pageCount(page("489${nbsp}M usuarios mensuales", "489")))
        assertEquals("489${nbsp}M", ArtistMonthlyListeners.headerCount(page("489${nbsp}M usuarios mensuales", "489")))
        // A wording not known yet: the cards never guess (they go on to Spotify, else nothing); the artist's own header keeps the
        // number it showed before this row, so no language loses its chip.
        assertNull(ArtistMonthlyListeners.pageCount(page("489 kuukausikuulijaa", "489")))
        assertEquals("489", ArtistMonthlyListeners.headerCount(page("489 kuukausikuulijaa", "489")))
        assertNull(ArtistMonthlyListeners.pageCount(page(null, null)))
        assertNull(ArtistMonthlyListeners.headerCount(page(null, null)))
        assertNull(ArtistMonthlyListeners.pageCount(null))
        assertFalse(main("utils/ArtistMonthlyListeners.kt").substringAfter("private suspend fun ask(").substringBefore("private suspend fun download(")
            .contains("headerCount("))
        // Never the subscribers.
        assertFalse(main("utils/ArtistMonthlyListeners.kt").contains("subscriberCountText"))
    }

    @Test
    fun `one resolver - YouTube, then Spotify, then nothing - cached, two at a time, never with data saver or offline`() {
        val resolver = main("utils/ArtistMonthlyListeners.kt")
        assertEquals(2, ArtistMonthlyListeners.MAX_PARALLEL)
        assertEquals(7L * 24 * 60 * 60 * 1000, ArtistMonthlyListeners.KEEP_MS)
        assertTrue(ArtistMonthlyListeners.MAX_ENTRIES in 1..2000)
        assertTrue(resolver.contains("private val lookups = Semaphore(MAX_PARALLEL)"))
        assertTrue(resolver.contains("private const val FILE = \"artist_monthly_listeners.json\""))
        // «Ahorro de datos» stops lookups on mobile data only (row 992's rule); none offline.
        assertTrue(resolver.contains("if (onMobile && context.dataStore.getNonBlocking(DataSaverEnabledKey, false)) return@withLock held"))
        assertTrue(resolver.contains("if (cm?.activeNetwork == null && cm != null) return@withLock held"))
        assertTrue(resolver.contains("val show = remember { context.dataStore.getNonBlocking(ShowMonthlyListenersKey, true) }"))
        assertTrue(resolver.contains("delay(ArtistMonthlyListeners.LOOKUP_DELAY_MS)"))
        // The chain, in the owner's order: the page already on the phone, else the light artist search, else one page download;
        // then Spotify.
        val ask = resolver.substringAfter("private suspend fun ask(").substringBefore("private suspend fun download(")
        val kept = ask.indexOf("ArtistPageCache.load(context, artistId)")
        val search = ask.indexOf("YouTube.search(name, YouTube.SearchFilter.FILTER_ARTIST")
        val download = ask.indexOf("download(context, artistId)")
        val spotify = ask.indexOf("spotifyPending = true, spotifyName = spotifyName")
        assertTrue(kept in 0 until search && search < download && download < spotify)
        assertTrue(ask.contains("if (kept == null && name.isNotEmpty()) {"))
        // The search is not the user's: it goes without their account (no search history, no recommendations), theirs keep it.
        assertTrue(ask.contains("YouTube.search(name, YouTube.SearchFilter.FILTER_ARTIST, anonymous = true)"))
        val youTube = innertube("YouTube.kt")
        assertTrue(youTube.contains("suspend fun search(query: String, filter: SearchFilter, anonymous: Boolean = false): Result<SearchResult>"))
        assertTrue(youTube.contains("innerTube.search(WEB_REMIX, query, filter.value, noLogin = anonymous)"))
        val innerSearch = innertube("InnerTube.kt").substringAfter("suspend fun search(").substringBefore("suspend fun ")
        assertTrue(innerSearch.contains("noLogin: Boolean = false,"))
        assertTrue(innerSearch.contains("accountOrGuest(withAccount = !noLogin && cookie != null) { login ->"))
        assertTrue(innerSearch.contains("ytClient(client, setLogin = login)"))
        assertTrue(innerSearch.contains("if (login) dataSyncId else null"))
        assertTrue(ask.indexOf("pageCount(page)") in download until spotify)
        // The page downloaded is kept for the artist page (row 992), and only so many a day on mobile data.
        assertTrue(resolver.substringAfter("private fun takeDownload(").substringBefore("private suspend fun download(")
            .contains("if (!pageAllowed(onMobile, pageDay, pagesThatDay, today)) return false"))
        assertTrue(ask.contains("if (!takeDownload(context, onMobile)) return Step.DayUsedUp"))
        assertTrue(resolver.substringAfter("private suspend fun download(").substringBefore("private suspend fun askSpotify(")
            .contains("ArtistPageCache.save(context, artistId, page)"))
        // The day's mobile downloads used up: that artist waits until tomorrow (the search is not repeated every 20 min).
        assertTrue(resolver.contains("step is Step.DayUsedUp -> retryAt[artistId] = (time / DAY_MS + 1) * DAY_MS"))
        // Saved waits are capped when read back, so a clock that was ahead holds nothing back for hours or days.
        assertTrue(resolver.contains("retryAt.putIfAbsent(id, minOf(at, now + MAX_RETRY_WAIT_MS))"))
        assertTrue(resolver.contains("minOf(stored?.spotifyPausedUntil ?: 0L, now + SPOTIFY_PAUSE_MS)"))
        assertEquals(24L * 60 * 60 * 1000, ArtistMonthlyListeners.MAX_RETRY_WAIT_MS)
        assertEquals(40, ArtistMonthlyListeners.MAX_PAGES_PER_DAY_ON_MOBILE)
        assertTrue(ArtistMonthlyListeners.pageAllowed(onMobile = false, pageDay = 9, pagesThatDay = 999, today = 9))
        assertTrue(ArtistMonthlyListeners.pageAllowed(onMobile = true, pageDay = 9, pagesThatDay = 39, today = 9))
        assertFalse(ArtistMonthlyListeners.pageAllowed(onMobile = true, pageDay = 9, pagesThatDay = 40, today = 9))
        assertTrue(ArtistMonthlyListeners.pageAllowed(onMobile = true, pageDay = 8, pagesThatDay = 40, today = 9))
        // «YouTube has none», the retry times, the Spotify pause and the day's count survive a restart; the file is replaced whole.
        val stored = resolver.substringAfter("private data class Stored(").substringBefore(")\n")
        for (field in listOf("val known:", "val retryAt:", "val spotifyPausedUntil:", "val pageDay:", "val pagesThatDay:")) {
            assertTrue(field, stored.contains(field))
        }
        assertTrue(resolver.contains("val spotifyPending: Boolean = false,"))
        assertTrue(resolver.contains("if (!temp.renameTo(File(dir, FILE))) temp.delete()"))
        assertTrue(resolver.contains("loadLock.withLock {"))
        // A pending artist goes straight to Spotify: YouTube is not asked again; «YouTube has none» is kept before Spotify is asked.
        assertTrue(resolver.contains("val step = if (held != null) Step.Found(held) else lookups.withPermit { ask(context, artistId, artistName, onMobile) }"))
        assertTrue(resolver.contains("if (held == null && step is Step.Found && step.known.spotifyPending) keep(context, artistId, step.known)"))
        // Spotify: off the main thread, one at a time OUTSIDE the two YouTube lookups, and a read that waits too long trips the pause.
        assertTrue(resolver.contains("spotifySteps.withPermit { withContext(Dispatchers.IO) { askSpotify(step.known.spotifyName.orEmpty()) } }"))
        assertTrue(resolver.contains("private val spotifySteps = Semaphore(1)"))
        assertFalse(resolver.substringAfter("private suspend fun ask(").substringBefore("private fun takeDownload(").contains("askSpotify("))
        assertTrue(resolver.contains("val value = withTimeoutOrNull(SPOTIFY_READ_TIMEOUT_MS) {"))
        assertTrue(resolver.contains("if (!answered) status = 429"))
        // Nothing about the user's artists reaches the shared log.
        assertFalse(resolver.contains("Timber") || resolver.contains("AppLogger"))
        assertTrue(ArtistMonthlyListeners.asksFor("UCIaFw5VBEK8qaW6nRpx_qnw"))
        // Spotify: the anonymous token DiscoveryRepository holds, and one pause for every read of this line.
        val spotifyRead = resolver.substringAfter("private suspend fun <T> spotifyRead(").substringBefore("fun countText(")
        assertTrue(spotifyRead.contains("DiscoveryRepository.anonymousRead {"))
        assertTrue(spotifyRead.contains("if (!called || status == 401 || status == 429 || spotifyFailures >= SPOTIFY_FAILURES_TO_PAUSE) {"))
        assertEquals(30L * 60 * 1000, ArtistMonthlyListeners.SPOTIFY_PAUSE_MS)
        assertFalse(resolver.contains("SpotifyArtistInfo.fetch") || resolver.contains("spotifyInfoCache"))
        assertFalse(ArtistMonthlyListeners.asksFor("apple:123"))
    }

    @Test
    fun `Spotify counts only for its top hit, and only when no other hit has that exact name`() {
        fun a(id: String, name: String) = SpotifyArtist(id = id, name = name)
        assertEquals("1", ArtistMonthlyListeners.spotifyArtistFor(listOf(a("1", "Coldplay"), a("2", "Coldplay Tribute")), "coldplay"))
        assertEquals("1", ArtistMonthlyListeners.spotifyArtistFor(listOf(a("1", "Beyoncé")), "Beyonce"))
        // Two artists of that exact name: whose listeners they are is unknown, so none.
        assertNull(ArtistMonthlyListeners.spotifyArtistFor(listOf(a("1", "Luna"), a("2", "Luna")), "Luna"))
        // The exact name is not Spotify's top hit: a namesake's millions are not taken.
        assertNull(ArtistMonthlyListeners.spotifyArtistFor(listOf(a("1", "Luna Llena"), a("2", "Luna")), "Luna"))
        assertNull(ArtistMonthlyListeners.spotifyArtistFor(emptyList(), "Luna"))
        assertNull(ArtistMonthlyListeners.spotifyArtistFor(listOf(a("1", "Luna")), " "))
    }

    @Test
    fun `YouTube's card lines are kept for the resolver wherever an artist card is parsed`() {
        val line = "audienceText = renderer.flexColumns.getOrNull(1)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.audienceText(),"
        assertTrue(innertube("pages/SearchPage.kt").contains(line))
        assertTrue(innertube("pages/SearchSuggestionPage.kt").contains(line))
        val summary = innertube("pages/SearchSummaryPage.kt")
        assertTrue(summary.contains(line))
        assertTrue(summary.contains("audienceText = renderer.subtitle.runs?.audienceText(),"))
        for (page in listOf("pages/HomePage.kt", "pages/RelatedPage.kt", "pages/ArtistPage.kt")) {
            assertTrue(page, innertube(page).contains("audienceText = renderer.subtitle?.runs?.audienceText(),"))
        }
        assertTrue(innertube("YouTube.kt").contains("monthlyListenerText = response.header?.musicImmersiveHeaderRenderer?.monthlyListenerCount?.runs"))
    }

    @Test
    fun `the line sits under the artist's name on every artist card, and the headers say the same words`() {
        val call = "iad1tya.echo.music.utils.rememberArtistMonthlyListeners("
        assertTrue(main("ui/newui/AuraArtistItemsScreen.kt").substringAfter("internal fun AuraSimilarArtistCard(").substringBefore("\n}\n")
            .contains("subtitle = ${call}item),"))
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.substringAfter("internal fun AuraTypedYtCoverCard(").substringBefore("\n}\n")
            .contains("subtitle = if (item is ArtistItem) ${call}item) else auraYtSubtitle(item),"))
        assertTrue(home.contains("${call}item.id, item.artist.name, null)"))
        assertTrue(main("ui/newui/AuraSearchSuggestions.kt").substringAfter("internal fun auraSearchYtSubtitle(").substringBefore("\n}\n")
            .contains("is ArtistItem -> ${call}item)"))
        assertTrue(main("ui/tv/TvTiles.kt").contains("round = true, artist = this)"))
        assertTrue(main("ui/tv/TvComponents.kt").contains("tile.artist?.let { ${call}it).orEmpty() } ?: tile.subtitle"))
        assertEquals(2, Regex(Regex.escape("is ArtistItem -> ${call}item)")).findAll(main("ui/component/Items.kt")).count())

        // Headers: «N oyentes mensuales», never the old «N Mensuales», behind «Ver oyentes mensuales».
        for (path in listOf("ui/newui/AuraArtistScreen.kt", "ui/newui/AuraPlayerInfo.kt", "ui/tv/TvArtistScreen.kt", "ui/tv/TvArtistInfo.kt")) {
            val text = main(path)
            assertFalse(path, text.contains("R.string.monthly_listeners)"))
            assertTrue(path, text.contains("R.string.artist_monthly_listeners"))
            assertTrue(path, text.contains("ArtistMonthlyListeners.headerCount("))
            assertTrue(path, text.contains("rememberPreference(ShowMonthlyListenersKey, defaultValue = true)"))
        }
        assertTrue(main("ui/tv/TvArtistInfo.kt").contains("ArtistMonthlyListeners.headerCount(page)?.takeIf { showMonthlyListeners }"))
        // The wide search pane: the card's own line (its switch, then Spotify), never the subscribers.
        val pane = main("ui/newui/AuraSearchDetailPane.kt").substringAfter("private fun PaneYtArtist(").substringBefore("\n}\n")
        assertTrue(pane.contains("${call}\n        artist.id, artist.title, page?.monthlyListenerText ?: item.audienceText,"))
        assertTrue(pane.contains("val lines = listOfNotNull(listeners)"))
        assertFalse(pane.contains("subscriberCountText"))
        // The page the pane downloads is kept, so the listeners line and the artist page do not download it again.
        assertTrue(pane.contains("YouTube.artist(item.id).onSuccess { iad1tya.echo.music.utils.ArtistPageCache.save(env.context, item.id, it) }"))
        // The Spotify line of the artist page stays.
        assertTrue(main("ui/newui/AuraArtistScreen.kt").contains("R.string.artist_spotify_monthly_listeners"))

        val res = File(root, "app/src/main/res")
        for ((dir, words) in mapOf(
            "values" to "monthly listeners", "values-es" to "oyentes mensuales", "values-fr" to "auditeurs mensuels",
            "values-fa" to "شنونده ماهانه", "values-tr" to "aylık dinleyici",
        )) {
            assertTrue(dir, File(res, "$dir/echo_strings.xml").readText().contains("<string name=\"artist_monthly_listeners\">%1\$s $words</string>"))
        }
    }
}
