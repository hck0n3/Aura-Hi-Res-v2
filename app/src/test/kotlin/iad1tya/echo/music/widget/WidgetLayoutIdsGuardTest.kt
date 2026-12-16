package iad1tya.echo.music.widget

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1315 (owner 2026-12-16, mockup «Widgets con el estilo nuevo»): the home-screen widgets were redrawn in the
 * new Aura style. A RemoteViews action on a view id the layout no longer has is dropped SILENTLY on the launcher (the
 * button just stops working), and a widget whose provider or layout went missing disappears from the user's home screen,
 * so every id the Kotlin code touches must still be in a layout that code inflates, every provider must keep its class
 * and its layout, and the redesign must not bring a per-frame redraw (battery rule 7).
 */
class WidgetLayoutIdsGuardTest {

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

    private fun kotlin(name: String) = main("kotlin/com/music/echo/widget/$name")

    private fun declaredIds(layout: String): Set<String> =
        Regex("""@\+id/(\w+)""").findAll(main("res/layout/$layout.xml")).map { it.groupValues[1] }.toSet()

    private val widgetCode = listOf(
        "EchoMusicWidgetManager.kt",
        "MusicRecognizerWidgetReceiver.kt",
    )

    @Test
    fun `every view id the widget code touches is declared in a layout that code inflates`() {
        for (file in widgetCode) {
            val src = kotlin(file)
            val layouts = Regex("""R\.layout\.(\w+)""").findAll(src).map { it.groupValues[1] }.toSet()
            assertTrue("$file inflates no widget layout", layouts.isNotEmpty())
            val declared = layouts.flatMap { declaredIds(it) }.toSet()
            val used = Regex("""R\.id\.(\w+)""").findAll(src).map { it.groupValues[1] }.toSet()
            assertTrue("$file touches no view", used.isNotEmpty())
            for (id in used) assertTrue("$file uses R.id.$id, missing from $layouts", id in declared)
        }
    }

    @Test
    fun `every layout keeps the ids its builder sets, one by one`() {
        val music = declaredIds("widget_music_player")
        for (id in listOf(
            "widget_album_art", "widget_song_title", "widget_artist_name", "widget_play_pause", "widget_play_pause_container",
            "widget_like_button", "widget_prev_button", "widget_next_button", "widget_progress_track", "widget_progress_fill",
            "widget_queue_section", "widget_queue_row_1", "widget_queue_row_1_title", "widget_queue_row_1_artist",
            "widget_queue_row_4", "widget_queue_row_4_title", "widget_queue_row_4_artist",
            // Row 1395 (Option C «Editorial»): the card, the time and the queue numbers
            "widget_card_bg", "widget_time", "widget_now_label", "widget_now_index", "widget_queue_row_1_number", "widget_queue_row_4_number",
        )) assertTrue("widget_music_player: $id", id in music)
        val square = declaredIds("widget_compact_square")
        for (id in listOf("widget_compact_album_art", "widget_compact_play_container", "widget_compact_play_pause",
            "widget_compact_song_title", "widget_compact_artist_name", "widget_card_bg", "widget_ring_fill", "widget_compact_now_label")) assertTrue("widget_compact_square: $id", id in square)
        val wide = declaredIds("widget_compact_wide")
        for (id in listOf("widget_wide_album_art", "widget_wide_song_title", "widget_wide_artist_name",
            "widget_wide_like_button", "widget_wide_play_container", "widget_wide_play_pause", "widget_card_bg", "widget_ring_fill",
            "widget_wide_next_button")) assertTrue("widget_compact_wide: $id", id in wide)
        val turntable = declaredIds("widget_turntable")
        for (id in listOf("widget_turntable_album_art", "widget_turntable_play_container", "widget_turntable_play_pause",
            "widget_turntable_prev_button", "widget_turntable_next_button", "widget_card_bg", "widget_ring_fill")) assertTrue("widget_turntable: $id", id in turntable)
        for (layout in listOf("widget_recognizer_wide", "widget_recognizer_compact")) {
            val ids = declaredIds(layout)
            for (id in listOf("widget_recognizer_pulse", "widget_recognizer_mic_container", "widget_recognizer_album_art",
                "widget_recognizer_text_area", "widget_recognizer_song_title", "widget_recognizer_artist_name")) assertTrue("$layout: $id", id in ids)
        }
        val tiny = declaredIds("widget_recognizer_tiny")
        for (id in listOf("widget_recognizer_tiny_root", "widget_recognizer_tiny_pulse", "widget_recognizer_tiny_mic_container")) {
            assertTrue("widget_recognizer_tiny: $id", id in tiny)
        }
    }

    @Test
    fun `every drawable the widget code sets exists`() {
        val drawables = File(repoRoot, "app/src/main/res/drawable").list()!!.map { it.substringBefore('.') }.toSet()
        for (file in widgetCode) {
            for (name in Regex("""R\.drawable\.(\w+)""").findAll(kotlin(file)).map { it.groupValues[1] }) {
                assertTrue("$file sets R.drawable.$name", name in drawables)
            }
        }
    }

    @Test
    fun `the three providers keep their class, their info file and a layout that exists`() {
        val manifest = main("AndroidManifest.xml")
        for ((receiver, info) in listOf(
            "MusicWidgetReceiver" to "music_widget_info",
            "TurntableWidgetReceiver" to "turntable_widget_info",
            "MusicRecognizerWidgetReceiver" to "recognizer_widget_info",
        )) {
            val block = manifest.substringAfter("android:name=\".widget.$receiver\"").substringBefore("</receiver>")
            assertTrue("$receiver still declared", manifest.contains("android:name=\".widget.$receiver\""))
            assertTrue("$receiver -> @xml/$info", block.contains("android:resource=\"@xml/$info\""))
            val xml = main("res/xml/$info.xml")
            for (layout in Regex("""@layout/(\w+)""").findAll(xml).map { it.groupValues[1] }) {
                assertTrue("$info -> $layout", File(repoRoot, "app/src/main/res/layout/$layout.xml").isFile)
            }
        }
    }

    @Test
    fun `only the turntable, the player and the recognizer are in the widget picker`() {
        // Row 1510 (owner 2.0.76-beta2): «Solo quiero esos dos widgets más el widget de reconocer música».
        val manifest = main("AndroidManifest.xml")
        assertEquals(3, Regex("""android:name="android\.appwidget\.provider"""").findAll(manifest).count())
        assertFalse(manifest.contains("PlaylistWidgetReceiver"))
        for (gone in listOf("kotlin/com/music/echo/widget/PlaylistWidgetReceiver.kt", "kotlin/com/music/echo/widget/PlaylistWidgetManager.kt",
            "res/xml/playlist_widget_info.xml", "res/xml-v31/playlist_widget_info.xml", "res/layout/widget_playlist.xml",
            "res/layout/widget_playlist_preview.xml")) {
            assertFalse("$gone was removed", File(repoRoot, "app/src/main/$gone").exists())
        }
    }

    @Test
    fun `the new style - dark glass everywhere, ring progress, light text on any theme`() {
        for (layout in listOf("widget_music_player", "widget_compact_square", "widget_compact_wide", "widget_turntable",
            "widget_recognizer_wide", "widget_recognizer_compact", "widget_recognizer_tiny")) {
            val xml = main("res/layout/$layout.xml")
            assertTrue("$layout on the dark glass", xml.contains("@drawable/aura_widget_glass"))
            // The day-mode widget text colours are dark: on the dark glass they would vanish.
            assertFalse("$layout keeps no day/night text colour", xml.contains("@color/widget_text_"))
            assertTrue("$layout keeps the widget theme", xml.contains("android:theme=\"@style/Theme.Widget.echomusic\""))
        }
        // Row 1395 (owner 2026-12-16, Option C «Editorial»): the waveform became a progress ring around the round cover.
        val player = main("res/layout/widget_music_player.xml")
        assertTrue(player.contains("android:src=\"@drawable/aura_widget_ring_track\""))
        assertTrue(player.contains("android:src=\"@drawable/aura_widget_ring_fill\""))
        // The glass is fixed (no night or Android 12 variant repaints it), and so is the recognizer's teal-to-violet mic.
        for (dir in listOf("drawable-night", "drawable-v31", "drawable-night-v31")) {
            val files = File(repoRoot, "app/src/main/res/$dir").list().orEmpty().toSet()
            assertFalse("$dir/aura_widget_glass.xml", "aura_widget_glass.xml" in files)
            for (mic in listOf("widget_mic_button_bg.xml", "widget_mic_button_bg_active.xml", "widget_mic_pulse_1.xml",
                "widget_mic_pulse_2.xml", "widget_mic_pulse_3.xml", "widget_mic_pulse_4.xml")) {
                assertFalse("$dir/$mic overrides the new mic", mic in files)
            }
        }
    }

    @Test
    fun `the cover colour and the queue are drawn on a full render only, never on the 1 Hz tick`() {
        val src = kotlin("EchoMusicWidgetManager.kt")
        val update = src.substringAfter("suspend fun updateWidgets(").substringBefore("private fun usesFullLayout(")
        val partial = update.substringAfter("if (!forced && !retryArtwork && content == lastRenderedContent &&").substringBefore("            return\n")
        for (heavy in listOf("coverColors(", "paintCard(", "setColorFilter", "widget_queue", "extractThemeColor", "WidgetCardColor")) {
            assertFalse("no $heavy on the tick", partial.contains(heavy))
        }
        // Once per cover: computed where the cover is loaded, cached with it.
        assertTrue(update.contains("colors = withContext(Dispatchers.Default) { coverColors(albumArt) }"))
        assertTrue(update.contains("cachedColors = colors"))
        assertTrue(src.contains("views.setInt(R.id.widget_progress_fill, \"setColorFilter\", accent)"))
        // A queue change is content: it promotes one full render, then the tick is light again.
        assertTrue(src.contains("val upNext: List<Pair<String, String>>,\n        val musicWidgetIds: List<Int>,"))
        // MusicService hands the next songs over from the timeline: no query, no image, never wrapping round.
        val service = File(repoRoot, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        assertTrue(service.contains("upNext = if (widgetManager.wantsUpNext()) widgetUpNext() else emptyList(),"))
        val upNext = service.substringAfter("private fun widgetUpNext(): List<Pair<String, String>> = runCatching {").substringBefore("}.getOrDefault(emptyList())")
        assertTrue(upNext.contains("while (size < 4) {"))
        assertTrue(upNext.contains("timeline.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)"))
        for (heavy in listOf("database", "imageLoader", "runBlocking", "delay(")) assertFalse(upNext.contains(heavy))
    }

    @Test
    fun `the turntable record is static - no animation drawable and no new update loop`() {
        val vinyl = main("res/drawable/aura_widget_vinyl.xml")
        assertTrue(vinyl.contains("<layer-list"))
        val drawableDir = File(repoRoot, "app/src/main/res/drawable")
        for (f in drawableDir.listFiles()!!.filter { it.name.startsWith("aura_widget_") || it.name.startsWith("widget_") }) {
            val text = f.readText()
            for (anim in listOf("<animated-rotate", "<animation-list", "<animated-vector", "<rotate")) {
                assertFalse("${f.name} animates ($anim)", text.contains(anim))
            }
        }
        val src = kotlin("EchoMusicWidgetManager.kt")
        for (loop in listOf("delay(", "while (", "Handler(", "postDelayed")) assertFalse("EchoMusicWidgetManager: $loop", src.contains(loop))
    }

    @Test
    fun `a narrow music widget is the cover at any height and is not counted as a progress widget`() {
        val src = kotlin("EchoMusicWidgetManager.kt")
        val sizes = src.substringAfter("private fun createRemoteViewsForSize(").substringBefore("private fun createRemoteViews(")
        assertEquals(2, Regex("""createCompactSquareRemoteViews\(title, artist, albumArt, isPlaying\)""").findAll(sizes).count())
        assertTrue(sizes.indexOf("minWidth < 180 -> {") in sizes.indexOf("minWidth >= 180 && minHeight < 100 ->") until sizes.indexOf("else -> {"))
        assertTrue(src.contains("options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) >= 180 &&\n            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) >= 100"))
    }
}
