package iad1tya.echo.music.utils

import iad1tya.echo.music.releaseradar.ReleaseAlerts
import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry rows 2031 and 2032 — Aura's own notices live on the account photo (dot, capsule, list on top of its menu), are
 * temporary, and every notice, Android's or Aura's, opens exactly what it announces.
 */
class AuraNoticesGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val now = 1_800_000_000_000L
    private fun notice(id: String, at: Long = now, route: String = "stats") =
        AuraNotice(id = id, kind = AuraNotice.Kind.WEEK, title = "t$id", body = "b", route = route, at = at)

    @Test
    fun `they never pile up, one per id, five at most, a day at most`() {
        var list = emptyList<AuraNotice>()
        repeat(8) { list = AuraNoticeRules.add(list, notice("n$it"), now + it) }
        assertEquals(listOf("n7", "n6", "n5", "n4", "n3"), list.map { it.id })
        val again = AuraNoticeRules.add(list.map { it.copy(seen = true, announced = true) }, notice("n5"), now + 20)
        assertEquals("n5", again.first().id)
        assertFalse("a renewed notice lights the dot again", again.first().seen)
        assertEquals(1, again.count { it.id == "n5" })
        assertEquals(emptyList<AuraNotice>(), AuraNoticeRules.alive(listOf(notice("old", now - TemporaryNotices.LIFETIME_MS)), now))
        assertEquals(1, AuraNoticeRules.alive(listOf(notice("fresh", now - TemporaryNotices.LIFETIME_MS + 1)), now).size)
        assertEquals("a small clock correction loses none", 1, AuraNoticeRules.alive(listOf(notice("ahead", now + 60_000L)), now).size)
        assertEquals("a clock set back never keeps one for ever", 0, AuraNoticeRules.alive(listOf(notice("future", now + AuraNoticeRules.CLOCK_SLACK_MS + 1)), now).size)
    }

    @Test
    fun `the stored list comes back the same and a broken line is dropped`() {
        val list = listOf(notice("a").copy(image = "https://x/y", seen = true), notice("b").copy(title = "one\ttwo\nthree", announced = true))
        val back = AuraNoticeRules.decode(AuraNoticeRules.encode(list))
        assertEquals(list[0], back[0])
        assertEquals(list[1].copy(title = "one two three"), back[1])
        assertEquals(emptyList<AuraNotice>(), AuraNoticeRules.decode("garbage\n1\tNOPE\t0\t0\ta\tb\tc\td\te\n"))
        assertEquals(emptyList<AuraNotice>(), AuraNoticeRules.decode(""))
    }

    private fun release(id: String, artist: String, artistId: String = "UC$artist", album: String = "MPREb_$id", daysAgo: Long = 0) =
        ReleaseAlerts.Candidate(id, artistId, artist, "T$id", LocalDate.of(2026, 12, 22).minusDays(daysAgo), false, false, album, "cover$id")

    @Test
    fun `a release notice opens the release, several of one artist the artist, several artists the radar`() {
        assertEquals("album/MPREb_1", ReleaseAlerts.tapRoute(listOf(release("1", "A"))))
        assertEquals("artist/UCA", ReleaseAlerts.tapRoute(listOf(release("1", "A"), release("2", "A"))))
        assertEquals("one record of two artists", "album/X", ReleaseAlerts.tapRoute(listOf(release("1", "A", album = "X"), release("2", "B", album = "X"))))
        assertEquals("release_radar", ReleaseAlerts.tapRoute(listOf(release("1", "A"), release("2", "B"))))
        assertEquals("artist/UCA", ReleaseAlerts.tapRoute(listOf(release("1", "A", album = ""))))
        assertEquals("album/MPREb_2", ReleaseAlerts.tapRoute(listOf(release("1", "A", artistId = "", daysAgo = 3), release("2", "A", artistId = ""))))
        assertEquals("nothing usable never leaves the tap dead", "release_radar", ReleaseAlerts.tapRoute(listOf(release("1", "A", artistId = "a/b", album = "a?b"))))
        assertEquals("cover1", ReleaseAlerts.cover(listOf(release("1", "A", daysAgo = 2), release("2", "B")), "A"))
    }

    @Test
    fun `only known screens can be asked for`() {
        listOf("settings/update", "release_radar", "settings/spotify_import", "library", "stats", "settings/cloud", "album/MPREb_1", "artist/UC-_1")
            .forEach { assertTrue(it, NotificationTapIntents.isAllowed(it)) }
        listOf(null, "", "login", "artist/", "artist/a/b", "artist/a?b=c", "album/x y").forEach { assertFalse("$it", NotificationTapIntents.isAllowed(it)) }
        val nav = main("ui/screens/NavigationBuilder.kt")
        listOf("\"settings/cloud\"", "\"settings/update\"", "\"settings/spotify_import").forEach { assertTrue(it, nav.contains(it)) }
    }

    @Test
    fun `a tapped notice waits for the graph and brings its screen to the front`() {
        val activity = main("MainActivity.kt")
        val opener = activity.substringAfter("noticeRoute.collect { target ->").substringBefore("noticeRoute.compareAndSet(target, null)")
        val steps = listOf(
            "navController.currentBackStackEntryFlow.first()",
            "clearWayForNotice()",
            "if (sheetForNotice.anchor == iad1tya.echo.music.ui.component.expandedAnchor) sheetForNotice.collapseAfterNavigate()",
            "navController.navigateToReentryTarget(target)",
        ).map { opener.indexOf(it) }
        assertTrue("$steps", steps.all { it >= 0 } && steps == steps.sorted())
        val tap = activity.substringAfter("if (intent.action == ACTION_OPEN_ROUTE) {").substringBefore("if (intent.action == ACTION_SEARCH")
        assertTrue(tap.contains("noticeRoute.value = target"))
        assertTrue("only its own notice leaves the list", tap.contains("AuraNotices.remove(applicationContext, noticeId)"))
        assertTrue("a fold makes a new sheet state", activity.contains("val sheetForNotice by androidx.compose.runtime.rememberUpdatedState(playerBottomSheetState)"))
        val clear = activity.substringAfter("val clearWayForNotice = {").substringBefore("LaunchedEffect(")
        listOf("showSettingDialoge = false", "menuForNotice.dismiss()", "pageForNotice.dismiss()").forEach { assertTrue(it, clear.contains(it)) }
        val inApp = activity.substringAfter("val openNotice:").substringBefore("// ONE-SHOT")
        assertTrue(inApp.contains("updateTaps.value += 1"))
        assertTrue(inApp.contains("NotificationTapIntents.isAllowed(notice.route)"))
    }

    @Test
    fun `another app cannot take a notice out nor ask for a postponed update`() {
        val activity = main("MainActivity.kt")
        val update = activity.substringAfter("if (intent.getBooleanExtra(EXTRA_OPEN_UPDATE, false)) {").substringBefore("// A notification tap: go to")
        val check = update.indexOf("if (!iad1tya.echo.music.utils.NotificationTapIntents.isOwn(this, intent)) {")
        assertTrue(check >= 0 && check < update.indexOf("updateTaps.value += 1") && check < update.indexOf("AuraNotices.remove("))
        assertTrue(activity.contains("intent.getStringExtra(EXTRA_NOTICE_ID)?.takeIf { iad1tya.echo.music.utils.NotificationTapIntents.isOwn(this, intent) }"))
        // The key and the notices stay on this phone, and the key leaves the intent once read.
        mapOf("backup_rules" to 1, "data_extraction_rules" to 2).forEach { (file, times) ->
            val rules = File(root, "app/src/main/res/xml/$file.xml").readText()
            listOf("notice_taps.xml", "aura_notices.xml", "aura_notices__guest.xml").forEach {
                assertEquals("$file $it", times, Regex.fromLiteral("path=\"$it\"").findAll(rules).count())
            }
        }
        assertTrue(main("utils/NotificationTapIntents.kt").contains("intent.removeExtra(MainActivity.EXTRA_TAP_KEY)"))
        assertTrue(activity.substringAfter("override fun onStart() {").contains("NotificationTapIntents.warmUp(applicationContext)"))
        // Every update notice of Aura's carries the key.
        listOf("MainActivity.kt", "echomusic/updater/UpdateCheckWorker.kt").forEach {
            assertTrue(it, Regex("""putExtra\((MainActivity\.)?EXTRA_OPEN_UPDATE, true\)\s+iad1tya\.echo\.music\.utils\.NotificationTapIntents\.sign\(""").containsMatchIn(main(it)))
        }
        assertTrue(main("utils/NotificationTapIntents.kt").contains("PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE"))
        val inApp = activity.substringAfter("val openNotice:").substringBefore("// ONE-SHOT")
        assertTrue("its Android notice goes too", inApp.contains(".cancel(iad1tya.echo.music.echomusic.updater.UPDATE_NOTIFICATION_ID)"))
    }

    @Test
    fun `an update tap shows the card now, even postponed, and never ends in nothing`() {
        val check = main("MainActivity.kt").substringAfter("LaunchedEffect(updateTap) {").substringBefore("startupUpdateOffer = offer")
        assertTrue(check.contains("it.remove(iad1tya.echo.music.constants.UpdatePostponedTagKey)"))
        assertTrue(check.contains("if (sheetForNotice.anchor == iad1tya.echo.music.ui.component.expandedAnchor) sheetForNotice.collapseSoft()"))
        assertTrue(check.contains("clearWayForNotice()"))
        assertTrue("it outlives the welcome", check.contains("snapshotFlow { welcomeUp }.first { !it }"))
        assertTrue(check.contains("if (!tapped && !getAutoUpdateCheckSetting(this@MainActivity)) return@LaunchedEffect"))
        assertTrue(check.contains("if (tapped) noticeRoute.value = iad1tya.echo.music.utils.NotificationTapIntents.ROUTE_UPDATE"))
    }

    @Test
    fun `every notice of Aura reaches the photo too, with where its tap goes`() {
        mapOf(
            "releaseradar/ReleaseAlertWorker.kt" to 2,
            "stats/WeeklySummaryWorker.kt" to 1,
            "echomusic/updater/UpdateCheckWorker.kt" to 1,
            "echomusic/updater/UpdateSessionInstaller.kt" to 1,
            "spotifyimport/SpotifyImportManager.kt" to 1,
            "MainActivity.kt" to 1,
        ).forEach { (path, count) -> assertEquals(path, count, Regex("""AuraNotices\.post\(""").findAll(main(path)).count()) }
        assertTrue(main("stats/WeeklySummaryWorker.kt").substringAfter("AuraNotices.post(").contains("route = NotificationTapIntents.ROUTE_STATS"))
        // The notices that only tell a progress land somewhere as well.
        listOf("utils/YtmSyncWorker.kt", "utils/SubscriptionCleanupWorker.kt").forEach { assertTrue(it, main(it).contains(".setContentIntent(NotificationTapIntents.open(ctx, ")) }
        assertTrue(main("cloud/CloudIndexKeepAlive.kt").contains("NotificationTapIntents.ROUTE_CLOUD"))
        // The guest has a list of their own, and nothing of it is logged.
        val store = main("utils/AuraNotices.kt")
        assertTrue(store.contains("getSharedPreferences(GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE)"))
        assertFalse(store.contains("Timber"))
    }

    @Test
    fun `the dot, the capsule and the list are wired, and the menu keeps all it had`() {
        val shell = main("ui/newui/AuraShell.kt")
        assertEquals("photo and cog", 2, Regex("""if \(unseen\) AuraNoticeDot\(""").findAll(shell).count())
        assertTrue(shell.contains("if (unseen) stringResource(R.string.notices_account_new, it) else it"))
        val sheet = main("ui/screens/SettingDialoge.kt")
        assertEquals("both menus", 2, Regex("""newui\.AuraNoticesSection\(""").findAll(sheet).count())
        val dial = sheet.substringAfter("private fun SettingDialogeDialBody(")
        assertTrue(dial.indexOf("SettingDialogeDialHeader(") < dial.indexOf("AuraNoticesSection("))
        assertTrue(dial.indexOf("AuraNoticesSection(") < dial.indexOf("R.string.playback_rescue_row_title"))
        val activity = main("MainActivity.kt")
        assertTrue(activity.contains("onOpenNotice = openNotice,"))
        val capsule = activity.substringAfter("AuraNoticeCapsuleHost(").substringBefore("BottomSheetPage(")
        listOf("!welcomeWillShow", "!inPipMode", "!tvShell", "!showSettingDialoge", "(capsuleBesidePane || !playerBottomSheetState.isExpanded)", "\"ambient_mode\"")
            .forEach { assertTrue(it, capsule.contains(it)) }
        val ui = main("ui/newui/AuraNoticesUi.kt")
        assertTrue("opening the menu turns the dot off", ui.substringAfter("fun AuraNoticesSection(").contains("AuraNotices.markSeen(context)"))
        assertTrue(ui.contains("if (items.isEmpty()) return"))
        assertTrue("a removed notice's capsule never comes back", ui.contains("visible = visible && shown && items.any { it.id == current?.id }"))
        assertTrue(ui.contains("SwipeToDismissBox("))
        assertTrue(ui.contains("AuraNotices.clear(context)"))
        assertFalse("no loop that keeps running", ui.contains("while ("))
        assertTrue(activity.substringAfter("override fun onStart() {").substringBefore("\n    }\n").contains("AuraNotices.refresh(applicationContext)"))
    }
}
