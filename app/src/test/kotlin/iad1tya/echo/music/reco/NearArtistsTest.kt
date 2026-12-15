package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Test

class NearArtistsTest {
    private val near = setOf("a", "b", "c", "n1", "n2")

    @Test
    fun `narrows to the near songs only when enough of them stay`() {
        assertEquals(listOf("a", "b", "c"), NearArtists.narrow(listOf("a", "x", "b", "y", "c"), 3) { it in near })
        assertEquals(listOf("a", "x", "b", "y"), NearArtists.narrow(listOf("a", "x", "b", "y"), 3) { it in near })
        assertEquals(emptyList<String>(), NearArtists.narrow(emptyList<String>(), 3) { it in near })
    }
}
