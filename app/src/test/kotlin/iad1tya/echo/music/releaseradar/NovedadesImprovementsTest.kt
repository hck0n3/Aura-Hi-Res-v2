package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.db.entities.UpcomingReleaseEntity
import iad1tya.echo.music.ui.newui.NovedadesShelves
import iad1tya.echo.music.utils.NotificationTapIntents
import iad1tya.echo.music.utils.iTunesDiscography
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-21: the five Novedades improvements (saved notice, countdown, tab dot, notice opens the tab, collaborations). */
class NovedadesImprovementsTest {
    private val today = LocalDate.of(2026, 12, 21)
    private val zone = ZoneOffset.UTC

    private fun radar(
        id: String,
        artist: String,
        title: String,
        day: LocalDate,
        playId: String = "MPREb_$id",
        seen: Boolean = false,
        fetchedAt: LocalDateTime = day.atStartOfDay(),
        source: String = "itunes",
    ) = ReleaseRadarItem(
        id = id, artistId = "", title = title, artist = artist, type = "album",
        releaseDate = day.atStartOfDay(), source = source, playId = playId, fetchedAt = fetchedAt, seen = seen,
    )

    private fun ms(t: LocalDateTime) = t.toInstant(ZoneOffset.UTC).toEpochMilli()

    // ── 1. «Guardar al estrenarse» tells it saved ─────────────────────────────────────────────────────

    @Test
    fun `a saved release is kept until told, and an old one is dropped`() {
        val fresh = ReleaseAlerts.Saved(today.toEpochDay(), "MPREb_a", "Disco\tnuevo", "Artista")
        val old = ReleaseAlerts.Saved(today.minusDays(ReleaseAlerts.SAVED_KEEP_DAYS + 1).toEpochDay(), "MPREb_b", "Viejo", "B")
        val read = ReleaseAlerts.readSaved(setOf(ReleaseAlerts.encodeSaved(fresh), ReleaseAlerts.encodeSaved(old), "basura"), today)
        assertEquals(listOf("MPREb_a"), read.map { it.albumId })
        assertEquals("a tab in a title does not break the entry", "Disco nuevo", read.single().title)
    }

    @Test
    fun `the saved notice opens the album, and only an album id shape is let through`() {
        assertTrue(NotificationTapIntents.isAllowed(NotificationTapIntents.albumRoute("MPREb_abc-12")))
        assertTrue(NotificationTapIntents.isAllowed(NotificationTapIntents.ROUTE_RELEASE_RADAR))
        assertFalse(NotificationTapIntents.isAllowed("album/x?y=1"))
        assertFalse(NotificationTapIntents.isAllowed("album/../settings"))
        assertFalse(NotificationTapIntents.isAllowed("settings/account"))
        assertFalse(NotificationTapIntents.isAllowed(null))
        val worker = src("releaseradar/ReleaseRadarWorker.kt")
        assertTrue(worker.contains("ReleaseAlertWorker.recordSaved(context, savedNow)"))
        val alerts = src("releaseradar/ReleaseAlertWorker.kt")
        assertTrue("told outside the one-a-day rule, after the quiet hours", alerts.indexOf("announceSaved(context, prefs, today)") in
            alerts.indexOf("ReleaseAlerts.isQuietHour(") until alerts.indexOf("ReleaseAlerts.mayPostToday("))
    }

    // ── 3. The Novedades tab's dot ────────────────────────────────────────────────────────────────────

    @Test
    fun `the dot is a release found after the last visit and not seen`() {
        val visit = ms(today.atTime(9, 0))
        val after = today.atTime(10, 0)
        assertTrue(NovedadesDot.hasNews(listOf(radar("1", "A", "X", today, fetchedAt = after)), visit, emptySet(), today, zone))
        assertFalse("found before the visit", NovedadesDot.hasNews(listOf(radar("1", "A", "X", today, fetchedAt = today.atTime(8, 0))), visit, emptySet(), today, zone))
        assertFalse("seen", NovedadesDot.hasNews(listOf(radar("1", "A", "X", today, fetchedAt = after, seen = true)), visit, emptySet(), today, zone))
        assertFalse("no album", NovedadesDot.hasNews(listOf(radar("1", "A", "X", today, playId = "", fetchedAt = after)), visit, emptySet(), today, zone))
        assertFalse("played", NovedadesDot.hasNews(listOf(radar("1", "A", "X", today, fetchedAt = after)), visit, setOf("1"), today, zone))
        assertFalse("disliked", NovedadesDot.hasNews(listOf(radar("1", "A", "X", today, fetchedAt = after)), visit, emptySet(), today, zone) { true })
        assertFalse(
            "hidden year-only row",
            NovedadesDot.hasNews(
                listOf(radar("1", "A", "X", today, fetchedAt = ReleaseRadarRetention.YT_HIDDEN_AT, source = ReleaseRadarRetention.SOURCE_YT)),
                0L, emptySet(), today, zone,
            ),
        )
        // Wiring: the bars draw it, Novedades (phone and TV) clears it.
        assertTrue(src("ui/newui/AuraNovedadesScreen.kt").contains("NovedadesDot.markVisited(context)"))
        assertTrue(src("ui/tv/TvNovedadesScreen.kt").contains("NovedadesDot.markVisited(context)"))
        val bars = src("ui/newui/AuraNewDesignBars.kt") + src("ui/newui/AuraShell.kt")
        assertEquals(5, Regex("dot = auraNavShowsDot\\(").findAll(bars).count())
    }

    // ── 2. «Próximamente»: countdown and the artist's latest release ─────────────────────────────────

    @Test
    fun `an upcoming card gets its artist's latest release out before its day, never itself`() {
        val card = UpcomingReleaseEntity("apple:1", "", "Romeo Santos", "Disco", AppleReleases.epochOf(today.plusDays(10)))
        val rows = listOf(
            radar("a", "Romeo Santos", "Sencillo viejo", today.minusDays(20)),
            radar("b", "Romeo Santos", "Sencillo nuevo", today.minusDays(3)),
            radar("c", "Otro", "Ajeno", today.minusDays(1)),
            radar("d", "Romeo Santos", "Disco", today.minusDays(1)),
            radar("e", "Romeo Santos", "Solo año", today.minusDays(1), source = ReleaseRadarRetention.SOURCE_YT),
        )
        assertEquals("Sencillo nuevo", NovedadesShelves.latestBefore(listOf(card), rows)[card.id]?.title)
        val label = src("ui/newui/AuraNovedadesScreen.kt").substringAfter("internal fun upcomingStatusLabel(").substringBefore("\n}")
        assertTrue(label.contains("R.string.novedades_upcoming_tomorrow"))
        assertTrue(label.contains("R.string.novedades_upcoming_in_days"))
    }

    // ── 4. The release notice opens the Novedades tab ─────────────────────────────────────────────────

    @Test
    fun `the release notice lands on the Novedades tab`() {
        val activity = File(root(), "app/src/main/kotlin/com/music/echo/MainActivity.kt").readText()
        assertTrue(activity.contains("if (route == iad1tya.echo.music.utils.NotificationTapIntents.ROUTE_RELEASE_RADAR) Screens.Novedades.route else route"))
    }

    // ── 5. Collaborations ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun `a guest spot is a joint credit naming him, not his own release`() {
        assertTrue(iTunesDiscography.coCredited("Romeo Santos & Juan Luis Guerra", "Juan Luis Guerra"))
        assertFalse(iTunesDiscography.creditedTo("Romeo Santos & Juan Luis Guerra", "Juan Luis Guerra"))
        assertTrue("his own lead credit stays his own", iTunesDiscography.creditedTo("Juan Luis Guerra & Romeo Santos", "Juan Luis Guerra"))
        assertFalse("a longer name is another artist", iTunesDiscography.coCredited("X & Selena Gomez", "Selena"))
        val worker = src("releaseradar/ReleaseRadarWorker.kt")
        assertTrue("only for an artist proven this pass", worker.contains("val collab = if (hits.isEmpty()) null else guestCandidate("))
        assertTrue("its YouTube album must name him", worker.contains("matchSpotifyToYoutubeAlbum(hit.title, followed)"))
    }

    @Test
    fun `a feat title naming him is a guest spot, a namesake's or a longer name's is not`() {
        assertTrue(iTunesDiscography.featuredIn("Bachata (feat. Juan Luis Guerra) - Single", "Juan Luis Guerra"))
        assertTrue(iTunesDiscography.featuredIn("Bachata [ft. Romeo Santos & Héctor Lavoe]", "Hector Lavoe"))
        assertTrue(iTunesDiscography.featuredIn("Bachata feat. Juan Luis Guerra (Remix)", "Juan Luis Guerra"))
        assertTrue(iTunesDiscography.featuredIn("Bachata (with Juan Luis Guerra)", "Juan Luis Guerra"))
        assertFalse("a longer name is another artist", iTunesDiscography.featuredIn("Song (feat. Selena Gomez)", "Selena"))
        assertFalse("his name in the title is no credit", iTunesDiscography.featuredIn("Tributo a Juan Luis Guerra", "Juan Luis Guerra"))
        assertFalse(iTunesDiscography.featuredIn("Bachata (Live) - Single", "Juan Luis Guerra"))
        assertTrue("a remix after a dash is not part of the name", iTunesDiscography.featuredIn("Bachata feat. Juan Luis Guerra - Remix", "Juan Luis Guerra"))
    }

    @Test
    fun `a guest spot's album never names a namesake`() {
        fun album(id: String, vararg artists: Pair<String, String?>) = com.music.innertube.models.AlbumItem(
            browseId = id, playlistId = "", title = "Bachata", artists = artists.map { com.music.innertube.models.Artist(it.first, it.second) },
            thumbnail = "",
        )
        val his = album("a", "Romeo Santos" to "UCr", "Juan Luis Guerra" to "UCjlg")
        val namesake = album("b", "Romeo Santos" to "UCr", "Juan Luis Guerra" to "UCother")
        val unlinked = album("c", "Romeo Santos" to "UCr", "Juan Luis Guerra" to null)
        assertEquals(listOf("a", "c"), ReleaseRadarRetention.withoutNamesakes(listOf(his, namesake, unlinked), "Juan Luis Guerra", "UCjlg").map { it.id })
        assertEquals("without his channel, unchanged", 3, ReleaseRadarRetention.withoutNamesakes(listOf(his, namesake, unlinked), "Juan Luis Guerra", null).size)
    }

    @Test
    fun `collaborations come from feat titles on iTunes and from Aparece en on Spotify, a few artists a pass`() {
        val worker = src("releaseradar/ReleaseRadarWorker.kt")
        assertTrue(worker.contains("val featShare = pickGuestShare(artists.map { it.id })"))
        assertTrue(worker.contains("(split?.second.orEmpty() + featured).mapNotNull { it.asGuest() }"))
        assertTrue(worker.contains("val guestShare = pickGuestShare(scanArtists.map { it.first.id })"))
        assertTrue("each artist in turn, the longest unread first",
            worker.contains("AppleReleases.oldestAnsweredFirst(ids.distinct(), readAt).take(MAX_GUEST_SCAN).toSet()"))
        assertTrue("a compilation is no guest spot", worker.contains("if (release.kind.equals(\"COMPILATION\", ignoreCase = true)) return null"))
        assertTrue("never a namesake's album", worker.contains("ReleaseRadarRetention.withoutNamesakes(it, followed, followedChannelId)"))
        assertTrue("two artists of one name are two artists", worker.contains("guestHits[artist.id] = Triple("))
        assertTrue("only an artist proven his", worker.indexOf("if (artist.id in guestShare && albums.isNotEmpty()") > worker.indexOf(") return@withPermit emptyList<SpotifyReleaseHit>()"))
        assertTrue("never a record of his own discography", worker.contains("guests.filter { it.storeId !in ownSpotifyIds }"))
        assertTrue(worker.contains("ReleaseRadarMatching.onePerArtist(ReleaseRadarMatching.dedupe(withCollabs(candidates, collabs, known)))"))
        assertTrue(worker.contains("private const val MAX_GUEST_SCAN = 10"))
        val itunes = src("utils/iTunesDiscography.kt")
        assertTrue(itunes.contains("if (creditedTo(credit, artistName) || !featuredIn(title, artistName)) return@mapNotNull null"))
    }

    private fun root(): File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }

    private fun src(path: String) = File(root(), "app/src/main/kotlin/com/music/echo/$path").readText()
}
