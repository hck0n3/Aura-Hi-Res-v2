package iad1tya.echo.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry rows 1681/1682, fresh-eyes review (2026-12-18): the artist's typical tempo stands in for a song never measured, the
 * energy pass never crosses a sunk song, and «Porque te gusta X» needs his own plays / likes for X.
 */
class QueueReviewFixesTest {
    @Test
    fun `an artist's typical tempo is the median of at least two measured songs`() {
        val typical = QueueEnergy.artistTempos(
            listOf(
                "Romeo Santos" to 120.0,
                " romeo santos " to 128.0,
                "ROMEO SANTOS" to 90.0,
                "Prince Royce" to 100.0,
                "Aventura" to 130.0,
                "Aventura" to 134.0,
                null to 110.0,
                "  " to 110.0,
            ),
        )
        assertEquals(120.0, typical.getValue("romeo santos"), 1e-9)
        assertEquals(132.0, typical.getValue("aventura"), 1e-9)
        assertNull("one measured song is not typical", typical["prince royce"])
        assertEquals(2, typical.size)
        assertEquals("romeo santos", QueueEnergy.artistKey("  Romeo Santos "))
        assertNull(QueueEnergy.artistKey(" "))
    }

    @Test
    fun `a song without its own tempo moves with its artist's typical one`() {
        val typical = QueueEnergy.artistTempos(listOf("slow" to 70.0, "slow" to 74.0))
        val artists = mapOf('a' to "fast", 'b' to "slow")
        val own = mapOf('a' to 140.0)
        val r = QueueEnergy.arrange(
            items = "ab".toList(),
            tempoOf = { c -> own[c] ?: QueueEnergy.artistKey(artists[c])?.let { typical[it] } },
            artistOf = { artists[it] },
            leadingArtists = emptyList(),
            previousTempo = null,
            night = true,
        )
        assertEquals("ba", r.items.joinToString(""))
    }

    @Test
    fun `no swap crosses the sunk songs`() {
        val tempos = mapOf('a' to 140.0, 'b' to 80.0)
        fun night(items: String, sunk: Set<Char>) = QueueEnergy.arrange(
            items.toList(), { tempos[it] }, { null }, emptyList(), null, night = true, sunk = { it in sunk },
        ).items.joinToString("")
        assertEquals("without a sink the slower one goes first", "ba", night("ab", emptySet()))
        assertEquals("a sunk song never goes ahead of a normal one", "ab", night("ab", setOf('b')))
        assertEquals("two normal songs never trade across a sunk one", "axb", night("axb", setOf('x')))
        assertEquals("two sunk songs still trade among themselves", "ba", night("ab", setOf('a', 'b')))
    }

    @Test
    fun `te gusta takes at least one full recent listen of his own`() {
        assertEquals(1.0, QueueReason.LIKED_MIN_WEIGHT, 0.0)
        assertTrue(QueueReason.likedEnough(1.0))
        assertTrue(QueueReason.likedEnough(3.2))
        assertFalse("a followed artist alone (0.6)", QueueReason.likedEnough(0.6))
        assertFalse("a liked saved song alone (0.4)", QueueReason.likedEnough(0.4))
        assertFalse(QueueReason.likedEnough(0.0))
    }
}
