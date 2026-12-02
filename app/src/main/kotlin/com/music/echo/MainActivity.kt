
// Ronda 5: SharedTransitionLayout (transición hero de portada de álbum) toca el tipo experimental
// SharedTransitionScope en el composable que envuelve el NavHost — opt-in a nivel de archivo en vez de
// cazar esa función específica en un archivo de más de 2000 líneas.
@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package iad1tya.echo.music
import iad1tya.echo.music.ui.screens.settings.RingtoneViewModel
import iad1tya.echo.music.ui.component.RingtoneTrimmerDialog
import iad1tya.echo.music.ui.component.RingtoneProgressDialog
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue


import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.Display
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.blur
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.coroutineScope
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.toBitmap
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import iad1tya.echo.music.constants.AppBarHeight
import iad1tya.echo.music.constants.AppLanguageKey
import iad1tya.echo.music.constants.DarkModeKey
import iad1tya.echo.music.constants.DefaultOpenTabKey
import iad1tya.echo.music.constants.DisableScreenshotKey
import iad1tya.echo.music.constants.DynamicThemeKey
import iad1tya.echo.music.constants.EnableHighRefreshRateKey
import iad1tya.echo.music.constants.GlobalHapticsKey
import iad1tya.echo.music.constants.FloatingToolbarBottomPadding
import iad1tya.echo.music.constants.FloatingToolbarHorizontalPadding
import iad1tya.echo.music.constants.ListenTogetherInTopBarKey
import iad1tya.echo.music.constants.ListenTogetherUsernameKey
import iad1tya.echo.music.constants.MiniPlayerBottomSpacing
import iad1tya.echo.music.constants.MiniPlayerHeight
import iad1tya.echo.music.constants.NavigationBarAnimationSpec
import iad1tya.echo.music.constants.NavigationBarHeight
import iad1tya.echo.music.echomusic.updater.checkForUpdate
import iad1tya.echo.music.echomusic.updater.getAutoUpdateCheckSetting
import iad1tya.echo.music.echomusic.updater.isNewerVersion
import iad1tya.echo.music.echomusic.updater.saveUpdateAvailableState
import iad1tya.echo.music.echomusic.updater.getUpdateNotificationsSetting
import androidx.datastore.preferences.core.edit
import android.util.Log
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import iad1tya.echo.music.constants.OfflineModeKey
import iad1tya.echo.music.constants.PauseListenHistoryKey
import iad1tya.echo.music.constants.PauseSearchHistoryKey
import iad1tya.echo.music.constants.PureBlackKey
import iad1tya.echo.music.constants.SYSTEM_DEFAULT
import iad1tya.echo.music.constants.SelectedThemeColorKey
import iad1tya.echo.music.constants.StopMusicOnTaskClearKey
import iad1tya.echo.music.constants.UseNewMiniPlayerDesignKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.SearchHistory
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.extensions.toEnum
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.migration.TidalAuthCallbackBus
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.DownloadUtil
import iad1tya.echo.music.playback.MusicService
import iad1tya.echo.music.playback.MusicService.MusicBinder
import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.playback.PreviousQueueOffer
import iad1tya.echo.music.playback.PreviousQueueRule
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.recognition.RecognitionForegroundService
import iad1tya.echo.music.utils.coil.LocalAudioArtFetcher
import iad1tya.echo.music.ui.component.AuraNavMotion
import iad1tya.echo.music.ui.component.AppNavigationRail
import iad1tya.echo.music.ui.component.BottomSheetMenu
import iad1tya.echo.music.ui.component.BottomSheetPage
import iad1tya.echo.music.ui.component.BottomSheetVisuals
import iad1tya.echo.music.ui.component.FloatingNavigationToolbar
import iad1tya.echo.music.ui.component.GlassEffectConfig
import iad1tya.echo.music.ui.component.LocalAppBackdrop
import iad1tya.echo.music.ui.component.LocalGlassEffectConfig
import iad1tya.echo.music.ui.component.backdrop.backdrops.layerBackdrop
import iad1tya.echo.music.ui.component.backdrop.backdrops.rememberLayerBackdrop
import iad1tya.echo.music.ui.component.isGlassEligible
import iad1tya.echo.music.constants.LiquidGlassBlurRadiusKey
import iad1tya.echo.music.constants.LiquidGlassChromaticAberrationKey
import iad1tya.echo.music.constants.LiquidGlassDepthEffectKey
import iad1tya.echo.music.constants.LiquidGlassGlobalEnabledKey
import iad1tya.echo.music.constants.LiquidGlassLensAmountKey
import iad1tya.echo.music.constants.LiquidGlassLensHeightKey
import iad1tya.echo.music.constants.LiquidGlassMiniPlayerEnabledKey
import iad1tya.echo.music.constants.LiquidGlassNavBarEnabledKey
import iad1tya.echo.music.constants.LiquidGlassInteractiveKey
import iad1tya.echo.music.constants.LiquidGlassPlayerEnabledKey
import iad1tya.echo.music.constants.LiquidGlassSurfaceOpacityKey
import iad1tya.echo.music.constants.LiquidGlassSurfaceTintColorKey
import iad1tya.echo.music.constants.LiquidGlassTextColorKey
import iad1tya.echo.music.constants.LiquidGlassVibrancyKey
import iad1tya.echo.music.ui.component.LocalBottomSheetPageState
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.rememberBottomSheetState
import iad1tya.echo.music.ui.component.shimmer.ShimmerTheme
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.ui.newui.AuraAmbientMotionTicker
import iad1tya.echo.music.ui.newui.AuraGlobalActions
import iad1tya.echo.music.ui.newui.HomeShortcut
import iad1tya.echo.music.ui.newui.LocalAuraHomeShortcut
import iad1tya.echo.music.ui.newui.AuraNavBarHeight
import iad1tya.echo.music.ui.newui.AuraNavigationBar
import iad1tya.echo.music.ui.newui.AuraWideBarMargin
import iad1tya.echo.music.ui.newui.AuraWideNavCapsule
import iad1tya.echo.music.ui.newui.AuraWideNavGap
import iad1tya.echo.music.ui.newui.AuraWidePlayerMode
import iad1tya.echo.music.ui.newui.LocalAuraMiniStartInset
import iad1tya.echo.music.ui.newui.LocalAuraWidePlayerMode
import iad1tya.echo.music.ui.newui.auraShellScreenBackground
import iad1tya.echo.music.ui.newui.auraWideNavWidth
import iad1tya.echo.music.ui.newui.auraWidePlayerPaneWidth
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraPaletteSync
import iad1tya.echo.music.ui.newui.BottomSheetPlayerHost
import iad1tya.echo.music.ui.newui.LocalAuraTopActions
import iad1tya.echo.music.ui.newui.ShellScrollBus
import iad1tya.echo.music.ui.newui.shellGlass
import iad1tya.echo.music.ui.newui.shellHazeSource
import iad1tya.echo.music.ui.newui.rememberNewUiEnabled
import iad1tya.echo.music.ui.player.NowPlayingSidePanel
import iad1tya.echo.music.ui.screens.Screens
import iad1tya.echo.music.widget.PlaylistWidgetReceiver
import iad1tya.echo.music.ui.screens.SettingDialoge
import iad1tya.echo.music.license.LicenseGate
import iad1tya.echo.music.ui.screens.WelcomeDialog
import iad1tya.echo.music.ui.screens.navigationBuilder
import iad1tya.echo.music.ui.screens.settings.DarkMode
import iad1tya.echo.music.ui.screens.settings.NavigationTab
import iad1tya.echo.music.ui.theme.AccentVividness
import iad1tya.echo.music.ui.theme.BrandAccent
import iad1tya.echo.music.ui.theme.ColorSaver
import iad1tya.echo.music.ui.theme.DefaultThemeColor
import iad1tya.echo.music.ui.theme.echomusicTheme
import iad1tya.echo.music.ui.theme.extractThemeColor
import iad1tya.echo.music.ui.utils.appBarScrollBehavior
import iad1tya.echo.music.ui.utils.navigateToReentryTarget
import iad1tya.echo.music.ui.utils.resetHeightOffset
import iad1tya.echo.music.utils.SyncUtils
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.ui.newui.navigateOnce
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.reportException
import android.content.Context
import iad1tya.echo.music.utils.localeAwareContext
import iad1tya.echo.music.viewmodels.HomeViewModel
import com.valentinilk.shimmer.LocalShimmerTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import javax.inject.Inject
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

@Suppress("DEPRECATION", "ASSIGNED_BUT_NEVER_ACCESSED_VARIABLE")
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    companion object {
        private const val ACTION_SEARCH = "iad1tya.echo.music.action.SEARCH"
        private const val ACTION_LIBRARY = "iad1tya.echo.music.action.LIBRARY"
        // Quick Settings recognition tile opens the app straight to the Recognition screen.
        const val ACTION_RECOGNITION = "iad1tya.echo.music.action.RECOGNITION"
        // With this extra the Recognition screen starts listening immediately (no second tap needed) —
        // used by the tile/widget flow when the mic permission still has to be requested in-app.
        const val EXTRA_AUTO_START_RECOGNITION = "auto_start_recognition"
        // Picture-in-Picture playback controls (system RemoteActions shown when the PiP window is tapped).
        const val PIP_ACTION = "iad1tya.echo.music.action.PIP"
        const val PIP_CONTROL = "control"
        // Playlist widget: tapping a card (anywhere but its play button) opens the app on that target.
        // Values must stay in sync with PlaylistWidgetManager/PlaylistWidgetReceiver.
        private const val ACTION_OPEN_WIDGET_TARGET = "iad1tya.echo.music.action.OPEN_WIDGET_TARGET"
        private const val EXTRA_WIDGET_TARGET_TYPE = "extra_widget_target_type"
        private const val EXTRA_WIDGET_TARGET_ID = "extra_widget_target_id"
        /** Notification / in-app redirect: open Ajustes ▸ Actualizaciones. */
        const val EXTRA_OPEN_UPDATE = "extra_open_update"
        const val EXTRA_UPDATE_TAG = "extra_update_tag"
        private const val STATE_PENDING_LISTEN_INVITE = "pending_listen_invite"
        private const val STATE_PENDING_PAIR_CODE = "pending_pair_code"

        /**
         * The generic "a notification was tapped, go to what it is about" door.
         *
         * Owner report 2026-09-15: app notifications did nothing when tapped — most carried no
         * content intent at all, and the ones that did (Radar de novedades) carried a bare launcher
         * intent, which just reopens the app wherever it was. [iad1tya.echo.music.utils.NotificationTapIntents]
         * builds the PendingIntent; the route it carries is ALLOW-LISTED there, because this
         * activity is exported and any app can send it this action.
         */
        const val ACTION_OPEN_ROUTE = "iad1tya.echo.music.action.OPEN_ROUTE"
        const val EXTRA_OPEN_ROUTE = "extra_open_route"
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(localeAwareContext(newBase))
    }

    @Inject
    lateinit var database: MusicDatabase

    @Inject
    lateinit var downloadUtil: DownloadUtil

    @Inject
    lateinit var syncUtils: SyncUtils

    @Inject
    lateinit var listenTogetherManager: iad1tya.echo.music.listentogether.ListenTogetherManager

    private lateinit var navController: NavHostController
    private var pendingIntent: Intent? = null
    // Registry row 804 (owner decision H9): the room code of an opened invite link, waiting for «Unirme».
    private var pendingListenInvite by mutableStateOf<String?>(null)
    // Registry row 836: the normalized code of an opened pairing link (echomusic://pair), waiting for «Unirme».
    private var pendingPairCode by mutableStateOf<String?>(null)

    private var playerConnection by mutableStateOf<PlayerConnection?>(null)
    // True while the app is in Android Picture-in-Picture mode (video floating window).
    private var inPipMode by mutableStateOf(false)
    // Incremented each time the user returns from PiP while video is active; read by Compose to
    // re-expand the player sheet (videoModeOn LaunchedEffect already fired and won't re-fire because
    // the key didn't change, so we need a separate signal).
    private var pipExitExpandTrigger by mutableStateOf(0)
    private var pipPlayPauseJob: kotlinx.coroutines.Job? = null
    // Receives the PiP RemoteAction taps (play/pause, next, prev) and drives the player.
    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val pc = playerConnection ?: return
            when (intent?.getStringExtra(PIP_CONTROL)) {
                "playpause" -> if (pc.player.isPlaying) pc.player.pause() else pc.player.play()
                "next" -> pc.player.seekToNext()
                "prev" -> pc.player.seekToPrevious()
            }
        }
    }

    // Tracks whether serviceConnection is currently registered, so we never double-unbind
    // (double unbindService with the same connection throws IllegalArgumentException).
    private var isServiceBound = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service is MusicBinder) {
                // REUSE the existing connection when we rebound to the SAME live service (the normal
                // background -> foreground round trip: onStop unbinds, onStart rebinds). Building a new one
                // there was doing real damage: onServiceDisconnected — the ONLY caller of dispose() — is not
                // invoked on a normal unbind, so the old PlayerConnection stayed registered as a
                // Player.Listener (leak), AND replacing this mutableStateOf forced a full recomposition of
                // everything reading it. That recomposition storm is what re-ran PlayerVideoSurface's update
                // while the TextureView's SurfaceTexture was not yet available — the "leave the app, come
                // back, video frozen forever" bug. Same service = same player = nothing to rebuild.
                val existing = playerConnection
                if (existing != null && existing.service === service.service) {
                    Timber.tag("MainActivity").d("Rebound to the same service — reusing PlayerConnection")
                    existing.service.onAppForegrounded()
                    return
                }
                // A genuinely different service instance (process death / fresh start): the old connection can
                // never be reused, so release its listeners before dropping it.
                existing?.dispose()
                try {
                    playerConnection = PlayerConnection(this@MainActivity, service, database, lifecycleScope, this@MainActivity.lifecycle)
                    Timber.tag("MainActivity").d("PlayerConnection created successfully")
                    // #27: binding on a cold start = the app is in the foreground → genuine engagement, so drop
                    // the cold-restore PLAY veto and let external controls (BT/AA/notification/watch) work.
                    service.service.onAppForegrounded()
                } catch (e: Exception) {
                    Timber.tag("MainActivity").e(e, "Failed to create PlayerConnection")
                    
                    lifecycleScope.launch {
                        delay(500)
                        try {
                            playerConnection = PlayerConnection(this@MainActivity, service, database, lifecycleScope, this@MainActivity.lifecycle)
                        } catch (e2: Exception) {
                            Timber.tag("MainActivity").e(e2, "Failed to create PlayerConnection on retry")
                        }
                    }
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            // Listen Together is NOT unwired here any more: its player seam is the service itself
            // (MusicService attaches/detaches), so a room survives the UI going away.
            playerConnection?.dispose()
            playerConnection = null
        }
    }

    override fun onStart() {
        super.onStart()
        // #27: app coming to the foreground is genuine engagement → drop the cold-restore PLAY veto so all
        // external controls work normally (onServiceConnected covers the cold-start bind-after-onStart case).
        playerConnection?.service?.onAppForegrounded()
        // Battery/heat (owner 2026-10-06): the player's audio capture only runs while the app is visible.
        iad1tya.echo.music.ui.newui.AuraVisualizerHub.setAppVisible(true)
        // Battery/heat (audit 2026-10-20): UI-feeding loops without a frame clock (see AppForeground) park while off screen.
        iad1tya.echo.music.utils.AppForeground.set(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                // Registry row 872: on a fresh install the welcome's permissions step asks for it on its own card, with
                // its reason; the bare system dialog waits until the welcome is over and never follows a «no» on that card.
                lifecycleScope.launch {
                    if (iad1tya.echo.music.ui.screens.welcome.WelcomeFlow.startNotificationRequestSuppressed(dataStore.data.first())) return@launch
                    if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return@launch
                    ActivityCompat.requestPermissions(this@MainActivity, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1000)
                }
            }
        }

        
        
        
        bindService(
            Intent(this, MusicService::class.java),
            serviceConnection,
            BIND_AUTO_CREATE
        )
        isServiceBound = true
    }

    override fun onStop() {
        iad1tya.echo.music.ui.newui.AuraVisualizerHub.setAppVisible(false)
        iad1tya.echo.music.utils.AppForeground.set(false)
        iad1tya.echo.music.utils.AppLogger.flush()
        if (isServiceBound) {
            runCatching { unbindService(serviceConnection) }
            isServiceBound = false
        }
        super.onStop()
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { unregisterReceiver(pipReceiver) }
        pipPlayPauseJob?.cancel()
        if (dataStore.get(StopMusicOnTaskClearKey, false) &&
            playerConnection?.isPlaying?.value == true &&
            isFinishing
        ) {
            stopService(Intent(this, MusicService::class.java))
            if (isServiceBound) {
                runCatching { unbindService(serviceConnection) }
                isServiceBound = false
            }
            playerConnection = null
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (::navController.isInitialized) {
            handleDeepLinkIntent(intent, navController)
        } else {
            pendingIntent = intent
        }
    }

    // The invite link's data is consumed when it is read: a rotation keeps the unanswered question only through here.
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingListenInvite?.let { outState.putString(STATE_PENDING_LISTEN_INVITE, it) }
        pendingPairCode?.let { outState.putString(STATE_PENDING_PAIR_CODE, it) }
    }

    // Picture-in-Picture: when the user leaves the app while a video is playing, float it in a PiP window
    // so the video keeps showing. (Audio already keeps playing via the foreground service regardless.)
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (playerConnection?.videoMode?.value == true && playerConnection?.isPlaying?.value == true) {
            enterPipModeIfVideo()
        }
    }

    private fun enterPipModeIfVideo() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val pc = playerConnection ?: return
        if (pc.videoMode.value != true) return
        val builder = android.app.PictureInPictureParams.Builder()
        runCatching {
            val size = pc.player.videoSize
            if (size.width > 0 && size.height > 0) {
                val ratio = (size.width.toFloat() / size.height).coerceIn(0.45f, 2.3f)
                builder.setAspectRatio(android.util.Rational((ratio * 1000f).toInt(), 1000))
            }
        }
        runCatching { builder.setActions(buildPipActions()) }
        runCatching { enterPictureInPictureMode(builder.build()) }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: android.content.res.Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipMode = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            updatePipActions()
            // Keep the play/pause action icon in sync with playback while floating.
            pipPlayPauseJob?.cancel()
            pipPlayPauseJob = lifecycleScope.launch {
                playerConnection?.isPlaying?.collect { updatePipActions() }
            }
        } else {
            pipPlayPauseJob?.cancel()
            pipPlayPauseJob = null
            // If the user dismissed the PiP window while video mode is still active, re-expand
            // the player sheet so the video surface comes back into view. The videoModeOn
            // LaunchedEffect won't re-fire because its key (videoModeOn) hasn't changed.
            if (playerConnection?.videoMode?.value == true) {
                pipExitExpandTrigger++
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipActions(): ArrayList<android.app.RemoteAction> {
        val playing = playerConnection?.isPlaying?.value == true
        fun act(iconRes: Int, title: String, control: String, req: Int): android.app.RemoteAction {
            val pi = PendingIntent.getBroadcast(
                this, req,
                Intent(PIP_ACTION).setPackage(packageName).putExtra(PIP_CONTROL, control),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            return android.app.RemoteAction(
                android.graphics.drawable.Icon.createWithResource(this, iconRes), title, title, pi,
            )
        }
        return arrayListOf(
            act(iad1tya.echo.music.R.drawable.skip_previous, "Anterior", "prev", 11),
            act(
                if (playing) iad1tya.echo.music.R.drawable.pause else iad1tya.echo.music.R.drawable.play,
                "Reproducir o pausar", "playpause", 12,
            ),
            act(iad1tya.echo.music.R.drawable.skip_next, "Siguiente", "next", 13),
        )
    }

    private fun updatePipActions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !inPipMode) return
        runCatching {
            setPictureInPictureParams(
                android.app.PictureInPictureParams.Builder().setActions(buildPipActions()).build()
            )
        }
    }

    // Safety net for touch dispatch: some OEM input pipelines (notably Xiaomi's "Mirror") can drive
    // Compose's pointer dispatch into a rare NullPointerException deep in obfuscated framework code,
    // which would otherwise take down the whole app on a single tap. Dropping one stray touch is far
    // better than crashing the session, so we log and continue instead of propagating.
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        noteRefreshTouch(ev)
        return try {
            super.dispatchTouchEvent(ev)
        } catch (e: Exception) {
            timber.log.Timber.e(e, "Swallowed touch-dispatch exception")
            false
        }
    }

    // ── Row 899: high refresh while interacting, 60 Hz at rest (RefreshIdlePolicy) ──────────────────────────────────
    // Only DOWN / UP / CANCEL are looked at (not every MOVE), and the idle side is ONE delayed callback that every input
    // re-arms: nothing runs while the user is not touching the app.
    private val refreshIdle = iad1tya.echo.music.utils.RefreshIdlePolicy()
    private val refreshIdleHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val refreshIdleTimeout = Runnable { if (refreshIdle.onIdleTimeout()) reapplyRefreshRate() }
    // Null until the composition has read the «alta tasa de refresco» switch; nothing is asserted before that.
    private var refreshEnabled: Boolean? = null
    private var refreshSystemCeiling = iad1tya.echo.music.utils.RefreshRatePlanning.NO_CEILING

    private fun armRefreshIdle() {
        refreshIdleHandler.removeCallbacks(refreshIdleTimeout)
        refreshIdleHandler.postDelayed(refreshIdleTimeout, iad1tya.echo.music.utils.RefreshIdlePolicy.IDLE_MS)
    }

    private fun reapplyRefreshRate() {
        val enabled = refreshEnabled ?: return
        val active = refreshIdle.active || !iad1tya.echo.music.utils.RefreshIdlePolicy.restAllowed(Build.VERSION.SDK_INT)
        applyPreferredRefreshRate(
            enabled,
            iad1tya.echo.music.utils.RefreshIdlePolicy.ceilingHz(active, refreshSystemCeiling),
            iad1tya.echo.music.utils.RefreshIdlePolicy.floorHz(active),
            activeCeilingHz = refreshSystemCeiling,
        )
    }

    private fun noteRefreshTouch(ev: android.view.MotionEvent) {
        when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> if (refreshIdle.onTouchDown()) reapplyRefreshRate()
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                if (refreshIdle.onTouchEnd()) reapplyRefreshRate()
                armRefreshIdle()
            }
        }
    }

    private fun noteRefreshInput() {
        if (refreshIdle.onOtherInput()) reapplyRefreshRate()
        armRefreshIdle()
    }

    // Called by the platform for every key, D-pad, trackball and generic-motion event (and a touch DOWN).
    override fun onUserInteraction() {
        super.onUserInteraction()
        noteRefreshInput()
    }

    // Row 899: a dialog, bottom sheet or menu is its own window, so its touches never reach dispatchTouchEvent; the
    // activity window losing focus to it holds the high request until it closes. The keyboard does not take focus, so
    // it holds from the composition (RefreshImeHold).
    private var refreshHoldUnfocused = false
    private var refreshHoldIme = false
    // A playing music video has no input either; at 60 Hz a 24 fps video needs 3:2 pulldown and judders.
    private var refreshHoldVideo = false

    private fun updateRefreshHold() {
        val held = refreshHoldUnfocused || refreshHoldIme || refreshHoldVideo
        if (refreshIdle.onHeld(held)) reapplyRefreshRate()
        if (!held) armRefreshIdle()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        refreshHoldUnfocused = !hasFocus
        updateRefreshHold()
    }

    @Composable
    private fun RefreshImeHold() {
        val density = LocalDensity.current
        val ime = WindowInsets.ime
        val imeShown by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
        LaunchedEffect(imeShown) {
            refreshHoldIme = imeShown
            updateRefreshHold()
        }
    }

    @Composable
    private fun RefreshVideoHold(playerConnection: PlayerConnection?) {
        val none = remember { kotlinx.coroutines.flow.MutableStateFlow(false) }
        val videoMode by (playerConnection?.videoMode ?: none).collectAsState()
        val playing by (playerConnection?.isPlaying ?: none).collectAsState()
        val videoPlaying = videoMode && playing
        LaunchedEffect(videoPlaying) {
            refreshHoldVideo = videoPlaying
            updateRefreshHold()
        }
    }

    override fun onResume() {
        super.onResume()
        noteRefreshInput()
        iad1tya.echo.music.utils.JankReport.setTracking(true)
    }

    override fun onPause() {
        refreshIdleHandler.removeCallbacks(refreshIdleTimeout)
        refreshIdle.onHidden()
        iad1tya.echo.music.utils.JankReport.setTracking(false)
        iad1tya.echo.music.utils.JankReport.flush()
        super.onPause()
    }

    @SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        pendingListenInvite = savedInstanceState?.getString(STATE_PENDING_LISTEN_INVITE)
        pendingPairCode = savedInstanceState?.getString(STATE_PENDING_PAIR_CODE)
        ContextCompat.registerReceiver(
            this, pipReceiver, IntentFilter(PIP_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_LTR
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // The SimpMusic-port manager boots itself (settings mirrors live in its init); the old
        // explicit initialize() no longer exists. Session resumption happens HERE (a persisted
        // room token means the socket reopens on app start); the playback bridge is started by
        // MusicService when its player exists — upstream starts it from the media service too,
        // and anything Activity-scoped would stop publishing the moment the screen went away.
        listenTogetherManager.connectIfResumable()

        // Registry row 785: long-press Buscar / Biblioteca, built for THIS build's applicationId (no static shortcuts.xml).
        iad1tya.echo.music.utils.LauncherShortcuts.publish(this, ACTION_SEARCH, ACTION_LIBRARY)

        // App language (device/system locale by default) is applied for all API levels in attachBaseContext().

        lifecycleScope.launch {
            dataStore.data
                .map { it[DisableScreenshotKey] ?: false }
                .distinctUntilChanged()
                .collectLatest {
                    if (it) {
                        window.setFlags(
                            WindowManager.LayoutParams.FLAG_SECURE,
                            WindowManager.LayoutParams.FLAG_SECURE,
                        )
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
        }

        setContent {
            // The window (size, compact height, posture, hinge) is measured ONCE here for the whole app: AuraWindowInfo.kt.
            iad1tya.echo.music.ui.newui.ProvideAuraWindowInfo {
            // Registry row 895: «Tipo de aparato», resolved once for that window (ui/utils/DeviceFormUi.kt).
            iad1tya.echo.music.ui.utils.ProvideDeviceForm {
            // Terms & Conditions gate OUTSIDE the license gate: until the user accepts the current
            // TermsInfo.TERMS_VERSION, the acceptance screen renders INSTEAD of everything else
            // (license flow included, untouched behind it). Re-appears only when the version bumps.
            iad1tya.echo.music.legal.TermsGate {
                // Registry row 872: the new welcome's permissions step, after the terms and before the licence (both
                // untouched). A pass-through for every install that predates the welcome (WelcomeFlow).
                iad1tya.echo.music.ui.screens.welcome.WelcomePermissionsGate {
                    // Owner 2026-12-01: a TV that cannot play yet asks for the phone's QR first (license + session + library).
                    androidx.compose.runtime.CompositionLocalProvider(LocalSyncUtils provides syncUtils) {
                    iad1tya.echo.music.ui.screens.settings.TvFirstRunSetupGate {
                    LicenseGate {
                        echomusicApp(
                            playerConnection = playerConnection,
                            database = database,
                            downloadUtil = downloadUtil,
                            syncUtils = syncUtils,
                        )
                    }
                    }
                    }
                }
            }
            }
            }
        }
        // Row 899: frame / jank counts per screen, DEBUG builds only (no-op in release).
        iad1tya.echo.music.utils.JankReport.attach(window)
    }

    /**
     * HALLAZGO-060: asserts the preferred refresh-rate mode on the window. Extracted from the
     * one-shot LaunchedEffect body so it can be re-run on every Configuration change:
     * `preferredDisplayModeId` is only a SUGGESTION to the display scheduler — LTPO panels like
     * the S26 Ultra's drop it when the display config changes (rotation, fold, resolution), and
     * it is never re-asserted afterwards, leaving the panel at the low-rate bucket for the rest
     * of the session ("las animaciones no se adaptan a la tasa de refresco").
     */
    private fun applyPreferredRefreshRate(
        enableHighRefreshRate: Boolean,
        ceilingHz: Float = iad1tya.echo.music.utils.RefreshRatePlanning.NO_CEILING,
        floorHz: Float = 0f,
        activeCeilingHz: Float = ceilingHz,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val layoutParams = window.attributes
            val display = window.windowManager.defaultDisplay
            fun Display.Mode.plan() = iad1tya.echo.music.utils.RefreshMode(modeId, physicalWidth, physicalHeight, refreshRate)
            // With the setting off the request is the 60 Hz bucket; with it on, the panel's best mode that the
            // device's CURRENT state (battery saver, heat) allows — see [RefreshRatePlanning].
            val modes = display.supportedModes.map { it.plan() }
            var target = iad1tya.echo.music.utils.RefreshRatePlanning.pick(
                modes = modes,
                current = display.mode.plan(),
                ceilingHz = if (enableHighRefreshRate) ceilingHz else 60f,
                // Row 899: the rest floor only applies with the switch on (off keeps its own 60 Hz bucket exactly).
                floorHz = if (enableHighRefreshRate) floorHz else 0f,
            )
            // Row 899: going to rest must never blank the panel. A rest switch the current mode cannot make seamlessly
            // (API 31+ tells) asks for what interacting asks for instead — which still honours battery saver and heat.
            if (enableHighRefreshRate && floorHz > 0f && target != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !iad1tya.echo.music.utils.RefreshIdlePolicy.seamless(
                    display.mode.refreshRate,
                    target.hz,
                    display.mode.alternativeRefreshRates.toList(),
                )
            ) {
                target = iad1tya.echo.music.utils.RefreshRatePlanning.pick(modes, display.mode.plan(), activeCeilingHz)
            }
            // Re-asserting the same mode is pointless and, since a window-attribute change can itself raise
            // onDisplayChanged, is exactly how a listener would loop on itself.
            if (target != null && layoutParams.preferredDisplayModeId != target.id) {
                layoutParams.preferredDisplayModeId = target.id
                window.attributes = layoutParams
            }
        } else {
            val params = window.attributes
            params.preferredRefreshRate = if (enableHighRefreshRate && ceilingHz > 60f) 0f else 60f
            window.attributes = params
        }
    }

    @SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
    @OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun echomusicApp(
        playerConnection: PlayerConnection?,
        database: MusicDatabase,
        downloadUtil: DownloadUtil,
        syncUtils: SyncUtils,
    ) {
        val enableDynamicTheme by rememberPreference(DynamicThemeKey, defaultValue = true)
        val enableHighRefreshRateRaw by rememberPreference(EnableHighRefreshRateKey, defaultValue = true)
        // High-Performance Mode keeps weak/TV/car panels at 60 Hz (skip forcing the highest refresh mode).
        // Read reactively (NOT the blocking PerformanceMode.isOn) so it never blocks the main thread on recompose.
        val highPerfMode by rememberPreference(iad1tya.echo.music.constants.HighPerformanceModeKey, defaultValue = false)
        val enableHighRefreshRate = enableHighRefreshRateRaw && !highPerfMode
        val context = LocalContext.current
        // NOTE: do NOT tear down / early-return the whole app UI when entering PiP — rebuilding the entire
        // NavHost on every app-switch froze the app for seconds (and could pause playback). PiP simply shows
        // the current content (the video player) in the floating window; no special teardown.

        // Updates are manual: no automatic update check on startup.

        // HALLAZGO-060: keyed on the Configuration as well so the request is RE-ASSERTED on
        // every display config change (rotation, fold, resolution) — see applyPreferredRefreshRate.
        val configuration = LocalConfiguration.current
        //
        // Owner 2026-10-15 (adaptive rate): the request also follows the device's state AT THAT MOMENT — the system's
        // smoothness setting or the panel itself changing (a DisplayListener), battery saver, and heat — instead of a
        // single assertion at launch. See [RefreshRatePlanning] for the ceilings.
        val thermalStatus by iad1tya.echo.music.utils.ThermalManager.thermalStatus.collectAsState()
        var powerSave by remember {
            mutableStateOf(
                (context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager)?.isPowerSaveMode == true,
            )
        }
        DisposableEffect(Unit) {
            iad1tya.echo.music.utils.ThermalManager.acquire(context)
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, intent: Intent?) {
                    powerSave = (c?.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager)?.isPowerSaveMode == true
                }
            }
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager
            val listener = object : android.hardware.display.DisplayManager.DisplayListener {
                override fun onDisplayAdded(displayId: Int) {}
                override fun onDisplayRemoved(displayId: Int) {}
                // Row 899: re-asserted right here on the main thread, not through a state the root composable reads:
                // the rest/active switches change the display mode themselves, and each one would recompose the root.
                override fun onDisplayChanged(displayId: Int) { reapplyRefreshRate() }
            }
            dm?.registerDisplayListener(listener, null)
            onDispose {
                runCatching { context.unregisterReceiver(receiver) }
                dm?.unregisterDisplayListener(listener)
                iad1tya.echo.music.utils.ThermalManager.release(context)
            }
        }
        val refreshCeiling = iad1tya.echo.music.utils.RefreshRatePlanning.ceilingHz(powerSave, thermalStatus)
        LaunchedEffect(enableHighRefreshRate, configuration, refreshCeiling) {
            // Row 899: the same request, now also following interaction vs rest (reapplyRefreshRate reads the policy).
            refreshEnabled = enableHighRefreshRate
            refreshSystemCeiling = refreshCeiling
            reapplyRefreshRate()
        }
        // Row 899: the keyboard holds the high request (its own child scope, so the root never recomposes for it).
        RefreshImeHold()
        RefreshVideoHold(playerConnection)

        // ── "Interfaz nueva": the SHELL and the APP THEME both follow the flag ────────────────────
        // Read here, ABOVE echomusicTheme, and not (as it was) inside the theme's content lambda: by
        // the time that lambda runs the ColorScheme is already fixed, so the flag could only reach the
        // layout. That is the whole of "la app son dos temas a la vez" — the six rebuilt screens paint
        // AuraPalette.Ground themselves while the ~89 classic screens and every dialog kept whatever
        // scheme the app theme had picked, which for a light-theme user is white.
        // With the flag OFF every expression below reduces to the one that shipped.
        val newUiShell = rememberNewUiEnabled()

        val darkTheme by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
        val isSystemInDarkTheme = isSystemInDarkTheme()
        // The redesign is DARK-ONLY: its ground is a near-black literal and every step of its palette
        // is white-at-low-alpha over it, so there is no light variant to fall back to. Forcing dark is
        // therefore part of turning it on, not a preference being ignored quietly — see the report.
        val useDarkTheme = remember(darkTheme, isSystemInDarkTheme, newUiShell) {
            newUiShell || if (darkTheme == DarkMode.AUTO) isSystemInDarkTheme else darkTheme == DarkMode.ON
        }

        LaunchedEffect(useDarkTheme) {
            setSystemBarAppearance(useDarkTheme)
        }

        val pureBlackEnabled by rememberPreference(PureBlackKey, defaultValue = false)
        val pureBlack = remember(pureBlackEnabled, useDarkTheme) {
            pureBlackEnabled && useDarkTheme
        }

        val (selectedThemeColorInt) = rememberPreference(SelectedThemeColorKey, defaultValue = DefaultThemeColor.toArgb())
        val selectedThemeColor = Color(selectedThemeColorInt)
        // How literally the accent is applied (see AccentVividness). SOFT == the Material 3 tonal look
        // the app has always had, so an update changes nothing until the user opts in.
        val accentVividness by rememberEnumPreference(
            iad1tya.echo.music.constants.AccentVividnessKey,
            defaultValue = AccentVividness.SOFT,
        )
        // Named theme ("Muestreo"). NONE by default, so this is a no-op for everyone who has not
        // opted in; when set it replaces the whole scheme, surfaces included.
        val themePreset by rememberEnumPreference(
            iad1tya.echo.music.constants.AppThemePresetKey,
            defaultValue = iad1tya.echo.music.ui.theme.ThemePreset.NONE,
        )

        var themeColor by rememberSaveable(stateSaver = ColorSaver) {
            mutableStateOf(selectedThemeColor)
        }

        // Dynamic theme derives the accent from the current artwork when enabled.
        val dynamicThemeActive = enableDynamicTheme

        LaunchedEffect(selectedThemeColor, dynamicThemeActive) {
            if (!dynamicThemeActive) {
                themeColor = selectedThemeColor
            }
        }

        LaunchedEffect(playerConnection, dynamicThemeActive, selectedThemeColor) {
            val playerConnection = playerConnection
            if (!dynamicThemeActive || playerConnection == null) {
                themeColor = selectedThemeColor
                return@LaunchedEffect
            }

            playerConnection.service.currentMediaMetadata.collectLatest { song ->
                if (song?.thumbnailUrl != null) {
                    withContext(Dispatchers.IO) {
                        try {
                            val result = imageLoader.execute(
                                ImageRequest.Builder(this@MainActivity)
                                    .data(song.thumbnailUrl)
                                    // This bitmap exists ONLY to extract an accent colour, yet it was
                                    // requested at full resolution (a 1200x1200 cover decodes to ~5.8 MB
                                    // on the software heap, allowHardware(false)) — a prime suspect for
                                    // the silent low-memory kills. Palette downsamples to 112x112 anyway,
                                    // so 100x100 loses nothing visually.
                                    // INEXACT is load-bearing: the memory-cache key does NOT include the
                                    // size for a request without transformations, so this shares the very
                                    // slot the UI uses. With the default EXACT precision the UI's
                                    // full-size consumer would reject this downsampled entry and
                                    // re-decode, costing an extra decode per track change instead of
                                    // saving one. INEXACT reuses whatever the UI already cached.
                                    .size(100, 100)
                                    .precision(coil3.size.Precision.INEXACT)
                                    .allowHardware(false)
                                    .memoryCachePolicy(CachePolicy.ENABLED)
                                    .diskCachePolicy(CachePolicy.ENABLED)
                                    .networkCachePolicy(CachePolicy.ENABLED)
                                    .crossfade(false)
                                    .build()
                            )
                            themeColor = result.image?.toBitmap()?.extractThemeColor() ?: selectedThemeColor
                        } catch (e: Exception) {
                            
                            themeColor = selectedThemeColor
                        }
                    }
                } else {
                    themeColor = selectedThemeColor
                }
            }
        }

        // Global haptics: a single root-level observer covers taps and scrolling app-wide, so the
        // toggle is honoured everywhere instead of only in the few components that opted in.
        val (globalHaptics) = rememberPreference(GlobalHapticsKey, defaultValue = true)
        // Row 806 (owner decision H2): the scroll tick is opt-in now; the tap haptic above is unchanged.
        val (scrollHaptics) = rememberPreference(iad1tya.echo.music.constants.ScrollHapticsKey, defaultValue = false)
        val rootView = LocalView.current

        echomusicTheme(
            darkTheme = useDarkTheme,
            pureBlack = pureBlack,
            themeColor = themeColor,
            vividness = accentVividness,
            preset = themePreset,
            // The STORED pick, not `themeColor`: with the dynamic theme on `themeColor` is the current
            // cover's colour, and the surfaces must never follow that (the whole canvas re-hued on every
            // track change). Passing the stored value also means a fresh pick repaints the surfaces on
            // the same frame it is written, instead of waiting for the LaunchedEffect above to catch up.
            selectedThemeColor = selectedThemeColor,
            // Puts the classic screens and every dialog on the redesign's own ground instead of a
            // second, clashing canvas. Accent roles are untouched, so the owner's colour still lands.
            newUiGround = newUiShell,
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (pureBlack) Color.Black else MaterialTheme.colorScheme.surface)
                    .pointerInput(globalHaptics, scrollHaptics) {
                        if (!globalHaptics) return@pointerInput
                        // Observe-only on the Initial pass: nothing is ever consumed, so children,
                        // scrolling and D-pad/TV focus keep the exact behaviour they had before.
                        // The scroll tick is throttled to 100ms, otherwise a drag would fire a
                        // haptic per motion event and turn into continuous vibration (battery/heat).
                        // It also requires real movement (touch slop): `positionChange() != Zero` alone
                        // fires on sub-pixel finger jitter while merely HOLDING a control, which is both a
                        // wrong-feeling buzz and pointless vibrator work.
                        var lastScrollHaptic = 0L
                        val slop = viewConfiguration.touchSlop
                        awaitPointerEventScope {
                            while (true) {
                                val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                                if (changes.fastAny { it.changedToDown() }) {
                                    rootView.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                                } else if (scrollHaptics && changes.fastAny { it.pressed && it.positionChange().getDistance() > slop }) {
                                    val now = SystemClock.uptimeMillis()
                                    if (now - lastScrollHaptic > SCROLL_HAPTIC_THROTTLE_MS) {
                                        rootView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        lastScrollHaptic = now
                                    }
                                }
                            }
                        }
                    }
            ) {
                val focusManager = LocalFocusManager.current
                val density = LocalDensity.current
                val auraWindow = iad1tya.echo.music.ui.newui.auraWindowInfo()
                val cutoutInsets = WindowInsets.displayCutout
                val windowsInsets = WindowInsets.systemBars
                val bottomInset = with(density) { windowsInsets.getBottom(density).toDp() }
                val bottomInsetDp = WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
                val splitTopInset = with(density) { windowsInsets.getTop(density).toDp() }

                val navController = rememberNavController()
                val homeViewModel: HomeViewModel = hiltViewModel()
                val accountImageUrl by homeViewModel.accountImageUrl.collectAsState()
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val (previousTab, setPreviousTab) = rememberSaveable { mutableStateOf("home") }

                val (listenTogetherInTopBar) = rememberPreference(ListenTogetherInTopBarKey, defaultValue = true)
                val navigationItems = remember(listenTogetherInTopBar, newUiShell) {
                    if (newUiShell) {
                        if (listenTogetherInTopBar) {
                            Screens.NewUiMainScreens
                        } else {
                            Screens.NewUiMainScreens + Screens.ListenTogether
                        }
                    } else if (listenTogetherInTopBar) {
                        Screens.MainScreens.filter { it != Screens.ListenTogether }
                    } else {
                        Screens.MainScreens
                    }
                }
                val (useNewMiniPlayerDesign) = rememberPreference(UseNewMiniPlayerDesignKey, defaultValue = true)

                // NOTE: `newUiShell` is read ABOVE echomusicTheme (it has to drive the ColorScheme, not
                // just the layout) and is in scope here. Every shell branch below gates on it; with the
                // flag OFF each one takes the classic side, so the shell is byte-identical to today.
                val defaultOpenTab = remember {
                    dataStore[DefaultOpenTabKey].toEnum(defaultValue = NavigationTab.HOME)
                }
                val tabOpenedFromShortcut = remember {
                    when (intent?.action) {
                        ACTION_SEARCH -> NavigationTab.SEARCH
                        ACTION_LIBRARY -> NavigationTab.LIBRARY
                        else -> null
                    }
                }

                val topLevelScreens = remember {
                    listOf(
                        Screens.Home.route,
                        Screens.Novedades.route,
                        Screens.Library.route,
                        Screens.Search.route,
                        Screens.ListenTogether.route,
                        "settings",
                    )
                }

                val (query, onQueryChange) = rememberSaveable(stateSaver = TextFieldValue.Saver) {
                    mutableStateOf(TextFieldValue())
                }

                val onSearch: (String) -> Unit = remember {
                    { searchQuery ->
                        if (searchQuery.isNotEmpty()) {
                            navController.navigate("search/${URLEncoder.encode(searchQuery, "UTF-8")}")

                            if (dataStore[PauseSearchHistoryKey] != true) {
                                lifecycleScope.launch(Dispatchers.IO) {
                                    database.query {
                                        insert(SearchHistory(query = searchQuery))
                                    }
                                }
                            }
                        }
                    }
                }

                
                val currentRoute by remember {
                    derivedStateOf { navBackStackEntry?.destination?.route }
                }
                // Row 899: the route TEMPLATE names the screen for the debug-only jank counts (no-op in release).
                LaunchedEffect(currentRoute) { iad1tya.echo.music.utils.JankReport.onRoute(currentRoute) }

                val inSearchScreen by remember {
                    derivedStateOf { currentRoute?.startsWith("search/") == true }
                }
                val navigationItemRoutes = remember(navigationItems) {
                    navigationItems.map { it.route }.toSet()
                }

                // Fila 494 (dueño 2026-10-21, Tab S12 Ultra: «cuando el programa está recién instalado y da la bienvenida para
                // elegir los géneros, la barra de exploración me sale encima de todo; no tiene que salir hasta que llegue a
                // Inicio»): la bienvenida (artistas → géneros → Spotify → YouTube) es de ventana completa. La ventana ancha
                // dibuja la cápsula en TODA ruta salvo una lista corta, y ninguna de estas estaba en ella.
                val inOnboarding = remember(currentRoute, navBackStackEntry) {
                    currentRoute?.startsWith("onboarding_") == true ||
                        ((currentRoute?.startsWith("settings/spotify_import") == true ||
                            currentRoute?.startsWith("settings/ytm_sync") == true) &&
                            navBackStackEntry?.arguments?.getBoolean("onboarding") == true) ||
                        // Row 871: what «Conecta tu música» opens (carpeta del móvil, otro servicio, restaurar copia).
                        navController.previousBackStackEntry?.destination?.route ==
                        iad1tya.echo.music.ui.screens.welcome.WELCOME_CONNECT_ROUTE
                }

                val shouldShowNavigationBar = remember(currentRoute, navigationItemRoutes, inOnboarding) {
                    !inOnboarding && (
                        currentRoute == null ||
                            navigationItemRoutes.contains(currentRoute) ||
                            currentRoute!!.startsWith("search/")
                        )
                }

                // Routes whose NEW screen draws its own [AuraScreenHeader]. The render has no opaque
                // title bar — the section name lives in the content — so on these routes the global
                // TopAppBar is not drawn at all (it was stacking a second header on top of Home's) and
                // the 64 dp phantom top inset it needs is not reserved either. Its four actions are not
                // dropped: they move into that header through [LocalAuraTopActions] below.
                // "settings" belongs here too, and for a slightly different reason: no TopAppBar has
                // EVER been drawn on that route (the `currentRoute != "settings"` guard on
                // `shouldShowTopBar` below predates the new UI), yet the 64 dp was still reserved — so
                // AuraSettingsScreen consumed it as a Spacer and opened with 64 dp of dead black above
                // "Ajustes". That was the third of the three new full screens still not immersive.
                // Gated on `newUiShell`: with the flag off this is false and the classic SettingsScreen
                // keeps the exact inset it has today.
                val auraOwnsHeader = newUiShell &&
                    (
                        currentRoute == Screens.Home.route ||
                            currentRoute == Screens.Novedades.route ||
                            currentRoute == Screens.Library.route ||
                            currentRoute == Screens.Search.route ||
                            currentRoute == "settings"
                        )

                val isLandscape = auraWindow.isLandscape

                // #47 — the nav rail is a WIDTH decision, not an orientation one. An unfolded foldable is a
                // near-square PORTRAIT window (~700x900): it reports ORIENTATION_PORTRAIT, so `isLandscape`
                // was false and it kept the phone's bottom navigation bar even with room for the rail. Read
                // ONCE here and reuse: this is a pure layout gate ([rememberIsWideLayout], width-only) and
                // never [rememberIsTvOrCar], which would light the TV/car D-pad ring on a wide phone and
                // regress Android Auto / TV (registry #12 / #26).
                // The app's wide CHROME (capsule bar, split player, cards) needs a window that is tall as well as wide: a
                // phone turned on its side (~800 x 360 dp) is not an unfolded foldable. See [rememberIsWideShell].
                val isWideLayout = iad1tya.echo.music.ui.utils.rememberIsWideShell()

                // Ambient Mode is a full-screen lean-back view: never overlay the rail on it.
                //
                // Owner 2026-10-15 (with Spotify screenshots): with the NEW UI a wide window gets NO side rail — it gets
                // the floating bottom bar (nav capsule + mini player on one row) and a split player. The rail stays
                // for the classic shell only. See AuraWideChrome.kt.
                //
                // Registry row 895 (plan, phase 6.2): the TV form («Tipo de aparato», detected or chosen) is the one exception
                // — Spotify TV's side rail with labels and Ajustes, no bottom bar, and a full-screen player (no split). The
                // rail hides only on the screens that own the whole window, the same list the capsule uses.
                // Composable read FIRST: never behind a short-circuit, so the call count is stable (see the NOTE below).
                val tvShell = iad1tya.echo.music.ui.utils.rememberIsTvShell() && newUiShell
                val tvRail = tvShell && !inOnboarding && currentRoute != "update" && currentRoute != "ambient_mode" &&
                    currentRoute != "login" && currentRoute != "spotify_login"
                val showRail = !newUiShell && (isLandscape || isWideLayout) && !inSearchScreen && currentRoute != "ambient_mode" ||
                    tvRail
                val auraWideBottom = newUiShell && isWideLayout && !tvShell
                // In a wide window the capsule is on every route (Spotify's is), except the screens that own the
                // whole window. Phones keep `shouldShowNavigationBar`.
                val navBarShown = if (auraWideBottom) {
                    !inOnboarding && currentRoute != "update" &&
                        currentRoute != "ambient_mode" && currentRoute != "login" && currentRoute != "spotify_login"
                } else {
                    shouldShowNavigationBar
                }

                // The persistent browse now-playing panel shows on any genuinely wide window (or when the user
                // forced the split via ForceSplitViewKey, which [rememberIsWideLayout] already folds in).
                // It no longer requires LANDSCAPE (#47): a side panel needs horizontal ROOM, not a particular
                // orientation, and an unfolded foldable has that room in portrait. What actually protects the
                // content pane from being crushed is the `contentHasRoom` (>= 560dp) guard below — that is the
                // real invariant, and it stays.
                // Owner 2026-12-02 («los ajustes que no hacen nada, elimínalos»): the classic side panel's two switches are gone;
                // the panel itself never draws in Aura (showSideNowPlaying needs the classic rail), so it keeps its old default side.
                val sidePanelOnLeft = false
                // Flexible split-panel width: ~30% of the REAL current window width, clamped so it never
                // squeezes the content pane (the old FIXED 340dp left a ~600dp screen with only ~180dp of
                // content) nor grows unwieldy on a huge display. maxWidth is the real window width here
                // (BoxWithConstraints), so this flexes live with folds / multiwindow resizes.
                val sidePanelWidth = (maxWidth * 0.30f).coerceIn(300.dp, 360.dp)
                // MIN-CONTENT guard: only keep the split panel when, after the rail (~80dp) and the panel, the
                // browse/content pane still has real room (>= 560dp). Otherwise fall back to single pane (no
                // panel) so a merely-wide-ish window (e.g. 840-1000dp) is NOT split into two cramped columns.
                val contentHasRoom = (maxWidth - 80.dp - sidePanelWidth) >= 560.dp
                // Show the persistent split panel on any WIDE context (real TV/car, forced split, or a >=840dp
                // expanded window) in landscape — but only when the user hasn't hidden the panel AND the content
                // pane keeps enough room. The width guard is what fixes the small-screen crush (bug 7b); folding
                // it into showSideNowPlaying (not just the render) keeps the bottom mini-player visible as the
                // now-playing surface whenever no panel shows. Matches the ring gate otherwise.
                // NOTE: [isWideLayout] is the value hoisted above, NOT a call here. `forceSplitView ||
                // rememberIsWideLayout()` short-circuited, so the composable was invoked conditionally — an
                // unstable call count across recompositions, which is exactly the shape that corrupts Compose's
                // slot table. [rememberIsWideLayout] already folds in ForceSplitViewKey, so this is equivalent.
                // The `contentHasRoom` (>= 560dp) guard is preserved untouched: a wide window still refuses to
                // split when the content pane would end up cramped.
                // Not in the TV shell: the classic panel left with the classic shell (row 377); its mini player stays.
                val showSideNowPlaying = showRail && !tvShell &&
                    contentHasRoom &&
                    isWideLayout

                // THE bottom-bar measurement, in one place. The classic shell is a 72 dp floating pill
                // that hovers `FloatingToolbarBottomPadding` above the gesture bar; the new shell is a
                // flush [AuraNavigationBar] of [AuraNavBarHeight] that paints its own ground through the
                // inset. Both the slide distance and the bottom window inset are derived from this, so a
                // shell swap can never mis-pad a list.
                val shellNavBarHeight = if (newUiShell) AuraNavBarHeight else NavigationBarHeight

                val navPadding = if (navBarShown && !showRail) {
                    if (newUiShell) AuraNavBarHeight else NavigationBarHeight + FloatingToolbarBottomPadding
                } else {
                    0.dp
                }

                val navigationBarHeight by animateDpAsState(
                    targetValue = if (navBarShown && !showRail) shellNavBarHeight else 0.dp,
                    animationSpec = NavigationBarAnimationSpec,
                    label = "navBarHeight",
                )

                val playerBottomSheetState = rememberBottomSheetState(
                    dismissedBound = 0.dp,
                    collapsedBound = if (auraWideBottom && navBarShown) {
                        // Capsule and mini player share ONE row: the strip is the bar's height plus a little air.
                        bottomInset + AuraNavBarHeight + AuraWideBarMargin
                    } else bottomInset +
                        (if (!showRail && navBarShown) navPadding else 0.dp) +
                        // The new shell's mini player is also a detached pill (the render's `.mi`), so it
                        // needs the same breathing room the new classic mini design asks for.
                        (if (useNewMiniPlayerDesign || newUiShell) MiniPlayerBottomSpacing else 0.dp) +
                        MiniPlayerHeight,
                    expandedBound = maxHeight,
                )

                // ── Wide windows, new UI: split player (owner 2026-10-15, Spotify's behaviour) ──────────────
                // Expanded, the player is the RIGHT PANE next to the screen you were on (default), or the
                // full-screen player when the user flips the button at the player's top-left. Remembered.
                val (widePlayerSplit, setWidePlayerSplit) = rememberPreference(
                    iad1tya.echo.music.constants.AuraWidePlayerSplitKey,
                    defaultValue = true,
                )
                // Owner 2026-12-01 (TV): «el reproductor debería estar situado al lado derecho del TV para poderlo manipular
                // desde ahí». The TV shell takes the same split as a wide window: the expanded player is the right pane and the
                // screen being browsed stays on the left (the rail keeps «Reproduciendo» to open it).
                val splitActive = (auraWideBottom || tvShell) && widePlayerSplit
                // Split player: navigating never minimizes it (the user does, with the chevron), and Back pops the LEFT
                // pane before it minimizes anything. Fields on the state so every click handler reads the live value.
                androidx.compose.runtime.SideEffect {
                    playerBottomSheetState.keepOpenWhenNavigating = splitActive
                    playerBottomSheetState.splitBackHandler = if (splitActive) {
                        {
                            val onTabRoot = navController.currentBackStackEntry?.destination?.route in topLevelScreens
                            if (!onTabRoot && navController.previousBackStackEntry != null) {
                                navController.popBackStack()
                                true
                            } else {
                                false
                            }
                        }
                    } else {
                        null
                    }
                }
                // Hoisted: `maxWidth` is the BoxWithConstraints' and is out of reach inside the nested Box scopes below.
                val windowMaxWidth = maxWidth
                val widePaneWidth = auraWidePlayerPaneWidth(windowMaxWidth)
                // Width of the mini player's pill: the whole right pane (split) or what the nav capsule leaves.
                val miniPillWidth = if (widePlayerSplit) {
                    widePaneWidth - iad1tya.echo.music.ui.newui.AuraFloatingInset * 2
                } else {
                    windowMaxWidth - auraWideNavWidth(windowMaxWidth, playerVisible = true) -
                        AuraWideNavGap - iad1tya.echo.music.ui.newui.AuraFloatingInset * 2
                }
                val miniCompact = miniPillWidth < 460.dp
                val widePlayerMode = remember(auraWideBottom, tvShell, widePlayerSplit, miniCompact, splitTopInset, bottomInset) {
                    if (auraWideBottom || tvShell) {
                        AuraWidePlayerMode(
                            split = widePlayerSplit,
                            onToggle = { setWidePlayerSplit(!widePlayerSplit) },
                            miniCompact = miniCompact,
                            cardTopInset = splitTopInset,
                            cardBottomInset = bottomInset,
                        )
                    } else {
                        null
                    }
                }
                // The screen under the split player gives up the player's width once the sheet is more than half
                // open. Quantised to one flip (not per frame): the NavHost re-lays out once, not 20 times.
                val splitOpen by remember { derivedStateOf { playerBottomSheetState.progress > 0.5f } }
                val splitContentEnd = if (splitActive && splitOpen) widePaneWidth else 0.dp

                // Shuffle FAB removed from the floating toolbar (0.6.92) — only the recognition mic FAB
                // is surfaced there now, so the shuffle click handler is no longer wired.

                val onMusicRecognitionClick: (() -> Unit) = remember {
                    {
                        // Recognition is a FLOATING WINDOW now (owner 2026-10-20), not a route: it opens over whatever is
                        // showing — the expanded player included, so the sheet is no longer collapsed first. In-app tap
                        // starts recognizing immediately (autoStart) — the window requests the mic permission if
                        // missing, then begins listening, so no idle second tap is needed.
                        iad1tya.echo.music.ui.screens.recognition.RecognitionWindowState.open(autoStart = true)
                    }
                }

                val playerAwareWindowInsets = remember(
                    bottomInset,
                    navBarShown,
                    auraWideBottom,
                    playerBottomSheetState.isDismissed,
                    showRail,
                    shellNavBarHeight,
                    auraOwnsHeader,
                    currentRoute,
                    topLevelScreens,
                    newUiShell,
                ) {
                    var bottom = bottomInset
                    if (auraWideBottom && navBarShown) {
                        // One shared row (capsule + mini): bar + air + a little clearance for the list's last row.
                        bottom += shellNavBarHeight + AuraWideBarMargin + 8.dp
                    } else {
                        if (navBarShown && !showRail) {
                            bottom += shellNavBarHeight
                        }
                        if (!playerBottomSheetState.isDismissed) bottom += MiniPlayerHeight
                    }
                    windowsInsets
                        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
                        // IMMERSIVE: `WindowInsets(top = AppBarHeight)` is a 64 dp PHANTOM bar. Every
                        // screen consumes this as `contentPadding`, so content could never scroll under
                        // the status bar — the new screens looked boxed in ("la interfaz no es inmersiva,
                        // no se muestra en pantalla completa") even though edge-to-edge itself is correct.
                        // Reserve it only when a bar is actually drawn there. On the routes where the new
                        // screen owns its header there is no bar, so there is nothing to reserve, and the
                        // remaining `.only(Top)` still keeps the first row clear of the status bar while
                        // the list scrolls behind it.
                        .add(
                            WindowInsets(
                                // Only reserve classic TopAppBar height when that bar is actually drawn.
                                // Search / online playlists / albums were keeping 64 dp of dead black
                                // above their own Aura chrome (same class of bug as Settings before).
                                //
                                // Nested Ajustes (`settings/update`, `settings/player`, …) draw a Material
                                // TopAppBar as a sibling OVERLAY in BOTH shells — without this reserve the
                                // first group title paints UNDER the bar (owner: garbled white under the
                                // title; classic interface hit the same bug because the reserve used to be
                                // gated on `newUiShell` only).
                                //
                                // Settings INDEX:
                                //  · New UI (`auraOwnsHeader`) → 0: AuraSettingsScreen owns the header.
                                //  · Classic → AppBarHeight: SettingsScreen still overlays a TopAppBar
                                //    (back + collapsing title) and needs the same clearance.
                                top = when {
                                    auraOwnsHeader -> 0.dp
                                    currentRoute == "settings" -> AppBarHeight
                                    currentRoute?.startsWith("settings/") == true -> AppBarHeight
                                    currentRoute !in topLevelScreens -> 0.dp
                                    else -> AppBarHeight
                                },
                                bottom = bottom,
                            )
                        )
                }
                val topAppBarScrollBehavior = appBarScrollBehavior(
                    canScroll = {
                        !inSearchScreen &&
                            (playerBottomSheetState.isCollapsed || playerBottomSheetState.isDismissed) &&
                            // Row 873: the two-pane Ajustes index does not drive the page's top bar beside it.
                            !iad1tya.echo.music.ui.newui.AuraSettingsPanes.indexScrolling()
                    },
                )

                
                LaunchedEffect(navBackStackEntry) {
                    if (inSearchScreen) {
                        val searchQuery = withContext(Dispatchers.IO) {
                            // No `!!`: navBackStackEntry is re-read here on IO, after the hop, so it can
                            // already be a newer entry without a "query" arg; that used to be an NPE that
                            // killed the activity.
                            val rawQuery = navBackStackEntry?.arguments?.getString("query")
                                ?: return@withContext null
                            try {
                                URLDecoder.decode(rawQuery, "UTF-8")
                            } catch (e: IllegalArgumentException) {
                                rawQuery
                            }
                        }
                        if (searchQuery != null) {
                            onQueryChange(
                                TextFieldValue(
                                    searchQuery,
                                    TextRange(searchQuery.length)
                                )
                            )
                        }
                    } else if (navigationItems.fastAny { it.route == navBackStackEntry?.destination?.route }) {
                        onQueryChange(TextFieldValue())
                    }

                    
                    if (navigationItems.fastAny { it.route == navBackStackEntry?.destination?.route }) {
                        if (navigationItems.fastAny { it.route == previousTab }) {
                            topAppBarScrollBehavior.state.resetHeightOffset()
                        }
                    }

                    topAppBarScrollBehavior.state.resetHeightOffset()

                    
                    navController.currentBackStackEntry?.destination?.route?.let {
                        setPreviousTab(it)
                    }
                }

                LaunchedEffect(playerConnection) {
                    val player = playerConnection?.player ?: return@LaunchedEffect
                    if (player.currentMediaItem == null) {
                        if (!playerBottomSheetState.isDismissed) {
                            playerBottomSheetState.dismiss()
                        }
                    } else {
                        if (playerBottomSheetState.isDismissed) {
                            playerBottomSheetState.collapseSoft()
                        }
                    }
                }

                DisposableEffect(playerConnection, playerBottomSheetState) {
                    val player = playerConnection?.player ?: return@DisposableEffect onDispose { }
                    val listener = object : Player.Listener {
                        override fun onMediaItemTransition(
                            mediaItem: MediaItem?,
                            reason: Int,
                        ) {
                            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
                                mediaItem != null &&
                                playerBottomSheetState.isDismissed
                            ) {
                                playerBottomSheetState.collapseSoft()
                            }
                            // Video full-player expand waits for videoMode (LaunchedEffect below).
                            // Expanding on isVideoSong alone raced the audio→video swap (play→stop→resume).
                        }
                    }
                    player.addListener(listener)
                    onDispose {
                        player.removeListener(listener)
                    }
                }

                // Expand when video mode flips on (after URL is ready / swap commits).
                val videoModeOn = playerConnection?.videoMode?.collectAsState()?.value == true
                LaunchedEffect(videoModeOn) {
                    if (videoModeOn) {
                        // R10 #8 (dueño: "toco actualizar y de repente se abre el reproductor en
                        // pantalla completa", sin haber tocado video): ninguno de los 4 sitios que
                        // expanden solos pudo confirmarse por lectura de código con ese dato. Log
                        // puntual (sin datos de usuario) en cada uno para que el próximo log lo
                        // pruebe en vez de seguir adivinando.
                        // Owner 2026-10-20: the AUTOMATIC fallback («this video is not available as a song», artist
                        // Videos) enters video mode on its own — the full player must not pop open for it; the picture
                        // is one tap on the mini player away. A tap on Video still expands as before.
                        if (playerConnection?.service?.consumeSilentVideoEntry() == true) {
                            Timber.tag("MainActivity").i("PLAYER_EXPAND skipped: automatic song->video fallback")
                        } else {
                            Timber.tag("MainActivity").i("PLAYER_EXPAND videoModeOn route=%s", currentRoute)
                            playerBottomSheetState.expandSoft()
                        }
                    }
                }

                // Re-expand after returning from PiP: the videoModeOn key hasn't changed so its
                // LaunchedEffect won't re-fire — use the separate pip-exit trigger instead.
                LaunchedEffect(pipExitExpandTrigger) {
                    if (pipExitExpandTrigger > 0) {
                        Timber.tag("MainActivity").i("PLAYER_EXPAND pipExit route=%s", currentRoute)
                        playerBottomSheetState.expandSoft()
                    }
                }

                var shouldShowTopBar by rememberSaveable { mutableStateOf(false) }

                LaunchedEffect(navBackStackEntry, listenTogetherInTopBar) {
                    val currentRoute = navBackStackEntry?.destination?.route
                    val isListenTogetherScreen = currentRoute == Screens.ListenTogether.route || 
                        currentRoute == "listen_together_from_topbar"
                    shouldShowTopBar = currentRoute in topLevelScreens &&
                        currentRoute != "settings" &&
                        !(isListenTogetherScreen && listenTogetherInTopBar)
                }

                val coroutineScope = rememberCoroutineScope()
                val snackbarHostState = remember { SnackbarHostState() }

                // Row 807 (H10): the library sync's brake held a batch of removals from another device. Offered once per batch:
                // the batch is cleared once its notice is answered or times out (a rotation mid-notice shows it again);
                // «Revisar» opens the screen that applies or discards them.
                val heldNotice = stringResource(R.string.device_sync_held_notice)
                // Row 901: removals of things this device had and the room never heard from it (a new pairing), in their own words.
                val heldNoticeNewHere = stringResource(R.string.device_sync_held_notice_new_here)
                val heldReview = stringResource(R.string.device_sync_held_review)
                LaunchedEffect(Unit) {
                    iad1tya.echo.music.devicesync.DeviceSyncHub.heldTrip.collectLatest { trip ->
                        if (trip == null) return@collectLatest
                        val result = snackbarHostState.showSnackbar(
                            message = (if (trip.newHere) heldNoticeNewHere else heldNotice).format(trip.count),
                            actionLabel = heldReview,
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            iad1tya.echo.music.utils.ActionLog.tap(iad1tya.echo.music.utils.ActionId.DEVSET_HELD_REVIEW)
                            navController.navigate("settings/device_sync/held")
                        }
                        iad1tya.echo.music.devicesync.DeviceSyncHub.heldTrip.compareAndSet(trip, null)
                    }
                }

                // Row 809: the device sync's short notices (a queue order the controlled device did not take, a device that is not
                // there, no connection) were emitted with nobody collecting them (row 775); they reach the same snackbar now.
                LaunchedEffect(Unit) {
                    iad1tya.echo.music.devicesync.DeviceSyncHub.notices.collect { text ->
                        snackbarHostState.showSnackbar(message = text, duration = SnackbarDuration.Long)
                    }
                }

                // "¿quieres volver a la cola anterior?" — the service noticed he left a playlist to go
                // play an album (PreviousQueueRule) and snapshotted the queue he walked away from.
                //
                // ARMED at the jump, SHOWN when he leaves the screen he jumped to. His words are "cuando
                // le dé para atrás y vuelva a donde estaba… que me dé esa opción": prompting the instant
                // he taps play on the album would ask him to undo the choice he just made, one second
                // after making it, and the snackbar would be long gone by the time he actually wants it.
                // So the arming records WHICH back-stack entry he was on, and the prompt waits until that
                // entry is no longer the current one — a back press out of the album, in practice.
                //
                // It is OFFERED, never automatic: a snackbar interrupts no playback, steals no focus, and
                // expires on its own; if he ignores it the snapshot is simply dropped. Compared by
                // back-stack ENTRY (not by route pattern) so album -> album also counts as having moved
                // on, and by reference because NavBackStackEntry.id is @RestrictTo on some versions.
                var lastPreviousQueueOfferToken by rememberSaveable { mutableStateOf(0L) }
                var pendingPreviousQueueOffer by remember { mutableStateOf<PreviousQueueOffer?>(null) }
                var previousQueueOfferArmedEntry by remember { mutableStateOf<NavBackStackEntry?>(null) }
                val previousQueueOfferMessage = stringResource(R.string.previous_queue_offer)
                val previousQueueOfferTitled = stringResource(R.string.previous_queue_offer_titled)
                val previousQueueResumeLabel = stringResource(R.string.previous_queue_resume)

                LaunchedEffect(playerConnection) {
                    val connection = playerConnection ?: return@LaunchedEffect
                    connection.previousQueueOffer.collectLatest { offer ->
                        // The token guard makes ONE detour prompt exactly ONCE — without it a rotation
                        // would replay the StateFlow's last value and re-offer a queue already answered.
                        if (offer == null || offer.token <= lastPreviousQueueOfferToken) {
                            pendingPreviousQueueOffer = null
                            previousQueueOfferArmedEntry = null
                            return@collectLatest
                        }
                        pendingPreviousQueueOffer = offer
                        previousQueueOfferArmedEntry = navBackStackEntry
                    }
                }

                // Keyed on the BOOLEAN, not on the entry: navigating again while the snackbar is up must
                // not restart this effect and cancel the prompt mid-air (he presses back, then taps
                // something else a second later — extremely ordinary). The flag stays true for as long as
                // the offer is pending and he is off the armed entry, so the snackbar survives.
                val previousQueueOfferDue = pendingPreviousQueueOffer != null &&
                        navBackStackEntry !== previousQueueOfferArmedEntry
                LaunchedEffect(previousQueueOfferDue) {
                    if (!previousQueueOfferDue) return@LaunchedEffect
                    val offer = pendingPreviousQueueOffer ?: return@LaunchedEffect
                    val connection = playerConnection ?: return@LaunchedEffect

                    // The offer has a deadline (PreviousQueueRule.OFFER_TTL_MS from the capture) and the
                    // service drops it on a timer — but that timer is a main-looper delay, which does not
                    // tick through deep sleep. So check the deadline HERE too: if the phone slept through
                    // it, raising the snackbar anyway would show a button whose action is already refused
                    // on the service side. Answer it as a dismissal instead and show nothing.
                    //
                    // DISPLAY_GRACE_MS is added to "now" on purpose: a prompt raised in the last seconds
                    // of the window would lapse WHILE he is reading it, so it is treated as already gone.
                    // Anything actually shown is therefore still answerable when he taps it.
                    if (PreviousQueueRule.hasLapsed(
                            android.os.SystemClock.elapsedRealtime() + PreviousQueueRule.DISPLAY_GRACE_MS,
                            offer.expiresAtElapsedRealtime,
                        )
                    ) {
                        lastPreviousQueueOfferToken = offer.token
                        pendingPreviousQueueOffer = null
                        previousQueueOfferArmedEntry = null
                        connection.dismissPreviousQueueOffer()
                        return@LaunchedEffect
                    }

                    lastPreviousQueueOfferToken = offer.token
                    val result = snackbarHostState.showSnackbar(
                        message = offer.title
                            ?.let { previousQueueOfferTitled.format(it) }
                            ?: previousQueueOfferMessage,
                        actionLabel = previousQueueResumeLabel,
                        duration = SnackbarDuration.Long,
                    )
                    pendingPreviousQueueOffer = null
                    // Release the held entry: nothing references it once the prompt is answered.
                    previousQueueOfferArmedEntry = null
                    if (result == SnackbarResult.ActionPerformed) {
                        connection.resumePreviousQueue()
                    } else {
                        connection.dismissPreviousQueueOffer()
                    }
                }

                // Row 733 (audit P22B): «Cola cerrada · Deshacer» after the player sheet was swiped away. Shown for what is
                // left of the window (a rotation re-shows it, never extends it); «Deshacer» puts the queue back paused.
                val queueClosedMessage = stringResource(R.string.queue_closed_undo)
                val queueClosedUndoLabel = stringResource(R.string.undo)
                LaunchedEffect(playerConnection) {
                    val connection = playerConnection ?: return@LaunchedEffect
                    iad1tya.echo.music.playback.DismissedQueueUndo.offer.collectLatest { offer ->
                        if (offer == null) return@collectLatest
                        val remaining = iad1tya.echo.music.playback.DismissedQueueUndoRule.remainingMs(
                            android.os.SystemClock.elapsedRealtime(),
                            offer.expiresAtElapsed,
                        )
                        if (remaining == 0L) {
                            iad1tya.echo.music.playback.DismissedQueueUndo.drop(offer.token)
                            return@collectLatest
                        }
                        val result = kotlinx.coroutines.coroutineScope {
                            val answer = async {
                                // The host shows one snackbar at a time and queues the rest, while this window is already
                                // running: anything else up (the ~10 s previous-queue offer, an offline-mode notice) gives
                                // way, or the undo would sit queued behind it until its 6 s ran out unseen.
                                val clearWay = launch {
                                    androidx.compose.runtime.snapshotFlow { snackbarHostState.currentSnackbarData }.first { data ->
                                        if (data != null && data.visuals.message != queueClosedMessage) data.dismiss()
                                        data?.visuals?.message == queueClosedMessage
                                    }
                                }
                                snackbarHostState.showSnackbar(
                                    message = queueClosedMessage,
                                    actionLabel = queueClosedUndoLabel,
                                    duration = SnackbarDuration.Indefinite,
                                ).also { clearWay.cancel() }
                            }
                            // The window is elapsedRealtime (restore checks it that way) but a coroutine timer is uptime and
                            // stalls in deep sleep. So the snackbar also ends when the screen comes back after the window
                            // closed while the phone slept — event-driven, no polling (rule 7), as PreviousQueueRule does.
                            val lapsed = async {
                                kotlinx.coroutines.withTimeoutOrNull(remaining) {
                                    this@MainActivity.lifecycle.currentStateFlow.first { state ->
                                        state.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) &&
                                            iad1tya.echo.music.playback.DismissedQueueUndoRule.remainingMs(
                                                android.os.SystemClock.elapsedRealtime(),
                                                offer.expiresAtElapsed,
                                            ) == 0L
                                    }
                                }
                            }
                            kotlinx.coroutines.selects.select<SnackbarResult?> {
                                answer.onAwait { it }
                                lapsed.onAwait { null }
                            }.also {
                                answer.cancel()
                                lapsed.cancel()
                            }
                        }
                        if (result == SnackbarResult.ActionPerformed) {
                            iad1tya.echo.music.playback.DismissedQueueUndo.restore(connection.service, offer.token)
                        } else {
                            iad1tya.echo.music.playback.DismissedQueueUndo.drop(offer.token)
                        }
                    }
                }

                // Row 803: «Se recomendará menos a X · Deshacer» after «Menos de esto». The song menu is a sheet that has
                // already closed, so the shell shows it, for the same 6 s window and clearing the way like «Cola cerrada».
                val softDislikeGenericMessage = stringResource(R.string.soft_dislike_undo_generic)
                // Row 852: where the shell snackbar cannot show it, the notice keeps its «Deshacer» in this host, drawn
                // above the player sheet and the menu (composed after BottomSheetMenu below) instead of a Toast.
                val softDislikeOverlayHostState = remember { SnackbarHostState() }
                LaunchedEffect(Unit) {
                    iad1tya.echo.music.dislike.SoftDislikeUndo.offer.collectLatest { offer ->
                        if (offer == null) return@collectLatest
                        val remaining = iad1tya.echo.music.playback.DismissedQueueUndoRule.remainingMs(
                            android.os.SystemClock.elapsedRealtime(),
                            offer.expiresAtElapsed,
                        )
                        if (remaining == 0L) {
                            iad1tya.echo.music.dislike.SoftDislikeUndo.drop(offer.token)
                            return@collectLatest
                        }
                        val message = offer.artistName?.takeIf { it.isNotBlank() }
                            ?.let { this@MainActivity.getString(R.string.soft_dislike_undo_artist, it) }
                            ?: softDislikeGenericMessage
                        // The shell snackbar sits above the Scaffold's bottomBar, which holds the player sheet: with the
                        // player open it would be off-screen, so the notice goes to the overlay host (row 852).
                        var inOverlay = !playerBottomSheetState.isCollapsed && !playerBottomSheetState.isDismissed
                        val shellResult = if (inOverlay) null else kotlinx.coroutines.withTimeoutOrNull(remaining) {
                            kotlinx.coroutines.coroutineScope {
                                val shown = async {
                                    snackbarHostState.showSnackbar(
                                        message = message,
                                        actionLabel = if (offer.canUndo) queueClosedUndoLabel else null,
                                        duration = SnackbarDuration.Indefinite,
                                    )
                                }
                                // Only a plain notice gives way. One with an action (the previous-queue offer, «Cola
                                // cerrada · Deshacer») answers as dismissed when cleared, losing what it offered, so this
                                // notice yields to it in the overlay host instead of waiting unseen behind it.
                                val front = androidx.compose.runtime.snapshotFlow { snackbarHostState.currentSnackbarData }.first { data ->
                                    if (data != null && data.visuals.message != message && data.visuals.actionLabel == null) data.dismiss()
                                    data != null && (data.visuals.message == message || data.visuals.actionLabel != null)
                                }
                                if (front?.visuals?.message == message) {
                                    shown.await()
                                } else {
                                    shown.cancel()
                                    inOverlay = true
                                    null
                                }
                            }
                        }
                        val result = if (!inOverlay) shellResult else kotlinx.coroutines.withTimeoutOrNull(
                            iad1tya.echo.music.playback.DismissedQueueUndoRule.remainingMs(
                                android.os.SystemClock.elapsedRealtime(),
                                offer.expiresAtElapsed,
                            ),
                        ) {
                            softDislikeOverlayHostState.showSnackbar(
                                message = message,
                                actionLabel = if (offer.canUndo) queueClosedUndoLabel else null,
                                duration = SnackbarDuration.Indefinite,
                            )
                        }
                        if (result == SnackbarResult.ActionPerformed) {
                            this@MainActivity.applicationScope.launch {
                                iad1tya.echo.music.dislike.SoftDislikeUndo.undo(
                                    iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(this@MainActivity),
                                    offer.token,
                                )
                            }
                        } else {
                            iad1tya.echo.music.dislike.SoftDislikeUndo.drop(offer.token)
                        }
                    }
                }
                // Row 805 (owner decision H8): the service's notices that need an action come here with their button.
                // Collected only while STARTED, so ActionNotices.post answers false in the background and the service
                // keeps its toast. Event-driven, nothing polled (rule 7).
                LaunchedEffect(Unit) {
                    this@MainActivity.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                        iad1tya.echo.music.playback.ActionNotices.events.collect { notice ->
                            val message = getString(notice.message)
                            // The expanded player sheet is drawn over this Scaffold's snackbar (its error card has its own
                            // sign-in step): there the notice keeps the toast it always had. So does a notice that would
                            // queue behind another snackbar (the previous-queue offer, «Cola cerrada»): queued, it could be
                            // dropped unseen when the screen stops.
                            if (playerBottomSheetState.isExpanded || snackbarHostState.currentSnackbarData != null) {
                                android.widget.Toast.makeText(this@MainActivity, message, android.widget.Toast.LENGTH_LONG).show()
                                return@collect
                            }
                            // Undispatched, so the snackbar is current before the next notice is read; the collector never
                            // waits on it, so no accepted notice is left buffered when repeatOnLifecycle cancels.
                            launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                                val result = snackbarHostState.showSnackbar(
                                    message = message,
                                    actionLabel = getString(notice.action),
                                    duration = SnackbarDuration.Long,
                                )
                                if (result == SnackbarResult.ActionPerformed) {
                                    runCatching { navController.navigateOnce(notice.route) }
                                }
                            }
                        }
                    }
                }

                var showSettingDialoge by remember { mutableStateOf(false) }
                val (offlineMode, onOfflineModeChange) = rememberPreference(OfflineModeKey, defaultValue = false)

                val (lastOpenedVersionCode, setLastOpenedVersionCode) = rememberPreference(iad1tya.echo.music.constants.LastOpenedVersionCodeKey, -1)
                var showWelcomeDialog by remember { mutableStateOf(false) }
                // The welcome tour pending its "de ÚLTIMO" moment (fires on arrival at home).
                var pendingWelcomeTour by remember { mutableStateOf(false) }
                val onboardingArtistsDone by rememberPreference(iad1tya.echo.music.constants.OnboardingArtistsDoneKey, false)
                // Registry row 871: the new welcome (its «Conecta tu música» part comes here, after the licence).
                val welcomeDone by rememberPreference(iad1tya.echo.music.constants.WelcomeDoneKey, false)
                val termsAcceptedAppVersionCode by rememberPreference(iad1tya.echo.music.constants.TermsAcceptedAppVersionKey, 0)

                // Tutorials / Welcome only show on FIRST RUN EVER (lastOpenedVersionCode == -1), NEVER on app updates.
                val welcomeWillShow = lastOpenedVersionCode == -1
                // One-shot "open music links with Aura" prompt — after the first-run welcome/onboarding, and
                // only while Android has not already given Aura the YouTube Music links.
                val (openLinksPromptShown, setOpenLinksPromptShown) =
                    rememberPreference(iad1tya.echo.music.constants.OpenLinksPromptShownKey, false)
                var showOpenLinksPrompt by remember { mutableStateOf(false) }
                LaunchedEffect(welcomeWillShow, showWelcomeDialog, openLinksPromptShown) {
                    if (openLinksPromptShown || welcomeWillShow || showWelcomeDialog) return@LaunchedEffect
                    delay(4000)
                    if (iad1tya.echo.music.ui.screens.isAuraOpeningMusicLinks(this@MainActivity)) {
                        setOpenLinksPromptShown(true)
                    } else {
                        showOpenLinksPrompt = true
                    }
                }

                LaunchedEffect(lastOpenedVersionCode) {
                    if (lastOpenedVersionCode == -1) {
                        // OWNER DIRECTIVE (2026-09-04): "el tutorial de nueva apariencia aparezca
                        // de ÚLTIMO". The welcome tour used to fire FIRST, before the whole
                        // onboarding (artists → genres → Spotify → YouTube). It now runs LAST:
                        // first-run sends the user straight into onboarding and arms a pending
                        // flag; the tour fires when the user finally reaches home (see the
                        // backstack observer below) — from "Comenzar a usar Aura", "Comenzar" or
                        // skipping every step. Reinstallations with the onboarding already done
                        // keep the old behavior (the tour is the only thing left to show).
                        // Registry row 871 (plan phase 2): the onboarding is now the new welcome's «Conecta tu
                        // música» → «Listo»; the artists and genres steps live in Ajustes ▸ Contenido. Anyone the
                        // welcome is not owed to (an install from before it, or one that already reached «Listo»)
                        // gets only the tour, as a reinstall with the onboarding done always did.
                        if (!iad1tya.echo.music.ui.screens.welcome.WelcomeFlow.showWelcome(
                                welcomeDone = welcomeDone,
                                lastOpenedVersionCode = lastOpenedVersionCode,
                                onboardingArtistsDone = onboardingArtistsDone,
                                termsAcceptedAppVersionCode = termsAcceptedAppVersionCode,
                            )
                        ) {
                            showWelcomeDialog = true
                        } else {
                            pendingWelcomeTour = true
                            navController.navigate(iad1tya.echo.music.ui.screens.welcome.WELCOME_CONNECT_ROUTE)
                        }
                    } else if (lastOpenedVersionCode < BuildConfig.VERSION_CODE) {
                        // Silently advance the version code on update without interrupting the user.
                        setLastOpenedVersionCode(BuildConfig.VERSION_CODE)
                    }
                }

                // The "tutorial de último" trigger: any arrival at home with the tour pending
                // fires it exactly once (welcomeWillShow keeps suppressing the battery/update
                // prompts until LastOpenedVersionCodeKey is written on tour close).
                val currentRouteForTour by navController.currentBackStackEntryAsState()
                LaunchedEffect(currentRouteForTour?.destination?.route, pendingWelcomeTour) {
                    if (pendingWelcomeTour && currentRouteForTour?.destination?.route == "home") {
                        pendingWelcomeTour = false
                        showWelcomeDialog = true
                    }
                }

                LaunchedEffect(Unit) {
                    if (pendingIntent != null) {
                        handleDeepLinkIntent(pendingIntent!!, navController)
                        pendingIntent = null
                    } else {
                        handleDeepLinkIntent(intent, navController)
                    }
                }

                // ONE-SHOT at startup only: if the YouTube Music login (which cold-restarts the app) set
                // this flag in the PREVIOUS process, return now to the sync selection. Reading it
                // reactively also fired the instant the user tapped "Iniciar sesión" — yanking them off
                // the login screen ("the page keeps restarting / I can't log in"). LaunchedEffect(Unit)
                // runs once on launch, so setting the flag later in-session never triggers a navigation.
                val (_, clearOpenYtmSyncAfterLogin) =
                    rememberPreference(iad1tya.echo.music.constants.OpenYtmSyncAfterLoginKey, false)
                LaunchedEffect(Unit) {
                    val open = context.dataStore.data
                        .map { it[iad1tya.echo.music.constants.OpenYtmSyncAfterLoginKey] ?: false }
                        .first()
                    if (open) {
                        clearOpenYtmSyncAfterLogin(false)
                        kotlinx.coroutines.delay(700)
                        runCatching { navController.navigate("settings/ytm_sync") }
                    }
                }

                // When a newer release is on GitHub: notify (once per tag) and open the update screen
                // so the user never has to dig for it. Skipped while welcome/changelog is due this launch.
                LaunchedEffect(Unit) {
                    // Offline and first: an update flag / notification left from a release that is now INSTALLED must not
                    // keep announcing it (owner 2026-10-19: «de la nada dice que tiene actualizaciones disponibles»).
                    kotlinx.coroutines.withContext(Dispatchers.IO) {
                        runCatching { iad1tya.echo.music.echomusic.updater.reconcileStaleUpdateOffer(this@MainActivity) }
                        // The installer's job is done: free the APK just installed (and older ones) from the phone.
                        runCatching { iad1tya.echo.music.echomusic.updater.cleanInstalledUpdates(this@MainActivity) }
                    }
                    if (welcomeWillShow || showWelcomeDialog) return@LaunchedEffect
                    if (!getAutoUpdateCheckSetting(this@MainActivity)) return@LaunchedEffect
                    kotlinx.coroutines.delay(2200)
                    val deferred = kotlinx.coroutines.CompletableDeferred<Pair<Boolean, String>>()
                    var checkFailed = false
                    checkForUpdate(
                        context = this@MainActivity,
                        onSuccess = { tag, isAvailable, _, _, _, _, _, _, _ ->
                            deferred.complete(isAvailable to tag)
                        },
                        onError = { checkFailed = true; deferred.complete(false to "") },
                    )
                    val (available, tag) = deferred.await()
                    if (!available || tag.isBlank()) {
                        // A completed check that found NOTHING newer is the truth: clear what an earlier check left.
                        if (!checkFailed) {
                            saveUpdateAvailableState(this@MainActivity, false)
                            runCatching {
                                getSystemService(android.app.NotificationManager::class.java)
                                    .cancel(iad1tya.echo.music.echomusic.updater.UPDATE_NOTIFICATION_ID)
                            }
                        }
                        return@LaunchedEffect
                    }
                    saveUpdateAvailableState(this@MainActivity, true, tag)
                    if (getUpdateNotificationsSetting(this@MainActivity)) {
                        val last = context.dataStore
                            .get(iad1tya.echo.music.constants.LastUpdateNotifiedTagKey, "")
                        if (tag != last) {
                            val nm = getSystemService(android.app.NotificationManager::class.java)
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                nm.createNotificationChannel(
                                    android.app.NotificationChannel(
                                        "app_updates",
                                        "Actualizaciones de la app",
                                        android.app.NotificationManager.IMPORTANCE_DEFAULT,
                                    ),
                                )
                            }
                            val launchIntent = android.content.Intent(
                                this@MainActivity,
                                MainActivity::class.java,
                            ).apply {
                                flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                                    android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
                                putExtra(EXTRA_OPEN_UPDATE, true)
                                putExtra(EXTRA_UPDATE_TAG, tag)
                            }
                            val pending = android.app.PendingIntent.getActivity(
                                this@MainActivity,
                                2003,
                                launchIntent,
                                android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                                    android.app.PendingIntent.FLAG_IMMUTABLE,
                            )
                            val notification = androidx.core.app.NotificationCompat.Builder(
                                this@MainActivity,
                                "app_updates",
                            )
                                .setSmallIcon(R.drawable.ic_launcher_nobg)
                                .setContentTitle("Actualización disponible")
                                .setContentText("Aura Hi-Res Player $tag ya está disponible. Toca para actualizar.")
                                .setContentIntent(pending)
                                .setAutoCancel(true)
                                .build()
                            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU ||
                                androidx.core.app.ActivityCompat.checkSelfPermission(
                                    this@MainActivity,
                                    android.Manifest.permission.POST_NOTIFICATIONS,
                                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                            ) {
                                androidx.core.app.NotificationManagerCompat.from(this@MainActivity)
                                    .notify(2003, notification)
                            }
                            context.dataStore.edit {
                                it[iad1tya.echo.music.constants.LastUpdateNotifiedTagKey] = tag
                            }
                        }
                    }
                    runCatching {
                        navController.navigate("settings/update") {
                            launchSingleTop = true
                        }
                    }
                }

                DisposableEffect(Unit) {
                    val listener = Consumer<Intent> { intent ->
                        handleDeepLinkIntent(intent, navController)
                    }

                    addOnNewIntentListener(listener)
                    onDispose { removeOnNewIntentListener(listener) }
                }

                val currentTitle = when (navBackStackEntry?.destination?.route) {
                    Screens.Home.route -> "Aura Hi-Res Player"
                    Screens.Novedades.route -> stringResource(R.string.tab_novedades)
                    Screens.Search.route -> stringResource(R.string.search)
                    Screens.Library.route -> stringResource(R.string.filter_library)
                    Screens.ListenTogether.route -> stringResource(R.string.together)
                    else -> ""
                }



                val pauseListenHistory by rememberPreference(PauseListenHistoryKey, defaultValue = false)
                val eventCount by database.eventCount().collectAsState(initial = 0)
                val showHistoryButton = remember(pauseListenHistory, eventCount) {
                    !(pauseListenHistory && eventCount == 0)
                }

                val baseBg = if (pureBlack) Color.Black else MaterialTheme.colorScheme.surfaceContainer

                // ── The four global top-bar actions, re-hosted in the new screens' own header ──────
                // Read the two snackbar strings here (not inside the TopAppBar's `actions` scope) so the
                // offline toggle behaves identically whichever shell renders it.
                val offlineModeOnMessage = stringResource(R.string.offline_mode_on)
                val offlineModeOffMessage = stringResource(R.string.offline_mode_off)
                val auraTopActions: (@Composable () -> Unit)? = if (newUiShell) {
                    {
                        AuraGlobalActions(
                            // Same condition as the classic bar: Listen Together only appears here when
                            // the user hosts it in the top bar, because it is then filtered OUT of the
                            // bottom navigation and this is its only entry point.
                            showListenTogether = listenTogetherInTopBar,
                            // Escuchar juntos is a TOP-LEVEL destination (it is one of
                            // Screens.MainScreens, merely filtered out of the bottom bar while it lives
                            // up here), so it has to travel on the tab NavOptions for the same reason
                            // Ajustes does: pushed on top of Biblioteca it poisons the saved back stack
                            // and every later Biblioteca tap lands on it. This branch only exists while
                            // the flag is on (`auraTopActions` is null otherwise), so the classic top
                            // bar's copy of this call is left exactly as it is.
                            onListenTogetherClick = {
                                if (currentRoute != Screens.ListenTogether.route) {
                                    navController.navigateAsTab(Screens.ListenTogether.route)
                                }
                            },
                            showHistory = showHistoryButton,
                            onHistoryClick = { navController.navigate("history") },
                            offlineMode = offlineMode,
                            onOfflineToggle = {
                                val enabled = !offlineMode
                                onOfflineModeChange(enabled)
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (enabled) offlineModeOnMessage else offlineModeOffMessage
                                    )
                                }
                            },
                            accountImageUrl = accountImageUrl,
                            onAccountClick = { showSettingDialoge = true },
                            // Reconocimiento used to be the fourth bottom-bar cell; the render gives
                            // that slot to Ajustes, and `navigate("recognition…")` exists in exactly
                            // one place in the app, so the feature would have lost its only door.
                            // Same lambda as before — it still collapses the sheet and autostarts.
                            onRecognitionClick = onMusicRecognitionClick,
                        )
                    }
                } else {
                    null
                }

                // ── Liquid Glass (Beta) ── DEFAULT OFF in the preference, but SEEDED ON for fresh
                // installs. FORCED GOVERNOR (owner directive 2026-08-29, S26 Ultra/One UI 8.5): the
                // stored master switch alone decides whether glass renders — the old AND with
                // isGlassEligible() (API/tier/TV/PerformanceMode) disabled the effect on whole device
                // families while the switch itself looked alive, which reads as a placebo. Only
                // Performance Mode still vetoes at runtime: it is the app's OWN battery contract and
                // the user flipped it deliberately; it is read reactively (keyed on highPerfMode) so
                // toggling it flips glass instantly without a restart. The renderers keep their own
                // API-31 internal guard (below it the effect is a no-op, never a crash), and haze's
                // fallbackTint keeps sub-31 chrome legible.
                val glassRuntimeAllowed = !highPerfMode
                val (liquidGlassGlobalEnabled) = rememberPreference(LiquidGlassGlobalEnabledKey, defaultValue = false)
                val (liquidGlassVibrancy) = rememberPreference(LiquidGlassVibrancyKey, defaultValue = 1f)
                val (liquidGlassBlurRadius) = rememberPreference(LiquidGlassBlurRadiusKey, defaultValue = 8f)
                val (liquidGlassLensHeight) = rememberPreference(LiquidGlassLensHeightKey, defaultValue = 0.5f)
                val (liquidGlassLensAmount) = rememberPreference(LiquidGlassLensAmountKey, defaultValue = 0.5f)
                // Owner 2026-12-02: chromatic aberration OFF by default; a value the user saved still wins.
                val (liquidGlassChromaticAberration) = rememberPreference(LiquidGlassChromaticAberrationKey, defaultValue = false)
                val (liquidGlassDepthEffect) = rememberPreference(LiquidGlassDepthEffectKey, defaultValue = true)
                val (liquidGlassSurfaceTintColorInt) = rememberPreference(LiquidGlassSurfaceTintColorKey, defaultValue = 0)
                val (liquidGlassSurfaceOpacity) = rememberPreference(LiquidGlassSurfaceOpacityKey, defaultValue = 0.4f)
                // 0 = theme-adaptive text color (dark on light glass, white on dark). Deliberately NOT
                // upstream's hardcoded-white default, which was illegible on light themes.
                val (liquidGlassTextColorInt) = rememberPreference(LiquidGlassTextColorKey, defaultValue = 0)
                val (liquidGlassPlayerEnabled) = rememberPreference(LiquidGlassPlayerEnabledKey, defaultValue = true)
                val (liquidGlassMiniPlayerEnabled) = rememberPreference(LiquidGlassMiniPlayerEnabledKey, defaultValue = true)
                val (liquidGlassNavBarEnabled) = rememberPreference(LiquidGlassNavBarEnabledKey, defaultValue = true)
                val (liquidGlassInteractive) = rememberPreference(LiquidGlassInteractiveKey, defaultValue = false)
                val glassEffectConfig = remember(
                    liquidGlassGlobalEnabled, glassRuntimeAllowed, liquidGlassVibrancy, liquidGlassBlurRadius,
                    liquidGlassLensHeight, liquidGlassLensAmount, liquidGlassChromaticAberration,
                    liquidGlassDepthEffect, liquidGlassSurfaceTintColorInt,
                    liquidGlassSurfaceOpacity, liquidGlassTextColorInt, liquidGlassPlayerEnabled,
                    liquidGlassMiniPlayerEnabled, liquidGlassNavBarEnabled, liquidGlassInteractive,
                ) {
                    GlassEffectConfig(
                        // FORCED (owner directive 2026-08-29): no isGlassEligible() AND here — the
                        // switch is the governor. Only the app's own Performance Mode still vetoes.
                        globalEnabled = liquidGlassGlobalEnabled && glassRuntimeAllowed,
                        vibrancy = liquidGlassVibrancy,
                        blurRadius = liquidGlassBlurRadius,
                        lensHeight = liquidGlassLensHeight,
                        lensAmount = liquidGlassLensAmount,
                        chromaticAberration = liquidGlassChromaticAberration,
                        depthEffect = liquidGlassDepthEffect,
                        surfaceTintColor = if (liquidGlassSurfaceTintColorInt == 0) Color.Unspecified else Color(liquidGlassSurfaceTintColorInt),
                        surfaceOpacity = liquidGlassSurfaceOpacity,
                        textColor = if (liquidGlassTextColorInt == 0) Color.Unspecified else Color(liquidGlassTextColorInt),
                        playerEnabled = liquidGlassPlayerEnabled,
                        miniPlayerEnabled = liquidGlassMiniPlayerEnabled,
                        navBarEnabled = liquidGlassNavBarEnabled,
                        interactive = liquidGlassInteractive,
                    )
                }
                // The app-content layer glass surfaces sample from. Only recorded into while glass is
                // globally enabled (see the conditional layerBackdrop on the NavHost below), so the
                // default-OFF path costs nothing.
                val appBackdrop = rememberLayerBackdrop {
                    drawRect(baseBg)
                    drawContent()
                }

                val ringtoneViewModel: RingtoneViewModel = hiltViewModel()
                val ringtoneUiState by ringtoneViewModel.uiState.collectAsState()

                // 🔴 EL ATAJO A INICIO del minirreproductor (punto 1 del dueño, 2026-09-17).
                //
                // Se decide AQUÍ porque los dos datos que lo gobiernan viven aquí: la ruta actual y si
                // la barra de abajo se dibuja. `null` = el botón no existe, y es lo que pasa en cuanto
                // la barra vuelve a estar visible — *"el botón desaparece y el mini reproductor vuelve a
                // la normalidad"*. La condición es **el mismo** `shouldShowNavigationBar` que esconde la
                // barra, así que no hay ni un fotograma con dos botones de Inicio.
                //
                // `showRail` también lo apaga: en disposición ancha la navegación vive en el raíl
                // lateral, que siempre está a la vista, y ahí el atajo no resuelve nada.
                val auraHomeShortcut: (() -> Unit)? = remember(
                    newUiShell, navBarShown, showRail, navController,
                ) {
                    if (newUiShell && !navBarShown && !showRail) {
                        { navController.goHomeAlways() }
                    } else {
                        null
                    }
                }
                CompositionLocalProvider(
                    LocalAuraHomeShortcut provides auraHomeShortcut,
                    LocalRingtoneViewModel provides ringtoneViewModel,
                    LocalDatabase provides database,
                    LocalContentColor provides if (pureBlack) Color.White else contentColorFor(MaterialTheme.colorScheme.surface),
                    LocalPlayerConnection provides playerConnection,
                    LocalPlayerAwareWindowInsets provides playerAwareWindowInsets,
                    LocalDownloadUtil provides downloadUtil,
                    LocalShimmerTheme provides ShimmerTheme,
                    LocalSyncUtils provides syncUtils,
                    LocalListenTogetherManager provides listenTogetherManager,
                    LocalIsInPipMode provides inPipMode,
                    LocalGlassEffectConfig provides glassEffectConfig,
                    LocalAppBackdrop provides appBackdrop,
                    LocalAuraTopActions provides auraTopActions,
                ) {
                    // HALLAZGO-049 (GAP-4): AuraPaletteSync only ran from the AuraShell gate, so routes
                    // that never pass through it (the EQ screen, rail/wide layouts) wore a stale palette
                    // that did not follow the artwork. The sync is idempotent and keyed, so a root-level
                    // call while the redesign is on keeps the dynamic AuraPalette live for EVERY screen.
                    // It MUST live inside this CompositionLocalProvider: it reads
                    // LocalPlayerConnection.current, whose default throws "No PlayerConnection provided"
                    // — a call above the provider crashed the very first composition (BETA-008,
                    // HALLAZGO-050).
                    if (newUiShell) {
                        AuraPaletteSync()
                        // Row 342: the ONE clock that animates the cover colours on every screen. Owner 2026-12-02: at half
                        // rate while the shell glass samples the screens (its haze source exists exactly when glass is on
                        // in the new UI) and the player sheet does not cover them.
                        AuraAmbientMotionTicker(
                            behindGlass = glassEffectConfig.globalEnabled &&
                                (glassEffectConfig.navBarEnabled || glassEffectConfig.miniPlayerEnabled) &&
                                !playerBottomSheetState.isExpanded,
                        )
                    }

                    // SHELL GLASS (A1): the one haze source the shell chrome samples — nav bar, mini
                    // pill and (2026-08-29) the global top bar. Provided only while the new UI is on
                    // AND the Liquid Glass master switch is on (owner directive: the toggle is the
                    // governor — before this it rendered unconditionally while the switch in Tema
                    // looked dead). OFF/null → every shellGlass surface composes its opaque ground
                    // fallback, byte-identical to the pre-glass look. The classic shell keeps its
                    // own opaque surfaces either way.
                    val shellHazeState = if (newUiShell && glassEffectConfig.globalEnabled) {
                        remember { dev.chrisbanes.haze.HazeState() }
                    } else {
                        null
                    }
                    // PLAYER-SHEET HAZE SOURCE (owner 2026-08-31: "la transparencia tiene que ver la
                    // parte de atrás DEL REPRODUCTOR, no la de inicio"): created at SHELL level so
                    // BOTH the player content (which marks itself as its source via
                    // LocalPlayerSheetHazeState) and the overlay hosts (BottomSheetMenu/BottomSheetPage,
                    // composed after the Scaffold) can see it. LocalOverlayHazeState resolves the
                    // priority: player source when the player sheet is expanded, shell source for
                    // menus over normal screens.
                    val playerSheetHazeState = if (newUiShell && glassEffectConfig.globalEnabled) {
                        remember { dev.chrisbanes.haze.HazeState() }
                    } else {
                        null
                    }
                    // GLASS PORTAL (owner 2026-09-14: floating windows with the mini player's glass):
                    // in-window dialogs register here and compose at the outlet next to BottomSheetMenu.
                    val auraOverlayHost = if (shellHazeState != null) {
                        remember { iad1tya.echo.music.ui.newui.AuraOverlayHostState() }
                    } else {
                        null
                    }
                    androidx.compose.runtime.CompositionLocalProvider(
                        iad1tya.echo.music.ui.newui.LocalAuraOverlayHost provides auraOverlayHost,
                        iad1tya.echo.music.ui.newui.LocalShellHazeState provides shellHazeState,
                        iad1tya.echo.music.ui.newui.LocalPlayerSheetHazeState provides playerSheetHazeState,
                        // DYNAMIC: the player's own source while its sheet is expanded (the menu
                        // opens FROM the player → glass shows the player), the shell's NavHost
                        // source otherwise (song menus over normal screens). isExpanded is a
                        // reactive state — this flips in the same frame the sheet does.
                        iad1tya.echo.music.ui.newui.LocalOverlayHazeState provides if (playerBottomSheetState.isExpanded) {
                            playerSheetHazeState
                        } else {
                            shellHazeState
                        },
                    ) {

                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        topBar = {
                            // Extracted to a val (registry row 196, audit fix #3b) so the
                            // AnimatedVisibility AND the glass gate in the TopAppBar's modifier below
                            // read the SAME boolean from one place. The moment it flips false the 200ms
                            // exit fade starts AND the hazeChild dismantles in the same frame: during
                            // that window the NavHost is mid-transition with BOTH destinations
                            // composed, and the bar must not sample that sliding sandwich.
                            val topBarVisible = shouldShowTopBar && !auraOwnsHeader
                            AnimatedVisibility(
                                // "la parte donde está el título de la app está fea, solo es una barra
                                // negra y ya" — with the new UI on, routes that draw their own
                                // [AuraScreenHeader] get NO global bar: it was an opaque
                                // surfaceContainer rectangle occluding the ambient bloom, and on Inicio
                                // it stacked a SECOND header above the new one. Its actions are not lost;
                                // they are provided through [LocalAuraTopActions] and rendered inside
                                // that header's trailing slot.
                                visible = topBarVisible,
                                enter = fadeIn(animationSpec = tween(durationMillis = 300)),
                                exit = fadeOut(animationSpec = tween(durationMillis = 200))
                            ) {
                                Row {
                                    // Resolved BEFORE the TopAppBar call (a `val` cannot live inside
                                    // an argument list): the glass surface this bar wears, or null
                                    // when the Liquid Glass switch is off / classic shell.
                                    val topBarHazeState = iad1tya.echo.music.ui.newui.LocalShellHazeState.current
                                    // UNIFIED CONTRACT (2026-08-31): the global TopAppBar samples
                                    // live whenever it is visible — same as the chrome. The
                                    // ShellScrollBus stays wired for Performance Mode; this bar
                                    // no longer freezes on gestures (the freeze was the visible
                                    // "transparency turns off" the owner reported).
                                    val shellScrollActive = false
                                    TopAppBar(
                                        title = {
                                            if (navBackStackEntry?.destination?.route == Screens.Home.route) {
                                                Text(
                                                    text = buildAnnotatedString {
                                                        withStyle(
                                                            SpanStyle(
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                                fontWeight = FontWeight.Light
                                                            )
                                                        ) {
                                                            append(stringResource(R.string.app_name_aura) + " ")
                                                        }
                                                        withStyle(
                                                            SpanStyle(
                                                                color = BrandAccent,
                                                                fontWeight = FontWeight.SemiBold
                                                            )
                                                        ) {
                                                            append(stringResource(R.string.app_name_hi_res))
                                                        }
                                                    },
                                                    // Relative letter spacing (em) so it scales with the
                                                    // font, and autoSize shrinks the wordmark to fit any
                                                    // width (e.g. Pixel 8) instead of clipping to "AURA".
                                                    style = MaterialTheme.typography.titleLarge.copy(
                                                        letterSpacing = 0.2.em
                                                    ),
                                                    maxLines = 1,
                                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                                    softWrap = false,
                                                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
                                                        minFontSize = 12.sp,
                                                        maxFontSize = 22.sp,
                                                    ),
                                                )
                                            } else {
                                                Text(
                                                    text = currentTitle,
                                                    style = MaterialTheme.typography.titleLarge.copy(
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 24.sp
                                                    ),
                                                )
                                            }
                                        },
                                        actions = {
                                            // When Listen Together is hosted in the top bar it is filtered out of
                                            // the bottom navigation, so provide its entry point here — otherwise the
                                            // default (top-bar) config leaves the feature with no way to reach it.
                                            if (listenTogetherInTopBar) {
                                                IconButton(onClick = {
                                                    ActionLog.tap(ActionId.MAIN_TOPBAR_TOGETHER)
                                                    navController.navigate(Screens.ListenTogether.route) {
                                                        launchSingleTop = true
                                                    }
                                                }) {
                                                    Icon(
                                                        painter = painterResource(R.drawable.group_outlined),
                                                        contentDescription = stringResource(R.string.together)
                                                    )
                                                }
                                            }
                                            if (showHistoryButton) {
                                                IconButton(onClick = { ActionLog.tap(ActionId.MAIN_TOPBAR_HISTORY); navController.navigate("history") }) {
                                                    Icon(
                                                        painter = painterResource(R.drawable.music_history),
                                                        contentDescription = stringResource(R.string.history)
                                                    )
                                                }
                                            }
                                            val offlineModeOnMsg = stringResource(R.string.offline_mode_on)
                                            val offlineModeOffMsg = stringResource(R.string.offline_mode_off)
                                            IconButton(onClick = {
                                                val enabled = !offlineMode
                                                onOfflineModeChange(enabled)
                                                coroutineScope.launch {
                                                    snackbarHostState.showSnackbar(
                                                        if (enabled) offlineModeOnMsg else offlineModeOffMsg
                                                    )
                                                }
                                            }) {
                                                Icon(
                                                    painter = painterResource(if (offlineMode) R.drawable.offline else R.drawable.cloud),
                                                    contentDescription = stringResource(R.string.offline_mode)
                                                )
                                            }
                                             IconButton(onClick = { ActionLog.tap(ActionId.MAIN_TOPBAR_ACCOUNT); showSettingDialoge = true }) {
                                                if (accountImageUrl != null) {
                                                    AsyncImage(
                                                        model = accountImageUrl,
                                                        contentDescription = stringResource(R.string.account),
                                                        modifier = Modifier
                                                            .size(24.dp)
                                                            .clip(CircleShape)
                                                    )
                                                 } else {
                                                     Icon(
                                                         painter = painterResource(R.drawable.settings),
                                                         contentDescription = stringResource(R.string.settings),
                                                         modifier = Modifier.size(24.dp)
                                                     )
                                                 }
                                            }
                                        },
                                        scrollBehavior = topAppBarScrollBehavior,
                                        // TOP BAR GLASS (owner directive 2026-08-29: "la barra
                                        // superior donde aparecen los títulos al entrar a
                                        // artistas/álbumes/playlists/canciones también la quiero
                                        // translúcida con liquid glass"): same A1 recipe that the nav
                                        // bar already uses — and the one verified working on Samsung,
                                        // where window blur is a silent no-op (HALLAZGO-034). The
                                        // scaffold body fills max size and draws UNDER this bar (see
                                        // the content Row: innerPadding is not applied), so the
                                        // hazeSource below the bar is real and the frost samples actual
                                        // scrolling content — the same geometry the nav bar samples.
                                        // shellGlass IS the surface (commit 0b1151e lesson): the
                                        // containerColor must be transparent or it would cover the
                                        // glass. No source (glass off, classic shell, sub-API-31,
                                        // previews) → the exact solid colors that shipped before.
                                        colors = if (topBarHazeState != null) {
                                            TopAppBarDefaults.topAppBarColors(
                                                containerColor = Color.Transparent,
                                                scrolledContainerColor = Color.Transparent,
                                                titleContentColor = MaterialTheme.colorScheme.onSurface,
                                                actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                navigationIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        } else {
                                            // Settings pages in the new UI sit on the cover's ground: the bar is that ground at 86 %
                                            // (still readable over scrolled rows), not Material's flat surfaceContainer.
                                            val coverBar = newUiShell && !pureBlack &&
                                                (currentRoute?.startsWith("settings/") == true || currentRoute == "uptime")
                                            TopAppBarDefaults.topAppBarColors(
                                                containerColor = if (pureBlack) Color.Black else if (coverBar) AuraPalette.Ground.copy(alpha = 0.86f) else MaterialTheme.colorScheme.surfaceContainer,
                                                scrolledContainerColor = if (pureBlack) Color.Black else if (coverBar) AuraPalette.Ground.copy(alpha = 0.86f) else MaterialTheme.colorScheme.surfaceContainer,
                                                titleContentColor = MaterialTheme.colorScheme.onSurface,
                                                actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                navigationIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        },
                                        windowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Top),
                                        // GLASS GATES (registry row 196, audit fix #3b): the hazeChild
                                        // unmounts the INSTANT either gate trips — it is REPLACED by
                                        // the flat frozen tint, never painted on top of it (hazeChild
                                        // IS the surface, lesson 0b1151e). Gate 1 = the scroll bus:
                                        // mid-gesture/fling the sampled NavHost layer is re-recorded
                                        // every frame, so the bar freezes to
                                        // GroundRaised.copy(0.72f) — the same tint the detail bars
                                        // and the nav bar wear mid-gesture — and the glass returns
                                        // when the scroll settles. Gate 2 = the exit window: the
                                        // AnimatedVisibility above fades this bar out over 200ms when
                                        // navigating into a detail screen, and DURING that fade the
                                        // NavHost is mid-transition with BOTH destinations composed —
                                        // the top bar kept sampling that sliding sandwich for 200ms
                                        // after it was logically gone. Tying the glass to `visible`
                                        // (the same expression the AnimatedVisibility reads) makes the
                                        // hazeChild dismantle at the first frame of the exit: the
                                        // fade animates a plain tint for its 200ms, sampling nothing.
                                        modifier = Modifier
                                            // The glass surface itself, sampling the content that
                                            // scrolls beneath the bar. Applied BEFORE the insets
                                            // padding so the frost also covers the status-bar strip
                                            // the bar reserves above the title.
                                            .then(
                                                if (topBarHazeState != null && !shellScrollActive && topBarVisible) {
                                                    Modifier.shellGlass(topBarHazeState)
                                                } else if (topBarHazeState != null) {
                                                    // Scrolling or exiting: frozen plate.
                                                    Modifier.background(AuraPalette.GroundRaised.copy(alpha = 0.72f))
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .windowInsetsPadding(
                                            if (showRail) {
                                                WindowInsets(left = NavigationBarHeight)
                                                    .add(cutoutInsets.only(WindowInsetsSides.Start))
                                            } else {
                                                cutoutInsets.only(WindowInsetsSides.Start + WindowInsetsSides.End)
                                            }
                                        )
                                    )
                                }
                            }
                        },
                        bottomBar = {
                            val onNavItemClick: (Screens, Boolean) -> Unit = remember(navController, coroutineScope, topAppBarScrollBehavior, playerBottomSheetState) {
                                { screen: Screens, isSelected: Boolean ->
                                    // In the split player the pane stays open until the user minimizes it.
                                    if (playerBottomSheetState.isExpanded) {
                                        playerBottomSheetState.collapseAfterNavigate()
                                    }

                                    if (isSelected) {
                                        navController.currentBackStackEntry?.savedStateHandle?.set("scrollToTop", true)
                                        coroutineScope.launch {
                                            topAppBarScrollBehavior.state.resetHeightOffset()
                                        }
                                    } else {
                                        // Inicio: the same three-step ladder the mini player's home shortcut got on 2026-09-17
                                        // (the bar's own cell never did: `navigateAsTab` alone restores the stack you
                                        // just left). Any other tab already in the stack lands on ITS ROOT — see
                                        // [navigateToTab].
                                        if (screen.route == Screens.Home.route) {
                                            navController.goHomeAlways()
                                        } else {
                                            navController.navigateToTab(screen.route)
                                        }
                                    }
                                }
                            }

                            if (!showRail && currentRoute != "update" && currentRoute != "ambient_mode") {
                                // This Box lives in the Scaffold's bottomBar slot, which measures it LOOSE: it is only as big
                                // as its children. On a phone the player host is `fillMaxSize` so it was always the window; in
                                // the wide split the host is `width(widePaneWidth)`, the Box collapsed to ~one pane + capsule
                                // and `align(BottomEnd)` / `align(BottomCenter)` aligned inside THAT, not inside the window
                                // (beta4: the player showed in the left half, the capsule never centred). Wide = fill the window.
                                Box(modifier = if (auraWideBottom || splitActive) Modifier.fillMaxSize() else Modifier) {
                                    // Always the Aura player: the classic BottomSheetPlayer this used to fall
                                    // back to was deleted (audit D-002, 2026-11-22).
                                    // The player-sheet haze source is created and provided at SHELL
                                    // level (see LocalOverlayHazeState above) — the player content
                                    // marks itself as that source inside AuraPlayer.
                                    // Wide + full-screen mode: the mini player shares its row with the nav capsule, so it
                                    // starts to the capsule's right. In split mode the sheet IS the right pane and needs none.
                                    val playerVisibleWide = !playerBottomSheetState.isDismissed
                                    val miniStartInset = if (auraWideBottom && !splitActive && playerVisibleWide && navBarShown) {
                                        auraWideNavWidth(windowMaxWidth, playerVisible = true) + AuraWideNavGap
                                    } else {
                                        0.dp
                                    }
                                    androidx.compose.runtime.CompositionLocalProvider(
                                        LocalAuraWidePlayerMode provides widePlayerMode,
                                        LocalAuraMiniStartInset provides miniStartInset,
                                    ) {
                                        BottomSheetPlayerHost(
                                            state = playerBottomSheetState,
                                            navController = navController,
                                            pureBlack = pureBlack,
                                            // Split mode: the whole sheet (mini pill AND expanded player) lives in the right pane.
                                            modifier = if (splitActive) {
                                                Modifier.align(Alignment.BottomEnd).width(widePaneWidth)
                                            } else {
                                                Modifier
                                            },
                                        )
                                    }

                                    // Spotify's two cards: the dark ground with two rounded holes over the screen and the
                                    // player pane. No layout, no touches — see [AuraSplitCardsFrame]. Under the capsule/pill.
                                    if (splitActive) {
                                        iad1tya.echo.music.ui.newui.AuraSplitCardsFrame(
                                            paneWidth = widePaneWidth,
                                            topInset = splitTopInset,
                                            bottomInset = bottomInset,
                                            progress = { playerBottomSheetState.progress },
                                        )
                                    }

                                    // Derived from [shellNavBarHeight], so the bar, the slide animation and
                                    // the bottom window inset always agree about how tall the bar is.
                                    val navSlideDistance = if (auraWideBottom) {
                                        bottomInset + AuraNavBarHeight + AuraWideBarMargin
                                    } else if (newUiShell) {
                                        bottomInset + AuraNavBarHeight
                                    } else {
                                        bottomInset + FloatingToolbarBottomPadding + NavigationBarHeight
                                    }

                                    // HALLAZGO-027: only the STATIC part of the offset is computed here.
                                    // The progress-dependent slide is evaluated in the graphicsLayer below
                                    // at draw time — reading progress in composition recomposed this whole
                                    // shell Box once per frame of the sheet flip.
                                    val navHidden = navigationBarHeight == 0.dp
                                    val navStaticOffsetY = if (navHidden) {
                                        navSlideDistance
                                    } else {
                                        navSlideDistance * (1 - navigationBarHeight.coerceAtMost(shellNavBarHeight) / shellNavBarHeight)
                                    }

                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            // Wide: the capsule is aligned (centre / start) inside THIS box, so it spans the window.
                                            .then(if (auraWideBottom) Modifier.fillMaxWidth() else Modifier)
                                            .height(navSlideDistance)
                                            .graphicsLayer {
                                                // Split player: the capsule stays under the left pane while the player is open.
                                                val slide = if (navHidden || splitActive) {
                                                    0f
                                                } else {
                                                    BottomSheetVisuals.slideOffsetPx(
                                                        playerBottomSheetState.progress,
                                                        navSlideDistance.toPx(),
                                                    )
                                                }
                                                translationY = navStaticOffsetY.toPx() + slide
                                            },
                                    ) {
                                        if (auraWideBottom) {
                                            // Spotify's floating bottom bar (owner 2026-10-15): a capsule, centred when nothing
                                            // plays, on the left sharing the row with the mini player when something does.
                                            val capsuleBesidePlayer = !playerBottomSheetState.isDismissed
                                            AuraWideNavCapsule(
                                                items = navigationItems,
                                                isSelected = { screen ->
                                                    currentRoute == screen.route ||
                                                        currentRoute?.startsWith("${screen.route}/") == true
                                                },
                                                onItemClick = onNavItemClick,
                                                modifier = Modifier
                                                    .align(if (capsuleBesidePlayer) Alignment.TopStart else Alignment.TopCenter)
                                                    .padding(start = if (capsuleBesidePlayer) iad1tya.echo.music.ui.newui.AuraFloatingInset else 0.dp)
                                                    .width(auraWideNavWidth(windowMaxWidth, capsuleBesidePlayer))
                                                    .height(AuraNavBarHeight),
                                            )
                                        } else if (newUiShell) {
                                            // The render's `.nav`: a flush bar on the ground with a
                                            // hairline rule, NOT an M3 HorizontalFloatingToolbar pill
                                            // with per-FAB glass circles ("por qué me sigue saliendo el
                                            // reproductor flotante y sus botones flotantes en liquid
                                            // glass"). Same items, same click contract, same recognition
                                            // entry point — only the drawing changes.
                                            AuraNavigationBar(
                                                items = navigationItems,
                                                isSelected = { screen ->
                                                    currentRoute == screen.route ||
                                                        currentRoute?.startsWith("${screen.route}/") == true
                                                },
                                                onItemClick = onNavItemClick,
                                                bottomInset = bottomInset,
                                                // Owner directive 2026-09-13: NO Ajustes cell in the bottom bar
                                                // ("no me gusta el que está en la barra de abajo, elimínalo y
                                                // solo deja el de arriba"). Settings stays one tap away through
                                                // the top-right cog (account sheet → Ajustes) and the player
                                                // menu; onSettingsClick is deliberately not passed.
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .fillMaxWidth(),
                                            )
                                        } else {
                                        FloatingNavigationToolbar(
                                            items = navigationItems,
                                            pureBlack = pureBlack,
                                            // Shuffle FAB intentionally removed from the floating toolbar (user request):
                                            // only the recognition mic FAB is surfaced here (glass-styled). Shuffle params
                                            // default to null in FloatingNavigationToolbar, so the shuffle FAB never renders.
                                            onMusicRecognitionClick = onMusicRecognitionClick,
                                            musicRecognitionContentDescription = stringResource(R.string.recognition),
                                            isSelected = { screen ->
                                                currentRoute == screen.route || currentRoute?.startsWith("${screen.route}/") == true
                                            },
                                            onItemClick = onNavItemClick,
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .padding(
                                                    start = FloatingToolbarHorizontalPadding,
                                                    end = FloatingToolbarHorizontalPadding,
                                                    bottom = bottomInset + FloatingToolbarBottomPadding,
                                                )
                                                .height(NavigationBarHeight)
                                        )
                                        }
                                    }

                                    // 🔴 EL ATAJO A INICIO SE MUDÓ AL MINIRREPRODUCTOR (punto 1 del
                                    // dueño, 2026-09-17: *"ubicarlo dentro del mini reproductor al
                                    // final de los controles, y que cuando aparezca el contenido se
                                    // auto compacte de manera animada"*).
                                    //
                                    // Aquí vivía un círculo flotante abajo a la izquierda. Se va
                                    // entero: un botón dentro de la píldora no puede tapar contenido
                                    // — es la razón por la que él lo pidió ahí — y además la píldora
                                    // ya se esconde sola con el reproductor abierto, así que toda la
                                    // lógica de cuándo ocultarlo desaparece con él.
                                    //
                                    // Lo único que queda en MainActivity es DECIDIR si existe, que es
                                    // lo que sabe esta capa: ver [LocalAuraHomeShortcut], provisto
                                    // más abajo junto al resto del cromo del shell.
                                    // IMMERSIVE: an opaque `baseBg` rectangle over the gesture-nav strip.
                                    // It cut the ambient bloom dead along the bottom edge of every new
                                    // screen. With the new shell the [AuraNavigationBar] already paints its
                                    // own ground through that inset when a bar is shown, and when no bar is
                                    // shown the point is that the content reaches the bottom edge — so the
                                    // strip is simply not drawn.
                                    if (!newUiShell) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .align(Alignment.BottomCenter)
                                                .height(bottomInsetDp)

                                                .graphicsLayer {
                                                    val progress = playerBottomSheetState.progress
                                                    alpha = if (progress > 0f || (useNewMiniPlayerDesign && !shouldShowNavigationBar)) 0f else 1f
                                                }
                                                .background(baseBg)
                                        )
                                    }
                                }
                            } else {
                                if (currentRoute != "update" && currentRoute != "ambient_mode") {
                                    // Two-pane: on a genuinely wide screen the persistent right NowPlayingSidePanel
                                    // is the now-playing surface, so fade the redundant bottom mini-player out while
                                    // it's collapsed — alpha follows the sheet progress (0 = invisible when collapsed,
                                    // fades in as it expands to the full player). No dismiss, so the panel's cover tap
                                    // still opens the full player with no animation race. Phones/narrow: alpha 1.
                                    Box(
                                        modifier = if (showSideNowPlaying) {
                                            Modifier
                                                .graphicsLayer {
                                                    alpha = playerBottomSheetState.progress.coerceIn(0f, 1f)
                                                }
                                                .pointerInput(playerBottomSheetState.progress) {
                                                    if (playerBottomSheetState.progress <= 0f) {
                                                        awaitPointerEventScope { awaitPointerEvent() }
                                                    }
                                                }
                                                // While the sheet is fully collapsed (alpha == 0) the persistent
                                                // side panel is the now-playing surface, so this redundant bottom
                                                // mini-player is invisible. alpha=0 does NOT disable pointer input,
                                                // so its full-width collapsed clickable/drag strip along the bottom
                                                // would still hit-test and steal taps meant for the content list
                                                // beneath it. Keep it composed (no state loss / recompose churn),
                                                // but skip PLACEMENT while hidden so it is neither drawn nor
                                                // hit-tested; it re-appears the instant expansion begins
                                                // (progress > 0), e.g. from the side panel's expandSoft(). Size is
                                                // reported unchanged, so the Scaffold bottomBar layout is untouched.
                                                .layout { measurable, constraints ->
                                                    val placeable = measurable.measure(constraints)
                                                    layout(placeable.width, placeable.height) {
                                                        if (playerBottomSheetState.progress > 0f) {
                                                            placeable.place(0, 0)
                                                        }
                                                    }
                                                }
                                        } else Modifier
                                    ) {
                                        // Row 895: in the TV shell the mini pill starts right of the rail (Material's
                                        // 80 dp rail), so it never covers the rail's last destination. 0 = as before.
                                        androidx.compose.runtime.CompositionLocalProvider(
                                            LocalAuraMiniStartInset provides if (tvShell) 80.dp else 0.dp,
                                        ) {
                                            BottomSheetPlayerHost(
                                                state = playerBottomSheetState,
                                                navController = navController,
                                                pureBlack = pureBlack
                                            )
                                        }
                                    }
                                }

                                // Same opaque gesture-strip as above, on the rail / wide / TV path. The
                                // navigation rail itself is untouched (still [AppNavigationRail]); only
                                // this decorative rectangle is skipped, so the new player's bloom reaches
                                // the bottom edge there too.
                                if (!newUiShell) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .align(Alignment.BottomCenter)
                                            .height(bottomInsetDp)

                                            .graphicsLayer {
                                                val progress = playerBottomSheetState.progress
                                                alpha = if (progress > 0f || (useNewMiniPlayerDesign && !shouldShowNavigationBar)) 0f else 1f
                                            }
                                            .background(baseBg)
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(topAppBarScrollBehavior.nestedScrollConnection)
                    ) {
                        Row(Modifier.fillMaxSize()) {
                            val onRailItemClick: (Screens, Boolean) -> Unit = remember(navController, coroutineScope, topAppBarScrollBehavior, playerBottomSheetState, newUiShell) {
                                { screen: Screens, isSelected: Boolean ->
                                    if (playerBottomSheetState.isExpanded) {
                                        playerBottomSheetState.collapseSoft()
                                    }

                                    if (isSelected) {
                                        navController.currentBackStackEntry?.savedStateHandle?.set("scrollToTop", true)
                                        coroutineScope.launch {
                                            topAppBarScrollBehavior.state.resetHeightOffset()
                                        }
                                    } else if (newUiShell && screen.route == Screens.Home.route) {
                                        // Row 895, TV rail: the Aura bar's own contract (Inicio always reaches Inicio).
                                        navController.goHomeAlways()
                                    } else if (newUiShell) {
                                        navController.navigateToTab(screen.route)
                                    } else {
                                        // The same options as before, named once — see [navigateAsTab].
                                        navController.navigateAsTab(screen.route)
                                    }
                                }
                            }
                            // Row 895: Ajustes as a rail destination of the TV shell (Spotify TV keeps it in the rail).
                            // A tab root: back to the `settings` already on the stack (from a page such as settings/appearance)
                            // instead of pushing a second one; pushed only when it is not there.
                            val onRailSettingsClick: () -> Unit = remember(navController, playerBottomSheetState) {
                                {
                                    if (playerBottomSheetState.isExpanded) {
                                        playerBottomSheetState.collapseSoft()
                                    }
                                    if (navController.currentDestination?.route != "settings" &&
                                        !navController.popBackStack("settings", inclusive = false)
                                    ) {
                                        navController.navigate("settings") { launchSingleTop = true }
                                    }
                                }
                            }

                            val onRailSearchLongClick: () -> Unit = remember {
                                {
                                    // In-app entry (nav-rail search long-press): auto-start recognizing (floating window).
                                    iad1tya.echo.music.ui.screens.recognition.RecognitionWindowState.open(autoStart = true)
                                }
                            }

                            if (showRail && currentRoute != "update") {
                                AppNavigationRail(
                                    navigationItems = navigationItems,
                                    currentRoute = currentRoute,
                                    onItemClick = onRailItemClick,
                                    pureBlack = pureBlack,
                                    onSearchLongClick = onRailSearchLongClick,
                                    tvStyle = tvShell,
                                    onSettingsClick = if (tvShell) onRailSettingsClick else null,
                                    // Owner 2026-12-01: on the TV the player is one press away from the rail, not at the end of every list.
                                    onNowPlayingClick = if (tvShell && !playerBottomSheetState.isDismissed) {
                                        {
                                            Timber.tag("MainActivity").i("PLAYER_EXPAND tvRail route=%s", currentRoute)
                                            playerBottomSheetState.expandSoft()
                                        }
                                    } else {
                                        null
                                    },
                                )
                            }
                            // LEFT-side variant of the persistent now-playing panel (some Android-auto users
                            // prefer it on the left). Same gate as the right one; only the position differs.
                            if (showSideNowPlaying &&
                                sidePanelOnLeft &&
                                currentRoute != "update" &&
                                !playerBottomSheetState.isExpanded
                            ) {
                                NowPlayingSidePanel(
                                    onExpand = {
                                        Timber.tag("MainActivity").i("PLAYER_EXPAND sidePanelLeft route=%s", currentRoute)
                                        playerBottomSheetState.expandSoft()
                                    },
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .widthIn(min = 300.dp, max = 360.dp)
                                        .width(sidePanelWidth),
                                )
                            }
                            // Row 877: which sides of the screens' container touch the window edge (the gates of
                            // the rail and of the two side panels above and below, and the split player's pane).
                            val cutoutAtStart = !(showRail && currentRoute != "update") &&
                                !(showSideNowPlaying && sidePanelOnLeft && currentRoute != "update" && !playerBottomSheetState.isExpanded)
                            val cutoutAtEnd = splitContentEnd == 0.dp &&
                                !(showSideNowPlaying && !sidePanelOnLeft && currentRoute != "update" && !playerBottomSheetState.isExpanded)
                            // HAZE SOURCE — NEVER UNMOUNTS while children live (unification
                            // 2026-08-31, owner: "problemas de transparencia y lógica"): the
                            // anti-crash evidence closed (row 196 + haze 1.7.2 Samsung shader
                            // fix + the detail bars gone from the descendant path) — the crash
                            // never came from the chrome sampling a live source (the stable ran
                            // it for weeks; SimpMusic ships it in production). Unmounting the
                            // source while the chrome's hazeChildren stayed composed left them
                            // sampling NOTHING mid-gesture — the flat/wrong tint the owner read
                            // as broken transparency. The source stays mounted for the whole
                            // session (Performance Mode turns Liquid Glass off altogether).
                            Box(
                                Modifier
                                    .weight(1f)
                                    // Split player open: the screen you were on keeps the LEFT pane.
                                    .padding(end = splitContentEnd)
                                    // The classic settings pages have no background of their own: give them the cover's.
                                    .auraShellScreenBackground(
                                        enabled = newUiShell && (currentRoute?.startsWith("settings/") == true || currentRoute == "uptime"),
                                    )
                                    .then(
                                        // WebView login screens are left out of the haze source: the
                                        // recorded layer never shows the WebView's own drawing, so the
                                        // YouTube and Spotify logins rendered as an empty page.
                                        if (shellHazeState != null && currentRoute != "login" && currentRoute != "spotify_login") {
                                            Modifier.shellHazeSource(shellHazeState)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    // Row 877: in landscape the camera cut-out is beside the content. Every screen,
                                    // its own header included, moves off it here (consumed, so nothing below adds it
                                    // twice); the shell top bar already pads the same insets. 0 in portrait. Only a
                                    // side that meets the window edge: not beside the rail or a side panel, not at
                                    // the split player's seam. Modo Ambiente glows to every edge and keeps its own
                                    // content off the camera (safeDrawingPadding), so it is never padded here.
                                    .then(
                                        when {
                                            currentRoute == "ambient_mode" -> Modifier
                                            cutoutAtStart && cutoutAtEnd -> Modifier.windowInsetsPadding(cutoutInsets.only(WindowInsetsSides.Horizontal))
                                            cutoutAtStart -> Modifier.windowInsetsPadding(cutoutInsets.only(WindowInsetsSides.Start))
                                            cutoutAtEnd -> Modifier.windowInsetsPadding(cutoutInsets.only(WindowInsetsSides.End))
                                            else -> Modifier
                                        }
                                    )
                            ) {

                                // Ronda 5 (premium UX, dueño): transición "hero" de la portada de
                                // álbum, Inicio -> AlbumScreen (alcance acordado 2026-09-23). El
                                // SharedTransitionScope solo existe dentro de este layout — se arma UNA
                                // vez aquí, envolviendo el NavHost entero, y se pasa a
                                // navigationBuilder como un valor simple (no es @Composable) para que
                                // cada composable({ }) de destino lo publique con
                                // ProvideNavSharedTransition solo donde participa (hoy: Inicio y
                                // Álbum). No reemplaza ni reordena las transiciones de AuraNavMotion —
                                // se anima ADEMÁS de ellas, sobre el mismo AnimatedContentScope que
                                // NavHost ya le da a cada `composable { }`.
                                // Settings pages (classic) wear the cover's accents and ink; the content pane reports its
                                // real width while the split player takes the right one (rows 380-381).
                                androidx.compose.runtime.CompositionLocalProvider(
                                    iad1tya.echo.music.ui.utils.LocalContentPaneWidth provides
                                        (if (splitActive && splitOpen) windowMaxWidth - widePaneWidth else null),
                                ) {
                                iad1tya.echo.music.ui.newui.AuraCoverThemeScope(
                                    enabled = newUiShell && (currentRoute?.startsWith("settings/") == true || currentRoute == "uptime"),
                                ) {
                                androidx.compose.animation.SharedTransitionLayout {
                                val sharedTransitionScope = this
                                NavHost(
                                    navController = navController,
                                    startDestination = when (tabOpenedFromShortcut ?: defaultOpenTab) {
                                        NavigationTab.HOME -> Screens.Home
                                        NavigationTab.SEARCH -> Screens.Search
                                        NavigationTab.LIBRARY -> Screens.Library
                                        else -> Screens.Home
                                    }.route,
                                    
                                    // SimpMusic clonado (2026-09-16, orden del dueno: "animaciones que
                                    // se mira que se desplaza a alta velocidad de un lado a otro mientras
                                    // toco los botones"). Antes esto recorria `it / 8` con `tween(200)`:
                                    // un octavo de pantalla a ritmo plano, que se nota pero no se lee
                                    // como un barrido. SimpMusic recorre el ancho COMPLETO con el resorte
                                    // por defecto de Compose. El porque de cada numero esta en
                                    // AuraNavMotion; los predicados de direccion son los mismos que
                                    // estaban aqui, solo movidos alla para poder probarlos.
                                    enterTransition = {
                                        // Row 873: two-pane Ajustes — picking a page only changes the right pane, so no screen transition.
                                        if (iad1tya.echo.music.ui.newui.auraSettingsInstantSwap(navController, initialState, targetState)) {
                                            androidx.compose.animation.EnterTransition.None
                                        } else AuraNavMotion.enter(
                                            AuraNavMotion.forward(
                                                fromIndex = navigationItems.indexOfFirst {
                                                    it.route == initialState.destination.route
                                                },
                                                toIndex = navigationItems.indexOfFirst {
                                                    it.route == targetState.destination.route
                                                },
                                            )
                                        )
                                    },

                                    exitTransition = {
                                        // Row 873: two-pane Ajustes — picking a page only changes the right pane, so no screen transition.
                                        if (iad1tya.echo.music.ui.newui.auraSettingsInstantSwap(navController, initialState, targetState)) {
                                            androidx.compose.animation.ExitTransition.None
                                        } else AuraNavMotion.exit(
                                            AuraNavMotion.forward(
                                                fromIndex = navigationItems.indexOfFirst {
                                                    it.route == initialState.destination.route
                                                },
                                                toIndex = navigationItems.indexOfFirst {
                                                    it.route == targetState.destination.route
                                                },
                                            )
                                        )
                                    },

                                    popEnterTransition = {
                                        // Row 873: two-pane Ajustes — picking a page only changes the right pane, so no screen transition.
                                        if (iad1tya.echo.music.ui.newui.auraSettingsInstantSwap(navController, initialState, targetState)) {
                                            androidx.compose.animation.EnterTransition.None
                                        } else AuraNavMotion.enter(
                                            AuraNavMotion.popForward(
                                                fromIndex = navigationItems.indexOfFirst {
                                                    it.route == initialState.destination.route
                                                },
                                                toIndex = navigationItems.indexOfFirst {
                                                    it.route == targetState.destination.route
                                                },
                                            )
                                        )
                                    },

                                    popExitTransition = {
                                        // Row 873: two-pane Ajustes — picking a page only changes the right pane, so no screen transition.
                                        if (iad1tya.echo.music.ui.newui.auraSettingsInstantSwap(navController, initialState, targetState)) {
                                            androidx.compose.animation.ExitTransition.None
                                        } else AuraNavMotion.exit(
                                            AuraNavMotion.popForward(
                                                fromIndex = navigationItems.indexOfFirst {
                                                    it.route == initialState.destination.route
                                                },
                                                toIndex = navigationItems.indexOfFirst {
                                                    it.route == targetState.destination.route
                                                },
                                            )
                                        )
                                    },
                                    // Record the app content into the glass backdrop ONLY while Liquid
                                    // Glass is enabled + eligible AND at least one per-component surface
                                    // is on — with all three toggles off nothing samples the backdrop, so
                                    // don't pay for a full-screen layer re-record. The default-OFF path
                                    // adds no layer work.
                                    //
                                    // `!newUiShell` (0.6.148): with the new shell neither sampler is
                                    // composed — the nav bar is AuraNavigationBar, not
                                    // FloatingNavigationToolbar, and AuraMiniPlayer replaces the classic
                                    // mini in every orientation — yet `anyComponentEnabled` only reads the
                                    // two per-surface PREFERENCES, which both default to true. So every
                                    // HIGH-tier device that the 0.6.127 order switched glass ON for was
                                    // re-recording the whole NavHost into an offscreen layer, on every
                                    // frame that invalidated, feeding a sampler that does not exist. Pure
                                    // heat. With the flag OFF the term disappears and the condition is the
                                    // one that shipped.
                                    modifier = Modifier
                                        .then(
                                            // `|| interactive` (2026-09-16): the SimpMusic glass samples this
                                            // same layer, and the new shell draws it too — without recording
                                            // here it would have no source and fall back to its opaque ground.
                                            // Still narrower than a blanket record: the layer is only paid for
                                            // when the user turns that option ON, so the documented heat bug
                                            // above stays fixed for everyone who leaves it off.
                                            if ((!newUiShell || glassEffectConfig.interactive) &&
                                                glassEffectConfig.globalEnabled &&
                                                glassEffectConfig.anyComponentEnabled
                                            ) {
                                                Modifier.layerBackdrop(appBackdrop)
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .nestedScroll(topAppBarScrollBehavior.nestedScrollConnection)
                                ) {
                                    navigationBuilder(
                                        navController = navController,
                                        scrollBehavior = topAppBarScrollBehavior,
                                        activity = this@MainActivity,
                                        snackbarHostState = snackbarHostState,
                                        sharedTransitionScope = sharedTransitionScope,
                                    )
                                }
                                }
                                }
                                }
                            }
                            // Spotify-desktop-style persistent now-playing panel on genuinely-wide screens: while
                            // the user browses on the left, the current song's cover + transport stay on the RIGHT
                            // (tap the cover to open the full split player). Only when there's real width (>=800dp
                            // content, landscape rail shown, not searching, player not already expanded) so phones/
                            // portrait/narrow are never squeezed. Renders nothing when no song is active.
                            if (showSideNowPlaying &&
                                !sidePanelOnLeft &&
                                currentRoute != "update" &&
                                !playerBottomSheetState.isExpanded
                            ) {
                                NowPlayingSidePanel(
                                    onExpand = {
                                        Timber.tag("MainActivity").i("PLAYER_EXPAND sidePanelRight route=%s", currentRoute)
                                        playerBottomSheetState.expandSoft()
                                    },
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .widthIn(min = 300.dp, max = 360.dp)
                                        .width(sidePanelWidth),
                                )
                            }
                        }
                    }

                    // Z-ORDER (owner report 2026-09-04: "no puedo reproducir nada desde la búsqueda
                    // del reproductor, no me sale el submenú"): both hosts are in-window overlays in
                    // this same Box, and Compose draws later siblings on top. The page used to be
                    // composed AFTER the menu, so a menu opened from INSIDE the quick-search page
                    // (song tap → openSongActions → menuState.show) was composed but buried under
                    // the page's identical bottom panel and full-size tap barrier — invisible, and
                    // every tap landed on the page (dismissing the search) instead of the menu.
                    // Online songs only play from that menu, so nothing played. The menu now
                    // composes LAST = on top: a menu opened while the page is visible covers it,
                    // exactly like the ModalBottomSheet era when both were separate windows.
                    BottomSheetPage(
                        state = LocalBottomSheetPageState.current,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )

                    BottomSheetMenu(
                        state = LocalMenuState.current,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )

                    // Row 852: «Menos de esto · Deshacer» with the player open or another notice with an action up.
                    SnackbarHost(
                        hostState = softDislikeOverlayHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
                    )

                    // Floating windows (dialogs) LAST: above the page, the menu and the player sheet,
                    // and a sibling of the haze source so their glass samples like the mini pill's.
                    iad1tya.echo.music.ui.newui.AuraOverlayOutlet(auraOverlayHost)

                    // PICTURE-IN-PICTURE: cover everything with JUST the video so the floating window is a
                    // clean fullscreen video (no title bar / Home / playlist behind it). The NavHost stays
                    // composed underneath (no teardown → no freeze, unlike the old early-return). The sheet's
                    // own video surface is suppressed while inPip (Player.kt), so only this one attaches.
                    if (inPipMode) {
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(androidx.compose.ui.graphics.Color.Black),
                        ) {
                            playerConnection?.let {
                                iad1tya.echo.music.ui.player.PlayerVideoSurface(
                                    playerConnection = it,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }



                    // The "shared song" dialog used to live here. `sharedSong` was only ever assigned
                    // null, so the dialog could never appear. Sharing a YouTube/YTM link into Aura is
                    // handled live by handleDeepLinkIntent() below, which plays/navigates directly.

                    val ringtoneUiState by ringtoneViewModel.uiState.collectAsState()
                    RingtoneTrimmerDialog(
                        isVisible = ringtoneUiState.showTrimmer,
                        songId = ringtoneUiState.targetSongId,
                        songTitle = ringtoneUiState.targetSongTitle,
                        duration = ringtoneUiState.targetSongDuration,
                        onDismiss = { ringtoneViewModel.hideTrimmer() },
                        onResolveStreamUrl = { ringtoneViewModel.getStreamUrl(this@MainActivity, it) },
                        onConfirm = { start, end -> ringtoneViewModel.setAsRingtone(this@MainActivity, start, end) }
                    )

                    if (ringtoneUiState.showProgress) {
                        RingtoneProgressDialog(
                            isVisible = ringtoneUiState.showProgress,
                            progress = ringtoneUiState.progress,
                            statusMessage = ringtoneUiState.statusMessage,
                            isComplete = ringtoneUiState.isComplete,
                            isSuccess = ringtoneUiState.isSuccess,
                            appliedDirectly = ringtoneUiState.appliedDirectly,
                            onDismiss = { ringtoneViewModel.dismissProgress() },
                            onOpenSettings = { ringtoneViewModel.openRingtoneSettings(this@MainActivity) },
                            onRequestWriteSettings = { ringtoneViewModel.requestSettingsPermission(this@MainActivity) }
                        )
                    }

                    // The music recognizer (Shazam-style) as a floating window, over whatever is showing. Its own host
                    // reads the open/close switch, so this composition does not recompose when it opens.
                    iad1tya.echo.music.ui.screens.recognition.RecognitionWindowHost(navController)

                    // «Compartir» of a song: link / MP3 / video (row 520). A floating window like the recognizer's.
                    iad1tya.echo.music.ui.newui.ShareChoiceHost()

                    // Registry row 915: «Corregir el sonido para <modelo>», once per Bluetooth headphone in the catalogue.
                    iad1tya.echo.music.ui.screens.equalizer.autoeq.AutoEqDeviceOfferHost()

                    if (showSettingDialoge) {
                        SettingDialoge(
                            onDismissRequest = { showSettingDialoge = false },
                            onNavigate = { route ->
                                showSettingDialoge = false
                                // The FOURTH raw door, and the last one. This dialog can hand back a
                                // TOP-LEVEL route ("settings" is one under the new shell, and so is every
                                // Screens.MainScreens entry). Pushing one of those on top of whatever tab
                                // is showing stacks two top-level destinations, and the next tab tap saves
                                // them as ONE deque keyed by the deepest — after which that tab reopens
                                // the wrong screen for the rest of the session. Detail routes (album/,
                                // artist/, settings/xxx ...) must NOT go through navigateAsTab: it pops to
                                // the start destination, which would throw away the caller's back stack.
                                val topLevel = route == "settings" ||
                                    Screens.MainScreens.any { it.route == route }
                                if (topLevel) navController.navigateAsTab(route)
                                else navController.navigate(route)
                            },
                            homeViewModel = homeViewModel
                        )
                    }

                    if (showWelcomeDialog) {
                        WelcomeDialog(
                            onDismissRequest = {
                                showWelcomeDialog = false
                                setLastOpenedVersionCode(BuildConfig.VERSION_CODE)
                                // OWNER REPORT (2026-09-05: "cuando ya llego al final ME PIDE
                                // HACER TODOS LOS PASOS POR SEGUNDA VEZ"): with the
                                // "tutorial de último" flow, the onboarding has ALWAYS already
                                // run by the time the tour closes (the tour fires on arrival
                                // at home). If the user skipped or didn't finish the artist
                                // step, that was his choice — re-navigating him into the whole
                                // onboarding again was the second-pass bug. The navigation
                                // from tour-close is retired entirely.
                            }
                        )
                    }

                    if (showOpenLinksPrompt) {
                        iad1tya.echo.music.ui.screens.OpenLinksDefaultPrompt(onDone = {
                            showOpenLinksPrompt = false
                            setOpenLinksPromptShown(true)
                        })
                    }

                    // Registry row 804 (owner decision H9): «¿Unirte a la sala X?» before an invite link joins anything.
                    pendingListenInvite?.let { code ->
                        iad1tya.echo.music.ui.component.AuraAlertDialog(
                            onDismissRequest = { pendingListenInvite = null },
                            title = { Text(stringResource(R.string.listen_invite_confirm_title, code)) },
                            confirmButton = {
                                androidx.compose.material3.TextButton(onClick = {
                                    ActionLog.tap(ActionId.MAIN_INVITE_JOIN)
                                    pendingListenInvite = null
                                    val username = this@MainActivity.dataStore.get(ListenTogetherUsernameKey, "").ifBlank { "Guest" }
                                    listenTogetherManager.joinRoom(code, username)
                                }) { Text(stringResource(R.string.listen_invite_join)) }
                            },
                            dismissButton = {
                                androidx.compose.material3.TextButton(onClick = { ActionLog.tap(ActionId.MAIN_INVITE_CANCEL); pendingListenInvite = null }) {
                                    Text(stringResource(R.string.cancel))
                                }
                            },
                        )
                    }

                    // Registry row 836: «¿Emparejar este aparato con otra sala de sincronización?» before a pairing link changes the room.
                    pendingPairCode?.let { code ->
                        iad1tya.echo.music.ui.component.AuraAlertDialog(
                            onDismissRequest = { pendingPairCode = null },
                            title = { Text(stringResource(R.string.qr_pair_confirm_title)) },
                            confirmButton = {
                                androidx.compose.material3.TextButton(onClick = {
                                    ActionLog.tap(ActionId.MAIN_PAIR_JOIN)
                                    pendingPairCode = null
                                    lifecycleScope.launch {
                                        this@MainActivity.dataStore.edit { it[iad1tya.echo.music.devicesync.DeviceSyncCodeKey] = code }
                                        android.widget.Toast.makeText(this@MainActivity, R.string.qr_pair_done, android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }) { Text(stringResource(R.string.qr_pair_confirm_join)) }
                            },
                            dismissButton = {
                                androidx.compose.material3.TextButton(onClick = { ActionLog.tap(ActionId.MAIN_PAIR_CANCEL); pendingPairCode = null }) {
                                    Text(stringResource(R.string.cancel))
                                }
                            },
                        )
                    }
                    } // SHELL GLASS (A1): close of the CompositionLocalProvider(LocalShellHazeState)
                }
            }
        }
    }

    /**
     * Opens a music link from another platform: the song plays, an album opens its YouTube Music page
     * (or plays as a queue when YouTube Music has no matching album), a playlist plays as a queue.
     */
    private fun openExternalMusicLink(
        link: android.net.Uri,
        navController: NavHostController,
        playVideo: (String, String?) -> Unit,
    ) {
        android.widget.Toast.makeText(this, R.string.external_link_searching, android.widget.Toast.LENGTH_SHORT).show()
        lifecycle.coroutineScope.launch(Dispatchers.IO) {
            val resolved = iad1tya.echo.music.utils.ExternalMusicLinks.resolve(this@MainActivity, link)
            val repository = iad1tya.echo.music.spotifyimport.SpotifyImportRepository.get(this@MainActivity)
            // Ronda 9 (dueño, "no encontrado" repetido sin causa clara): dónde exactamente terminó
            // cada intento — nunca el título/artista real, solo dónde se rindió.
            suspend fun notFound(query: String?) = withContext(Dispatchers.Main) {
                Timber.tag("MainActivity").i("EXTERNAL_LINK final=not_found")
                android.widget.Toast.makeText(this@MainActivity, R.string.external_link_not_found, android.widget.Toast.LENGTH_LONG).show()
                if (!query.isNullOrBlank()) runCatching { navController.navigate("search/${URLEncoder.encode(query, "UTF-8")}") }
            }
            // Registry row 846: an album is the shared one only by the Spotify import's rule (row 830): equal normalized title AND
            // one of the same artists. A title that merely contained the wanted one opened other artists' albums.
            suspend fun findAlbum(query: String, title: String, artists: List<String>): com.music.innertube.models.AlbumItem? =
                YouTube.search(query, YouTube.SearchFilter.FILTER_ALBUM).getOrNull()?.items
                    ?.filterIsInstance<com.music.innertube.models.AlbumItem>()
                    ?.firstOrNull { album ->
                        iad1tya.echo.music.spotifyimport.SpotifyExactImportPolicy.isSameAlbum(
                            spotifyTitle = title,
                            spotifyArtists = artists,
                            youTubeTitle = album.title,
                            youTubeArtists = album.artists.orEmpty().map { it.name },
                        )
                    }
            suspend fun playTracks(title: String, tracks: List<iad1tya.echo.music.spotify.models.SpotifyTrack>) {
                val matched = repository.matchExternalTracks(tracks).filterNotNull()
                if (matched.isEmpty()) {
                    notFound(title)
                } else {
                    withContext(Dispatchers.Main) {
                        playerConnection?.playQueue(ListQueue(title = title, items = matched.map { it.toMediaItem() }))
                    }
                }
            }
            when (resolved) {
                null -> notFound(null)
                is iad1tya.echo.music.utils.ExternalMusicLinks.Resolved.Tracks -> when (resolved.kind) {
                    iad1tya.echo.music.utils.ExternalMusicLinks.Kind.TRACK -> {
                        val song = repository.matchExternalTracks(resolved.tracks, limit = 1).firstOrNull()
                        if (song != null) {
                            withContext(Dispatchers.Main) { playVideo(song.id, null) }
                        } else {
                            notFound("${resolved.title} ${resolved.artist}".trim())
                        }
                    }
                    iad1tya.echo.music.utils.ExternalMusicLinks.Kind.ALBUM -> {
                        val album = findAlbum(
                            "${resolved.artist} ${resolved.title}".trim(),
                            resolved.title,
                            listOf(resolved.artist) + resolved.tracks.flatMap { track -> track.artists.map { it.name } },
                        )
                        if (album != null) {
                            withContext(Dispatchers.Main) { navController.navigate("album/${album.browseId}") }
                        } else {
                            playTracks(resolved.title, resolved.tracks)
                        }
                    }
                    iad1tya.echo.music.utils.ExternalMusicLinks.Kind.PLAYLIST -> playTracks(resolved.title, resolved.tracks)
                }
                is iad1tya.echo.music.utils.ExternalMusicLinks.Resolved.Query -> when (resolved.kind) {
                    iad1tya.echo.music.utils.ExternalMusicLinks.Kind.TRACK -> {
                        val song = YouTube.search(resolved.text, YouTube.SearchFilter.FILTER_SONG).getOrNull()
                            ?.items?.filterIsInstance<SongItem>()?.firstOrNull()
                        if (song != null) withContext(Dispatchers.Main) { playVideo(song.id, null) } else notFound(resolved.text)
                    }
                    // Only the page title is known (no separate artist), so no album can be confirmed: search for it instead.
                    iad1tya.echo.music.utils.ExternalMusicLinks.Kind.ALBUM -> notFound(resolved.text)
                    iad1tya.echo.music.utils.ExternalMusicLinks.Kind.PLAYLIST -> withContext(Dispatchers.Main) {
                        runCatching { navController.navigate("search/${URLEncoder.encode(resolved.text, "UTF-8")}") }
                    }
                }
            }
        }
    }

    private fun handleDeepLinkIntent(intent: Intent, navController: NavHostController) {
        // Launcher shortcuts ("Buscar" / "Biblioteca"). A COLD start picks the start destination from the
        // same action while composing; a WARM start (the app is singleTask, so it arrives through
        // onNewIntent) never re-runs that remember(), which is why the shortcuts did nothing once the app
        // was already open. navigateToReentryTarget keeps the cold-start case a no-op AND stops the warm
        // one from wiping the user's chain: it used to popUpTo(startDestination), so tapping a shortcut
        // while three screens deep reset you through Home.
        // Update notification tap (or an in-app redirect): land on Ajustes ▸ Actualizaciones so the
        // user does not have to hunt for the download screen.
        if (intent.getBooleanExtra(EXTRA_OPEN_UPDATE, false)) {
            intent.removeExtra(EXTRA_OPEN_UPDATE)
            intent.removeExtra(EXTRA_UPDATE_TAG)
            runCatching {
                navController.navigate("settings/update") {
                    launchSingleTop = true
                }
            }
            return
        }

        // A notification tap: go to the screen the notification is ABOUT. The route is checked
        // against the allow-list rather than trusted, and navigateToReentryTarget is what keeps a
        // tap from stacking a second copy of a screen the user already has open.
        if (intent.action == ACTION_OPEN_ROUTE) {
            val route = intent.getStringExtra(EXTRA_OPEN_ROUTE)
            intent.action = null
            intent.removeExtra(EXTRA_OPEN_ROUTE)
            if (route == null || route !in iad1tya.echo.music.utils.NotificationTapIntents.ALLOWED_ROUTES) {
                Timber.tag("MainActivity").w("Ignoring notification route outside the allow-list")
                return
            }
            runCatching { navController.navigateToReentryTarget(route) }
            return
        }

        if (intent.action == ACTION_SEARCH || intent.action == ACTION_LIBRARY) {
            val route = if (intent.action == ACTION_SEARCH) Screens.Search.route else Screens.Library.route
            intent.action = null
            runCatching { navController.navigateToReentryTarget(route) }
            return
        }

        // Registry 810 (owner H4): «Descargado» opens the downloaded list; «Seguir escuchando» / «Aleatorio de Me gusta»
        // play once the player connection exists (on a cold start the service binds after this runs).
        val shortcutAction = intent.action
        if (shortcutAction != null && shortcutAction in iad1tya.echo.music.utils.LauncherShortcuts.ACTIONS) {
            intent.action = null
            if (shortcutAction == iad1tya.echo.music.utils.LauncherShortcuts.ACTION_DOWNLOADED) {
                runCatching { navController.navigateToReentryTarget("auto_playlist/downloaded") }
                return
            }
            // Reopened from Recents after the process died: Android hands back the shortcut that started the task. Only a
            // real tap may replace the queue or start the music.
            if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return
            // Dispatchers.Main, not .immediate: a resume must land AFTER the restore's own playWhenReady = false.
            lifecycleScope.launch(Dispatchers.Main) {
                val connection = androidx.compose.runtime.snapshotFlow { playerConnection }
                    .first { it != null } ?: return@launch
                iad1tya.echo.music.utils.LauncherShortcuts.play(shortcutAction, connection, database, this@MainActivity)
            }
            return
        }

        // Playlist widget: a card tap opens the app on that playlist/collection. Without this branch the
        // activity launched and the intent fell through, so the app just opened wherever it had been.
        // navigateToReentryTarget also stops N taps on the same card from stacking N copies of the
        // playlist (a bare launchSingleTop only de-dupes when the target is already on TOP).
        if (intent.action == ACTION_OPEN_WIDGET_TARGET) {
            val targetType = intent.getStringExtra(EXTRA_WIDGET_TARGET_TYPE)
            val targetId = intent.getStringExtra(EXTRA_WIDGET_TARGET_ID)?.takeIf { it.isNotBlank() }
            intent.action = null
            intent.removeExtra(EXTRA_WIDGET_TARGET_TYPE)
            intent.removeExtra(EXTRA_WIDGET_TARGET_ID)
            val route = when (targetType) {
                PlaylistWidgetReceiver.TARGET_TYPE_LIKED -> "auto_playlist/liked"
                PlaylistWidgetReceiver.TARGET_TYPE_DOWNLOADED -> "auto_playlist/downloaded"
                PlaylistWidgetReceiver.TARGET_TYPE_TOP -> targetId?.let { "top_playlist/$it" }
                PlaylistWidgetReceiver.TARGET_TYPE_LOCAL -> targetId?.let { "local_playlist/$it" }
                PlaylistWidgetReceiver.TARGET_TYPE_ONLINE -> targetId?.let { "online_playlist/$it" }
                else -> null
            } ?: return
            runCatching { navController.navigateToReentryTarget(route) }
            return
        }

        // Recognition entry (tile permission fallback, result-notification tap, or a RECOGNITION deep
        // link): open the Recognition screen; with EXTRA_AUTO_START_RECOGNITION it starts listening
        // immediately instead of requiring a second tap.
        if (intent.action == ACTION_RECOGNITION) {
            intent.action = null
            val autoStart = intent.getBooleanExtra(EXTRA_AUTO_START_RECOGNITION, false)
            intent.removeExtra(EXTRA_AUTO_START_RECOGNITION)
            // "Listen on Aura" tap on the result notification: the headless flow identified a song and
            // put it in the intent — open it in search (mirrors the in-app SuccessState's play action)
            // instead of a bare Recognition screen that may have already forgotten the result.
            val recognizedTitle = intent.getStringExtra(RecognitionForegroundService.EXTRA_RECOGNITION_TITLE)
            val recognizedArtist = intent.getStringExtra(RecognitionForegroundService.EXTRA_RECOGNITION_ARTIST)
            intent.removeExtra(RecognitionForegroundService.EXTRA_RECOGNITION_TRACK_ID)
            intent.removeExtra(RecognitionForegroundService.EXTRA_RECOGNITION_TITLE)
            intent.removeExtra(RecognitionForegroundService.EXTRA_RECOGNITION_ARTIST)
            if (!recognizedTitle.isNullOrBlank()) {
                val searchQuery = listOfNotNull(
                    recognizedTitle,
                    recognizedArtist?.takeIf { it.isNotBlank() },
                ).joinToString(" ")
                runCatching {
                    navController.navigate("search/${URLEncoder.encode(searchQuery, "UTF-8")}") {
                        launchSingleTop = true
                    }
                }
                return
            }
            // The recognizer is a floating window composed by RecognitionWindowHost: opening it is a state change,
            // not a navigation (the old "recognition" route remains only as a redirect to this same call).
            iad1tya.echo.music.ui.screens.recognition.RecognitionWindowState.open(autoStart)
            return
        }
        val uri = (intent.data ?: run {
            val sharedText = intent.extras?.getString(Intent.EXTRA_TEXT) ?: return
            // Extract first http(s) URL from shared text (message may contain extra text around the URL)
            val urlRegex = Regex("""https?://\S+""")
            val extracted = urlRegex.find(sharedText)?.value ?: return
            extracted.toUri()
        }).let { opened ->
            // song.link/<music.youtube.com/…>: what Aura shares for artists, playlists and albums.
            // Unwrap to the inner YouTube Music URL so the routing below opens the item natively.
            iad1tya.echo.music.utils.ExternalMusicLinks.songLinkWrappedYouTubeUrl(opened.toString())?.toUri() ?: opened
        }
        intent.data = null
        intent.removeExtra(Intent.EXTRA_TEXT)

        // Tidal OAuth redirect (echomusic://tidal-callback?code=...&state=..., or ?error=... when the
        // user cancels): this is an auth handshake, not content to open. MUST be handled before the
        // Listen Together branch below — that one keys off getQueryParameter("code") too, and an OAuth
        // authorization code must never be mistaken for a room code.
        if (uri.scheme == "echomusic" && uri.host.equals("tidal-callback", ignoreCase = true)) {
            TidalAuthCallbackBus.emit(
                code = uri.getQueryParameter("code"),
                state = uri.getQueryParameter("state"),
                error = uri.getQueryParameter("error"),
            )
            return
        }

        // Row 615: the QR of a pairing code (echomusic://pair?code=…) read by any camera app; the engine, which watches DeviceSyncCodeKey,
        // pairs this device once the code is saved. Only a FULL code counts; anything else is told, never half-applied. Row 836: an opened
        // link never saves the code on its own (it replaces the room, the licence one included); the dialog in setContent asks first.
        if (uri.scheme == "echomusic" && uri.host.equals("pair", ignoreCase = true)) {
            val normalized = iad1tya.echo.music.devicesync.SyncCode.fromPairLink(uri.toString())
            if (normalized == null) {
                android.widget.Toast.makeText(this, R.string.qr_pair_invalid, android.widget.Toast.LENGTH_SHORT).show()
            } else {
                pendingPairCode = normalized
            }
            return
        }

        // Row 907: the TV's sign-in QR (echomusic://tvlogin?c=…) read by any camera app. It only opens «Iniciar sesión en la TV»
        // with the code filled in; that screen names the TV and sends nothing until the user taps «Enviar sesión».
        if (uri.scheme == "echomusic" && uri.host.equals("tvlogin", ignoreCase = true)) {
            val normalized = iad1tya.echo.music.tvlink.TvLinkCode.fromLink(uri.toString())
            if (normalized == null) {
                android.widget.Toast.makeText(this, R.string.tvlink_invalid_link, android.widget.Toast.LENGTH_SHORT).show()
            } else {
                runCatching { navController.navigate("settings/accounts/tv_link_send?code=$normalized") { launchSingleTop = true } }
            }
            return
        }

        val coroutineScope = lifecycle.coroutineScope

        // Local audio files (content:// or file://) opened from file manager, downloads, or external apps
        if (uri.scheme == "content" || uri.scheme == "file") {
            coroutineScope.launch(Dispatchers.IO) {
                val metadata = resolveLocalMediaMetadata(this@MainActivity, uri)
                withContext(Dispatchers.Main) {
                    playerConnection?.playQueue(
                        ListQueue(
                            title = metadata.title,
                            items = listOf(metadata.toMediaItem()),
                            startIndex = 0,
                        )
                    )
                }
            }
            return
        }

        // ── Shared helpers so every YouTube/YTM link shape below reuses the SAME play/navigate paths.

        // Enqueue + play a single video (optionally inside a playlist/mix context). This is how the app
        // "opens a song": it does NOT push a screen — it hands the videoId to the player via YouTubeQueue.
        fun playVideo(videoId: String, playlistId: String?) {
            coroutineScope.launch(Dispatchers.IO) {
                YouTube.queue(listOf(videoId), playlistId).onSuccess { queue ->
                    withContext(Dispatchers.Main) {
                        playerConnection?.playQueue(
                            YouTubeQueue(
                                WatchEndpoint(videoId = queue.firstOrNull()?.id, playlistId = playlistId),
                                queue.firstOrNull()?.toMediaMetadata()
                            )
                        )
                    }
                }.onFailure { reportException(it) }
            }
        }

        // Enqueue + play a whole playlist/mix (no specific starting video).
        fun playPlaylist(playlistId: String) {
            coroutineScope.launch(Dispatchers.IO) {
                YouTube.queue(null, playlistId).onSuccess { queue ->
                    val firstItem = queue.firstOrNull()
                    withContext(Dispatchers.Main) {
                        playerConnection?.playQueue(
                            YouTubeQueue(
                                WatchEndpoint(videoId = firstItem?.id, playlistId = playlistId),
                                firstItem?.toMediaMetadata()
                            )
                        )
                    }
                }.onFailure { reportException(it) }
            }
        }

        // A YTM browseId (from music.youtube.com/browse/<id> or /channel/<id>) is polymorphic: its PREFIX
        // decides the screen. The old code always opened "album/<id>", so channels, playlists and podcasts
        // shared as /browse/ links wrongly landed on the album screen (blank) or dropped. Route by prefix:
        //   MPREb… = album · UC…/MPLA… = artist (channel) · VL… = playlist (innertube re-adds the VL prefix,
        //   so strip it here) · anything else (MPSP podcasts, moods, FEmusic…) = the generic browse grid.
        fun navigateBrowseId(browseId: String) {
            // Guard degenerate ids: a bare "VL" (empty playlist id) or an empty browseId would navigate
            // to a route with an empty required arg and throw IllegalArgumentException. Real YT/YTM share
            // links never produce these, but a malformed link must no-op (open the app), not crash.
            if (browseId.isBlank()) return
            when {
                browseId.startsWith("MPREb") -> navController.navigate("album/$browseId")
                browseId.startsWith("UC") || browseId.startsWith("MPLA") -> navController.navigate("artist/$browseId")
                browseId.startsWith("VL") ->
                    browseId.removePrefix("VL").takeIf { it.isNotBlank() }
                        ?.let { navController.navigate("online_playlist/$it?autoSave=true") }
                else -> navController.navigate("browse/$browseId")
            }
        }

        val listenCode = uri.getQueryParameter("code")
            ?: uri.getQueryParameter("room")
            ?: uri.pathSegments.getOrNull(1)
        val isListenLink = uri.pathSegments.firstOrNull() == "listen" || uri.host?.equals("listen", ignoreCase = true) == true
        if (!listenCode.isNullOrBlank() && isListenLink) {
            // Owner decision H9: an opened link never joins on its own; the dialog in setContent asks first.
            pendingListenInvite = listenCode
            return
        }

        // Legacy "open in YouTube" scheme: vnd.youtube:<id>, vnd.youtube://<id>, vnd.youtube.launch:<id>,
        // or vnd.youtube://…/watch?v=<id>. The video id is the scheme-specific part (or a v= param).
        if (uri.scheme?.startsWith("vnd.youtube") == true) {
            val ssp = uri.schemeSpecificPart.orEmpty()
            val videoId = when {
                ssp.contains("v=") -> ssp.substringAfter("v=").substringBefore("&")
                ssp.startsWith("//") -> ssp.removePrefix("//").substringAfterLast('/').substringBefore('?').substringBefore('&')
                else -> ssp.substringBefore('?').substringBefore('&')
            }.trim()
            if (videoId.isNotBlank()) playVideo(videoId, uri.getQueryParameter("list"))
            return
        }

        // HALLAZGO-014 (FASE 22): deep links are external input (MainActivity is exported). A query
        // parameter arrives URL-decoded and may carry '/', '?' or '#', which break NavController's
        // route parsing with an IllegalArgumentException; a malformed link must no-op, not crash.
        // Real YT/YTM ids are always [A-Za-z0-9_-]+.
        fun isRouteSafeId(id: String): Boolean = id.isNotEmpty() && id.all {
            it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_'
        }

        // song.link/y/<videoId> is the link Aura itself shares: it IS a YouTube id, play it straight away.
        iad1tya.echo.music.utils.ExternalMusicLinks.songLinkVideoId(uri)?.let { videoId ->
            playVideo(videoId, null)
            return
        }
        // Links from other music platforms (Spotify, Apple Music, Deezer, Tidal, SoundCloud, Amazon Music…):
        // read the song / album / playlist from the platform and find it on YouTube Music.
        if (iad1tya.echo.music.utils.ExternalMusicLinks.isExternalMusicLink(uri)) {
            openExternalMusicLink(uri, navController, ::playVideo)
            return
        }

        when (val path = uri.pathSegments.firstOrNull()) {
            // /playlist?list=… — OLAK5uy_ ids are album playlists, so resolve them to the album screen;
            // everything else opens the online playlist screen.
            "playlist" -> uri.getQueryParameter("list")?.takeIf(::isRouteSafeId)?.let { playlistId ->
                if (playlistId.startsWith("OLAK5uy_")) {
                    coroutineScope.launch(Dispatchers.IO) {
                        YouTube.albumSongs(playlistId).onSuccess { songs ->
                            songs.firstOrNull()?.album?.id?.let { browseId ->
                                withContext(Dispatchers.Main) {
                                    navController.navigate("album/$browseId")
                                }
                            }
                        }.onFailure { reportException(it) }
                    }
                } else {
                    navController.navigate("online_playlist/$playlistId?autoSave=true")
                }
            }

            // /browse/<id> — resolve album vs artist vs playlist vs podcast by prefix (see helper).
            "browse" -> uri.lastPathSegment?.takeIf(::isRouteSafeId)?.let { navigateBrowseId(it) }

            // /channel/UC… is a real artist browseId → artist screen.
            "channel" -> uri.lastPathSegment?.takeIf(::isRouteSafeId)?.let { artistId ->
                navController.navigate("artist/$artistId")
            }

            // /c/NAME and /user/NAME are *custom* URLs, NOT browseIds — the artist screen can't load them,
            // so fall back to a search on the name instead of dropping the link.
            "c", "user" -> uri.lastPathSegment?.let { name ->
                navController.navigate("search/${URLEncoder.encode(name, "UTF-8")}")
            }

            "search" -> {
                uri.getQueryParameter("q")?.let {
                    navController.navigate("search/${URLEncoder.encode(it, "UTF-8")}")
                }
            }

            // All the direct-video shapes: /watch?v=ID, /embed/ID, /v/ID, /shorts/ID (youtu.be/ID is
            // handled in the else branch, since its id is the FIRST path segment).
            "watch", "embed", "v", "shorts" -> {
                val videoId = if (path == "watch") uri.getQueryParameter("v") else uri.lastPathSegment
                val playlistId = uri.getQueryParameter("list")
                when {
                    !videoId.isNullOrBlank() -> playVideo(videoId, playlistId)   // song (in playlist context if present)
                    !playlistId.isNullOrBlank() -> playPlaylist(playlistId)      // e.g. /watch?list=… with no v
                    else -> { /* nothing usable — leave the app open */ }
                }
            }

            else -> {
                val playlistId = uri.getQueryParameter("list")
                when {
                    // /@handle — a channel handle can't be resolved to a browseId offline; search for it.
                    path != null && path.startsWith("@") ->
                        navController.navigate("search/${URLEncoder.encode(path.removePrefix("@"), "UTF-8")}")

                    // youtu.be/<id> (id is the first path segment); carries an optional &list= context.
                    uri.host == "youtu.be" && !path.isNullOrBlank() -> playVideo(path, playlistId)

                    // Any other URL that still carries a ?list= (e.g. a bare list share) → play it.
                    !playlistId.isNullOrBlank() -> playPlaylist(playlistId)

                    // Unrecognized YouTube URL: don't crash — the app is already open, just stay put.
                    else -> { }
                }
            }
        }
    }

    private fun resolveLocalMediaMetadata(context: Context, uri: android.net.Uri): MediaMetadata {
        val retriever = MediaMetadataRetriever()
        var pfd: ParcelFileDescriptor? = null
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var duration = 0
        try {
            when (uri.scheme) {
                "file" -> uri.path?.let { retriever.setDataSource(it) }
                "content" -> {
                    var success = false
                    try {
                        retriever.setDataSource(context, uri)
                        success = true
                    } catch (_: Exception) { }
                    if (!success) {
                        pfd = context.contentResolver.openFileDescriptor(uri, "r")
                        pfd?.let { retriever.setDataSource(it.fileDescriptor) }
                    }
                }
            }
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()?.takeIf(String::isNotBlank)
            artist = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))?.trim()?.takeIf(String::isNotBlank)
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim()?.takeIf(String::isNotBlank)
            duration = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L)
                .div(1000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        } catch (_: Exception) {
        } finally {
            runCatching { pfd?.close() }
            runCatching { retriever.release() }
        }

        if (title.isNullOrBlank()) {
            val fileName = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
            title = fileName?.takeIf(String::isNotBlank) ?: context.getString(R.string.unknown)
        }
        val unknownArtist = context.getString(R.string.unknown_artist)
        val artistName = artist ?: unknownArtist

        return MediaMetadata(
            id = uri.toString(),
            title = title,
            artists = listOf(MediaMetadata.Artist(id = "LOCAL_${uri.hashCode()}", name = artistName)),
            duration = duration,
            thumbnailUrl = LocalAudioArtFetcher.uriFor(uri.toString()),
            album = album?.let { MediaMetadata.Album(id = "LOCAL_ALBUM_${it.hashCode()}", title = it) },
        )
    }

    @SuppressLint("ObsoleteSdkInt")
    private fun setSystemBarAppearance(isDark: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView.rootView).apply {
            isAppearanceLightStatusBars = !isDark
            isAppearanceLightNavigationBars = !isDark
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            window.statusBarColor = (if (isDark) Color.Transparent else Color.Black.copy(alpha = 0.2f)).toArgb()
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            window.navigationBarColor = (if (isDark) Color.Transparent else Color.Black.copy(alpha = 0.2f)).toArgb()
        }
    }
}

/** Minimum gap between two scroll haptics. Below this a drag fires one tick per motion event,
 *  which the vibrator renders as a continuous buzz (and burns battery). */
private const val SCROLL_HAPTIC_THROTTLE_MS = 100L

/**
 * Navigate to a TOP-LEVEL destination — a bottom-bar cell, or anything else that behaves like one.
 *
 * This is the standard androidx bottom-navigation contract and it is not optional: `popUpTo` the start
 * destination is what guarantees two top-level destinations are never on the stack at the same time,
 * and that guarantee is what makes `saveState`/`restoreState` safe.
 *
 * Get it wrong for ONE cell and the whole bar breaks, which is exactly what 0.6.146-beta1 shipped: the
 * Ajustes cell navigated with `launchSingleTop` only, so Ajustes sat on top of Biblioteca. The next
 * Biblioteca tap popped both under `saveState`, and androidx-navigation files a multi-entry pop as a
 * SINGLE saved deque keyed by the DEEPEST popped destination — `library`. `restoreState` on that same
 * tap then restored the whole deque, Ajustes included, so Biblioteca opened Ajustes. Forever: the
 * restore re-creates the shape that produces the save.
 *
 * Extracted so the four cells cannot drift apart again; it is the exact options block the other three
 * already used, so nothing about them changes.
 *
 * `internal`, not private, ON PURPOSE: the bottom bar is not the only door to a top-level destination.
 * `AuraPlayerMenu` ("Ir a > Ajustes") and `AuraSettingsScreen` ("Escuchar juntos") both navigate to one
 * raw today and will poison the same saved deque; they must route through here rather than re-type the
 * options and get one of the three wrong.
 */
/**
 * 🔴 A INICIO, SÍ O SÍ (dueño, 2026-09-17: *"sin importar dónde esté, el botón de inicio del mini
 * reproductor tiene que mandarlo a la pantalla de inicio sí o sí"*).
 *
 * El atajo llamaba directamente a [navigateAsTab], y eso es UN intento: si ese intento no cambia de
 * pantalla, el botón se queda muerto y él se queda mirándolo — que es exactamente lo que reportó en
 * álbum y playlist. Aquí hay una escalera de tres peldaños y el último no puede fallar; las reglas de
 * cuándo pasar al siguiente están en [HomeShortcut], aparte y con pruebas.
 *
 * Por qué [navigateAsTab] solo no basta: hace `popUpTo(graph.startDestinationId)`, y **el destino
 * inicial del grafo no siempre es Inicio** — lo elige su ajuste de "pestaña al abrir", así que con
 * Biblioteca como pestaña de arranque la operación no es la que parece. Y `restoreState = true`
 * restaura una pila guardada que puede volver a dejarle en una pantalla interior. El peldaño de
 * `popBackStack` cubre el caso normal sin depender de nada de eso, y el de forzar cubre el resto.
 *
 * Cada llamada envuelta en `runCatching`: una excepción del navegador en el peldaño 2 no puede
 * impedir que corra el 3. Un botón que no hace nada es el fallo que estamos arreglando.
 *
 * El registro (una línea por toque, con NOMBRE DE PANTALLA y nunca la ruta entera — regla 4 de
 * AGENTS: "album/OLAK5uy…" lleva el id de lo que estaba escuchando) dice en qué peldaño se resolvió,
 * que es lo único que hace falta si algún día vuelve a fallar.
 */
internal fun NavController.goHomeAlways() {
    val home = Screens.Home.route
    val from = currentDestination?.route
    if (!HomeShortcut.needsNavigation(from, home)) {
        Timber.tag("AuraShell").i("HOME_SHORTCUT tap from=%s step=already", HomeShortcut.screenName(from))
        return
    }
    val popped = runCatching { popBackStack(home, inclusive = false) }.getOrDefault(false)
    if (!popped) {
        runCatching { navigateAsTab(home) }
    }
    val forced = HomeShortcut.forceNeeded(currentDestination?.route, home)
    if (forced) {
        // Último recurso: a pelo. Puede dejar una entrada de más en la pila, y eso es infinitamente
        // preferible a un botón que no hace nada.
        runCatching { navigate(home) { launchSingleTop = true } }
    }
    Timber.tag("AuraShell").i(
        "HOME_SHORTCUT tap from=%s step=%s now=%s",
        HomeShortcut.screenName(from),
        if (forced) "forced" else if (popped) "pop" else "tab",
        HomeShortcut.screenName(currentDestination?.route),
    )
}

/**
 * A bottom-bar tap. Owner 2026-10-15: «cuando toco el botón de Inicio de la barra de abajo no me funciona, no manda
 * al inicio».
 *
 * [navigateAsTab] is `popUpTo(startDestination) { saveState } + restoreState`. The saved state is keyed by the FIRST
 * popped entry, so when the tab you tap is itself one of the entries being popped — it sits ABOVE the start
 * destination (the app's start is not Inicio: the «pestaña inicial» setting or a launcher shortcut), possibly with a
 * detail screen on top — the restore puts that same stack straight back and you land on the album or search you were
 * on, not on Inicio.
 *
 *  · The tab is the START destination, or it is not in the stack at all → [navigateAsTab] is right and unchanged: it
 *    pops to the start (nothing keyed by it to restore) or switches to the tab, restoring what it last showed.
 *  · The tab is in the stack above the start → pop to it. Nothing is saved, so nothing can be restored: it lands on
 *    the tab's root.
 */
internal fun NavController.navigateToTab(route: String) {
    val isStart = route == graph.startDestinationRoute
    if (!isStart && popBackStack(route, inclusive = false)) return
    navigateAsTab(route)
}

internal fun NavController.navigateAsTab(route: String) {
    navigate(route) {
        popUpTo(graph.startDestinationId) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

val LocalDatabase = staticCompositionLocalOf<MusicDatabase> { error("No database provided") }
val LocalRingtoneViewModel = compositionLocalOf<RingtoneViewModel> { error("No RingtoneViewModel provided") }

val LocalPlayerConnection = staticCompositionLocalOf<PlayerConnection?> { error("No PlayerConnection provided") }
val LocalPlayerAwareWindowInsets = compositionLocalOf<WindowInsets> { error("No WindowInsets provided") }
val LocalDownloadUtil = staticCompositionLocalOf<DownloadUtil> { error("No DownloadUtil provided") }
val LocalSyncUtils = staticCompositionLocalOf<SyncUtils> { error("No SyncUtils provided") }
val LocalListenTogetherManager = staticCompositionLocalOf<iad1tya.echo.music.listentogether.ListenTogetherManager?> { null }
val LocalIsPlayerExpanded = compositionLocalOf { false }
/** True while the app is in Android Picture-in-Picture mode — lets the player render a clean PiP view
 *  (title/artist over the video, no bottom controls; playback controls come from the system PiP actions). */
val LocalIsInPipMode = compositionLocalOf { false }
