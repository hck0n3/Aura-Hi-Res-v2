package iad1tya.echo.music.playback.waveseek

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1201 («Barra de progreso con la forma de onda (de Levyra)») — wiring, as a source guard: the setting is a
 * fifth bar style (manual, default unchanged), the sink tap is a no-op unless it is selected, it sits after every guard of
 * the sink's handleBuffer (rows 114, 336, 902) without copying, the main thread keeps each song's envelope once, and
 * nothing of it runs on a timer (rule 7).
 */
class WaveSeekWiringGuardTest {

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun source(path: String): String =
        File(repoRoot, path).also { assertTrue("$path moved: update this test", it.isFile) }.readText()

    private val main = "app/src/main/kotlin/com/music/echo"
    private val service by lazy { source("$main/playback/MusicService.kt") }
    private val waveseek = "$main/playback/waveseek"

    @Test
    fun `a fifth bar style, chosen by hand, and the default is still the classic bar`() {
        val keys = source("$main/constants/PreferenceKeys.kt")
        val enum = keys.substringAfter("enum class SliderStyle {").substringBefore("}")
        // Stored by name: the old values keep their names and order, the new one is appended.
        assertTrue(Regex("""DEFAULT,\s+WAVY,\s+SLIM,[\s\S]*WAVEFORM,""").containsMatchIn(enum))
        val slider = source("$main/ui/component/PlayerSlider.kt")
        assertTrue(slider.contains("val sliderStyle by rememberEnumPreference(SliderStyleKey, SliderStyle.DEFAULT)"))
        val branch = slider.substringAfter("SliderStyle.WAVEFORM -> {").substringBefore("\n        }\n")
        // Same seek contract as every other style: the caller owns the seek, a disabled bar does nothing.
        assertTrue(branch.contains("onValueChange = { if (enabled) onValueChange(it) }"))
        assertTrue(branch.contains("onValueChangeFinished = { if (enabled) onValueChangeFinished() }"))
        assertTrue(branch.contains("enabled = enabled"))
        assertTrue(branch.contains("WaveformSliderTrack(sliderState = sliderState, colors = colors, enabled = enabled, levels = levels)"))
        val settings = source("$main/ui/screens/settings/AppearanceSettings.kt")
        assertTrue(settings.contains("onSliderStyleChange(SliderStyle.WAVEFORM)"))
        assertTrue(settings.contains("SliderStyle.WAVEFORM -> stringResource(R.string.slider_style_waveform)"))
        // Nothing that existed disappears from the picker (UI_INVENTORY: «ocultar también es perder»).
        for (old in listOf("onSliderStyleChange(SliderStyle.DEFAULT)", "onSliderStyleChange(SliderStyle.SLIM)", "onSquigglySliderChange(true)")) {
            assertTrue(old, settings.contains(old))
        }
        assertEquals(2, Regex("""onSliderStyleChange\(SliderStyle\.WAVY\)""").findAll(settings).count())
        val index = source("$main/ui/screens/settings/SearchableSettings.kt")
        assertTrue(index.contains("Triple(stringResource(R.string.slider_style_waveform), \"Apariencia\", \"settings/appearance\")"))
    }

    @Test
    fun `the label exists in every language, the same in both Spanish folders`() {
        val res = File(repoRoot, "app/src/main/res")
        val dirs = res.listFiles { f -> f.isDirectory && f.name.startsWith("values") }!!
            .filter { it.name !in setOf("values-night", "values-night-v31", "values-v31") }
        assertTrue(dirs.size >= 50)
        val texts = dirs.associate { dir ->
            val xml = File(dir, "waveform_seekbar_strings.xml")
            assertTrue("${dir.name} has no waveform label", xml.isFile)
            dir.name to xml.readText().substringAfter("<string name=\"slider_style_waveform\">").substringBefore("</string>")
        }
        assertEquals("Forma de onda", texts["values-es"])
        assertEquals(texts["values-es"], texts["values-es-rUS"])
        assertEquals("Waveform", texts["values"])
    }

    @Test
    fun `the sink tap is a no-op unless the waveform style is selected, and copies nothing`() {
        assertTrue(service.contains("it[iad1tya.echo.music.constants.SliderStyleKey] == iad1tya.echo.music.constants.SliderStyle.WAVEFORM.name"))
        assertTrue(service.contains(".collect(scope) { iad1tya.echo.music.playback.waveseek.WaveSeekTap.enabled = it }"))
        val tap = source("$waveseek/WaveSeekTap.kt")
        val record = tap.substringAfter("fun record(").substringBefore("\n    }\n")
        assertTrue("first line of record is the gate", record.substringAfter("{\n").trimStart().startsWith("if (!enabled) return"))
        assertTrue(tap.contains("@Volatile @JvmStatic var enabled: Boolean = false"))
        val handle = service.substringAfter("override fun handleBuffer(").substringBefore("val dsp = hiResDsp")
        val gate = handle.indexOf("if (iad1tya.echo.music.playback.waveseek.WaveSeekTap.enabled) {")
        val call = handle.indexOf("waveTap.record(buffer, presentationTimeUs, tapEncoding, tapSampleRate, tapChannels)")
        assertTrue(gate in 0 until call)
        // After every guard that may return false (A3 revert, the int16 drain, row 902's report drain) and after the
        // silence tap: a buffer the sink re-offers keeps its timestamp, and the tap reads only its first offer.
        for (guard in listOf("if (revertPending", "if (chainDrainPending) {", "if (streamReportAwaitsDrain) {", "tapMeasuredEnd = end")) {
            val at = handle.indexOf(guard)
            assertTrue(guard, at in 0 until gate)
        }
        // Row 114: no copy of the buffer on the audio thread; reads are absolute (position, limit and order untouched).
        val bins = source("$waveseek/WaveSeekBins.kt")
        val accumulate = bins.substringAfter("fun accumulate(").substringBefore("private fun record(")
        for (banned in listOf("duplicate()", ".order(", "ByteArray(", "FloatArray(", "listOf(", "Array(")) {
            assertFalse(banned, accumulate.contains(banned) || record.contains(banned))
        }
        val moves = Regex("""\.(position|limit)\([^)]""")
        assertFalse("reads position/limit, never sets them", moves.containsMatchIn(accumulate) || moves.containsMatchIn(record))
        // Each sink has its own tap (a crossfade has two players), reset with the sink.
        assertTrue(service.contains("private val waveTap = iad1tya.echo.music.playback.waveseek.WaveSeekRuntime.tapFor(silenceProcessor)"))
        val flush = service.substringAfter("override fun flush() {").substringBefore("super.flush()")
        assertTrue(flush.contains("waveTap.onFlush()"))
        val reset = service.substringAfter("override fun reset() {").substringBefore("super.reset()")
        assertTrue(reset.contains("waveTap.onFlush()"))
        val offset = service.substringAfter("override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {").substringBefore("}")
        assertTrue(offset.contains("waveTap.onStreamOffset(outputStreamOffsetUs)"))
        assertTrue("the delegate still gets the offset", offset.contains("super.setOutputStreamOffsetUs(outputStreamOffsetUs)"))
        // Row 1180's pins on the same lines stay as they were.
        assertTrue(service.contains("createRenderersFactory(silenceProcessor, eqProcessor, normProcessor, limiterProcessor, djFilter, highFrequencyRestorer),"))
        assertTrue(service.contains("playerDjFilters[player] = djFilter\n        iad1tya.echo.music.playback.waveseek.WaveSeekRuntime.bindPlayer(player, silenceProcessor)"))
    }

    @Test
    fun `each song's envelope is computed and kept once, when the song ends or a crossfade retires it`() {
        assertTrue(service.contains("iad1tya.echo.music.playback.waveseek.WaveSeekRuntime.onMediaItemTransition(this, player, previousMediaId, reason)"))
        val engine = source("$main/playback/CrossfadeEngine.kt")
        val cleanup = engine.substringAfter("internal fun MusicService.cleanupCrossfade() {")
        val retire = cleanup.indexOf("iad1tya.echo.music.playback.waveseek.WaveSeekRuntime.onPlayerRetiring(this, fp)")
        assertTrue("before the outgoing player is stopped and released", retire in 0 until cleanup.indexOf("fadingPlayer?.stop()"))
        // After the tail measurement is stored, so a first play already counts its silent tail as known.
        assertTrue(cleanup.indexOf("storeTailHint(fp.currentMediaItem?.mediaId") in 0 until retire)
        val runtime = source("$waveseek/WaveSeekRuntime.kt")
        assertTrue(runtime.contains("if (WaveSeekStore.contains(app, mediaId, durationMs)) return@launch"))
        // Review 1: songs are told apart by the playback thread's stream numbers, never by when the main thread hears of
        // a change. A change the user made keeps nothing; a natural end keeps the stream right before the new song's.
        val transition = runtime.substringAfter("fun onMediaItemTransition(").substringBefore("\n    }\n")
        assertTrue(transition.contains("if (!natural) return"))
        assertTrue(transition.contains("WaveSeekRules.finishedOnNaturalEnd(previous.stream, current.stream, current.lastPositionUs)"))
        assertFalse("no main-thread item marks", runtime.contains("markItemChange"))
        assertTrue(runtime.contains("WaveSeekRules.retiringCapture("))
        assertTrue("a capture handed to another stream during the copy is refused", runtime.contains("if (bins.generation != generation || bins.stream != stream) return"))
        // Row 1201 still draws the known tail flat; row 1260 (review 2) only on the duration it was learnt on.
        assertTrue(runtime.contains("service.tailSilenceHintMs[mediaId] ?: 0L"))
        assertTrue(runtime.contains("TailSilenceHintStore.durationMatches(service.tailSilenceHintDurationMs[mediaId], durationMs)"))
        val tap = source("$waveseek/WaveSeekTap.kt")
        assertFalse(tap.contains("markItemChange"))
        val offset = tap.substringAfter("fun onStreamOffset(offsetUs: Long) {").substringBefore("\n    }\n")
        assertTrue("every announced stream opens a capture, even at the same offset", offset.contains("startNewCapture()"))
        assertFalse(offset.contains("if ("))
        val store = source("$waveseek/WaveSeekStore.kt")
        assertTrue(store.substringAfter("fun save(").contains("if (prefs.contains(key)) return false"))
        val decoder = source("$waveseek/WaveSeekDecoder.kt")
        assertTrue(decoder.contains("synchronized(attempted) { if (!attempted.add(key)) return }"))
        assertTrue("cache only, never the network", decoder.contains("CacheDataSource(cache, /* upstream = */ null, /* flags = */ 0)"))
        assertTrue(decoder.contains("Process.setThreadPriority(Process.THREAD_PRIORITY_LOWEST)"))
        assertTrue(decoder.contains("if (WaveSeekStore.contains(context, mediaId, durationMs)) return"))
        // Review 1: the listen cache keys YouTube streams as yt-stream-<id>-<itag>, as fullyCachedListenUri looks them up.
        assertTrue(decoder.contains("StreamCacheKeys.keysOf(playerCacheKeys, mediaId)"))
        // Review 1: the decode and the stored envelope use the song's own duration, never the bar's possibly stale range.
        val track = source("$main/ui/component/WaveformSeekTrack.kt")
        assertTrue(track.contains("it.currentMediaItem?.mediaId == mediaId"))
        assertTrue(track.contains("WaveSeekDecoder.request(context, mediaId, durationMs, service.downloadCache, service.playerCache)"))
        assertFalse(track.contains("valueRange.endInclusive"))
    }

    @Test
    fun `nothing of the waveform runs on a timer or per frame`() {
        val files = listOf(
            "$waveseek/WaveSeekBins.kt", "$waveseek/WaveSeekTap.kt", "$waveseek/WaveSeekRuntime.kt", "$waveseek/WaveSeekRules.kt",
            "$waveseek/WaveSeekStore.kt", "$waveseek/WaveSeekEnvelope.kt", "$waveseek/WaveSeekDecoder.kt",
            "$main/ui/component/WaveformSeekTrack.kt",
        )
        for (path in files) {
            val text = source(path)
            for (banned in listOf("delay(", "while (isActive)", "withFrameNanos", "withFrameMillis", "rememberInfiniteTransition", "LaunchedEffect", "Animatable(", "Handler(", "postDelayed")) {
                assertFalse("$path: $banned", text.contains(banned))
            }
        }
        // The rail reads the position in the draw phase only.
        val track = source("$main/ui/component/WaveformSeekTrack.kt")
        assertTrue(track.substringAfter("onDrawBehind {").contains("sliderState.value"))
        assertFalse(track.substringBefore("onDrawBehind {").substringAfter("internal fun WaveformSliderTrack(").contains("sliderState.value"))
    }
}
