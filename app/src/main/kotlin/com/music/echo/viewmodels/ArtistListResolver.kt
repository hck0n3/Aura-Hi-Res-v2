package iad1tya.echo.music.viewmodels

import android.content.Context
import com.music.innertube.models.SongItem
import iad1tya.echo.music.spotify.Spotify
import iad1tya.echo.music.spotify.models.SpotifySimpleAlbum
import iad1tya.echo.music.spotify.models.SpotifySimpleArtist
import iad1tya.echo.music.spotify.models.SpotifyTrack
import iad1tya.echo.music.spotifyimport.SpotifyImportRepository
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.utils.AppleMusicArtistPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Owner 2026-12-03, round 2: «la playlist "This Is" trata de precargarla en segundo plano para que cuando el usuario la toque pueda entrar
 * más rápido, y que cuando entre no empiece a reproducir». The songs of an artist-page list ([ArtistLists.Key]: a Spotify playlist, an
 * Apple playlist or an Apple release) matched on YouTube Music with the Spotify import's own strict matching
 * ([SpotifyImportRepository.matchExternalTracks]: song search, then the video when YouTube Music only has the song as a video).
 *
 * One entry per list for the session, at most [MAX_LISTS] of them. Songs are matched in chunks of [CHUNK] and published after each one, so a list preloaded up to
 * [PRELOAD_TRACKS] opens at once with those and keeps filling up to [MAX_TRACKS] while it is shown. One run per list at a time; a run that
 * is cancelled keeps what it matched and the next one goes on from there. Nothing is logged here (titles are user data, AGENTS rule 4).
 */
object ArtistListResolver {

    /** Songs read and matched per list: a «This Is» list has ~50, and every one costs up to three YouTube Music searches. */
    const val MAX_TRACKS = iad1tya.echo.music.ui.screens.artist.ArtistThisIs.MAX_TRACKS

    /** Songs matched ahead of a tap (the first screenful), after the page's other background matching; the rest when it is opened. */
    const val PRELOAD_TRACKS = 10

    /** YouTube Music searches the artist page's background matching runs at a time, for every artist page together. */
    const val BACKGROUND_SEARCHES = 3

    /**
     * The ONE limit of every YouTube Music search an artist page starts on its own — Apple's shelves, a release built from its songs, the
     * popular songs' order and this preload — so they never burst into the YouTube limiter that also slows the resolution of the song
     * playing (see SpotifyImportRepository's MAX_CONCURRENT_MATCHES). A list the user opens is matched outside it.
     */
    val backgroundSearches = Semaphore(BACKGROUND_SEARCHES)

    private const val CHUNK = 10

    /** [songs] found so far; [done] once every track (up to [MAX_TRACKS]) was looked for; [failed] when the list itself could not be read. */
    data class State(val songs: List<SongItem> = emptyList(), val done: Boolean = false, val failed: Boolean = false)

    private class Entry {
        val state = MutableStateFlow(State())
        val mutex = Mutex()
        var tracks: List<SpotifyTrack>? = null
        var matched = 0

        /** A list being matched or shown on a screen is never dropped. */
        fun inUse(): Boolean = mutex.isLocked || state.subscriptionCount.value > 0
    }

    /**
     * Lists kept at most (owner 2026-12-03, after an OutOfMemoryError: one entry per list for the whole process). Past it, the least
     * recently used lists not in use ([Entry.inUse]) are dropped; one opened again is matched again.
     */
    private const val MAX_LISTS = 16

    /** In access order; every access under its own lock. */
    private val entries = LinkedHashMap<String, Entry>(16, 0.75f, true)
    private val titles = ConcurrentHashMap<String, String>()
    private val pageUrls = ConcurrentHashMap<String, String>()
    private val releases = ConcurrentHashMap<String, AppleMusicArtistPage.Release>()

    private fun entry(key: ArtistLists.Key): Entry = synchronized(entries) {
        entries[key.value] ?: Entry().also { created ->
            entries[key.value] = created
            val oldestFirst = entries.entries.iterator()
            while (entries.size > MAX_LISTS && oldestFirst.hasNext()) {
                val next = oldestFirst.next()
                if (next.value !== created && !next.value.inUse()) oldestFirst.remove()
            }
        }
    }

    /** Memory pressure (`App.onTrimMemory`): the lists not in use go. */
    fun trimMemory() {
        synchronized(entries) { entries.values.removeAll { !it.inUse() } }
    }

    /** Remembers the [title] its screen shows and, for an Apple playlist, the page [url] its songs are read from. */
    fun register(key: ArtistLists.Key, title: String, url: String? = null) {
        if (title.isNotBlank()) titles[key.value] = title
        if (url != null) pageUrls[key.value] = url
    }

    fun titleOf(key: ArtistLists.Key): String? = titles[key.value]

    fun state(key: ArtistLists.Key): StateFlow<State> = entry(key).state

    /**
     * The Apple release [key] (an [ArtistLists.Kind.APPLE_RELEASE]): its date and songs from one iTunes lookup, kept for the session once
     * it answered with songs. Null when the lookup failed.
     */
    suspend fun appleRelease(key: ArtistLists.Key): AppleMusicArtistPage.Release? {
        releases[key.value]?.let { return it }
        val release = AppleMusicArtistPage.lookupRelease(key.id, key.store) ?: return null
        if (release.tracks.isNotEmpty()) releases[key.value] = release
        return release
    }

    /**
     * Matches the songs of [key] up to the [upTo]-th track. [retry] (a screen opening the list) starts over a list that could not be read
     * or that found nothing. [background]: matched under [backgroundSearches] (the artist page's own matching, not a list the user
     * opened). Cancellation is passed on.
     */
    suspend fun load(context: Context, key: ArtistLists.Key, upTo: Int, retry: Boolean = false, background: Boolean = false) {
        val entry = entry(key)
        entry.mutex.withLock {
            val current = entry.state.value
            if (retry && (current.failed || (current.done && current.songs.isEmpty()))) {
                entry.tracks = null
                entry.matched = 0
                entry.state.value = State()
            } else if (current.failed || current.done) {
                return
            }
            val tracks = entry.tracks ?: fetchTracks(context, key)?.take(MAX_TRACKS)?.also { entry.tracks = it }
            if (tracks == null) {
                entry.state.value = entry.state.value.copy(failed = true)
                return
            }
            if (tracks.isEmpty()) {
                entry.state.value = State(done = true)
                return
            }
            val target = minOf(upTo, tracks.size)
            val repository = SpotifyImportRepository.get(context)
            while (entry.matched < target) {
                val from = entry.matched
                val to = minOf(from + CHUNK, target)
                val found = repository.matchExternalTracks(
                    tracks.subList(from, to),
                    limit = to - from,
                    backgroundLimit = backgroundSearches.takeIf { background },
                ).filterNotNull().map { songOf(it) }
                entry.matched = to
                entry.state.value = State((entry.state.value.songs + found).distinctBy { it.id }, done = to >= tracks.size)
            }
        }
    }

    private suspend fun fetchTracks(context: Context, key: ArtistLists.Key): List<SpotifyTrack>? = when (key.kind) {
        ArtistLists.Kind.SPOTIFY_PLAYLIST -> iad1tya.echo.music.spotify.SpotifyArtistInfo
            .withReadToken(context) { Spotify.playlistTracks(key.id, limit = MAX_TRACKS) }
            ?.items?.mapNotNull { it.track }
        ArtistLists.Kind.APPLE_PLAYLIST -> {
            val url = pageUrls[key.value] ?: "https://music.apple.com/${key.store}/playlist/${key.id}"
            AppleMusicArtistPage.fetchPlaylistTracks(url)?.map { it.toSpotifyTrack() }
        }
        ArtistLists.Kind.APPLE_RELEASE -> appleRelease(key)?.tracks?.map { it.toSpotifyTrack() }
        ArtistLists.Kind.SPOTIFY_RELEASE -> iad1tya.echo.music.spotify.SpotifyArtistInfo
            .withReadToken(context) { Spotify.album(key.id) }
            ?.tracks?.items
    }

    private val CREDIT_SPLIT = Regex("\\s*(?:,|&)\\s*")

    /** The shape the Spotify import's matching reads: title, every credited artist, album and length. */
    private fun AppleMusicArtistPage.Track.toSpotifyTrack() = SpotifyTrack(
        name = title,
        artists = artists.flatMap { it.split(CREDIT_SPLIT) }.filter { it.isNotBlank() }.map { SpotifySimpleArtist(name = it) },
        album = album?.let { SpotifySimpleAlbum(name = it) },
        durationMs = durationMs?.toInt() ?: 0,
    )

    /** A YouTube Music match of the Spotify import's matching as the song item the artist page lists. */
    fun songOf(metadata: iad1tya.echo.music.models.MediaMetadata) = SongItem(
        id = metadata.id,
        title = metadata.title,
        artists = metadata.artists.map { com.music.innertube.models.Artist(name = it.name, id = it.id) },
        album = metadata.album?.let { com.music.innertube.models.Album(name = it.title, id = it.id) },
        duration = metadata.duration.takeIf { it > 0 },
        musicVideoType = metadata.musicVideoType,
        thumbnail = metadata.thumbnailUrl.orEmpty(),
        explicit = metadata.explicit,
    )
}
