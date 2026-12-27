package iad1tya.echo.music.utils

import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ArtistEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Row 2321: an artist of the phone's or the cloud's files has a name and no channel, so whether the user is subscribed to them is told
 * by the exact name ([RelatedRelevance.fold]). It only reads follows; the one write is the user's own tap ([unfollowSameName]).
 */
object OwnArtistFollow {
    /** Null for a file that names nobody. */
    fun key(name: String): String? =
        if (ArtistPhotoByName.isPlaceholderName(name)) null else RelatedRelevance.fold(name).ifEmpty { name.trim() }.ifEmpty { null }

    /** What a tap on «Suscrito» takes back: every own row of that name, and one channel only (two artists may share a name). */
    fun toUnfollow(name: String, followed: List<ArtistEntity>): List<ArtistEntity> {
        val key = key(name) ?: return emptyList()
        val (own, channels) = followed.filter { key(it.name) == key }.partition { it.isLocal }
        return own + channels.take(1)
    }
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

/** The tap on «Suscrito» of an own artist: through the shared [toggleArtistFollow]. */
suspend fun MusicDatabase.unfollowSameName(name: String) {
    OwnArtistFollow.toUnfollow(name, artistsBookmarkedByNameAsc().first().map { it.artist })
        .forEach { toggleArtistFollow(it.id, it, shownFollowed = true) }
}
