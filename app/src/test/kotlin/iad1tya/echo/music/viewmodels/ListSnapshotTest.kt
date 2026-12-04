package iad1tya.echo.music.viewmodels

import com.music.innertube.models.Album
import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import iad1tya.echo.music.spotify.models.SpotifySimpleAlbum
import iad1tya.echo.music.spotify.models.SpotifySimpleArtist
import iad1tya.echo.music.spotify.models.SpotifyTrack
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Owner 2026-12-04: a list loaded whole stays on the phone, and a change of its source only brings the difference. */
class ListSnapshotTest {

    private fun track(i: Int) = SpotifyTrack(
        id = "sp$i",
        name = "Track $i",
        artists = listOf(SpotifySimpleArtist(name = "Artist")),
        album = SpotifySimpleAlbum(name = "Album"),
        durationMs = 200_000 + i,
    )

    private fun song(i: Int) = SongItem(
        id = "abcdefghi${i % 10}${i % 10}",
        title = "Track $i",
        artists = listOf(Artist("Artist", "UCx")),
        album = Album("Album", "MPREb_x"),
        duration = 200,
        thumbnail = "https://lh3.googleusercontent.com/x",
    )

    @Test
    fun `a list kept survives encoding, missing tracks included`() {
        val snapshot = ListSnapshot(1_700_000_000_000, listOf(track(1), track(2), track(3)), listOf(song(1), null, song(3)))
        val text = ListSnapshot.encode("sp~-~abc", snapshot)
        assertEquals(snapshot, ListSnapshot.decode("sp~-~abc", text))
    }

    @Test
    fun `the settled missing tracks are kept, and a copy written before them has none`() {
        val snapshot = ListSnapshot(1L, listOf(track(1), track(2), track(3)), listOf(song(1), null, null), settled = listOf(2))
        val text = ListSnapshot.encode("sp~-~abc", snapshot)
        assertEquals(snapshot, ListSnapshot.decode("sp~-~abc", text))
        val older = text.replace(",\"settled\":[2]", "")
        check(older != text)
        assertEquals(emptyList<Int>(), ListSnapshot.decode("sp~-~abc", older)!!.settled)
        // An index that is no missing track is not read.
        val wrong = ListSnapshot.encode("sp~-~abc", snapshot.copy(settled = listOf(0, 2, 9)))
        assertEquals(listOf(2), ListSnapshot.decode("sp~-~abc", wrong)!!.settled)
    }

    @Test
    fun `another list, a cut text or an empty list is never read`() {
        val text = ListSnapshot.encode("sp~-~abc", ListSnapshot(1L, listOf(track(1)), listOf(song(1))))
        assertNull(ListSnapshot.decode("sp~-~other", text))
        assertNull(ListSnapshot.decode("sp~-~abc", text.dropLast(5)))
        assertNull(ListSnapshot.decode("sp~-~abc", ListSnapshot.encode("sp~-~abc", ListSnapshot(1L, emptyList(), emptyList()))))
        assertNull(ListSnapshot.decode("sp~-~abc", "garbage"))
    }

    @Test
    fun `unchanged tracks keep their row, new ones are looked for in place, removed ones go`() {
        val stored = listOf("a", "b", "c", "d")
        // «b» removed, «x» new between «a» and «c», «d» moved to the front.
        val fresh = listOf("d", "a", "x", "c")
        assertArrayEquals(intArrayOf(3, 0, -1, 2), ListSnapshot.carryOver(stored, fresh))
    }

    @Test
    fun `a track listed twice is matched to the kept copies in order`() {
        assertArrayEquals(intArrayOf(0, 2, -1), ListSnapshot.carryOver(listOf("a", "b", "a"), listOf("a", "a", "a")))
        assertArrayEquals(intArrayOf(), ListSnapshot.carryOver(listOf("a"), emptyList()))
    }
}
