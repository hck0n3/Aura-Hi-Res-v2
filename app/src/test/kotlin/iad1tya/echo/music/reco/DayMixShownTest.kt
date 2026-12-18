package iad1tya.echo.music.reco

import java.time.DayOfWeek
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1679, fresh review (2026-12-18): the day mix is named from the songs a shelf really shows (the mix also holds pool
 * songs, and the hero may have taken some), and «alabanza» never stands over secular songs.
 */
class DayMixShownTest {
    private val day = DayOfWeek.SUNDAY
    private val part = DayMixName.Part.MORNING

    private fun facts(vararg f: Pair<String, DayMixName.SongFacts>) = DayMixName.Slot(day, part, f.toMap())
    private fun christian(style: String? = null) = DayMixName.SongFacts(style, christian = true, slow = false)
    private fun secular(style: String? = null) = DayMixName.SongFacts(style, christian = false, slow = false)

    @Test
    fun `no slot or nothing shown keeps the old title and every song`() {
        val none = DayMixName.named(null, listOf("a", "b")) { it }
        assertNull(none.label)
        assertEquals(listOf("a", "b"), none.songs)
        assertNull(DayMixName.named(facts("a" to christian()), emptyList<String>()) { it }.label)
    }

    @Test
    fun `the name follows the shown songs, not the slot's`() {
        // The slot's own five are Christian, but the shelf shows only one of them among four of the pool.
        val slot = facts(
            "c1" to christian(), "c2" to christian(), "c3" to christian(), "c4" to christian(), "c5" to christian(),
            "p1" to secular(), "p2" to secular(), "p3" to secular(), "p4" to secular(),
        )
        val shown = DayMixName.named(slot, listOf("c1", "p1", "p2", "p3", "p4")) { it }
        assertFalse(shown.label!!.praise)
        assertEquals(listOf("c1", "p1", "p2", "p3", "p4"), shown.songs)
    }

    @Test
    fun `alabanza keeps only the Christian songs`() {
        val slot = facts(
            "c1" to christian(), "c2" to christian(), "c3" to christian(), "c4" to christian(), "c5" to christian(),
            "p1" to secular(), "u1" to DayMixName.SongFacts(null, null, false),
        )
        val shown = DayMixName.named(slot, listOf("c1", "p1", "c2", "c3", "u1", "c4", "c5")) { it }
        assertTrue(shown.label!!.praise)
        assertEquals(listOf("c1", "c2", "c3", "c4", "c5"), shown.songs)
    }

    @Test
    fun `too few Christian songs to stand alone, so all stay and the name has no word`() {
        val slot = facts("c1" to christian(), "c2" to christian(), "c3" to christian(), "p1" to secular())
        val shown = DayMixName.named(slot, listOf("c1", "c2", "c3", "p1")) { it }
        val label = shown.label!!
        assertFalse(label.praise)
        assertNull(label.style)
        assertFalse(label.calm)
        assertEquals(listOf("c1", "c2", "c3", "p1"), shown.songs)
    }

    @Test
    fun `the style word needs more than half of the shown songs, unknown ones included`() {
        val slot = facts("a" to secular("dembow"), "b" to secular("dembow"), "c" to secular("dembow"))
        assertEquals("dembow", DayMixName.named(slot, listOf("a", "b", "c", "x")) { it }.label!!.style)
        assertNull("two of four is not most", DayMixName.named(slot, listOf("a", "b", "x", "y")) { it }.label!!.style)
    }
}
