package iad1tya.echo.music.reco

import iad1tya.echo.music.playback.AutoplayChip
import iad1tya.echo.music.reco.StyleContinuity.Verdict
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 999 — owner (2026-12-06): «La cola inteligente infinita se desvía siempre; quiero que actúe como si tuviera IA activada.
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
        // second review M-c
        assertTrue(SeedArtistStudy.christianBio("Barak es uno de los grupos de música cristiana más escuchados de República Dominicana."))
        assertTrue(SeedArtistStudy.christianBio("Lecrae is one of the best-known Christian hip hop artists."))
        assertTrue(
            "several abbreviations before the defining sentence",
            SeedArtistStudy.christianBio(
                "Juan Pérez Jr. (n. ca. 1980 en Santo Domingo, Rep. Dom.) es un rapero dominicano de música urbana cristiana.",
            ),
        )
    }

    /** Review 2026-12-16 (rows 999/554): a page that says nothing is unknown; secular only when the page defines a secular musician. */
    @Test
    fun `the seed artist's page proves it secular only by what it says, never by absence`() {
        assertTrue(SeedArtistStudy.secularBio("Elvis Crespo es un cantante y compositor puertorriqueño de merengue.", listOf("Suavemente")))
        assertTrue("a name is not a faith", SeedArtistStudy.secularBio("Christian Nodal es un cantante mexicano de regional.", listOf("Adiós amor")))
        assertFalse("no description", SeedArtistStudy.secularBio(null, listOf("Suavemente", "Tu sonrisa")))
        assertFalse("no titles and no description", SeedArtistStudy.secularBio("", emptyList()))
        assertFalse("nothing says what the artist is", SeedArtistStudy.secularBio("Nacido en Santo Domingo en 1979.", listOf("Flow")))
        assertFalse("not defined as a musician", SeedArtistStudy.secularBio("Es un empresario dominicano.", listOf("Flow")))
        assertFalse("a Christian page", SeedArtistStudy.secularBio("Es un rapero dominicano de música urbana cristiana.", listOf("Flow")))
        assertFalse("a church's group", SeedArtistStudy.secularBio("Es un ministerio de Guatemala.", listOf("Flow")))
        assertFalse("one of its own titles is Christian", SeedArtistStudy.secularBio("Es un rapero dominicano.", listOf("Gloria a Dios", "Flow")))
        val gate = main("playback/ExactStyleGate.kt")
        assertTrue(gate.contains("iad1tya.echo.music.reco.SeedArtistStudy.secularBio(page.description, titles) -> false"))
        assertTrue(main("reco/SeedArtistStudy.kt").contains("if (christian != null) ArtistStyleMemory.key(artist)?.let { key ->"))
    }

    /** Review 2026-12-16 (row 41): the seed's faith (a tapped song, a list) comes from its own words or proven artists, never a name. */
    @Test
    fun `the seed is Christian only by its own words or proven artists, never by a name`() {
        assertTrue(SeedArtistStudy.ownWordsChristian("Gloria a Dios"))
        assertTrue(SeedArtistStudy.ownWordsChristian("Christian Rap Mix"))
        assertFalse(SeedArtistStudy.ownWordsChristian("Adiós (feat. Christian Nodal)"))
        assertFalse(SeedArtistStudy.ownWordsChristian("Cristian Castro - Azul"))
        val gate = main("playback/ExactStyleGate.kt")
        val seed = gate.substringAfter("fun seedEvidenceChristian(t: TrackText): Boolean =").substringBefore("// Row 999 (owner 2026-12-06)")
        assertTrue(seed.length in 1..600)
        assertFalse(seed.contains("laneOfTrack"))
        assertFalse(seed.contains("laneOf("))
        assertTrue(gate.contains("val christianTracks = poolTexts.count { seedEvidenceChristian(it) }"))
        assertTrue(gate.contains("            christian = seedEvidenceChristian(t),\n"))
        assertTrue(gate.contains("else anchor != null && seedEvidenceChristian(anchor.trackText())"))
    }

    @Test
    fun `the artist's own titles prove the faith with half of them, never by a name`() {
        assertTrue(SeedArtistStudy.christianCatalogue(listOf("Gloria a Dios", "Cristo vive", "Flow", "Dale")))
        assertTrue("a title that starts with the name of Jesus", SeedArtistStudy.christianCatalogue(listOf("Jesús es mi rey", "Cristo vive", "Flow", "Dale")))
        // Row 1615 (owner 2026-12-17: «exige mínimo 4 títulos»): fewer than 4 titles never prove the faith.
        assertFalse(SeedArtistStudy.christianCatalogue(listOf("Jesús es mi rey", "Flow")))
        assertFalse(SeedArtistStudy.christianCatalogue(listOf("Gloria a Dios", "Cristo vive", "Flow")))
        assertFalse(SeedArtistStudy.christianCatalogue(listOf("Gloria a Dios", "Flow", "Dale", "Pa' la calle")))
        assertFalse("names", SeedArtistStudy.christianCatalogue(listOf("Christian Nodal - Adiós amor", "Cristian Castro - Azul")))
        assertFalse("a place", SeedArtistStudy.christianCatalogue(listOf("En vivo desde San Cristóbal", "Dale")))
        // second review M-b: a faith credit keeps its marker, a name in a credit does not count, «Christian Rap» says the faith
        assertTrue(SeedArtistStudy.christianCatalogue(listOf("Victoria (Con Jesús)", "Gloria a Dios", "Dale", "Flow")))
        assertTrue(SeedArtistStudy.christianCatalogue(listOf("Mi refugio (Contigo Cristo)", "Gloria a Dios", "Dale", "Flow")))
        assertFalse(SeedArtistStudy.christianCatalogue(listOf("Adiós (feat. Christian Nodal)", "Dale")))
        assertTrue(SeedArtistStudy.christianCatalogue(listOf("Christian Rap Mix", "Gloria a Dios", "Dale", "Flow")))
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
        // second review M-d: the lane of a track says so too
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOfTrack(mapOf("hillsong" to "Praise & Worship"), "Hillsong", "Oceans"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOfTrack(mapOf("lecrae" to "CCM"), "Lecrae", "Blessings"))
    }

    @Test
    fun `a cumbia list keeps the regional Mexican acts its search found, never salsa in a dembow list`() {
        // Review M9.
        val cumbia = StyleContinuity.Target(setOf("cumbia"), TitleLanguage.ES, christian = false)
        assertEquals(Verdict.MATCH, candidate("Amor a primera vista", genre = "Regional Mexicano", target = cumbia, search = true).verdict)
        assertEquals(Verdict.OFF, candidate("Tu amor", genre = "Salsa y Tropical", search = true).verdict)
    }

    @Test
    fun `only cumbia takes regional acts from its search, and regional never takes tropical ones`() {
        // Second review D-3.
        for (style in listOf("salsa", "merengue", "bachata", "vallenato")) {
            val t = StyleContinuity.Target(setOf(style), TitleLanguage.ES, christian = false)
            assertEquals(style, Verdict.OFF, candidate("Amor a primera vista", genre = "Regional Mexicano", target = t, search = true).verdict)
        }
        for (style in listOf("banda", "corridos")) {
            val t = StyleContinuity.Target(setOf(style), TitleLanguage.ES, christian = false)
            assertEquals(style, Verdict.OFF, candidate("Amor a primera vista", genre = "Salsa y Tropical", target = t, search = true).verdict)
        }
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
        // Owner 2026-12-16: a seed known secular from its own page keeps the rule even when the batch is mostly Christian.
        assertTrue(gate.contains("val secularContext = requested == null && !st.faithSeen && (!batchFaith || seedPageSecular) && items.isNotEmpty() &&\n        (seedSecular || seedPageSecular)"))
        // a family-only candidate is a match only when the family came from the seed
        assertTrue(gate.contains("familyFromSeed = seedFamilies.isNotEmpty(),"))
        val lane = main("reco/ContextLane.kt")
        assertTrue(lane.contains("exact && languageProven -> if (!matched && !lane.familyFromSeed) 1 else 0"))
        // review M8: that lower step adds no searches or rounds
        assertTrue(gate.contains("val countLane = lane.copy(familyFromSeed = true)"))
        // Owner 2026-12-16 (row 309): a song proven only by its language is unproven when the seed's family is known, and (review
        // 2026-12-16) it no longer counts toward the seed's fill then; the context's own artists and trusted searches keep their match
        assertTrue(gate.contains("languageOnly = !languageOnly && gateTarget.styles.isNullOrEmpty() && !ownArtist && !trustSearch(fromSearch),"))
        assertTrue(gate.contains("ContextLane.tier(countLane, judged[i].candidate.copy(languageOnly = judged[i].candidate.languageOnly && lane.familyFromSeed))"))
        // review D2: a list is secular only by the songs whose faith is KNOWN, with a few of them
        assertTrue(gate.contains("knownFaith >= SEED_FAITH_MIN_KNOWN && secular * 2 > knownFaith"))
        assertTrue(gate.contains("return !GenreLane.isChristianGenre(genre) && GenreLane.styleFamily(genre) != GenreLane.STYLE_WORSHIP"))
        // the seed artist's own page, once per queue, a week of cache, nothing new offline or with Data Saver, in the background
        assertTrue(gate.contains("if (st.seedStudied.compareAndSet(false, true)) {"))
        // row 1410: the same job also asks the seed artist's sub-genre (MusicBrainz tags), so every bounded wait on the study covers it
        assertTrue(gate.contains("st.seedStudy = scope.launch(Dispatchers.IO + SilentHandler) {"))
        assertTrue(gate.contains("val styleLookup = if (queueExternalSourcesHint && !dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)) {\n                        launch {"))
        assertTrue(gate.contains("queueGeneration == generation\n                                }\n                            }\n                        }\n                    } else {\n                        null\n                    }\n                    studySeedArtist(seed.name, seedId, generation)\n                    styleLookup?.join()"))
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
        // second review D-1: a chip the faith leaves nothing of changes nothing (steer undone, highlight reverted)
        val chip = service.substringAfter("fun selectAutoplayChip(chip: AutoplayChip) {").substringBefore("\n    }\n")
        assertTrue(chip.contains("exactStyle.chipKind = chip.kind"))
        assertTrue(chip.contains("if (gated.isEmpty()) {"))
        assertFalse("never the unfiltered chip batch in a faith queue", chip.contains("?.takeIf { it.isNotEmpty() } ?: items"))
        // Owner 2026-12-10: «Relacionado» keeps the detected context (not styleFree); ARTIST/MIX still steer.
        assertTrue(chip.contains("val relatedKeepsContext = chip.kind == AutoplayChip.Kind.RELATED"))
        assertTrue(chip.contains("exactStyle.chipSteered = false"))
        assertTrue(chip.contains("contextSteerActive = true"))
        assertTrue(chip.contains("exactStyle.chipSteered = true"))
        assertTrue("an artist chip's finds prove no faith", gate.contains("faithSource = gateTarget.christian && steer?.provesFaith != false,"))
        // second review M-e: when the continuation stands the chip down, the highlight goes back to «Relacionado»
        assertTrue(engine.contains("if (chipWas) standDownChipSteer()"))
        assertTrue(service.contains("_autoplaySelectedChip.value = _autoplayChips.value.firstOrNull { it.kind == AutoplayChip.Kind.RELATED }"))
        // fitAutomix with an active SuggestionFit profile never falls back to misfits
        // owner 2026-12-16 (row 309): judged against the queue's seed, proven-Christian songs out of a secular seed's pool
        val fitAutomix = service.substringAfter("private suspend fun fitAutomix(items: List<MediaItem>): List<MediaItem> {")
            .substringBefore("\n    }\n")
        assertTrue(fitAutomix.length in 1..4000)
        assertTrue(fitAutomix.contains("if (!profile.active) return@runCatching pool"))
        assertTrue(fitAutomix.contains("val offFaith = if (exactStyle.seedFaith == false) faithMismatchIds(items) else emptySet<String>()"))
        assertTrue(fitAutomix.contains("val seed = radioSeedPool.ifEmpty { listOfNotNull(radioAnchorMetadata) }.take(60).map { entry(it) }"))
        assertTrue(fitAutomix.contains("val profile = if (seedProfile.active) seedProfile else {"))
        // review 2026-12-16: a tapped song is judged by what the gate knows of it (proven faith only), never by the drifted live queue
        assertTrue(fitAutomix.contains("if (radioSeedPool.isEmpty() && anchor != null) {"))
        assertTrue(fitAutomix.contains("christian = st.seedFaith == true,"))
        assertFalse(fitAutomix.contains("if (fitting.isEmpty()) items else fitting"))
        // second review D-2 / M-a: a tapped song's first batch waits for the seed study inside the genre window; one wait per queue
        assertTrue(service.contains("withTimeoutOrNull(ENRICH_BEFORE_SCORE_MS) { enrichJob.join(); seedStudy?.join() }"))
        assertTrue(gate.contains("st.seedStudy?.takeIf { it.isActive && st.seedStudyAwaited.compareAndSet(false, true) }"))
        // second review M-d — owner 2026-12-17 (row 1616): the iTunes genre now votes through ArtistFaith, whose fromGenre still
        // reads «Praise & Worship», «CCM» and «Inspirational» as Christian (GenreLane.isChristianGenre)
        assertTrue(gate.contains("iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, t.primary) == true"))
        val faith = main("reco/ArtistFaith.kt")
        assertTrue(faith.contains("GenreLane.isChristianGenre(genre) -> true"))
    }

    @Test
    fun `the owner's scenario - a secular related artist's chip in a christian dembow queue lets none of its songs in`() {
        // The rescue search under an artist chip proves no faith: its finds need their own Christian evidence.
        val steer = iad1tya.echo.music.playback.steerSearchFor(
            mood = false, moodTitle = null, chipKind = iad1tya.echo.music.playback.AutoplayChip.Kind.ARTIST, chipTitle = "Artista Secular",
            seedStyles = setOf("dembow"), language = TitleLanguage.ES,
        )
        assertEquals("Artista Secular cristiano", steer.query)
        assertFalse(steer.provesFaith)
        val lane = ContextLane.Lane(null, mixed = false, christian = true, families = emptySet())
        val secularSong = ContextLane.Candidate(
            Verdict.MATCH, ContextLane.candidateLanguage(null, null, spanishHint = false), MusicStyle.FAMILY_URBAN, christian = false,
        )
        assertNull("its secular songs never enter the christian queue", ContextLane.tier(lane, secularSong))
        assertEquals(0, ContextLane.tier(lane, ContextLane.Candidate(secularSong.verdict, secularSong.language, secularSong.family, christian = true)))
    }

    @Test
    fun `the rescue search of each chip kind`() {
        fun steer(kind: AutoplayChip.Kind?, title: String?) =
            iad1tya.echo.music.playback.steerSearchFor(false, null, kind, title, setOf("dembow"), TitleLanguage.ES)
        val related = steer(AutoplayChip.Kind.RELATED, "Relacionado")
        assertEquals("«Relacionado» asks for the seed's style in its faith", StyleContinuity.searchQuery("dembow", TitleLanguage.ES, christian = true), related.query)
        assertTrue(related.provesFaith)
        assertNull("a mix whose title names no style does not search", steer(AutoplayChip.Kind.MIX, "Mix de Juan").query)
        assertEquals(StyleContinuity.searchQuery("bachata", TitleLanguage.ES, christian = true), steer(AutoplayChip.Kind.MIX, "Bachata Mix").query)
        val noSeedStyle = iad1tya.echo.music.playback.steerSearchFor(false, null, AutoplayChip.Kind.RELATED, "Relacionado", null, TitleLanguage.ES)
        assertEquals(StyleContinuity.christianQuery(TitleLanguage.ES), noSeedStyle.query)
        assertTrue("then it is filler only", noSeedStyle.generic)
        val mood = iad1tya.echo.music.playback.steerSearchFor(true, "Entrenamiento", null, null, setOf("dembow"), TitleLanguage.ES)
        assertEquals("Entrenamiento cristiano", mood.query)
        assertTrue(mood.provesFaith)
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
