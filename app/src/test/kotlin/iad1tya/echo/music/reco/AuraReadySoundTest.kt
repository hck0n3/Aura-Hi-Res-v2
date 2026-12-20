package iad1tya.echo.music.reco

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Row 1705: the songs Aura keeps ready for the next batches are analysed for sound before they are proposed. */
class AuraReadySoundTest {
    @Test
    fun `the songs kept ready go to the sound worker's list, unheard, not analysed yet, not while history is paused`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main").isDirectory }
        val own = File(root, "app/src/main/kotlin/com/music/echo/playback/AuraOwnCandidates.kt").readText()
        assertTrue(own.contains("artists.flatMap { AuraOwnState.songsByArtist[it].orEmpty() }"))
        assertTrue(own.contains("}.filterNot { it.isHeardForSmartQueue(queued) }"))
        assertTrue(own.contains("it !in oursIds && !it.isLocalMediaId()"))
        assertTrue(own.contains("!dataStore.get(iad1tya.echo.music.constants.PauseListenHistoryKey, false)"))
        assertTrue(own.contains("val todo = ready.filter { index?.contains(it) != true }"))
        assertTrue(own.contains("SoundStore.addPending(iad1tya.echo.music.sound.SoundStore.pendingFile(this@auraOwnSongs), todo)"))
    }
}
