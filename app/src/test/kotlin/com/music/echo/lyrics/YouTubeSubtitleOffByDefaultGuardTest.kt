package iad1tya.echo.music.lyrics

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1062 (owner 2026-12-10, «Quitarla del orden por defecto»): YouTube's get_transcript answered 400 FAILED_PRECONDITION
 * for every video, so «Aura Hi-Res (subtítulos)» is no longer asked on every song, whether or not an order was saved. It
 * stays in Ajustes > Contenido as a switch, OFF by default, and keeps its place in the order for when it is turned on.
 */
class YouTubeSubtitleOffByDefaultGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun src(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `the subtitle provider is off unless the user turns it on`() {
        assertTrue(
            src("constants/PreferenceKeys.kt")
                .contains("val EnableYouTubeSubtitleLyricsKey = booleanPreferencesKey(\"enableYouTubeSubtitleLyrics\")"),
        )
        // The gate is the provider's own isEnabled, so a saved order that still lists it does not ask it either.
        assertTrue(
            "the subtitle provider is asked by default again",
            src("lyrics/YouTubeSubtitleLyricsProvider.kt")
                .contains("override fun isEnabled(context: Context) = context.dataStore[EnableYouTubeSubtitleLyricsKey] ?: false"),
        )
        val helper = src("lyrics/LyricsHelper.kt")
        assertTrue(helper.contains(".filter { it.isEnabled(context) && !LyricsProviderCircuitBreaker.isBlocked(it.name) }"))
        assertTrue(helper.contains("if (provider.isEnabled(context) && !LyricsProviderCircuitBreaker.isBlocked(provider.name)) {"))
    }

    @Test
    fun `the switch stays in Ajustes with the same default`() {
        val settings = src("ui/screens/settings/ContentSettings.kt")
        assertTrue(
            "the switch's default no longer matches the provider's",
            settings.contains("rememberPreference(key = EnableYouTubeSubtitleLyricsKey, defaultValue = false)"),
        )
        assertEquals(1, settings.split("title = { Text(\"Aura Hi-Res (subtítulos)\") }").size - 1)
        assertTrue(settings.contains("onCheckedChange = onEnableYouTubeSubtitleChange,"))
        assertTrue(settings.contains("onClick = { onEnableYouTubeSubtitleChange(!enableYouTubeSubtitle) }"))
    }

    @Test
    fun `the default order keeps its place so turning it on restores it`() {
        assertTrue(
            src("lyrics/LyricsProviderRegistry.kt")
                .contains("\"Spotify\",\n        \"YouTubeSubtitle\",\n        \"YouTubeMusic\","),
        )
    }
}
