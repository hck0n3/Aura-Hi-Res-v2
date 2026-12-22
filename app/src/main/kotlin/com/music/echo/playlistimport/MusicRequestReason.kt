package iad1tya.echo.music.playlistimport

import iad1tya.echo.music.models.MediaMetadata

/**
 * Owner 2026-12-22 («decir por qué eligió cada canción», as Spotify does): what Aura knows of each song of a request about the one
 * listening — only facts it has read, never a guess: it is in what was played ([PLAYED]), its artist is one already listened to
 * ([KNOWN_ARTIST]; not for a request of ONE artist, where every song is of that artist), or neither ([NEW_TO_YOU]). Without the taste
 * profile ([knowsArtists] false) only [PLAYED] is said: «new to you» would be a guess. Pure.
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
            knowsArtists: Boolean = true,
        ): Map<String, MusicRequestReason> = songs.mapNotNull { song ->
            when {
                isPlayed(song) -> PLAYED
                !knowsArtists -> null
                !oneArtist && isFamiliar(song) -> KNOWN_ARTIST
                else -> NEW_TO_YOU
            }?.let { song.id to it }
        }.toMap()
    }
}
