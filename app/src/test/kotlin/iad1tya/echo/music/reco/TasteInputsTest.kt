package iad1tya.echo.music.reco

import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.db.entities.SongEntity
import iad1tya.echo.music.dislike.DislikeStore
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rows 2160, 2162 and 2163 — what the user corrects reaches every feature, Inicio reads his sessions, a station obeys «No me gusta». */
class TasteInputsTest {
    private val none = DislikeStore.Disliked()

    private fun of(id: String, artist: String, likedDate: LocalDateTime? = null) = Song(
        song = SongEntity(id = id, title = "Canción $id", duration = 200, likedDate = likedDate),
        artists = listOf(ArtistEntity(id = artist, name = artist.uppercase())),
    )

    private val now = LocalDateTime.now()
    private fun ms(at: LocalDateTime) = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun seeds(
        week: List<Song> = emptyList(),
        allTime: List<Song> = emptyList(),
        liked: List<Song> = emptyList(),
        disliked: DislikeStore.Disliked = none,
        edits: ArtistTasteEdits.Edits = ArtistTasteEdits.Edits(),
    ) = TasteInputs.seeds(emptyList(), week, emptyList(), allTime, liked, now, disliked, edits).map { it.item.id }

    @Test
    fun `a forgotten artist leads nothing until what is read of it is newer`() {
        val yesterday = ArtistTasteEdits.forgot(ArtistTasteEdits.Edits(), "a1", "A1", ms(now.minusDays(1)))
        assertEquals(listOf("s2"), seeds(week = listOf(of("s1", "a1"), of("s2", "a2")), edits = yesterday))
        val longAgo = ArtistTasteEdits.forgot(ArtistTasteEdits.Edits(), "a1", "A1", ms(now.minusDays(9)))
        assertEquals(listOf("s1"), seeds(week = listOf(of("s1", "a1")), edits = longAgo))
        assertEquals("the all-time top has no date", emptyList<String>(), seeds(allTime = listOf(of("s1", "a1")), edits = longAgo))
        val likes = listOf(of("old", "a1", now.minusDays(20)), of("new", "a1", now.minusDays(2)), of("undated", "a1"))
        assertEquals(listOf("new"), seeds(liked = likes, edits = longAgo))
    }

    @Test
    fun `«Menos de esto» is demoted, and never leaves a list without seeds`() {
        val soft = none.copy(softArtists = setOf("a1"), softSongs = setOf("s2"))
        val many = List(RecoTasteSeeds.THIN_HISTORY) { of("n$it", "b$it") }
        val marked = listOf(of("s1", "a1"), of("s2", "a2"))
        assertEquals(List(RecoTasteSeeds.CAP_LAST_7_DAYS) { "n$it" } + listOf("n8", "n9"), seeds(week = marked + many, allTime = many, disliked = soft))
        assertEquals(listOf("n0", "s1", "s2"), seeds(week = marked + many.take(1), disliked = soft))
        assertEquals(listOf("s1", "s2"), seeds(week = marked, disliked = soft))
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
        assertTrue(request.contains("ArtistTasteEdits.nameKey(it) in forgotten"))
        assertTrue("the reason under a song stays true (row 2056)", request.contains("NoRepeatKey.normalizeArtist(it) in playedArtists &&"))
        assertTrue("«Conocido» keeps its rule (row 411)", request.contains("taste.isKnownArtist(it) || (focus == MusicRequestFocus.Discover &&"))
        assertTrue(main("playlistimport/AiPlaylistGenerator.kt").contains("it.softPenalty(item.id, item.artists.map { a -> a.id }, names)"))
        assertTrue("a forgotten artist is not a discovery", weekly.contains("ArtistTasteEdits.nameKey(it) in forgotten"))
        for (src in listOf(weekly, main("reco/AutoRecoPlaylistWorker.kt"))) {
            assertTrue(src.contains("val seeds = TasteInputs.seeds(last2Days, last7Days, last30Days, allTime, liked, "))
        }
    }

    @Test
    fun `Inicio reads the map once per load and ranks songs and albums with it`() {
        val home = main("viewmodels/HomeViewModel.kt")
        val refresh = home.substringAfter("private suspend fun refreshTasteProfile()").substringBefore("private fun List<Song>.rankedByTaste()")
        assertTrue(refresh.contains("iad1tya.echo.music.reco.SongMap.current(context)"))
        assertTrue("by the hour heard, not the order stored (synced plays)", refresh.contains("events.sortedByDescending { it.event.timestamp }"))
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
