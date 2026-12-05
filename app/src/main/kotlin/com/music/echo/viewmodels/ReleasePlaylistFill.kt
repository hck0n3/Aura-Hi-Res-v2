package iad1tya.echo.music.viewmodels

import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import iad1tya.echo.music.spotify.models.SpotifyTrack
import iad1tya.echo.music.spotifyimport.SpotifyExactImportPolicy
import iad1tya.echo.music.spotifyimport.SpotifyTrackMatcher
import iad1tya.echo.music.spotifyimport.UploadedVideoMatch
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
        // The title track and the songs titled as the release are decided in one place: [UploadedVideoMatch.pick].
        val album = releaseTitle?.let(ArtistExtraSources::displayTitle)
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

    /**
     * Owner 2026-12-05 («las playlist que vienen de otra plataforma quiero que busques todas las maneras posibles de completarlas»):
     * for each of the [missing] indexes of [tracks], the song of [songs] — the artist's own songs, a source album's, a playlist's —
     * that the strict matching of the searches takes for it ([SpotifyTrackMatcher.pick]: rows 832/842/843, nothing looser). A song is
     * given to one track at most, never one already in the list ([taken]) nor one YouTube Music marks unavailable. [official]: the
     * songs come from an album's own page (songs, not videos); else a song is one that is no video and names its album.
     */
    fun assignStrict(tracks: List<SpotifyTrack>, missing: List<Int>, songs: List<SongItem>, taken: Set<String>, official: Boolean = false): Map<Int, SongItem> {
        val left = songs.filterNot { it.id in taken || it.unavailable }.distinctBy { it.id }.toMutableList()
        val out = LinkedHashMap<Int, SongItem>()
        for (index in missing) {
            val track = tracks.getOrNull(index) ?: continue
            val song = SpotifyTrackMatcher.pick(
                com.aura.migration.model.SourceTrack(
                    title = track.name,
                    artists = track.artists.map { it.name },
                    album = track.album?.name?.takeIf { it.isNotBlank() },
                    durationMs = track.durationMs.takeIf { it > 0 }?.toLong(),
                ),
                left.map { candidate ->
                    candidate to com.aura.migration.model.YtmCandidate(
                        videoId = candidate.id,
                        title = candidate.title,
                        artists = candidate.artists.map { it.name },
                        album = candidate.album?.name,
                        durationMs = candidate.duration?.let { it * 1_000L },
                        isSong = official || (!candidate.isVideoSong && candidate.album != null),
                    )
                },
            ) ?: continue
            out[index] = song
            left.remove(song)
        }
        return out
    }

    /** The [max] values of [names] that come most often, the most frequent first (the artists or albums with most missing tracks). */
    fun <T> mostMissing(names: List<T>, max: Int): List<T> =
        names.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(max).map { it.key }

    /** Pages of «show all» read of an artist's songs ([artistSongs]). */
    private const val ARTIST_PAGES = 3

    /** A request's answer behind the list's search line; null when it went unanswered. Cancellation is passed on. */
    private suspend fun <T> ask(permits: Semaphore, request: suspend () -> Result<T>): T? {
        val result = permits.withPermit { request() }
        currentCoroutineContext().ensureActive()
        result.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it }
        return result.getOrNull()
    }

    /**
     * The songs YouTube Music lists for [artist] itself: the artist with that very name ([knownId]: its id when a song already found in
     * the list credits it; else the first artist result named so), its songs shelf and up to [ARTIST_PAGES] pages of its «show all».
     * Empty when there is no such artist or shelf; null when a request went unanswered.
     */
    suspend fun artistSongs(artist: String, knownId: String?, permits: Semaphore): List<SongItem>? {
        val wanted = SpotifyExactImportPolicy.matchKey(artist)
        val id = knownId ?: (ask(permits) { YouTube.search(artist, YouTube.SearchFilter.FILTER_ARTIST) } ?: return null)
            .items.filterIsInstance<ArtistItem>().firstOrNull { SpotifyExactImportPolicy.matchKey(it.title) == wanted }?.id
            ?: return emptyList()
        val page = ask(permits) { YouTube.artist(id) } ?: return null
        val shelf = page.sections.firstOrNull { section -> section.items.isNotEmpty() && section.items.all { it is SongItem } } ?: return emptyList()
        val songs = ArrayList(shelf.items.filterIsInstance<SongItem>())
        val endpoint = shelf.moreEndpoint ?: return songs
        val all = ask(permits) { YouTube.artistItems(endpoint) } ?: return null
        songs += all.items.filterIsInstance<SongItem>()
        var continuation = all.continuation
        repeat(ARTIST_PAGES) {
            val token = continuation ?: return songs
            val next = ask(permits) { YouTube.artistItemsContinuation(token) } ?: return null
            songs += next.items.filterIsInstance<SongItem>()
            continuation = next.continuation
        }
        return songs
    }

    /**
     * The songs of the YouTube Music album that is [album] by [artist]: title and artist the same
     * ([SpotifyExactImportPolicy.isSameAlbum], row 830's rule). Empty when there is none; null when a request went unanswered.
     */
    suspend fun albumSongs(album: String, artist: String, permits: Semaphore): List<SongItem>? {
        val found = (ask(permits) { YouTube.search("$album $artist", YouTube.SearchFilter.FILTER_ALBUM) } ?: return null)
            .items.filterIsInstance<AlbumItem>()
            .firstOrNull { SpotifyExactImportPolicy.isSameAlbum(album, listOf(artist), it.title, it.artists.orEmpty().map { credit -> credit.name }) }
            ?: return emptyList()
        return (ask(permits) { YouTube.album(found.browseId) } ?: return null).songs
    }
}
