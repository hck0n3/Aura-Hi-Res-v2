package iad1tya.echo.music.ui.newui

import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.ui.screens.artist.ArtistThisIs
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 979 — owner 2026-12-06: «El estilo que le diste a las playlist de aparece en no me gusta esas no las toques devuelve
 * su estilo. El estilo que quiero que cambies es de las listas que crearé yo o que tengo creadas y el estilo donde dice listas
 * creadas por el artista pero solo [las] que vienen de YouTube o YouTube Music … como este estilo que las genera TIDAL». Which
 * lists wear the «marco», «Aparece en» back to YouTube's artwork (phone, wide search and TV), the frame's colour and ink, and the
 * wiring (source guards: no Android SDK in the unit job).
 */
class AuraFramedCoverGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun list(id: String, browseId: String? = null, editable: Boolean = true, thumb: String? = null) =
        PlaylistEntity(id = id, name = "Mi lista", browseId = browseId, isEditable = editable, thumbnailUrl = thumb)

    private fun ytList(id: String, editable: Boolean = false, thumbnail: String? = "https://lh3.googleusercontent.com/a=w544") =
        PlaylistItem(
            id = id, title = "Lista", author = null, songCountText = null, thumbnail = thumbnail,
            playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null, isEditable = editable,
        )

    @Test
    fun `the user's own lists with a cover from YouTube wear the frame`() {
        val youtubeArt = listOf(
            null,
            "https://lh3.googleusercontent.com/abc=w544-h544",
            "https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg",
            "https://yt3.ggpht.com/abc=s576",
        )
        for (thumb in youtubeArt) {
            val cover = auraGeneratedCoverFor(list("LPabcdefgh", thumb = thumb))
            assertEquals(thumb.toString(), AuraCoverOrigin.Frame, cover?.origin)
            assertEquals("Mi lista", cover?.title)
        }
        // A list linked to YouTube takes its colour from the YouTube id: the library and its online page draw the same frame.
        assertEquals("PLabc", auraGeneratedCoverFor(list("LPabcdefgh", browseId = "PLabc"))?.frameKey)
        assertEquals("PLabc", auraGeneratedCoverFor(ytList("VLPLabc", editable = true))?.frameKey)
        assertEquals("LPabcdefgh", auraGeneratedCoverFor(list("LPabcdefgh"))?.frameKey)
        assertEquals(AuraCoverOrigin.Frame, auraGeneratedCoverFor(ytList("PLmine", editable = true))?.origin)
        // Row 1236 review: only a picture of the list's own may be cut as a YouTube collage; without one, its first song's never.
        assertEquals(false, auraGeneratedCoverFor(list("LPabcdefgh"))?.ownArt)
        assertEquals(true, auraGeneratedCoverFor(list("LPabcdefgh", thumb = "https://lh3.googleusercontent.com/abc=w544-h544"))?.ownArt)
        assertEquals(true, auraGeneratedCoverFor(ytList("PLmine", editable = true))?.ownArt)
    }

    @Test
    fun `everything else keeps its own cover or row 961's`() {
        AuraSavedLists.marks = AuraListMarks()
        // Row 1002: someone else's list saved in the library wears the frame too; Aura's lists and a saved YouTube Music mix
        // keep their origin (drawn as the frame as well, AuraGeneratedArt).
        assertEquals(AuraCoverOrigin.Frame, auraGeneratedCoverFor(list("LPabcdefgh", browseId = "PLtheirs", editable = false))?.origin)
        // Row 1005: a cover uploaded by hand stays bare, whoever uploaded it (Aura cannot tell the creator's from the user's ✎).
        assertNull(auraGeneratedCoverFor(list("LPabcdefgh", browseId = "PLtheirs", editable = false, thumb = "https://yt3.ggpht.com/studio_square_thumbnail/x")))
        assertEquals(AuraCoverOrigin.Aura, auraGeneratedCoverFor(list(PlaylistEntity.generateAuraPlaylistId()))?.origin)
        assertEquals(AuraCoverOrigin.Aura, auraGeneratedCoverFor(list("AURA_WEEKLY", editable = false))?.origin)
        assertEquals(AuraCoverOrigin.YouTubeMusic, auraGeneratedCoverFor(list("LPabcdefgh", browseId = "RDCLAK5uy_x"))?.origin)
        // The automatic and imported lists (row 458's mosaic), even when editable.
        for (id in listOf(
            PlaylistEntity.LIKED_PLAYLIST_ID, PlaylistEntity.DOWNLOADED_PLAYLIST_ID, "SPOTIFY_LIKED_SONGS", "SPOTIFY_PLAYLIST_37i9dQ",
            "AURA_AI_RECS",
        )) {
            assertNotEquals(id, AuraCoverOrigin.Frame, auraGeneratedCoverFor(list(id))?.origin)
        }
        // A cover the user chose (✎: a local crop or a YouTube upload), a Spotify or Apple artwork.
        for (thumb in listOf(
            "content://com.echomusic.music.provider/playlist_covers/LPabcdefgh.jpg",
            "https://yt3.ggpht.com/studio_square_thumbnail/x",
            "https://i.scdn.co/image/ab67706c0000da84",
            "https://mosaic.scdn.co/640/ab67616d0000b273",
            "https://is1-ssl.mzstatic.com/image/thumb/x/600x600bb.jpg",
            "file:///data/user/0/x.jpg",
        )) {
            assertNull(thumb, auraGeneratedCoverFor(list("LPabcdefgh", thumb = thumb)))
        }
        // Online: the account's own lists (editable), never Liked Music nor its own upload; row 1005: a community list too.
        assertEquals(AuraCoverOrigin.Frame, auraGeneratedCoverFor(ytList("PLtheirs"))?.origin)
        assertNull(auraGeneratedCoverFor(ytList("LM", editable = true)))
        assertNull(auraGeneratedCoverFor(ytList("VLLM", editable = true)))
        assertNull(auraGeneratedCoverFor(ytList("PLmine", editable = true, thumbnail = "https://yt3.ggpht.com/studio_square_thumbnail/x")))
        assertEquals(AuraCoverOrigin.YouTubeMusic, auraGeneratedCoverFor(ytList("RDCLAK5uy_x", editable = true))?.origin)
    }

    @Test
    fun `on an artist's page, Aparece en and the artist's playlists wear the frame`() {
        AuraSavedLists.marks = AuraListMarks()
        val mix = ytList("RDCLAK5uy_editorial")
        val own = ytList("PLartist")
        val included = ArtistLists.tile(ArtistLists.spotifyKey("37i9dQZF1DZ06evO4tYhX2")!!, "Se incluye", "Spotify", "https://i.scdn.co/image/x")
        val thisIs = ytList(ArtistThisIs.ID_PREFIX + "37i9dQZF1DZ06evO4tYhX2", thumbnail = "https://i.scdn.co/image/y")
        val apple = ArtistLists.tile(
            ArtistLists.appleKey(ArtistLists.Kind.APPLE_PLAYLIST, "us", "pl.123")!!, "Esenciales", "Apple Music", "https://is1-ssl.mzstatic.com/x",
        )
        for (title in listOf("Aparece en", "Featured on", "Appears on")) {
            val guest = ArtistSection(title, listOf(mix, own, included), null)
            assertEquals(title, AuraArtistShelfKind.Guest, auraArtistShelfKind(guest))
            // Row 1002 (owner: «Aparece en» → «Con marco también»), reversing row 979's «leave it alone».
            assertEquals(title, AuraCoverOrigin.Frame, auraArtistShelfCover(mix, AuraArtistShelfKind.Guest)?.origin)
            assertEquals(title, AuraCoverOrigin.Frame, auraArtistShelfCover(own, AuraArtistShelfKind.Guest)?.origin)
            // Row 1004 (owner 2026-12-07): Spotify's «Se incluye en» lists too.
            assertEquals(title, AuraCoverOrigin.Frame, auraArtistShelfCover(included, AuraArtistShelfKind.Guest)?.origin)
            assertNull("$title: Apple's tiles keep theirs", auraArtistShelfCover(apple, AuraArtistShelfKind.Guest))
        }
        assertEquals(AuraCoverOrigin.YouTubeMusic, auraGeneratedCoverFor(mix)?.origin)
        // In a language the guest title is not matched in, YouTube Music's own lists (and none of the artist's) still say «Aparece en».
        val unmatched = ArtistSection("Présent sur", listOf(mix, ytList("VLRDCLAK5uy_other"), included), null)
        assertEquals(AuraArtistShelfKind.Guest, auraArtistShelfKind(unmatched))
        assertEquals(AuraArtistShelfKind.Playlists, auraArtistShelfKind(ArtistSection("Playlists", listOf(thisIs), null)))

        val playlists = ArtistSection("Playlists", listOf(thisIs, own, mix), null)
        assertEquals(AuraArtistShelfKind.Playlists, auraArtistShelfKind(playlists))
        assertEquals(AuraCoverOrigin.Frame, auraArtistShelfCover(own, AuraArtistShelfKind.Playlists)?.origin)
        assertEquals(AuraCoverOrigin.Frame, auraArtistShelfCover(mix, AuraArtistShelfKind.Playlists)?.origin)
        assertNull("Spotify's «This Is» keeps its artwork", auraArtistShelfCover(thisIs, AuraArtistShelfKind.Playlists))
        assertNull("so do Apple's tiles", auraArtistShelfCover(apple, AuraArtistShelfKind.Playlists))
        // Row 1004: a «Se incluye en» list wears the frame whatever the shelf (an unmatched title, Apple albums beside it).
        assertEquals(AuraCoverOrigin.Frame, auraArtistShelfCover(included, AuraArtistShelfKind.Playlists)?.origin)
        assertEquals(AuraCoverOrigin.Frame, auraArtistShelfCover(included, AuraArtistShelfKind.Other)?.origin)
        assertEquals(AuraArtistShelfKind.Playlists, auraArtistShelfKind(ArtistSection("Erscheint auf", listOf(included), null)))
        assertNull("«This Is» never, on any shelf", auraArtistShelfCover(thisIs, AuraArtistShelfKind.Guest))

        // Any other shelf: as everywhere else (row 961).
        val artist = ArtistItem(id = "UCx", title = "Artista", thumbnail = null, shuffleEndpoint = null, radioEndpoint = null)
        val other = ArtistSection("Sencillos", listOf(artist, mix), null)
        assertEquals(AuraArtistShelfKind.Other, auraArtistShelfKind(other))
        assertEquals(AuraCoverOrigin.YouTubeMusic, auraArtistShelfCover(mix, AuraArtistShelfKind.Other)?.origin)
        assertEquals("row 1005: a community list", AuraCoverOrigin.Frame, auraArtistShelfCover(own, AuraArtistShelfKind.Other)?.origin)
        assertNull(auraArtistShelfCover(artist, AuraArtistShelfKind.Playlists))
    }

    @Test
    fun `the frame's colour is the list's, vivid, and its ink always legible`() {
        assertEquals(AuraFrameColours.ground("PLabc"), AuraFrameColours.ground("PLabc"))
        assertEquals(
            "every colour is used",
            AuraFrameColours.grounds.toSet(),
            (0 until 600).map { AuraFrameColours.ground("LPlist$it") }.toSet(),
        )
        for (ground in AuraFrameColours.grounds) {
            val ink = AuraFrameColours.ink(ground)
            assertTrue(Integer.toHexString(ground), ink == 0xFFFFFFFF.toInt() || ink == 0xFF000000.toInt())
            assertTrue(Integer.toHexString(ground), AuraFrameColours.contrast(ink, ground) >= 4.5)
        }
    }

    @Test
    fun `no text inside the frame - the photo fills it, clear of the mark`() {
        // Row 1091, owner 2026-12-12 («A · Pila»); row 1153, owner 2026-12-13: «tienen que ser más grandes dentro del marco»; row
        // 1208, owner 2026-12-14: «EN LAS MINIATURAS DE LAS PLAYLISTS NO LAS QUIERO CON TEXTO ADENTRO … APROVECHEMOS ESE ESPACIO CON
        // LA MINIATURA MÁS GRANDE DENTRO DE TODO EL MARCO» — bigger than row 1153's two thirds, centred in the whole square.
        val side = AuraFrameGeometry.STACK.toDouble()
        assertTrue(side in 0.76..0.80)
        val art = main("ui/newui/AuraFramedCover.kt").substringAfter("internal fun AuraFramedArt(").substringBefore("\n}\n")
        for (text in listOf("Text(", "TextAutoSize", "text = ", "nameInk", "AURA_GENERATED_TEXT_MIN")) {
            assertFalse("no text inside the frame: $text", art.contains(text))
        }
        assertTrue("centred in the whole frame", art.contains("val stackTop = (frame - stack) / 2"))
        // What the frame had besides the name stays: the pile (two tilted copies) and Aura's mark.
        assertTrue(art.contains("for (turn in listOf(-1f, 1f, 0f)) {") && art.contains("if (mark) {"))

        // Geometry, as shares of the side: the front cover and the two copies (scaled 0.94, turned ±GHOST_TURN, shifted ±GHOST_SHIFT)
        // around the frame's centre, and the mark's painted dots measured from its own vector (108-unit box, top-right corner).
        val turn = Math.toRadians(AuraFrameGeometry.GHOST_TURN.toDouble())
        val squares = listOf(Triple(0.0, side / 2, 0.0)) +
            listOf(-1.0, 1.0).map { Triple(it * turn, 0.94 * side / 2, it * AuraFrameGeometry.GHOST_SHIFT) }
        fun inside(x: Double, y: Double, square: Triple<Double, Double, Double>): Boolean {
            val (angle, half, shift) = square
            val dx = x - 0.5 - shift
            val dy = y - 0.5
            return abs(dx * cos(angle) + dy * sin(angle)) <= half && abs(-dx * sin(angle) + dy * cos(angle)) <= half
        }
        // Owner 2026-12-15 («reemplázalo en todos los lados»): the mark is the new icon's three wavy rings (two contours each).
        val mark = File(root, "app/src/main/res/drawable/ic_launcher_aura_mono.xml").readText()
        assertEquals("the mark's three rings", 6, Regex("""[ "]M[\d.]""").findAll(mark).count())
        val points = Regex("""([\d.]+),([\d.]+)""").findAll(mark.substringAfter("pathData="))
            .map { it.groupValues[1].toDouble() to it.groupValues[2].toDouble() }.toList()
        val box = AuraFrameGeometry.MARK_BOX.toDouble()
        val left = 1 - box + box * points.minOf { it.first } / 108
        val right = 1 - box + box * points.maxOf { it.first } / 108
        val top = box * points.minOf { it.second } / 108
        val foot = box * points.maxOf { it.second } / 108
        for (i in 0..20) for (j in 0..20) {
            val x = left + (right - left) * i / 20
            val y = top + (foot - top) * j / 20
            assertFalse("the mark stays on the frame's colour ($x, $y)", squares.any { inside(x, y, it) })
        }
        // The copies stay inside the frame: every corner of each turned square.
        for ((angle, half, shift) in squares) {
            for ((cx, cy) in listOf(-1.0 to -1.0, -1.0 to 1.0, 1.0 to -1.0, 1.0 to 1.0)) {
                val x = 0.5 + shift + half * (cx * cos(angle) - cy * sin(angle))
                val y = 0.5 + half * (cx * sin(angle) + cy * cos(angle))
                assertTrue("inside the frame ($x, $y)", x in 0.0..1.0 && y in 0.0..1.0)
            }
        }
    }

    @Test
    fun `wiring - the shared card, the artist page on phone, wide search and TV, and the cover itself`() {
        val card = main("ui/newui/AuraHomeScreen.kt").substringAfter("internal fun AuraTypedYtCoverCard(").substringBefore("\n}\n")
        assertTrue(
            card.contains(".let { byId -> if (artistShelf == null) byId else auraArtistShelfCover(item, artistShelf)?.copy(badgeTopStart = true) }"),
        )
        val artist = main("ui/newui/AuraArtistScreen.kt")
        assertTrue(artist.contains("val coverShelf = auraArtistShelfKind(section)"))
        assertEquals("the video and the double-row shelves", 2, Regex("artistShelf = coverShelf,").findAll(artist).count())
        assertTrue(main("ui/newui/AuraSearchDetailPane.kt").contains("artistShelf = auraArtistShelfKind(section),"))
        val tv = main("ui/tv/TvArtistScreen.kt")
        assertTrue(tv.contains("val coverShelf = auraArtistShelfKind(section)"))
        assertTrue(tv.contains("tile = yt.toTvTile(kinds).copy(generated = auraArtistShelfCover(yt, coverShelf)),"))
        // The TV's «Ver todo» of a shelf (both of its routes) draws its lists as the shelf does.
        val tvGrid = main("ui/tv/TvArtistItemsScreen.kt").substringAfter("private fun TvArtistGrid(").substringBefore("internal fun TvGridPage(")
        assertTrue(tvGrid.contains("val coverShelf = remember(title, cards) { auraArtistShelfKind(ArtistSection(title, cards, null)) }"))
        assertTrue(tvGrid.contains("tile = yt.toTvTile(kinds).copy(generated = auraArtistShelfCover(yt, coverShelf)),"))
        // Someone else's list imported by its link is not the user's (YouTube says whether it is), as every other save path.
        val autoSave = main("viewmodels/OnlinePlaylistViewModel.kt").substringAfter("if (autoSave && !hasAutoSaved").substringBefore("database.insert(newPlaylist)")
        assertTrue(autoSave.contains("isEditable = playlistPage.playlist.isEditable,"))
        val generated = main("ui/newui/AuraGeneratedCover.kt")
        // Inicio's pins (phone and TV): a list pinned by its YouTube id is read as Biblioteca ▸ Fijados reads it.
        assertTrue(
            generated.substringAfter("internal fun rememberAuraPinnedCovers(").substringBefore("\n}\n")
                .contains("?: database.playlistByBrowseId(pin.id.removePrefix(\"VL\")).first()?.takeIf { it.playlist.bookmarkedAt != null }"),
        )
        assertTrue(generated.contains("AuraFramedArt(cover = cover"))
        // Every screen of row 961 draws it through the same two functions.
        assertTrue(generated.contains("auraOwnYtListFramed(playlist.id, playlist.isEditable, playlist.thumbnail) ||"))
        assertTrue(generated.contains("?: auraFramedCover(playlist.name, playlist.browseId ?: playlist.id)"))
        val framed = main("ui/newui/AuraFramedCover.kt")
        // Rule 7: no image decoded, nothing fetched, nothing per frame for the colour; no user data logged.
        for (banned in listOf("extractAuraBloom", "produceState", "LaunchedEffect", "Timber", "AppLogger", "Log.")) {
            assertFalse(banned, framed.contains(banned))
        }
        // The mark is Aura's own, never another service's.
        assertEquals(setOf("ic_launcher_aura_mono"), Regex("""R\.drawable\.(\w+)""").findAll(framed).map { it.groupValues[1] }.toSet())
    }
}
