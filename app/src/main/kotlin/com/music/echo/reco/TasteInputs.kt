package iad1tya.echo.music.reco

import android.content.Context
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.dislike.DislikeStore
import java.time.LocalDateTime
import java.time.ZoneId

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

    /** The artists forgotten in «Mi gusto», by name: no longer in the profile, but never a discovery either. */
    fun forgottenNames(edits: ArtistTasteEdits.Edits): Set<String> = edits.forgotten.mapNotNullTo(HashSet()) { ArtistTasteEdits.nameKey(it.name) }

    /**
     * Pure: the seeds of the daily and weekly lists ([RecoTasteSeeds.select] of the windows ending at [now]). A song whose main artist
     * was forgotten after the oldest moment its plays (or its like) can come from leads nothing. One marked «Menos de esto» (it or one
     * of its artists) only completes a taste thinner than [RecoTasteSeeds.THIN_HISTORY]: demoted, never a list left without seeds.
     */
    fun seeds(
        last2Days: List<Song>,
        last7Days: List<Song>,
        last30Days: List<Song>,
        allTime: List<Song>,
        liked: List<Song>,
        now: LocalDateTime,
        disliked: DislikeStore.Disliked,
        edits: ArtistTasteEdits.Edits,
    ): List<RecoTasteSeeds.Seed<Song>> {
        fun counts(song: Song, since: LocalDateTime?): Boolean {
            val main = song.artists.firstOrNull() ?: return true
            return !edits.forgets(main.id, main.name, since?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: 0L)
        }
        fun select(soft: Boolean): List<RecoTasteSeeds.Seed<Song>> {
            fun of(songs: List<Song>, since: (Song) -> LocalDateTime?) = songs.filter { s ->
                SoftDislikeRank.matches(disliked, s.id, s.artists.map { it.id }, s.artists.map { it.name }) == soft && counts(s, since(s))
            }
            return RecoTasteSeeds.select(
                last2Days = of(last2Days) { now.minusDays(2) },
                last7Days = of(last7Days) { now.minusDays(7) },
                last30Days = of(last30Days) { now.minusDays(30) },
                allTime = of(allTime) { null },
                liked = of(liked) { it.song.likedDate },
                idOf = { it.id },
            )
        }
        val own = select(soft = false)
        return if (own.size >= RecoTasteSeeds.THIN_HISTORY) own else own + select(soft = true).take(RecoTasteSeeds.THIN_HISTORY - own.size)
    }
}
