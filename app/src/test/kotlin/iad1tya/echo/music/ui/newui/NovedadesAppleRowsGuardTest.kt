package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1052 (owner 2026-12-09): «En Radar de novedades siento que sería bueno un rediseño allí, siempre manteniendo la estética de
 * Apple Music». He chose Apple Music's «Novedades»: a large featured release on top, then rows by type (Álbumes · EP · Sencillos)
 * with large covers and their release date, «Ver todo» opening a grid. New design on a phone only; TV, car and the previous design
 * unchanged, and every Novedades option kept (seen marks, the menu with «No recomendar», artist link, play, refresh, empty states).
 * Read from the source.
 */
class NovedadesAppleRowsGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun kt(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    private fun res(path: String) = File(root, "app/src/main/res/$path").readText()

    private val screen by lazy { kt("ui/newui/AuraNovedadesScreen.kt") }

    /** The type rows' branch, up to the previous design's shelves. */
    private val rows by lazy { screen.substringAfter("                if (bitChord && !wide) {\n                    // Row 1052").substringBefore("                } else {\n                    val heroRest") }

    @Test
    fun `the new design draws one row per type, none hidden for being short, each card marked seen when shown`() {
        assertTrue(rows.contains("kindRows.forEach { (kind, albums) ->"))
        assertTrue(rows.contains("key = \"kind_\${kind.name}\","))
        assertTrue("one or two releases still get their row", rows.contains("minItems = 1,"))
        assertTrue(rows.contains("SeenWhenVisible(albums[index].id, markShown) {"))
        assertTrue("«Ver todo»: the grid's cell, the row's large card otherwise", rows.contains("width = width ?: kindCardWidth,"))
        assertTrue(rows.contains("date = dates[albums[index].id],"))
        assertTrue(screen.contains("val kindRows = remember(shown) { NovedadesShelves.byKind(shown.hero.drop(1) + shown.radarAlbums) { auraContentKind(it) } }"))
        assertTrue(kt("ui/newui/NovedadesShelves.kt").contains("listOf(AuraContentKind.Album, AuraContentKind.Ep, AuraContentKind.Single)"))
    }

    @Test
    fun `the previous design, TV and car keep their shelves and the wide carousel`() {
        assertTrue(screen.contains("val bitChord = newHomeScale != null"))
        val before = screen.substringAfter("                } else {\n                    val heroRest = shown.hero.drop(1)").substringBefore("// 🔴 \"Playlists actualizadas\" FUERA")
        assertTrue(before.contains("key = \"hero_rest\","))
        assertTrue(before.contains("key = \"recent\","))
        assertTrue(before.contains("NovedadesWideCarousel("))
        assertTrue("the featured release only on a phone with the new design", screen.contains("if (bitChord && !wide) {\n                                NovedadesFeatured("))
        assertEquals("the wide pane and the previous design keep the hero", 1, Regex("""\n\s+NovedadesHero\(\n""").findAll(screen).count())
    }

    @Test
    fun `the wide pane in the new design keeps the hero plate and the carousel`() {
        // Review of row 1052: the owner asked about the phone; a foldable or tablet in the new design stays as row 1032 left it.
        assertTrue(rows.contains("kindRows.forEach"))
        assertTrue("the type rows only on the phone", screen.contains("                if (bitChord && !wide) {\n                    // Row 1052"))
        assertFalse("never for every width of the new design", screen.contains("                if (bitChord) {\n                    // Row 1052"))
        val before = screen.substringAfter("                } else {\n                    val heroRest = shown.hero.drop(1)").substringBefore("// 🔴 \"Playlists actualizadas\" FUERA")
        assertTrue(before.contains("if (wide && heroRest.size >= NovedadesShelves.MIN_SHELF_ITEMS) {"))
        assertTrue(before.contains("carouselOverride = heroRestCarousel,"))
        assertTrue(before.contains("newHomeScale = newHomeScale,"))
        // Phone held sideways (not wide): the 320 dp featured cover centred, as the hero's was.
        val featured = screen.substringAfter("private fun NovedadesFeatured(").substringBefore("\n}\n")
        assertTrue(featured.contains("modifier = Modifier\n                .align(Alignment.CenterHorizontally)\n                .auraTvRing(AuraShapes.Artwork)"))
    }

    @Test
    fun `a row card opens, keeps the long-press menu with No recomendar and shows the date`() {
        val card = screen.substringAfter("private fun NovedadesReleaseCard(").substringBefore("\n}\n")
        assertTrue(card.contains("onClick = { ActionLog.tap(ActionId.NOV_OPEN); onOpen(album) },"))
        assertTrue(card.contains("onLongClick = { ActionLog.tap(ActionId.NOV_MENU); onMenu(album) },"))
        assertTrue(card.contains("explicit = album.explicit,"))
        assertTrue(card.contains("badge = { NovedadesCoverBadges(age = age, explicit = false) },"))
        assertTrue(card.contains("text = date,"))
        // The menu the long press opens is the one with «No recomendar» and its notice (rows 966 / 1013).
        assertTrue(screen.contains("is AlbumItem -> YouTubeAlbumMenu(item, navController, menuState::dismiss, dropArtistToo = true)"))
    }

    @Test
    fun `the featured release keeps play, open, the menu and the artist link`() {
        val featured = screen.substringAfter("private fun NovedadesFeatured(").substringBefore("\n}\n")
        assertTrue(featured.contains("onClick = { ActionLog.tap(ActionId.NOV_PLAY); onPlay() },"))
        assertTrue(featured.contains("onClick = { ActionLog.tap(ActionId.NOV_DETAIL_OPEN); onOpen() },"))
        assertTrue(featured.contains("onClick = { ActionLog.tap(ActionId.NOV_DETAIL_MENU); onMenu() },"))
        assertTrue(featured.contains(".auraClickableInternal(onClick = onArtist, contentDescription = artistLine)"))
        assertTrue(featured.contains("badge = if (album.explicit) ({ AuraExplicitBadge() }) else null,"))
        assertTrue(featured.contains("listOfNotNull(age?.label(), date)"))
        // The same artist route and play / pause toggle as the hero.
        val hero = screen.substringAfter("item(key = \"aura_novedades_hero\"").substringBefore("item(key =")
        assertEquals(2, Regex("""onArtist = onHeroArtist,""").findAll(hero).count())
        assertEquals(2, Regex("""onPlay = onHeroPlay,""").findAll(hero).count())
        assertTrue(hero.contains("if (hero.id == activeAlbumId) playerConnection.togglePlayPause() else playAlbum(hero)"))
        // Battery (rule 7): no blur, nothing per frame.
        assertFalse(featured.contains(".blur(") || featured.contains("withFrameNanos"))
    }

    @Test
    fun `the date is the exact day where the radar has one and the year on YouTube's placeholder`() {
        val dates = screen.substringAfter("val dates: Map<String, String> = remember(radar) {").substringBefore("\n    }\n")
        assertTrue(dates.contains("if (r.source == ReleaseRadarRetention.SOURCE_YT) r.releaseDate.year.toString() else r.releaseDate.format(format)"))
        assertTrue(dates.contains("DateTimeFormatter.ofPattern(\"d MMM yyyy\", Locale.getDefault())"))
    }

    @Test
    fun `the row titles exist in English and Spanish`() {
        assertTrue(screen.contains("AuraContentKind.Album to stringResource(R.string.albums),"))
        for ((file, eps, singles) in listOf(
            Triple("values/echo_strings.xml", "EPs", "Singles"),
            Triple("values-es/echo_strings.xml", "EP", "Sencillos"),
        )) {
            val xml = res(file)
            assertTrue(file, xml.contains("<string name=\"novedades_row_eps\">$eps</string>"))
            assertTrue(file, xml.contains("<string name=\"novedades_row_singles\">$singles</string>"))
        }
    }
}
