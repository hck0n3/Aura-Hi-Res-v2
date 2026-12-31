package iad1tya.echo.music.stats

import iad1tya.echo.music.stats.ListeningStats.ArtistInfo
import iad1tya.echo.music.stats.ListeningStats.Play
import iad1tya.echo.music.stats.ListeningStats.SongInfo
import iad1tya.echo.music.stats.WrappedBuilder.Card
import iad1tya.echo.music.stats.WrappedBuilder.Personality
import iad1tya.echo.music.stats.WrappedBuilder.Story
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 910 — «Tu año en Aura»: the cards built from the year's numbers, the «too little data» case, the
 * «personalidad» line, when Inicio offers the card, and a source guard that nothing but the shared image leaves the phone.
 */
class WrappedBuilderTest {
    private val min = 60_000L
    private val year = ListeningStats.year(2026)

    private fun songs(n: Int) = (1..n).associate { i ->
        "s$i" to SongInfo("s$i", "Song $i", listOf(ArtistInfo("UC$i", "Artist $i")), "MPREb_$i", "Album $i", 180 + i * 7, null)
    }

    private fun plays(count: Int, minutesEach: Long, hour: Int = 15, songCount: Int = 6): List<Play> =
        (0 until count).map { i -> Play("s${i % songCount + 1}", LocalDateTime.of(2026, 3, 1 + i % 25, hour, 0), minutesEach * min) }

    private fun summary(plays: List<Play>, songCount: Int = 6, today: LocalDate? = null) =
        ListeningStats.summarize(year, plays, songs(songCount), today = today)

    @Test
    fun `too little data says so instead of empty cards`() {
        val few = WrappedBuilder.build(summary(plays(3, 20)))
        assertEquals(Story.TooLittle(plays = 3, minutes = 60), few)
        val short = WrappedBuilder.build(summary(plays(12, 1)))
        assertTrue("12 plays but only 12 minutes", short is Story.TooLittle)
        val nothing = WrappedBuilder.build(summary(emptyList()))
        assertEquals(Story.TooLittle(0, 0), nothing)
    }

    @Test
    fun `a full year gives the cards in order, ending with the shareable summary`() {
        val story = WrappedBuilder.build(summary(plays(40, 4))) as Story.Ready
        val kinds = story.cards.map { it::class.simpleName }
        assertEquals("Intro", kinds.first())
        assertEquals("Final", kinds.last())
        assertTrue(kinds.containsAll(listOf("Minutes", "TopArtists", "TopSongs", "TopAlbums", "TopDay", "LongestStreak", "PersonalityLine")))
        assertFalse("no genre known: no genre card", kinds.contains("TopGenres"))
        // Owner 2026-12-05 («está muy básico»): the weekday, the hour, the #1 artist's share and the most repeated song.
        // Owner 2026-12-06 (row 964, «muy repetitivo y aburrido»): the story opens with how the period began.
        assertEquals(
            listOf("Intro", "FirstSong", "Minutes", "TopWeekday", "TopHour", "TopArtists", "ArtistShare", "TopSongs", "MostRepeated", "TopAlbums"),
            kinds.take(10),
        )
        assertEquals("every listen was at 15:00", Card.TopHour(15, 160 * min), story.cards.filterIsInstance<Card.TopHour>().single())
        val weekday = story.cards.filterIsInstance<Card.TopWeekday>().single()
        assertEquals("March 1, 8, 15 and 22 were Sundays: seven of the listens", java.time.DayOfWeek.SUNDAY, weekday.day)
        assertEquals(7 * 4 * min, weekday.playTimeMs)
        val share = story.cards.filterIsInstance<Card.ArtistShare>().single()
        assertEquals("seven of the forty listens are the #1 artist's", 17, share.percent)
        assertEquals(story.cards.filterIsInstance<Card.TopArtists>().single().entries.first(), share.artist)
        assertEquals(7, story.cards.filterIsInstance<Card.MostRepeated>().single().song.plays)
        val once = WrappedBuilder.build(summary((1..12).map { Play("s$it", LocalDateTime.of(2026, 3, it, 9, 0), 5 * min) }, songCount = 12)) as Story.Ready
        assertTrue("no song heard twice: no «most repeated» story", once.cards.none { it is Card.MostRepeated })
        assertEquals("one artist in twelve, a twelfth of the time", 8, once.cards.filterIsInstance<Card.ArtistShare>().single().percent)
        val minutes = story.cards.filterIsInstance<Card.Minutes>().single()
        assertEquals(160L, minutes.minutes)
        assertEquals(40, minutes.plays)
        assertEquals(5, story.cards.filterIsInstance<Card.TopSongs>().single().entries.size)
        val final = story.cards.last() as Card.Final
        assertEquals(160L, final.minutes)
        assertTrue(final.topArtist!!.startsWith("Artist"))
        assertNull(final.topGenre)
    }

    @Test
    fun `the personality line comes from the user's own hours and artists`() {
        assertEquals(Personality.NIGHT_OWL, WrappedBuilder.personality(summary(plays(20, 5, hour = 23))))
        assertEquals(Personality.EARLY_BIRD, WrappedBuilder.personality(summary(plays(20, 5, hour = 7))))
        assertEquals(Personality.LOYAL_FAN, WrappedBuilder.personality(summary(plays(20, 5, songCount = 1), songCount = 1)))
        assertEquals(Personality.ALL_ROUNDER, WrappedBuilder.personality(summary(plays(20, 5))))
        val marathon = (0 until 10).map { Play("s${it % 6 + 1}", LocalDateTime.of(2026, 5, 1 + it % 2, 15, 0), 60 * min) }
        assertEquals(Personality.MARATHON, WrappedBuilder.personality(summary(marathon)))
        assertEquals(Personality.ALL_ROUNDER, WrappedBuilder.personality(summary(emptyList())))
    }

    @Test
    fun `Inicio offers the card in December and early January, never a hidden year`() {
        assertEquals(2026, WrappedBuilder.homeCardYear(LocalDate.of(2026, 12, 1), null))
        // Owner 2026-12-03: as long as Spotify keeps its recap (until January 16).
        assertEquals(2026, WrappedBuilder.homeCardYear(LocalDate.of(2027, 1, 16), null))
        assertNull(WrappedBuilder.homeCardYear(LocalDate.of(2027, 1, 17), null))
        assertNull(WrappedBuilder.homeCardYear(LocalDate.of(2026, 11, 30), null))
        assertNull("hidden this year", WrappedBuilder.homeCardYear(LocalDate.of(2026, 12, 20), 2026))
        assertEquals("comes back next December", 2027, WrappedBuilder.homeCardYear(LocalDate.of(2027, 12, 2), 2026))
        assertEquals(2026, WrappedBuilder.wrappedYear(LocalDate.of(2027, 1, 3)))
        assertEquals(2026, WrappedBuilder.wrappedYear(LocalDate.of(2026, 11, 27)))
        assertEquals(YearMonth.of(2026, 10), WrappedBuilder.wrappedMonth(LocalDate.of(2026, 11, 2)))
        assertEquals(YearMonth.of(2026, 11), WrappedBuilder.wrappedMonth(LocalDate.of(2026, 11, 27)))
    }

    @Test
    fun `Inicio offers the card only when the screen would show the summary`() {
        assertFalse("25 synced listens with 12 minutes are too little", WrappedBuilder.hasEnough(plays = 25, minutes = 12))
        assertFalse(WrappedBuilder.hasEnough(plays = 9, minutes = 600))
        assertTrue(WrappedBuilder.hasEnough(plays = 10, minutes = 30))
        val short = summary(plays(12, 1))
        assertEquals(WrappedBuilder.hasEnough(short), WrappedBuilder.hasEnough(short.plays, short.minutes))
        val card = main("ui/newui/AuraWrappedScreen.kt").substringAfter("internal fun AuraWrappedHomeCard(")
            .substringBefore("internal fun AuraStatsWrappedEntries(")
        assertTrue(card.contains("WrappedBuilder.hasEnough(plays, database.statsPlayTimeInRange(range.startStored, range.endStored) / 60_000L)"))
        assertTrue(card.contains("if (!enough) return"))
        val dao = main("db/DatabaseDao.kt")
        assertTrue(dao.contains("@Query(\"SELECT COALESCE(SUM(MAX(playTime, 0)), 0) FROM event WHERE timestamp >= :fromTimeStamp AND timestamp < :toTimeStamp\")\n    suspend fun statsPlayTimeInRange("))
    }

    @Test
    fun `the route argument names a year or a month and nothing else`() {
        assertEquals("2026", WrappedBuilder.yearArg(2026))
        assertEquals("2026-03", WrappedBuilder.monthArg(YearMonth.of(2026, 3)))
        val y = WrappedBuilder.parse("2026")!!
        assertEquals(WrappedBuilder.Kind.YEAR, y.kind)
        assertEquals(ListeningStats.year(2026), y.range)
        val m = WrappedBuilder.parse("2026-02")!!
        assertEquals(WrappedBuilder.Kind.MONTH, m.kind)
        assertEquals(ListeningStats.month(YearMonth.of(2026, 2)), m.range)
        for (bad in listOf(null, "", "26", "2026-13", "2026-1", "x2026", "2026/02")) assertNull(bad, WrappedBuilder.parse(bad))
    }

    // ── Nothing leaves the phone ──────────────────────────────────────────────────────────────────────────────────────

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    private fun code(src: String) = src.lines().filterNot { val t = it.trimStart(); t.startsWith("//") || t.startsWith("*") || t.startsWith("/*") }
        .joinToString("\n") { it.substringBefore("// ") }

    /**
     * Owner 2026-12-03 (the hub and the stories: «no hay portadas de artista … algo así como lo que ofrece Spotify»): the
     * screen now shows the artwork the app shows everywhere, fetches the photo of an artist with none from that artist's
     * page (like the library sync, capped, once per opening) and plays a preview of the user's own songs. The listening
     * data itself still never leaves the phone: no AI, no sync, no crash reporter, no free text in the share; the numbers
     * are still computed by the pure files, which stay off the network entirely.
     */
    @Test
    fun `the listening data never leaves the phone - only artwork, the artist photo and the preview reach the network`() {
        val pure = listOf(
            "stats/ListeningStats.kt", "stats/StatsDedupe.kt", "stats/StatsRows.kt", "stats/StatsFormat.kt", "stats/WrappedBuilder.kt",
            "stats/WrappedHub.kt", "ui/newui/AuraStatsHabits.kt", "utils/WrappedImage.kt", "utils/WrappedImageLayout.kt",
        )
        val screens = listOf(
            "viewmodels/WrappedViewModel.kt", "ui/newui/AuraWrappedScreen.kt", "ui/newui/AuraWrappedStories.kt",
            "ui/newui/AuraWrappedTopSongs.kt", "ui/tv/TvWrappedScreen.kt", "ui/newui/AuraWrappedCharts.kt",
        )
        val forbidden = listOf(
            "YouTube", "innertube", "OkHttp", "okhttp3", "HttpURLConnection", "java.net.URL", "URL(", "ktor", "HttpClient",
            "Retrofit", "AiPlaylist", "GenreCache.enrich", "iTunes", "Firebase", "CrashReporter", "reportException",
            "DeviceSync", "LibrarySync", "AccountPush", "WorkManager", "EXTRA_TEXT",
        )
        for (f in pure + screens) {
            val src = code(main(f))
            for (word in forbidden) {
                if (word in listOf("YouTube", "innertube") && f == "viewmodels/WrappedViewModel.kt") continue
                assertFalse("$f uses $word", src.contains(word))
            }
        }
        // Images: the screens draw the artwork the app draws everywhere (AuraCover / AuraStableCoverImage). The ONE image
        // they fetch themselves is the shared card's artwork, and it is the very request the screen already made (the
        // upgraded URL at the 512 px bucket the story artwork decodes to), so it comes from the cache, at the screen's quality.
        val imageApis = listOf("imageLoader", "ImageLoader", "ImageRequest", "AsyncImage")
        for (f in pure + screens - "ui/newui/AuraWrappedScreen.kt") {
            val src = code(main(f))
            for (api in imageApis) assertFalse("$f loads an image itself ($api)", src.contains(api))
        }
        val shareScreen = code(main("ui/newui/AuraWrappedScreen.kt"))
        assertEquals("one image fetched by the screen itself", 1, Regex("""\.imageLoader\.execute\(""").findAll(shareScreen).count())
        assertEquals(1, Regex("""ImageRequest\.Builder\(""").findAll(shareScreen).count())
        assertTrue("through the screen's cover request", shareScreen.contains(".data(auraWrappedShareArtRequest(url))"))
        assertTrue(shareScreen.contains("internal fun auraWrappedShareArtRequest(url: String): String = upgradeAuraYoutubeCover(url).resize(512, 512)"))
        assertFalse("never the raw URL", shareScreen.contains(".data(url)"))
        val cover = code(main("ui/newui/AuraContent.kt"))
        // Row 1003: the cover's first request is now the first step of its chain (drawn at once, as before): the upgraded URL
        // at the screen's size, i.e. the same request as the shared card's.
        assertTrue("the screen's covers upgrade the same way", cover.contains("val chain = remember(url, fallbackUrl, decodeTo, lean, listArt, largeFrame) { AuraCoverChain.of(url, fallbackUrl, ::requestData, asIs = storedListArt, largeFrame = largeFrame) }"))
        assertTrue(cover.contains("var painted by remember(identity) { mutableStateOf(chain.steps.firstOrNull()) }"))
        val chain = code(main("ui/newui/AuraCoverChain.kt"))
        assertTrue(chain.contains("var current = raw?.takeIf { it.isNotBlank() }?.let(::upgradeAuraYoutubeCover) ?: return emptyList()"))
        assertTrue(chain.contains("steps += request(current)"))
        val url = "https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg"
        assertEquals(
            iad1tya.echo.music.ui.newui.upgradeAuraYoutubeCover(url) + "#512",
            iad1tya.echo.music.ui.newui.AuraCoverChain.of(url, "https://lh3.googleusercontent.com/x=w60") { "$it#512" }.steps.first(),
        )
        assertTrue("and ask for the same size", cover.contains("?: if (decodeTo != null) picture.resize(decodeTo, decodeTo) else picture"))
        val storyArt = code(main("ui/newui/AuraWrappedStories.kt"))
        assertEquals("the backdrop and the hero artwork decode to 512", 2, Regex("""decodeTo = 512,""").findAll(storyArt).count())
        assertTrue("the shared URL is the one AuraCover draws", storyArt.contains("val coverUrl: String? get() = youtubeCoverOrFallback(seed, url)"))
        // The view model's one call out: the artist page of an artist with no photo, for its picture only.
        val vm = code(main("viewmodels/WrappedViewModel.kt"))
        assertEquals("only the artist page", listOf("YouTube.artist(id)"), Regex("""YouTube\.[a-zA-Z]+\([a-z]*\)""").findAll(vm).map { it.value }.toList())
        assertEquals(1, Regex("""\bYouTube\.""").findAll(vm).count())
        assertTrue("capped and only when missing", vm.contains("val missing = WrappedHub.artistsNeedingPhoto("))
        assertTrue("for the picture only", vm.contains("YouTube.artist(id).getOrNull()?.artist?.thumbnail"))
        assertTrue("stored like the library sync does", vm.contains("database.update(row.copy(thumbnailUrl = thumb))"))
        assertFalse("never in a loop or on a timer", Regex("""while \(|delay\(|repeat\(""").containsMatchIn(vm))
        assertTrue("logs the class name only", vm.contains("Timber.w(\"Wrapped artist photo failed: %s\", e.javaClass.simpleName)"))

        val screen = code(main("ui/newui/AuraWrappedScreen.kt"))
        assertEquals("one way out: the share sheet, with the image only", 1, Regex("""Intent\.ACTION_SEND\b""").findAll(screen).count())
        assertTrue(screen.contains("putExtra(Intent.EXTRA_STREAM, uri)"))
        assertTrue("only after the user taps the share button", screen.contains("ActionLog.tap(ActionId.WRAPPED_SHARE)"))
        assertTrue("the image stays in the private cache", screen.contains("WrappedImage.saveForShare(context, image)"))
        assertFalse("never the public gallery (MediaStore)", screen.contains("saveBitmapAsFile("))
        val image = code(main("utils/WrappedImage.kt"))
        assertTrue(image.contains("val dir = File(context.cacheDir, \"images\").apply { mkdirs() }"))
        assertTrue("one fixed file, overwritten", image.contains("private const val SHARE_FILE = \"aura_wrapped.png\""))
        assertTrue(image.contains("FileProvider.getUriForFile(context, \"\${context.packageName}.FileProvider\", file)"))
        assertFalse(image.contains("MediaStore"))
        assertTrue(
            "the artwork and the lines fit above the footer (WrappedImageLayoutTest)",
            image.contains("val plan = WrappedImageLayout.plan(y, bottom, hasArt, shown.size)") &&
                image.contains("for (line in shown.take(plan.lineCount)) {"),
        )
    }

    @Test
    fun `the screen is reachable, battery-safe and works with the remote`() {
        val nav = main("ui/screens/NavigationBuilder.kt")
        assertTrue(nav.contains("route = \"wrapped/{period}\","))
        assertTrue(nav.contains("iad1tya.echo.music.ui.newui.AuraWrappedScreen(navController)"))
        val stats = main("ui/newui/AuraStatsScreen.kt")
        assertTrue(stats.contains("AuraStatsWrappedEntries(navController = navController, modifier = Modifier.animateItem())"))
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("item(key = \"aura_home_wrapped\", contentType = \"aura_home_wrapped\") {"))
        val header = home.indexOf("key = \"aura_home_header\"")
        val quick = home.indexOf("key = \"aura_home_quick_access\"")
        val wrapped = home.indexOf("key = \"aura_home_wrapped\"")
        val chips = home.indexOf("key = \"aura_home_chips\"")
        // Owner 2026-12-03 («que lo muestre así como lo muestra Spotify»): the banner opens Inicio, right under the greeting.
        assertTrue("right after the header, before the four tiles", header in 1 until wrapped && wrapped < quick && quick < chips)
        assertTrue(
            "the «Tu año en Aura» chip leads the chips row, with the banner's window and threshold, hidden banner or not",
            home.contains("WrappedBuilder.homeCardYear(java.time.LocalDate.now(), dismissedYear = null)") &&
                home.contains("item(key = \"aura_home_chip_wrapped\", contentType = \"aura_home_chip_wrapped\") {") &&
                home.indexOf("key = \"aura_home_chip_wrapped\"") < home.indexOf("items(chips, key = { it.title }) { chip ->"),
        )

        val screen = main("ui/newui/AuraWrappedScreen.kt")
        // Since 2026-12-03 the cards are the stories, in their own file.
        val stories = main("ui/newui/AuraWrappedStories.kt")
        for ((name, src) in listOf(
            "screen" to screen, "stories" to stories, "list" to main("ui/newui/AuraWrappedTopSongs.kt"), "tv" to main("ui/tv/TvWrappedScreen.kt"),
            "charts" to main("ui/newui/AuraWrappedCharts.kt"),
        )) {
            assertFalse("$name: no endless animation", Regex("""rememberInfiniteTransition|withFrameNanos|while \(true\)|delay\(""").containsMatchIn(src))
            assertFalse("$name: no blur", src.contains(".blur("))
        }
        assertTrue("the card animates only when it settles", stories.contains("val settled = pagerState.settledPage == page"))
        assertTrue("reduced motion: no animation", stories.contains("if (reducedMotion) snap() else tween(durationMillis = 420)"))
        assertTrue("D-pad right", stories.contains("Key.DirectionRight ->"))
        assertTrue("D-pad left", stories.contains("Key.DirectionLeft ->"))
        assertTrue("OK on the remote", stories.contains("event.key == Key.DirectionCenter || event.key == Key.Enter"))
        assertTrue(
            "← / → turn the cards only from the cards: Mute / Share / Close sit outside that box, so the remote moves between them",
            stories.indexOf("contentDescription = stringResource(R.string.close),") in 0 until stories.indexOf(".onPreviewKeyEvent { event ->"),
        )
        assertTrue("tap left third goes back", stories.contains("if (offset.x < size.width / 3f) {"))
        assertTrue("the Home card asks the database only when it can show", screen.contains("WrappedBuilder.homeCardYear(today, dismissedYear.takeIf { it != 0 }) ?: return"))
    }

    // ── Owner 2026-12-03: the hub page and the stories ────────────────────────────────────────────────────────────────

    @Test
    fun `the hub opens the stories, the playable list, the artists and the albums`() {
        val screen = code(main("ui/newui/AuraWrappedScreen.kt"))
        assertTrue("«¡Vamos allá!» opens the stories at the start", screen.contains("ActionLog.tap(ActionId.WRAPPED_START)\n                onStories(0)"))
        assertTrue("a tile opens its story, or the list", screen.contains(
            "if (tile == WrappedHub.Tile.TOP_SONGS) onOpenList() else onStories(WrappedHub.storyIndex(cards, tile))",
        ))
        assertTrue("an artist opens its page", screen.contains("navController.navigateOnce(\"artist/\${entry.id}\")"))
        assertTrue("an album opens only with its own id", screen.contains("val albumId = WrappedHub.albumRouteId(entry)"))
        assertTrue("artists are round, with their photo", screen.contains("thumbnailUrl = photos[entry.id],"))
        assertTrue("a song plays the list from it", screen.contains("playTopSongs(entry.id, false)"))
        assertTrue("long press: the normal song menu", screen.contains("SongMenu(\n                originalSong = song,"))
        assertTrue("Back closes the list before the screen", screen.contains("BackHandler {"))
        val wideRule = "val wide = isWideLayoutWindow(window.widthDp, window.heightDp) && auraPaneWidthDp() >= AURA_MEDIUM_MIN_WIDTH_DP"
        assertTrue("two columns on a wide window, never a phone on its side", screen.contains(wideRule))

        val list = code(main("ui/newui/AuraWrappedTopSongs.kt"))
        assertTrue(list.contains("play(null, false)"))
        assertTrue("shuffle", list.contains("play(null, true)"))
        assertTrue("save, then open what was saved", list.contains("if (saved) onOpenSaved() else onSave(title)"))
        assertTrue("⋮ and long press open the menu", list.contains("onMenuClick = song?.let { s -> { openMenu(s) } },"))
        assertTrue("the side column only on a wide window, never a phone on its side", list.contains(wideRule))
        assertTrue("the side column scrolls when it is taller than the window", Regex("""\.fillMaxHeight\(\)\s*\.verticalScroll\(rememberScrollState\(\)\)""").containsMatchIn(list))

        val vm = code(main("viewmodels/WrappedViewModel.kt"))
        assertTrue("saved once per visit", vm.contains("if (_savedPlaylistId.value != null) return"))
        assertTrue("never an empty playlist", vm.contains("if (ids.isEmpty()) return"))
        assertTrue("in the top order", vm.contains("insert(PlaylistSongMap(playlistId = playlist.id, songId = id, position = index))"))
        assertTrue("the long list for the hub", vm.contains("limit = WrappedHub.LIST_LIMIT,"))
        assertFalse("never «Guardada» before the list is stored", vm.contains("_savedPlaylistId.value = playlist.id"))
        assertTrue("a failed write is not swallowed", vm.contains("database.withTransaction {") && !vm.contains("database.transaction {"))
        assertTrue("«Guardada» only once the row is there", vm.contains("database.getPlaylistById(playlist.id)?.id"))
        assertTrue(
            "saving again on another opening opens the list already saved",
            vm.contains("firstOrNull { it.playlist.name == name && it.playlist.isLocal && it.playlist.browseId == null }"),
        )
    }

    @Test
    fun `the stories pause the music for a preview, mute it without handing the music back, and every card shares`() {
        val stories = code(main("ui/newui/AuraWrappedStories.kt"))
        assertTrue("the separate preview player, released with the stories", stories.contains("val preview = rememberSongPreviewController()"))
        assertTrue("mute keeps the user's music paused", stories.contains("preview.silence()"))
        assertTrue(
            "in the background the preview stops and the music comes back, as on closing; back in the app, still muted",
            stories.contains("if (event == Lifecycle.Event.ON_STOP) {\n                requested = null\n                muted = true\n                preview.stop()"),
        )
        assertTrue("muted: no preview", stories.contains("        if (muted) {\n            requested = null\n            preview.silence()"))
        // Owner 2026-12-05: under each card the songs of that card's #1, one after another (`WrappedHub.previewQueues`).
        assertTrue(
            "each card plays its own list of songs",
            stories.contains("} else if (ids.isNotEmpty()) {\n            requested = ids.first()\n            preview.playList(ids)"),
        )
        assertTrue("a failed preview is not retried card after card", stories.contains("if (current == null && requested != null) {"))
        assertTrue("Back closes the stories first", stories.contains("BackHandler(onBack = ::close)"))
        assertTrue("every card has its share button", stories.contains("spec = auraWrappedShareSpec(cards[pagerState.currentPage], period, summary, photos),"))
        assertTrue("a phone-like column on a wide window", stories.contains("val storyWidth = if (wide) min(maxWidth, AURA_WRAPPED_STORY_MAX_WIDTH) else maxWidth"))
        assertTrue("never a phone on its side", stories.contains("val wide = isWideLayoutWindow(window.widthDp, window.heightDp) && maxWidth >= AURA_MEDIUM_MIN_WIDTH_DP.dp"))
        assertTrue("a short window: a smaller artwork", stories.contains("val artMax = if (isAuraCompactHeight(window.heightDp)) min(220.dp, maxHeight * 0.3f) else 220.dp"))
        assertTrue("a card taller than the window scrolls", Regex("""\.verticalScroll\(rememberScrollState\(\)\)\s*\.heightIn\(min = viewport\)""").containsMatchIn(stories))

        val controller = code(main("ui/screens/playlist/SongPreviewController.kt"))
        assertTrue("no restart of the song already sounding", controller.contains("if (currentPreviewId != first) startListed(first)"))
        assertTrue(controller.contains("fun silence() = teardown(resumeMain = false)"))
        assertTrue("stop still hands the music back", controller.contains("fun stop() = teardown(resumeMain = true)"))
        assertTrue("release resumes what the preview paused", controller.contains("if (resume) onResumeMain()"))
        assertTrue(
            "the user's own music started from the mini player wins: the preview stops, the stories mute, nothing resumes it later",
            stories.contains("if (now && !was) {\n                requested = null\n                muted = true\n                preview.yieldToMain()") &&
                controller.contains("fun yieldToMain() {\n        mainWasPlaying = false\n        teardown(resumeMain = false)"),
        )

        val screen = code(main("ui/newui/AuraWrappedScreen.kt"))
        assertTrue(
            "online and phone songs are previewed, a cloud song never (the preview player cannot read it)",
            screen.contains("BestSourcePolicy.sourceOf(id) != BestSourcePolicy.Source.CLOUD"),
        )
        assertTrue("the shared picture carries the card's artwork", screen.contains(
            "WrappedImage.render(spec.title, spec.subtitle, spec.lines, footer, top, bottom, accent, art, spec.artCircle)",
        ))
    }
}
