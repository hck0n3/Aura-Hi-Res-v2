

package iad1tya.echo.music.db.entities

import androidx.compose.runtime.Immutable

@Immutable
data class SongWithStats(
    val id: String,
    val title: String,
    val artistName: String?,
    // Aura 2026-12-21 (registro31 crash): song.thumbnailUrl is nullable; a song without a cover crashed the stats query.
    val thumbnailUrl: String?,
    val songCountListened: Int,
    val timeListened: Long?,
    val isVideo: Boolean = false,
)
