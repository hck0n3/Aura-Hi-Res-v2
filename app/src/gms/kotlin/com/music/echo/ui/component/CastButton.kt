

package iad1tya.echo.music.ui.component

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastContext
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.EnableGoogleCastKey
import iad1tya.echo.music.playback.LocalNetworkAccess
import iad1tya.echo.music.ui.newui.unstealableClick
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.rememberPreference
import timber.log.Timber
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/** Side of the Cast button's real touch target. The Aura and classic players size their outer box to this. */
val CAST_TOUCH_TARGET = 64.dp

/**
 * A Composable Cast button that shows available Cast devices.
 * Uses the app's MenuState to show a styled bottom sheet.
 */
@Composable
fun CastButton(
    modifier: Modifier = Modifier,
    tintColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    val onCastClick = rememberCastPickerOpener() ?: return
    val castHandler = LocalPlayerConnection.current?.service?.castConnectionHandler
    val isCasting by castHandler?.isCasting?.collectAsState() ?: remember { mutableStateOf(false) }
    Box(
        modifier = modifier
    ) {
        // Shadow background for cast button
        Box(
            modifier = Modifier
                .size(56.dp)
                .align(Alignment.Center)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.4f),
                            Color.Transparent
                        )
                    )
                )
        )

        // Cast button
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                // 48dp: Android's minimum recommended touch target (was 40dp — still under it, so
                // taps near the edge kept missing and leaking to gestures underneath, per owner
                // report). The drawn icon stays 24dp, centred the same way; only the hit area grows.
                //
                // Registry 424 (owner 2026-10-18, FIFTH report: «hay que darle varias veces… haz más grande el
                // área del touch»): 48 dp is the MINIMUM, and a thumb on a pinned top-corner button lands off-centre.
                // The hit area is now 64 dp ([CAST_TOUCH_TARGET]); the drawn icon is still 24 dp. Both callers size
                // their outer box to the same value or Compose clips hit-testing to the smaller one.
                .size(CAST_TOUCH_TARGET)
                .align(Alignment.Center)
                .clip(RoundedCornerShape(CAST_TOUCH_TARGET / 2))
                // TV/car: visible D-pad focus ring observing the .clickable below (same pattern as the
                // player's transport buttons) — the button is pinned top-right of the expanded player.
                .tvFocusable(iad1tya.echo.music.ui.utils.rememberIsTvOrCar(), RoundedCornerShape(CAST_TOUCH_TARGET / 2))
                .unstealableClick(onCastClick)
                .clickable(onClick = onCastClick)
        ) {
            Image(
                painter = painterResource(
                    if (isCasting) R.drawable.cast_connected else R.drawable.cast
                ),
                contentDescription = if (isCasting) "Stop casting" else "Cast",
                colorFilter = ColorFilter.tint(
                    if (isCasting) MaterialTheme.colorScheme.primary else tintColor
                ),
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/**
 * What a tap on [CastButton] does (the device picker, or its notice), for the new player design's ⋯ menu (owner 2026-12-09:
 * «quítalo del reproductor, que quede en el menú de los tres puntos»); null while «Google Cast» is off. Compose it where the
 * player stays composed, not inside the menu: the local network request below needs its launcher after the menu closes.
 */
@Composable
fun rememberCastPickerOpener(): (() -> Unit)? {
    val context = LocalContext.current
    val playerConnection = LocalPlayerConnection.current
    val menuState = LocalMenuState.current
    
    var castAvailable by remember { mutableStateOf(false) }
    var mediaRouter by remember { mutableStateOf<MediaRouter?>(null) }
    var routeSelector by remember { mutableStateOf<MediaRouteSelector?>(null) }
    var availableRoutes by remember { mutableStateOf<List<MediaRouter.RouteInfo>>(emptyList()) }
    
    val (enableGoogleCast) = rememberPreference(
        key = EnableGoogleCastKey,
        defaultValue = true
    )
    
    // Get cast state from service
    val castHandler = playerConnection?.service?.castConnectionHandler
    val isCasting by castHandler?.isCasting?.collectAsState() ?: remember { mutableStateOf(false) }
    val isConnecting by castHandler?.isConnecting?.collectAsState() ?: remember { mutableStateOf(false) }
    val castDeviceName by castHandler?.castDeviceName?.collectAsState() ?: remember { mutableStateOf(null) }
    
    // Get current media metadata
    val currentMetadata by playerConnection?.mediaMetadata?.collectAsState() ?: remember { mutableStateOf(null) }

    // Registry row 864: Android 17 asks for local network access («Dispositivos cercanos») before the TV may fetch a video
    // through the phone (CastMediaRelay). Asked when a TV is picked, the moment casting is chosen. Casting goes on whatever
    // the answer; without it a video the TV cannot fetch itself plays as audio with its notice.
    val localNetworkLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Timber.i("CAST_LOCAL_NETWORK granted=%b", granted)
        // The first video may already have fallen back to audio while the dialog was open: put it back on video.
        if (granted) castHandler?.onLocalNetworkGranted()
    }

    // Check if Cast is available and disconnect if disabled while casting
    LaunchedEffect(enableGoogleCast) {
        if (!enableGoogleCast) {
            // Disconnect from Cast if currently casting
            if (isCasting) {
                playerConnection?.service?.castConnectionHandler?.disconnect()
            }
            castAvailable = false
            mediaRouter = null
            routeSelector = null
            availableRoutes = emptyList()
            return@LaunchedEffect
        }
        try {
            CastContext.getSharedInstance(context)
            mediaRouter = MediaRouter.getInstance(context)
            routeSelector = MediaRouteSelector.Builder()
                .addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID))
                .build()
            // Reinitialize the Cast handler to ensure it's ready
            playerConnection?.service?.castConnectionHandler?.initialize()
            castAvailable = true
        } catch (e: Exception) {
            Timber.d("Cast not available: ${e.message}")
            castAvailable = false
        }
    }
    
    // NO MediaRouter callback while the picker is closed: ACTIVE discovery (Wi-Fi/mDNS scanning) is
    // expensive — per Google Cast guidance it must never run for the whole expanded-player lifetime
    // (multi-hour sessions → radio/battery drain). The button itself renders from CastContext
    // availability + the cast handler's connection state alone; the route list is snapshotted on
    // click and then kept live by a discovery callback registered ONLY while the CastPickerSheet is
    // open (see the DisposableEffect inside menuState.show below).

    // Owner report (ronda 5): "a veces tengo que tocar varias veces el botón cast para que
    // reaccione". Causa: este Box entero solo se componía cuando `castAvailable` ya era true, y
    // esa bandera la pone el LaunchedEffect de arriba DESPUÉS de que CastContext.getSharedInstance()
    // termine — una llamada real a Play Services, no instantánea. Cada vez que se abre el
    // reproductor completo (donde vive este botón) ese efecto vuelve a correr desde cero, así que
    // durante esa ventana el botón NO EXISTE — un toque ahí no falla ni se ignora, literalmente no
    // hay nada que tocar, y el usuario lo repite hasta que por fin aparece. El botón ahora se
    // compone siempre que el ajuste está encendido; el propio `.clickable` de abajo hace la
    // inicialización en el momento si `LaunchedEffect` todavía no terminó, así que el primer toque
    // SIEMPRE hace algo (abre el selector, o un aviso si Cast de verdad no está disponible) en vez de
    // no reaccionar.
    // The whole tap, as ONE action shared by two paths (owner 2026-10-15, 4th report: «el botón de transmitir hay que
    // darle varias veces»). [unstealableClick] owns the gesture from the INITIAL pass and fires on lift inside the
    // button even if the thumb rolled a few pixels — a plain `clickable` is cancelled the moment any ancestor (the
    // player sheet's drag, the cover's swipe) claims the movement. The `clickable` stays for TalkBack, which invokes
    // the semantics action, not the gesture; both call this, and the second sheet it would open is the same one.
    val onCastClick: () -> Unit = fun() {
        ActionLog.tap(ActionId.CAST_BUTTON)
        if (currentMetadata == null && !isCasting) {
            Toast.makeText(context, "Play a song first to cast", Toast.LENGTH_SHORT).show()
            return
        }

        // First tap can land before the LaunchedEffect above finishes its (real, non-
        // instant) CastContext.getSharedInstance() call — do the same setup right here so
        // this tap still does something instead of silently going nowhere. Cheap on every
        // later tap: the Cast SDK caches its own singleton, so this is then just a few
        // field reads.
        if (!castAvailable || mediaRouter == null || routeSelector == null) {
            runCatching {
                CastContext.getSharedInstance(context)
                mediaRouter = MediaRouter.getInstance(context)
                routeSelector = MediaRouteSelector.Builder()
                    .addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID))
                    .build()
                playerConnection?.service?.castConnectionHandler?.initialize()
                castAvailable = true
            }.onFailure { e ->
                Timber.d("Cast not available: ${e.message}")
                Toast.makeText(context, "Cast no está disponible ahora mismo", Toast.LENGTH_SHORT).show()
                return
            }
        }

        // Refresh the route snapshot before showing the sheet (cheap — reads MediaRouter's
        // current list, no scan). Active discovery then fills it in while the sheet is open.
        routeSelector?.let { selector ->
            updateRoutes(mediaRouter, selector) { availableRoutes = it }
        }

        // Get current connected route if casting
        val currentRoute = if (isCasting) {
            mediaRouter?.routes?.find { route ->
                routeSelector?.let { selector ->
                    route.matchesSelector(selector) && route.isSelected
                } == true
            }
        } else null

        // Show bottom sheet with cast picker
        menuState.show {
            // ACTIVE discovery scoped to the sheet: registering here starts scanning when
            // the picker composes and onDispose stops it as soon as the sheet is dismissed
            // (any path — route picked, disconnect, scrim tap, replaced by another menu).
            DisposableEffect(Unit) {
                val router = mediaRouter
                val selector = routeSelector
                val callback = object : MediaRouter.Callback() {
                    override fun onRouteAdded(r: MediaRouter, route: MediaRouter.RouteInfo) {
                        updateRoutes(r, selector) { availableRoutes = it }
                    }

                    override fun onRouteRemoved(r: MediaRouter, route: MediaRouter.RouteInfo) {
                        updateRoutes(r, selector) { availableRoutes = it }
                    }

                    override fun onRouteChanged(r: MediaRouter, route: MediaRouter.RouteInfo) {
                        updateRoutes(r, selector) { availableRoutes = it }
                    }
                }
                if (router != null && selector != null) {
                    router.addCallback(selector, callback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
                    updateRoutes(router, selector) { availableRoutes = it }
                }
                onDispose { router?.removeCallback(callback) }
            }
            CastPickerSheet(
                routes = availableRoutes,
                isConnecting = isConnecting,
                currentlyConnectedRoute = currentRoute,
                onRouteSelected = { route ->
                    if (!LocalNetworkAccess.isGranted(context)) {
                        // launch() throws once this button has left composition; casting must not depend on it.
                        runCatching { localNetworkLauncher.launch(LocalNetworkAccess.PERMISSION) }
                    }
                    castHandler?.connectToRoute(route)
                    menuState.dismiss()
                },
                onDisconnect = {
                    castHandler?.disconnect()
                    menuState.dismiss()
                }
            )
        }
    }

    return if (enableGoogleCast) onCastClick else null
}

private fun updateRoutes(
    router: MediaRouter?,
    selector: MediaRouteSelector?,
    onUpdate: (List<MediaRouter.RouteInfo>) -> Unit
) {
    if (router == null || selector == null) {
        onUpdate(emptyList())
        return
    }
    val routes = router.routes.filter { route ->
        route.matchesSelector(selector) && !route.isDefault
    }
    onUpdate(routes)
}
