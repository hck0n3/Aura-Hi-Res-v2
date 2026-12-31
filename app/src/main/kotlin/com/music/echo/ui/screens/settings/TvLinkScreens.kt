package iad1tya.echo.music.ui.screens.settings

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalSyncUtils
import iad1tya.echo.music.R
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.constants.AccountEmailKey
import iad1tya.echo.music.constants.DataSyncIdKey
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.constants.VisitorDataKey
import iad1tya.echo.music.license.LicenseManager
import iad1tya.echo.music.license.LicenseStatus
import iad1tya.echo.music.tvlink.TvLinkCode
import iad1tya.echo.music.tvlink.TvLinkKeys
import iad1tya.echo.music.playback.LocalNetworkAccess
import iad1tya.echo.music.tvlink.TvLinkRelay
import iad1tya.echo.music.tvlink.TvLinkSession
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import iad1tya.echo.music.ui.component.AuraOutlinedButton
import iad1tya.echo.music.ui.component.AuraTopAppBar
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.screens.completeLogin
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.DeviceForm
import iad1tya.echo.music.utils.dataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import iad1tya.echo.music.utils.isLoggedCookie
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Registry row 907 — Ajustes ▸ Cuentas ▸ «Iniciar sesión con el móvil» (on the TV, or on any device without a Google session).
 * Shows a one-use code as a QR + text, waits on ONE socket for the phone's sealed session, then signs in through the SAME
 * `completeLogin` the normal login uses (cookie + visitorData + dataSyncId → validation → InnerTubeCookieKey). No ticker: one
 * timer per code closes the socket when it expires.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvLinkReceiveScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    TvLinkScaffold(navController, scrollBehavior, stringResource(R.string.tvlink_receive_title)) {
        TvLinkReceiveContent(
            onSignedIn = {
                // The completion also finishes after the user left on their own (it runs on the application scope): only
                // navigate while this screen is still on top, as LoginScreen does.
                if (navController.currentDestination?.route == "settings/accounts/tv_link_receive") navController.navigateUp()
            },
        )
    }
}

/**
 * The receiving half of row 907, shared by Ajustes ▸ Cuentas and the TV's first start ([TvFirstRunSetupGate]). Owner 2026-12-01:
 * the session that arrives may also carry the phone's Aura license; it is activated FIRST through the same
 * [LicenseManager.activateSubscription] the «Ya me suscribí» screen uses, then the Google session signs in as before. [onSignedIn]
 * runs once everything that arrived was applied. Drawn by [TvLinkSignInLayout] (owner 2026-12-03); [eyebrow] and [extraActions]
 * are the first start's own heading and way out.
 */
@Composable
fun androidx.compose.foundation.layout.ColumnScope.TvLinkReceiveContent(
    onSignedIn: () -> Unit,
    eyebrow: String? = null,
    extraActions: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val syncUtils = LocalSyncUtils.current
    // Not saved across a rotation on purpose: the key pair below lives only in memory, so a recreated screen shows a new code.
    var keys by remember { mutableStateOf(TvLinkKeys.generate()) }
    val code = remember(keys) { TvLinkCode.of(keys.public.encoded) }
    val receiver = remember { TvLinkRelay.Receiver() }
    val state by receiver.state.collectAsState()
    val device = remember { TvLinkRelay.thisDevice() }
    val (ownVisitorData) = rememberPreference(VisitorDataKey, "")
    // null = not tried yet; set once completeLogin answers for the session that arrived with [code].
    var signInOk by remember(code) { mutableStateOf<Boolean?>(null) }
    var importing by remember(code) { mutableStateOf(false) }
    // The TV wording stays on a TV; anywhere else (a tablet, a phone) the texts name «this device».
    val onTv = iad1tya.echo.music.ui.utils.rememberIsTvShell() || remember(context) { DeviceForm.isTelevision(context) }

    DisposableEffect(code) {
        receiver.start(code, device, keys)
        onDispose { receiver.stop() }
    }
    LaunchedEffect(code) {
        delay(TvLinkCode.TTL_MS + 5_000)
        receiver.expire()
    }
    val received = state as? TvLinkRelay.Receiver.State.Received
    LaunchedEffect(received) {
        val session = received?.session ?: return@LaunchedEffect
        if (importing || signInOk != null) return@LaunchedEffect
        importing = true
        receiver.stop()
        // Owner 2026-12-03: join the phone's connected devices — its room and its server (DeviceSyncEngine watches these keys).
        // By code: that code. By license: no code of the TV's own may win over the license room the activation below opens.
        val syncCode = iad1tya.echo.music.devicesync.SyncCode.normalize(session.syncCode)
        val byCode = session.syncPairing == iad1tya.echo.music.tvlink.TvLinkPayload.PAIR_CODE && syncCode != null
        val byLicense = session.syncPairing == iad1tya.echo.music.tvlink.TvLinkPayload.PAIR_LICENSE
        // Stored with the account it came with: that account may open in a library of its own (AccountProfiles).
        val pairing: (MutablePreferences) -> Unit = {
            if (byCode || byLicense) {
                if (byCode) it[iad1tya.echo.music.devicesync.DeviceSyncCodeKey] = syncCode!!
                else {
                    it.remove(iad1tya.echo.music.devicesync.DeviceSyncCodeKey)
                    it[iad1tya.echo.music.devicesync.DeviceSyncAutoKey] = true
                }
                if (session.syncServer.isNotBlank()) it[iad1tya.echo.music.devicesync.DeviceSyncServerKey] = session.syncServer
                else it.remove(iad1tya.echo.music.devicesync.DeviceSyncServerKey)
            }
        }
        suspend fun activate(): LicenseStatus {
            val status = LicenseManager.activateSubscription(context, session.licenseKey, session.licenseEmail.ifBlank { null }, session.licenseOwner)
            // The buyer's devices pair by the license (row 531), as LicenseGate tells device sync after an activation.
            if (status == LicenseStatus.ACTIVE) iad1tya.echo.music.devicesync.DeviceSyncHub.pairingRefresh.value++
            return status
        }
        fun tellLicense(status: LicenseStatus) =
            Toast.makeText(
                context,
                context.getString(
                    when {
                        status == LicenseStatus.ACTIVE && onTv -> R.string.tvlink_license_on
                        status == LicenseStatus.ACTIVE -> R.string.tvlink_license_on_device
                        onTv -> R.string.tvlink_license_failed
                        else -> R.string.tvlink_license_failed_device
                    },
                ),
                Toast.LENGTH_LONG,
            ).show()
        val license = if (session.licenseKey.isNotBlank()) activate() else null
        // Full for a device of nobody: the account that comes in the same QR may say it is one more of the same person's.
        val waitsForAccount = session.cookie.isNotBlank() && license in listOf(LicenseStatus.DEVICE_MISMATCH, LicenseStatus.DEVICE_SHARED, LicenseStatus.DEVICE_FULL)
        if (license != null && !waitsForAccount) tellLicense(license)
        if (session.cookie.isBlank()) {
            context.dataStore.edit { pairing(it) }
            importing = false
            signInOk = true
            onSignedIn()
            return@LaunchedEffect
        }
        val started = completeLogin(
            context,
            syncUtils,
            session.cookie,
            { session.visitorData.ifEmpty { ownVisitorData } },
            { session.dataSyncId },
            pairing,
        ) { ok ->
            // Not this screen's scope: leaving it does not stop the sign-in, nor the license that waits for it.
            context.applicationScope.launch(Dispatchers.Main) {
                if (waitsForAccount) tellLicense(if (ok) activate() else license!!)
                importing = false
                signInOk = ok
                if (ok) {
                    Toast.makeText(context, context.getString(R.string.tvlink_signed_in, session.fromDevice), Toast.LENGTH_LONG).show()
                    onSignedIn()
                }
            }
        }
        // Another sign-in was still being validated, so this one never ran and onFinished never comes: say so and offer a new code.
        if (!started) {
            if (waitsForAccount) tellLicense(license!!)
            importing = false
            signInOk = false
        }
    }

    val status = when {
        signInOk == true -> stringResource(R.string.done)
        signInOk == false -> stringResource(R.string.tvlink_sign_in_failed)
        received != null -> stringResource(R.string.tvlink_signing_in, received.session.fromDevice)
        else -> when (state) {
            TvLinkRelay.Receiver.State.Connecting -> stringResource(R.string.tvlink_connecting)
            is TvLinkRelay.Receiver.State.Waiting -> stringResource(R.string.tvlink_waiting)
            TvLinkRelay.Receiver.State.Expired -> stringResource(R.string.tvlink_expired)
            TvLinkRelay.Receiver.State.AlreadyUsed -> stringResource(R.string.tvlink_used)
            TvLinkRelay.Receiver.State.Invalid -> stringResource(R.string.tvlink_sign_in_failed)
            TvLinkRelay.Receiver.State.Disconnected -> stringResource(R.string.tvlink_disconnected)
            TvLinkRelay.Receiver.State.ServerDown -> stringResource(R.string.tvlink_server_down)
            is TvLinkRelay.Receiver.State.Received -> ""
        }
    }
    val ended = signInOk == false || state is TvLinkRelay.Receiver.State.Expired ||
        state is TvLinkRelay.Receiver.State.AlreadyUsed || state is TvLinkRelay.Receiver.State.Invalid
    // Owner 2026-12-03: the expiry is shown with «Código nuevo» next to it. A clock time worked out once per code, never a
    // per-second countdown (rule 7); «Código nuevo» stays offered while waiting, and is hidden only while a session that
    // arrived is being applied.
    val expiresAt = remember(code) {
        android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(System.currentTimeMillis() + TvLinkCode.TTL_MS))
    }
    val dropped = state is TvLinkRelay.Receiver.State.Disconnected || state is TvLinkRelay.Receiver.State.ServerDown
    // Row 2311: without the relay the phone reaches this device over the Wi-Fi, which Android 17 opens only with this permission.
    val nearbyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(dropped) {
        if (dropped && !LocalNetworkAccess.isGranted(context)) runCatching { nearbyLauncher.launch(LocalNetworkAccess.PERMISSION) }
    }
    val waiting = received == null && signInOk == null &&
        (state is TvLinkRelay.Receiver.State.Connecting || state is TvLinkRelay.Receiver.State.Waiting)
    TvLinkSignInLayout(
        link = TvLinkCode.link(code),
        prettyCode = TvLinkCode.pretty(code),
        onTv = onTv,
        eyebrow = eyebrow,
        status = status,
        statusIsProblem = ended || dropped,
        waiting = waiting,
        expiry = if (waiting) stringResource(R.string.tvlink_pro_expires, expiresAt) else null,
        showReconnect = dropped,
        onReconnect = { ActionLog.tap(ActionId.TVLINK_RECONNECT); receiver.start(code, device, keys) },
        showNewCode = received == null || signInOk == false,
        onNewCode = { ActionLog.tap(ActionId.TVLINK_NEW_CODE); keys = TvLinkKeys.generate() },
        extraActions = extraActions,
    )
}

/**
 * Owner 2026-12-01: «necesito que él pida el QR en la TV y que ese QR ya lleve autoconfigurado todo más la licencia, para evitarle al
 * usuario muchos pasos, y luego de eso empiece con todo». On a TV that cannot play yet (no running demo, no active license), the
 * first thing shown is the QR: scanned with the phone, it brings the license, the Google session and, with them, the library sync.
 * «Configurar sin el móvil» falls through to the usual license screens (demo, key typed by hand). Everywhere else this is a
 * pass-through.
 *
 * Owner 2026-12-03 («a la hora de que se ponga en TV o tablet pida el QR»): also on a TABLET — the form row 895 resolves, never
 * a phone or a foldable — and there only on the first start: while the welcome is still owed ([WelcomeFlow.showWelcome], the
 * same first-run test the welcome uses) and nothing can play yet. A tablet can sign in by itself, so its way out reads
 * «Iniciar sesión en este dispositivo»: the same fall-through to the license screens, then «Conecta tu música» (Google).
 *
 * Tablet yes, foldable never (owner). The window's form alone cannot tell them apart on a cold start: an open foldable reads
 * TABLET until the window manager reports its hinge (the posture starts empty), and one that never reports a hinge stays
 * TABLET. So the hardware decides once ([hasHingeSensor]: a foldable whatever its window says), any FOLDABLE form seen
 * meanwhile rules the tablet screen out for the rest of the gate, and neither the screen nor its relay socket starts until
 * the form has held TABLET into the frame after it appeared; until then a tablet candidate on its first start draws nothing.
 */
@Composable
fun TvFirstRunSetupGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    var done by rememberSaveable {
        // A TV with a license stored was set up already: LicenseGate asks the server about it and says what is wrong, if anything.
        // Without this, 3 days without a check or a TV that starts with its clock wrong asked for the QR again.
        mutableStateOf(!DeviceForm.isTelevision(context) || !LicenseManager.playbackBlocked(context) || LicenseManager.hasStoredKey(context))
    }
    val form = iad1tya.echo.music.ui.utils.LocalDeviceForm.current?.form
    val foldableHardware = remember(context) { hasHingeSensor(context) }
    var sawFoldable by rememberSaveable { mutableStateOf(false) }
    var tabletSettled by remember { mutableStateOf(false) }
    LaunchedEffect(form) {
        tabletSettled = false
        if (form == iad1tya.echo.music.utils.DeviceFormFactor.FOLDABLE) sawFoldable = true
        if (form == iad1tya.echo.music.utils.DeviceFormFactor.TABLET) {
            withFrameNanos { }
            tabletSettled = true
        }
    }
    val tabletCandidate = form == iad1tya.echo.music.utils.DeviceFormFactor.TABLET && !foldableHardware && !sawFoldable
    val tablet = tabletCandidate && tabletSettled
    var tabletDone by rememberSaveable { mutableStateOf(false) }
    val welcomeDone by rememberPreference(iad1tya.echo.music.constants.WelcomeDoneKey, false)
    val lastOpenedVersionCode by rememberPreference(
        iad1tya.echo.music.constants.LastOpenedVersionCodeKey,
        iad1tya.echo.music.ui.screens.welcome.WelcomeFlow.NEVER_OPENED,
    )
    val onboardingArtistsDone by rememberPreference(iad1tya.echo.music.constants.OnboardingArtistsDoneKey, false)
    val termsAcceptedAppVersionCode by rememberPreference(iad1tya.echo.music.constants.TermsAcceptedAppVersionKey, 0)
    val firstRunSetupOwed = !tabletDone &&
        iad1tya.echo.music.ui.screens.welcome.WelcomeFlow.showWelcome(
            welcomeDone = welcomeDone,
            lastOpenedVersionCode = lastOpenedVersionCode,
            onboardingArtistsDone = onboardingArtistsDone,
            termsAcceptedAppVersionCode = termsAcceptedAppVersionCode,
        ) &&
        LicenseManager.playbackBlocked(context)
    val tabletFirstRun = tablet && firstRunSetupOwed
    if (done && !tabletFirstRun) {
        // The form is still settling: neither the app behind (it would start and be torn down) nor the QR and its socket.
        if (tabletCandidate && firstRunSetupOwed) return
        content()
        return
    }
    val remote = iad1tya.echo.music.ui.utils.rememberIsTvOrCar()
    // Outside the app's theme (it sits before the license gate, like the license screens, which set their own dark scheme):
    // the TV design's flat grey ground (ui/tv/TvDesign.kt) with Aura's accent.
    MaterialTheme(
        colorScheme = androidx.compose.material3.darkColorScheme(
            primary = iad1tya.echo.music.ui.newui.AuraPalette.Teal,
            onPrimary = iad1tya.echo.music.ui.newui.AuraPalette.OnAccent,
            background = iad1tya.echo.music.ui.tv.TvColors.Ground,
            onBackground = iad1tya.echo.music.ui.tv.TvColors.OnGround,
            surface = iad1tya.echo.music.ui.tv.TvColors.Ground,
            onSurface = iad1tya.echo.music.ui.tv.TvColors.OnGround,
            surfaceVariant = iad1tya.echo.music.ui.tv.TvColors.GroundRaised,
            onSurfaceVariant = iad1tya.echo.music.ui.tv.TvColors.OnGroundMuted,
        ),
    ) {
    androidx.compose.material3.Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(horizontal = 48.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            TvLinkReceiveContent(
                onSignedIn = {
                    done = true
                    tabletDone = true
                },
                eyebrow = stringResource(R.string.tvlink_setup_title),
                extraActions = {
                    AuraOutlinedButton(
                        onClick = {
                            if (tablet) ActionLog.tap(ActionId.TVLINK_SETUP_ON_DEVICE) else ActionLog.tap(ActionId.TVLINK_SETUP_SKIP)
                            done = true
                            tabletDone = true
                        },
                        modifier = Modifier.tvFocusable(remote),
                    ) {
                        Text(stringResource(if (tablet) R.string.tvlink_setup_on_device else R.string.tvlink_setup_skip))
                    }
                },
            )
        }
    }
    }
}

/**
 * A hinge-angle sensor (Android 11+), declared as a feature or listed by the sensor service: the hardware of a foldable,
 * known from the first frame whether it is open or closed. Only a lookup; no listener is registered.
 */
internal fun hasHingeSensor(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
    if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE)) return true
    val sensors = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    return sensors?.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE) != null
}

private sealed interface SendPhase {
    data object Idle : SendPhase
    data object Checking : SendPhase
    /**
     * [ownDevices]: asked before sharing, when it lets go of that many devices but this one. [refused]: why it cannot be shared.
     * [emailFor]: the purchase email is asked before sending, to a device of this person (true) or of another one (false).
     */
    class Confirm(
        val code: String,
        val device: String,
        val tvKey: ByteArray,
        val ownDevices: Int? = null,
        val refused: Int? = null,
        val emailFor: Boolean? = null,
        val emailProblem: Int? = null,
    ) : SendPhase
    data class Sending(val code: String, val device: String) : SendPhase
    data class Sent(val device: String, val delivered: Boolean) : SendPhase
    data class Failed(val why: TvLinkRelay.Failure) : SendPhase
}

/**
 * Registry row 907 — Ajustes ▸ Cuentas ▸ «Iniciar sesión en la TV» (signed in only), also opened by the TV's QR
 * (`echomusic://tvlogin?c=…`, MainActivity). The code is typed (or arrives from the QR); the phone first opens the TV's sealed
 * hello and asks, naming that device, before anything is sent. Nothing is ever sent on its own: only «Enviar sesión» does it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TvLinkSendScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    initialCode: String?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Keyed on the code: a new QR scanned while this screen is open reuses the same entry (launchSingleTop) with a new argument,
    // and must replace the old code and its confirmation, never send to the dead one.
    var input by rememberSaveable(initialCode) { mutableStateOf(initialCode?.let(TvLinkCode::normalize)?.let(TvLinkCode::pretty).orEmpty()) }
    var phase by remember(initialCode) { mutableStateOf<SendPhase>(SendPhase.Idle) }
    // «Enviar sin el correo»: the key travels alone, not with an old email this phone still keeps, which the server would refuse.
    var withoutEmail by remember(initialCode) { mutableStateOf(false) }
    val latestCode by rememberUpdatedState(initialCode)
    val (accountEmail) = rememberPreference(AccountEmailKey, "")
    // Most people buy with the account they listen with: then it is one tap.
    var purchaseEmail by rememberSaveable(accountEmail) { mutableStateOf(accountEmail) }
    val (cookie) = rememberPreference(InnerTubeCookieKey, "")
    // Owner 2026-12-01: the QR also carries the Aura license, so a phone with a license and no Google session can set the TV up too.
    val licenseKey = remember { LicenseManager.storedKey(context) }
    val signedIn = isLoggedCookie(cookie) || licenseKey != null

    var askedNearby by remember(initialCode) { mutableStateOf(false) }
    var nearbyAnswers by remember { mutableStateOf(0) }
    val nearbyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { nearbyAnswers++ }

    // One at a time: an older one still waiting for the server would close the Wi-Fi way of the code that replaced it (row 2311).
    var checking by remember { mutableStateOf<Job?>(null) }
    fun check() {
        val normalized = TvLinkCode.normalize(input) ?: return
        phase = SendPhase.Checking
        checking?.cancel()
        checking = scope.launch {
            val r = TvLinkRelay.helloOf(context, normalized)
            // Another code typed or scanned meanwhile: this answer is about a device nobody is asking about any more.
            if (TvLinkCode.normalize(input) != normalized) return@launch
            when (r) {
                is TvLinkRelay.Outcome.Ok -> phase = SendPhase.Confirm(normalized, r.value.device, r.value.publicKey)
                is TvLinkRelay.Outcome.Failed -> {
                    // «No such code» may be a server that came back after the other device tried it, but only for a scanned code: a typed one
                    // is more likely wrong, and asks for nothing.
                    val nearby = when (r.why) {
                        TvLinkRelay.Failure.SERVER, TvLinkRelay.Failure.NETWORK -> true
                        TvLinkRelay.Failure.NO_LINK -> initialCode?.let(TvLinkCode::normalize) == normalized
                        else -> false
                    }
                    // Row 2311: the other device may be on this same Wi-Fi, which Android 17 opens only with this permission.
                    if (nearby && !askedNearby && !LocalNetworkAccess.isGranted(context)) {
                        askedNearby = true
                        if (runCatching { nearbyLauncher.launch(LocalNetworkAccess.PERMISSION) }.isSuccess) return@launch
                    }
                    phase = SendPhase.Failed(r.why)
                }
            }
        }
    }
    LaunchedEffect(nearbyAnswers) { if (nearbyAnswers > 0) check() }
    // A session on its way is not cut by leaving the screen: the send closes it, or its own time limit does.
    DisposableEffect(initialCode) {
        onDispose {
            checking?.cancel()
            if (phase !is SendPhase.Sending) TvLinkRelay.closeNearby()
        }
    }

    // A QR opened from the camera fills the code and asks straight away (it still waits for «Enviar sesión»).
    LaunchedEffect(initialCode) { if (signedIn && TvLinkCode.normalize(input) != null && initialCode != null) check() }

    TvLinkScaffold(navController, scrollBehavior, stringResource(R.string.tvlink_send_title)) {
        if (!signedIn) {
            Text(stringResource(R.string.sync_login_required), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { ActionLog.tap(ActionId.TVLINK_LOGIN); navController.navigate("login") }) { Text(stringResource(R.string.login)) }
        } else {
            Text(stringResource(R.string.tvlink_send_howto), style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(
                value = input,
                onValueChange = {
                    input = TvLinkCode.typing(it)
                    checking?.cancel()
                    if (phase !is SendPhase.Sending) phase = SendPhase.Idle
                },
                label = { Text(stringResource(R.string.tvlink_code_label)) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier.fillMaxWidth(),
            )
            when (val p = phase) {
                SendPhase.Idle -> Button(onClick = { ActionLog.tap(ActionId.TVLINK_CONTINUE); check() }, enabled = TvLinkCode.normalize(input) != null) {
                    Text(stringResource(R.string.tvlink_continue))
                }
                SendPhase.Checking -> Text(stringResource(R.string.tvlink_checking))
                is SendPhase.Confirm -> {
                    if (p.ownDevices == null) Text(stringResource(R.string.tvlink_confirm, p.device), style = MaterialTheme.typography.titleMedium)
                    // Owner 2026-12-26 (card «Preguntar de quién es el aparato»): somebody else's device gets the license alone, never this
                    // phone's Google session nor its sync room.
                    val send = { mine: Boolean ->
                        phase = SendPhase.Sending(p.code, p.device)
                        scope.launch {
                            // Sharing stops this person's other devices: not for a code that is gone by now.
                            if (!mine) {
                                val still = TvLinkRelay.helloOf(context, p.code)
                                if (still is TvLinkRelay.Outcome.Failed) {
                                    phase = SendPhase.Failed(still.why)
                                    return@launch
                                }
                            }
                            // The place of the other person first: without it their device would be turned away.
                            if (!mine && !LicenseManager.share(context)) {
                                phase = SendPhase.Failed(TvLinkRelay.Failure.NETWORK)
                                return@launch
                            }
                            val prefs = context.dataStore.data.first()
                            // Owner 2026-12-03: the TV also joins this phone's connected devices (its sync room).
                            val pairing = if (!mine) iad1tya.echo.music.tvlink.TvLinkPairing.Plan.None else iad1tya.echo.music.tvlink.TvLinkPairing.plan(
                                phoneCode = prefs[iad1tya.echo.music.devicesync.DeviceSyncCodeKey],
                                autoPairOn = prefs[iad1tya.echo.music.devicesync.DeviceSyncAutoKey] ?: true,
                                hasLicenseRoom = LicenseManager.syncIdentity(context) != null,
                            ) { iad1tya.echo.music.devicesync.SyncCode.normalize(iad1tya.echo.music.devicesync.SyncCode.generate()).orEmpty() }
                            val syncCode = (pairing as? iad1tya.echo.music.tvlink.TvLinkPairing.Plan.Code)?.code.orEmpty()
                            // A code made for this link is stored BEFORE it is sent: the phone always has the code the TV may get
                            // (even if this screen is left mid-send, or the TV picks it up later).
                            if (pairing is iad1tya.echo.music.tvlink.TvLinkPairing.Plan.Code && pairing.created) {
                                context.dataStore.edit { it[iad1tya.echo.music.devicesync.DeviceSyncCodeKey] = syncCode }
                            }
                            val session = TvLinkSession(
                                // Only a signed-in Google session travels; without one the TV gets the license alone.
                                cookie = prefs[InnerTubeCookieKey].orEmpty().takeIf { mine && isLoggedCookie(it) }.orEmpty(),
                                visitorData = if (mine) prefs[VisitorDataKey].orEmpty() else "",
                                dataSyncId = if (mine) prefs[DataSyncIdKey].orEmpty() else "",
                                fromDevice = TvLinkRelay.thisDevice(),
                                licenseKey = LicenseManager.storedKey(context).orEmpty(),
                                licenseEmail = if (withoutEmail) "" else LicenseManager.purchaseIdentity(context)?.second.orEmpty(),
                                // Only on the person's own devices: somebody else's follows the account that signs in there.
                                licenseOwner = if (mine) LicenseManager.ownerTags(context) else emptyList(),
                                syncCode = syncCode,
                                syncServer = if (mine) prefs[iad1tya.echo.music.devicesync.DeviceSyncServerKey].orEmpty().trim() else "",
                                syncPairing = when (pairing) {
                                    is iad1tya.echo.music.tvlink.TvLinkPairing.Plan.Code -> iad1tya.echo.music.tvlink.TvLinkPayload.PAIR_CODE
                                    iad1tya.echo.music.tvlink.TvLinkPairing.Plan.License -> iad1tya.echo.music.tvlink.TvLinkPayload.PAIR_LICENSE
                                    iad1tya.echo.music.tvlink.TvLinkPairing.Plan.None -> ""
                                },
                            )
                            phase = when (val r = TvLinkRelay.send(context, p.code, p.tvKey, session)) {
                                is TvLinkRelay.Outcome.Ok -> SendPhase.Sent(p.device, r.value)
                                is TvLinkRelay.Outcome.Failed -> SendPhase.Failed(r.why)
                            }
                        }
                    }
                    // Owner 2026-12-26: shared, each person has one device. Whoever has more is told before any of theirs stops.
                    fun confirm(ownDevices: Int? = null, refused: Int? = null, emailFor: Boolean? = null, emailProblem: Int? = null) =
                        SendPhase.Confirm(p.code, p.device, p.tvKey, ownDevices, refused, emailFor, emailProblem)
                    // Another code typed or scanned meanwhile: the answer is for a device nobody is asking about any more.
                    val replaced = { latestCode != initialCode || phase !is SendPhase.Checking || TvLinkCode.normalize(input) != p.code }
                    val askToShare = {
                        phase = SendPhase.Checking
                        scope.launch {
                            val info = LicenseManager.shareInfo(context)
                            if (replaced()) return@launch
                            when {
                                info == null -> phase = SendPhase.Failed(TvLinkRelay.Failure.NETWORK)
                                // Told just now that it is a master key: the button is gone.
                                info.masterKey -> phase = confirm()
                                !info.emailVerified -> phase = confirm(emailFor = false)
                                info.sharedNow -> phase = confirm(refused = R.string.tvlink_share_already)
                                info.ownDevices > 1 -> phase = confirm(ownDevices = info.ownDevices)
                                else -> send(false)
                            }
                        }
                    }
                    // Owner 2026-12-26: «el objetivo es que solo lean el QR y se pueda activar». Whatever the license lacks is asked here.
                    val sendMine = {
                        withoutEmail = false
                        phase = SendPhase.Checking
                        scope.launch {
                            val needed = LicenseManager.needsPurchaseEmail(context)
                            if (replaced()) return@launch
                            if (needed) phase = confirm(emailFor = true) else send(true)
                        }
                    }
                    if (p.emailFor != null) {
                        val mine = p.emailFor
                        Text(stringResource(R.string.tvlink_email_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.tvlink_email_body), style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(
                            value = purchaseEmail,
                            onValueChange = { purchaseEmail = it },
                            label = { Text(stringResource(R.string.tvlink_email_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        p.emailProblem?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                        Button(
                            onClick = {
                                ActionLog.tap(ActionId.TVLINK_EMAIL_CONTINUE)
                                withoutEmail = false
                                phase = SendPhase.Checking
                                scope.launch {
                                    val status = LicenseManager.addPurchaseEmail(context, purchaseEmail)
                                    if (status == LicenseStatus.ACTIVE) iad1tya.echo.music.devicesync.DeviceSyncHub.pairingRefresh.value++
                                    if (replaced()) return@launch
                                    when (status) {
                                        LicenseStatus.ACTIVE -> if (mine) send(true) else askToShare()
                                        LicenseStatus.EMAIL_MISMATCH -> phase = confirm(emailFor = mine, emailProblem = R.string.tvlink_email_wrong)
                                        LicenseStatus.NETWORK_ERROR -> phase = confirm(emailFor = mine, emailProblem = R.string.tvlink_err_network)
                                        else -> phase = confirm(emailFor = mine, emailProblem = R.string.tvlink_email_failed)
                                    }
                                }
                            },
                            enabled = purchaseEmail.contains('@'),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.tvlink_continue)) }
                        AuraOutlinedButton(
                            onClick = {
                                ActionLog.tap(ActionId.TVLINK_EMAIL_SKIP)
                                withoutEmail = mine
                                if (mine) send(true) else phase = confirm(refused = R.string.tvlink_share_needs_email)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(if (mine) R.string.tvlink_email_skip else android.R.string.cancel)) }
                        return@TvLinkScaffold
                    }
                    if (p.ownDevices != null) {
                        val others = p.ownDevices - 1
                        Text(
                            stringResource(R.string.tvlink_share_in_use, p.ownDevices),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(stringResource(R.string.tvlink_share_title), style = MaterialTheme.typography.titleMedium)
                        Text(pluralStringResource(R.plurals.tvlink_share_warning, others, others), style = MaterialTheme.typography.bodyMedium)
                        Text(stringResource(R.string.tvlink_share_back), style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = { ActionLog.tap(ActionId.TVLINK_SHARE_CONFIRM); send(false) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.tvlink_share_confirm))
                        }
                        AuraOutlinedButton(
                            onClick = { ActionLog.tap(ActionId.TVLINK_SHARE_CANCEL); phase = SendPhase.Confirm(p.code, p.device, p.tvKey) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.tvlink_share_cancel)) }
                        return@TvLinkScaffold
                    }
                    Button(onClick = { ActionLog.tap(ActionId.TVLINK_SEND); sendMine() }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.tvlink_send))
                    }
                    Text(stringResource(R.string.tvlink_send_mine_desc, LicenseManager.ownDeviceLimit(context)), style = MaterialTheme.typography.bodySmall)
                    if (LicenseManager.mayShare(context)) {
                        AuraOutlinedButton(
                            onClick = { ActionLog.tap(ActionId.TVLINK_SEND_LICENSE); askToShare() },
                            enabled = p.refused == null,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.tvlink_send_other))
                        }
                        Text(stringResource(p.refused ?: R.string.tvlink_send_other_desc), style = MaterialTheme.typography.bodySmall)
                    }
                    AuraOutlinedButton(onClick = { ActionLog.tap(ActionId.TVLINK_CANCEL); TvLinkRelay.closeNearby(); phase = SendPhase.Idle }) { Text(stringResource(android.R.string.cancel)) }
                }
                is SendPhase.Sending -> Text(stringResource(R.string.tvlink_checking))
                is SendPhase.Sent -> Text(
                    stringResource(if (p.delivered) R.string.tvlink_sent else R.string.tvlink_sent_later, p.device),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                is SendPhase.Failed -> {
                    Text(
                        stringResource(
                            when (p.why) {
                                TvLinkRelay.Failure.NO_LINK -> R.string.tvlink_err_no_link
                                TvLinkRelay.Failure.WRONG_CODE -> R.string.tvlink_err_wrong_code
                                TvLinkRelay.Failure.ALREADY_USED -> R.string.tvlink_err_used
                                TvLinkRelay.Failure.SERVER -> R.string.tvlink_err_server
                                TvLinkRelay.Failure.TOO_BIG, TvLinkRelay.Failure.NETWORK -> R.string.tvlink_err_network
                            },
                        ),
                        color = MaterialTheme.colorScheme.error,
                    )
                    Button(onClick = { ActionLog.tap(ActionId.TVLINK_CONTINUE); check() }, enabled = TvLinkCode.normalize(input) != null) {
                        Text(stringResource(R.string.tvlink_continue))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TvLinkScaffold(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    title: String,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    // Row 1137: on «C · Dial» the page's content sits on a group's opaque plate.
    val dialPlate = iad1tya.echo.music.ui.component.auraSettingsDialOn()
    Scaffold(
        topBar = {
            AuraTopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = { ActionLog.tap(ActionId.TVLINK_BACK); navController.navigateUp() }, onLongClick = null) {
                        Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal))
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .then(
                    if (dialPlate) {
                        Modifier
                            .clip(iad1tya.echo.music.ui.component.AuraSettingsDialPlateShape)
                            .background(iad1tya.echo.music.ui.component.AuraSettingsDialPlateFill)
                            .padding(16.dp)
                    } else {
                        Modifier
                    },
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}
