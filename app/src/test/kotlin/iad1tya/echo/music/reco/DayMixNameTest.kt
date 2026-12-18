package iad1tya.echo.music.reco

import iad1tya.echo.music.stats.StatsPlayRow
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1679: the time-of-day mix learns per weekday and part of the day, and its name says only what the data says. */
class DayMixNameTest {
    private fun at(t: LocalDateTime) = t.toInstant(ZoneOffset.UTC).toEpochMilli()

    // 2026-12-18 is a Friday.
    private val fridayNight = LocalDateTime.of(2026, 12, 18, 21, 0)

    @Test
    fun `four parts of the day, the night split at midnight`() {
        assertEquals(DayMixName.Part.LATE_NIGHT, DayMixName.partOf(0))
        assertEquals(DayMixName.Part.LATE_NIGHT, DayMixName.partOf(4))
        assertEquals(DayMixName.Part.MORNING, DayMixName.partOf(5))
        assertEquals(DayMixName.Part.MORNING, DayMixName.partOf(11))
        assertEquals(DayMixName.Part.AFTERNOON, DayMixName.partOf(12))
        assertEquals(DayMixName.Part.AFTERNOON, DayMixName.partOf(18))
        assertEquals(DayMixName.Part.NIGHT, DayMixName.partOf(19))
        assertEquals(DayMixName.Part.NIGHT, DayMixName.partOf(23))
        assertEquals(DayOfWeek.FRIDAY, DayMixName.dayOfStored(at(fridayNight)))
    }

    @Test
    fun `only the plays of that weekday at that part of the day count, most played first`() {
        val plays = listOf(
            StatsPlayRow("a", at(fridayNight), 1),
            StatsPlayRow("a", at(fridayNight.minusWeeks(1)), 1),
            StatsPlayRow("b", at(fridayNight.minusWeeks(2)), 1),
            StatsPlayRow("c", at(fridayNight.minusDays(1)), 1), // Thursday night
            StatsPlayRow("d", at(fridayNight.withHour(9)), 1), // Friday morning
        )
        assertEquals(listOf("a", "b"), DayMixName.slotIds(plays, DayOfWeek.FRIDAY, DayMixName.Part.NIGHT))
        assertEquals(listOf("d"), DayMixName.slotIds(plays, DayOfWeek.FRIDAY, DayMixName.Part.MORNING))
    }

    private fun facts(vararg f: Triple<String?, Boolean?, Boolean>) = f.map { DayMixName.SongFacts(it.first, it.second, it.third) }

    @Test
    fun `the style most of the slot's songs have names it, never one of a minority`() {
        val dembow = DayMixName.label(DayOfWeek.FRIDAY, DayMixName.Part.NIGHT, facts(
            Triple("dembow", false, false), Triple("dembow", false, false), Triple("dembow", null, false), Triple("trap", false, false),
        ))
        assertEquals("dembow", dembow.style)
        assertFalse(dembow.praise)
        assertFalse(dembow.calm)
        val split = DayMixName.label(DayOfWeek.FRIDAY, DayMixName.Part.NIGHT, facts(
            Triple("dembow", false, false), Triple("dembow", false, false), Triple("trap", false, false), Triple(null, false, false),
        ))
        assertNull("half is not most", split.style)
        assertFalse(split.calm)
    }

    @Test
    fun `alabanza only when the faith data says most are Christian, en calma only when most were measured slow`() {
        val praise = DayMixName.label(DayOfWeek.SUNDAY, DayMixName.Part.MORNING, facts(
            Triple(MusicStyle.WORSHIP, true, true), Triple(null, true, true), Triple(MusicStyle.WORSHIP, true, true), Triple("pop", null, false),
        ))
        assertTrue(praise.praise)
        assertNull(praise.style)
        assertTrue(praise.calm)
        val worshipWords = DayMixName.label(DayOfWeek.SUNDAY, DayMixName.Part.MORNING, facts(
            Triple(MusicStyle.WORSHIP, null, false), Triple(MusicStyle.WORSHIP, null, false), Triple(MusicStyle.WORSHIP, false, false),
        ))
        assertFalse("no faith data, no «alabanza»", worshipWords.praise)
        assertNull(worshipWords.style)
        assertFalse("no word, no adjective", worshipWords.calm)
        val christianCumbia = DayMixName.label(DayOfWeek.SUNDAY, DayMixName.Part.AFTERNOON, facts(
            Triple("cumbia", true, false), Triple("cumbia", true, true), Triple("cumbia", true, false),
        ))
        assertEquals("cumbia", christianCumbia.style)
        assertFalse(christianCumbia.praise)
        assertFalse("one of three measured slow", christianCumbia.calm)
    }

    @Test
    fun `slow only from real tempo readings below the energetic range that agree`() {
        assertTrue(DayMixName.isSlow(80.0, 80.5))
        assertTrue(DayMixName.isSlow(-1.0, 90.0))
        assertFalse("not measured", DayMixName.isSlow(-1.0, -1.0))
        assertFalse("no steady beat", DayMixName.isSlow(0.0, 0.0))
        assertFalse("energetic", DayMixName.isSlow(128.0, 128.0))
        assertFalse("readings disagree", DayMixName.isSlow(80.0, 100.0))
    }
}
