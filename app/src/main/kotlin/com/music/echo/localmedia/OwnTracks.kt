package iad1tya.echo.music.localmedia

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.stats.ListeningStats
import java.time.LocalDateTime
import java.time.ZoneId

/** What the phone knows of its songs and Aura's library does not keep: their genres, and when each one arrived. */
data class PhoneSongFacts(val genres: List<OwnTrack.Named>, val addedAt: Long)

/** The song as the rules of a list and the search for copies look at it. */
fun Song.toOwnTrack(facts: PhoneSongFacts? = null, plays: OwnSongPlays? = null): OwnTrack = OwnTrack(
    id = id,
    title = song.title,
    artists = artists.map { OwnTrack.Named(it.id, it.name) },
    seconds = song.duration.coerceAtLeast(0),
    year = song.year ?: album?.year,
    mime = format?.mimeType,
    bytes = format?.contentLength ?: 0,
    genres = facts?.genres.orEmpty(),
    addedAt = facts?.addedAt ?: song.dateModified?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: 0,
    liked = song.liked,
    plays = plays?.plays ?: 0,
    lastPlayedAt = plays?.lastAt ?: 0,
)

/** Now, in the clock of [OwnSongPlays.lastAt]. The other times are of days: the hours between the two clocks don't show. */
fun ownNow(): Long = ListeningStats.storedMillis(LocalDateTime.now())

/** Read again each time a page of these opens: MediaStore keeps them, and a query of thousands takes a moment. */
fun phoneSongFacts(context: Context): Map<String, PhoneSongFacts> {
    val songs = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val genreColumn = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    val older = if (genreColumn) emptyMap() else genresByMember(context)
    val out = HashMap<String, PhoneSongFacts>()
    val columns = buildList {
        add(MediaStore.Audio.Media._ID)
        add(MediaStore.Audio.Media.DATE_ADDED)
        if (genreColumn) add(MediaStore.Audio.AudioColumns.GENRE)
    }
    context.contentResolver.query(songs, columns.toTypedArray(), null, null, null)?.use { row ->
        while (row.moveToNext()) {
            val id = row.getLong(0)
            val tag = if (genreColumn) row.getString(2) else older[id]
            out["$songs/$id"] = PhoneSongFacts(ownGenresIn(tag), row.getLong(1) * 1000)
        }
    }
    return out
}

/** Before Android 11 a song doesn't say its genre: each genre says its songs. */
private fun genresByMember(context: Context): Map<Long, String> {
    val out = HashMap<Long, String>()
    context.contentResolver.query(
        MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI,
        arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME), null, null, null,
    )?.use { genre ->
        while (genre.moveToNext()) {
            val name = genre.getString(1)?.takeIf(String::isNotBlank) ?: continue
            val members: Uri = MediaStore.Audio.Genres.Members.getContentUri("external", genre.getLong(0))
            context.contentResolver.query(members, arrayOf(MediaStore.Audio.Genres.Members.AUDIO_ID), null, null, null)?.use { song ->
                while (song.moveToNext()) out.merge(song.getLong(0), name) { a, b -> "$a;$b" }
            }
        }
    }
    return out
}

/** "Salsa; Son" is two genres. */
internal fun ownGenresIn(tag: String?): List<OwnTrack.Named> =
    tag.orEmpty().split(';', '\u0000').map(String::trim).filter { foldName(it).isNotEmpty() && it != "<unknown>" }
        .map { OwnTrack.Named(foldName(it), it) }.distinctBy { it.id }
