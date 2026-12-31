package iad1tya.echo.music.echomusic.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.UpdatePostponedAtKey
import iad1tya.echo.music.constants.UpdatePostponedTagKey
import iad1tya.echo.music.echomusic.updater.UpdateBannerRules.Phase
import iad1tya.echo.music.echomusic.updater.downloadmanager.UpdateDownloadWorker
import iad1tya.echo.music.ui.component.AnimatedActionButton
import iad1tya.echo.music.ui.newui.AuraDialogMaxWidthDp
import iad1tya.echo.music.ui.newui.AuraMenuBorder
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.LocalOverlayHazeState
import iad1tya.echo.music.ui.newui.auraFloatingContainerColor
import iad1tya.echo.music.ui.newui.floatingWindowGlass
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberPreference
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/** The release the startup check found (what [checkForUpdate] returned), for the floating card. */
data class UpdateOffer(
    val tag: String,
    val changelog: List<ChangelogSection>,
    val size: String,
    val sizeBytes: Long,
    val apkUrl: String?,
)

/**
 * Owner 2026-12-14 («que se actualice estilo Levyra»): the floating update card at the bottom of the app, over the screens and
 * above the mini player and the bar. «Actualizar» downloads (only on that tap), the card follows the SAME WorkManager run as the
 * update screen (UpdateDownloadWorker.WORK_NAME filtered by the release's tag, rows 121/452: no polling of its own), and
 * «Instalar» saves a copy of the library ([UpdateBackup]), checks the file ([ApkVersionInspector.installGate], rows 121/217)
 * and installs it through [UpdateSessionInstaller]. «Posponer» hides it for a day unless a newer release appears.
 * Phases adapted from LUC4N3X/Levyra-deepsound@5428924 (GPL-3.0-only), `ui/update/LevyraUpdateBanner.kt`.
 *
 * [shown]: the caller's own conditions (no welcome, the player sheet not open, not the update screen itself). The state lives
 * on while hidden, so a download or an install going on is shown again where it is.
 */
@Composable
fun UpdateBannerHost(offer: UpdateOffer?, shown: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var postponedTag by rememberPreference(UpdatePostponedTagKey, "")
    var postponedAt by rememberPreference(UpdatePostponedAtKey, 0L)
    var download by remember { mutableStateOf<UpdateBannerRules.Download>(UpdateBannerRules.Download.None) }
    var fileCheck by remember { mutableStateOf(UpdateBannerRules.FileCheck.PENDING) }
    var step by remember { mutableStateOf(UpdateBannerRules.Step.NONE) }
    // Which «Instalar» the stall check belongs to (a newer tap makes an older check moot).
    var installAttempt by remember { mutableStateOf(0) }
    // Row 1244 (third review): the running install (copy → check → session); a second «Instalar» starts nothing while it lives.
    var installJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    // Android asked the user to confirm the current session, and whether that session moved on since (installing).
    var awaitingUser by remember { mutableStateOf(false) }
    var sessionMoved by remember { mutableStateOf(false) }
    // Seventh review of row 1244: what Android reported about the current session (main thread only).
    val watch = remember { SessionWatch() }
    // Tenth review: Aura in front (resumed), kept by the lifecycle observer below; the release whose copy was just written
    // and when (eleventh review: the next «Instalar» of it reuses it only for a few minutes and only if it is still there);
    // a failure to tell when the card is back on screen.
    var resumedNow by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var backupDoneFor by remember { mutableStateOf<String?>(null) }
    var backupDoneAt by remember { mutableStateOf(0L) }
    var failureNoticeOwed by remember { mutableStateOf(false) }
    val tag = offer?.tag

    // A confirmed session moves on: «Instalando…» stays, or comes back after «La instalación no terminó» (fourth review:
    // confirmed from Recents). Seventh review: only movement AFTER the «confirm» answer counts
    // ([UpdateBannerRules.sessionMovedAfterConfirm]), never the 0.9 Android 12 published before it and delivered late.
    fun checkMoved() {
        val parsed = watch.parsedAtPending ?: return
        if (!awaitingUser || sessionMoved) return
        if (UpdateBannerRules.sessionMovedAfterConfirm(watch.installingPublishes, parsed, watch.reactivated)) {
            sessionMoved = true
            if (step == UpdateBannerRules.Step.STALLED) step = UpdateBannerRules.Step.INSTALLING
        }
    }

    DisposableEffect(tag) {
        if (tag == null) {
            onDispose { }
        } else {
            val wantedTag = UpdateApkFiles.versionTag(tag)
            val liveData = WorkManager.getInstance(context).getWorkInfosForUniqueWorkLiveData(UpdateDownloadWorker.WORK_NAME)
            val observer = Observer<List<WorkInfo>> { infos ->
                val info = infos.firstOrNull { it.tags.contains(wantedTag) }
                val next = UpdateBannerRules.downloadOf(
                    state = info?.state?.name?.let(UpdateBannerRules::runStateOf),
                    progress = info?.progress?.getFloat("progress", 0f) ?: 0f,
                    filePath = info?.outputData?.getString("file_path"),
                    failure = info?.outputData?.getString(UpdateDownloadWorker.KEY_FAILURE),
                )
                if (next != download) {
                    if (next !is UpdateBannerRules.Download.Done || (download as? UpdateBannerRules.Download.Done)?.filePath != next.filePath) {
                        fileCheck = UpdateBannerRules.FileCheck.PENDING
                    }
                    download = next
                }
            }
            liveData.observeForever(observer)
            onDispose { liveData.removeObserver(observer) }
        }
    }

    // The file a finished run names is only «ready» once the archive itself says it is this release, signed by us.
    val done = download as? UpdateBannerRules.Download.Done
    LaunchedEffect(done?.filePath, tag) {
        val path = done?.filePath ?: return@LaunchedEffect
        val version = tag ?: return@LaunchedEffect
        val file = File(path)
        fileCheck = when (withContext(Dispatchers.IO) { ApkVersionInspector.installGate(context, file, version) }) {
            UpdateApkFiles.InstallGate.INSTALL -> UpdateBannerRules.FileCheck.OK
            UpdateApkFiles.InstallGate.REDOWNLOAD -> {
                withContext(Dispatchers.IO) { file.delete() }
                UpdateBannerRules.FileCheck.WRONG_VERSION
            }
            UpdateApkFiles.InstallGate.SIGNATURE_MISMATCH -> UpdateBannerRules.FileCheck.SIGNATURE
        }
    }

    val postponed = offer != null && remember(offer.tag, postponedTag, postponedAt) {
        UpdateBannerRules.isPostponed(offer.tag, postponedTag, postponedAt, System.currentTimeMillis())
    }
    // Sixth review of row 1244: read by the long-lived collector below, so it sees the card as it is now.
    val cardVisible by androidx.compose.runtime.rememberUpdatedState(offer != null && shown && !postponed)
    // Tenth review: what UpdateInstallReceiver and the commit read before Android's own UI may start (never over another
    // screen/app). Eleventh review: the lifecycle observer below writes it at once on ON_PAUSE/ON_RESUME (this effect may run
    // a frame late, or not before Aura stops); here it follows the card's visibility, with Aura's state read now.
    LaunchedEffect(cardVisible, resumedNow) {
        val inFront = UpdateBannerRules.cardInFront(cardVisible, lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        UpdateSessionInstaller.cardInFront = inFront
        if (failureNoticeOwed && inFront) {
            failureNoticeOwed = false
            android.widget.Toast.makeText(context, R.string.update_failed, android.widget.Toast.LENGTH_LONG).show()
        }
    }
    DisposableEffect(Unit) { onDispose { UpdateSessionInstaller.cardInFront = false } }

    // The session's answer (UpdateInstallReceiver). A failure other than «closed» or «blocked» falls back to the system
    // installer screen with the same, already verified file — only while the card is on screen (sixth review: postponed or
    // hidden, the system installer never pops up over whatever the user is doing).
    // Row 1244 (third review): only the answers of the session the card is waiting for; the ABORTED of a session it abandoned
    // itself (a new «Instalar», «Posponer») is ignored.
    LaunchedEffect(Unit) {
        UpdateSessionInstaller.result.collect { result ->
            if (result == null) return@collect
            UpdateSessionInstaller.consume()
            if (!UpdateBannerRules.resultApplies(result.sessionId, UpdateSessionInstaller.currentSessionId)) return@collect
            when (result) {
                is UpdateSessionInstaller.Result.Success -> Unit
                is UpdateSessionInstaller.Result.PendingUser -> {
                    // Seventh review: the system's own progress at this moment (not the callbacks, which may come late)
                    // says whether Android 12 had already parsed before asking.
                    val progress = withContext(Dispatchers.IO) { UpdateSessionInstaller.sessionProgress(context, result.sessionId) }
                    if (result.sessionId != UpdateSessionInstaller.currentSessionId) return@collect
                    watch.track(result.sessionId)
                    watch.parsedAtPending = progress != null && UpdateBannerRules.installing(progress)
                    awaitingUser = true
                    sessionMoved = false
                    checkMoved()
                }
                is UpdateSessionInstaller.Result.Aborted -> step = UpdateBannerRules.Step.NONE
                is UpdateSessionInstaller.Result.Blocked -> step = UpdateBannerRules.Step.BLOCKED
                is UpdateSessionInstaller.Result.Failed -> {
                    step = UpdateBannerRules.Step.NONE
                    // Seventh review: and only with Aura in front, checked now (Android 8–9 would put it over another app).
                    val resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                    if (UpdateBannerRules.openInstallerOnFailure(cardVisible, resumed)) {
                        (download as? UpdateBannerRules.Download.Done)?.let { openSystemInstaller(context, File(it.filePath)) }
                    }
                }
            }
        }
    }

    // Row 1244 (third review): Android's own session events (no polling). After the user confirms, the session installs:
    // the install pass publishes the parsed progress again (10–14) and, on 14, the session turns active again — counted per
    // session here and judged by [checkMoved].
    DisposableEffect(Unit) {
        val installer = context.packageManager.packageInstaller
        val callback = object : android.content.pm.PackageInstaller.SessionCallback() {
            override fun onCreated(sessionId: Int) = Unit
            override fun onBadgingChanged(sessionId: Int) = Unit
            override fun onActiveChanged(sessionId: Int, active: Boolean) {
                if (sessionId != UpdateSessionInstaller.currentSessionId) return
                watch.track(sessionId)
                if (!active) watch.wentInactive = true else if (watch.wentInactive) watch.reactivated = true
                checkMoved()
            }
            override fun onProgressChanged(sessionId: Int, progress: Float) {
                if (sessionId != UpdateSessionInstaller.currentSessionId) return
                watch.track(sessionId)
                if (UpdateBannerRules.installing(progress)) watch.installingPublishes += 1
                checkMoved()
            }
            override fun onFinished(sessionId: Int, success: Boolean) = Unit
        }
        runCatching { installer.registerSessionCallback(callback, android.os.Handler(android.os.Looper.getMainLooper())) }
        onDispose { runCatching { installer.unregisterSessionCallback(callback) } }
    }

    // Back from «Instalar apps desconocidas»: with the permission given, the card offers «Instalar» again.
    // Row 1244 (review): back in Aura while it still says «Instalando…» because Android's confirmation was left with Home (or
    // never opened from the background): after one wait, and only if Android did ask for a confirmation and that session is
    // still waiting (not installing, not gone), the card offers «Instalar» again. One check per return to the app, not a poll.
    // Fourth review: the wait belongs to Aura being on screen — it is cancelled when Aura leaves (the confirmation reopened
    // from Recents) and only decides while Aura is still in front.
    DisposableEffect(lifecycleOwner) {
        var stallCheck: kotlinx.coroutines.Job? = null
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumedNow = true
                UpdateSessionInstaller.cardInFront = UpdateBannerRules.cardInFront(cardVisible, resumed = true)
            }
            if (event == Lifecycle.Event.ON_PAUSE) {
                UpdateSessionInstaller.cardInFront = false
                resumedNow = false
                stallCheck?.cancel()
                stallCheck = null
            }
            if (event == Lifecycle.Event.ON_RESUME && step == UpdateBannerRules.Step.PERMISSION && canInstallPackages(context)) {
                step = UpdateBannerRules.Step.NONE
            }
            if (event == Lifecycle.Event.ON_RESUME && step == UpdateBannerRules.Step.INSTALLING) {
                val attempt = installAttempt
                stallCheck?.cancel()
                stallCheck = lifecycleOwner.lifecycleScope.launch {
                    kotlinx.coroutines.delay(UpdateBannerRules.INSTALL_STALL_MS)
                    if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
                    if (step != UpdateBannerRules.Step.INSTALLING || installAttempt != attempt) return@launch
                    val sessionId = UpdateSessionInstaller.currentSessionId
                    val progress = withContext(Dispatchers.IO) { UpdateSessionInstaller.sessionProgress(context, sessionId) }
                    if (UpdateBannerRules.installStalled(awaitingUser, sessionMoved, progress)) {
                        step = UpdateBannerRules.Step.STALLED
                        Timber.tag(UpdateSessionInstaller.TAG).i("install session %d still waits for the user; offering Install again", sessionId)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            stallCheck?.cancel()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Tenth review of row 1244: a confirmation not opened while the card was hidden (the player open over Aura, Aura still in
    // front) gets the same single check when the card shows again — there is no ON_RESUME then. Decides only in front.
    LaunchedEffect(cardVisible) {
        if (!cardVisible || step != UpdateBannerRules.Step.INSTALLING || !awaitingUser) return@LaunchedEffect
        val attempt = installAttempt
        kotlinx.coroutines.delay(UpdateBannerRules.INSTALL_STALL_MS)
        if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !cardVisible) return@LaunchedEffect
        if (step != UpdateBannerRules.Step.INSTALLING || installAttempt != attempt) return@LaunchedEffect
        val progress = withContext(Dispatchers.IO) { UpdateSessionInstaller.sessionProgress(context, UpdateSessionInstaller.currentSessionId) }
        if (UpdateBannerRules.installStalled(awaitingUser, sessionMoved, progress)) step = UpdateBannerRules.Step.STALLED
    }

    val phase = UpdateBannerRules.phaseOf(download, fileCheck, step)

    fun install(file: File, version: String, skipBackup: Boolean) {
        // Sixth review: the session Android asked the user to confirm and that did not move since may be replaced, whatever
        // its progress (on Android 12/12L it already reads 0.9 while it waits).
        val waiting = waitingSession(awaitingUser, sessionMoved)
        installAttempt += 1
        awaitingUser = false
        sessionMoved = false
        installJob = lifecycleOwner.lifecycleScope.launch {
            // Row 19: a restore is copying song.db; installing now would close Aura in the middle of it. Checked on every
            // path, «Instalar igualmente» and «Instalar» after a stall included (they skip the copy, not this).
            if (UpdateBackup.restoreRunning()) {
                step = UpdateBannerRules.Step.NONE
                android.widget.Toast.makeText(context, R.string.update_card_restore_running, android.widget.Toast.LENGTH_LONG).show()
                return@launch
            }
            // Sixth review: an install that may still be going on is found BEFORE the library copy, so a repeated tap never
            // writes a whole ZIP (disk, battery) only to learn it.
            if (withContext(Dispatchers.IO) { UpdateSessionInstaller.runningSession(context, waiting) } != -1) {
                alreadyInstalling(context)
                step = UpdateBannerRules.Step.NONE
                return@launch
            }
            // Tenth/eleventh reviews: a copy of this same release written minutes ago (the last «Instalar» stopped before the
            // session: Aura left the front, or the session could not be opened) is not written again (rule 7) while it is
            // still there; later, the library is copied as it is then.
            val reuse = !skipBackup &&
                UpdateBannerRules.reuseBackup(backupDoneFor, version, backupDoneAt, android.os.SystemClock.elapsedRealtime()) &&
                UpdateBackup.lastCopyStillThere() ||
                !skipBackup && UpdateBackup.freshCopy()
            if (!skipBackup && !reuse) {
                step = UpdateBannerRules.Step.BACKING_UP
                when (UpdateBackup.beforeInstall(context)) {
                    UpdateBackup.Outcome.FAILED -> {
                        step = UpdateBannerRules.Step.BACKUP_FAILED
                        return@launch
                    }
                    // Row 19: a restore is copying song.db; installing now would close Aura in the middle of it.
                    UpdateBackup.Outcome.RESTORING -> {
                        step = UpdateBannerRules.Step.NONE
                        android.widget.Toast.makeText(context, R.string.update_card_restore_running, android.widget.Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    UpdateBackup.Outcome.WRITTEN, UpdateBackup.Outcome.WRITTEN_UNVERIFIED -> {
                        backupDoneFor = version
                        backupDoneAt = android.os.SystemClock.elapsedRealtime()
                    }
                    UpdateBackup.Outcome.SKIPPED -> Unit
                }
            }
            step = UpdateBannerRules.Step.INSTALLING
            // Rows 121/217: the archive is checked again at the moment of installing, before any session is opened.
            when (withContext(Dispatchers.IO) { ApkVersionInspector.installGate(context, file, version) }) {
                UpdateApkFiles.InstallGate.INSTALL -> Unit
                UpdateApkFiles.InstallGate.REDOWNLOAD -> {
                    withContext(Dispatchers.IO) { file.delete() }
                    fileCheck = UpdateBannerRules.FileCheck.WRONG_VERSION
                    step = UpdateBannerRules.Step.NONE
                    return@launch
                }
                UpdateApkFiles.InstallGate.SIGNATURE_MISMATCH -> {
                    fileCheck = UpdateBannerRules.FileCheck.SIGNATURE
                    step = UpdateBannerRules.Step.NONE
                    return@launch
                }
            }
            // Tenth review of row 1244: the copy can take seconds and the user may have opened the player or another app
            // meanwhile. Committing then would put Android's confirmation (Android 8–11 always ask; 12+ when they want) over
            // it, or close Aura to install from behind it: back to «Instalar» instead — the copy stays and the next tap reuses it.
            val frontNow = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (!UpdateBannerRules.cardInFront(cardVisible, frontNow)) {
                step = UpdateBannerRules.Step.NONE
                Timber.tag(UpdateSessionInstaller.TAG).i("install not started: the card is not in front")
                return@launch
            }
            val sessionId = withContext(Dispatchers.IO) { UpdateSessionInstaller.install(context, file, version, waiting) }
            if (sessionId == -1) {
                step = UpdateBannerRules.Step.NONE
                // Ninth review of row 1244: the same rule as a failed session's answer — the copy can take seconds, and the
                // user may have opened the player or another app meanwhile; the card then just offers «Instalar» again.
                val resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                if (UpdateBannerRules.openInstallerOnFailure(cardVisible, resumed)) {
                    openSystemInstaller(context, file)
                } else {
                    // Tenth review: not silently — «Falló la actualización» once the card is in front again.
                    failureNoticeOwed = true
                }
            } else if (sessionId == UpdateSessionInstaller.NOT_IN_FRONT) {
                // Eleventh review: Aura left the front while the APK was written into the session (1–3 s); it was abandoned
                // before the commit (no silent install closing Aura behind another app). The copy is reused by the next tap.
                step = UpdateBannerRules.Step.NONE
            } else if (sessionId == UpdateSessionInstaller.ALREADY_INSTALLING) {
                // Fifth review of row 1244: a session of Aura's may still be installing (or waiting for the user); the card
                // never stays on «Instalando…» without a way out — back to «Instalar», and that session's answer still arrives.
                step = UpdateBannerRules.Step.NONE
                alreadyInstalling(context)
            }
        }
    }

    /** [skipBackup]: «Instalar igualmente» after a failed copy, or «Instalar» again after a stalled session (copy already made). */
    fun startInstall(skipBackup: Boolean) {
        val version = tag ?: return
        // A second tap while the copy or the install runs (the step is set in the same frame: Main.immediate) starts nothing,
        // and neither does one while the previous install's job is still alive (row 1244, third review).
        if (step == UpdateBannerRules.Step.BACKING_UP || step == UpdateBannerRules.Step.INSTALLING) return
        if (installJob?.isActive == true) return
        val file = (download as? UpdateBannerRules.Download.Done)?.filePath?.let(::File) ?: return
        if (!canInstallPackages(context)) {
            step = UpdateBannerRules.Step.PERMISSION
            return
        }
        install(file, version, skipBackup)
    }

    // Owner 2026-12-31 (TV): a card that waits for an answer takes the remote, in a window of its own as the TV menus: once it
    // closes, the window under it gets its focus back where it was. Back leaves the card where it always was, in the page.
    var leftWithBack by remember(tag, phase) { mutableStateOf(false) }
    val takesRemote = iad1tya.echo.music.ui.utils.rememberIsTvShell() && iad1tya.echo.music.ui.utils.rememberAuraTvFocus() &&
        cardVisible && UpdateBannerRules.takesRemote(phase) && !leftWithBack

    AnimatedVisibility(
        visible = offer != null && shown && !postponed,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier,
    ) {
        val current = offer ?: return@AnimatedVisibility
        val card = @Composable { primaryFocus: FocusRequester? -> UpdateCard(
            primaryFocus = primaryFocus,
            offer = current,
            phase = phase,
            download = download,
            onUpdate = {
                ActionLog.tap(ActionId.UPDCARD_UPDATE)
                lifecycleOwner.lifecycleScope.launch {
                    if (!enqueueUpdateDownload(context, current)) {
                        android.widget.Toast.makeText(context, R.string.download_failed, android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onPostpone = {
                ActionLog.tap(ActionId.UPDCARD_POSTPONE)
                postponedTag = current.tag
                postponedAt = System.currentTimeMillis()
                // Row 1244 (third review): a session left waiting for a confirmation keeps a copy of the APK in the system;
                // postponing gives it back.
                if (step == UpdateBannerRules.Step.STALLED) step = UpdateBannerRules.Step.NONE
                val waiting = waitingSession(awaitingUser, sessionMoved)
                lifecycleOwner.lifecycleScope.launch(Dispatchers.IO) { UpdateSessionInstaller.abandonOwnSessions(context, waiting) }
                Timber.tag(UpdateSessionInstaller.TAG).i("update card postponed: target=%s", current.tag)
            },
            onCancel = {
                ActionLog.tap(ActionId.UPDCARD_CANCEL)
                WorkManager.getInstance(context).cancelUniqueWork(UpdateDownloadWorker.WORK_NAME)
            },
            onInstall = {
                ActionLog.tap(ActionId.UPDCARD_INSTALL)
                startInstall(skipBackup = step == UpdateBannerRules.Step.STALLED)
            },
            onInstallAnyway = { ActionLog.tap(ActionId.UPDCARD_INSTALL_ANYWAY); startInstall(skipBackup = true) },
            onAllow = {
                ActionLog.tap(ActionId.UPDCARD_PERMISSION)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    runCatching {
                        context.startActivity(
                            Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                                .setData(Uri.parse("package:${context.packageName}")),
                        )
                    }
                }
            },
            onRetry = {
                ActionLog.tap(ActionId.UPDCARD_RETRY)
                if (phase == UpdateBannerRules.Phase.FAILED_BLOCKED) {
                    step = UpdateBannerRules.Step.NONE
                } else {
                    lifecycleOwner.lifecycleScope.launch { enqueueUpdateDownload(context, current) }
                }
            },
        ) }
        if (takesRemote) TvUpdateWindow(phase, onBack = { leftWithBack = true }, card = card) else card(null)
    }
}

/** The card with the remote on its main button (again when its buttons change); see [UpdateBannerRules.takesRemote]. */
@Composable
private fun TvUpdateWindow(phase: Phase, onBack: () -> Unit, card: @Composable (FocusRequester?) -> Unit) {
    val primary = remember { FocusRequester() }
    val openedAt = remember { android.os.SystemClock.uptimeMillis() }
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        iad1tya.echo.music.ui.tv.TvScaled {
            Box(
                contentAlignment = Alignment.BottomCenter,
                modifier = Modifier
                    .fillMaxSize()
                    // A touch outside the card (a phone set to «TV») leaves it, as in the TV menus.
                    .pointerInput(Unit) { detectTapGestures { onBack() } }
                    // An OK meant for the page when the card came up never downloads or installs.
                    .onPreviewKeyEvent {
                        it.key != Key.Back && UpdateBannerRules.keyMeantForPage(openedAt, android.os.SystemClock.uptimeMillis())
                    },
            ) {
                card(primary)
            }
            LaunchedEffect(phase) { iad1tya.echo.music.ui.tv.tvLandOn(primary) }
        }
    }
}

/**
 * Seventh review of row 1244: what Android's session callbacks reported for ONE session (counters start again when the
 * card's session changes). Touched only on the main thread (callbacks on the main Handler, the result collector on Main).
 */
private class SessionWatch {
    var sessionId = -1
        private set
    var installingPublishes = 0
    var wentInactive = false
    var reactivated = false
    /** Null until Android's «confirm» answer for this session arrived. */
    var parsedAtPending: Boolean? = null

    fun track(id: Int) {
        if (id == sessionId) return
        sessionId = id
        installingPublishes = 0
        wentInactive = false
        reactivated = false
        parsedAtPending = null
    }
}

/** The session the card knows Android asked the user to confirm and that did not move since; -1 when none. */
private fun waitingSession(awaitingUser: Boolean, sessionMoved: Boolean): Int =
    if (awaitingUser && !sessionMoved) UpdateSessionInstaller.currentSessionId else -1

/**
 * Sixth review of row 1244: one of Aura's sessions may still be installing. True for both cases Android cannot tell apart on
 * 12–13 (confirmed and installing, or still waiting for the user's «Instalar» in its own window).
 */
private fun alreadyInstalling(context: Context) {
    Timber.tag(UpdateSessionInstaller.TAG).i("install session %d may still be installing; no new one", UpdateSessionInstaller.currentSessionId)
    android.widget.Toast.makeText(context, R.string.update_card_already_installing, android.widget.Toast.LENGTH_LONG).show()
}

@Composable
private fun UpdateCard(
    offer: UpdateOffer,
    phase: UpdateBannerRules.Phase,
    download: UpdateBannerRules.Download,
    onUpdate: () -> Unit,
    onPostpone: () -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
    onInstallAnyway: () -> Unit,
    onAllow: () -> Unit,
    onRetry: () -> Unit,
    primaryFocus: FocusRequester? = null,
) {
    val skin = rememberAuraPanelSkin()
    val hazeState = LocalOverlayHazeState.current
    // Owner 2026-12-29: the TV has no blur, so the glass was only see-through there: a solid card.
    val tvShell = iad1tya.echo.music.ui.utils.rememberIsTvShell()
    val shape = AuraShapes.Card
    val context = LocalContext.current
    // Row 1244 (third review): «…y te avisará al terminar» only when the notice can really be shown (permission and channel),
    // and the copy's folder as it really is (Android 8–9 without storage access: Aura's own folder). Re-read per phase.
    val notifies = remember(phase) { UpdateSessionInstaller.canNotifyWhenDone(context) }
    val appFolder = remember(phase) { UpdateBackup.usesAppFolder(context) }
    val closeText = stringResource(if (notifies) R.string.update_card_close_notify else R.string.update_card_close_plain)
    val copyText = if (appFolder) {
        stringResource(R.string.update_card_copy_app_folder, context.packageName)
    } else {
        stringResource(R.string.update_card_copy_downloads)
    }
    val notes = remember(offer.tag) { UpdateBannerRules.noteLines(offer.changelog.flatMap { it.items }) }
    var notesOpen by rememberSaveable(offer.tag) { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = Modifier
            .fillMaxWidth()
            // Above the mini player and the bar (the same clearance the pages' last row and the snackbars get).
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = AuraDialogMaxWidthDp.dp)
                .fillMaxWidth()
                .clip(shape)
                .then(if (primaryFocus != null) Modifier.pointerInput(Unit) { detectTapGestures { } } else Modifier)
                .then(
                    if (tvShell && skin.darkGround) {
                        Modifier.background(iad1tya.echo.music.ui.tv.TvGlass.Menu.copy(alpha = 1f))
                    } else if (skin.darkGround) {
                        // The floating windows' glass (AuraGlassMenu / AuraInWindowDialog): the plate only shows before the first sample.
                        Modifier.background(AuraPalette.FloatingWindowPlate).floatingWindowGlass(hazeState)
                    } else {
                        Modifier.background(auraFloatingContainerColor())
                    },
                )
                .border(if (skin.darkGround) AuraMenuBorder else androidx.compose.foundation.BorderStroke(1.dp, skin.line), shape)
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(skin.accent.copy(alpha = 0.16f)),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.deployed_app_update),
                        contentDescription = null,
                        tint = skin.accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            when (phase) {
                                Phase.AVAILABLE -> R.string.update_card_title_available
                                Phase.WAITING -> R.string.update_card_waiting
                                Phase.DOWNLOADING -> R.string.downloading_update
                                Phase.READY -> R.string.update_ready
                                Phase.PERMISSION -> R.string.update_card_permission_title
                                Phase.BACKING_UP -> R.string.update_card_backing_up
                                Phase.BACKUP_FAILED -> R.string.update_card_backup_failed_title
                                Phase.INSTALLING -> R.string.update_card_installing
                                Phase.INSTALL_STALLED -> R.string.update_card_stalled_title
                                Phase.FAILED_DOWNLOAD -> R.string.download_failed
                                Phase.FAILED_SIGNATURE -> R.string.update_failed
                                Phase.FAILED_BLOCKED -> R.string.update_card_blocked_title
                            },
                        ),
                        style = AuraType.RowTitle,
                        fontWeight = FontWeight.Bold,
                        color = skin.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (offer.size.isNotBlank()) {
                            stringResource(R.string.update_card_version_size, offer.tag, offer.size)
                        } else {
                            offer.tag
                        },
                        style = AuraType.RowSubtitle,
                        color = skin.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            val body = when (phase) {
                Phase.READY -> "$closeText $copyText"
                Phase.PERMISSION -> stringResource(R.string.update_card_permission_body)
                Phase.BACKUP_FAILED -> stringResource(R.string.update_card_backup_failed_body)
                Phase.INSTALLING, Phase.BACKING_UP -> closeText
                Phase.INSTALL_STALLED -> stringResource(R.string.update_card_stalled_body)
                Phase.FAILED_SIGNATURE -> stringResource(R.string.update_signature_different)
                Phase.FAILED_BLOCKED -> stringResource(R.string.update_card_blocked_body)
                else -> null
            }
            if (body != null) {
                Spacer(Modifier.height(8.dp))
                Text(text = body, style = AuraType.RowSubtitle, color = skin.inkMuted)
            }

            if (phase == Phase.DOWNLOADING) {
                val fraction = (download as? UpdateBannerRules.Download.Running)?.fraction ?: 1f
                Spacer(Modifier.height(10.dp))
                // Determinate only: nothing animates on its own while music plays (AGENTS rule 7).
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = skin.accent,
                    trackColor = if (skin.darkGround) AuraPalette.TrackEmpty else skin.line,
                )
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (offer.sizeBytes > 0L) {
                        Text(
                            text = stringResource(
                                R.string.update_card_progress,
                                String.format("%.1f", UpdateBannerRules.downloadedBytes(fraction, offer.sizeBytes) / (1024.0 * 1024.0)),
                                offer.size,
                            ),
                            style = AuraType.RowSubtitle,
                            color = skin.inkMuted,
                        )
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    Text(text = "${(fraction * 100).toInt()}%", style = AuraType.RowSubtitle, color = skin.ink)
                }
            }

            if (phase == Phase.AVAILABLE && notes.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(if (notesOpen) R.string.update_card_notes_hide else R.string.update_card_notes_show),
                    style = AuraType.RowSubtitle,
                    fontWeight = FontWeight.Bold,
                    color = skin.accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            ActionLog.tap(ActionId.UPDCARD_NOTES)
                            notesOpen = !notesOpen
                        }
                        .padding(vertical = 6.dp),
                )
                if (notesOpen) {
                    Text(
                        text = notes.joinToString("\n") { "• $it" },
                        style = AuraType.RowSubtitle,
                        color = skin.inkMuted,
                        modifier = Modifier.heightIn(max = 176.dp).verticalScroll(rememberScrollState()),
                    )
                }
            }

            val actions: List<Triple<Int, Boolean, () -> Unit>> = when (phase) {
                Phase.AVAILABLE -> listOf(Triple(R.string.update_card_postpone, true, onPostpone), Triple(R.string.update_card_update, false, onUpdate))
                Phase.WAITING, Phase.DOWNLOADING -> listOf(Triple(R.string.cancel, true, onCancel))
                Phase.READY, Phase.INSTALL_STALLED -> listOf(Triple(R.string.update_card_postpone, true, onPostpone), Triple(R.string.install, false, onInstall))
                Phase.PERMISSION -> listOf(Triple(R.string.update_card_postpone, true, onPostpone), Triple(R.string.update_card_permission_allow, false, onAllow))
                Phase.BACKUP_FAILED -> listOf(
                    Triple(R.string.update_card_postpone, true, onPostpone),
                    Triple(R.string.retry, false, onInstall),
                    Triple(R.string.update_card_install_anyway, true, onInstallAnyway),
                )
                Phase.FAILED_DOWNLOAD, Phase.FAILED_BLOCKED -> listOf(Triple(R.string.update_card_postpone, true, onPostpone), Triple(R.string.retry, false, onRetry))
                Phase.FAILED_SIGNATURE -> listOf(Triple(R.string.update_card_postpone, true, onPostpone))
                Phase.BACKING_UP, Phase.INSTALLING -> emptyList()
            }
            if (actions.isNotEmpty()) {
                val primary = (actions.firstOrNull { !it.second } ?: actions.first()).first
                Spacer(Modifier.height(12.dp))
                // Two to a line: a third label would be cut on a phone.
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    actions.chunked(2).forEach { line ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                            line.forEach { (label, outlined, action) ->
                                AnimatedActionButton(
                                    text = stringResource(label),
                                    onClick = action,
                                    modifier = Modifier.weight(1f).then(
                                        if (primaryFocus != null && label == primary) Modifier.focusRequester(primaryFocus) else Modifier,
                                    ),
                                    isOutlined = outlined,
                                    buttonHeight = 44.dp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Same enqueue as the update screen (row 121: KEEP for this release's run, REPLACE a stale run of another release). */
private suspend fun enqueueUpdateDownload(context: Context, offer: UpdateOffer): Boolean {
    val url = offer.apkUrl?.takeIf { it.isNotBlank() }
        ?: "https://github.com/hck0n3/Aura-Hi-Res-v2/releases/download/${offer.tag}/${UpdateApkFiles.apkFileName(offer.tag)}"
    val workManager = WorkManager.getInstance(context)
    val versionTag = UpdateApkFiles.versionTag(offer.tag)
    val pendingOtherVersion = withContext(Dispatchers.IO) {
        runCatching {
            workManager
                .getWorkInfosForUniqueWork(UpdateDownloadWorker.WORK_NAME)
                .get()
                .any { !it.state.isFinished && !it.tags.contains(versionTag) }
        }.getOrDefault(false)
    }
    val request = OneTimeWorkRequestBuilder<UpdateDownloadWorker>()
        .setInputData(
            workDataOf(
                UpdateDownloadWorker.KEY_APK_URL to url,
                UpdateDownloadWorker.KEY_VERSION to offer.tag,
                UpdateDownloadWorker.KEY_FILE_SIZE to offer.size,
                UpdateDownloadWorker.KEY_FILE_SIZE_BYTES to offer.sizeBytes,
            ),
        )
        .setConstraints(
            androidx.work.Constraints.Builder()
                .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                .build(),
        )
        .setBackoffCriteria(androidx.work.BackoffPolicy.LINEAR, 10, java.util.concurrent.TimeUnit.SECONDS)
        .addTag(UpdateDownloadWorker.WORK_NAME)
        .addTag(versionTag)
        .build()
    return runCatching {
        workManager.enqueueUniqueWork(
            UpdateDownloadWorker.WORK_NAME,
            if (pendingOtherVersion) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request,
        )
    }.isSuccess
}

private fun canInstallPackages(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

/** The update screen's install path (system installer screen), kept as the fallback when a session cannot finish. */
private fun openSystemInstaller(context: Context, file: File) {
    if (!file.isFile) return
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ContextCompat.startActivity(context, intent, null)
    }
}
