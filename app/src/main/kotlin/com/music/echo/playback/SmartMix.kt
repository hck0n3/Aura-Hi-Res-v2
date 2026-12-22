package iad1tya.echo.music.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.utils.RemotePlaylistEdits
import iad1tya.echo.music.utils.SyncUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * «Mezcla inteligente» — the player side. The order is made on the phone (LocalPlaylistViewModel + [SmartMixWeave]) and
 * played as it is; MusicService only leaves the suggestions out of the list's coverage and turns shuffle off for this queue
 * ([iad1tya.echo.music.playback.queues.Queue.playsInOwnOrder]).
 */
object SmartMix {
    /**
     * The queue of a smart mix. Shuffle stays OFF on purpose — a deliberate exception to row 92's lesson («the Shuffle
     * buttons must turn shuffle mode on»): the order is already made — only this lap's unheard songs, shuffled and
     * artist-spaced, with the suggestions at fixed places — and turning the mode on would let the player respread them
     * and count them as the list's own. Because it holds no heard song, there is no heard tail to replay. The `PL:` context stays, so the no-repeat memory still records what is heard (MusicService records it
     * whatever the shuffle mode).
     */
    fun queue(title: String?, items: List<MediaItem>, playlistId: String, listItems: List<MediaItem>): ListQueue =
        ListQueue(
            title = title,
            items = items,
            contextId = ShuffleContexts.playlist(playlistId),
            startShuffled = false,
            playsInOwnOrder = true,
            sourceItems = listItems,
        )

    /** Row 2082: the same queue for «Me gusta», in its own shuffle memory. */
    fun likedQueue(title: String?, items: List<MediaItem>, listItems: List<MediaItem>): ListQueue =
        ListQueue(
            title = title,
            items = items,
            contextId = ShuffleContexts.LIKED,
            startShuffled = false,
            playsInOwnOrder = true,
            sourceItems = listItems,
        )

    /** Row 2080: suggestion id → the list's song it is related to. Only for the screen, so it is not kept with the queue. */
    private const val MAX_REASONS = 300
    private val reasons = object : LinkedHashMap<String, String>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>): Boolean = size > MAX_REASONS
    }

    /** [picked]: every suggestion of this mix; one without a reason in [bySong] loses the reason another list gave it. */
    fun rememberReasons(picked: Collection<String>, bySong: Map<String, String>) {
        synchronized(reasons) {
            picked.forEach(reasons::remove)
            reasons.putAll(bySong)
        }
    }

    fun reasonOf(songId: String): String? = synchronized(reasons) { reasons[songId] }

    fun isSuggestion(item: MediaItem?): Boolean = item?.metadata?.smartMixSuggestion == true

    /**
     * «Quitar todas las sugerencias», and what the shuffle buttons do first when the user turns shuffle on during a mix:
     * every PENDING suggestion but the playing one leaves the queue, from the end first. One the user already added with
     * «+» ([listSongIds] = the source list's songs now) is the list's own and stays. Null = the source list is not known
     * (another queue, or not loaded yet), or a queue of suggestions only (the mix of a fully heard list): nothing is removed.
     * Main thread. Returns how many went.
     *
     * Cost (rule 7, fresh review 2026-12-04): the timeline is read once, then one `removeMediaItems` per contiguous range —
     * with one suggestion in three that is one call per pending suggestion, at most [SmartMixWeave.MAX_SUGGESTIONS] (30), each
     * a timeline change the player, the session and MusicService answer. It runs once per explicit tap («Quitar todas», turning
     * shuffle on), never per frame or per song. Not replaced by one `replaceMediaItems` of the tail on purpose: when media3
     * cannot update the sources in place it adds the new items and removes the old ones, i.e. every following song becomes a
     * new source and the next song's prepared state is lost (not verified on a device) — a riskier cost, during playback and
     * crossfade, than a short burst of removals.
     */
    fun removeSuggestions(player: Player, listSongIds: Set<String>?): Int {
        if (listSongIds == null) return 0
        val flags = List(player.mediaItemCount) { i ->
            val item = player.getMediaItemAt(i)
            isSuggestion(item) && item.mediaId !in listSongIds
        }
        // Owner 2026-12-21: a mix of a fully heard list holds only suggestions — removing them would leave one song.
        if (flags.all { it }) return 0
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

    /**
     * Row 2082: the «+» of a suggestion of the «Me gusta» mix likes the song, by the same road as every other like (the
     * account, the download rule and the other devices). False when it is liked already.
     */
    suspend fun likeSuggestion(database: MusicDatabase, syncUtils: SyncUtils, song: MediaMetadata): Boolean =
        addLock.withLock {
            withContext(Dispatchers.IO) {
                database.insert(song)
                val stored = database.getSongByIdBlocking(song.id)?.song ?: return@withContext false
                if (stored.liked) return@withContext false
                val liked = stored.toggleLike().let { if (song.isVideoSong && !it.isVideo) it.copy(isVideo = true) else it }
                database.update(liked)
                syncUtils.likeSong(liked)
                true
            }
        }

    private suspend fun addToSourcePlaylistLocked(database: MusicDatabase, playlistId: String, song: MediaMetadata): Boolean =
        withContext(Dispatchers.IO) {
            val playlist = database.playlist(playlistId).first() ?: return@withContext false
            // A mix of a list the user cannot edit (a saved YouTube list, an Aura list) offers no «+»; never write into one.
            if (!playlist.playlist.isEditable && playlist.id != iad1tya.echo.music.releaseradar.RadarPlaylist.PLAYLIST_ID) return@withContext false
            if (database.playlistDuplicates(playlist.id, listOf(song.id)).isNotEmpty()) return@withContext false
            database.insert(song)
            database.addSongToPlaylist(playlist, listOf(song.id))
            RemotePlaylistEdits.addInBackground(database, playlist.id, listOf(song.id))
            true
        }
}
