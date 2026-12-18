package iad1tya.echo.music.reco

import iad1tya.echo.music.dislike.DislikeStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-18 («Menos peso al género dominante»): the genre bonus of the taste model has diminishing weight, so the
 * most-heard genre no longer buries the other genres the user plays.
 */
class AffinityGenreBonusTest {

    @Test
    fun `the top genre keeps the whole bonus and a minor genre earns more than its linear share`() {
        assertEquals(0.55, TasteProfile.genreBonus(1.0), 1e-9)
        assertEquals(0.275, TasteProfile.genreBonus(0.25), 1e-9) // linear was 0.1375
        assertEquals(0.55 / 3, TasteProfile.genreBonus(1.0 / 9), 1e-9) // linear was 0.061
        assertEquals(0.0, TasteProfile.genreBonus(0.0), 0.0)
    }

    @Test
    fun `the order and the bounds are kept, and a skipped genre reads as before`() {
        val ratios = listOf(-1.0, -0.5, 0.0, 0.01, 0.1, 0.25, 0.5, 0.9, 1.0)
        ratios.zipWithNext().forEach { (a, b) -> assertTrue(TasteProfile.genreBonus(a) < TasteProfile.genreBonus(b)) }
        assertEquals(0.55, TasteProfile.genreBonus(4.0), 1e-9)
        assertEquals(-0.275, TasteProfile.genreBonus(-0.5), 1e-9)
        assertEquals(-0.55, TasteProfile.genreBonus(-3.0), 1e-9)
    }

    @Test
    fun `a song of a minor genre closes half the gap to the dominant one`() {
        val p = TasteProfile(
            artistWeightById = emptyMap(),
            artistWeightByName = emptyMap(),
            laneWeight = emptyMap(),
            genreWeight = mapOf("Latin" to 8.0, "Rock" to 2.0),
            artistGenres = mapOf("latino" to "Latin", "rockero" to "Rock"),
            disliked = DislikeStore.Disliked(),
            maxArtistWeight = 1.0,
            maxGenreWeight = 8.0,
        )
        val gap = p.scoreNames(listOf("Latino"), null) - p.scoreNames(listOf("Rockero"), null)
        assertEquals(0.55 - 0.275, gap, 1e-9) // linear: 0.55 - 0.1375
    }
}
