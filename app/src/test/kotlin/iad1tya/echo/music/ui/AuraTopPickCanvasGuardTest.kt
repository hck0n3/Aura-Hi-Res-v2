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
        // Row 1054 (owner: «idénticas … hasta cómo muestra las portadas animadas»): BitChord's clip slot replaces the centred card.
        // The slot goes to the card most in view among those with a clip, and is handed on only at rest.
        val slots = picks.substringAfter("private fun rememberAuraTopPickSlots(").substringBefore("\n}\n")
        assertTrue("handed on only at rest", slots.contains("if (!scrolling) {"))
        assertTrue("looked up only once in view at rest with Inicio shown", slots.contains("if (shownNow) visible.forEach { looked[it] = true }"))
        assertTrue("Inicio resumed, the full player not over it",
            slots.contains("val shown = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && !AuraCoverFocus.playerCoversPage"))
        assertTrue(picks.contains(".maxByOrNull { (minOf(it.offset + it.size, end) - maxOf(it.offset, start)).toFloat() / it.size }"))
        assertTrue(picks.contains("moving = albumMotion && slots.looked[releaseKey] == true,"))
        assertTrue(picks.contains("moving = songMotion && slots.looked[songKey] == true,"))
        // BitChord's CardMotion: built 400 ms after the slot is its and the row is at rest, paused (not torn down) by a swipe or the
        // full player, let go 1 s after Inicio stops being shown or at once when the slot moves on.
        assertTrue(picks.contains("private const val AURA_TOP_PICK_CLIP_START_DELAY_MS = 400L"))
        assertTrue(picks.contains("private const val AURA_TOP_PICK_CLIP_RELEASE_DELAY_MS = 1_000L"))
        assertTrue(picks.contains("!slot.mayPlay -> mounted = false"))
        assertTrue(picks.contains("isPlaying = slot.shown && !slot.scrolling() && !underTopFade,"))
        // The only timed effects are the slot's bookkeeping and the clip's mount: nothing else of its own runs over time.
        assertEquals(2, Regex(Regex.escape("LaunchedEffect(")).findAll(picks).count())
        // Held still under the top blur (row 1032's watch), never redone every frame.
        val canvas = picks.substringAfter("private fun AuraTopPickCanvas(").substringBefore("\n}\n")
        assertTrue(canvas.contains("modifier = Modifier.fillMaxSize().auraTopFadeCoverWatch(onUnderTopFade),"))
        // Still nothing of its own that runs per frame or asks the network.
        for (gone in listOf("YouTube.", "withFrameNanos", "rememberInfiniteTransition", "hazeEffect", "Modifier.blur")) {
            assertFalse("AuraTopPicks.kt: $gone", picks.contains(gone))
        }
    }

    @Test
    fun `each card follows its page's switch and its page's lookup`() {
        val picks = main("ui/newui/AuraTopPicks.kt")
        // The release: the album page's gate and search, the overheating stop the player's gate has; a song: the player's.
        assertTrue(picks.contains("val albumCanvasPref by rememberPerfGatedBoolean(key = AlbumCanvasEnabledKey, defaultValue = false)"))
        assertTrue(picks.contains("val albumMotion = albumCanvasPref && !dataSaver && !powerSave && !deviceThrottle\n"))
        assertTrue(picks.contains("val deviceThrottle = rememberDeviceThrottle()"))
        assertTrue(picks.contains("val songMotion = rememberCanvasAnimationEnabled()"))
        // «su álbum o el artista»: the release falls back to the artist's motion background too.
        assertTrue(picks.contains("rememberAlbumCanvas(album.title, album.artists?.firstOrNull()?.name, rememberNone = true, artistFallback = true)"))
        assertTrue(picks.contains("AuraTopPickCanvas(rememberSongCanvas(current), slot)"))
        val resolver = main("ui/screens/CanvasAlbum.kt")
        // The album page keeps its call; «none» is remembered only for who asks, in memory, never in CanvasAlbumMemo (row 578).
        assertTrue(resolver.contains("    rememberNone: Boolean = false,"))
        assertTrue(resolver.contains("    artistFallback: Boolean = false,"))
        val albumPage = main("ui/newui/AuraAlbumScreen.kt")
        assertFalse(albumPage.contains("rememberNone") || albumPage.contains("artistFallback"))
        val album = resolver.substringAfter("fun rememberAlbumCanvas(").substringBefore("\n}\n")
        // The free memo first (a hit the player saved later wins), then the known «none»: this one or the player's 24 h one on disk.
        val memoRead = album.indexOf("withContext(Dispatchers.IO) { CanvasAlbumMemo.lookup(memoContext, albumMemoKey) }")
        val noneCheck = album.indexOf("if (rememberNone && (AlbumCanvasNone.known(cacheKey) || (memo is CanvasAlbumMemo.Answer.None && memo.lasting))) {")
        assertTrue(memoRead in 0 until noneCheck)
        assertTrue(noneCheck < album.indexOf("resolveAlbumCanvas("))
        assertTrue(album.contains("} else if (isActive) {\n            if (rememberNone) AlbumCanvasNone.remember(cacheKey, timedOut)"))
        assertTrue(album.contains("if (artistFallback) canvasArtwork = artistMotionCanvas(artistName, storefront)"))
        // The artist's clip is never cached as the album's: it only ever lands in the local state, and no cache or memo write in this
        // file takes that state or the clip — only a memo hit or the album search's own answer.
        assertEquals(
            Regex(Regex.escape("artistMotionCanvas(artistName, storefront)")).findAll(resolver).count(),
            Regex(Regex.escape("canvasArtwork = artistMotionCanvas(artistName, storefront)")).findAll(resolver).count(),
        )
        val writes = Regex("""(?:CanvasArtworkPlaybackCache\.put|CanvasAlbumMemo\.remember|EdgeClient\.canvasShare)\(([^)]*)\)""")
            .findAll(resolver).map { it.groupValues[1] }.toList()
        assertTrue("the album writes are still there", writes.size >= 3)
        for (args in writes) {
            assertFalse(args, args.contains("canvasArtwork") || args.contains("artistMotion"))
            assertTrue(args, args.trim().endsWith("hit.artwork") || args.trim().endsWith("validated"))
        }
        assertTrue(resolver.contains("AppleMusicArtistBackgroundProvider.getByArtistName(artistName, storefront)"))
        assertTrue(resolver.contains("until[key] = now + if (timedOut) CanvasAlbumMemo.TIMED_OUT_TTL_MS else NONE_TTL_MS"))
        // A song: the player's lookup and caches, the network only with the app on screen.
        val song = resolver.substringAfter("internal fun rememberSongCanvas(").substringBefore("\n}\n")
        assertTrue(song.contains("mutableStateOf(CanvasArtworkPlaybackCache.get(song.id))"))
        assertTrue(song.indexOf("canvasLookupWithoutNetwork(item, context)") in 0 until song.indexOf("AppForeground.visible.first { it }"))
        assertTrue(song.indexOf("AppForeground.visible.first { it }") < song.indexOf("canvasLookupOverNetwork(item, context, storefront, spotifyCanvas, true, cheap)"))
    }

    @Test
    fun `only the new design on a phone or tablet draws the row, never a TV or car screen`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        // Inicio's own gate: the new design and not a TV / car screen.
        assertTrue(home.contains("val newHomeScale: Float? = if (newDesignOn && !rememberIsTvOrCar()) {"))
        assertTrue(home.contains("val newHome = newHomeScale != null"))
        // The row is drawn once, inside that gate.
        assertEquals(1, Regex(Regex.escape("AuraTopPicksShelf(")).findAll(home).count())
        val hero = home.substringAfter("item(key = \"aura_quick_picks\"").substringBefore("AuraTopPicksShelf(")
        // Between the gate's opening and the call there are only comments.
        assertTrue(hero.contains("if (newHome) {"))
        assertTrue(hero.substringAfterLast("if (newHome) {").lines().drop(1).all { it.trim().startsWith("//") || it.isBlank() })
        // The other new-design pages take the same TV / car rule (rememberAuraNewHomeScale).
        val helper = home.substringAfter("internal fun rememberAuraNewHomeScale(): Float? {").substringBefore("\n}\n")
        assertTrue(helper.contains("val isTvOrCar = rememberIsTvOrCar()"))
        assertTrue(helper.contains("return if (newDesignOn && !isTvOrCar) auraNewHomeUserScale(homeRichLayout, gridItemSize) else null"))
        // Nothing else in the app composes the row.
        val callers = File(root, "app/src/main/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("AuraTopPicksShelf(") }.map { it.name }.toSet()
        assertEquals(setOf("AuraHomeScreen.kt", "AuraTopPicks.kt"), callers)
        // And no TV screen asks for the carousel's lookups.
        for (tv in File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty()) {
            val text = tv.readText()
            for (piece in listOf("AuraTopPicksShelf(", "rememberSongCanvas(", "rememberNone = true", "artistFallback = true")) {
                assertFalse("${tv.name}: $piece", text.contains(piece))
            }
        }
    }
}
