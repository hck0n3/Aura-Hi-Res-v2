package iad1tya.echo.music.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import iad1tya.echo.music.cloud.CloudAccountStatus
import iad1tya.echo.music.cloud.CloudEntry
import iad1tya.echo.music.cloud.CloudFailure
import iad1tya.echo.music.cloud.CloudIndexPolicy
import iad1tya.echo.music.cloud.CloudLibraryIndexer
import iad1tya.echo.music.cloud.CloudLibraryStats
import iad1tya.echo.music.cloud.CloudLogLabel
import iad1tya.echo.music.cloud.CloudLoginEvent
import iad1tya.echo.music.cloud.CloudLoginMachine
import iad1tya.echo.music.cloud.CloudLoginPolicy
import iad1tya.echo.music.cloud.CloudLoginState
import iad1tya.echo.music.cloud.CloudProvider
import iad1tya.echo.music.cloud.CloudRepository
import iad1tya.echo.music.di.ApplicationScope
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Registry row 890 — Ajustes ▸ Cuentas y sincronización ▸ «Nube (OneDrive y Dropbox)». Lives as long as the page: leaving
 * it cancels a sign-in in progress (the repository then stops rclone's webserver and removes the half-made account).
 */
@HiltViewModel
class CloudAccountsViewModel @Inject constructor(
    private val repository: CloudRepository,
    private val indexer: CloudLibraryIndexer,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    /**
     * Row 891: «Elegir carpetas de música» of one account. [folders] null while listing; [chosen] the folders ticked so
     * far (saved only with «Guardar»). Only folders are listed, at most [CloudIndexPolicy.FOLDER_BROWSER_LIMIT].
     */
    data class FolderBrowser(
        val provider: CloudProvider,
        val path: String,
        val folders: List<CloudEntry>? = null,
        val truncated: Boolean = false,
        val failed: Boolean = false,
        val chosen: Set<String> = emptySet(),
    )

    /** Row 891: what the last «Actualizar» did ([songs] in the cloud library, [complete] = every chosen folder read). */
    data class IndexResult(val songs: Int, val complete: Boolean)

    data class Ui(
        /** null while checking. */
        val available: Boolean? = null,
        val loading: Boolean = true,
        /** Accounts rclone has, with what a listing of their root said. */
        val accounts: Map<CloudProvider, CloudAccountStatus> = emptyMap(),
        val login: CloudLoginState = CloudLoginState.Idle,
        /** A refresh or a disconnect that did not work. */
        val problem: CloudFailure? = null,
        /** Row 891: the folders chosen per account. */
        val folders: Map<CloudProvider, List<String>> = emptyMap(),
        val browser: FolderBrowser? = null,
        val indexing: Boolean = false,
        val indexResult: IndexResult? = null,
        val indexFailed: Boolean = false,
        /** Owner 2026-12-21: the cloud library's numbers, from the index on disk (no network). null while reading. */
        val stats: CloudLibraryStats? = null,
    )

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    /** Where a running import is (step, folders, songs, titles read): counts only. */
    val progress: StateFlow<CloudLibraryIndexer.Progress?> = indexer.progress

    private var loginJob: Job? = null

    /** Row 891: the save and index started from this page; it runs in the app's scope, so leaving the page never cancels it. */
    private var indexWork: Deferred<CloudLibraryIndexer.Summary>? = null

    private fun indexBusy() = indexer.running.value || indexWork?.isActive == true

    init {
        refresh()
        viewModelScope.launch { loadFolders() }
        // An index that outlived an earlier visit to this page (or the automatic one) still shows as running.
        viewModelScope.launch {
            indexer.running.collect { running ->
                _ui.update { it.copy(indexing = indexBusy()) }
                // The numbers follow every import, wherever it was started (a file read, no network).
                if (!running) loadStats()
            }
        }
    }

    private suspend fun loadStats() {
        val stats = repository.libraryStats()
        _ui.update { it.copy(stats = stats) }
    }

    private suspend fun loadFolders() {
        val folders = repository.chosenFolders()
        _ui.update { ui -> ui.copy(folders = CloudProvider.entries.associateWith { folders[it.remoteName].orEmpty() }) }
    }

    /** Row 891: opens the folder browser of [provider] at the top of the account, with what is chosen ticked. */
    fun openFolders(provider: CloudProvider) {
        _ui.update { it.copy(browser = FolderBrowser(provider, "", chosen = it.folders[provider].orEmpty().toSet())) }
        browse("")
    }

    /** Lists the folders inside [path] (one `operations/list`, folders only, bounded). */
    fun browse(path: String) {
        val browser = _ui.value.browser ?: return
        _ui.update { it.copy(browser = browser.copy(path = path, folders = null, failed = false, truncated = false)) }
        viewModelScope.launch {
            val listed = try {
                repository.list(browser.provider.remoteName, path).filter(CloudEntry::isDir).sortedBy { it.name.lowercase() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Row 1166: a stable label only (rule 4: never the folder, the account or rclone's text).
                Timber.tag("Cloud").w("cloud: %s folder listing failed (%s)", browser.provider.label, CloudLogLabel.of(e))
                null
            }
            _ui.update { ui ->
                val current = ui.browser?.takeIf { it.provider == browser.provider && it.path == path } ?: return@update ui
                ui.copy(
                    browser = current.copy(
                        folders = listed?.take(CloudIndexPolicy.FOLDER_BROWSER_LIMIT).orEmpty(),
                        truncated = (listed?.size ?: 0) > CloudIndexPolicy.FOLDER_BROWSER_LIMIT,
                        failed = listed == null,
                    ),
                )
            }
        }
    }

    fun browseUp() {
        val path = _ui.value.browser?.path ?: return
        if (path.isNotEmpty()) browse(path.substringBeforeLast('/', missingDelimiterValue = ""))
    }

    fun toggleFolder(path: String) {
        _ui.update { ui ->
            val b = ui.browser ?: return@update ui
            ui.copy(browser = b.copy(chosen = if (path in b.chosen) b.chosen - path else b.chosen + path))
        }
    }

    fun closeFolders() {
        _ui.update { it.copy(browser = null) }
    }

    /** «Guardar»: the choice is saved and the library is indexed right away (row 891: after choosing folders). */
    fun saveFolders() {
        val browser = _ui.value.browser ?: return
        val chosen = CloudIndexPolicy.outermost(browser.chosen)
        _ui.update { it.copy(browser = null, folders = it.folders + (browser.provider to chosen)) }
        index(CloudLibraryIndexer.Trigger.FOLDERS_CHOSEN) { repository.saveFolders(browser.provider, chosen) }
    }

    /** «Actualizar música de la nube». */
    fun indexNow() {
        index(CloudLibraryIndexer.Trigger.USER)
    }

    /**
     * Row 891: the work ([before], then the index) belongs to the app, not to this page — backing out of Ajustes ▸ Nube
     * while it runs still saves the folders and writes the songs. This page only waits for the result to show it.
     */
    private fun index(trigger: CloudLibraryIndexer.Trigger, before: suspend () -> Unit = {}) {
        if (_ui.value.indexing && trigger != CloudLibraryIndexer.Trigger.FOLDERS_CHOSEN) return
        _ui.update { it.copy(indexing = true, indexFailed = false) }
        val work = appScope.async {
            before()
            indexer.index(trigger)
        }
        indexWork = work
        viewModelScope.launch {
            try {
                val summary = work.await()
                _ui.update { it.copy(indexing = indexBusy(), indexResult = IndexResult(summary.songs, summary.complete)) }
            } catch (e: CancellationException) {
                if (work.isCancelled) _ui.update { it.copy(indexing = indexBusy()) }
                throw e
            } catch (e: Throwable) {
                Timber.tag("Cloud").w("cloud: index %s failed (%s)", trigger.name, CloudLogLabel.of(e))
                _ui.update { it.copy(indexing = indexBusy(), indexFailed = true) }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val available = repository.isAvailable()
            _ui.update { it.copy(available = available, loading = available, problem = null) }
            if (!available) return@launch
            try {
                val accounts = repository.listRemotes()
                    .mapNotNull(CloudProvider::ofRemote)
                    .associateWith { CloudLoginPolicy.statusOf(repository.check(it)) }
                _ui.update { it.copy(loading = false, accounts = accounts) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Owner 2026-12-02: «cuando intento conectar OneDrive y Dropbox me dice algo falló» — this generic error left no
                // trace in the shared log. A stable label only (CloudLogLabel; rule 4: never a path, account or response).
                Timber.tag("Cloud").w("cloud: account listing failed (%s)", CloudLogLabel.of(e))
                _ui.update { it.copy(loading = false, problem = CloudFailure.OTHER) }
            }
        }
    }

    fun connect(provider: CloudProvider) {
        if (_ui.value.login.busy) return
        loginJob = viewModelScope.launch {
            // After a cancel, a reply already in flight must not overwrite «cancelled».
            val end = repository.connect(provider) { state -> if (isActive) _ui.update { it.copy(login = state) } }
            if (end is CloudLoginState.Connected) refresh()
        }
    }

    /** «Cancelar», or the page left: the sign-in stops and is shown as cancelled. */
    fun cancelLogin() {
        val job = loginJob ?: return
        if (!_ui.value.login.busy) return
        job.cancel()
        _ui.update { it.copy(login = CloudLoginMachine.reduce(it.login, CloudLoginEvent.Cancel)) }
    }

    fun dismissLogin() {
        if (!_ui.value.login.busy) _ui.update { it.copy(login = CloudLoginState.Idle) }
    }

    fun disconnect(provider: CloudProvider) {
        viewModelScope.launch {
            try {
                repository.disconnect(provider)
                _ui.update { it.copy(accounts = it.accounts - provider, login = CloudLoginState.Idle) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _ui.update { it.copy(problem = CloudFailure.OTHER) }
            }
        }
    }
}
