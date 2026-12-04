package iad1tya.echo.music.viewmodels

import com.music.innertube.YouTube
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import iad1tya.echo.music.spotify.models.SpotifyTrack
import iad1tya.echo.music.spotifyimport.UploadedVideoMatch
import iad1tya.echo.music.ui.screens.artist.ArtistDiscography
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Owner 2026-12-04 («las canciones que no encuentran, que también las busque por medio de listas de la comunidad o listas hechas por
 * los usuarios… para que autocomplete la playlist o álbumes o EP de cada artista»): the LAST resort for the tracks of an artist-page
 * RELEASE list (an Apple or Spotify album / EP built from its songs) that the strict chain did not find — a community or featured
 * YouTube Music playlist that IS that release by its track list ([ArtistExtraSources.playlistMayBe], [ArtistExtraSources.acceptPlaylist]:
 * the discography's own rules), and from it, for each missing track, only the song that is surely that track
 * ([UploadedVideoMatch.pick]: its length close to the track's, never karaoke / cover / live for a studio track…). A weak match stays
 * missing (rows 832/843). Every request waits its turn on the list's search line.
 */
internal object ReleasePlaylistFill {

    /**
     * The songs of the first community / featured playlist that is the release [releaseTitle] by [artist] whose tracks are [tracks]:
     * searched by the release's title alone (a user's list often lacks the artist), then with the artist, then among featured lists.
     * Empty when there is none; null when a request went unanswered (asked again on a later run).
     */
    suspend fun playlistSongs(releaseTitle: String, artist: String, tracks: List<SpotifyTrack>, permits: Semaphore): Pair<String, List<SongItem>>? {
        if (tracks.size < ArtistExtraSources.PLAYLIST_MIN_TRACKS) return "" to emptyList()
        val title = ArtistExtraSources.displayTitle(releaseTitle)
        val titles = tracks.map { it.name }
        val lengths = tracks.map { it.durationMs.toLong().takeIf { ms -> ms > 0 } }
        val tried = HashSet<String>()
        for ((query, featured) in listOf(title to false, "$title $artist" to false, "$title $artist" to true)) {
            val filter = if (featured) YouTube.SearchFilter.FILTER_FEATURED_PLAYLIST else YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST
            val search = permits.withPermit { YouTube.search(query, filter) }
            // Review fix: innertube's runCatching also catches a cancellation — never read as «no list» (nor marked tried for good).
            currentCoroutineContext().ensureActive()
            search.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it }
            val found = search.getOrNull()?.items?.filterIsInstance<PlaylistItem>() ?: return null
            val worth = found.filter { tried.add(it.id) && ArtistExtraSources.playlistMayBe(releaseTitle, it) }.take(ArtistExtraSources.PLAYLIST_CANDIDATES)
            for (candidate in worth) {
                val read = permits.withPermit { YouTube.playlist(candidate.id) }
                currentCoroutineContext().ensureActive()
                val error = read.exceptionOrNull()
                if (error is kotlinx.coroutines.CancellationException) throw error
                if (error != null) {
                    // A deleted or private list is «not this one»; a refused or failed request is no answer.
                    val status = (error as? io.ktor.client.plugins.ResponseException)?.response?.status?.value
                    if (status == 429 || status == 401 || status == 403 || com.music.innertube.retryableInnerTubeError(error)) return null
                    continue
                }
                val songs = read.getOrNull()?.songs.orEmpty()
                if (ArtistExtraSources.acceptPlaylist(releaseTitle, titles, artist, candidate, songs, lengths)) return candidate.id to songs
            }
        }
        return "" to emptyList()
    }

    /**
     * For each of the [missing] indexes of [tracks], the song of the release's playlist [songs] that is surely that track
     * ([UploadedVideoMatch.pick]); a song is given to one track at most, and never one already in the list ([taken] video ids).
     */
    fun assign(releaseTitle: String?, tracks: List<SpotifyTrack>, missing: List<Int>, songs: List<SongItem>, taken: Set<String>): Map<Int, SongItem> {
        val left = songs.filterNot { it.id in taken }.distinctBy { it.id }.toMutableList()
        val out = LinkedHashMap<Int, SongItem>()
        // Review fix: when a track bears the release's own title, a song titled so is that track (its title tells it) — never another
        // missing track of a close length: no song is then taken by its length alone.
        val titleTrack = releaseTitle?.let { ArtistDiscography.fold(ArtistExtraSources.displayTitle(it)) }
            ?.takeIf { release -> release.isNotEmpty() && tracks.any { ArtistDiscography.fold(it.name) == release } }
        val album = if (titleTrack != null) null else releaseTitle
        for (index in missing) {
            val track = tracks.getOrNull(index) ?: continue
            val song = UploadedVideoMatch.pick(
                title = track.name,
                artists = track.artists.map { it.name },
                album = album,
                durationMs = track.durationMs.toLong().takeIf { it > 0 },
                candidates = left,
                // Review fix (finding 2): a song titled as the release is told by its length only — never when another track is as long.
                otherLengthsMs = tracks.filterIndexed { i, _ -> i != index }.map { it.durationMs.toLong().takeIf { ms -> ms > 0 } },
            ) ?: continue
            out[index] = song
            left.remove(song)
        }
        return out
    }
}
