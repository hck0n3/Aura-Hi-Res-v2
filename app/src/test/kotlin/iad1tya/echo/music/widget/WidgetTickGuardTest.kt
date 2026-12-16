package iad1tya.echo.music.widget

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1274 (owner 2026-12-14, «verifica que la app está bien optimizada en batería, temperatura…»): with the
 * screen on and a widget placed, a full RemoteViews with a 300 px cover was pushed every second, even while Aura itself
 * covered the home screen, and a failed widget probe answered «there are widgets» (against row 55's own comment).
 */
class WidgetTickGuardTest {

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")
    }

    private fun read(path: String): String {
        val f = File(repoRoot, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path se movió — actualiza este test", f.isFile)
        return f.readText()
    }

    private fun echo() = read("widget/EchoMusicWidgetManager.kt")

    @Test
    fun `the ticker parks while Aura is on screen and ticks only for a visible home screen`() {
        val loop = read("playback/MusicService.kt").substringAfter("private fun startWidgetUpdates() {").substringBefore("private fun stopWidgetUpdates()")
        val park = loop.indexOf(
            "hasWidgets && player.isPlaying && screenOn && iad1tya.echo.music.utils.AppForeground.visible.value &&\n" +
                "                        !iad1tya.echo.music.utils.AppForeground.inPictureInPicture.value -> {",
        )
        val tick = loop.indexOf("hasWidgets && player.isPlaying && screenOn -> {")
        assertTrue("park branch first", park in 0 until tick)
        // Review fix: a picture-in-picture Aura is only paused (visible stays true) while the home screen shows; the park
        // ends on either signal.
        assertTrue("event driven, no polling", loop.substring(park, tick).contains("{ visible, inPip -> visible && !inPip }.first { !it }"))
        assertFalse(loop.substring(park, tick).contains("delay("))
        assertTrue("a failed probe is no widget", loop.contains("runCatching { widgetManager.hasAnyWidget() }.getOrDefault(false)"))
    }

    @Test
    fun `a failed presence probe answers no widget in both managers`() {
        val echoProbe = echo().substringAfter("fun hasAnyWidget(): Boolean {").substringBefore("\n    }\n")
        assertTrue(echoProbe.contains("}.getOrDefault(false)"))
        assertFalse(echoProbe.contains("getOrDefault(true)"))
        val playlistProbe = read("widget/PlaylistWidgetManager.kt").substringAfter("fun hasAnyWidget(): Boolean = runCatching {").substringBefore("@Volatile")
        assertTrue(playlistProbe.contains("}.getOrDefault(false)"))
        assertFalse(playlistProbe.contains("getOrDefault(true)"))
    }

    @Test
    fun `the steady tick ships only the progress level, no bitmap and no full re-parcel`() {
        val update = echo().substringAfter("suspend fun updateWidgets(").substringBefore("private fun usesFullLayout(")
        val partial = update.substringAfter("if (!forced && !retryArtwork && content == lastRenderedContent &&").substringBefore("            return\n")
        assertTrue(partial.contains("ticksSinceFullRender < PlaylistWidgetManager.FULL_RENDER_MAX_TICKS"))
        assertTrue(partial.contains("partialViews.setInt(R.id.widget_progress_fill, \"setImageLevel\", level)"))
        assertTrue(partial.contains("appWidgetManager.partiallyUpdateAppWidget(widgetId, partialViews)"))
        for (heavy in listOf("loadAlbumArt(", "updateAppWidget(widgetId, views)", "getAppWidgetOptions(", "getCircularBitmap(")) {
            assertFalse("no $heavy on the tick", partial.contains(heavy))
        }
        // The partial path is decided BEFORE any artwork work.
        assertTrue(update.indexOf("content == lastRenderedContent") < update.indexOf("loadAlbumArt("))
        // Only a full render moves the fingerprint and the self-heal clock.
        val full = update.substringAfter("// Use cached album art if URI hasn't changed")
        assertTrue(full.contains("progressWidgetIds = fullLayoutIds\n        lastRenderedContent = content\n        ticksSinceFullRender = 0"))
    }

    @Test
    fun `a failed cover still retries every thirty ticks`() {
        val update = echo().substringAfter("suspend fun updateWidgets(").substringBefore("private fun usesFullLayout(")
        assertTrue(update.contains("val retryArtwork = artworkUri != null && artworkUri == cachedArtworkUri && cachedAlbumArt == null &&\n            ++artworkRetryTicks % ARTWORK_RETRY_TICKS == 0"))
        assertTrue(update.contains("if (artworkUri != null && artworkUri == cachedArtworkUri && !retryArtwork) {"))
    }

    @Test
    fun `an added or resized widget forces a full render`() {
        val service = read("playback/MusicService.kt")
        for (action in listOf("MusicWidgetReceiver.ACTION_UPDATE_WIDGET -> {", "TurntableWidgetReceiver.ACTION_UPDATE_TURNTABLE_WIDGET -> {")) {
            val branch = service.substringAfter(action).substringBefore("}")
            assertTrue(action, branch.indexOf("widgetManager.requestFullRender()") in 0 until branch.indexOf("updateWidgetUI(player.isPlaying)"))
        }
        val update = echo().substringAfter("suspend fun updateWidgets(")
        assertTrue(update.contains("val forced = fullRenderRequested\n        fullRenderRequested = false"))
    }

    @Test
    fun `the progress widgets are exactly the full layout of createRemoteViewsForSize`() {
        val src = echo()
        val sizes = src.substringAfter("private fun createRemoteViewsForSize(").substringBefore("private fun createRemoteViews(")
        // Both compact branches are minHeight < 100 and (row 1315, owner 2026-12-16) a narrow widget of any height is the
        // 2x2 cover, so the full layout (the only one with a progress bar) is minWidth >= 180 and minHeight >= 100.
        assertEquals(2, Regex("""minHeight < 100 ->""").findAll(sizes).count())
        assertTrue(sizes.contains("minWidth < 180 -> {"))
        assertTrue(sizes.contains("else -> {"))
        assertTrue(src.contains("options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) >= 180 &&\n            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) >= 100"))
        assertTrue(src.contains("R.id.widget_progress_fill"))
        assertTrue(File(repoRoot, "app/src/main/res/layout/widget_music_player.xml").readText().contains("@+id/widget_progress_fill"))
    }

    @Test
    fun `picture-in-picture is its own signal and does not change what visible means`() {
        val fg = read("utils/AppForeground.kt")
        assertTrue(fg.contains("val inPictureInPicture: StateFlow<Boolean> = _inPictureInPicture.asStateFlow()"))
        assertTrue("visible is still fed by onStart/onStop only", fg.contains("fun set(visible: Boolean) {\n        _visible.value = visible\n    }"))
        val main = read("MainActivity.kt").substringAfter("override fun onPictureInPictureModeChanged(").substringBefore("\n    }\n")
        assertTrue(main.contains("AppForeground.setPictureInPicture(isInPictureInPictureMode)"))
    }
}
