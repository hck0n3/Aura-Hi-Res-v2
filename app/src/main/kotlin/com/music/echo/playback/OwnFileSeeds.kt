package iad1tya.echo.music.playback

import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import iad1tya.echo.music.R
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

    /** What to look [song] up by. A file with no artist tag is often named «Artist - Title»; null when nothing says who sings it. */
    fun wanted(song: MediaMetadata, unknownArtist: String): SameSongTwin.Wanted? {
        val artist = song.artists.firstOrNull()?.name?.trim()?.takeIf { it.isNotEmpty() && !it.equals(unknownArtist, ignoreCase = true) }
        val length = song.duration.takeIf { it > 0 }
        if (artist != null) return song.title.trim().takeIf { it.isNotEmpty() }?.let { SameSongTwin.Wanted(song.id, it, artist, length) }
        val parts = song.title.trim().replace(trackNumber, "").split(dash, limit = 2).map { it.trim() }
        if (parts.size < 2 || parts.any { it.isEmpty() } || parts[0].all { it.isDigit() }) return null
        return SameSongTwin.Wanted(song.id, parts[1], parts[0], length)
    }

    /** The same song (title and lead artist, the closest length first); else another song by the same artist; never another artist's. */
    fun pick(wanted: SameSongTwin.Wanted, candidates: List<SongItem>): SongItem? {
        val artist = artistKey(wanted.artist) ?: return null
        val theirs = candidates.filter { it.id.isNotBlank() && !it.unavailable && artistKey(it.artists.firstOrNull()?.name) == artist }
        val key = NoRepeatKey.versionOf(wanted.title, wanted.artist)
        return theirs.filter { NoRepeatKey.versionOf(it.title, it.artists.firstOrNull()?.name) == key }
            .minByOrNull { c ->
                val a = wanted.durationS
                val b = c.duration
                if (a != null && b != null) kotlin.math.abs(a - b) else Int.MAX_VALUE
            } ?: theirs.firstOrNull()
    }

    private fun artistKey(name: String?): String? = NoRepeatKey.queueOf("", name).substringAfterLast('|').takeIf { it.isNotEmpty() }

    /**
     * The songs of [pool] to look up for this batch: none while [unspent] seeds are still to be used; otherwise a sample of those not
     * answered yet ([answered]), a different one each time (the same folder must not always continue the same way), one per artist first.
     */
    fun toLookUp(
        pool: List<MediaMetadata>,
        isOwnFile: (String) -> Boolean,
        answered: (String) -> Boolean,
        unspent: Int,
        random: Random,
    ): List<MediaMetadata> {
        val room = PER_ROUND - unspent
        if (room <= 0) return emptyList()
        val open = pool.filter { isOwnFile(it.id) && !answered(it.id) }.shuffled(random)
        val onePerArtist = open.distinctBy { it.artists.firstOrNull()?.name?.trim()?.lowercase() }
        return (onePerArtist + open).distinctBy { it.id }.take(room)
    }
}

/** What was found for each of the user's own files, for as long as the service lives. */
internal class OwnFileSeedState {
    /** File id -> YouTube id. */
    val seeds = ConcurrentHashMap<String, String>()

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

/** Looks [song], one of the user's own files, up once. False when the search failed (the next batch asks again). */
internal suspend fun MusicService.lookUpOwnFileSeed(song: MediaMetadata): Boolean {
    val state = ownFileSeeds
    if (song.id in state.answered) return true
    val wanted = OwnFileSeeds.wanted(song, getString(R.string.unknown_artist))
    if (wanted == null) {
        state.answered += song.id
        return true
    }
    val found = withTimeoutOrNull(LOOKUP_WAIT_MS) {
        try {
            withContext(Dispatchers.IO) {
                YouTube.search("${wanted.title} ${wanted.artist.orEmpty()}".trim(), YouTube.SearchFilter.FILTER_SONG).getOrNull()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }?.items?.filterIsInstance<SongItem>() ?: return false
    OwnFileSeeds.pick(wanted, found)?.let { hit ->
        state.seeds[song.id] = hit.id
        val channel = hit.artists.firstOrNull()?.id?.takeIf { it.startsWith("UC") }
        if (channel != null) wanted.artist?.let { state.channels[it.trim().lowercase()] = channel }
    }
    state.answered += song.id
    return true
}

/**
 * Finds seeds for the user's own files in the collection the queue continues, a few per batch, and anchors a queue that started from
 * ONE own file on it, as a single YouTube song is. False when a search failed.
 */
internal suspend fun MusicService.prepareOwnFileSeeds(generation: Int): Boolean {
    val pool = radioSeedPool
    if (pool.none { it.id.isLocalMediaId() }) return true
    val lookUp = OwnFileSeeds.toLookUp(
        pool = pool,
        isOwnFile = { it.isLocalMediaId() },
        answered = { it in ownFileSeeds.answered },
        unspent = pool.mapNotNull { radioSeedIdOf(it.id) }.distinct().count { it !in contextSeedHistory },
        random = randomSeedSource,
    )
    val ok = coroutineScope { lookUp.map { async { lookUpOwnFileSeed(it) } }.awaitAll() }.all { it }
    // Counts only (AGENTS.md rule 4).
    if (lookUp.isNotEmpty()) {
        Timber.tag(MusicService.TAG).i("OWN_FILE_SEEDS asked=%d failed=%b found=%d of %d", lookUp.size, !ok, pool.count { radioSeedIdOf(it.id) != null }, pool.size)
    }
    if (queueGeneration == generation && radioAnchorId == null) {
        pool.singleOrNull()?.let { radioSeedIdOf(it.id) }?.let { radioAnchorId = it }
    }
    return ok
}
