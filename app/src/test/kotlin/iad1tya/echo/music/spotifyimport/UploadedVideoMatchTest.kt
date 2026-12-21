package iad1tya.echo.music.spotifyimport

import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Owner 2026-12-03 (beta40): «Alex Campos "Lenguaje de Amor" no aparece… complétala con lo que han publicado otros usuarios». Real
 * answers of 2026-12-03: its Apple track list and, per track, the YouTube Music videos of known length a search brings — the
 * artist's own channel uploads most tracks as videos titled «Lenguaje de Amor», users upload the others under the track's name.
 */
class UploadedVideoMatchTest {

    private val fixture by lazy {
        Json.parseToJsonElement(requireNotNull(javaClass.getResource("/apple_music/lenguaje_de_amor_alex_campos_mx.json")).readText()).jsonObject
    }

    private fun video(title: String, uploader: String, seconds: Int?) =
        SongItem(id = "v_$title$seconds", title = title, artists = listOf(Artist(uploader, null)), duration = seconds, thumbnail = "")

    private fun pickFor(track: String, extra: List<SongItem> = emptyList()): SongItem? {
        val ms = fixture["tracks"]!!.jsonArray.map { it.jsonObject }.first { it["title"]!!.jsonPrimitive.content == track }["ms"]!!
            .jsonPrimitive.content.toLong()
        val videos = fixture["searches"]!!.jsonArray.map { it.jsonObject }.first { it["track"]!!.jsonPrimitive.content == track }["videos"]!!
            .jsonArray.map { it.jsonObject }
            .map { video(it["title"]!!.jsonPrimitive.content, it["uploader"]!!.jsonPrimitive.content, it["seconds"]!!.jsonPrimitive.content.toInt()) }
        return UploadedVideoMatch.pick(track, listOf("Alex Campos"), "Lenguaje de Amor", ms, videos + extra, othersOf(track))
    }

    /** The lengths of the album's other tracks. */
    private fun othersOf(track: String) = fixture["tracks"]!!.jsonArray.map { it.jsonObject }
        .filter { it["title"]!!.jsonPrimitive.content != track }
        .map { it["ms"]!!.jsonPrimitive.content.toLong() }

    @Test
    fun `an upload titled as the album is never taken when another of its tracks is as long`() {
        // Review fix: «Eli» (238.2 s) and the title track (238.9 s); «Deseo» (222.6 s) and «Dije Adiós» (224.7 s). The artist's upload
        // titled «Lenguaje de Amor» of 239 s or 224 s could be either: the wrong song would play.
        val eli = video("Lenguaje de Amor", "Alex Campos", 239)
        assertNull(UploadedVideoMatch.pick("Eli", listOf("Alex Campos"), "Lenguaje de Amor", 238_227, listOf(eli), othersOf("Eli")))
        assertNull(
            "the title track's own upload is titled as the album too",
            UploadedVideoMatch.pick("Lenguaje de Amor", listOf("Alex Campos"), "Lenguaje de Amor", 238_867, listOf(eli), othersOf("Lenguaje de Amor")),
        )
        val deseo = video("Lenguaje de Amor", "Alex Campos", 224)
        assertNull(UploadedVideoMatch.pick("Deseo", listOf("Alex Campos"), "Lenguaje de Amor", 222_640, listOf(deseo), othersOf("Deseo")))
        // «Manos en Alto» (211.6 s): no other track within 3 s — its upload titled as the album is it.
        val manos = video("Lenguaje de Amor", "Alex Campos", 212)
        assertEquals(manos, UploadedVideoMatch.pick("Manos en Alto", listOf("Alex Campos"), "Lenguaje de Amor", 211_640, listOf(manos), othersOf("Manos en Alto")))
        // Two uploads titled as the album that both fit: which one is it is not sure.
        assertNull(
            UploadedVideoMatch.pick(
                "Manos en Alto", listOf("Alex Campos"), "Lenguaje de Amor", 211_640,
                listOf(manos, video("Lenguaje de Amor", "Alex Campos", 210)), othersOf("Manos en Alto"),
            ),
        )
    }

    @Test
    fun `the songs of «Lenguaje de Amor» come from its uploads, strictly`() {
        val found = fixture["tracks"]!!.jsonArray.map { it.jsonObject["title"]!!.jsonPrimitive.content }.filter { pickFor(it) != null }
        assertEquals(
            "8 of its 11 songs: the artist's uploads titled as the album, and users' uploads named after the song — not the title track: its " +
                "upload «Alex Campos - Lenguaje de amor» (237 s) may as well be «Eli» (238.2 s)",
            listOf("Conocerte Más", "Manos en Alto", "Tuyo Soy", "Deseo", "Es el Amor", "Eli", "Eco", "Mil Palabritas"),
            found,
        )
        assertNull("its official video runs 18 s longer than the song", pickFor("Dije Adiós"))
        assertNull("Fonseca's «Me Veo y Te Veo» is another song", pickFor("Me Veo y Te Veo"))
    }

    @Test
    fun `the artist's own upload goes first, never a tutorial, karaoke, cover or another length`() {
        // «Conocerte Más» (192 s): the artist's upload titled as the album (193 s) before a user's (198 s).
        val own = video("Lenguaje de Amor", "Alex Campos", 193)
        assertEquals(own, pickFor("Conocerte Más", listOf(own)))
        // Another track of the album uploaded the same way, but of another length: not this one.
        assertNull(
            UploadedVideoMatch.pick("Conocerte Más", listOf("Alex Campos"), "Lenguaje de Amor", 192_040, listOf(video("Lenguaje de Amor", "Alex Campos", 212))),
        )
        for (title in listOf("Conocerte más - Tutorial / Alex Campos", "Conocerte Más - Alex Campos (Karaoke)", "Conocerte Más (Cover) Alex Campos", "Conocerte Más Alex Campos En Vivo")) {
            assertNull(title, UploadedVideoMatch.pick("Conocerte Más", listOf("Alex Campos"), "Lenguaje de Amor", 192_040, listOf(video(title, "Someone", 193))))
        }
        assertNull("no length, no match", UploadedVideoMatch.pick("Conocerte Más", listOf("Alex Campos"), "Lenguaje de Amor", 192_040, listOf(video("Alex Campos - Conocerte Más", "Someone", null))))
    }

    @Test
    fun `a named upload of another recording is never taken`() {
        // Review fix (row 843): what the import's matching rejects as another recording is not taken from an upload either.
        for (title in listOf(
            "Alex Campos - Conocerte Más (Acústico)",
            "Conocerte Más (Remix) - Alex Campos",
            "Alex Campos - Conocerte Más (Piano Version)",
            "Conocerte Más - Alex Campos (Versión Orquestal)",
            "Alex Campos - Conocerte Más (Demo)",
            "Alex Campos - Conocerte Más (Extended Mix)",
            "Alex Campos - Conocerte Más (feat. Marcos Witt)",
        )) {
            assertNull(title, UploadedVideoMatch.pick("Conocerte Más", listOf("Alex Campos"), "Lenguaje de Amor", 192_040, listOf(video(title, "Someone", 193))))
        }
        // Review fix: an artist named with a version word is no other version — its name in the video title is not compared.
        for ((artist, song) in listOf("Electric Light Orchestra" to "Mr. Blue Sky", "The Piano Guys" to "Story of My Life", "Trans-Siberian Orchestra" to "Wizards in Winter")) {
            val upload = video("$artist - $song (Official Video)", "Someone", 303)
            assertEquals(artist, upload, UploadedVideoMatch.pick(song, listOf(artist), null, 302_000, listOf(upload)))
        }
        val remix = video("Electric Light Orchestra - Mr. Blue Sky (Remix)", "Someone", 303)
        assertNull("a remix stays another version", UploadedVideoMatch.pick("Mr. Blue Sky", listOf("Electric Light Orchestra"), null, 302_000, listOf(remix)))
        // A guest the track credits is no other recording.
        val withGuest = video("Alex Campos - Conocerte Más (feat. Marcos Witt)", "Someone", 193)
        assertEquals(withGuest, UploadedVideoMatch.pick("Conocerte Más (feat. Marcos Witt)", listOf("Alex Campos", "Marcos Witt"), null, 192_040, listOf(withGuest)))
    }

    @Test
    fun `a song of a live album takes the live upload, never the studio one`() {
        // Owner 2026-12-21: «si trae de Apple Music los en vivo, que los traiga en vivo… y no las versiones estudio».
        val studio = video("Tu Fidelidad", "Artista", 300)
        val live = video("Tu Fidelidad (En Vivo)", "Artista", 300)
        assertNull(UploadedVideoMatch.pick("Tu Fidelidad", listOf("Artista"), "Noche de Gloria (En Vivo)", 300_000, listOf(studio)))
        assertEquals(live, UploadedVideoMatch.pick("Tu Fidelidad", listOf("Artista"), "Noche de Gloria (En Vivo)", 300_000, listOf(studio, live)))
        assertEquals(studio, UploadedVideoMatch.pick("Tu Fidelidad", listOf("Artista"), "Mi Álbum", 300_000, listOf(studio, live)))
        // Review fix: a playlist song of that very release, its title without «(En Vivo)», is the track.
        val onRelease = SongItem(id = "v_release", title = "Tu Fidelidad", artists = listOf(Artist("Artista", null)), duration = 300, thumbnail = "",
            album = com.music.innertube.models.Album(name = "Noche de Gloria (En Vivo)", id = "MPREb_x"))
        assertEquals(onRelease, UploadedVideoMatch.pick("Tu Fidelidad", listOf("Artista"), "Noche de Gloria (En Vivo)", 300_000, listOf(onRelease)))
    }
}
