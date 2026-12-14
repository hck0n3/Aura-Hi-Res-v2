package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeezerRelatedTest {
    @Test
    fun `the searched artist is the hit with his name, wherever it is`() {
        val body = """{"data":[{"id":7,"name":"Eagles of Death Metal"},{"id":210,"name":"Eagles","type":"artist"}],"total":2}"""
        assertEquals(listOf(210L), DeezerRelated.parseSearch(body, " eagles "))
        assertEquals(listOf(7L), DeezerRelated.parseSearch(body, "Eagles of Death Metal"))
        assertEquals(emptyList<Long>(), DeezerRelated.parseSearch(body, "The Eagles Tribute"))
    }

    @Test
    fun `no hit is a miss and an error page is a failure`() {
        assertEquals(emptyList<Long>(), DeezerRelated.parseSearch("""{"data":[],"total":0}""", "Nobody"))
        assertNull(DeezerRelated.parseSearch("""{"error":{"type":"Exception","message":"Quota limit exceeded","code":4}}""", "Eagles"))
        assertNull(DeezerRelated.parseSearch("<html>captive portal</html>", "Eagles"))
    }

    @Test
    fun `related artists come back as lowercase names`() {
        val body = """{"data":[{"id":1,"name":"Justice"},{"id":2,"name":" Fatboy Slim "},{"id":3}],"total":3}"""
        assertEquals(listOf("justice", "fatboy slim"), DeezerRelated.parseRelated(body))
        assertNull(DeezerRelated.parseRelated("""{"error":{"code":4}}"""))
    }
}
