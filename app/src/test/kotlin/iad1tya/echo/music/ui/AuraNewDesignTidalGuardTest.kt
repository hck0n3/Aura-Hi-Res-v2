package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 1020 (owner 2026-12-09): the new design's player «lo más idéntico posible a TIDAL» — heart before the «+» that adds to
 * a playlist, Tidal's explicit «E», transport, cover shadow, largest covers, the video card, the whole vertical layout, the bar
 * and the centre label. Pinned as source text: each piece stays behind the new-design switch, so the previous design (and TV)
 * is still the one drawn when it is off.
 */
class AuraNewDesignTidalGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val player by lazy { main("ui/newui/AuraPlayer.kt") }

    @Test
    fun `the heart likes and comes first, the plus opens Anadir a playlist`() {
        val row = player.substringAfter("val titleRowLiked = currentSong?.song?.liked == true").substringBefore("} else AuraIconButton(")
        assertTrue(row.contains("if (newDesignPlayer) {"))
        val heart = row.indexOf("onClick = { ActionLog.tap(ActionId.PLR_LIKE); playerConnection.toggleLike() },")
        val plus = row.indexOf("onClick = { ActionLog.tap(ActionId.PLR_ADD_PLAYLIST); showChoosePlaylistDialog = true },")
        assertTrue("heart first, then the plus", heart in 0 until plus)
        assertTrue(row.contains("AuraLikeHeartButton("))
        assertTrue(row.contains("liked = titleRowLiked,"))
        assertTrue(row.contains("contentDescription = stringResource(R.string.add_to_playlist),"))
    }

    @Test
    fun `Tidal's explicit E only in the new design and only for explicit songs`() {
        assertTrue(player.contains("val titleExplicitBadge = newDesignPlayer && meta.explicit"))
        assertTrue(player.contains(".then(if (titleExplicitBadge) Modifier.weight(1f, fill = false) else Modifier.fillMaxWidth())"))
    }

    @Test
    fun `the transport is Tidal's only with the switch on`() {
        assertTrue(player.contains("val tidalTransport = newDesignPlayer"))
        for (glyph in listOf("TidalShuffle", "TidalSkipPrevious", "TidalSkipNext", "TidalRepeat", "TidalPlay", "TidalPause")) {
            assertTrue(glyph, player.contains("AuraIcons.$glyph"))
            assertTrue(glyph, main("ui/newui/AuraIcons.kt").contains("val $glyph: ImageVector by lazy {"))
        }
        assertTrue(player.contains("playIcon = if (tidalTransport) AuraIcons.TidalPlay else AuraIcons.Play,"))
        assertTrue(player.contains("pauseIcon = if (tidalTransport) AuraIcons.TidalPause else AuraIcons.Pause,"))
    }

    @Test
    fun `the new design's cover wears Tidal's shadow and the same rendition as the previous design`() {
        val thumb = main("ui/player/Thumbnail.kt")
        assertTrue(thumb.contains("if (tidalCover) Modifier.tidalCoverLift(coverShape) else Modifier.coverLift(coverShape)"))
        // Review of row 1020: one window-based rendition for both designs, so rotating (which switches design) keeps the URL.
        assertTrue(thumb.contains("    val coverWindowPx = playerCoverWindowPx()\n"))
        assertFalse(thumb.contains("if (tidalCover) Float.MAX_VALUE"))
        assertTrue(thumb.contains(".let { if (tidalCover) (maxHeight - TIDAL_COVER_SHADOW_ROOM * 2).coerceAtLeast(0.dp) else it }"))
        assertTrue(player.contains("tidalCover = newDesignPortrait,"))
    }

    @Test
    fun `the video card is a fraction of the width, 16 by 9, with the cover's corners and shadow`() {
        assertTrue(player.contains("newDesignPortrait -> NEW_DESIGN_VIDEO_WIDTH"))
        assertTrue(player.contains("newDesignWideVideo -> NEW_DESIGN_WIDE_VIDEO_WIDTH"))
        assertTrue(player.contains("internal const val NEW_DESIGN_VIDEO_WIDTH = 0.853f"))
        assertTrue(player.contains("internal const val NEW_DESIGN_WIDE_VIDEO_WIDTH = 0.747f"))
        assertTrue(player.contains(".then(if (newDesignVideoCard) Modifier.tidalCoverLift(videoCardShape) else Modifier)"))
        assertTrue(player.contains("} else AuraShapes.PlayerArtwork"))
        val card = player.substringAfter("val newDesignVideoCard = newDesignPortrait || newDesignWideVideo").substringBefore("PlayerVideoSurface(")
        assertTrue(card.contains(".aspectRatio(16f / 9f)"))
        assertTrue("the wide window case is never the TV's", player.contains("val newDesignWideVideo = newDesignOn && !isTvOrCar && isWideLayout"))
    }

    @Test
    fun `the vertical layout is Tidal's with the switch on, the previous one otherwise`() {
        assertTrue(player.contains("val tidalLayout = if (newDesignPlayer) {"))
        assertTrue(player.contains("CompositionLocalProvider(LocalAuraTidalLayout provides tidalLayout) {"))
        assertTrue(player.contains("} else if (tidalLayout == null) {\n                            artworkContent(Modifier.weight(1f).fillMaxWidth())\n                            controlsContent(denseControls)"))
        assertTrue(player.contains("internal val LocalAuraTidalLayout = androidx.compose.runtime.compositionLocalOf<AuraTidalPlayerLayout?> { null }"))
        assertEquals("one portrait call site hands the layout in", 1, Regex("""LocalAuraTidalLayout provides""").findAll(player).count())

        // Review 2026-12-09: the cover slot is the one part that gives way (the read-out or a large font never pushes the
        // transport under the docked bar); the text blocks follow the font scale; the layout compares by value.
        assertTrue(player.contains("artworkContent(Modifier.weight(1f, fill = false).heightIn(max = tidalLayout.slotHeight).fillMaxWidth())"))
        assertTrue(player.contains("Modifier.fillMaxWidth().then(if (tidal != null) Modifier.heightIn(min = TIDAL_TITLE_ROW_HEIGHT) else Modifier)"))
        // Row 2090: one value for the phone and for the split pane.
        assertTrue(player.contains("val timesLineHeight = with(tidalDensity) { AuraType.NewDesignTimecode.lineHeight.toDp() }\n"))
        assertEquals(2, Regex("timesLineHeight = timesLineHeight,").findAll(player).count())
        assertTrue(player.contains("internal data class AuraTidalPlayerLayout("))
    }

    @Test
    fun `the bar is Tidal's only in the new design's DEFAULT style, the setting stays live and nothing ticks`() {
        assertTrue(player.contains("tidalColors = if (newDesignPlayer) auraTidalSliderColors() else null,"))
        assertTrue("the previous design keeps its teal", player.contains("internal fun auraSliderColors(): SliderColors = SliderDefaults.colors(\n    activeTrackColor = AuraPalette.Teal,"))
        val slider = main("ui/component/PlayerSlider.kt")
        assertTrue(slider.contains("if (tidalColors != null && sliderStyle == SliderStyle.DEFAULT) {"))
        assertTrue("the other styles are still what Ajustes picks", slider.contains("when (sliderStyle) {\n        SliderStyle.DEFAULT -> {"))
        assertTrue(slider.contains("internal val TIDAL_TRACK_HEIGHT = 4.dp"))
        assertTrue(slider.contains("internal val TIDAL_THUMB_WIDTH = 8.dp"))
        assertTrue(slider.contains("internal val TIDAL_THUMB_HEIGHT = 16.dp"))
        assertTrue(slider.contains("internal val TIDAL_THUMB_GAP = 6.dp"))
        val track = slider.substringAfter("private fun TidalSliderTrack(").substringBefore("\n}\n")
        assertFalse("no animated gradient, no clock: a still bar", track.contains("activePaint") || track.contains("withFrame"))
    }

    @Test
    fun `the new design's secondary inks are Tidal's measured ones, not the app-wide muted steps`() {
        assertTrue("Tidal's white, never the moving app-wide ink", player.contains("internal fun tidalInk(alpha: Float): Color = Color.White.copy(alpha = alpha)"))
        assertTrue(player.contains("internal const val TIDAL_SIDE_ALPHA = 0.51f"))
        assertTrue(player.contains("internal const val TIDAL_DISABLED_ALPHA = 0.25f"))
        assertTrue(player.contains("color = if (newDesignPlayer) TidalPlayerMetrics.MutedInk else AuraPalette.OnGroundMuted,"))
        assertTrue(player.contains("val timeColor = if (newDesignPlayer) TidalPlayerMetrics.MutedInk else AuraPalette.OnGroundFaint"))
        assertTrue(player.contains("val nextTint = if (tidalTransport) tidalSkipInk(canNext) else AuraPalette.OnGround.copy(alpha = 0.9f)"))
        assertTrue(player.contains("val canNext = canSkipNext && !isListenTogetherGuest"))
        assertTrue(player.contains("else if (tidalTransport) tidalInk(TIDAL_SIDE_ALPHA) else AuraPalette.OnGroundDisabled,"))
    }

    @Test
    fun `the centre label is the stream's real data, always shown in the new design`() {
        // «Mostrar códec» still silences the previous design's read-out.
        assertTrue(player.contains("if (!showCodecOnPlayer) AuraTechInfo(emptyList(), isHiRes = false)"))
        assertTrue(player.contains("val centreLabel = newDesignTechInfo.streamLabel"))
        // Its touch target is the band between the slider's box and the transport, never inside either.
        assertTrue(player.contains("Modifier.height(tidal.timesHeight + tidal.timesToTransport).padding(horizontal = TIDAL_SLIDER_BLEED)"))
        assertTrue(player.contains(".then(if (tidal != null) Modifier.fillMaxHeight() else Modifier)\n                                        .widthIn(min = 48.dp)"))
        assertTrue(player.contains("Spacer(Modifier.height(if (tidal != null) 0.dp else if (dense) 6.dp else 12.dp))"))
        // «Mostrar códec» says it is the previous design's.
        assertTrue(main("ui/screens/settings/AppearanceSettings.kt").contains("(diseño anterior; el diseño nuevo la muestra siempre entre los tiempos)"))
        assertTrue(player.contains("val timeText: (Long) -> String = if (newDesignPlayer) ::auraTidalTime else ::makeTimeString"))
        assertTrue(player.contains("val timeStyle = if (newDesignPlayer) AuraType.NewDesignTimecode else AuraType.Timecode"))
    }
}
