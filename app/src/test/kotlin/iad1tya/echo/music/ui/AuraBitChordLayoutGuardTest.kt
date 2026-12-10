package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1025 (owner 2026-12-09, BitChord port, new design only — Ajustes ▸ Apariencia, never on a TV or car screen):
 *  · «cuando me meta a un artista el diseño de cómo muestra el contenido sea tal cual este (diseño y distribución) menos los
 *    diseños de las portadas de los artistas de allí» — BitChord's artist page under Aura's own header;
 *  · «reemplaza mi carrusel grande del inicio por el de BitChord, clónalo» — BitChord's «Top Picks» row on Inicio.
 * Pinned as source text: the gate, the measurements, and that nothing the pages offered before became unreachable.
 */
class AuraBitChordLayoutGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the artist page takes BitChord's layout only in the new design, under Aura's own hero`() {
        val artist = main("ui/newui/AuraArtistScreen.kt")
        // Row 1044 (owner 2026-12-09, «estos estilos me gustan más… mismo diseño, botones de cristal»): BitChord's artist layout is
        // off; the new design keeps the page's own header with glass buttons and the new Inicio's shelf sizes (row 1021).
        assertTrue(artist.contains("val bitChord = false"))
        assertTrue(artist.contains("val newHomeScale = rememberAuraNewHomeScale()"))
        // Aura's header and cover stay: the full-bleed hero, the wide top and the two-column header are not touched.
        assertTrue(artist.contains("AuraArtistHero(") && artist.contains("AuraWideTop(") && artist.contains("artistHeader(false)"))
        // The previous design keeps its button row, its counts and «Acerca de» in the header.
        assertTrue(artist.contains("} else Row(") && artist.contains("if (!bitChord) FlowRow("))
        assertTrue(artist.contains("if (!bitChord && !showLocal && showArtistDescription && artistPage != null) {"))
        // Shelves: BitChord's spacing through AuraShelf, only when bitChord; Inicio keeps its own. Row 1069 (owner, beta9): on a
        // phone, Apple Music's 12 dp between cards; the previous design and wide panes keep null.
        assertTrue(artist.contains("LocalAuraShelfMetrics provides if (bitChord) AuraBitChordShelfMetrics else if (artistApple != null) AuraArtistAppleShelfMetrics else null,"))
        val shelf = main("ui/newui/AuraHomeScreen.kt").substringAfter("internal fun AuraShelf(").substringBefore("\n}\n")
        assertTrue(shelf.contains("contentPadding = PaddingValues(horizontal = metrics?.gutter ?: AuraSpacing.Gutter),"))
        assertTrue(shelf.contains(".padding(top = metrics?.top ?: AuraSpacing.SectionGap)"))
        assertFalse("Inicio provides no metrics", main("ui/newui/AuraHomeScreen.kt").contains("LocalAuraShelfMetrics provides"))
        // «Acerca de» and the counts close the page.
        assertTrue(artist.contains("item(key = \"aura_artist_about\", contentType = \"aura_artist_about\") {"))
    }

    @Test
    fun `every action of the artist page is still reachable in the new design`() {
        // Row 1044 (owner 2026-12-09, «Mismo diseño, botones de cristal»): the new design draws the page's OWN action row
        // (`bitChord = false`), so this pins that row, the one actually shown, not BitChord's dormant one.
        val artist = main("ui/newui/AuraArtistScreen.kt")
        val row = artist.substringAfter("} else Row(\n                            modifier = Modifier\n                                .fillMaxWidth()")
            .substringBefore("if (wideTop && headerWidth == null) {")
        assertTrue("subscribe", row.contains("ActionLog.tap(ActionId.ART_SUBSCRIBE)") && row.contains("viewModel.toggleSubscription()"))
        assertTrue("radio", row.contains("ActionLog.tap(ActionId.ART_RADIO)") && row.contains("auraArtistRadioQueue("))
        assertTrue("YouTube shuffle", row.contains("ActionLog.tap(ActionId.ART_SHUFFLE)") && row.contains("YouTubeQueue(shuffleEndpoint)"))
        assertTrue("a guest gets no radio nor shuffle", row.contains("if (!showLocal && !isGuest) {"))
        assertTrue("local Aleatorio mejorado, the same handler", row.contains("} else if (onArtistShuffleClick != null) {") && row.contains("onClick = onArtistShuffleClick,"))
        // The local page's «Reproducir» (ART_PLAY), once only in BitChord's row, is in the own row in the new design.
        assertTrue("local play", row.contains("val ownRowPlay = localPlay?.takeIf { auraBitChordChrome() }") && row.contains("onClick = ownRowPlay,"))
        val localPlay = artist.substringAfter("val localPlay: (() -> Unit)? = if (showLocal && allLibrarySongs.isNotEmpty() && !isGuest) {")
            .substringBefore("} else null")
        assertTrue(localPlay.contains("ActionLog.tap(ActionId.ART_PLAY)") && localPlay.contains("allLibrarySongs.filter { it.id !in bestTwinOf }"))
        assertTrue("built before both rows", artist.indexOf("val localPlay: (() -> Unit)?") < artist.indexOf("if (bitChord) {\n                            // Row 1025: BitChord's Shuffle"))
        // The local shuffle is built once and still carries its memory and its shuffle mode.
        assertTrue(artist.contains("val onArtistShuffleClick: (() -> Unit)? = if (showLocal && allLibrarySongs.isNotEmpty() && !isGuest) {"))
        assertTrue(artist.contains("val artistShuffleContextId = libraryArtist?.id?.let { \"AR:\$it\" }") && artist.contains("startShuffled = true,"))
        // «Ver todo» on every heading of the own layout: the shelf headers still open their lists.
        assertTrue(artist.contains("} else AuraSectionHeader(\n                                title = stringResource(titleRes),\n                                onClick = openSongs,"))
        assertTrue(artist.contains("} else AuraSectionHeader(\n                                title = section.title,\n                                onClick = openSectionAll,"))
        // Songs: twenty drawn in columns of four; the queue is still the whole section.
        val block = artist.substringAfter("private fun AuraArtistSongBlock(").substringBefore("\n}\n")
        assertTrue(block.contains("itemCount = minOf(itemCount, AURA_BITCHORD_MAX_TOP_SONGS),"))
        assertTrue(block.contains("AuraSongPages(itemCount = itemCount, modifier = modifier, itemContent = itemContent)"))
    }

    @Test
    fun `the artist pieces keep BitChord's measurements`() {
        val parts = main("ui/newui/AuraBitChordArtist.kt")
        assertTrue(parts.contains("internal val AURA_BITCHORD_GUTTER = 16.dp"))
        assertTrue(parts.contains("private val SIDE_BUTTON = 52.dp") && parts.contains("private val PLAY_BUTTON = 70.dp"))
        assertTrue(parts.contains("private val ACTION_GAP = 24.dp"))
        assertTrue(parts.contains("internal fun auraBitChordSongColumnWidth(rowWidth: Dp): Dp = minOf(rowWidth * 0.88f, 400.dp)"))
        assertTrue(parts.contains("internal const val AURA_BITCHORD_MAX_TOP_SONGS = 20") && parts.contains("internal const val AURA_BITCHORD_SONGS_PER_COLUMN = 4"))
        assertTrue(parts.contains("drawPath(triangle, Color.Black, blendMode = BlendMode.Clear)"))
        assertTrue(parts.contains("val shape = RoundedCornerShape(24.dp)") && parts.contains("size = 96.dp,"))
        assertTrue(parts.contains("AuraShelfMetrics(gutter = AURA_BITCHORD_GUTTER, gap = 14.dp, top = 0.dp)"))
    }

    @Test
    fun `Inicio opens on BitChord's Top Picks in the new design, fed by what it already loads`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        val hero = home.substringAfter("item(key = \"aura_quick_picks\"").substringBefore("item(key = \"aura_home_music_videos\"")
        assertTrue(hero.contains("if (newHome) {"))
        assertTrue(hero.indexOf("AuraTopPicksShelf(") in 0 until hero.indexOf("AuraQuickPicksCarousel("))
        // The hero's own actions: tap = its radio, ⋯ / long press = the song menu, the list as one queue.
        assertTrue(hero.contains("onSongClick = playSong,") && hero.contains("onSongLongClick = songMenu,"))
        assertTrue(hero.contains("onPlayList = { playAllSongs(forYouTitle, heroCarouselSongs) },"))
        assertTrue(hero.contains("onReleaseClick = openYtItem,") && hero.contains("onReleaseLongClick = ytItemMenu,"))
        // The release card comes from «Novedades de tus artistas» and leaves it (nothing repeated, row 928).
        assertTrue(home.contains("val topPickRelease = if (newHome && !heroCarouselSongs.isNullOrEmpty()) feed.newFromArtists?.firstOrNull() else null"))
        assertTrue(home.contains("feed.newFromArtists?.filter { it.id != topPickRelease.id }?.takeIf { it.isNotEmpty() }"))

        val picks = main("ui/newui/AuraTopPicks.kt")
        assertTrue(picks.contains("internal fun auraTopPickWidth(rowWidth: Dp): Dp = minOf(rowWidth * 0.60f, 280.dp)"))
        assertTrue(picks.contains("private const val TOP_PICK_RATIO = 0.75f"))
        assertTrue(picks.contains("horizontalArrangement = Arrangement.spacedBy(14.dp),"))
        assertTrue(picks.contains("Column(modifier.padding(bottom = 26.dp)) {"))
        // No new request, nothing per frame: no network call, no animation, no live blur. (Row 1038: the centred card's animated
        // cover goes through the shared resolvers and CanvasArtworkPlayer only — AuraTopPickCanvasGuardTest; row 1054's two timed
        // effects, BitChord's clip slot and clip mount, are pinned there. Row 1054's owner-approved extra cards ask the network
        // only from AuraTopPicksSource.kt, once per session and never with data saver / Performance mode / offline, and their
        // drawings move only in the row's one slot — AuraTopPicksExtrasGuardTest.)
        for (gone in listOf("YouTube.", "withFrameNanos", "rememberInfiniteTransition", "hazeEffect", "Modifier.blur")) {
            assertFalse("AuraTopPicks.kt: $gone", picks.contains(gone))
        }
        // Row 1054: the foot is BitChord's BackdropBlur, run once by the image loader (AuraTopPickFootBlurGuardTest).
        assertTrue(picks.contains(".transformations(AuraTopPickFootBlur)") && picks.contains(".memoryCacheKey(\"aura_top_pick_foot:\$url\")"))
    }

    /**
     * Row 1029 (owner 2026-12-09, beta6: «la interfaz exacta de BitChord» on the artist page, the header too, keeping Aura's
     * background video): BitChord's photo header, its top bar and top blur, its sizes; the old design keeps its hero.
     */
    @Test
    fun `the new design's artist page wears BitChord's header and top chrome, keeping Aura's video`() {
        val artist = main("ui/newui/AuraArtistScreen.kt")
        val parts = main("ui/newui/AuraBitChordArtist.kt")
        // The header: BitChord's photo (0.95, ≤ 60 % of the screen, the item 20 dp short of its foot), its scrim, its name.
        assertTrue(parts.contains("internal const val AURA_BITCHORD_PHOTO_RATIO = 0.95f"))
        assertTrue(parts.contains("internal const val AURA_BITCHORD_PHOTO_MAX_SCREEN = 0.6f"))
        assertTrue(parts.contains("private val HEADER_OVERLAP = 20.dp"))
        assertTrue(parts.contains("0.45f to Color.Transparent,") && parts.contains("0.94f to pageColor.copy(alpha = 0.95f),"))
        assertTrue(parts.contains("private const val PLAY_ICON_SCALE = 0.56f"))
        // The soft foot is a 16 px still, never a live blur (battery).
        assertTrue(parts.contains(".size(16, 16)") && parts.contains(".memoryCacheKey(\"aura_artist_foot:\$url\")"))
        for (gone in listOf("withFrameNanos", "rememberInfiniteTransition", "hazeEffect", "Modifier.blur", "LaunchedEffect")) {
            assertFalse("AuraBitChordArtist.kt: $gone", parts.contains(gone))
        }
        // Only in the new design's narrow page; the wide top (row 497) and the old design's hero stay.
        assertTrue(artist.contains("} else if (bitChord) {\n                    // Row 1029"))
        assertTrue(artist.contains("item(key = \"aura_artist_hero\", contentType = \"aura_artist_bitchord_hero\") {"))
        assertTrue(artist.contains("AuraBitChordArtistHeader(") && artist.contains("AuraArtistHero("))
        // Aura's background video plays over the photo; the small artist video sits beside the name.
        assertTrue(artist.contains("canvas = if (showArtistBackgroundVideo && clip != null) {"))
        assertTrue(artist.contains("leading = smallArtistVideo,"))
        // The shared top bar and blur, with the artist's fade; the blur samples the page's own list, never over the video.
        assertTrue(artist.contains(".auraTopFadeSource(topFadeBlurState),"))
        // Battery (rule 7, review 3): never a blur over changing content — any video (background or small), the loading
        // shimmer, or a row wearing the «playing» bars switches it to BitChord's page-colour fade.
        assertTrue(artist.contains("val topFadeBlurState = topFadeHaze?.takeUnless { pageAnimates }"))
        assertTrue(artist.contains("val pageAnimates = (showArtistBackgroundVideo && backgroundVideoUrl != null) ||"))
        assertTrue(artist.contains("(showArtistVideo && artistVideoUrl != null && artistPage?.artist?.radioEndpoint != null) ||"))
        assertTrue(artist.contains("(artistPage == null && !showLocal)"))
        assertTrue(artist.contains("hazeState = hazeState?.takeUnless { playingHere() },"))
        assertTrue(artist.contains("m.id in pageItemIds || m.album?.id in pageItemIds ||"))
        assertTrue(artist.contains("AuraArtistTopFade(") && artist.contains("playingHere = playingHere,"))
        // Review 4: the page's tone is read by the leaves (the header's scrim while drawing, the top fade's own scope), never at
        // the page's root, whose every colour-ease step would recompose the whole page.
        assertFalse(artist.contains("val bitChordPageColor"))
        // Row 1028 (2nd review): the page's tone is [AuraPalette.PageGround] (it stays the page's while the player shows over or
        // beside it; equal to Ground otherwise) — the same leaf reads as before, only the getter changed.
        // Row 1065 (review): now read while drawing, on the ground's per-frame ease.
        assertTrue(artist.contains("        pageColor = { AuraPalette.PageGroundDrawn },"))
        val header = parts.substringAfter("internal fun AuraBitChordArtistHeader(").substringBefore("\n}\n")
        assertTrue(header.contains(".drawWithCache {\n                            val pageColor = AuraPalette.PageGround"))
        assertFalse(header.contains("pageColor: Color"))
        assertTrue(artist.contains("fadeStart = if (headerWidth == null) AURA_ARTIST_TOP_FADE_START else 0f,"))
        assertTrue(artist.contains("fadeRamp = if (headerWidth == null) AURA_ARTIST_TOP_FADE_RAMP else 1f,"))
        assertTrue(artist.contains("AuraTopFadeBlur(") && artist.contains("AuraFrostedTopBar("))
        assertFalse("the blur never samples the shell", artist.contains("LocalShellHazeState"))
        // The previous design keeps its own top bar; the share action is the same in both.
        assertTrue(artist.contains("} else AuraDetailTopBar(") && artist.contains("actions = { shareAction() },"))
        // The release card says what it is, as BitChord.
        assertTrue(artist.contains("AuraContentKind.Single -> R.string.artist_recent_single"))
        // …and only from the artist's own shelf it sits on (row 319: never guessed from a YouTube title); unsure = neutral.
        assertTrue(artist.contains("when (releaseKind) {") && artist.contains("else -> R.string.latest_release"))
        assertTrue(artist.contains("shelves = onlineArtistSections.map { it.items },"))
        assertFalse("the card's type is never guessed from the release's text", artist.contains("when (auraContentKind(release))"))
        for (tv in File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty()) {
            assertFalse(tv.name, tv.readText().contains("AuraBitChordArtistHeader("))
        }
    }

    @Test
    fun `the TV never draws the new pieces`() {
        for (tv in File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty()) {
            val text = tv.readText()
            for (piece in listOf("AuraTopPicksShelf(", "AuraBitChordArtistActions(", "AuraBitChordSongColumns(", "LocalAuraShelfMetrics")) {
                assertFalse("${tv.name}: $piece", text.contains(piece))
            }
        }
    }
}
