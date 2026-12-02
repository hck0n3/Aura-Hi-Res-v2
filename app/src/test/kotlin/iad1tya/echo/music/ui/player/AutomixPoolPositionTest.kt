package iad1tya.echo.music.ui.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The queue sheet's autoplay/related rows used to hand `MusicService.playNextAutomix` / `addToQueueAutomix`
 * the COMPOSITION index of the row. Both of those do an unchecked
 * `automixItems.value.toMutableList().apply { removeAt(position) }`, and the pool is mutated from OUTSIDE the
 * sheet while it is open (the player auto-queues `automix[0]` when the queue runs dry; the service
 * re-publishes the whole list on every track change).
 *
 * So a tap that landed between the pool shrinking and the row recomposing removed the WRONG song, and a tap
 * on the last row after a shrink called `removeAt(size)`: an IndexOutOfBoundsException thrown on the main
 * thread from inside a click handler, i.e. a crash.
 *
 * The fix: resolve by identity against the pool AS IT IS AT CLICK TIME and skip when the song already left
 * it (`-1`). The classic queue (and its pure `automixPoolPosition` helper, which this test used to call) was
 * deleted with the classic interface (owner 2026-12-01); the same rule lives in `AuraAutomixRow`, pinned here.
 */
class AutomixPoolPositionTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private val row: String by lazy {
        File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraQueue.kt").readText()
            .substringAfter("private fun AuraAutomixRow(")
            .substringBefore("onLongClick = {")
    }

    @Test
    fun `the automix row resolves the tapped song by identity on the live pool`() {
        assertTrue(
            row.contains(
                "fun poolPosition(): Int =\n" +
                    "        playerConnection.service.automixItems.value.indexOfFirst { it.mediaId == item.mediaId }",
            ),
        )
    }

    @Test
    fun `every pool operation of the row uses that position and skips a song that already left`() {
        val ops = Regex("""playerConnection\.service\.(playNextAutomix|addToQueueAutomix)\(item, (\w+)\)""").findAll(row).toList()
        assertEquals("play next, add to queue and the row tap", 3, ops.size)
        assertTrue("never a row index", ops.all { it.groupValues[2] == "at" })
        assertEquals(3, Regex("""val at = (if \(isListenTogetherGuest\) -1 else )?poolPosition\(\)""").findAll(row).count())
        assertTrue(row.contains("if (at >= 0) playerConnection.service.playNextAutomix(item, at)"))
        assertTrue(row.contains("if (at >= 0) playerConnection.service.addToQueueAutomix(item, at)"))
        assertTrue(row.contains("if (at >= 0 && !playerConnection.service.refuseQueueEditInRemoteMode()) {"))
    }
}
