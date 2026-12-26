package iad1tya.echo.music.ui.tv

import androidx.compose.runtime.MutableState
import androidx.compose.ui.graphics.Color
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-06 (T10): «Modo TV: cuando estoy reproduciendo algo y toco los tres puntos al lado de Información, el menú no sale
 * adaptado a la interfaz de Spotify; necesito que en modo TV los menús, submenús, opciones y todo eso salgan adaptados a esa
 * interfaz». Root cause: `BottomSheetMenu` / `BottomSheetPage` had no TV-form branch, so every ⋯ menu of the TV was the phone's
 * bottom sheet (drag handle, hairlines, the focus ring of the phone). In the TV form they are now [TvMenuPanel]: the avatar menu's
 * flat grey card in a dialog window, and the menu primitives light up the focused row with its white plate.
 */
class TvMenuHostGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `in the TV form every menu and page opened from one is the TV menu panel, before the phone's sheet`() {
        val menu = main("ui/component/BottomSheetMenu.kt")
        val menuHost = menu.substringAfter("fun BottomSheetMenu(")
        val tvBranch = menuHost.indexOf("if (rememberIsTvShell()) {\n        TvMenuPanel(visible = state.isVisible, onDismiss = state::dismiss, content = state.content)")
        assertTrue("BottomSheetMenu: no TV branch", tvBranch >= 0)
        assertTrue("BottomSheetMenu: the TV branch must come before the phone's paths", tvBranch < menuHost.indexOf("if (premium && shellHazeState != null) {"))

        val page = main("ui/component/BottomSheetPage.kt")
        val pageHost = page.substringAfter("fun BottomSheetPage(")
        val tvPage = pageHost.indexOf("if (rememberIsTvShell() && !state.fullScreen && !state.spotlight) {")
        assertTrue("BottomSheetPage: no TV branch", tvPage >= 0)
        assertTrue(pageHost.contains("TvMenuPanel(visible = state.isVisible, onDismiss = state::dismiss, content = state.content, contentPadding = 16.dp)"))
        assertTrue("BottomSheetPage: the TV branch must come before the phone's paths", tvPage < pageHost.indexOf("if (premium && shellHazeState != null) {"))
    }

    @Test
    fun `the panel is a window of its own, the first control takes the focus, no blur`() {
        val host = main("ui/tv/TvMenuHost.kt")
        val panel = host.substringAfter("internal fun TvMenuPanel(").substringBefore("internal fun rememberTvMenuRowFocus(")
        // A window of its own: Back closes it and the opener gets its focus back (no in-window panel, no modal stack).
        assertTrue(panel.contains("Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false))"))
        assertTrue(panel.contains("TvScaled {"))
        assertTrue(panel.contains("LocalTvMenuSkin provides true"))
        assertTrue(panel.contains("LocalInsideDialogWindow provides true"))
        assertTrue(panel.contains("LocalOverlayHazeState provides null"))
        assertTrue(panel.contains(".tvInitialFocus(content)"))
        assertTrue(panel.contains(".focusGroup()"))
        // Owner 2026-12-26 (row 2288): glass, painted as two still gradients (TvPageGuardTest).
        assertTrue(panel.contains(".tvGlass(TvMenuShape, TvGlass.Menu)"))
        assertTrue(panel.contains("AuraTvFocusScope { content(this) }"))
        // Rule 7: no blur or sampled glass on a TV GPU, and not the in-window modal that would steal the opener's focus.
        assertFalse(host.contains("tvModalFocusGroup"))
        assertFalse(host.contains("floatingWindowGlass"))
        assertFalse(host.contains("hazeChild"))
        assertFalse(host.contains("blur("))
    }

    @Test
    fun `the menu primitives light up the focused row with the white plate in a TV menu`() {
        for ((path, fn) in listOf(
            "ui/component/Menu.kt" to "private fun Material3MenuItemRow(",
            "ui/component/NewMenuComponents.kt" to "fun NewActionGrid(",
            "ui/component/NewMenuComponents.kt" to "fun MenuLikeButton(",
            "ui/newui/AuraGlassSlab.kt" to "fun AuraGlassRow(",
            "ui/newui/AuraGlassSlab.kt" to "fun AuraGlassVectorRow(",
            "ui/newui/AuraPrimitives.kt" to "fun AuraChip(",
        )) {
            val body = main(path).substringAfter(fn).substringBefore("\n}\n")
            assertTrue("$fn: no TV menu focus", body.contains("val tvMenuFocus = rememberTvMenuRowFocus()"))
            assertTrue("$fn: no white plate", body.contains("tvMenuRowPlate(tvMenuFocus"))
            assertTrue("$fn: no dark ink on the plate", body.contains("tvMenuRowInk(tvMenuFocus,"))
        }
        // Outside a TV menu the rows keep the phone's / TV ring, untouched.
        assertTrue(main("ui/component/Menu.kt").contains("else it.tvFocusableItem(rememberIsTvOrCar())"))
        assertTrue(main("ui/newui/AuraPrimitives.kt").contains("else it.auraTvRing(AuraShapes.Pill, scaleFocused = 1.06f)"))
        // The dialogs opened from the menu: the flat grey card, white ink, no lines.
        assertTrue(main("ui/newui/AuraPanel.kt").contains("val tvMenu = LocalTvMenuSkin.current"))
        assertTrue(main("ui/newui/AuraFloatingChrome.kt").contains("if (LocalTvMenuSkin.current) {"))
        assertTrue(main("ui/component/AuraMaterialDialogs.kt").contains("containerColor = if (tvMenu) TvColors.GroundRaised"))
    }

    @Test
    fun `a dismissed panel stays for the phone's fade-out, so work its content started is not cut a frame later`() {
        // Fresh review 2026-12-06: the TV player menu's «Añadir a una lista» closes the menu before its own scope sends the
        // add to YouTube; with the panel gone at once that scope was cancelled about a frame later.
        val panel = main("ui/tv/TvMenuHost.kt").substringAfter("internal fun TvMenuPanel(").substringBefore("internal fun rememberTvMenuRowFocus(")
        assertFalse(panel.contains("if (!visible) return"))
        assertTrue(panel.contains("val shown = remember { MutableTransitionState(visible) }"))
        assertTrue(panel.contains("if (!shown.currentState && !shown.targetState) return"))
        assertTrue(panel.contains("AnimatedVisibility(visibleState = shown, enter = EnterTransition.None, exit = fadeOut(tween(180)))"))
        // The same 180 ms the phone's menu overlay fades out in.
        assertTrue(main("ui/component/BottomSheetMenu.kt").contains("exit = fadeOut(animationSpec = tween(180)),"))
    }

    @Test
    fun `the remote add to a YouTube list does not die with the menu, and the player menu waits for the add dialog`() {
        // Second fresh review 2026-12-06: the grace only shortened the race. The dialog's own scope is cancelled once the menu
        // hosting it is gone, so on slow Wi-Fi the add never reached YouTube (nor its row 529 `libraryChanged`).
        val dialog = main("ui/menu/AddToPlaylistDialog.kt")
        val adds = Regex("""YouTube\.addToPlaylist\(""").findAll(dialog).map { it.range.first }.toList()
        assertEquals("the three remote adds (no duplicates, skip, add anyway)", 3, adds.size)
        for (add in adds) {
            val launch = dialog.lastIndexOf("launch(Dispatchers.IO) {", add)
            assertTrue("a remote add runs in the dialog's own scope", dialog.substring(0, launch).endsWith("context.applicationScope."))
            val sync = dialog.indexOf("DeviceSyncHub.controller?.libraryChanged(\"playlists\")", add)
            assertTrue("row 529 goes with the add", sync > add && dialog.indexOf("YouTube.addToPlaylist(", add + 1).let { it < 0 || sync < it })
        }
        assertTrue(dialog.contains("import iad1tya.echo.music.applicationScope"))
        // The local add and its confirmation stay where they were (QueueUndoAndConfirmationGuardTest).
        assertTrue(dialog.contains("database.addSongToPlaylist(playlist, songIds!!)\n                                if (songIds!!.isNotEmpty()) confirmAddedToPlaylist(context, playlist.playlist.name)"))
        // The player menu closed itself in onGetSong, before the duplicates check: the «Duplicados» dialog, which lives in the
        // menu, flashed and vanished. It now closes once the dialog is done with the pick; Back on the list still returns to it.
        val menu = main("ui/newui/AuraPlayerMenu.kt")
        val block = menu.substringAfter("    AddToPlaylistDialog(\n").substringBefore("\n    )\n")
        val onGetSong = block.substringAfter("onGetSong = {").substringBefore("\n        },")
        assertFalse("the menu must not close before the duplicates check", onGetSong.contains("onDismiss()"))
        assertTrue(onGetSong.contains("closeAfterPlaylistPick = true"))
        assertTrue(block.contains("onDismiss = {\n            showChoosePlaylistDialog = false\n            if (closeAfterPlaylistPick) onDismiss()\n        },"))
        assertTrue(menu.contains("var closeAfterPlaylistPick by remember { mutableStateOf(false) }"))
    }

    @Test
    fun `a dismissed panel fading out lets no key and no touch reach its rows`() {
        // Second fresh review 2026-12-06: during the 180 ms the dialog window still has the remote, so a quick second OK fired
        // the row again (a second queue item, a switch flipping back).
        val panel = main("ui/tv/TvMenuHost.kt").substringAfter("internal fun TvMenuPanel(").substringBefore("internal fun rememberTvMenuRowFocus(")
        val keys = panel.indexOf(".onPreviewKeyEvent { !shown.targetState }")
        val touch = panel.indexOf("val event = awaitPointerEvent(PointerEventPass.Initial)\n                                    if (!shown.targetState) event.changes.forEach { it.consume() }")
        assertTrue("keys are not blocked while fading out", keys >= 0)
        assertTrue("touches are not blocked while fading out", touch >= 0)
        // On the panel's full-screen box, outside the card and its rows, ahead of the outside-tap dismiss.
        val outsideTap = panel.indexOf(".pointerInput(Unit) { detectTapGestures { currentOnDismiss() } }")
        assertTrue(panel.indexOf("AnimatedVisibility(visibleState = shown") < keys)
        assertTrue(keys < outsideTap && touch < outsideTap)
        assertTrue(outsideTap < panel.indexOf("AuraTvFocusScope { content(this) }"))
        // While shown, nothing is blocked: both read the target state at the moment of the event.
        assertFalse(panel.contains(".onPreviewKeyEvent { true }"))
    }

    @Test
    fun `what a focused TV menu row shows at its end takes the dark ink with its title`() {
        // Fresh review 2026-12-06: «Repetir»'s «NO» and the section headers' chevron were near-white on the white plate.
        val slab = main("ui/newui/AuraGlassSlab.kt")
        for (fn in listOf("fun AuraGlassRow(", "fun AuraGlassVectorRow(")) {
            val body = slab.substringAfter(fn).substringBefore("\n}\n")
            assertTrue("$fn: the trailing slot does not know the row's focus",
                body.contains("CompositionLocalProvider(LocalTvMenuRowFocus provides tvMenuFocus) { TvRowTrailingSlot(tvTrailing, 8.dp, trailing) }"))
        }
        val menu = main("ui/newui/AuraPlayerMenu.kt")
        assertTrue(menu.contains("tint = tvMenuTrailingInk(AuraPalette.OnGroundMuted),"))
        assertTrue(menu.contains("color = tvMenuTrailingInk(\n                                    if (repeatMode != Player.REPEAT_MODE_OFF) AuraPalette.Teal"))
        assertTrue(main("ui/newui/AuraMusicRequest.kt").contains("tint = tvMenuTrailingInk(AuraPalette.OnGroundFaint),"))
    }

    @Test
    fun `the plate's ink is dark only on the focused row of a TV menu`() {
        val ink = Color(0xFF808080)
        assertEquals(ink, tvMenuRowInk(null, ink))
        assertEquals(ink, tvMenuRowInk(state(false), ink))
        assertEquals(TvColors.OnFocus, tvMenuRowInk(state(true), ink))
    }

    private fun state(initial: Boolean): MutableState<Boolean> = object : MutableState<Boolean> {
        override var value: Boolean = initial
        override fun component1(): Boolean = value
        override fun component2(): (Boolean) -> Unit = { value = it }
    }
}
