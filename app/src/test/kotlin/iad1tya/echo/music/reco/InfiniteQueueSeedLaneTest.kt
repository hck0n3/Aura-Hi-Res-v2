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
    fun `a family only the batch voted for fences and ranks a step below the seed's`() {
        val noStyle = StyleContinuity.Target(null, TitleLanguage.ES, christian = false)
        // A song nothing proves but its artist's family (iTunes «Salsa y Tropical»).
        val salsa = ContextLane.Candidate(
            Verdict.UNKNOWN, ContextLane.candidateLanguage(null, null, spanishHint = false), MusicStyle.FAMILY_TROPICAL, false,
        )
        val fromBatch = ContextLane.Lane(null, mixed = false, christian = false, families = setOf("tropical"), familyFromSeed = false)
        val fromSeed = fromBatch.copy(familyFromSeed = true)
        assertEquals("the seed's family proves it", 0, ContextLane.tier(fromSeed, salsa))
        // Review M8: one step lower, still kept (no extra searches: the gate counts it as before).
        assertEquals("the batch's family keeps it a step lower", 1, ContextLane.tier(fromBatch, salsa))
        assertNull("still a fence", ContextLane.tier(fromBatch, candidate("Mi flow", genre = "Urbano latino", target = noStyle)))
    }

    @Test
    fun `the seed artist's page proves the faith only with a faith word next to a music word`() {
        assertTrue(SeedArtistStudy.christianBio("Es un rapero y cantante dominicano de música urbana cristiana."))
        assertTrue(SeedArtistStudy.christianBio("He is an American Christian hip hop artist."))
        assertTrue(SeedArtistStudy.christianBio("Es una cantante de música gospel."))
        assertFalse("a name", SeedArtistStudy.christianBio("Christian Nodal es un cantante mexicano de regional."))
        assertFalse("a name after the music word", SeedArtistStudy.christianBio("The album features the singer Christian Smith."))
        assertFalse("a place", SeedArtistStudy.christianBio("Rapero nacido en San Cristóbal, República Dominicana."))
        assertFalse(SeedArtistStudy.christianBio(null))
    }

    @Test
    fun `only the sentence that says what the artist is counts, in English and in Spanish`() {
        // Review D3: soul singers whose later lines mention gospel are not Christian acts.
        assertFalse(
            "Al Green",
            SeedArtistStudy.christianBio(
                "Albert Leornes Greene, known professionally as Al Green, is an American singer, songwriter, pastor and record " +
                    "producer. He is best known for a series of soul hit singles in the early 1970s. He recorded gospel music during " +
                    "the 1980s.",
            ),
        )
        assertFalse(
            "Sam Cooke",
            SeedArtistStudy.christianBio(
                "Samuel Cook, known professionally as Sam Cooke, was an American singer, songwriter and entrepreneur. He began " +
                    "as the lead singer of the gospel group the Soul Stirrers.",
            ),
        )
        assertTrue(
            "an abbreviation before the defining sentence",
            SeedArtistStudy.christianBio("Redimi2 (n. Santo Domingo, 1979) es un rapero y compositor dominicano de música urbana cristiana."),
        )
        assertTrue(SeedArtistStudy.christianBio("Alex Zurdo es un cantante puertorriqueño de reguetón cristiano."))
        assertTrue(SeedArtistStudy.christianBio("Es un exponente del reggaetón cristiano y del trap."))
        assertTrue(SeedArtistStudy.christianBio("Es una salmista y compositora venezolana."))
        assertTrue(SeedArtistStudy.christianBio("Es un ministerio de alabanza y adoración de Guatemala."))
        assertTrue(SeedArtistStudy.christianBio("Es un grupo musical dominicano de corte cristiano."))
        assertTrue("plural", SeedArtistStudy.christianBio("The Clark Sisters are an American group of gospel singers."))
    }

    @Test
    fun `the artist's own titles prove the faith with half of them, never by a name`() {
        assertTrue(SeedArtistStudy.christianCatalogue(listOf("Gloria a Dios", "Cristo vive", "Flow")))
        assertTrue("a title that starts with the name of Jesus", SeedArtistStudy.christianCatalogue(listOf("Jesús es mi rey", "Flow")))
        assertFalse(SeedArtistStudy.christianCatalogue(listOf("Gloria a Dios", "Flow", "Dale", "Pa' la calle")))
        assertFalse("names", SeedArtistStudy.christianCatalogue(listOf("Christian Nodal - Adiós amor", "Cristian Castro - Azul")))
        assertFalse("a place", SeedArtistStudy.christianCatalogue(listOf("En vivo desde San Cristóbal", "Dale")))
    }

    @Test
    fun `every iTunes spelling of Christian music is Christian, never secular`() {
        // Review D4.
        for (g in listOf("Christian & Gospel", "Praise & Worship", "Contemporary Christian", "CCM", "Inspirational", "Música cristiana", "Gospel")) {
            assertTrue(g, GenreLane.isChristianGenre(g))
        }
        for (g in listOf("Salsa y Tropical", "Urbano latino", "Pop", "R&B/Soul", "Regional Mexicano")) {
            assertFalse(g, GenreLane.isChristianGenre(g))
        }
    }

    @Test
    fun `a cumbia list keeps the regional Mexican acts its search found, never salsa in a dembow list`() {
        // Review M9.
        val cumbia = StyleContinuity.Target(setOf("cumbia"), TitleLanguage.ES, christian = false)
        assertEquals(Verdict.MATCH, candidate("Amor a primera vista", genre = "Regional Mexicano", target = cumbia, search = true).verdict)
        assertEquals(Verdict.OFF, candidate("Tu amor", genre = "Salsa y Tropical", search = true).verdict)
    }

    @Test
    fun `a chip or a mood searches its own words in the seed's faith`() {
        assertEquals(StyleContinuity.searchQuery("dembow", TitleLanguage.ES, christian = true), steerFaithQueryForTest("Dembow", TitleLanguage.ES))
        assertEquals("Entrenamiento cristiano", steerFaithQueryForTest("Entrenamiento", TitleLanguage.ES))
        assertEquals("Workout christian", steerFaithQueryForTest("Workout", TitleLanguage.EN))
        assertEquals(StyleContinuity.christianQuery(TitleLanguage.ES), steerFaithQueryForTest(null, TitleLanguage.ES))
    }

    private fun steerFaithQueryForTest(words: String?, language: String?) = iad1tya.echo.music.playback.steerFaithQuery(words, language)

    @Test
    fun `a christian mark is forgotten after thirty days`() {
        val now = 100L * SeedArtistStudy.CHRISTIAN_TTL_MS
        assertTrue(SeedArtistStudy.fresh(now - SeedArtistStudy.TTL_MS, now, SeedArtistStudy.CHRISTIAN_TTL_MS))
        assertFalse(SeedArtistStudy.fresh(now - SeedArtistStudy.CHRISTIAN_TTL_MS, now, SeedArtistStudy.CHRISTIAN_TTL_MS))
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
        val lane = main("reco/ContextLane.kt")
        assertTrue(lane.contains("exact && languageProven -> if (!matched && !lane.familyFromSeed) 1 else 0"))
        // review M8: that lower step adds no searches or rounds
        assertTrue(gate.contains("val countLane = lane.copy(familyFromSeed = true)"))
        // review D2: a list is secular only by the songs whose faith is KNOWN, with a few of them
        assertTrue(gate.contains("knownFaith >= SEED_FAITH_MIN_KNOWN && secular * 2 > knownFaith"))
        assertTrue(gate.contains("return !GenreLane.isChristianGenre(genre) && GenreLane.styleFamily(genre) != GenreLane.STYLE_WORSHIP"))
        // the seed artist's own page, once per queue, a week of cache, nothing new offline or with Data Saver, in the background
        assertTrue(gate.contains("if (st.seedStudied.compareAndSet(false, true)) {"))
        assertTrue(gate.contains("st.seedStudy = scope.launch(Dispatchers.IO + SilentHandler) { studySeedArtist(seed.name, seedId, generation) }"))
        assertTrue(gate.contains("if (runCatching { iad1tya.echo.music.reco.SeedArtistStudy.isFresh(this, browseId) }.getOrDefault(true)) return"))
        assertTrue(gate.contains("iad1tya.echo.music.utils.ArtistPageCache.load(this, browseId)"))
        assertTrue(gate.contains("if (!isNetworkConnected.value || dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)) return"))
        assertFalse("the first song never waits for it", gate.contains("withTimeoutOrNull(MusicService.ENRICH_BEFORE_SCORE_MS) { YouTube.artist(browseId)"))
        assertTrue(gate.contains("if (site != \"playQueue\" && !resumeAfterSeed && !advanceIntoRadioRequested) {"))
        assertTrue(gate.contains("st.seedArtistPage?.takeIf { it.first == browseId }?.let { return it.second }"))
        assertTrue("only its own shelves", gate.contains("val titles = seedCatalogueTitles(page, browseId, name)"))
        // chips and moods choose the style (and language) only: the seed's faith still holds, with its rescue search
        assertTrue(gate.contains("val styleFree = st.chipSteered || moodChosen"))
        assertTrue(gate.contains("styleFree -> StyleContinuity.Target(null, null, target.christian)"))
        assertTrue(gate.contains("if (allowSearch && (!styleFree || lane.christian) && (!languageOnly || lane.christian) && exactCount() < minMatches) {"))
        assertFalse(gate.contains("if (!keepGenreLaneHint || exactStyle.chipSteered) return@withContext null"))
        val engine = main("playback/RadioContinuationEngine.kt")
        assertTrue(engine.contains("keepGenreLaneHint && (contextSteerActive || activeMoodParams != null)"))
        assertTrue(engine.contains("moodChosen = !contextSteerActive,"))
        // review D1: a chip or mood that leaves nothing never ends the queue
        assertTrue(engine.contains("fun lastSourcesApply(): Boolean = (steerFallback || (activeMoodParams == null && !exactStyle.chipSteered)) &&"))
        assertTrue(engine.contains("if (!appended && !artistLockExhausted && (exactStyle.chipSteered || activeMoodParams != null) && queueGeneration == seedGeneration) {"))
        val service = main("playback/MusicService.kt")
        assertTrue("the player's automix top-up goes through the gate", service.contains("topUpAutomixThroughGate(items.filter { !it.isHeardForSmartQueue(queued) })"))
        assertTrue(service.contains("site = \"automix\","))
        assertTrue("an autoplay chip goes through the gate", service.contains("site = \"chip\","))
        assertTrue(service.contains("exactStyle.chipTitle = chip.label"))
        assertTrue("a chip the faith leaves nothing of applies as before", service.contains(")?.takeIf { it.isNotEmpty() } ?: items"))
    }

    @Test
    fun `the seed artist's catalogue is its own songs and albums only`() {
        val me = com.music.innertube.models.Artist("Redimi2", "UCme")
        val other = com.music.innertube.models.Artist("Otro", "UCother")
        fun song(title: String, vararg a: com.music.innertube.models.Artist) = com.music.innertube.models.SongItem(
            id = title, title = title, artists = a.toList(), thumbnail = "", explicit = false,
        )
        val page = com.music.innertube.pages.ArtistPage(
            artist = com.music.innertube.models.ArtistItem(id = "UCme", title = "Redimi2", thumbnail = null, channelId = null, playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null),
            sections = listOf(
                com.music.innertube.pages.ArtistSection("Canciones", listOf(song("Gloria a Dios", me), song("Salsa ajena", other)), null),
                com.music.innertube.pages.ArtistSection("Aparece en", listOf(song("Feat ajeno", other, me)), null),
                com.music.innertube.pages.ArtistSection(
                    "Fans también escuchan",
                    listOf(com.music.innertube.models.ArtistItem(id = "UCx", title = "X", thumbnail = null, channelId = null, playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null)),
                    null,
                ),
                com.music.innertube.pages.ArtistSection("Después", listOf(song("Tarde", me)), null),
            ),
            description = null,
            subscriberCountText = null,
        )
        assertEquals(listOf("Gloria a Dios"), iad1tya.echo.music.playback.seedCatalogueTitles(page, "UCme", "Redimi2"))
    }
}
