package iad1tya.echo.music.podcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-21: each podcast show keeps its speed, and music gets its own speed back after the episodes. */
class PodcastSpeedMemoryTest {

    private fun decide(podcast: Boolean, saved: Float?, user: Float, baseline: Float?, locked: Boolean = false) =
        PodcastSpeedMemory.decide(podcast, saved, user, baseline, locked)

    @Test
    fun `only direct audio urls are podcast episodes`() {
        assertTrue(PodcastSpeedMemory.isPodcastId("https://cdn.example.com/ep1.mp3", 1800))
        assertTrue(PodcastSpeedMemory.isPodcastId("HTTP://cdn.example.com/ep1.mp3", 1800))
        assertFalse(PodcastSpeedMemory.isPodcastId("dQw4w9WgXcQ", 200))
        assertFalse(PodcastSpeedMemory.isPodcastId("content://media/external/audio/media/12", 200))
        assertFalse(PodcastSpeedMemory.isPodcastId(null, 1800))
    }

    @Test
    fun `a live radio stream (no length) is not a podcast episode`() {
        assertFalse(PodcastSpeedMemory.isPodcastId("https://stream.example.com/live.mp3", -1))
    }

    @Test
    fun `a show with a saved speed starts at it and the music speed is remembered`() {
        val d = decide(podcast = true, saved = 1.5f, user = 1.1f, baseline = null)
        assertEquals(1.5f, d.speed)
        assertEquals(1.1f, d.baseline)
    }

    @Test
    fun `back to music the music speed returns`() {
        val d = decide(podcast = false, saved = null, user = 1.5f, baseline = 1.1f)
        assertEquals(1.1f, d.speed)
        assertNull(d.baseline)
    }

    @Test
    fun `a show without a saved speed plays at the music speed`() {
        val d = decide(podcast = true, saved = null, user = 1.5f, baseline = 1.0f)
        assertEquals(1.0f, d.speed)
        assertEquals(1.0f, d.baseline)
    }

    @Test
    fun `music to music changes nothing`() {
        val d = decide(podcast = false, saved = null, user = 1.2f, baseline = null)
        assertNull(d.speed)
        assertNull(d.baseline)
    }

    @Test
    fun `already at the target speed nothing is set`() {
        assertNull(decide(podcast = true, saved = 1.5f, user = 1.5f, baseline = 1.0f).speed)
        assertNull(decide(podcast = false, saved = null, user = 1.0f, baseline = 1.0f).speed)
    }

    @Test
    fun `fidelity mode or a listen together room keep the tempo untouched`() {
        val d = decide(podcast = true, saved = 1.5f, user = 1.0f, baseline = null, locked = true)
        assertNull(d.speed)
        assertNull(d.baseline)
        val back = decide(podcast = false, saved = null, user = 1.5f, baseline = 1.1f, locked = true)
        assertNull(back.speed)
        assertEquals(1.1f, back.baseline)
    }

    @Test
    fun `shows are matched by trimmed lower-case name and nameless shows are not stored`() {
        assertEquals("mi podcast", PodcastSpeedMemory.showKey("  Mi Podcast "))
        assertNull(PodcastSpeedMemory.showKey("   "))
        assertNull(PodcastSpeedMemory.showKey(null))
    }

    @Test
    fun `speeds survive a round trip and 1x is kept`() {
        val map = PodcastSpeedMemory.withSpeed(PodcastSpeedMemory.withSpeed(emptyMap(), "a", 1.5f), "b", 1f)
        assertEquals(mapOf("a" to 1.5f, "b" to 1f), PodcastSpeedMemory.parse(PodcastSpeedMemory.toJson(map)))
    }

    @Test
    fun `broken or impossible entries are ignored`() {
        assertEquals(emptyMap<String, Float>(), PodcastSpeedMemory.parse("not json"))
        assertEquals(mapOf("a" to 1.25f), PodcastSpeedMemory.parse("""{"a":1.25,"b":9,"c":"x"}"""))
    }
}
