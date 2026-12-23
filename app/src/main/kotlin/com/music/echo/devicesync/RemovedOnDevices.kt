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
    /** Id → the room's time of its removal: another time is another removal ([AccountLost]). */
    val albums: Map<String, Long>,
    val lists: Map<String, Long>,
    /** Any name of the list → the songs removed from it. */
    private val members: Map<String, Map<String, Long>>,
) {
    fun song(id: String) = id in songs
    fun album(id: String) = id in albums

    /** [name] = the list's id here or its YouTube browseId. */
    fun list(name: String) = name in lists
    fun member(list: String, songId: String) = members[list]?.containsKey(songId) == true
    fun membersOf(list: String): Map<String, Long> = members[list].orEmpty()

    companion object {
        val NONE = RemovedOnDevices(emptySet(), emptyMap(), emptyMap(), emptyMap())

        /** A change of [key] can change the answer (a song played does not, so it costs nothing). */
        fun concerns(key: String) = key.substringBefore(':') in FAMILIES
        private val FAMILIES = setOf("lk", "ab", "pl", "pm", "pb")

        fun of(ledger: Map<String, Reg>): RemovedOnDevices {
            val gone = ledger.values.filter { it.value == OFF && !it.parked }
            if (gone.isEmpty()) return NONE
            val ids = LibrarySyncCore.PlaylistIds.of(ledger)
            val songs = HashSet<String>()
            val albums = HashMap<String, Long>()
            val lists = HashMap<String, Long>()
            val members = HashMap<String, HashMap<String, Long>>()
            for (reg in gone) when (val k = LibrarySyncCore.parse(reg.key)) {
                is Key.Like -> songs += k.songId
                is Key.Album -> albums[k.albumId] = reg.ts
                // A list that lives on under another of its names was renamed, not removed (row 740).
                is Key.Playlist -> ids.group(k.playlistKey).let { names -> if (ids.canonical(names) == null) for (name in names) lists.merge(name, reg.ts, ::maxOf) }
                is Key.Member -> {
                    val names = ids.group(k.playlistKey)
                    val key = ids.canonical(names) ?: k.playlistKey
                    // The song may be alive under the name the list travels under now.
                    if (key == k.playlistKey || ledger[LibrarySyncCore.memberKey(key, k.songId)].let { it == null || it.value == OFF }) {
                        for (name in names) members.getOrPut(name) { HashMap() }.merge(k.songId, reg.ts, ::maxOf)
                    }
                }
                else -> Unit
            }
            return RemovedOnDevices(songs, albums, lists, members)
        }
    }
}
