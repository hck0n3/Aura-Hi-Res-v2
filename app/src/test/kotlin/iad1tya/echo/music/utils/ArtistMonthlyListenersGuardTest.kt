package iad1tya.echo.music.utils

import com.music.innertube.models.ArtistItem
import com.music.innertube.pages.ArtistPage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row ROWNE1 (owner 2026-12-06): «Siempre abajo de los nombres de los artistas quiero saber sus oyentes mensuales» and, with none on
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
    fun `the artist page header gives its monthly count, its own wording first`() {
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
        // A wording not known yet: the header field IS the monthly audience, so its number stays.
        assertEquals("489", ArtistMonthlyListeners.pageCount(page("489 kuukausikuulijaa", "489")))
        assertNull(ArtistMonthlyListeners.pageCount(page(null, null)))
        assertNull(ArtistMonthlyListeners.pageCount(null))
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
        assertTrue(resolver.contains("if (context.dataStore.getNonBlocking(DataSaverEnabledKey, false) || !online(context)) return@withLock null"))
        assertTrue(resolver.contains("val show = remember { context.dataStore.getNonBlocking(ShowMonthlyListenersKey, true) }"))
        assertTrue(resolver.contains("delay(ArtistMonthlyListeners.LOOKUP_DELAY_MS)"))
        // The chain, in the owner's order.
        val ask = resolver.substringAfter("private suspend fun ask(").substringBefore("fun countText(")
        val youTube = ask.indexOf("YouTube.artist(artistId)")
        val spotify = ask.indexOf("DiscoveryRepository.artistFacts(context, name)")
        assertTrue(youTube in 0 until spotify)
        assertTrue(ask.indexOf("pageCount(page)") in youTube until spotify)
        // Nothing about the user's artists reaches the shared log.
        assertFalse(resolver.contains("Timber") || resolver.contains("AppLogger"))
        assertTrue(ArtistMonthlyListeners.asksFor("UCIaFw5VBEK8qaW6nRpx_qnw"))
        assertFalse(ArtistMonthlyListeners.asksFor("apple:123"))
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

        // Headers: «N oyentes mensuales», never the old «N Mensuales».
        for (path in listOf(
            "ui/newui/AuraArtistScreen.kt", "ui/newui/AuraPlayerInfo.kt", "ui/newui/AuraSearchDetailPane.kt",
            "ui/tv/TvArtistScreen.kt", "ui/tv/TvArtistInfo.kt",
        )) {
            val text = main(path)
            assertFalse(path, text.contains("R.string.monthly_listeners)"))
            assertTrue(path, text.contains("R.string.artist_monthly_listeners"))
            assertTrue(path, text.contains("ArtistMonthlyListeners.pageCount("))
        }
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
