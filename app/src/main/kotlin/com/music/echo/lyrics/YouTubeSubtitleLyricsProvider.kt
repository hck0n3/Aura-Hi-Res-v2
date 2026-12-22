

package iad1tya.echo.music.lyrics

import android.content.Context
import com.music.innertube.YouTube
import iad1tya.echo.music.constants.EnableYouTubeSubtitleLyricsKey
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get

object YouTubeSubtitleLyricsProvider : LyricsProvider {
    override val name = "Aura Hi-Res (subtítulos)"

    // Row 1062: get_transcript answered 400 FAILED_PRECONDITION for every video, captioned ones too, so it is
    // no longer asked unless the user turns it on in Ajustes > Contenido. Its place in the order is kept.
    override fun isEnabled(context: Context) = context.dataStore[EnableYouTubeSubtitleLyricsKey] ?: false

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> = runCatching {
        requireYouTubeSong(id)
        YouTube.transcript(id).getOrThrow()
    }
}
