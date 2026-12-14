package iad1tya.echo.music.ui.screens.equalizer.axion

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1227 (owner 2026-12-14): «en el ecualizador cuando toco el de guardar ajustes la ventana sale horrible, nada que ver
 * con el nuevo diseño». The «Guardar ajustes» window is the app's own «name it» window — the shared DefaultDialog laid out
 * as TextFieldDialog («Crear lista»): icon, sheet title, the floating field, the button pair, the keyboard up on open —
 * and no longer the EQ's own Material shell (EqOverlayDialog with a bordered field and an outlined button).
 */
class EqSavePresetDialogGuardTest {
    private val root: java.io.File by lazy {
        generateSequence(java.io.File("").absoluteFile) { it.parentFile }
            .firstOrNull { java.io.File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        java.io.File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val dialog: String by lazy {
        main("ui/screens/equalizer/axion/AxionEqScreen.kt")
            .substringAfter("private fun SavePresetDialog(")
            .substringBefore("private fun ManagePresetsDialog(")
    }

    @Test
    fun `the save window is the shared new-design dialog, not the EQ's Material shell`() {
        assertTrue(dialog.contains("iad1tya.echo.music.ui.component.DefaultDialog("))
        assertTrue(dialog.contains("icon = { Icon(Icons.Rounded.Save, contentDescription = null) },"))
        assertTrue(dialog.contains("title = { Text(text = stringResource(R.string.eq_save_dialog_title)) },"))
        assertTrue(dialog.contains("iad1tya.echo.music.ui.newui.auraFloatingTextFieldColors()"))
        assertFalse("the old shell is back", dialog.contains("EqOverlayDialog("))
        assertFalse("the old outlined confirm button is back", dialog.contains("AuraOutlinedButton("))
        assertFalse("the old bordered field is back", dialog.contains("focusedBorderColor = accent"))
        assertFalse("the old title style is back", dialog.contains("MaterialTheme.typography.titleLarge"))
        assertFalse("the old button shape is back", dialog.contains("shape = actionShape"))
    }

    @Test
    fun `the save window keeps its actions, strings and blank-name guard`() {
        assertTrue(dialog.contains("onClick = { ActionLog.tap(ActionId.EQ_PROFILE_SAVE_CANCEL); onDismiss() },"))
        assertTrue(dialog.contains("onClick = { ActionLog.tap(ActionId.EQ_PROFILE_SAVE_CONFIRM); if (name.isNotBlank()) onSave(name) },"))
        assertTrue(dialog.contains("enabled = name.isNotBlank(),"))
        assertTrue(dialog.contains("onDone = { ActionLog.tap(ActionId.EQ_PROFILE_SAVE_CONFIRM); if (name.isNotBlank()) onSave(name) },"))
        assertTrue(dialog.contains("Text(text = stringResource(R.string.cancel))"))
        assertTrue(dialog.contains("Text(text = stringResource(R.string.eq_save))"))
        assertTrue(dialog.contains("placeholder = { Text(stringResource(R.string.eq_save_name_hint)) },"))
    }

    @Test
    fun `the keyboard opens on the field, as in the reference`() {
        assertTrue(dialog.contains("runCatching { focusRequester.requestFocus() }"))
        assertTrue(dialog.contains(".focusRequester(focusRequester),"))
        assertTrue(dialog.contains("imeAction = androidx.compose.ui.text.input.ImeAction.Done,"))
    }

    @Test
    fun `the reference still draws the new design`() {
        val shared = main("ui/component/Dialog.kt")
        assertTrue(shared.contains("if (premium) AuraType.SheetTitle else MaterialTheme.typography.headlineSmall,"))
        assertTrue(shared.substringAfter("fun TextFieldDialog(").contains("iad1tya.echo.music.ui.newui.auraFloatingTextFieldColors()"))
        // Row 1214: on a foldable or a tablet the in-window card is the phone's; the wide card only with a remote.
        assertTrue(main("ui/newui/AuraInWindowDialog.kt").contains("val wide = wideWidths && tvOrCar"))
    }
}
