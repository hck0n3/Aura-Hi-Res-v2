package iad1tya.echo.music.cloud

import iad1tya.echo.music.localmedia.LocalAlbumOrderEntry
import iad1tya.echo.music.localmedia.LocalArtistSplitRules
import iad1tya.echo.music.localmedia.LocalSongIdentity
import iad1tya.echo.music.localmedia.localAlbumArtistIds
import iad1tya.echo.music.localmedia.localAlbumGroupArtistId
import iad1tya.echo.music.localmedia.localAlbumIndexes
import iad1tya.echo.music.localmedia.localArtistId
import iad1tya.echo.music.localmedia.splitArtistNames
import java.nio.charset.StandardCharsets
import java.util.UUID

/*
 * Registry row 891 — a cloud file as a library song, with the SAME rules the phone's scanner applies (rows 879-880):
 * the artist separators and exceptions of Ajustes ▸ Música local, the album artist, disc then track order, and the same
 * artist and album ids, so a phone copy and a cloud copy of an album land on the same artist and album. Pure.
 */

data class CloudArtistRef(val id: String, val name: String)

data class CloudTrack(
    val id: String,
    val title: String,
    val artists: List<CloudArtistRef>,
    val albumArtists: List<CloudArtistRef>,
    val albumId: String?,
    val albumName: String?,
    val year: Int?,
    val disc: Int?,
    val track: Int?,
    val durationSeconds: Int,
    val mimeType: String,
    val sizeBytes: Long,
    val modTimeMs: Long?,
    /** The stored cover ([CloudArtStore.uriOf]), null when the file has none. */
    val thumbnailUrl: String? = null,
    /** The title tag or the file name, whatever [title] took out of it: the same wherever the file is (row 882). */
    val fileTitle: String = title,
)

data class CloudAlbum(
    val id: String,
    val title: String,
    val year: Int?,
    val artistIds: List<String>,
    val songCount: Int,
    val durationSeconds: Int,
    val thumbnailUrl: String? = null,
)

object CloudLibraryTracks {
    fun track(
        record: CloudFileRecord,
        rules: LocalArtistSplitRules,
        unknownArtist: String,
        /** [CloudTagFallback.knownArtists] of the whole index. */
        knownArtists: Map<String, String> = emptyMap(),
        artUri: (String?) -> String? = { null },
    ): CloudTrack {
        val tags = record.tags
        // What the internet said of THIS version of the file only (a changed file waits for its new answer).
        val web = record.web?.takeIf {
            record.webFor == CloudIndexPolicy.fingerprint(record.size, record.modTimeMs) ||
                record.webFor == CloudIndexPolicy.webNoneKey(record.size, record.modTimeMs)
        }
        val named = CloudTagFallback.named(record, knownArtists)
        val artistTag = named.artist ?: unknownArtist
        val artists = splitArtistNames(artistTag, rules).ifEmpty { listOf(unknownArtist) }.map { CloudArtistRef(localArtistId(it), it) }
        val albumArtists = tags?.albumArtist?.let { splitArtistNames(it, rules) }.orEmpty().map { CloudArtistRef(localArtistId(it), it) }
        // What the file's tags lack, the internet may fill (album, year, cover: [CloudWebInfo]); the file's own always wins.
        val taggedAlbum = tags?.album?.trim()?.takeIf { it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true) }
        val albumName = taggedAlbum
            ?: web?.album?.trim()?.takeIf { it.isNotEmpty() }
        // An artist read in a file's name never splits the album its tags name (nor changes the id of one already saved).
        val albumOf = if (taggedAlbum != null && !CloudTagFallback.hasArtistTag(tags)) listOf(localArtistId(unknownArtist)) else artists.map(CloudArtistRef::id)
        val albumId = albumName?.let {
            albumIdOf(it, localAlbumGroupArtistId(albumArtists.map(CloudArtistRef::id), albumOf))
        }
        return CloudTrack(
            id = record.id,
            title = named.title,
            artists = artists,
            albumArtists = albumArtists,
            albumId = albumId,
            albumName = albumName,
            year = tags?.year ?: web?.year,
            disc = tags?.disc,
            track = tags?.track,
            durationSeconds = CloudTagFallback.durationSeconds(tags),
            mimeType = CloudAudioFiles.mimeOf(record.fileName) ?: "audio/*",
            sizeBytes = record.size,
            modTimeMs = record.modTimeMs,
            thumbnailUrl = artUri(record.art) ?: web?.cover,
            fileTitle = CloudTagFallback.title(tags, record.fileName),
        )
    }

    /** The phone scanner's id for an album without a MediaStore id (LocalSongScanner.buildAlbumId), byte for byte. */
    fun albumIdOf(albumName: String, primaryArtistId: String?): String =
        "LOCAL_ALBUM_" + UUID.nameUUIDFromBytes("$albumName|$primaryArtistId".toByteArray(StandardCharsets.UTF_8)).toString().replace("-", "")

    /** Albums of [tracks]: title, year, artists (album artists when tagged, row 879), count and length. */
    fun albums(tracks: List<CloudTrack>): List<CloudAlbum> =
        tracks.filter { it.albumId != null }.groupBy { it.albumId!! }.map { (id, songs) ->
            CloudAlbum(
                id = id,
                title = songs.first().albumName.orEmpty(),
                year = songs.firstNotNullOfOrNull { it.year },
                artistIds = localAlbumArtistIds(
                    songs.map { s -> s.albumArtists.map(CloudArtistRef::id) },
                    songs.map { s -> s.artists.map(CloudArtistRef::id) },
                ),
                songCount = songs.size,
                durationSeconds = songs.sumOf { it.durationSeconds },
                thumbnailUrl = songs.firstNotNullOfOrNull { it.thumbnailUrl },
            )
        }

    /** Song id -> position in its album: disc, then track, then title (row 879). */
    fun albumIndexes(tracks: List<CloudTrack>): Map<String, Int> =
        localAlbumIndexes(tracks.map { LocalAlbumOrderEntry(it.id, it.albumId, it.disc, it.track, it.title) })

    /** What the moved-file match of row 882 compares (size, title, album, duration). */
    internal fun identity(track: CloudTrack): LocalSongIdentity =
        LocalSongIdentity(track.id, isVideo = false, sizeBytes = track.sizeBytes, durationSeconds = track.durationSeconds, title = track.fileTitle, albumName = track.albumName)

    /**
     * The title of a library row whose file is gone, as [identity] would name it: a row written with the artist taken out of its
     * file name («FEELING FREE») is still «FEELING FREE - Chino monte» in the folder it moved to. Unchanged when a file of [seen] has
     * that very title and size, or when the files that could be it have different names.
     */
    internal fun movedTitles(seen: List<CloudFileRecord>): (Long, String) -> String {
        val direct = HashSet<Pair<Long, String>>()
        val other = HashMap<Pair<Long, String>, HashSet<String>>()
        for (record in seen) {
            val title = CloudTagFallback.title(record.tags, record.fileName)
            direct += record.size to title
            if (!CloudTagFallback.hasArtistTag(record.tags)) {
                CloudTagFallback.otherTitles(record).forEach { other.getOrPut(record.size to it) { HashSet() } += title }
            }
        }
        return { size, title -> if (size to title in direct) title else other[size to title]?.singleOrNull() ?: title }
    }
}
