package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.db.entities.UpcomingReleaseEntity
import kotlinx.coroutines.runBlocking
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Owner 2026-12-03 («Novedades con Apple»). The fixtures are REAL iTunes answers fetched on 2026-12-03, trimmed: the artist search
 * «2 Chainz» (mx) and ONE `lookup` of seven artists' newest albums (mx, `entity=album&limit=25&sort=recent`, the releases since
 * 2026-09-20, the artist rows and three guest albums), where Slayyyter's and 2 Chainz's albums of 2026-12-04 and Post Malone's of
 * 2026-12-11 are pre-releases.
 */
class AppleReleasesTest {

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/apple_music/$name")) { "missing fixture $name" }.readText()

    private val today = LocalDate.of(2026, 12, 3)
    private val windowStart = today.minusDays(ReleaseRadarRetention.MAX_AGE_DAYS)

    @Test
    fun `the artist id is the hit with exactly that name, not a look-alike`() {
        val body = fixture("itunes_search_artist_2chainz_mx.json")
        assertEquals("435300447", AppleReleases.pickArtistId(body, "2 Chainz"))
        assertEquals("1442194514", AppleReleases.pickArtistId(body, "2Chainz"))
        assertNull(AppleReleases.pickArtistId(body, "Chainz"))
        assertTrue(AppleReleases.isItunesAnswer(body))
        assertTrue("an empty search is an answer", AppleReleases.isItunesAnswer("""{"resultCount":0,"results":[]}"""))
        assertFalse(AppleReleases.isItunesAnswer("<html>403</html>"))
    }

    @Test
    fun `the lookup gives dated albums with the YouTube title and a large cover`() {
        val releases = AppleReleases.parseLookup(fixture("itunes_lookup_recent_albums_mx.json"))
        assertNotNull(releases)
        val single = releases!!.single { it.appleId == "6835905699" }
        assertEquals("A Week in Paris - A COLORS SHOW", single.title)
        assertEquals("A Week in Paris - A COLORS SHOW - Single", single.rawTitle)
        assertEquals(LocalDate.of(2026, 11, 25), single.date)
        assertEquals("435300447", single.artistId)
        assertTrue(single.artworkUrl!!.endsWith("/600x600bb.jpg"))
        assertNull(AppleReleases.parseLookup("<html>busy</html>"))
    }

    @Test
    fun `released and announced releases are split, the artists' own only`() {
        val releases = AppleReleases.parseLookup(fixture("itunes_lookup_recent_albums_mx.json"))!!
        val ids = setOf("159260351", "1126808565", "1424342162", "435300447", "6557918", "966309175", "331066376")
        val split = AppleReleases.split(releases, ids, today, windowStart)
        assertEquals(
            listOf("WOR\$T GIRL IN AMERICA / wor\$t man in america", "Playaz Only Live Once", "Stoney (10 Year Anniversary)"),
            split.upcoming.map { it.title },
        )
        assertTrue(split.upcoming.all { it.date.isAfter(today) })
        assertTrue("released inside the window", split.released.all { !it.date.isBefore(windowStart) && !it.date.isAfter(today) })
        assertTrue(split.released.any { it.title == "Es Navidad" })
        assertFalse("a 2012 album re-added to the store is not news", split.released.any { it.title == "Red" })
        // Guest albums (another artist's id) never count, whatever the window.
        val wide = AppleReleases.split(releases, ids, today, LocalDate.of(2000, 1, 1))
        assertFalse(wide.released.any { it.artist.startsWith("PARTYNEXTDOOR") || it.artist.startsWith("Kelmitt") })
    }

    private fun row(id: String, artist: String, title: String, day: LocalDate, presaved: Boolean = false) =
        UpcomingReleaseEntity(id, "", artist, title, AppleReleases.epochOf(day), presaved = presaved)

    @Test
    fun `an Apple card keeps the user's presave and gives way to another source's card of the same release`() {
        val release = AppleReleases.parseLookup(fixture("itunes_lookup_recent_albums_mx.json"))!!.single { it.appleId == "6826405056" }
        val previous = row("apple:6826405056", "2 Chainz", "Playaz Only Live Once", release.date, presaved = true)
        val card = AppleReleases.upcomingRow(release, "UCx", previous)
        assertEquals("apple:6826405056", card.id)
        assertTrue(card.presaved)
        assertEquals(release.date, AppleReleases.dayOf(card))
        assertNull(card.youtubeBrowseId)

        val spotify = row("4abc", "2 Chainz", "Playaz Only Live Once", release.date)
        val other = row("apple:1", "Post Malone", "Stoney (10 Year Anniversary)", LocalDate.of(2026, 12, 11))
        assertEquals(listOf(spotify, other), AppleReleases.visibleUpcoming(listOf(card, spotify, other), today))
    }

    @Test
    fun `a «No disponible aún» card stays while the radar still searches YouTube Music for it`() {
        val fresh = row("apple:2", "Marcos Witt", "Es Navidad", today.minusDays(ReleaseRadarRetention.LOOKUP_RETRY_DAYS))
        val stale = row("apple:3", "Marcos Witt", "Otro", today.minusDays(ReleaseRadarRetention.LOOKUP_RETRY_DAYS + 1))
        assertEquals(listOf(fresh), AppleReleases.visibleUpcoming(listOf(fresh, stale), today))
    }

    @Test
    fun `a release already out leaves «Próximamente»`() {
        // Owner 2026-12-12: «los estrenos si ya estrenaron no los mantengas allí para siempre en las novedades».
        val spotifyPast = row("5", "X", "Y", today.minusDays(30))
        val spotifyToday = row("6", "X", "Hoy", today, presaved = true)
        val spotifyTomorrow = row("7", "X", "Mañana", today.plusDays(1), presaved = true)
        val appleOut = row("apple:4", "Marcos Witt", "Es Navidad", today)
        val appleAhead = row("apple:5", "Marcos Witt", "Navidad 2", today.plusDays(3))
        val released = mapOf(ReleaseRadarMatching.dedupeKey("Marcos Witt", "Es Navidad") to today)
        assertEquals(
            listOf(spotifyTomorrow, appleAhead),
            AppleReleases.visibleUpcoming(listOf(spotifyPast, spotifyToday, spotifyTomorrow, appleOut, appleAhead), today, released),
        )
        assertEquals(listOf(appleOut), AppleReleases.visibleUpcoming(listOf(appleOut), today))
    }

    @Test
    fun `an earlier single with the album's name, or a title with no Latin letters, does not take an announced card`() {
        // Review of row 1087: the key folds case and anything outside [a-z0-9], and has no type.
        val album = row("8", "Bad Bunny", "Debí Tirar", today.plusDays(30))
        val single = mapOf(ReleaseRadarMatching.dedupeKey("Bad Bunny", "Debí Tirar") to today.minusDays(10))
        assertEquals(listOf(album), AppleReleases.visibleUpcoming(listOf(album), today, single))
        val hangul = row("9", "BTS", "봄날", today.plusDays(5))
        val otherHangul = mapOf(ReleaseRadarMatching.dedupeKey("BTS", "다이너마이트") to today.plusDays(5))
        assertEquals(listOf(hangul), AppleReleases.visibleUpcoming(listOf(hangul), today, otherHangul))
        val sameDay = mapOf(ReleaseRadarMatching.dedupeKey("Bad Bunny", "Debí Tirar") to today.plusDays(29))
        assertEquals("a store a day ahead of the card still counts", emptyList<UpcomingReleaseEntity>(),
            AppleReleases.visibleUpcoming(listOf(album), today, sameDay))
    }

    /** A fake iTunes API: the n-th request gets the n-th answer (the last one repeats); every request is counted. */
    private class FakeItunes(private val answers: List<Pair<Int, String?>?>) {
        val countries = ArrayList<String?>()

        suspend fun get(url: String, params: Map<String, String>): Pair<Int, String?>? {
            countries += params["country"]
            return answers[minOf(countries.size, answers.size) - 1]
        }
    }

    @Test
    fun `a rate-limit answer stops the Apple step for the rest of the pass`() = runBlocking<Unit> {
        for (status in listOf(403, 429)) {
            val fake = FakeItunes(listOf(status to null))
            val session = AppleReleases.ItunesSession("mx", fake::get)
            val ids = AppleReleases.resolveArtistIds((1..25).map { "Artist $it" }, emptyMap(), session)
            assertTrue(session.limited)
            assertEquals("one request: no retry in us, no other search", listOf<String?>("mx"), fake.countries)
            assertTrue("a refused search is not remembered", ids.isEmpty())
            val (releases, answered) = AppleReleases.fetchRecent(listOf("1", "2", "3"), session)
            assertTrue(releases.isEmpty() && answered.isEmpty())
            assertEquals("no lookup once limited", 1, fake.countries.size)
        }
    }

    @Test
    fun `a rate limit does not cut off the same artists every pass, and a pull right after it asks nothing`() = runBlocking<Unit> {
        // 25 artists, 10 a lookup; Apple answers the first lookup of each pass and refuses the next one.
        val ids = (1..25).map { it.toString() }
        val keep = ids.toSet()
        var stored = emptySet<String>()
        val answeredPerPass = (1..3).map { pass ->
            val order = AppleReleases.oldestAnsweredFirst(ids, AppleReleases.readAnsweredAt(stored))
            val session = AppleReleases.ItunesSession("mx", FakeItunes(listOf(200 to "{\"results\":[]}", 403 to null))::get)
            val (_, answered) = AppleReleases.fetchRecent(order, session)
            assertTrue(session.limited)
            stored = AppleReleases.writeAnsweredAt(AppleReleases.readAnsweredAt(stored), answered, nowMs = pass * 1_000L, keep = keep)
            answered
        }
        assertEquals((1..10).map { it.toString() }.toSet(), answeredPerPass[0])
        assertEquals("the ones the limit left unasked go first", (11..20).map { it.toString() }.toSet(), answeredPerPass[1])
        assertEquals("never asked, then the oldest answer", ((21..25) + (1..5)).map { it.toString() }.toSet(), answeredPerPass[2])
        // An artist no longer remembered is not kept; an unreadable entry is dropped.
        assertEquals(setOf("1\t5"), AppleReleases.writeAnsweredAt(emptyMap(), setOf("1", "gone"), 5L, setOf("1")))
        assertEquals(mapOf("7" to 9L), AppleReleases.readAnsweredAt(setOf("7\t9", "broken", "\t3", "8\tx")))

        // The cooldown after a limit: a minute, never forever (a clock moved back does not hold it).
        val now = 10_000_000L
        assertFalse("never limited", AppleReleases.coolingDown(0L, now))
        assertTrue(AppleReleases.coolingDown(now - 1_000L, now))
        assertFalse(AppleReleases.coolingDown(now - AppleReleases.RATE_LIMIT_COOLDOWN_MS, now))
        assertFalse(AppleReleases.coolingDown(now + 5_000L, now))

        // Wiring: the cooldown before any request, the order, the stamps.
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val worker = File(root, "app/src/main/kotlin/com/music/echo/releaseradar/ReleaseRadarWorker.kt").readText()
        val gather = worker.substringAfter("private suspend fun gatherApple(").substringBefore("/** Pages the user's followed Spotify artists")
        val cooldown = gather.indexOf("if (AppleReleases.coolingDown(prefs.getLong(APPLE_LIMITED_AT_KEY, 0L), System.currentTimeMillis())) return onlyUnfollowed")
        assertTrue(cooldown in 0 until gather.indexOf("AppleReleases.ItunesSession(store)"))
        assertTrue(gather.contains("AppleReleases.fetchRecent(AppleReleases.oldestAnsweredFirst(byAppleId.keys.toList(), answeredAt), session)"))
        assertEquals("after the id searches and after the lookups", 2, Regex("""\n\s+noteLimit\(\)\n""").findAll(gather).count())
        assertTrue(gather.contains("AppleReleases.writeAnsweredAt(answeredAt, answered, System.currentTimeMillis(), keep)"))
    }

    @Test
    fun `a store that does not answer is asked again in us, and the pass goes on`() = runBlocking<Unit> {
        val fake = FakeItunes(listOf(500 to null, 200 to fixture("itunes_search_artist_2chainz_mx.json")))
        val session = AppleReleases.ItunesSession("mx", fake::get)
        val ids = AppleReleases.resolveArtistIds(listOf("2 Chainz"), emptyMap(), session)
        assertFalse(session.limited)
        assertEquals(listOf<String?>("mx", "us"), fake.countries)
        assertEquals("435300447", ids[AppleReleases.nameKey("2 Chainz")])
    }

    @Test
    fun `the artist id the album search already gave saves its search`() = runBlocking<Unit> {
        val albums = listOf("2 Chainz" to "435300447", "2 Chainz & Lil Wayne" to "999", "2 Chainz" to "435300447", "2 chainz" to null)
        assertEquals("435300447", AppleReleases.artistIdFromAlbums("2 Chainz", albums))
        assertNull("only albums credited to exactly that name", AppleReleases.artistIdFromAlbums("Kali", listOf("Kali Uchis" to "1")))
        assertNull("a tie decides nothing", AppleReleases.artistIdFromAlbums("X", listOf("X" to "1", "X" to "2")))
        assertNull(AppleReleases.artistIdFromAlbums("X", emptyList()))

        val fake = FakeItunes(listOf(200 to fixture("itunes_search_artist_2chainz_mx.json")))
        val known = mapOf(AppleReleases.nameKey("2 Chainz") to "435300447")
        val ids = AppleReleases.resolveArtistIds(listOf("2 Chainz"), known, AppleReleases.ItunesSession("mx", fake::get))
        assertEquals(known, ids)
        assertTrue("a known id is not searched", fake.countries.isEmpty())
    }

    @Test
    fun `the cards of an artist no longer subscribed go, also when he follows nobody`() {
        val day = today.plusDays(3)
        val kept = row("apple:1", "Followed", "A", day).copy(artistId = "UCa")
        val gone = row("apple:2", "Unfollowed", "B", day).copy(artistId = "UCb")
        val spotify = row("4abc", "Spotify artist", "C", day).copy(artistId = "sp1")
        val rows = listOf(kept, gone, spotify)
        assertEquals(listOf("apple:2"), AppleReleases.unfollowedCards(rows, setOf("UCa")))
        assertEquals("another source's cards are not this source's to prune", listOf("apple:1", "apple:2"), AppleReleases.unfollowedCards(rows, emptySet()))

        // Wiring: computed before the «nobody followed» / «Apple did not answer» returns, and dropped on the full pass too.
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val worker = File(root, "app/src/main/kotlin/com/music/echo/releaseradar/ReleaseRadarWorker.kt").readText()
        val gather = worker.substringAfter("private suspend fun gatherApple(").substringBefore("/** Pages the user's followed Spotify artists")
        val unfollowed = gather.indexOf("AppleReleases.unfollowedCards(database.upcomingReleases().first(), followed.mapTo(HashSet()) { it.id })")
        assertTrue(unfollowed in 0 until gather.indexOf("if (artists.isEmpty()) return onlyUnfollowed"))
        assertTrue(gather.contains("if (byAppleId.isEmpty()) return onlyUnfollowed") && gather.contains("if (answered.isEmpty()) return onlyUnfollowed"))
        assertFalse(gather.contains("return AppleGather.NONE"))
        assertTrue(gather.contains("dropUpcomingIds = (drop + unfollowed).distinct()"))
    }

    @Test
    fun `the Apple step runs after the pass is written, in its own transaction`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val worker = File(root, "app/src/main/kotlin/com/music/echo/releaseradar/ReleaseRadarWorker.kt").readText()
        val pass = worker.substringAfter("private suspend fun runLocked()").substringBefore("// ── Spotify path")
        val mainTx = pass.indexOf("database.withTransaction {")
        val lastRun = pass.indexOf("prefs.edit().putLong(LAST_RUN_KEY, System.currentTimeMillis()).apply()")
        val gather = pass.indexOf("gatherApple(database, today, windowStart, known, items, lookupsAtStart, itunesAppleIds)")
        val appleTx = pass.indexOf("database.withTransaction {", mainTx + 1)
        assertTrue(mainTx in 0 until lastRun && lastRun < gather && gather < appleTx)
        assertFalse("the Spotify/iTunes transaction holds nothing of Apple's", pass.substring(mainTx, lastRun).contains("apple"))
        val appleWrite = pass.substring(appleTx)
        assertTrue(appleWrite.contains("insertNewReleasesIgnore(apple.rows)") && appleWrite.contains("deleteUpcomingByIds(apple.dropUpcomingIds)"))
    }

    @Test
    fun `«No disponible aún» is said only on an Apple card whose day came`() {
        assertTrue(AppleReleases.showsNotAvailableYet(row("apple:1", "A", "Out today", today), today))
        assertTrue(AppleReleases.showsNotAvailableYet(row("apple:2", "A", "Out last week", today.minusDays(5)), today))
        assertFalse("announced, not out", AppleReleases.showsNotAvailableYet(row("apple:3", "A", "Tomorrow", today.plusDays(1)), today))
        assertFalse("a stale card of another source keeps its date", AppleReleases.showsNotAvailableYet(row("4abc", "A", "Spotify", today.minusDays(2)), today))

        // Wiring: the label of the phone and TV cards asks it, and another source's past card says its date.
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val screen = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraNovedadesScreen.kt").readText()
        val label = screen.substringAfter("internal fun upcomingStatusLabel(").substringBefore("\n}")
        assertTrue(label.contains("if (AppleReleases.showsNotAvailableYet(item, LocalDate.now())) return stringResource(R.string.novedades_not_available_yet)"))
        assertTrue(label.contains("if (!day.isAfter(LocalDate.now())) return short"))
        assertEquals(1, Regex("novedades_not_available_yet").findAll(label).count())
    }
}

