package iad1tya.echo.music.utils

import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.isDurationText
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.SongArtistMap
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.models.toMediaMetadata
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import timber.log.Timber

/**
 * Row 1850 (owner 2026-12-22: «no aparece el artista, solo la duración»): a search result could be read with its length as the artist
 * («3:45»), and the song was saved like that: the library showed it, and the taste model and the queue learned from an artist that
 * does not exist. The parser no longer does it; this asks YouTube for the artists of the songs already saved.
 *
 * Only the artists of a song change, and only when YouTube names real ones: a failed or empty answer leaves it for the next start.
 */
object ArtistCreditRepair {
    /** After the start's own requests (account, visitor id, the first song). */
    const val START_DELAY_MS = 20_000L
    const val BATCH = 50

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

    /** Repairs the saved songs and the ones in the queue ([queued]); true when any got its artists. */
    suspend fun run(database: MusicDatabase, queued: List<MediaMetadata>): Boolean {
        val inQueue = queued.filter { song -> song.artists.any { isLengthArtist(it.id, it.name) } }.map { it.id }
        val ids = (database.songIdsWithLengthAsArtist() + inQueue).distinct()
        if (ids.isEmpty()) return false
        var fixed = 0
        ids.chunked(BATCH).forEach { batch ->
            val found = YouTube.queue(batch).getOrNull().orEmpty()
                .filter { it.id in batch }
                .mapNotNull { song -> realArtists(song)?.let { song.id to it } }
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
