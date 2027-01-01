package iad1tya.echo.music.ui.newui

import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.offline.Download
import com.music.innertube.models.SongItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.EnableExportAsMp3Key
import iad1tya.echo.music.constants.ExportDirectoryUriKey
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.playback.AudioExportService
import iad1tya.echo.music.playback.AudioExportTask
import iad1tya.echo.music.playback.enqueueSongDownloads
import iad1tya.echo.music.ui.component.cancelInProgressDownloads
import iad1tya.echo.music.ui.component.downloadChoiceStatus
import iad1tya.echo.music.ui.component.rememberDownloadChoiceCounts
import iad1tya.echo.music.ui.component.removeAllDownloads
import iad1tya.echo.music.ui.component.AuraModalBottomSheet
import iad1tya.echo.music.ui.utils.ExportFormat
import iad1tya.echo.music.ui.utils.rememberExportVideoAvailability
import iad1tya.echo.music.ui.utils.rememberMp3ExportFolderAccess
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.isCloudMediaId
import iad1tya.echo.music.ui.utils.auraTvRing
import iad1tya.echo.music.ui.utils.tvFocusRestorer

/**
 * One song the unified download sheet can act on, whatever it came from (a library row, a YouTube list item or
 * the song playing now).
 *
 * [metadata] is only for a song the library may not have yet (the one playing, an online result): it is inserted
 * before an offline download so the downloaded copy shows up in the library, exactly as the player always did.
 */
@Immutable
data class AuraDownloadItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val thumbnailUrl: String,
    /** A real music video exists for it (not an art-track): the only songs «Exportar a vídeo» applies to. */
    val isVideo: Boolean,
    val metadata: MediaMetadata? = null,
    /** Whether an OFFLINE download of this single song also fetches its companion video (what the player always did). */
    val downloadsCompanionVideo: Boolean = isVideo,
)

fun Song.toAuraDownloadItem(): AuraDownloadItem = AuraDownloadItem(
    id = id,
    title = song.title,
    artist = artists.joinToString(", ") { it.name },
    album = song.albumName.orEmpty(),
    thumbnailUrl = song.thumbnailUrl.orEmpty(),
    isVideo = song.isVideo,
)

fun SongItem.toAuraDownloadItem(): AuraDownloadItem = AuraDownloadItem(
    id = id,
    title = title,
    artist = artists.joinToString(", ") { it.name },
    album = album?.name.orEmpty(),
    thumbnailUrl = thumbnail,
    isVideo = isVideoSong,
)

fun MediaMetadata.toAuraDownloadItem(): AuraDownloadItem = AuraDownloadItem(
    id = id,
    title = title,
    artist = artists.joinToString(", ") { it.name },
    album = album?.title.orEmpty(),
    thumbnailUrl = thumbnailUrl.orEmpty(),
    isVideo = isVideoSong || !podcastVideoUrl.isNullOrEmpty(),
    metadata = this,
    // The player's own download only ever paired the companion video with a music-video SONG, never a podcast video.
    downloadsCompanionVideo = isVideoSong,
)

private enum class DownloadSheetStep { Format, Scope, Pick, ConfirmRemove }

/**
 * THE download button's sheet (owner 2026-10-19: *«que el botón de descargar esté unificado: que cuando toque
 * descargar aparezcan todos los tipos de descarga en un solo botón — offline, exportar a MP3, exportar a vídeo — y si
 * estoy en un álbum o playlist que pregunte si deseo seleccionar las que yo quiero o descargarlo todo; que no descargue
 * de golpe»*).
 *
 *  1. FORMAT — «Descargar sin conexión» · «Exportar a MP3» · «Exportar a vídeo». The last two only with «Exportar como
 *     MP3» on (the existing setting), and the video one only for what has a real music video.
 *  2. SCOPE — only for a list of more than one song: «Todas (N)» or «Elegir canciones…» (checkbox list).
 *  3. The work: offline downloads go to the download service; MP3 / video go to ONE export queue
 *     ([AudioExportService.startBatch]) that shows a single progress notification.
 *
 * A single song skips step 2. Every action this replaces still lives in the ⋮ menus (nothing is removed).
 *
 * @param offlineState `Download.STATE_*` of the whole set, so the offline row can offer to cancel / remove.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuraDownloadSheet(
    songs: List<AuraDownloadItem>,
    title: String,
    offlineState: Int,
    onDismiss: () -> Unit,
    /** Called when something was actually queued (offline or export), before [onDismiss]: lets a host menu close too. */
    onDone: () -> Unit = {},
    /** True while the live video of the playing song is on screen: an offline download of it waits for that to end. */
    deferOfflineWhileLiveVideo: Boolean = false,
) {
    // T18: opened from a TV page (an artist's songs), the sheet a TV menu opens (no glass, the flat grey of ui/tv/TvMenuHost.kt).
    if (iad1tya.echo.music.ui.tv.needsTvWindowSkin()) {
        iad1tya.echo.music.ui.tv.TvWindowSkin {
            AuraDownloadSheet(songs, title, offlineState, onDismiss, onDone, deferOfflineWhileLiveVideo)
        }
        return
    }
    val context = LocalContext.current
    val database = LocalDatabase.current
    val downloadUtil = iad1tya.echo.music.LocalDownloadUtil.current
    val (enableExportAsMp3) = rememberPreference(EnableExportAsMp3Key, true)
    val (exportDirectoryUri, onExportDirectoryUriChange) = rememberPreference(ExportDirectoryUriKey, "")
    val ensureMp3Folder = rememberMp3ExportFolderAccess(
        exportDirectoryUri = exportDirectoryUri,
        onExportDirectoryUriChange = onExportDirectoryUriChange,
    )

    val single = songs.size == 1
    // Row 505: what the download button tells about a song that is ALREADY downloaded, in any way, and which lists hold it.
    val (exportedSongIds) = rememberPreference(iad1tya.echo.music.constants.ExportedSongIdsKey, "")
    val (exportedVideoIds) = rememberPreference(iad1tya.echo.music.constants.ExportedVideoIdsKey, "")
    val listNames by remember(songs) {
        if (songs.size == 1) database.playlistNamesContaining(songs[0].id) else kotlinx.coroutines.flow.flowOf(emptyList<String>())
    }.collectAsState(initial = emptyList())
    val videoItems = remember(songs) { songs.filter { it.isVideo } }
    // Row 2414: a song of the user's cloud is saved as the file the cloud has, never as an MP3 of it.
    val cloudOnly = remember(songs) { songs.isNotEmpty() && songs.all { it.id.isCloudMediaId() } }
    // One song: probe its video for real, like the old chooser. A list: the songs flagged as video are the ones offered.
    val availability = rememberExportVideoAvailability(
        songId = if (single) songs[0].id else "",
        hasMusicVideo = single && songs[0].isVideo,
    )

    var step by remember { mutableStateOf(DownloadSheetStep.Format) }
    var chosen by remember { mutableStateOf(ExportFormat.Offline) }
    var picked by remember { mutableStateOf(emptySet<String>()) }

    fun scopeItems(format: ExportFormat): List<AuraDownloadItem> =
        if (format == ExportFormat.Video) videoItems else songs

    fun perform(format: ExportFormat, selection: List<AuraDownloadItem>) {
        if (selection.isEmpty()) {
            Toast.makeText(context, context.getString(R.string.playlist_download_empty), Toast.LENGTH_SHORT).show()
            onDismiss()
            return
        }
        // Row 1675: downloading or saving ONE song is a soft like; a whole album or list at once is not.
        iad1tya.echo.music.reco.SoftLikeLog.singleSong(selection.map { it.id })?.let { id ->
            val artist = selection.first().metadata?.artists?.firstOrNull()
            iad1tya.echo.music.reco.SoftLikeLog.record(context, id, iad1tya.echo.music.reco.SoftLikeLog.Source.DOWNLOAD, artist?.id, artist?.name)
        }
        when (format) {
            ExportFormat.Offline -> {
                selection.forEach { item ->
                    item.metadata?.let { meta -> database.transaction { insert(meta) } }
                    // Row 505: a song whose every byte is already in the listen cache is copied from there (no network,
                    // no second download); anything else is the normal enqueue, exactly as before.
                    downloadUtil.reuseListenCopyThen(item.id) {
                        enqueueSongDownloads(
                            context = context,
                            songId = item.id,
                            title = item.title,
                            // The companion video only for the single song, as the player always did; a whole list is audio.
                            isVideoSong = single && item.downloadsCompanionVideo,
                            deferWhileLiveVideo = single && deferOfflineWhileLiveVideo,
                        )
                    }
                }
                onDone()
                onDismiss()
            }

            ExportFormat.Mp3, ExportFormat.Video -> ensureMp3Folder { directoryUri ->
                AudioExportService.startBatch(
                    context.applicationContext,
                    selection.map { item ->
                        AudioExportTask(
                            songId = item.id,
                            title = item.title,
                            artist = item.artist,
                            album = item.album,
                            artworkUrl = item.thumbnailUrl,
                            targetDirectoryUri = directoryUri,
                            exportAsVideo = format == ExportFormat.Video,
                        )
                    },
                )
                if (selection.size > 1) {
                    Toast.makeText(
                        context,
                        context.resources.getQuantityString(R.plurals.export_batch_started, selection.size, selection.size),
                        Toast.LENGTH_LONG,
                    ).show()
                }
                onDone()
                onDismiss()
            }
        }
    }

    /** A format was tapped: a list asks «todas o elegir» first; a single song (or a list of one) just goes. */
    fun chooseFormat(format: ExportFormat) {
        chosen = format
        val pool = scopeItems(format)
        if (pool.size <= 1) {
            perform(format, pool)
        } else {
            step = DownloadSheetStep.Scope
        }
    }

    // OWNER 2026-10-19: with the player full screen this sheet was «transparente pero sin blur»: a Material sheet is its own
    // WINDOW and can never sample the app behind it, so its text sat on a see-through plate. The other floating windows are
    // in-window glass panels (a sibling of the haze source); this one is now too, exactly as the audio-output card does it.
    // Without the glass host (light ground, or opened from inside another dialog window) it stays the Material sheet.
    val skin = rememberAuraPanelSkin()
    val inWindowGlass = skin.darkGround && LocalOverlayHazeState.current != null && auraOverlayHostAvailable()

    val sheetBody: @Composable ColumnScope.() -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when (step) {
                DownloadSheetStep.Format -> {
                    SheetHeader(
                        title = stringResource(R.string.download_or_export_title),
                        subtitle = if (single) title else pluralStringResource(R.plurals.n_song, songs.size, songs.size) + " · " + title,
                    )
                    if (single) {
                        val id = songs[0].id
                        val modes = buildList {
                            if (offlineState == Download.STATE_COMPLETED) add(stringResource(R.string.download_mode_offline))
                            if (id in exportedSongIds.split(",")) add(stringResource(if (cloudOnly) R.string.export_cloud_original else R.string.download_mode_mp3))
                            if (id in exportedVideoIds.split(",")) add(stringResource(R.string.download_mode_video))
                        }
                        if (modes.isNotEmpty()) {
                            AlreadyDownloadedNotice(
                                modes = modes.joinToString(" · "),
                                lists = listNames,
                            )
                        }
                    }
                    when (offlineState) {
                        Download.STATE_COMPLETED -> DownloadSheetRow(
                            icon = AuraIcons.Downloaded,
                            title = stringResource(R.string.download_sheet_remove),
                            description = stringResource(R.string.download_sheet_remove_desc),
                            onClick = { ActionLog.tap(ActionId.DLSHEET_REMOVE); step = DownloadSheetStep.ConfirmRemove },
                        )

                        Download.STATE_DOWNLOADING, Download.STATE_QUEUED -> DownloadSheetRow(
                            icon = AuraIcons.Download,
                            title = stringResource(R.string.downloading),
                            description = stringResource(R.string.download_sheet_cancel_hint),
                            busy = true,
                            // Owner 2026-12-17: a tap no longer cancels at once; the next step says the state and asks.
                            onClick = { ActionLog.tap(ActionId.DLSHEET_CANCEL_DOWNLOAD); step = DownloadSheetStep.ConfirmRemove },
                        )

                        else -> DownloadSheetRow(
                            icon = AuraIcons.Download,
                            title = stringResource(R.string.download_offline_only),
                            description = stringResource(R.string.download_offline_only_desc),
                            onClick = { ActionLog.tap(ActionId.DLSHEET_OFFLINE); chooseFormat(ExportFormat.Offline) },
                        )
                    }
                    if (enableExportAsMp3) {
                        DownloadSheetRow(
                            icon = AuraIcons.Export,
                            title = stringResource(if (cloudOnly) R.string.export_cloud_original else R.string.export_as_mp3),
                            description = stringResource(if (cloudOnly) R.string.export_cloud_original_desc else R.string.export_as_mp3_desc),
                            onClick = { ActionLog.tap(ActionId.DLSHEET_MP3); chooseFormat(ExportFormat.Mp3) },
                        )
                        if (videoItems.isNotEmpty()) {
                            val videoDescription = when {
                                !single -> stringResource(R.string.download_sheet_video_count, videoItems.size)
                                availability.loading -> stringResource(R.string.export_video_probing)
                                availability.enabled -> stringResource(R.string.export_as_video_desc)
                                else -> stringResource(availability.messageRes ?: R.string.export_video_unavailable)
                            }
                            DownloadSheetRow(
                                icon = AuraIcons.Video,
                                title = stringResource(R.string.export_as_video),
                                description = videoDescription,
                                enabled = !single || availability.enabled,
                                busy = single && availability.loading,
                                onClick = { ActionLog.tap(ActionId.DLSHEET_VIDEO); chooseFormat(ExportFormat.Video) },
                            )
                        }
                    }
                }

                DownloadSheetStep.Scope -> {
                    val pool = scopeItems(chosen)
                    SheetHeader(title = formatTitle(chosen, cloudOnly), subtitle = title)
                    DownloadSheetRow(
                        icon = AuraIcons.Check,
                        title = stringResource(R.string.download_sheet_all, pool.size),
                        description = stringResource(R.string.download_sheet_all_desc),
                        onClick = { ActionLog.tap(ActionId.DLSHEET_ALL); perform(chosen, pool) },
                    )
                    DownloadSheetRow(
                        icon = AuraIcons.Music,
                        title = stringResource(R.string.download_sheet_pick),
                        description = stringResource(R.string.download_sheet_pick_desc),
                        onClick = {
                            ActionLog.tap(ActionId.DLSHEET_PICK)
                            // NOTHING pre-ticked (owner 2026-10-19: «ya me salen auto-seleccionadas todas, eso no me gusta»):
                            // every time the picker opens it starts empty; «Seleccionar todas» is one tap away.
                            picked = emptySet()
                            step = DownloadSheetStep.Pick
                        },
                    )
                    SheetBack { step = DownloadSheetStep.Format }
                }

                DownloadSheetStep.Pick -> {
                    val pool = scopeItems(chosen)
                    SheetHeader(title = formatTitle(chosen, cloudOnly), subtitle = title)
                    SelectAllBar(
                        allSelected = pool.isNotEmpty() && picked.size == pool.size,
                        selected = picked.size,
                        total = pool.size,
                        onToggle = { picked = if (picked.size == pool.size) emptySet() else pool.map { it.id }.toSet() },
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 340.dp).tvFocusRestorer()) {
                        items(pool, key = { it.id }) { item ->
                            PickRow(
                                label = item.title,
                                supporting = item.artist,
                                checked = item.id in picked,
                                onToggle = { picked = if (item.id in picked) picked - item.id else picked + item.id },
                            )
                        }
                    }
                    AuraDetailActionButton(
                        icon = AuraIcons.Download,
                        label = stringResource(R.string.download_sheet_start, picked.size),
                        accent = true,
                        onClick = { ActionLog.tap(ActionId.DLSHEET_START); if (picked.isNotEmpty()) perform(chosen, pool.filter { it.id in picked }) },
                        // Disabled look with 0 picked (the click is already a no-op then).
                        modifier = Modifier.fillMaxWidth().alpha(if (picked.isEmpty()) 0.4f else 1f),
                    )
                    SheetBack {
                        picked = emptySet()
                        step = DownloadSheetStep.Scope
                    }
                }

                DownloadSheetStep.ConfirmRemove -> {
                    // Owner 2026-12-17: say whether it is downloaded or still downloading, then «Cancelar descarga» (only what is
                    // still in progress) or «Eliminar de descargas» (all of it).
                    val choiceSongs = songs.map { it.id to (single && it.downloadsCompanionVideo) }
                    val counts = rememberDownloadChoiceCounts(songs.map { it.id })
                    SheetHeader(
                        title = stringResource(R.string.download_choice_title),
                        subtitle = downloadChoiceStatus(counts),
                    )
                    if (counts.inProgress > 0) {
                        AuraDetailActionButton(
                            icon = AuraIcons.Download,
                            label = stringResource(R.string.download_choice_cancel),
                            accent = false,
                            onClick = {
                                ActionLog.tap(ActionId.DLCHOICE_CANCEL_DOWNLOAD)
                                cancelInProgressDownloads(context, downloadUtil, choiceSongs)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (counts.completed > 0 || counts.inProgress > 0) {
                        AuraDetailActionButton(
                            icon = AuraIcons.Downloaded,
                            label = stringResource(R.string.download_choice_remove),
                            accent = true,
                            onClick = {
                                ActionLog.tap(ActionId.DLSHEET_REMOVE_CONFIRM)
                                removeAllDownloads(context, choiceSongs)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    SheetBack { step = DownloadSheetStep.Format }
                }
            }
        }
    }

    if (inWindowGlass) {
        AuraInWindowDialog(
            visible = true,
            onDismiss = onDismiss,
            center = false,
            fullHeight = false,
        ) { sheetBody() }
    } else {
        AuraModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) { sheetBody() }
    }
}

/**
 * Row 505 (owner 2026-10-29): «si vuelvo a tocar el botón de descarga, que la ventana diga que esta canción ya se encuentra
 * descargada —sin conexión, MP3 o vídeo— y en qué lista de reproducción está».
 */
@Composable
private fun AlreadyDownloadedNotice(modes: String, lists: List<String>) {
    val shape = RoundedCornerShape(AuraGlassCorner)
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AuraPalette.Teal.copy(alpha = 0.14f))
            .border(1.dp, AuraPalette.Teal.copy(alpha = 0.40f), shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        androidx.compose.material3.Icon(
            imageVector = AuraIcons.Downloaded,
            contentDescription = null,
            tint = AuraPalette.Teal,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.download_sheet_already_title),
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
            )
            Text(
                text = stringResource(R.string.download_sheet_already_modes, modes),
                style = AuraType.MiniArtist,
                color = AuraPalette.OnGroundMuted,
            )
            if (lists.isNotEmpty()) {
                val shown = lists.take(MAX_LISTS_SHOWN).joinToString(", ")
                Text(
                    text = if (lists.size > MAX_LISTS_SHOWN) {
                        stringResource(
                            R.string.download_sheet_in_lists_more, shown, lists.size - MAX_LISTS_SHOWN,
                        ).let { stringResource(R.string.download_sheet_in_lists, it) }
                    } else {
                        stringResource(R.string.download_sheet_in_lists, shown)
                    },
                    style = AuraType.MiniArtist,
                    color = AuraPalette.OnGroundMuted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

private const val MAX_LISTS_SHOWN = 4

@Composable
private fun formatTitle(format: ExportFormat, cloudOnly: Boolean): String = stringResource(
    when (format) {
        ExportFormat.Offline -> R.string.download_offline_only
        ExportFormat.Mp3 -> if (cloudOnly) R.string.export_cloud_original else R.string.export_as_mp3
        ExportFormat.Video -> R.string.export_as_video
    },
)

@Composable
internal fun SheetHeader(title: String, subtitle: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(text = title, style = AuraType.RowTitle, color = AuraPalette.OnGround, maxLines = 1, overflow = AuraDefaultOverflow)
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = AuraType.MiniArtist,
                color = AuraPalette.OnGroundMuted,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
        }
    }
}

@Composable
private fun SheetBack(onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(text = stringResource(R.string.download_sheet_back), color = AuraPalette.OnGroundMuted)
    }
}

@Composable
internal fun DownloadSheetRow(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    busy: Boolean = false,
) {
    val ink: Color = if (enabled) AuraPalette.OnGround else AuraPalette.OnGroundFaint
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            // Row 897: the TV remote's ring (the sheet is an AuraTvFocusScope).
            .auraTvRing(RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(AuraPalette.SurfaceFill)
            .border(1.dp, AuraPalette.SurfaceLine, RoundedCornerShape(16.dp))
            .auraClickableInternal(onClick = onClick, enabled = enabled, contentDescription = title)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(40.dp).clip(CircleShape).background(AuraPalette.SurfaceLine),
        ) {
            AuraIconGlyph(icon = icon, contentDescription = null, size = 20.dp, tint = ink)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = AuraType.MenuLabel, color = ink, maxLines = 1, overflow = AuraDefaultOverflow)
            Text(
                text = description,
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundFaint,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
        }
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AuraPalette.Teal)
        } else {
            AuraIconGlyph(icon = AuraIcons.ChevronRight, contentDescription = null, size = 18.dp, tint = AuraPalette.OnGroundFaint)
        }
    }
}

/**
 * The «select all» control of the picker: a real button (not a checkbox row) whose label flips between «Seleccionar todas» and
 * «Quitar selección», with the running count («3 de 12») on its right.
 */
@Composable
private fun SelectAllBar(allSelected: Boolean, selected: Int, total: Int, onToggle: () -> Unit) {
    val label = stringResource(if (allSelected) R.string.download_sheet_select_none else R.string.download_sheet_select_all)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .auraTvRing(RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(AuraPalette.SurfaceFill)
            .border(1.dp, AuraPalette.SurfaceLine, RoundedCornerShape(14.dp))
            .auraClickableInternal(onClick = { ActionLog.tap(ActionId.DLSHEET_SONG); onToggle() }, contentDescription = label)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            style = AuraType.MenuLabel,
            color = AuraPalette.Teal,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.download_sheet_selected_count, selected, total),
            style = AuraType.MiniArtist,
            color = AuraPalette.OnGroundMuted,
        )
    }
}

@Composable
private fun PickRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
    supporting: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .auraTvRing(RoundedCornerShape(10.dp))
            .clip(RoundedCornerShape(10.dp))
            .auraClickableInternal(onClick = { ActionLog.tap(ActionId.DLSHEET_SELECT_ALL); onToggle() }, contentDescription = label)
            .padding(vertical = 2.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Spacer(Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = AuraType.RowSubtitle, color = AuraPalette.OnGround, maxLines = 1, overflow = AuraDefaultOverflow)
            if (!supporting.isNullOrBlank()) {
                Text(text = supporting, style = AuraType.MiniArtist, color = AuraPalette.OnGroundMuted, maxLines = 1, overflow = AuraDefaultOverflow)
            }
        }
    }
}
