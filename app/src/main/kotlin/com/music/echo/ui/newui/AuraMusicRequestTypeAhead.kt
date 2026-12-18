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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.innertube.YouTube
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.models.filterExplicit
import com.music.innertube.models.filterVideoSongs
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.dislike.DislikeMatch
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.dislike.DislikeStoreEntryPoint
import iad1tya.echo.music.releaseradar.dislikedArtistNames
import iad1tya.echo.music.utils.UnavailableSongs
import iad1tya.echo.music.playlistimport.MusicRequestTypeAhead
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Wait after the last key before asking YouTube, so a fast typist sends one request, not one per letter. */
private const val TYPE_AHEAD_WAIT_MS = 300L
private const val TYPE_AHEAD_ROWS = 5

/**
 * Owner 2026-12-18: «Pedir música» suggests ARTISTS and SONGS for the name being typed ([MusicRequestTypeAhead]), from the same
 * YouTube suggestions and filters as the normal search (explicit, video songs, unplayable, artists marked «No recomendar»).
 * [candidates] are tried most specific first; the first that names something is shown, and the rows stay while the next letter
 * is looked up. A tap puts the name in the text (a song as «Título de Artista») and the context can follow. Nothing is asked
 * while no name is being typed; nothing is logged.
 */
@Composable
internal fun AuraMusicRequestTypeAhead(
    candidates: List<MusicRequestTypeAhead.Fragment>,
    onPick: (MusicRequestTypeAhead.Fragment, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val hideExplicit by rememberPreference(HideExplicitKey, false)
    val hideVideoSongs by rememberPreference(HideVideoSongsKey, false)
    // «No recomendar», read once while the list lives, not on every word.
    val hidden by androidx.compose.runtime.produceState<Pair<DislikeStore.Disliked, Set<String>>?>(null) {
        value = withContext(Dispatchers.IO) {
            val disliked = runCatching { DislikeStoreEntryPoint.get(context).snapshot() }.getOrDefault(DislikeStore.Disliked())
            val names = if (disliked.artists.isEmpty()) emptySet() else runCatching { dislikedArtistNames(database, disliked) }.getOrDefault(emptySet())
            disliked to names
        }
    }
    var shown by remember { mutableStateOf<Pair<MusicRequestTypeAhead.Fragment, List<YTItem>>?>(null) }
    LaunchedEffect(candidates, hideExplicit, hideVideoSongs, hidden) {
        val (disliked, names) = hidden ?: return@LaunchedEffect
        if (candidates.isEmpty()) {
            shown = null
            return@LaunchedEffect
        }
        delay(TYPE_AHEAD_WAIT_MS)
        val found = withContext(Dispatchers.IO) {
            candidates.firstNotNullOfOrNull { f ->
                YouTube.searchSuggestions(f.text).getOrNull()?.recommendedItems.orEmpty()
                    .asSequence()
                    .filter { it is ArtistItem || it is SongItem }
                    .distinctBy { it.id }
                    .filterNot { DislikeMatch.byDislikedArtist(disliked, it, names) }
                    .toList()
                    .filterExplicit(hideExplicit)
                    .filterVideoSongs(hideVideoSongs)
                    .let { UnavailableSongs.playableOnly(it) }
                    .take(TYPE_AHEAD_ROWS)
                    .takeIf { it.isNotEmpty() }
                    ?.let { f to it }
            }
        }
        shown = found
    }
    if (candidates.isEmpty()) return
    val (f, items) = shown ?: return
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
                    .auraClickableInternal(onClick = { ActionLog.tap(ActionId.REQ_TYPE_AHEAD); onPick(f, pickName) }, contentDescription = pickName)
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
