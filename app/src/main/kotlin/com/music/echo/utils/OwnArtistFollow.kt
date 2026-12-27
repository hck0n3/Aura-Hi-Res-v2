package iad1tya.echo.music.utils

import iad1tya.echo.music.cloud.CloudStreamingLink
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ArtistEntity
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Row 2321: an artist of the phone's or the cloud's files has a name and no channel, so whether the user is subscribed to them is told
 * by the exact name ([RelatedRelevance.fold]). It only reads follows; the one write is the user's own tap ([toggleOwnArtistFollow]).
 */
object OwnArtistFollow {
    /** Null for a file that names nobody. */
    fun key(name: String): String? =
        if (ArtistPhotoByName.isPlaceholderName(name)) null else RelatedRelevance.fold(name).ifEmpty { name.trim() }.ifEmpty { null }

    /**
     * What a tap on «Suscrito» takes back of the [followed]: the own row and what has its name with no channel, and the channel of
     * that name. Of several channels (artists may share a name), only the one [streaming] opens for it; never one at random.
     */
    fun toUnfollow(own: ArtistEntity, followed: List<ArtistEntity>, streaming: String?): List<ArtistEntity> {
        val key = key(own.name)
        val (channels, rows) = followed.filter { it.id == own.id || (key != null && key(it.name) == key) }.partition(::hasChannel)
        val one = channels.distinctBy(ArtistSyncPolicy::subscriptionKey).singleOrNull()
            ?: channels.firstOrNull { streaming != null && (it.id == streaming || it.channelId == streaming) }
        return rows + listOfNotNull(one)
    }

    internal fun hasChannel(artist: ArtistEntity): Boolean = ArtistSyncPolicy.subscriptionKey(artist).startsWith("UC")

    /** The channel taken back from an own artist since Aura opened, by [key]: following again is the same channel. */
    internal val takenBack = ConcurrentHashMap<String, ArtistEntity>()

    fun canFollowAgain(name: String): Boolean = key(name)?.let { takenBack.containsKey(it) } == true
}

/** The names of the followed artists, as [OwnArtistFollow.key]s. */
fun MusicDatabase.followedNameKeys(): Flow<Set<String>> =
    followedArtistNames()
        .map { names -> names.mapNotNullTo(HashSet<String>(), OwnArtistFollow::key) as Set<String> }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

fun MusicDatabase.isNameFollowed(name: String): Flow<Boolean> {
    val key = OwnArtistFollow.key(name)
    return followedNameKeys().map { key != null && key in it }.distinctUntilChanged()
}

/**
 * The follow button of an [own] artist, through the shared [toggleArtistFollow]. It acts on the channel of that name, so the account
 * hears of it both ways; only with no such channel (or no network) does the own row carry the follow.
 */
suspend fun MusicDatabase.toggleOwnArtistFollow(own: ArtistEntity, shownFollowed: Boolean) {
    val key = OwnArtistFollow.key(own.name)
    if (!shownFollowed) {
        val channel = key?.let { OwnArtistFollow.takenBack[it] }
            ?: CloudStreamingLink.artistId(own.name)?.let { ArtistEntity(id = it, name = own.name) }
            ?: own
        if (toggleArtistFollow(channel.id, channel, shownFollowed = false) && key != null) OwnArtistFollow.takenBack.remove(key)
        return
    }
    val followed = artistsBookmarkedByNameAsc().first().map { it.artist }
    val streaming = if (followed.count { OwnArtistFollow.hasChannel(it) && OwnArtistFollow.key(it.name) == key } > 1) {
        CloudStreamingLink.artistId(own.name)
    } else null
    OwnArtistFollow.toUnfollow(own, followed, streaming).forEach {
        val again = key?.takeIf { _ -> OwnArtistFollow.hasChannel(it) }
        // Before the write: the menu is drawn again as soon as it lands.
        if (again != null) {
            OwnArtistFollow.takenBack[again] = ArtistEntity(id = it.id, name = it.name, thumbnailUrl = it.thumbnailUrl, channelId = it.channelId)
        }
        if (!toggleArtistFollow(it.id, it, shownFollowed = true) && again != null) OwnArtistFollow.takenBack.remove(again)
    }
}
