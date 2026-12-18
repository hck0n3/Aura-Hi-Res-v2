package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1684 — what «Mi gusto» shows: artists by learned weight with the pins on top, styles, hours and outputs as shares. */
class MyTasteTest {
    private fun c(id: String?, name: String, thumb: String? = null) = MyTaste.Candidate(id, name, thumb)

    @Test
    fun `artists come pinned first, then by weight, nothing unweighted, the same artist once`() {
        val weights = mapOf("a1" to 0.9, "a2" to 0.4, "a3" to 0.0, "a4" to -0.3, "a5" to 0.1)
        val rows = MyTaste.topArtists(
            listOf(c("a1", "Uno"), c("a2", "Dos"), c("a3", "Tres"), c("a4", "Cuatro"), c("a5", "Cinco"), c("a1", "Uno", "thumb")),
            weightOf = { weights[it.id] ?: 0.0 },
            isPinned = { it.id == "a5" },
            isLess = { it.id == "a2" },
        )
        assertEquals(listOf("a5", "a1", "a2"), rows.map { it.id })
        assertEquals("the copy with a picture wins", "thumb", rows[1].thumbnailUrl)
        assertTrue(rows[2].less)
        val many = MyTaste.topArtists((1..40).map { c("x$it", "N$it") }, { 1.0 / it.name.drop(1).toInt() }, { false }, { false })
        assertEquals(MyTaste.MAX_ARTISTS, many.size)
        assertEquals("x1", many.first().id)
    }

    @Test
    fun `styles are shares of the weight whose style is known`() {
        val styles = MyTaste.topStyles(listOf("salsa" to 3.0, "salsa" to 1.0, "urbano" to 6.0, null to 10.0, "rock" to -2.0))
        assertEquals(listOf("urbano" to 60, "salsa" to 40), styles)
        assertTrue(MyTaste.topStyles(listOf(null to 1.0)).isEmpty())
    }

    @Test
    fun `hours are hidden below the floor and add up to 100`() {
        assertNull(MyTaste.dayParts(List(MyTaste.MIN_HOUR_PLAYS - 1) { 9 }))
        val parts = MyTaste.dayParts(listOf(6, 7, 8, 13, 14, 20, 21, 22, 2, 3, 3))!!
        assertEquals(listOf(DayMixName.Part.MORNING, DayMixName.Part.AFTERNOON, DayMixName.Part.NIGHT, DayMixName.Part.LATE_NIGHT), parts.map { it.first })
        assertEquals(100, parts.sumOf { it.second })
        assertEquals("the largest remainder goes to the first of a tie", listOf(28, 18, 27, 27), parts.map { it.second })
    }

    @Test
    fun `outputs are hidden below the floor and add up to 100`() {
        assertNull(MyTaste.routes(mapOf(RouteTaste.Route.CAR to 3)))
        val r = MyTaste.routes(mapOf(RouteTaste.Route.CAR to 10, RouteTaste.Route.HEADPHONES to 20))!!
        assertEquals(listOf(RouteTaste.Route.CAR to 33, RouteTaste.Route.HEADPHONES to 67, RouteTaste.Route.SPEAKER to 0), r)
    }

    @Test
    fun `plays per output are read from the route store's raw entries`() {
        val raw = mapOf(
            "car|uno" to RouteTaste.encode(RouteTaste.Counts(3, 1, 1L)),
            "car|dos" to RouteTaste.encode(RouteTaste.Counts(2, 0, 1L)),
            "speaker|uno" to RouteTaste.encode(RouteTaste.Counts(1, 1, 1L)),
            "speaker|broken" to "x",
            "other" to "1,1,1",
        )
        assertEquals(mapOf(RouteTaste.Route.CAR to 6, RouteTaste.Route.SPEAKER to 2), RouteTaste.playsPerRoute(raw))
    }

    @Test
    fun `percents always add up to 100`() {
        assertEquals(listOf("a" to 34, "b" to 33, "c" to 33), MyTaste.percents(listOf("a" to 1.0, "b" to 1.0, "c" to 1.0)))
        assertEquals(listOf("a" to 0), MyTaste.percents(listOf("a" to 0.0)))
    }
}
