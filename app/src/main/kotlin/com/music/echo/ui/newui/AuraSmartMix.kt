package iad1tya.echo.music.ui.newui

import android.widget.Toast
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.Timeline
import dagger.hilt.android.EntryPointAccessors
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.playback.SmartMix
import iad1tya.echo.music.playback.SmartMixWeave
import iad1tya.echo.music.ui.tv.TvCircleButton
import iad1tya.echo.music.ui.tv.TvPillButton
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.YtmSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The own list (or, row 2082, «Me gusta») a smart mix came from, with the ids it holds now — known only while the live queue still has a suggestion
 * and its context is that list's `PL:` (a flagged song carried into another queue gets no mark and no «+»).
 */
@Immutable
internal class SmartMixSource(
    val playlistId: String,
    val name: String,
    val songIds: Set<String>,
    /** The list can take the suggestion's «+» (an editable list, or the radar's): not a saved YouTube list or an Aura list. */
    val canAdd: Boolean = true,
) {
    /** The «Sugerencia» mark and its «+» stay only while the song is not in the list yet. */
    fun isPending(meta: MediaMetadata?): Boolean = meta != null && meta.smartMixSuggestion && meta.id !in songIds
}

/**
 * Null unless [queueWindows] holds a suggestion. Then it reads the list's name once and watches only its song ids
 * ([iad1tya.echo.music.db.DatabaseDao.playlistSongIdsFlow], i.e. playlist_song_map): nothing runs for any other queue.
 */
@Composable
internal fun rememberSmartMixSource(queueWindows: List<Timeline.Window>): SmartMixSource? {
    val playerConnection = LocalPlayerConnection.current ?: return null
    val database = LocalDatabase.current
    val likedName = stringResource(R.string.liked)
    val playlistId = remember(queueWindows) {
        if (queueWindows.any { SmartMix.isSuggestion(it.mediaItem) }) {
            SmartMixWeave.sourcePlaylistId(playerConnection.shuffleContextId)
        } else {
            null
        }
    }
    val source by produceState<SmartMixSource?>(null, playlistId) {
        value = null
        val id = playlistId ?: return@produceState
        if (id == PlaylistEntity.LIKED_PLAYLIST_ID) {
            database.likedSongIds().distinctUntilChanged().collect { ids -> value = SmartMixSource(id, likedName, ids.toHashSet()) }
            return@produceState
        }
        val entity = withContext(Dispatchers.IO) { database.getPlaylistById(id)?.playlist } ?: return@produceState
        val canAdd = entity.isEditable || entity.id == iad1tya.echo.music.releaseradar.RadarPlaylist.PLAYLIST_ID
        database.playlistSongIdsFlow(id).collect { ids -> value = SmartMixSource(id, entity.name, ids.toHashSet(), canAdd) }
    }
    return source
}

/** The suggestion's «+»: into [source]'s list ([SmartMix.addToSourcePlaylist]), then «Añadida a <lista>». */
internal fun addSmartMixSuggestion(
    scope: CoroutineScope,
    context: android.content.Context,
    database: MusicDatabase,
    source: SmartMixSource,
    meta: MediaMetadata,
) {
    scope.launch {
        val added = if (source.playlistId == PlaylistEntity.LIKED_PLAYLIST_ID) {
            val syncUtils = EntryPointAccessors
                .fromApplication(context.applicationContext, YtmSyncWorker.YtmSyncEntryPoint::class.java)
                .syncUtils()
            SmartMix.likeSuggestion(database, syncUtils, meta)
        } else {
            SmartMix.addToSourcePlaylist(database, source.playlistId, meta)
        }
        if (added) {
            Toast.makeText(context, context.getString(R.string.smart_mix_added, source.name), Toast.LENGTH_SHORT).show()
        }
    }
}

/**
 * «Quitar sugerencia»: the playing suggestion leaves the queue and, row 2080, is not suggested for [source]'s list again.
 */
internal fun removeSmartMixSuggestion(
    scope: CoroutineScope,
    context: android.content.Context,
    player: androidx.media3.common.Player,
    source: SmartMixSource,
) {
    val item = player.currentMediaItem ?: return
    if (!SmartMix.isSuggestion(item)) return
    player.removeMediaItem(player.currentMediaItemIndex)
    Toast.makeText(context, R.string.suggestion_hidden, Toast.LENGTH_SHORT).show()
    scope.launch(Dispatchers.IO) {
        runCatching { iad1tya.echo.music.reco.SuggestionMemory.reject(context, source.playlistId, item.mediaId) }
    }
}

/** The small «Sugerencia» mark — beside the title, never inside it. [reasonTitle] (row 2080): the list's song it is related to. */
@Composable
internal fun AuraSmartMixChip(modifier: Modifier = Modifier, reasonTitle: String? = null) {
    Box(
        modifier = modifier
            .clip(AuraShapes.Pill)
            .background(AuraPalette.Teal.copy(alpha = 0.16f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .widthIn(max = 240.dp),
    ) {
        Text(
            text = reasonTitle?.let { stringResource(R.string.suggestion_reason, it) } ?: stringResource(R.string.smart_mix_suggestion),
            style = AuraType.QualityBadge,
            color = AuraPalette.Teal,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
    }
}

/**
 * For the playing song (the phone player's chip row, the TV player under the artist), while it is a pending suggestion: the
 * mark, «Añadir a <lista>» and «Quitar sugerencia» (it leaves the queue and the next song plays — the queue's swipe, for a
 * screen without one).
 * [scope] is the player's, so an add finishes and says so even after this row goes (the song is in the list by then).
 */
@Composable
internal fun AuraSmartMixNowPlaying(
    source: SmartMixSource,
    meta: MediaMetadata,
    scope: CoroutineScope,
    tv: Boolean,
    modifier: Modifier = Modifier,
    /**
     * Runs before «Añadir» / «Quitar»: both make this row (and the control the remote is on) go away, so the TV hands the
     * focus to a control that stays (row 897) first.
     */
    onBeforeLeave: () -> Unit = {},
    /** The sideways-scrolling row this sits in, on the phone's player (row 1995). */
    rowScroll: ScrollState? = null,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val database = LocalDatabase.current
    val context = LocalContext.current
    val addLabel = stringResource(R.string.smart_mix_add, source.name)
    val removeLabel = stringResource(R.string.smart_mix_remove)
    val onAdd = {
        ActionLog.tap(ActionId.PLR_SMART_MIX_ADD)
        onBeforeLeave()
        addSmartMixSuggestion(scope, context, database, source, meta)
    }
    val onRemove = {
        ActionLog.tap(ActionId.PLR_SMART_MIX_REMOVE)
        onBeforeLeave()
        removeSmartMixSuggestion(scope, context, playerConnection.player, source)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (tv) 12.dp else 8.dp),
        modifier = modifier,
    ) {
        // Not on TV: its row does not scroll, and a long reason would push the buttons out.
        AuraSmartMixChip(reasonTitle = remember(meta.id, tv) { if (tv) null else SmartMix.reasonOf(meta.id) })
        if (tv) {
            if (source.canAdd) TvPillButton(text = addLabel, icon = AuraIcons.Plus, onClick = onAdd)
            TvCircleButton(icon = Icons.Rounded.Close, contentDescription = removeLabel, onClick = onRemove)
        } else {
            // firstTap, like the chips beside it in the player: they sit inside the sheet's drag.
            if (source.canAdd) AuraChip(text = addLabel, selected = false, onClick = onAdd, firstTap = true, rowScroll = rowScroll)
            AuraIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = removeLabel,
                onClick = onRemove,
                tint = AuraPalette.OnGroundMuted,
                firstTap = true,
                rowScroll = rowScroll,
            )
        }
    }
}
