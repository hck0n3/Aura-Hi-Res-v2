package iad1tya.echo.music.spotifyimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Owner 2026-12-03 («a toda costa»): the extra search text of a list's song. Titles from the real «This Is» lists of 2026-12-03. */
class ListTrackQueriesTest {

    @Test
    fun `credits and catalog tags are left out of the search`() {
        assertEquals("Smooth Criminal", ListTrackQueries.cleanTitle("Smooth Criminal - 2012 Remaster"))
        assertEquals("Liberian Girl", ListTrackQueries.cleanTitle("Liberian Girl - 2012 Remastered Version"))
        assertEquals("Say Say Say", ListTrackQueries.cleanTitle("Say Say Say - Remastered 2015"))
        assertEquals("Rock with You", ListTrackQueries.cleanTitle("Rock with You - Single Version"))
        assertEquals("Hold My Hand", ListTrackQueries.cleanTitle("Hold My Hand (with Akon)"))
        assertEquals("Don’t Matter To Me", ListTrackQueries.cleanTitle("Don’t Matter To Me (with Michael Jackson)"))
        assertEquals(
            "I Just Can't Stop Loving You",
            ListTrackQueries.cleanTitle("I Just Can't Stop Loving You (feat. Siedah Garrett) - 2012 Remaster"),
        )
        assertEquals("Song", ListTrackQueries.cleanTitle("Song [Remastered 2009]"))
        assertEquals("Song", ListTrackQueries.cleanTitle("Song - From \"The Movie\""))
    }

    @Test
    fun `another recording and plain titles stay as they are`() {
        assertEquals("Billie Jean", ListTrackQueries.cleanTitle("Billie Jean"))
        assertEquals("La Camisa Negra (En Vivo)", ListTrackQueries.cleanTitle("La Camisa Negra (En Vivo)"))
        assertEquals("Song - Live at Wembley", ListTrackQueries.cleanTitle("Song - Live at Wembley"))
        assertEquals("Remaster", ListTrackQueries.cleanTitle("Remaster"))
        assertEquals("P.Y.T. (Pretty Young Thing)", ListTrackQueries.cleanTitle("P.Y.T. (Pretty Young Thing)"))
    }

    @Test
    fun `the cleaned query is only searched when it differs`() {
        assertEquals("Michael Jackson Smooth Criminal", ListTrackQueries.cleanedQuery("Smooth Criminal - 2012 Remaster", "Michael Jackson"))
        assertEquals("Smooth Criminal", ListTrackQueries.cleanedQuery("Smooth Criminal - 2012 Remaster", null))
        assertNull(ListTrackQueries.cleanedQuery("Billie Jean", "Michael Jackson"))
    }

    @Test
    fun `the album query needs an album that is not the title itself`() {
        assertEquals("Human Nature Thriller", ListTrackQueries.albumQuery("Human Nature", " Thriller "))
        assertNull(ListTrackQueries.albumQuery("Thriller", "thriller"))
        assertNull(ListTrackQueries.albumQuery("Human Nature", null))
        assertNull(ListTrackQueries.albumQuery("Human Nature", "  "))
    }
}
