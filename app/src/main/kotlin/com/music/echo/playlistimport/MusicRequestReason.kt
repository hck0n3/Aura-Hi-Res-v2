package iad1tya.echo.music.playlistimport

import iad1tya.echo.music.models.MediaMetadata

/**
 * Owner 2026-12-22 («decir por qué eligió cada canción», as Spotify does): what Aura knows of each song of a request about the one
 * listening — only facts it has read, never a guess: it is in what was played ([PLAYED]), its artist is one already listened to
 * ([KNOWN_ARTIST]; not for a request of ONE artist, where every song is of that artist), or neither ([NEW_TO_YOU]). Pure.
 */
enum class MusicRequestReason {
    PLAYED,
    KNOWN_ARTIST,
    NEW_TO_YOU,
    ;

    companion object {
        fun of(
            songs: List<MediaMetadata>,
            isPlayed: (MediaMetadata) -> Boolean,
            isFamiliar: (MediaMetadata) -> Boolean,
            oneArtist: Boolean,
        ): Map<String, MusicRequestReason> = songs.associate { song ->
            song.id to when {
                isPlayed(song) -> PLAYED
                !oneArtist && isFamiliar(song) -> KNOWN_ARTIST
                else -> NEW_TO_YOU
            }
        }
    }
}
