package iad1tya.echo.music.widget

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1511 (owner 2.0.76-beta2): «una vez que la reconozca y yo toque el widget me envíe al resultado». A tap on
 * the recognizer widget's result opened the window on the in-memory status, which is gone once the process that found the
 * song dies, so the window came up empty. The widget now hands over the result's recognition_history id and MainActivity
 * puts that result back on the window; the mic button still starts a new recognition. No SDK in the unit job: source text.
 */
class RecognizerWidgetResultTapGuardTest {

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")
    }

    private fun main(path: String): String {
        val f = File(repoRoot, "app/src/main/$path")
        assertTrue("$path se movió — actualiza este test", f.isFile)
        return f.readText()
    }

    @Test
    fun `the widget service keeps the history id of the result it shows`() {
        val service = main("kotlin/com/music/echo/widget/MusicRecognizerWidgetService.kt")
        val success = service.substringAfter("is RecognitionStatus.Success -> {").substringBefore("is RecognitionStatus.NoMatch -> {")
        assertTrue("a new result never points at the previous row", success.contains(".remove(PREF_HISTORY_ID)"))
        assertTrue(success.contains("val historyId = dao.insert("))
        assertTrue(success.contains("prefs.edit().putLong(PREF_HISTORY_ID, historyId).apply()"))
        assertTrue(success.indexOf(".remove(PREF_HISTORY_ID)") < success.indexOf("putLong(PREF_HISTORY_ID, historyId)"))
    }

    @Test
    fun `only a shown result rides on the info tap, the mic still starts a new recognition`() {
        val receiver = main("kotlin/com/music/echo/widget/MusicRecognizerWidgetReceiver.kt")
        assertTrue(receiver.contains("val resultHistoryId = if (state == STATE_SUCCESS) prefs.getLong(PREF_HISTORY_ID, -1L) else -1L"))
        assertEquals(2, Regex(Regex.escape("val infoIntent = getInfoAreaIntent(context, resultHistoryId)")).findAll(receiver).count())
        val info = receiver.substringAfter("private fun getInfoAreaIntent(").substringBefore("companion object")
        assertTrue(info.contains("action = \"iad1tya.echo.music.action.RECOGNITION\""))
        assertTrue(info.contains("if (resultHistoryId > 0L) putExtra(EXTRA_RESULT_HISTORY_ID, resultHistoryId)"))
        assertTrue("extras replaced on every redraw", info.contains("PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE"))
        assertEquals(2, Regex(Regex.escape("views.setOnClickPendingIntent(R.id.widget_recognizer_mic_container, getMicIntent(context))")).findAll(receiver).count())
        assertTrue(receiver.contains("views.setOnClickPendingIntent(R.id.widget_recognizer_tiny_root, getMicIntent(context))"))
        val reset = receiver.substringAfter("ACTION_RESET_STATE -> {").substringBefore("updateAllWidgets(")
        assertTrue(reset.contains(".remove(PREF_HISTORY_ID)"))
        // The whole height of the card beside the mic opens the result, not only the lines of text.
        for (layout in listOf("widget_recognizer_wide", "widget_recognizer_compact")) {
            val area = main("res/layout/$layout.xml").substringAfter("android:id=\"@+id/widget_recognizer_text_area\"").substringBefore("android:orientation")
            assertTrue(layout, area.contains("android:layout_height=\"match_parent\""))
        }
    }

    @Test
    fun `MainActivity opens the window on that result, read back from the history`() {
        val activity = main("kotlin/com/music/echo/MainActivity.kt")
        val branch = activity.substringAfter("if (intent.action == ACTION_RECOGNITION) {").substringBefore("val uri = (intent.data ?: run {")
        assertTrue(branch.contains("intent.getLongExtra(iad1tya.echo.music.widget.MusicRecognizerWidgetReceiver.EXTRA_RESULT_HISTORY_ID, -1L)"))
        assertTrue(branch.contains("intent.removeExtra(iad1tya.echo.music.widget.MusicRecognizerWidgetReceiver.EXTRA_RESULT_HISTORY_ID)"))
        assertTrue(branch.contains("runCatching { database.recognitionHistoryById(widgetResultId).first() }.getOrNull()"))
        val show = branch.indexOf("MusicRecognitionService.showResult(")
        val open = branch.indexOf("RecognitionWindowState.open(autoStart)")
        assertTrue("the result is in place before the window opens", show in 0 until open)
        assertEquals("one door for every recognition intent", 1, Regex("""RecognitionWindowState\.open\(""").findAll(branch).count())
        // Never over a live session, and the window keeps a Success it finds when it opens.
        val service = main("kotlin/com/music/echo/recognition/MusicRecognitionService.kt")
        assertTrue(service.contains("if (!inProgress.get()) _recognitionStatus.value = RecognitionStatus.Success(result)"))
        val window = main("kotlin/com/music/echo/ui/screens/recognition/RecognitionScreen.kt")
        assertTrue(window.contains("is RecognitionStatus.Success, is RecognitionStatus.NoMatch -> Unit"))
        assertFalse("no titles in the shared log", branch.contains("Timber"))
    }
}
