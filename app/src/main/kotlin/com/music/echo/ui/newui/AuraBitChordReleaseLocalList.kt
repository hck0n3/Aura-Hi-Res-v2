package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.offline.Download
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.db.entities.PlaylistSong
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.ShuffleContexts
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.ui.component.EnhancedShuffleChip
import iad1tya.echo.music.ui.component.rememberPlayedShuffleSet
import iad1tya.echo.music.ui.component.rememberShuffleMemoryPrompt
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.makeTimeString

/*
 * Registry row 1030: the own / library list page's header as BitChord's release header (the new design only).
 * The previous design's header, and the smart-mix guards that pin it, stay in AuraLocalPlaylistScreen.kt; this one keeps
 * the same rule they pin: while the mix builds, «Aleatorio» and «Mezcla inteligente» ignore taps, they are never disabled.
 *
 * Adapted from kushagrasinghx/bitchord@06b6585 (GPL-3.0), app/src/main/java/com/music/bitchord/ui/screens/DetailScreen.kt.
 */

/**
 * Row 1030: an own / library list as BitChord's release header for a list on this device — the sleeve (the mosaic, the
 * framed cover of row 1002 and the ✎ inside it), the name, «N canciones · 48:31», then BitChord's pair Reproducir ·
 * Aleatorio (its long press offers «Mezcla inteligente», as before) and the download circle; «Aleatorio mejorado», the
 * «Mezcla inteligente» button and «Mejorar» under them, then «Acerca de». Search and ⋯ are in the top bar's pill.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuraLocalPlaylistReleaseHeader(
    playlist: Playlist,
    songs: List<PlaylistSong>,
    songCount: Int?,
    playlistLength: Int,
    contextId: String,
    cover: @Composable BoxScope.(Dp) -> Unit,
    downloadState: Int,
    editable: Boolean,
    enhanced: Boolean,
    onEnhance: (() -> Unit)?,
    onSmartMix: ((heardIds: Set<String>, fallback: () -> Unit) -> Unit)?,
    smartMixBuilding: Boolean,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val count = songCount ?: songs.size
    val meta = listOfNotNull(
        pluralStringResource(R.plurals.n_song, count, count),
        playlistLength.takeIf { it > 0 }?.let { makeTimeString(it * 1000L) },
    ).joinToString(" · ")
    val playedForStart = rememberPlayedShuffleSet(contextId)
    val startShuffle: (Boolean) -> Unit = { resetMemory ->
        auraStartLocalPlaylistShuffle(playerConnection, playlist, songs, contextId, playedForStart, resetMemory)
    }
    val onShuffleClick = rememberShuffleMemoryPrompt(
        contextId = contextId,
        playedCount = songs.count { it.song.id in playedForStart },
        totalCount = songs.size,
        onShuffle = startShuffle,
    )
    val onSmartMixClick = rememberShuffleMemoryPrompt(
        contextId = contextId,
        playedCount = songs.count { it.song.id in playedForStart },
        totalCount = songs.size,
    ) { resetMemory ->
        val heard = ShuffleContexts.seedPlayedIds(
            resetMemory = resetMemory,
            songIds = songs.map { it.song.id },
            shufflePlayed = playedForStart,
            playTimeMs = { id -> songs.firstOrNull { it.song.id == id }?.song?.song?.totalPlayTime ?: 0L },
        )
        onSmartMix?.invoke(heard) { startShuffle(resetMemory) }
    }
    var smartMixMenu by remember { mutableStateOf(false) }

    Column(modifier.fillMaxWidth()) {
        AuraBitChordReleaseHeader(
            title = playlist.playlist.name,
            credit = null,
            meta = meta,
            topPadding = auraReleaseHeaderTop(),
            sleeve = { side -> cover(side) },
            // Row 1298: the list's cover grows here from the one tapped (a synced list answers to its YouTube id).
            sleeveModifier = Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Playlist, playlist.playlist.browseId ?: playlist.playlist.id),
            actions = {
                AuraReleasePill(
                    icon = AuraIcons.Play,
                    label = stringResource(R.string.play),
                    filled = true,
                    onClick = {
                        ActionLog.tap(ActionId.LPL_PLAY)
                        playerConnection.playQueue(
                            ListQueue(
                                title = playlist.playlist.name,
                                items = songs.map { it.song.toMediaItem() },
                                contextId = contextId,
                            ),
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
                Box(Modifier.weight(1f)) {
                    AuraReleasePill(
                        icon = AuraIcons.Shuffle,
                        label = stringResource(R.string.shuffle),
                        filled = false,
                        onClick = {
                            if (!smartMixBuilding) {
                                ActionLog.tap(ActionId.LPL_SHUFFLE)
                                onShuffleClick()
                            }
                        },
                        onLongClick = if (onSmartMix != null) {
                            { if (!smartMixBuilding) { ActionLog.tap(ActionId.LPL_SMART_MIX_MENU); smartMixMenu = true } }
                        } else null,
                        onLongClickLabel = stringResource(R.string.smart_mix),
                        busy = smartMixBuilding,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    AuraGlassMenu(expanded = smartMixMenu, onDismissRequest = { smartMixMenu = false }) {
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = stringResource(R.string.smart_mix),
                                        color = AuraPalette.OnGround,
                                        maxLines = 1,
                                        overflow = AuraDefaultOverflow,
                                    )
                                    Text(
                                        text = stringResource(R.string.smart_mix_desc),
                                        style = AuraType.RowSubtitle,
                                        color = AuraPalette.OnGroundMuted,
                                        maxLines = 2,
                                        overflow = AuraDefaultOverflow,
                                    )
                                }
                            },
                            onClick = {
                                ActionLog.tap(ActionId.LPL_SMART_MIX)
                                smartMixMenu = false
                                onSmartMixClick()
                            },
                        )
                    }
                }
                AuraReleaseCircle(
                    icon = if (downloadState == Download.STATE_COMPLETED) AuraIcons.Downloaded else AuraIcons.Download,
                    contentDescription = stringResource(R.string.download_or_export_title),
                    onClick = { ActionLog.tap(ActionId.LPL_DOWNLOAD); onDownload() },
                    enabled = songs.isNotEmpty(),
                    tint = if (downloadState == Download.STATE_COMPLETED) AuraPalette.Teal else AuraPalette.OnGround,
                )
            },
            below = {
                val playedCount = remember(playedForStart, songs) { songs.count { it.song.id in playedForStart } }
                EnhancedShuffleChip(playedCount = playedCount, total = songs.size, modifier = Modifier.padding(top = 12.dp))
                val showMix = onSmartMix != null
                val showEnhance = editable && onEnhance != null
                if (showMix || showEnhance) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 12.dp),
                    ) {
                        if (showMix) {
                            val smartMixLabel = stringResource(R.string.smart_mix)
                            TooltipBox(
                                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                                tooltip = { PlainTooltip { Text(smartMixLabel) } },
                                state = rememberTooltipState(),
                            ) {
                                AuraReleaseCircle(
                                    icon = AuraIcons.SmartMix,
                                    contentDescription = smartMixLabel,
                                    onClick = {
                                        if (!smartMixBuilding) {
                                            ActionLog.tap(ActionId.LPL_SMART_MIX)
                                            onSmartMixClick()
                                        }
                                    },
                                    busy = smartMixBuilding,
                                )
                            }
                        }
                        if (showEnhance) {
                            AuraChip(
                                text = stringResource(R.string.playlist_enhance),
                                selected = enhanced,
                                onClick = { ActionLog.tap(ActionId.LPL_ENHANCE); onEnhance?.invoke() },
                                glass = true,
                            )
                        }
                    }
                }
            },
            // Row 1134: beside the sleeve on a wide pane, under the header otherwise (as before).
            about = { wide ->
                if (!wide) AuraReleaseAboutTitle(stringResource(R.string.about_playlist))
                AuraExpandableText(
                    text = stringResource(R.string.aura_local_playlist_about, playlist.playlist.name),
                    collapsedMaxLines = 2,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = if (wide) 0.dp else AuraReleaseAboutGutter),
                )
            },
        )
        Spacer(Modifier.height(12.dp))
    }
}
