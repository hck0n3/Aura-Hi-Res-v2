

package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.pages.BrowseResult
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.HideYoutubeShortsKey
import iad1tya.echo.music.dislike.withoutNotRecommended
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class YouTubeBrowseViewModel
@Inject
constructor(
    @ApplicationContext val context: Context,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    val browseId = savedStateHandle.get<String>("browseId")!!
    val params = savedStateHandle.get<String>("params")

    val result = MutableStateFlow<BrowseResult?>(null)

    /** The last load failed and nothing is shown: the page offers «Reintentar» instead of loading for ever. */
    val failed = MutableStateFlow(false)

    private fun load() {
        // Audit phase 2 (2026-12-17): dataStore.get blocks; off the main thread.
        viewModelScope.launch(Dispatchers.IO) {
            failed.value = false
            val hideExplicit = context.dataStore.get(HideExplicitKey, false)
            val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
            val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
            YouTube
                .browse(browseId, params)
                .onSuccess {
                    result.value = it
                        .filterExplicit(hideExplicit)
                        .filterVideoSongs(hideVideoSongs)
                        .filterYoutubeShorts(hideYoutubeShorts)
                        // Owner 2026-12-15: a song known to be unavailable (or greyed out by YouTube Music) is not shown.
                        .let { r -> r.copy(items = r.items.mapNotNull { section -> if (section.items.isEmpty()) section else section.copy(items = iad1tya.echo.music.utils.UnavailableSongs.playableOnly(section.items).withoutNotRecommended { hides(it) }).takeIf { it.items.isNotEmpty() } }) }
                }.onFailure {
                    reportException(it)
                    failed.value = true
                }
        }
    }

    fun retry() = load()

    init {
        load()
    }
}
