package iad1tya.echo.music.models

import java.io.Serializable

/**
 * Owner 2026-12-06 («que cuando venga el internet vuelva a la anterior como estaba»): the offline queue switch (rows 705/717),
 * saved next to the persistent queue so a process or service death does not lose the way back. [original]: the songs the
 * switch replaced, in play order; [needsNetwork]: their indices that need the network; [entryIds] and [entryRoles] (one
 * character per entry, OfflineQueuePlan.encodeRoles): the queue as the switch saw it; [heard]: what played since; [removed]:
 * what the user took out; [lastCurrentId]: the song playing when it was saved; [queueFingerprint]
 * (OfflineQueuePlan.queueFingerprint): the saved queue it belongs to.
 */
data class PersistOfflineSwap(
    val original: List<MediaMetadata>,
    val needsNetwork: List<Int>,
    val entryIds: List<String>,
    val entryRoles: String,
    val heard: List<String>,
    val removed: List<String>,
    val lastCurrentId: String?,
    val queueFingerprint: Long,
) : Serializable {
    companion object {
        // Same reasoning as PersistQueue.serialVersionUID (rows 345/444).
        private const val serialVersionUID: Long = 1L
    }
}

/**
 * What was heard since the [PersistOfflineSwap] with the same [queueFingerprint] was written: the 10 s checkpoint writes this
 * small file instead of the switch's originals again (never megabytes per song on a large queue).
 */
data class PersistOfflineSwapProgress(
    val queueFingerprint: Long,
    val heard: List<String>,
    val lastCurrentId: String?,
) : Serializable {
    companion object {
        private const val serialVersionUID: Long = 1L
    }
}
