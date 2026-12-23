package iad1tya.echo.music.devicesync

import iad1tya.echo.music.devicesync.LibrarySyncCore.Key
import iad1tya.echo.music.devicesync.LibrarySyncCore.OFF
import iad1tya.echo.music.devicesync.LibrarySyncCore.Reg

/**
 * Row 2113 — the likes, saved albums, playlists and playlist songs the ledger says are gone: removed by the user on one of the paired
 * devices and not added again since (adding it again in Aura makes the register «here» and it leaves this set). Immutable: the YouTube
 * pulls read it from any thread. A removal the brake holds is not in it: the user has not decided about it yet.
 */
class RemovedOnDevices private constructor(
    private val songs: Set<String>,
    val albums: Set<String>,
    val lists: Set<String>,
    /** Any name of the list → the songs removed from it. */
    private val members: Map<String, Set<String>>,
) {
    fun song(id: String) = id in songs
    fun album(id: String) = id in albums

    /** [name] = the list's id here or its YouTube browseId. */
    fun list(name: String) = name in lists
    fun member(list: String, songId: String) = members[list]?.contains(songId) == true
    fun membersOf(list: String): Set<String> = members[list].orEmpty()

    companion object {
        val NONE = RemovedOnDevices(emptySet(), emptySet(), emptySet(), emptyMap())

        /**
         * The items a WHOLE read of the account ([has]) did not have, given the ones known [before]: [here] = what Aura has of that list,
         * [removed] = what the devices removed from it. One of them that is on the account again was saved again on YouTube, so it may
         * come back; it stays known until it is here again. A read that lost most of what is here is not believed, unless [sure].
         */
        fun lost(before: Set<String>, here: Collection<String>, removed: Set<String>, has: Set<String>, sure: Boolean = false): Set<String> {
            val gone = if (sure || (has.isNotEmpty() && has.size * 2 >= here.size)) here + removed - has else emptyList()
            return before.filterTo(HashSet()) { it !in has || it in removed } + gone
        }

        /** A change of [key] can change the answer (a song played does not, so it costs nothing). */
        fun concerns(key: String) = key.substringBefore(':') in FAMILIES
        private val FAMILIES = setOf("lk", "ab", "pl", "pm", "pb")

        fun of(ledger: Map<String, Reg>): RemovedOnDevices {
            val gone = ledger.values.filter { it.value == OFF && !it.parked }
            if (gone.isEmpty()) return NONE
            val ids = LibrarySyncCore.PlaylistIds.of(ledger)
            val songs = HashSet<String>()
            val albums = HashSet<String>()
            val lists = HashSet<String>()
            val members = HashMap<String, HashSet<String>>()
            for (reg in gone) when (val k = LibrarySyncCore.parse(reg.key)) {
                is Key.Like -> songs += k.songId
                is Key.Album -> albums += k.albumId
                // A list that lives on under another of its names was renamed, not removed (row 740).
                is Key.Playlist -> ids.group(k.playlistKey).let { names -> if (ids.canonical(names) == null) lists += names }
                is Key.Member -> {
                    val names = ids.group(k.playlistKey)
                    val key = ids.canonical(names) ?: k.playlistKey
                    // The song may be alive under the name the list travels under now.
                    if (key == k.playlistKey || ledger[LibrarySyncCore.memberKey(key, k.songId)].let { it == null || it.value == OFF }) {
                        for (name in names) members.getOrPut(name) { HashSet() } += k.songId
                    }
                }
                else -> Unit
            }
            return RemovedOnDevices(songs, albums, lists, members)
        }
    }
}
