package iad1tya.echo.music.ui.newui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import iad1tya.echo.music.ui.theme.contrastRatio
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1022 — what [AuraPalette] does with the new design's flat ground: the ground is flat, the screens' bloom fades out with
 * the ground's own 1 s ease (and back in), the chrome's glass is a step of that same colour, and without it nothing changes.
 */
class AuraFlatGroundPaletteTest {

    @After
    fun restorePalette() {
        AuraPalette.reset()
        AuraFlatHold.reset()
    }

    private val flat = Color(0xFF597284)
    private val ink = Color.White

    @Test
    fun `the previous design never fades the bloom and keeps its glass`() {
        assertEquals(1f, AuraPalette.ScreenBloom, 0f)
        assertNull(AuraPalette.CoverGlassTint)
        AuraPalette.apply(AuraAccent.Brand, false, AuraCoverCorners.Render, artworkInk = ink, artworkGround = flat, animate = true)
        AuraPalette.stepGroundTransition(1_000L)
        AuraPalette.stepGroundTransition(1_000L + GROUND_TRANSITION_MS)
        assertFalse(AuraPalette.FlatGround)
        assertEquals(1f, AuraPalette.ScreenBloom, 0f)
        assertEquals(coverGlassTintOf(AuraPalette.Teal, AuraPalette.GroundRaised, mutedInk = AuraPalette.OnGroundMuted), AuraPalette.CoverGlassTint)
        assertEquals("row 341's literals", 0.58f, AuraPalette.OnGroundMuted.alpha, 0.002f)
        assertEquals(0.55f, AuraPalette.OnGroundFaint.alpha, 0.002f)
        assertEquals(0.54f, AuraPalette.OnGroundGhost.alpha, 0.002f)
    }

    @Test
    fun `the flat ground fades the bloom out with the ground's ease, then back in`() {
        AuraPalette.apply(
            AuraAccent.Brand, false, AuraCoverCorners.Render,
            artworkInk = ink, artworkGround = flat, artworkGroundBottom = flat, animate = true, flatGround = true,
        )
        assertTrue(AuraPalette.FlatGround)
        assertEquals("no cut at the instant of the change", 1f, AuraPalette.ScreenBloom, 0f)
        val t0 = 5_000L
        AuraPalette.stepGroundTransition(t0)
        var previous = 1f
        var sawInBetween = false
        for (ms in 62L until GROUND_TRANSITION_MS step 62L) {
            AuraPalette.stepGroundTransition(t0 + ms)
            val bloom = AuraPalette.ScreenBloom
            assertTrue("monotonic at $ms ms", bloom <= previous)
            if (bloom > 0f && bloom < 1f) sawInBetween = true
            previous = bloom
        }
        assertTrue(sawInBetween)
        assertTrue(AuraPalette.stepGroundTransition(t0 + GROUND_TRANSITION_MS))
        assertEquals(0f, AuraPalette.ScreenBloom, 0f)
        assertEquals(flat, AuraPalette.Ground)
        assertEquals(AuraPalette.Ground, AuraPalette.GroundBottom)
        val glass = AuraPalette.CoverGlassTint!!
        assertEquals("the chrome is the same flat colour, darkened", flatGlassTintOf(AuraPalette.WindowGlassTint, AuraPalette.NavInactive), glass)
        assertTrue("rows 341/417 ceiling", glass.luminance() <= COVER_GLASS_MAX_LUMINANCE)
        assertTrue("nav labels ≥ 4.5:1", contrastRatio(AuraPalette.NavInactive.compositeOver(glass), glass) >= 4.5f)
        assertTrue("main text on the raised step ≥ 4.5:1", contrastRatio(AuraPalette.OnGround, AuraPalette.GroundRaised) >= 4.5f)
        // Row 341 outside the player: the secondary steps stay ≥ 4.5:1 on the flat ground and on its raised step.
        listOf(AuraPalette.OnGroundMuted, AuraPalette.OnGroundFaint, AuraPalette.OnGroundGhost).forEach { text ->
            listOf(AuraPalette.Ground, AuraPalette.GroundRaised).forEach { under ->
                assertTrue("$text on $under", contrastRatio(text.compositeOver(under), under) >= 4.5f)
            }
        }

        // Nothing playing any more: the bloom comes back with the same ease.
        AuraPalette.apply(AuraAccent.Brand, false, AuraCoverCorners.Render, animate = true)
        assertFalse(AuraPalette.FlatGround)
        assertEquals(0f, AuraPalette.ScreenBloom, 0f)
        AuraPalette.stepGroundTransition(t0 * 2)
        AuraPalette.stepGroundTransition(t0 * 2 + GROUND_TRANSITION_MS)
        assertEquals(1f, AuraPalette.ScreenBloom, 0f)
    }

    @Test
    fun `on every flat ground the secondary steps are lifted to row 341's floor, never lowered`() {
        for (hue in 0 until 360 step 10) {
            for (lightness in listOf(0.2f, 0.5f, 0.8f)) {
                val probe = Color.hsl(hue.toFloat(), 0.8f, lightness)
                val ground = Color(AuraFlatGround.groundArgb(intArrayOf(probe.toArgbInt())))
                val alphas = flatTextAlphasOn(Color.White, ground)
                val d = AuraTextAlphas.Default
                assertTrue(alphas.muted >= d.muted && alphas.faint >= d.faint && alphas.ghost >= d.ghost)
                listOf(alphas.muted, alphas.faint, alphas.ghost).forEach { a ->
                    assertTrue("$hue/$lightness at $a", contrastRatio(Color.White.copy(alpha = a).compositeOver(ground), ground) >= 4.5f)
                }
            }
        }
    }

    private fun Color.toArgbInt(): Int =
        (255 shl 24) or ((red * 255f + 0.5f).toInt() shl 16) or ((green * 255f + 0.5f).toInt() shl 8) or (blue * 255f + 0.5f).toInt()

    @Test
    fun `switching between the cover glass and the flat glass eases with the ground`() {
        AuraPalette.apply(AuraAccent.Brand, false, AuraCoverCorners.Render, artworkInk = ink, artworkGround = flat)
        val before = AuraPalette.CoverGlassTint!!
        AuraPalette.apply(
            AuraAccent.Brand, false, AuraCoverCorners.Render,
            artworkInk = ink, artworkGround = flat, artworkGroundBottom = flat, animate = true, flatGround = true,
        )
        assertEquals("no jump at the instant of the switch", before, AuraPalette.CoverGlassTint)
        val t0 = 9_000L
        AuraPalette.stepGroundTransition(t0)
        AuraPalette.stepGroundTransition(t0 + GROUND_TRANSITION_MS / 2)
        val middle = AuraPalette.CoverGlassTint!!
        AuraPalette.stepGroundTransition(t0 + GROUND_TRANSITION_MS)
        val after = AuraPalette.CoverGlassTint!!
        assertTrue(middle != before && middle != after)
        assertEquals(flatGlassTintOf(AuraPalette.WindowGlassTint, AuraPalette.NavInactive), after)
    }

    @Test
    fun `row 1028 - the flat tone's accents are that one tone, readable on every flat ground`() {
        for (hue in 0 until 360 step 10) {
            for (lightness in listOf(0.2f, 0.5f, 0.8f)) {
                val probe = Color.hsl(hue.toFloat(), 0.8f, lightness)
                val ground = Color(AuraFlatGround.groundArgb(intArrayOf(probe.toArgbInt())))
                val accent = AuraAccent.fromFlatTone(ground, ground)
                assertEquals(accent.primary, accent.secondary)
                assertEquals(accent.primary, accent.tertiary)
                assertTrue("$hue/$lightness", contrastRatio(accent.primary, ground) >= 4.5f)
            }
        }
    }

    @Test
    fun `row 1028 - BitChord's black keeps a raised step above it and row 341's text steps`() {
        AuraPalette.apply(
            AuraAccent.Brand, false, AuraCoverCorners.Render,
            artworkGround = BitChordPageBlack, artworkGroundBottom = BitChordPageBlack, flatGround = true,
        )
        assertEquals(Color.Black, AuraPalette.Ground)
        assertTrue(AuraPalette.GroundRaised.luminance() > 0f)
        assertEquals(0f, AuraPalette.ScreenBloom, 0f)
        assertEquals("row 341's literals already clear 4.5:1 on black", 0.58f, AuraPalette.OnGroundMuted.alpha, 0.002f)
    }

    @Test
    fun `row 1028 review - the accents ease with the ground, and the player keeps the song's tone throughout`() {
        val page = Color(0xFF315D44)
        val song = flat
        val onPage = AuraAccent.fromFlatTone(page, page)
        val onSong = AuraAccent.fromFlatTone(song, song)
        AuraPalette.apply(
            onPage, false, AuraCoverCorners.Render,
            artworkInk = ink, artworkGround = page, artworkGroundBottom = page, flatGround = true, playerGround = song,
        )
        assertEquals(onPage.primary, AuraPalette.Teal)
        assertEquals(song, AuraPalette.PlayerGround)
        AuraPalette.apply(
            onSong, false, AuraCoverCorners.Render,
            artworkInk = ink, artworkGround = song, artworkGroundBottom = song, animate = true, flatGround = true, playerGround = song,
        )
        assertEquals("no instant flip", onPage.primary, AuraPalette.Teal)
        val t0 = 20_000L
        AuraPalette.stepGroundTransition(t0)
        AuraPalette.stepGroundTransition(t0 + GROUND_TRANSITION_MS / 2)
        val middle = AuraPalette.Teal
        assertTrue(middle != onPage.primary && middle != onSong.primary)
        assertEquals(song, AuraPalette.PlayerGround)
        AuraPalette.stepGroundTransition(t0 + GROUND_TRANSITION_MS)
        assertEquals(onSong.primary, AuraPalette.Teal)
    }

    @Test
    fun `row 1028 review - every palette copy shares one held flat entry and one give-up per role`() {
        val a = AuraBloomEntry(AuraBloomColors.Brand, flat, flatGround = flat)
        val pending = AuraBloomEntry(AuraBloomColors.Brand, flat)
        // A copy resolves A; a copy composed LATER, while B is still decoding, sees the same held A (not null).
        assertEquals(a, AuraFlatHold.resolve(AURA_FLAT_PAGE, "a\nu", a))
        assertEquals(a, AuraFlatHold.resolve(AURA_FLAT_PAGE, "b\nu", null))
        assertEquals(a, AuraFlatHold.resolve(AURA_FLAT_PAGE, "b\nu", pending))
        // The song's role is its own.
        assertNull(AuraFlatHold.resolve(AURA_FLAT_SONG, "b\nu", null))
        // B gave up: every copy drops to null together, and stays there while copies compose (row 1065 review 2: composing a
        // copy no longer calls retry, so it never gets its 4 s again).
        AuraFlatHold.giveUp(AURA_FLAT_PAGE, "b\nu")
        assertNull(AuraFlatHold.resolve(AURA_FLAT_PAGE, "b\nu", null))
        assertNull(AuraFlatHold.resolve(AURA_FLAT_PAGE, "b\nu", pending))
        assertTrue(AuraFlatHold.gaveUpOn(AURA_FLAT_PAGE, "b\nu"))
        // Only an attempt that got B's colour lifts it (retry): B's own colour then, never A's held one.
        val b = AuraBloomEntry(AuraBloomColors.Brand, flat, flatGround = Color(0xFF315D44))
        AuraFlatHold.retry(AURA_FLAT_PAGE, "b\nu")
        assertFalse(AuraFlatHold.gaveUpOn(AURA_FLAT_PAGE, "b\nu"))
        assertNull("nothing held after a give-up", AuraFlatHold.resolve(AURA_FLAT_PAGE, "b\nu", null))
        assertEquals(b, AuraFlatHold.resolve(AURA_FLAT_PAGE, "b\nu", b))
        assertEquals(a, AuraFlatHold.resolve(AURA_FLAT_PAGE, "a\nu", a))
        assertNull("no cover, nothing held", AuraFlatHold.resolve(AURA_FLAT_PAGE, null, null))
    }

    @Test
    fun `row 1028 2nd review - the player showing cuts the palette to the song's in one write, and back`() {
        val page = Color(0xFF315D44)
        val song = flat
        val onPage = AuraAccent.fromFlatTone(page, page)
        val onSong = AuraAccent.fromFlatTone(song, song)
        AuraPalette.apply(
            onPage, false, AuraCoverCorners.Render,
            artworkInk = ink, artworkGround = page, artworkGroundBottom = page, animate = true, flatGround = true, playerGround = song,
        )
        AuraPalette.stepGroundTransition(30_000L)
        AuraPalette.stepGroundTransition(30_000L + GROUND_TRANSITION_MS)
        assertEquals(onPage.primary, AuraPalette.Teal)
        // The sheet leaves the collapsed bound: from that apply on, the song's accents and ground — no ease.
        AuraPalette.apply(
            onSong, false, AuraCoverCorners.Render,
            artworkInk = ink, artworkGround = song, artworkGroundBottom = song, animate = true, flatGround = true, playerGround = song,
            playerShown = true,
        )
        assertEquals(onSong.primary, AuraPalette.Teal)
        assertEquals(song, AuraPalette.Ground)
        assertEquals(song, AuraPalette.PlayerGround)
        // Another palette copy applying the same thing changes nothing.
        AuraPalette.apply(
            onSong, false, AuraCoverCorners.Render,
            artworkInk = ink, artworkGround = song, artworkGroundBottom = song, animate = true, flatGround = true, playerGround = song,
            playerShown = true,
        )
        assertEquals(onSong.primary, AuraPalette.Teal)
        // Collapsed again: the page's, cut as well.
        AuraPalette.apply(
            onPage, false, AuraCoverCorners.Render,
            artworkInk = ink, artworkGround = page, artworkGroundBottom = page, animate = true, flatGround = true, playerGround = song,
        )
        assertEquals(onPage.primary, AuraPalette.Teal)
        assertEquals(page, AuraPalette.Ground)
        assertEquals(song, AuraPalette.PlayerGround)
        // A song change while nothing switches still eases.
        val next = Color(0xFF5A3D6B)
        AuraPalette.apply(
            AuraAccent.fromFlatTone(next, next), false, AuraCoverCorners.Render,
            artworkInk = ink, artworkGround = next, artworkGroundBottom = next, animate = true, flatGround = true, playerGround = next,
        )
        assertEquals("eased, not cut", onPage.primary, AuraPalette.Teal)
    }

    @Test
    fun `row 1028 2nd review - the page keeps its ground while the player shows over or beside it`() {
        val page = Color(0xFF315D44)
        val song = flat
        AuraPalette.apply(
            AuraAccent.fromFlatTone(page, page), false, AuraCoverCorners.Render,
            artworkInk = ink, artworkGround = page, artworkGroundBottom = page, flatGround = true, playerGround = song, pageGround = page,
        )
        assertEquals(page, AuraPalette.PageGround)
        assertEquals(page, AuraPalette.PageGroundBottom)
        // The player shows: palette and Ground are the song's, the page's ground does not move.
        AuraPalette.apply(
            AuraAccent.fromFlatTone(song, song), false, AuraCoverCorners.Render,
            artworkInk = ink, artworkGround = song, artworkGroundBottom = song, animate = true, flatGround = true,
            playerGround = song, besideGround = page, playerShown = true, pageGround = page,
        )
        assertEquals(song, AuraPalette.Ground)
        assertEquals(song, AuraPalette.PlayerGround)
        assertEquals(page, AuraPalette.PageGround)
        // Another page beside the split player: its ground eases, never cuts.
        val other = Color(0xFF6B4A2E)
        AuraPalette.apply(
            AuraAccent.fromFlatTone(song, song), false, AuraCoverCorners.Render,
            artworkInk = ink, artworkGround = song, artworkGroundBottom = song, animate = true, flatGround = true,
            playerGround = song, besideGround = other, playerShown = true, pageGround = other,
        )
        assertEquals("eased from the page on screen", page, AuraPalette.PageGround)
        AuraPalette.stepGroundTransition(40_000L)
        AuraPalette.stepGroundTransition(40_000L + GROUND_TRANSITION_MS)
        assertEquals(other, AuraPalette.PageGround)
        assertEquals(song, AuraPalette.Ground)
        // Outside the flat ground the pages paint Ground and GroundBottom, as before.
        AuraPalette.reset()
        assertEquals(AuraPalette.Ground, AuraPalette.PageGround)
        assertEquals(AuraPalette.GroundBottom, AuraPalette.PageGroundBottom)
    }

    @Test
    fun `row 1047 - the player's drawn ground eases on every frame and lands with the composed one`() {
        val other = Color(0xFF6B4A2E)
        AuraPalette.apply(
            AuraAccent.fromFlatTone(flat, flat), false, AuraCoverCorners.Render,
            artworkInk = ink, artworkGround = flat, artworkGroundBottom = flat, flatGround = true, playerGround = flat,
        )
        assertEquals(flat, AuraPalette.PlayerGroundDrawn)
        AuraPalette.apply(
            AuraAccent.fromFlatTone(other, other), false, AuraCoverCorners.Render,
            artworkInk = ink, artworkGround = other, artworkGroundBottom = other, animate = true, flatGround = true, playerGround = other,
        )
        assertEquals("no cut at the change", flat, AuraPalette.PlayerGroundDrawn)
        val t0 = 50_000L
        AuraPalette.stepGroundTransition(t0)
        val drawn = HashSet<Color>()
        val composed = HashSet<Color>()
        for (ms in 1L until GROUND_TRANSITION_MS step 16L) {
            AuraPalette.stepGroundTransition(t0 + ms)
            drawn += AuraPalette.PlayerGroundDrawn
            composed += AuraPalette.PlayerGround
        }
        assertTrue("the composed ground keeps its 16 steps", composed.size <= GROUND_TRANSITION_STEPS + 1)
        assertTrue("the drawn one moves on more frames than that", drawn.size > composed.size)
        assertTrue(AuraPalette.stepGroundTransition(t0 + GROUND_TRANSITION_MS))
        assertEquals(other, AuraPalette.PlayerGroundDrawn)
        assertEquals(other, AuraPalette.PlayerGround)
        // Outside the new design's flat ground it is Ground, as before.
        AuraPalette.reset()
        assertEquals(AuraPalette.Ground, AuraPalette.PlayerGroundDrawn)
    }
}
