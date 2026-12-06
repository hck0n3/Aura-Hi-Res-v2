package iad1tya.echo.music.reco

import iad1tya.echo.music.reco.StyleContinuity.Verdict
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row ROWNE9A — owner (2026-12-06): «La cola inteligente infinita se desvía siempre; quiero que actúe como si tuviera IA activada.
 * Estaba escuchando dembow dominicano cristiano y se desvió a salsa secular. Ese arreglo lo quiero en general en todos los lados
 * que se use la cola infinita». Without the AI: the queue keeps the SEED's genre, faith and language.
 */
class InfiniteQueueSeedLaneTest {

    private val dembowSeed = StyleContinuity.Target(setOf("dembow"), TitleLanguage.ES, christian = true)

    private fun candidate(
        title: String,
        genre: String? = null,
        christian: Boolean = false,
        target: StyleContinuity.Target = dembowSeed,
        search: Boolean = false,
    ): ContextLane.Candidate {
        val evidence = ContextLane.candidateLanguage(ContextLane.languageOfText(title), null, spanishHint = false)
        val info = MusicStyle.fromGenre(genre)
        val textStyle = MusicStyle.fromText(title)
        val verdict = StyleContinuity.verdict(
            target,
            StyleContinuity.Candidate(
                textStyle = textStyle,
                learnedStyle = null,
                genre = info,
                language = evidence.code.takeIf { evidence.strong },
                ownArtist = false,
                fromSearch = search,
            ),
        )
        return ContextLane.Candidate(verdict, evidence, MusicStyle.familyOf(textStyle ?: info.style) ?: info.family, christian)
    }

    @Test
    fun `a christian dembow seed never takes secular salsa, nor christian salsa`() {
        val lane = ContextLane.Lane(
            TitleLanguage.ES, mixed = false, christian = true, families = dembowSeed.neighbourFamilies, stylesKnown = true,
        )
        assertNull("secular salsa", ContextLane.tier(lane, candidate("Me enamoré de ti", genre = "Salsa y Tropical")))
        assertNull("christian salsa is another genre", ContextLane.tier(lane, candidate("Gracias Señor", genre = "Salsa y Tropical", christian = true)))
        assertNull("even when a christian search brought it", ContextLane.tier(lane, candidate("Tu amor", genre = "Salsa y Tropical", christian = true, search = true)))
        assertEquals(0, ContextLane.tier(lane, candidate("Dembow pa' Cristo", christian = true)))
    }

    @Test
    fun `with the seed's faith unknown the family of the seed still keeps salsa out`() {
        val unknownFaith = dembowSeed.copy(christian = false)
        val lane = ContextLane.Lane(
            TitleLanguage.ES, mixed = false, christian = false, families = unknownFaith.neighbourFamilies, stylesKnown = true,
        )
        assertEquals(Verdict.OFF, candidate("Me enamoré de ti", genre = "Salsa y Tropical", target = unknownFaith).verdict)
        assertNull(ContextLane.tier(lane, candidate("Me enamoré de ti", genre = "Salsa y Tropical", target = unknownFaith)))
    }

    @Test
    fun `a family only the batch voted for fences but never proves a song`() {
        val noStyle = StyleContinuity.Target(null, TitleLanguage.ES, christian = false)
        val salsa = candidate("Kalimba", genre = "Salsa y Tropical", target = noStyle)
        val fromBatch = ContextLane.Lane(TitleLanguage.ES, mixed = false, christian = false, families = setOf("tropical"), familyFromSeed = false)
        val fromSeed = fromBatch.copy(familyFromSeed = true)
        assertEquals("the seed's family proves it", 1, ContextLane.tier(fromSeed, salsa))
        assertEquals("the batch's family only lets it fill", 3, ContextLane.tier(fromBatch, salsa))
        assertNull("still a fence", ContextLane.tier(fromBatch, candidate("Mi flow", genre = "Urbano latino", target = noStyle)))
    }

    @Test
    fun `the seed artist's page proves the faith only with a faith word next to a music word`() {
        assertTrue(SeedArtistStudy.christianBio("Es un rapero y cantante dominicano de música urbana cristiana."))
        assertTrue(SeedArtistStudy.christianBio("He is an American Christian hip hop artist."))
        assertTrue(SeedArtistStudy.christianBio("Cantante de música gospel."))
        assertFalse("a name", SeedArtistStudy.christianBio("Christian Nodal es un cantante mexicano de regional."))
        assertFalse("a name after the music word", SeedArtistStudy.christianBio("The album features the singer Christian Smith."))
        assertFalse("a place", SeedArtistStudy.christianBio("Rapero nacido en San Cristóbal, República Dominicana."))
        assertFalse(SeedArtistStudy.christianBio(null))
        assertTrue(SeedArtistStudy.christianCatalogue(listOf("Gloria a Dios", "Cristo vive", "Flow")))
        assertFalse(SeedArtistStudy.christianCatalogue(listOf("Gloria a Dios", "Flow", "Dale", "Pa' la calle")))
    }

    @Test
    fun `the seed artist's page is read once a week at most`() {
        val now = 10L * SeedArtistStudy.TTL_MS
        assertTrue(SeedArtistStudy.fresh(now - 1_000, now))
        assertFalse(SeedArtistStudy.fresh(now - SeedArtistStudy.TTL_MS, now))
        assertFalse(SeedArtistStudy.fresh(null, now))
    }

    private fun main(path: String) = File("src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the gate locks faith and family to the seed and runs wherever the infinite queue adds songs`() {
        val gate = main("playback/ExactStyleGate.kt")
        // unknown faith is unknown: only a seed known to be secular turns proven-Christian songs away
        assertTrue(gate.contains("fun knownSecular(t: TrackText): Boolean {"))
        assertTrue(gate.contains("val secularContext = requested == null && !st.faithSeen && !batchFaith && items.isNotEmpty() && seedSecular"))
        // a family-only candidate is a match only when the family came from the seed
        assertTrue(gate.contains("familyFromSeed = seedFamilies.isNotEmpty(),"))
        assertTrue(main("reco/ContextLane.kt").contains("!lane.stylesKnown && lane.familyFromSeed"))
        // the seed artist's own page, once per queue, a week of cache, nothing new offline or with Data Saver
        assertTrue(gate.contains("if (!st.seedStudied) {"))
        assertTrue(gate.contains("if (runCatching { iad1tya.echo.music.reco.SeedArtistStudy.isFresh(this, browseId) }.getOrDefault(true)) return null"))
        assertTrue(gate.contains("if (!isNetworkConnected.value || dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)) return null"))
        assertTrue(gate.contains("st.seedArtistPage?.takeIf { it.first == browseId }?.let { return it.second }"))
        // chips and moods choose the style only: faith and language of the seed still hold
        assertTrue(gate.contains("val styleFree = st.chipSteered || moodChosen"))
        assertTrue(gate.contains("if (languageOnly || styleFree) StyleContinuity.Target(null, target.language, target.christian) else target"))
        assertFalse(gate.contains("if (!keepGenreLaneHint || exactStyle.chipSteered) return@withContext null"))
        val engine = main("playback/RadioContinuationEngine.kt")
        assertTrue(engine.contains("keepGenreLaneHint && (contextSteerActive || activeMoodParams != null)"))
        assertTrue(engine.contains("moodChosen = !contextSteerActive,"))
        val service = main("playback/MusicService.kt")
        assertTrue("the player's automix top-up goes through the gate", service.contains("topUpAutomixThroughGate(items.filter { !it.isHeardForSmartQueue(queued) })"))
        assertTrue(service.contains("site = \"automix\","))
        assertTrue("an autoplay chip goes through the gate", service.contains("site = \"chip\","))
    }
}
