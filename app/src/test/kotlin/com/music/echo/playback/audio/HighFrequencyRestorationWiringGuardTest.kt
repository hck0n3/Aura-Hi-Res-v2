package iad1tya.echo.music.playback.audio

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1200 («Recuperar agudos») — wiring, as a source guard. Pins what makes the processor reach the speaker and what
 * keeps it honest: the switch is manual and OFF by default, it sits FIRST in BOTH sink routes (the int16 chain and the
 * float takeover, on the decoder's own output where the codec's cutoff is measured), the decoder's input format tells it
 * the codec, «Modo Fidelidad» pauses it and the screen says so, offload is vetoed while it is on (else a placebo), and the
 * user can find it in the settings search.
 */
class HighFrequencyRestorationWiringGuardTest {

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun source(path: String): String =
        File(repoRoot, path).also { assertTrue("$path moved: update this test", it.isFile) }.readText()

    private val service by lazy { source("app/src/main/kotlin/com/music/echo/playback/MusicService.kt") }

    @Test
    fun `the switch is manual and off by default, with one key and one default`() {
        val keys = source("app/src/main/kotlin/com/music/echo/constants/PreferenceKeys.kt")
        assertEquals(
            1,
            Regex("""val HighFrequencyRestorationKey = booleanPreferencesKey\("high_frequency_restoration_enabled"\)""")
                .findAll(keys).count(),
        )
        // Row 1200 owner: «QUIERO ESTO PERO QUE SE PUEDA ACTIVAR DE MANERA MANUAL» (a switch); row 1226 owner:
        // «LA FUNCION DE RECUPERAR AGUDOS LA QUIERO ACTIVADO POR DEFAULT».
        assertTrue(keys.contains("const val HighFrequencyRestorationDefault = true"))
        assertTrue(keys.contains("ON by default (row 1226)"))
        // Every read pairs the key with that one default (no stray `?: true`).
        File(repoRoot, "app/src/main/kotlin").walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "PreferenceKeys.kt" }
            .forEach { f ->
                val text = f.readText()
                Regex("""HighFrequencyRestorationKey(\]|,)""").findAll(text).forEach { m ->
                    // Row 1228: the owner's «Aura Universal Pro v2» writes it ON (`…Key] = true`); a write is not a read.
                    if (Regex("""^\]\s*=[^=]""").containsMatchIn(text.substring(m.range.last))) return@forEach
                    val window = text.substring(m.range.first, minOf(text.length, m.range.last + 160))
                    assertTrue("${f.name}: $window", window.contains("HighFrequencyRestorationDefault"))
                }
            }
    }

    @Test
    fun `the switch sits in Sonido next to Modo Fidelidad and says when Fidelidad pauses it`() {
        val sound = source("app/src/main/kotlin/com/music/echo/ui/screens/settings/SoundSettings.kt")
        val fidelity = sound.indexOf("title = { Text(stringResource(R.string.fidelity_mode_title)) },")
        val item = sound.indexOf("title = { Text(stringResource(R.string.high_frequency_restoration_title)) },")
        assertTrue("the switch must exist", item >= 0)
        assertTrue("it follows Modo Fidelidad in «Calidad de salida»", fidelity in 0 until item)
        val block = sound.substring(item).substringBefore("Material3SettingsItem(")
        assertTrue(block.contains("Text(stringResource(R.string.high_frequency_restoration_desc))"))
        assertTrue("the switch says when «Modo Fidelidad» pauses it", block.contains("FidelityPausedNote(fidelityMode)"))
        assertTrue(block.contains("checked = highFrequencyRestoration,"))
        assertTrue(block.contains("onClick = { onHighFrequencyRestorationChange(!highFrequencyRestoration) },"))
    }

    @Test
    fun `one processor per player, first in the int16 chain and in the float route`() {
        assertTrue(
            service.contains(
                "HighFrequencyRestorationAudioProcessor(\n" +
                    "            fidelity = { fidelityModeHint },\n" +
                    "            switchOn = { highFrequencyRestorationHint },\n" +
                    "        )",
            ),
        )
        assertTrue(service.contains("createRenderersFactory(silenceProcessor, eqProcessor, normProcessor, limiterProcessor, djFilter, highFrequencyRestorer),"))
        assertTrue(service.contains("highFrequencyRestorer: iad1tya.echo.music.playback.audio.HighFrequencyRestorationAudioProcessor,"))
        // First: it measures the codec's cutoff on the decoder's own output, before any gain, EQ or limiter.
        assertTrue(
            service.contains(
                "DefaultAudioSink.DefaultAudioProcessorChain(\n" +
                    "                            highFrequencyRestorer, // row 1200",
            ),
        )
        assertTrue(
            service.contains(
                "com.google.common.collect.ImmutableList.of(\n" +
                    "                                    highFrequencyRestorer, // row 1200",
            ),
        )
        // The codec comes from the decoder's input format (the sink's PCM format carries no codec mime), tied to its
        // period; the float route's flush carries no period id, so its sink configure reports it (review 1, item 4).
        assertTrue(service.contains("override fun onAudioInputFormatChanged("))
        assertTrue(service.contains(") = highFrequencyRestorer.onSourceFormat(eventTime.mediaPeriodId?.periodUid, format.sampleMimeType)"))
        val configure = service.substringAfter("audioSinkConfig: androidx.media3.exoplayer.audio.AudioSink.AudioSinkConfig,\n                    ) {")
            .substringBefore("super.configure(delegateConfig)")
        assertTrue(configure.contains("highFrequencyRestorer.onSinkConfigured(audioSinkConfig.mediaPeriodId?.periodUid)"))
        // Round 2, item 1: the renderer's seek flush clears the generator's memory, before either route's pipeline flush.
        val flush = service.substringAfter("override fun flush() {").substringBefore("super.flush()")
        assertTrue(flush.contains("highFrequencyRestorer.onSeek()\n                        hiResDsp?.flush()"))
        // The audio thread reads the switch from a hint kept in step with the preference.
        assertTrue(service.contains("@Volatile internal var highFrequencyRestorationHint: Boolean = iad1tya.echo.music.constants.HighFrequencyRestorationDefault"))
        assertTrue(service.contains("highFrequencyRestorationHint = on"))
    }

    @Test
    fun `offload is vetoed while it is on, in the service and in the screen's reason`() {
        val gate = service.substringBefore("AudioOffloadGate.allowOffload(").takeLast(4000)
        assertTrue(gate.contains("(it[iad1tya.echo.music.constants.HighFrequencyRestorationKey] ?: iad1tya.echo.music.constants.HighFrequencyRestorationDefault) &&"))
        assertTrue(gate.contains("!(it[iad1tya.echo.music.constants.FidelityModeKey] ?: false)"))
        val inputs = service.substringAfter("AudioOffloadGate.allowOffload(").substringBefore("\n            )")
        assertTrue(inputs.contains("highFrequencyRestorationActive = highFrequency,"))
        val player = source("app/src/main/kotlin/com/music/echo/ui/screens/settings/PlayerSettings.kt")
        assertTrue(player.contains("highFrequencyRestorationActive = highFrequencyRestoration && !fidelityMode,"))
        assertTrue(player.contains("AudioOffloadGate.BlockReason.HIGH_FREQUENCY_RESTORATION ->"))
        assertTrue(player.contains("stringResource(R.string.audio_offload_disabled_by_high_frequency_restoration)"))
    }

    @Test
    fun `the strings exist, carry the caveat and are searchable`() {
        for (dir in listOf("values", "values-es")) {
            val strings = source("app/src/main/res/$dir/high_frequency_restoration_strings.xml")
            for (name in listOf(
                "high_frequency_restoration_title",
                "high_frequency_restoration_desc",
                "audio_offload_disabled_by_high_frequency_restoration",
            )) {
                assertTrue("$dir: $name", strings.contains("name=\"$name\""))
            }
            val desc = strings.substringAfter("name=\"high_frequency_restoration_desc\">").substringBefore("</string>")
            // Honest description: it ADDS content that was not in the file.
            assertTrue(dir, desc.contains("was not in the file") || desc.contains("no estaban en el archivo"))
            assertTrue(dir, desc.contains("FLAC"))
        }
        val latam = source("app/src/main/res/values-es-rUS/high_frequency_restoration_strings.xml")
        assertTrue(latam.contains("name=\"audio_offload_disabled_by_high_frequency_restoration\""))
        val search = source("app/src/main/kotlin/com/music/echo/ui/screens/settings/SearchableSettings.kt")
        assertTrue(search.contains("Triple(stringResource(R.string.high_frequency_restoration_title), \"Sonido y ecualización\", \"settings/sound\"),"))
        assertTrue(search.contains("Triple(stringResource(R.string.high_frequency_restoration_desc), \"Sonido y ecualización\", \"settings/sound\"),"))
    }
}
