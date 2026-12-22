package iad1tya.echo.music.utils

import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.isDurationText
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.SongArtistMap
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.models.toMediaMetadata
import java.util.concurrent.ConcurrentHashMap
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

    private val repaired = ConcurrentHashMap<String, List<MediaMetadata.Artist>>()

    fun isLengthArtist(id: String?, name: String): Boolean = (id == null || id.startsWith("LA")) && isDurationText(name)

    /** The artists of [song] that can replace a wrong credit; null when it names none. */
    fun realArtists(song: SongItem): List<MediaMetadata.Artist>? =
        song.toMediaMetadata().artists
            .filter { it.name.isNotBlank() }
            .takeIf { artists -> artists.isNotEmpty() && artists.none { isLengthArtist(it.id, it.name) } }

    /** [song] with the artists found in this session, when its own are a length. */
    fun corrected(song: MediaMetadata): MediaMetadata {
        if (song.artists.none { isLengthArtist(it.id, it.name) }) return song
        return repaired[song.id]?.let { song.copy(artists = it) } ?: song
    }

    suspend fun run(database: MusicDatabase) {
        val ids = database.songIdsWithLengthAsArtist()
        if (ids.isEmpty()) return
        var fixed = 0
        ids.chunked(BATCH).forEach { batch ->
            val found = YouTube.queue(batch).getOrNull().orEmpty()
                .filter { it.id in batch }
                .mapNotNull { song -> realArtists(song)?.let { song.id to it } }
            if (found.isEmpty()) return@forEach
            database.withTransaction {
                found.forEach { (songId, artists) -> replaceArtists(songId, artists) }
                deleteUnusedLengthArtists()
            }
            repaired.putAll(found)
            fixed += found.size
        }
        // Privacy (AGENTS rule 4): counts only.
        Timber.tag("ArtistCreditRepair").i("ARTIST_CREDIT_REPAIR fixed=%d of %d", fixed, ids.size)
    }

    private fun MusicDatabase.replaceArtists(songId: String, artists: List<MediaMetadata.Artist>) {
        deleteSongArtistMaps(songId)
        artists.forEachIndexed { index, artist ->
            val artistId = artist.id ?: artistByName(artist.name)?.id ?: ArtistEntity.generateArtistId()
            insert(ArtistEntity(id = artistId, name = artist.name, channelId = artist.id))
            insert(SongArtistMap(songId = songId, artistId = artistId, position = index))
        }
    }
}
