package iad1tya.echo.music.sound

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1691 (owner 2026-12-18, «Similitud por sonido»; «Sí, la combinación completa»): an on-device audio AI learns what
 * songs sound like while the phone charges, and the infinite queue favours songs that sound like what he likes. Pins the wiring.
 */
class SoundSimilarityWiringTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private fun text(path: String) = File(root, path).also { assertTrue("$path se movió", it.isFile) }.readText()
    private fun main(path: String) = text("app/src/main/kotlin/com/music/echo/$path")

    @Test
    fun `LiteRT from plain Maven, models stored uncompressed and shipped with their notices`() {
        val toml = text("gradle/libs.versions.toml")
        assertTrue(toml.contains("litert = { module = \"com.google.ai.edge.litert:litert\", version.ref = \"litert\" }"))
        assertFalse("never Play Services TFLite (FOSS flavour)", toml.contains("play-services-tflite"))
        val gradle = text("app/build.gradle.kts")
        assertTrue(gradle.contains("    implementation(libs.litert)\n"))
        assertFalse(gradle.contains("\"gmsImplementation\"(libs.litert)"))
        assertTrue(gradle.contains("noCompress += \"tflite\""))
        assertTrue(text("app/proguard-rules.pro").contains("-keep class org.tensorflow.lite.** { *; }"))
        for (asset in listOf("models/musicnn.tflite", "models/efficientat.tflite", "licenses/sound-models-NOTICES.txt")) {
            assertTrue(asset, File(root, "app/src/main/assets/$asset").isFile)
        }
        val notices = text("app/src/main/assets/licenses/sound-models-NOTICES.txt")
        assertTrue(notices.contains("Copyright (c) Music Technology Group, Universitat Pompeu Fabra 2019"))
        assertTrue(notices.contains("Copyright (c) 2022 Florian Schmid"))
        val third = text("THIRD-PARTY-NOTICES.md")
        assertTrue(third.contains("registry row 1691"))
        assertTrue(third.contains("com.google.ai.edge.litert:litert:2.5.0"))
        val models = main("sound/SoundModels.kt")
        assertTrue(models.contains("const val MUSICNN_ASSET = \"models/musicnn.tflite\""))
        assertTrue(models.contains("const val EFFICIENTAT_ASSET = \"models/efficientat.tflite\""))
        assertTrue(models.contains("const val THREADS = 2"))
        assertTrue(models.contains("eat.resizeInput(0, intArrayOf(1, SoundFrontend.EfficientAt.N_MELS, EAT_FRAMES, 1))"))
    }

    @Test
    fun `the worker runs only while charging, on the background network rule, bounded, and never with history paused`() {
        val w = main("sound/SoundAnalysisWorker.kt")
        val schedule = w.substringAfter("fun schedule(context: Context) {").substringBefore("\n        }")
        assertTrue(schedule.contains(".setRequiresCharging(true)"))
        assertTrue(schedule.contains("iad1tya.echo.music.utils.BackgroundNetwork.periodic()"))
        assertTrue(schedule.contains(".setRequiredNetworkType(network.networkType)"))
        assertTrue(schedule.contains("enqueueUniquePeriodicWork(WORK_NAME, network.policy, request)"))
        assertTrue(w.contains("if (prefs[PauseListenHistoryKey] == true) return"))
        assertTrue(w.contains("if (pm?.isPowerSaveMode == true) return false"))
        assertTrue(w.contains(">= PowerManager.THERMAL_STATUS_SEVERE"))
        assertTrue(w.contains("return tier != DeviceTier.LOW && tier != DeviceTier.ULTRA"))
        assertTrue(w.contains("if (isStopped || !allowed(highPerformance)) {"))
        assertTrue(w.contains("const val MAX_SONGS_PER_RUN = 40"))
        assertTrue(w.contains("models.close()"))
        assertFalse("no switch (owner)", w.contains("Enabled"))
        assertTrue(main("App.kt").contains("iad1tya.echo.music.sound.SoundAnalysisWorker.schedule(this)"))
        assertTrue(main("utils/BackgroundNetwork.kt").contains("iad1tya.echo.music.sound.SoundAnalysisWorker.schedule(app)"))
    }

    @Test
    fun `clips reuse Aura's stream resolution and caches, are cut to the first seconds and always deleted`() {
        val c = main("sound/SoundClipSource.kt")
        assertTrue(c.contains("YTPlayerUtils.playerResponseForPlayback("))
        assertTrue(c.contains("preferSmallestAudio = true"))
        assertTrue(c.contains("RingtoneHelper.fullyCachedLength(downloadCache, id)"))
        assertTrue(c.contains("RingtoneHelper.userAgentForStreamUrl(it)"))
        assertTrue(c.contains("url(\"\${stream.streamUrl}&range=0-\${want - 1}\")"))
        assertTrue(c.contains("CacheDataSource(cache, null, 0)"))
        assertTrue(c.substringAfter("suspend fun clip(").substringBefore("\n    }").contains("} finally {\n            temp.delete()"))
        assertFalse("no URL or title in the log", c.contains("Timber"))
        assertFalse(main("sound/SoundAnalysisWorker.kt").contains("title"))
    }

    @Test
    fun `the player feeds the taste log, and clearing the history clears it`() {
        val l = main("playback/ListenLearning.kt")
        val allowed = l.indexOf("if (!step.allowed) return")
        val record = l.indexOf("SoundStore.recordTaste(this@learnListening, ended.id, heardToEnd)")
        assertTrue("after the history / cast / guest gate", allowed in 0 until record)
        assertTrue(l.contains("if (step.endedNaturally || early) {\n        val heardToEnd = step.endedNaturally"))
        assertTrue(main("ui/screens/settings/PrivacySettings.kt").contains("iad1tya.echo.music.sound.SoundStore.clearTaste(context)"))
        val s = main("sound/SoundStore.kt")
        assertTrue(s.contains("iad1tya.echo.music.utils.GuestProfile.dir(context.applicationContext.filesDir)"))
    }

    @Test
    fun `the queue lift takes only what is left of the cap, on the infinite queue's own batches, never for held-back songs`() {
        val ms = main("playback/MusicService.kt")
        assertTrue(ms.contains("val soundSnap = if (!strictNoRepeat || keepOrder) null else runCatching {\n            withContext(Dispatchers.IO) { iad1tya.echo.music.sound.SoundStore.snapshot(this@MusicService) }"))
        val lift = ms.substringAfter("val soundLift = ").substringBefore("if (soundLift > 0.0) soundLifted++")
        assertTrue(lift.contains("soundTaste == null || m == null || offGenre || offFaith || soft > 0.0) 0.0"))
        assertTrue(lift.contains(".coerceAtMost(((TailRerank.PULL_CAP - pull).coerceAtLeast(0.0) - lift - hourLift - momentLift).coerceAtLeast(0.0))"))
        assertTrue(ms.indexOf("val momentLift = ") < ms.indexOf("val soundLift = "))
        assertTrue(ms.contains("QueueOutcomes.OUTCOME_RANKS * tune.outcome - momentLift -\n                soundLift\n"))
        assertTrue(ms.contains("sound = soundLift > 0.0, // Row 1691"))
        assertTrue(ms.contains("SoundStore.addPending(iad1tya.echo.music.sound.SoundStore.pendingFile(this@MusicService), unanalysed)"))
        assertTrue(ms.contains("\"QUEUE sound lift=%d of %d candidates analysed=%d\""))
        assertEquals(3.0, SoundVectors.QUEUE_RANKS, 0.0)
        val queue = main("ui/newui/AuraQueue.kt")
        assertTrue(queue.contains("QueueReason.Kind.SOUND -> stringResource(R.string.queue_reason_sound)"))
        assertTrue(text("app/src/main/res/values-es/echo_strings.xml").contains("<string name=\"queue_reason_sound\">Suena parecida a lo que te gusta</string>"))
        assertTrue(text("app/src/main/res/values/echo_strings.xml").contains("<string name=\"queue_reason_sound\">"))
    }

    @Test
    fun `the privacy policy says it runs on the phone, while charging, with short clips from the same source`() {
        for (path in listOf("PRIVACIDAD.md", "app/src/main/assets/legal/PRIVACIDAD.md")) {
            assertTrue(path, text(path).contains("se hace en el propio teléfono, solo mientras se carga, descargando fragmentos cortos"))
        }
    }
}
