package iad1tya.echo.music.db.entities

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Listening memory of the smart infinite queue: one row per song that stopped playing, however short the
 * listen was. The `event` table only keeps listens past the history threshold and does not say who put the
 * song in the queue, so nothing could learn from what the user skipped or finished.
 *
 * Local only. No foreign keys, same reasoning as [RadioContinuationPlayedEntity]: [songId] is a raw
 * YouTube id that is not necessarily in the `song` table.
 */
@Immutable
@Entity(
    tableName = "play_outcome",
    indices = [Index(value = ["atMs"])],
)
data class PlayOutcomeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: String,
    val artistId: String?,
    val artistName: String?,
    val atMs: Long,
    val listenedMs: Long,
    val durationMs: Long,
    /** True when the infinite queue added the song; false when the user chose it. */
    val queuePicked: Boolean,
    val contextId: String?,
)
