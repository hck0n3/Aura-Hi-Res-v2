package iad1tya.echo.music.viewmodels

import com.music.innertube.models.Album
import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import iad1tya.echo.music.spotify.models.SpotifySimpleArtist
import iad1tya.echo.music.spotify.models.SpotifyTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Owner 2026-12-03 («lo más rápido posible»): a track matched once costs no search again, also after a restart. */
class ListMatchCacheTest {

    private val song = SongItem(
        id = "abcDEF12345",
        title = "Billie Jean",
        artists = listOf(Artist("Michael Jackson", "UCx"), Artist("Guest\tName", null)),
        album = Album("Thriller", "MPREb_x"),
        duration = 294,
        musicVideoType = "MUSIC_VIDEO_TYPE_ATV",
        thumbnail = "https://lh3.googleusercontent.com/x",
        explicit = true,
    )

    @Test
    fun `a match survives a restart`() {
        val file = File.createTempFile("matches", ".tsv").apply { delete() }
        val first = ListMatchCache(file)
        first.load()
        first.put("sp:7J1uxwnxfQLu4APicE5Rnj", song)
        first.flush()
        val second = ListMatchCache(file)
        second.load()
        val read = second.get("sp:7J1uxwnxfQLu4APicE5Rnj")
        assertEquals(song.copy(artists = listOf(Artist("Michael Jackson", "UCx"), Artist("Guest Name", null))), read)
        file.delete()
    }

    @Test
    fun `the oldest matches go past the bound and a miss is only remembered for the process`() {
        val cache = ListMatchCache(null)
        repeat(ListMatchCache.MAX_ENTRIES + 5) { cache.put("k$it", song.copy(id = "v$it")) }
        assertNull(cache.get("k0"))
        assertEquals("v${ListMatchCache.MAX_ENTRIES + 4}", cache.get("k${ListMatchCache.MAX_ENTRIES + 4}")?.id)
        cache.markMissing("gone")
        assertTrue(cache.isMissing("gone"))
        cache.forgetMissing(listOf("gone"))
        assertFalse(cache.isMissing("gone"))
    }

    @Test
    fun `flushes running at once never leave a damaged or missing file`() {
        val file = File.createTempFile("matches", ".tsv").apply { delete() }
        val cache = ListMatchCache(file)
        cache.load()
        val threads = (0 until 8).map { t ->
            Thread {
                repeat(150) { i ->
                    cache.put("sp:t${t}x$i", song.copy(id = "v%02d%08d".format(t, i)))
                    cache.flush()
                }
            }
        }
        // A reader all along: once written, the file is always there and every line of it is whole.
        val damaged = java.util.concurrent.atomic.AtomicInteger()
        val reading = java.util.concurrent.atomic.AtomicBoolean(true)
        val reader = Thread {
            var seen = false
            while (reading.get()) {
                val text = runCatching { file.readText() }.getOrNull()
                if (text == null) {
                    if (seen) damaged.incrementAndGet()
                } else if (text.isNotEmpty()) {
                    seen = true
                    if (text.split('\n').any { ListMatchCache.decode(it) == null }) damaged.incrementAndGet()
                }
            }
        }
        reader.start()
        threads.forEach(Thread::start)
        threads.forEach(Thread::join)
        reading.set(false)
        reader.join()
        assertEquals(0, damaged.get())
        // Every put was followed by a flush, so the last write holds them all.
        val lines = file.readLines()
        assertEquals(8 * 150, lines.size)
        assertTrue(lines.all { ListMatchCache.decode(it) != null })
        assertFalse(File(file.parentFile, file.name + ".tmp").exists())
        val second = ListMatchCache(file)
        second.load()
        assertEquals("v0700000149", second.get("sp:t7x149")?.id)
        file.delete()
    }

    @Test
    fun `a damaged line is dropped, never read as another track's match`() {
        val good = ListMatchCache.encode("sp:7J1uxwnxfQLu4APicE5Rnj", song)
        assertEquals("abcDEF12345", ListMatchCache.decode(good)?.second?.id)
        val apple = ListMatchCache.encode("t:billie jean|michael jackson|293", song)
        assertEquals("t:billie jean|michael jackson|293", ListMatchCache.decode(apple)?.first)
        // Torn in the middle, two lines run together, a key or a video id that is not one.
        assertNull(ListMatchCache.decode(good.substring(0, good.length / 2)))
        assertNull(ListMatchCache.decode(good.substring(0, 30) + good))
        assertNull(ListMatchCache.decode(good.replaceFirst("sp:7J1uxwnxfQLu4APicE5Rnj", "Jean\tsp:7J1")))
        assertNull(ListMatchCache.decode(good.replaceFirst("abcDEF12345", "abcDEF1234")))
        assertNull(ListMatchCache.decode(good.replaceFirst("sp:", "xx:")))
        assertNull(ListMatchCache.decode(good.dropLast(1) + "7"))
        val file = File.createTempFile("matches", ".tsv")
        file.writeText(listOf(good, good.substring(0, 40), "garbage").joinToString("\n"))
        val cache = ListMatchCache(file)
        cache.load()
        assertEquals("abcDEF12345", cache.get("sp:7J1uxwnxfQLu4APicE5Rnj")?.id)
        file.delete()
    }

    @Test
    fun `a write that cannot replace the file keeps the old one and is tried again`() {
        val dir = File.createTempFile("matches", "").apply { delete(); mkdirs() }
        val target = File(dir, "matches.tsv").apply { mkdirs() }
        val inside = File(target, "keep").apply { writeText("x") }
        val cache = ListMatchCache(target)
        cache.load()
        cache.put("sp:7J1uxwnxfQLu4APicE5Rnj", song)
        cache.flush()
        assertTrue(inside.exists())
        assertFalse(File(dir, "matches.tsv.tmp").exists())
        target.deleteRecursively()
        cache.flush()
        assertTrue(target.isFile)
        assertEquals(1, target.readLines().size)
        dir.deleteRecursively()
    }

    @Test
    fun `a track found missing is looked for again once the mark expires`() {
        var now = 1_000L
        val cache = ListMatchCache(null) { now }
        cache.markMissing("gone")
        now += ListMatchCache.MISSING_FOR_MS - 1
        assertTrue(cache.isMissing("gone"))
        now += 1
        assertFalse(cache.isMissing("gone"))
        // Found missing again: a fresh mark, counted from then.
        cache.markMissing("gone")
        now += ListMatchCache.MISSING_FOR_MS / 2
        assertTrue(cache.isMissing("gone"))
    }

    @Test
    fun `a miss found with users' uploads is told apart, for every list, until it expires or is forgotten`() {
        var now = 1_000L
        val cache = ListMatchCache(null) { now }
        cache.markMissing("official")
        assertTrue(cache.isMissing("official"))
        assertFalse(cache.isMissingThorough("official", release = false))
        cache.markMissing("all", thorough = true)
        assertTrue(cache.isMissingThorough("all", release = false))
        // A later official-only search keeps it.
        cache.markMissing("all")
        assertTrue(cache.isMissingThorough("all", release = false))
        cache.forgetMissing(listOf("all"))
        assertFalse(cache.isMissingThorough("all", release = false))
        cache.markMissing("all", thorough = true)
        now += ListMatchCache.MISSING_FOR_MS
        // An official-only mark after the old one expired is not thorough.
        cache.markMissing("all")
        assertFalse(cache.isMissingThorough("all", release = false))
        // A playlist's search (no uploads titled as the album) does not count for a release; a release's counts for both.
        cache.markMissing("song", thorough = true)
        assertFalse(cache.isMissingThorough("song", release = true))
        cache.markMissing("song", thorough = true, release = true)
        assertTrue(cache.isMissingThorough("song", release = true))
        cache.markMissing("song", thorough = true)
        assertTrue(cache.isMissingThorough("song", release = true))
        assertTrue(cache.isMissingThorough("song", release = false))
    }

    @Test
    fun `a full cache stays under 2 MB on disk`() {
        // A YouTube Music thumbnail URL is ~130 characters (lh3.googleusercontent.com, measured on real search answers).
        val typical = SongItem(
            id = "abcDEF12345",
            title = "Don't Stop 'Til You Get Enough - Single Version",
            artists = listOf(Artist("Michael Jackson", "UCIqZ8kDm8WOiI1Nj3wS3cTQ"), Artist("Paul McCartney", "UCSu8bSnoJRZBZ2EGCZhQ5uQ")),
            album = Album("Off the Wall (Expanded Edition)", "MPREb_abcdefghijk"),
            duration = 365,
            musicVideoType = "MUSIC_VIDEO_TYPE_ATV",
            thumbnail = "https://lh3.googleusercontent.com/" + "x".repeat(83) + "=w544-h544-l90-rj",
            explicit = false,
        )
        val line = ListMatchCache.encode("sp:7J1uxwnxfQLu4APicE5Rnj", typical).toByteArray().size + 1
        assertTrue("line=$line", line.toLong() * ListMatchCache.MAX_ENTRIES < 2L * 1024 * 1024)
    }

    @Test
    fun `the same track is the same key in every list`() {
        val spotify = SpotifyTrack(id = "7J1uxwnxfQLu4APicE5Rnj", name = "Billie Jean")
        assertEquals("sp:7J1uxwnxfQLu4APicE5Rnj", ListMatchCache.keyOf(spotify))
        val apple = SpotifyTrack(name = "Billie Jean", artists = listOf(SpotifySimpleArtist(name = "Michael Jackson")), durationMs = 293_802)
        assertEquals(ListMatchCache.keyOf(apple), ListMatchCache.keyOf(apple.copy(name = "BILLIE JEAN")))
        assertEquals("t:billie jean|michael jackson|293", ListMatchCache.keyOf(apple))
    }
}
