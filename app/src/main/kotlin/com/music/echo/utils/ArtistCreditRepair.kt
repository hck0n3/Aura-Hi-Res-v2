package iad1tya.echo.music.utils

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.isDurationText
import com.music.innertube.models.isSongTypeLabel
import com.music.innertube.models.songTypeLabels
import iad1tya.echo.music.constants.ArtistCreditTriedKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.SongArtistMap
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.models.toMediaMetadata
import io.ktor.client.plugins.ClientRequestException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import timber.log.Timber

/**
 * Row 2005 (owner 2026-12-22: «no aparece el artista, solo la duración»): a search result could be read with its length as the artist
 * («3:45»), and the song was saved like that: the library showed it, and the taste model and the queue learned from an artist that
 * does not exist. The parser no longer does it; this asks YouTube for the artists of the songs already saved.
 *
 * Only the artists of a song change, and only when YouTube names real ones: a failed request leaves it for the next start,
 * and a song answered [MAX_ANSWERS] times without a real artist (a deleted video) is not asked again.
 */
object ArtistCreditRepair {
    /** After the start's own requests (account, visitor id, the first song). */
    const val START_DELAY_MS = 20_000L
    const val BATCH = 50
    const val MAX_ANSWERS = 3
    const val MAX_REQUESTS = 40

    /** A video YouTube has had since 2009, asked only to tell «this song is unknown» from «YouTube refuses everything». */
    const val CONTROL_ID = "dQw4w9WgXcQ"

    private val _repaired = MutableStateFlow<Map<String, List<MediaMetadata.Artist>>>(emptyMap())

    /** The artists found in this session, by song id. */
    val repaired = _repaired.asStateFlow()

    /** The name is a track length, or (row 2191) the type of the search result («Canción»): never an artist. */
    fun isLengthArtist(id: String?, name: String): Boolean =
        (id == null || id.startsWith("LA")) && (isDurationText(name) || isSongTypeLabel(name))

    private fun wrongCredit(song: MediaMetadata): Boolean =
        song.artists.none { it.name.isNotBlank() } || song.artists.any { isLengthArtist(it.id, it.name) }

    /**
     * Row 2191 (owner 2026-12-23: the queues of Marcos Witt and Giovanni Rios followed nobody): [tapped] with the artists YouTube's own
     * copy of the same song ([full], the one its radio starts with) names, when the row he tapped carried none or no real one. Those
     * artists are then the song's everywhere in this session ([corrected]). Any other row is returned as it was.
     */
    fun credited(tapped: MediaMetadata, full: MediaMetadata?): MediaMetadata {
        if (full == null || full.id != tapped.id || !wrongCredit(tapped)) return tapped
        val artists = full.artists.filter { it.name.isNotBlank() }
        if (artists.isEmpty() || artists.any { isLengthArtist(it.id, it.name) }) return tapped
        _repaired.update { it + (tapped.id to artists) }
        return tapped.copy(artists = artists, album = tapped.album ?: full.album)
    }

    /** The artists of [song] that can replace a wrong credit; null when it names none. */
    fun realArtists(song: SongItem): List<MediaMetadata.Artist>? =
        song.toMediaMetadata().artists
            .filter { it.name.isNotBlank() }
            .takeIf { artists -> artists.isNotEmpty() && artists.none { isLengthArtist(it.id, it.name) } }

    /** [song] with the artists found in this session, when its own are a length. */
    fun corrected(song: MediaMetadata): MediaMetadata {
        val artists = _repaired.value[song.id] ?: return song
        return if (wrongCredit(song)) song.copy(artists = artists) else song
    }

    /** What YouTube said about some songs: the [songs] it knows, and every id it [answered] about. */
    class Answer(val songs: List<SongItem>, val answered: Set<String>)

    /**
     * Asks about [ids], [BATCH] at a time. One song YouTube does not know makes it refuse the whole list (404, checked 2026-12-22):
     * then each half is asked apart, down to that song. A refusal is only believed once YouTube has answered something in this run
     * (else [CONTROL_ID] is asked first), and a song is only given up when YouTube answers something after refusing it (else
     * [CONTROL_ID] is asked at the end): when it refuses everything, no song is blamed. Any other failure (no network, a busy
     * server) ends the run, and so do [MAX_REQUESTS] requests: the next start goes on.
     */
    suspend fun ask(
        ids: List<String>,
        isRefusal: (Throwable) -> Boolean,
        request: suspend (List<String>) -> Result<List<SongItem>>,
    ): Answer {
        val songs = ArrayList<SongItem>()
        val answered = HashSet<String>()
        val refused = HashSet<String>()
        val pending = ArrayDeque(ids.chunked(BATCH))
        var requests = 0
        var answers = false
        suspend fun controlAnswers(): Boolean = request(listOf(CONTROL_ID)).isSuccess.also {
            if (!it) Timber.tag("ArtistCreditRepair").w("ARTIST_CREDIT_REPAIR control refused after %d requests", requests)
        }
        while (pending.isNotEmpty() && requests < MAX_REQUESTS) {
            val asked = pending.removeFirst()
            val result = request(asked)
            requests++
            val error = result.exceptionOrNull()
            if (error == null) {
                answers = true
                songs += result.getOrThrow()
                answered += asked
                answered += refused
                refused.clear()
                continue
            }
            if (!isRefusal(error)) break
            if (!answers) {
                if (!controlAnswers()) break
                requests++
                answers = true
            }
            if (asked.size == 1) refused += asked else pending.addAll(0, asked.chunked((asked.size + 1) / 2))
        }
        if (refused.isNotEmpty() && controlAnswers()) answered += refused
        return Answer(songs, answered)
    }

    private fun isUnknownSong(error: Throwable): Boolean =
        error is ClientRequestException && error.response.status.value == 404

    /**
     * The stretches of a queue to put back in one player call each: from the first to the last [changed] song between two
     * [untouchable] ones, the right songs between them included as they are.
     */
    fun runs(changed: List<Boolean>, untouchable: List<Boolean>): List<IntRange> {
        val runs = ArrayList<IntRange>()
        var first = -1
        var last = -1
        for (index in 0..changed.size) {
            if (index == changed.size || untouchable[index]) {
                if (first >= 0) runs += first..last
                first = -1
            } else if (changed[index]) {
                if (first < 0) first = index
                last = index
            }
        }
        return runs
    }

    /** «songId=answers», as [ArtistCreditTriedKey] keeps it. */
    fun answers(stored: Set<String>): Map<String, Int> =
        stored.associate { it.substringBeforeLast('=') to (it.substringAfterLast('=').toIntOrNull() ?: 0) }

    /** What to keep after a run: only the songs still wrong ([wrong]), one more answer for each of [unanswered]. */
    fun afterRun(before: Map<String, Int>, wrong: Set<String>, unanswered: Set<String>): Set<String> =
        wrong.mapNotNull { id ->
            val count = (before[id] ?: 0) + (if (id in unanswered) 1 else 0)
            if (count > 0) "$id=$count" else null
        }.toSet()

    /** Repairs the saved songs and the ones in the queue ([queued]); true when any got its artists. */
    suspend fun run(context: Context, database: MusicDatabase, queued: List<MediaMetadata>): Boolean {
        val inQueue = queued.filter { song -> song.artists.any { isLengthArtist(it.id, it.name) } }.map { it.id }
        val wrong = (database.songIdsWithLengthAsArtist() + database.songIdsWithArtistNamed(songTypeLabels) + inQueue).distinct()
        if (wrong.isEmpty()) return false
        val before = answers(context.dataStore.data.first()[ArtistCreditTriedKey].orEmpty())
        val ids = wrong.filter { (before[it] ?: 0) < MAX_ANSWERS }
        if (ids.isEmpty()) return false
        val answer = ask(ids, ::isUnknownSong) { YouTube.queue(it) }
        val asked = ids.toSet()
        val found = answer.songs
            .filter { it.id in asked }
            .mapNotNull { song -> realArtists(song)?.let { song.id to it } }
        val unanswered = answer.answered - found.map { it.first }.toSet()
        _repaired.update { it + found }
        found.chunked(BATCH).forEach { batch ->
            runCatching {
                database.withTransaction {
                    batch.forEach { (songId, artists) -> replaceArtists(songId, artists) }
                    deleteUnusedLengthArtists()
                    deleteUnusedArtistsNamed(songTypeLabels)
                }
            }.onFailure { Timber.tag("ArtistCreditRepair").w("ARTIST_CREDIT_REPAIR batch not saved: %s", it.javaClass.simpleName) }
        }
        if (unanswered.isNotEmpty() || before.isNotEmpty()) {
            val keep = afterRun(before, wrong.toSet() - _repaired.value.keys, unanswered)
            context.dataStore.edit { it[ArtistCreditTriedKey] = keep }
        }
        // Privacy (AGENTS rule 4): counts only.
        Timber.tag("ArtistCreditRepair").i("ARTIST_CREDIT_REPAIR fixed=%d of %d", found.size, ids.size)
        return found.isNotEmpty()
    }

    private fun MusicDatabase.replaceArtists(songId: String, artists: List<MediaMetadata.Artist>) {
        // Not in the library (only queued), deleted meanwhile, or already right: nothing to write.
        val saved = getSongByIdBlocking(songId) ?: return
        if (saved.artists.none { isLengthArtist(it.id, it.name) }) return
        deleteSongArtistMaps(songId)
        artists.forEachIndexed { index, artist ->
            val artistId = artist.id ?: artistByName(artist.name)?.id ?: ArtistEntity.generateArtistId()
            insert(ArtistEntity(id = artistId, name = artist.name, channelId = artist.id))
            insert(SongArtistMap(songId = songId, artistId = artistId, position = index))
        }
    }
}
