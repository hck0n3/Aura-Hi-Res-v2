package iad1tya.echo.music.stats

import iad1tya.echo.music.dislike.NotRecommended

/*
 * Registry row 909 — the plain rows the statistics read from Room (`DatabaseDao.stats…` queries, SELECT only, no schema
 * change). `timestamp` stays the raw stored value; [ListeningStats.fromStored] turns it into the local wall-clock time.
 */

data class StatsPlayRow(val songId: String, val timestamp: Long, val playTime: Long)

data class StatsSongRow(
    val id: String,
    val title: String,
    val duration: Int,
    val albumId: String?,
    val albumName: String?,
    val thumbnailUrl: String?,
)

data class StatsSongArtistRow(val songId: String, val artistId: String, val name: String, val position: Int)

data class StatsArtistFirstPlayRow(val artistId: String, val name: String, val firstPlayed: Long)

/** Owner 2026-12-26: the songs of these rows that «No recomendar» hides. */
fun hiddenSongIds(songs: List<StatsSongRow>, artists: List<StatsSongArtistRow>, hidden: NotRecommended): Set<String> {
    if (hidden.isEmpty) return emptySet()
    return artists.filter { hidden.hidesArtist(it.artistId, it.name) }.mapTo(HashSet()) { it.songId } +
        songs.filter { hidden.hidesAlbum(it.albumId) }.map { it.id }
}

/** The plays and songs of a range, as [ListeningStats.summarize] takes them, without what is [hidden]. */
fun statsInput(
    plays: List<StatsPlayRow>,
    songs: List<StatsSongRow>,
    artists: List<StatsSongArtistRow>,
    hidden: NotRecommended = NotRecommended(),
): Pair<List<ListeningStats.Play>, Map<String, ListeningStats.SongInfo>> {
    val artistsBySong = artists.groupBy { it.songId }
    val infos = songs.associate { s ->
        s.id to ListeningStats.SongInfo(
            id = s.id,
            title = s.title,
            artists = artistsBySong[s.id].orEmpty().sortedBy { it.position }.map { ListeningStats.ArtistInfo(it.artistId, it.name) },
            albumId = s.albumId,
            albumTitle = s.albumName,
            durationSeconds = s.duration,
            thumbnailUrl = s.thumbnailUrl,
        )
    }
    val left = hiddenSongIds(songs, artists, hidden)
    return plays.filterNot { it.songId in left }.map { ListeningStats.Play(it.songId, ListeningStats.fromStored(it.timestamp), it.playTime) } to infos
}
