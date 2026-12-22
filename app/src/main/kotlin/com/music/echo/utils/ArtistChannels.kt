package iad1tya.echo.music.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.music.innertube.YouTube
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ArtistEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap

/**
 * Row 2080: an artist's page id (the one songs link to) and the channel its button subscribes are usually DIFFERENT ids. The account's
 * list may name either, so a follow made on another device can be stored under the id this screen was not opened with. This learns
 * which channel a page id belongs to and keeps it in `artist.channelId`, where every follow query looks. It never follows anyone.
 */
object ArtistChannels {
    private val known = ConcurrentHashMap<String, String>()

    /** When YouTube could not say; not asked again for a while, whatever button shows the artist. */
    private val failedAt = ConcurrentHashMap<String, Long>()
    private const val RETRY_MS = 30L * 60_000L

    /** [channelId]: the page's own answer when the caller has it; otherwise YouTube is asked, once per artist. */
    suspend fun learn(database: MusicDatabase, artistId: String, name: String = "", channelId: String? = null) {
        val bare = ArtistSyncPolicy.channelKey(artistId)
        if (!bare.startsWith("UC")) return
        try {
            val row = database.getArtistEntitiesByIds(listOf(artistId)).firstOrNull()
            if (ArtistSyncPolicy.knownChannel(artistId, row?.channelId) != null) return
            val channel = channelId?.takeIf { it.startsWith("UC") }
                ?: known[bare]
                ?: ask(bare)
                ?: return
            known[bare] = channel
            if (row != null) {
                database.setArtistChannelIdIfMissing(artistId, channel)
            } else if (channel != bare && name.isNotBlank() &&
                database.isAnyArtistFollowed(ArtistSyncPolicy.aliasIds(channel)).first()
            ) {
                // Only the link between the two ids: no follow, bookmark or sync mark.
                withContext(Dispatchers.IO) { database.insert(ArtistEntity(id = artistId, name = name, channelId = channel)) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w("ARTIST_CHANNEL failed: %s", e.javaClass.simpleName)
        }
    }

    private suspend fun ask(bare: String): String? {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!AccountPush.isSignedIn() || failedAt[bare]?.let { now - it < RETRY_MS } == true) return null
        return YouTube.getChannelId(bare).takeIf { it.startsWith("UC") }.also { if (it == null) failedAt[bare] = now }
    }
}

/** [ArtistChannels.learn] for a follow button on screen. */
@Composable
fun LearnArtistChannel(database: MusicDatabase, artistId: String?, name: String = "", channelId: String? = null) {
    LaunchedEffect(artistId, channelId) {
        if (artistId != null) withContext(Dispatchers.IO) { ArtistChannels.learn(database, artistId, name, channelId) }
    }
}
