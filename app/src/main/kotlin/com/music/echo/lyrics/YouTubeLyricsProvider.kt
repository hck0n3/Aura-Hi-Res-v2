

package iad1tya.echo.music.lyrics

import android.content.Context
import com.music.innertube.YouTube
import com.music.innertube.models.WatchEndpoint
import iad1tya.echo.music.utils.isLocalMediaId

/**
 * Row 2052: the user's own file (cloud or phone) or a direct link has no YouTube lyrics by its id; asking crashed inside the reply's
 * parsing on every one of them. An [IllegalStateException] is this chain's normal «nothing here» (one quiet line, no breaker strike).
 */
internal fun requireYouTubeSong(id: String) =
    check(!id.isLocalMediaId() && !id.startsWith("http", ignoreCase = true)) { "Not a catalogue song" }

object YouTubeLyricsProvider : LyricsProvider {
    override val name = "Aura Hi-Res"

    override fun isEnabled(context: Context) = true

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> =
        runCatching {
            requireYouTubeSong(id)
            val nextResult = YouTube.next(WatchEndpoint(videoId = id)).getOrThrow()
            YouTube
                .lyrics(
                    endpoint = nextResult.lyricsEndpoint
                        ?: throw IllegalStateException("Lyrics endpoint not found"),
                ).getOrThrow() ?: throw IllegalStateException("Lyrics unavailable")
        }
}
