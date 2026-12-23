package iad1tya.echo.music.reco

import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.ui.newui.auraMoodStation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/** Rows 2180-2182: the top artist does not hide the others on Inicio, «Similares a…» starts from favourites, moods follow the taste. */
class HomeFavouritesTest {

    private fun main(path: String): String {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        return File(root, "app/src/main/kotlin/com/music/echo/$path").readText().replace("\r\n", "\n")
    }

    private fun taste(weights: Map<String, Double>, softArtists: Set<String> = emptySet()) = TasteProfile(
        artistWeightById = weights,
        artistWeightByName = weights,
        laneWeight = emptyMap(),
        genreWeight = emptyMap(),
        artistGenres = emptyMap(),
        disliked = DislikeStore.Disliked(softArtists = softArtists),
        maxArtistWeight = weights.values.max(),
        maxGenreWeight = 1.0,
    )

    @Test
    fun `on Inicio a minor artist closes the gap, in the same order, and the plain taste is untouched`() {
        val plain = taste(mapOf("top" to 100.0, "second" to 25.0, "third" to 9.0, "skipped" to -20.0))
        val home = plain.forHome()
        fun TasteProfile.of(name: String) = scoreNames(listOf(name), null)
        assertEquals(1.0, home.of("top"), 1e-9)
        assertEquals(0.5, home.of("second"), 1e-9)
        assertEquals(0.3, home.of("third"), 1e-9)
        assertEquals("a skipped artist reads as before", -0.2, home.of("skipped"), 1e-9)
        assertEquals(0.0, home.of("unknown"), 0.0)
        assertEquals("the queue keeps its scale", 0.25, plain.of("second"), 1e-9)
        assertEquals("«Mi gusto» shows the real share", 0.25, home.learnedArtistWeight("second", "second"), 1e-9)
    }

    @Test
    fun `a disliked artist stays at the bottom of Inicio`() {
        val p = TasteProfile(
            mapOf("a" to 1.0), mapOf("a" to 1.0), emptyMap(), emptyMap(), emptyMap(), DislikeStore.Disliked(), 1.0, 1.0,
            dislikedArtistNames = setOf("no"),
        ).forHome()
        assertEquals(TasteProfile.AVOID, p.scoreNames(listOf("No"), "x"), 0.0)
    }

    @Test
    fun `«Similares a…» starts from the favourites, one per artist, and still changes`() {
        val ranked = (0 until 40).flatMap { listOf("s$it" to "artist$it", "other$it" to "artist$it") }
        val draws = (0 until 40).map { seed ->
            RecoTasteSeeds.similarSeeds(ranked, count = 5, idOf = { it.first }, artistOf = { it.second }, random = Random(seed))
        }
        val favourites = (0 until 15).map { "s$it" }.toSet()
        draws.forEach { seeds ->
            assertEquals(5, seeds.size)
            assertTrue(seeds.all { it.first in favourites })
        }
        assertTrue(draws.toSet().size > 1)
        // Fewer artists than rows: the next songs of the same ones complete them, as before.
        val few = listOf("a1" to "A", "a2" to "A", "b1" to "B", "a3" to "A")
        val completed = RecoTasteSeeds.similarSeeds(few, count = 3, idOf = { it.first }, artistOf = { it.second }, random = Random(1))
        assertEquals(listOf("a1", "b1", "a2"), completed.map { it.first })
    }

    @Test
    fun `«Menos de esto» weighs on Inicio what it weighed, and a sum over songs reads the plain taste`() {
        val weights = mapOf("top" to 100.0, "liked" to 60.0, "ordinary" to 40.0)
        val home = taste(weights, softArtists = weights.keys).forHome()
        fun net(name: String) = home.scoreNames(listOf(name), null) - home.softPenalty(null, listOf(name), listOf(name))
        assertTrue("a favourite marked once stays over an unknown artist", net("top") > 0 && net("liked") > 0)
        assertTrue("an ordinary one falls below it", net("ordinary") < 0)
        assertEquals(0.4, home.plain().scoreNames(listOf("ordinary"), null), 1e-9)
        assertEquals(SoftDislikeRank.HOME_PENALTY, home.plain().softPenalty(null, listOf("top"), listOf("top")), 0.0)
    }

    private fun song(n: Int, artist: String) =
        SongItem(id = "id$n", title = "Song $n", artists = listOf(Artist(artist, artist)), thumbnail = "")

    @Test
    fun `a mood station favours his artists without becoming only them`() {
        val songs = (0 until 200).map { song(it, if (it % 10 == 0) "fav${it % 50}" else "x$it") }
        val profile = taste((0 until 5).associate { "fav${it * 10}" to 10.0 }).forHome()
        fun share(p: TasteProfile?) = (0 until 40).map { seed ->
            auraMoodStation(songs, p, 60, Random(seed)).count { it.artists.first().name.startsWith("fav") }
        }.average()
        assertTrue("20 of 200 are his: with taste about twice as many play", share(profile) > share(null) * 1.7)
        // A mood full of his artists (100 of 200, 25 artists): one song in five is still any of the mood.
        val many = (0 until 200).map { song(it, if (it % 2 == 0) "fav${it % 50}" else "x$it") }
        val all = taste((0 until 25).associate { "fav${it * 2}" to 10.0 }).forHome()
        repeat(20) { seed ->
            val station = auraMoodStation(many, all, 60, Random(seed))
            assertEquals(60, station.distinctBy { it.id }.size)
            assertTrue("the rest of the mood keeps its place", station.count { !it.artists.first().name.startsWith("fav") } >= 5)
        }
        assertFalse(auraMoodStation(songs, profile, 60, Random(1)) == auraMoodStation(songs, profile, 60, Random(2)))
    }

    @Test
    fun `a mood station never comes out empty or short for lack of taste`() {
        val songs = (0 until 8).map { song(it, "x$it") }
        assertEquals(songs.toSet(), auraMoodStation(songs, null, 60).toSet())
        assertTrue(auraMoodStation(emptyList(), null, 60).isEmpty())
    }

    @Test
    fun `the wiring`() {
        val home = main("viewmodels/HomeViewModel.kt")
        assertTrue(home.contains("tasteEdits = tasteEdits).forHome()"))
        assertTrue(home.contains("if (value != null) iad1tya.echo.music.reco.TasteProfile.home = value"))
        val similar = home.substringAfter("private suspend fun loadSimilarRecommendations()").substringBefore(".awaitAll()")
        assertEquals(3, Regex("\\.similarSeeds\\(").findAll(similar).count())
        assertEquals("«Menos de esto» is taken off the three kinds of seed", 3, Regex("p\\.softPenalty\\(").findAll(similar).count())
        assertTrue("the artist seeds and the penalty share a scale", similar.contains("TasteProfile.artistShare(p.learnedArtistWeight("))
        assertTrue("followed artists take turns", similar.contains("bookmarkedArtists.shuffled()"))
        assertTrue("a big import never wins the genre by bulk", home.contains("val p = tasteProfile?.plain()\n        val top = byGenre"))
        assertFalse("no seed is drawn at random from everything", similar.contains(".shuffled().take(5)") || similar.contains(".shuffled().take(3)\n                .map { album"))
        assertFalse("the queue keeps the plain taste", main("playback/MusicService.kt").contains(".forHome()"))
        assertTrue(main("ui/newui/AuraTopPicksSource.kt").substringAfter("private suspend fun moodQueue(").contains("TasteProfile.home, MOOD_QUEUE)"))
    }
}
