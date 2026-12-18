package iad1tya.echo.music.reco

import iad1tya.echo.music.reco.SeasonalShelf.Season
import iad1tya.echo.music.reco.SeasonalShelf.Taste
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Owner 2026-12-08: Inicio's shelf for the season of the year, Christian, secular or both by the last 30 days of listening (more
 * than half Christian → Christian; less than a fifth → secular; in between → both).
 */
class SeasonalShelfTest {

    @Test
    fun `Easter Sunday follows the computus`() {
        val known = mapOf(
            2000 to "2000-04-23", 2008 to "2008-03-23", 2019 to "2019-04-21", 2024 to "2024-03-31",
            2025 to "2025-04-20", 2026 to "2026-04-05", 2027 to "2027-03-28", 2038 to "2038-04-25", 2285 to "2285-03-22",
        )
        for ((year, date) in known) assertEquals("$year", LocalDate.parse(date), SeasonalShelf.easterSunday(year))
    }

    @Test
    fun `south of the equator the four seasons are the opposite ones and the dated celebrations stay`() {
        fun s(date: String) = SeasonalShelf.seasonOf(LocalDate.parse(date), southern = true)
        assertEquals(Season.SUMMER, s("2027-01-07"))
        assertEquals(Season.SUMMER, s("2027-02-15"))
        assertEquals(Season.AUTUMN, s("2026-04-07"))
        assertEquals(Season.AUTUMN, s("2026-06-20"))
        assertEquals(Season.WINTER, s("2026-06-21"))
        assertEquals(Season.WINTER, s("2026-09-22"))
        assertEquals(Season.SPRING, s("2026-09-23"))
        assertEquals(Season.SPRING, s("2026-11-30"))
        // Christmas, New Year, Valentine, Holy Week and Mother's Day are dates, not weather.
        for (date in listOf("2026-12-01", "2026-12-25", "2026-12-26", "2027-01-06", "2027-02-14", "2026-03-27", "2026-04-06", "2026-05-10")) {
            assertEquals(date, SeasonalShelf.seasonOf(LocalDate.parse(date)), s(date))
        }
        // Every day of a year: the same as the north, or its opposite.
        val opposite = mapOf(Season.WINTER to Season.SUMMER, Season.SUMMER to Season.WINTER, Season.SPRING to Season.AUTUMN, Season.AUTUMN to Season.SPRING)
        var day = LocalDate.parse("2028-01-01")
        while (day.year == 2028) {
            val north = SeasonalShelf.seasonOf(day)
            assertEquals("$day", opposite[north] ?: north, SeasonalShelf.seasonOf(day, southern = true))
            day = day.plusDays(1)
        }
        for (code in listOf("AR", "ar", " cl ", "UY", "PY", "BO", "PE", "BR", "AU", "NZ", "ZA")) assertTrue(code, SeasonalShelf.isSouthern(code))
        for (code in listOf("US", "MX", "ES", "CO", "EC", "DO", "IN", "", null)) assertTrue("$code", !SeasonalShelf.isSouthern(code))
    }

    @Test
    fun `every day of the year has its season, Holy Week moving with Easter`() {
        fun s(date: String) = SeasonalShelf.seasonOf(LocalDate.parse(date))
        assertEquals(Season.CHRISTMAS, s("2026-12-01"))
        assertEquals(Season.CHRISTMAS, s("2026-12-25"))
        assertEquals(Season.NEW_YEAR, s("2026-12-26"))
        assertEquals(Season.NEW_YEAR, s("2027-01-01"))
        assertEquals(Season.NEW_YEAR, s("2027-01-06"))
        assertEquals(Season.WINTER, s("2027-01-07"))
        assertEquals(Season.VALENTINE, s("2027-02-01"))
        assertEquals(Season.VALENTINE, s("2027-02-14"))
        assertEquals(Season.WINTER, s("2027-02-15"))
        // Easter 2027 is March 28: from Friday March 19 to Monday March 29.
        assertEquals(Season.WINTER, s("2027-03-18"))
        assertEquals(Season.HOLY_WEEK, s("2027-03-19"))
        assertEquals(Season.HOLY_WEEK, s("2027-03-29"))
        assertEquals(Season.SPRING, s("2027-03-30"))
        // Easter 2026 is April 5: from Friday March 27 to Monday April 6.
        assertEquals(Season.SPRING, s("2026-03-26"))
        assertEquals(Season.HOLY_WEEK, s("2026-03-27"))
        assertEquals(Season.HOLY_WEEK, s("2026-04-06"))
        assertEquals(Season.SPRING, s("2026-04-07"))
        assertEquals(Season.MOTHERS_DAY, s("2026-05-01"))
        assertEquals(Season.MOTHERS_DAY, s("2026-05-31"))
        assertEquals(Season.SPRING, s("2026-06-20"))
        assertEquals(Season.SUMMER, s("2026-06-21"))
        assertEquals(Season.SUMMER, s("2026-09-22"))
        assertEquals(Season.AUTUMN, s("2026-09-23"))
        assertEquals(Season.AUTUMN, s("2026-11-30"))
        // The latest Easter (April 25, 2038) still ends before May.
        assertEquals(Season.HOLY_WEEK, s("2038-04-26"))
        assertEquals(Season.MOTHERS_DAY, s("2038-05-01"))
        var day = LocalDate.parse("2028-01-01")
        while (day.year == 2028) {
            SeasonalShelf.seasonOf(day)
            day = day.plusDays(1)
        }
    }

    @Test
    fun `at least 90 percent Christian is Christian, less than a fifth is secular, in between both`() {
        // Owner 2026-12-18 («90 % en los dos»): the same bar as «Para ti»; more than half was the old rule.
        assertEquals(Taste.CHRISTIAN, SeasonalShelf.tasteOf(90, 100))
        assertEquals(Taste.BOTH, SeasonalShelf.tasteOf(89, 100))
        assertEquals(Taste.BOTH, SeasonalShelf.tasteOf(51, 100))
        assertEquals(Taste.BOTH, SeasonalShelf.tasteOf(50, 100))
        assertEquals(Taste.BOTH, SeasonalShelf.tasteOf(20, 100))
        assertEquals(Taste.SECULAR, SeasonalShelf.tasteOf(19, 100))
        assertEquals(Taste.SECULAR, SeasonalShelf.tasteOf(0, 100))
        assertEquals(Taste.CHRISTIAN, SeasonalShelf.tasteOf(100, 100))
        assertEquals("no listening: both", Taste.BOTH, SeasonalShelf.tasteOf(0, 0))
    }

    @Test
    fun `the share is listening time, and listens without time count one each`() {
        val christian = setOf("c1", "c2")
        val timed = listOf(SeasonalShelf.Play("c1", 60_000), SeasonalShelf.Play("s1", 180_000), SeasonalShelf.Play("s2", -5), SeasonalShelf.Play("c2", 0))
        assertEquals(60_000L to 240_000L, SeasonalShelf.christianShare(timed) { it in christian })
        val synced = listOf(SeasonalShelf.Play("c1", 0), SeasonalShelf.Play("c2", 0), SeasonalShelf.Play("s1", 0))
        assertEquals(2L to 3L, SeasonalShelf.christianShare(synced) { it in christian })
        assertEquals(0L to 0L, SeasonalShelf.christianShare(emptyList()) { true })
    }

    @Test
    fun `a song whose faith is unknown is left out of the share, never counted as secular`() {
        val plays = listOf(SeasonalShelf.Play("c1", 270_000), SeasonalShelf.Play("u1", 600_000), SeasonalShelf.Play("s1", 30_000))
        val faith = mapOf("c1" to true, "s1" to false)
        assertEquals(270_000L to 300_000L, SeasonalShelf.christianShare(plays) { faith[it] })
        assertEquals(Taste.CHRISTIAN, SeasonalShelf.tasteOf(270_000L, 300_000L))
        assertEquals("nothing known: both", 0L to 0L, SeasonalShelf.christianShare(listOf(SeasonalShelf.Play("u1", 1))) { null })
    }

    @Test
    fun `the searches follow the taste and the language`() {
        assertEquals(listOf("música cristiana de navidad"), SeasonalShelf.queries(Season.CHRISTMAS, Taste.CHRISTIAN, spanish = true))
        assertEquals(listOf("música navideña"), SeasonalShelf.queries(Season.CHRISTMAS, Taste.SECULAR, spanish = true))
        assertEquals(listOf("alabanzas de semana santa", "música para semana santa"), SeasonalShelf.queries(Season.HOLY_WEEK, Taste.BOTH, spanish = true))
        assertEquals(listOf("christian christmas songs", "christmas songs"), SeasonalShelf.queries(Season.CHRISTMAS, Taste.BOTH, spanish = false))
        for (season in Season.entries) for (spanish in listOf(true, false)) {
            val christian = SeasonalShelf.query(season, christian = true, spanish = spanish)
            val secular = SeasonalShelf.query(season, christian = false, spanish = spanish)
            assertTrue("$season $spanish", christian.isNotBlank() && secular.isNotBlank() && christian != secular)
        }
    }

    @Test
    fun `both kinds are taken in turns, each list once, up to the limit`() {
        val mixed = SeasonalShelf.interleave(listOf(listOf("c1", "c2", "c3"), listOf("s1", "c2", "s3", "s4")), { it }, limit = 5)
        assertEquals(listOf("c1", "s1", "c2", "c3", "s3"), mixed)
        assertEquals(listOf("a", "b"), SeasonalShelf.interleave(listOf(listOf("a", "b")), { it }))
        assertEquals(emptyList<String>(), SeasonalShelf.interleave(emptyList<List<String>>(), { it }))
    }
}
