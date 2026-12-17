package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.offline.Download
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.SmartMixIntroShownKey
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
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.ui.utils.rememberIsTvShell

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
    // Row 1390: the mix's lap is the list's own `PL:` one (see AuraLocalPlaylistHeader).
    val mixContextId = ShuffleContexts.playlist(playlist.id)
    val playedForMixOnly = rememberPlayedShuffleSet(mixContextId.takeIf { it != contextId })
    val playedForMix = if (mixContextId == contextId) playedForStart else playedForMixOnly
    val onSmartMixClick = rememberShuffleMemoryPrompt(
        contextId = mixContextId,
        playedCount = songs.count { it.song.id in playedForMix },
        totalCount = songs.size,
    ) { resetMemory ->
        val heard = ShuffleContexts.seedPlayedIds(
            resetMemory = resetMemory,
            songIds = songs.map { it.song.id },
            shufflePlayed = playedForMix,
            playTimeMs = { id -> songs.firstOrNull { it.song.id == id }?.song?.song?.totalPlayTime ?: 0L },
        )
        // Review of row 1390 (row 1392): a followed list's own lap ('contextId') was not the one the answer was about; it carries on.
        onSmartMix?.invoke(heard) { startShuffle(resetMemory && mixContextId == contextId) }
    }
    var smartMixMenu by remember { mutableStateOf(false) }
    // Owner 2026-12-16, design B (row 1391): the first tap shows the comparison sheet once; after that, the short menu.
    var smartMixIntro by rememberSaveable { mutableStateOf(false) }
    val (smartMixIntroShown, setSmartMixIntroShown) = rememberPreference(SmartMixIntroShownKey, false)
    val tvShell = rememberIsTvShell()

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
                    // Owner 2026-12-16: one «Aleatorio» button; on an own list a tap opens the choice (see AuraLocalPlaylistScreen).
                    AuraReleasePill(
                        icon = AuraIcons.Shuffle,
                        label = stringResource(R.string.shuffle),
                        filled = false,
                        onClick = {
                            if (!smartMixBuilding) {
                                if (onSmartMix != null) {
                                    ActionLog.tap(ActionId.LPL_SMART_MIX_MENU)
                                    if (!smartMixIntroShown && !tvShell) {
                                        setSmartMixIntroShown(true); smartMixIntro = true
                                    } else {
                                        smartMixMenu = true
                                    }
                                } else {
                                    ActionLog.tap(ActionId.LPL_SHUFFLE)
                                    onShuffleClick()
                                }
                            }
                        },
                        busy = smartMixBuilding,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (smartMixIntro) {
                        AuraSmartMixIntroSheet(
                            total = songs.size,
                            unheard = songs.count { it.song.id !in playedForMix },
                            onPickShuffle = {
                                smartMixIntro = false
                                ActionLog.tap(ActionId.LPL_SHUFFLE)
                                onShuffleClick()
                            },
                            onPickSmartMix = {
                                smartMixIntro = false
                                ActionLog.tap(ActionId.LPL_SMART_MIX)
                                onSmartMixClick()
                            },
                            onUnderstood = { smartMixIntro = false; smartMixMenu = true },
                            onDismiss = { smartMixIntro = false },
                        )
                    }
                    AuraGlassMenu(expanded = smartMixMenu, onDismissRequest = { smartMixMenu = false }) {
                        listOf(
                            Triple(R.string.shuffle, R.string.shuffle_plain_desc) {
                                ActionLog.tap(ActionId.LPL_SHUFFLE)
                                smartMixMenu = false
                                onShuffleClick()
                            },
                            Triple(R.string.smart_mix, R.string.smart_mix_desc) {
                                ActionLog.tap(ActionId.LPL_SMART_MIX)
                                smartMixMenu = false
                                onSmartMixClick()
                            },
                        ).forEach { (title, desc, pick) ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(
                                            text = stringResource(title),
                                            color = AuraPalette.OnGround,
                                            maxLines = 1,
                                            overflow = AuraDefaultOverflow,
                                        )
                                        Text(
                                            text = stringResource(desc),
                                            style = AuraType.RowSubtitle,
                                            color = AuraPalette.OnGroundMuted,
                                            maxLines = 2,
                                            overflow = AuraDefaultOverflow,
                                        )
                                    }
                                },
                                onClick = pick,
                            )
                        }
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
                if (editable && onEnhance != null) {
                    AuraChip(
                        text = stringResource(R.string.playlist_enhance),
                        selected = enhanced,
                        onClick = { ActionLog.tap(ActionId.LPL_ENHANCE); onEnhance?.invoke() },
                        glass = true,
                        modifier = Modifier.padding(top = 12.dp),
                    )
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
