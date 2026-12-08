package iad1tya.echo.music.ui.newui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.OfflineModeKey
import iad1tya.echo.music.constants.VideoQualityHeightKey
import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.playback.VideoModePlanning
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.YTPlayerUtils
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.ui.utils.auraTvRing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val VideoButtonShape = RoundedCornerShape(10.dp)

/**
 * Owner 2026-12-08 (his photo): over the phone player's video, the quality it plays at ([videoHeight], the decoded frame's short
 * side; nothing before the first frame) — a tap opens «Calidad de vídeo» — and «Pantalla completa».
 */
@Composable
internal fun AuraVideoCardButtons(playerConnection: PlayerConnection, videoHeight: Int, modifier: Modifier = Modifier) {
    val menuState = LocalMenuState.current
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        if (videoHeight > 0) {
            Text(
                text = VideoModePlanning.videoQualityName(videoHeight),
                style = AuraType.RowSubtitle,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(VideoButtonShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .auraClickableInternal(
                        onClick = {
                            ActionLog.tap(ActionId.PLR_VIDEO_QUALITY)
                            menuState.show {
                                AuraVideoQualitySheet(playerConnection, videoHeight, onDismiss = menuState::dismiss)
                            }
                        },
                        contentDescription = stringResource(R.string.video_quality),
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        Icon(
            imageVector = AuraIcons.Fullscreen,
            contentDescription = stringResource(R.string.video_full_screen),
            tint = Color.White,
            modifier = Modifier
                .clip(VideoButtonShape)
                .background(Color.Black.copy(alpha = 0.45f))
                .auraClickableInternal(
                    onClick = {
                        ActionLog.tap(ActionId.PLR_VIDEO_FULL_SCREEN)
                        AuraVideoFullScreen.enter(context)
                    },
                    contentDescription = stringResource(R.string.video_full_screen),
                )
                .padding(8.dp)
                .size(20.dp),
        )
    }
}

/**
 * «Calidad de vídeo»: «Automática» (with the quality playing now) and the heights this video has that this phone shows, tallest
 * first. The choice is kept for every video ([VideoQualityHeightKey]) and the video playing reloads at it.
 */
@Composable
private fun AuraVideoQualitySheet(playerConnection: PlayerConnection, playingHeight: Int, onDismiss: () -> Unit) {
    val chosen by rememberPreference(VideoQualityHeightKey, 0)
    val offlineOnly by rememberPreference(OfflineModeKey, false)
    val videoId = playerConnection.mediaMetadata.value?.id
    var choices by remember(videoId) { mutableStateOf<List<Int>>(emptyList()) }
    LaunchedEffect(videoId, offlineOnly) {
        // «Solo sin conexión»: the heights come from YouTube, so only «Automática» and the height already chosen.
        if (offlineOnly) choices = listOfNotNull(chosen.takeIf { it > 0 })
        if (videoId == null || offlineOnly) return@LaunchedEffect
        choices = withContext(Dispatchers.IO) {
            VideoModePlanning.videoQualityChoices(YTPlayerUtils.availableVideoHeights(videoId), playerConnection.phoneMaxVideoDim())
        }
    }
    val pick: (Int) -> Unit = { height ->
        ActionLog.tap(ActionId.PLR_VIDEO_QUALITY_PICK)
        if (height != chosen) playerConnection.setVideoQuality(height)
        onDismiss()
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        AuraSectionHeader(title = stringResource(R.string.video_quality))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(horizontal = AuraSpacing.Gutter),
        ) {
            item(key = "auto", contentType = "auto") {
                AuraVideoQualityRow(
                    name = stringResource(R.string.video_quality_auto),
                    detail = if (playingHeight > 0) VideoModePlanning.videoQualityName(playingHeight) else null,
                    selected = chosen == 0,
                    onClick = { pick(0) },
                )
            }
            items(choices, key = { it }) { height ->
                AuraVideoQualityRow(
                    name = VideoModePlanning.videoQualityName(height),
                    detail = "${height}p",
                    selected = chosen == height,
                    onClick = { pick(height) },
                )
            }
        }
    }
}

@Composable
private fun AuraVideoQualityRow(name: String, detail: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .auraTvRing(AuraShapes.Highlight)
            .clip(AuraShapes.Highlight)
            .background(AuraPalette.OnGround.copy(alpha = if (selected) 0.14f else 0.06f))
            .auraClickableInternal(onClick = onClick, contentDescription = name)
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Text(text = name, style = AuraType.RowTitle, color = AuraPalette.OnGround, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (detail != null) Text(text = detail, style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (selected) {
            Icon(
                imageVector = AuraIcons.Check,
                contentDescription = null,
                tint = AuraPalette.OnGround,
                modifier = Modifier.padding(start = 12.dp).size(20.dp),
            )
        } else {
            androidx.compose.foundation.layout.Spacer(Modifier.width(32.dp))
        }
    }
}

/**
 * «Pantalla completa»: the screen turns to landscape, which is the full-screen video the phone player already has
 * ([AuraImmersiveVideo]); it stays there until Back, until video mode ends or the player closes, then the screen gets
 * back the orientation it had. Where Android ignores an app's orientation (a large screen, 600 dp and up, on Android 16+,
 * and split screen) that same full-screen video opens without turning ([inPlace]).
 */
internal object AuraVideoFullScreen {
    var locked by mutableStateOf(false)
        private set
    var inPlace by mutableStateOf(false)
        private set
    private var previousOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

    fun enter(context: Context) {
        val activity = context.findActivity() ?: return
        leave(context)
        val turns = !activity.isInMultiWindowMode &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA || activity.resources.configuration.smallestScreenWidthDp < 600)
        if (turns) {
            previousOrientation = activity.requestedOrientation
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            inPlace = true
        }
        locked = true
    }

    fun leave(context: Context) {
        if (!locked) return
        locked = false
        if (inPlace) inPlace = false else context.findActivity()?.requestedOrientation = previousOrientation
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}

/** In the full-screen video: Back leaves «Pantalla completa». */
@Composable
internal fun AuraVideoFullScreenExit() {
    val context = LocalContext.current
    BackHandler(enabled = AuraVideoFullScreen.locked) { AuraVideoFullScreen.leave(context) }
}

/**
 * In the player: «Pantalla completa» ends with video mode ([videoOn] false — not while the next stream resolves), with
 * the player sheet going down ([collapsed]) and with the player itself.
 */
@Composable
internal fun AuraVideoFullScreenRelease(videoOn: Boolean, collapsed: Boolean) {
    val context = LocalContext.current
    LaunchedEffect(videoOn, collapsed, AuraVideoFullScreen.locked) {
        if (!videoOn || collapsed) AuraVideoFullScreen.leave(context)
    }
    DisposableEffect(Unit) { onDispose { AuraVideoFullScreen.leave(context) } }
}
