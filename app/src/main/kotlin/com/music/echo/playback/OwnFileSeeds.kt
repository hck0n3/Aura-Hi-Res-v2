package iad1tya.echo.music.playback

import androidx.media3.common.MediaItem
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import iad1tya.echo.music.R
import iad1tya.echo.music.cloud.CloudLibraryStore
import iad1tya.echo.music.cloud.CloudStreamingLink
import iad1tya.echo.music.cloud.CloudStreams
import iad1tya.echo.music.cloud.isCloudSongId
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.localmedia.localArtistId
import iad1tya.echo.music.lyrics.LyricsQuery
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.playlistimport.RequestArtistTargets
import iad1tya.echo.music.utils.ArtistPhotoByName
import iad1tya.echo.music.utils.RelatedRelevance
import iad1tya.echo.music.utils.isLocalMediaId
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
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
    private val featured = Regex("""\s+(feat|ft|featuring)\b.*$""", RegexOption.IGNORE_CASE)

    /**
     * [song] as its file says it. A file with no artist tag is often named «Artist - Title»: read that way, the queue knows who sings
     * it, so its style, language and faith are judged by the real artist. Anything else comes back as it is.
     */
    fun named(song: MediaMetadata, unknownArtist: String): MediaMetadata {
        if (artistOf(song, unknownArtist) != null) {
            val artists = song.artists.map { it.copy(name = lead(it.name)) }
            return if (artists == song.artists) song else song.copy(artists = artists)
        }
        val parts = unnumbered(spaced(song.title)).split(dash, limit = 2).map { it.trim() }
        if (parts.size < 2 || parts.any { it.isEmpty() } || parts[0].all { it.isDigit() }) return song
        val artist = lead(parts[0])
        return song.copy(title = parts[1], artists = listOf(MediaMetadata.Artist(localArtistId(artist), artist)))
    }

    /** «Baby_Nory» and «Baby Nory Feat Ale» are Baby Nory. */
    private fun lead(name: String): String = spaced(name).replace(featured, "").ifEmpty { name }

    private fun artistOf(song: MediaMetadata, unknownArtist: String): String? =
        song.artists.firstOrNull()?.name?.trim()?.takeIf { it.isNotEmpty() && !it.equals(unknownArtist, ignoreCase = true) }

    /** What to look [song] up by; null when nothing says who sings it. */
    fun wanted(song: MediaMetadata, unknownArtist: String): SameSongTwin.Wanted? {
        val named = named(song, unknownArtist)
        val artist = artistOf(named, unknownArtist) ?: return null
        val title = tidy(named.title, artist).takeIf { it.isNotEmpty() } ?: return null
        return SameSongTwin.Wanted(song.id, title, artist, song.duration.takeIf { it > 0 })
    }

    /** «Baby_Nory_-_Al_Corazon», a name a file system wrote, as words. */
    private fun spaced(title: String): String =
        title.replace('_', ' ').trim().replace(Regex("""\s+"""), " ")

    /**
     * Row 2193: the song's own name in a [title] that is still the file's: without the track number, «(Video Oficial)» and the like, nor
     * the singer's name when it is written before or after a dash. A title that is already one comes back as it is.
     */
    fun tidy(title: String, artist: String): String {
        val clean = LyricsQuery.cleanTitle(unnumbered(spaced(title)))
        val parts = clean.split(dash).map { it.trim() }.filter { it.isNotEmpty() }
        val singer = RelatedRelevance.fold(artist)
        if (parts.size < 2 || singer.isEmpty()) return clean
        val first = RelatedRelevance.fold(parts.first())
        return when {
            first == singer || first.startsWith("$singer ") -> parts.drop(1).joinToString(" - ")
            RelatedRelevance.fold(lead(parts.last())) == singer -> parts.dropLast(1).joinToString(" - ")
            else -> clean
        }
    }

    /**
     * Row 2193: an own file as the song it is, for the no-repeat memory only: its title without what a file name adds, so the file and
     * its streaming copy are one song. A streaming song's title is never read this way («505 - Live» is «505»).
     */
    fun asSong(file: MediaMetadata, unknownArtist: String): MediaMetadata {
        val named = named(file, unknownArtist)
        val artist = artistOf(named, unknownArtist) ?: return named
        val title = tidy(named.title, artist)
        // «Baby Nory Al Corazon», with nothing between the two.
        val words = title.split(' ')
        val rest = words.drop(spaced(artist).split(' ').size)
        val glued = rest.isNotEmpty() && RelatedRelevance.fold(words.dropLast(rest.size).joinToString(" ")) == RelatedRelevance.fold(artist)
        return named.copy(title = if (glued) rest.joinToString(" ") else title)
    }

    /** «01 - Song» without its number; «505 - Live» is the song «505», and keeps it. */
    private fun unnumbered(title: String): String {
        val rest = title.replace(trackNumber, "").trim()
        fun version(tail: String) = NoRepeatKey.queueOf("x - $tail", null) == NoRepeatKey.queueOf("x", null)
        val words = rest.split(' ')
        // It must START with the version («12 - Al Corazon En Vivo» is track 12).
        val versionTail = !title.startsWith("0") && version(rest) && (version(words[0]) || version(words.take(2).joinToString(" ")))
        return if (rest.isEmpty() || versionTail) title else rest
    }

    /**
     * Row 2193 (owner 2026-12-23, a song of his cloud ended and the smart queue stopped: «¿cómo no vas a encontrar con qué seguir?») — the
     * singer the queue goes on with when it is made of the user's own files: the one ALL of [pool] is credited to, the lead of [playing]
     * first. With [any] (nothing else was found), the lead of [playing], or of the last own file. Null without own files.
     */
    fun singer(
        playing: MediaMetadata,
        pool: List<MediaMetadata>,
        isOwnFile: (String) -> Boolean,
        unknownArtist: String,
        any: Boolean = false,
    ): String? {
        val songs = pool.ifEmpty { listOf(playing) }.map { if (isOwnFile(it.id)) named(it, unknownArtist) else it }
        val own = songs.filter { isOwnFile(it.id) }
        if (own.isEmpty()) return null
        fun names(song: MediaMetadata) = song.artists.map { it.name.trim() }.filter { it.isNotEmpty() && !ArtistPhotoByName.isPlaceholderName(it, unknownArtist) }
        val last = songs.lastOrNull { it.id == playing.id } ?: own.last()
        if (any) return names(last).firstOrNull() ?: own.asReversed().firstNotNullOfOrNull { names(it).firstOrNull() }
        val credited = songs.map { song -> names(song).mapTo(HashSet()) { RelatedRelevance.fold(it) } }
        return (names(last) + own.flatMap(::names)).firstOrNull { name -> RelatedRelevance.fold(name).let { key -> credited.all { key in it } } }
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

    /** Folded singer -> the page with exactly that name, which may be a namesake's: never in [channels], which judge style and faith. */
    val pages = ConcurrentHashMap<String, String>()

    /** File id -> the metadata it had and its [OwnFileSeeds.asSong], worked out once: a whole queue is compared at each end of batch. */
    val songs = ConcurrentHashMap<String, Pair<MediaMetadata, MediaMetadata>>()

    /** Files YouTube answered about, found or not: never asked again. A search that failed is not here. */
    val answered: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Row 2332: a queue ([MusicService.queueGeneration], [ExactStyleState.faithRebuilds]) and the own files that no filter level let into it. */
    @Volatile var refused: Pair<Pair<Int, Int>, Set<String>>? = null

    /** The last singer asked for by [ownFileSingerSongs] (folded) and their songs. */
    @Volatile var catalogue: Pair<String, List<MediaItem>>? = null
    @Volatile var catalogueAt = 0L

    /** Lead artist ([RelatedRelevance.fold]) -> YouTube channel, which the files' tags lack: the artist's page says its style and its faith. */
    val channels = ConcurrentHashMap<String, String>()

    fun withChannel(artist: MediaMetadata.Artist): MediaMetadata.Artist =
        if (artist.id?.startsWith("UC") == true) artist else channels[RelatedRelevance.fold(artist.name)]?.let { artist.copy(id = it) } ?: artist
}

/** Songs taken per batch from a cloud that has not been asked for one yet: too few to run the queue into the ground if it is gone. */
private const val UNPROVEN_FILES = 2

/** Files read at once of the whole library when the queue goes on with any of them. */
private const val OWN_LIBRARY_SAMPLE = 200

/** How long [ownFileSingerSongs] keeps a singer's songs: a page that failed halfway is asked for again. */
private const val CATALOGUE_KEPT_MS = 30 * 60_000L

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

/** [song] as the no-repeat memory knows it ([OwnFileSeeds.asSong]); a streaming song as it is. */
internal fun MusicService.asSong(song: MediaMetadata): MediaMetadata =
    if (!song.id.isLocalMediaId()) song else {
        ownFileSeeds.songs[song.id]?.takeIf { it.first.title == song.title && it.first.artists == song.artists }?.second
            ?: OwnFileSeeds.asSong(song, getString(R.string.unknown_artist)).also { ownFileSeeds.songs[song.id] = song to it }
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
        if (channel != null) wanted?.artist?.let { state.channels[RelatedRelevance.fold(it)] = channel }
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
        val keys = withContext(Dispatchers.Default) { own.map { asSong(it) }.map { NoRepeatKey.queueOf(it.title, it.artists.firstOrNull()?.name) } }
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

/**
 * Row 2193: the user's other files of [name] that are still [playable], for a queue of theirs to go on with. Those of a disconnected
 * cloud stay in the library and would fail one after another: a cloud's songs only when it opened one last time it was asked
 * ([CloudStreams.answers]); one nobody asked yet (its song of [pool] came from the cache) gives [UNPROVEN_FILES].
 * Row 2332: with no [name], any of the user's files: at random, a library can hold thousands, until [OWN_LIBRARY_SAMPLE] of them can play, those of [last] at the end.
 */
internal suspend fun MusicService.ownFilesOf(
    name: String?,
    pool: List<MediaMetadata>,
    last: Set<String> = emptySet(),
    playable: (MediaItem) -> Boolean,
): List<MediaItem> = withContext(Dispatchers.IO) {
    val songs = if (name == null) emptyList() else {
        runCatching { database.artistLibraryOrLikedSongs("", name).first() }.getOrDefault(emptyList()).filter { it.song.isLocal }
    }
    val ids = if (name != null) songs.map { it.id } else runCatching { database.localSongIds() }.getOrDefault(emptyList())
    val remotes = if (ids.none { it.isCloudSongId() }) emptyMap() else {
        runCatching { CloudLibraryStore.read(this@ownFilesOf).files.associate { it.id to it.remote } }.getOrDefault(emptyMap())
    }
    val unasked = pool.mapNotNullTo(HashSet()) { remotes[it.id] }.filterTo(HashSet()) { CloudStreams.answers(it) == null }
    fun opens(id: String) = !id.isCloudSongId() || remotes[id]?.let { r -> r in unasked || CloudStreams.answers(r) == true } == true
    val files = if (name != null) songs.map { it.toMediaItem() }.filter(playable).filter { opens(it.mediaId) } else buildList<MediaItem> {
        for (some in ids.filter(::opens).shuffled().sortedBy { (if (remotes[it] in unasked) 2 else 0) + (if (it in last) 1 else 0) }.chunked(OWN_LIBRARY_SAMPLE)) {
            ensureActive()
            val read = runCatching { database.getSongsByIds(some) }.getOrDefault(emptyList())
            addAll(read.filter { !it.song.isVideo }.map { it.toMediaItem() }.filter(playable).shuffled())
            if (size >= OWN_LIBRARY_SAMPLE) break
        }
    }
    val (sure, unsure) = files
        .partition { !it.mediaId.isCloudSongId() || remotes[it.mediaId] !in unasked }
    sure.ifEmpty { unsure.take(UNPROVEN_FILES) }
}

/**
 * Row 2193: [name]'s songs on YouTube Music: by the channel the user's own songs proved, else the page with exactly that name, else only
 * songs credited to exactly that name. Null when YouTube did not answer; an answer is kept while the same singer goes on. Only
 * candidates: every one goes through the gate and the no-repeat memory.
 */
internal suspend fun MusicService.ownFileSingerSongs(name: String, playing: MediaMetadata): List<MediaItem>? {
    val state = ownFileSeeds
    val key = RelatedRelevance.fold(name)
    val songs = state.catalogue?.takeIf { it.first == key && System.currentTimeMillis() - state.catalogueAt < CATALOGUE_KEPT_MS }?.second ?: withContext(Dispatchers.IO) {
        val channel = state.channels[key] ?: state.pages[key] ?: CloudStreamingLink.artistId(name)?.also { state.pages[key] = it }
        requestArtistCatalogue(RequestArtistTargets.Lock(name, channel))
            ?.filter { mi -> channel != null || mi.metadata?.artists?.firstOrNull()?.name?.let { RelatedRelevance.fold(it) } == key }
    }?.also {
        // Without the singer's page, or with nothing in it, the answer may be a failed search: not kept.
        if (it.isNotEmpty() && (state.channels.containsKey(key) || state.pages.containsKey(key))) {
            state.catalogue = key to it
            state.catalogueAt = System.currentTimeMillis()
        }
    } ?: return null
    // Once that singer has nothing unheard left, the very last source grows from one of their songs.
    songs.firstOrNull()?.let { if (playing.id.isLocalMediaId()) state.guesses.putIfAbsent(playing.id, it.mediaId) }
    return songs
}

/** Row 2193: the user's files may spell the singer otherwise («Hector Lavoe»): the queue knows them by YouTube's name too, or it caps them. */
internal fun MusicService.spellSingerAs(online: List<MediaItem>, singer: String) {
    val key = RelatedRelevance.fold(singer)
    val spelled = online.firstNotNullOfOrNull { mi -> mi.metadata?.artists?.firstOrNull()?.name?.takeIf { RelatedRelevance.fold(it) == key } }
    if (spelled == null || spelled.equals(singer, ignoreCase = true)) return
    fun MediaMetadata.spelled() = if (!id.isLocalMediaId()) this else {
        copy(artists = artists.map { if (RelatedRelevance.fold(it.name) == key) it.copy(name = spelled) else it })
    }
    radioSeedPool = radioSeedPool.map { it.spelled() }
    radioAnchorMetadata = radioAnchorMetadata?.spelled()
    contextProfile = contextProfile?.let { it.copy(artistSet = it.artistSet + spelled.trim().lowercase()) }
}
