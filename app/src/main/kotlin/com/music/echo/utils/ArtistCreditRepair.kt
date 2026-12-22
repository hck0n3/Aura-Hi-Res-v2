package iad1tya.echo.music.utils

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.isDurationText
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

    private val _repaired = MutableStateFlow<Map<String, List<MediaMetadata.Artist>>>(emptyMap())

    /** The artists found in this session, by song id. */
    val repaired = _repaired.asStateFlow()

    fun isLengthArtist(id: String?, name: String): Boolean = (id == null || id.startsWith("LA")) && isDurationText(name)

    /** The artists of [song] that can replace a wrong credit; null when it names none. */
    fun realArtists(song: SongItem): List<MediaMetadata.Artist>? =
        song.toMediaMetadata().artists
            .filter { it.name.isNotBlank() }
            .takeIf { artists -> artists.isNotEmpty() && artists.none { isLengthArtist(it.id, it.name) } }

    /** [song] with the artists found in this session, when its own are a length. */
    fun corrected(song: MediaMetadata): MediaMetadata {
        val artists = _repaired.value[song.id] ?: return song
        return if (song.artists.any { isLengthArtist(it.id, it.name) }) song.copy(artists = artists) else song
    }

    /** What YouTube said about some songs: the [songs] it knows, and every id it [answered] about. */
    class Answer(val songs: List<SongItem>, val answered: Set<String>)

    /**
     * One song YouTube does not know makes it refuse the whole list (404, checked 2026-12-22): then each half is asked apart, down
     * to that song. Any other failure (no network, a busy server) answers nothing.
     */
    suspend fun ask(
        ids: List<String>,
        isRefusal: (Throwable) -> Boolean,
        request: suspend (List<String>) -> Result<List<SongItem>>,
    ): Answer {
        val result = request(ids)
        val error = result.exceptionOrNull() ?: return Answer(result.getOrThrow(), ids.toSet())
        if (!isRefusal(error)) return Answer(emptyList(), emptySet())
        if (ids.size == 1) return Answer(emptyList(), ids.toSet())
        val halves = ids.chunked((ids.size + 1) / 2).map { ask(it, isRefusal, request) }
        return Answer(halves.flatMap { it.songs }, halves.flatMap { it.answered }.toSet())
    }

    private fun isUnknownSong(error: Throwable): Boolean =
        error is ClientRequestException && error.response.status.value in setOf(400, 404)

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
        val wrong = (database.songIdsWithLengthAsArtist() + inQueue).distinct()
        if (wrong.isEmpty()) return false
        val before = answers(context.dataStore.data.first()[ArtistCreditTriedKey].orEmpty())
        val ids = wrong.filter { (before[it] ?: 0) < MAX_ANSWERS }
        if (ids.isEmpty()) return false
        val unanswered = HashSet<String>()
        var fixed = 0
        ids.chunked(BATCH).forEach { batch ->
            val answer = ask(batch, ::isUnknownSong) { YouTube.queue(it) }
            val found = answer.songs
                .filter { it.id in batch }
                .mapNotNull { song -> realArtists(song)?.let { song.id to it } }
            unanswered += answer.answered - found.map { it.first }.toSet()
            if (found.isEmpty()) return@forEach
            _repaired.update { it + found }
            fixed += found.size
            runCatching {
                database.withTransaction {
                    found.forEach { (songId, artists) -> replaceArtists(songId, artists) }
                    deleteUnusedLengthArtists()
                }
            }.onFailure { Timber.tag("ArtistCreditRepair").w("ARTIST_CREDIT_REPAIR batch not saved: %s", it.javaClass.simpleName) }
        }
        if (unanswered.isNotEmpty() || before.isNotEmpty()) {
            val keep = afterRun(before, wrong.toSet() - _repaired.value.keys, unanswered)
            context.dataStore.edit { it[ArtistCreditTriedKey] = keep }
        }
        // Privacy (AGENTS rule 4): counts only.
        Timber.tag("ArtistCreditRepair").i("ARTIST_CREDIT_REPAIR fixed=%d of %d", fixed, ids.size)
        return fixed > 0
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
