package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.innertube.YouTube
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.models.filterExplicit
import com.music.innertube.models.filterVideoSongs
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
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
    // Row 2224 (owner 2026-12-24): suggestions on every word, not only the first. [text]/[pickedEnd]/[pickedArtist] as the field
    // has them; [active] the same gate as [candidates] (the field in use, typed text, the cursor at the end).
    text: String = "",
    pickedEnd: Int = 0,
    pickedArtist: String? = null,
    active: Boolean = false,
    onPickArtist: (String?) -> Unit = {},
    onReplace: (String) -> Unit = {},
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
    // A space or a lone letter after a name keeps the rows shown ([MusicRequestTypeAhead.held]).
    val held = if (active && candidates.isEmpty()) MusicRequestTypeAhead.held(text, pickedEnd) else emptyList()
    val songTyped = if (active) MusicRequestTypeAhead.songTyped(text, pickedEnd, pickedArtist) else null
    val ideaTexts = musicRequestIdeaTexts()
    val ideas = if (active) MusicRequestTypeAhead.ideaMatches(text, ideaTexts) else null
    var songs by remember { mutableStateOf<List<SongItem>>(emptyList()) }
    LaunchedEffect(candidates, hideExplicit, hideVideoSongs, hidden) {
        val (disliked, names) = hidden ?: return@LaunchedEffect
        if (candidates.isEmpty()) {
            val keep = shown?.first?.start
            if (keep == null || held.none { it.start == keep }) shown = null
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
    // After a picked artist, its songs whose title starts with what follows («Manny Montes el inm» → «El Inmortal»).
    LaunchedEffect(songTyped, pickedArtist, hideExplicit, hideVideoSongs, hidden) {
        val (disliked, names) = hidden ?: return@LaunchedEffect
        val artist = pickedArtist
        if (songTyped == null || artist == null) {
            songs = emptyList()
            return@LaunchedEffect
        }
        delay(TYPE_AHEAD_WAIT_MS)
        songs = withContext(Dispatchers.IO) {
            YouTube.searchSuggestions("$artist $songTyped").getOrNull()?.recommendedItems.orEmpty()
                .asSequence()
                .filterIsInstance<SongItem>()
                .filter { MusicRequestTypeAhead.songFits(it.title, it.artists.map { a -> a.name }, artist, songTyped) }
                .distinctBy { it.id }
                .filterNot { DislikeMatch.byDislikedArtist(disliked, it, names) }
                .toList()
                .filterExplicit(hideExplicit)
                .filterVideoSongs(hideVideoSongs)
                .let { UnavailableSongs.playableOnly(it) }
                .take(TYPE_AHEAD_ROWS)
        }
    }
    val nameRows = if (candidates.isEmpty() && held.isEmpty()) null else shown?.takeIf { it.second.isNotEmpty() }
    val songRows = if (songTyped != null && pickedArtist != null) {
        songs.filter { MusicRequestTypeAhead.songFits(it.title, it.artists.map { a -> a.name }, pickedArtist, songTyped) }
    } else {
        emptyList()
    }
    if (nameRows == null && songRows.isEmpty() && ideas == null) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .auraTopControlGlass(RoundedCornerShape(20.dp))
            .padding(vertical = 4.dp),
    ) {
        nameRows?.let { (f, items) -> items.forEach { item ->
            val artistNames = (item as? SongItem)?.artists.orEmpty().map { it.name }.filter { it.isNotBlank() }
            val pickName = if (item is SongItem && artistNames.isNotEmpty()) "${item.title} de ${artistNames.first()}" else item.title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AuraSpacing.MinTouchTarget)
                    .auraClickableInternal(onClick = {
                        ActionLog.tap(ActionId.REQ_TYPE_AHEAD)
                        onPick(f, pickName)
                        onPickArtist((item as? ArtistItem)?.title)
                    }, contentDescription = pickName)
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
        } }
        songRows.forEach { song ->
            val artist = pickedArtist ?: return@forEach
            val pickName = "${song.title} de $artist"
            AuraTypeAheadRow(
                title = song.title,
                subtitle = song.artists.map { it.name }.filter { it.isNotBlank() }.joinToString(", "),
                thumbnail = song.thumbnail,
                seed = song.id,
                round = false,
                label = pickName,
                onClick = {
                    ActionLog.tap(ActionId.REQ_TYPE_AHEAD)
                    onReplace(MusicRequestTypeAhead.insertSong(text, pickedEnd, artist, pickName))
                    onPickArtist(null)
                },
            )
        }
        ideas?.let { (f, list) -> list.forEach { idea ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AuraSpacing.MinTouchTarget)
                    .auraClickableInternal(onClick = {
                        ActionLog.tap(ActionId.REQ_TYPE_AHEAD)
                        onReplace(MusicRequestTypeAhead.insertIdea(text, f, idea))
                        onPickArtist(null)
                    }, contentDescription = idea)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.auto_awesome),
                        contentDescription = null,
                        tint = AuraPalette.Teal,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = idea,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGround,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        } }
    }
}

/** A song row after a picked artist, drawn like the name rows. */
@Composable
private fun AuraTypeAheadRow(
    title: String,
    subtitle: String,
    thumbnail: String?,
    seed: String,
    round: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AuraSpacing.MinTouchTarget)
            .auraClickableInternal(onClick = onClick, contentDescription = label)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        AuraStableCoverImage(
            url = thumbnail,
            contentScale = ContentScale.Crop,
            decodeTo = 128,
            seed = seed,
            modifier = Modifier
                .size(40.dp)
                .clip(if (round) CircleShape else RoundedCornerShape(6.dp))
                .background(AuraPalette.OnGroundFaint),
        )
        Column(Modifier.weight(1f)) {
            Text(text = title, style = AuraType.RowSubtitle, color = AuraPalette.OnGround, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) {
                Text(text = subtitle, style = AuraType.MiniArtist, color = AuraPalette.OnGroundMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * The moments «Pedir música» already offers as ideas (its suggestion cards, in the app's language), with a small first letter so
 * they follow what was typed («Manny Montes para dor» → «… para dormir»).
 */
@Composable
private fun musicRequestIdeaTexts(): List<String> {
    val context = LocalContext.current
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    return remember(locale) {
        MUSIC_REQUEST_IDEA_RES.map { res -> context.getString(res).replaceFirstChar { it.lowercase(locale) } }
    }
}

private val MUSIC_REQUEST_IDEA_RES = listOf(
    R.string.music_request_suggestion_morning,
    R.string.music_request_suggestion_afternoon,
    R.string.music_request_suggestion_night,
    R.string.music_request_suggestion_study,
    R.string.music_request_suggestion_gym,
    R.string.music_request_suggestion_sleep,
    R.string.music_request_suggestion_drive,
    R.string.music_request_suggestion_party,
    R.string.music_request_suggestion_focus,
    R.string.music_request_suggestion_rain,
    R.string.music_request_suggestion_sunday,
    R.string.music_request_suggestion_cleaning,
    R.string.music_request_suggestion_throwback,
    R.string.music_request_suggestion_deepcuts,
    R.string.music_request_suggestion_worship,
    R.string.music_request_suggestion_new,
)
