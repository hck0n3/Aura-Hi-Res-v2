package iad1tya.echo.music.ui.newui

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Fila 360 (dueño 2026-10-08): "cada vez que entre a un álbum, playlist, single… que tenga el color de la
 * portada allí; a menos que esté en Inicio o en el reproductor: ahí el de lo que se está reproduciendo".
 */
class AuraCoverFocusTest {

    @After
    fun tearDown() {
        AuraCoverFocus.playerExpanded = false
        AuraCoverFocus.playerCoversPage = false
        AuraCoverFocus.playerBesidePage = false
    }

    @Test
    fun `row 1028 review - the page's cover stays known while the player is open, the new design decides what to do with it`() {
        val album = Any()
        AuraCoverFocus.enter(cover("a.jpg"), album)
        AuraCoverFocus.playerExpanded = true
        assertNull(AuraCoverFocus.active)
        assertEquals("a.jpg", AuraCoverFocus.screen?.url)
        AuraCoverFocus.leave(album)
        assertNull(AuraCoverFocus.screen)
    }

    private fun cover(url: String) = AuraCoverFocus.Cover(AuraCoverFocus.keyOf(url), url)

    @Test
    fun `the screen shown last owns the colours and a leaving screen never clears its successor`() {
        val albumA = Any()
        val albumB = Any()
        AuraCoverFocus.enter(cover("a.jpg"), albumA)
        AuraCoverFocus.enter(cover("b.jpg"), albumB) // album A -> album B
        AuraCoverFocus.leave(albumA) // A's composition is disposed after B entered
        assertEquals("b.jpg", AuraCoverFocus.active?.url)
        AuraCoverFocus.leave(albumB) // back to Inicio
        assertNull(AuraCoverFocus.active)
    }

    @Test
    fun `the open player always shows what is playing`() {
        val album = Any()
        AuraCoverFocus.enter(cover("a.jpg"), album)
        AuraCoverFocus.playerExpanded = true
        assertNull(AuraCoverFocus.active)
        AuraCoverFocus.playerExpanded = false
        assertEquals("a.jpg", AuraCoverFocus.active?.url)
        AuraCoverFocus.leave(album)
    }

    @Test
    fun `album, playlists and artist declare their cover, Inicio does not`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").isFile }
        fun src(name: String) = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/$name").readText()
        listOf("AuraAlbumScreen.kt", "AuraOnlinePlaylistScreen.kt", "AuraLocalPlaylistScreen.kt", "AuraArtistScreen.kt")
            // Row 1236 review: a list page passes `listArt` (its colours are its first cover's), so its call goes on after the cover.
            .forEach { assertTrue(it, src(it).contains("AuraCoverFocusEffect(screenCover")) }
        assertTrue(!src("AuraHomeScreen.kt").contains("AuraCoverFocusEffect("))
        assertTrue(src("AuraPlayer.kt").contains("AuraCoverFocus.playerExpanded = state.isExpanded"))
    }

    @Test
    fun `row 1028 - the new design's flat tone follows pages only, and the automatic lists declare theirs in the new design only`() {
        assertTrue(cover("a.jpg").page)
        val genre = Any()
        AuraCoverFocus.enter(AuraCoverFocus.Cover(AuraCoverFocus.keyOf("g.jpg"), "g.jpg", page = false), genre)
        assertEquals(false, AuraCoverFocus.active?.page)
        AuraCoverFocus.leave(genre)
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").isFile }
        fun src(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
        assertTrue(src("ui/screens/YouTubeBrowseScreen.kt").contains("AuraCoverFocusEffect(heroUrl, detailPage = false, listArt = heroListArt)"))
        assertTrue(src("ui/newui/AuraCoverFocus.kt").contains("AuraCoverFocusEffect(if (newDesignOn && !isTvOrCar) coverUrl else null)"))
        assertTrue(src("ui/newui/AuraCollectionScreens.kt").contains("    AuraPageGround(coverUrl)\n"))
    }
}
