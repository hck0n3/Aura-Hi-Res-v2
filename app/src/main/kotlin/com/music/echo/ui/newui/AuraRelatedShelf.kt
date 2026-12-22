package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.playback.queues.YouTubeQueue
import java.util.Locale
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.ui.utils.rememberAuraTvFocus

/**
 * «También te puede gustar» at the foot of a playlist the user FOLLOWS (not one they created). Owner 2026-10-18: *«las
 * listas que sigo, que no he creado yo, al final de la lista no me sale nada de sugerencia de similar»*.
 *
 * The suggestions of a playlist you own are songs to ADD to it ([iad1tya.echo.music.ui.screens.playlist.SuggestedSongsSection]);
 * a followed playlist cannot take songs, so its footer is what YouTube Music shows under any playlist: related playlists,
 * albums, artists and songs to open or play. Same card and same routing as the online playlist page.
 */
@Composable
internal fun AuraRelatedShelf(
    items: List<YTItem>,
    navController: NavController,
    modifier: Modifier = Modifier,
    /** X1: opens an item its own way first (a list of another platform); false leaves it to the routing below. */
    onOpen: ((YTItem) -> Boolean)? = null,
    /** The shelf's heading; null = «También te puede gustar». */
    title: String? = null,
    /** Owner 2026-12-22: on the cloud's pages, whether a card is the cloud's ([LocalAuraSourceBadges]); streaming otherwise. */
    fromCloud: (YTItem) -> Boolean = { false },
) {
    if (items.isEmpty()) return
    val playerConnection = LocalPlayerConnection.current ?: return
    // Row 1030: on the new design's album / playlist pages, BitChord's shelf (heading, 16 dp in, 14 dp apart, 150 / 248 dp cards).
    val release = LocalAuraBitChordRelease.current
    if (release) {
        AuraBitChordSectionHeading(
            title = title ?: stringResource(R.string.album_you_might_also_like),
            onShowAll = null,
            modifier = modifier.padding(top = 22.dp),
        )
    } else AuraSectionLabel(
        text = (title ?: stringResource(R.string.album_you_might_also_like)).uppercase(Locale.ROOT),
        modifier = modifier.padding(
            start = AuraSpacing.Gutter,
            end = AuraSpacing.Gutter,
            top = AuraSpacing.SectionTop,
            bottom = AuraSpacing.SectionGap,
        ),
    )
    // Row 897 (TV remote): one gate read for the whole shelf; left/right walks it and comes back to the card it left.
    val isTvOrCar = rememberAuraTvFocus()
    LazyRow(
        contentPadding = PaddingValues(horizontal = if (release) AuraReleaseRowGutter else AuraSpacing.Gutter),
        horizontalArrangement = Arrangement.spacedBy(if (release) 14.dp else 12.dp),
        modifier = modifier.fillMaxWidth().tvFocusRestorer(),
    ) {
        // POSITION as the key: the list comes from the server and entries can share an id (beta 0.6.148-beta1 crashed on it).
        itemsIndexed(items, key = { position, _ -> "aura_related_$position" }) { _, item ->
            AuraTypedYtCoverCard(
                item = item,
                cardScale = if (release) auraReleaseShelfCardScale(item) else 1f,
                squareArtists = true,
                badge = if (LocalAuraSourceBadges.current && fromCloud(item)) ({ AuraSourceBadge(cloud = true) }) else null,
                modifier = Modifier.tvFocusable(isTvOrCar, AuraShapes.Highlight, scaleFocused = 1f),
                onClick = {
                    ActionLog.tap(ActionId.RELATED_ITEM)
                    if (onOpen?.invoke(item) != true) when (item) {
                        is PlaylistItem -> navController.navigateOnce("online_playlist/${item.id}")
                        is AlbumItem -> navController.navigateOnce("album/${item.browseId}")
                        is ArtistItem -> navController.navigateOnce("artist/${item.id}")
                        is SongItem -> playerConnection.playQueue(YouTubeQueue(WatchEndpoint(videoId = item.id)))
                        else -> Unit
                    }
                },
            )
        }
    }
}
