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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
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
