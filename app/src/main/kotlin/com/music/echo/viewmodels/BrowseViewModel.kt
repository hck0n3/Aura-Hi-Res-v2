

package iad1tya.echo.music.viewmodels
 
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.YTItem
import iad1tya.echo.music.dislike.withoutNotRecommended
import iad1tya.echo.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BrowseViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle
) : ViewModel() {
    private val browseId: String? = savedStateHandle.get<String>("browseId")
 
    val items = MutableStateFlow<List<YTItem>?>(emptyList())
    val title = MutableStateFlow<String?>("")
 
    init {
        viewModelScope.launch {
            browseId?.let {
                YouTube.browse(browseId, null).onSuccess { result ->
                    
                    title.value = result.title
 
                    
                    val allItems = result.items.flatMap { it.items }
                    // Owner 2026-12-15: a song known to be unavailable (or greyed out by YouTube Music) is not shown.
                    items.value = iad1tya.echo.music.utils.UnavailableSongs.playableOnly(allItems)
                        .withoutNotRecommended { hides(it) }
                }.onFailure {
                    reportException(it)
                }
            }
        }
    }
}
