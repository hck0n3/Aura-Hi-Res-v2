package iad1tya.echo.music.releaseradar

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1686 — «Aviso de lanzamientos»: what one notification announces and how it names the artists. */
class ReleaseAlertsTest {
    private val today = LocalDate.of(2026, 12, 18)

    private fun c(
        id: String,
        artist: String,
        daysAgo: Long = 0,
        artistId: String = "",
        yearOnly: Boolean = false,
        seen: Boolean = false,
        title: String = "T-$id",
    ) = ReleaseAlerts.Candidate(id, artistId, artist, title, today.minusDays(daysAgo), yearOnly, seen)

    @Test
    fun `only fresh, exact-date, unseen releases not announced yet`() {
        val rows = listOf(
            c("new", "A"),
            c("edge", "B", daysAgo = ReleaseAlerts.FRESH_DAYS),
            c("old", "C", daysAgo = ReleaseAlerts.FRESH_DAYS + 1),
            c("future", "D", daysAgo = -1),
            c("yt", "E", yearOnly = true),
            c("seen", "F", seen = true),
            c("told", "G"),
        )
        assertEquals(listOf("new", "edge"), ReleaseAlerts.pick(rows, setOf("told"), today).map { it.id })
    }

    @Test
    fun `the announced store keeps the newest, drops old and malformed entries`() {
        val day = today.toEpochDay()
        val stored = setOf("$day:a", "${day - ReleaseAlerts.KEEP_DAYS}:b", "${day - ReleaseAlerts.KEEP_DAYS - 1}:c", "x:d", "5:", "e")
        assertEquals(mapOf("a" to day, "b" to day - ReleaseAlerts.KEEP_DAYS), ReleaseAlerts.readAnnounced(stored, today))
        val written = ReleaseAlerts.writeAnnounced(mapOf("a" to day - 3), listOf("n"), today)
        assertEquals(setOf("$day:n", "${day - 3}:a"), written)
        val many = (1..ReleaseAlerts.MAX_KEPT + 20).associate { "id$it" to day - (it % 50) }
        assertEquals(ReleaseAlerts.MAX_KEPT, ReleaseAlerts.writeAnnounced(many, emptyList(), today).size)
        assertTrue("$day:new" in ReleaseAlerts.writeAnnounced(many, listOf("new"), today))
    }

    @Test
    fun `one notification a day, never at night`() {
        assertFalse(ReleaseAlerts.mayPostToday(today.toEpochDay(), today))
        assertTrue(ReleaseAlerts.mayPostToday(today.toEpochDay() - 1, today))
        assertTrue(ReleaseAlerts.mayPostToday(Long.MIN_VALUE, today))
        assertTrue(ReleaseAlerts.isQuietHour(8))
        assertFalse(ReleaseAlerts.isQuietHour(9))
        assertFalse(ReleaseAlerts.isQuietHour(21))
        assertTrue(ReleaseAlerts.isQuietHour(22))
        assertTrue(ReleaseAlerts.isQuietHour(0))
    }

    @Test
    fun `the most played artist is named first, each artist once`() {
        val picked = listOf(
            c("1", "Aventura", daysAgo = 1),
            c("2", "Romeo Santos", daysAgo = 3, artistId = "UCromeo"),
            c("3", "Aventura ", daysAgo = 0),
            c("4", "Prince Royce", daysAgo = 0),
        )
        assertEquals(
            listOf("Romeo Santos", "Aventura", "Prince Royce"),
            ReleaseAlerts.artistNames(picked, mapOf("UCromeo" to 0, "aventura" to 4)),
        )
        // Without favourites: the newest release first.
        assertEquals(listOf("Aventura", "Prince Royce", "Romeo Santos"), ReleaseAlerts.artistNames(picked, emptyMap()))
    }

    @Test
    fun `the title says one name, two names, or the first and how many more`() {
        assertNull(ReleaseAlerts.title(emptyList()))
        assertEquals(ReleaseAlerts.Title("A", null, 0), ReleaseAlerts.title(listOf("A")))
        assertEquals(ReleaseAlerts.Title("A", "B", 0), ReleaseAlerts.title(listOf("A", "B")))
        assertEquals(ReleaseAlerts.Title("A", null, 2), ReleaseAlerts.title(listOf("A", "B", "C")))
    }

    @Test
    fun `the body lists up to three release titles, newest first`() {
        val picked = listOf(c("1", "A", daysAgo = 2, title = "Old"), c("2", "B", title = "New"), c("3", "C", daysAgo = 1, title = "Mid"), c("4", "D", daysAgo = 3, title = "Last"))
        assertEquals("New · Mid · Old", ReleaseAlerts.body(picked))
        assertEquals("", ReleaseAlerts.body(emptyList()))
    }
}
