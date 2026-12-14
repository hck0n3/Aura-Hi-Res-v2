package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListenBrainzSimilarTest {
    @Test
    fun `the searched artist is the first hit with his name`() {
        val body = """{"artists":[{"id":"aaa","name":"Eagles of Death Metal"},{"id":"f46b","name":"Eagles"},{"id":"c7fe","name":"Eagles"}]}"""
        assertEquals(listOf("f46b"), ListenBrainzSimilar.parseSearch(body, " eagles "))
        assertEquals(emptyList<String>(), ListenBrainzSimilar.parseSearch(body, "Nobody"))
    }

    @Test
    fun `a busy or broken answer is a failure, not a miss`() {
        assertNull(ListenBrainzSimilar.parseSearch("""{"error":"The MusicBrainz web server is currently busy. Please try again later."}""", "Eagles"))
        assertNull(ListenBrainzSimilar.parseSearch("<html>", "Eagles"))
        assertNull(ListenBrainzSimilar.parseSimilar("""{"code":429,"error":"rate limited"}"""))
    }

    @Test
    fun `similar artists come back as lowercase names, most similar first`() {
        val body = """[{"artist_mbid":"1","name":"Queen","score":5659},{"artist_mbid":"2","name":" Fleetwood Mac ","score":5000},{"artist_mbid":"3"}]"""
        assertEquals(listOf("queen", "fleetwood mac"), ListenBrainzSimilar.parseSimilar(body))
        assertEquals(emptyList<String>(), ListenBrainzSimilar.parseSimilar("[]"))
    }
}
