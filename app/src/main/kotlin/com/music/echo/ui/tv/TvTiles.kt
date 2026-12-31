package iad1tya.echo.music.ui.tv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.Artist
import iad1tya.echo.music.db.entities.LocalItem
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.AlbumMenu
import iad1tya.echo.music.ui.menu.ArtistMenu
import iad1tya.echo.music.ui.menu.PlaylistMenu
import iad1tya.echo.music.ui.menu.SavedExternalListMenu
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.menu.YouTubeArtistMenu
import iad1tya.echo.music.ui.menu.YouTubePlaylistMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.ui.newui.auraGeneratedCoverFor
import iad1tya.echo.music.ui.newui.auraOpenDiscoveryList
import iad1tya.echo.music.ui.newui.navigateOnce
import iad1tya.echo.music.utils.SavedExternalLists
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The «Canción • …» words under a card, in the user's language. */
@Immutable
internal data class TvKinds(
    val song: String,
    val video: String,
    val album: String,
    val playlist: String,
    val artist: String,
    /** «N canciones», under a library list's card as on the Aura library. */
    val songCount: (Int) -> String,
)

@Composable
internal fun rememberTvKinds(): TvKinds {
    val song = stringResource(R.string.tv_kind_song)
    val video = stringResource(R.string.video)
    val album = stringResource(R.string.album_text)
    val playlist = stringResource(R.string.tv_kind_playlist)
    val artist = stringResource(R.string.tv_kind_artist)
    val context = LocalContext.current
    return remember(song, video, album, playlist, artist, context) {
        TvKinds(song, video, album, playlist, artist) { count -> context.resources.getQuantityString(R.plurals.n_song, count, count) }
    }
}

/** «Kind • detail», or just the kind when there is no detail (the reference's «Playlist • Spotify»). Pure, for test. */
internal fun tvSubtitle(kind: String, detail: String?): String =
    listOfNotNull(kind, detail?.trim()?.takeIf { it.isNotEmpty() }).joinToString(" • ")

internal fun YTItem.toTvTile(kinds: TvKinds): TvTile = when (this) {
    is SongItem -> TvTile(
        key = id,
        title = title,
        subtitle = tvSubtitle(if (isVideoSong) kinds.video else kinds.song, album?.name ?: artists.joinToString { it.name }),
        artworkUrl = thumbnail,
        description = artists.joinToString { it.name },
        song = if (isVideoSong) toMediaMetadata() else null,
    )
    is AlbumItem -> TvTile(
        key = id,
        title = title,
        subtitle = tvSubtitle(kinds.album, artists?.joinToString { it.name } ?: year?.toString()),
        artworkUrl = thumbnail,
        description = listOfNotNull(artists?.joinToString { it.name }, year?.toString()).joinToString(" • "),
    )
    is PlaylistItem -> TvTile(
        key = id,
        title = title,
        subtitle = tvSubtitle(kinds.playlist, author?.name),
        artworkUrl = thumbnail,
        description = songCountText,
        generated = auraGeneratedCoverFor(this),
        listArt = true,
    )
    is ArtistItem -> TvTile(key = id, title = title, subtitle = null, artworkUrl = thumbnail, round = true, artist = this)
}

internal fun LocalItem.toTvTile(kinds: TvKinds): TvTile = when (this) {
    is Song -> TvTile(
        key = id,
        title = song.title,
        subtitle = tvSubtitle(kinds.song, artists.joinToString { it.name }),
        artworkUrl = song.thumbnailUrl,
        description = album?.title,
        song = if (song.isVideo) toMediaMetadata() else null,
    )
    is Album -> TvTile(
        key = id,
        title = album.title,
        subtitle = tvSubtitle(kinds.album, artists.joinToString { it.name }),
        artworkUrl = album.thumbnailUrl,
        description = album.year?.toString(),
    )
    is Artist -> TvTile(key = id, title = artist.name, subtitle = null, artworkUrl = artist.thumbnailUrl, round = true)
    is Playlist -> TvTile(
        key = id,
        title = playlist.name,
        subtitle = tvSubtitle(kinds.playlist, kinds.songCount(tvPlaylistSongCount(songCount, playlist.remoteSongCount))),
        // `Playlist.thumbnailUrl` is always null: the cover is the list's own one or its first song's, as the Aura library
        // grid shows it (`playlist.thumbnails.firstOrNull()`).
        artworkUrl = tvPlaylistCover(playlist.thumbnailUrl, songCovers),
        generated = auraGeneratedCoverFor(playlist),
        listArt = playlist.thumbnailUrl != null,
    )
}

/** A local list's cover: its own, else its first song's ([Playlist.thumbnails]' rule). Pure, for test. */
internal fun tvPlaylistCover(ownCover: String?, songCovers: List<String>): String? = ownCover ?: songCovers.firstOrNull()

/** Songs of a library list as the Aura library counts them: YouTube's own count while its songs were never fetched. Pure. */
internal fun tvPlaylistSongCount(songCount: Int, remoteSongCount: Int?): Int =
    if (songCount == 0 && remoteSongCount != null) remoteSongCount else songCount

/**
 * Open / menu for any card of the TV screens: the SAME calls the Aura screens make (Inicio's `openYtItem` / `ytItemMenu`,
 * the artist page's `openYtMenu`), so a card on the TV plays, navigates and offers exactly what the phone does. The caller
 * logs its own tap (one [iad1tya.echo.music.utils.ActionId] per screen).
 */
@Stable
internal class TvItemActions(
    val openYt: (YTItem) -> Unit,
    val menuYt: (YTItem) -> Unit,
    val openLocal: (LocalItem) -> Unit,
    val menuLocal: (LocalItem) -> Unit,
)

@Composable
internal fun rememberTvItemActions(navController: NavController): TvItemActions {
    val playerConnection = LocalPlayerConnection.current
    val menuState = LocalMenuState.current
    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()
    return remember(navController, playerConnection, menuState, database, scope) {
        TvItemActions(
            openYt = { item ->
                when (item) {
                    is SongItem -> playerConnection?.let { connection ->
                        val play = {
                            connection.playQueue(
                                YouTubeQueue(item.endpoint ?: WatchEndpoint(videoId = item.id), item.toMediaMetadata()),
                            )
                        }
                        // Owner 2026-12-08: on the TV a video the user picks shows as a video at once (full screen, the player
                        // opens by itself), as the artist's music-video shelf already does. A song stays music first (row 219).
                        if (tvPicksVideo(item.isVideoSong, item.id)) {
                            tvPlayVideo(scope, connection, item.id, play)
                        } else {
                            play()
                        }
                    }
                    is AlbumItem -> navController.navigateOnce("album/${item.id}")
                    is ArtistItem -> navController.navigateOnce("artist/${item.id}")
                    is PlaylistItem -> SavedExternalLists.keyOf(item)?.let { external ->
                        auraOpenDiscoveryList(navController, external, item.title, item.thumbnail)
                    } ?: scope.launch {
                        // A pinned / saved playlist may be local (its own id or its YouTube browse id).
                        val local = withContext(Dispatchers.IO) {
                            database.playlist(item.id).first() ?: database.playlistByBrowseId(item.id).first()
                        }
                        if (local != null) {
                            navController.navigateOnce("local_playlist/${local.id}")
                        } else {
                            navController.navigateOnce("online_playlist/${item.id}")
                        }
                    }
                }
            },
            menuYt = { item ->
                menuState.show {
                    when (item) {
                        is SongItem -> YouTubeSongMenu(song = item, navController = navController, onDismiss = menuState::dismiss)
                        is AlbumItem -> YouTubeAlbumMenu(albumItem = item, navController = navController, onDismiss = menuState::dismiss)
                        is ArtistItem -> YouTubeArtistMenu(artist = item, onDismiss = menuState::dismiss)
                        is PlaylistItem -> {
                            val external = SavedExternalLists.keyOf(item)
                            val local by database.playlist(item.id).collectAsState(initial = null)
                            val byBrowse by database.playlistByBrowseId(item.id).collectAsState(initial = null)
                            val saved = local ?: byBrowse
                            if (external != null) {
                                SavedExternalListMenu(external, item.title, item.thumbnail, menuState::dismiss)
                            } else if (saved != null) {
                                PlaylistMenu(playlist = saved, coroutineScope = scope, onDismiss = menuState::dismiss)
                            } else {
                                YouTubePlaylistMenu(playlist = item, coroutineScope = scope, onDismiss = menuState::dismiss)
                            }
                        }
                    }
                }
            },
            openLocal = { item ->
                when (item) {
                    is Song -> {
                        if (tvPicksVideo(item.song.isVideo, item.id) && playerConnection != null) {
                            tvPlayVideo(scope, playerConnection, item.id) {
                                playerConnection.playQueue(YouTubeQueue.radio(item.toMediaMetadata()))
                            }
                        } else if (item.id == playerConnection?.mediaMetadata?.value?.id) {
                            playerConnection?.togglePlayPause()
                        } else {
                            playerConnection?.playQueue(YouTubeQueue.radio(item.toMediaMetadata()))
                        }
                    }
                    is Album -> navController.navigateOnce("album/${item.id}")
                    is Artist -> navController.navigateOnce("artist/${item.id}")
                    // The Aura library's routing (AuraLibraryTabs.kt): a saved-but-unfetched YouTube list opens ONLINE (the TV's
                    // list page), everything else the local one — never an empty local screen for a synced list.
                    is Playlist -> if (!item.playlist.isEditable && item.songCount == 0 && item.playlist.remoteSongCount != 0) {
                        navController.navigateOnce("online_playlist/${item.playlist.browseId}")
                    } else {
                        navController.navigateOnce("local_playlist/${item.id}")
                    }
                }
            },
            menuLocal = { item ->
                menuState.show {
                    when (item) {
                        is Song -> SongMenu(originalSong = item, navController = navController, onDismiss = menuState::dismiss)
                        is Album -> AlbumMenu(originalAlbum = item, navController = navController, onDismiss = menuState::dismiss)
                        is Artist -> ArtistMenu(originalArtist = item, coroutineScope = scope, onDismiss = menuState::dismiss)
                        is Playlist -> PlaylistMenu(playlist = item, coroutineScope = scope, onDismiss = menuState::dismiss)
                    }
                }
            },
        )
    }
}
