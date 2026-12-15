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
    // Tags as MusicBrainz answered them on 2026-12-15.
    @Test
    fun `the artist's style is the one its tags vote for most, and a tie names none`() {
        val merengue = """{"artists":[{"id":"e1","name":"Elvis Crespo","tags":[{"count":-1,"name":"american"},{"count":1,"name":"latin"},{"count":2,"name":"merengue"}]}]}"""
        assertEquals("merengue", ListenBrainzSimilar.parseStyle(merengue, "elvis crespo"))
        val bachata = """{"artists":[{"id":"r1","name":"Romeo Santos","tags":[{"count":2,"name":"latin"},{"count":3,"name":"bachata"},{"count":1,"name":"bookmark"}]}]}"""
        assertEquals("bachata", ListenBrainzSimilar.parseStyle(bachata, "Romeo Santos"))
        val mixed = """{"artists":[{"id":"j1","name":"Juan Luis Guerra","tags":[{"count":2,"name":"merengue"},{"count":2,"name":"salsa"},{"count":3,"name":"bachata"},{"count":3,"name":"bachata"}]},{"id":"j2","name":"Juan Luis Guerra","tags":[{"count":9,"name":"salsa"},{"count":9,"name":"merengue"}]}]}"""
        assertEquals("bachata", ListenBrainzSimilar.parseStyle(mixed, "Juan Luis Guerra"))
        val tie = """{"artists":[{"id":"j2","name":"Juan Luis Guerra","tags":[{"count":2,"name":"salsa"},{"count":2,"name":"merengue"}]}]}"""
        assertNull(ListenBrainzSimilar.parseStyle(tie, "Juan Luis Guerra"))
        assertNull(ListenBrainzSimilar.parseStyle("""{"artists":[{"id":"x","name":"X"}]}""", "X"))
        assertNull(ListenBrainzSimilar.parseStyle(merengue, "Nobody"))
        // Marc Anthony's tags: «pop» and «latin pop» outvote salsa, but a generic style never decides.
        val salsa = """{"artists":[{"id":"m1","name":"Marc Anthony","tags":[{"count":2,"name":"pop"},{"count":3,"name":"latin pop"},{"count":3,"name":"salsa"}]}]}"""
        assertEquals("salsa", ListenBrainzSimilar.parseStyle(salsa, "Marc Anthony"))
        assertNull(ListenBrainzSimilar.parseStyle("""{"artists":[{"id":"p","name":"P","tags":[{"count":5,"name":"pop"}]}]}""", "P"))
    }
}
