package iad1tya.echo.music.playlistimport

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row ROWNE9B — owner (2026-12-06): «En Pedir música sin la IA: al pedir "dembow dominicano cristiano" me puso dembow, pero la que
 * seguía era de otro género; luego la cambié y seguía dembow dominicano cristiano». The confirmed songs come first, the unconfirmed
 * filler after them, and a song a list brought is not trusted when its artist is known to be of another genre family.
 */
class MusicRequestConfirmedFirstTest {

    private fun cand(id: String, title: String, artist: String) = MusicRequestStyleGate.Cand(id, title, null, listOf(artist))

    @Test
    fun `the owner's request keeps the confirmed dembow first and a salsa artist from the list out`() {
        val intent = MusicRequestIntent.parse("dembow dominicano cristiano")
        assertTrue(intent.styles.contains("dembow"))
        val k = MusicRequestStyleGate.Knowledge(
            genres = mapOf("salsero" to "Salsa y Tropical"),
            tags = emptyMap(),
            memory = emptyMap(),
            listeners = emptyMap(),
        )
        val o = MusicRequestStyleGate.judge(
            intent,
            listOf(
                cand("1", "Dembow de victoria", "A"),
                cand("2", "Gracias", "Salsero"),
                cand("3", "Fuego", "B"),
                cand("4", "Dembow pa' Cristo", "C"),
            ),
            verified = setOf("2"),
            protectedIds = emptySet(),
            k = k,
            minMatches = 8,
        )
        assertTrue("a salsa artist is not proven dembow by the list", "2" !in o.keptIds)
        assertEquals(setOf("1", "4"), o.confirmedIds)
        assertEquals(listOf("1", "4", "3"), o.keptIds)
    }

    @Test
    fun `taste never moves an unconfirmed song ahead of a confirmed one`() {
        val songs = listOf("c1" to "A", "u1" to "Fav", "c2" to "B", "u2" to "C", "c3" to "D")
        val picked = MusicRequestRanking.pick(
            candidates = songs,
            target = 5,
            artistOf = { it.second },
            tasteOf = { if (it.second == "Fav") 2.0 else 0.0 },
            avoidScore = -10.0,
            tierOf = { if (it.first.startsWith("u")) 1 else 0 },
        )
        assertEquals(listOf("c1", "c2", "c3", "u1", "u2"), picked.map { it.first })
        // without tiers nothing changes: the favourite is pulled up as before
        val plain = MusicRequestRanking.pick(songs, 5, { it.second }, { if (it.second == "Fav") 2.0 else 0.0 }, -10.0)
        assertEquals("u1", plain.first().first)
    }

    @Test
    fun `the songs that play first have their artists looked up first`() {
        // Review M9: head (first 10 in origin order) unconfirmed, head confirmed, other unconfirmed, the rest.
        val ids = (0 until 14).map { "s$it" }
        val pending = setOf("s1", "s5", "s11", "s12")
        val order = MusicRequestRanking.lookupOrder(ids, pending = { it in pending })
        assertEquals(listOf("s1", "s5", "s0", "s2", "s3", "s4", "s6", "s7", "s8", "s9", "s11", "s12", "s10", "s13"), order)
    }

    @Test
    fun `the request orders confirmed first and checks the faith of each list song it keeps`() {
        val gen = File("src/main/kotlin/com/music/echo/playlistimport/AiPlaylistGenerator.kt").readText()
        assertTrue(gen.contains("val confirmedFirst = pool.sortedBy { if (it.id in unconfirmed) 1 else 0 }"))
        assertTrue(gen.contains("tierOf = { if (it.id in unconfirmed) 1 else 0 },"))
        assertTrue(gen.contains("unconfirmed += mercy"))
        assertTrue(gen.contains("item.id in listFaith && item.artists.none { a ->"))
        // review D4: «Praise & Worship», «CCM», «Inspirational» never count as another genre in the mercy check
        assertTrue(gen.contains("!iad1tya.echo.music.reco.GenreLane.isChristianGenre(g) &&"))
        assertTrue(gen.contains("MusicRequestRanking.lookupOrder(pool, pending = { it.id in faithPending })"))
        val ranking = File("src/main/kotlin/com/music/echo/playlistimport/MusicRequestRanking.kt").readText()
        assertTrue(ranking.contains(".sortedWith(compareBy({ tierOf(it.first) }, { it.second }))"))
        assertTrue(ranking.contains("ordered.groupBy { tierOf(it) }.toSortedMap().values.flatMap { spacedByArtist(it, artistOf) }"))
    }
}
