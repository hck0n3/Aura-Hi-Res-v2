package iad1tya.echo.music.playback

import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import iad1tya.echo.music.R
import iad1tya.echo.music.localmedia.localArtistId
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.utils.isLocalMediaId
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/**
 * Owner 2026-12-21 («la cola infinita cuando un artista termina y está en la nube también la quiero… cuando termine la carpeta del
 * artista o álbum del artista que estoy reproduciendo»): the user's own files (cloud or phone) have no YouTube id, so a finished
 * folder or album of them gave the smart queue nothing to grow from but one unchecked search of its last song, and from the second
 * batch on whatever filler was playing. Here each of its songs gets the id of the SAME song on YouTube Music, used only as a seed:
 * what plays is always the user's own file. Pure part.
 */
internal object OwnFileSeeds {
    /** Songs of the collection looked up per batch: as many as the engine takes seeds. */
    const val PER_ROUND = 5

    private val trackNumber = Regex("""^\d{1,3}\s*[-._)]\s*""")
    private val dash = Regex("""\s+[-–—]\s+""")

    /**
     * [song] as its file says it. A file with no artist tag is often named «Artist - Title»: read that way, the queue knows who sings
     * it, so its style, language and faith are judged by the real artist. Anything else comes back as it is.
     */
    fun named(song: MediaMetadata, unknownArtist: String): MediaMetadata {
        if (artistOf(song, unknownArtist) != null) return song
        val parts = song.title.trim().replace(trackNumber, "").split(dash, limit = 2).map { it.trim() }
        if (parts.size < 2 || parts.any { it.isEmpty() } || parts[0].all { it.isDigit() }) return song
        return song.copy(title = parts[1], artists = listOf(MediaMetadata.Artist(localArtistId(parts[0]), parts[0])))
    }

    private fun artistOf(song: MediaMetadata, unknownArtist: String): String? =
        song.artists.firstOrNull()?.name?.trim()?.takeIf { it.isNotEmpty() && !it.equals(unknownArtist, ignoreCase = true) }

    /** What to look [song] up by; null when nothing says who sings it. */
    fun wanted(song: MediaMetadata, unknownArtist: String): SameSongTwin.Wanted? {
        val named = named(song, unknownArtist)
        val artist = artistOf(named, unknownArtist) ?: return null
        val title = named.title.trim().takeIf { it.isNotEmpty() } ?: return null
        return SameSongTwin.Wanted(song.id, title, artist, song.duration.takeIf { it > 0 })
    }

    /** The same song: title and lead artist, the closest length first. */
    fun pick(wanted: SameSongTwin.Wanted, candidates: List<SongItem>): SongItem? {
        val key = NoRepeatKey.versionOf(wanted.title, wanted.artist)
        return candidates.filter { it.id.isNotBlank() && !it.unavailable && NoRepeatKey.versionOf(it.title, it.artists.firstOrNull()?.name) == key }
            .minByOrNull { c ->
                val a = wanted.durationS
                val b = c.duration
                if (a != null && b != null) kotlin.math.abs(a - b) else Int.MAX_VALUE
            }
    }

    /**
     * Only for the queue's very last source, when nothing else landed (its songs still pass the gate): another song by an artist of
     * that NAME, who may be a namesake, so never a seed before that; for a file nobody can name, the first answer.
     */
    fun guess(wanted: SameSongTwin.Wanted?, candidates: List<SongItem>): SongItem? {
        val usable = candidates.filter { it.id.isNotBlank() && !it.unavailable }
        if (wanted == null) return usable.firstOrNull()
        val artist = artistKey(wanted.artist) ?: return null
        return usable.firstOrNull { artistKey(it.artists.firstOrNull()?.name) == artist }
    }

    private fun artistKey(name: String?): String? = NoRepeatKey.queueOf("", name).substringAfterLast('|').takeIf { it.isNotEmpty() }

    /**
     * The own files to look up for this batch: [playing] when it is one, then, while fewer than [PER_ROUND] seeds are still [unspent],
     * a sample of [pool] not answered yet ([answered]): a different one each time (the same folder must not always continue the same
     * way), one per artist first.
     */
    fun toLookUp(
        playing: MediaMetadata,
        pool: List<MediaMetadata>,
        isOwnFile: (String) -> Boolean,
        answered: (String) -> Boolean,
        unspent: Int,
        random: Random,
    ): List<MediaMetadata> {
        fun open(song: MediaMetadata) = isOwnFile(song.id) && !answered(song.id)
        val first = listOf(playing).filter(::open)
        val sample = if (unspent >= PER_ROUND) emptyList() else pool.filter(::open).shuffled(random)
        val onePerArtist = sample.distinctBy { it.artists.firstOrNull()?.name?.trim()?.lowercase() }
        return (first + onePerArtist + sample).distinctBy { it.id }.take(maxOf(first.size, PER_ROUND - unspent))
    }
}

/** What was found for each of the user's own files, for as long as the service lives. */
internal class OwnFileSeedState {
    /** File id -> YouTube id of the same song. */
    val seeds = ConcurrentHashMap<String, String>()

    /** File id -> YouTube id of [OwnFileSeeds.guess], when the song itself was not found. */
    val guesses = ConcurrentHashMap<String, String>()

    /** The collection whose songs are already in the no-repeat memory under the names read from their files. */
    @Volatile var keyedPool: List<MediaMetadata>? = null

    /** Files YouTube answered about, found or not: never asked again. A search that failed is not here. */
    val answered: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Lead artist (lower case) -> YouTube channel, which the files' tags lack: the artist's page says its style and its faith. */
    val channels = ConcurrentHashMap<String, String>()

    fun withChannel(artist: MediaMetadata.Artist): MediaMetadata.Artist =
        if (artist.id?.startsWith("UC") == true) artist else channels[artist.name.trim().lowercase()]?.let { artist.copy(id = it) } ?: artist
}

/** The longest one batch waits for these lookups; a slower one counts as failed and is asked again with the next batch. */
private const val LOOKUP_WAIT_MS = 6_000L

/** The id to seed a radio from: [mediaId] itself, or what was found for the user's own file. Null for a direct link or an unknown file. */
internal fun MusicService.radioSeedIdOf(mediaId: String): String? = when {
    mediaId.isLocalMediaId() -> ownFileSeeds.seeds[mediaId]
    mediaId.startsWith("http", ignoreCase = true) -> null
    else -> mediaId
}

/** The user's own files among these, with the artist and title their file names say when their tags do not ([OwnFileSeeds.named]). */
internal fun MusicService.ownFilesNamed(songs: List<MediaMetadata>): List<MediaMetadata> {
    val unknown = getString(R.string.unknown_artist)
    return songs.map { if (it.id.isLocalMediaId()) OwnFileSeeds.named(it, unknown) else it }
}

/** Looks [song], one of the user's own files, up once. False when the search failed (a later batch asks again). */
private suspend fun MusicService.lookUpOwnFileSeed(song: MediaMetadata): Boolean {
    val state = ownFileSeeds
    val wanted = OwnFileSeeds.wanted(song, getString(R.string.unknown_artist))
    val query = if (wanted != null) "${wanted.title} ${wanted.artist.orEmpty()}".trim() else song.title.trim()
    if (query.isEmpty()) {
        state.answered += song.id
        return true
    }
    val found = withTimeoutOrNull(LOOKUP_WAIT_MS) {
        try {
            withContext(Dispatchers.IO) { YouTube.search(query, YouTube.SearchFilter.FILTER_SONG).getOrNull() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }?.items?.filterIsInstance<SongItem>() ?: return false
    val same = wanted?.let { OwnFileSeeds.pick(it, found) }
    if (same != null) {
        state.seeds[song.id] = same.id
        val channel = same.artists.firstOrNull()?.id?.takeIf { it.startsWith("UC") }
        if (channel != null) wanted?.artist?.let { state.channels[it.trim().lowercase()] = channel }
    } else {
        OwnFileSeeds.guess(wanted, found)?.let { state.guesses[song.id] = it.id }
    }
    state.answered += song.id
    return true
}

/**
 * Finds seeds for [playing] and for the user's own files in the collection the queue continues, a few per batch, and anchors a queue
 * that started from ONE own file on it, as a single YouTube song is. False when a search failed. Costs nothing without own files.
 */
internal suspend fun MusicService.prepareOwnFileSeeds(playing: MediaMetadata, generation: Int): Boolean {
    val pool = radioSeedPool
    if (!playing.id.isLocalMediaId() && pool.none { it.id.isLocalMediaId() }) return true
    val lookUp = OwnFileSeeds.toLookUp(
        playing = playing,
        pool = pool,
        isOwnFile = { it.isLocalMediaId() },
        answered = { it in ownFileSeeds.answered },
        unspent = pool.mapNotNull { radioSeedIdOf(it.id) }.distinct().count { it !in contextSeedHistory },
        random = randomSeedSource,
    )
    val ok = coroutineScope { lookUp.map { async { lookUpOwnFileSeed(it) } }.awaitAll() }.all { it }
    if (queueGeneration != generation) return ok
    val own = pool.filter { it.id.isLocalMediaId() }
    // Counts only (AGENTS.md rule 4).
    if (lookUp.isNotEmpty()) {
        Timber.tag(MusicService.TAG).i("OWN_FILE_SEEDS asked=%d failed=%b found=%d of %d", lookUp.size, !ok, own.count { radioSeedIdOf(it.id) != null }, own.size)
    }
    // The same songs on YouTube were just heard as files: they never come back as «new» ones.
    sessionPlayedIds.addAll(own.mapNotNull { radioSeedIdOf(it.id) })
    if (ownFileSeeds.keyedPool !== pool) {
        val keys = withContext(Dispatchers.Default) { own.map { NoRepeatKey.queueOf(it.title, it.artists.firstOrNull()?.name) } }
        if (queueGeneration != generation) return ok
        sessionPlayedDedupKeys.addAll(keys)
        ownFileSeeds.keyedPool = pool
    }
    val only = pool.singleOrNull()?.takeIf { it.id.isLocalMediaId() }
    if (only != null && radioAnchorId == null) {
        radioAnchorId = radioSeedIdOf(only.id)
        radioAnchorMetadata = only
    }
    return ok
}
