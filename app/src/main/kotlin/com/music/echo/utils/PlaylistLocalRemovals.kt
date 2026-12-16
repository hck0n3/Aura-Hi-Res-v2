package iad1tya.echo.music.utils

import android.content.Context

/**
 * Songs the user took out of a YouTube-linked list «Solo de Aura» (owner 2026-12-16, registry row 1440).
 *
 * The account copy still has them, and the list's sync rebuilds the local rows from the account copy ([SyncUtils]
 * `executeSyncPlaylist`), so without this they came back on the next sync (row 343). Kept per local playlist id; a song
 * stops being hidden as soon as the local list has it again (added back, «Deshacer»): [hidden] ignores it and the next
 * rebuild drops it for good ([keepOnly]). Ids only, in the profile's own preferences (guest mode: [GuestProfile.prefsName]).
 */
object PlaylistLocalRemovals {
    private const val PREFS = "playlist_local_removals"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE)

    fun add(context: Context, playlistId: String, songIds: Collection<String>) {
        if (songIds.isEmpty()) return
        val p = prefs(context)
        val now = p.getStringSet(playlistId, null).orEmpty() + songIds
        p.edit().putStringSet(playlistId, HashSet(now)).apply()
    }

    /** The songs of [playlistId] to leave out of the account copy now: stored, minus what the local list holds again. */
    fun hidden(context: Context, playlistId: String, localSongIds: Collection<String>): Set<String> =
        stillHidden(prefs(context).getStringSet(playlistId, null).orEmpty(), localSongIds)

    /** Pure: [stored] minus every song the local list has again. */
    fun stillHidden(stored: Set<String>, localSongIds: Collection<String>): Set<String> =
        if (stored.isEmpty()) emptySet() else stored - localSongIds.toHashSet()

    /** Called by the rebuild: what the local list got back is forgotten. */
    fun keepOnly(context: Context, playlistId: String, hidden: Set<String>) {
        val p = prefs(context)
        val stored = p.getStringSet(playlistId, null) ?: return
        if (stored == hidden) return
        if (hidden.isEmpty()) p.edit().remove(playlistId).apply() else p.edit().putStringSet(playlistId, HashSet(hidden)).apply()
    }
}
