package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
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

/** Where the player's song comes from (row 2120), and whether what plays is already on this device. */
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
    // Where «Descargado» does not fit whole (a narrow phone or pane), the download icon says it instead of a cut word.
    var cut by remember(name, style, LocalConfiguration.current) { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier,
    ) {
        Icon(
            painter = when (playing.source) {
                BestSourcePolicy.Source.PHONE -> rememberVectorPainter(AuraIcons.Device)
                BestSourcePolicy.Source.CLOUD -> painterResource(R.drawable.cloud)
                BestSourcePolicy.Source.ONLINE -> painterResource(R.drawable.aura_mark)
            },
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = if (playing.downloaded && !cut) "$name · $downloaded" else name,
            style = style,
            color = color,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            onTextLayout = { if (playing.downloaded && it.hasVisualOverflow) cut = true },
            modifier = Modifier.weight(1f, fill = false),
        )
        if (playing.downloaded && cut) Icon(
            imageVector = AuraIcons.Download,
            contentDescription = downloaded,
            tint = color,
            modifier = Modifier.size(12.dp),
        )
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
