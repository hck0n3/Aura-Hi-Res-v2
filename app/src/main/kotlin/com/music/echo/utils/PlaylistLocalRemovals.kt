package iad1tya.echo.music.utils

import android.content.Context

/**
 * Songs the user took out of a YouTube-linked list «Solo de Aura» (owner 2026-12-16, registry row 1440), or that the
 * account did not remove when asked to (row 1441).
 *
 * The account copy still has them, and the list's sync rebuilds the local rows from the account copy ([SyncUtils]
 * `executeSyncPlaylist`), so without this they came back on the next sync (row 343). Kept per local playlist id as
 * entries ([entry]): `songId|setVideoId` when the account entry id is known — so one of two copies of the same song stays
 * out on its own — or the bare `songId` (every copy). An entry is forgotten as soon as the local list has it again
 * (added back, «Deshacer») or the account copy no longer has it ([reconcile]). Ids only, in the profile's own preferences
 * (guest mode: [GuestProfile.prefsName]).
 */
object PlaylistLocalRemovals {
    private const val PREFS = "playlist_local_removals"
    private const val SEP = '|'

    /**
     * Row 1441: most entries kept per list. [reconcile] already keeps only entries the account copy still has, so this only
     * bounds what piles up between two syncs; past it, earlier entries are dropped (in no particular order).
     */
    const val MAX_PER_LIST = 5000

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE)

    /** Pure: the stored form of one removed entry. */
    fun entry(songId: String, setVideoId: String?): String =
        if (setVideoId.isNullOrEmpty()) songId else "$songId$SEP$setVideoId"

    private fun songIdOf(entry: String) = entry.substringBefore(SEP)

    private fun setVideoIdOf(entry: String) = entry.substringAfter(SEP, "").ifEmpty { null }

    /** Pure: [entry] back to its song and entry id. */
    fun split(entry: String): Pair<String, String?> = songIdOf(entry) to setVideoIdOf(entry)

    @Synchronized
    fun add(context: Context, playlistId: String, entries: Collection<String>) {
        if (entries.isEmpty()) return
        val p = prefs(context)
        val now = capped(p.getStringSet(playlistId, null).orEmpty(), entries)
        p.edit().putStringSet(playlistId, HashSet(now)).apply()
    }

    /** Pure: [stored] plus [added], at most [max] entries; the new ones always stay. */
    fun capped(stored: Set<String>, added: Collection<String>, max: Int = MAX_PER_LIST): Set<String> {
        val addedSet = added.toHashSet()
        val old = stored.filter { it !in addedSet }
        val room = (max - addedSet.size).coerceAtLeast(0)
        return addedSet + old.takeLast(room)
    }

    /** «Deshacer»: the song is in the list again. */
    @Synchronized
    fun forgetSong(context: Context, playlistId: String, songId: String) {
        val p = prefs(context)
        val stored = p.getStringSet(playlistId, null) ?: return
        p.edit().putStringSet(playlistId, stored.filterNotTo(HashSet()) { songIdOf(it) == songId }).apply()
    }

    /** The list is deleted from Aura: nothing of it needs remembering. */
    @Synchronized
    fun forgetList(context: Context, playlistId: String) {
        val p = prefs(context)
        if (p.contains(playlistId)) p.edit().remove(playlistId).apply()
    }

    /**
     * Called by the list's sync with a COMPLETE read of the account copy: forgets what the local list holds again and what
     * the account no longer has, and returns the entries to leave out of [remote] now. Read and write in one step, so an
     * entry [add]ed meanwhile is never lost (row 1441).
     */
    @Synchronized
    fun reconcile(
        context: Context,
        playlistId: String,
        local: Collection<Pair<String, String?>>,
        remote: Collection<Pair<String, String?>>,
    ): Set<String> {
        val p = prefs(context)
        val stored = p.getStringSet(playlistId, null)?.toHashSet() ?: return emptySet()
        val keep = stillHidden(stored, local, remote)
        if (keep.size != stored.size) {
            if (keep.isEmpty()) p.edit().remove(playlistId).apply() else p.edit().putStringSet(playlistId, HashSet(keep)).apply()
        }
        return keep
    }

    /**
     * Pure: the entries of [stored] still to leave out. [local] and [remote] are (songId, setVideoId) pairs. An entry with
     * an entry id is gone once the local list has that entry id again, or the account no longer has it; a bare song id once
     * the local list has that song again, or the account no longer has it.
     */
    fun stillHidden(
        stored: Set<String>,
        local: Collection<Pair<String, String?>>,
        remote: Collection<Pair<String, String?>>,
    ): Set<String> {
        if (stored.isEmpty()) return emptySet()
        val localSongs = local.mapTo(HashSet()) { it.first }
        val localEntries = local.mapNotNullTo(HashSet()) { it.second }
        val remoteSongs = remote.mapTo(HashSet()) { it.first }
        val remoteEntries = remote.mapNotNullTo(HashSet()) { it.second }
        return stored.filterTo(HashSet()) { e ->
            val setVideoId = setVideoIdOf(e)
            if (setVideoId != null) setVideoId !in localEntries && setVideoId in remoteEntries
            else songIdOf(e).let { it !in localSongs && it in remoteSongs }
        }
    }

    /** Pure: whether the account entry ([songId], [setVideoId]) is one of [hidden]. */
    fun isHidden(hidden: Set<String>, songId: String, setVideoId: String?): Boolean =
        songId in hidden || (setVideoId != null && entry(songId, setVideoId) in hidden)
}
