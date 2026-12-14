package iad1tya.echo.music.playback.audio

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1229 — owner (2026-12-14): «Cuando esté solo el altavoz del celular, el volumen solo llegue al [80] % para proteger
 * el altavoz, pero que a los ojos del usuario lo muestre al máximo … solo del dispositivo sin nada conectado», «Siempre
 * activo, sin interruptor». Wiring, as a source guard: what makes the cut reach the speaker on every route (the int16
 * chain, the float takeover, both crossfade players, offload vetoed), what keeps it to the phone's own speaker, and what
 * keeps it always on and out of the system volume.
 */
class SpeakerVolumeCapWiringGuardTest {

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun source(path: String): String =
        File(repoRoot, path).also { assertTrue("$path moved: update this test", it.isFile) }.readText()

    private val service by lazy { source("app/src/main/kotlin/com/music/echo/playback/MusicService.kt") }
    private val controller by lazy { source("app/src/main/kotlin/com/music/echo/playback/audio/SpeakerVolumeCapController.kt") }
    private val processor by lazy { source("app/src/main/kotlin/com/music/echo/playback/audio/SpeakerVolumeCapAudioProcessor.kt") }

    @Test
    fun `one processor per player, LAST in the int16 chain and in the float route`() {
        // Built inside the factory's sink (one per player, crossfade's second player included), so the factory call that
        // rows 1180/1200/1201 pin keeps its arguments.
        assertTrue(service.contains("createRenderersFactory(silenceProcessor, eqProcessor, normProcessor, limiterProcessor, djFilter, highFrequencyRestorer),"))
        assertEquals(1, Regex("""SpeakerVolumeCapAudioProcessor \{ speakerVolumeCapGain \}""").findAll(service).count())
        val sink = service.substringAfter("override fun buildAudioSink(")
        assertTrue(sink.indexOf("SpeakerVolumeCapAudioProcessor { speakerVolumeCapGain }") in 0 until sink.indexOf("val delegateSink = DefaultAudioSink"))
        // Last: after the EQ and its -1 dBTP limiter, so the cut is exactly the measured dB.
        assertTrue(
            service.contains(
                "                            limiterProcessor,\n" +
                    "                            speakerVolumeCapProcessor, // row 1229: last, after every stage that sets the level\n" +
                    "                        )\n                    ).build()",
            ),
        )
        assertTrue(
            service.contains(
                "                                    eqProcessor,\n" +
                    "                                    speakerVolumeCapProcessor, // row 1229: last here too\n" +
                    "                                ),",
            ),
        )
        // The audio thread reads a volatile gain the controller writes.
        assertTrue(service.contains("@Volatile private var speakerVolumeCapGain: Float = 1f"))
        assertTrue(service.contains("SpeakerVolumeCapController(this) { gain -> speakerVolumeCapGain = gain }"))
    }

    @Test
    fun `always on, follows the volume and the output by events, released with the service`() {
        assertTrue(service.contains("speakerVolumeCap.start() // row 1229"))
        assertEquals(2, Regex("""speakerVolumeCap\.onOutputChanged\(\) // row 1229""").findAll(service).count())
        assertTrue(service.contains("runCatching { speakerVolumeCap.release() } // row 1229"))
        // No switch and no Fidelidad gate anywhere in the cap (owner: «Siempre activo, sin interruptor»).
        for (text in listOf(controller, processor, source("app/src/main/kotlin/com/music/echo/playback/audio/SpeakerVolumeCap.kt"))) {
            assertFalse(text.contains("FidelityMode."))
            assertFalse(text.contains("fidelityModeHint"))
            assertFalse(text.contains("PreferencesKey"))
            assertFalse(text.contains("dataStore"))
        }
        // Event-driven: the volume broadcast, registered once; nothing polls.
        assertTrue(controller.contains("IntentFilter(LowVolumeLoudness.VOLUME_CHANGED_ACTION)"))
        assertTrue(controller.contains("if (stream == AudioManager.STREAM_MUSIC) recompute()"))
        assertFalse(controller.contains("delay("))
        assertFalse(controller.contains("while ("))
    }

    @Test
    fun `only the phone's own speaker, measured on the speaker's own curve`() {
        // The same route test as the speaker bass protection and the psychoacoustic bass (row 919): anything connected wins.
        assertTrue(controller.contains("val onSpeaker = OutputClassifier.detect(context) == OutputCategory.PHONE_SPEAKER"))
        assertTrue(controller.contains("val cutDb = if (onSpeaker) speakerCutDb() else 0.0"))
        assertTrue(controller.contains("am.getStreamVolumeDb(AudioManager.STREAM_MUSIC, index, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)"))
        assertTrue(controller.contains("val cap = SpeakerVolumeCap.capIndex(min, max)"))
        assertTrue(controller.contains("SpeakerVolumeCap.attenuationDb(index, cap, speakerDb(am, index), speakerDb(am, cap))"))
        // The system volume is never written: the bar keeps showing what the user chose.
        for (text in listOf(controller, processor)) {
            assertFalse(text.contains("setStreamVolume"))
            assertFalse(text.contains("adjustStreamVolume"))
            assertFalse(text.contains("player.volume"))
        }
    }

    @Test
    fun `the log line carries a boolean and a number, once per change`() {
        assertTrue(controller.contains("\"SPEAKER_CAP speaker=\$onSpeaker cutDb=\${SpeakerVolumeCap.roundedDb(cutDb)}\""))
        assertTrue(controller.contains("if (line == lastLog) return"))
        assertTrue(controller.contains("Timber.tag(TAG).i(\"%s\", line)"))
        assertFalse(controller.contains("productName"))
        assertFalse(controller.contains("mediaId"))
    }

    @Test
    fun `offload is vetoed while the cap turns the level down, in the service and in the screen's reason`() {
        val gate = service.substringBefore("AudioOffloadGate.allowOffload(").takeLast(4000)
        assertTrue(gate.contains("iad1tya.echo.music.playback.audio.SpeakerVolumeCap.attenuating,"))
        val inputs = service.substringAfter("AudioOffloadGate.allowOffload(").substringBefore("\n            )")
        assertTrue(inputs.contains("speakerVolumeCapActive = speakerCap,"))
        assertTrue(controller.contains("SpeakerVolumeCap.publishAttenuating(gain < 1f)"))
        val player = source("app/src/main/kotlin/com/music/echo/ui/screens/settings/PlayerSettings.kt")
        assertTrue(player.contains("val speakerVolumeCapActive by iad1tya.echo.music.playback.audio.SpeakerVolumeCap.attenuating.collectAsState()"))
        assertTrue(player.contains("speakerVolumeCapActive = speakerVolumeCapActive,"))
        assertTrue(player.contains("AudioOffloadGate.BlockReason.SPEAKER_VOLUME_CAP ->"))
        assertTrue(player.contains("stringResource(R.string.audio_offload_disabled_by_speaker_volume_cap)"))
        for (dir in listOf("values", "values-es", "values-es-rUS")) {
            val strings = source("app/src/main/res/$dir/speaker_volume_cap_strings.xml")
            assertTrue(dir, strings.contains("name=\"audio_offload_disabled_by_speaker_volume_cap\""))
        }
    }

    @Test
    fun `the Fidelidad description no longer claims the speaker is untouched`() {
        for ((res, words) in listOf(
            "app/src/main/res/values/strings.xml" to "On the phone speaker at high volume the sound is still limited, to protect the speaker.",
            "app/src/main/res/values-es/strings.xml" to "En el altavoz del teléfono, con el volumen alto, el sonido se sigue limitando para protegerlo.",
        )) {
            val desc = source(res).substringAfter("<string name=\"fidelity_mode_desc\">").substringBefore("</string>")
            assertTrue(res, desc.contains(words))
        }
    }
}
