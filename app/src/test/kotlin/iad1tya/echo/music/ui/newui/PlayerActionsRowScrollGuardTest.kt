package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1995 (owner 2026-12-22): the player's «Ver álbum / Ir al artista / Suscrito a N de M» row scrolls again. */
class PlayerActionsRowScrollGuardTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }

    private fun src(name: String) = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/$name").readText().replace("\r\n", "\n")

    @Test
    fun `a sideways drag that starts on a chip scrolls the row and is no tap`() {
        assertEquals(RowTapIntent.SCROLL, rowTapIntent(dx = -20f, dy = 3f, touchSlop = 16f, rowScrolls = true))
        assertEquals(RowTapIntent.SCROLL, rowTapIntent(dx = 16f, dy = 16f, touchSlop = 16f, rowScrolls = true))
    }

    @Test
    fun `a thumb that rolls or slides up or down is still the chip's tap`() {
        assertEquals(RowTapIntent.UNDECIDED, rowTapIntent(dx = 6f, dy = -15f, touchSlop = 16f, rowScrolls = true))
        assertEquals(RowTapIntent.TAP, rowTapIntent(dx = 6f, dy = -16f, touchSlop = 16f, rowScrolls = true))
        assertEquals(RowTapIntent.TAP, rowTapIntent(dx = 17f, dy = 30f, touchSlop = 16f, rowScrolls = true))
    }

    @Test
    fun `a row that fits has nothing to scroll, so every move stays a tap`() {
        assertEquals(RowTapIntent.TAP, rowTapIntent(dx = 20f, dy = 0f, touchSlop = 16f, rowScrolls = false))
    }

    @Test
    fun `every first-tap button of the row gives the row its drag`() {
        val row = src("AuraPlayer.kt")
            .substringAfter("// Owner 2026-12-02: «todas esas las quiero en una sola fila")
            .substringBefore("// ── Vídeo / crossfade chips")
        assertTrue(row.contains(".horizontalScroll(actionsScroll)"))
        assertTrue(row.contains("AuraSmartMixNowPlaying(source = mixSource, meta = meta, scope = coroutineScope, tv = false, rowScroll = actionsScroll)"))
        val firstTaps = Regex("""firstTap = true,""").findAll(row).count()
        assertTrue(firstTaps >= 5)
        assertEquals(firstTaps, Regex("""firstTap = true,\s*rowScroll = actionsScroll,""").findAll(row).count())
        val mix = src("AuraSmartMix.kt")
        assertEquals(2, Regex("""firstTap = true,\s*rowScroll = rowScroll""").findAll(mix).count())
    }

    @Test
    fun `the row's gesture leaves the drag unconsumed until it knows it is a tap`() {
        assertTrue(src("AuraPrimitives.kt").contains("if (rowScroll != null) Modifier.unstealableClickInRow(rowScroll, action) else Modifier.unstealableClick(action)"))
        val gesture = src("AuraShell.kt").substringAfter("fun Modifier.unstealableClickInRow(").substringBefore("\n}\n")
        assertEquals("only a mouse is taken from the press", 1, Regex("""down\.consume\(\)""").findAll(gesture).count())
        assertTrue(gesture.contains("if (mouse) down.consume()"))
        assertTrue(gesture.indexOf("if (intent == RowTapIntent.SCROLL) return@awaitEachGesture") in 0 until gesture.indexOf("{ it.consume() }"))
    }
}
