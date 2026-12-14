package iad1tya.echo.music.viewmodels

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
        // A catalogue that is one title, the one his page has, adds nothing: still his (row 1039's newcomer).
        // Row 1039's own rule (shelf hiding, row 1054's video) is unchanged: one title with a side of three or fewer still passes there.
        assertTrue(ArtistExtraSources.sameArtistCatalog(moraUrbano, listOf("La Culpa", "Lado Safarí", "Hasta Llegar a Hoy")))
        assertTrue(ArtistExtraSources.provenSameArtist(listOf("Rojo - Single"), listOf("Rojo", "Agua", "Reset"), "Funky"))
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
        assertTrue(completion.contains("val hiddenNamesakes = namesakeHidden(ownItems)"))
        assertTrue(completion.contains("val ownTitles = ownItems.filter { it.id !in hiddenNamesakes }.map { it.title } + evidence?.others.orEmpty()"))
        // The artist page: Apple's page, Spotify's profile, Deezer's releases and Spotify's latest release, each with the artist's name.
        val page = read("viewmodels/ArtistViewModel.kt")
        assertTrue(page.contains("apple.takeIf { ArtistExtraSources.provenSameArtist(ArtistExtraSources.catalogTitles(it), ownTitles, name) }"))
        assertTrue(page.contains("?.takeIf { ArtistExtraSources.provenSameArtist(ArtistExtraSources.catalogTitles(it), ownTitles, name) }"))
        assertTrue(page.contains(".takeIf { releases -> ArtistExtraSources.provenSameArtist(releases.map { it.name }, ownTitles, name) }"))
        assertTrue(page.contains("ArtistExtraSources.ownTitlesOf(artistPage?.sections ?: page.sections),\n                    name,\n"))
        assertTrue(page.contains("val own = outcome.info?.takeIf {\n                ArtistExtraSources.provenSameArtist("))
        val rule = read("ui/screens/artist/ArtistExtraSources.kt").substringAfter("internal fun provenSameArtist(").substringBefore("\n    }\n")
        assertTrue(rule.contains("val shared = source.count { it in own && it != name && !NO_PROOF_TITLE.matches(it) }"))
        assertTrue(rule.contains("return shared >= 2 || (shared == 1 && source.size == 1)"))
    }
}
