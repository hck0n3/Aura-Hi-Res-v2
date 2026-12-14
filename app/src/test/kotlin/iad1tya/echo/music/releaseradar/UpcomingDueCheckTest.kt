package iad1tya.echo.music.releaseradar

import com.music.innertube.models.AlbumItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.db.entities.UpcomingReleaseEntity
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1215 (owner 2026-12-14): «en Próximamente me aparece que no ha estrenado, y cuando me voy al artista ya estrenó, y allí me sigue
 * saliendo sin estrenar». A «No disponible aún» card is looked for on its artist's own YouTube Music page when Novedades opens, matched
 * by its title AND proven by the same songs as Apple's release; found, it is a radar row and leaves «Próximamente». The titles are real
 * Apple Music titles of 2026-12 (iTunes `lookup`, us, fetched 2026-12-14): Apple keeps «(feat. X)» in a single's name.
 * Review of row 1215 (fresh eyes): an edition, a subtitle or a part is another record; the eve counts; a racing «Ir al artista» wins.
 */
class UpcomingDueCheckTest {

    private val today = LocalDate.of(2026, 12, 12)
    private val now = 1_000_000_000_000L

    private fun card(
        id: String,
        title: String,
        day: LocalDate,
        artistId: String = "UCbBaYg2UToDaoOwo-R6xi4g",
        presaved: Boolean = false,
    ) = UpcomingReleaseEntity(id, artistId, "Anuel AA", title, AppleReleases.epochOf(day), presaved = presaved)

    private fun album(id: String, title: String, year: Int? = 2026) =
        AlbumItem(browseId = id, playlistId = "OLAK$id", title = title, artists = null, year = year, thumbnail = "t")

    private fun radarRow(playId: String, day: LocalDate) = ReleaseRadarItem(
        id = "k$playId", artistId = "", title = "x", artist = "y", type = "Single",
        releaseDate = day.atStartOfDay(), source = "spotify", playId = playId,
    )

    @Test
    fun `an Apple card whose day came, or comes tomorrow, is looked for, newest first, once per interval unless asked`() {
        val out = card("apple:1", "Instagram (feat. Blessd & Wisin)", today)
        val older = card("apple:2", "Neblina (feat. Ovy On the Drums)", today.minusDays(3))
        val eve = card("apple:3", "Mañana", today.plusDays(1))
        val later = card("apple:6", "Pasado mañana", today.plusDays(2))
        val tooOld = card("apple:4", "Hace mucho", today.minusDays(ReleaseRadarRetention.LOOKUP_RETRY_DAYS + 1))
        val spotify = card("4abc", "Spotify", today)
        val local = card("apple:5", "Sin canal", today, artistId = "LAabcdefgh")
        // A Korean title folds to «artist|» in the radar's key: inserting it would be ignored against another such row.
        val hangul = card("apple:10", "봄날", today)
        val rows = listOf(older, eve, later, tooOld, spotify, local, hangul, out)
        assertEquals("Thursday evening in the Americas: tomorrow's card is asked too", listOf(eve, out, older),
            UpcomingDueCheck.due(rows, today, emptyMap(), now, force = false))
        assertEquals("anuelaa|", ReleaseRadarMatching.dedupeKey("Anuel AA", "봄날"))

        val justChecked = mapOf(out.id to now - 10 * 60 * 1000L, older.id to now - UpcomingDueCheck.RECHECK_MS, eve.id to now - 1L)
        assertEquals("checked 10 min ago waits; the interval passed asks", listOf(older),
            UpcomingDueCheck.due(rows, today, justChecked, now, force = false))
        assertEquals("a pull asks again at once", listOf(eve, out, older), UpcomingDueCheck.due(rows, today, justChecked, now, force = true))
        assertEquals("a clock set back does not hold a card", listOf(eve, out, older),
            UpcomingDueCheck.due(rows, today, mapOf(out.id to now + 60_000L), now, force = false))
    }

    @Test
    fun `the day comes by the user's own clock, west and east of UTC`() {
        val release = LocalDate.of(2026, 12, 12)
        val c = card("apple:9", "FLOREXER", release)
        // 23:30 on the 11th in Guatemala is already the 12th in UTC; it is the eve there, and Latin releases are out on Thursday evening
        // in the Americas: the card is looked for (it leaves only on the songs' proof, keeping Apple's date).
        val guatemala = ZonedDateTime.of(2026, 12, 11, 23, 30, 0, 0, ZoneId.of("America/Guatemala"))
        assertEquals(LocalDate.of(2026, 12, 12), guatemala.withZoneSameInstant(ZoneId.of("UTC")).toLocalDate())
        assertEquals(listOf(c), UpcomingDueCheck.due(listOf(c), guatemala.toLocalDate(), emptyMap(), now, false))
        assertTrue(UpcomingDueCheck.due(listOf(c), guatemala.plusHours(1).toLocalDate(), emptyMap(), now, false).isNotEmpty())
        assertTrue("two days ahead is not the eve", UpcomingDueCheck.due(listOf(c), guatemala.minusDays(1).toLocalDate(), emptyMap(), now, false).isEmpty())
        // 00:30 on the 12th in Tokyo is still the 11th in UTC: out there.
        val tokyo = ZonedDateTime.of(2026, 12, 12, 0, 30, 0, 0, ZoneId.of("Asia/Tokyo"))
        assertEquals(LocalDate.of(2026, 12, 11), tokyo.withZoneSameInstant(ZoneId.of("UTC")).toLocalDate())
        assertEquals(listOf(c), UpcomingDueCheck.due(listOf(c), tokyo.toLocalDate(), emptyMap(), now, false))
    }

    @Test
    fun `Apple's feat credit does not hide the single the artist page lists`() {
        val earlier = emptySet<String>()
        assertTrue(UpcomingDueCheck.sameRelease("Instagram (feat. Blessd & Wisin)", today, album("a", "Instagram"), earlier))
        assertTrue(UpcomingDueCheck.sameRelease("Instagram (feat. Blessd & Wisin)", today, album("a", "Instagram (feat. Blessd & Wisin)"), earlier))
        assertTrue("no year on the page", UpcomingDueCheck.sameRelease("Instagram", today, album("a", "Instagram", year = null), earlier))
        assertTrue(UpcomingDueCheck.sameRelease("Instagram", today, album("a", "Instagram (feat. Blessd & Wisin)"), earlier))
        assertTrue(UpcomingDueCheck.sameRelease("Instagram feat. Blessd", today, album("a", "Instagram"), earlier))
        assertTrue("a store suffix", UpcomingDueCheck.sameRelease("Instagram - Single", today, album("a", "Instagram"), earlier))
        assertTrue("an EP's suffix", UpcomingDueCheck.sameRelease("Neblina - EP", today, album("a", "Neblina"), earlier))
        assertTrue("an explicit mark", UpcomingDueCheck.sameRelease("Instagram [Explicit]", today, album("a", "Instagram"), earlier))
        assertTrue(UpcomingDueCheck.sameRelease("Instagram", today, album("a", "Instagram (Clean)"), earlier))
        // The radar's own matcher keeps the guest's name in the wanted title, which YouTube Music's «Instagram» does not contain.
        val radarWanted = "instagram (feat. blessd & wisin)".replace(Regex("\\b(?:feat|ft|featuring)\\b"), " ")
            .replace(Regex("[^a-z0-9]+"), " ").trim()
        assertFalse("instagram".contains(radarWanted))
    }

    @Test
    fun `another version, a live record, another year or an earlier single is not the release`() {
        val none = emptySet<String>()
        assertTrue(UpcomingDueCheck.sameRelease("Loco x Volver (Versión Salsa)", today, album("s", "Loco x Volver (Versión Salsa)"), none))
        assertFalse(UpcomingDueCheck.sameRelease("Loco x Volver (Versión Salsa)", today, album("o", "Loco x Volver"), none))
        assertFalse(UpcomingDueCheck.sameRelease("Instagram", today, album("r", "Instagram (Remix)"), none))
        assertFalse(UpcomingDueCheck.sameRelease("GRUPO FRONTERA", today, album("l", "GRUPO FRONTERA (LIVE)"), none))
        assertFalse(UpcomingDueCheck.sameRelease("Instagram", today, album("y", "Instagram", year = 2025), none))
        assertFalse(UpcomingDueCheck.sameRelease("Otro", today, album("x", "Instagram"), none))
        assertFalse("a title with no letters left never matches", UpcomingDueCheck.sameRelease("()", today, album("e", "()"), none))
        // Review of row 1215: the old matcher stripped every parenthetical, so all of these took a plain «X» from March.
        for (title in listOf(
            "Nadie Sabe (Deluxe Edition)", "Nadie Sabe (Deluxe Version)", "Nadie Sabe (Deluxe)", "Nadie Sabe [Deluxe Edition]",
            "Mañana Será Bonito (Bichota Season)", "Nadie Sabe (Pt. 2)", "Nadie Sabe, Pt. 2", "Nadie Sabe (Remastered)",
        )) {
            val plain = title.substringBefore(" (").substringBefore(" [").substringBefore(",")
            assertFalse("$title is not $plain", UpcomingDueCheck.sameRelease(title, today, album("old", plain), none))
            assertFalse("$plain is not $title", UpcomingDueCheck.sameRelease(plain, today, album("new", title), none))
        }
        assertFalse(UpcomingDueCheck.sameRelease("Nadie Sabe (Deluxe Edition)", today, album("d", "Nadie Sabe (Deluxe Version)"), none))
        assertFalse("the guest's credit apart, the edition still counts",
            UpcomingDueCheck.sameRelease("Instagram (feat. Blessd) [Deluxe]", today, album("i", "Instagram"), none))
        // A single «Real Hasta La Muerte II» the radar held weeks before the album's day is not the album.
        val albumCard = card("apple:7", "Real Hasta La Muerte II", today)
        val radar = listOf(radarRow("single", today.minusDays(20)), radarRow("dayBefore", today.minusDays(1)))
        val earlier = UpcomingDueCheck.earlierPlayIds(albumCard, radar)
        assertEquals("a store a day ahead still counts as the release", setOf("single"), earlier)
        assertFalse(UpcomingDueCheck.sameRelease(albumCard.title, today, album("single", "Real Hasta La Muerte II"), earlier))
        assertTrue(UpcomingDueCheck.sameRelease(albumCard.title, today, album("album", "Real Hasta La Muerte II"), earlier))
    }

    @Test
    fun `only the artist's own shelves count, never Aparece en`() {
        val c = card("apple:8", "Neblina (feat. Ovy On the Drums)", today)
        val guest = ArtistSection("Aparece en", listOf(album("g", "Neblina")), null)
        assertTrue(UpcomingDueCheck.candidatesOnArtistPage(c, listOf(guest), emptySet()).isEmpty())
        val singles = ArtistSection("Sencillos y EP", listOf(album("n", "Neblina"), album("o", "Otra")), null)
        val albums = ArtistSection("Álbumes", listOf(album("n", "Neblina"), album("dx", "Neblina (Deluxe)")), null)
        assertEquals(listOf("n"), UpcomingDueCheck.candidatesOnArtistPage(c, listOf(guest, singles, albums), emptySet()).map { it.id })
    }

    @Test
    fun `the title is not enough, the songs prove the release`() {
        // Instagram (feat. Blessd & Wisin) - Single: 1 song, 269533 ms (iTunes lookup, us, 2026-12-14).
        assertTrue(UpcomingDueCheck.sameSongs(1, listOf(269_533), listOf(270)))
        assertTrue("YouTube Music a second or two apart", UpcomingDueCheck.sameSongs(1, listOf(269_533), listOf(268)))
        assertFalse("another cut of the song", UpcomingDueCheck.sameSongs(1, listOf(269_533), listOf(273)))
        assertFalse("the album with the single's name", UpcomingDueCheck.sameSongs(1, listOf(269_533), listOf(270, 201, 188)))
        val standard = listOf(201_000, 188_400, 225_000)
        assertTrue("order apart", UpcomingDueCheck.sameSongs(3, standard, listOf(225, 201, 188)))
        assertFalse("a deluxe edition has more songs", UpcomingDueCheck.sameSongs(5, standard + listOf(150_000, 160_000), listOf(225, 201, 188)))
        assertFalse("Apple's songs did not all come", UpcomingDueCheck.sameSongs(5, standard, listOf(225, 201, 188)))
        assertFalse("a song without its length", UpcomingDueCheck.sameSongs(3, standard, listOf(225, null, 188)))
        assertFalse(UpcomingDueCheck.sameSongs(3, listOf(201_000, 0, 225_000), listOf(201, 0, 225)))
        assertFalse("nothing is no proof", UpcomingDueCheck.sameSongs(0, emptyList(), emptyList()))
    }

    @Test
    fun `Apple's songs come with the lookup the check already makes`() {
        val body = requireNotNull(javaClass.getResource("/apple_music/itunes_lookup_songs_two_singles_us.json")) { "missing fixture" }.readText()
        val songs = requireNotNull(AppleReleases.parseSongDurations(body))
        assertEquals(mapOf("6843133572" to listOf(213_825), "6840215161" to listOf(269_533)), songs)
        val releases = requireNotNull(AppleReleases.parseLookup(body)).associateBy { it.appleId }
        assertEquals(1, releases.getValue("6840215161").trackCount)
        assertEquals("the collection rows still parse beside the songs", 2, releases.size)
        assertNull(AppleReleases.parseSongDurations("not json"))
    }

    @Test
    fun `a Spotify card takes the date its album has in the pass's discographies`() {
        val spotifyCard = card("4abc", "Nadie Sabe", today.plusDays(7))
        val same = card("5def", "Otro", today.plusDays(3))
        val apple = card("apple:1", "Nadie Sabe", today.plusDays(7))
        val dates = mapOf("4abc" to today, "5def" to today.plusDays(3), "apple:1" to today)
        val fixed = AppleReleases.correctedSpotifyCards(listOf(spotifyCard, same, apple), dates)
        assertEquals("only the moved Spotify card, by its album id; Apple's keep Apple's date", listOf("4abc"), fixed.map { it.id })
        assertEquals(today, AppleReleases.dayOf(fixed.single()))
        assertTrue("out now, it leaves «Próximamente» at once", AppleReleases.visibleUpcoming(fixed, today).isEmpty())
        assertTrue(AppleReleases.correctedSpotifyCards(listOf(spotifyCard), emptyMap()).isEmpty())
    }

    @Test
    fun `a card still to come west of UTC is not pruned the evening before`() {
        val release = LocalDate.of(2026, 12, 12)
        val c = card("4abc", "Spotify", release)
        val evening = ZonedDateTime.of(2026, 12, 11, 20, 0, 0, 0, ZoneId.of("America/Bogota"))
        assertTrue("the instant was already past the card's UTC epoch", evening.toInstant().toEpochMilli() > c.releaseEpochMs)
        assertFalse(c.releaseEpochMs < AppleReleases.pruneBefore(evening.toLocalDate()))
        assertTrue("the day after it, it goes", c.releaseEpochMs < AppleReleases.pruneBefore(release.plusDays(1)))
        assertFalse("on its day it stays for the presave step", c.releaseEpochMs < AppleReleases.pruneBefore(release))
    }

    // ── Wiring, read from the source ─────────────────────────────────────────────────────────────────

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun kt(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `Novedades looks the cards up on entry, after a pass and on return from the artist`() {
        val vm = kt("viewmodels/NovedadesViewModel.kt")
        val entry = vm.substringAfter("fun onScreenEntered()").substringBefore("fun refreshByUser()")
        assertTrue(entry.contains("if (!refreshRunsRadar) viewModelScope.launch { ReleaseRadarWorker.checkDueUpcoming(context) }"))
        val radar = vm.substringAfter("private fun refreshRadar(automatic: Boolean)").substringBefore("fun refresh()")
        assertTrue(radar.indexOf("ReleaseRadarWorker.runInForeground(context, automatic)") <
            radar.indexOf("ReleaseRadarWorker.checkDueUpcoming(context, force = !automatic)"))
        assertTrue(vm.contains("fun onUpcomingArtistOpened(item: UpcomingReleaseEntity) = ReleaseRadarWorker.forgetDueCheck(context, item.id)"))
        val screen = kt("ui/newui/AuraNovedadesScreen.kt")
        assertEquals(2, Regex("""viewModel\.onUpcomingArtistOpened\(item\); navController\.navigate\(route\)""").findAll(screen).count())
        // Row 1216: Spotify's card takes the date Spotify gives now.
        assertTrue(vm.contains("if (!date.isAfter(today) && prev == null) return@mapNotNull null"))
        // Review of row 1216: and on every radar pass, from the discographies the pass downloads anyway (no request of its own).
        val worker = kt("releaseradar/ReleaseRadarWorker.kt")
        assertTrue(worker.contains("val corrected = AppleReleases.correctedSpotifyCards(database.upcomingReleases().first(), spotifyDates)"))
        assertTrue(worker.contains(".onEach { album -> if (album.id.isNotBlank()) parseExactDate(album.releaseDate)?.let { spotifyDates[album.id] = it } }"))
        assertTrue(worker.contains("spotifyDates = gathered.spotifyDates"))
    }

    @Test
    fun `the check is bounded, quiet and leaves the pass lock alone`() {
        val worker = kt("releaseradar/ReleaseRadarWorker.kt")
        val check = worker.substringAfter("internal suspend fun checkDue(force: Boolean)").substringBefore("private suspend fun savePresaved(")
        assertTrue(check.contains("UpcomingDueCheck.due(cards, today, checkedAt, nowMs, force)"))
        assertTrue(check.contains(".entries.take(UpcomingDueCheck.MAX_ARTISTS)"))
        assertTrue(check.contains("YouTube.artist(channelId)"))
        assertFalse("no notification about the screen the user is looking at", check.contains("postNotification("))
        assertTrue("counts only in the shared log (rule 4)",
            check.contains("\"RADAR_DUE checked=%d candidates=%d found=%d\", checked.size, candidates.size, rows.size"))
        // The proof: Apple's songs (the lookup the check makes) against the YouTube Music album's.
        assertTrue(check.contains("\"entity\" to \"song\""))
        assertTrue(check.contains("UpcomingDueCheck.sameSongs(release.trackCount, appleMs, ytSongs.map { it.duration })"))
        assertTrue("a radar row of the key holding another album keeps the card",
            check.contains("held[row.id].let { it == null || it.playId == row.playId }"))
        assertTrue("«Ir al artista» during the check wins", check.contains("dueForgottenAt.filterValues { it > startGeneration }.keys"))
        assertTrue(worker.contains("internal fun passRunning(): Boolean = PASS_LOCK.isLocked"))
        val entry = worker.substringAfter("suspend fun checkDueUpcoming(context: Context, force: Boolean = false): Int {")
            .substringBefore("fun forgetDueCheck(")
        // Review of row 1215: a request met by a running check or pass is left pending, a pull's force kept, and run by whoever ends.
        assertTrue(entry.indexOf("duePendingForce = duePendingForce || force") in 0 until entry.indexOf("if (passRunning()) return 0"))
        assertTrue(entry.contains("if (!DUE_LOCK.tryLock()) return total"))
        assertTrue(entry.contains("if (!synchronized(DUE_STATE) { duePending }) return total"))
        assertFalse(entry.contains("PASS_LOCK"))
        val run = worker.substringAfter("suspend fun run(automatic: Boolean = false): Boolean = PASS_LOCK.withLock {")
            .substringBefore("private suspend fun runLocked()")
        assertTrue("after the pass let go of its lock", run.indexOf("}.also {") < run.indexOf("runPendingDueCheck(context)"))
        val forget = worker.substringAfter("fun forgetDueCheck(context: Context, cardId: String) {").substringBefore("\n        }\n")
        assertTrue(forget.contains("synchronized(DUE_MARKS_LOCK)"))
        assertTrue(forget.contains("dueForgottenAt[cardId] = dueForgetGeneration.incrementAndGet()"))
    }
}
