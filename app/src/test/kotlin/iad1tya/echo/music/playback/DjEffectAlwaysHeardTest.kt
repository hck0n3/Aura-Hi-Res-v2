package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.DjGenreTable.GenreClass
import iad1tya.echo.music.playback.audio.DjOutStyle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Registry row 2231 (owner 2026-12-24: «a veces solo hace el fundido cruzado normal, suave, y se nota como cualquier transición
 * normal. Quiero que se noten los efectos, y se note que hubo algo que hizo la app»): in the beta16 log 9 of 48 DJ transitions were
 * `style=clean` (no filter, no echo). A DJ transition now always carries an effect, and the effects still vary.
 */
class DjEffectAlwaysHeardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }

    @Test
    fun `no genre pair leaves the clean mix in, and every pair keeps more than one effect`() {
        for (out in GenreClass.values()) for (inc in GenreClass.values()) {
            val styles = DjGenreTable.withEffect(DjGenreTable.eligible(out, inc))
            assertFalse("$out+$inc", DjOutStyle.CLEAN in styles)
            assertTrue("$out+$inc varies", styles.size >= 2)
        }
        // Only when nothing else is allowed (no pair gives that today).
        assertEquals(setOf(DjOutStyle.CLEAN), DjGenreTable.withEffect(setOf(DjOutStyle.CLEAN)))
    }

    @Test
    fun `three hundred transitions of unknown genre never play the clean mix and never repeat one style twice in a row`() {
        val eligible = DjGenreTable.withEffect(DjGenreTable.eligible(GenreClass.UNKNOWN, GenreClass.UNKNOWN))
        for (seed in listOf(1, 7, 42)) {
            val p = DjStylePicker(Random(seed))
            val picks = (0 until 300).map { p.next(eligible, hardEnding = false, manual = it % 2 == 0, nowMs = it * 5_000L, loopRollPossible = false) }
            assertFalse(DjOutStyle.CLEAN in picks)
            for (i in 1 until picks.size) assertTrue("seed $seed at $i", picks[i] != picks[i - 1])
            assertEquals(eligible, picks.toSet()) // rows 2314, 2315: all of them
        }
    }

    @Test
    fun `soft music skipped quickly still changes style every time`() {
        val soft = DjGenreTable.withEffect(DjGenreTable.eligible(GenreClass.SOFT, GenreClass.SOFT))
        for (seed in listOf(1, 7, 42)) {
            val p = DjStylePicker(Random(seed))
            // Every change 5 s after the one before: all but the first are rapid (base tier only).
            val picks = (0 until 40).map { p.next(soft, hardEnding = false, manual = true, nowMs = it * 5_000L, loopRollPossible = false) }
            for (i in 1 until picks.size) assertTrue("seed $seed at $i", picks[i] != picks[i - 1])
            assertFalse(DjOutStyle.CLEAN in picks)
        }
    }

    @Test
    fun `both the automatic and the manual DJ change pick from the styles with an effect`() {
        val engine = File(root, "app/src/main/kotlin/com/music/echo/playback/DjMixEngine.kt").readText()
        assertEquals(
            2,
            Regex(Regex.escape("val style = djMix.styles.next(\n        eligible = djMixPlayable(DjGenreTable.withEffect(DjGenreTable.eligible(outCls, inCls))") + "(, crossfadeSettingMs)?\\), // rows 2231, 2312")
                .findAll(engine).count(),
        )
        assertFalse(engine.contains("eligible = DjGenreTable.eligible(outCls, inCls),"))
    }
}
