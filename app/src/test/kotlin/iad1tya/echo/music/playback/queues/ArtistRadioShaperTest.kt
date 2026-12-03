package iad1tya.echo.music.playback.queues

import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import com.music.innertube.pages.ArtistPage
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.dislike.DislikeStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner-approved «Radio de artista mejorada»: what [ArtistRadioShaper] lets into the artist radio and how it paces its requests
 * (the mixing rules themselves are [iad1tya.echo.music.reco.ArtistRadioMixTest]'s).
 */
class ArtistRadioShaperTest {
    private fun song(id: String, artist: String, artistId: String?, type: String? = ATV, unavailable: Boolean = false) = SongItem(
        id = id, title = "song $id", artists = listOf(Artist(name = artist, id = artistId)), musicVideoType = type,
        thumbnail = "", unavailable = unavailable,
    )

    private fun artist(id: String, name: String) = ArtistItem(id = id, title = name, thumbnail = null, shuffleEndpoint = null, radioEndpoint = null)

    private fun page(id: String, name: String, songs: Int, similar: List<ArtistItem> = emptyList()) = ArtistPage(
        artist = artist(id, name),
        sections = listOf(
            ArtistSection(title = "Songs", items = (1..songs).map { song("$name-$it", name, id) }, moreEndpoint = null),
            ArtistSection(title = "Fans", items = similar, moreEndpoint = null),
        ).filter { it.items.isNotEmpty() },
        description = null,
        subscriberCountText = null,
    )

    private class Pages(val pages: Map<String, ArtistPage>) {
        val asked = ArrayList<String>()
        suspend fun load(id: String): ArtistPage? = pages[id].also { asked.add(id) }
    }

    @Test
    fun `the radio's songs, no user uploads, no rows without a music type, nothing disliked or unavailable`() = runBlocking {
        val similar = (1..3).map { artist("UCs$it", "Sim$it") }
        val pages = Pages(similar.associate { it.id to page(it.id, it.title, 6) })
        val no = DislikeStore.Disliked(songs = setOf("seed2"), artists = setOf("UCs2", "UCbad"))
        val shaper = ArtistRadioShaper(
            artistId = "UCseed", artistName = "Seed",
            popular = (1..6).map { song("seed$it", "Seed", "UCseed") } + song("gone", "Seed", "UCseed", unavailable = true),
            similarArtists = similar, disliked = { no }, loadArtist = pages::load,
        )
        shaper.warmUp()
        val first = shaper.shapeFirst(
            listOf(
                song("r1", "Other", "UCo"), song("ugc", "Fan", "UCf", type = UGC), song("none", "Talk", "UCt", type = null),
                song("bad", "Bad", "UCbad"), song("seed1", "Seed", "UCseed"),
            ),
        ).map { it.id }
        assertEquals("seed1", first.first())
        assertEquals(first.size, first.toSet().size)
        assertTrue(first.contains("r1"))
        for (id in listOf("ugc", "none", "bad", "seed2", "gone")) assertFalse(id, first.contains(id))
        assertFalse("a disliked similar artist is never fetched", pages.asked.contains("UCs2"))
        assertFalse(first.any { it.startsWith("Sim2") })
    }

    @Test
    fun `without the page's data it reads the artist's page once, then a few similar artists per page, and ends`() = runBlocking {
        val similar = (1..7).map { artist("UCs$it", "Sim$it") }
        val pages = Pages(
            similar.associate { it.id to page(it.id, it.title, 8) } + ("UCseed" to page("UCseed", "Seed", 5, similar + artist("UCseed", "Seed"))),
        )
        val shaper = ArtistRadioShaper("UCseed", null, emptyList(), emptyList(), { DislikeStore.Disliked() }, pages::load)
        shaper.warmUp()
        assertEquals(listOf("UCseed", "UCs1", "UCs2", "UCs3"), pages.asked)
        val heard = shaper.shapeFirst(listOf(song("r1", "Other", "UCo"))).map { it.id }.toMutableList()
        assertEquals("Seed-1", heard.first())
        heard += shaper.shapeNext(listOf(song("r2", "Other2", "UCo2")), last = false).map { it.id }
        assertEquals(listOf("UCseed", "UCs1", "UCs2", "UCs3", "UCs4", "UCs5"), pages.asked)
        var guard = 0
        heard += shaper.shapeNext(emptyList(), last = true).map { it.id }
        while (shaper.hasPending() && guard++ < 20) heard += shaper.shapeNext(emptyList(), last = true).map { it.id }
        assertFalse("the radio ends instead of claiming more forever", shaper.hasPending())
        assertEquals(heard.size, heard.toSet().size)
        assertTrue(heard.containsAll((1..5).map { "Seed-$it" }))
        assertEquals("never the artist's own page as a similar one", 1, pages.asked.count { it == "UCseed" })
        heard.zipWithNext().forEach { (a, b) -> assertFalse("$a then $b", a.substringBefore('-') == b.substringBefore('-') && a.contains('-')) }
    }

    private companion object {
        const val ATV = "MUSIC_VIDEO_TYPE_ATV"
        const val UGC = "MUSIC_VIDEO_TYPE_UGC"
    }
}
