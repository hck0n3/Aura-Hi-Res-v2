package iad1tya.echo.music.playback

import iad1tya.echo.music.eq.audio.DEFAULT_UNKNOWN_LOUDNESS_DB
import iad1tya.echo.music.eq.audio.dbToLinear
import iad1tya.echo.music.eq.audio.loudnessMakeupDb
import iad1tya.echo.music.eq.audio.normalizationMultiplier
import iad1tya.echo.music.playback.audio.EvenLevel
import java.io.File
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2424 (owner 2027-01-01): every song at one level, always, and none raised. */
class EvenLevelTest {
    private val playback: File by lazy {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        File(root, "app/src/main/kotlin/com/music/echo/playback")
    }

    private fun gainDb(loudnessDb: Double, known: Boolean = true): Double {
        val safe = normalizationMultiplier(loudnessDb, enabled = true) * dbToLinear(loudnessMakeupDb(loudnessDb, enabled = true))
        return 20 * log10(EvenLevel.gain(safe, known).toDouble())
    }

    @Test
    fun `a loud song goes down to the level and a quiet one stays as it is`() {
        for (loud in listOf(0.5, 3.0, 6.1, 6.9)) assertEquals(-loud, gainDb(loud), 0.01)
        for (quiet in listOf(0.0, -2.0, -9.0)) assertEquals(0.0, gainDb(quiet), 0.0)
    }

    @Test
    fun `a song nobody knows goes down as a usual one`() {
        assertEquals(-4.0, gainDb(DEFAULT_UNKNOWN_LOUDNESS_DB), 0.01)
        assertEquals(-4.0, gainDb(0.0, known = false), 0.01)
    }

    @Test
    fun `a song is heard as loud as the standard says`() {
        for (rate in listOf(44_100, 48_000, 96_000)) {
            // BS.1770: 997 Hz at full scale in one channel is -3.01 LUFS.
            val ear = EvenLevel.Ear(rate)
            repeat(rate * 2) { ear.hear(sin(2 * PI * 997.0 * it / rate)) }
            assertEquals("$rate", -3.01, EvenLevel.lufs(listOf(ear.power()))!!, 0.05)
        }
    }

    @Test
    fun `a silent part does not make a song softer`() {
        assertEquals(EvenLevel.lufs(listOf(0.02, 0.02))!!, EvenLevel.lufs(listOf(0.02, 0.0001, 0.02))!!, 1e-9)
        assertNull(EvenLevel.lufs(listOf(0.0, 0.0)))
    }

    @Test
    fun `a song has its level from its first sample and is listened to on both ways into it`() {
        val service = File(playback, "MusicService.kt").readText()
        val configure = service.substringAfter("audioSinkConfig: androidx.media3.exoplayer.audio.AudioSink.AudioSinkConfig,")
        assertTrue(configure.substringBefore("tapEncoding =").contains("levelStream(eqProcessor, audioSinkConfig)"))
        assertTrue(service.substringAfter("override fun onMediaItemTransition(").substringBefore("flushPendingOffloadEnable()").contains("hearOwnLoudness()"))
        assertTrue(File(playback, "CrossfadeEngine.kt").readText().contains("hearOwnLoudness()"))
        // The level of the song that plays never moves: what was heard is for its next time.
        assertTrue(File(playback, "OwnLoudness.kt").readText().contains("if (!heard.isNaN() && !sounding) loudnessHintCache[id] = heard"))
    }

    @Test
    fun `a DJ mix counts the level once`() {
        val levels = File(playback, "DjMixEngine.kt").readText().substringAfter("private fun MusicService.djMixLevels(").substringBefore("\n}\n")
        assertTrue(levels.contains("djMixLouderDb(outId, inId)?.let { it + level(inId) - level(outId) }"))
        assertTrue(levels.contains("if (it == unknown) it else it + level(id)"))
        assertTrue("a song nobody knows plays as a usual one", levels.contains("evenLevelDb(loudnessHintCache[it] ?: unknown)"))
    }
}
