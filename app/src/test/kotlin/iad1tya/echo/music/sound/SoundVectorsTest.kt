package iad1tya.echo.music.sound

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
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
    fun `a run plans heard, then liked, then the queue's candidates, never one already stored`() {
        val plan = SoundPlan.plan(listOf("h1", "h2", "k"), listOf("l1", "h1"), listOf("p1", "p2", "p3"), setOf("k"), max = 5)
        assertEquals(listOf("h1", "h2", "l1", "p1", "p2"), plan)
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
        SoundStore.clearTaste(log)
        assertEquals(emptyList<SoundVectors.Event>(), SoundStore.readTaste(log))

        val pending = File(dir, SoundStore.PENDING_FILE)
        SoundStore.addPending(pending, listOf("a", "b"))
        SoundStore.addPending(pending, listOf("c", "a"))
        assertEquals(listOf("c", "a", "b"), SoundStore.readPending(pending))
        SoundStore.removePending(pending, setOf("a"))
        assertEquals(listOf("c", "b"), SoundStore.readPending(pending))
        assertEquals(SoundStore.PENDING_CAP, SoundStore.pendingMerged(emptyList(), (0 until 1000).map { "x$it" }).size)

        val store = File(dir, SoundStore.FILE_NAME)
        SoundStore.writeEntries(store, listOf(entry("a", vec(200, 1), vec(480, 1))))
        assertEquals(listOf("a"), SoundStore.readEntries(store).map { it.id })
    }

    private fun <T> assertNotNullT(v: T?): T { assertNotNull(v); return v!! }
}
