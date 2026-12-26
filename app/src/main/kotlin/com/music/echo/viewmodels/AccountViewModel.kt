

package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.YTItem
import com.music.innertube.models.filterYoutubeShorts
import com.music.innertube.utils.completed
import iad1tya.echo.music.constants.HideYoutubeShortsKey
import iad1tya.echo.music.dislike.NotRecommended
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class AccountContentType {
    PLAYLISTS, ALBUMS, ARTISTS
}

@HiltViewModel
class AccountViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val allPlaylists = MutableStateFlow<List<PlaylistItem>?>(null)
    private val allAlbums = MutableStateFlow<List<AlbumItem>?>(null)
    private val allArtists = MutableStateFlow<List<ArtistItem>?>(null)

    val playlists = allPlaylists.shown()
    val albums = allAlbums.shown()
    val artists = allArtists.shown()

    
    val selectedContentType = MutableStateFlow(AccountContentType.PLAYLISTS)

    /** Without what is marked «No recomendar» (owner 2026-12-26). */
    private fun <T : YTItem> Flow<List<T>?>.shown(): StateFlow<List<T>?> =
        combine(NotRecommended.live) { items, hidden -> items?.let { list -> hidden.without(list) { hides(it) } } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private suspend fun loadPlaylists() {
        val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
        YouTube.library("FEmusic_liked_playlists").completed().onSuccess {
            allPlaylists.value = it.items.filterIsInstance<PlaylistItem>()
                .filterNot { it.id == "SE" }
                .filterYoutubeShorts(hideYoutubeShorts)
        }.onFailure {
            reportException(it)
        }
    }

    init {
        viewModelScope.launch {
            loadPlaylists()
            YouTube.library("FEmusic_liked_albums").completed().onSuccess {
                allAlbums.value = it.items.filterIsInstance<AlbumItem>()
            }.onFailure {
                reportException(it)
            }
            YouTube.library("FEmusic_library_corpus_artists").completed().onSuccess {
                allArtists.value = it.items.filterIsInstance<ArtistItem>().map { artist ->
                    artist.copy(
                        thumbnail = artist.thumbnail?.resize(1200, 1200)
                    )
                }
            }.onFailure {
                reportException(it)
            }
        }

        
        viewModelScope.launch(Dispatchers.IO) {
            context.dataStore.data
                .map { it[HideYoutubeShortsKey] ?: false }
                .distinctUntilChanged()
                .collect {
                    if (allPlaylists.value != null) {
                        loadPlaylists()
                    }
                }
        }
    }

    fun setSelectedContentType(contentType: AccountContentType) {
        selectedContentType.value = contentType
    }
}
