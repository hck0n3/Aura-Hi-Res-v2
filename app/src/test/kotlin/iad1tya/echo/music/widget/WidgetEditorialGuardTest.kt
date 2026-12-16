package iad1tya.echo.music.widget

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1395 (owner 2026-12-16: the widgets looked «muy sencillos, muy básicos»; he chose «Opción C — Editorial»):
 * colour cards in a dark shade of the cover, a very large title, a progress ring around the play button, the round cover
 * and the record. The ring must move with the SAME 1 Hz partial update as the old bar (row 1274), the card colour must be
 * worked out once per cover and stay dark enough for white text, and no widget may lose a button it had.
 */
class WidgetEditorialGuardTest {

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

    private fun echo() = main("kotlin/com/music/echo/widget/EchoMusicWidgetManager.kt")

    private fun rgb(c: Int) = Triple(c shr 16 and 0xFF, c shr 8 and 0xFF, c and 0xFF)

    /** The fully saturated, fully bright colour of [hue] degrees (no android.graphics / java.awt in a JVM test). */
    private fun fullHue(hue: Int): Int {
        val x = (255 * (1 - kotlin.math.abs((hue / 60.0) % 2 - 1))).toInt()
        val (r, g, b) = when (hue / 60) {
            0 -> Triple(255, x, 0)
            1 -> Triple(x, 255, 0)
            2 -> Triple(0, 255, x)
            3 -> Triple(0, x, 255)
            4 -> Triple(x, 0, 255)
            else -> Triple(255, 0, x)
        }
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    @Test
    fun `the card colour is dark enough for white text for any cover colour`() {
        val seeds = listOf(
            0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFFFF00.toInt(), 0xFF00FFFF.toInt(), 0xFF3FE7CE.toInt(),
            0xFFF2A65A.toInt(), 0xFFC2417B.toInt(), 0xFF4B2A8C.toInt(), 0xFF7F7F7F.toInt(), 0xFF00FF00.toInt(),
        ) + (0 until 360 step 15).map { hue -> fullHue(hue) }
        for (seed in seeds) {
            val card = WidgetCardColor.fromSeed(seed)
            assertEquals("opaque card for ${Integer.toHexString(seed)}", 0xFF, card ushr 24)
            assertTrue(
                "white on ${Integer.toHexString(card)} (from ${Integer.toHexString(seed)})",
                WidgetCardColor.contrastWithWhite(card) >= WidgetCardColor.MIN_WHITE_CONTRAST,
            )
        }
    }

    @Test
    fun `the card keeps the cover's hue - a coloured card, not a grey one`() {
        val (r, g, b) = rgb(WidgetCardColor.fromSeed(0xFFE53935.toInt()))
        assertTrue("red stays red: $r $g $b", r > g && r > b)
        val (r2, g2, b2) = rgb(WidgetCardColor.fromSeed(0xFF1E88E5.toInt()))
        assertTrue("blue stays blue: $r2 $g2 $b2", b2 > r2 && b2 > g2)
        val (r3, g3, b3) = rgb(WidgetCardColor.fromSeed(0xFF808080.toInt()))
        assertTrue("grey stays neutral", r3 == g3 && g3 == b3)
    }

    @Test
    fun `the ring is a level-driven ring shape, static, started at the top`() {
        val fill = main("res/drawable/aura_widget_ring_fill.xml")
        assertTrue(fill.contains("android:shape=\"ring\""))
        assertTrue(fill.contains("android:useLevel=\"true\""))
        val track = main("res/drawable/aura_widget_ring_track.xml")
        assertTrue(track.contains("android:shape=\"ring\""))
        assertTrue(track.contains("android:useLevel=\"false\""))
        for (layout in listOf("widget_music_player", "widget_compact_square", "widget_compact_wide", "widget_turntable", "widget_playlist")) {
            val xml = main("res/layout/$layout.xml")
            val ring = xml.substringAfter("android:src=\"@drawable/aura_widget_ring_track\"")
            assertTrue("$layout has a ring", ring.length < xml.length)
            val fillView = xml.substringBefore("android:src=\"@drawable/aura_widget_ring_fill\"").substringAfterLast("<ImageView")
            assertTrue("$layout: the ring starts at the top", fillView.contains("android:rotation=\"-90\""))
            val id = if (layout == "widget_music_player") "widget_progress_fill" else if (layout == "widget_playlist") "widget_playlist_progress_fill" else "widget_ring_fill"
            assertTrue("$layout: the ring is $id", fillView.contains("android:id=\"@+id/$id\""))
        }
    }

    @Test
    fun `the ring and the time move with the existing 1 Hz partial update and nothing else`() {
        val update = echo().substringAfter("suspend fun updateWidgets(").substringBefore("private fun usesFullLayout(")
        val partial = update.substringAfter("if (!forced && !retryArtwork && content == lastRenderedContent &&").substringBefore("            return\n")
        assertTrue(partial.contains("partialViews.setInt(R.id.widget_progress_fill, \"setImageLevel\", level)"))
        assertTrue(partial.contains("partialViews.setTextViewText(R.id.widget_time, timeText(duration, currentPosition))"))
        assertTrue(partial.contains("ringViews.setInt(R.id.widget_ring_fill, \"setImageLevel\", level)"))
        assertTrue(partial.contains("appWidgetManager.partiallyUpdateAppWidget(widgetId, ringViews)"))
        // Review of row 1395 (row 1398): the compact rings every RING_TICKS ticks, not every second.
        assertTrue(partial.contains("if (ringIds.isNotEmpty() && ticksSinceFullRender % RING_TICKS == 0) {"))
        assertTrue(echo().contains("const val RING_TICKS = 5"))
        assertTrue("a narrow 4x1 keeps a way into the app", echo().contains("views.setOnClickPendingIntent(R.id.widget_wide_song_title, getOpenAppIntent())"))
        for (heavy in listOf("coverColors(", "paintCard(", "setColorFilter", "WidgetCardColor", "createScaledBitmap", "setImageViewBitmap",
            "updateAppWidget(widgetId", "getAppWidgetOptions(")) {
            assertFalse("no $heavy on the tick", partial.contains(heavy))
        }
        // The ring widgets (compact sizes and turntables) are fixed at a full render, like the progress widgets.
        val full = update.substringAfter("// Use cached album art if URI hasn't changed")
        assertTrue(full.contains("if (usesFullLayout(options)) fullLayoutIds += widgetId else ringIds += widgetId"))
        assertTrue(full.contains("ringIds += turntableWidgetIds.toList()"))
        assertTrue(full.contains("ringWidgetIds = ringIds\n        progressWidgetIds = fullLayoutIds"))
        // No loop of its own.
        val src = echo()
        for (loop in listOf("delay(", "while (", "Handler(", "postDelayed", "AlarmManager")) assertFalse(src.contains(loop))
    }

    @Test
    fun `the card colour is worked out once per cover from a small copy and painted on a full render`() {
        val src = echo()
        val colors = src.substringAfter("private fun coverColors(albumArt: Bitmap?): CoverColors {").substringBefore("\n    }\n")
        assertTrue(colors.contains("Bitmap.createScaledBitmap(albumArt, COLOR_SAMPLE_PX, COLOR_SAMPLE_PX, true)"))
        assertTrue(colors.contains("WidgetCardColor.fromSeed(seed.toArgb())"))
        assertTrue(colors.contains("ensureLegibleOn(seed, Color(card))"))
        assertTrue(src.contains("const val COLOR_SAMPLE_PX = 64"))
        val update = src.substringAfter("suspend fun updateWidgets(").substringBefore("private fun usesFullLayout(")
        assertTrue(update.contains("colors = withContext(Dispatchers.Default) { coverColors(albumArt) }"))
        assertTrue(update.contains("colors = cachedColors ?: coverColors(albumArt).also { cachedColors = it }"))
        assertTrue(update.contains("paintCard(turntableViews, colors, ringLevel = level, labelId = null)"))
        val paint = src.substringAfter("private fun paintCard(").substringBefore("\n    }\n")
        assertTrue(paint.contains("views.setInt(R.id.widget_card_bg, \"setColorFilter\", colors.card)"))
        for (layout in listOf("widget_music_player", "widget_compact_square", "widget_compact_wide", "widget_turntable")) {
            val xml = main("res/layout/$layout.xml")
            val card = xml.substringBefore("android:src=\"@drawable/aura_widget_card\"").substringAfterLast("<ImageView")
            assertTrue("$layout: the card is widget_card_bg", card.contains("android:id=\"@+id/widget_card_bg\""))
        }
    }

    @Test
    fun `system fonts only - no app font in a RemoteViews layout`() {
        val allowed = setOf("sans-serif-black", "sans-serif-condensed", "monospace")
        for (f in File(repoRoot, "app/src/main/res/layout").listFiles()!!.filter { it.name.startsWith("widget_") }) {
            val xml = f.readText()
            assertFalse("${f.name} uses an app font", xml.contains("@font/"))
            for (family in Regex("""android:fontFamily="([^"]+)"""").findAll(xml).map { it.groupValues[1] }) {
                assertTrue("${f.name}: $family", family in allowed)
            }
        }
    }

    @Test
    fun `every size keeps every button it had, and the 4x1 bar gains next`() {
        val src = echo()
        for (wiring in listOf(
            "views.setOnClickPendingIntent(R.id.widget_album_art, getOpenAppIntent())",
            "views.setOnClickPendingIntent(R.id.widget_play_pause_container, getPlayPauseIntent())",
            "views.setOnClickPendingIntent(R.id.widget_like_button, getLikeIntent())",
            "views.setOnClickPendingIntent(R.id.widget_prev_button, getPreviousIntent())",
            "views.setOnClickPendingIntent(R.id.widget_next_button, getNextIntent())",
            "views.setOnClickPendingIntent(row.rowId, getOpenAppIntent())",
            "views.setOnClickPendingIntent(R.id.widget_compact_album_art, getOpenAppIntent())",
            "views.setOnClickPendingIntent(R.id.widget_compact_play_container, getPlayPauseIntent())",
            "views.setOnClickPendingIntent(R.id.widget_wide_album_art, getOpenAppIntent())",
            "views.setOnClickPendingIntent(R.id.widget_wide_play_container, getPlayPauseIntent())",
            "views.setOnClickPendingIntent(R.id.widget_wide_like_button, getLikeIntent())",
            "views.setOnClickPendingIntent(R.id.widget_wide_next_button, getNextIntent())",
            "views.setOnClickPendingIntent(R.id.widget_turntable_album_art, getOpenAppIntent())",
            "views.setOnClickPendingIntent(R.id.widget_turntable_play_container, getTurntablePlayPauseIntent())",
            "views.setOnClickPendingIntent(R.id.widget_turntable_prev_button, getTurntablePreviousIntent())",
            "views.setOnClickPendingIntent(R.id.widget_turntable_next_button, getTurntableNextIntent())",
        )) assertTrue(wiring, src.contains(wiring))
        // The playlists widget: the mini player's four buttons and, per list, open (the row) and play (its cover).
        val playlist = main("kotlin/com/music/echo/widget/PlaylistWidgetManager.kt")
        for (id in listOf("widget_playlist_album_art", "widget_playlist_prev_container", "widget_playlist_play_pause_container",
            "widget_playlist_next_container", "widget_playlist_like_button")) {
            assertTrue(id, playlist.contains("R.id.$id,"))
        }
        assertTrue(playlist.contains("views.setOnClickPendingIntent(slot.containerId, getOpenTargetIntent(item))"))
        assertTrue(playlist.contains("views.setOnClickPendingIntent(slot.playContainerId, getPlayTargetIntent(item))"))
        val layout = main("res/layout/widget_playlist.xml")
        for (n in 1..8) {
            val row = layout.substringAfter("android:id=\"@+id/widget_playlist_card_$n\"").substringBefore("</LinearLayout>")
            assertTrue("card $n is numbered", row.contains("android:text=\"0$n\""))
            assertTrue("card $n plays from its cover", row.contains("@+id/widget_playlist_card_${n}_play_container"))
        }
    }
}
