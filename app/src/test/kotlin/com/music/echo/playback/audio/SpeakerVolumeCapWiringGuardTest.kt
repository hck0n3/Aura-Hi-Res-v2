package iad1tya.echo.music.playback.audio

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1229 — owner (2026-12-14): «Cuando esté solo el altavoz del celular, el volumen solo llegue al [80] % para proteger
 * el altavoz, pero que a los ojos del usuario lo muestre al máximo … solo del dispositivo sin nada conectado», «Siempre
 * activo, sin interruptor». Wiring, as a source guard: what makes the cut reach the speaker AFTER the AudioTrack buffer
 * (the sink's own volume, so it lands with the system volume step — review of row 1229), on every sink route and on both
 * crossfade players, offload vetoed while it cuts; what keeps it to where media really plays (the media route, not the
 * connected devices); and what keeps it always on and out of the system volume.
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
    private val engine by lazy { source("app/src/main/kotlin/com/music/echo/playback/CrossfadeEngine.kt") }
    private val cap by lazy { source("app/src/main/kotlin/com/music/echo/playback/audio/SpeakerVolumeCap.kt") }

    @Test
    fun `the cap rides on every sink's AudioTrack volume, not on the samples`() {
        // The sink is built per player inside the factory (crossfade's second player included); its call keeps the
        // arguments rows 1180/1200/1201 pin.
        assertTrue(service.contains("createRenderersFactory(silenceProcessor, eqProcessor, normProcessor, limiterProcessor, djFilter, highFrequencyRestorer),"))
        val sink = service.substringAfter("override fun buildAudioSink(").substringBefore("private fun buildInt16Conversion(")
        assertEquals(1, Regex("""SpeakerVolumeCap\.SinkVolume\(\)""").findAll(service).count())
        assertTrue(sink.contains("private val speakerCapVolume = iad1tya.echo.music.playback.audio.SpeakerVolumeCap.SinkVolume()"))
        // Every player.volume write arrives through the renderer; the cap multiplies in.
        assertTrue(sink.contains("override fun setVolume(volume: Float) {\n                        super.setVolume(speakerCapVolume.onRequested(volume))"))
        assertTrue(sink.contains("speakerCapVolume.onStart(speakerVolumeCapGain)?.let { super.setVolume(it) } // row 1229\n                        super.play()"))
        // Followed on the playback thread's own calls (no timer): every buffer, and the stream's last half second.
        assertTrue(sink.contains("speakerCapVolume.onTick(speakerVolumeCapGain, android.os.SystemClock.elapsedRealtime())"))
        val handle = sink.substringAfter("override fun handleBuffer(")
        assertTrue(handle.substringAfter("): Boolean {").trimStart().startsWith("followSpeakerCap() // row 1229"))
        assertTrue(sink.substringAfter("override fun playToEndOfStream() {").trimStart().startsWith("followSpeakerCap() // row 1229"))
        // Not a PCM stage any more: the chains are as before row 1229, and nothing writes player.volume for the cap.
        assertFalse(service.contains("SpeakerVolumeCapAudioProcessor"))
        assertTrue(service.contains("                            normProcessor,\n                            limiterProcessor\n                        )"))
        assertFalse(Regex("""\.volume = [^\n]*speakerVolumeCap""").containsMatchIn(service))
        assertFalse(engine.contains("speakerVolumeCap"))
        // The playback thread reads a volatile gain the controller writes.
        assertTrue(service.contains("@Volatile private var speakerVolumeCapGain: Float = 1f"))
        assertTrue(service.contains("SpeakerVolumeCapController(this, { routedOutputDeviceType() }) { gain ->\n            speakerVolumeCapGain = gain"))
    }

    @Test
    fun `always on, follows the volume and the output by events, released with the service`() {
        assertTrue(service.contains("speakerVolumeCap.start() // row 1229"))
        // Device added, device removed, and an output picked in the app's device sheet.
        assertEquals(3, Regex("""speakerVolumeCap\.onOutputChanged\(\) // row 1229""").findAll(service).count())
        assertTrue(service.substringAfter("fun setPreferredAudioDevice(deviceId: Int?) {").substringBefore("\n    }\n").contains("speakerVolumeCap.onOutputChanged() // row 1229"))
        assertTrue(service.contains("runCatching { speakerVolumeCap.release() } // row 1229"))
        // No switch and no Fidelidad gate anywhere in the cap (owner: «Siempre activo, sin interruptor»).
        for (text in listOf(controller, cap)) {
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
    fun `only where media really plays on the phone's own speaker, measured on the speaker's own curve`() {
        // Review of row 1229: the media route, not the connected devices — «Este teléfono» picked in the output switcher
        // with Bluetooth still connected is the speaker. The service's answer: the device picked in the app, else the
        // platform's media route (Android 13+).
        assertTrue(controller.contains("val onSpeaker = onPhoneSpeaker()"))
        assertTrue(controller.contains("runCatching { routedDeviceType() }.getOrNull()?.let { return SpeakerVolumeCap.isPhoneSpeaker(it) }"))
        val routed = service.substringAfter("private fun routedOutputDeviceType(): Int? = runCatching {").substringBefore("}.getOrNull()")
        assertTrue(routed.contains("preferred != null -> preferred.type"))
        assertTrue(routed.contains("Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> audioManager.getAudioDevicesForAttributes("))
        assertTrue(routed.contains(".setUsage(android.media.AudioAttributes.USAGE_MEDIA)"))
        // Unknown route (Android 12 and older): the connected outputs by the row 919 priority, minus HFP-only SCO.
        assertTrue(controller.contains("val candidates = outputs.filter { it.type != AudioDeviceInfo.TYPE_BLUETOOTH_SCO }"))
        assertTrue(controller.contains("return OutputClassifier.route(candidates) == OutputCategory.PHONE_SPEAKER"))
        assertFalse(controller.contains("OutputClassifier.detect("))
        // The output switcher moves media without a device callback: the playback configuration changes then (13+).
        assertTrue(controller.contains("override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {\n            recompute()"))
        assertTrue(controller.contains("audioManager?.registerAudioPlaybackCallback(playbackCallback, null)"))
        assertTrue(controller.contains("audioManager?.unregisterAudioPlaybackCallback(playbackCallback)"))
        assertTrue(controller.contains("val cutDb = if (onSpeaker) speakerCutDb() else 0.0"))
        assertTrue(controller.contains("am.getStreamVolumeDb(AudioManager.STREAM_MUSIC, index, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)"))
        assertTrue(controller.contains("val cap = SpeakerVolumeCap.capIndex(min, max)"))
        assertTrue(controller.contains("SpeakerVolumeCap.attenuationDb(index, cap, speakerDb(am, index), speakerDb(am, cap))"))
        // The system volume is never written: the bar keeps showing what the user chose.
        for (text in listOf(controller, cap)) {
            assertFalse(text.contains("setStreamVolume"))
            assertFalse(text.contains("adjustStreamVolume"))
            assertFalse(text.contains("player.volume ="))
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
