package iad1tya.echo.music.viewmodels

import android.content.Context
import android.os.SystemClock
import com.music.innertube.YouTube
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.reco.FootStyleFit
import iad1tya.echo.music.reco.SuggestionFit
import iad1tya.echo.music.spotify.Spotify
import iad1tya.echo.music.spotify.SpotifyArtistInfo
import iad1tya.echo.music.ui.screens.artist.ArtistDiscography
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.ui.screens.artist.ArtistThisIs
import iad1tya.echo.music.utils.AppleMusicArtistPage
import iad1tya.echo.music.utils.ArtistSyncPolicy
import iad1tya.echo.music.utils.ArtistPhotoByName
import iad1tya.echo.music.utils.NetworkState
import iad1tya.echo.music.utils.PhotoRetryGate
import iad1tya.echo.music.utils.RelatedRelevance
import iad1tya.echo.music.utils.discovery.DiscoveryParsers
import iad1tya.echo.music.utils.resolveAppLanguageTag
import iad1tya.echo.music.utils.systemRegionCode
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owner 2026-12-06 (X1): «al final de la playlist de Spotify en Aura y de las de Apple Music, dentro del artista, no hay nada abajo de
 * ellas que haga que se comporten como las otras playlist, en base a su contenido de Apple Music y de Spotify de esa misma parte». The
 * foot of a list brought from another platform ([ArtistLists.Key]), like the other list pages' foot:
 * - «Quizá te interese»: the artist's other lists of the SAME platform that his page shows ([ownLists], from [registerArtist]) and the
 *   «This Is» (Spotify) or first playlist (Apple) of a few of his related artists on that platform ([otherLists]);
 * - «Artistas destacados»: the artists of its songs, most credited first, with their photo.
 * Nothing is read before the user reaches the foot ([load]); then one request at a time, only while the list is on screen ([shown]),
 * at most [RELATED_ARTISTS] related artists and [FEATURED_ARTISTS] photos, each answer kept for the session. Nothing is logged.
 */
class ExternalListFooter internal constructor(
    private val context: Context,
    private val database: MusicDatabase,
    private val key: ArtistLists.Key?,
    private val artistId: String?,
    private val scope: CoroutineScope,
    /** Beta9 D (owner 2026-12-10): a YouTube Music list ([key] null): its id, never offered again in its own foot. */
    private val youTubeListId: String? = null,
) {
    /** [ownLists] open in the artist's context (their foot offers his lists again); [otherLists] are other artists'. */
    data class State(
        val ownLists: List<PlaylistItem> = emptyList(),
        val otherLists: List<PlaylistItem> = emptyList(),
        val artists: List<ArtistItem> = emptyList(),
    )

    /** What an artist page shows of its lists of other platforms and its related artists there ([registerArtist]). */
    data class ArtistContext(
        val lists: List<PlaylistItem> = emptyList(),
        val spotifyRelated: List<DiscoveryParsers.RelatedArtist> = emptyList(),
        val appleSimilar: List<String> = emptyList(),
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    /** The route owner the artist's own lists open with ([iad1tya.echo.music.ui.newui.auraArtistOpenThisIs]). */
    val ownerId: String = artistId ?: "aura"

    /** The list's screen is visible (its ON_START … ON_STOP): the foot's requests wait while it is not. */
    val shown = MutableStateFlow(false)

    private var listsJob: Job? = null
    private var photosJob: Job? = null
    private var networkJob: Job? = null
    @Volatile private var loadedSongs: List<SongItem>? = null
    @Volatile private var creatorId: String? = null
    /** Row 1717 review: the newest lists pass; a cancelled one that has not stopped yet writes nothing. */
    @Volatile private var listsGen = 0

    /**
     * The user reached the foot of the list with these [songs]: its artists now, the rest as it is read. Reaching it again with the same
     * songs (its lazy item scrolled back on screen) keeps what is shown and what is being read. [youTubeCreatorId]: a YouTube Music
     * list's author's channel, whose other lists open its «Quizá te interese».
     */
    fun load(songs: List<SongItem>, youTubeCreatorId: String? = null) {
        if (youTubeCreatorId != null) creatorId = youTubeCreatorId
        // Row 1003: back on screen, the photos that failed (not those answered) are asked again.
        if (songs == loadedSongs) refillPhotos()
        if (songs == loadedSongs) return
        loadedSongs = songs
        val artists = featuredOf(songs, FEATURED_ARTISTS).map { artist -> photos[artist.id]?.let { artist.copy(thumbnail = it) } ?: artist }
        _state.update { it.copy(artists = artists) }
        photosJob?.cancel()
        photosJob = scope.launch(Dispatchers.IO) { fillPhotos(artists) }
        // Row 1717 review: a Spotify/Apple list is worked out again for each new set of songs (the snapshot of row 1716, then the
        // whole list). Answers that arrived are kept for the session; one cut off by the second pass is asked again. A YouTube Music
        // list's author lists are read once, as before: its songs grow page by page and each page would cancel the author's request.
        if (key != null) {
            listsJob?.cancel()
            val gen = ++listsGen
            listsJob = scope.launch(Dispatchers.IO) { loadLists(gen) }
        } else if (listsJob == null) {
            listsJob = scope.launch(Dispatchers.IO) { loadLists(0) }
        }
        // Row 1003: and again when the network comes back (an event, never a timer).
        if (networkJob == null) networkJob = scope.launch {
            combine(NetworkState.online, NetworkState.epoch) { online, _ -> online }.drop(1).collect { online -> if (online) refillPhotos() }
        }
    }

    private fun refillPhotos() {
        if (photosJob?.isActive == true) return
        photosJob = scope.launch(Dispatchers.IO) { fillPhotos(_state.value.artists) }
    }

    private suspend fun fillPhotos(artists: List<ArtistItem>) {
        for (artist in artists) {
            if (!artist.thumbnail.isNullOrBlank()) continue
            val photo = photoOf(artist) ?: continue
            _state.update { s -> s.copy(artists = s.artists.map { if (it.id == artist.id) it.copy(thumbnail = photo) else it }) }
        }
    }

    /**
     * The library's own photo of the artist, else (once per artist and session) its YouTube Music page's header, or for an artist
     * without a channel id its photo by name ([ArtistPhotoByName], row 1003). Only an answer is kept: a failed request is asked
     * again by [refillPhotos], at most once per network or minute ([PhotoRetryGate]).
     */
    private suspend fun photoOf(artist: ArtistItem): String? {
        val id = artist.id
        photos[id]?.let { return it }
        database.artist(id).first()?.artist?.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { return it }
        if (id in photoMisses) return null
        shown.first { it }
        if (!id.startsWith("UC")) {
            return when (val answer = ArtistPhotoByName.lookup(context, database, artist.title)) {
                is ArtistPhotoByName.Answer.Photo -> answer.url.also { capped(photos)[id] = it }
                ArtistPhotoByName.Answer.None -> null.also { capped(photoMisses).add(id) }
                ArtistPhotoByName.Answer.NotNow, ArtistPhotoByName.Answer.Failed -> null
            }
        }
        if (!NetworkState.online.value || !photoRetries.mayTry(id, NetworkState.epoch.value, SystemClock.elapsedRealtime())) return null
        val epoch = NetworkState.epoch.value
        // Row 1066: a request cancelled (the foot reloaded or closed) is not a failure: it must not wait a minute to be asked again.
        val page = YouTube.artist(id).getOrElse { if (it is CancellationException) throw it else null }
            ?: return null.also { photoRetries.failed(id, epoch, SystemClock.elapsedRealtime()) }
        val photo = page.artist.thumbnail?.takeIf { it.isNotBlank() }
        if (photo == null) capped(photoMisses).add(id) else capped(photos)[id] = photo
        return photo
    }

    private suspend fun loadLists(gen: Int) {
        val key = key ?: return loadCreatorLists()
        val spotify = isSpotify(key.kind)
        val artist = artistId?.let { synchronized(artistContexts) { artistContexts[it] } } ?: return
        // Row 1717 (owner 2026-12-20: «no son de acuerdo al contenido»; chose «Spotify/Apple: según su contenido»): the artist the list
        // was opened from speaks for it only when the list is about him; otherwise the foot falls back to the page's own suggestions.
        val songs = loadedSongs.orEmpty()
        val id = artistId ?: return
        if (!listIsAboutArtist(id, songs, ArtistChannels.of(id))) {
            if (gen == listsGen) _state.update { it.copy(ownLists = emptyList(), otherLists = emptyList()) }
            return
        }
        // Row 1717 («Filtro de estilo en todos»): nothing of another style or faith than the list's. The artist's own lists are about
        // him (the list is, see above) and stay whatever their titles say.
        val profile = FootStyleFit.profileOf(context, songs.mapNotNull { FootStyleFit.entryOf(it) })
        val own = ownListsOf(artist.lists, key)
        if (gen != listsGen) return
        val first = _state.value.ownLists.isEmpty() && _state.value.otherLists.isEmpty()
        _state.update { it.copy(ownLists = own) }
        val seen = own.mapNotNullTo(hashSetOf(key.value)) { ArtistLists.keyOf(it)?.value }
        val others = ArrayList<PlaylistItem>()
        if (spotify) {
            for (related in artist.spotifyRelated.take(RELATED_ARTISTS)) add(seen, spotifyThisIsOf(related), profile, others, first, gen)
        } else {
            for (name in artist.appleSimilar.take(RELATED_ARTISTS)) add(seen, appleListOf(name), profile, others, first, gen)
        }
        // A second pass (the whole list) replaces the shelf once, instead of emptying it and filling it again.
        if (!first && gen == listsGen) _state.update { it.copy(otherLists = others.toList()) }
    }

    /** Beta9 D: the other lists of a YouTube Music list's author, from his YouTube Music page (one request per author and session). */
    private suspend fun loadCreatorLists() {
        val creator = creatorId?.takeIf { it.startsWith("UC") } ?: return
        // Row 1205: only an artist's own list; YouTube Music's channel or a listener's would bring lists about anything.
        if (!RelatedRelevance.creatorIsListArtist(creator, loadedSongs.orEmpty())) return
        val lists = creatorLists[creator] ?: run {
            shown.first { it }
            val page = YouTube.artist(creator).getOrNull() ?: return
            page.sections.flatMap { it.items }.filterIsInstance<PlaylistItem>().also { capped(creatorLists)[creator] = it }
        }
        _state.update { it.copy(ownLists = creatorListsOf(lists, youTubeListId)) }
    }

    private fun add(seen: MutableSet<String>, tile: PlaylistItem?, profile: SuggestionFit.Profile?, into: MutableList<PlaylistItem>, live: Boolean, gen: Int) {
        val value = tile?.let { ArtistLists.keyOf(it)?.value } ?: return
        if (!FootStyleFit.fits(profile, tile)) return
        if (!seen.add(value)) return
        into += tile
        if (live && gen == listsGen) _state.update { it.copy(otherLists = into.toList()) }
    }

    /** A related artist's «This Is» on Spotify (one `queryArtistOverview` with his Spotify id); null when he has none or no answer. */
    private suspend fun spotifyThisIsOf(related: DiscoveryParsers.RelatedArtist): PlaylistItem? {
        spotifyThisIs[related.spotifyId]?.let { return it.firstOrNull() }
        shown.first { it }
        val overview = SpotifyArtistInfo.withReadToken(context) { Spotify.artistOverview(related.spotifyId) } ?: return null
        val thisIs = SpotifyArtistInfo.parseOverview(overview, related.spotifyId, related.name)?.thisIs
        val tile = thisIs?.let(ArtistThisIs::tileOf)
        thisIs?.let { playlist -> ArtistLists.spotifyKey(playlist.id)?.let { ArtistListResolver.register(it, playlist.name) } }
        capped(spotifyThisIs)[related.spotifyId] = listOfNotNull(tile)
        return tile
    }

    /** The first playlist of a similar artist's Apple page («Esenciales» and the like); null when he has none or no answer. */
    private suspend fun appleListOf(name: String): PlaylistItem? {
        val folded = ArtistDiscography.fold(name)
        appleLists[folded]?.let { return it.firstOrNull() }
        val caller = AppleMusicArtistPage.ItunesCaller(urgent = false, visible = shown)
        val sections = withContext(caller) {
            AppleMusicArtistPage.fetch(name, systemRegionCode(), resolveAppLanguageTag(context))
        } ?: return null
        val playlist = sections.playlists.firstOrNull()
        val tile = playlist?.let { ArtistExtraSources.playlistTiles(sections.copy(playlists = listOf(it))).firstOrNull() }
        if (playlist != null && tile != null) {
            ArtistLists.keyOf(tile)?.let { ArtistListResolver.register(it, playlist.title, playlist.url) }
        }
        capped(appleLists)[folded] = listOfNotNull(tile)
        return tile
    }

    companion object {
        /** Related artists of the list's platform looked at for [State.otherLists] (one request each, Apple two). */
        internal const val RELATED_ARTISTS = 4

        /** Artists shown in «Artistas destacados» (each may cost one request for its photo). */
        internal const val FEATURED_ARTISTS = 10

        /** Artists' context kept ([registerArtist]) and answers kept per map before it is emptied (rule 7: bounded). */
        private const val MAX_ARTISTS = 16
        private const val MAX_ANSWERS = 500

        private val artistContexts = LinkedHashMap<String, ArtistContext>(16, 0.75f, true)
        private val photos = ConcurrentHashMap<String, String>()
        private val photoMisses: MutableSet<String> = ConcurrentHashMap.newKeySet()
        private val photoRetries = PhotoRetryGate()
        private val spotifyThisIs = ConcurrentHashMap<String, List<PlaylistItem>>()
        private val appleLists = ConcurrentHashMap<String, List<PlaylistItem>>()
        private val creatorLists = ConcurrentHashMap<String, List<PlaylistItem>>()

        private fun <K, V> capped(map: ConcurrentHashMap<K, V>): ConcurrentHashMap<K, V> = map.also { if (it.size >= MAX_ANSWERS) it.clear() }
        private fun <T> capped(set: MutableSet<T>): MutableSet<T> = set.also { if (it.size >= MAX_ANSWERS) it.clear() }

        /** The artist page [artistId] shows [context] (it updates it as its parts arrive); the last [MAX_ARTISTS] artists are kept. */
        fun registerArtist(artistId: String, context: ArtistContext) = synchronized(artistContexts) {
            artistContexts[artistId] = context
            val oldestFirst = artistContexts.keys.iterator()
            while (artistContexts.size > MAX_ARTISTS && oldestFirst.hasNext()) {
                oldestFirst.next()
                oldestFirst.remove()
            }
        }

        /** Row 1717: the share of a list's songs that must credit the artist it was opened from for his lists to stand for it. */
        internal const val ABOUT_ARTIST_SHARE = 0.3

        /**
         * Row 1717: [songs] are about [artistId] — at least [ABOUT_ARTIST_SHARE] of them credit his channel (any spelling of it,
         * [ArtistSyncPolicy.channelKey]). A list of other artists opened from his page («Se incluye en») is not about him. Pure.
         */
        internal fun listIsAboutArtist(artistId: String, songs: List<SongItem>, knownChannels: Set<String> = emptySet()): Boolean {
            if (songs.isEmpty()) return false
            // Review: a library route (LA…) is no channel; the channels its page noted ([ArtistChannels]) stand for it. With no
            // channel known at all there is nothing to compare: the list is not judged (its foot stays as before).
            val channels = (knownChannels + artistId).mapTo(HashSet(), ArtistSyncPolicy::channelKey).filterTo(HashSet()) { it.startsWith("UC") }
            if (channels.isEmpty()) return true
            val credited = songs.count { song -> song.artists.any { a -> a.id?.let(ArtistSyncPolicy::channelKey) in channels } }
            return credited >= ABOUT_ARTIST_SHARE * songs.size
        }

        internal fun isSpotify(kind: ArtistLists.Kind): Boolean =
            kind == ArtistLists.Kind.SPOTIFY_PLAYLIST || kind == ArtistLists.Kind.SPOTIFY_RELEASE

        /** The artist's [lists] of [key]'s platform, without [key] itself, each once. Pure. */
        internal fun ownListsOf(lists: List<PlaylistItem>, key: ArtistLists.Key): List<PlaylistItem> {
            val seen = hashSetOf(key.value)
            return lists.filter { tile ->
                val tileKey = ArtistLists.keyOf(tile) ?: return@filter false
                isSpotify(tileKey.kind) == isSpotify(key.kind) && seen.add(tileKey.value)
            }
        }

        /** A YouTube Music author's [lists] without the open one ([openId]), each once. Pure. */
        internal fun creatorListsOf(lists: List<PlaylistItem>, openId: String?): List<PlaylistItem> {
            val seen = hashSetOf<String>()
            openId?.let(seen::add)
            return lists.filter { seen.add(it.id) }
        }

        /**
         * The artists of [songs] the way a library list's «Artistas destacados» counts them: each credited artist with an id, the most
         * credited first, one per name, at most [max]. Without a photo (filled later). Pure.
         */
        internal fun featuredOf(songs: List<SongItem>, max: Int): List<ArtistItem> {
            val byId = LinkedHashMap<String, String>()
            val count = HashMap<String, Int>()
            for (song in songs) {
                for (artist in song.artists) {
                    val id = artist.id?.takeIf { it.isNotBlank() } ?: continue
                    if (artist.name.isBlank()) continue
                    byId.putIfAbsent(id, artist.name)
                    count[id] = (count[id] ?: 0) + 1
                }
            }
            return byId.entries
                .sortedByDescending { count[it.key] ?: 0 }
                .distinctBy { it.value.trim().lowercase() }
                .take(max)
                .map { (id, name) -> ArtistItem(id = id, title = name, thumbnail = null, shuffleEndpoint = null, radioEndpoint = null) }
        }
    }
}
