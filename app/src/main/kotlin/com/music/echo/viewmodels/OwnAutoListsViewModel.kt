package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.cloud.isCloudSongId
import iad1tya.echo.music.constants.OwnAutoListsKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.dislike.withoutNotRecommended
import iad1tya.echo.music.localmedia.AutoList
import iad1tya.echo.music.localmedia.AutoLists
import iad1tya.echo.music.localmedia.AutoRule
import iad1tya.echo.music.localmedia.OwnTrack
import iad1tya.echo.music.localmedia.SupportedLocalAudio
import iad1tya.echo.music.localmedia.ownNow
import iad1tya.echo.music.localmedia.phoneSongFacts
import iad1tya.echo.music.localmedia.songsRuledBy
import iad1tya.echo.music.localmedia.toOwnTrack
import iad1tya.echo.music.utils.dataStore
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Row 2324: the lists that fill themselves, of the phone's songs or of the cloud's ([source], the page's own). */
@HiltViewModel
class OwnAutoListsViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    database: MusicDatabase,
    savedState: SavedStateHandle,
) : ViewModel() {
    val source: String = savedState["source"] ?: LOCAL

    /** The list this page shows; null for a new one, and on the page of all of them. */
    val listId: String? = savedState.get<String>("id")?.takeIf { it != NEW }

    /** [songs] in the order of the page (by title), [tracks] the same ones as the rules see them. */
    class Music(val songs: Map<String, Song>, val tracks: List<OwnTrack>) {
        val genres = tracks.flatMap { it.genres }.distinctBy { it.id }.sortedBy { it.name.lowercase() }
        val artists = tracks.flatMap { it.artists }.distinctBy { it.id }.sortedBy { it.name.lowercase() }
        val formats = tracks.groupingBy { it.format }.eachCount().filterKeys { it != "?" }.entries.sortedByDescending { it.value }.map { it.key }
        val decades = tracks.mapNotNull { it.year }.filter { it in 1900..2100 }.map { it / 10 * 10 }.distinct().sortedDescending()

        fun ruledBy(rules: List<AutoRule>): List<Song> = songsRuledBy(tracks, rules, ownNow()).mapNotNull { songs[it.id] }
    }

    val music = combine(
        database.localSongs().distinctUntilChanged().withoutNotRecommended { hides(it) },
        database.ownSongPlays().distinctUntilChanged(),
        if (source == LOCAL) flowOf(Unit).map { runCatching { phoneSongFacts(context) }.getOrDefault(emptyMap()) } else flowOf(emptyMap()),
    ) { all, plays, facts ->
        val mine = all.filter {
            !it.song.isVideo && it.id.isCloudSongId() == (source != LOCAL) && (source != LOCAL || SupportedLocalAudio.isSupportedMimeType(it.format?.mimeType))
        }
        val played = plays.associateBy { it.id }
        Music(mine.associateBy { it.id }, mine.map { it.toOwnTrack(facts[it.id], played[it.id]) })
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Null until they are read. */
    val lists = context.dataStore.data.map { prefs -> prefs[OwnAutoListsKey] }.distinctUntilChanged()
        .map { stored -> AutoLists.read(stored).filter { it.source == source } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // The page is left as soon as these are asked for: they end all the same.
    fun save(title: String, rules: List<AutoRule>) {
        val list = AutoList(listId ?: java.util.UUID.randomUUID().toString(), source, title.trim(), rules)
        viewModelScope.launch(NonCancellable) { context.dataStore.edit { it[OwnAutoListsKey] = AutoLists.with(it[OwnAutoListsKey], list) } }
    }

    fun delete() {
        val id = listId ?: return
        viewModelScope.launch(NonCancellable) { context.dataStore.edit { it[OwnAutoListsKey] = AutoLists.without(it[OwnAutoListsKey], id) } }
    }

    companion object {
        const val LOCAL = "local"
        const val CLOUD = "cloud"
        const val NEW = "new"
    }
}
