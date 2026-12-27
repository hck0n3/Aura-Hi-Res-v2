package iad1tya.echo.music.license

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import iad1tya.echo.music.license.LicenseLogic.AppState
import kotlinx.coroutines.launch

/**
 * Wraps the whole app: evaluates the license on entry and shows the proper gate screen, or the real
 * app content when entitled (DEMO or active subscription).
 */
@Composable
fun LicenseGate(appContent: @Composable () -> Unit) {
    // Private test build (-Pnosub=true): no subscription gate, go straight into the app.
    if (!iad1tya.echo.music.BuildConfig.REQUIRE_SUBSCRIPTION) {
        appContent()
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Start from the last cached state so re-verification runs in the background without flashing the
    // "verificando licencia" screen on every open; that screen only shows on the very first run.
    var appState by remember { mutableStateOf(LicenseManager.lastResolvedState(context)) }
    // Saveable: if Android kills the app while the payment is open, the user comes back to the key screen that reads the
    // license key from the clipboard, not to the welcome screen.
    var showEntry by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // Owner 2026-12-21: «Suscribirme» opens the payment link at once, over the key screen that catches the key on return.
    var openCheckout by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    fun refresh(closeEntry: Boolean = true) {
        if (closeEntry) {
            showEntry = false
            openCheckout = false
        }
        scope.launch {
            appState = LicenseManager.evaluate(context)
            // The buyer's devices pair by the license (row 531): tell device sync the license may have changed.
            iad1tya.echo.music.devicesync.DeviceSyncHub.pairingRefresh.value++
        }
    }

    // The opening check leaves a restored key screen open (it is only ever true here after the app was killed and recreated).
    LaunchedEffect(Unit) { refresh(closeEntry = false) }

    // Whoever signs in may be the other person of a shared license: the server is told at once, not at the next opening.
    LaunchedEffect(Unit) {
        LicenseManager.accountChanges(context).collect { refresh(closeEntry = false) }
    }

    if (showEntry) {
        SubscriptionEntryScreen(
            onActivated = { refresh() },
            onBack = { showEntry = false; openCheckout = false },
            // Blocked for a reason no email solves, that key is of no use here: the field waits for one typed by hand.
            initialKey = if (LicenseManager.blockedWhy(context) != null) "" else LicenseManager.storedKey(context).orEmpty(),
            openCheckoutOnStart = openCheckout,
        )
        return
    }

    when (val s = appState) {
        null -> LoadingLicenseScreen()
        AppState.DEMO, AppState.SUBSCRIPTION_ACTIVE -> appContent()
        AppState.FIRST_RUN -> ActivationPromptScreen(
            demoExpired = false,
            onTryDemo = {
                appState = null
                scope.launch {
                    // Demo requires a connection (registers the device on the server); if offline we
                    // can't start it — ask the user to connect instead of granting a free local demo.
                    appState = if (LicenseManager.startDemo(context)) LicenseManager.evaluate(context)
                    else AppState.NEEDS_CONNECTION
                }
            },
            onHaveSubscription = { openCheckout = false; showEntry = true },
            onSubscribe = { openCheckout = true; showEntry = true },
        )
        AppState.DEMO_EXPIRED -> ActivationPromptScreen(
            demoExpired = true,
            onTryDemo = null,
            onHaveSubscription = { openCheckout = false; showEntry = true },
            onSubscribe = { openCheckout = true; showEntry = true },
        )
        AppState.SUBSCRIPTION_EXPIRED -> RenewScreen(onActivated = { refresh() })
        AppState.NEEDS_CONNECTION -> NeedsConnectionScreen(onRetry = { refresh() })
        AppState.DEVICE_BLOCKED ->
            if (LicenseManager.blockedWhy(context) != null) DeviceSharedScreen(
                why = LicenseManager.blockedWhy(context),
                onRetry = { refresh() },
                onHaveSubscription = { openCheckout = false; showEntry = true },
                onSubscribe = { openCheckout = true; showEntry = true },
            )
            else DeviceBlockedScreen(onRetry = { refresh() }, onEnterEmail = { showEntry = true })
    }
}
