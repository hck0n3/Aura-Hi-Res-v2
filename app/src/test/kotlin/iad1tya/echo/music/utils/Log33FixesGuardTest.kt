package iad1tya.echo.music.utils

import iad1tya.echo.music.localmedia.isLocalArtistId
import iad1tya.echo.music.localmedia.localArtistId
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rows 2051-2055: the faults found in the owner's log of 2026-12-22 («verifica todas las fallas que aparecen en el registro»). */
class Log33FixesGuardTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `row 2051 - a search for an abandoned queue stops whole`() {
        val engine = main("playback/RadioContinuationEngine.kt")
        val stop = engine.substringAfter("fun stopIfStale() {").substringBefore("suspend fun appendSeed(")
        assertTrue(stop.contains("if (queueGeneration == seedGeneration) return"))
        assertTrue(stop.contains("throw CancellationException("))
        assertTrue("a source never swallows it", engine.contains("if (e is CancellationException) throw e"))
        for (source in listOf(
            "suspend fun trySources(): Boolean {",
            "suspend fun tryContinuationSearch(): Boolean = runCatching {",
            "suspend fun tryYouTubeAutoplay(level: Int): Boolean = runCatching {",
        )) {
            assertTrue(source, engine.substringAfter(source).trimStart().startsWith("stopIfStale()"))
        }
        val release = engine.substringAfter("seedJob.invokeOnCompletion {").substringBefore("\n    }\n}")
        assertTrue(
            "the new queue's own flags stay",
            release.indexOf("if (seedAdvanceGeneration == seedGeneration) {") in 0 until release.indexOf("resumeAfterSeed = false"),
        )
        assertEquals(2, main("playback/MusicService.kt").split("if (value) seedAdvanceGeneration = queueGeneration").size - 1)
        // A new list starts on the song he chose: what the old one had armed never skips it.
        val service = main("playback/MusicService.kt")
        val clear = "resumeAfterSeed = false\n\\s+advanceIntoRadioRequested = false"
        assertTrue(Regex("val myGeneration = queueGeneration\n[^\n]*\n\\s+$clear").containsMatchIn(service))
        assertTrue(Regex("initialStatus\\.position,\n\\s+\\)\n[^\n]*\n[^\n]*\n\\s+$clear").containsMatchIn(service))
        assertTrue(service.contains("get() = radioSeedInFlight && radioSeedInFlightGeneration == queueGeneration"))
        val append = engine.substringAfter("suspend fun appendSeed(").substringBefore("player.addMediaItems(liveIndex + 1, toAppend)")
        assertTrue("before the queue is touched", append.lastIndexOf("stopIfStale()") in 0 until append.indexOf("player.removeMediaItems("))
    }

    @Test
    fun `row 2052 - YouTube is never asked for the lyrics of an own file`() {
        val lyrics = main("lyrics/YouTubeLyricsProvider.kt")
        assertTrue(lyrics.indexOf("requireYouTubeSong(id)\n") in 0 until lyrics.indexOf("YouTube.next("))
        assertTrue(lyrics.contains("check(!id.isLocalMediaId() && !id.startsWith(\"http\", ignoreCase = true))"))
        val captions = main("lyrics/YouTubeSubtitleLyricsProvider.kt")
        assertTrue(captions.indexOf("requireYouTubeSong(id)") in 0 until captions.indexOf("YouTube.transcript(id)"))
    }

    @Test
    fun `row 2053 - a cancelled job is not a fault`() {
        val worker = main("echomusic/updater/UpdateCheckWorker.kt")
        assertTrue(worker.indexOf("} catch (e: CancellationException) {\n            throw e") in 0 until worker.indexOf("\"Update check failed\""))
        val report = main("utils/Utils.kt").substringAfter("fun reportException(throwable: Throwable) {")
        assertTrue(
            report.indexOf("if (throwable is CancellationException && throwable !is TimeoutCancellationException) return") in
                0 until report.indexOf("throwable.printStackTrace()"),
        )
    }

    @Test
    fun `row 2054 - an artist of the user's own files is not asked to YouTube`() {
        assertTrue(isLocalArtistId(localArtistId("Artista de prueba")))
        for (id in listOf("UC1234567890", "FEmusic_library_privately_owned_artist1", "LAabcdefgh", "MPLAUC123")) assertFalse(id, isLocalArtistId(id))
        val vm = main("viewmodels/ArtistViewModel.kt")
        assertEquals(1, vm.split("var attempt = if (ownFilesOnly) 3 else 0").size - 1)
        assertTrue(vm.contains("isLocalArtistId(effectiveArtistId)"))
    }

    @Test
    fun `row 2055 - no kept connection to the cloud daemon`() {
        assertTrue(main("cloud/CloudPlayback.kt").contains(".connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))"))
    }
}
