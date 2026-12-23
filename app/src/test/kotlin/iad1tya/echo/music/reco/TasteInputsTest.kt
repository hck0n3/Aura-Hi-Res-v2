package iad1tya.echo.music.reco

import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.db.entities.SongEntity
import iad1tya.echo.music.dislike.DislikeStore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rows 2160, 2162 and 2163 — what the user corrects reaches every feature, Inicio reads his sessions, a station obeys «No me gusta». */
class TasteInputsTest {
    private val song = Song(
        song = SongEntity(id = "s1", title = "Canción", duration = 200),
        artists = listOf(ArtistEntity(id = "a1", name = "Uno")),
    )
    private val none = DislikeStore.Disliked()

    @Test
    fun `a forgotten artist leads nothing until it is played after`() {
        val edits = ArtistTasteEdits.forgot(ArtistTasteEdits.Edits(), "a1", "Uno", 1_000L)
        assertFalse(TasteInputs.mayTeach(song, 500L, none, edits))
        assertFalse("a source with no date", TasteInputs.mayTeach(song, 0L, none, edits))
        assertTrue(TasteInputs.mayTeach(song, 1_500L, none, edits))
        assertTrue(TasteInputs.mayTeach(song, 0L, none, ArtistTasteEdits.Edits()))
    }

    @Test
    fun `«Menos de esto» leads nothing, by song or by artist`() {
        val edits = ArtistTasteEdits.Edits()
        assertFalse(TasteInputs.mayTeach(song, 0L, none.copy(softSongs = setOf("s1")), edits))
        assertFalse(TasteInputs.mayTeach(song, 0L, none.copy(softArtists = setOf("a1")), edits))
        assertFalse(TasteInputs.mayTeach(song, 0L, none.copy(softArtists = setOf("uno")), edits))
        assertTrue(TasteInputs.mayTeach(song, 0L, none.copy(softArtists = setOf("a2")), edits))
    }

    @Test
    fun `the map lifts what is near his last songs, never lowers, and is bounded`() {
        fun unit(d: Int, sign: Float = 1f) = FloatArray(SongMap.DIM).also { it[d] = sign }
        val map = SongMap.Vectors(
            mapOf("near" to unit(0), "far" to unit(1), "opposite" to unit(0, -1f), "last" to unit(0)),
            mapOf("near" to "n", "far" to "f", "opposite" to "o", "last" to "l"),
        )
        val here = SongMap.here(map, listOf("last" to "L"))!!
        assertEquals(RouteTaste.HOME_WEIGHT, here.homeLift("near", null), 1e-6)
        assertEquals("a new song is read by its artist", RouteTaste.HOME_WEIGHT, here.homeLift("new", "N"), 1e-6)
        assertEquals(0.0, here.homeLift("far", null), 1e-6)
        assertEquals(0.0, here.homeLift("opposite", null), 1e-6)
        assertEquals(0.0, here.homeLift("unknown", "Nadie"), 0.0)
        assertEquals(null, SongMap.here(null, listOf("last" to "L")))
        assertEquals(null, SongMap.here(map, listOf("unknown" to null)))
        assertTrue("less than what «Menos de esto» takes", RouteTaste.HOME_WEIGHT < SoftDislikeRank.HOME_PENALTY)
    }

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `«Pedir música» and the weekly discovery build the taste with every correction`() {
        val request = main("viewmodels/MusicRequestViewModel.kt")
        val weekly = main("reco/WeeklyDiscoveryWorker.kt")
        for (src in listOf(request, weekly)) {
            for (arg in listOf("quickSkips = marks.quickSkips", "dislikedSongs = marks.dislikedSongs", "softLikes = marks.softLikes", "tasteEdits = marks.edits")) {
                assertTrue(arg, src.contains(arg))
            }
        }
        assertTrue(request.contains("it.softPenalty(m.id, m.artists.map { a -> a.id }, m.artists.map { a -> a.name })"))
        assertTrue(main("playlistimport/AiPlaylistGenerator.kt").contains("it.softPenalty(item.id, item.artists.map { a -> a.id }, names)"))
        assertTrue("a forgotten artist is not a discovery", weekly.contains("ArtistTasteEdits.nameKey(it) in forgotten"))
        for (src in listOf(weekly, main("reco/AutoRecoPlaylistWorker.kt"))) {
            for (list in listOf("teaching(last2Days,", "teaching(last7Days,", "teaching(last30Days,", "teaching(allTime, null)", "it.song.likedDate")) {
                assertTrue(list, src.contains(list))
            }
        }
    }

    @Test
    fun `Inicio reads the map once per load and ranks songs and albums with it`() {
        val home = main("viewmodels/HomeViewModel.kt")
        val refresh = home.substringAfter("private suspend fun refreshTasteProfile()").substringBefore("private fun List<Song>.rankedByTaste()")
        assertTrue(refresh.contains("iad1tya.echo.music.reco.SongMap.current(context)"))
        assertEquals(1, Regex(Regex.escape("SongMap.current(")).findAll(home).count())
        val ranked = home.substringAfter("private fun List<Song>.rankedByTaste()").substringBefore("Diversity re-rank")
        assertTrue(ranked.contains("sequenceTerm(it.id, it.artists.firstOrNull()?.name)"))
        val yt = home.substringAfter("private fun tasteScoreYt(").substringBefore("private fun List<com.music.innertube.models.YTItem>.rankedByTasteYt()")
        assertTrue(yt.contains("sequenceTerm(item.id, item.artists.firstOrNull()?.name)"))
        assertTrue(yt.contains("sequenceTerm(null, item.artists?.firstOrNull()?.name)"))
    }

    @Test
    fun `«Descubrimiento» and the moods leave out what he does not want`() {
        val source = main("ui/newui/AuraTopPicksSource.kt")
        assertTrue(source.substringAfter("private suspend fun discoveryQueue(").substringBefore("\n    }\n").contains("withoutDisliked("))
        assertTrue(source.substringAfter("private suspend fun moodQueue(").contains("withoutDisliked(it)"))
        assertTrue(source.contains("DislikeMatch.isDisliked(disliked, song.id, song.artists.map { it.id }, song.album?.id, song.title, song.artists.firstOrNull()?.name)"))
    }
}
