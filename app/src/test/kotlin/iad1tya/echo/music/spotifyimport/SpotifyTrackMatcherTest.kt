package iad1tya.echo.music.spotifyimport

import com.aura.migration.model.SourceTrack
import com.aura.migration.model.YtmCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Registry row 832 — the Spotify import only takes the song the track really is (owner 2026-11-24: «quiero que la sincronización
 * sea exacta»). The old 0.5 floor on SpotifyMapper.matchScore accepted another song of the same artist with the same duration and
 * the same title by any artist, and gave 0.8 to any non-Latin candidate.
 */
class SpotifyTrackMatcherTest {

    private fun src(title: String, vararg artists: String, durationMs: Long? = 200_000L) =
        SourceTrack(title = title, artists = artists.toList(), durationMs = durationMs)

    private fun cand(id: String, title: String, vararg artists: String, durationMs: Long? = 200_000L, isSong: Boolean = true) =
        id to YtmCandidate(videoId = id, title = title, artists = artists.toList(), durationMs = durationMs, isSong = isSong)

    @Test
    fun `the exact song is accepted`() {
        assertEquals(
            "a",
            SpotifyTrackMatcher.pick(src("Blinding Lights", "The Weeknd"), listOf(cand("a", "Blinding Lights", "The Weeknd"))),
        )
    }

    @Test
    fun `another song by the same artist with the same duration is rejected`() {
        assertNull(
            SpotifyTrackMatcher.pick(
                src("Blinding Lights", "The Weeknd"),
                listOf(cand("a", "Save Your Tears", "The Weeknd", durationMs = 201_000L)),
            ),
        )
    }

    @Test
    fun `a title with one word swapped is another song`() {
        assertNull(
            SpotifyTrackMatcher.pick(src("Love Me", "Artist"), listOf(cand("a", "Love You", "Artist", durationMs = 201_000L))),
        )
    }

    @Test
    fun `a title with extra words on one side still matches`() {
        assertEquals(
            "a",
            SpotifyTrackMatcher.pick(src("Se Le Ve", "Bad Bunny"), listOf(cand("a", "Se Le Ve (with Arcangel)", "Bad Bunny"))),
        )
        assertEquals(
            "b",
            SpotifyTrackMatcher.pick(
                src("夜に駆ける", "YOASOBI", durationMs = 261_000L),
                listOf(cand("b", "夜に駆ける (Yoru ni Kakeru)", "YOASOBI", durationMs = 261_000L)),
            ),
        )
    }

    @Test
    fun `the same title by a different artist is rejected`() {
        assertNull(
            SpotifyTrackMatcher.pick(
                src("Hello", "Adele", durationMs = 295_000L),
                listOf(cand("a", "Hello", "Lionel Richie", durationMs = 295_000L)),
            ),
        )
    }

    @Test
    fun `a non-Latin exact match is accepted`() {
        assertEquals(
            "a",
            SpotifyTrackMatcher.pick(src("좋은 날", "아이유", durationMs = 234_000L), listOf(cand("a", "좋은 날", "아이유", durationMs = 234_000L))),
        )
        assertEquals(
            "b",
            SpotifyTrackMatcher.pick(src("夜に駆ける", "YOASOBI", durationMs = 261_000L), listOf(cand("b", "夜に駆ける", "YOASOBI", durationMs = 261_000L))),
        )
    }

    @Test
    fun `a different non-Latin song by the same artist is rejected`() {
        assertNull(
            SpotifyTrackMatcher.pick(
                src("좋은 날", "아이유", durationMs = 234_000L),
                listOf(cand("a", "밤편지", "아이유", durationMs = 234_000L)),
            ),
        )
        assertNull(
            SpotifyTrackMatcher.pick(
                src("Кукла колдуна", "Король и Шут"),
                listOf(cand("a", "Лесник", "Король и Шут")),
            ),
        )
    }

    @Test
    fun `an empty normalized title or artist never matches`() {
        // Source side: nothing left after normalizing.
        assertNull(SpotifyTrackMatcher.pick(src("!!!", "Artist"), listOf(cand("a", "!!!", "Artist"))))
        assertNull(SpotifyTrackMatcher.pick(src("Song", "???"), listOf(cand("a", "Song", "???"))))
        assertNull(SpotifyTrackMatcher.pick(src("Song"), listOf(cand("a", "Song", "Artist"))))
        // Candidate side.
        assertNull(SpotifyTrackMatcher.pick(src("Song", "Artist"), listOf(cand("a", "★", "Artist"))))
        assertNull(SpotifyTrackMatcher.pick(src("Song", "Artist"), listOf(cand("a", "Song", "…"))))
    }

    @Test
    fun `the same recording uploaded twice is not ambiguity`() {
        assertEquals(
            "album",
            SpotifyTrackMatcher.pick(
                src("Blinding Lights", "The Weeknd"),
                listOf(
                    cand("album", "Blinding Lights", "The Weeknd", durationMs = 200_000L),
                    cand("single", "Blinding Lights", "The Weeknd", durationMs = 201_000L),
                ),
            ),
        )
    }

    @Test
    fun `two different versions too close to tell apart are rejected`() {
        // No duration on the source: both score the same, and they are 15 s apart (not the same recording).
        assertNull(
            SpotifyTrackMatcher.pick(
                src("Hello", "Adele", durationMs = null),
                listOf(
                    cand("a", "Hello", "Adele", durationMs = 295_000L),
                    cand("b", "Hello", "Adele", durationMs = 310_000L),
                ),
            ),
        )
    }

    @Test
    fun `a featured artist credited on only one side still matches`() {
        assertEquals(
            "a",
            SpotifyTrackMatcher.pick(
                src("Se Le Ve", "Bad Bunny", "Chencho Corleone"),
                listOf(cand("a", "Se Le Ve", "Chencho Corleone")),
            ),
        )
    }

    @Test
    fun `the right song wins over a same-artist neighbour`() {
        assertEquals(
            "right",
            SpotifyTrackMatcher.pick(
                src("Blinding Lights", "The Weeknd"),
                listOf(
                    cand("wrong", "Save Your Tears", "The Weeknd", durationMs = 200_000L),
                    cand("right", "Blinding Lights", "The Weeknd", durationMs = 200_000L),
                ),
            ),
        )
    }

    @Test
    fun `an artist whose name starts with a separator word still matches`() {
        // normalizeArtist empties «X Ambassadors» and «X Japan» (it cuts from a standalone «x»): they are compared whole.
        assertEquals(
            "a",
            SpotifyTrackMatcher.pick(src("Renegades", "X Ambassadors"), listOf(cand("a", "Renegades", "X Ambassadors"))),
        )
        assertNull(
            SpotifyTrackMatcher.pick(src("Renegades", "X Ambassadors"), listOf(cand("a", "Renegades", "X Japan"))),
        )
        assertEquals(
            "b",
            SpotifyTrackMatcher.pick(
                src("Unsung Hero", "X Ambassadors"),
                listOf(cand("a", "Unsung Hero", "X Japan"), cand("b", "Unsung Hero", "X Ambassadors")),
            ),
        )
    }

    // ---- Registry row 843: the pick must also be the same recording (RecordingMatcher, adapted from SongMirror) ----

    @Test
    fun `another recording of the same song is not the song`() {
        for (label in listOf("Piano", "Nightcore", "A Cappella", "Orchestral", "8D Audio", "Dub", "Live", "Remix", "Cover", "Sped Up")) {
            assertNull(label, SpotifyTrackMatcher.pick(src("A Song", "Artist"), listOf(cand("a", "A Song ($label)", "Artist"))))
        }
        assertNull(SpotifyTrackMatcher.pick(src("A Song (Live)", "Artist"), listOf(cand("a", "A Song", "Artist"))))
    }

    @Test
    fun `a tribute band is not the original artist`() {
        assertNull(
            SpotifyTrackMatcher.pick(src("Runaway", "AURORA", durationMs = 248_826L), listOf(cand("a", "Runaway", "AURORA Tribute Band", durationMs = 248_826L))),
        )
    }

    @Test
    fun `a guest the Spotify title credits must be on the YouTube song`() {
        assertNull(SpotifyTrackMatcher.pick(src("A Song (feat. Guest)", "Artist"), listOf(cand("a", "A Song", "Artist"))))
        assertEquals("a", SpotifyTrackMatcher.pick(src("A Song (feat. Guest)", "Artist"), listOf(cand("a", "A Song", "Artist", "Guest"))))
    }

    @Test
    fun `a remaster is the same song`() {
        assertEquals(
            "a",
            SpotifyTrackMatcher.pick(src("Elegia - 2015 Remaster", "New Order", durationMs = 293_000L), listOf(cand("a", "Elegia", "New Order", durationMs = 293_500L))),
        )
    }

    @Test
    fun `durations more than five seconds apart are different recordings`() {
        assertNull(SpotifyTrackMatcher.pick(src("A Song", "Artist"), listOf(cand("a", "A Song", "Artist", durationMs = 205_100L))))
        assertEquals("a", SpotifyTrackMatcher.pick(src("A Song", "Artist"), listOf(cand("a", "A Song", "Artist", durationMs = 202_400L))))
    }

    @Test
    fun `a rejected recording that outranks the song still counts for the margin`() {
        // The piano upload scores above the studio one (closer duration); the studio one is 3.5 s off. Never looser than row 832.
        assertNull(
            SpotifyTrackMatcher.pick(
                src("A Song", "Artist"),
                listOf(cand("piano", "A Song (Piano)", "Artist"), cand("studio", "A Song", "Artist", durationMs = 203_500L)),
            ),
        )
    }

    // Owner 2026-12-21: «si trae de Apple Music los en vivo, que los traiga en vivo a YouTube y no las versiones estudio».

    private fun onAlbum(title: String, album: String?, durationMs: Long = 300_000L) =
        SourceTrack(title = title, artists = listOf("Artista"), album = album, durationMs = durationMs)

    private fun candOn(id: String, title: String, album: String?, durationMs: Long = 300_000L) =
        id to YtmCandidate(videoId = id, title = title, artists = listOf("Artista"), album = album, durationMs = durationMs)

    @Test
    fun `a song of a live album whose title does not say so takes the live recording, not the studio one`() {
        val source = onAlbum("Tu Fidelidad", "Noche de Gloria (En Vivo)")
        assertEquals(
            "live",
            SpotifyTrackMatcher.pick(source, listOf(candOn("studio", "Tu Fidelidad", "Tu Fidelidad"), candOn("live", "Tu Fidelidad", "Noche de Gloria (En Vivo)"))),
        )
        assertEquals("titled live", SpotifyTrackMatcher.pick(source, listOf(candOn("titled live", "Tu Fidelidad (En Vivo)", null))))
        assertNull("the studio song alone is no match", SpotifyTrackMatcher.pick(source, listOf(candOn("studio", "Tu Fidelidad", "Tu Fidelidad"))))
    }

    @Test
    fun `a studio song never takes a live album's recording, and studio stays studio`() {
        val studio = onAlbum("Tu Fidelidad", "Tu Fidelidad")
        assertNull(SpotifyTrackMatcher.pick(studio, listOf(candOn("live", "Tu Fidelidad", "Noche de Gloria (En Vivo)"))))
        assertEquals("studio", SpotifyTrackMatcher.pick(studio, listOf(candOn("studio", "Tu Fidelidad", "Tu Fidelidad"))))
        assertEquals("no album", SpotifyTrackMatcher.pick(onAlbum("Tu Fidelidad", null), listOf(candOn("no album", "Tu Fidelidad", null))))
    }

    @Test
    fun `the same live release without its live words is still the live take`() {
        // Review fix: YouTube Music often files a live album's songs under the album title without «(En Vivo)».
        assertEquals(
            "same release",
            SpotifyTrackMatcher.pick(onAlbum("Tu Fidelidad", "Noche de Gloria (En Vivo)"), listOf(candOn("same release", "Tu Fidelidad", "Noche de Gloria"))),
        )
    }

    @Test
    fun `two concerts stay two recordings`() {
        // Review fix: a live take of another concert is never taken for this one, whichever side names it.
        assertNull(SpotifyTrackMatcher.pick(onAlbum("Eres - Live at Wembley", "Live at Wembley"), listOf(candOn("paris", "Eres", "Live in Paris"))))
        assertNull(SpotifyTrackMatcher.pick(onAlbum("Eres", "Live at Wembley"), listOf(candOn("paris", "Eres (Live in Paris)", null))))
        assertEquals("wembley", SpotifyTrackMatcher.pick(onAlbum("Eres - Live at Wembley", "Live at Wembley"), listOf(candOn("wembley", "Eres", "Live at Wembley"))))
    }

    @Test
    fun `titles and albums that only look live are studio`() {
        // Review fix: «Vivo en Ti», «Live Forever», «Live Once» are no live versions.
        for (text in listOf("Vivo en Ti", "Artista - Vivo en Ti", "Live Forever", "Oasis - Live Forever")) {
            assertEquals(text, false, SpotifyTrackMatcher.isLiveText(text))
        }
        for (album in listOf("Live Once", "Live Your Life", "Vivo")) assertEquals(album, false, SpotifyTrackMatcher.isLiveAlbum(album))
        for (album in listOf("Noche de Gloria (En Vivo)", "Live at Wembley", "Live in Paris", "Acústico Ao Vivo", "Live")) {
            assertEquals(album, true, SpotifyTrackMatcher.isLiveAlbum(album))
        }
    }

    @Test
    fun `a kept match is used only while it is not the other kind of recording`() {
        assertEquals(false, SpotifyTrackMatcher.sameKind("Tu Fidelidad", "Noche de Gloria (En Vivo)", "Tu Fidelidad", "Tu Fidelidad"))
        assertEquals(true, SpotifyTrackMatcher.sameKind("Tu Fidelidad", "Noche de Gloria (En Vivo)", "Tu Fidelidad", "Noche de Gloria"))
        assertEquals(true, SpotifyTrackMatcher.sameKind("Tu Fidelidad", "Noche de Gloria (En Vivo)", "Tu Fidelidad (En Vivo)", null))
        assertEquals(false, SpotifyTrackMatcher.sameKind("Tu Fidelidad", "Tu Fidelidad", "Tu Fidelidad", "Noche de Gloria (En Vivo)"))
        assertEquals(true, SpotifyTrackMatcher.sameKind("Tu Fidelidad", "Tu Fidelidad", "Tu Fidelidad", null))
        // Review fix (2026-12-21): a concert named after a studio album is not that album.
        assertEquals(false, SpotifyTrackMatcher.sameRelease("Derroche de Amor - el Concierto (En Vivo)", "Derroche de Amor"))
        // Apple's « - Single» tail is no other release: Alex Campos' «Más De Ti (En Vivo) - Single» is YouTube Music's «Más De Ti».
        assertEquals(true, SpotifyTrackMatcher.sameRelease("Más De Ti (En Vivo) - Single", "Más De Ti"))
        assertEquals(false, SpotifyTrackMatcher.sameKind("Tu Fidelidad", "Derroche de Amor - el Concierto (En Vivo)", "Tu Fidelidad", "Derroche de Amor"))
    }
}
