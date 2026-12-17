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

    /** Owner 2026-12-17: the artist's faith by its MusicBrainz tags — whole tag names only, never its name (row 41). */
    @Test
    fun `the tags say Christian when a faith tag leads or holds two fifths of the votes`() {
        fun body(name: String, tags: String) = """{"artists":[{"id":"a1","name":"$name","tags":[$tags]}]}"""
        assertEquals(true, ListenBrainzSimilar.parseFaith(body("Hillsong", """{"count":3,"name":"worship"},{"count":1,"name":"pop"}"""), "hillsong"))
        assertEquals(
            "two fifths", true,
            ListenBrainzSimilar.parseFaith(body("Redimi2", """{"count":2,"name":"christian hip hop"},{"count":3,"name":"hip hop"}"""), "Redimi2"),
        )
        assertEquals(
            "folded spelling", true,
            ListenBrainzSimilar.parseFaith(body("X", """{"count":2,"name":"Música Cristiana"},{"count":1,"name":"salsa"}"""), "X"),
        )
        assertEquals(
            "praise & worship", true,
            ListenBrainzSimilar.parseFaith(body("X", """{"count":2,"name":"Praise & Worship"}"""), "X"),
        )
        assertNull(
            "a minor faith tag proves nothing",
            ListenBrainzSimilar.parseFaith(body("Aretha", """{"count":1,"name":"gospel"},{"count":5,"name":"soul"},{"count":4,"name":"funk"}"""), "Aretha"),
        )
    }

    @Test
    fun `the tags say secular only with two style tags and no faith tag`() {
        val salsa = """{"artists":[{"id":"m1","name":"Marc Anthony","tags":[{"count":2,"name":"pop"},{"count":3,"name":"salsa"}]}]}"""
        assertEquals(false, ListenBrainzSimilar.parseFaith(salsa, "Marc Anthony"))
        val one = """{"artists":[{"id":"e1","name":"Elvis Crespo","tags":[{"count":-1,"name":"american"},{"count":2,"name":"merengue"}]}]}"""
        assertNull("one style tag is too little", ListenBrainzSimilar.parseFaith(one, "Elvis Crespo"))
        val name = """{"artists":[{"id":"n1","name":"Christian Nodal","tags":[{"count":2,"name":"christian nodal"},{"count":2,"name":"salsa"},{"count":1,"name":"pop"}]}]}"""
        assertEquals("a tag that is a name is no faith tag", false, ListenBrainzSimilar.parseFaith(name, "Christian Nodal"))
        assertNull(ListenBrainzSimilar.parseFaith("""{"artists":[{"id":"x","name":"X"}]}""", "X"))
        assertNull(ListenBrainzSimilar.parseFaith(salsa, "Nobody"))
        assertNull(ListenBrainzSimilar.parseFaith("<html>", "X"))
    }
}
