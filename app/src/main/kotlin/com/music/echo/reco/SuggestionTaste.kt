package iad1tya.echo.music.reco

import android.content.Context
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * The user's taste as Inicio's «Para ti» reads it (`HomeViewModel.homeTaste`, row 1434: the most played songs of the month and of
 * all time, stored knowledge only), for the suggestion surfaces outside that view model («Descubre por artistas parecidos», a Top
 * Picks mood). Two bounded database reads and the stored knowledge, off the main thread; no network, nothing is logged.
 */
object SuggestionTaste {
    class Read(
        val genres: Map<String, String>,
        val knowledge: SuggestionFit.Knowledge,
        val taste: SuggestionFit.Profile,
    )

    suspend fun read(context: Context, database: MusicDatabase): Read = withContext(Dispatchers.IO) {
        val genres = runCatching { GenreCache.snapshot(context) }.getOrDefault(emptyMap())
        val knowledge = SuggestionFit.storedKnowledge(context)
        val month = System.currentTimeMillis() - 86400000L * 30
        val songs = (
            runCatching { database.mostPlayedSongs(month, limit = 40).first() }.getOrDefault(emptyList()) +
                runCatching { database.mostPlayedSongs(0L, limit = 40).first() }.getOrDefault(emptyList())
            ).distinctBy { it.id }
        Read(
            genres,
            knowledge,
            SuggestionFit.profileOf(
                songs.map { entryOf(it) }, genres, knowledge = knowledge,
                styleShare = SuggestionFit.TASTE_STYLE_SHARE, taste = true,
            ),
        )
    }

    private fun entryOf(song: Song) = SuggestionFit.Entry(song.song.title, song.artists.map { it.name }, song.album?.title)
}
