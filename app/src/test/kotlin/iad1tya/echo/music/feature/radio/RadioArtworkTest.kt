package iad1tya.echo.music.feature.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioArtworkTest {
    @Test
    fun itunesCoverMatchesTheStationAndUpsizesTheArt() {
        val body = """
            {"resultCount":2,"results":[
              {"trackName":"Something Else","artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/a/100x100bb.jpg"},
              {"trackName":"Power FM","artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/b/100x100bb.jpg"}
            ]}
        """.trimIndent()
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/b/600x600bb.jpg",
            radioItunesCover(body, "Power FM Honduras"),
        )
        assertTrue(radioCoverIsFullBleed("https://is1-ssl.mzstatic.com/image/thumb/b/600x600bb.jpg"))
    }

    @Test
    fun itunesCoverRejectsAnUnrelatedStation() {
        val body = """
            {"results":[{"trackName":"Jazz Lounge","artworkUrl100":"https://is1-ssl.mzstatic.com/image/thumb/c/100x100bb.jpg"}]}
        """.trimIndent()
        assertNull(radioItunesCover(body, "El Fonógrafo"))
        assertNull(radioItunesCover("{", "Power FM"))
    }
}
