package iad1tya.echo.music.dislike

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.Artist
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.releaseradar.dislikedArtistNames
import iad1tya.echo.music.utils.LibraryPin
import iad1tya.echo.music.utils.LibraryPinKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn

/**
 * Owner 2026-12-26: what is marked «No recomendar» (an artist, an album, a playlist) leaves every list, also the user's own;
 * only a search on purpose still finds it. Display and queue only: no row is deleted, so undoing it in Ajustes ▸ Ocultos brings
 * everything back. A song under «No me gusta» is not part of this.
 */
class NotRecommended(
    private val artists: Set<String> = emptySet(),
    /** Lowercased ([dislikedArtistNames]): for an artist with no channel id, as one from the phone's own files. */
    private val artistNames: Set<String> = emptySet(),
    private val albums: Set<String> = emptySet(),
    private val playlists: Set<String> = emptySet(),
) {
    val isEmpty: Boolean get() = artists.isEmpty() && albums.isEmpty() && playlists.isEmpty()

    fun hidesArtist(id: String?, name: String?): Boolean =
        (id != null && id in artists) ||
            (id?.startsWith("UC") != true && name != null && name.trim().lowercase() in artistNames)

    fun hidesAlbum(id: String?): Boolean = id != null && id in albums

    fun hidesPlaylist(id: String?): Boolean = id != null && id in playlists

    fun hides(song: Song): Boolean =
        song.artists.any { hidesArtist(it.id, it.name) } || hidesAlbum(song.album?.id ?: song.song.albumId)

    fun hides(album: Album): Boolean = album.id in albums || album.artists.any { hidesArtist(it.id, it.name) }

    fun hides(artist: Artist): Boolean = hidesArtist(artist.id, artist.artist.name)

    fun hides(playlist: Playlist): Boolean = hidesPlaylist(playlist.id) || hidesPlaylist(playlist.playlist.browseId)

    fun hides(pin: LibraryPin): Boolean = when (pin.kind) {
        LibraryPinKind.ARTIST -> hidesArtist(pin.id, pin.title)
        LibraryPinKind.ALBUM -> pin.id in albums || hidesArtist(null, pin.subtitle)
        LibraryPinKind.PLAYLIST, LibraryPinKind.EXTERNAL_LIST -> pin.id in playlists
    }

    fun hides(item: YTItem): Boolean = when (item) {
        is SongItem -> item.artists.any { hidesArtist(it.id, it.name) } || hidesAlbum(item.album?.id)
        is AlbumItem -> item.id in albums || item.artists.orEmpty().any { hidesArtist(it.id, it.name) }
        is ArtistItem -> hidesArtist(item.id, item.title)
        is PlaylistItem -> item.id in playlists
        else -> false
    }

    /** [items] without the hidden ones; the same instance when there is nothing to hide. */
    fun <T> without(items: List<T>, hidden: NotRecommended.(T) -> Boolean): List<T> {
        if (isEmpty || items.isEmpty()) return items
        val out = items.filterNot { hidden(it) }
        return if (out.size == items.size) items else out
    }

    /** [without], for a page opened on purpose: one with nothing else to show stays whole. */
    fun <T> withoutUnlessAll(items: List<T>, hidden: NotRecommended.(T) -> Boolean): List<T> =
        without(items, hidden).ifEmpty { items }

    companion object {
        private val _live = MutableStateFlow(NotRecommended())

        /** What is hidden right now, for the whole process. Nothing until [follow] has read it. */
        val live: StateFlow<NotRecommended> = _live.asStateFlow()

        suspend fun follow(store: DislikeStore, database: MusicDatabase) {
            store.disliked.distinctUntilChanged().collect { _live.value = of(it, database) }
        }

        /** For a worker, which may run before [live] has been read. */
        suspend fun read(store: DislikeStore, database: MusicDatabase): NotRecommended = of(store.snapshot(), database)

        private suspend fun of(d: DislikeStore.Disliked, database: MusicDatabase): NotRecommended =
            NotRecommended(
                d.artists,
                runCatching { dislikedArtistNames(database, d) }.getOrDefault(emptySet()),
                d.albums,
                // The copy of a YouTube playlist kept here has its own id, and a pin knows only that one.
                d.playlists + d.playlists.mapNotNull { id ->
                    runCatching { database.playlistByBrowseId(id).first()?.id }.getOrNull()
                },
            )
    }
}

/** A list as it is shown: without what is marked «No recomendar» ([NotRecommended.live]), at once when that changes. */
fun <T> Flow<List<T>>.withoutNotRecommended(hidden: NotRecommended.(T) -> Boolean): Flow<List<T>> =
    combine(NotRecommended.live) { items, live -> live.without(items, hidden) }.flowOn(Dispatchers.Default)

/** The same for a list read once. */
fun <T> List<T>.withoutNotRecommended(hidden: NotRecommended.(T) -> Boolean): List<T> = NotRecommended.live.value.without(this, hidden)
