package iad1tya.echo.music.ui.newui

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.BroadcastFrameClock
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2340 (owner 2026-12-29): «a veces cuando muevo el mini reproductor para cambiar las canciones se mueve traboso». */
class AuraMiniSwipeTest {
    private val frameNanos = 16_666_667L

    @Test
    fun `the song changes once, when the mini is back in the middle, in about a quarter of a second`() = runBlocking {
        val clock = BroadcastFrameClock()
        val offset = Animatable(-600f)
        val offsetsAtChange = mutableListOf<Float>()
        val job = launch(clock, start = CoroutineStart.UNDISPATCHED) {
            returnMiniThenChangeSong(offset) { offsetsAtChange += offset.value }
        }
        var frames = 0
        var last = offset.value
        while (job.isActive && frames < 100) {
            clock.sendFrame(frames * frameNanos)
            yield()
            assertTrue("it never goes back out", offset.value >= last)
            last = offset.value
            frames++
        }
        assertEquals(listOf(0f), offsetsAtChange)
        assertTrue("$frames frames", frames in 6..18)
    }

    @Test
    fun `a new drag takes the mini over and the song of the first swipe still changes, once`() = runBlocking {
        val clock = BroadcastFrameClock()
        val offset = Animatable(-600f)
        var changes = 0
        withContext(clock) {
            val job = launch(start = CoroutineStart.UNDISPATCHED) { returnMiniThenChangeSong(offset) { changes++ } }
            clock.sendFrame(0L)
            yield()
            assertEquals(0, changes)
            offset.snapTo(offset.value - 20f)
            job.join()
        }
        assertEquals(1, changes)
        assertEquals(-620f, offset.value, 0.01f)
    }

    @Test
    fun `without frames the song does not wait for the mini, and leaving the screen does not lose it`() = runBlocking {
        val noFrames = BroadcastFrameClock()
        var changes = 0
        val stopped = launch(noFrames, start = CoroutineStart.UNDISPATCHED) {
            returnMiniThenChangeSong(Animatable(-600f)) { changes++ }
        }
        delay(AURA_MINI_SWIPE_MAX_WAIT_MS + 200L)
        assertEquals(1, changes)
        stopped.cancelAndJoin()
        assertEquals(1, changes)

        val left = launch(noFrames, start = CoroutineStart.UNDISPATCHED) {
            returnMiniThenChangeSong(Animatable(-600f)) { changes++ }
        }
        left.cancelAndJoin()
        assertEquals(2, changes)
    }

    @Test
    fun `the mini uses it, and a glass that only moves does not record its shadow and rim again`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/ui/$path").readText()
        val swipe = main("newui/AuraShell.kt").substringAfter("Modifier.pointerInputSwipe(").substringBefore("} else Modifier,")
        assertTrue(swipe.contains("returnMiniThenChangeSong(offsetX) {"))
        assertFalse(swipe.substringBefore("returnMiniThenChangeSong(offsetX) {").contains("seekTo"))
        // A song that ended (or another one tapped) while the mini came back is not skipped on top.
        assertTrue(swipe.contains("if (!committed || !stillSwiped()) return@returnMiniThenChangeSong"))
        assertTrue(swipe.contains("playerConnection.player.currentMediaItem?.mediaId == swipedId"))
        val shadow = main("component/backdrop/shadow/ShadowModifier.kt")
        assertTrue(shadow.substringBefore("shadowLayer.record(").contains("if (recordedShadow != shadow || recordedSize != shadowSize ||"))
        val rim = main("component/backdrop/highlight/HighlightModifier.kt")
        assertTrue(rim.substringBefore("highlightLayer.record(").contains("if (recordedHighlight != highlight || recordedSize != size ||"))
    }
}
