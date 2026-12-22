package iad1tya.echo.music.viewmodels

import android.content.Context
import com.music.innertube.models.SongItem
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.playback.DjTrackFactsStore
import iad1tya.echo.music.playback.QueueEnergy
import iad1tya.echo.music.playlistimport.MusicRequestEraYears
import iad1tya.echo.music.reco.SuggestionFit
import iad1tya.echo.music.utils.GuestProfile

/** A song as [SuggestionFit] reads it, with its year when it is known and trustworthy (owner 2026-12-16). */
internal fun songFitEntry(song: Song) = SuggestionFit.Entry(
    song.song.title,
    song.artists.map { it.name },
    song.album?.title,
    year = SuggestionFit.trustedYear(
        song.album?.title,
        // Review 2026-12-16: never the song's own year field, which for a YouTube song may be its upload year.
        song.album?.year ?: MusicRequestEraYears.yearOf(song.id, song.album?.id, song.album?.title),
    ),
)

internal fun songFitEntry(item: SongItem) = SuggestionFit.Entry(
    item.title,
    item.artists.map { it.name },
    item.album?.name,
    year = SuggestionFit.trustedYear(item.album?.name, MusicRequestEraYears.yearOf(item)),
)

/** The tempos «Transición DJ» has measured, by song id. Empty when it never ran: the mix then keeps its order. */
internal fun measuredTempos(context: Context): Map<String, Double> = runCatching {
    val file = GuestProfile.dir(context.filesDir).resolve(DjTrackFactsStore.FILE_NAME)
    val out = HashMap<String, Double>()
    for ((id, f) in DjTrackFactsStore.read(file)) {
        QueueEnergy.tempoOf(f.bpmA, f.bpmZ)?.let { out[id] = it }
    }
    out
}.getOrDefault(emptyMap())
