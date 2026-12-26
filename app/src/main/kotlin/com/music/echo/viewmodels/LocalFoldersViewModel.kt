package iad1tya.echo.music.viewmodels

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.cloud.isCloudSongId
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.dislike.withoutNotRecommended
import iad1tya.echo.music.localmedia.LocalFolderTree
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/**
 * Owner 2026-12-21 («navegar la música del móvil por carpetas»): Local's songs with the folder each one is in. The folders
 * are read from MediaStore (or the picked folder's document id) when the view opens; the library and the scan are not changed.
 */
@HiltViewModel
class LocalFoldersViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    database: MusicDatabase,
) : ViewModel() {

    data class State(val loading: Boolean, val songs: Map<String, Song>, val tree: LocalFolderTree)

    // The same songs as LocalSongsViewModel.songs: no exported videos (row 583), no cloud songs (row 891).
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val state = database.localSongs()
        .map { list -> list.filterNot { it.song.isVideo || it.id.isCloudSongId() } }
        .withoutNotRecommended { hides(it) }
        .distinctUntilChanged()
        .mapLatest { songs ->
            val folders = withContext(Dispatchers.IO) { runCatching { folderOf(songs.map { it.id }) }.getOrDefault(emptyMap()) }
            State(loading = false, songs = songs.associateBy { it.id }, tree = LocalFolderTree(folders))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), State(true, emptyMap(), LocalFolderTree(emptyMap())))

    private fun folderOf(ids: List<String>): Map<String, String> {
        val out = HashMap<String, String>()
        val mediaStoreIds = HashMap<Long, String>()
        for (id in ids) {
            val uri = runCatching { Uri.parse(id) }.getOrNull() ?: continue
            if (uri.authority == MediaStore.AUTHORITY) {
                uri.lastPathSegment?.toLongOrNull()?.let { mediaStoreIds[it] = id }
            } else if (runCatching { DocumentsContract.isDocumentUri(context, uri) }.getOrDefault(false)) {
                LocalFolderTree.fromDocumentId(runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull())?.let { out[id] = it }
            }
        }
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(MediaStore.MediaColumns.RELATIVE_PATH)
            @Suppress("DEPRECATION") add(MediaStore.MediaColumns.DATA)
        }.toTypedArray()
        mediaStoreIds.keys.chunked(500).forEach { chunk ->
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Audio.Media._ID} IN (${chunk.joinToString(",")})",
                null,
                null,
            )?.use { c ->
                val idIndex = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val relIndex = c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                @Suppress("DEPRECATION") val dataIndex = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                while (c.moveToNext()) {
                    val songId = mediaStoreIds[c.getLong(idIndex)] ?: continue
                    val rel = if (relIndex >= 0) c.getString(relIndex) else null
                    val data = if (dataIndex >= 0) c.getString(dataIndex) else null
                    LocalFolderTree.normalize(rel, data)?.let { out[songId] = it }
                }
            }
        }
        return out
    }
}
