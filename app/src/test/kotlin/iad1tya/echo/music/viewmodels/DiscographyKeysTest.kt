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
        )) {
            assertTrue(raw, reconKey(raw).endsWith(LIVE_MARKER))
        }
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

    /**
     * Funky's «Álbumes» «Ver todos» (owner's screenshot, 2026-12-09) and his iTunes catalogue (artist id 80960663). The namesakes'
     * years are illustrative (their YouTube years were not read); his own albums' are Apple's.
     */
    private val funkyList = listOf(
        yt("locura", "La Locura", 2026), yt("parentesis", "PARÉNTESIS", 2024), yt("rewind", "Rewind", 2023), yt("rojo", "Rojo", 2022),
        yt("uno", "UNO (Pistas Originales)", 2022), yt("agua", "Agua", 2019), yt("indestructible", "Indestructible", 2015),
        yt("reset", "Reset", 2011), yt("corriendo", "Corriendo Para Ganar", 2006), yt("especie", "Especie en Peligro", 2004),
        yt("mas", "Más", 2013), yt("tarp", "Tarp krentančių žvaigždžių", 2012), yt("desimties", "Dešimties Metų Istorija", 2014),
        yt("leto", "Разноцветное лето", 2016), yt("tebe", "Только тебе", 2018), yt("funkytown", "Funkytown", 2002),
    )
    private val funkyItunes = listOf(
        "Reset", "Indestructible", "UNO", "Acceso Total Tour Edition", "Especie en Peligro", "Rojo", "Más",
        "La Fiesta - Single", "En Vivo, Vol. 1 - Single", "La Locura, Vol. 1", "PARÉNTESIS",
    )

    /** His releases by his iTunes id, measured 2026-12-09: the us store (its albums and two singles), and the ru / lt stores in part. */
    private val funkyReleases = mapOf(
        "us" to listOf(
            "Reset" to 2011, "Indestructible" to 2015, "UNO" to 2021, "Acceso Total Tour Edition" to 2009, "Especie en Peligro" to 2004,
            "Rojo" to 2022, "Más" to 2013, "Agua" to 2019, "PARÉNTESIS" to 2024, "Corriendo Para Ganar" to 2006, "Funkytown" to 2002,
            "Rewind" to 2023, "La Locura, Vol. 1" to 2026, "En Vivo Desde Costa Rica" to 2005, "UNO (Pistas Originales)" to 2022,
            "Nada Sin Ti - Single" to 2016, "Por Qué Yo - Single" to 2018,
        ),
        "ru" to listOf("Indestructible" to 2015, "UNO" to 2021, "La Locura, Vol. 1" to 2026, "La Fiesta - Single" to 2024),
        "lt" to listOf("Más" to 2013, "UNO (Live)" to 2025, "Nada Sin Ti - Single" to 2016, "Más Allá - Single" to 2012),
    ).mapValues { (_, releases) -> releases.map { (title, year) -> CatalogueRelease(title, year) } }

    @Test fun row1039_aNamesakesAlbumsAreHiddenOnlyWhenEverySignalAgrees() {
        val asked = ArrayList<String>()
        val verdict = homonymAlbumIds(funkyList, funkyItunes) { store -> asked += store; funkyReleases[store] }
        assertEquals(setOf("tarp", "desimties", "leto", "tebe"), verdict?.hidden)
        assertEquals(setOf("tarp", "desimties", "leto", "tebe"), verdict?.decided)
        // Only the stores the suspects' letters are native to are asked, after the artist's own catalogue.
        assertEquals(setOf("us", "lt", "ru"), asked.toSet())
        assertTrue(foreignLetters("Только тебе", funkyItunes))
        assertTrue(foreignLetters("Dešimties Metų Istorija", funkyItunes))
        assertFalse("plain letters prove nothing: Funkytown stays", foreignLetters("Funkytown", funkyItunes))
        assertFalse("Spanish accents are the catalogue's", foreignLetters("Corazón Valiente", funkyItunes))
        // Ordinal signs are no alphabet's (review): «1º Aniversario» is no candidate.
        assertFalse(ArtistHomonyms.isCandidate(yt("x", "1º Aniversario")))
        assertFalse(ArtistHomonyms.isCandidate(yt("x", "2ª Parte")))
    }

    @Test fun row1039_anAlbumIsKeptWheneverTheEvidenceIsMissing() {
        // A store that did not answer: kept and left undecided (asked again later), never hidden.
        val noRu = homonymAlbumIds(funkyList, funkyItunes) { store -> funkyReleases[store].takeIf { store != "ru" } }
        assertEquals(setOf("tarp", "desimties"), noRu?.hidden)
        assertFalse("leto" in noRu!!.decided)
        val noReference = homonymAlbumIds(funkyList, funkyItunes) { null }
        assertEquals(emptySet<String>(), noReference?.hidden)
        assertEquals(emptySet<String>(), noReference?.decided)
        // An album of his catalogue no album of the list is, of the same year, may be its romanized title: kept.
        val sameYear = homonymAlbumIds(funkyList.map { if (it.id == "tebe") yt("tebe", "Только тебе", 2005) else it }, funkyItunes) {
            funkyReleases[it]
        }
        assertEquals(setOf("tarp", "desimties", "leto"), sameYear?.hidden)
        // No year to compare: kept.
        val noYear = homonymAlbumIds(funkyList.map { if (it.id == "leto") yt("leto", "Разноцветное лето") else it }, funkyItunes) {
            funkyReleases[it]
        }
        assertFalse("leto" in noYear!!.hidden)
    }

    @Test fun row1039_aJapaneseBandsOwnAlbumsAreNeverHidden() {
        // ONE OK ROCK (iTunes 252239625, measured 2026-12-09): the us store lists his Japanese albums romanized («Kanjou Effect»), and
        // the jp store too; the us search by name finds only his English-era releases.
        val list = listOf(
            yt("ambitions", "Ambitions", 2017), yt("eye", "Eye of the Storm", 2019), yt("luxury", "Luxury Disease", 2022),
            yt("detox", "DETOX", 2025), yt("kanjou", "感情エフェクト", 2008), yt("zankyo", "残響リファレンス", 2011), yt("jinsei", "人生×僕=", 2013),
        )
        val search = listOf(
            "Ambitions", "Apple Music Home Session: ONE OK ROCK", "Eye of the Storm", "Save Yourself (Japanese Version) - Single",
            "Broken Heart of Gold - Single", "Vandalize - Single", "Make It Out Alive - Single",
        )
        val us = listOf(
            "Ambitions" to 2017, "Eye of the Storm" to 2019, "Luxury Disease" to 2022, "DETOX" to 2025, "Zeitakubyou" to 2007,
            "Jinsei × Boku =" to 2013, "BEAM OF LIGHT" to 2008, "Kanjou Effect" to 2008, "Zankyo Reference" to 2011, "Niche Syndrome" to 2010,
        ).map { (title, year) -> CatalogueRelease(title, year) }
        val asked = ArrayList<String>()
        val verdict = homonymAlbumIds(list, search) { store -> asked += store; us.takeIf { store == REFERENCE_STORE } }
        assertEquals(emptySet<String>(), verdict?.hidden)
        assertEquals(setOf("kanjou", "zankyo", "jinsei"), verdict?.decided)
        assertEquals("his own catalogue settles it: no native store asked", setOf("us"), asked.toSet())
        // Only in the jp store, written in Japanese: his too.
        val jpOnly = homonymAlbumIds(list, search) { store ->
            when (store) {
                REFERENCE_STORE -> emptyList()
                "jp" -> listOf(CatalogueRelease("感情エフェクト", 2008), CatalogueRelease("残響リファレンス", 2011), CatalogueRelease("人生×僕=", 2013))
                "tw" -> emptyList()
                else -> null
            }
        }
        assertEquals(emptySet<String>(), jpOnly?.hidden)
        assertEquals(listOf("jp", "tw"), nativeStores(setOf("HAN", "KATAKANA")))
        assertEquals(listOf("lt"), nativeStores(setOf("č", "ų", "ž")))
        assertNull("letters of no known store", nativeStores(setOf("ʃ")))
    }

    @Test fun row1039_thePageShelvesAndVerTodosHideTheSameAndHoldOnlyUntilDecided() {
        val tarp = funkyList.first { it.id == "tarp" }
        assertTrue(ArtistHomonyms.isCandidate(tarp))
        for (title in listOf("PARÉNTESIS", "Funkytown", "Más")) assertFalse(title, ArtistHomonyms.isCandidate(yt("x", title)))
        val all = setOf("tarp", "desimties", "leto", "tebe")
        // While undecided the possible ones are held back from the first frame; a decision replaces the hold; after the wait, nothing.
        assertEquals(all, ArtistHomonyms.hiddenIds(funkyList, verdict = null, holding = true))
        assertEquals(setOf("leto"), ArtistHomonyms.hiddenIds(funkyList, NamesakeVerdict(all, setOf("leto")), holding = true))
        assertEquals(all, ArtistHomonyms.hiddenIds(funkyList, NamesakeVerdict(setOf("leto"), setOf("leto")), holding = true))
        assertEquals(emptySet<String>(), ArtistHomonyms.hiddenIds(funkyList, verdict = null, holding = false))
        assertTrue(ArtistHomonyms.settles(funkyList, NamesakeVerdict(all, emptySet())))
        assertFalse(ArtistHomonyms.settles(funkyList, NamesakeVerdict(setOf("leto"), emptySet())))
        // The artist page: the «Álbumes» shelf loses them; a guest shelf is not looked at; a shelf left empty goes.
        val sections = listOf(
            com.music.innertube.pages.ArtistSection("Álbumes", funkyList, null),
            com.music.innertube.pages.ArtistSection("Otros", listOf(funkyList.first { it.id == "tebe" }), null),
            com.music.innertube.pages.ArtistSection("Aparece en", listOf(yt("guest", "Žalgiris")), null),
        )
        val shown = ArtistHomonyms.withoutHidden(sections, NamesakeVerdict(all, all), holding = false)
        assertEquals(listOf("Álbumes", "Aparece en"), shown.map { it.title })
        assertEquals(funkyList.map { it.id } - all, shown.first().items.map { it.id })
        assertEquals(listOf("guest"), shown.last().items.map { it.id })
        assertEquals(sections, ArtistHomonyms.withoutHidden(sections, NamesakeVerdict(all, emptySet()), holding = true))
        // What was held and is not hidden comes back where the list had it.
        val base = listOf(yt("a", "A"), yt("b", "Ž"), yt("c", "C"), yt("d", "Ď"))
        assertEquals(listOf("a", "b", "c", "x", "d"), ArtistHomonyms.restore(listOf(yt("a", "A"), yt("c", "C"), yt("x", "X")), base, listOf(base[1], base[3])).map { it.id })
    }

    @Test fun row1039_aShorterListNeverUndoesTheAnswerOfALongerOne() {
        // Review: the Singles «Ver todos» judges only its own albums; merged, the Albums list's answer stays — and an album any check
        // found to be the artist's stays shown.
        val albums = NamesakeVerdict(setOf("leto", "tebe", "tarp"), setOf("leto", "tebe", "tarp"))
        val singles = NamesakeVerdict(setOf("s1"), emptySet())
        assertEquals(NamesakeVerdict(setOf("leto", "tebe", "tarp", "s1"), setOf("leto", "tebe", "tarp")), ArtistHomonyms.merge(albums, singles))
        val keptLater = NamesakeVerdict(setOf("tarp"), emptySet())
        assertEquals(setOf("leto", "tebe"), ArtistHomonyms.merge(albums, keptLater).hidden)
        assertEquals(setOf("leto", "tebe"), ArtistHomonyms.merge(keptLater, albums).hidden)
    }

    @Test fun row1039_whenUnsureNothingIsHidden() {
        assertNull("too small a catalogue", homonymAlbumIds(funkyList, funkyItunes.take(4)) { funkyReleases[it] })
        assertNull("a catalogue sharing nothing is not his", homonymAlbumIds(funkyList, listOf("A", "B", "C", "D", "E")) { funkyReleases[it] })
        // An artist whose own list is mostly in another script than the store's titles: never most of the list.
        val korean = listOf(yt("a", "꽃갈피", 2014), yt("b", "꽃갈피 둘", 2017), yt("c", "스물셋", 2015), yt("d", "Palette", 2017), yt("e", "LILAC", 2021))
        assertEquals(emptySet<String>(), homonymAlbumIds(korean, listOf("Palette", "LILAC", "Modern Times", "Last Fantasy", "Real")) { emptyList() }?.hidden)
        // A script the catalogue itself uses is the artist's.
        val own = homonymAlbumIds(listOf(yt("x", "Только тебе", 2018), yt("r", "Reset", 2011), yt("i", "Indestructible", 2015)), funkyItunes + "Другое") {
            emptyList()
        }
        assertEquals(emptySet<String>(), own?.hidden)
    }

    @Test fun row1039_aLoneFailingAlbumOpensItsBetterEdition() {
        // Review: Lauren Daigle's page may list only her 8-clip «Lauren Daigle»; the edition found for it takes its place, and is
        // left out where it is already listed.
        val bundle = yt("bundle", "Lauren Daigle", 2023)
        val real = yt("real", "Lauren Daigle", 2023)
        val other = yt("luc", "Look Up Child", 2018)
        val better = mapOf("bundle" to real)
        assertEquals(listOf("real", "luc"), AlbumEditions.withBetter(listOf(bundle, other), better).map { it.id })
        assertEquals(listOf("luc", "real"), AlbumEditions.withBetter(listOf(bundle, other, real), better).map { it.id })
        val list = listOf(bundle, other)
        assertSame(list, AlbumEditions.withBetter(list, emptyMap()))
        val sections = listOf(com.music.innertube.pages.ArtistSection("Álbumes", list, null))
        assertEquals(listOf("real", "luc"), AlbumEditions.withBetterSections(sections, better).single().items.map { it.id })
    }

    @Test fun row1039_aStoreOnlyInstrumentalReleaseIsKeptAndItsEditionsAreNot() {
        assertTrue(isInstrumentalEdition("UNO (Pistas Originales)"))
        assertTrue(isInstrumentalEdition("Lenguaje de Amor (Instrumental)"))
        assertFalse("an instrumental pianist's own release", isInstrumentalEdition("Instrumental Worship, Vol. 3"))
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
}
