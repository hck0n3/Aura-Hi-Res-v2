package iad1tya.echo.music.spotify

import iad1tya.echo.music.spotify.models.SpotifyArtist
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03, round 2 («Oyentes mensuales», «Se incluye en», «This Is» precargada, «Populares en orden real», la biografía de
 * Spotify). The fixture is the REAL anonymous-token `queryArtistOverview` answer for Miel San Marcos fetched on 2026-12-03, trimmed to
 * the fields read (8 of its 20 «Discovered on» entries kept, two of them Spotify's `GenericError` placeholders).
 */
class SpotifyArtistInfoTest {

    private fun overview(): JsonObject {
        val text = requireNotNull(javaClass.getResource("/spotify/artist_overview_miel_san_marcos.json")).readText()
        return Json.parseToJsonElement(text).jsonObject["data"]!!.jsonObject["artistUnion"]!!.jsonObject
    }

    @Test
    fun `the artist is the first search hit with exactly that name`() {
        // The real search answer lists two artists named «Miel San Marcos»; the first one is the band.
        val hits = listOf(
            SpotifyArtist(id = "7zpvy5B9gb5KprNUzNCOEE", name = "Miel San Marcos"),
            SpotifyArtist(id = "5SmoAP1TL5vizs2qdWBMl6", name = "Miel San Marcos"),
            SpotifyArtist(id = "6RXroHlPtWzvWow1vrwggt", name = "Josh Morales Miel San Marcos"),
        )
        assertEquals("7zpvy5B9gb5KprNUzNCOEE", SpotifyArtistInfo.pickArtistId(hits, "MIEL SAN MÁRCOS"))
        assertNull(SpotifyArtistInfo.pickArtistId(hits.drop(2), "Miel San Marcos"))
        assertNull(SpotifyArtistInfo.pickArtistId(hits, " "))
    }

    @Test
    fun `monthly listeners, biography, top tracks, This Is and the playlists that include the artist are read`() {
        val info = requireNotNull(SpotifyArtistInfo.parseOverview(overview(), "7zpvy5B9gb5KprNUzNCOEE", "Miel San Marcos"))
        assertEquals(3_004_978L, info.monthlyListeners)
        assertTrue(info.biography!!.startsWith("Miel San Marcos es una de las bandas cristianas"))
        assertEquals(10, info.topTracks.size)
        val first = info.topTracks.first()
        assertEquals("No Hay Lugar Más Alto (En Vivo) [feat. Christine D'clario]", first.name)
        assertEquals(listOf("Miel San Marcos", "Christine D'Clario"), first.artists.map { it.name })
        assertEquals(488_333, first.durationMs)
        assertEquals("Los Muros Caerán", info.topTracks[1].name)

        assertEquals("37i9dQZF1DZ06evO4tYhX2", info.thisIs?.id)
        assertEquals("This Is Miel San Marcos", info.thisIs?.name)
        val included = info.includedIn.map { it.name }
        assertTrue("This Is is not repeated", "This Is Miel San Marcos" !in included)
        // «Featuring» (Spotify's own lists) first, then «Discovered on»; the GenericError entries are skipped.
        assertEquals(listOf("Éxitos Cristianos", "Spotify Singles: Holiday Collection"), included.take(2))
        assertTrue("a «Discovered on» list, trimmed", included.any { it.endsWith("| INTIMIDAD CON DIOS") })
        assertTrue(included.size <= SpotifyArtistInfo.MAX_INCLUDED_IN)
        assertEquals(included.size, included.distinct().size)
        assertTrue(info.includedIn.all { it.images.isNotEmpty() })
    }

    @Test
    fun `monthly listeners are written in full, grouped the way the language groups them`() {
        assertEquals("3.004.978", SpotifyArtistInfo.formatListeners(3_004_978L, java.util.Locale.forLanguageTag("es-ES")))
        assertEquals("3,004,978", SpotifyArtistInfo.formatListeners(3_004_978L, java.util.Locale.US))
        assertEquals("21,418,619", SpotifyArtistInfo.formatListeners(21_418_619L, java.util.Locale.forLanguageTag("es-MX")))
    }

    @Test
    fun `an answer that is not an artist reads as nothing`() {
        assertNull(SpotifyArtistInfo.parseOverview(JsonObject(emptyMap()), "x", "Miel San Marcos"))
    }
}
