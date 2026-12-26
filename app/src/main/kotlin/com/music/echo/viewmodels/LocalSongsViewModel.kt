/*
 * ArchiveTune (2026)
 * © Chartreux Westia — github.com/koiverse
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package iad1tya.echo.music.viewmodels

import iad1tya.echo.music.db.getSongsByIdsFlowChunked
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.constants.ExportedVideoIdsKey
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.SongSortDescendingKey
import iad1tya.echo.music.constants.SongSortType
import iad1tya.echo.music.constants.SongSortTypeKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.dislike.withoutNotRecommended
import iad1tya.echo.music.extensions.filterExplicit
import iad1tya.echo.music.extensions.toEnum
import iad1tya.echo.music.R
import iad1tya.echo.music.cloud.isCloudSongId
import iad1tya.echo.music.localmedia.LocalLibraryAutoScan
import iad1tya.echo.music.localmedia.LocalScanFailedException
import iad1tya.echo.music.localmedia.LocalSongScanConfig
import iad1tya.echo.music.localmedia.LocalSongScanSummary
import iad1tya.echo.music.localmedia.LocalSongScanner
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.reportException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LocalSongsViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    database: MusicDatabase,
    private val localSongScanner: LocalSongScanner,
    private val localLibraryAutoScan: LocalLibraryAutoScan,
) : ViewModel() {
    private val _scanState = MutableStateFlow(LocalSongsScanState())
    val scanState = _scanState.asStateFlow()

    // Row 583 (owner 2026-10-31: «videos importados… están apartados en Local y ahí está lo que ya está en otro lado»): a scanned VIDEO file is
    // registered under Biblioteca ▸ «Vídeos exportados» by the scanner itself, so listing it here too showed the same file twice. Local keeps
    // the audio; the videos stay one tap away in their own shortcut.
    // Row 891: cloud songs share isLocal = 1; Local stays what is on the phone (the scan's count matches it, row 855).
    val songs = database.localSongs().map { list -> list.filterNot { it.song.isVideo } }.map { list -> list.filterNot { it.id.isCloudSongId() } }
        .withoutNotRecommended { hides(it) }
        .stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList(),
    )

    /** Row 879: song id -> position in its album (disc, then track), for the «by album» sort. */
    val albumPositions = database.localSongAlbumMaps().map { maps -> maps.associate { it.songId to it.index } }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyMap(),
    )

    /**
     * MP4 social exports shown as Biblioteca ▸ Local ▸ Vídeos.
     * Ids come from [ExportedVideoIdsKey]; order follows the export list / song sort prefs.
     */
    val exportedVideos =
        context.dataStore.data
            .map {
                Triple(
                    it[SongSortTypeKey].toEnum(SongSortType.CREATE_DATE) to (it[SongSortDescendingKey] ?: true),
                    it[HideExplicitKey] ?: false,
                    it[ExportedVideoIdsKey] ?: "",
                )
            }
            .distinctUntilChanged()
            .flatMapLatest { (sortDesc, hideExplicit, exportedVideoIds) ->
                val (sortType, descending) = sortDesc
                val ids = exportedVideoIds.split(",").filter { it.isNotBlank() }
                if (ids.isEmpty()) return@flatMapLatest flowOf(emptyList<Song>())
                database.getSongsByIdsFlowChunked(ids).map {
                    it.filterExplicit(hideExplicit).sortedAsExported(ids, sortType, descending)
                }
            }
            .withoutNotRecommended { hides(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * [removeMissing]: only after the user confirmed removing the local songs no longer on the phone (row 694).
     * [fullRescan]: the user asked to read every file again (row 881); otherwise unchanged files are not reopened.
     */
    fun scanDevice(
        scanConfig: LocalSongScanConfig = LocalSongScanConfig(),
        removeMissing: Boolean = false,
        fullRescan: Boolean = false,
    ) {
        if (_scanState.value.isScanning) return
        viewModelScope.launch(Dispatchers.IO) {
            _scanState.value = _scanState.value.copy(isScanning = true, errorMessage = null)
            runCatching { localSongScanner.scanDevice(scanConfig, removeMissing, fullRescan) }
                .onSuccess { summary ->
                    // Row 881: from the first successful scan on, the library follows MediaStore changes.
                    localLibraryAutoScan.ensureStarted()
                    _scanState.value = LocalSongsScanState(
                        isScanning = false,
                        lastSummary = summary,
                        errorMessage = null,
                        missingSongs = summary.keptMissing,
                    )
                }
                .onFailure { error ->
                    reportException(error)
                    _scanState.value = _scanState.value.copy(
                        isScanning = false,
                        // Row 694: a refused scan deleted nothing; say so instead of an untranslated exception message.
                        errorMessage = when (error) {
                            is LocalScanFailedException -> when {
                                error.missingPermission -> context.getString(R.string.local_songs_scan_no_permission)
                                error.keptSongs > 0 -> context.getString(R.string.local_songs_scan_empty_kept, error.keptSongs)
                                else -> context.getString(R.string.local_songs_scan_nothing_removed)
                            }
                            else -> error.message
                        },
                        missingSongs = (error as? LocalScanFailedException)?.keptSongs ?: 0,
                    )
                }
        }
    }
}

data class LocalSongsScanState(
    val isScanning: Boolean = false,
    val lastSummary: LocalSongScanSummary? = null,
    val errorMessage: String? = null,
    /** Local songs the last scan did not see but kept (row 694); > 0 offers the confirmed removal. */
    val missingSongs: Int = 0,
)
