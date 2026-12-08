package iad1tya.echo.music.ui.newui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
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
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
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
    val videoId = playerConnection.mediaMetadata.value?.id
    var choices by remember(videoId) { mutableStateOf<List<Int>>(emptyList()) }
    LaunchedEffect(videoId) {
        if (videoId == null) return@LaunchedEffect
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
            item(key = "auto") {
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
        Text(text = name, style = AuraType.RowTitle, color = AuraPalette.OnGround, maxLines = 1, modifier = Modifier.weight(1f))
        if (detail != null) Text(text = detail, style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted, maxLines = 1)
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
 * ([AuraImmersiveVideo]); it stays there until Back or until that video closes, then the screen turns freely again.
 */
internal object AuraVideoFullScreen {
    var locked by mutableStateOf(false)
        private set

    fun enter(context: Context) {
        val activity = context.findActivity() ?: return
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        locked = true
    }

    fun leave(context: Context) {
        if (!locked) return
        locked = false
        context.findActivity()?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}

/** In the full-screen video: Back leaves «Pantalla completa», and so does the video closing. */
@Composable
internal fun AuraVideoFullScreenExit() {
    val context = LocalContext.current
    BackHandler(enabled = AuraVideoFullScreen.locked) { AuraVideoFullScreen.leave(context) }
    DisposableEffect(Unit) { onDispose { AuraVideoFullScreen.leave(context) } }
}
