package iad1tya.echo.music.sound

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1691 («Similitud por sonido»): the store, the sound taste and the lift, pure. */
class SoundVectorsTest {

    private fun vec(dim: Int, seed: Int): FloatArray {
        val r = java.util.Random(seed.toLong())
        return FloatArray(dim) { r.nextGaussian().toFloat() }
    }

    /** A song near [base] (same «sound»), with a little noise. */
    private fun near(base: FloatArray, seed: Int): FloatArray {
        val r = java.util.Random(seed.toLong())
        return FloatArray(base.size) { base[it] + 0.2f * r.nextGaussian().toFloat() }
    }

    private fun entry(id: String, m: FloatArray, e: FloatArray, at: Long = 0) =
        SoundVectors.Entry(id, at, byteArrayOf(1, 2, 3), SoundVectors.quantize(m), SoundVectors.quantize(e))

    @Test
    fun `quantised vectors keep their direction`() {
        val v = vec(480, 1)
        val q = SoundVectors.quantize(v)
        assertTrue(SoundVectors.cosine(v, q.toFloats()) > 0.999)
        assertArrayEquals(FloatArray(4), SoundVectors.quantize(FloatArray(4)).toFloats(), 0f)
    }

    @Test
    fun `the store file round-trips and a foreign file reads as empty`() {
        val list = (0 until 5).map { entry("id$it", vec(200, it), vec(480, 100 + it), at = it.toLong()) }
        val back = SoundVectors.decode(SoundVectors.encode(list))
        assertEquals(list.map { it.id }, back.map { it.id })
        assertArrayEquals(list[3].eat.data, back[3].eat.data)
        assertEquals(list[3].musicnn.scale, back[3].musicnn.scale, 0f)
        assertArrayEquals(byteArrayOf(1, 2, 3), back[0].tags)
        assertEquals(emptyList<SoundVectors.Entry>(), SoundVectors.decode("not a store".toByteArray()))
        assertEquals(emptyList<SoundVectors.Entry>(), SoundVectors.decode(SoundVectors.encode(list).copyOf(300)))
    }

    @Test
    fun `the store keeps the most recently used songs, at most the cap`() {
        val old = (0 until 4).map { entry("s$it", vec(200, it), vec(480, it), at = it.toLong()) }
        val merged = SoundVectors.merged(old, listOf(entry("new", vec(200, 9), vec(480, 9), at = 10), old[0].touched(11)), cap = 3)
        assertEquals(listOf("s0", "new", "s3"), merged.map { it.id })
        assertEquals(3000, SoundVectors.MAX_SONGS)
    }

    @Test
    fun `liked and skipped centroids score a candidate by how it sounds`() {
        val likedM = vec(200, 1); val likedE = vec(480, 2)
        val skipM = vec(200, 3); val skipE = vec(480, 4)
        val entries = ArrayList<SoundVectors.Entry>()
        val events = ArrayList<SoundVectors.Event>()
        for (i in 0 until 6) { entries += entry("L$i", near(likedM, 10 + i), near(likedE, 20 + i)); events += SoundVectors.Event("L$i", true) }
        for (i in 0 until 4) { entries += entry("S$i", near(skipM, 30 + i), near(skipE, 40 + i)); events += SoundVectors.Event("S$i", false) }
        entries += entry("candLike", near(likedM, 50), near(likedE, 51))
        entries += entry("candSkip", near(skipM, 52), near(skipE, 53))
        val index = SoundVectors.Index(entries)
        val taste = assertNotNullT(SoundVectors.taste(index, events))
        val good = SoundVectors.score(taste, index, "candLike")!!
        val bad = SoundVectors.score(taste, index, "candSkip")!!
        assertTrue("good $good", good > SoundVectors.SCORE_FULL)
        assertTrue("bad $bad", bad < 0.0)
        assertNull("unknown embedding gives no score", SoundVectors.score(taste, index, "nobody"))
        assertEquals(SoundVectors.QUEUE_RANKS, SoundVectors.ranks(good), 1e-9)
        assertEquals(0.0, SoundVectors.ranks(bad), 0.0)
        assertEquals(0.0, SoundVectors.ranks(null), 0.0)
        assertEquals(SoundVectors.QUEUE_RANKS / 2, SoundVectors.ranks(SoundVectors.SCORE_FULL / 2), 1e-9)
    }

    @Test
    fun `no taste until enough liked songs were analysed`() {
        val entries = (0 until 4).map { entry("L$it", vec(200, it), vec(480, it)) }
        val events = (0 until 6).map { SoundVectors.Event("L${it % 4}", true) } + SoundVectors.Event("missing", true)
        assertNull(SoundVectors.taste(SoundVectors.Index(entries), events))
    }

    @Test
    fun `top tags are the strongest, strongest first`() {
        assertArrayEquals(byteArrayOf(2, 0, 3), SoundVectors.topIndices(floatArrayOf(0.5f, 0.1f, 0.9f, 0.3f)))
    }

    @Test
    fun `a run plans heard or liked, then the queue's candidates, never one stored, failed or of his own files`() {
        val local: (String) -> Boolean = { it.startsWith("content://") || it.startsWith("aura-cloud://") }
        val plan = SoundPlan.plan(
            tasteNewestFirst = listOf("h1", "content://media/1", "h2", "k", "f"),
            pending = listOf("p1", "aura-cloud://x", "h1", "p2", "p3"),
            known = setOf("k"),
            blocked = setOf("f"),
            isLocal = local,
            max = 4,
        )
        assertEquals(listOf("h1", "h2", "p1", "p2"), plan)
    }

    @Test
    fun `a song that cannot be analysed waits 7 days, then 30, and leaves the list once analysed`() {
        val day = 24L * 60 * 60 * 1000
        val once = SoundPlan.withFailures(emptyList(), listOf("a"), 0L)
        assertEquals(7 * day, once.single().retryAtMs)
        assertEquals(setOf("a"), SoundPlan.blocked(once, 7 * day - 1))
        assertEquals(emptySet<String>(), SoundPlan.blocked(once, 7 * day))
        val twice = SoundPlan.withFailures(once, listOf("a"), 7 * day)
        assertEquals(2, twice.single().count)
        assertEquals(37 * day, twice.single().retryAtMs)
        assertEquals(emptyList<String>(), SoundPlan.withoutFailures(twice, setOf("a")).map { it.id })
        // The cap forgets the record tried longest ago.
        val capped = SoundPlan.withFailures(SoundPlan.withFailures(emptyList(), listOf("old"), 0L), listOf("new"), day, cap = 1)
        assertEquals(listOf("new"), capped.map { it.id })
        // The line format round-trips; a broken line is dropped.
        val f = twice.single()
        val back = SoundPlan.decodeFailure(SoundPlan.encodeFailure(f))!!
        assertEquals(listOf(f.id, f.count, f.retryAtMs), listOf(back.id, back.count, back.retryAtMs))
        assertNull(SoundPlan.decodeFailure("a\t0\t5"))
        assertNull(SoundPlan.decodeFailure("a\tx"))
    }

    @Test
    fun `on metered networks the clips stop at the day's budget, counted per local day`() {
        val day = SoundPlan.dayOf(1_000L, 0)
        assertEquals(day + 1, SoundPlan.dayOf(1_000L, 24 * 60 * 60 * 1000))
        assertEquals(0L, SoundPlan.usedOn(null, day))
        assertEquals(123L, SoundPlan.usedOn(SoundPlan.encodeUsed(day, 123L), day))
        assertEquals("another day starts at zero", 0L, SoundPlan.usedOn(SoundPlan.encodeUsed(day - 1, 123L), day))
        assertTrue(SoundPlan.fits(0L, SoundPlan.METERED_BYTES_PER_DAY))
        assertFalse(SoundPlan.fits(1L, SoundPlan.METERED_BYTES_PER_DAY))
        assertEquals(40L * 1024 * 1024, SoundPlan.METERED_BYTES_PER_DAY)
    }

    @Test
    fun `YouTube's verdict counts only right after a song that downloaded and analysed fine`() {
        assertFalse("timeout, refusals, a bad session: not the song", SoundPlan.songUnavailable(contentLevel = false, previousOk = true))
        assertFalse("the previous song did not prove the session", SoundPlan.songUnavailable(contentLevel = true, previousOk = false))
        assertTrue(SoundPlan.songUnavailable(contentLevel = true, previousOk = true))
    }

    @Test
    fun `every failed resolve online adds to the streak, verdicts included, an analysed song ends it, offline adds nothing`() {
        val s = SoundPlan.ResolveStreak()
        s.onSong(analysed = false, noResult = true, online = true)
        s.onSong(analysed = false, noResult = true, online = false)
        assertEquals("offline adds nothing", 1, s.inARow)
        s.onSong(analysed = false, noResult = false, online = true)
        assertEquals("another outcome leaves it", 1, s.inARow)
        s.onSong(analysed = true, noResult = false, online = true)
        assertEquals("an analysed song ends it", 0, s.inARow)
        // A verdict on the song (contentLevel) is a failed resolve too: a burst of UNPLAYABLE still stops after three.
        repeat(SoundPlan.MAX_RESOLVE_FAILURES_IN_A_ROW - 1) { s.onSong(analysed = false, noResult = true, online = true) }
        assertFalse(s.stop)
        s.onSong(analysed = false, noResult = true, online = true)
        assertTrue(s.stop)
        assertEquals(3, SoundPlan.MAX_RESOLVE_FAILURES_IN_A_ROW)
    }

    @Test
    fun `three stalled downloads in a row stop the run, offline ones count nothing`() {
        val s = SoundPlan.ResolveStreak()
        repeat(2) { s.onSong(analysed = false, noResult = true, online = true) }
        s.onSong(analysed = false, noResult = true, online = false)
        assertFalse(s.stop)
        s.onSong(analysed = false, noResult = true, online = true)
        assertTrue(s.stop)
    }

    @Test
    fun `with the list full of old records, a new soft record survives, reaches three and blocks`() {
        val day = 24L * 60 * 60 * 1000
        val now = 100 * day
        var f = (0 until SoundPlan.FAILED_CAP).map { SoundPlan.Failure("old$it", 1, now + 5 * day - it, atMs = now - 2 * day - it) }
        for (run in 0 until SoundPlan.SOFT_ATTEMPTS_MAX) {
            f = SoundPlan.withSoftAttempts(f, listOf("new"), now + run * day)
            assertEquals(SoundPlan.FAILED_CAP, f.size)
            assertTrue("run $run", f.any { it.id == "new" })
        }
        val rec = f.single { it.id == "new" }
        assertEquals(1, rec.count)
        assertEquals(setOf("new"), SoundPlan.blocked(f, now + 2 * day).intersect(setOf("new")))
        // A soft record is never blocked by itself and is planned last.
        val soft = SoundPlan.withSoftAttempts(emptyList(), listOf("x"), now)
        assertFalse("x" in SoundPlan.blocked(soft, now))
        assertEquals(setOf("x"), SoundPlan.softAttempted(soft, now))
    }

    @Test
    fun `records past their retry whose song nothing plans any more are pruned`() {
        val late = 10L + SoundPlan.FORGET_AFTER_MS + 1
        val f = listOf(
            SoundPlan.Failure("gone", 1, 10L),
            SoundPlan.Failure("waiting", 1, 10L),
            SoundPlan.Failure("blocked", 1, late + 100L),
        )
        assertEquals(listOf("waiting", "blocked"), SoundPlan.pruned(f, late, setOf("waiting")).map { it.id })
        // A queue-only song dropped from the waiting list keeps its counts until it has gone untouched for FORGET_AFTER_MS.
        val day = 24L * 60 * 60 * 1000
        val hard = SoundPlan.withFailures(emptyList(), listOf("q"), 0L)
        assertEquals(listOf("q"), SoundPlan.pruned(hard, 8 * day, emptySet()).map { it.id })
        assertEquals(emptyList<String>(), SoundPlan.pruned(hard, SoundPlan.FORGET_AFTER_MS + 1, emptySet()).map { it.id })
        // The last-tried time rides in the line; an older line rebuilds it from its retry date.
        val r = SoundPlan.decodeFailure(SoundPlan.encodeFailure(SoundPlan.Failure("a", 1, 9L, 2, atMs = 7L)))!!
        assertEquals(listOf(1L, 9L, 2L, 7L), listOf(r.count.toLong(), r.retryAtMs, r.soft.toLong(), r.atMs))
        assertEquals(9 * day, SoundPlan.decodeFailure("a\t1\t${9 * day}\t2")!!.atMs)
        assertEquals(9 * day - SoundPlan.RETRY_FIRST_MS, SoundPlan.decodeFailure("a\t1\t${9 * day}\t0")!!.atMs)
        assertEquals("a damaged time stays within 0 and the retry date", 0L, SoundPlan.decodeFailure("a\t1\t5\t0\t-99")!!.atMs)
        assertEquals(40 * day - SoundPlan.RETRY_AGAIN_MS, SoundPlan.decodeFailure("a\t2\t${40 * day}")!!.atMs)
        assertEquals(5L, SoundPlan.decodeFailure("a\t0\t5\t1")!!.atMs)
        // So an old file full of hard records never pushes out a soft record written now.
        val old = (1..3).map { SoundPlan.decodeFailure("o$it\t1\t${10 * day}")!! }
        val now = 5 * day
        val withSoft = SoundPlan.withSoftAttempts(old, listOf("new"), now, cap = 3)
        assertTrue("new" in withSoft.map { it.id })
        // Over the cap, a record still blocking its song outlives a more recently tried one that no longer blocks anything.
        val mixed = listOf(SoundPlan.Failure("blocking", 2, 40 * day, atMs = 10 * day), SoundPlan.Failure("free", 1, 20 * day, atMs = 13 * day))
        assertEquals(listOf("new2", "blocking"), SoundPlan.withSoftAttempts(mixed, listOf("new2"), 21 * day, cap = 2).map { it.id })
    }

    @Test
    fun `a song without a result gets a soft attempt, goes last, and the third makes it failed`() {
        val day = 24L * 60 * 60 * 1000
        var f = SoundPlan.withSoftAttempts(emptyList(), listOf("s"), 0L)
        assertEquals(1, f.single().soft)
        assertEquals("not blocked yet", emptySet<String>(), SoundPlan.blocked(f, 0L))
        assertEquals(setOf("s"), SoundPlan.softAttempted(f, 0L))
        val back = SoundPlan.decodeFailure(SoundPlan.encodeFailure(f.single()))!!
        assertEquals(listOf("s", 0, 0L, 1), listOf(back.id, back.count, back.retryAtMs, back.soft))
        f = SoundPlan.withSoftAttempts(f, listOf("s"), day)
        assertEquals(2, f.single().soft)
        f = SoundPlan.withSoftAttempts(f, listOf("s"), 2 * day)
        assertEquals("the third: failed, 7 days", 1, f.single().count)
        assertEquals(0, f.single().soft)
        assertEquals(9 * day, f.single().retryAtMs)
        assertEquals(setOf("s"), SoundPlan.blocked(f, 2 * day))
        // Three more after the block: the second failure, 30 days.
        repeat(SoundPlan.SOFT_ATTEMPTS_MAX) { f = SoundPlan.withSoftAttempts(f, listOf("s"), 10 * day) }
        assertEquals(2, f.single().count)
        assertEquals(40 * day, f.single().retryAtMs)
        // An analysed song forgets it.
        assertTrue(SoundPlan.withoutFailures(f, setOf("s")).isEmpty())
        // Plan: soft-tried songs after every untried one.
        val plan = SoundPlan.plan(
            tasteNewestFirst = listOf("t1", "s1"),
            pending = listOf("p1", "s2", "p2"),
            known = emptySet(),
            blocked = emptySet(),
            isLocal = { false },
            max = 4,
            softTried = setOf("s1", "s2"),
        )
        assertEquals(listOf("t1", "p1", "p2", "s1"), plan)
        // The old 3-field line still reads.
        assertEquals(0, SoundPlan.decodeFailure("a\t1\t5")!!.soft)
    }

    @Test
    fun `a vector with NaN or infinity is not usable`() {
        assertTrue(SoundVectors.finite(floatArrayOf(0f, -1f, 3f)))
        assertFalse(SoundVectors.finite(floatArrayOf(0f, Float.NaN)))
        assertFalse(SoundVectors.finite(floatArrayOf(Float.POSITIVE_INFINITY)))
    }

    @Test
    fun `clearing the history deletes every sound file, and a run that read before it writes nothing back`() {
        val dir = Files.createTempDirectory("aura-sound-clear").toFile().also { it.deleteOnExit() }
        val store = File(dir, SoundStore.FILE_NAME)
        val failed = File(dir, SoundStore.FAILED_FILE)
        val pending = File(dir, SoundStore.PENDING_FILE)
        val log = File(dir, SoundStore.TASTE_FILE)
        SoundStore.writeEntries(store, listOf(entry("a", vec(200, 1), vec(480, 1))))
        SoundStore.addPending(pending, listOf("p"))
        SoundStore.appendTaste(log, listOf(SoundVectors.Event("a", true)), 1L)
        val gen = SoundStore.generation()
        SoundStore.writeFailuresIf(failed, SoundPlan.withFailures(emptyList(), listOf("x"), 0L), gen)
        assertTrue(failed.isFile)
        SoundStore.clear(log, store, pending, failed)
        for (f in listOf(store, failed, pending, log)) assertFalse(f.name, f.exists())
        assertFalse(SoundStore.writeEntriesIf(store, listOf(entry("a", vec(200, 1), vec(480, 1))), gen))
        SoundStore.writeFailuresIf(failed, SoundPlan.withFailures(emptyList(), listOf("x"), 0L), gen)
        SoundStore.addPending(pending, listOf("q"))
        SoundStore.removePending(pending, setOf("q"), gen)
        assertFalse(store.exists())
        assertFalse(failed.exists())
        assertEquals(listOf("q"), SoundStore.readPending(pending))
        assertTrue(SoundStore.writeEntriesIf(store, emptyList(), SoundStore.generation()))
    }

    @Test
    fun `only the first seconds are fetched`() {
        // 160 kbps: 50 s = 1 000 000 bytes, a quarter more, plus the header slack.
        assertEquals(SoundPlan.HEADER_SLACK_BYTES + 1_250_000L, SoundPlan.prefixBytes(9_000_000L, 200, 160_000))
        assertEquals(500_000L, SoundPlan.prefixBytes(500_000L, 200, 160_000))
        assertEquals(SoundPlan.HEADER_SLACK_BYTES + 1_250_000L, SoundPlan.prefixBytes(4_000_000L, 200, null))
        assertEquals(SoundPlan.FALLBACK_BYTES, SoundPlan.prefixBytes(9_000_000L, null, 0))
        assertNull(SoundPlan.prefixBytes(null, null, null))
    }

    @Test
    fun `taste log and pending list keep their caps and order`() {
        val dir = Files.createTempDirectory("aura-sound").toFile().also { it.deleteOnExit() }
        val log = File(dir, SoundStore.TASTE_FILE)
        SoundStore.appendTaste(log, (0 until SoundStore.TASTE_CAP + 5).map { SoundVectors.Event("s$it", it % 2 == 0) }, 1L)
        val back = SoundStore.readTaste(log)
        assertEquals(SoundStore.TASTE_CAP, back.size)
        assertEquals(SoundVectors.Event("s${SoundStore.TASTE_CAP + 4}", true), back.last())
        assertNull(SoundStore.decodeEvent("x\tQ\t1"))
        SoundStore.clear(log)
        assertEquals(emptyList<SoundVectors.Event>(), SoundStore.readTaste(log))

        val pending = File(dir, SoundStore.PENDING_FILE)
        SoundStore.addPending(pending, listOf("a", "b"))
        SoundStore.addPending(pending, listOf("c", "a"))
        assertEquals(listOf("c", "a", "b"), SoundStore.readPending(pending))
        SoundStore.removePending(pending, setOf("a"), SoundStore.generation())
        assertEquals(listOf("c", "b"), SoundStore.readPending(pending))
        assertEquals(SoundStore.PENDING_CAP, SoundStore.pendingMerged(emptyList(), (0 until 1000).map { "x$it" }).size)

        val store = File(dir, SoundStore.FILE_NAME)
        SoundStore.writeEntries(store, listOf(entry("a", vec(200, 1), vec(480, 1))))
        assertEquals(listOf("a"), SoundStore.readEntries(store).map { it.id })
    }

    private fun <T> assertNotNullT(v: T?): T { assertNotNull(v); return v!! }
}
