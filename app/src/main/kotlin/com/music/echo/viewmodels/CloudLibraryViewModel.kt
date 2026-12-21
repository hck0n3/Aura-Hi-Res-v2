package iad1tya.echo.music.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import iad1tya.echo.music.cloud.CloudLibraryIndexer
import iad1tya.echo.music.cloud.CloudLibraryPage
import iad1tya.echo.music.cloud.CloudLibraryStats
import iad1tya.echo.music.cloud.CloudLogLabel
import iad1tya.echo.music.cloud.CloudRepository
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.di.ApplicationScope
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Registry row 1212 — Biblioteca ▸ «Nube». The songs come from the library itself (the rows the cloud index wrote, row 891),
 * so the page follows every index, wherever it was started. «Sincronizar» runs the SAME index as «Actualizar música de la
 * nube» in Ajustes ▸ Nube, only when the user asks (no timer, no polling, nothing on opening: battery rule 7); it belongs
 * to the app, so leaving the page never stops it half-way.
 */
@HiltViewModel
class CloudLibraryViewModel @Inject constructor(
    database: MusicDatabase,
    private val repository: CloudRepository,
    private val indexer: CloudLibraryIndexer,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    /** What the last «Sincronizar» did ([songs] in the cloud library, [complete] = every chosen folder read). */
    data class SyncResult(val songs: Int, val complete: Boolean)

    data class Ui(
        /** null while reading; false: nothing chosen yet, the page sends to Ajustes ▸ Nube. */
        val hasFolders: Boolean? = null,
        val syncing: Boolean = false,
        val result: SyncResult? = null,
        val failed: Boolean = false,
        /** Owner 2026-12-21: the cloud library's numbers, from the index on disk (no network). null while reading. */
        val stats: CloudLibraryStats? = null,
    )

    /** null while loading (the page draws nothing yet, as the other collections). */
    val songs: StateFlow<List<Song>?> = database.localSongs()
        .map { rows -> CloudLibraryPage.songsOf(rows, { it.id }, { it.song.title }) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    /** Where a running import is (step, folders, songs, titles read): counts only. */
    val progress: StateFlow<CloudLibraryIndexer.Progress?> = indexer.progress

    private var work: Deferred<CloudLibraryIndexer.Summary>? = null

    private fun busy() = indexer.running.value || work?.isActive == true

    init {
        // An index started elsewhere (Ajustes ▸ Nube, the once-a-day one at start) shows here as running too.
        viewModelScope.launch {
            indexer.running.collect { running ->
                _ui.update { it.copy(syncing = busy()) }
                if (!running) _ui.update { it.copy(stats = repository.libraryStats()) }
            }
        }
    }

    /** Called when the page shows: the folders may have been chosen in Ajustes ▸ Nube meanwhile. A file read, no network. */
    fun loadFolders() {
        viewModelScope.launch {
            val hasFolders = CloudLibraryPage.hasFolders(repository.chosenFolders())
            _ui.update { it.copy(hasFolders = hasFolders) }
        }
    }

    /** «Sincronizar» / pull to refresh. */
    fun sync() {
        if (_ui.value.syncing) return
        _ui.update { it.copy(syncing = true, failed = false) }
        val job = appScope.async { indexer.index(CloudLibraryIndexer.Trigger.USER) }
        work = job
        viewModelScope.launch {
            try {
                val summary = job.await()
                _ui.update { it.copy(syncing = busy(), result = SyncResult(summary.songs, summary.complete)) }
            } catch (e: CancellationException) {
                if (job.isCancelled) _ui.update { it.copy(syncing = busy()) }
                throw e
            } catch (e: Throwable) {
                // A stable label only (rule 4: never a folder, an account or rclone's text).
                Timber.tag("Cloud").w("cloud: library sync failed (%s)", CloudLogLabel.of(e))
                _ui.update { it.copy(syncing = busy(), failed = true) }
            }
        }
    }
}
