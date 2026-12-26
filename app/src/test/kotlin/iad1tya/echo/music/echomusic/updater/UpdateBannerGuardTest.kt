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

    // Every anchor must exist: a missing one would otherwise widen the slice to the whole file and the pin would pass blindly.
    private fun String.after(anchor: String): String {
        assertTrue("anchor moved: $anchor", contains(anchor))
        return substringAfter(anchor)
    }

    private fun String.before(anchor: String): String {
        assertTrue("anchor moved: $anchor", contains(anchor))
        return substringBefore(anchor)
    }

    private val mainActivity by lazy { main("MainActivity.kt") }
    private val banner by lazy { main("echomusic/updater/UpdateBanner.kt") }
    private val installer by lazy { main("echomusic/updater/UpdateSessionInstaller.kt") }

    @Test
    fun `the start no longer jumps to the update screen, it offers the card`() {
        val check = mainActivity.after("runCatching { iad1tya.echo.music.echomusic.updater.reconcileStaleUpdateOffer(this@MainActivity) }")
            .before("DisposableEffect(Unit) {")
        assertTrue(check.contains("if (isAvailable) offer = iad1tya.echo.music.echomusic.updater.UpdateOffer(tag, changelog, size, sizeBytes, apkUrl)"))
        // Row 1244 review (M7): the card only where the build may ask to install packages; FOSS keeps the update screen.
        val offerOrScreen = check.after("if (iad1tya.echo.music.echomusic.updater.UpdateSessionInstaller.canInstallInPlace(this@MainActivity)) {")
        assertTrue(offerOrScreen.startsWith("\n                        startupUpdateOffer = offer\n                    } else {\n                        runCatching { navController.navigate(\"settings/update\") { launchSingleTop = true } }"))
        assertEquals("the screen opens on start only in that fallback", 1, Regex("navigate\\(\"settings/update\"\\)").findAll(check).count())
        assertTrue(installer.contains("info.requestedPermissions?.contains(Manifest.permission.REQUEST_INSTALL_PACKAGES) == true"))
        // Still skipped during the welcome, still notifies once per release.
        assertTrue(check.contains("if (welcomeWillShow || showWelcomeDialog) return@LaunchedEffect"))
        assertTrue(check.contains("if (tag != last) {"))
        // Owner 2026-12-16: the notification tap no longer opens the update screen (the card handles it); only the FOSS
        // fallback that cannot install in place still does.
        val deepLink = mainActivity.after("if (intent.getBooleanExtra(EXTRA_OPEN_UPDATE, false)) {").before("// A notification tap: go to")
        assertTrue(deepLink.contains("if (!iad1tya.echo.music.echomusic.updater.UpdateSessionInstaller.canInstallInPlace(this)) {\n                noticeRoute.value = iad1tya.echo.music.utils.NotificationTapIntents.ROUTE_UPDATE\n            } else {\n                updateTaps.value += 1"))
    }

    @Test
    fun `the card is hosted above the bars, under the menus, never over the welcome, the open player or the update screen`() {
        val host = mainActivity.after("iad1tya.echo.music.echomusic.updater.UpdateBannerHost(").before("BottomSheetPage(")
        assertTrue(host.contains("offer = startupUpdateOffer,"))
        assertTrue(host.contains("shown = !welcomeWillShow && !showWelcomeDialog && !inPipMode && !inOnboarding &&\n                            !playerBottomSheetState.isExpanded && currentRoute != \"update\" &&"))
        // Row 1244 review (D3): the screens that own the whole window, the same list as navBarShown (ambient mode: rule 7).
        assertTrue(host.contains("currentRoute != \"ambient_mode\" && currentRoute != \"login\" && currentRoute != \"spotify_login\" &&\n                            currentRoute?.startsWith(\"wrapped/\") != true,"))
        assertTrue(host.contains("modifier = Modifier.align(Alignment.BottomCenter).then(underFullScreenPage),"))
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
        for (forbidden in listOf("rememberInfiniteTransition", "infiniteRepeatable", "while (true)")) {
            assertFalse("$forbidden in the card", banner.contains(forbidden))
        }
        // The one wait: once per return to the app while «Instalando…» has no answer (row 1244 review, D1), never a loop;
        // tenth review: the same single wait when the card shows again (a confirmation not opened while it was hidden).
        assertEquals(2, Regex("delay\\(").findAll(banner).count())
        assertEquals(2, Regex("kotlinx\\.coroutines\\.delay\\(UpdateBannerRules\\.INSTALL_STALL_MS\\)").findAll(banner).count())
        assertTrue(banner.contains("kotlinx.coroutines.delay(UpdateBannerRules.INSTALL_STALL_MS)"))
        assertTrue("a determinate bar only", banner.contains("progress = { fraction },"))
        // Downloads only on «Actualizar».
        assertEquals(2, Regex("enqueueUpdateDownload\\(context, current\\)").findAll(banner).count())
    }

    @Test
    fun `the file is checked before any install session is opened, at the tap too`() {
        val install = banner.after("fun install(file: File, version: String, skipBackup: Boolean) {")
            .before("fun startInstall(")
        val backup = install.indexOf("UpdateBackup.beforeInstall(context)")
        val gate = install.indexOf("ApkVersionInspector.installGate(context, file, version)")
        val session = install.indexOf("UpdateSessionInstaller.install(context, file, version, waiting)")
        assertTrue("backup, then the gate, then the session", backup in 0 until gate && gate < session)
        // Sixth review of row 1244: an install that may still be going on is found BEFORE the copy (no ZIP per impatient tap).
        val running = install.indexOf("if (withContext(Dispatchers.IO) { UpdateSessionInstaller.runningSession(context, waiting) } != -1) {")
        assertTrue("the running-install check comes before the copy", running in 0 until backup)
        assertTrue(install.after("UpdateSessionInstaller.runningSession(context, waiting) } != -1) {").before("if (!skipBackup && !reuse) {")
            .contains("alreadyInstalling(context)\n                step = UpdateBannerRules.Step.NONE\n                return@launch"))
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
        assertTrue(installer.contains("PackageInstaller.STATUS_FAILURE_BLOCKED -> UpdateSessionInstaller.report(UpdateSessionInstaller.Result.Blocked(session))"))
        // Row 1244 (third review): every answer names its session, and the card acts only on the one it waits for.
        assertTrue(installer.contains(".putExtra(EXTRA_SESSION, sessionId)"))
        assertTrue(installer.contains("currentSessionId = sessionId\n                session.commit(pending.intentSender)"))
        assertTrue(banner.contains("if (!UpdateBannerRules.resultApplies(result.sessionId, UpdateSessionInstaller.currentSessionId)) return@collect"))
        // Any other failure falls back to the system installer screen with the same file.
        assertTrue(banner.contains("is UpdateSessionInstaller.Result.Failed -> {"))
        assertTrue(banner.contains("openSystemInstaller(context, File(it.filePath))"))
        // Sixth review of row 1244: only while the card is on screen — postponed or hidden, the installer never pops up.
        // Ninth review: a session that could not even be opened (-1) falls back under the same rule.
        val noSession = banner.after("if (sessionId == -1) {").before("} else if (sessionId == UpdateSessionInstaller.ALREADY_INSTALLING) {")
        assertTrue(noSession.contains("val resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)"))
        assertTrue(noSession.contains("if (UpdateBannerRules.openInstallerOnFailure(cardVisible, resumed)) {\n                    openSystemInstaller(context, file)\n                } else {\n                    // Tenth review: not silently — «Falló la actualización» once the card is in front again.\n                    failureNoticeOwed = true"))
        assertEquals("every system-installer fallback goes through the rule", 2, Regex("openInstallerOnFailure\\(cardVisible, resumed\\)").findAll(banner).count())
        assertEquals(3, Regex("openSystemInstaller\\(").findAll(banner).count())
        assertTrue(banner.after("is UpdateSessionInstaller.Result.Failed -> {").before("openSystemInstaller(context, File(it.filePath))")
            .contains("if (UpdateBannerRules.openInstallerOnFailure(cardVisible, resumed)) {"))
        // Seventh review: and with Aura in front, read at the moment of the failure.
        assertTrue(banner.after("is UpdateSessionInstaller.Result.Failed -> {").before("UpdateBannerRules.openInstallerOnFailure(cardVisible, resumed)")
            .contains("val resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)"))
        assertTrue(banner.contains("val cardVisible by androidx.compose.runtime.rememberUpdatedState(offer != null && shown && !postponed)"))
        assertTrue(banner.contains("visible = offer != null && shown && !postponed,"))
        assertTrue(banner.contains("setDataAndType(uri, \"application/vnd.android.package-archive\")"))
    }

    @Test
    fun `an install with no answer never stays on Instalando, and a new one abandons the pending session`() {
        val resume = banner.after("if (event == Lifecycle.Event.ON_RESUME && step == UpdateBannerRules.Step.INSTALLING) {")
            .before("lifecycleOwner.lifecycle.addObserver(observer)")
        // Row 1244 (third review): stalled only if Android asked for a confirmation and that session still waits — not on the
        // clock alone (a confirmed install of a big APK takes longer than any wait).
        assertTrue(resume.contains("val progress = withContext(Dispatchers.IO) { UpdateSessionInstaller.sessionProgress(context, sessionId) }"))
        assertTrue(resume.contains("if (UpdateBannerRules.installStalled(awaitingUser, sessionMoved, progress)) {\n                        step = UpdateBannerRules.Step.STALLED"))
        val pending = banner.after("is UpdateSessionInstaller.Result.PendingUser -> {").before("is UpdateSessionInstaller.Result.Aborted ->")
        assertTrue(pending.contains("awaitingUser = true\n                    sessionMoved = false\n                    checkMoved()"))
        // Seventh review: Android 12's parsed state is read from the system when the answer arrives (not from callbacks that
        // may come late), and movement is judged per session by the pure rule; a repeated 0.9 alone never moves it.
        assertTrue(pending.indexOf("UpdateSessionInstaller.sessionProgress(context, result.sessionId)") in 0 until pending.indexOf("awaitingUser = true"))
        assertTrue(pending.contains("watch.parsedAtPending = progress != null && UpdateBannerRules.installing(progress)"))
        assertTrue(banner.contains("if (UpdateBannerRules.sessionMovedAfterConfirm(watch.installingPublishes, parsed, watch.reactivated)) {"))
        assertTrue(banner.contains("if (UpdateBannerRules.installing(progress)) watch.installingPublishes += 1"))
        assertTrue(banner.contains("if (!active) watch.wentInactive = true else if (watch.wentInactive) watch.reactivated = true"))
        assertFalse("no callback moves the session by itself", banner.contains("moved()"))
        // Fourth review: the wait is Aura's time on screen (cancelled on pause, decides only while resumed), a session that
        // moves on brings «Instalando…» back, and a session the system is installing is never abandoned.
        assertTrue(banner.contains("if (event == Lifecycle.Event.ON_PAUSE) {\n                UpdateSessionInstaller.cardInFront = false\n                resumedNow = false\n                stallCheck?.cancel()"))
        assertTrue(resume.contains("if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch"))
        assertTrue(banner.contains("sessionMoved = true\n            if (step == UpdateBannerRules.Step.STALLED) step = UpdateBannerRules.Step.INSTALLING"))
        assertTrue(installer.contains("if (mayAbandon(ctx, old, waitingForUser, now)) {\n                runCatching { installer.abandonSession(old.sessionId) }"))
        assertTrue(installer.contains("if (!abandonOwnSessions(ctx, waitingForUser)) {"))
        // Sixth review: the running-install check before the copy uses the same rule, and the age bound is the system's own
        // longest verifier wait, measured from the commit marker of THAT session.
        assertTrue(installer.contains("val running = ownSessions(ctx).firstOrNull { !mayAbandon(ctx, it, waitingForUser, now) }?.sessionId ?: -1"))
        // Seventh review: staleness from build, boot count and elapsedRealtime (never the wall clock for a marked session),
        // and Android 12/12L only as the version that waits for the user after parsing.
        assertTrue(installer.contains("stale = UpdateBannerRules.sessionStale(mark, now, createdAgo, PackageManager.MAXIMUM_VERIFICATION_TIMEOUT),"))
        assertTrue(installer.contains("val mark = if (marker.getInt(MARKER_SESSION, -1) == old.sessionId) {"))
        assertTrue(installer.contains("waitsParsed = Build.VERSION.SDK_INT == Build.VERSION_CODES.S || Build.VERSION.SDK_INT == Build.VERSION_CODES.S_V2,"))
        assertTrue(installer.contains("elapsedMs = android.os.SystemClock.elapsedRealtime(),"))
        assertTrue(installer.contains("android.provider.Settings.Global.getInt(ctx.contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1)"))
        assertTrue(installer.contains(".putInt(MARKER_VERSION_CODE, mark.versionCode).putInt(MARKER_BOOT, mark.boot).putLong(MARKER_ELAPSED, mark.elapsedMs)"))
        // The new build's receiver clears only its own keys: the session's mark outlives the update.
        val replaced = installer.after("class UpdateReplacedReceiver : BroadcastReceiver() {")
        assertTrue(replaced.contains("prefs.edit().remove(UpdateSessionInstaller.MARKER_TARGET).remove(UpdateSessionInstaller.MARKER_AT).apply()"))
        assertFalse(replaced.contains(".clear()"))
        assertTrue(installer.contains(".putInt(MARKER_SESSION, sessionId).remove(MARKER_HELD).commit()"))
        // The session Android asked to confirm and that did not move is passed down, read BEFORE install() resets the flags.
        assertTrue(banner.contains("if (awaitingUser && !sessionMoved) UpdateSessionInstaller.currentSessionId else -1"))
        val installFn = banner.after("fun install(file: File, version: String, skipBackup: Boolean) {")
        assertTrue(installFn.indexOf("val waiting = waitingSession(awaitingUser, sessionMoved)") in 0 until installFn.indexOf("awaitingUser = false"))
        // Fifth review: an install already running never leaves the card on «Instalando…» without a way out, and that
        // session's own answer still counts.
        val afterSession = banner.after("val sessionId = withContext(Dispatchers.IO) { UpdateSessionInstaller.install(context, file, version, waiting) }")
        assertTrue(afterSession.contains("} else if (sessionId == UpdateSessionInstaller.ALREADY_INSTALLING) {"))
        assertTrue(afterSession.after("} else if (sessionId == UpdateSessionInstaller.ALREADY_INSTALLING) {").before("alreadyInstalling(context)").contains("step = UpdateBannerRules.Step.NONE"))
        assertTrue(banner.after("private fun alreadyInstalling(context: Context) {").contains("R.string.update_card_already_installing"))
        assertTrue(installer.contains("currentSessionId = installing\n        return installing == -1"))
        assertTrue(banner.contains("installer.registerSessionCallback(callback, android.os.Handler(android.os.Looper.getMainLooper()))"))
        assertTrue(banner.contains("onDispose { runCatching { installer.unregisterSessionCallback(callback) } }"))
        assertTrue(banner.contains("Phase.READY, Phase.INSTALL_STALLED -> listOf(Triple(R.string.update_card_postpone, true, onPostpone), Triple(R.string.install, false, onInstall))"))
        val install = installer.after("fun install(context: Context, apk: File, version: String, waitingForUser: Int = -1): Int {")
        assertTrue("old sessions go before a new one", install.indexOf("abandonOwnSessions(ctx, waitingForUser)") in 0 until install.indexOf("installer.createSession(params)"))
        // A second tap never starts another install while one is alive; «Posponer» gives a waiting session back.
        assertTrue(banner.contains("if (installJob?.isActive == true) return"))
        assertTrue(banner.contains("installJob = lifecycleOwner.lifecycleScope.launch {"))
        val postpone = banner.after("onPostpone = {").before("onCancel = {")
        assertTrue(postpone.contains("UpdateSessionInstaller.abandonOwnSessions(context, waiting)"))
    }

    @Test
    fun `nothing of the install shows over another screen or app, and a finished copy is not written twice`() {
        // Tenth review of row 1244: after the copy (seconds) and before any session is created or committed, the card must
        // still be on screen with Aura in front; otherwise back to «Instalar» with the copy kept.
        val install = banner.after("fun install(file: File, version: String, skipBackup: Boolean) {").before("fun startInstall(")
        val front = install.indexOf("if (!UpdateBannerRules.cardInFront(cardVisible, frontNow)) {")
        assertTrue("checked after the copy and the file check, before the session",
            install.indexOf("ApkVersionInspector.installGate(context, file, version)") in 0 until front &&
                front < install.indexOf("UpdateSessionInstaller.install(context, file, version, waiting)"))
        assertTrue(install.contains("val frontNow = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)\n            if (!UpdateBannerRules.cardInFront(cardVisible, frontNow)) {\n                step = UpdateBannerRules.Step.NONE"))
        assertTrue(install.after("if (!UpdateBannerRules.cardInFront(cardVisible, frontNow)) {").before("val sessionId =").contains("return@launch"))
        // The receiver opens Android's confirmation only with the card in front; otherwise it does not open it (the session
        // waits with no window, the card is told Android asked, and «La instalación no terminó» offers «Instalar», which
        // replaces that session).
        val pending = installer.after("PackageInstaller.STATUS_PENDING_USER_ACTION -> {").before("PackageInstaller.STATUS_SUCCESS ->")
        val hold = pending.indexOf("if (!UpdateSessionInstaller.cardInFront) {")
        assertTrue("decided before any activity is started", hold in 0 until pending.indexOf("context.startActivity("))
        assertTrue(pending.after("if (!UpdateSessionInstaller.cardInFront) {").before("val confirm =")
            .contains("UpdateSessionInstaller.report(UpdateSessionInstaller.Result.PendingUser(session))\n                    return"))
        assertEquals(1, Regex("startActivity\\(").findAll(installer).count())
        assertTrue(installer.contains("@Volatile\n    var cardInFront: Boolean = false"))
        // Published by the card from its visibility and Aura's own resumed state; cleared when the card leaves composition.
        // Eleventh review: written at once by the lifecycle observer (false on ON_PAUSE, before Aura may stop and its frames
        // with it), and by the effect with Aura's state read at that moment, never a value from an earlier frame.
        assertTrue(banner.contains("if (event == Lifecycle.Event.ON_RESUME) {\n                resumedNow = true\n                UpdateSessionInstaller.cardInFront = UpdateBannerRules.cardInFront(cardVisible, resumed = true)"))
        assertTrue(banner.contains("val inFront = UpdateBannerRules.cardInFront(cardVisible, lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))\n        UpdateSessionInstaller.cardInFront = inFront"))
        assertEquals(4, Regex("UpdateSessionInstaller\\.cardInFront = ").findAll(banner).count())
        assertTrue(banner.contains("DisposableEffect(Unit) { onDispose { UpdateSessionInstaller.cardInFront = false } }"))
        // A confirmation not opened while the card was hidden with Aura in front gets the single stall check when it shows again.
        val shown = banner.after("LaunchedEffect(cardVisible) {").before("val phase = UpdateBannerRules.phaseOf(")
        assertTrue(shown.contains("if (!cardVisible || step != UpdateBannerRules.Step.INSTALLING || !awaitingUser) return@LaunchedEffect"))
        assertTrue(shown.contains("if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !cardVisible) return@LaunchedEffect"))
        assertTrue(shown.contains("if (UpdateBannerRules.installStalled(awaitingUser, sessionMoved, progress)) step = UpdateBannerRules.Step.STALLED"))
        // Fix 5: a verified copy of this same release is reused by the next tap, and a failure not shown is shown later.
        // Eleventh review: a copy (verified or not, its complete part stays with it) is reused only for a few minutes and
        // only while it is still there; set in one place.
        assertTrue(install.contains("UpdateBackup.Outcome.WRITTEN, UpdateBackup.Outcome.WRITTEN_UNVERIFIED -> {\n                        backupDoneFor = version\n                        backupDoneAt = android.os.SystemClock.elapsedRealtime()"))
        assertTrue(install.contains("val reuse = !skipBackup &&\n                UpdateBannerRules.reuseBackup(backupDoneFor, version, backupDoneAt, android.os.SystemClock.elapsedRealtime()) &&\n                UpdateBackup.lastCopyStillThere()"))
        assertEquals(1, Regex("backupDoneFor = ").findAll(banner).count())
        val backup = main("echomusic/updater/UpdateBackup.kt")
        assertTrue("a copy of an earlier call is never taken for this one", backup.contains("if (CrashHandler.isRestoring) return@withContext Outcome.RESTORING\n        lastCopy = null"))
        assertTrue(backup.contains("{ used.exists(copy) }"))
        assertTrue(backup.contains("{ mediaStoreHas(ctx, copy) }"))
        // Eleventh review: re-read right before the commit (writing the APK takes a moment): abandoned, nothing installs.
        val session = installer.after("fun install(context: Context, apk: File, version: String, waitingForUser: Int = -1): Int {")
        val recheck = session.indexOf("if (!cardInFront) {")
        assertTrue(recheck in session.indexOf("session.fsync(out)") until session.indexOf("session.commit(pending.intentSender)"))
        assertTrue(recheck < session.indexOf(".putInt(MARKER_SESSION, sessionId)"))
        assertTrue(session.after("if (!cardInFront) {").before("val mark = markNow(ctx)").contains("runCatching { session.abandon() }"))
        assertTrue(session.after("if (!cardInFront) {").before("val mark = markNow(ctx)").contains("return NOT_IN_FRONT"))
        assertTrue(install.contains("} else if (sessionId == UpdateSessionInstaller.NOT_IN_FRONT) {\n                // Eleventh review"))
        // Eleventh review: a confirmation not opened is marked, so after a restart the next «Instalar» frees that session
        // (Android 12 keeps it at 0.9, where nothing else would) instead of «Android tiene pendiente…» with no window.
        assertTrue(pending.after("if (!UpdateSessionInstaller.cardInFront) {").before("UpdateSessionInstaller.report(")
            .contains(".putInt(UpdateSessionInstaller.MARKER_HELD, session).commit()"))
        assertTrue(installer.contains("|| marker.getInt(MARKER_HELD, -1) == old.sessionId,"))
        assertTrue(installer.contains(".putInt(MARKER_SESSION, sessionId).remove(MARKER_HELD).commit()"))
        assertTrue(banner.contains("if (failureNoticeOwed && inFront) {\n            failureNoticeOwed = false\n            android.widget.Toast.makeText(context, R.string.update_failed, android.widget.Toast.LENGTH_LONG).show()"))
    }

    @Test
    fun `after a silent install the new build tells the user, without opening anything by itself`() {
        val manifest = read("app/src/main/AndroidManifest.xml")
        assertTrue(manifest.contains("android:name=\".echomusic.updater.UpdateReplacedReceiver\"\n            android:exported=\"false\">\n            <intent-filter>\n                <action android:name=\"android.intent.action.MY_PACKAGE_REPLACED\" />"))
        val receiver = installer.after("class UpdateReplacedReceiver : BroadcastReceiver() {")
        assertTrue("only after the card's own install", receiver.contains("if (at <= 0L || age !in 0L until UpdateSessionInstaller.MARKER_WINDOW_MS) return"))
        assertTrue(receiver.contains("Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED"))
        assertTrue(receiver.contains("NotificationManagerCompat.from(context).notify(UPDATED_NOTIFICATION_ID, notification)"))
        assertFalse("no activity started from the background", receiver.contains("startActivity("))
        // Row 1244 (third review): «…te avisará al terminar» only when that notice can be shown.
        assertTrue(banner.contains("stringResource(if (notifies) R.string.update_card_close_notify else R.string.update_card_close_plain)"))
        assertTrue(installer.contains("if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return@runCatching false"))
        assertTrue(installer.contains("channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE"))
        // The marker is on disk before the commit (the process may die right after it).
        val install = installer.after("fun install(context: Context, apk: File, version: String, waitingForUser: Int = -1): Int {")
        assertTrue(install.indexOf(".putInt(MARKER_SESSION, sessionId).remove(MARKER_HELD).commit()") in 0 until install.indexOf("session.commit(pending.intentSender)"))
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
        // SAF, MediaStore, Android 8–9: one export each (seventh review: a provider that cannot rename gets the finished bytes
        // copied, never a second export of the library).
        assertEquals(3, Regex("BackupRestoreViewModel\\.LibraryBackupZip\\.write\\(ctx, MusicDatabaseEntryPoint\\.get\\(ctx\\), ").findAll(backup).count())
        // Sixth review of row 1244: a copy cut short by Android closing Aura is never named like a finished one. Tenth review:
        // the whole write-and-rotate of the SAF folder and Android 8–9's folder is UpdateBackupFlow.write, run for real by
        // UpdateBackupFlowTest; the adapters only list, create, export, rename, copy, measure and delete.
        val flow = main("echomusic/updater/UpdateBackupFlow.kt")
        assertTrue(flow.contains("val part = folder.create(UpdateBannerRules.partialBackupName(name)) ?: return Result(null, false)"))
        assertEquals("both folders go through the tested flow, in one call", 1, Regex("UpdateBackupFlow\\.write\\(").findAll(backup).count())
        assertTrue(backup.contains("val target: UpdateBackupFlow.Folder? = folder?.let { SafFolder(ctx, it) }\n            ?: if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) legacyFolder(ctx) else null"))
        assertTrue(backup.contains("return FileFolder(ctx, File(base, PUBLIC_SUBDIR))"))
        assertFalse("no rotation outside the flow but MediaStore's", backup.contains("copyCheck("))
        // Ninth/tenth review: the complete `.part` goes only after a size-verified copy, and older copies only then; after an
        // unverified or failed copy no finished copy and not that `.part` (the rule gets verified = false and keeps them).
        assertTrue(flow.contains("UpdateBannerRules.copyCheck(folder.copy(part, target), folder.size(part))"))
        assertEquals("the part is deleted on the verified path and after a failed export only", 2, Regex("folder\\.delete\\(part\\)").findAll(flow).count())
        assertTrue(flow.after("UpdateBannerRules.CopyCheck.VERIFIED -> {").before("UpdateBannerRules.CopyCheck.UNVERIFIED -> {").contains("folder.delete(part)"))
        assertTrue(flow.after("UpdateBannerRules.CopyCheck.UNVERIFIED -> {").before("UpdateBannerRules.CopyCheck.FAILED -> {")
            .contains("result = Result(target, verified = false)\n                    kept = setOfNotNull(target, part)"))
        assertTrue(flow.after("UpdateBannerRules.CopyCheck.FAILED -> {").before("val keep = result.copy ?: part")
            .contains("result = Result(null, verified = false)\n                    kept = setOf(part)"))
        // Eighth review (row 1176): no file is judged by reading it (its content or its tail) before deciding what to delete.
        // Twelfth review: only names and the sizes the folder reports decide (keep five, the largest and the last full copy),
        // the same rule in the SAF folder, MediaStore and Android 8–9's folder; the library's size no longer decides any.
        for (source in listOf(backup, flow)) {
            assertFalse(source.contains("FileChannel"))
            assertFalse(source.contains("readTail"))
            assertFalse(source.contains("incomplete"))
        }
        assertTrue(backup.contains("sizes[c.getString(1)] = if (c.isNull(2)) 0L else c.getLong(2)"))
        assertTrue(flow.contains("val files = folder.names().associateWith { if (UpdateBannerRules.backupStamp(it) != null) folder.size(it) else 0L }"))
        assertTrue("no rotation of finished copies after a failed one", flow.contains("UpdateBannerRules.backupsToDelete(files, keep, anchor, kept, finished = result.copy != null, biggest = biggest)"))
        assertEquals("rotation as the automatic copies", "const val BACKUP_KEEP = iad1tya.echo.music.backup.AutoBackupPolicy.KEEP",
            Regex("const val BACKUP_KEEP = [^\\n]+").find(main("echomusic/updater/UpdateBannerRules.kt"))!!.value)
        for (source in listOf(backup, flow)) assertFalse(source.contains("shrunk, verified"))
        // UTC names: a clock change never makes a newer copy look older.
        assertTrue(backup.contains("UpdateBannerRules.backupFileName(LocalDateTime.now(ZoneOffset.UTC).format(STAMP))"))
        assertTrue(backup.contains("LibraryBackupZip.write(ctx, MusicDatabaseEntryPoint.get(ctx), Uri.fromFile(File(dir, name)))"))
        // Ninth review: Android 8–9 — a failed rename after a finished ZIP keeps the temporary file (no delete on that path):
        // the rename gives null and the flow copies, keeping the part unless the copy is verified.
        assertTrue(backup.contains("if (runCatching { File(dir, from).renameTo(File(dir, to)) }.getOrDefault(false)) to else null"))
        assertTrue(backup.contains("put(MediaStore.Downloads.IS_PENDING, 1)"))
        assertTrue(backup.contains("if (size == 0) {"))
        // Row 19: never while a restore copies song.db; the card then does not install.
        assertTrue(backup.contains("if (CrashHandler.isRestoring) return@withContext Outcome.RESTORING"))
        assertTrue(banner.contains("UpdateBackup.Outcome.RESTORING -> {\n                        step = UpdateBannerRules.Step.NONE"))
        // Row 1244 (third review): checked before EVERY install, also those that skip the copy.
        val install = banner.after("fun install(file: File, version: String, skipBackup: Boolean) {")
        assertTrue(install.indexOf("if (UpdateBackup.restoreRunning()) {") in 0 until install.indexOf("if (!skipBackup && !reuse) {"))
        // Android 8–9 without storage access: Aura's own Downloads folder, not a copy that fails on every update; kept out of
        // Android's own backup (fourth review), and the card names the real folder.
        assertTrue(backup.contains("ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return null"))
        assertTrue(backup.contains("const val PUBLIC_SUBDIR = \"Aura\""))
        assertEquals(1, Regex("domain=\"external\"\\s+path=\"Download/Aura\" />").findAll(read("app/src/main/res/xml/backup_rules.xml")).count())
        assertEquals(2, Regex("domain=\"external\"\\s+path=\"Download/Aura\" />").findAll(read("app/src/main/res/xml/data_extraction_rules.xml")).count())
        assertTrue(banner.contains("stringResource(R.string.update_card_copy_app_folder, context.packageName)"))
        for (strings in listOf("app/src/main/res/values/updater_strings.xml", "app/src/main/res/values-es/updater_strings.xml")) {
            assertTrue(strings, read(strings).contains("Android/data/%1\$s/files/Download/Aura"))
        }
        // Row 1244 review (D2): where «Importar desde archivo local» reaches it (the auto-backup folder or Downloads/Aura), never
        // the app's private storage, which is also kept out of Android's own backup.
        assertTrue(backup.contains("put(MediaStore.Downloads.RELATIVE_PATH, relativePath)"))
        assertFalse(backup.contains("File(ctx.filesDir, \"update_backup\")\n        if"))
        for (rules in listOf("app/src/main/res/xml/backup_rules.xml", "app/src/main/res/xml/data_extraction_rules.xml")) {
            val xml = read(rules)
            assertTrue(rules, xml.contains("path=\"./update_backup\" />"))
            assertTrue(rules, xml.contains("path=\"update_install_marker.xml\" />"))
        }
        // Row 1176: a shrunk library never becomes the new reference. Tenth review: the last full copy's name is remembered,
        // and only a copy of a library that did not shrink replaces size and name.
        assertTrue(backup.contains("val shrunk = UpdateBannerRules.libraryShrunk(size, prefs[UpdateBackupLastSizeKey] ?: 0)"))
        // Thirteenth review: and an unverified one (a provider with no sizes), through the tested rule.
        assertTrue(backup.contains("val reference = UpdateBannerRules.becomesReference(result.copy, shrunk)"))
        assertTrue(backup.contains("if (reference) {\n                        it[UpdateBackupLastSizeKey] = size\n                        it[UpdateBackupAnchorKey] = result.copy"))
        // Fourteenth review: the largest library's copy is remembered apart and protected in every folder.
        assertTrue(backup.contains("val newBiggest = UpdateBannerRules.becomesBiggest(result.copy, size, biggestSize)"))
        assertTrue(backup.contains("if (newBiggest) {\n                        it[UpdateBackupLargestSizeKey] = size\n                        it[UpdateBackupLargestNameKey] = result.copy"))
        assertTrue(backup.contains("target != null -> UpdateBackupFlow.write(target, name, anchor, biggest)"))
        assertTrue(backup.contains("UpdateBannerRules.backupsToDelete(sizes, keep, anchor, biggest = biggest)"))
        // Fourteenth review: a settings failure (disk full right after the ZIP) never crashes Aura before installing.
        assertEquals("one settings write", 1, Regex("ctx\\.dataStore\\.edit \\{").findAll(backup).count())
        val save = backup.after("if ((reference || newBiggest) && result.copy != null) {").before("result.copy?.let { copy ->")
        assertTrue(save.indexOf("try {") in 0 until save.indexOf("ctx.dataStore.edit {"))
        assertTrue(save.contains("} catch (e: kotlinx.coroutines.CancellationException) {\n                throw e\n            } catch (e: java.io.IOException) {"))
        val read = backup.after("val prefs = try {").before("val shrunk = ")
        assertTrue(read.contains("} catch (e: java.io.IOException) {") && read.contains("return@withContext Outcome.FAILED"))
        assertFalse(backup.contains("UpdateBackupShrunkCopyKey"))
        assertEquals(1, Regex("it\\[UpdateBackupLastSizeKey\\] = ").findAll(backup).count())
        assertEquals(1, Regex("it\\[UpdateBackupAnchorKey\\] = ").findAll(backup).count())
        assertTrue(backup.contains("val anchor = prefs[UpdateBackupAnchorKey]?.takeIf { it.isNotBlank() }"))
        assertTrue(read("app/src/main/kotlin/com/music/echo/constants/PreferenceKeys.kt").contains("val UpdateBackupAnchorKey = stringPreferencesKey(\"update_backup_anchor\")"))
        assertTrue(backup.contains("result.copy == null -> Outcome.FAILED\n            result.verified -> Outcome.WRITTEN\n            else -> Outcome.WRITTEN_UNVERIFIED"))
        // A failed copy still lets the user install, and says so.
        assertTrue(banner.contains("step = UpdateBannerRules.Step.BACKUP_FAILED"))
        assertTrue(banner.contains("Phase.BACKUP_FAILED -> listOf(\n                    Triple(R.string.update_card_postpone, true, onPostpone),\n                    Triple(R.string.retry, false, onInstall),\n                    Triple(R.string.update_card_install_anyway, true, onInstallAnyway),"))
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
        val effect = mainActivity.after("LaunchedEffect(lastOpenedVersionCode) {").before("// The \"tutorial de último\" trigger")
        assertEquals("the key is written once on an update", 1, Regex("setLastOpenedVersionCode\\(BuildConfig\\.VERSION_CODE\\)").findAll(effect).count())
        val update = effect.after("} else if (lastOpenedVersionCode < BuildConfig.VERSION_CODE) {")
        assertTrue("read before the key advances", update.indexOf("setWhatsNewPendingCode(BuildConfig.VERSION_CODE)") in 0 until update.indexOf("setLastOpenedVersionCode(BuildConfig.VERSION_CODE)"))
        assertTrue(update.contains("UpdateBannerRules.whatsNewDue(lastOpenedVersionCode, BuildConfig.VERSION_CODE)"))
        // Row 1244 review (M8): stored, so an offline first start keeps it owed; cleared only once shown.
        assertTrue(read("app/src/main/kotlin/com/music/echo/constants/PreferenceKeys.kt").contains("val WhatsNewPendingCodeKey = intPreferencesKey(\"whats_new_pending_code\")"))
        assertTrue(mainActivity.contains("UpdateBannerRules.whatsNewShow(whatsNewPendingCode, BuildConfig.VERSION_CODE) &&\n                        !whatsNewSkippedThisRun && !welcomeWillShow && !showWelcomeDialog && !policyNoticeOwed"))
        assertTrue(mainActivity.contains("onDone = { setWhatsNewPendingCode(0) },\n                            onUnavailable = { whatsNewSkippedThisRun = true },"))
        assertTrue(mainActivity.contains("UpdateBannerRules.whatsNewStale(whatsNewPendingCode, BuildConfig.VERSION_CODE)) {\n                        setWhatsNewPendingCode(0)"))
        val sheet = main("echomusic/changelog/WhatsNewAfterUpdateSheet.kt")
        assertTrue("the changelog screen's cache and parser", sheet.contains("loadReleaseChangelog(context, \"v\${BuildConfig.VERSION_NAME}\")"))
        assertTrue(sheet.contains("loaded == null -> unavailable()\n            loaded.isEmpty() -> done()"))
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
