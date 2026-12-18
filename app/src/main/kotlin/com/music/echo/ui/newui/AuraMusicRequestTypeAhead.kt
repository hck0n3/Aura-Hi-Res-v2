package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.innertube.YouTube
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.models.filterExplicit
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.playlistimport.MusicRequestTypeAhead
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Wait after the last key before asking YouTube, so a fast typist sends one request, not one per letter. */
private const val TYPE_AHEAD_WAIT_MS = 300L
private const val TYPE_AHEAD_ROWS = 5

/**
 * Owner 2026-12-18: «Pedir música» suggests ARTISTS and SONGS for the name being typed ([MusicRequestTypeAhead]), from the same
 * YouTube suggestions as the normal search. A tap puts the name in the text (a song as «Título de Artista») and the context
 * can follow. Nothing is asked while no name is being typed; nothing is logged.
 */
@Composable
internal fun AuraMusicRequestTypeAhead(
    fragment: MusicRequestTypeAhead.Fragment?,
    onPick: (MusicRequestTypeAhead.Fragment, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hideExplicit by rememberPreference(HideExplicitKey, false)
    var shown by remember { mutableStateOf<Pair<String, List<YTItem>>?>(null) }
    LaunchedEffect(fragment?.text, hideExplicit) {
        val query = fragment?.text
        if (query == null) {
            shown = null
            return@LaunchedEffect
        }
        delay(TYPE_AHEAD_WAIT_MS)
        val items = withContext(Dispatchers.IO) {
            YouTube.searchSuggestions(query).getOrNull()?.recommendedItems.orEmpty()
        }
            .filterExplicit(hideExplicit)
            .filter { it is ArtistItem || it is SongItem }
            .take(TYPE_AHEAD_ROWS)
        shown = query to items
    }
    val f = fragment ?: return
    val items = shown?.takeIf { it.first == f.text }?.second.orEmpty()
    if (items.isEmpty()) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .auraTopControlGlass(RoundedCornerShape(20.dp))
            .padding(vertical = 4.dp),
    ) {
        items.forEach { item ->
            val artistNames = (item as? SongItem)?.artists.orEmpty().map { it.name }.filter { it.isNotBlank() }
            val pickName = if (item is SongItem && artistNames.isNotEmpty()) "${item.title} de ${artistNames.first()}" else item.title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AuraSpacing.MinTouchTarget)
                    .auraClickableInternal(onClick = { onPick(f, pickName) }, contentDescription = pickName)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                AuraStableCoverImage(
                    url = item.thumbnail,
                    contentScale = ContentScale.Crop,
                    decodeTo = 128,
                    seed = item.id,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(if (item is ArtistItem) CircleShape else RoundedCornerShape(6.dp))
                        .background(AuraPalette.OnGroundFaint),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = AuraType.RowSubtitle,
                        color = AuraPalette.OnGround,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (artistNames.isNotEmpty()) {
                        Text(
                            text = artistNames.joinToString(", "),
                            style = AuraType.MiniArtist,
                            color = AuraPalette.OnGroundMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
