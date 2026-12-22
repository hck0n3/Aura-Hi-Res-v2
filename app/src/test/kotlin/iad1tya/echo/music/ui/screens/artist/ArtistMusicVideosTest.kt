package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import com.music.innertube.pages.ArtistSection
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner-approved «Videos musicales»: YouTube Music's videos shelf with Apple Music's «Music Videos» joined in, each matched to its
 * official YouTube video, unmatched ones not shown, no video twice. The fixtures are REAL answers fetched on 2026-12-03: Coldplay's
 * Apple Music artist page (`music.apple.com/us/artist/coldplay/471744`, trimmed to its «Music Videos» and «More To See» shelves),
 * Juanes' (`artist_juanes_mx_shelves.html`) and YouTube Music video searches (`WEB_REMIX`, gl=US), copied below as they came.
 */
class ArtistMusicVideosTest {

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/apple_music/$name")) { "missing fixture $name" }.readText()

    /**
     * The items of each shelf of a real Apple page whose marker is [marker], through [ArtistMusicVideos.videoOf] — what
     * `AppleMusicArtistPage.parse` does with the «MusicVideos» one (that pass itself: `ArtistMusicVideosApplePageTest`).
     */
    private fun appleItems(html: String, marker: String): List<ArtistMusicVideos.AppleVideo?> {
        val raw = Regex("""<script[^>]*id="serialized-server-data"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(html)!!.groupValues[1]
        val sections = Json.parseToJsonElement(raw).jsonObject["data"]!!.jsonArray[0].jsonObject["data"]!!.jsonObject["sections"]!!.jsonArray
        return sections.map { it.jsonObject }
            .filter { it["id"]!!.jsonPrimitive.content.substringAfter(".marker.").substringBefore('-') == marker }
            .flatMap { section -> section["items"]!!.jsonArray.map { ArtistMusicVideos.videoOf(it as JsonObject) } }
    }

    private fun video(id: String, title: String, type: String, vararg artists: String) = SongItem(
        id = id,
        title = title,
        artists = artists.map { Artist(it, null) },
        musicVideoType = type,
        thumbnail = "",
    )

    private fun omv(id: String, title: String, vararg artists: String = arrayOf("Coldplay")) =
        video(id, title, "MUSIC_VIDEO_TYPE_OMV", *artists)

    private fun ugc(id: String, title: String, vararg artists: String) = video(id, title, "MUSIC_VIDEO_TYPE_UGC", *artists)

    // YouTube Music, «Coldplay ALL MY LOVE» (first 7 results).
    private val allMyLove = listOf(
        omv("pSeaHfkd3M8", "ALL MY LOVE"),
        omv("4NKhYkFAmUw", "ALL MY LOVE"),
        ugc("UV62pzlUDYM", "Dick Van Dyke - Coldplay - ALL MY LOVE", "Claudio Daniel Abuin"),
        omv("yKNxeF4KMsY", "Yellow"),
        ugc("m7jisCPoTlw", "Coldplay - All My Love (Dublin 2/9/2024)", "Michael Roach"),
        omv("k4V3Mo61fJM", "Fix You"),
        ugc("J6ANmVzQwUA", "Coldplay - All My Love | Lyric Video | Indo Subtitle", "Pop Paling Panas"),
    )

    // «Coldplay ALL MY LOVE (Directors' Cut)»: the director's cut is written «ALL MY LOVE» too.
    private val directorsCut = listOf(
        omv("o4OlL0OpbW8", "ALL MY LOVE"),
        omv("pSeaHfkd3M8", "ALL MY LOVE"),
        ugc("z9VjeKea5Do", "Coldplay - ALL MY LOVE (Official Video) (Directors' Cut) [VOICE VERSION]", "ASMR Converter"),
    )

    // «Coldplay WE PRAY (TINI Version)».
    private val wePrayTini = listOf(
        omv("VlSEIa1zubs", "WE PRAY (TINI Version)"),
        ugc("jh2XLeksKZw", "Coldplay - WE PRAY (TINI VERSION) (letra/lyrics)", "Latin Sounds"),
        omv("VZRevp5HlE4", "WE PRAY", "Coldplay", "Elyanna", "TINI", "Little Simz"),
    )

    // «Coldplay: The Zane Lowe Interview»: no official video of it.
    private val interview = listOf(
        ugc("6xt7nTuO85A", "Coldplay: The Moon Music Interview with Zane Lowe | Apple Music", "Coldplay"),
        omv("KxgqbOuXbs0", "Ed Sheeran - The Zane Lowe Interview 2025", "Ed Sheeran"),
    )

    @Test
    fun `an item of a real Apple Music Videos shelf is read, anything else is not`() {
        val videos = appleItems(fixture("artist_coldplay_us_music_videos.html"), "MusicVideos")
        assertEquals(12, videos.size)
        assertEquals(ArtistMusicVideos.AppleVideo("1786345535", "ALL MY LOVE (PNAU x Coldplay)", 2024), videos.first())
        assertEquals("ALL MY LOVE", videos[1]?.title)
        assertEquals("1758704343", videos.last()?.appleId)
        assertEquals("«More To See» holds a film and an upload, no music video", listOf(null, null), appleItems(fixture("artist_coldplay_us_music_videos.html"), "MoreToSee"))
        val juanes = appleItems(fixture("artist_juanes_mx_shelves.html"), "MusicVideos")
        assertEquals(listOf("6825733535", "6778616725"), juanes.map { it?.appleId })
        assertEquals(listOf(2026, 2026), juanes.map { it?.year })
    }

    @Test
    fun `the official video of the same title is the match, the first one YouTube Music lists`() {
        val apple = ArtistMusicVideos.AppleVideo("1784723409", "ALL MY LOVE", 2024)
        assertEquals("pSeaHfkd3M8", ArtistMusicVideos.pickMatch(apple, allMyLove, "Coldplay", null)?.id)
        val tini = ArtistMusicVideos.AppleVideo("1769497956", "WE PRAY (TINI Version)", 2024)
        assertEquals("VlSEIa1zubs", ArtistMusicVideos.pickMatch(tini, wePrayTini, "Coldplay", null)?.id)
    }

    @Test
    fun `a version only Apple names, a fan upload or another artist's video is no match`() {
        val cut = ArtistMusicVideos.AppleVideo("1783331052", "ALL MY LOVE (Directors' Cut)", 2024)
        assertNull("YouTube Music cannot tell it from the video", ArtistMusicVideos.pickMatch(cut, directorsCut, "Coldplay", null))
        val zane = ArtistMusicVideos.AppleVideo("1770921772", "Coldplay: The Zane Lowe Interview", 2024)
        assertNull(ArtistMusicVideos.pickMatch(zane, interview, "Coldplay", null))
        val lyric = ArtistMusicVideos.AppleVideo("1772049496", "ALL MY LOVE (Lyric Video)", 2024)
        assertNull(ArtistMusicVideos.pickMatch(lyric, allMyLove, "Coldplay", null))
        val unavailable = allMyLove.map { if (it.id == "pSeaHfkd3M8") it.copy(unavailable = true) else it }
        assertEquals("4NKhYkFAmUw", ArtistMusicVideos.pickMatch(ArtistMusicVideos.AppleVideo("1", "ALL MY LOVE", null), unavailable, "Coldplay", null)?.id)
    }

    @Test
    fun `the artist's channel id credits a video too`() {
        val byChannel = listOf(video("x", "Fix You", "MUSIC_VIDEO_TYPE_OMV").copy(artists = listOf(Artist("Coldplay (Official)", "UCchannel"))))
        val apple = ArtistMusicVideos.AppleVideo("2", "Fix You", null)
        assertEquals("x", ArtistMusicVideos.pickMatch(apple, byChannel, "Coldplay", "UCchannel")?.id)
        assertNull(ArtistMusicVideos.pickMatch(apple, byChannel, "Coldplay", null))
    }

    @Test
    fun `the title key leaves out the artist prefix and the official-video brackets only`() {
        assertEquals("all my love", ArtistMusicVideos.titleKey("Coldplay - ALL MY LOVE (Official Video)", "Coldplay"))
        assertEquals("la explosion", ArtistMusicVideos.titleKey("La Explosión [Video Oficial]", "Juanes"))
        assertEquals("we pray tini version", ArtistMusicVideos.titleKey("WE PRAY (TINI Version)", "Coldplay"))
        assertEquals("all my love directors cut", ArtistMusicVideos.titleKey("ALL MY LOVE (Directors' Cut)", "Coldplay"))
        assertEquals("dick van dyke coldplay all my love", ArtistMusicVideos.titleKey("Dick Van Dyke - Coldplay - ALL MY LOVE", "Coldplay"))
    }

    private val ytShelf = ArtistSection(
        title = "Vídeos",
        items = listOf(omv("V3IVdLo-2NM", "feelslikeimfallinginlove"), omv("yKNxeF4KMsY", "Yellow")),
        moreEndpoint = null,
    )
    private val live = ArtistSection(
        title = "Actuaciones en directo",
        // An official live video: since 2026-12-22 anyone's upload (UGC) leaves a live shelf too.
        items = listOf(video("live1", "Yellow (Live)", "MUSIC_VIDEO_TYPE_OMV", "Coldplay")),
        moreEndpoint = null,
    )

    @Test
    fun `the music videos shelf is YouTube Music's videos one, not its live performances`() {
        assertTrue(ArtistMusicVideos.isMusicVideosShelf(ytShelf))
        assertTrue(ArtistMusicVideos.isMusicVideosShelf(ytShelf.copy(title = "Videos oficiales")))
        assertTrue(ArtistMusicVideos.isMusicVideosShelf(ytShelf.copy(title = "Music videos")))
        assertFalse(ArtistMusicVideos.isMusicVideosShelf(live))
        assertFalse(ArtistMusicVideos.isMusicVideosShelf(live.copy(title = "Live videos")))
        assertFalse("no videos in it", ArtistMusicVideos.isMusicVideosShelf(ytShelf.copy(items = listOf(SongItem("s", "Song", emptyList(), thumbnail = "")))))
    }

    @Test
    fun `Apple's videos join YouTube Music's shelf after its own, without repeats, keeping its title`() {
        val apple = listOf(
            omv("pSeaHfkd3M8", "ALL MY LOVE"),
            omv("yKNxeF4KMsY", "Yellow"), // the same id as on the shelf
            omv("0ZYcBQR_fqY", "feelslikeimfallinginlove"), // the same title as on the shelf
            omv("VlSEIa1zubs", "WE PRAY (TINI Version)"),
        )
        val merged = ArtistMusicVideos.withAppleVideos(listOf(live, ytShelf), apple, "Coldplay", "Videos musicales")
        assertEquals(listOf("Actuaciones en directo", "Vídeos"), merged.map { it.title })
        assertEquals(listOf("V3IVdLo-2NM", "yKNxeF4KMsY", "pSeaHfkd3M8", "VlSEIa1zubs"), merged[1].items.map { it.id })
        assertSame(live, merged[0])
    }

    @Test
    fun `a video on any of the page's music videos shelves is not added again`() {
        val official = ArtistSection(title = "Videos oficiales", items = listOf(omv("pSeaHfkd3M8", "ALL MY LOVE")), moreEndpoint = null)
        val apple = listOf(omv("pSeaHfkd3M8", "ALL MY LOVE"), omv("4NKhYkFAmUw", "ALL MY LOVE"), omv("VlSEIa1zubs", "WE PRAY (TINI Version)"))
        val merged = ArtistMusicVideos.withAppleVideos(listOf(ytShelf, official), apple, "Coldplay", "Videos musicales")
        assertEquals(listOf("V3IVdLo-2NM", "yKNxeF4KMsY", "VlSEIa1zubs"), merged[0].items.map { it.id })
        assertSame(official, merged[1])
    }

    @Test
    fun `with no videos shelf on the page Apple's ones make a new one, and nothing to add changes nothing`() {
        val apple = listOf(omv("pSeaHfkd3M8", "ALL MY LOVE"))
        val merged = ArtistMusicVideos.withAppleVideos(listOf(live), apple, "Coldplay", "Videos musicales")
        assertEquals(listOf("Actuaciones en directo", "Videos musicales"), merged.map { it.title })
        assertEquals(listOf("pSeaHfkd3M8"), merged[1].items.map { it.id })
        val sections = listOf(live, ytShelf)
        assertSame(sections, ArtistMusicVideos.withAppleVideos(sections, emptyList(), "Coldplay", "Videos musicales"))
        assertSame(sections, ArtistMusicVideos.withAppleVideos(sections, listOf(omv("yKNxeF4KMsY", "Yellow")), "Coldplay", "Videos musicales"))
    }

    @Test
    fun `matching searches once per new title, skips what the shelf shows and reports an unanswered search`() = runBlocking {
        val apple = appleItems(fixture("artist_coldplay_us_music_videos.html"), "MusicVideos").filterNotNull()
        val asked = ArrayList<String>()
        val answers = mapOf(
            "Coldplay ALL MY LOVE" to allMyLove,
            "Coldplay ALL MY LOVE (Directors' Cut)" to directorsCut,
            "Coldplay WE PRAY (TINI Version)" to wePrayTini,
            "Coldplay Coldplay: The Zane Lowe Interview" to interview,
        )
        val progress = ArrayList<List<String>>()
        val resolved = ArtistMusicVideos.resolve(
            apple = apple,
            artistName = "Coldplay",
            artistChannelId = null,
            shownTitleKeys = setOf("we pray elyanna version"),
            search = { query -> asked.add(query); answers[query] ?: if (query.contains("Karate")) null else emptyList() },
            onFound = { found -> progress.add(found.map { it.id }) },
        )
        assertEquals(listOf("pSeaHfkd3M8", "VlSEIa1zubs"), resolved.videos.map { it.id })
        assertEquals(listOf(listOf("pSeaHfkd3M8"), listOf("pSeaHfkd3M8", "VlSEIa1zubs")), progress)
        assertFalse("«The Karate Kid» went unanswered", resolved.complete)
        assertTrue("the shelf already shows it", asked.none { it == "Coldplay WE PRAY (Elyanna Version)" })
        assertEquals("one search per Apple title", asked.size, asked.toSet().size)
        assertEquals(apple.map { ArtistMusicVideos.titleKey(it.title, "Coldplay") }.toSet().size - 1, asked.size)
    }

    @Test
    fun `a later run asks only what went unanswered, and keeps what was found`() = runBlocking {
        val apple = appleItems(fixture("artist_coldplay_us_music_videos.html"), "MusicVideos").filterNotNull()
        val answered = HashMap<String, SongItem?>()
        val answers = mapOf("Coldplay ALL MY LOVE" to allMyLove, "Coldplay WE PRAY (TINI Version)" to wePrayTini)
        val first = ArtistMusicVideos.resolve(
            apple, "Coldplay", null, emptySet(),
            search = { query -> if (query.contains("Karate")) null else answers[query] ?: emptyList() },
            answered = answered,
        )
        assertFalse(first.complete)
        val asked = ArrayList<String>()
        val second = ArtistMusicVideos.resolve(
            apple, "Coldplay", null, emptySet(),
            search = { query -> asked.add(query); listOf(omv("8vCD_lK_B1w", "The Karate Kid")) },
            answered = answered,
        )
        assertEquals(listOf("Coldplay The Karate Kid"), asked)
        assertTrue(second.complete)
        assertEquals(listOf("pSeaHfkd3M8", "8vCD_lK_B1w", "VlSEIa1zubs"), second.videos.map { it.id })
    }

    // ── Owner 2026-12-22: «solo videos oficiales, no quiero nada de video lyrics, ni otros videos que no sean oficiales». Real titles of
    // the artists' own videos shelves on YouTube Music (WEB_REMIX, gl=HN, 2026-12-22), every one `MUSIC_VIDEO_TYPE_OMV`. ──

    @Test
    fun `lyric videos, audio uploads, visualizers and instrumentals are no music videos, the artist's real videos are`() {
        listOf(
            "Light Of The World (Lyric Video)",
            "Lauren Daigle - Ego (Official Lyric Video)",
            "Lauren Daigle - “Silent Night” (Official Lyric Video)",
            "Tú Dices (Lyric Video)",
            "Natan El Profeta - Olvidarla (video lyric)",
            "Natan El Profeta - Quien Es Ese Hombre (Audio Oficial)",
            "Instrumental Oficial CHULETA",
            "Away In a Manger - Instrumental",
            "Mi Fe (Letra)",
            "Mi Fe - Video Con Letra",
            "Un Corazón | Socorro (Video Letra)",
            "Socorro | Video Letra",
            "Me Dijo (Video Lírico)",
            "Te Amo (Paroles)",
            "Cinta (Lirik)",
            "Al Taller del Maestro (Pista)",
            "Al Taller del Maestro - Playback",
            "You Say (8D Audio)",
            "You Say (Sped Up)",
            "Look Up Child (Official Teaser)",
            "Look Up Child - Behind The Scenes",
            "Yellow (Official Visualizer)",
            "Yellow [Official Audio]",
        ).forEach { assertFalse(it, ArtistMusicVideos.isOfficialVideo(omv("x", it))) }
        listOf(
            "Sleigh Ride (Official Video)",
            "Natan El Profeta ft. RL y Vanessa - Leyenda (Video Oficial)",
            "Light of the World (\"Behold\" Version)",
            "Be Okay (Live Acoustic)",
            "Natan El Profeta- Otro Planeta (Studio video)",
            "Trust in You",
            "Raro (con Natan el profeta)",
            "Vivo en Ti",
            "Vivir El Cielo (Remix) - Alex Campos & Evan Craft & Alex Zurdo | Video Oficial 2021",
            "Como el Color de la Sangre - Alex Campos | Versión acústica - Álbum Como en Casa",
        ).forEach { assertTrue(it, ArtistMusicVideos.isOfficialVideo(omv("x", it))) }
        assertFalse("anyone's upload", ArtistMusicVideos.isOfficialVideo(ugc("x", "Yellow", "Coldplay")))
    }

    @Test
    fun `the page's videos shelf keeps only the music videos, and a shelf of none goes`() {
        val shelf = ArtistSection(
            title = "Vídeos",
            items = listOf(omv("a", "Trust in You"), omv("b", "Trust In You (Lyric Video)"), omv("c", "You Say")),
            moreEndpoint = null,
        )
        val lyricsOnly = ArtistSection(title = "Videos", items = listOf(omv("d", "Loyal (Lyric Video)")), moreEndpoint = null)
        val merged = ArtistMusicVideos.withAppleVideos(listOf(live, shelf), listOf(omv("e", "Rescue (Lyric Video)")), "Lauren Daigle", "Videos musicales")
        assertEquals(listOf("a", "c"), merged[1].items.map { it.id })
        assertSame(live, merged[0])
        assertEquals(listOf(live), ArtistMusicVideos.withAppleVideos(listOf(live, lyricsOnly), emptyList(), "Lauren Daigle", "Videos musicales"))
        val liveShelf = ArtistSection(
            title = "Actuaciones en directo",
            items = listOf(omv("l1", "How Can It Be (Live)"), ugc("l2", "Lauren Daigle live in Dallas", "Fan")),
            moreEndpoint = null,
        )
        assertEquals("anyone's upload leaves the live shelf too", listOf("l1"),
            ArtistMusicVideos.withAppleVideos(listOf(liveShelf), emptyList(), "Lauren Daigle", "Videos musicales")[0].items.map { it.id })
        val songs = listOf(omv("s1", "Quien Es Ese Hombre (Audio Oficial)"), omv("s2", "Mi Fe"))
        assertFalse("a songs list is no videos list", ArtistMusicVideos.isVideosShelf("Canciones", songs))
        assertTrue(ArtistMusicVideos.isVideosShelf("Vídeos", songs))
        val song = SongItem("s", "Trust In You (Lyric Video)", emptyList(), thumbnail = "")
        assertEquals("a song that is no video stays", listOf(song), ArtistMusicVideos.officialOnly(listOf(song)))
    }

    @Test
    fun `a playlist of lyric videos leaves the page, every other playlist stays`() {
        fun list(id: String, title: String) = com.music.innertube.models.PlaylistItem(id, title, null, null, null, null, null, null)
        // Funky's «Listas de reproducción de Funky» on YouTube Music (2026-12-22).
        val lists = ArtistSection(
            title = "Listas de reproducción de Funky",
            items = listOf(list("p1", "Video Letras"), list("p2", "Videos Musicales"), list("p3", "(Paréntesis) Álbum"), list("p4", "Funky Music")),
            moreEndpoint = null,
        )
        assertEquals(listOf("p2", "p3", "p4"), ArtistMusicVideos.withAppleVideos(listOf(lists), emptyList(), "Funky", "Videos musicales")[0].items.map { it.id })
        assertTrue(ArtistMusicVideos.isLyricsList("Lauren Daigle Lyric Videos"))
        assertTrue(ArtistMusicVideos.isLyricsList("Videos con Letra"))
        assertFalse(ArtistMusicVideos.isLyricsList("Letras de Amor"))
        assertFalse(ArtistMusicVideos.isLyricsList("Videos Oficiales - FUNKY REWIND 2023"))
    }
}
