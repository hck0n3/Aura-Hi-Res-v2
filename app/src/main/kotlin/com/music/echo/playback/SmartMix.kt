package iad1tya.echo.music.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.utils.RemotePlaylistEdits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * «Mezcla inteligente» — the player side. The order is made on the phone (LocalPlaylistViewModel + [SmartMixWeave]) and
 * played as it is: no MusicService change.
 */
object SmartMix {
    /**
     * The queue of a smart mix. Shuffle stays OFF on purpose — a deliberate exception to row 92's lesson («the Shuffle
     * buttons must turn shuffle mode on»): the order is already made — only this lap's unheard songs, shuffled and
     * artist-spaced, with the suggestions at fixed places — and turning the mode on would let the player respread them
     * and count them as the list's own. Because it holds no heard song, there is no heard tail to replay. The `PL:` context stays, so the no-repeat memory still records what is heard (MusicService records it
     * whatever the shuffle mode).
     */
    fun queue(title: String?, items: List<MediaItem>, playlistId: String): ListQueue =
        ListQueue(
            title = title,
            items = items,
            contextId = ShuffleContexts.playlist(playlistId),
            startShuffled = false,
            playsInOwnOrder = true,
        )

    fun isSuggestion(item: MediaItem?): Boolean = item?.metadata?.smartMixSuggestion == true

    /**
     * «Quitar todas las sugerencias», and what the shuffle buttons do first when the user turns shuffle on during a mix:
     * every PENDING suggestion but the playing one leaves the queue, from the end first. One the user already added with
     * «+» ([listSongIds] = the source list's songs now) is the list's own and stays. Null = the source list is not known
     * (another queue, or not loaded yet): nothing is removed. Main thread. Returns how many went.
     */
    fun removeSuggestions(player: Player, listSongIds: Set<String>?): Int {
        if (listSongIds == null) return 0
        val flags = List(player.mediaItemCount) { i ->
            val item = player.getMediaItemAt(i)
            isSuggestion(item) && item.mediaId !in listSongIds
        }
        val ranges = SmartMixWeave.removalRanges(flags, player.currentMediaItemIndex)
        ranges.forEach { player.removeMediaItems(it.first, it.last + 1) }
        return ranges.sumOf { it.last - it.first + 1 }
    }

    /**
     * The suggestion's «+»: into the list the mix came from, by the same road as the list's own «+» (its song row first, so
     * the list shows its real title, then the YouTube copy of a synced list through [RemotePlaylistEdits.addInBackground],
     * row 343). False when the list is gone or already has the song. One add at a time ([addLock]): a double tap used to
     * pass the duplicate check twice and put the song in the list — and on YouTube — twice.
     */
    suspend fun addToSourcePlaylist(database: MusicDatabase, playlistId: String, song: MediaMetadata): Boolean =
        addLock.withLock {
            addToSourcePlaylistLocked(database, playlistId, song)
        }

    private val addLock = Mutex()

    private suspend fun addToSourcePlaylistLocked(database: MusicDatabase, playlistId: String, song: MediaMetadata): Boolean =
        withContext(Dispatchers.IO) {
            val playlist = database.playlist(playlistId).first() ?: return@withContext false
            if (database.playlistDuplicates(playlist.id, listOf(song.id)).isNotEmpty()) return@withContext false
            database.insert(song)
            database.addSongToPlaylist(playlist, listOf(song.id))
            RemotePlaylistEdits.addInBackground(database, playlist.id, listOf(song.id))
            true
        }
}
