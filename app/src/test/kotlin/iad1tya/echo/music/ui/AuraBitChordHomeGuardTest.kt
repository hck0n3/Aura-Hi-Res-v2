package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1031 (owner 2026-12-09, beta6 «Aura = BitChord»): the new design's Inicio is BitChord's Home / Explorar — the
 * large heading under the frosted top bar and its blur, «Pedir música» as a glass bar, the four quick buttons as glass pills,
 * BitChord's shelf order and names, and its measurements on every shelf, card, song row and heading. Only in the new design
 * (Ajustes ▸ Apariencia), never on a TV or car screen; with the switch off Inicio is exactly the previous one.
 * Pinned as source text: the gate, the measurements, and that nothing Inicio offered became unreachable.
 */
class AuraBitChordHomeGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the BitChord measurements reach only the new design's Inicio`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        // One gate: the new design on a phone or tablet (newHome), the same one the rest of the new Inicio uses.
        assertTrue(home.contains("val newHomeScale: Float? = if (newDesignOn && !rememberIsTvOrCar()) {"))
        assertTrue(home.contains(") { AuraBitChordHomeScope(enabled = newHome, phone = phoneBitChord) {"))
        assertEquals("one scope", 1, Regex("""AuraBitChordHomeScope\(""").findAll(home).count())
        val local = main("ui/newui/AuraBitChordHome.kt")
        assertTrue(local.contains("internal val LocalAuraBitChordHome = staticCompositionLocalOf { false }"))
        // Each shared piece branches on the local, and only there.
        val content = main("ui/newui/AuraContent.kt")
        val header = content.substringAfter("fun AuraSectionHeader(").substringBefore("\n}\n")
        assertTrue(header.contains("if (LocalAuraBitChordHome.current) {\n        AuraBitChordShelfHeader("))
        val card = content.substringAfter("fun AuraCoverCard(").substringBefore("\n}\n")
        assertTrue(card.contains("val coverShape = if (bitChord && shape == AuraShapes.Artwork) auraBitChordCardShape() else shape"))
        assertTrue(card.contains(".padding(vertical = if (bitChord) 0.dp else 4.dp)"))
        assertTrue(card.contains("val titleStyle = if (bitChord) AuraType.RowTitle else AuraType.CoverTitle"))
        val row = content.substringAfter("fun AuraSongRow(").substringBefore("fun AuraSongPages(")
        assertTrue(row.contains("LocalAuraBitChordHome.current && artworkSize == 50.dp && artworkShape == AuraShapes.Artwork && artworkRatio == 1f"))
        val pages = content.substringAfter("fun AuraSongPages(").substringBefore("\n}\n")
        assertTrue(pages.contains("if (LocalAuraBitChordHome.current) {\n        AuraBitChordSongColumns("))
        val shelf = home.substringAfter("internal fun AuraShelf(").substringBefore("\n}\n")
        assertTrue(shelf.contains("val metrics = LocalAuraShelfMetrics.current ?: auraBitChordHomeShelfMetrics()"))
        assertTrue(shelf.contains("val bottom = if (LocalAuraBitChordHome.current) AURA_BITCHORD_SHELF_BOTTOM else 0.dp"))
        // The request sheet keeps its own look.
        assertTrue(main("ui/newui/AuraMusicRequest.kt").contains("if (sheetOpen) CompositionLocalProvider(LocalAuraBitChordHome provides false) {"))
        // The TV never draws the new Inicio's pieces.
        for (tv in File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty()) {
            val text = tv.readText()
            for (piece in listOf("AuraBitChordHomeScope(", "LocalAuraBitChordHome", "AuraBitChordQuickPills(", "AuraBitChordRequestBar(")) {
                assertFalse("${tv.name}: $piece", text.contains(piece))
            }
        }
    }

    @Test
    fun `BitChord's sizes, as its source has them`() {
        val local = main("ui/newui/AuraBitChordHome.kt")
        assertTrue("26 dp under each shelf", local.contains("internal val AURA_BITCHORD_SHELF_BOTTOM = 26.dp"))
        assertTrue("12 dp card corners", local.contains("remember(scale) { RoundedCornerShape((12f * scale).dp) }"))
        assertTrue("48 dp row artwork", local.contains("internal val AURA_BITCHORD_ROW_ART = 48.dp"))
        assertTrue("7 dp row corners", local.contains("remember(scale) { RoundedCornerShape((7f * scale).dp) }"))
        // Explorar's heading: displayLarge, 16 dp sides, 8 above, 14 below.
        val title = local.substringAfter("internal fun AuraBitChordHomeTitle(").substringBefore("\n}\n")
        assertTrue(title.contains(".padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 8.dp, bottom = 14.dp)"))
        assertTrue(title.contains("style = AuraType.ScreenTitle,"))
        assertTrue("the greeting stays (UI_INVENTORY §10)", title.contains("AuraSectionLabel(greeting)"))
        // SectionHeader: titleMedium on 2 lines, 16 dp sides, 10 dp above and below the text.
        val heading = local.substringAfter("internal fun AuraBitChordShelfHeader(").substringBefore("\n}\n")
        assertTrue(heading.contains("style = AuraType.RowTitle,") && heading.contains("maxLines = 2,"))
        assertTrue(heading.contains(".padding(vertical = 10.dp)"))
        assertTrue("«Ver todo» when the heading opens something", heading.contains("if (onClick != null) {") && heading.contains("R.string.novedades_see_all"))
        assertTrue("«Reproducir todo» stays", heading.contains("R.string.play_all"))
        // Review of row 1031: BitChord's «Show all» style, and «Ver menos» (not «Ver todo») on the open «Favoritos olvidados».
        assertTrue(heading.contains("text = actionLabel ?: stringResource(R.string.novedades_see_all),"))
        assertTrue(heading.contains("style = MaterialTheme.typography.titleSmall,"))
        assertTrue(main("ui/newui/AuraContent.kt").substringAfter("fun AuraSectionHeader(").substringBefore("\n}\n").contains("actionLabel = actionLabel,"))
        val forgotten = main("ui/newui/AuraHomeScreen.kt").substringAfter("item(key = \"aura_forgotten_favorites\"").substringBefore("item(key =")
        assertTrue(forgotten.contains("actionLabel = if (forgottenExpanded) stringResource(R.string.novedades_see_less) else null,"))
        assertTrue(forgotten.contains("{ forgottenExpanded = !forgottenExpanded }"))
        // Top Picks: BitChord's thumbnailBorder.
        assertTrue(main("ui/newui/AuraTopPicks.kt").contains(".border(1.dp, AuraPalette.OnGround.copy(alpha = 0.15f), TopPickShape)"))
    }

    @Test
    fun `the top bar, the blur and the heading`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("val homeChrome = rememberAuraTopChromeScroll(listState)"))
        // Row 1140: the album page's gate and tint (AuraTabTopBlurGuardTest).
        assertTrue(home.contains("val fadeHaze = if (newHome) rememberAuraTopFadeHazeState(phoneDetail = auraDetailTopFadeOn()) else null"))
        assertTrue(home.contains("modifier = Modifier.fillMaxSize().auraTopFadeSource(fadeHaze).tvFocusRestorer(),"))
        assertTrue(home.contains("auraBitChordHomeContentPadding(LocalPlayerAwareWindowInsets.current.asPaddingValues())"))
        val chrome = home.substringAfter("if (newHome) {\n            AuraTopFadeBlur(").substringBefore("\n        }\n")
        assertTrue(chrome.contains("pageColor = { AuraPalette.PageGroundDrawn },"))
        assertTrue(chrome.contains("AuraBitChordHomeTopBar("))
        // Review of row 1031 (rule 7): nothing under the blur moves every frame while music plays. The «sonando» bars (Top Picks'
        // and the rows') hold still under the strip through row 1032's watch, which finds Inicio's list as the blur's source.
        val topPicks = main("ui/newui/AuraTopPicks.kt")
        assertTrue(topPicks.contains("AuraPlayingBars(modifier = Modifier.align(Alignment.TopStart).padding(10.dp))"))
        assertFalse("bars that skip the watch", topPicks.contains("PlayingIndicator("))
        val bars = main("ui/newui/AuraContent.kt").substringAfter("fun AuraPlayingBars(").substringBefore("\n}\n")
        assertTrue(bars.contains("modifier = modifier.auraTopFadeCoverWatch(onUnderTopFade).height(17.dp),"))
        assertTrue(bars.contains("&& !underTopFade"))
        assertTrue(main("ui/newui/AuraFrostedTopBar.kt").contains("this.then(AuraTopFadeSourceElement)"))
        for (path in listOf("ui/newui/AuraHomeScreen.kt", "ui/newui/AuraBitChordHome.kt", "ui/newui/AuraTopPicks.kt", "ui/newui/AuraDiscoveryShelves.kt")) {
            val text = main(path)
            for (loop in listOf("rememberInfiniteTransition", "infiniteRepeatable", "basicMarquee", "withFrameNanos", "animateScrollToPage")) {
                assertFalse("$path: $loop", text.contains(loop))
            }
        }
        // Review of row 1054: the Top Picks drawings (mood, discovery) are the one narrow exception — a single frame loop, run only
        // while the card holds the row's one motion slot AND its top is not under the blur (the same watch as the bars).
        val art = main("ui/newui/AuraTopPickMoodArt.kt")
        for (loop in listOf("rememberInfiniteTransition", "infiniteRepeatable", "basicMarquee", "animateScrollToPage")) {
            assertFalse("AuraTopPickMoodArt.kt: $loop", art.contains(loop))
        }
        assertEquals("one frame loop", 1, Regex(Regex.escape("withFrameNanos {")).findAll(art).count())
        val loopFn = art.substringAfter("private fun auraArtLoopPhase(").substringBefore("\n}\n")
        assertTrue(loopFn.contains("withFrameNanos {") && loopFn.contains("val moving = animate && !iad1tya.echo.music.utils.rememberAuraLightTier()") && loopFn.contains("if (!moving) return@LaunchedEffect"))
        assertEquals("both drawings hold still under the blur", 2,
            Regex(Regex.escape("animate && !quiet.underTopFade)")).findAll(art).count())
        assertEquals("both drawings carry the watch", 2,
            Regex(Regex.escape("Canvas(modifier.auraTopFadeCoverWatch(quiet.onCovered)")).findAll(art).count())
        // Review of row 1031: the header's actions are the shared pill of every tab (row 1032) — the account always, the other
        // four behind the same toggle and log, its gate and its sideways scroll on a narrow bar — never a copy of Inicio's own.
        val bar = main("ui/newui/AuraBitChordHome.kt").substringAfter("internal fun AuraBitChordHomeTopBar(").substringBefore("\n}\n")
        assertTrue(bar.contains("AuraFrostedTopBar("))
        assertTrue(bar.contains("actions = if (auraHasTopActions()) ({ AuraBitChordTopActions(barWidth = barWidth) }) else null,"))
        assertTrue(bar.contains("BoxWithConstraints(") && bar.contains("val barWidth = maxWidth"))
        val shared = main("ui/newui/AuraBitChordLibrary.kt").substringAfter("internal fun AuraBitChordTopActions(").substringBefore("\n}\n")
        assertTrue(shared.contains("AuraTopActionsPart.WithoutAccount") && shared.contains("AuraTopActionsPart.AccountOnly"))
        assertTrue(shared.contains("ActionLog.tap(ActionId.HDR_HEADER_TOGGLE)"))
        assertFalse("no copy of the shared pill in Inicio", main("ui/newui/AuraBitChordHome.kt").contains("HDR_HEADER_TOGGLE"))
        assertFalse("no copy of the shared pill in Inicio", home.contains("HDR_HEADER_TOGGLE"))
        // Review of row 1031: the toggle's state is read inside the bar (its own scope), never at the screen's, so unfolding the
        // actions does not recompose the whole feed.
        // Row 1037 (owner 2026-12-09): no title in Inicio's bar on scroll; the toggle is read by the shared pill inside the bar.
        assertTrue(bar.contains("title = null,"))
        assertFalse("Inicio reads the toggle at screen scope", home.contains("AuraHeaderActions.expanded"))
        // The previous design keeps its header with the wordmark, the greeting and the folding actions.
        val header = home.substringAfter("item(key = \"aura_home_header\"").substringBefore("item(key = \"aura_home_wrapped\"")
        assertTrue(header.indexOf("AuraBitChordHomeTitle(") in 0 until header.indexOf("AuraScreenHeader("))
        assertTrue(header.contains("collapseTrailing = true,") && header.contains("label = auraGreetingFor(accountName),"))
    }

    @Test
    fun `the new Inicio has one 16 dp gutter, the previous design keeps Aura's`() {
        // Review of row 1031: no 21 dp gutter left beside the 16 dp shelves of the new design.
        val home = main("ui/newui/AuraHomeScreen.kt")
        val gutter = "if (newHome) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter"
        val wrapped = home.substringAfter("item(key = \"aura_home_wrapped\"").substringBefore("item(key =")
        assertTrue("Wrapped", wrapped.contains(".padding(horizontal = $gutter, vertical = 4.dp),"))
        assertTrue("sync row", home.contains("modifier = Modifier.padding(horizontal = $gutter, vertical = 8.dp),\n                        ) {\n                            CircularProgressIndicator("))
        val coldEmpty = home.substringAfter("item(key = \"aura_home_cold_empty\"").substringBefore("item(key =")
        assertTrue("cold empty", coldEmpty.contains(".padding(horizontal = $gutter, vertical = 56.dp),"))
        val chipError = home.substringAfter("item(key = \"aura_home_chip_error\"").substringBefore("item(key =")
        assertTrue("chip error", chipError.contains("horizontal = $gutter,"))
        val keepListening = home.substringAfter("val showKlLabels = klGroups.size > 1").substringBefore("AuraShelf")
        assertTrue("local Escuchar de nuevo labels", keepListening.contains("start = $gutter,") && keepListening.contains("end = $gutter,"))
        val skeleton = home.substringAfter("internal fun AuraHomeShelfSkeleton(").substringBefore("\n}\n")
        assertTrue(skeleton.contains("val gutter = if (LocalAuraBitChordHome.current) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter"))
        assertFalse("skeleton", skeleton.contains("AuraSpacing.Gutter)") || skeleton.contains("AuraSpacing.Gutter,"))
        // The discovery shelves: Inicio's albums label; «Lanzamientos por género» and «Radar de novedades» (Novedades) take
        // BitChord's heading and gutter in the new design only.
        val shelves = main("ui/newui/AuraDiscoveryShelves.kt")
        assertTrue(shelves.contains("val labelGutter = if (LocalAuraBitChordHome.current) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter"))
        val genre = shelves.substringAfter("internal fun LazyListScope.auraGenreReleasesItems(")
        assertTrue(genre.contains("bitChord: Boolean = false,"))
        assertTrue(genre.contains("val gutter = if (bitChord) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter"))
        assertTrue(genre.contains("AuraBitChordShelfHeader(title = stringResource(R.string.discovery_genre_releases), subtitle = countryName.ifBlank { null })"))
        assertTrue(genre.contains("} else {\n                AuraSectionHeader(title = stringResource(R.string.discovery_genre_releases), label = countryName.ifBlank { null })"))
        assertFalse("genre releases", genre.contains("AuraSpacing.Gutter)") || genre.contains("= AuraSpacing.Gutter,"))
        assertEquals(2, Regex(Regex.escape("CompositionLocalProvider(LocalAuraShelfMetrics provides shelfMetrics)")).findAll(genre).count())
        val novedades = main("ui/newui/AuraNovedadesScreen.kt")
        assertTrue(novedades.contains("bitChord = bitChord, // Row 1031 (review)"))
        val radar = novedades.substringAfter("item(key = \"aura_novedades_radar_list\"").substringBefore("item(key =")
        assertTrue(radar.contains("CompositionLocalProvider(LocalAuraBitChordHome provides bitChord) { AuraSectionHeader("))
    }

    @Test
    fun `Pedir musica and the quick buttons keep every action`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("bitChordBar = newHome,"))
        val quick = home.substringAfter("item(key = \"aura_home_quick_access\"").substringBefore("item(key = \"aura_home_chips\"")
        assertTrue(quick.indexOf("AuraBitChordQuickPills(") in 0 until quick.indexOf("AuraQuickAccess("))
        val pills = quick.substringAfter("AuraBitChordQuickPills(").substringBefore("} else {")
        for (part in listOf("surprising = isRandomizing,", "onSurprise = onSurprise,", "pins = pins,", "onPinClick = openYtItem,", "onPinLongClick = ytItemMenu,")) {
            assertTrue(part, pills.contains(part))
        }
        val local = main("ui/newui/AuraBitChordHome.kt").substringAfter("internal fun AuraBitChordQuickPills(").substringBefore("private val AURA_BITCHORD_PILL_GAP")
        for (part in listOf(
            "ActionLog.tap(ActionId.HOME_QUICK_LIKED); navController.navigate(\"auto_playlist/liked\")",
            "ActionLog.tap(ActionId.HOME_QUICK_DOWNLOADED); navController.navigate(\"auto_playlist/downloaded\")",
            "ActionLog.tap(ActionId.HOME_QUICK_TOP); navController.navigate(\"top_playlist/\$topSize\")",
            "onClick = onSurprise,",
            "loading = surprising,",
            "val downloadedCount = downloadedCounts.listed(hideVideoSongs)",
            "onLongClick = { onPinLongClick(pin) },",
            "R.string.home_pill_liked", "R.string.home_pill_downloads", "R.string.home_pill_top", "R.string.home_pill_surprise",
        )) {
            assertTrue(part, local.contains(part))
        }
        val request = main("ui/newui/AuraMusicRequest.kt").substringAfter("fun AuraMusicRequestCard(").substringBefore("private fun AuraMusicRequestSheet(")
        assertTrue(request.contains("} else if (bitChordBar) {\n        AuraBitChordRequestBar(\n            loading = state is MusicRequestUiState.Working,\n            onClick = { sheetOpen = true },"))
    }

    @Test
    fun `BitChord's order and names, with every Aura section kept`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("if (newHome && !randomizeHomeOrder) auraBitChordHomeOrder(sections) else sections"))
        // The videos go where BitChord draws its «Recommended music videos»; one shelf, drawn once.
        assertEquals(1, Regex(Regex.escape("item(key = \"aura_home_music_videos\"")).findAll(home).count())
        assertTrue(home.contains("if (section == videosAnchor) musicVideosShelf()") && home.contains("if (videosAnchor == null) musicVideosShelf()"))
        // Find Your Mood follows the lead shelf, so the discovery shelves without a section of their kind go last.
        assertTrue(home.contains("if (discoveryOn && section == HomeSection.MoodAndGenres && !newHome) {"))
        assertTrue(home.contains("if (discoveryOn && (newHome || HomeSection.MoodAndGenres !in homeSections)) {"))
        for (name in listOf("home_bc_listen_again", "home_bc_mixed_for_you", "home_bc_similar_to", "home_bc_recommended_videos", "home_bc_find_your_mood", "home_bc_top_picks")) {
            assertTrue(name, home.contains("R.string.$name"))
        }
        val order = main("ui/newui/AuraBitChordHome.kt").substringAfter("private fun auraBitChordRank(").substringBefore("\n}\n")
        for (section in listOf("KeepListening", "Mixes", "Seasonal", "Discover", "ForgottenFavorites", "MonthTop", "Podcasts",
            "AccountPlaylists", "FromTheCommunity", "is HomeSection.HomePageSection", "NewFromArtists", "MoodAndGenres")) {
            assertTrue(section, order.contains(section))
        }
        // Review of row 1031: the inventory tells the order the code gives (Escuchar de nuevo leads, the mood shelf next).
        val inventory = File(root, "docs/UI_INVENTORY.md").readText()
        assertTrue(inventory.contains("| Orden de las baldas | El de BitChord: **Escuchar de nuevo** abre"))
        assertFalse(inventory.contains("El de BitChord: la primera balda, **«Encuentra tu estado de ánimo»**"))
        val en = File(root, "app/src/main/res/values/echo_strings.xml").readText()
        val es = File(root, "app/src/main/res/values-es/echo_strings.xml").readText()
        assertTrue(es.contains("<string name=\"home_bc_listen_again\">Escuchar de nuevo</string>"))
        assertTrue(es.contains("<string name=\"home_bc_mixed_for_you\">Mixes para ti</string>"))
        assertTrue(es.contains("<string name=\"home_bc_similar_to\">Similar a %1\$s</string>"))
        assertTrue(es.contains("<string name=\"home_pill_surprise\">Sorpréndeme</string>"))
        // Review of row 1031: BitChord's own Spanish (shelf_recommended_music_videos), with its accent.
        assertTrue(es.contains("<string name=\"home_bc_recommended_videos\">Vídeos musicales recomendados</string>"))
        assertTrue(en.contains("<string name=\"home_bc_listen_again\">Listen again</string>"))
    }

    @Test
    fun `row 1055 - BitChord's order, lead shelf, cards and type, on the new Inicio on a phone only`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        // Review of row 1055: BitChord's shelf order stays phone-only; owner 2026-12-11: the hero also opens on wide Inicio.
        assertTrue(home.contains("val phoneBitChord = newHome && homeWindow.widthClass == AuraWidthClass.Compact && !homeWindow.isCompactHeight"))
        assertTrue(main("ui/newui/AuraHomeHero.kt").contains("if (!enabled || window.isCompactHeight) return null"))
        val local = main("ui/newui/AuraBitChordHome.kt")
        assertTrue(local.contains("internal val LocalAuraBitChordHomePhone = staticCompositionLocalOf { false }"))
        assertTrue(local.contains("internal fun auraBitChordHomePhone(): Boolean = LocalAuraBitChordHome.current && LocalAuraBitChordHomePhone.current"))
        assertTrue(local.contains("LocalAuraBitChordHomePhone provides (enabled && phone),"))
        // The week's releases and the country's top where BitChord appends its new releases and charts (new design only).
        assertTrue(home.contains("if (phoneBitChord) auraBitChordDiscoveryAnchors(homeSections) else auraDiscoveryAnchors(homeSections)"))
        // «Escuchar de nuevo» as BitChord's Recents: rows four to a column from both sources; the previous design keeps its cards.
        val kl = home.substringAfter("HomeSection.KeepListening -> {").substringBefore("HomeSection.NewFromArtists -> {")
        assertEquals("both sources, phone only", 2, Regex("""if \(phoneBitChord\) \{\n\s*AuraSongPages\(itemCount = """).findAll(kl).count())
        assertFalse(kl.contains("if (newHome) {\n"))
        assertEquals(2, Regex(Regex.escape("AuraSongPages(itemCount = ")).findAll(kl).count())
        assertEquals(2, Regex(Regex.escape("artworkSize = auraBitChordLeadArtSize(visual),")).findAll(kl).count())
        assertTrue(kl.contains("} else AuraGroupedYtItemShelves(") && kl.contains("} else Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {"))
        assertTrue("same taps and menus", kl.contains("onClick = { openYtItem(item) },") && kl.contains("onLongClick = { ytItemMenu(item) },") &&
            kl.contains("onMenuClick = { ytItemMenu(item) },"))
        assertTrue(kl.contains("is Album -> navController.navigateOnce(\"album/\${item.id}\")") && kl.contains("is Song -> playSong(item)"))
        assertTrue("type labels stay", kl.contains("typeChip = visual.label.takeIf { visual.badgeShowsLabel },"))
        // Review of row 1055: an album row still opens its page with the cover's shared-element transition (as its card did).
        assertTrue(kl.contains("artworkModifier = if (item is AlbumItem) Modifier.auraSharedAlbumCoverElement(item.id) else Modifier,"))
        val songRow = main("ui/newui/AuraContent.kt").substringAfter("fun AuraSongRow(").substringBefore("fun AuraSongPages(")
        assertTrue(songRow.contains("artworkModifier: Modifier = Modifier,") &&
            songRow.contains("?: Modifier).then(artworkModifier),"))
        assertTrue(local.contains("if (visual.shape == AuraShapes.Artwork && visual.ratio == 1f) 50.dp else AURA_BITCHORD_ROW_ART * visual.ratio"))
        // Find Your Mood tiles: BitChord's MoodTile name.
        val genre = main("ui/newui/AuraGenreArt.kt").substringAfter("internal fun AuraGenreCoverCard(").substringBefore("\n}\n")
        assertTrue(genre.contains("val bitChord = auraBitChordHomePhone()"))
        assertTrue(genre.contains("style = if (bitChord) AuraType.RowTitle else AuraType.CoverTitle,") && genre.contains("maxLines = 2,"))
        // Review of row 1055: BitChord's 16 sp, but a long mood name is never cut to one line.
        assertFalse(genre.contains("maxLines = 1") || genre.contains("maxLines = if (bitChord) 1"))
        // Discovery cards at the one 150 dp cover size.
        val shelves = main("ui/newui/AuraDiscoveryShelves.kt")
        assertEquals(3, Regex(Regex.escape("width = if (auraBitChordHomePhone()) AuraAlbumShelfWidth * cardScale else ")).findAll(shelves).count())
        assertFalse(shelves.contains("width = if (songPages)"))
        // Type (owner J8): BitChord's scale for every text of Inicio, through the local only.
        val prim = main("ui/newui/AuraPrimitives.kt")
        assertTrue(prim.contains("style = if (auraBitChordHomePhone()) AuraType.RowSubtitle else AuraType.SectionLabel,"))
        assertTrue(prim.contains("style = if (auraBitChordHomePhone()) MaterialTheme.typography.labelMedium else AuraType.Chip,"))
        val pill = local.substringAfter("private fun AuraBitChordPill(").substringBefore("\n}\n")
        assertTrue(pill.contains("val phone = auraBitChordHomePhone()"))
        assertTrue(pill.contains("style = if (phone) AuraType.RowTitle else AuraType.MiniTitle,") &&
            pill.contains("style = if (phone) AuraType.RowSubtitle else AuraType.MiniArtist,"))
        val hero = main("ui/newui/AuraHomeHero.kt").substringAfter("private fun AuraHomeHeroDetails(").substringBefore("\n}\n")
        assertFalse("no tracked bold overline", hero.contains("letterSpacing = 1.6.sp"))
        assertTrue(hero.contains("text = overline,") && hero.contains("style = AuraType.RowSubtitle,"))
        assertTrue(home.contains("style = if (phoneBitChord) androidx.compose.material3.MaterialTheme.typography.bodyLarge else AuraType.ContentSection,"))
    }
}
