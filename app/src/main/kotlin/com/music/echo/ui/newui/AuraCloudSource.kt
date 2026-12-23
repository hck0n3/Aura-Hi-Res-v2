package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
import iad1tya.echo.music.cloud.BestSourcePolicy
import iad1tya.echo.music.cloud.CloudStreamingLink
import iad1tya.echo.music.utils.needsOnlineBrowseResolution
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Owner 2026-12-22: true on the cloud's pages, where every suggestion says whether it is Aura's streaming or the person's cloud. */
val LocalAuraSourceBadges = staticCompositionLocalOf { false }

/** The mark of a card's source on the cloud's pages: «Nube» in the accent with a cloud, «Aura» in white with Aura's sign. */
@Composable
internal fun BoxScope.AuraSourceBadge(cloud: Boolean) {
    val tint = if (cloud) AuraPalette.Teal else AuraPalette.OnGround
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(6.dp)
            .clip(AuraShapes.Pill)
            .background(AuraPalette.Ground.copy(alpha = 0.86f))
            .padding(horizontal = 7.dp, vertical = 4.dp),
    ) {
        Icon(
            painter = painterResource(if (cloud) R.drawable.cloud else R.drawable.aura_mark),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = stringResource(if (cloud) R.string.source_badge_cloud else R.string.source_badge_streaming),
            style = AuraType.QualityBadge,
            color = tint,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
    }
}

/** Where the player's song comes from (row 2120), and whether this device keeps a downloaded copy of it. */
internal data class AuraPlayingSource(val source: BestSourcePolicy.Source, val downloaded: Boolean)

/**
 * The source of the song [id]. A phone file never says «Descargado»: it is on the phone by definition. In video mode the
 * video's own copy is what counts, since the audio's download does not play the picture.
 */
internal fun auraPlayingSource(id: String, videoMode: Boolean, songOnDevice: Boolean, videoOnDevice: Boolean): AuraPlayingSource {
    val source = BestSourcePolicy.sourceOf(id)
    val onDevice = if (videoMode) videoOnDevice else songOnDevice
    return AuraPlayingSource(source, downloaded = source != BestSourcePolicy.Source.PHONE && onDevice)
}

private val SOURCE_ICON = 12.dp
private val SOURCE_GAP = 4.dp

/** The player's source line (row 2120): the source's icon and «En tu móvil», «Nube» or «Aura», plus «Descargado» for a download. */
@Composable
internal fun AuraPlayingSourceLine(playing: AuraPlayingSource, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val name = stringResource(
        when (playing.source) {
            BestSourcePolicy.Source.PHONE -> R.string.artist_source_phone
            BestSourcePolicy.Source.CLOUD -> R.string.source_badge_cloud
            BestSourcePolicy.Source.ONLINE -> R.string.source_badge_streaming
        },
    )
    val downloaded = stringResource(R.string.filter_downloaded)
    val full = if (playing.downloaded) "$name · $downloaded" else name
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val fullWidth = with(LocalDensity.current) {
        measurer.measure(full, style, maxLines = 1, softWrap = false).size.width.toDp()
    } + SOURCE_ICON + SOURCE_GAP + 1.dp // 1 dp: pixel rounding
    BoxWithConstraints(modifier) {
        // Where «Descargado» does not fit whole (a narrow phone or pane), the download icon says it instead of a cut word.
        val cut = playing.downloaded && fullWidth > maxWidth
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SOURCE_GAP),
        ) {
            Icon(
                painter = when (playing.source) {
                    BestSourcePolicy.Source.PHONE -> rememberVectorPainter(AuraIcons.Device)
                    BestSourcePolicy.Source.CLOUD -> painterResource(R.drawable.cloud)
                    BestSourcePolicy.Source.ONLINE -> painterResource(R.drawable.aura_mark)
                },
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(SOURCE_ICON),
            )
            Text(
                text = if (cut) name else full,
                style = style,
                color = color,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (cut) Icon(
                imageVector = AuraIcons.Download,
                contentDescription = downloaded,
                tint = color,
                modifier = Modifier.size(SOURCE_ICON),
            )
        }
    }
}

/**
 * «Ir al artista» for a page that only has the library's id: an artist of the cloud opens its streaming page
 * ([CloudStreamingLink.artistPageId]), any other one at once. The second argument runs after the page is asked for.
 */
@Composable
internal fun rememberOpenArtist(navController: NavController): (String, () -> Unit) -> Unit {
    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()
    return remember(navController, database, scope) {
        // The last tap wins: two artists tapped while the first is looked up never open both.
        var asked: Job? = null
        { artistId, after ->
            asked?.cancel()
            if (needsOnlineBrowseResolution(artistId)) {
                asked = scope.launch {
                    navController.navigateOnce("artist/${CloudStreamingLink.artistPageId(database, artistId)}")
                    after()
                }
            } else {
                navController.navigateOnce("artist/$artistId")
                after()
            }
        }
    }
}
