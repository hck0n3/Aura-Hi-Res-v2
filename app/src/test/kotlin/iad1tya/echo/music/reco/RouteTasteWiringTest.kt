package iad1tya.echo.music.reco

import iad1tya.echo.music.backup.LearnedBackup
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1677 — taste per kind of output is only worth anything if the service reads the kind on events (never polling, never
 * a device name), learns plays and early skips on it, and the queue and Home lean on it without filtering. Pinned in source.
 */
class RouteTasteWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the kind of output is read on device events and at playback start, and only the kind is logged`() {
        val service = main("playback/MusicService.kt")
        val callback = service.substringAfter("private val audioDeviceCallback = object : AudioDeviceCallback() {")
            .substringBefore("private val becomingNoisyReceiver")
        assertTrue(callback.contains("refreshListeningRoute(autoSession)"))
        assertTrue(callback.contains("refreshListeningRoute(isAndroidAutoControllerConnected())"))
        val playing = service.substringAfter("override fun onIsPlayingChanged(isPlaying: Boolean) {").substringBefore("} else {")
        assertTrue(playing.contains("refreshListeningRoute(autoConnected)"))

        val learning = main("playback/ListenLearning.kt")
        val refresh = learning.substringAfter("internal fun MusicService.refreshListeningRoute(")
        assertTrue(refresh.contains("RouteTaste.routeOf(iad1tya.echo.music.eq.audio.OutputClassifier.detect(this), androidAuto)"))
        assertTrue(refresh.contains("Timber.tag(TAG).i(\"TASTE route=%s\", route.key)"))
        assertFalse("never a device name", refresh.contains("productName") || refresh.contains("address"))
        val taste = main("reco/RouteTaste.kt")
        assertFalse(taste.contains("productName") || taste.contains("Timber"))
        // the route the song STARTED on, heard to its end or skipped early, by the same rules as the chains (history paused…)
        assertTrue(learning.contains("s.currentRoute = RouteTaste.current"))
        val learn = learning.substringAfter("internal fun MusicService.learnListening(").substringBefore("\n}\n")
        assertTrue(learn.indexOf("if (!step.allowed) return") < learn.indexOf("RouteTaste.record("))
        assertTrue(learn.contains("heardMs in 0L until SongChainMemory.MIN_HEARD_MS"))
        assertTrue(learn.contains("scope.launch(Dispatchers.IO) { runCatching { repeat(times) { RouteTaste.record("))
    }

    @Test
    fun `the infinite queue leans a few places, inside the pull's cap, and never drops a song for it`() {
        val service = main("playback/MusicService.kt")
        val ordered = service.substringAfter("internal suspend fun List<MediaItem>.orderedByTaste(").substringBefore("// Artist spacing and the exploration quota moved")
        assertTrue(ordered.contains("val routeBias = if (!strictNoRepeat || keepOrder) null else"))
        assertTrue(ordered.contains("val routeLift = if (offGenre || offFaith) 0.0 else routeLean.coerceAtLeast(0.0)"))
        assertTrue(ordered.contains("chainLift + routeLift).coerceAtMost((TailRerank.PULL_CAP - pull).coerceAtLeast(0.0))"))
        assertTrue(ordered.contains("+ focusTerm + routeDemotion -"))
        assertFalse("a nudge, never a filter", ordered.substringAfter("val filtered = this.filter {").substringBefore("val p = tasteProfile()").contains("route"))
        assertTrue(ordered.contains("\"TASTE route=%s nudged=%d of %d candidates\""))
    }

    @Test
    fun `Home leans its shelves the same way, a small share of the taste score`() {
        val home = main("viewmodels/HomeViewModel.kt")
        val refresh = home.substringAfter("private suspend fun refreshTasteProfile()").substringBefore("private fun List<Song>.rankedByTaste()")
        assertTrue(refresh.contains("routeBias = runCatching { iad1tya.echo.music.reco.RouteTaste.biasNow(context, genres) }.getOrNull()"))
        val ranked = home.substringAfter("private fun List<Song>.rankedByTaste()").substringBefore("Diversity re-rank")
        assertTrue(ranked.contains("routeTerm(it.artists.firstOrNull()?.name, it.title, it.song.albumName)"))
        val yt = home.substringAfter("private fun tasteScoreYt(").substringBefore("private fun List<com.music.innertube.models.YTItem>.rankedByTasteYt()")
        assertTrue(yt.contains("routeTerm(item.artists.firstOrNull()?.name, item.title, item.album?.name)"))
        assertTrue(home.contains("routeBias?.let { it.lean(artistName, title, album) * iad1tya.echo.music.reco.RouteTaste.HOME_WEIGHT } ?: 0.0"))
    }

    @Test
    fun `it rides in the backup, the guest keeps his own, and the history wipe forgets it`() {
        assertTrue("route_taste" in LearnedBackup.PREFS)
        assertTrue(main("reco/RouteTaste.kt").contains("iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS)"))
        val privacy = main("ui/screens/settings/PrivacySettings.kt")
        assertTrue(privacy.substringAfter("database.query {").substringBefore("}").contains("RouteTaste.clear(context)"))
    }
}
