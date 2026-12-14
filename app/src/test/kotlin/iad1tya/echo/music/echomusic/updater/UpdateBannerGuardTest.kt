package iad1tya.echo.music.echomusic.updater

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-14 («que se actualice estilo Levyra»): the floating update card, its install without the system confirmation
 * where Android allows it, the copy of the library before installing and the «Novedades» sheet after an update. Source pins
 * for what needs a device to run.
 */
class UpdateBannerGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun read(path: String) = File(root, path).also { assertTrue("$path moved", it.isFile) }.readText()
    private fun main(path: String) = read("app/src/main/kotlin/com/music/echo/$path")

    private val mainActivity by lazy { main("MainActivity.kt") }
    private val banner by lazy { main("echomusic/updater/UpdateBanner.kt") }
    private val installer by lazy { main("echomusic/updater/UpdateSessionInstaller.kt") }

    @Test
    fun `the start no longer jumps to the update screen, it offers the card`() {
        val check = mainActivity.substringAfter("runCatching { iad1tya.echo.music.echomusic.updater.reconcileStaleUpdateOffer(this@MainActivity) }")
            .substringBefore("DisposableEffect(Unit) {")
        assertFalse("no navigation to Ajustes ▸ Actualizaciones on start", check.contains("navigate(\"settings/update\")"))
        assertTrue(check.contains("if (isAvailable) offer = iad1tya.echo.music.echomusic.updater.UpdateOffer(tag, changelog, size, sizeBytes, apkUrl)"))
        assertTrue(check.contains("startupUpdateOffer = offer"))
        // Still skipped during the welcome, still notifies once per release.
        assertTrue(check.contains("if (welcomeWillShow || showWelcomeDialog) return@LaunchedEffect"))
        assertTrue(check.contains("if (tag != last) {"))
        // The notification tap still opens the update screen (an explicit tap).
        val deepLink = mainActivity.substringAfter("if (intent.getBooleanExtra(EXTRA_OPEN_UPDATE, false)) {").substringBefore("return\n")
        assertTrue(deepLink.contains("navController.navigate(\"settings/update\")"))
    }

    @Test
    fun `the card is hosted above the bars, under the menus, never over the welcome, the open player or the update screen`() {
        val host = mainActivity.substringAfter("iad1tya.echo.music.echomusic.updater.UpdateBannerHost(").substringBefore("BottomSheetPage(")
        assertTrue(host.contains("offer = startupUpdateOffer,"))
        assertTrue(host.contains("shown = !welcomeWillShow && !showWelcomeDialog && !inPipMode &&\n                            !playerBottomSheetState.isExpanded && currentRoute != \"update\","))
        assertTrue(host.contains("modifier = Modifier.align(Alignment.BottomCenter),"))
        assertTrue("menus compose after it (on top)", mainActivity.indexOf("UpdateBannerHost(") < mainActivity.indexOf("BottomSheetMenu(\n                        state = LocalMenuState.current"))
        // Clear of the mini player and the bar: the same inset the pages' last row uses.
        assertTrue(banner.contains(".windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))"))
        assertTrue("a wide window keeps a card, not a slab", banner.contains(".widthIn(max = AuraDialogMaxWidthDp.dp)"))
        // The floating windows' own glass.
        assertTrue(banner.contains("Modifier.background(AuraPalette.FloatingWindowPlate).floatingWindowGlass(hazeState)"))
    }

    @Test
    fun `the card follows the update screen's own download run, with no polling and nothing animating on its own`() {
        assertTrue(banner.contains("getWorkInfosForUniqueWorkLiveData(UpdateDownloadWorker.WORK_NAME)"))
        assertTrue("rows 121/452: only this release's run", banner.contains("infos.firstOrNull { it.tags.contains(wantedTag) }"))
        assertTrue(banner.contains("onDispose { liveData.removeObserver(observer) }"))
        // Row 121's enqueue, copied whole: KEEP this release's run, REPLACE a stale run of another release, tagged by version.
        assertTrue(banner.contains(".any { !it.state.isFinished && !it.tags.contains(versionTag) }"))
        assertTrue(banner.contains("if (pendingOtherVersion) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,"))
        assertTrue(banner.contains(".addTag(UpdateDownloadWorker.WORK_NAME)\n        .addTag(versionTag)"))
        // AGENTS rule 7.
        for (forbidden in listOf("rememberInfiniteTransition", "infiniteRepeatable", "while (true)", "delay(")) {
            assertFalse("$forbidden in the card", banner.contains(forbidden))
        }
        assertTrue("a determinate bar only", banner.contains("progress = { fraction },"))
        // Downloads only on «Actualizar».
        assertEquals(2, Regex("enqueueUpdateDownload\\(context, current\\)").findAll(banner).count())
    }

    @Test
    fun `the file is checked before any install session is opened, at the tap too`() {
        val install = banner.substringAfter("fun install(file: File, version: String, afterBackupFailure: Boolean) {")
            .substringBefore("fun startInstall(")
        val backup = install.indexOf("UpdateBackup.beforeInstall(context)")
        val gate = install.indexOf("ApkVersionInspector.installGate(context, file, version)")
        val session = install.indexOf("UpdateSessionInstaller.install(context, file, version)")
        assertTrue("backup, then the gate, then the session", backup in 0 until gate && gate < session)
        assertTrue(install.contains("UpdateApkFiles.InstallGate.INSTALL -> Unit"))
        // The finished file is checked as soon as the run names it, as on the update screen.
        assertTrue(banner.contains("fileCheck = when (withContext(Dispatchers.IO) { ApkVersionInspector.installGate(context, file, version) })"))
        // Row 217: an unreadable signature still installs (the system enforces it); the decision stays in UpdateApkFiles.
        assertFalse(installer.contains("ApkSignatureVerifier"))
        // Without the permission, the card asks for it instead of failing.
        assertTrue(banner.contains("if (!canInstallPackages(context)) {\n            step = UpdateBannerRules.Step.PERMISSION"))
    }

    @Test
    fun `the session asks for no confirmation on Android 12+, and its answers are handled`() {
        assertTrue(installer.contains("PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)"))
        assertTrue(installer.contains("setAppPackageName(ctx.packageName)"))
        assertTrue(installer.contains("if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {\n                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)"))
        assertTrue(installer.contains("PackageInstaller.STATUS_PENDING_USER_ACTION ->"))
        assertTrue(installer.contains("IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)"))
        assertTrue(installer.contains("PackageInstaller.STATUS_FAILURE_BLOCKED -> UpdateSessionInstaller.report(UpdateSessionInstaller.Result.Blocked)"))
        // Any other failure falls back to the system installer screen with the same file.
        assertTrue(banner.contains("is UpdateSessionInstaller.Result.Failed -> {"))
        assertTrue(banner.contains("openSystemInstaller(context, File(it.filePath))"))
        assertTrue(banner.contains("setDataAndType(uri, \"application/vnd.android.package-archive\")"))
    }

    @Test
    fun `the manifest declares the permission and a private receiver, and FOSS drops it like the install permission`() {
        val manifest = read("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("<uses-permission android:name=\"android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION\" />"))
        assertTrue(manifest.contains("<uses-permission android:name=\"android.permission.REQUEST_INSTALL_PACKAGES\" />"))
        assertTrue(manifest.contains("android:name=\".echomusic.updater.UpdateInstallReceiver\"\n            android:exported=\"false\" />"))
        val foss = read("app/src/foss/AndroidManifest.xml")
        assertTrue(foss.contains("<uses-permission android:name=\"android.permission.REQUEST_INSTALL_PACKAGES\" tools:node=\"remove\" />"))
        assertTrue(foss.contains("<uses-permission android:name=\"android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION\" tools:node=\"remove\" />"))
    }

    @Test
    fun `the copy before installing is the backup screen's own ZIP and never replaces a good copy with an empty one`() {
        val backup = main("echomusic/updater/UpdateBackup.kt")
        assertEquals(2, Regex("BackupRestoreViewModel\\.LibraryBackupZip\\.write\\(ctx, MusicDatabaseEntryPoint\\.get\\(ctx\\), ").findAll(backup).count())
        assertTrue(backup.contains("if (size == 0) {"))
        assertTrue(backup.contains("if (CrashHandler.isRestoring) return@withContext Outcome.SKIPPED"))
        // A failed copy still lets the user install, and says so.
        assertTrue(banner.contains("step = UpdateBannerRules.Step.BACKUP_FAILED"))
        assertTrue(banner.contains("Phase.BACKUP_FAILED -> listOf(Triple(R.string.update_card_postpone, true, onPostpone), Triple(R.string.update_card_install_anyway, false, onInstallAnyway))"))
    }

    @Test
    fun `postponing is stored per release, and the manual check ignores it`() {
        val keys = main("constants/PreferenceKeys.kt")
        assertTrue(keys.contains("val UpdatePostponedTagKey = stringPreferencesKey(\"update_postponed_tag\")"))
        assertTrue(keys.contains("val UpdatePostponedAtKey = longPreferencesKey(\"update_postponed_at\")"))
        assertTrue(banner.contains("UpdateBannerRules.isPostponed(offer.tag, postponedTag, postponedAt, System.currentTimeMillis())"))
        assertFalse("the update screen never reads the postponement", main("echomusic/updater/echomusicupdater.kt").contains("UpdatePostponed"))
        assertFalse(main("ui/screens/settings/UpdateSettings.kt").contains("UpdatePostponed"))
    }

    @Test
    fun `the Novedades sheet is owed only after an update, and the version key still advances once`() {
        val effect = mainActivity.substringAfter("LaunchedEffect(lastOpenedVersionCode) {").substringBefore("// The \"tutorial de último\" trigger")
        assertEquals("the key is written once on an update", 1, Regex("setLastOpenedVersionCode\\(BuildConfig\\.VERSION_CODE\\)").findAll(effect).count())
        val update = effect.substringAfter("} else if (lastOpenedVersionCode < BuildConfig.VERSION_CODE) {")
        assertTrue("read before the key advances", update.indexOf("whatsNewPending = true") in 0 until update.indexOf("setLastOpenedVersionCode(BuildConfig.VERSION_CODE)"))
        assertTrue(update.contains("UpdateBannerRules.whatsNewDue(lastOpenedVersionCode, BuildConfig.VERSION_CODE)"))
        assertTrue(mainActivity.contains("var whatsNewPending by rememberSaveable { mutableStateOf(false) }"))
        assertTrue(mainActivity.contains("if (whatsNewPending && !welcomeWillShow && !showWelcomeDialog && !policyNoticeOwed) {"))
        val sheet = main("echomusic/changelog/WhatsNewAfterUpdateSheet.kt")
        assertTrue("the changelog screen's cache and parser", sheet.contains("loadReleaseChangelog(context, \"v\${BuildConfig.VERSION_NAME}\")"))
        assertTrue(sheet.contains("if (loaded.isNullOrEmpty()) done() else sections = loaded"))
        val screen = main("echomusic/changelog/changelogscreen.kt")
        assertEquals("one parser for the screen and the sheet", 2, Regex("parseChangelogSections\\(changelogData\\.optJSONArray\\(\"changelog\"\\)\\)").findAll(screen).count())
    }

    @Test
    fun `logs carry phases, statuses and release tags only`() {
        for (src in listOf(banner, installer, main("echomusic/updater/UpdateBackup.kt"))) {
            val logs = Regex("Timber\\.tag\\([^)]*\\)\\.[iwe]\\(([^\\n]*)").findAll(src).map { it.groupValues[1] }.toList()
            assertTrue(logs.isNotEmpty())
            for (line in logs) {
                assertFalse("no path or URL in the log: $line", line.contains("absolutePath") || line.contains("Url") || line.contains("uri"))
            }
        }
    }
}
