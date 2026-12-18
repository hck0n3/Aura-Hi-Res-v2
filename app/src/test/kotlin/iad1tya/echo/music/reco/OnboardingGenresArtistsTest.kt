package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1685 — the welcome's artist step searches artists of the picked genres and shows them in turn, each once. */
class OnboardingGenresArtistsTest {
    @Test
    fun `the picked genres become artist searches, in order, at most three`() {
        assertEquals(
            listOf("Salsa", "Hip-Hop Rap", "Cristiana Gospel"),
            OnboardingGenres.artistSearchTerms("Salsa, Hip-Hop / Rap,Nope,Cristiana / Gospel,Pop,Salsa"),
        )
        assertTrue(OnboardingGenres.artistSearchTerms(null).isEmpty())
        assertTrue(OnboardingGenres.artistSearchTerms("").isEmpty())
        assertEquals(listOf("Bachata"), OnboardingGenres.artistSearchTerms("Bachata,Bachata"))
    }

    @Test
    fun `every genre shows up top, each artist once, capped`() {
        val salsa = listOf("a", "b", "c")
        val rap = listOf("x", "a", "y", "z")
        assertEquals(listOf("a", "x", "b", "c", "y", "z"), OnboardingGenres.interleave(listOf(salsa, rap), { it }))
        assertEquals(listOf("a", "x", "b"), OnboardingGenres.interleave(listOf(salsa, rap), { it }, max = 3))
        assertTrue(OnboardingGenres.interleave(listOf(emptyList<String>()), { it }).isEmpty())
        assertEquals(OnboardingGenres.MAX_SUGGESTED_ARTISTS, OnboardingGenres.interleave(listOf((1..50).map { "$it" }), { it }).size)
    }
}
