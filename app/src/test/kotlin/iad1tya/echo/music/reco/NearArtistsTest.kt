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

    @Test
    fun `a far filler gives its place to a near spare and proven songs never move`() {
        val filler = setOf("f1", "f2", "n1", "n2", "a")
        assertEquals(
            listOf("p", "n1", "a", "n2"),
            NearArtists.preferNearFiller(listOf("p", "f1", "a", "f2"), listOf("n1", "n2"), { it in filler }, { it in near }),
        )
        assertEquals(
            listOf("p", "n1", "f2"),
            NearArtists.preferNearFiller(listOf("p", "f1", "f2"), listOf("n1"), { it in filler }, { it in near }),
        )
        assertEquals(listOf("p", "f1"), NearArtists.preferNearFiller(listOf("p", "f1"), emptyList(), { it in filler }, { it in near }))
    }
}
