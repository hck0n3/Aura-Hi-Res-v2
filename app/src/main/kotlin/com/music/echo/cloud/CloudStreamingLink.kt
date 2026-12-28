package iad1tya.echo.music.cloud

import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.playback.NoRepeatKey
import iad1tya.echo.music.playback.OwnFileSeeds
import iad1tya.echo.music.playback.SameSongTwin
import iad1tya.echo.music.utils.ArtistPhotoByName
import iad1tya.echo.music.utils.RelatedRelevance
import iad1tya.echo.music.utils.needsOnlineBrowseResolution
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Owner 2026-12-22 («que cuando le di ir al artista desde la nube me mande al artista en streaming», and suggestions at the foot of
 * the cloud's pages as in the rest of Aura): the cloud's artists and songs have no YouTube id. Here each gets the one of the SAME
 * artist or song, never the first result of a search. Asked once per session; a search that failed is asked again. Nothing is logged.
 */
internal object CloudStreamingLink {
    /** The longest a tap or a shelf waits for one search. */
    private const val SEARCH_WAIT_MS = 6_000L

    /** Folded artist name -> channel id; empty = YouTube Music has no artist of that name. */
    private val artists = ConcurrentHashMap<String, String>()

    /** Album and artists as asked -> its page; empty = YouTube Music has no such album. */
    private val albums = ConcurrentHashMap<String, String>()

    /** File id -> video id of the same song; empty = not found. */
    private val songs = ConcurrentHashMap<String, String>()

    /** The channel whose name IS [name] (accents, case and signs aside). Pure. */
    fun pickArtist(name: String, found: List<YTItem>): String? {
        val key = RelatedRelevance.fold(name)
        if (key.isEmpty()) return null
        return found.filterIsInstance<ArtistItem>().firstOrNull { it.id.startsWith("UC") && RelatedRelevance.fold(it.title) == key }?.id
    }

    /** The streaming page of the artist called [name]; null when there is none of that name, or the search failed. */
    suspend fun artistId(name: String): String? {
        if (ArtistPhotoByName.isPlaceholderName(name)) return null
        val key = RelatedRelevance.fold(name)
        artists[key]?.let { return it.ifEmpty { null } }
        val found = search(name.trim(), YouTube.SearchFilter.FILTER_ARTIST) ?: return null
        // Row 61: an answer with no artist at all is a degraded one, not a fact about this artist.
        if (found.none { it is ArtistItem }) return null
        return pickArtist(name, found).also { artists[key] = it.orEmpty() }
    }

    /** What a store or a file's tag adds to an album's name; «(En vivo)» or «(Taylor's Version)» name another record. */
    private val ALBUM_TAIL =
        Regex("(?i)\\s*(?:[-–—]\\s*|[(\\[]\\s*)(?:\\d{4}\\s+)?(?:single|ep|deluxe|expanded|bonus|remaster(?:ed)?)\\b[^()\\[\\]]*[)\\]]?\\s*$")

    /** The album whose name IS [title], by one of [artists]; the exact name before one that differs in its [ALBUM_TAIL]. Pure. */
    fun pickAlbum(title: String, artists: List<String>, found: List<YTItem>): String? {
        val name = RelatedRelevance.fold(title)
        val key = RelatedRelevance.fold(title.replace(ALBUM_TAIL, ""))
        if (key.isEmpty()) return null
        val by = artists.flatMapTo(HashSet()) { RelatedRelevance.nameKeys(it) + RelatedRelevance.fold(it) }.filterTo(HashSet(), String::isNotEmpty)
        val same = found.filterIsInstance<AlbumItem>().filter { album ->
            album.browseId.isNotBlank() && RelatedRelevance.fold(album.title.replace(ALBUM_TAIL, "")) == key &&
                album.artists.orEmpty().any { RelatedRelevance.fold(it.name) in by }
        }
        return (same.firstOrNull { RelatedRelevance.fold(it.title) == name } ?: same.firstOrNull())?.browseId
    }

    /** The streaming page of the album called [title] by one of [artists]; null when there is none, or the search failed. */
    suspend fun albumId(title: String, artists: List<String>): String? {
        val query = (listOf(title) + artists).joinToString(" ").trim()
        albums[query]?.let { return it.ifEmpty { null } }
        val found = search(query, YouTube.SearchFilter.FILTER_ALBUM)?.ifEmpty { null } ?: return null
        return pickAlbum(title, artists, found).also { albums[query] = it.orEmpty() }
    }

    /** The video ids of [own] files (the same songs on YouTube Music), to ask what is related to them. */
    suspend fun seedsOf(own: List<RelatedRelevance.PageSong>): List<String> = coroutineScope {
        own.map { song -> async { seedOf(song) } }.awaitAll().filterNotNull().distinct()
    }

    /** [seedsOf] when this session already knows them all; null otherwise. */
    fun cachedSeedsOf(own: List<RelatedRelevance.PageSong>): List<String>? =
        own.map { songs[it.id] ?: return null }.filter(String::isNotEmpty).distinct()

    private suspend fun seedOf(song: RelatedRelevance.PageSong): String? {
        songs[song.id]?.let { return it.ifEmpty { null } }
        val artist = song.artists.firstOrNull()?.name?.takeUnless { ArtistPhotoByName.isPlaceholderName(it) } ?: return null
        val wanted = SameSongTwin.Wanted(song.id, song.title, artist, song.durationSeconds?.takeIf { it > 0 })
        val found = search("${song.title} $artist".trim(), YouTube.SearchFilter.FILTER_SONG)?.filterIsInstance<SongItem>()?.ifEmpty { null } ?: return null
        // Another song by an artist of that very name still says what the page is about.
        val id = (OwnFileSeeds.pick(wanted, found) ?: OwnFileSeeds.guess(wanted, found))?.id
        songs[song.id] = id.orEmpty()
        return id
    }

    private suspend fun search(query: String, filter: YouTube.SearchFilter): List<YTItem>? = withTimeoutOrNull(SEARCH_WAIT_MS) {
        try {
            withContext(Dispatchers.IO) { YouTube.search(query, filter).getOrNull() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }?.items

    /**
     * Where «Ir al artista» goes from the library's [artistId]: an artist of the cloud, to its streaming page (which also shows what
     * the cloud has of it); with none of that name or no network, to its own page. Any other artist, as it was.
     */
    suspend fun artistPageId(database: MusicDatabase, artistId: String): String = withContext(Dispatchers.IO) {
        if (!needsOnlineBrowseResolution(artistId) || !database.artistHasCloudSongs(artistId)) return@withContext artistId
        database.getArtistById(artistId)?.name?.let { artistId(it) } ?: artistId
    }
}

/** Owner 2026-12-22: an artist's page shows what the cloud has of it, each song once. Pure. */
internal object CloudArtistLibrary {
    /** [own] (the liked songs) and the [cloud]'s as one list: of the same song only the best copy stays ([BestSourcePolicy]). */
    fun merge(own: List<Song>, cloud: List<Song>): List<Song> = merge(own, cloud, { it.song.isDownloaded || it.song.dateDownload != null }, ::candidateOf)

    fun <T> merge(own: List<T>, cloud: List<T>, downloaded: (T) -> Boolean, candidate: (T) -> BestSourcePolicy.Candidate): List<T> {
        if (cloud.isEmpty()) return own
        val all = (own + cloud).associateByTo(LinkedHashMap()) { candidate(it).id }
        val candidates = all.values.map(candidate)
        // A copy downloaded to the phone plays without network: it stays, and its twin of the cloud goes.
        val worse = BestSourcePolicy.bestTwins(candidates).entries
            .mapTo(HashSet()) { (id, best) -> if (downloaded(all.getValue(id)) && !downloaded(all.getValue(best))) best else id }
        val offline = candidates.filter { it.id !in worse && it.source != BestSourcePolicy.Source.CLOUD && downloaded(all.getValue(it.id)) }
        // The same file in two folders of the cloud (or beside its downloaded copy).
        val twice = candidates.filter { it.source == BestSourcePolicy.Source.CLOUD && it.id !in worse }
            .groupBy { NoRepeatKey.normalizeTitle(it.title) }.values
            .flatMapTo(HashSet()) { group ->
                val kept = ArrayList<BestSourcePolicy.Candidate>()
                group.sortedBy(BestSourcePolicy::rank).mapNotNull { c ->
                    if ((offline + kept).any { BestSourcePolicy.sameSong(it, c) }) c.id else null.also { kept += c }
                }
            }
        return all.filterKeys { it !in worse && it !in twice }.values.toList()
    }

    private fun candidateOf(song: Song) = BestSourcePolicy.Candidate(
        id = song.id,
        title = song.song.title,
        artists = song.artists.map { it.name },
        durationSeconds = song.song.duration,
        lossless = CloudAudioFiles.isLosslessMime(song.format?.mimeType),
    )

    /** The albums of the cloud the page does not already show by [shownTitles] (its streaming shelves). */
    fun <T> albumsNotShown(albums: List<T>, shownTitles: Collection<String>, title: (T) -> String): List<T> {
        if (albums.isEmpty()) return albums
        val shown = shownTitles.mapTo(HashSet(), RelatedRelevance::fold)
        return albums.filter { RelatedRelevance.fold(title(it)) !in shown }.distinctBy { RelatedRelevance.fold(title(it)) }
    }
}

/** The library's artists of the cloud called [name], whatever their accents or case; empty when there is none. */
private fun MusicDatabase.cloudArtistIds(name: String): Flow<List<String>> {
    val key = RelatedRelevance.fold(name)
    if (key.isEmpty() || ArtistPhotoByName.isPlaceholderName(name)) return flowOf(emptyList())
    return cloudArtists().map { rows -> rows.filter { RelatedRelevance.fold(it.name) == key }.map { it.id } }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun MusicDatabase.cloudAlbumsOfArtist(name: String): Flow<List<Album>> =
    cloudArtistIds(name).flatMapLatest { ids -> if (ids.isEmpty()) flowOf(emptyList()) else cloudAlbumsByArtists(ids) }

/** These songs and what the cloud has of the artist called [name] ([CloudArtistLibrary.merge]). */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun Flow<List<Song>>.withCloudSongsOf(database: MusicDatabase, name: String): Flow<List<Song>> =
    combine(
        database.cloudArtistIds(name).flatMapLatest { ids -> if (ids.isEmpty()) flowOf(emptyList()) else database.cloudSongsByArtists(ids) },
    ) { own, cloud -> CloudArtistLibrary.merge(own, cloud) }.flowOn(Dispatchers.Default)
