

package iad1tya.echo.music.models

import java.io.Serializable

data class PersistPlayerState(
    val playWhenReady: Boolean,
    val repeatMode: Int,
    val shuffleModeEnabled: Boolean,
    val volume: Float,
    val currentPosition: Long,
    val currentMediaItemIndex: Int,
    val playbackState: Int,
    val timestamp: Long = System.currentTimeMillis(),
    /** Row 2050: what a shuffled queue without a list of its own already played; null in files saved before it. */
    val shuffleHeardIds: ArrayList<String>? = null,
    /** Row 2070: what the user queued by hand and has not heard yet, and which of it goes first under shuffle; null in older files. */
    val handQueuedIds: ArrayList<String>? = null,
    val handAheadIds: ArrayList<String>? = null,
    /** Row 2070: which of the songs still to play are the smart queue's own; null in older files. */
    val smartQueuedIds: ArrayList<String>? = null,
) : Serializable {
    companion object {
        // Same reasoning/precedent as PersistQueue.serialVersionUID and MediaMetadata.serialVersionUID:
        // pinned so a future additive field doesn't silently break restoring playback position across
        // an app update.
        private const val serialVersionUID: Long = 1L
    }
}
