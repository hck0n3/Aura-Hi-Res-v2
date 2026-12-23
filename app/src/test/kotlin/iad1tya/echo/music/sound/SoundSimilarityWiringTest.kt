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
        assertTrue(ms.contains("QueueOutcomes.OUTCOME_RANKS * tune.outcome - momentLift -\n                soundLift - mapLift\n"))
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
    fun `fresh review - failed songs wait, local songs never enter, metered data is capped, history pause is re-read per song`() {
        val w = main("sound/SoundAnalysisWorker.kt")
        val allowed = w.substringAfter("private suspend fun allowed(highPerformance: Boolean): Boolean {").substringBefore("\n    }")
        assertTrue(allowed.contains("applicationContext.dataStore.data.first()[PauseListenHistoryKey] == true) return false"))
        assertTrue(w.contains("val recent = SoundStore.readTaste(tasteFile).takeLast(SoundVectors.TASTE_EVENTS)"))
        assertTrue(w.contains("tasteNewestFirst = recent.asReversed().filter { it.heard }.map { it.id },"))
        assertTrue(w.contains("val isLocal: (String) -> Boolean = { it.isLocalMediaId() }"))
        assertTrue(w.contains(".getOrDefault(emptyList()).filterNot(isLocal)"))
        assertTrue(w.contains("val blocked = SoundPlan.blocked(failures, now)"))
        // Third fresh review: the soft attempts are added first, then the failures of this run.
        assertTrue(w.contains("SoundPlan.withFailures(\n                            SoundPlan.withSoftAttempts(SoundPlan.withoutFailures(kept, analysedIds), softNow, end),\n                            failedNow,"))
        // Second fresh review: a model that throws keeps the song waiting too.
        // Third fresh review: offline or stopped counts nothing; a broken connection or a throwing model is a soft attempt.
        assertTrue(w.contains("isStopped || !isOnline -> transient++"))
        assertTrue(w.contains("resolveFailure || outcome.kind == SoundClipSource.Kind.TRANSIENT || modelThrew -> {\n                        softNow += id"))
        assertTrue(w.contains("SoundPlan.fits(meteredUsed, want)"))
        assertTrue(w.contains("SoundStore.addMetered(budgetFile, day, outcome.bytes)"))
        assertTrue("the analysis fails one song only", w.contains("try {\n                        SoundAnalyzer.analyse(models, id, clip, System.currentTimeMillis())"))
        assertTrue(w.contains("if (!SoundVectors.finite(m) || !SoundVectors.finite(e)) return null"))
        assertTrue(w.contains("SoundStore.writeEntriesIf(storeFile, merged, gen)"))
        assertTrue(main("sound/SoundModels.kt").contains("runCatching { a?.close() }\n                runCatching { b?.close() }"))

        val c = main("sound/SoundClipSource.kt")
        assertTrue(c.contains("withContext(YTPlayerUtils.BackgroundResolve()) {\n            YTPlayerUtils.playerResponseForPlayback("))
        assertTrue(c.contains("if (metered && !meteredFits(want)) return Outcome(Kind.OVER_BUDGET, metered = true)"))
        assertTrue(c.contains("if (++loops > DECODE_MAX_LOOPS || SystemClock.elapsedRealtime() > deadline) break"))
        assertTrue(c.contains("const val DECODE_DEADLINE_MS = 20_000L"))

        val store = main("sound/SoundStore.kt")
        assertTrue(store.contains("fun clearTaste(context: Context) = clear(tasteFile(context), entriesFile(context), pendingFile(context), failedFile(context))"))
        assertTrue(store.contains("fun budgetFile(context: Context) = File(context.applicationContext.noBackupFilesDir, BUDGET_FILE)"))

        assertTrue(main("playback/ListenLearning.kt").contains("if (!ended.id.isLocalMediaId()) {\n            scope.launch(Dispatchers.IO) { runCatching { repeat(times) { SoundStore.recordTaste("))
        assertTrue(main("playback/MusicService.kt").contains("mi.mediaId.takeIf { it.isNotEmpty() && !it.isLocalMediaId() && soundSnap?.index?.contains(it) != true }"))
    }

    @Test
    fun `second fresh review - never while music plays, and a failed resolve keeps the song waiting`() {
        val w = main("sound/SoundAnalysisWorker.kt")
        val allowed = w.substringAfter("private suspend fun allowed(highPerformance: Boolean): Boolean {").substringBefore("\n    }")
        assertTrue(allowed.contains("if (audio?.isMusicActive == true) return false"))
        assertTrue("checked before every song", w.contains("if (isStopped || !allowed(highPerformance)) {"))
        // Third fresh review: the verdict needs the PREVIOUS song downloaded and analysed; every failed resolve online feeds the streak.
        assertTrue(w.contains("val songVerdict = resolveFailure && SoundPlan.songUnavailable(outcome.contentLevel, previousOk)"))
        assertTrue(w.contains("previousOk = entry != null && outcome.clip?.fromCache == false"))
        assertTrue(w.contains("noResult = resolveFailure || outcome.kind == SoundClipSource.Kind.TRANSIENT || modelThrew,"))
        assertTrue(w.contains("val end = System.currentTimeMillis()\n                    val kept = SoundPlan.pruned(failures, end, live)"))
        assertTrue(w.contains("val live = recent.mapTo(HashSet()) { it.id } + pending"))
        val keep = w.substringAfter("resolveFailure || outcome.kind == SoundClipSource.Kind.TRANSIENT || modelThrew -> {").substringBefore("\n                    }")
        assertTrue(keep.contains("softNow += id"))
        assertFalse("never marked failed directly", keep.contains("failedNow"))
        assertTrue(w.contains("if (streak.stop) {\n                    stopped = true\n                    break"))
        assertTrue(w.contains("SoundPlan.withSoftAttempts(SoundPlan.withoutFailures(kept, analysedIds), softNow, end)"))
        assertTrue(w.contains("softTried = softTried,"))
        assertFalse("a throwing clip source is not the song's fault", w.contains("SoundClipSource.Outcome(SoundClipSource.Kind.FAILED)"))
        assertTrue(w.contains("\"SOUND bg run analysed=%d"))
        val c = main("sound/SoundClipSource.kt")
        assertTrue(c.contains("val stream = result.getOrNull() ?: return Outcome(\n            Kind.RESOLVE_FAILED,"))
        assertTrue(c.contains("(result.exceptionOrNull() as? YTPlayerUtils.StreamResolutionException)?.contentLevel == true"))
        assertTrue(c.contains("if (!response.isSuccessful) return Outcome(Kind.RESOLVE_FAILED, metered = metered)"))
        assertFalse("a stalled socket is not the song's fault", c.contains("SocketTimeoutException"))
        assertTrue(main("utils/YTPlayerUtils.kt").contains("any music plays (`AudioManager.isMusicActive`, second fresh review)"))
    }

    @Test
    fun `fresh review - a background resolve changes nothing the player learnt`() {
        val y = main("utils/YTPlayerUtils.kt")
        assertTrue(y.contains("class BackgroundResolve : kotlin.coroutines.AbstractCoroutineContextElement(Key) {"))
        val impl = y.substringAfter("private suspend fun playerResponseForPlaybackImpl(").substringBefore("\n    private suspend fun newPipeAudioRescue(")
        val stop = impl.indexOf("if (isBackgroundResolve()) return firstAttempt")
        assertTrue("before any identity, rotation, anonymous retry or web player", stop in 0 until impl.indexOf("identityRejections.recordSuccess()"))
        assertTrue(stop < impl.indexOf("BotDetectionMitigator.rotateGuestSession()"))
        assertTrue(stop < impl.indexOf("finishWithEmbeddedFallback(videoId, firstAttempt, firstAgeGated)"))
        assertTrue(y.contains("if (!isBackgroundResolve()) identityRejections.recordSuccess() // row 1691"))
        val resolve = y.substringAfter("private suspend fun resolvePlaybackData(")
        assertTrue(resolve.contains("val backgroundResolve = isBackgroundResolve() // row 1691"))
        assertTrue(resolve.contains("if (preferVideo) return\n            if (backgroundResolve) return"))
        assertTrue(resolve.contains("if (!backgroundResolve) ClientRefusals.noteWebTokensRejected(videoId)"))
        assertTrue(resolve.contains("if (backgroundResolve) Unit // row 1691: a background resolve learns nothing app-wide\n                        else if (nAlreadyDecoded) NewPipeRefusals.refusedInPlace(videoId)"))
        assertTrue(resolve.contains("if (status == \"UNPLAYABLE\" && YouTube.cookie != null && !backgroundResolve) {"))
        // Every other caller resolves as before: only the sound analysis asks for it and, row 2210, the check of a blocked song ahead
        // in the queue (while music plays, as the preload's own resolves do; at most a few, and only for songs YouTube calls blocked).
        val users = root.resolve("app/src/main/kotlin").walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }
            .filter { it.readText().contains("YTPlayerUtils.BackgroundResolve()") }.map { it.name }.toList().sorted()
        assertEquals(listOf("DeadSongsAhead.kt", "SoundClipSource.kt"), users)
    }

    @Test
    fun `the privacy policy says it runs on the phone, while charging, with short clips from the same source`() {
        for (path in listOf("PRIVACIDAD.md", "app/src/main/assets/legal/PRIVACIDAD.md")) {
            assertTrue(path, text(path).contains("se hace en el propio teléfono, solo mientras se carga, descargando fragmentos cortos"))
        }
    }
}
