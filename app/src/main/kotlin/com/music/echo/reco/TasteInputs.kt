package iad1tya.echo.music.reco

import android.content.Context
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.dislike.DislikeStore

/**
 * Row 2160: what the user corrected by hand or by gesture («Olvidar» / «Fijar» in «Mi gusto», «Menos de esto», quick skips, soft
 * likes, a song's «No me gusta»), for the features that build a lighter taste than Inicio and the queue: «Pedir música», the
 * weekly discovery and the daily list. Local reads only, off the main thread.
 */
object TasteInputs {
    class Marks(
        val quickSkips: List<QuickSkipLog.Entry>,
        val softLikes: List<SoftLikeLog.Entry>,
        val dislikedSongs: List<Song>,
        val edits: ArtistTasteEdits.Edits,
    )

    suspend fun marks(context: Context, database: MusicDatabase, disliked: DislikeStore.Disliked): Marks = Marks(
        quickSkips = runCatching { QuickSkipLog.read(context) }.getOrDefault(emptyList()),
        softLikes = runCatching { SoftLikeLog.read(context) }.getOrDefault(emptyList()),
        dislikedSongs = runCatching { disliked.songs.toList().chunked(900).flatMap { database.getSongsByIds(it) } }.getOrDefault(emptyList()),
        edits = ArtistTasteEdits.read(context),
    )

    /**
     * Pure: [song] may stand for the user's taste. Not when it or one of its artists is marked «Menos de esto», nor when its main
     * artist was forgotten after [sinceMs], the oldest moment its plays (or its like) can come from.
     */
    fun mayTeach(song: Song, sinceMs: Long, disliked: DislikeStore.Disliked, edits: ArtistTasteEdits.Edits): Boolean {
        val main = song.artists.firstOrNull()
        if (main != null && edits.forgets(main.id, main.name, sinceMs)) return false
        return !SoftDislikeRank.matches(disliked, song.id, song.artists.map { it.id }, song.artists.map { it.name })
    }
}
