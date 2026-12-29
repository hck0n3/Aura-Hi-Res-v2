package iad1tya.echo.music.utils

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.preferencesOf
import iad1tya.echo.music.constants.AccountChannelHandleKey
import iad1tya.echo.music.constants.AccountEmailKey
import iad1tya.echo.music.constants.AccountNameKey
import iad1tya.echo.music.constants.AudioQualityKey
import iad1tya.echo.music.constants.DarkModeKey
import iad1tya.echo.music.constants.DataSyncIdKey
import iad1tya.echo.music.constants.DislikedItemsKey
import iad1tya.echo.music.constants.ImportedPlaylistIdsKey
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.constants.LastFMSessionKey
import iad1tya.echo.music.constants.ListenBrainzTokenKey
import iad1tya.echo.music.constants.ListenTogetherSessionTokenKey
import iad1tya.echo.music.constants.OnboardingArtistsDoneKey
import iad1tya.echo.music.constants.OnboardingGenresKey
import iad1tya.echo.music.constants.PinnedPodcastsKey
import iad1tya.echo.music.constants.ProxyPasswordKey
import iad1tya.echo.music.constants.SpotifyLinkedPlaylistIdsKey
import iad1tya.echo.music.constants.UseLoginForBrowse
import iad1tya.echo.music.constants.VisitorDataKey
import iad1tya.echo.music.constants.WeeklyDiscoveryHistoryKey
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1316 (owner 2026-12-16: «que la aplicación me permita tener un modo invitado… como tener un perfil nuevo de Aura, para
 * no dañar mi algoritmo ni nada de mi cuenta, totalmente independiente y separado… se pueda cambiar desde el menú flotante que sale
 * al tocar el avatar»).
 */
class GuestProfileGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path moved: update this test", f.isFile)
        return f.readText()
    }

    // ── The database ──────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the guest has its own database file and the owner keeps song db`() {
        assertEquals("song.db", GuestProfile.dbNameFor(guest = false))
        assertEquals("song_guest.db", GuestProfile.dbNameFor(guest = true))
        val module = main("di/AppModule.kt")
        assertTrue(module.contains(".databaseBuilder(context, InternalDatabase::class.java, iad1tya.echo.music.utils.GuestProfile.dbName())"))
        assertFalse("no other builder Hilt injects", module.contains("InternalDatabase.DB_NAME)"))
        // The profile is read before anything is opened, and fixed for the process.
        val app = main("App.kt")
        val attach = app.substringAfter("override fun attachBaseContext(base: Context) {").substringBefore("\n    }\n")
        assertTrue(attach.indexOf("iad1tya.echo.music.utils.GuestProfile.init(base)") in 0 until attach.indexOf("super.attachBaseContext("))
        val profile = main("utils/GuestProfile.kt")
        assertTrue(profile.contains("var active: Boolean = false\n        private set"))
    }

    @Test
    fun `the learning stores are the profile's own`() {
        assertEquals("artist_style_memory", GuestProfile.prefsNameFor("artist_style_memory", guest = false))
        assertEquals("artist_style_memory__guest", GuestProfile.prefsNameFor("artist_style_memory", guest = true))
        for (path in listOf(
            "reco/ArtistStyleMemory.kt", "reco/ArtistLanguageMemory.kt", "reco/SeedArtistStudy.kt", "playback/PendingLikeDownloads.kt",
            "reco/SongGraphCache.kt",
        )) {
            assertTrue(path, main(path).contains("getSharedPreferences(iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE)"))
        }
        assertEquals(2, Regex("""GuestProfile\.prefsName\(PREFS\)""").findAll(main("reco/ContinuationSkipMemory.kt")).count())
        assertTrue(main("feature/radio/RadioStore.kt").contains("GuestProfile.prefsName(PREFERENCES)"))
        // Row 1444: the songs taken out of a list «Solo de Aura» (row 1440) are the profile's own too.
        assertTrue(main("utils/PlaylistLocalRemovals.kt").contains("context.applicationContext.getSharedPreferences(GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE)"))
        assertTrue(main("reco/QuickSkipLog.kt").contains("File(iad1tya.echo.music.utils.GuestProfile.dir(context.applicationContext.filesDir), FILE_NAME)"))
        assertTrue(main("utils/AccountPush.kt").contains("File(GuestProfile.dir(it.noBackupFilesDir), FILE_NAME)"))
        // The saved queue, player state and no-repeat memory: every one of the service's files goes through the profile's folder.
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("private val profileFilesDir: java.io.File get() = iad1tya.echo.music.utils.GuestProfile.dir(filesDir)"))
        assertFalse("no saved file left in the owner's folder", Regex("""(?<!profile)[fF]ilesDir\.resolve\(""").containsMatchIn(service))
        assertTrue(main("cloud/RcloneConfigStore.kt").contains("File(context.noBackupFilesDir, DIR).let(iad1tya.echo.music.utils.GuestProfile::dir)"))
    }

    /** Row 2351: «Tu sonido de hoy» came with the owner's artist into every guest, so each one opened on the same page. */
    @Test
    fun `every guest starts from zero, with nothing of the owner's Inicio or of the last guest`() {
        val hero = main("ui/newui/AuraHomeHero.kt")
        val day = Regex("""AuraHomeHeroDayKey = stringPreferencesKey\("([^"]+)"\)""").find(hero)!!.groupValues[1]
        val dayKey = androidx.datastore.preferences.core.stringPreferencesKey(day)
        val guest = GuestProfile.guestCopyOf(
            preferencesOf(
                dayKey to "{\"day\":1,\"id\":\"UCowner\"}",
                iad1tya.echo.music.constants.OwnAutoListsKey to "x",
                iad1tya.echo.music.constants.PodcastSpeedsKey to "x",
                iad1tya.echo.music.spotifyimport.SpotifyLikedImportLedger.keyOf("a") to setOf("x"),
                iad1tya.echo.music.utils.ImportFollowsAccounts.awaitingKeyOf("a") to setOf("x"),
            ),
        )
        assertEquals("only what a guest always gets", 1, guest.asMap().size)
        assertNull("the day's artist is the owner's", guest[dayKey])
        assertNull(guest[iad1tya.echo.music.constants.OwnAutoListsKey])
        assertNull(guest[iad1tya.echo.music.constants.PodcastSpeedsKey])
        // What discardGuestData deletes: the guest's folder and the guest's preferences.
        assertTrue(main("playlistimport/MusicRequestHistory.kt").contains("GuestProfile.dir(context.applicationContext.filesDir), FILE_NAME)"))
        assertTrue(main("viewmodels/SeasonalHomeViewModel.kt").contains("File(File(iad1tya.echo.music.utils.GuestProfile.dir(context.filesDir), \"discovery\")"))
        assertTrue(main("ui/tv/TvHomeScreen.kt").contains("GuestProfile.prefsName(\"tv_home_backdrop\")"))
        assertTrue(hero.contains("GuestProfile.prefsName(FILE)"))
    }

    // ── Settings and the account ─────────────────────────────────────────────────────────────────

    @Test
    fun `the guest settings are their own file and start without the account, credentials or taste`() {
        val store = main("utils/DataStore.kt")
        assertTrue("the owner's file keeps its name", Regex("preferencesDataStore\\(\\s*name\\s*=\\s*\"settings\"").containsMatchIn(store))
        assertTrue(store.contains("preferencesDataStore(name = GuestProfile.GUEST_SETTINGS)"))
        assertTrue(store.contains("!GuestProfile.active -> applicationContext.rawSettingsDataStore"))

        // The names in NOT_COPIED are the real keys' names.
        val dropped = listOf<Preferences.Key<*>>(
            InnerTubeCookieKey, VisitorDataKey, DataSyncIdKey, AccountNameKey, AccountEmailKey, AccountChannelHandleKey, UseLoginForBrowse,
            LastFMSessionKey, ListenBrainzTokenKey, ListenTogetherSessionTokenKey, SpotifyLinkedPlaylistIdsKey, ImportedPlaylistIdsKey,
            DislikedItemsKey, OnboardingGenresKey, OnboardingArtistsDoneKey, WeeklyDiscoveryHistoryKey, PinnedPodcastsKey,
            iad1tya.echo.music.constants.LibraryPinsKey, iad1tya.echo.music.utils.SavedExternalListsKey,
            iad1tya.echo.music.backup.AutoBackupEnabledKey, iad1tya.echo.music.devicesync.DeviceSyncCodeKey,
            iad1tya.echo.music.utils.ImportFollowsAccounts.OwnerKey,
        )
        dropped.forEach { assertTrue(it.name, it.name in GuestProfile.NOT_COPIED) }
        // Every encrypted credential but the proxy's password (a network setting the guest still needs to play).
        (sensitiveKeyNamesForTest() - ProxyPasswordKey.name).forEach { assertTrue(it, it in GuestProfile.NOT_COPIED) }

        val owner = preferencesOf(
            InnerTubeCookieKey to "SAPISID=abc; SID=def",
            VisitorDataKey to "v",
            AccountEmailKey to "owner@example.com",
            LastFMSessionKey to "s",
            DislikedItemsKey to "x",
            DarkModeKey to "ON",
            AudioQualityKey to "HIGH",
        )
        val guest = GuestProfile.guestCopyOf(owner)
        assertNull("no account cookie in the guest", guest[InnerTubeCookieKey])
        assertNull(guest[VisitorDataKey])
        assertNull(guest[AccountEmailKey])
        assertNull(guest[LastFMSessionKey])
        assertNull(guest[DislikedItemsKey])
        assertEquals("the sound and the look stay as the owner has them", "ON", guest[DarkModeKey])
        assertEquals("HIGH", guest[AudioQualityKey])
        assertEquals("the owner's copy is not changed", "SAPISID=abc; SID=def", owner[InnerTubeCookieKey])
        // Row 1352: a like as the guest does not fill the shared download cache (the setting is on by default).
        assertEquals(false, guest[iad1tya.echo.music.constants.AutoDownloadOnLikeKey])
    }

    @Test
    fun `the guest never removes the owner's downloads and its own leave at the owner's next start`() {
        val service = main("playback/ExoDownloadService.kt")
        assertTrue(service.contains("return super.onStartCommand(guestFiltered(intent), flags, startId)"))
        assertTrue(service.contains("private fun guestMayRemove(id: String): Boolean = !GuestProfile.active || id in GuestProfile.guestDownloadIds(this)"))
        val filter = service.substringAfter("private fun guestFiltered(intent: Intent?): Intent? {")
        assertTrue(filter.contains("if (id == null || guestMayRemove(id)) return intent"))
        assertTrue(filter.contains("DownloadService.ACTION_REMOVE_ALL_DOWNLOADS -> GuestProfile.guestDownloadIds(this).forEach { downloadManager.removeDownload(it) }"))
        assertTrue(filter.contains("return Intent(intent).setAction(DownloadService.ACTION_INIT)"))
        assertTrue(filter.contains("if (id != null) downloadUtil.noteGuestDownload(id)"))
        val cancel = service.substringAfter("REMOVE_ALL_PENDING_DOWNLOADS) {").substringBefore("return super.onStartCommand")
        assertTrue(cancel.contains("guestMayRemove(download.request.id)"))
        val util = main("playback/DownloadUtil.kt")
        assertTrue(util.contains("if (iad1tya.echo.music.utils.GuestProfile.active && songId !in downloads.value &&"))
        assertEquals("before both adoptions", 2, Regex("""noteGuestDownload\(songId\)""").findAll(util).count())
        val init = util.substringAfter("downloads.value = result")
        assertTrue(init.indexOf("GuestProfile.takeGuestDownloads(context)") in 0 until init.indexOf("OfflineIntegrity.run("))
        assertTrue(init.indexOf("database.setDownloadedFlag(it, false)") > init.indexOf("OfflineIntegrity.run("))
        val profile = main("utils/GuestProfile.kt").substringAfter("fun takeGuestDownloads(context: Context): Set<String> {")
        assertTrue("owner profile only", profile.contains("if (active) return emptySet()"))
    }

    @Test
    fun `no account cookie is applied in the guest profile, whoever sets one`() {
        val youTube = File(root, "innertube/src/main/kotlin/com/music/innertube/YouTube.kt").readText()
        assertTrue(youTube.contains("var signedOutOnly: Boolean = false"))
        val cookie = youTube.substringAfter("    var cookie: String?").substringBefore("    var proxy: Proxy?")
        assertTrue(cookie.contains("val applied = if (signedOutOnly) null else value"))
        assertTrue(cookie.contains("innerTube.cookie = applied"))
        assertTrue(cookie.contains("NewPipeExtractor.setTokens(applied)"))
        assertFalse(cookie.contains("innerTube.cookie = value"))
        assertTrue(youTube.contains("innerTube.dataSyncId = if (signedOutOnly) null else value"))
        val app = main("App.kt")
        val onCreate = app.substringAfter("override fun onCreate() {")
        assertTrue(onCreate.indexOf("YouTube.signedOutOnly = true") in 0 until onCreate.indexOf("dataStore.data"))
        assertTrue(onCreate.contains("if (iad1tya.echo.music.utils.GuestProfile.active) {\n            YouTube.signedOutOnly = true"))
    }

    @Test
    fun `scrobbling, device sync, automatic backup, restore and the release radar do nothing for the guest`() {
        val scrobble = main("utils/ScrobbleManager.kt")
        assertTrue(scrobble.contains("private fun lastFmActive() = !GuestProfile.active && "))
        assertTrue(scrobble.contains("private fun listenBrainzActive() = !GuestProfile.active && "))
        val sync = main("devicesync/DeviceSyncEngine.kt").substringAfter("val (groupId, by) = when {").substringBefore("normalized != null ->")
        assertTrue("never paired as the guest", sync.contains("iad1tya.echo.music.utils.GuestProfile.active -> null to DeviceSyncHub.PairedBy.None"))
        val backup = main("backup/AutoBackupWorker.kt").substringAfter("override suspend fun doWork()").substringBefore("runLock.withLock")
        assertTrue(backup.contains("if (iad1tya.echo.music.utils.GuestProfile.active) return@withContext Result.success()"))
        val restore = main("viewmodels/BackupRestoreViewModel.kt").substringAfter("fun restore(context: Context, uri: Uri) {").substringBefore("viewModelScope.launch")
        assertTrue(restore.contains("if (iad1tya.echo.music.utils.GuestProfile.active) {"))
        assertTrue(restore.contains("return"))
        val radar = main("releaseradar/ReleaseRadarWorker.kt").substringAfter("private suspend fun runLocked()").substringBefore("val database")
        assertTrue(radar.contains("if (iad1tya.echo.music.utils.GuestProfile.active) return@withContext true"))
        val list = main("releaseradar/RadarPlaylist.kt").substringAfter("private suspend fun build(context: Context) {").substringBefore("val database")
        assertTrue(list.contains("if (iad1tya.echo.music.utils.GuestProfile.active) return"))
        // Row 1351: no copy before an update as the guest (it would land in, and rotate, the owner's backup folder).
        val update = main("echomusic/updater/UpdateBackup.kt").substringAfter("suspend fun beforeInstall(context: Context)").substringBefore("MusicDatabaseEntryPoint")
        assertTrue(update.contains("if (iad1tya.echo.music.utils.GuestProfile.active) return@withContext Outcome.SKIPPED"))
    }

    @Test
    fun `the guest never signs in with the WebView's Google session`() {
        // Row 1353: every «Iniciar sesión» (avatar, Cuentas, sincronización, suscripciones, migración, enlace con la TV) opens
        // the "login" route; as the guest it only says so and goes back.
        val route = main("ui/screens/NavigationBuilder.kt").substringAfter("composable(\"login\") {").substringBefore("composable(\"spotify_login\")")
        assertTrue(route.indexOf("if (iad1tya.echo.music.utils.GuestProfile.active) {") in 0 until route.indexOf("YouTubeLoginActivity::class.java"))
        val activity = main("ui/screens/YouTubeLoginActivity.kt").substringAfter("override fun onCreate(savedInstanceState: Bundle?) {")
        assertTrue(activity.indexOf("if (iad1tya.echo.music.utils.GuestProfile.active) {") in 0 until activity.indexOf("val background"))
        val complete = main("ui/screens/LoginScreen.kt").substringAfter("internal fun completeLogin(")
        assertTrue(complete.indexOf("if (iad1tya.echo.music.utils.GuestProfile.active) {") in 0 until complete.indexOf("prefs[InnerTubeCookieKey] = cookie"))
    }

    @Test
    fun `the language the guest picks never becomes the owner's`() {
        // Row 1354: the app_prefs mirror read in attachBaseContext has a key per profile.
        assertTrue(main("utils/Utils.kt").contains("fun appLanguageMirrorKey(): String = GuestProfile.prefsName(\"app_language\")"))
        assertTrue(main("App.kt").contains(".putString(iad1tya.echo.music.utils.appLanguageMirrorKey(), appLanguage"))
        assertTrue(main("ui/screens/settings/ContentSettings.kt").contains(".putString(iad1tya.echo.music.utils.appLanguageMirrorKey(), it).commit()"))
        assertFalse(main("App.kt").contains(".putString(\"app_language\""))
        assertTrue(main("utils/GuestProfile.kt").contains("remove(prefsNameFor(\"app_language\", guest = true))"))
    }

    // ── Switching ─────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `switching stops playback, starts a fresh guest, saves the choice and restarts, and never touches the licence`() {
        val profile = main("utils/GuestProfile.kt")
        val switch = profile.substringAfter("fun switchTo(context: Context, guest: Boolean, remember: Boolean = false) {")
        val stop = switch.indexOf("app.stopService(Intent(app, MusicService::class.java))")
        val discard = switch.indexOf("discardGuestData(app)")
        val seed = switch.indexOf("app.seedGuestSettings(remember)")
        val save = switch.indexOf("putBoolean(KEY_ACTIVE, guest).commit()")
        val restart = switch.indexOf("exitProcess(0)")
        assertTrue(stop in 0 until discard && discard < seed && seed < save && save < restart)
        // Leftovers go only in the owner's profile, where the guest's files are not open.
        assertTrue(profile.substringAfter("fun discardGuestData(context: Context) {").contains("if (active) return"))
        val app = main("App.kt").substringAfter("override fun onCreate() {")
        assertTrue(app.contains("} else {\n            applicationScope.launch(Dispatchers.IO) { iad1tya.echo.music.utils.GuestProfile.discardGuestData(this@App) }"))
        // The licence has its own preferences and is never gated, reset or read here.
        assertFalse(profile.lowercase().contains("license."))
        assertFalse(profile.contains("LicenseManager"))
        assertFalse("jr_license" in GuestProfile.NOT_COPIED)
    }

    /** Row 2352 (owner 2026-12-29: «que el modo invitado pregunte si quiere acceder al modo invitado con memoria o sin memoria»). */
    @Test
    fun `entering asks for the guest with memory or without, and each has its own files`() {
        assertEquals("song_guest_memory.db", GuestProfile.dbNameFor(guest = true, remembers = true))
        assertEquals("the owner's, whatever the last guest was", "song.db", GuestProfile.dbNameFor(guest = false, remembers = true))
        assertEquals("artist_genres__guest_memory", GuestProfile.prefsNameFor("artist_genres", guest = true, remembers = true))
        assertEquals("artist_genres", GuestProfile.prefsNameFor("artist_genres", guest = false, remembers = true))
        val profile = main("utils/GuestProfile.kt")
        assertTrue(profile.contains("File(base, if (remembers) MEMORY_DIR else GUEST_DIR)"))
        assertTrue(main("utils/DataStore.kt").contains("GuestProfile.remembers -> applicationContext.rawMemoryGuestSettingsDataStore"))

        // What the exit and the owner's start delete never reaches the guest with memory.
        val discard = profile.substringAfter("fun discardGuestData(context: Context) {").substringBefore("\n    }\n")
        assertFalse(discard.contains("MEMORY_"))
        assertFalse("artist_genres__guest_memory.xml".endsWith("${GuestProfile.GUEST_PREFS_SUFFIX}.xml"))
        val switch = profile.substringAfter("fun switchTo(context: Context, guest: Boolean, remember: Boolean = false) {")
        val done = androidx.datastore.preferences.core.booleanPreferencesKey("a_one_time_change_done")
        val back = GuestProfile.guestCopyOf(
            preferencesOf(done to true, DarkModeKey to "ON", AccountEmailKey to "owner@example.com"),
            own = preferencesOf(DarkModeKey to "OFF", VisitorDataKey to "guest"),
        )
        assertEquals("theirs stay", "OFF", back[DarkModeKey])
        assertEquals("guest", back[VisitorDataKey])
        assertEquals("not run again over the EQ files both profiles use", true, back[done])
        assertNull(back[AccountEmailKey])
        assertTrue(main("utils/DataStore.kt").contains("GuestProfile.guestCopyOf(owner, if (remember) it else null)"))
        assertTrue(main("cloud/CloudArtStore.kt").contains("File(iad1tya.echo.music.utils.GuestProfile.dir(context.filesDir), DIR)"))
        assertTrue(switch.contains("putBoolean(KEY_REMEMBERS, guest && remember)"))

        val dialog = main("ui/component/GuestModeDialog.kt")
        assertTrue(dialog.contains("ActionLog.tap(ActionId.SETDLG_GUEST_MEMORY)\n                    enter(true)"))
        assertTrue(dialog.contains("ActionLog.tap(ActionId.SETDLG_GUEST_NO_MEMORY)\n                    enter(false)"))
        assertTrue(dialog.contains("if (GuestProfile.remembers) R.string.guest_dialog_exit_body_memory else R.string.guest_dialog_exit_body"))

        // Like the other guest's, its files never go to Google's backup.
        for (xml in listOf("backup_rules.xml" to 1, "data_extraction_rules.xml" to 2)) {
            val rules = File(root, "app/src/main/res/xml/${xml.first}").readText()
            for (path in listOf("datastore/settings_guest_memory.preferences_pb", "./guest_memory", "song_guest_memory.db", "song_graph__guest_memory.xml")) {
                assertEquals("${xml.first} $path", xml.second, Regex.fromLiteral("path=\"$path\"").findAll(rules).count())
            }
        }
    }

    @Test
    fun `the avatar menu offers the guest mode and its exit, with a confirmation, and the top bar shows it`() {
        val sheet = main("ui/screens/SettingDialoge.kt")
        assertTrue(sheet.contains("if (askGuestSwitch) iad1tya.echo.music.ui.component.GuestModeConfirmDialog(onDismiss = { askGuestSwitch = false })"))
        assertTrue(sheet.contains("val onGuestMode: () -> Unit = { ActionLog.tap(ActionId.SETDLG_GUEST_MODE); askGuestSwitch = true }"))
        // Both bodies (the classic list, also on the TV, and the phone's «C · Dial»).
        assertEquals(2, Regex("""title = \{ Text\(stringResource\(if \(guest\) R\.string\.guest_mode_exit else R\.string\.guest_mode\)\) \}""").findAll(sheet).count())
        assertEquals(2, Regex("""onClick = onGuestMode,""").findAll(sheet).count())
        assertTrue("never signed in as the guest", sheet.contains("!guest && innerTubeCookie.isNotEmpty()"))
        assertTrue("no «Iniciar sesión» for the guest", sheet.contains("} else if (!guest) {") && sheet.contains("if (!isLoggedIn && !guest) {"))
        assertTrue("the header says it", sheet.contains("val line = if (guest) stringResource(R.string.guest_mode)"))
        val dialog = main("ui/component/GuestModeDialog.kt")
        assertTrue(dialog.contains("AuraAlertDialog("))
        assertTrue(dialog.contains("GuestProfile.switchTo(context, guest = false)"))
        assertTrue("the confirmation says the guest's data goes on exit", dialog.contains("R.string.guest_dialog_exit_body") && dialog.contains("R.string.guest_dialog_enter_body"))
        val es = File(root, "app/src/main/res/values-es/guest_strings.xml").readText()
        assertTrue("…in the owner's language too", es.contains("se borra todo al salir") && es.contains("se borrará"))
        val bar = main("ui/newui/AuraShell.kt").substringAfter("if (showAccount) {")
        assertTrue(bar.indexOf("if (iad1tya.echo.music.utils.GuestProfile.active) {") in 0 until bar.indexOf("text = stringResource(R.string.guest_badge),"))
        // Row 2357: «Invitado» offers the way out, on the phone and on the TV.
        assertTrue(bar.contains("onClick = { ActionLog.tap(ActionId.NAV_TOPBAR_GUEST); askLeave = true },"))
        assertTrue(bar.contains("if (askLeave) iad1tya.echo.music.ui.component.GuestModeConfirmDialog(onDismiss = { askLeave = false })"))
        val tvBar = main("ui/tv/TvShell.kt").substringAfter("internal fun TvTopBar(")
        assertTrue(tvBar.contains("TvBarPill(R.string.guest_badge, onClick = { ActionLog.tap(ActionId.TV_TOPBAR_GUEST); askLeave = true })"))
        assertTrue(tvBar.contains("if (askLeave) TvWindowSkin { GuestModeConfirmDialog(onDismiss = { askLeave = false }) }"))
    }
}
