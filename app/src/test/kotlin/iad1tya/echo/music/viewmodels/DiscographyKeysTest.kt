package iad1tya.echo.music.viewmodels

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reconciliation contract of the artist discography completion (ArtistItemsViewModel).
 *
 * Guards the two regressions that made the owner's discographies come back incomplete:
 *  1. asymmetric keys — `have`/`missing` compared flat normalized titles while the rest of the pipeline
 *     compared reconKeys, so a live edition on the YouTube page masked the studio album of the same name;
 *  2. network-probe fragility — an inconclusive quality probe counted as "missing", so a throttled run
 *     spent its whole search budget re-looking-up albums the user already had.
 */
class DiscographyKeysTest {

    private fun quality(songCount: Int, basicOk: Boolean) = AlbumQuality(songCount, basicOk)

    // ── reconKey: live/acoustic stays distinct, everything else still collapses ──

    @Test fun liveEditionIsNotTheStudioAlbum() {
        // the bug: these two must NEVER share a key, or one masks/overwrites the other
        assertNotEquals(reconKey("Lenguaje de Amor"), reconKey("Lenguaje de Amor (En Vivo)"))
    }

    @Test fun liveVariantsAllCarryTheMarker() {
        for (raw in listOf(
            "Lenguaje de Amor (En Vivo)",
            "Lenguaje de Amor - En Vivo",
            "Lenguaje de Amor (Live)",
            "Lenguaje de Amor (Acústico)",
            "Lenguaje de Amor (Unplugged)",
            // Owner 2026-12-21: the Portuguese «Ao Vivo» is live too — it used to share the studio album's key.
            "Lenguaje de Amor (Ao Vivo)",
            // Owner 2026-12-21: Alex Campos' «Derroche de Amor - El Concierto» is his live album.
            "Derroche de Amor - El Concierto",
        )) {
            assertTrue(raw, reconKey(raw).endsWith(LIVE_MARKER))
        }
    }

    @Test fun elConciertoIsLiveOnlyAsTheEditionPart() {
        // Owner 2026-12-21 (review fix): «X - El Concierto» / «X (El Concierto)» is the live album; the words inside a title are not.
        assertTrue(reconKey("Derroche de Amor (El Concierto)").endsWith(LIVE_MARKER))
        assertFalse(reconKey("Nos Vemos en el Concierto").endsWith(LIVE_MARKER))
        assertFalse(reconKey("El Concierto de Aranjuez").endsWith(LIVE_MARKER))
    }

    @Test fun sameRecordingStillCollapses() {
        // deluxe / remaster / EP suffixes are the SAME recording → one entry, not two
        val studio = reconKey("Lenguaje de Amor")
        assertEquals(studio, reconKey("Lenguaje de Amor (Deluxe)"))
        assertEquals(studio, reconKey("Lenguaje de Amor - Remastered"))
        assertEquals(studio, reconKey("lenguaje de amor"))
    }

    @Test fun plainKeyStripsTheMarkerForITunesLookups() {
        assertEquals(reconKey("Lenguaje de Amor"), plainKey(reconKey("Lenguaje de Amor (En Vivo)")))
    }

    // ── defect 1: have/missing must use the SAME key as grouping/assembly ──

    /** The `missing` filter, exactly as buildCompleteDiscography computes it. */
    private fun missing(youtubeHas: List<String>, itunesLists: List<String>): List<String> {
        val have = youtubeHas.map { reconKey(it) }.toSet()
        return itunesLists.filter { reconKey(it) !in have }
    }

    @Test fun studioAlbumIsStillSearchedWhenYouTubeOnlyHasTheLiveEdition() {
        // Alex Campos: the artist page lists only "Lenguaje de Amor (En Vivo)"; iTunes lists the studio one.
        val toSearch = missing(
            youtubeHas = listOf("Lenguaje de Amor (En Vivo)", "Regreso a Ti"),
            itunesLists = listOf("Lenguaje de Amor", "Regreso a Ti"),
        )
        assertEquals(listOf("Lenguaje de Amor"), toSearch)
    }

    @Test fun liveEditionIsSearchedWhenYouTubeOnlyHasTheStudioAlbum() {
        val toSearch = missing(
            youtubeHas = listOf("Lenguaje de Amor"),
            itunesLists = listOf("Lenguaje de Amor", "Lenguaje de Amor (En Vivo)"),
        )
        assertEquals(listOf("Lenguaje de Amor (En Vivo)"), toSearch)
    }

    @Test fun aTrueDuplicateIsStillNotResearched() {
        // dedupe must survive the fix: an album already listed (any edition suffix) is never re-searched
        val toSearch = missing(
            youtubeHas = listOf("Lenguaje de Amor (Deluxe Edition)"),
            itunesLists = listOf("Lenguaje de Amor"),
        )
        assertTrue(toSearch.toString(), toSearch.isEmpty())
    }

    @Test fun bothEditionsAreLookedUpWhenYouTubeHasNeither() {
        val toSearch = missing(
            youtubeHas = emptyList(),
            itunesLists = listOf("Lenguaje de Amor", "Lenguaje de Amor (En Vivo)"),
        )
        assertEquals(2, toSearch.distinctBy { reconKey(it) }.size)
    }

    // ── defect 2: an inconclusive probe must count as "have", never as "missing" ──

    @Test fun unprobedAlbumCountsAsPresent() {
        // past the 60-fetch cap → never probed → trust it, don't burn the search budget on it
        assertTrue(countsAsHave(null, 12))
    }

    @Test fun throttledProbeCountsAsPresent() {
        // YouTube throttled the album fetch → inconclusive, NOT a verdict of "truncated"
        assertTrue(countsAsHave(null, null))
    }

    @Test fun provenTruncatedAlbumStaysResearchable() {
        // the probe's positive signal is preserved: real data, real failure → eligible for re-completion
        assertFalse(countsAsHave(quality(12, false), 12))
        assertFalse(countsAsHave(quality(2, true), 12))
    }

    @Test fun goodAlbumCountsAsPresent() {
        assertTrue(countsAsHave(quality(12, true), 12))
    }

    // ── acceptance floor: the SMALLEST iTunes edition, not the largest ──

    @Test fun standardEditionPassesAgainstItsOwnTrackCount() {
        assertTrue(isComplete(quality(12, true), 12))
    }

    @Test fun standardEditionIsRejectedIfADeluxeCountIsUsedAsTheFloor() {
        // documents WHY floorTracks is the MIN across stores: with the deluxe count (24) as the floor a
        // perfectly good 12-track standard edition fails ceil(24*0.6)=15 and is thrown away
        assertFalse(isComplete(quality(12, true), 24))
        assertTrue(isComplete(quality(12, true), 12))
    }

    @Test fun unknownTrackCountDoesNotGate() {
        assertTrue(isComplete(quality(3, true), null))
        assertTrue(isComplete(quality(3, true), 0))
    }

    @Test fun halfAnAlbumIsStillRejected() {
        assertFalse(isComplete(quality(4, true), 12))
    }

    // ── defect 1: how the acceptance floor is BUILT (not just how it is applied) ──
    //
    // The tests above hand isComplete a hardcoded floor, so they say nothing about whether the pipeline ever
    // produces a usable one. It did not: normalizeTitle strips the "- Single" suffix, so iTunes' 1-track
    // "Look Up Child - Single" shared the 13-track album's key and a plain MIN pinned the floor at 1 —
    // `songCount < ceil(1 * 0.6)` rejects only an album with ZERO songs, i.e. the anti-truncation gate was
    // disabled and a 3-of-13 upload counted as complete.

    @Test fun aSingleEntryCannotCollapseTheFloorOfItsAlbum() {
        val floor = buildFloorTracks(listOf("Look Up Child" to 13, "Look Up Child - Single" to 1))
        assertEquals(13, floor.getValue("look up child"))
    }

    @Test fun theBuiltFloorActuallyRejectsATruncatedUpload() {
        // end to end: build the floor the way the pipeline does, then run the real gate against it
        val floor = buildFloorTracks(listOf("Look Up Child" to 13, "Look Up Child - Single" to 1))
        val truncated = quality(3, true) // 3 of 13 tracks, durations fine — the shape that used to slip through
        assertFalse(isComplete(truncated, floor["look up child"]))
        assertFalse(countsAsHave(truncated, floor["look up child"]))
        assertTrue(isComplete(quality(13, true), floor["look up child"]))
    }

    @Test fun theFloorIsStillTheSmallestMultiTrackEditionAcrossStores() {
        // the MIN-across-stores rule survives: a standard edition must not be judged against a deluxe count
        val floor = buildFloorTracks(
            listOf("Look Up Child" to 24, "Look Up Child" to 13, "Look Up Child - Single" to 1),
        )
        assertEquals(13, floor.getValue("look up child"))
        assertTrue(isComplete(quality(13, true), floor["look up child"]))
    }

    @Test fun anUnknownTrackCountNeverBecomesTheFloor() {
        val floor = buildFloorTracks(listOf("Look Up Child" to 0, "Look Up Child" to 10))
        assertEquals(10, floor.getValue("look up child"))
        // nothing but unknowns → 0 → isComplete does not gate at all
        assertEquals(0, buildFloorTracks(listOf("Sin Datos" to 0)).getValue("sin datos"))
        assertTrue(isComplete(quality(3, true), buildFloorTracks(listOf("Sin Datos" to 0))["sin datos"]))
    }

    @Test fun aReleaseITunesOnlyKnowsAsASingleKeepsItsOwnFloor() {
        val floor = buildFloorTracks(listOf("Solo Un Sencillo - Single" to 1))
        assertEquals(1, floor.getValue("solo un sencillo"))
    }

    // ── defect 6: "- EP" collapses the floor exactly like "- Single" did ──
    //
    // normalizeTitle strips "- EP" too, so a 4-track "X - EP" shared the 12-track album's key. "More than
    // one track" let it through and the floor became 4 → ceil(4*0.6)=3, so a 3-of-12 TRUNCATED upload passed
    // isComplete, was marked present by countsAsHave and could win Phase D. The MAX rule demanded 8.

    @Test fun anEpEditionCannotSetTheFloorOfItsAlbum() {
        val floor = buildFloorTracks(listOf("Sin Fronteras" to 12, "Sin Fronteras - EP" to 4))
        assertEquals(12, floor.getValue("sin fronteras"))
        val truncated = quality(3, true) // 3 of 12, durations fine — the shape that slipped through
        assertFalse(isComplete(truncated, floor["sin fronteras"]))
        assertFalse(countsAsHave(truncated, floor["sin fronteras"]))
        assertTrue(isComplete(quality(12, true), floor["sin fronteras"]))
    }

    @Test fun aTwoTrackMiniEditionCannotSetTheFloorEither() {
        // 2 tracks passes the old "more than one" test but is still not an edition of a 12-track album
        assertEquals(12, buildFloorTracks(listOf("X Album" to 12, "X Album - EP" to 2)).getValue("x album"))
    }

    @Test fun aStandardEditionIsNotMistakenForAMiniEdition() {
        // the ratio rule must NOT undo the MIN-across-stores protection: a standard edition is never under
        // half of its own deluxe, so it still sets the floor (and still passes its own gate)
        for (pair in listOf(listOf(24, 12), listOf(24, 13), listOf(18, 10))) {
            val (deluxe, standard) = pair
            val floor = buildFloorTracks(listOf("Look Up Child" to deluxe, "Look Up Child" to standard))
            assertEquals("$deluxe/$standard", standard, floor.getValue("look up child"))
            assertTrue("$deluxe/$standard", isComplete(quality(standard, true), floor["look up child"]))
        }
    }

    @Test fun aGenuinelyShortAlbumStillKeepsARealFloor() {
        // the fullest edition of itself always passes its own ratio test → a 5-track album still gates at 3
        val floor = buildFloorTracks(listOf("Corto" to 5))
        assertEquals(5, floor.getValue("corto"))
        assertFalse(isComplete(quality(2, true), floor["corto"]))
        assertTrue(isComplete(quality(5, true), floor["corto"]))
    }

    @Test fun expectedTracksStillRanksByTheFullestEdition() {
        // ranking keeps the MAX — a deluxe upload must still beat a truncated one
        val expected = buildExpectedTracks(
            listOf("Look Up Child" to 13, "Look Up Child" to 24, "Look Up Child - Single" to 1),
        )
        assertEquals(24, expected.getValue("look up child"))
    }

    // ── defect 2: an album hit must have the SAME liveness as the key it was searched for ──
    //
    // Phase B searches the marker-FREE normalized title, so a lookup of "X (En Vivo)" happily matched the
    // studio album "X". The pair was returned under the live key, that key was then discarded, and Phase D
    // regrouped the item by reconKey(item.title) — into the STUDIO group. No live group was ever created,
    // and because the album search had "succeeded" the community-playlist fallback never ran.

    @Test fun aStudioAlbumCannotSatisfyALiveRequest() {
        val requested = reconKey("Lenguaje de Amor (En Vivo)")
        assertFalse(matchesLiveness("Lenguaje de Amor", requested))
        assertFalse(matchesLiveness("Lenguaje de Amor (Deluxe)", requested))
    }

    @Test fun aLiveAlbumCannotSatisfyAStudioRequest() {
        val requested = reconKey("Lenguaje de Amor")
        assertFalse(matchesLiveness("Lenguaje de Amor (En Vivo)", requested))
        assertFalse(matchesLiveness("Lenguaje de Amor En Vivo", requested))
    }

    @Test fun aGenuineStudioRequestStillMatchesAStudioAlbum() {
        val requested = reconKey("Lenguaje de Amor")
        assertTrue(matchesLiveness("Lenguaje de Amor", requested))
        assertTrue(matchesLiveness("Lenguaje de Amor (Deluxe Edition)", requested))
        assertTrue(matchesLiveness("Lenguaje de Amor - Remastered", requested))
    }

    @Test fun anAcceptedHitLandsInTheGroupThatAskedForIt() {
        // the real invariant: Phase D regroups by reconKey(item.title), so a hit is only usable if that key
        // equals the key the search was filed under. matchesLiveness is what guarantees it.
        for ((requested, hit) in listOf(
            "Lenguaje de Amor (En Vivo)" to "Lenguaje de Amor En Vivo",
            "Lenguaje de Amor (En Vivo)" to "Lenguaje de Amor (Live)",
            "Lenguaje de Amor" to "Lenguaje de Amor (Deluxe)",
        )) {
            val key = reconKey(requested)
            assertTrue("$requested <- $hit", matchesLiveness(hit, key))
            assertEquals("$requested <- $hit", key, reconKey(hit))
        }
    }

    // ── defect 3: a parenthesised "(Instrumental)" must not whitelist the studio title ──

    @Test fun aParenthesisedInstrumentalDoesNotWhitelistTheStudioTitle() {
        // normalizeTitle drops parentheticals, so keying the flag by the RAW title marked the STUDIO album's
        // key as "instrumental is genuine here" and the anti-karaoke guard filtered nothing.
        val instrumental = buildInstrumentalTitles(
            listOf("Lenguaje de Amor" to 12, "Lenguaje de Amor (Instrumental)" to 12),
        )
        assertFalse(instrumental.toString(), reconKey("Lenguaje de Amor") in instrumental)
    }

    @Test fun aGenuinelyInstrumentalReleaseIsStillWhitelisted() {
        val instrumental = buildInstrumentalTitles(
            listOf("Instrumental Worship" to 10, "Piano Karaoke Sessions" to 8, "Lenguaje de Amor" to 12),
        )
        assertTrue(instrumental.toString(), "instrumental worship" in instrumental)
        assertTrue(instrumental.toString(), "piano karaoke sessions" in instrumental)
        assertFalse(instrumental.toString(), "lenguaje de amor" in instrumental)
    }

    // ── defect 4: the separator-less live form must share the parenthesised key ──

    @Test fun theSeparatorLessLiveFormSharesTheParenthesisedKey() {
        // "X En Vivo" is YouTube Music's usual form, "X (En Vivo)" is iTunes'. Two keys for one record meant
        // it was declared missing, re-searched, and then emitted TWICE by the assembly dedupe.
        val live = reconKey("Lenguaje de Amor (En Vivo)")
        assertEquals(live, reconKey("Lenguaje de Amor En Vivo"))
        assertEquals(live, reconKey("Lenguaje de Amor - En Vivo"))
    }

    @Test fun everyUNAMBIGUOUSLiveMarkerNormalizesToTheStudioBase() {
        val expected = reconKey("Lenguaje de Amor") + LIVE_MARKER
        for (raw in listOf(
            // parenthesised (iTunes' form) — the whole parenthetical goes, venue/date clause included
            "Lenguaje de Amor (En Vivo)",
            "Lenguaje de Amor (Live)",
            "Lenguaje de Amor (Acústico)",
            "Lenguaje de Amor (Unplugged)",
            "Lenguaje de Amor (En Vivo Desde Bogotá)",
            // after a REAL separator — any marker of the list, plus its venue/date tail
            "Lenguaje de Amor - En Vivo",
            "Lenguaje de Amor - Acústico",
            "Lenguaje de Amor: Live",
            "Lenguaje de Amor, Unplugged",
            "Lenguaje de Amor - Live at the Apollo",
            "Lenguaje de Amor - En Vivo 2020",
            "Lenguaje de Amor - En Vivo Desde Bogotá",
            // separator-less: ONLY the multi-word Spanish forms (YouTube Music's form, the owner's case)
            "Lenguaje de Amor En Vivo",
            "Lenguaje de Amor En Directo",
            "Lenguaje de Amor En Concierto",
        )) {
            assertEquals(raw, expected, reconKey(raw))
        }
    }

    // ── defect 5: the strip must never MUTILATE a legitimate title ──
    //
    // The two mistakes are NOT symmetric. A missed strip costs one wasted lookup (the release is searched
    // again and, at worst, listed twice). A WRONG strip renames the album to a shorter title that collides
    // with another release — and Phase D keeps ONE winner per key, so the loser disappears from the
    // discography, the exact opposite of what this feature is for. Every title below is real and every one
    // was mutilated by the separator-less venue clause ("marker + everything after it, any separator or
    // none"), which is why that clause now exists only in the parenthesised/separator form.

    @Test fun aLegitimateTitleIsNeverShortenedByTheLiveStrip() {
        for ((raw, whole) in listOf(
            "We Live in Time" to "we live in time",                       // used to become "we"
            "Sessions Live at the Apollo" to "sessions live at the apollo", // used to become "sessions"
            "Nada Es Igual Live 2019" to "nada es igual live 2019",        // digit branch → "nada es igual"
            "Long Live" to "long live",
            "MTV Unplugged" to "mtv unplugged",
            "MTV Unplugged in New York" to "mtv unplugged in new york",
            "Radio Live" to "radio live",
            "One Live" to "one live",
        )) {
            assertEquals(raw, whole, plainKey(reconKey(raw)))
        }
    }

    @Test fun twoRealAlbumsOfTheSameSeriesKeepTwoKeys() {
        // "MTV Unplugged" is a huge series (Maná, Shakira, Alejandro Sanz, Café Tacvba). Both entries used
        // to collapse to "mtv", so an artist holding both lost one of them in Phase D.
        assertNotEquals(reconKey("MTV Unplugged"), reconKey("MTV Unplugged in New York"))
        assertNotEquals(reconKey("Long Live"), reconKey("Long Live the King"))
        assertNotEquals(reconKey("We Live in Time"), reconKey("We Live in Sound"))
    }

    @Test fun anAmbiguousSeparatorLessMarkerIsDeliberatelyNotStripped() {
        // Conservative by design: a bare single-word marker with no separator stays in the key. The cost is
        // one wasted lookup (and at worst a duplicate row); the alternative deletes "MTV Unplugged" & co.
        for (raw in listOf(
            "Lenguaje de Amor Live",
            "Lenguaje de Amor Unplugged",
            "Lenguaje de Amor Acústico",
            "Lenguaje de Amor Acoustic",
            // venue/date tail with NO separator: this shape is what ate whole titles, so it is left alone
            "Lenguaje de Amor En Vivo Desde Bogotá",
            "Lenguaje de Amor En Vivo 2020",
            "Lenguaje de Amor Unplugged in New York",
        )) {
            assertNotEquals(raw, reconKey("Lenguaje de Amor") + LIVE_MARKER, reconKey(raw))
            assertTrue(raw, plainKey(reconKey(raw)).startsWith("lenguaje de amor "))
        }
    }

    @Test fun aTitleThatIsNothingButAMarkerKeepsAllItsWords() {
        // the strip may never leave fewer than one meaningful word, and never fires when the marker IS the
        // title — otherwise every such release would share one empty key
        for (raw in listOf("En Vivo", "Live", "En Directo", "Unplugged", "Acústico", "Directo al Corazón")) {
            assertEquals(raw, raw.lowercase(), plainKey(reconKey(raw)))
        }
    }

    @Test fun theOwnersCaseKeysTheSameInAllThreeForms() {
        // "Alex Campos En Vivo" (YouTube Music) == "Alex Campos (En Vivo)" (iTunes) == "Alex Campos - En Vivo"
        val paren = reconKey("Alex Campos (En Vivo)")
        assertEquals(paren, reconKey("Alex Campos En Vivo"))
        assertEquals(paren, reconKey("Alex Campos - En Vivo"))
        assertNotEquals(paren, reconKey("Alex Campos"))
        // …while the separator-less venue form is simply left whole (one wasted lookup, no mutilation)
        assertEquals("alex campos en vivo desde bogotá", plainKey(reconKey("Alex Campos En Vivo Desde Bogotá")))
    }

    @Test fun aTitleWhoseOwnWordsLookLikeMarkersIsNotMutilated() {
        // stripping only fires after a real separator, or for a multi-word Spanish marker that ENDS the
        // title — so these survive whole. Otherwise "Long Live the King" collapses to "long" and collides.
        assertEquals("en vivo", plainKey(reconKey("En Vivo")))
        assertEquals("directo al corazón", plainKey(reconKey("Directo al Corazón")))
        assertEquals("live your life", plainKey(reconKey("Live Your Life")))
        assertEquals("long live the king", plainKey(reconKey("Long Live the King")))
        assertEquals("el directo al corazón", plainKey(reconKey("El Directo al Corazón")))
    }

    @Test fun studioTitlesAreUnaffectedByTheLiveStrip() {
        assertEquals("lenguaje de amor", reconKey("Lenguaje de Amor"))
        assertEquals("regreso a ti", reconKey("Regreso a Ti - EP"))
        assertEquals("look up child", reconKey("Look Up Child (Deluxe)"))
        assertEquals("look up child", reconKey("Look Up Child - Single"))
    }

    // ── ronda 7: hasTruncatedTrack — "no quiero álbumes con canciones cortadas" ──

    @Test fun oneClearlyTruncatedTrackAmongNormalOnesIsCaught() {
        // a normal ~3.5min-median album with one track cut to ~40s (a botched rip / preview upload)
        val durations = listOf(210, 205, 40, 220, 198)
        val median = durations.sorted()[durations.size / 2] // 205
        assertTrue(hasTruncatedTrack(durations, median))
    }

    @Test fun aLegitimateShortInterludeInAShortAlbumIsNotFlagged() {
        // an EP whose songs are themselves short (median 70s): a 40s interlude is proportionally normal
        val durations = listOf(65, 70, 40, 75)
        val median = durations.sorted()[durations.size / 2] // 70
        assertFalse(hasTruncatedTrack(durations, median))
    }

    @Test fun noTrackBelowTheAbsoluteFloorIsNeverFlaggedEvenIfProportionallyShort() {
        // every track is a real song (>= 60s), even one well under half the median (65 < 300/2=150) —
        // the absolute floor alone saves it from being misread as truncated
        val durations = listOf(300, 65, 290, 310)
        val median = durations.sorted()[durations.size / 2] // 300
        assertFalse(hasTruncatedTrack(durations, median))
    }

    @Test fun anAlbumWithNoTruncatedTrackIsClean() {
        val durations = listOf(180, 200, 190, 210)
        val median = durations.sorted()[durations.size / 2]
        assertFalse(hasTruncatedTrack(durations, median))
    }

    // ── Row 1039: Lauren Daigle's real «Lauren Daigle» (2023) vs its 8-clip «TikTok Bundle» YouTube Music titles the same ──

    /** Apple's durations (s) of the real album (id 1694346740, 23 songs); tracks 15, 18 and 22 are «Interlude #1/#2/#3». */
    private val laurenDaigle2023 = listOf(259, 258, 176, 192, 211, 234, 270, 227, 209, 231, 242, 290, 200, 250, 57, 214, 155, 54, 189, 222, 209, 55, 220)
    private val laurenDaigle2023Titles = laurenDaigle2023.indices.map { i ->
        when (i) { 14 -> "Interlude #1"; 17 -> "Interlude #2"; 21 -> "Interlude #3"; else -> "Song ${i + 1}" }
    }

    @Test fun row1039_theRealAlbumsInterludesAreNotTruncatedTracks() {
        val median = laurenDaigle2023.sorted()[laurenDaigle2023.size / 2] // 214
        assertFalse(hasTruncatedTrack(laurenDaigle2023, median, laurenDaigle2023Titles))
        // Without the titles its 54-57 s interludes read as cut songs — why qualityFromSongs passes them.
        assertTrue(hasTruncatedTrack(laurenDaigle2023, median))
        // An «Intro» / «Outro» / «Skit» / «Interludio» likewise; a short song with any other title is still caught.
        for (title in listOf("Intro", "Outro", "Skit", "Interludio", "Interlude (Reprise)")) {
            assertFalse(title, hasTruncatedTrack(listOf(210, 205, 40, 220, 198), 205, listOf("A", "B", title, "D", "E")))
        }
        assertTrue(hasTruncatedTrack(listOf(210, 205, 40, 220, 198), 205, listOf("A", "B", "Introspection", "D", "E")))
    }

    @Test fun row1039_theTikTokBundleStillFails() {
        // Apple id 1830512736: 8 clips of 0:23-1:04 — its median (43 s) is under the 90 s a real album needs.
        val bundle = listOf(30, 23, 43, 63, 64, 51, 26, 38)
        val median = bundle.sorted()[bundle.size / 2]
        assertTrue(median < 90)
    }

    @Test fun row1039_aPassingEditionOutranksAnUnknownOneAndAFailingOne() {
        val real = editionRank(AlbumQuality(songCount = 23, basicOk = true))
        val bundle = editionRank(AlbumQuality(songCount = 8, basicOk = false))
        val unknown = editionRank(null)
        assertTrue(real > unknown && unknown > bundle)
        assertTrue(editionRank(AlbumQuality(23, true)) > editionRank(AlbumQuality(12, true)))
        assertTrue("a failing one never beats an unknown one", editionRank(AlbumQuality(5_000, false)) < unknown)
    }

    // ── Row 1039: Funky («UNO (Pistas Originales)», his namesakes' albums in his «Álbumes») ──

    @Test fun row1039_pistasIsAnInstrumentalMarker() {
        assertTrue(isInstrumentalTitle("UNO (Pistas Originales)"))
        assertTrue(isInstrumentalTitle("Lenguaje de Amor (Instrumental)"))
        assertFalse("«pista» alone is a word of titles", isInstrumentalTitle("La Pista"))
        assertFalse(isInstrumentalTitle("UNO"))
    }

    private fun yt(id: String, title: String, year: Int? = null) = com.music.innertube.models.AlbumItem(
        browseId = id, playlistId = "OLAK_$id", title = title, artists = null, year = year, thumbnail = "",
    )

    private fun shelf(title: String, vararg titles: String) =
        com.music.innertube.pages.ArtistSection(title, titles.mapIndexed { i, t -> yt("$title$i", t) }, null)

    /**
     * Funky's «Álbumes» «Ver todos» (owner's screenshot, 2026-12-09), his page's other items (Spanish and English only) and his iTunes
     * catalogue (artist id 80960663). The namesakes' years are illustrative; the rule no longer reads years.
     */
    private val funkyList = listOf(
        yt("locura", "La Locura", 2026), yt("parentesis", "PARÉNTESIS", 2024), yt("rewind", "Rewind", 2023), yt("rojo", "Rojo", 2022),
        yt("uno", "UNO (Pistas Originales)", 2022), yt("agua", "Agua", 2019), yt("indestructible", "Indestructible", 2015),
        yt("reset", "Reset", 2011), yt("corriendo", "Corriendo Para Ganar", 2006), yt("especie", "Especie en Peligro", 2004),
        yt("mas", "Más", 2013), yt("tarp", "Tarp krentančių žvaigždžių", 2012), yt("desimties", "Dešimties Metų Istorija", 2014),
        yt("leto", "Разноцветное лето", 2016), yt("tebe", "Только тебе", 2018), yt("funkytown", "Funkytown", 2002),
    )
    private val funkyOthers = listOf("Funky", "Nada Sin Ti", "Wow", "La Fiesta", "Por Qué Yo", "Lenguaje de Amor", "Mi Generación")
    private val funkyItunes = listOf(
        "Reset", "Indestructible", "UNO", "Acceso Total Tour Edition", "Especie en Peligro", "Rojo", "Más",
        "La Fiesta - Single", "En Vivo, Vol. 1 - Single", "La Locura, Vol. 1", "PARÉNTESIS",
    )
    private val funkyNamesakes = setOf("tarp", "desimties", "leto", "tebe")

    @Test fun row1039_aNamesakesAlbumsAreHiddenOnlyWhenEveryPartOfTheRuleHolds() {
        val verdict = homonymAlbumIds(funkyList, funkyOthers, funkyItunes)
        assertEquals(NamesakeVerdict(funkyNamesakes, pending = false), verdict)
        // «Funkytown» (plain letters) and «Más», «PARÉNTESIS» (Spanish accents) are no candidates.
        for (title in listOf("Funkytown", "Más", "PARÉNTESIS", "1º Aniversario", "2ª Parte", "Corazón Valiente")) {
            assertEquals(title, emptySet<String>(), writingMarks(title))
        }
        assertEquals(setOf("LATIN_EXTENDED"), writingMarks("Dešimties Metų Istorija"))
        assertEquals(setOf("CYRILLIC"), writingMarks("Только тебе"))
        assertEquals("one mark for Japanese, Chinese and Korean", setOf("EAST_ASIAN"), writingMarks("残響リファレンス 꽃갈피"))
        // (a) A single, a song or what he appears on in that writing makes it his.
        assertEquals(setOf("tarp", "desimties"), homonymAlbumIds(funkyList, funkyOthers + "Тебе (Remix)", funkyItunes).hidden)
        assertEquals(setOf("leto", "tebe"), homonymAlbumIds(funkyList, funkyOthers + "Žvaigždė", funkyItunes).hidden)
        // (c) In his iTunes catalogue: his — and its writing then is his (the other Cyrillic album stays too).
        assertEquals(setOf("tarp", "desimties"), homonymAlbumIds(funkyList, funkyOthers, funkyItunes + "Только тебе").hidden)
    }

    @Test fun row1039_anAlbumIsKeptWheneverTheEvidenceIsMissing() {
        // (d) No catalogue answer yet: only pending — held back for a while, never hidden for good.
        val waiting = homonymAlbumIds(funkyList, funkyOthers, catalogue = null)
        assertEquals(NamesakeVerdict(funkyNamesakes, pending = true), waiting)
        assertEquals(funkyNamesakes, ArtistHomonyms.hiddenIds(funkyList, waiting, holding = true))
        assertEquals(emptySet<String>(), ArtistHomonyms.hiddenIds(funkyList, waiting, holding = false))
        // A catalogue that proves nothing: too small, or not his.
        val kept = NamesakeVerdict(emptySet(), pending = false)
        assertEquals(kept, homonymAlbumIds(funkyList, funkyOthers, funkyItunes.take(4)))
        assertEquals(kept, homonymAlbumIds(funkyList, funkyOthers, listOf("A", "B", "C", "D", "E")))
        // (b) Never most of the list.
        assertEquals(kept, homonymAlbumIds(funkyList.filter { it.id in funkyNamesakes } + funkyList.take(4), funkyOthers, funkyItunes))
        // Without his page's other items (a «Ver todos» not opened from it) nothing is a suspect.
        val noPage = NamesakeEvidence(albums = funkyList.associateBy { it.id }, catalogue = funkyItunes)
        assertEquals(kept, noPage.verdict())
        assertEquals(NamesakeVerdict(funkyNamesakes, pending = false), noPage.with(emptyList(), funkyOthers, page = true).verdict())
    }

    @Test fun row1039_anAsianArtistsOwnAlbumsAreNeverHidden() {
        // IU (iTunes 409076743): the kr store lists all 55 of her releases in English (measured 2026-12-09); her page has Hangul singles.
        val iu = listOf(
            yt("palette", "Palette", 2017), yt("lilac", "LILAC", 2021), yt("modern", "Modern Times", 2013), yt("real", "Real", 2010),
            yt("last", "Last Fantasy", 2011), yt("growing", "Growing Up", 2009), yt("kkot3", "꽃갈피 셋", 2025), yt("jogak", "조각집", 2021),
        )
        val iuItunes = listOf("Palette", "LILAC", "Modern Times", "Real", "Last Fantasy", "Growing Up", "Flower Bookmark 3", "Pieces", "eight - Single")
        assertEquals(emptySet<String>(), homonymAlbumIds(iu, listOf("IU", "에잇", "홀씨", "Love wins all"), iuItunes).hidden)
        assertEquals(emptySet<String>(), homonymAlbumIds(iu, listOf("IU", "Love wins all", "밤편지"), iuItunes).hidden)
        // ONE OK ROCK (iTunes 252239625): iTunes romanizes his Japanese albums («Kanjou Effect»), his page has Japanese song titles.
        val oneOkRock = listOf(
            yt("ambitions", "Ambitions", 2017), yt("eye", "Eye of the Storm", 2019), yt("luxury", "Luxury Disease", 2022),
            yt("detox", "DETOX", 2025), yt("kanjou", "感情エフェクト", 2008), yt("zankyo", "残響リファレンス", 2011), yt("jinsei", "人生×僕=", 2013),
        )
        val oorItunes = listOf("Ambitions", "Eye of the Storm", "Luxury Disease", "DETOX", "Kanjou Effect", "Zankyo Reference", "Jinsei × Boku =")
        assertEquals(emptySet<String>(), homonymAlbumIds(oneOkRock, listOf("ONE OK ROCK", "完全感覚Dreamer", "The Beginning"), oorItunes).hidden)
        // A J-pop artist with one Japanese album and a Japanese-titled song on his page: kept; with nothing Japanese around it: not his.
        val jpop = listOf(yt("hello", "Hello", 2018), yt("story", "Story", 2019), yt("world", "World", 2020), yt("trip", "Trip", 2021), yt("tokyo", "東京", 2022))
        val jpopItunes = listOf("Hello", "Story", "World", "Trip", "Summer", "Winter")
        assertEquals(emptySet<String>(), homonymAlbumIds(jpop, listOf("Artist", "夜に駆ける", "Idol"), jpopItunes).hidden)
        assertEquals(setOf("tokyo"), homonymAlbumIds(jpop, listOf("Artist", "Idol"), jpopItunes).hidden)
    }

    @Test fun row1039_thePageShelvesAndVerTodosHideTheSameAndHoldOnlyWhileWaiting() {
        val sections = listOf(
            com.music.innertube.pages.ArtistSection("Álbumes", funkyList, null),
            com.music.innertube.pages.ArtistSection("Otros", listOf(funkyList.first { it.id == "tebe" }), null),
            shelf("Canciones", "Nada Sin Ti", "Wow"),
            shelf("Sencillos", "La Fiesta", "Por Qué Yo"),
            shelf("Aparece en", "Con Amor"),
        )
        // The page's own items are enough for rules (a) and (b); (c) is the catalogue the page shares with its «Ver todos».
        val read = NamesakeEvidence(catalogue = funkyItunes)
        val shown = ArtistHomonyms.withoutHidden(sections, read, holding = false, artistName = "Funky")
        assertEquals(listOf("Álbumes", "Canciones", "Sencillos", "Aparece en"), shown.map { it.title })
        assertEquals(funkyList.map { it.id } - funkyNamesakes, shown.first().items.map { it.id })
        // Waiting for the catalogue: held back only while the page holds, then shown.
        assertEquals(sections.first().items.size - 4, ArtistHomonyms.withoutHidden(sections, null, holding = true, artistName = "Funky").first().items.size)
        assertEquals(sections, ArtistHomonyms.withoutHidden(sections, null, holding = false, artistName = "Funky"))
        // What he appears on counts as his: a Cyrillic guest release keeps the Cyrillic albums.
        val featured = sections.dropLast(1) + shelf("Aparece en", "Лето (feat. Funky)")
        val featuredShown = ArtistHomonyms.withoutHidden(featured, read, holding = false, artistName = "Funky").first().items.map { it.id }
        assertEquals(funkyList.map { it.id } - setOf("tarp", "desimties"), featuredShown)
        // What was held and is not hidden comes back where the list had it.
        val base = listOf(yt("a", "A"), yt("b", "Ž"), yt("c", "C"), yt("d", "Ď"))
        assertEquals(listOf("a", "b", "c", "x", "d"), ArtistHomonyms.restore(listOf(yt("a", "A"), yt("c", "C"), yt("x", "X")), base, listOf(base[1], base[3])).map { it.id })
    }

    @Test fun row1039_theVerdictIsWorkedOutFromEverythingSeenNeverKeptFromLess() {
        // The page's shelf shows few albums: the two namesakes it shows are not a minority there — kept, but nothing is stored as final.
        val shelfOnly = funkyList.filter { it.id in setOf("locura", "rewind", "tarp", "leto") }
        val page = NamesakeEvidence(catalogue = funkyItunes).with(shelfOnly, funkyOthers, page = true)
        assertEquals(emptySet<String>(), page.verdict().hidden)
        // Its «Ver todos» adds the whole list: now a minority, so they go (a late removal, never a wrong permanent show).
        val all = page.with(funkyList, emptyList(), page = false)
        assertEquals(funkyNamesakes, all.verdict().hidden)
        // A Cyrillic title among his other items (his songs, videos, guest records) keeps the Cyrillic albums, never hides more.
        assertEquals(setOf("tarp", "desimties"), all.with(emptyList(), listOf("Лето"), page = false).verdict().hidden)
    }

    // ── Owner 2026-12-22 («a veces entro a un artista y hay contenido que nada que ver… YouTube Music mezcla»): his singles and EPs are
    // judged as his albums are. Measured on YouTube Music (2026-12-22): Funky's «Singles y EPs» also lists the Russian group's
    // «Сезон дождей» single and «Ты выглядишь на миллион» EP. ──

    @Test fun row1784_aNamesakesSinglesAndEpsGoAndNoLongerBringItsAlbumsBack() {
        val singles = listOf(yt("copa", "Mi Copa", 2026), yt("plan", "Cambio De Plan", 2025), yt("fiesta", "La Fiesta", 2020),
            yt("sezon", "Сезон дождей", 2013), yt("million", "Ты выглядишь на миллион", 2009))
        val sections = listOf(
            com.music.innertube.pages.ArtistSection("Álbumes", funkyList, null),
            com.music.innertube.pages.ArtistSection("Singles y EPs", singles, null),
            shelf("Canciones", "Nada Sin Ti", "Wow"),
        )
        val shown = ArtistHomonyms.withoutHidden(sections, NamesakeEvidence(catalogue = funkyItunes), holding = false, artistName = "Funky")
        assertEquals(funkyList.map { it.id } - funkyNamesakes, shown[0].items.map { it.id })
        assertEquals(listOf("copa", "plan", "fiesta"), shown[1].items.map { it.id })
        // His «Singles y EPs» «Ver todos» adds its releases as his releases: the Russian ones are suspects, never his proof.
        val evidence = NamesakeEvidence(catalogue = funkyItunes).with(funkyList, funkyOthers, page = true).with(singles, emptyList(), page = false)
        assertEquals(funkyNamesakes + setOf("sezon", "million"), evidence.verdict().hidden)
    }

    @Test fun row1784_anArtistWhoReallySingsInThatAlphabetKeepsEverything() {
        // A Russian artist: every release Cyrillic — no minority, nothing hidden, his singles included.
        val albums = listOf(yt("a1", "Группа крови", 1988), yt("a2", "Звезда по имени Солнце", 1989), yt("a3", "Чёрный альбом", 1990))
        val singles = listOf(yt("s1", "Кукушка", 1990), yt("s2", "Пачка сигарет", 1989))
        val catalogue = listOf("Группа крови", "Звезда по имени Солнце", "Чёрный альбом", "Кукушка - Single", "Ночь")
        val sections = listOf(
            com.music.innertube.pages.ArtistSection("Álbumes", albums, null),
            com.music.innertube.pages.ArtistSection("Singles y EPs", singles, null),
        )
        assertEquals(sections, ArtistHomonyms.withoutHidden(sections, NamesakeEvidence(catalogue = catalogue), holding = false, artistName = "Кино"))
        // Review fix: a J-pop band whose catalogue iTunes romanizes and whose page shows Latin titles only — its singles in Japanese stay
        // his other items, so his Japanese albums and singles stay.
        val jpAlbums = listOf(yt("j1", "感情エフェクト"), yt("j2", "残響リファレンス"), yt("j3", "人生×僕＝"), yt("e1", "Eye of the Storm"), yt("e2", "Luxury Disease"))
        val jpSingles = listOf(yt("js1", "完全感覚Dreamer"), yt("js2", "アンサイズニア")) + (1..10).map { yt("es$it", "Single $it") }
        val romanized = listOf("Kanjou Effect", "Zankyo Reference", "Jinsei x Boku =", "Eye of the Storm", "Luxury Disease", "Single 1")
        val band = listOf(
            com.music.innertube.pages.ArtistSection("Álbumes", jpAlbums, null),
            com.music.innertube.pages.ArtistSection("Singles y EPs", jpSingles, null),
        )
        assertEquals(band, ArtistHomonyms.withoutHidden(band, NamesakeEvidence(catalogue = romanized), holding = false, artistName = "ONE OK ROCK"))
        // A Spanish-singing artist's one real Russian single that his iTunes catalogue has: kept.
        val own = funkyList.filter { it.id !in funkyNamesakes } + yt("ru", "Сезон дождей", 2013)
        val verdict = NamesakeEvidence(catalogue = funkyItunes + "Сезон дождей").with(own, funkyOthers, page = true).verdict()
        assertEquals(emptySet<String>(), verdict.hidden)
    }

    @Test fun row1039_aLoneFailingAlbumOpensItsBetterEditionOnlyTheSameRelease() {
        val bundle = yt("bundle", "Lauren Daigle", 2023)
        val real = yt("real", "Lauren Daigle", 2023)
        val other = yt("luc", "Look Up Child", 2018)
        assertTrue(AlbumEditions.sameRelease(bundle, real))
        assertTrue("a year apart", AlbumEditions.sameRelease(bundle, yt("r", "Lauren Daigle", 2024)))
        assertFalse(AlbumEditions.sameRelease(bundle, yt("r", "Lauren Daigle", 2025)))
        assertFalse("no year to compare", AlbumEditions.sameRelease(bundle, yt("r", "Lauren Daigle")))
        assertFalse("no containment", AlbumEditions.sameRelease(yt("g", "Greatest Hits", 2010), yt("g2", "Greatest Hits, Vol. 2", 2010)))
        assertFalse("not its live edition", AlbumEditions.sameRelease(bundle, yt("r", "Lauren Daigle (Live)", 2023)))
        // The tile opens that edition (its ids); never removed — left as it is when that edition is already listed.
        val better = mapOf("bundle" to real)
        val realCover = real.copy(thumbnail = "https://example.test/real.jpg", year = 2023)
        val betterCover = mapOf("bundle" to realCover)
        val retargeted = AlbumEditions.withBetter(listOf(bundle.copy(thumbnail = "https://example.test/bundle.jpg"), other), betterCover)
        assertEquals(listOf("real", "luc"), retargeted.map { it.id })
        assertEquals("real", (retargeted.first() as com.music.innertube.models.AlbumItem).browseId)
        assertEquals("https://example.test/real.jpg", (retargeted.first() as com.music.innertube.models.AlbumItem).thumbnail)
        assertEquals(listOf("bundle", "luc", "real"), AlbumEditions.withBetter(listOf(bundle, other, real), better).map { it.id })
        val list = listOf(bundle, other)
        assertSame(list, AlbumEditions.withBetter(list, emptyMap()))
        val sections = listOf(com.music.innertube.pages.ArtistSection("Álbumes", list, null))
        assertEquals(listOf("real", "luc"), AlbumEditions.withBetterSections(sections, better).single().items.map { it.id })
    }

    @Test fun row1039_onlyABundleOfClipsMakesTheAlbumPageLookForAnotherEdition() {
        // Review 4: the TikTok bundle (Apple's durations) is clips; the real album, with its three interludes, is not.
        assertTrue(looksLikeClipBundle(listOf(30, 23, 43, 63, 64, 51, 26, 38)))
        assertFalse(looksLikeClipBundle(laurenDaigle2023))
        // Real albums of short songs are not bundles: a punk record, a grindcore record, a record of minute-long sketches.
        assertFalse("punk", looksLikeClipBundle(listOf(95, 120, 88, 140, 101, 76, 130, 99, 112, 84, 150, 70, 93, 105)))
        assertFalse("grindcore", looksLikeClipBundle(listOf(48, 62, 35, 90, 55, 120, 41, 66, 58, 102, 39, 140)))
        assertFalse("sketches", looksLikeClipBundle(listOf(70, 72, 68, 75, 80, 66, 71, 69)))
        // A short intro and outro around one long piece; one track; durations not known.
        assertFalse(looksLikeClipBundle(listOf(40, 1260, 45)))
        assertFalse(looksLikeClipBundle(listOf(30)))
        assertFalse(looksLikeClipBundle(listOf(0, 0, 0, 0)))
    }

    @Test fun row1039_theAlbumPageAsksAgainOnlyWithoutADefiniteAnswerAndNotInBursts() {
        val id = "row1039-look-" + System.nanoTime()
        assertTrue(AlbumEditions.startLook(id, 1_000))
        assertFalse("one look at a time", AlbumEditions.startLook(id, 1_001))
        // Cut off by leaving the page: free for the next open at once.
        AlbumEditions.endLook(id, answered = false, nowMs = 1_500, cutOff = true)
        assertTrue(AlbumEditions.startLook(id, 1_600))
        // No network, a hit not judged: asked again on a later open, after the backoff.
        AlbumEditions.endLook(id, answered = false, nowMs = 2_000)
        assertFalse(AlbumEditions.startLook(id, 2_000 + AlbumEditions.LOOK_BACKOFF_MS - 1))
        assertTrue(AlbumEditions.startLook(id, 2_000 + AlbumEditions.LOOK_BACKOFF_MS))
        // A definite answer (found or none): not asked again this session.
        AlbumEditions.endLook(id, answered = true, nowMs = 40_000)
        assertFalse(AlbumEditions.startLook(id, 10_000_000))
    }

    @Test fun row1039_aLookThatNeverGetsAnAnswerStopsAfterTwoRetries() {
        // Review 5: a hit that can never be judged does not search every 30 s all session.
        val id = "row1039-unanswered-" + System.nanoTime()
        var now = 0L
        repeat(1 + AlbumEditions.MAX_UNANSWERED_RETRIES) {
            now += AlbumEditions.LOOK_BACKOFF_MS
            assertTrue("look ${it + 1}", AlbumEditions.startLook(id, now))
            AlbumEditions.endLook(id, answered = false, nowMs = now)
        }
        assertFalse("none for the session", AlbumEditions.startLook(id, now + 100 * AlbumEditions.LOOK_BACKOFF_MS))
        // Leaving the page never counts as a miss.
        val left = "row1039-left-" + System.nanoTime()
        repeat(5) {
            assertTrue(AlbumEditions.startLook(left, 0))
            AlbumEditions.endLook(left, answered = false, nowMs = 0, cutOff = true)
        }
    }

    @Test fun row1039_theSecondLookOfOneLoadIsNotHeldByTheWait() {
        // Review 5: the phone's songs looked first and got no answer; YouTube's answer in the same load looks once more at once.
        val id = "row1039-retry-" + System.nanoTime()
        assertTrue(AlbumEditions.startLook(id, 1_000))
        AlbumEditions.endLook(id, answered = false, nowMs = 1_200)
        assertFalse(AlbumEditions.startLook(id, 1_300))
        assertTrue(AlbumEditions.startLook(id, 1_300, retry = true))
        assertFalse("never two at a time", AlbumEditions.startLook(id, 1_301, retry = true))
    }

    @Test fun row1039_thePlayersAlbumDoorOpensTheKnownBetterEdition() {
        val bundle = yt("row1039-door-bundle", "Lauren Daigle", 2023)
        val real = yt("row1039-door-real", "Lauren Daigle", 2023)
        assertEquals("nothing known", bundle.browseId, AlbumEditions.openId(bundle.browseId))
        AlbumEditions.record(bundle, real)
        assertEquals(real.browseId, AlbumEditions.openId(bundle.browseId))
        // Review 5: a version picked in «Otras versiones» is opened as itself by its own route (`asIs`), never for later taps.
        // Review 7: every album play sets `AL:` — the bundle played from the Library still opens the real album from the player.
        assertEquals(real.browseId, AlbumEditions.playerPath(bundle.browseId, "AL:row1039-door-bundle"))
        // Review 6: but the bundle the user opened as itself and played opens as itself from the player.
        // Review 8: the queue says so itself (its saved route), so a long-press «Reproducir» and a restart keep it.
        val asIsRoute = AlbumEditions.asIsSourceRoute(bundle.browseId)
        assertEquals("album/row1039-door-bundle?asIs=true", asIsRoute)
        assertEquals("row1039-door-bundle?asIs=true", AlbumEditions.playerPath(bundle.browseId, asIsRoute))
        assertEquals("a plain album queue", real.browseId, AlbumEditions.playerPath(bundle.browseId, "album/row1039-door-bundle"))
        assertEquals("another album's as-is queue", real.browseId,
            AlbumEditions.playerPath(bundle.browseId, AlbumEditions.asIsSourceRoute(real.browseId)))
        assertEquals(real.browseId, AlbumEditions.playerPath(bundle.browseId, "local_playlist/mine"))
        assertEquals(real.browseId, AlbumEditions.playerPath(bundle.browseId, null))
    }

    @Test fun row1039_aStoreOnlyInstrumentalReleaseIsKeptAndItsEditionsAreNot() {
        for (title in listOf(
            "UNO (Pistas Originales)", "Lenguaje de Amor (Instrumental)", "Álbum - Instrumental", "Álbum - Instrumental Version",
            "Álbum: Pistas", "Hymns [Karaoke]",
        )) {
            assertTrue(title, isInstrumentalEdition(title))
        }
        assertFalse("an instrumental pianist's own release", isInstrumentalEdition("Instrumental Worship, Vol. 3"))
        assertFalse(isInstrumentalEdition("Instrumental Worship - Vol. 3"))
        assertFalse(isInstrumentalEdition("UNO"))
    }

    // ── ronda 9: buildReleaseDates — ordering the discography like iTunes/Apple Music itself ──

    @Test fun releaseDateIsKeyedByReconKey() {
        val dates = buildReleaseDates(listOf("Lenguaje de Amor" to "2015-03-01T00:00:00Z"))
        assertEquals("2015-03-01T00:00:00Z", dates.getValue(reconKey("Lenguaje de Amor")))
    }

    @Test fun aLiveEditionIsDatedSeparatelyFromTheStudioAlbum() {
        val dates = buildReleaseDates(
            listOf(
                "Lenguaje de Amor" to "2015-03-01T00:00:00Z",
                "Lenguaje de Amor (En Vivo)" to "2019-06-01T00:00:00Z",
            ),
        )
        assertEquals("2015-03-01T00:00:00Z", dates.getValue(reconKey("Lenguaje de Amor")))
        assertEquals("2019-06-01T00:00:00Z", dates.getValue(reconKey("Lenguaje de Amor (En Vivo)")))
    }

    @Test fun theEarliestDateAcrossStoresWins() {
        // a delayed regional listing must never push a release LATER than its real release
        val dates = buildReleaseDates(
            listOf(
                "Look Up Child" to "2018-08-31T00:00:00Z",
                "Look Up Child" to "2018-09-14T00:00:00Z", // a store that only caught up later
            ),
        )
        assertEquals("2018-08-31T00:00:00Z", dates.getValue(reconKey("Look Up Child")))
    }

    @Test fun aTitleWithNoParseableDateIsAbsentNotZero() {
        val dates = buildReleaseDates(listOf("Sin Fecha" to null, "Sin Fecha" to ""))
        assertFalse(dates.containsKey(reconKey("Sin Fecha")))
    }

    // ── ronda 9: isEpOrSingle / the Albums-vs-Singles-EPs split — "que no los combine ni los duplique" ──

    @Test fun iTunesEpAndSingleSuffixesAreDetected() {
        for (title in listOf("Privé - EP", "Solo (Single)", "Nada Es Igual – Single", "Home — EP")) {
            assertTrue(title, isEpOrSingle(title))
        }
    }

    @Test fun aPlainAlbumTitleIsNotAnEpOrSingle() {
        for (title in listOf("Lenguaje de Amor", "Look Up Child (Deluxe)", "Regreso a Ti")) {
            assertFalse(title, isEpOrSingle(title))
        }
    }

    /**
     * The completion candidate filter, exactly as buildCompleteDiscography applies it (post
     * pre-publish audit: `!isSinglesSection || isEpOrSingle(it)`). Only the Singles/EP screen
     * restricts itself — Albums completes against the WHOLE iTunes catalog. A prior version of this
     * filter excluded EP/Single from Albums too ("que no los combine ni los duplique"), but that
     * reopened regression 866b4c8 (docs/REGRESSION_REGISTRY.md fila 16 / fila 292) for any artist
     * without a native Singles/EP shelf on their YouTube Music page: no screen with
     * isSinglesSection=true is ever reachable for such an artist, so a release excluded from Albums
     * had nowhere else to ever be completed.
     */
    private fun completionCandidates(itunesTitles: List<String>, isSinglesSection: Boolean): List<String> =
        itunesTitles.filter { !isSinglesSection || isEpOrSingle(it) }

    @Test fun theAlbumsSectionCompletesWithTheWholeCatalogEpsAndSinglesIncluded() {
        // An artist with no native Singles/EP shelf must still get their singles somewhere — Albums
        // is that "somewhere" (see class doc above / regression 866b4c8).
        val candidates = completionCandidates(
            listOf("Lenguaje de Amor", "Solo (Single)", "Regreso a Ti - EP"),
            isSinglesSection = false,
        )
        assertEquals(listOf("Lenguaje de Amor", "Solo (Single)", "Regreso a Ti - EP"), candidates)
    }

    @Test fun theSinglesEpSectionOnlyCompletesWithEpsAndSingles() {
        val candidates = completionCandidates(
            listOf("Lenguaje de Amor", "Solo (Single)", "Regreso a Ti - EP"),
            isSinglesSection = true,
        )
        assertEquals(listOf("Solo (Single)", "Regreso a Ti - EP"), candidates)
    }

    @Test fun everyReleaseIsAtLeastAlwaysACandidateForAlbums() {
        // Never-silence: whatever isn't caught by the Singles/EP screen (or that screen doesn't even
        // exist for this artist) is still coverable through Albums — nothing falls through both.
        val catalog = listOf("Lenguaje de Amor", "Solo (Single)", "Regreso a Ti - EP", "Look Up Child (Deluxe)")
        val albums = completionCandidates(catalog, isSinglesSection = false).toSet()
        assertEquals(catalog.toSet(), albums)
    }

    // ── Row 1286: Spotify's and Deezer's releases under the name iTunes would give them ──

    @Test fun aStoreReleaseIsNamedAsItunesNamesItsType() {
        assertEquals("Solo - Single", storeCompletionTitle("Solo", "SINGLE"))
        assertEquals("Regreso a Ti - EP", storeCompletionTitle("Regreso a Ti", "EP"))
        assertEquals("Lenguaje de Amor", storeCompletionTitle("Lenguaje de Amor", "ALBUM"))
        assertEquals("Lenguaje de Amor", storeCompletionTitle("Lenguaje de Amor", null))
        // Already marked: never twice.
        assertEquals("Solo (Single)", storeCompletionTitle("Solo (Single)", "SINGLE"))
        // The Singles / EP screen completes them, the Albums screen with that shelf leaves them to it (rows 16 and 292).
        assertTrue(isEpOrSingle(storeCompletionTitle("Solo", "SINGLE")))
        assertTrue(isEpOrSingle(storeCompletionTitle("Regreso a Ti", "EP")))
        assertFalse(isEpOrSingle(storeCompletionTitle("Lenguaje de Amor", "ALBUM")))
        // The same release as iTunes' own: one key, so it is never searched twice.
        assertEquals(reconKey("Solo - Single"), reconKey(storeCompletionTitle("Solo", "SINGLE")))
        assertEquals(reconKey("Regreso a Ti - EP"), reconKey(storeCompletionTitle("Regreso a Ti", "ALBUM")))
    }

    // ── Row 1288 (second review): the release built is of the title's own type ──

    @Test fun aMissingSingleIsBuiltFromTheSingleAndAnAlbumFromTheAlbum() {
        val single = iad1tya.echo.music.utils.ItunesAlbumHit("Solo - Single", 1, null, collectionId = "1")
        val album = iad1tya.echo.music.utils.ItunesAlbumHit("Solo", 11, null, collectionId = "2")
        val deluxe = iad1tya.echo.music.utils.ItunesAlbumHit("Solo (Deluxe)", 15, null, collectionId = "3")
        assertEquals(reconKey("Solo - Single"), reconKey("Solo"))
        // The Singles & EP list: the single, never the album (it would repeat his Albums, rows 16 and 292).
        assertSame(single, buildHitFor("Solo - Single", listOf(album, single), isSinglesSection = true))
        assertNull(buildHitFor("Solo - Single", listOf(album), isSinglesSection = true))
        // The Albums list: each its own type; the other one only when its own is not there.
        assertSame(single, buildHitFor("Solo - Single", listOf(album, single), isSinglesSection = false))
        assertSame(album, buildHitFor("Solo", listOf(single, album), isSinglesSection = false))
        assertSame(album, buildHitFor("Solo - Single", listOf(album), isSinglesSection = false))
        assertSame(single, buildHitFor("Solo", listOf(single), isSinglesSection = false))
        // Of one type, the fullest.
        val fuller = iad1tya.echo.music.utils.ItunesAlbumHit("Solo", 14, null, collectionId = "4")
        assertSame(fuller, buildHitFor("Solo", listOf(album, single, fuller), isSinglesSection = false))
        assertNull(buildHitFor("Otra", listOf(album, single, deluxe), isSinglesSection = false))
    }
}
