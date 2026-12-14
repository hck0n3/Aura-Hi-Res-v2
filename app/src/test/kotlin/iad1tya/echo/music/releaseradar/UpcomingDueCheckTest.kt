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
 * as the artist page matches Apple's releases; found, it is a radar row and leaves «Próximamente». The titles are real Apple Music
 * titles of 2026-12 (iTunes `lookup`, us, fetched 2026-12-14): Apple keeps «(feat. X)» in a single's name.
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
    fun `an Apple card whose day came is looked for, newest first, once per interval unless asked`() {
        val out = card("apple:1", "Instagram (feat. Blessd & Wisin)", today)
        val older = card("apple:2", "Neblina (feat. Ovy On the Drums)", today.minusDays(3))
        val ahead = card("apple:3", "Mañana", today.plusDays(1))
        val tooOld = card("apple:4", "Hace mucho", today.minusDays(ReleaseRadarRetention.LOOKUP_RETRY_DAYS + 1))
        val spotify = card("4abc", "Spotify", today)
        val local = card("apple:5", "Sin canal", today, artistId = "LAabcdefgh")
        val rows = listOf(older, ahead, tooOld, spotify, local, out)
        assertEquals(listOf(out, older), UpcomingDueCheck.due(rows, today, emptyMap(), now, force = false))

        val justChecked = mapOf(out.id to now - 10 * 60 * 1000L, older.id to now - UpcomingDueCheck.RECHECK_MS)
        assertEquals("checked 10 min ago waits; the interval passed asks", listOf(older),
            UpcomingDueCheck.due(rows, today, justChecked, now, force = false))
        assertEquals("a pull asks again at once", listOf(out, older), UpcomingDueCheck.due(rows, today, justChecked, now, force = true))
        assertEquals("a clock set back does not hold a card", listOf(out, older),
            UpcomingDueCheck.due(rows, today, mapOf(out.id to now + 60_000L), now, force = false))
    }

    @Test
    fun `the day comes by the user's own clock, west and east of UTC`() {
        val release = LocalDate.of(2026, 12, 12)
        val c = card("apple:9", "FLOREXER", release)
        // 23:30 on the 11th in Guatemala is already the 12th in UTC: not out yet there.
        val guatemala = ZonedDateTime.of(2026, 12, 11, 23, 30, 0, 0, ZoneId.of("America/Guatemala"))
        assertEquals(LocalDate.of(2026, 12, 12), guatemala.withZoneSameInstant(ZoneId.of("UTC")).toLocalDate())
        assertTrue(UpcomingDueCheck.due(listOf(c), guatemala.toLocalDate(), emptyMap(), now, false).isEmpty())
        assertTrue(UpcomingDueCheck.due(listOf(c), guatemala.plusHours(1).toLocalDate(), emptyMap(), now, false).isNotEmpty())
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
        assertNull(UpcomingDueCheck.findOnArtistPage(c, listOf(guest), emptySet()))
        val singles = ArtistSection("Sencillos y EP", listOf(album("n", "Neblina")), null)
        assertEquals("n", UpcomingDueCheck.findOnArtistPage(c, listOf(guest, singles), emptySet())?.id)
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
    }

    @Test
    fun `the check is bounded, quiet and leaves the pass lock alone`() {
        val worker = kt("releaseradar/ReleaseRadarWorker.kt")
        val check = worker.substringAfter("internal suspend fun checkDue(force: Boolean)").substringBefore("private suspend fun savePresaved(")
        assertTrue(check.contains("UpcomingDueCheck.due(cards, today, checkedAt, nowMs, force)"))
        assertTrue(check.contains(".entries.take(UpcomingDueCheck.MAX_ARTISTS)"))
        assertTrue(check.contains("YouTube.artist(channelId)"))
        assertFalse("no notification about the screen the user is looking at", check.contains("postNotification("))
        assertTrue("counts only in the shared log (rule 4)", check.contains("\"RADAR_DUE checked=%d found=%d\", checked.size, found.size"))
        assertTrue(worker.contains("internal fun passRunning(): Boolean = PASS_LOCK.isLocked"))
        val entry = worker.substringAfter("suspend fun checkDueUpcoming(context: Context, force: Boolean = false): Int {")
            .substringBefore("fun forgetDueCheck(")
        assertTrue(entry.contains("if (!iad1tya.echo.music.utils.NetworkState.online.value || passRunning()) return 0"))
        assertTrue(entry.contains("if (!DUE_LOCK.tryLock()) return@async 0"))
        assertFalse(entry.contains("PASS_LOCK"))
    }
}
