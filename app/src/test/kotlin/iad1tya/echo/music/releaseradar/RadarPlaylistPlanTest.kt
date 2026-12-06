package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.reco.WeeklyDiscoveryPlan
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry ROWNE5 (owner 2026-12-06): «Radar de novedades» in Novedades — the followed artists' releases, one song each, at
 * most two per artist and 30 in all, replaced every Friday with releases it has not had before. Pure rules plus the wiring,
 * read from the source.
 */
class RadarPlaylistPlanTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun kt(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    private val today = LocalDate.of(2026, 12, 6)

    private fun row(
        playId: String,
        artist: String = "Artist $playId",
        artistId: String = "UC$playId",
        date: LocalDate = today.minusDays(1),
        title: String = "Title $playId",
    ) = ReleaseRadarItem(
        id = "$artist|$title", artistId = artistId, title = title, artist = artist, type = "album",
        releaseDate = date.atStartOfDay(), source = "spotify", playId = playId,
    )

    // ── The Friday week ──────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the week starts on Friday at midnight, local`() {
        // 2026-12-04 is a Friday.
        val friday = LocalDateTime.of(2026, 12, 4, 0, 0)
        assertEquals(friday, RadarPlaylistPlan.weekStart(LocalDateTime.of(2026, 12, 4, 0, 0)))
        assertEquals(friday, RadarPlaylistPlan.weekStart(LocalDateTime.of(2026, 12, 6, 15, 30)))
        assertEquals(friday, RadarPlaylistPlan.weekStart(LocalDateTime.of(2026, 12, 10, 23, 59)))
        assertEquals(LocalDateTime.of(2026, 12, 11, 0, 0), RadarPlaylistPlan.weekStart(LocalDateTime.of(2026, 12, 11, 8, 0)))
    }

    @Test
    fun `built once a pass of this Friday week ran, and only when the list is older`() {
        val now = LocalDateTime.of(2026, 12, 6, 12, 0)
        val passThisWeek = LocalDateTime.of(2026, 12, 4, 8, 0)
        val passLastWeek = LocalDateTime.of(2026, 12, 3, 23, 0)
        assertTrue("never built", RadarPlaylistPlan.isDue(null, passThisWeek, now))
        assertTrue("last week's list", RadarPlaylistPlan.isDue(LocalDateTime.of(2026, 11, 28, 9, 0), passThisWeek, now))
        assertFalse("this week's list stays (not cumulative, not rebuilt)", RadarPlaylistPlan.isDue(LocalDateTime.of(2026, 12, 4, 9, 0), passThisWeek, now))
        assertFalse("no pass yet this week: the new releases are not in the table", RadarPlaylistPlan.isDue(null, passLastWeek, now))
        assertFalse("the radar never ran", RadarPlaylistPlan.isDue(null, null, now))
    }

    // ── Which releases, in which order ───────────────────────────────────────────────────────────────────

    @Test
    fun `subscribed artists first, then the newest, one per album, nothing used, hidden, expired or unplayable`() {
        val rows = listOf(
            row("old", date = today.minusDays(20)),
            row("new", date = today),
            row("spotifyOnly", artistId = "", date = today),
            row("dupe", date = today.minusDays(3)),
            row("dupe", title = "Other title", date = today.minusDays(3)),
            row("used", date = today),
            row("hidden", date = today),
            row("expired", date = today.minusDays(ReleaseRadarRetention.MAX_AGE_DAYS + 1)),
            row("", date = today),
        )
        val out = RadarPlaylistPlan.releases(rows, used = setOf("used"), isHidden = { it.playId == "hidden" }, today = today)
        assertEquals(listOf("new", "dupe", "old", "spotifyOnly"), out.map { it.playId })
    }

    @Test
    fun `the title track when there is one, else the first track`() {
        val tracks = listOf("Intro", "Midnight Sun", "Outro")
        assertEquals("Midnight Sun", RadarPlaylistPlan.pickTrack("Midnight Sun (Deluxe)", tracks) { it })
        assertEquals("Midnight Sun", RadarPlaylistPlan.pickTrack("Midnight Sun - Single", tracks) { it })
        assertEquals("Intro", RadarPlaylistPlan.pickTrack("Something Else", tracks) { it })
        assertNull(RadarPlaylistPlan.pickTrack("Anything", emptyList<String>()) { it })
    }

    // ── The week's songs ─────────────────────────────────────────────────────────────────────────────────

    private data class S(val id: String, val key: String = id)

    @Test
    fun `one song per release, two releases per artist at most, and the capped artist is not asked again`() = runBlocking {
        val releases = listOf(row("a1", artist = "A"), row("a2", artist = "A"), row("a3", artist = "A"), row("b1", artist = "B"))
        val asked = ArrayList<String>()
        val out = RadarPlaylistPlan.fill(
            releases, used = emptySet(),
            pick = { asked += it.playId; S("song_" + it.playId) },
            songId = { it.id }, songKey = { it.key }, isDisliked = { false },
        )
        assertEquals(listOf("a1", "a2", "b1"), out.map { it.first.playId })
        assertEquals("no request for a release that could not be used", listOf("a1", "a2", "b1"), asked)
    }

    @Test
    fun `at most 30 songs, and the walk stops there`() = runBlocking {
        val releases = (1..50).map { row("r$it") }
        var asked = 0
        val out = RadarPlaylistPlan.fill(
            releases, used = emptySet(), pick = { asked++; S(it.playId) }, songId = { it.id }, songKey = { it.key }, isDisliked = { false },
        )
        assertEquals(RadarPlaylistPlan.TARGET, out.size)
        assertEquals(30, RadarPlaylistPlan.TARGET)
        assertEquals(30, asked)
    }

    @Test
    fun `no song of the last weeks, none twice, none disliked, and a release without a song is skipped`() = runBlocking {
        val releases = listOf(row("a"), row("b"), row("c"), row("d"), row("e"), row("f"))
        val songs = mapOf(
            "a" to S("s1"), "b" to S("old"), "c" to S("s1"), "d" to S("s4", key = "s1"), "e" to S("bad"),
        )
        val out = RadarPlaylistPlan.fill(
            releases, used = setOf("old"), pick = { songs[it.playId] }, songId = { it.id }, songKey = { it.key },
            isDisliked = { it.id == "bad" },
        )
        assertEquals(listOf("a" to "s1"), out.map { it.first.playId to it.second.id })
    }

    @Test
    fun `nine weeks are remembered, then the oldest is forgotten`() {
        var stored: String? = null
        for (week in 1..10) stored = WeeklyDiscoveryPlan.pushHistory(stored, listOf("album$week", "song$week"), RadarPlaylistPlan.HISTORY_WEEKS)
        val ids = WeeklyDiscoveryPlan.historyIds(stored)
        assertFalse(ids.contains("album1"))
        assertTrue((2..10).all { "album$it" in ids && "song$it" in ids })
        assertTrue("longer than the radar keeps a release", RadarPlaylistPlan.HISTORY_WEEKS * 7 > ReleaseRadarRetention.MAX_AGE_DAYS)
    }

    // ── Wiring ───────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `one fixed read-only list, rebuilt in one transaction, last week's kept when nothing is new`() {
        val src = kt("releaseradar/RadarPlaylist.kt")
        assertTrue(src.contains("const val PLAYLIST_ID = \"AURA_RADAR\""))
        assertTrue(src.contains("insert(PlaylistEntity(id = PLAYLIST_ID, name = name, lastUpdateTime = now, isEditable = false))"))
        assertFalse("bookmarked = in the Library; it lives in Novedades only", src.contains("bookmarkedAt"))
        val save = src.substringAfter("database.withTransaction {\n            if (existing == null)")
        assertTrue(save.contains("clearPlaylist(PLAYLIST_ID)"))
        assertTrue(src.indexOf("if (chosen.isEmpty()) {") in 0 until src.indexOf("clearPlaylist(PLAYLIST_ID)"))
        assertTrue(src.contains("WeeklyDiscoveryPlan.pushHistory(history, batch, RadarPlaylistPlan.HISTORY_WEEKS)"))
        // One album lookup per release, ever; Wi-Fi only with «Ahorro de datos» (row 994); not tried again until the next pass.
        assertTrue(src.contains("picks[release.playId]?.let { cached ->"))
        assertTrue(src.contains("if (context.dataStore.data.first()[DataSaverEnabledKey] == true && metered(context)) return"))
        assertTrue(src.contains("if (prefs.getLong(TRIED_PASS_KEY, 0L) == lastPassMs) return"))
        assertTrue(src.contains("if (++failuresInARow >= MAX_FAILURES_IN_A_ROW) throw NoNetwork()"))
        // Novedades' own cumulative feed is only read (rows 674/675).
        assertFalse(src.contains("markReleasesSeen") || src.contains("deleteReleasesByIds") || src.contains("insertNewReleasesIgnore"))
    }

    @Test
    fun `built after every radar pass and on entering Novedades`() {
        val worker = kt("releaseradar/ReleaseRadarWorker.kt")
        assertTrue(worker.contains("if (notify) RadarPlaylist.refreshIfDue(context) else RadarPlaylist.launchIfDue(context)"))
        val vm = kt("viewmodels/NovedadesViewModel.kt")
        assertTrue(vm.substringAfter("fun onScreenEntered()").substringBefore("fun refreshByUser()").contains("RadarPlaylist.launchIfDue(context)"))
    }

    @Test
    fun `shown at the top of Novedades on the phone and the TV, never in Inicio or the Library`() {
        val phone = kt("ui/newui/AuraNovedadesScreen.kt")
        val card = phone.indexOf("item(key = \"aura_novedades_radar_list\"")
        assertTrue(card in 0 until phone.indexOf("item(key = \"aura_novedades_hero\""))
        assertTrue(phone.contains("generated = auraGeneratedCoverFor(weekList.playlist),"))
        assertTrue(phone.contains("onPlayAll = { auraPlayAllSongs(playerConnection, listTitle, radarListSongs) },"))
        val tv = kt("ui/tv/TvNovedadesScreen.kt")
        assertTrue(tv.indexOf("item(key = \"tv_nov_radar_list\")") in 0 until tv.indexOf("item(key = \"tv_nov_recent\")"))
        assertTrue(tv.contains("onClick = { navController.navigate(\"local_playlist/\${RadarPlaylist.PLAYLIST_ID}\") },"))
        for (path in listOf(
            "ui/newui/AuraHomeScreen.kt", "viewmodels/HomeViewModel.kt", "ui/tv/TvHomeScreen.kt",
            "ui/newui/AuraLibraryTabs.kt", "ui/newui/AuraLibraryPins.kt",
        )) {
            assertFalse(path, kt(path).contains("RadarPlaylist") || kt(path).contains("AURA_RADAR"))
        }
    }

    @Test
    fun `left out wherever the weekly list is, and wearing Aura's cover`() {
        val dao = kt("db/DatabaseDao.kt")
        val queries = Regex("\"\"\"(.*?)\"\"\"", RegexOption.DOT_MATCHES_ALL).findAll(dao).map { it.groupValues[1] } +
            Regex("""@Query\("([^"]*)"\)""").findAll(dao).map { it.groupValues[1] }
        // The list is never bookmarked: a query that needs `bookmarkedAt IS NOT NULL` already leaves it out; one that also
        // takes unbookmarked lists (the «Revisar suscripciones» evidence) names it.
        val excluding = queries.filter { it.contains("'AURA_WEEKLY'") }.toList()
        assertTrue(excluding.size >= 6)
        for (q in excluding) {
            val bookmarkedOnly = q.contains("bookmarkedAt IS NOT NULL") && !q.contains("bookmarkedAt IS NOT NULL OR")
            assertTrue("missing 'AURA_RADAR' in:\n$q", bookmarkedOnly || q.contains("'AURA_RADAR'"))
        }
        assertTrue(excluding.any { it.contains("'AURA_RADAR'") })
        val route = kt("ui/newui/PlayerPlaylistRoute.kt").substringAfter("private val generatedIds = setOf(").substringBefore(")")
        assertTrue(route.contains("RadarPlaylist.PLAYLIST_ID"))
        assertTrue(kt("ui/newui/AuraGeneratedCover.kt").contains("|| id == RadarPlaylist.PLAYLIST_ID -> AuraCoverOrigin.Aura"))
    }
}
