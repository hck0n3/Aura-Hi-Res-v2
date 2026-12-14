package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1139 (owner 2026-12-13): every floating menu and window of the new design is the player ⋯ menu's translucent
 * glass — none is a solid sheet — and the player's artists chooser says whether you follow each artist.
 */
class FloatingWindowsOneGlassGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `no window has an opaque fill of its own, the account sheet included`() {
        val host = main("ui/newui/AuraInWindowDialog.kt")
        assertFalse("row 1112's opaque sheet is gone", host.contains("solidFill"))
        assertTrue(host.contains(".background(AuraPalette.FloatingWindowPlate)\n                                    .floatingWindowGlass(overlayHazeState)"))
        val account = main("ui/screens/SettingDialoge.kt")
        assertFalse(account.contains("solidFill"))
        assertTrue(account.contains("iad1tya.echo.music.ui.newui.AuraInWindowDialog("))
        // The one glass every window shares: sheets, in-window dialogs and dropdowns.
        assertTrue(main("ui/component/BottomSheetMenu.kt").contains(".floatingWindowGlass(shellHazeState)"))
        assertTrue(main("ui/newui/AuraGlassMenu.kt").contains(".floatingWindowGlass(hazeState)"))
    }

    @Test
    fun `the player's ground is part of what its windows blur, under the content and only in the new design`() {
        val player = main("ui/newui/AuraPlayer.kt")
        val background = player.substringAfter("    BottomSheet(\n        state = state,").substringBefore("motion = AURA_PLAYER_GROUND_MOTION")
        assertTrue(background.contains("val groundHaze = LocalPlayerSheetHazeState.current?.takeIf { newDesignOn && !isTvOrCar }"))
        // Before the split pane's clip, so the blurred ground never shows outside the card.
        val source = background.indexOf("Modifier.hazeSource(groundHaze, zIndex = -1f)")
        assertTrue(source >= 0 && source < background.indexOf("AuraSplitPaneCardShape("))
        // The content stays the source above it (zIndex 0).
        assertTrue(player.contains("Modifier.haze(playerSheetHazeSource)"))
    }

    @Test
    fun `the artists chooser says whether you follow each artist and still opens it`() {
        val player = main("ui/newui/AuraPlayer.kt")
        val chooser = player.substringAfter("} else if (showSelectArtistDialog && chooserIsCurrent) {")
            .substringBefore("if (showSongPlaylistChooser && chooserIsCurrent) {")
        assertTrue(chooser.contains("val followChips = newDesignOn && !isTvOrCar"))
        assertTrue(chooser.contains(".auraGlassSegment(first = index == 0, last = index == artists.lastIndex)"))
        assertTrue(chooser.contains("ActionLog.tap(ActionId.PLR_ARTIST_PICK)"))
        assertTrue(chooser.contains("navController.navigateOnce(\"artist/\$browseId\")"))
        // The local follow state only (no request per row) and the follow chooser's own chip and tap.
        assertTrue(chooser.contains("val followed by rememberPlayerArtistFollowed("))
        assertTrue(chooser.contains("text = stringResource(if (followed) R.string.subscribed else R.string.subscribe),"))
        assertTrue(chooser.contains("else followArtistFromPlayer(artist, followed)"))
        assertTrue(chooser.contains("firstTap = false,"))
        assertFalse(chooser.contains("YouTube."))
        // «Ir a la lista» with several lists: the same slab rows.
        val lists = player.substringAfter("if (showSongPlaylistChooser && chooserIsCurrent) {").substringBefore("pendingUnfollow?.takeIf")
        assertTrue(lists.contains(".auraGlassSegment("))
        assertTrue(lists.contains("ActionLog.tap(ActionId.PLR_PLAYLIST_PICK)"))
    }
}
