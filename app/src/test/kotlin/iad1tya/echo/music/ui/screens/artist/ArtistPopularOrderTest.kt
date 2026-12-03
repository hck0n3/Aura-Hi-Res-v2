package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.SongItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Owner-approved «Populares en orden real». The ranked titles are Miel San Marcos' REAL Spotify top tracks (2026-12-03,
 * `queryArtistOverview`); YouTube Music writes the same songs with other edition words.
 */
class ArtistPopularOrderTest {

    private fun song(id: String, title: String, video: Boolean = false) = SongItem(
        id = id,
        title = title,
        artists = emptyList(),
        musicVideoType = if (video) "MUSIC_VIDEO_TYPE_OMV" else null,
        thumbnail = "",
    )

    private val spotifyTop = listOf(
        "No Hay Lugar Más Alto (En Vivo) [feat. Christine D'clario]",
        "Los Muros Caerán",
        "Increíble (En Vivo)",
        "El Señor Es Mi Rey (feat. Tony Perez)",
        "Danzando - En Vivo",
    )

    @Test
    fun `the same song is found whatever edition words each service writes`() {
        assertEquals(
            ArtistPopularOrder.songKey("No Hay Lugar Más Alto (En Vivo) [feat. Christine D'clario]"),
            ArtistPopularOrder.songKey("No Hay Lugar Mas Alto (feat. Christine D'Clario) (En Vivo)"),
        )
        assertEquals(ArtistPopularOrder.songKey("Danzando - En Vivo"), ArtistPopularOrder.songKey("Danzando (En Vivo)"))
        assertNotEquals("live and studio stay apart", ArtistPopularOrder.songKey("Increíble (En Vivo)"), ArtistPopularOrder.songKey("Increíble"))
    }

    @Test
    fun `ranked songs go first, a missing one comes from its YouTube Music match, the length is kept`() {
        val youTube = listOf(
            song("y1", "Yo Creo"),
            song("y2", "Increíble (En Vivo)"),
            song("y3", "No Hay Lugar Mas Alto (feat. Christine D'Clario) (En Vivo)"),
            song("y4", "Danzando (En Vivo)"),
            song("y5", "Proezas"),
        )
        val ranking = ArtistPopularOrder.Ranking(
            keys = spotifyTop.map(ArtistPopularOrder::songKey),
            extra = mapOf(ArtistPopularOrder.songKey("Los Muros Caerán") to song("m1", "Los Muros Caerán")),
        )
        val ordered = ArtistPopularOrder.reorder(youTube, ranking)
        assertEquals(listOf("y3", "m1", "y2", "y4", "y1"), ordered.map { it.id })
    }

    @Test
    fun `without a ranking YouTube Music's order stays`() {
        val youTube = listOf(song("y1", "Yo Creo"), song("y2", "Proezas"))
        assertSame(youTube, ArtistPopularOrder.reorder(youTube, null))
        assertSame(youTube, ArtistPopularOrder.reorder(youTube, ArtistPopularOrder.Ranking(emptyList())))
        assertSame("nothing ranked is there", youTube, ArtistPopularOrder.reorder(youTube, ArtistPopularOrder.Ranking(listOf("otra"))))
    }
}
