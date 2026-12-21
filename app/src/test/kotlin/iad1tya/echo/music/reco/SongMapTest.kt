package iad1tya.echo.music.reco

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 1907 (owner 2026-12-21: «3. Aprender tus secuencias», with his numbers). */
class SongMapTest {
    /** Two styles he never mixes: 40 sessions of 10 songs, one style each, an hour apart. */
    private fun twoStyles(): List<SongMap.Play> {
        val rnd = java.util.Random(7)
        val out = ArrayList<SongMap.Play>()
        var t = 0L
        repeat(40) { s ->
            val style = if (s % 2 == 0) "a" else "b"
            repeat(10) {
                t += 180_000
                out += SongMap.Play("$style${rnd.nextInt(30)}", t, 180_000)
            }
            t += 3_600_000
        }
        return out
    }

    @Test
    fun `a session ends after 20 minutes without listening`() {
        val plays = listOf(
            SongMap.Play("x", 200_000, 200_000),
            SongMap.Play("y", 400_000, 200_000),
            // Starts 20 min + 1 ms after «y» ended: a new session.
            SongMap.Play("z", 400_000 + SongMap.SESSION_GAP_MS + 1 + 100_000, 100_000),
        )
        val sessions = SongMap.sessions(plays.shuffled(java.util.Random(1)))
        assertEquals(listOf(listOf("x", "y"), listOf("z")), sessions.map { it.songs })
    }

    @Test
    fun `his 2000 most recent songs`() {
        val plays = (0 until 2_500).map { SongMap.Play("s$it", it * 1000L, 500) }
        val vocab = SongMap.vocabulary(plays)
        assertEquals(SongMap.MAX_SONGS, vocab.size)
        assertEquals("s2499", vocab.first())
        assertTrue("s499" !in vocab)
    }

    @Test
    fun `songs of the same sessions end up close, the others apart`() {
        val map = SongMap.train(twoStyles(), emptyList(), emptyMap())!!
        val a = map.songs.keys.filter { it.startsWith("a") }
        val b = map.songs.keys.filter { it.startsWith("b") }
        fun cos(x: String, y: String) = map.similarity(map.songs.getValue(x), y, null)!!
        val same = (a.flatMap { x -> a.filter { it != x }.map { cos(x, it) } } + b.flatMap { x -> b.filter { it != x }.map { cos(x, it) } }).average()
        val apart = a.flatMap { x -> b.map { cos(x, it) } }.average()
        assertTrue("same $same apart $apart", same - apart > 1.0)
        assertEquals(SongMap.DIM, map.songs.values.first().size)
    }

    @Test
    fun `a song he skipped in a session lands far from what he heard in it, even never heard`() {
        val plays = twoStyles()
        // «x» skipped in every style-a session, a few seconds after it started, never heard.
        val sessions = SongMap.sessions(plays)
        val skips = sessions.filter { s -> s.songs.first().startsWith("a") }.map { SongMap.Skip("x", it.fromMs + 5_000) }
        val map = SongMap.train(plays, skips, emptyMap())!!
        val x = map.songs.getValue("x")
        val toA = map.songs.keys.filter { it.startsWith("a") }.map { map.similarity(x, it, null)!! }.average()
        assertTrue("x to a: $toA", toA < 0.0)
    }

    @Test
    fun `a skip belongs to the nearest session within 20 minutes, also just before it starts`() {
        val sessions = listOf(SongMap.Session(listOf("a", "b"), 1_000_000, 2_000_000), SongMap.Session(listOf("c", "d"), 9_000_000, 9_500_000))
        val by = SongMap.skipSessions(
            sessions,
            listOf(
                SongMap.Skip("early", 1_000_000 - 60_000),
                SongMap.Skip("late", 9_500_000 + 60_000),
                SongMap.Skip("lost", 5_000_000),
            ),
        )
        assertEquals(listOf("early"), by[0])
        assertEquals(listOf("late"), by[1])
        assertEquals(2, by.size)
    }

    @Test
    fun `it stops when asked`() {
        assertNull(SongMap.train(twoStyles(), emptyList(), emptyMap(), shouldStop = { true }))
    }

    @Test
    fun `too little history trains nothing`() {
        assertNull(SongMap.train(twoStyles().take(30), emptyList(), emptyMap()))
    }

    @Test
    fun `a song it does not know is read through its artist`() {
        val plays = twoStyles()
        val artists = plays.associate { it.songId to if (it.songId.startsWith("a")) "artist a" else "artist b" }
        val map = SongMap.train(plays, emptyList(), artists)!!
        val q = map.query(listOf("a1" to null))!!
        val sameArtist = map.similarity(q, "new-song", "Artist A ")!!
        val otherArtist = map.similarity(q, "new-song", "artist b")!!
        assertTrue("$sameArtist vs $otherArtist", sameArtist > otherArtist)
        assertNull(map.similarity(q, "new-song", "nobody"))
        assertEquals(0.0, SongMap.ranks(-0.5), 0.0)
        assertEquals(SongMap.QUEUE_RANKS, SongMap.ranks(1.0), 0.0)
    }

    @Test
    fun `the file round-trips and a broken one is refused`() {
        val map = SongMap.train(twoStyles(), emptyList(), mapOf("a1" to "artist a"))!!
        val bytes = ByteArrayOutputStream().also { SongMap.encode(map, 123L, DataOutputStream(it)) }.toByteArray()
        val (at, back) = SongMap.decode(DataInputStream(ByteArrayInputStream(bytes)))!!
        assertEquals(123L, at)
        assertEquals(map.songs.keys, back.songs.keys)
        assertTrue(map.songs.getValue("a1").contentEquals(back.songs.getValue("a1")))
        assertEquals("artist a", back.artistOf["a1"])
        assertNull(SongMap.decode(DataInputStream(ByteArrayInputStream(ByteArray(8)))))
    }

    @Test
    fun `wired - trained by the sound worker, read once per batch, in the model, the backup and both resets`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        fun main(p: String) = File(root, "app/src/main/kotlin/com/music/echo/$p").readText()
        val worker = main("sound/SoundAnalysisWorker.kt")
        assertTrue(worker.contains("if (inputData.getString(KEY_MODE) == MODE_SONG_MAP) runSongMap() else run()"))
        // Its own work: charging only (no network needed), at night, never with the history paused, music playing, saver or heat.
        val schedule = worker.substringAfter("fun scheduleSongMap(context: Context) {").substringBefore("\n        }")
        assertTrue(schedule.contains(".setConstraints(Constraints.Builder().setRequiresCharging(true).build())"))
        assertTrue(!schedule.contains("NetworkType"))
        assertTrue(main("App.kt").contains("iad1tya.echo.music.sound.SoundAnalysisWorker.scheduleSongMap(this)"))
        val train = worker.substringAfter("private suspend fun runSongMap() {").substringBefore("\n    }\n")
        val checks = train.substringBefore("val database = ")
        for (rule in listOf(
            "[PauseListenHistoryKey] == true) return",
            "TimeOfDayTaste.bucketOf(java.time.LocalTime.now().hour) != 2) return",
            "if (audio?.isMusicActive == true) return",
            "if (pm?.isPowerSaveMode == true) return",
            ">= PowerManager.THERMAL_STATUS_SEVERE",
            "if (last in 1..now && now - last < SongMap.TRAIN_EVERY_MS) return",
        )) assertTrue(rule, checks.contains(rule))
        assertTrue(train.contains("shouldStop = { isStopped || audio?.isMusicActive == true }"))
        // A factory reset wins: nothing heard before it, and a training that read the old reset never writes.
        assertTrue(train.contains(".filter { it.timestamp >= from && !it.songId.isLocalMediaId() }"))
        assertTrue(train.contains("SongMap.store(ctx, trained, now, from)"))
        assertTrue(main("reco/SongMap.kt").contains("if (forgetBefore(context) != trainedFrom) return false"))
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("val songMap = if (!strictNoRepeat || keepOrder) null else runCatching {\n            withContext(Dispatchers.IO) { iad1tya.echo.music.reco.SongMap.current(this@MusicService) }"))
        assertTrue(service.contains("val mapLift = if (m == null || offGenre || offFaith || soft > 0.0) 0.0"))
        assertTrue(service.contains("- lift - hourLift - momentLift - soundLift).coerceAtLeast(0.0))\n            if (mapLift > 0.0) mapLifted++"))
        assertTrue(service.contains("QueueFeature.SEQUENCE to (mapSimilarity ?: 0.0), // Row 1907"))
        assertTrue(service.contains("QueueFeature.SEQUENCE to (sequence ?: 0.0),"))
        assertNotNull(QueueModel.Feature.entries.lastOrNull { it == QueueModel.Feature.SEQUENCE })
        assertEquals(QueueModel.Feature.entries.last(), QueueModel.Feature.SEQUENCE)
        assertTrue(main("ui/screens/settings/PrivacySettings.kt").contains("iad1tya.echo.music.reco.SongMap.clear(context)"))
        assertTrue(main("viewmodels/MyTasteViewModel.kt").contains("iad1tya.echo.music.reco.SongMap.reset("))
        assertTrue("song_map.bin" in iad1tya.echo.music.backup.LearnedBackup.FILES)
    }
}
