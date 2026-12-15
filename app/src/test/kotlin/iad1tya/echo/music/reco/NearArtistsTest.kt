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
    fun `songs of the seed's own artist alone never shrink the batch`() {
        val own = setOf("a", "b", "c")
        val all = listOf("a", "x", "b", "y", "c", "n1")
        assertEquals(all, NearArtists.narrow(all, 3, proof = { it !in own }) { it in near })
        val more = all + listOf("n2", "d")
        assertEquals(listOf("a", "b", "c", "n1", "n2", "d"), NearArtists.narrow(more, 3, proof = { it !in own }) { it in near || it == "d" })
    }
}
