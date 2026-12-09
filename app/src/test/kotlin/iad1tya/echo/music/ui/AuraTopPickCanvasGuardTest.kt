package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1038 (owner 2026-12-09: «en el carrusel del inicio, si muestra un artista y tiene portadas animadas, su álbum o el
 * artista, que también se animen»): the centred card of Inicio's Top Picks row plays its animated cover — a release its album's,
 * a song its album's or else its artist's — with the album page's and the player's own lookups, caches and player, behind their
 * switches. Battery (rule 7): one card at a time, never mid-swipe, never with Inicio off screen or under the full player, held
 * still under the top blur. Pinned as source text.
 */
class AuraTopPickCanvasGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `one card at a time plays, only while Inicio is the screen shown`() {
        val picks = main("ui/newui/AuraTopPicks.kt")
        // One video player in the row, composed only for the card that may move.
        assertEquals("one CanvasArtworkPlayer", 1, Regex(Regex.escape("CanvasArtworkPlayer(")).findAll(picks).count())
        assertEquals("two motion slots, both behind `moving`", 2, Regex(Regex.escape("motion = if (moving) {")).findAll(picks).count())
        val key = picks.substringAfter("private fun rememberAuraTopPickMovingKey(").substringBefore("\n}\n")
        assertTrue("nothing mid-swipe", key.contains("if (listState.isScrollInProgress) {\n                null"))
        assertTrue("the card nearest the centre", key.contains("info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - centre) }?.key"))
        assertTrue("Inicio resumed, the full player not over it",
            key.contains("val shown = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && !AuraCoverFocus.playerCoversPage"))
        assertTrue(key.contains("return if (shown) centred else null"))
        assertTrue(picks.contains("moving = albumMotion && movingKey == releaseKey,"))
        assertTrue(picks.contains("moving = songMotion && movingKey == \"top_pick_song_\${index}_\${song.id}\","))
        // Held still under the top blur (row 1032's watch), never redone every frame.
        val canvas = picks.substringAfter("private fun AuraTopPickCanvas(").substringBefore("\n}\n")
        assertTrue(canvas.contains("isPlaying = !underTopFade,"))
        assertTrue(canvas.contains("modifier = Modifier.fillMaxSize().auraTopFadeCoverWatch(onUnderTopFade),"))
        // Still nothing of its own that runs per frame or asks the network.
        for (gone in listOf("YouTube.", "withFrameNanos", "rememberInfiniteTransition", "hazeEffect", "Modifier.blur", "LaunchedEffect")) {
            assertFalse("AuraTopPicks.kt: $gone", picks.contains(gone))
        }
    }

    @Test
    fun `each card follows its page's switch and its page's lookup`() {
        val picks = main("ui/newui/AuraTopPicks.kt")
        // The release: the album page's gate and search; a song: the player's.
        assertTrue(picks.contains("val albumCanvasPref by rememberPerfGatedBoolean(key = AlbumCanvasEnabledKey, defaultValue = false)"))
        assertTrue(picks.contains("val albumMotion = albumCanvasPref && !dataSaver && !powerSave"))
        assertTrue(picks.contains("val songMotion = rememberCanvasAnimationEnabled()"))
        assertTrue(picks.contains("rememberAlbumCanvas(album.title, album.artists?.firstOrNull()?.name, rememberNone = true)"))
        assertTrue(picks.contains("AuraTopPickCanvas(rememberSongCanvas(current))"))
        val resolver = main("ui/screens/CanvasAlbum.kt")
        // The album page keeps its call; «none» is remembered only for who asks, in memory, never in CanvasAlbumMemo (row 578).
        assertTrue(resolver.contains("    rememberNone: Boolean = false,"))
        assertFalse(main("ui/newui/AuraAlbumScreen.kt").contains("rememberNone"))
        assertTrue(resolver.contains("if (rememberNone && AlbumCanvasNone.known(cacheKey)) return@LaunchedEffect"))
        assertTrue(resolver.contains("} else if (rememberNone && isActive) {\n            AlbumCanvasNone.remember(cacheKey, timedOut)"))
        assertTrue(resolver.contains("until[key] = now + if (timedOut) CanvasAlbumMemo.TIMED_OUT_TTL_MS else NONE_TTL_MS"))
        // A song: the player's lookup and caches, the network only with the app on screen.
        val song = resolver.substringAfter("internal fun rememberSongCanvas(").substringBefore("\n}\n")
        assertTrue(song.contains("mutableStateOf(CanvasArtworkPlaybackCache.get(song.id))"))
        assertTrue(song.indexOf("canvasLookupWithoutNetwork(item, context)") in 0 until song.indexOf("AppForeground.visible.first { it }"))
        assertTrue(song.indexOf("AppForeground.visible.first { it }") < song.indexOf("canvasLookupOverNetwork(item, context, storefront, spotifyCanvas, true, cheap)"))
    }

    @Test
    fun `the TV never draws it`() {
        for (tv in File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty()) {
            val text = tv.readText()
            for (piece in listOf("AuraTopPicksShelf(", "rememberSongCanvas(", "rememberNone = true")) {
                assertFalse("${tv.name}: $piece", text.contains(piece))
            }
        }
    }
}
