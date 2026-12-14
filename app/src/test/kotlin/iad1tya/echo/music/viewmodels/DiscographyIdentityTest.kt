package iad1tya.echo.music.viewmodels

import com.music.innertube.models.AlbumItem
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import iad1tya.echo.music.utils.ItunesAlbumHit
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1221 (owner 2026-12-14: «en las discografías me sigue agregando cosas que nada que ver»). Fixtures measured on 2026-12-14 against
 * the public iTunes Search / Lookup API and the Deezer API (no network here). YouTube Music served no album or song shelves to the
 * environment that measured them, so the «own» titles stand for the YouTube page by the same artist's titles in another store.
 */
class DiscographyIdentityTest {

    private fun hit(title: String, artistId: String?, artistName: String = "Kali") =
        ItunesAlbumHit(title = title, trackCount = 1, artistId = artistId, artistName = artistName)

    /** iTunes US, `term=Kali&entity=album&attribute=artistTerm`, after the name credit and the store's majority id: an indie-rock band. */
    private val kaliIndieRock = listOf(
        "Circles - EP", "Back to the Start - Single", "I Just Wanna - Single", "Lucy - Single", "Maltman and Effie - EP",
        "For You - Single", "Addicted - Single", "Insomnia - Single", "Anybody Else - Single",
    ).map { hit(it, "1735384645", "KALI") }

    /** The Slovak rapper Kali (iTunes 26250173): what his own page lists — the albums and songs of his catalogue. */
    private val kaliRapperOwn = listOf(
        "Retrostar", "Pod maskou je pravda", "Dovi, Dopo", "Dezert", "Dr. Jekyll Mr. Hyde - EP", "Stroj", "Nič sa nemení", "Cítim sa", "Kali",
    )

    @Test
    fun `row 1221 - the iTunes catalogue found by name completes the list only for an artist proven to be this one`() {
        // Before: the US store's most frequent «Kali» (9 of 13 hits) completed the rapper's «Ver todos» with «Circles», «Lucy», «Addicted».
        assertEquals(emptyList<ItunesAlbumHit>(), provenCatalogue(kaliIndieRock, kaliRapperOwn, "Kali"))
        // His own hits (another store, or his id the most frequent there) are kept; the band's, from the other store, are not.
        val rapper = listOf("Dovi, Dopo", "Retrostar", "Dezert", "Na dne - Single").map { hit(it, "26250173") }
        assertEquals(rapper, provenCatalogue(kaliIndieRock + rapper, kaliRapperOwn, "Kali"))
        // A hit without an artist id cannot be proven: it completes nothing.
        assertEquals(rapper, provenCatalogue(rapper + hit("Pod maskou je pravda", null), kaliRapperOwn, "Kali"))
        // Nothing of his to compare with: nothing is added.
        assertEquals(emptyList<ItunesAlbumHit>(), provenCatalogue(rapper, emptyList(), "Kali"))
    }

    @Test
    fun `row 1221 - an artist whose catalogue is his keeps every release of it`() {
        // DARLOTODO (iTunes 1692454785; Deezer 217668345 lists the same releases).
        val darlotodo = listOf(
            "Darlotodo", "Crisálida", "Euforia - EP", "La Venganza - EP", "Incendia Tu Alma (En Vivo)", "Veneno - Single", "Libérame - Single",
            "Arder (feat. Corvex) - Single", "La Ciudad de la Furia (Cover) [feat. César Andino] - Single",
        ).map { hit(it, "1692454785", "DARLOTODO") }
        val own = listOf("Crisálida", "Libérame", "Euforia", "La Venganza", "El Rostro del Mal", "DARLOTODO")
        assertEquals(darlotodo, provenCatalogue(darlotodo, own, "DARLOTODO"))
    }

    @Test
    fun `row 1221 - one title in common by chance, the artist's own name or an intro prove nothing`() {
        // Measured: the real Duki's catalogue (iTunes 408527217) lists «Ese Culo (feat. Duki) - Single» by Raw14; «Duki.» (6816268742)
        // has only «ESE CULO». Row 1039's rule (one title in common, a side of three or fewer) lets that pass.
        val duki = listOf(
            "Desde el Fin del Mundo", "Hitboy - Single", "Goteo - Single", "GIVENCHY - Single", "Súper Sangre Joven", "24", "AMERI",
            "Temporada de Reggaetón", "Rockstar - Single", "Ese Culo (feat. Duki) - Single",
        )
        assertFalse(ArtistExtraSources.provenSameArtist(duki, listOf("ESE CULO"), "Duki."))
        // Measured single coincidences between different namesakes, the second one with three titles (passed before): «Runaway» of
        // AURORA (947171999) and of the house act Aurora (977879267); «La Culpa» of the urbano Mora (1329561467) and the electronic one
        // (1509020396).
        val aurora = listOf("Runaway", "Cure For Me", "Exist for Love", "The Seed", "Into the Unknown")
        assertFalse(ArtistExtraSources.provenSameArtist(aurora, listOf("Runaway (TikTok Classics Version)", "Beaches", "Berlin"), "Aurora"))
        val moraUrbano = listOf("La Culpa - Single", "Miradas - Single", "Caliente - Single", "Hasta Cuándo - Single")
        assertFalse(ArtistExtraSources.provenSameArtist(moraUrbano, listOf("La Culpa", "Lado Safarí", "Hasta Llegar a Hoy"), "Mora"))
        // A song named after the artist («Nova» shared by three namesakes) and an «Intro» (two «Zion») are no proof, even together.
        assertFalse(ArtistExtraSources.provenSameArtist(listOf("Nova", "Intro", "Apollo"), listOf("Nova", "Intro", "Bapestar"), "Nova"))
        assertFalse(ArtistExtraSources.provenSameArtist(listOf("Interlude #1", "Skit", "Apollo"), listOf("Interlude 1", "Skit", "Fumble"), "Nova"))
        // Two real titles in common still prove it, the artist's name aside.
        assertTrue(ArtistExtraSources.provenSameArtist(listOf("Nova", "Apollo", "Fumble"), listOf("Nova", "Apollo", "Fumble"), "Nova"))
        // Review: one title in common is never proof, not even when it is all the source has — Apple's «Aparece en», «Esenciales» and
        // playlists and Spotify's «Aparece en» are no titles of it, and came in with it. A newcomer with one song gets nothing yet.
        assertFalse(ArtistExtraSources.provenSameArtist(listOf("Rojo - Single"), listOf("Rojo", "Agua", "Reset"), "Funky"))
        assertFalse(ArtistExtraSources.provenSameArtist(listOf("Runaway"), listOf("Runaway (TikTok Classics Version)", "Beaches"), "Aurora"))
        // Row 1039's own rule (shelf hiding, row 1054's video) is unchanged: one title with a side of three or fewer still passes there.
        assertTrue(ArtistExtraSources.sameArtistCatalog(moraUrbano, listOf("La Culpa", "Lado Safarí", "Hasta Llegar a Hoy")))
    }

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun read(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `row 1221 - every source that completes a discography proves the artist first`() {
        val list = read("viewmodels/ArtistItemsViewModel.kt")
        // «Ver todos»: the iTunes catalogue (every store) goes through the proof before anything is looked up, floored or dated.
        val completion = list.substringAfter("private suspend fun buildCompleteDiscography(").substringBefore("val itunesPairs = ")
        assertTrue(completion.contains(".flatten()\n            .let { hits -> provenCatalogue(hits, ownTitles, artistName) }"))
        // Review: only YouTube Music's own items prove it — this list as YouTube sent it and his page's own shelves — never the drawn
        // shelves (the stores' additions, «Aparece en»), which once let a namesake's two added releases prove his whole catalogue.
        assertTrue(completion.contains("val ownTitles = proofTitlesOf(baseItems, artistId?.let(ArtistHomonyms::proofTitles).orEmpty())"))
        assertFalse(completion.contains("evidence?.others"))
        assertFalse(completion.contains("ArtistHomonyms.evidence("))
        val proof = list.substringAfter("private fun proofTitlesOf(").substringBefore("\n    }\n")
        assertTrue(proof.contains("val added = (appleAdditions + liveAlbumsShown).mapTo(HashSet()) { it.id }"))
        assertTrue(proof.contains("it.id !in added && it.id !in hidden && !iad1tya.echo.music.ui.screens.artist.ArtistLists.isListTile(it)"))
        // The artist page: Apple's page, Spotify's profile, Deezer's releases and Spotify's latest release, each with the artist's name,
        // all against the same own titles (his page's shelves as YouTube sent them and their «Ver todos» lists).
        val page = read("viewmodels/ArtistViewModel.kt")
        assertTrue(page.contains("val appleMine = ArtistExtraSources.provenSameArtist(appleTitles, ownTitles, name)"))
        assertTrue(page.contains("val appleOwn = if (appleMine) apple else ArtistExtraSources.withoutReleases(apple)"))
        assertTrue(page.contains("?.takeIf { ArtistExtraSources.provenSameArtist(ArtistExtraSources.catalogTitles(it), ownTitles, name) }"))
        assertTrue(page.contains(".takeIf { releases -> ArtistExtraSources.provenSameArtist(releases.map { it.name }, ownTitles, name) }"))
        assertTrue(page.contains("val ownTitles = proofTitles(page.sections)\n" +
            "            val own = outcome.info?.takeIf { ArtistExtraSources.provenSameArtist(ArtistExtraSources.catalogTitles(it), ownTitles, name) }"))
        assertTrue(page.contains("                val ownTitles = proofTitles(page.sections)\n"))
        assertTrue(page.contains("ArtistHomonyms.noteProof(artistId, ownCatalogOnce(sections))\n        return pageProof(sections).toList()"))
        assertTrue(page.contains("ArtistHomonyms.noteProof(artistId, ArtistExtraSources.ownItemsOf(sections))\n        return ArtistHomonyms.proofTitles(artistId)"))
        assertTrue(page.contains("ArtistHomonyms.noteProof(artistId, ArtistExtraSources.ownItemsOf(filteredPage.sections))"))
        // Second review: only the shelves YouTube Music sent for his channel prove it — never the page as drawn, which holds shelves
        // the app built: «Videos oficiales» (searched by his NAME — a namesake's clips), «Aparece en», the stores' shelves.
        assertTrue(page.contains(
            "sentSections = if (kept == null) filteredSections else filteredSections.filterNot { isAppearsOnSectionTitle(it.title) }\n" +
                "                    artistPage = filteredPage"))
        assertTrue(page.contains("pageProof(page.sections),"))
        assertTrue(page.contains("val ownCatalog = ownCatalogOnce(page.sections)"))
        assertFalse(page.contains("proofTitles(artistPage?.sections"))
        assertFalse(page.contains("proofTitles(sections)\n"))
        assertFalse(page.contains("ownTitlesOf(artistPage?.sections"))
        assertTrue(page.contains("if (base != previous) extrasProofReplaces.add(artistId)"))
        assertTrue(page.contains("extras = if (extras != null && id in extrasProofReplaces) extras else ArtistCompletedData.next(extras, kept?.extras) { it.isEmpty },"))
        // An earlier run's copy loses what a source that answered and is not his had added; his playlists wait for the proof.
        assertTrue(page.contains("val base = previous?.withoutSources(\n"))
        assertTrue(page.contains("playlists = if (proven) ArtistExtraSources.playlistTiles(apple) else emptyList(),"))
        val rule = read("ui/screens/artist/ArtistExtraSources.kt").substringAfter("internal fun provenSameArtist(").substringBefore("\n    }\n")
        assertTrue(rule.contains("val shared = source.count { it in own && it != name && !NO_PROOF_TITLE.matches(it) }"))
        assertTrue(rule.trimEnd().endsWith("return shared >= 2"))
        assertFalse(rule.contains("shared == 1"))
        // The copy kept on the phone under the old rule shows none of what that rule decided.
        assertTrue(read("viewmodels/ArtistCompletedData.kt").contains("?.let { if (it.v <= PROVEN_BY_APP_SHELVES) it.copy(v = VERSION, extras = null, latest = null) else it }"))
    }

    private fun yt(id: String, title: String) = AlbumItem(browseId = id, playlistId = "OLAK$id", title = title, artists = null, year = 2024, thumbnail = "")

    @Test
    fun `row 1221 - a kept copy loses what a source that is not his added, and an unproven Apple page adds nothing`() {
        val extras = ArtistExtraSources.Extras(
            liveAlbums = emptyList(),
            appearsOn = listOf(yt("ap", "Apple Guest"), yt("sp", "Spotify Guest"), yt("old", "Guest kept before")),
            similarArtists = emptyList(),
            playlists = emptyList(),
            albums = listOf(yt("a1", "From Apple"), yt("s1", "From Spotify"), yt("d1", "From Deezer"), yt("own", "No store id")),
            latest = ArtistExtraSources.Latest(yt("a2", "Apple Latest"), "2024-01-01"),
            appleIds = mapOf("a1" to "1001", "a2" to "1002", "s1" to ArtistExtraSources.SPOTIFY_ID_PREFIX + "x", "d1" to ArtistExtraSources.DEEZER_ID_PREFIX + "y"),
            appearsOnIds = mapOf("ap" to "2001", "sp" to ArtistExtraSources.SPOTIFY_ID_PREFIX + "z"),
        )
        assertTrue(extras.withoutSources(apple = false, spotify = false, deezer = false) === extras)
        val noApple = extras.withoutSources(apple = true, spotify = false, deezer = false)
        assertEquals(listOf("s1", "d1", "own"), noApple.albums.map { it.id })
        assertEquals(null, noApple.latest)
        // Second review: each store's guests go on their own; one with no store noted (an older copy) goes with either.
        assertEquals("Spotify's guests stay", listOf("sp"), noApple.appearsOn.map { it.id })
        assertEquals(mapOf("sp" to ArtistExtraSources.SPOTIFY_ID_PREFIX + "z"), noApple.appearsOnIds)
        assertEquals("Apple's guests stay", listOf("ap"), extras.withoutSources(apple = false, spotify = true, deezer = false).appearsOn.map { it.id })
        assertEquals(listOf("ap", "sp", "old"), extras.withoutSources(apple = false, spotify = false, deezer = true).appearsOn.map { it.id })
        val noStores = extras.withoutSources(apple = true, spotify = true, deezer = true)
        assertEquals(listOf("own"), noStores.albums.map { it.id })
        assertTrue(noStores.appearsOn.isEmpty())
        assertEquals(listOf("a1", "own"), extras.withoutSources(apple = false, spotify = true, deezer = true).albums.map { it.id })
        // An Apple page not proven his adds no playlists nor similar artists either; its top songs only order his own songs.
        val page = iad1tya.echo.music.utils.AppleMusicArtistPage.Sections(
            liveAlbums = emptyList(), appearsOn = emptyList(),
            similarArtists = listOf(iad1tya.echo.music.utils.AppleMusicArtistPage.Artist(appleId = "9", name = "Fan Favourite")),
            playlists = listOf(iad1tya.echo.music.utils.AppleMusicArtistPage.Playlist(appleId = "pl.1", title = "Esenciales", curator = null, artwork = null, url = null)),
            topSongs = listOf("Runaway"),
        )
        val stripped = ArtistExtraSources.withoutReleases(page)
        assertTrue(stripped.playlists.isEmpty() && stripped.similarArtists.isEmpty())
        assertEquals(listOf("Runaway"), stripped.topSongs)
    }

    @Test
    fun `row 1221 - a copy kept before the proof keeps its bio, not its shelves`() {
        val old = ArtistCompletedData(
            v = ArtistCompletedData.BEFORE_PROOF,
            artistId = "UCa",
            extras = ArtistCompletedData.Part(ArtistExtraSources.Extras.EMPTY.copy(albums = listOf(yt("a1", "Namesake's"))), 5),
            latest = ArtistCompletedData.Part(null, 5),
            ranking = null,
            bioChain = ArtistCompletedData.BIO_CHAIN,
        )
        val read = ArtistCompletedData.decode("UCa", ArtistCompletedData.encode(old))
        assertEquals(ArtistCompletedData.VERSION, read?.v)
        assertEquals(null, read?.extras)
        assertEquals(null, read?.latest)
        assertEquals(ArtistCompletedData.BIO_CHAIN, read?.bioChain)
        // Second review: a copy proven with the shelves the app built too is read again the same way; a current one is kept.
        assertEquals(null, ArtistCompletedData.decode("UCa", ArtistCompletedData.encode(old.copy(v = ArtistCompletedData.PROVEN_BY_APP_SHELVES)))?.extras)
        val now = old.copy(v = ArtistCompletedData.VERSION)
        assertEquals(listOf("a1"), ArtistCompletedData.decode("UCa", ArtistCompletedData.encode(now))?.extras?.value?.albums?.map { it.id })
    }

    private fun song(id: String, title: String) =
        com.music.innertube.models.SongItem(id = id, title = title, artists = listOf(com.music.innertube.models.Artist("Aurora", "UCaurora")), thumbnail = "")

    @Test
    fun `row 1221 second review - a shelf the app built never proves a namesake's store page`() {
        // A small house act «Aurora» whose page has no video shelf: the app searches «Aurora» videos and draws AURORA's clips.
        val sent = listOf(
            com.music.innertube.pages.ArtistSection("Singles", listOf(yt("MPREb_deep", "Deep Inside"), yt("MPREb_night", "Night Drive")), null),
        )
        val drawn = sent + com.music.innertube.pages.ArtistSection(
            "Videos oficiales",
            listOf(song("v1", "Runaway"), song("v2", "Cure For Me"), song("v3", "Running With The Wolves")),
            null,
        )
        // AURORA's Apple page, found by the same name.
        val apple = listOf("All My Demons Greeting Me as a Friend", "Runaway", "Cure For Me", "Running With The Wolves", "Infections of a Different Kind")
        assertTrue("the drawn page proved it (the defect)", ArtistExtraSources.provenSameArtist(apple, ArtistExtraSources.ownTitlesOf(drawn), "Aurora"))
        assertFalse(ArtistExtraSources.provenSameArtist(apple, ArtistExtraSources.ownTitlesOf(sent), "Aurora"))
        assertEquals(listOf("MPREb_deep", "MPREb_night"), ArtistExtraSources.ownItemsOf(sent).map { it.id })
    }

    @Test
    fun `row 1221 second review - the albums the namesake rule hides prove nothing`() {
        // Funky's channel merges a Lithuanian group's album; his page's other items are Spanish, with no Lithuanian letter.
        val id = "UCfunky_proof_1221"
        val own = listOf(yt("MPREb_f1", "Reflexiones"), yt("MPREb_f2", "Indestructible"), yt("MPREb_f3", "Un Nuevo Dia"))
        val lithuanian = yt("MPREb_lt", "Dešimties Metų Istorija")
        ArtistHomonyms.note(id, own + lithuanian, listOf("Funky", "La Locura", "Reflexiones"), page = true)
        ArtistHomonyms.noteProof(id, own + lithuanian + song("s1", "La Locura"))
        val proof = ArtistHomonyms.proofTitles(id)
        assertFalse("the other group's album is no proof", "Dešimties Metų Istorija" in proof)
        assertTrue(proof.containsAll(listOf("Reflexiones", "Indestructible", "Un Nuevo Dia", "La Locura")))
        // With no namesake evidence, everything noted proves.
        ArtistHomonyms.noteProof("UCplain_proof_1221", listOf(lithuanian))
        assertEquals(setOf("Dešimties Metų Istorija"), ArtistHomonyms.proofTitles("UCplain_proof_1221"))
    }

    private fun credit(id: String, title: String, vararg artists: Pair<String, String?>) =
        com.music.innertube.models.SongItem(id = id, title = title, artists = artists.map { com.music.innertube.models.Artist(it.first, it.second) }, thumbnail = "")

    @Test
    fun `row 1221 third review - a song is his by his channel id, or by a whole name, never by part of one`() {
        val disc = iad1tya.echo.music.ui.screens.artist.ArtistDiscography
        val mora = setOf("UCmora")
        // A search for «feat. Mora» also brings Morat's songs; for «feat. Kali», Kali Uchis'.
        assertFalse(disc.guestOf(credit("m1", "Besos En Guerra", "Morat" to "UCmorat", "Juanes" to "UCjuanes"), mora, "Mora"))
        assertFalse(disc.guestOf(credit("k1", "telepatía", "Kali Uchis" to "UCuchis"), setOf("UCkali"), "Kali"))
        assertTrue(disc.guestOf(credit("m2", "Memorias", "Jhayco" to "UCjhayco", "Mora" to "UCmora"), mora, "Mora"))
        // A namesake with the same name but another channel is not him; his own song is no guest.
        assertFalse(disc.guestOf(credit("m3", "Otra", "DJ X" to "UCdjx", "Mora" to "UCotherMora"), mora, "Mora"))
        assertFalse(disc.guestOf(credit("m4", "La Inocente", "Mora" to "UCmora", "Feid" to "UCfeid"), mora, "Mora"))
        // No ids at all: a whole credited artist, or the «feat.» part of the title.
        assertTrue(disc.guestOf(credit("n1", "Song", "Someone" to null, "Mora" to null), mora, "Mora"))
        assertFalse(disc.guestOf(credit("n2", "Song", "Someone" to null, "Morat" to null), mora, "Mora"))
        assertFalse("his own, unlinked", disc.guestOf(credit("n6", "Song", "Mora" to null, "Someone" to null), mora, "Mora"))
        assertTrue(disc.guestOf(credit("n3", "Song (feat. Mora)", "Someone" to null), mora, "Mora"))
        assertFalse(disc.guestOf(credit("n4", "Song (feat. Morat)", "Someone" to null), mora, "Mora"))
        assertFalse("ids present: the title is not looked at", disc.guestOf(credit("n5", "Song (feat. Mora)", "Someone" to "UCsomeone"), mora, "Mora"))
        assertTrue(disc.namedIn(listOf("Lil Nas X", "Billy Ray Cyrus"), "Lil Nas X"))
        assertTrue(disc.namedIn(listOf("Wisin y Yandel", "Daddy Yankee"), "Wisin y Yandel"))
        assertTrue(disc.namedIn(listOf("Beyoncé"), "Beyonce"))
        assertFalse(disc.namedIn(listOf("Kali Uchis"), "Kali"))
        // Fourth review: one artist's name is never split — a duo is not one of its members.
        assertFalse(disc.namedIn(listOf("Simon & Garfunkel"), "Simon"))
        assertFalse(disc.namedIn(listOf("Earth, Wind & Fire"), "Earth"))
        assertFalse(disc.namedIn(listOf("Jesse & Joy"), "Joy"))
        assertTrue(disc.namedIn(listOf("Jesse & Joy"), "Jesse & Joy"))
        assertFalse(disc.guestOf(credit("j1", "Song", "Someone" to null, "Jesse & Joy" to null), setOf("UCjoy"), "Joy"))
        // Only a title's «feat.» part (plain text) is split at its separators.
        assertTrue(disc.titleCredits("Song (feat. Mora & Someone)", "Mora"))
        assertTrue(disc.titleCredits("Song (feat. Wisin y Yandel)", "Wisin y Yandel"))
        assertFalse(disc.titleCredits("Song (feat. Morat)", "Mora"))
        // «Ver todos» of his songs: the band «KALI» is not the rapper Kali; with no id known, by a whole credited name.
        val band = credit("b1", "Desire", "KALI" to "UCkaliBand")
        val his = credit("r1", "Na ceste", "Kali" to "UCkali")
        assertEquals(listOf("r1"), disc.missingSongs(emptyList(), listOf(band, his), "Kali", artistIds = setOf("UCkali")).map { it.id })
        assertEquals(listOf("b1", "r1"), disc.missingSongs(emptyList(), listOf(band, his), "Kali").map { it.id })
    }

    @Test
    fun `row 1221 third review - the app's guest shelf, its videos and the namesake evidence follow the same rule`() {
        val page = read("viewmodels/ArtistViewModel.kt")
        assertTrue(page.contains("?.filter { s -> iad1tya.echo.music.ui.screens.artist.ArtistDiscography.guestOf(s, channelIds(page), artistName) }"))
        assertFalse(page.contains("it.name.contains(artistName, ignoreCase = true)"))
        assertTrue(page.contains("v.isVideoSong && iad1tya.echo.music.ui.screens.artist.ArtistDiscography.creditsArtist(v.artists, channelIds(page), artistName)"))
        assertTrue(page.contains("iad1tya.echo.music.ui.screens.artist.ArtistSectionBuffer.videoSearchArtistIds = channelIds(page)"))
        // A guest shelf kept on the phone by an older version is filtered again, live and painted from the phone.
        assertTrue(page.contains("val filteredSections = creditedGuests(page.sections, page)"))
        assertTrue(page.contains("sections = creditedGuests(persisted.sections, persisted)"))
        assertTrue(page.contains("creditedGuests(persisted.sections, persisted).find { it.title.equals(\"Aparece en\", ignoreCase = true) }"))
        assertTrue(page.contains("}.filter { it !is SongItem || iad1tya.echo.music.ui.screens.artist.ArtistDiscography.guestCredits(it, channelIds(page), artistName) }"))
        // The namesake evidence (which also decides what proves a store's catalogue) from the shelves YouTube sent only, and the evidence
        // and the editions' floors run again once those are known.
        assertTrue(page.contains("fun checkNamesakes(drawn: List<ArtistSection>, artistName: String?) {"))
        assertTrue(page.contains("        val sections = sentSections\n        val own = ArtistHomonyms.ownAlbums(sections)"))
        assertTrue(page.contains("checkNamesakes(filteredSections, filteredPage.artist.title)\n                    probedSections?.let { probeEditions(it) }"))
        assertTrue(page.contains("    fun probeEditions(sections: List<ArtistSection>) {\n        probedSections = sections"))
        val grid = read("ui/screens/artist/ArtistAlbumsGridScreen.kt")
        assertTrue(grid.contains("(artist.isNullOrBlank() || ArtistDiscography.creditsArtist(v.artists, artistIds, artist)) &&"))
        assertFalse(grid.contains("it.name.contains(artist, ignoreCase = true)"))
        assertTrue(read("viewmodels/ArtistItemsViewModel.kt").contains(
            ".missingSongs(baseItems.filterIsInstance<SongItem>(), found, name, artistIds = ArtistChannels.of(artistId))"))
    }

    private fun list(title: String, author: Pair<String, String?>?) = com.music.innertube.models.PlaylistItem(
        id = "VL$title", title = title, author = author?.let { com.music.innertube.models.Artist(it.first, it.second) }, songCountText = null,
        thumbnail = null, playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null,
    )

    private fun albumBy(vararg artists: Pair<String, String?>) = AlbumItem(
        browseId = "MPREb_culpa", playlistId = "OLAK_culpa", title = "La Culpa", year = 2023,
        artists = artists.map { com.music.innertube.models.Artist(it.first, it.second) }, thumbnail = "",
    )

    @Test
    fun `row 1221 fourth review - an album or list a search brings is his by his channel id, or by a whole name`() {
        val disc = iad1tya.echo.music.ui.screens.artist.ArtistDiscography
        // The electronic Mora's «La Culpa» (credited «Mora», another channel) is not the urban Mora's.
        val urban = setOf("UCmora")
        assertFalse(creditedAlbum(albumBy("Mora" to "UCelectronicMora").artists, urban, "Mora"))
        assertTrue(creditedAlbum(albumBy("Mora" to "UCmora").artists, urban, "Mora"))
        assertTrue(creditedAlbum(albumBy("Jhayco" to "UCjhayco", "Mora" to "UCmora").artists, urban, "Mora"))
        // No id on the hit, or no channel known: by name (iTunes' rule), and an album naming no one is the page's own.
        assertTrue(creditedAlbum(albumBy("Mora" to null).artists, urban, "Mora"))
        assertFalse(creditedAlbum(albumBy("Morat" to null).artists, urban, "Mora"))
        assertTrue(creditedAlbum(null, urban, "Mora"))
        // Fifth review: a library row (`LA…`) is credited by the channel its page resolved — not by name, which the electronic Mora shares.
        ArtistChannels.note("LAmora_1221", listOf("LAmora_1221", "UCmora"))
        assertEquals(setOf("UCmora"), ArtistChannels.of("LAmora_1221"))
        assertFalse(creditedAlbum(albumBy("Mora" to "UCelectronicMora").artists, ArtistChannels.of("LAmora_1221"), "Mora"))
        assertTrue(creditedAlbum(albumBy("Mora" to "UCmora").artists, ArtistChannels.of("LAmora_1221"), "Mora"))
        assertEquals(setOf("UCx"), ArtistChannels.of("UCx"))
        // No channel known at all: by his whole name only — never a part of one artist's name.
        assertTrue(creditedAlbum(albumBy("Mora" to "UCelectronicMora").artists, emptySet(), "Mora"))
        assertFalse(creditedAlbum(albumBy("Jesse & Joy" to null).artists, emptySet(), "Joy"))
        // A community list: his whole name as a part of its title, or its author by id — never a part of a name.
        assertTrue(disc.creditsList(list("Mora - La Culpa", "Some User" to "UCuser"), setOf("UCmora"), "Mora"))
        assertTrue(disc.creditsList(list("La Culpa | Mora", null), setOf("UCmora"), "Mora"))
        assertFalse(disc.creditsList(list("Morat - Balas Perdidas", null), setOf("UCmora"), "Mora"))
        assertFalse(disc.creditsList(list("Kali Uchis - Isolation", "Kali" to "UCuser"), setOf("UCkali"), "Kali"))
        assertTrue(disc.creditsList(list("La Culpa (Álbum completo)", "Mora" to "UCmora"), setOf("UCmora"), "Mora"))
        assertTrue(disc.creditsList(list("La Culpa", "Mora" to null), emptySet(), "Mora"))
        val items = read("viewmodels/ArtistItemsViewModel.kt")
        assertTrue(items.contains("val channels = ArtistChannels.of(artistId)\n        fun credited(a: AlbumItem): Boolean = creditedAlbum(a.artists, channels, artistName)"))
        assertTrue(items.contains("                        creditedAlbum(hit.artists, ArtistChannels.of(artistId), artistName)\n"))
        assertTrue(items.contains("iad1tya.echo.music.ui.screens.artist.ArtistDiscography.creditsList(\n" +
            "                                        p, channels, artistName,"))
        assertFalse(items.contains("p.title.contains(artistName, ignoreCase = true)"))
        assertFalse(items.contains("it.id == artistId || iTunesDiscography.creditedTo(it.name, artistName)"))
    }

    @Test
    fun `row 1221 fourth review - the namesake hold ends, a kept page's own guest shelf proves nothing, an empty video page stops`() {
        val page = read("viewmodels/ArtistViewModel.kt")
        val check = page.substringAfter("    fun checkNamesakes(drawn: List<ArtistSection>, artistName: String?) {").substringBefore("ArtistHomonyms.note(")
        // The hold's limit starts from the albums drawn, before (and whatever) YouTube's own shelves say.
        assertTrue(check.contains("if (namesakeTimer == null && ArtistHomonyms.ownAlbums(drawn).isNotEmpty()) {"))
        assertTrue(check.indexOf("namesakeTimer = viewModelScope.launch") < check.indexOf("if (own.isEmpty()) return"))
        assertTrue(check.contains("val sections = sentSections\n        val own = ArtistHomonyms.ownAlbums(sections)"))
        val grid = read("ui/screens/artist/ArtistAlbumsGridScreen.kt")
        assertTrue(grid.contains("merged.size <= currentItems.size -> null"))
    }

    @Test
    fun `row 1221 fifth review - Apple's releases, lists standing for a release and the grid credit by channel and whole name`() {
        val x = ArtistExtraSources
        val urban = setOf("UCmora")
        val apple = iad1tya.echo.music.utils.AppleMusicArtistPage.Album("a1", "La Culpa", "2023")
        val electronic = albumBy("Mora" to "UCelectronicMora")
        val his = albumBy("Mora" to "UCmora")
        // «Mora La Culpa» brings the electronic Mora's first: never the urban Mora's Apple release.
        assertEquals(null, x.pickReleaseMatch(apple, listOf(electronic), "Mora", channelIds = urban))
        assertEquals(his, x.pickReleaseMatch(apple, listOf(electronic, his), "Mora", channelIds = urban))
        // Without ids: a whole credited name, or (sixth review) the FIRST artist of a credit YouTube sent unlinked — never another part.
        fun plain(credit: String, id: String? = null) = listOf(com.music.innertube.models.Artist(credit, id))
        assertFalse(x.creditsOwn(plain("Jesse & Joy"), x.ownName("Joy"), emptySet()))
        assertTrue(x.creditsOwn(plain("Jesse & Joy"), x.ownName("Jesse & Joy"), emptySet()))
        assertFalse(x.creditsOwn(plain("Simon & Garfunkel"), x.ownName("Garfunkel"), emptySet()))
        assertTrue(x.creditsOwn(plain("Mora & Jhayco"), x.ownName("Mora"), emptySet()))
        assertFalse(x.creditsOwn(plain("Jhayco & Mora"), x.ownName("Mora"), emptySet()))
        assertFalse("Morat is not Mora", x.creditsOwn(plain("Morat & Juanes"), x.ownName("Mora"), emptySet()))
        // A linked entry is one artist as YouTube named it: never split.
        assertFalse(x.creditsOwn(plain("Mora & Jhayco", "UCjoint"), x.ownName("Mora"), emptySet()))
        assertTrue("unlinked, with his channel known", x.creditsOwn(plain("Mora & Jhayco"), x.ownName("Mora"), urban))
        // A list «Mora - La Culpa» of the electronic one: its songs say «Mora», but not his channel.
        val songs = (1..10).map { credit("e$it", "Track $it", "Mora" to "UCelectronicMora") }
        assertFalse(x.mostlyArtistSongs("Mora", songs, channelIds = urban))
        assertTrue(x.mostlyArtistSongs("Mora", (1..10).map { credit("u$it", "Track $it", "Mora" to "UCmora") }, channelIds = urban))
        // A user's upload is credited to the uploader: his name in the title still counts.
        assertTrue(x.mostlyArtistSongs("Mora", (1..10).map { credit("p$it", "Mora - Track $it", "Some User" to "UCuser") }, channelIds = urban))
        val disc = iad1tya.echo.music.ui.screens.artist.ArtistDiscography
        assertTrue(disc.creditsList(list("La Culpa - Mora (Álbum completo)", null), urban, "Mora"))
        assertTrue(disc.creditsList(list("La Culpa by Mora", null), urban, "Mora"))
        assertFalse(disc.creditsList(list("La Culpa by Morat [Full Album]", null), urban, "Mora"))
        val source = read("ui/screens/artist/ArtistExtraSources.kt")
        assertTrue(source.contains("pickReleaseMatch(release, found, artistName, channelIds = channelIds)"))
        assertTrue(source.contains("pickLiveMatch(album, it, artistName, studioKeys, channelIds = artistChannelIds)"))
        assertTrue(source.contains("acceptPlaylist(album.title, titles, artistName, candidate, songs, lengths, channelIds = artistChannelIds)"))
        assertTrue(source.contains("                        channelIds = artistChannelIds,\n"))
        assertFalse(source.contains("creditNames(artist.name)"))
        val page = read("viewmodels/ArtistViewModel.kt")
        assertTrue(page.contains("artistChannelIds = channelIds(page),"))
        assertTrue(page.contains("                channelIds = channelIds(page),\n            )"))
        assertTrue(page.contains("ArtistChannels.note(artistId, ids)"))
        assertTrue(page.contains("filterTo(HashSet()) { it.startsWith(\"UC\") }"))
        assertTrue(read("viewmodels/ArtistItemsViewModel.kt").contains("                                        channelIds = channels,\n"))
        // The «Ver todos» grid keeps the ids that go with its name (the buffer holds the last list opened's).
        val grid = read("ui/newui/AuraAlbumGridScreens.kt")
        assertTrue(grid.contains("val artistIdsFilter: Set<String> = ArtistSectionBuffer.artistIdsFilter"))
        assertTrue(grid.contains("artistIds = section.artistIdsFilter,"))
        assertFalse(read("ui/screens/artist/ArtistAlbumsGridScreen.kt").contains("artistIds: Set<String> = ArtistSectionBuffer.artistIdsFilter"))
    }

    @Test
    fun `row 1221 fifth review - a hold still on gets its whole time once the catalogue is asked`() {
        val page = read("viewmodels/ArtistViewModel.kt")
        val check = page.substringAfter("    fun checkNamesakes(drawn: List<ArtistSection>, artistName: String?) {").substringBefore("    // The page's background matching")
        val asked = check.substringAfter("namesakeCatalogueAsked = true")
        assertTrue(asked.contains("if (_namesakeHolding.value) {\n            namesakeTimer?.cancel()\n            namesakeTimer = viewModelScope.launch {\n" +
            "                kotlinx.coroutines.delay(ArtistHomonyms.HOLD_MS)"))
    }
}
