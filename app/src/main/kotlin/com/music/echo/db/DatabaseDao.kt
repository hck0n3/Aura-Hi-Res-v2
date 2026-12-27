

package iad1tya.echo.music.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.RewriteQueriesToDropUnusedColumns
import androidx.room.RoomWarnings
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.pages.AlbumPage
import com.music.innertube.pages.ArtistPage
import iad1tya.echo.music.constants.AlbumSortType
import iad1tya.echo.music.constants.ArtistSongSortType
import iad1tya.echo.music.constants.ArtistSortType
import iad1tya.echo.music.constants.PlaylistSortType
import iad1tya.echo.music.constants.SongSortType
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.AlbumArtistMap
import iad1tya.echo.music.db.entities.AlbumEntity
import iad1tya.echo.music.db.entities.AlbumIdTitle
import iad1tya.echo.music.db.entities.AlbumWithSongs
import iad1tya.echo.music.db.entities.EnhancedShuffleContextEntity
import iad1tya.echo.music.db.entities.EnhancedShufflePlayedEntity
import iad1tya.echo.music.db.entities.Artist
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.Event
import iad1tya.echo.music.db.entities.EventWithSong
import iad1tya.echo.music.stats.StatsArtistFirstPlayRow
import iad1tya.echo.music.stats.StatsPlayRow
import iad1tya.echo.music.stats.StatsSongArtistRow
import iad1tya.echo.music.stats.StatsSongRow
import iad1tya.echo.music.db.entities.FormatEntity
import iad1tya.echo.music.db.entities.LyricsEntity
import iad1tya.echo.music.db.entities.PlayCountEntity
import iad1tya.echo.music.db.entities.PlayOutcomeEntity
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.db.entities.PlaylistSong
import iad1tya.echo.music.db.entities.PlaylistSongMap
import iad1tya.echo.music.db.entities.RadioContinuationPlayedEntity
import iad1tya.echo.music.db.entities.SongIdTitle
import iad1tya.echo.music.db.entities.RecognitionHistory
import iad1tya.echo.music.db.entities.RelatedSongMap
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.db.entities.UpcomingReleaseEntity
import iad1tya.echo.music.db.entities.SearchHistory
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.db.entities.SongAlbumMap
import iad1tya.echo.music.db.entities.SongArtistMap
import iad1tya.echo.music.db.entities.SongEntity
import iad1tya.echo.music.db.entities.SongWithStats
import iad1tya.echo.music.extensions.reversed
import iad1tya.echo.music.extensions.toSQLiteQuery
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.utils.ArtistSyncPolicy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.Collator
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale

data class OwnArtist(val id: String, val name: String)

@Dao
@RewriteQueriesToDropUnusedColumns
interface DatabaseDao {
    @Transaction
    @Query("SELECT * FROM song WHERE inLibrary IS NOT NULL ORDER BY rowId")
    fun songsByRowIdAsc(): Flow<List<Song>>

    // Bounded seed for the on-device taste model: newest-first with a SQL LIMIT, so a 15-20k-song imported
    // library doesn't fully materialize (with all @Relation joins) before being capped — that would starve the
    // playback path, the same hazard recentEventsWithSong avoids.
    @Transaction
    @Query("SELECT * FROM song WHERE inLibrary IS NOT NULL ORDER BY rowId DESC LIMIT :limit")
    fun librarySongsForTaste(limit: Int): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE inLibrary IS NOT NULL ORDER BY inLibrary")
    fun songsByCreateDateAsc(): Flow<List<Song>>

    // Newest-added library songs with a SQL LIMIT — bounded consumers (e.g. the suggestions library
    // backfill) must not materialize the WHOLE library (with all @Relation joins) just to take a few.
    @Transaction
    @Query("SELECT * FROM song WHERE inLibrary IS NOT NULL ORDER BY inLibrary DESC LIMIT :limit")
    fun songsByCreateDateDesc(limit: Int): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE inLibrary IS NOT NULL ORDER BY title")
    fun songsByNameAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE inLibrary IS NOT NULL ORDER BY totalPlayTime")
    fun songsByPlayTimeAsc(): Flow<List<Song>>


    fun songs(
        sortType: SongSortType,
        descending: Boolean,
    ) = when (sortType) {
        SongSortType.CREATE_DATE -> songsByCreateDateAsc()
        SongSortType.NAME ->
            songsByNameAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs.sortedWith(compareBy(collator) { it.song.title })
            }

        SongSortType.ARTIST ->
            songsByRowIdAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs
                    .sortedWith(
                        compareBy<Song, String>(collator) { song ->
                            song.artists.joinToString("") { it.name }
                        }.thenBy(collator) { it.album?.title.orEmpty() },
                    )
            }

        SongSortType.PLAY_TIME -> songsByPlayTimeAsc()
    }.map { it.reversed(descending) }

    @Transaction
    @Query("SELECT * FROM song WHERE liked ORDER BY rowId")
    fun likedSongsByRowIdAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE liked ORDER BY likedDate")
    fun likedSongsByCreateDateAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE liked ORDER BY title")
    fun likedSongsByNameAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE liked ORDER BY totalPlayTime")
    fun likedSongsByPlayTimeAsc(): Flow<List<Song>>

    fun likedSongs(
        sortType: SongSortType,
        descending: Boolean,
    ) = when (sortType) {
        SongSortType.CREATE_DATE -> likedSongsByCreateDateAsc()
        SongSortType.NAME ->
            likedSongsByNameAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs.sortedWith(compareBy(collator) { it.song.title })
            }

        SongSortType.ARTIST ->
            likedSongsByRowIdAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs
                    .sortedWith(
                        compareBy<Song, String>(collator) { song ->
                            song.artists.joinToString("") { it.name }
                        }.thenBy(collator) { it.album?.title.orEmpty() },
                    )
            }

        SongSortType.PLAY_TIME -> likedSongsByPlayTimeAsc()
    }.map { it.reversed(descending) }

    @Transaction
    @Query("SELECT COUNT(1) FROM song WHERE liked")
    fun likedSongsCount(): Flow<Int>

    // Lean SELECT-only projection of just the liked song ids, so online surfaces (which carry no local
    // `liked` flag on their SongItems) can cross-reference and pin liked songs to the top.
    @Query("SELECT id FROM song WHERE liked")
    fun likedSongIds(): Flow<List<String>>

    @Transaction
    // Row 879: in the album's own order (disc then track for local files), like the album screen.
    @Query("SELECT song.* FROM song JOIN song_album_map ON song.id = song_album_map.songId WHERE song_album_map.albumId = :albumId ORDER BY song_album_map.`index`")
    fun albumSongs(albumId: String): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM playlist_song_map WHERE playlistId = :playlistId ORDER BY position")
    fun playlistSongs(playlistId: String): Flow<List<PlaylistSong>>

    // "Tu biblioteca" on the artist page: include liked songs even when inLibrary is null.
    // YTM liked sync sets liked=true without always writing inLibrary — requiring only inLibrary hid
    // favorites the owner already marked (and that Home still surfaces via liked queries).
    @Transaction
    @Query(
        "SELECT song.* FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = :artistId AND (inLibrary IS NOT NULL OR liked = 1) ORDER BY COALESCE(inLibrary, likedDate)",
    )
    fun artistSongsByCreateDateAsc(artistId: String): Flow<List<Song>>

    @Transaction
    @Query(
        "SELECT song.* FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = :artistId AND (inLibrary IS NOT NULL OR liked = 1) ORDER BY title",
    )
    fun artistSongsByNameAsc(artistId: String): Flow<List<Song>>

    @Transaction
    @Query(
        "SELECT song.* FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = :artistId AND (inLibrary IS NOT NULL OR liked = 1) ORDER BY totalPlayTime",
    )
    fun artistSongsByPlayTimeAsc(artistId: String): Flow<List<Song>>

    /**
     * Same catalogue as [artistSongsByCreateDateAsc], but also matches other artist rows that share
     * the same display name (YouTube channel id vs locally-generated LA######## id). Empty [artistName]
     * falls back to id-only matching.
     */
    @Transaction
    @Query(
        """
        SELECT DISTINCT song.* FROM song_artist_map
        JOIN song ON song_artist_map.songId = song.id
        JOIN artist ON artist.id = song_artist_map.artistId
        WHERE (
            song.inLibrary IS NOT NULL
            OR song.liked = 1
            OR song.isDownloaded = 1
            OR song.isLocal = 1
            OR EXISTS (SELECT 1 FROM playlist_song_map WHERE playlist_song_map.songId = song.id)
          )
          AND (
            song_artist_map.artistId = :artistId
            OR (:artistName != '' AND LOWER(artist.name) = LOWER(:artistName))
          )
        ORDER BY COALESCE(song.inLibrary, song.likedDate)
        """,
    )
    fun artistLibraryOrLikedSongs(artistId: String, artistName: String): Flow<List<Song>>

    /**
     * «Tu biblioteca» on an artist's page. Owner 2026-12-06 (row 965; replaces 2026-12-01's «me gusta, descargado o exportado MP3»,
     * the same day's «me gusta más las descargadas a MP3» and row 673's «likes + his playlists»): «solo se tiene que rellenar si le
     * he dado me gusta a las canciones de ese artista; de lo contrario no tiene que haber nada allí». So: liked only. Exported MP3s,
     * downloads, playlists, the `inLibrary` stamp, history and other device files do not count. Same name bridging as
     * [artistLibraryOrLikedSongs].
     */
    @Transaction
    @Query(
        """
        SELECT DISTINCT song.* FROM song_artist_map
        JOIN song ON song_artist_map.songId = song.id
        JOIN artist ON artist.id = song_artist_map.artistId
        WHERE (
            song.liked = 1
          )
          AND (
            song_artist_map.artistId = :artistId
            OR (:artistName != '' AND LOWER(artist.name) = LOWER(:artistName))
          )
        ORDER BY COALESCE(song.inLibrary, song.likedDate)
        """,
    )
    fun artistPageLibrarySongs(artistId: String, artistName: String): Flow<List<Song>>

    // Owner 2026-12-22 (the cloud inside an artist's page and the suggestions): the cloud's songs by the range of their ids
    // (`aura-cloud://…`, CloudSongIds), so the index of the id is used.

    @Query(
        """
        SELECT * FROM artist WHERE id IN
            (SELECT artistId FROM song_artist_map WHERE songId >= 'aura-cloud://' AND songId < 'aura-cloud:/0')
        """,
    )
    fun cloudArtists(): Flow<List<ArtistEntity>>

    @Query("SELECT EXISTS (SELECT 1 FROM song_artist_map WHERE artistId = :artistId AND songId >= 'aura-cloud://' AND songId < 'aura-cloud:/0')")
    suspend fun artistHasCloudSongs(artistId: String): Boolean

    @Transaction
    @Query(
        """
        SELECT * FROM song WHERE id IN
            (SELECT songId FROM song_artist_map WHERE artistId IN (:artistIds) AND songId >= 'aura-cloud://' AND songId < 'aura-cloud:/0')
        ORDER BY title COLLATE NOCASE, id
        """,
    )
    fun cloudSongsByArtists(artistIds: List<String>): Flow<List<Song>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT * FROM album WHERE id IN
            (SELECT song.albumId FROM song JOIN song_artist_map ON song_artist_map.songId = song.id
             WHERE song_artist_map.artistId IN (:artistIds) AND song.id >= 'aura-cloud://' AND song.id < 'aura-cloud:/0')
        ORDER BY year DESC, title COLLATE NOCASE
        """,
    )
    fun cloudAlbumsByArtists(artistIds: List<String>): Flow<List<Album>>

    /** The lists that hold a song of an artist called one of [names], and whether all their songs are the cloud's. */
    @Query(
        """
        SELECT playlistId, SUM(CASE WHEN songId >= 'aura-cloud://' AND songId < 'aura-cloud:/0' THEN 1 ELSE 0 END) = COUNT(*) AS onlyCloud
        FROM playlist_song_map WHERE playlistId IN
            (SELECT playlist_song_map.playlistId FROM playlist_song_map
             JOIN song_artist_map ON song_artist_map.songId = playlist_song_map.songId
             JOIN artist ON artist.id = song_artist_map.artistId
             WHERE artist.name COLLATE NOCASE IN (:names))
        GROUP BY playlistId
        """,
    )
    suspend fun playlistsWithArtists(names: List<String>): List<PlaylistSource>

    data class PlaylistSource(val playlistId: String, val onlyCloud: Boolean)

    /** Owner 2026-12-08: the saved albums of an artist, by id or by the same name as [artistPageLibrarySongs] (dislike/ArtistDrop.kt). */
    @Query(
        """
        SELECT DISTINCT album.* FROM album_artist_map
        JOIN album ON album_artist_map.albumId = album.id
        JOIN artist ON artist.id = album_artist_map.artistId
        WHERE album.bookmarkedAt IS NOT NULL
          AND (
            album_artist_map.artistId = :artistId
            OR (:artistName != '' AND LOWER(artist.name) = LOWER(:artistName))
          )
        """,
    )
    fun savedAlbumsOfArtist(artistId: String, artistName: String): List<AlbumEntity>

    fun artistSongs(
        artistId: String,
        sortType: ArtistSongSortType,
        descending: Boolean,
        fromTimeStamp: Long? = null,
        toTimeStamp: Long? = null,
        limit: Int = -1
    ): Flow<List<Song>> {
        val songsFlow = when (sortType) {
            ArtistSongSortType.CREATE_DATE -> artistSongsByCreateDateAsc(artistId)
            ArtistSongSortType.NAME ->
                artistSongsByNameAsc(artistId).map { artistSongs ->
                    val collator = Collator.getInstance(Locale.getDefault())
                    collator.strength = Collator.PRIMARY
                    artistSongs.sortedWith(compareBy(collator) { it.song.title })
                }

            ArtistSongSortType.PLAY_TIME -> {
                if (fromTimeStamp != null && toTimeStamp != null) {
                    mostPlayedSongsByArtist(artistId, fromTimeStamp, toTimeStamp)
                } else {
                    artistSongsByPlayTimeAsc(artistId)
                }
            }
        }

        return songsFlow.map { songs ->
            val limitedSongs = if (limit > 0) songs.take(limit) else songs
            limitedSongs.reversed(descending)
        }
    }

    @Transaction
    @RewriteQueriesToDropUnusedColumns
    @Query(
        """
        SELECT s.*
        FROM song s
        JOIN (
            SELECT e.songId, SUM(e.playTime) as totalPlayTime
            FROM event e
            JOIN song_artist_map sam ON e.songId = sam.songId
            WHERE sam.artistId = :artistId AND e.timestamp >= :fromTimeStamp AND e.timestamp <= :toTimeStamp
            GROUP BY e.songId
        ) AS play_times ON s.id = play_times.songId
        ORDER BY play_times.totalPlayTime DESC
        """
    )
    fun mostPlayedSongsByArtist(artistId: String, fromTimeStamp: Long, toTimeStamp: Long): Flow<List<Song>>

    @Transaction
    @Query(
        """
        SELECT song.*
        FROM (SELECT relatedSongId, COUNT(1) AS referredCount
              FROM related_song_map
              WHERE songId IN (SELECT songId
                               FROM (SELECT songId
                                     FROM event
                                     ORDER BY ROWID DESC
                                     LIMIT 5)
                               UNION
                               SELECT songId
                               FROM (SELECT songId
                                     FROM event
                                     WHERE timestamp > :now - 86400000 * 7
                                     GROUP BY songId
                                     ORDER BY SUM(playTime) DESC
                                     LIMIT 5)
                               UNION
                               SELECT songId
                               FROM (SELECT songId
                                     FROM event
                                     WHERE timestamp > :now - 86400000 * 90
                                     GROUP BY songId
                                     ORDER BY SUM(playTime) DESC
                                     LIMIT 10)
                               UNION
                               SELECT id
                               FROM (SELECT id
                                     FROM song
                                     WHERE (SELECT COUNT(DISTINCT songId)
                                            FROM event
                                            WHERE timestamp > :now - 86400000 * 90) < 10
                                     ORDER BY totalPlayTime DESC
                                     LIMIT 10))
              GROUP BY relatedSongId) map
                 JOIN song ON song.id = map.relatedSongId
        ORDER BY referredCount DESC
        LIMIT 100
    """,
    )
    fun quickPicks(now: Long = System.currentTimeMillis()): Flow<List<Song>>

    // Home "Reproducido recientemente": distinct songs ordered by their MOST RECENT play event
    // (chronological history, no play-count weighting). event.id is the autoincrement PK, so
    // MAX(id) per songId == the latest listen. SELECT-only — no schema change.
    @Transaction
    @Query(
        """
        SELECT song.*
        FROM song
                 JOIN (SELECT songId, MAX(id) AS lastEventId
                       FROM event
                       GROUP BY songId) recent ON song.id = recent.songId
        ORDER BY recent.lastEventId DESC
        LIMIT :limit
    """,
    )
    fun recentlyPlayedSongs(limit: Int = 15): Flow<List<Song>>

    @Transaction
    @Query(
        """
        SELECT s.id, s.title, s.thumbnailUrl, s.isVideo,
               (SELECT name FROM artist WHERE id = sam.artistId) as artistName,
               (SELECT COUNT(1)
                FROM event
                WHERE songId = s.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS songCountListened,
               (SELECT SUM(event.playTime)
                FROM event
                WHERE songId = s.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS timeListened
        FROM song s
        LEFT JOIN song_artist_map sam ON s.id = sam.songId
        JOIN (SELECT songId
              FROM event
              WHERE timestamp > :fromTimeStamp
                AND timestamp <= :toTimeStamp
              GROUP BY songId
              ORDER BY SUM(playTime) DESC
              LIMIT :limit) AS top_songs ON s.id = top_songs.songId
        GROUP BY s.id
        ORDER BY timeListened DESC
        LIMIT :limit OFFSET :offset
        """,
    )
    fun mostPlayedSongsStats(
        fromTimeStamp: Long,
        limit: Int = 6,
        offset: Int = 0,
        toTimeStamp: Long? = LocalDateTime.now().toInstant(ZoneOffset.UTC).toEpochMilli(),
    ): Flow<List<SongWithStats>>

    @Transaction
    @RewriteQueriesToDropUnusedColumns
    @Query(
        """
        SELECT song.*,
               (SELECT COUNT(1)
                FROM event
                WHERE songId = song.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS songCountListened,
               (SELECT SUM(event.playTime)
                FROM event
                WHERE songId = song.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS timeListened
        FROM song
        JOIN (SELECT songId, SUM(playTime) AS rangePlayTime
                     FROM event
                     WHERE timestamp > :fromTimeStamp
                     AND timestamp <= :toTimeStamp
                     GROUP BY songId
                     ORDER BY SUM(playTime) DESC
                     LIMIT :limit)
        ON song.id = songId
        ORDER BY rangePlayTime DESC
        LIMIT :limit
        OFFSET :offset
    """,
    )
    fun mostPlayedSongs(
        fromTimeStamp: Long,
        limit: Int = 6,
        offset: Int = 0,
        toTimeStamp: Long? = LocalDateTime.now().toInstant(ZoneOffset.UTC).toEpochMilli(),
    ): Flow<List<Song>>

    /**
     * Owner 2026-12-18 («en el top 50 que está en el inicio … el orden de las más escuchadas arriba»): «Mi top» ranks by how many
     * times each song was played (one event per counted listen), then by the time listened. [mostPlayedSongs] ranks by time only
     * and feeds the taste features, so it stays as it is.
     */
    @Transaction
    @RewriteQueriesToDropUnusedColumns
    @Query(
        """
        SELECT song.*
        FROM song
        JOIN (SELECT songId, COUNT(1) AS plays, SUM(playTime) AS rangePlayTime
                     FROM event
                     WHERE timestamp > :fromTimeStamp
                     AND timestamp <= :toTimeStamp
                     GROUP BY songId
                     ORDER BY plays DESC, rangePlayTime DESC
                     LIMIT :limit)
        ON song.id = songId
        ORDER BY plays DESC, rangePlayTime DESC
        """,
    )
    fun topSongsByPlays(
        fromTimeStamp: Long,
        limit: Int,
        toTimeStamp: Long? = LocalDateTime.now().toInstant(ZoneOffset.UTC).toEpochMilli(),
    ): Flow<List<Song>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT artist.*,
               (SELECT COUNT(1)
                FROM song_artist_map
                         JOIN event ON song_artist_map.songId = event.songId
                WHERE artistId = artist.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS songCount,
               (SELECT SUM(event.playTime)
                FROM song_artist_map
                         JOIN event ON song_artist_map.songId = event.songId
                WHERE artistId = artist.id
                  AND timestamp > :fromTimeStamp AND timestamp <= :toTimeStamp) AS timeListened
        FROM artist
                 JOIN(SELECT artistId, SUM(songTotalPlayTime) AS totalPlayTime
                      FROM song_artist_map
                               JOIN (SELECT songId, SUM(playTime) AS songTotalPlayTime
                                     FROM event
                                     WHERE timestamp > :fromTimeStamp
                                     AND timestamp <= :toTimeStamp
                                     GROUP BY songId) AS e
                                    ON song_artist_map.songId = e.songId
                      GROUP BY artistId
                      ORDER BY totalPlayTime DESC
                      LIMIT :limit
                      OFFSET :offset)
                     ON artist.id = artistId
    """,
    )
    fun mostPlayedArtists(
        fromTimeStamp: Long,
        limit: Int = 6,
        offset: Int = 0,
        toTimeStamp: Long? = LocalDateTime.now().toInstant(ZoneOffset.UTC).toEpochMilli(),
    ): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
    SELECT album.*,
           COUNT(DISTINCT song_album_map.songId) as downloadCount,
           (SELECT COUNT(1)
            FROM song_album_map
                     JOIN event e ON song_album_map.songId = e.songId
            WHERE albumId = album.id
              AND e.timestamp > :fromTimeStamp
              AND e.timestamp <= :toTimeStamp) AS songCountListened,
           (SELECT SUM(e.playTime)
            FROM song_album_map
                     JOIN event e ON song_album_map.songId = e.songId
            WHERE albumId = album.id
              AND e.timestamp > :fromTimeStamp
              AND e.timestamp <= :toTimeStamp) AS timeListened
    FROM album
    JOIN song_album_map ON album.id = song_album_map.albumId
    WHERE album.id IN (
        SELECT sam.albumId
        FROM event
                 JOIN song_album_map sam ON event.songId = sam.songId
        WHERE event.timestamp > :fromTimeStamp
          AND event.timestamp <= :toTimeStamp
        GROUP BY sam.albumId
        HAVING sam.albumId IS NOT NULL
    )
    GROUP BY album.id
    ORDER BY timeListened DESC
    LIMIT :limit OFFSET :offset
    """
    )
    fun mostPlayedAlbums(
        fromTimeStamp: Long,
        limit: Int = 6,
        offset: Int = 0,
        toTimeStamp: Long? = LocalDateTime.now().toInstant(ZoneOffset.UTC).toEpochMilli(),
    ): Flow<List<Album>>

    @Query("SELECT SUM(playTime) FROM event WHERE timestamp >= :fromTimeStamp AND timestamp <= :toTimeStamp")
    fun getTotalPlayTimeInRange(fromTimeStamp: Long, toTimeStamp: Long): Flow<Long?>

    @Query("SELECT COUNT(DISTINCT songId) FROM event WHERE timestamp >= :fromTimeStamp AND timestamp <= :toTimeStamp")
    fun getUniqueSongCountInRange(fromTimeStamp: Long, toTimeStamp: Long): Flow<Int>

    @Query(
        """
        SELECT COUNT(DISTINCT artistId)
        FROM event
        JOIN song_artist_map ON event.songId = song_artist_map.songId
        WHERE timestamp >= :fromTimeStamp AND timestamp <= :toTimeStamp
    """
    )
    fun getUniqueArtistCountInRange(fromTimeStamp: Long, toTimeStamp: Long): Flow<Int>

    @Query(
        """
        SELECT COUNT(DISTINCT albumId)
        FROM event
        JOIN song ON event.songId = song.id
        WHERE timestamp >= :fromTimeStamp AND timestamp <= :toTimeStamp
    """
    )
    fun getUniqueAlbumCountInRange(fromTimeStamp: Long, toTimeStamp: Long): Flow<Int>

    // ── Registry rows 909-910: the plain reads behind Estadísticas «Tus hábitos» and «Tu año en Aura» (SELECT only).
    // The range is [from, to) on the stored timestamp (local wall-clock time read as UTC); ListeningStats does the rest.

    /** Changes whenever a listen is added or removed: the statistics recompute on THIS, never on a timer. */
    @Query("SELECT COUNT(*) FROM event")
    fun statsEventCount(): Flow<Int>

    @Query("SELECT songId, timestamp, playTime FROM event WHERE timestamp >= :fromTimeStamp AND timestamp < :toTimeStamp")
    suspend fun statsPlaysInRange(fromTimeStamp: Long, toTimeStamp: Long): List<StatsPlayRow>

    /** Row 1907: the newest [limit] plays, for his sessions' map (read at night while charging, never during playback). */
    @Query("SELECT songId, timestamp, playTime FROM event ORDER BY timestamp DESC LIMIT :limit")
    suspend fun recentPlaysForMap(limit: Int): List<StatsPlayRow>

    @Query(
        """
        SELECT id, title, duration, albumId, albumName, thumbnailUrl
        FROM song
        WHERE id IN (SELECT DISTINCT songId FROM event WHERE timestamp >= :fromTimeStamp AND timestamp < :toTimeStamp)
        """,
    )
    suspend fun statsSongsInRange(fromTimeStamp: Long, toTimeStamp: Long): List<StatsSongRow>

    @Query(
        """
        SELECT song_artist_map.songId AS songId, artist.id AS artistId, artist.name AS name, song_artist_map.position AS position
        FROM song_artist_map
        JOIN artist ON artist.id = song_artist_map.artistId
        WHERE song_artist_map.songId IN
              (SELECT DISTINCT songId FROM event WHERE timestamp >= :fromTimeStamp AND timestamp < :toTimeStamp)
        """,
    )
    suspend fun statsSongArtistsInRange(fromTimeStamp: Long, toTimeStamp: Long): List<StatsSongArtistRow>

    /** Row 910: how many listens a period has, so Inicio offers «Tu año en Aura» only when there is a summary to show. */
    @Query("SELECT COUNT(*) FROM event WHERE timestamp >= :fromTimeStamp AND timestamp < :toTimeStamp")
    suspend fun statsPlayCountInRange(fromTimeStamp: Long, toTimeStamp: Long): Int

    /** Row 910: the listening time of a period in ms, negatives as 0 (what `ListeningStats` adds), for the same Inicio check. */
    @Query("SELECT COALESCE(SUM(MAX(playTime, 0)), 0) FROM event WHERE timestamp >= :fromTimeStamp AND timestamp < :toTimeStamp")
    suspend fun statsPlayTimeInRange(fromTimeStamp: Long, toTimeStamp: Long): Long

    /** Every day with a listen, ever, as epoch days of the stored (local wall-clock) time: «Racha actual» is not cut by the chips. */
    @Query("SELECT DISTINCT timestamp / 86400000 FROM event")
    suspend fun statsListeningEpochDays(): List<Long>

    /** When each artist row was first played, ever (for «artistas nuevos»). */
    @Query(
        """
        SELECT artist.id AS artistId, artist.name AS name, MIN(event.timestamp) AS firstPlayed
        FROM event
        JOIN song_artist_map ON song_artist_map.songId = event.songId
        JOIN artist ON artist.id = song_artist_map.artistId
        GROUP BY artist.id
        """,
    )
    suspend fun statsArtistFirstPlays(): List<StatsArtistFirstPlayRow>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT album.*, count(song.dateDownload) downloadCount
        FROM album_artist_map
            JOIN album ON album_artist_map.albumId = album.id
            JOIN song ON album_artist_map.albumId = song.albumId
        WHERE artistId = :artistId
        GROUP BY album.id
        LIMIT :previewSize
    """
    )
    fun artistAlbumsPreview(artistId: String, previewSize: Int = 6): Flow<List<Album>>

    @Transaction
    @Query(
        """
        SELECT song.*
        FROM (SELECT songId AS eid,
                     SUM(CASE WHEN timestamp < (:now - 86400000 * 30 * 1) THEN playTime ELSE 0 END)  AS oldPlayTime,
                     SUM(CASE WHEN timestamp >= (:now - 86400000 * 30 * 1) THEN playTime ELSE 0 END) AS newPlayTime
              FROM event
              GROUP BY songId) AS t
                 JOIN song on song.id = t.eid
        WHERE t.oldPlayTime > 0
          AND 0.2 * t.oldPlayTime > t.newPlayTime
        ORDER BY t.oldPlayTime DESC
        LIMIT 100
    """
    )
    fun forgottenFavorites(now: Long = System.currentTimeMillis()): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE id = :songId")
    fun song(songId: String?): Flow<Song?>

    @Transaction
    @Query("""
        SELECT song.* FROM song 
        LEFT JOIN song_artist_map ON song.id = song_artist_map.songId 
        LEFT JOIN artist ON song_artist_map.artistId = artist.id 
        WHERE song.id = :id 
           OR (song.title = :title AND (:artistName IS NULL OR artist.name = :artistName))
        ORDER BY CASE WHEN song.id = :id THEN 0 ELSE 1 END
        LIMIT 1
    """)
    fun songWithEquivalent(id: String, title: String, artistName: String?): Flow<Song?>


    @Transaction
    @Query("SELECT * FROM song WHERE id = :songId LIMIT 1")
    suspend fun getSongById(songId: String): Song?

    @Transaction
    @Query("SELECT * FROM song WHERE id = :songId LIMIT 1")
    fun getSongByIdBlocking(songId: String): Song?

    @Transaction
    @Query("SELECT * FROM song WHERE id IN (:songIds)")
    suspend fun getSongsByIds(songIds: List<String>): List<Song>

    @Transaction
    @Query("SELECT * FROM song WHERE id IN (:songIds)")
    fun getSongsByIdsFlow(songIds: List<String>): Flow<List<Song>>


    /** Row 2005: streamed songs whose artist is a track length («3:45») under an id Aura made up (a real artist has its channel's). */
    @Query(
        "SELECT DISTINCT song.id FROM song_artist_map JOIN artist ON artist.id = song_artist_map.artistId JOIN song ON song.id = song_artist_map.songId " +
            "WHERE song.isLocal = 0 AND artist.id LIKE 'LA%' AND (artist.name GLOB '[0-9]:[0-9][0-9]' OR artist.name GLOB '[0-9][0-9]:[0-9][0-9]' OR artist.name GLOB '[0-9][0-9][0-9]:[0-9][0-9]' OR artist.name GLOB '[0-9]:[0-9][0-9]:[0-9][0-9]' OR artist.name GLOB '[0-9][0-9]:[0-9][0-9]:[0-9][0-9]')",
    )
    suspend fun songIdsWithLengthAsArtist(): List<String>

    /** Row 2005: the made-up length artists no song nor album uses any more. */
    @Query(
        "DELETE FROM artist WHERE id LIKE 'LA%' AND (name GLOB '[0-9]:[0-9][0-9]' OR name GLOB '[0-9][0-9]:[0-9][0-9]' OR name GLOB '[0-9][0-9][0-9]:[0-9][0-9]' OR name GLOB '[0-9]:[0-9][0-9]:[0-9][0-9]' OR name GLOB '[0-9][0-9]:[0-9][0-9]:[0-9][0-9]') " +
            "AND id NOT IN (SELECT artistId FROM song_artist_map) AND id NOT IN (SELECT artistId FROM album_artist_map)",
    )
    fun deleteUnusedLengthArtists()

    /** Row 2191: streamed songs whose artist, under an id Aura made up, has one of [names] (the type of a search result: «Canción»). */
    @Query(
        "SELECT DISTINCT song.id FROM song_artist_map JOIN artist ON artist.id = song_artist_map.artistId JOIN song ON song.id = song_artist_map.songId " +
            "WHERE song.isLocal = 0 AND artist.id LIKE 'LA%' AND artist.name IN (:names)",
    )
    suspend fun songIdsWithArtistNamed(names: List<String>): List<String>

    /** Row 2191: the made-up artists of those [names] that no song nor album uses any more. */
    @Query(
        "DELETE FROM artist WHERE id LIKE 'LA%' AND name IN (:names) " +
            "AND id NOT IN (SELECT artistId FROM song_artist_map) AND id NOT IN (SELECT artistId FROM album_artist_map)",
    )
    fun deleteUnusedArtistsNamed(names: List<String>)

    @Transaction
    @Query("SELECT * FROM song_artist_map WHERE songId = :songId")
    fun songArtistMap(songId: String): List<SongArtistMap>

    @Transaction
    @Query("SELECT * FROM song")
    fun allSongs(): Flow<List<Song>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT DISTINCT artist.*,
               (SELECT COUNT(1)
                FROM song_artist_map
                         JOIN event ON song_artist_map.songId = event.songId
                WHERE artistId = artist.id) AS songCount
        FROM artist
                 LEFT JOIN(SELECT artistId, SUM(songTotalPlayTime) AS totalPlayTime
                      FROM song_artist_map
                               JOIN (SELECT songId, SUM(playTime) AS songTotalPlayTime
                                     FROM event
                                     GROUP BY songId) AS e
                                    ON song_artist_map.songId = e.songId
                      GROUP BY artistId
                      ORDER BY totalPlayTime DESC) AS artistTotalPlayTime
                     ON artist.id = artistId
                     OR artist.followedByUserAt IS NOT NULL
                     ORDER BY
                      CASE
                        WHEN artistTotalPlayTime.artistId IS NULL THEN 1
                        ELSE 0
                      END,
                      artistTotalPlayTime.totalPlayTime DESC
    """,
    )
    fun allArtistsByPlayTime(): Flow<List<Artist>>

    // Row 343: `getSetVideoId` (SELECT … FROM set_video_id) removed. Nothing in the app ever writes that
    // table, so every lookup returned null and playlist removals silently never reached YouTube. The
    // entry id lives in PlaylistSongMap.setVideoId — use RemotePlaylistEdits.

    @Transaction
    @Query("SELECT * FROM format WHERE id = :id")
    fun format(id: String?): Flow<FormatEntity?>

    /** Synchronous single-column read: lets the local-media scanner PRESERVE a cached per-play loudness
     *  measurement when it rebuilds a local song's FormatEntity on rescan (else the rescan wipes it to null). */
    @Query("SELECT measuredLoudnessDb FROM format WHERE id = :id")
    fun measuredLoudnessDbForId(id: String): Double?

    /** Row 2322: the songs [iad1tya.echo.music.localmedia.LocalLoudnessWorker] has to listen to, newest first (cloud songs too: it leaves them out). */
    @Query(
        "SELECT format.id, format.contentLength FROM format JOIN song ON song.id = format.id WHERE song.isLocal = 1 AND song.isVideo = 0 " +
            "AND format.loudnessDb IS NULL AND format.perceptualLoudnessDb IS NULL AND format.measuredLoudnessDb IS NULL ORDER BY song.rowid DESC",
    )
    fun localSongsWithoutLoudness(): List<iad1tya.echo.music.localmedia.LocalSongWithoutLoudness>

    @Query("UPDATE format SET measuredLoudnessDb = :loudness WHERE id = :id")
    fun setMeasuredLoudness(id: String, loudness: Double)

    /** Row 2324: how many times each of the person's own songs was heard, and the last one (as [Event.timestamp] holds it). */
    @Query("SELECT songId AS id, COUNT(*) AS plays, MAX(timestamp) AS lastAt FROM event WHERE songId IN (SELECT id FROM song WHERE isLocal = 1) GROUP BY songId")
    fun ownSongPlays(): Flow<List<iad1tya.echo.music.localmedia.OwnSongPlays>>

    /** Row 1718: the format read on the stream loader thread, on the calling thread (no Flow: no wait for Room's 4 query threads). */
    @Query("SELECT * FROM format WHERE id = :id")
    fun formatNow(id: String): FormatEntity?

    @Transaction
    @Query("SELECT * FROM lyrics WHERE id = :id")
    fun lyrics(id: String?): Flow<LyricsEntity?>

    /** Row 1720: the lyrics already on the phone of up to [limit] songs of [artistId], for the seed artist's faith. */
    @Query(
        "SELECT lyrics.lyrics FROM lyrics JOIN song_artist_map ON lyrics.id = song_artist_map.songId " +
            "WHERE song_artist_map.artistId = :artistId AND lyrics.lyrics != '' AND lyrics.lyrics != 'LYRICS_NOT_FOUND' LIMIT :limit",
    )
    suspend fun artistLyrics(artistId: String, limit: Int = 12): List<String>

    /**
     * Records that this row agrees with the current matching rules, so it is never re-verified.
     * Touches ONE column of ONE row - it must not disturb a translation or a user's own text.
     */
    @Query("UPDATE lyrics SET matchRulesVersion = :rulesVersion WHERE id = :id")
    fun markLyricsMatchVerified(id: String, rulesVersion: Int)

    /**
     * Replaces lyrics that the fixed matcher disagrees with, PARKING the old text in
     * `supersededLyrics` instead of destroying it.
     *
     * `AND userEdited = 0` is a hard floor, not an optimisation: even if a caller were to hand this
     * a song the user wrote themselves, SQLite updates zero rows. Anything a human typed is
     * unreachable from here.
     *
     * The translation columns are cleared in the same statement because a translation belongs to the
     * text it was made from. Leaving it would pin the OLD song's translated lines underneath the new
     * (correct) lyrics - the same wrong-song bug wearing a different hat.
     *
     * `supersededLyrics` is only filled when it is still empty, so it always holds the OLDEST text -
     * the one that may be the user's. A later rules generation repairing the same row again would
     * otherwise overwrite the user's original with a machine result from the previous repair.
     * (SQL evaluates every right-hand side against the pre-update row, so `lyrics` here is the old
     * text, not `:newLyrics`.)
     *
     * `AND lyrics = :expectedLyrics` (row 1233): only the text the repair read before its search; lyrics
     * saved meanwhile (a «Cargar de nuevo») are not overwritten.
     */
    @Query(
        "UPDATE lyrics SET lyrics = :newLyrics, provider = :provider, " +
            "supersededLyrics = CASE WHEN supersededLyrics = '' THEN lyrics ELSE supersededLyrics END, " +
            "matchRulesVersion = :rulesVersion, translatedLyrics = '', translationLanguage = '', " +
            "translationMode = '' WHERE id = :id AND userEdited = 0 AND lyrics = :expectedLyrics",
    )
    fun repairMismatchedLyrics(id: String, newLyrics: String, provider: String, rulesVersion: Int, expectedLyrics: String): Int

    /**
     * Puts back the text a repair displaced and marks the row user-owned, so the automatic passes
     * leave it alone from then on. This is what makes the repair reversible by the user.
     */
    @Query(
        "UPDATE lyrics SET lyrics = supersededLyrics, supersededLyrics = '', userEdited = 1, " +
            "translatedLyrics = '', translationLanguage = '', translationMode = '' " +
            "WHERE id = :id AND supersededLyrics <> ''",
    )
    fun restoreSupersededLyrics(id: String): Int

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND (song.inLibrary IS NOT NULL OR song.liked = 1)) AS songCount FROM artist WHERE songCount > 0 ORDER BY rowId")
    fun artistsByCreateDateAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND (song.inLibrary IS NOT NULL OR song.liked = 1)) AS songCount FROM artist WHERE songCount > 0 ORDER BY name")
    fun artistsByNameAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND (song.inLibrary IS NOT NULL OR song.liked = 1)) AS songCount FROM artist WHERE songCount > 0 ORDER BY songCount")
    fun artistsBySongCountAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT artist.*,
               (SELECT COUNT(1)
                FROM song_artist_map
                         JOIN song ON song_artist_map.songId = song.id
                WHERE artistId = artist.id
                  AND (song.inLibrary IS NOT NULL OR song.liked = 1)) AS songCount
        FROM artist
                 JOIN(SELECT artistId, SUM(totalPlayTime) AS totalPlayTime
                      FROM song_artist_map
                               JOIN song
                                    ON song_artist_map.songId = song.id
                      GROUP BY artistId
                      ORDER BY totalPlayTime)
                     ON artist.id = artistId
        WHERE songCount > 0
    """
    )
    fun artistsByPlayTimeAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND (song.inLibrary IS NOT NULL OR song.liked = 1)) AS songCount FROM artist WHERE followedByUserAt IS NOT NULL ORDER BY followedByUserAt")
    fun artistsBookmarkedByCreateDateAsc(): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND (song.inLibrary IS NOT NULL OR song.liked = 1)) AS songCount FROM artist WHERE followedByUserAt IS NOT NULL ORDER BY name")
    fun artistsBookmarkedByNameAsc(): Flow<List<Artist>>

    // The names of the followed artists only (the same `followedByUserAt` test as above), without the song count: re-read when the
    // artist table changes, not on every write to the song table (battery, rule 7).
    @Query("SELECT name FROM artist WHERE followedByUserAt IS NOT NULL")
    fun followedArtistNames(): Flow<List<String>>
    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND (song.inLibrary IS NOT NULL OR song.liked = 1)) AS songCount FROM artist WHERE followedByUserAt IS NOT NULL ORDER BY songCount")
    fun artistsBookmarkedBySongCountAsc(): Flow<List<Artist>>

    // LEFT JOIN + COALESCE on purpose: an INNER JOIN dropped every followed artist with no rows in
    // song_artist_map yet (nothing of theirs is in the `song` table), so picking "play time" made
    // followed artists DISAPPEAR from the Library instead of just sorting them. They now sort with 0.
    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT artist.*,
               (SELECT COUNT(1)
                FROM song_artist_map
                         JOIN song ON song_artist_map.songId = song.id
                WHERE artistId = artist.id
                  AND (song.inLibrary IS NOT NULL OR song.liked = 1)) AS songCount
        FROM artist
                 LEFT JOIN(SELECT artistId, SUM(totalPlayTime) AS totalPlayTime
                           FROM song_artist_map
                                    JOIN song
                                         ON song_artist_map.songId = song.id
                           GROUP BY artistId) AS artistPlayTime
                     ON artist.id = artistPlayTime.artistId
        WHERE followedByUserAt IS NOT NULL
        ORDER BY COALESCE(artistPlayTime.totalPlayTime, 0)
    """
    )
    fun artistsBookmarkedByPlayTimeAsc(): Flow<List<Artist>>

    /**
     * Every artist that merely has a song in the library (`inLibrary` / liked). NOT a Library-screen
     * list: owner 2026-10-20, «quiero exclusivamente a lo que mi cuenta está suscrito … me salen
     * artistas y cuando me meto me sale que no estoy suscrito». The Library «Artistas» tab, the hub
     * and Android Auto read [artistsBookmarked] only; this one is kept for the backup export
     * (`BackupRestoreViewModel`), where "every artist the library knows" is exactly what is wanted.
     * `ArtistLibraryListGuardTest` fails if a screen ViewModel calls it again.
     */
    fun artists(sortType: ArtistSortType, descending: Boolean) =
        when (sortType) {
            ArtistSortType.CREATE_DATE -> artistsByCreateDateAsc()
            ArtistSortType.NAME -> artistsByNameAsc()
            ArtistSortType.SONG_COUNT -> artistsBySongCountAsc()
            ArtistSortType.PLAY_TIME -> artistsByPlayTimeAsc()
        }.map { artists ->
            artists
                .filter { it.artist.isYouTubeArtist || it.artist.isLocal } 
                .reversed(descending)
        }

    /**
     * Followed ("suscrito") artists. Deliberately NOT filtered by id format: every query below
     * already restricts to `followedByUserAt IS NOT NULL`, which IS the definition of "followed" —
     * a DELIBERATE follow (a tap on the follow button, the onboarding picker, a Spotify/Tidal/Deezer
     * import, or a subscription read back from the account).
     *
     * These queries used to key off `bookmarkedAt`, which a bulk statement
     * (`followArtistsWithContent`, removed in 0.6.232) stamped on EVERY artist with so much as one
     * song in the library — playing or liking a song was enough. Every surface reading them then
     * showed "Suscrito" for artists the user had never followed ("a todo lo que escucho y le doy
     * play automáticamente se suscribe"). `bookmarkedAt` must never be read as a subscription again.
     */
    fun artistsBookmarked(sortType: ArtistSortType, descending: Boolean) =
        when (sortType) {
            ArtistSortType.CREATE_DATE -> artistsBookmarkedByCreateDateAsc()
            ArtistSortType.NAME -> artistsBookmarkedByNameAsc().map { artists ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                artists.sortedWith(compareBy(collator) { it.artist.name })
            }
            ArtistSortType.SONG_COUNT -> artistsBookmarkedBySongCountAsc()
            ArtistSortType.PLAY_TIME -> artistsBookmarkedByPlayTimeAsc()
        }.map { artists ->
            // ONE row per channel: the same channel stored as `UC…` and `MPLAUC…` is one subscription
            // (the artist screen's `isSubscribed` already counts it as one), so it is one row and one
            // unit of the «N artistas» counter here too.
            // Row 2102: and so is an artist stored under its page id and under its channel id; the row that carries the songs stays.
            val shown = artists.groupBy { ArtistSyncPolicy.subscriptionKey(it.artist) }
                .mapValues { (_, rows) -> rows.maxBy { it.songCount }.id }
            artists.filter { shown[ArtistSyncPolicy.subscriptionKey(it.artist)] == it.id }.reversed(descending)
        }

    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND (song.inLibrary IS NOT NULL OR song.liked = 1)) AS songCount FROM artist WHERE id = :id")
    fun artist(id: String): Flow<Artist?>

    /**
     * Is ANY of these ids (the `UC…` / `MPLAUC…` spellings of one channel, see
     * `ArtistSyncPolicy.aliasIds`) a deliberate follow? Keyed off `followedByUserAt` like every other
     * subscription display (registry #154), never `bookmarkedAt`.
     *
     * Row 2102: YouTube Music gives most artists TWO ids: the page's (the one songs link to) and the channel its button
     * subscribes (`channelId`). The follow may be stored under either, so rows that share the channel count as one.
     */
    @Query(
        """
        SELECT EXISTS(SELECT 1 FROM artist WHERE followedByUserAt IS NOT NULL AND (
            id IN (:ids)
            OR channelId IN (:ids)
            OR channelId IN (SELECT own.channelId FROM artist AS own WHERE own.id IN (:ids) AND own.channelId LIKE 'UC%')
            OR id IN (SELECT own.channelId FROM artist AS own WHERE own.id IN (:ids) AND own.channelId LIKE 'UC%')
            OR id IN (SELECT 'MPLA' || own.channelId FROM artist AS own WHERE own.id IN (:ids) AND own.channelId LIKE 'UC%')
        ))
        """
    )
    fun isAnyArtistFollowed(ids: List<String>): Flow<Boolean>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE EXISTS(SELECT * FROM song WHERE song.albumId = album.id AND song.inLibrary IS NOT NULL) ORDER BY rowId")
    fun albumsByCreateDateAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE EXISTS(SELECT * FROM song WHERE song.albumId = album.id AND song.inLibrary IS NOT NULL) ORDER BY title")
    fun albumsByNameAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE EXISTS(SELECT * FROM song WHERE song.albumId = album.id AND song.inLibrary IS NOT NULL) ORDER BY year")
    fun albumsByYearAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE EXISTS(SELECT * FROM song WHERE song.albumId = album.id AND song.inLibrary IS NOT NULL) ORDER BY songCount")
    fun albumsBySongCountAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE EXISTS(SELECT * FROM song WHERE song.albumId = album.id AND song.inLibrary IS NOT NULL) ORDER BY duration")
    fun albumsByLengthAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT album.*
        FROM album
                 JOIN song
                      ON song.albumId = album.id
        WHERE EXISTS(SELECT * FROM song WHERE song.albumId = album.id AND song.inLibrary IS NOT NULL)
        GROUP BY album.id
        ORDER BY SUM(song.totalPlayTime)
    """,
    )
    fun albumsByPlayTimeAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE bookmarkedAt IS NOT NULL ORDER BY bookmarkedAt, rowId")
    fun albumsLikedByCreateDateAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE bookmarkedAt IS NOT NULL ORDER BY title")
    fun albumsLikedByNameAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE bookmarkedAt IS NOT NULL ORDER BY year")
    fun albumsLikedByYearAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE bookmarkedAt IS NOT NULL ORDER BY songCount")
    fun albumsLikedBySongCountAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE bookmarkedAt IS NOT NULL ORDER BY duration")
    fun albumsLikedByLengthAsc(): Flow<List<Album>>

    // LEFT JOIN + COALESCE on purpose: an INNER JOIN dropped every liked album whose tracks aren't in
    // the `song` table yet (saved but never opened/downloaded), so picking "play time" made liked
    // albums DISAPPEAR from the Library instead of just sorting them. They now sort with 0.
    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT album.*
        FROM album
                 LEFT JOIN song
                      ON song.albumId = album.id
        WHERE bookmarkedAt IS NOT NULL
        GROUP BY album.id
        ORDER BY COALESCE(SUM(song.totalPlayTime), 0)
    """
    )
    fun albumsLikedByPlayTimeAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE isUploaded = 1 ORDER BY rowId")
    fun albumsUploadedByCreateDateAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE isUploaded = 1 ORDER BY title")
    fun albumsUploadedByNameAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE isUploaded = 1 ORDER BY year")
    fun albumsUploadedByYearAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE isUploaded = 1 ORDER BY songCount")
    fun albumsUploadedBySongCountAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE isUploaded = 1 ORDER BY duration")
    fun albumsUploadedByLengthAsc(): Flow<List<Album>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        """
        SELECT album.*
        FROM album
                 JOIN song
                      ON song.albumId = album.id
        WHERE album.isUploaded = 1
        GROUP BY album.id
        ORDER BY SUM(song.totalPlayTime)
    """
    )
    fun albumsUploadedByPlayTimeAsc(): Flow<List<Album>>

    fun albums(
        sortType: AlbumSortType,
        descending: Boolean,
    ) = when (sortType) {
        AlbumSortType.CREATE_DATE -> albumsByCreateDateAsc()
        AlbumSortType.NAME ->
            albumsByNameAsc().map { albums ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                albums.sortedWith(compareBy(collator) { it.album.title })
            }

        AlbumSortType.ARTIST ->
            albumsByCreateDateAsc().map { albums ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                albums.sortedWith(compareBy(collator) { album -> album.artists.joinToString("") { it.name } })
            }

        AlbumSortType.YEAR -> albumsByYearAsc()
        AlbumSortType.SONG_COUNT -> albumsBySongCountAsc()
        AlbumSortType.LENGTH -> albumsByLengthAsc()
        AlbumSortType.PLAY_TIME -> albumsByPlayTimeAsc()
    }.map { it.reversed(descending) }

    fun albumsLiked(
        sortType: AlbumSortType,
        descending: Boolean,
    ) = when (sortType) {
        AlbumSortType.CREATE_DATE -> albumsLikedByCreateDateAsc()
        AlbumSortType.NAME ->
            albumsLikedByNameAsc().map { albums ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                albums.sortedWith(compareBy(collator) { it.album.title })
            }

        AlbumSortType.ARTIST ->
            albumsLikedByCreateDateAsc().map { albums ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                albums.sortedWith(compareBy(collator) { album -> album.artists.joinToString("") { it.name } })
            }

        AlbumSortType.YEAR -> albumsLikedByYearAsc()
        AlbumSortType.SONG_COUNT -> albumsLikedBySongCountAsc()
        AlbumSortType.LENGTH -> albumsLikedByLengthAsc()
        AlbumSortType.PLAY_TIME -> albumsLikedByPlayTimeAsc()
    }.map { it.reversed(descending) }

    fun albumsUploaded(
        sortType: AlbumSortType,
        descending: Boolean,
    ) = when (sortType) {
        AlbumSortType.CREATE_DATE -> albumsUploadedByCreateDateAsc()
        AlbumSortType.NAME ->
            albumsUploadedByNameAsc().map { albums ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                albums.sortedWith(compareBy(collator) { it.album.title })
            }

        AlbumSortType.ARTIST ->
            albumsUploadedByCreateDateAsc().map { albums ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                albums.sortedWith(compareBy(collator) { album -> album.artists.joinToString("") { it.name } })
            }

        AlbumSortType.YEAR -> albumsUploadedByYearAsc()
        AlbumSortType.SONG_COUNT -> albumsUploadedBySongCountAsc()
        AlbumSortType.LENGTH -> albumsUploadedByLengthAsc()
        AlbumSortType.PLAY_TIME -> albumsUploadedByPlayTimeAsc()
    }.map { it.reversed(descending) }

    /**
     * Row 1268 (ninth review): every stored album's id and title, saved or not, with or without artists or songs — a removed edition (or
     * a device sync's shell) keeps «Guardar … los estrenos de los artistas que sigo» from saving its release again. Two short columns,
     * read once a radar pass; the titles are compared in Kotlin (SQLite's `LIKE` misses accents and non-ASCII case).
     */
    @Query("SELECT id, title FROM album")
    suspend fun albumIdsAndTitles(): List<AlbumIdTitle>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query("SELECT * FROM album WHERE id = :id")
    fun album(id: String): Flow<Album?>

    @Transaction
    @Query("SELECT * FROM album WHERE id = :albumId")
    fun albumWithSongs(albumId: String): Flow<AlbumWithSongs?>

    @Transaction
    @Query("SELECT * FROM album_artist_map WHERE albumId = :albumId")
    fun albumArtistMaps(albumId: String): List<AlbumArtistMap>

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE bookmarkedAt IS NOT NULL ORDER BY bookmarkedAt, rowId")
    fun playlistsByCreateDateAsc(): Flow<List<Playlist>>

    @Transaction
    @Query(
        "SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE bookmarkedAt IS NOT NULL ORDER BY lastUpdateTime",
    )
    fun playlistsByUpdatedDateAsc(): Flow<List<Playlist>>

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE bookmarkedAt IS NOT NULL ORDER BY name")
    fun playlistsByNameAsc(): Flow<List<Playlist>>

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE bookmarkedAt IS NOT NULL ORDER BY songCount")
    fun playlistsBySongCountAsc(): Flow<List<Playlist>>

    fun playlists(
        sortType: PlaylistSortType,
        descending: Boolean,
    ) = when (sortType) {
        PlaylistSortType.CREATE_DATE -> playlistsByCreateDateAsc()
        PlaylistSortType.NAME ->
            playlistsByNameAsc().map { playlists ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                playlists.sortedWith(compareBy(collator) { it.playlist.name })
            }

        PlaylistSortType.SONG_COUNT -> playlistsBySongCountAsc()
        PlaylistSortType.LAST_UPDATED -> playlistsByUpdatedDateAsc()
    }.map { it.reversed(descending) }

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE id = :playlistId")
    fun playlist(playlistId: String): Flow<Playlist?>
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE id = :playlistId")
    suspend fun getPlaylistById(playlistId: String): Playlist?

    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE isEditable AND bookmarkedAt IS NOT NULL ORDER BY bookmarkedAt, rowId")
    fun editablePlaylistsByCreateDateAsc(): Flow<List<Playlist>>

    // ORDER BY + LIMIT are load-bearing: with a legacy duplicate pair (one row the user un-saved, one the
    // old sync re-inserted) an unordered query returned whichever row the cursor happened to yield first,
    // so the online screen's Save/Saved state could target the wrong row and create a THIRD one.
    // Saved rows win; among equals the oldest.
    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE browseId = :browseId ORDER BY bookmarkedAt IS NULL, rowId LIMIT 1")
    fun playlistByBrowseId(browseId: String): Flow<Playlist?>

    /** Row 1002: the library's lists saved from YouTube (the playlist table only, so a song added to a list does not re-run it). */
    @Query("SELECT * FROM playlist WHERE browseId IS NOT NULL AND bookmarkedAt IS NOT NULL")
    fun savedOnlinePlaylists(): Flow<List<PlaylistEntity>>

    /**
     * EVERY local row for a remote playlist, including rows the user un-saved/removed (bookmarkedAt
     * NULL) and any accidental duplicates. The sync MUST look here, not through the Library-filtered
     * queries: those only see bookmarked rows, so a playlist the user removed looked "missing" and got
     * re-inserted as a second row on the next sync — the removal undid itself and left a duplicate.
     */
    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE browseId = :browseId ORDER BY rowId")
    fun playlistsByBrowseIdBlocking(browseId: String): List<Playlist>

    /**
     * EVERY row that came from a remote playlist, INCLUDING tombstones (bookmarkedAt NULL — rows kept so
     * the sync won't resurrect a playlist the user removed). "Clear synced content" must use this: a
     * Library-filtered read cannot see a browseId whose only row is a tombstone, so those rows survived
     * a full reset holding their entire song map, and the sync then skipped those playlists forever.
     */
    @Transaction
    @Query("SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE browseId IS NOT NULL ORDER BY rowId")
    fun playlistsWithBrowseIdBlocking(): List<Playlist>

    /**
     * The playlists that ALREADY contain any of [songIds].
     *
     * Owner request (2026-09-15): the "añadir a una lista" picker must say, before you choose,
     * which lists the song is already in. A Flow rather than a one-shot read so the marks update
     * the moment a song is added — the picker stays open for several adds in a row.
     */
    @Query("SELECT DISTINCT playlistId from playlist_song_map WHERE songId IN (:songIds)")
    fun playlistIdsContaining(songIds: List<String>): Flow<List<String>>

    /**
     * Every playlist row that holds [songId], for the player's «Ir a la lista» (owner 2026-11-22). Unfiltered on purpose: which
     * of them are the user's is decided in one tested place, `PlayerPlaylistRoute.isUsersPlaylist`. A Flow, so the chip follows
     * an add or a removal while the player is open.
     */
    @Query(
        """
        SELECT DISTINCT playlist.* FROM playlist
        INNER JOIN playlist_song_map ON playlist.id = playlist_song_map.playlistId
        WHERE playlist_song_map.songId = :songId
        ORDER BY playlist.name COLLATE NOCASE
        """
    )
    fun playlistsContainingSong(songId: String): Flow<List<PlaylistEntity>>

    /**
     * Row 505 (owner 2026-10-29): the NAMES of the library lists that hold [songId], for the download sheet — «esta canción ya
     * está descargada y está en estas listas». Only lists the user keeps (a removed list leaves a tombstone with a null
     * bookmark), alphabetical.
     */
    @Query(
        """
        SELECT DISTINCT playlist.name FROM playlist
        INNER JOIN playlist_song_map ON playlist.id = playlist_song_map.playlistId
        WHERE playlist_song_map.songId = :songId AND playlist.bookmarkedAt IS NOT NULL AND playlist.name != ''
        ORDER BY playlist.name COLLATE NOCASE
        """
    )
    fun playlistNamesContaining(songId: String): Flow<List<String>>

    @Query("SELECT songId from playlist_song_map WHERE playlistId = :playlistId AND songId IN (:songIds)")
    fun playlistDuplicates(
        playlistId: String,
        songIds: List<String>,
    ): List<String>

    /**
     * Listas con descarga automática encendida. Ver [iad1tya.echo.music.playback.PlaylistAutoDownload].
     *
     * Lectura de UNA vez y no un `Flow`: quien la usa es el reconciliador, que corre en momentos
     * concretos (al encender el interruptor, al añadir canciones, al terminar una sincronización) y no
     * quiere quedarse suscrito a la tabla.
     */
    @Query("SELECT * FROM playlist WHERE autoDownload = 1")
    fun autoDownloadPlaylists(): List<PlaylistEntity>

    /** Los ids de las canciones de una lista, de una vez y en orden. */
    @Query("SELECT songId FROM playlist_song_map WHERE playlistId = :playlistId ORDER BY position")
    fun playlistSongIdsOnce(playlistId: String): List<String>

    /** «Mezcla inteligente»: the same ids, live, so a suggestion's mark goes once it is added. Watches only playlist_song_map. */
    @Query("SELECT songId FROM playlist_song_map WHERE playlistId = :playlistId")
    fun playlistSongIdsFlow(playlistId: String): Flow<List<String>>

    /** Los títulos que la notificación de descarga necesita, sin traerse la fila entera. */
    @Query("SELECT id, title FROM song WHERE id IN (:songIds)")
    fun songTitlesFor(songIds: List<String>): List<SongIdTitle>

    @Transaction
    fun addSongToPlaylist(playlist: Playlist, songIds: List<String>) {
        var position = playlist.songCount
        songIds.forEach { id ->
            if (id.isNotBlank()) {
                insert(SongEntity(id = id, title = id))
                insert(
                    PlaylistSongMap(
                        songId = id,
                        playlistId = playlist.id,
                        position = position++
                    )
                )
            }
        }
        update(playlist.playlist.copy(lastUpdateTime = java.time.LocalDateTime.now()))
    }

    fun downloadedSongs(
        sortType: SongSortType,
        descending: Boolean
    ): Flow<List<Song>> = when (sortType) {
        SongSortType.CREATE_DATE -> downloadedSongsByCreateDateAsc()
        SongSortType.NAME -> downloadedSongsByNameAsc().map { songs ->
            val collator = Collator.getInstance(Locale.getDefault())
            collator.strength = Collator.PRIMARY
            songs.sortedWith(compareBy(collator) { it.song.title })
        }

        SongSortType.ARTIST -> downloadedSongsByNameAsc().map { songs ->
            val collator = Collator.getInstance(Locale.getDefault())
            collator.strength = Collator.PRIMARY
            songs.sortedWith(compareBy(collator) { song ->
                song.artists.joinToString("") { it.name }
            })
        }

        SongSortType.PLAY_TIME -> downloadedSongsByPlayTimeAsc()
    }.map { it.reversed(descending) }

    /**
     * Albums with at least one downloaded song, newest download first — the offline body's "Álbumes descargados".
     * Counts come from the song rows themselves (`isDownloaded`), the same flag [downloadedSongs] lists.
     */
    @Query(
        """
        SELECT album.id AS id,
               album.title AS title,
               album.thumbnailUrl AS thumbnailUrl,
               COUNT(DISTINCT song.id) AS downloaded,
               MAX(album.songCount, COUNT(DISTINCT song.id)) AS total
        FROM album
        JOIN song_album_map ON song_album_map.albumId = album.id
        JOIN song ON song.id = song_album_map.songId
        WHERE song.isDownloaded = 1
        GROUP BY album.id
        ORDER BY MAX(song.dateDownload) DESC
        """,
    )
    fun downloadedAlbums(): Flow<List<OfflineCollection>>

    /**
     * Library playlists (bookmarked, the ones Biblioteca lists) with at least one downloaded song. The cover is the
     * playlist's own, or the first downloaded song's when it has none.
     */
    @Query(
        """
        SELECT playlist.id AS id,
               playlist.name AS title,
               COALESCE(
                   playlist.thumbnailUrl,
                   (SELECT s.thumbnailUrl FROM playlist_song_map m JOIN song s ON s.id = m.songId
                    WHERE m.playlistId = playlist.id AND s.isDownloaded = 1 ORDER BY m.position LIMIT 1)
               ) AS thumbnailUrl,
               (SELECT COUNT(DISTINCT s.id) FROM playlist_song_map m JOIN song s ON s.id = m.songId
                WHERE m.playlistId = playlist.id AND s.isDownloaded = 1) AS downloaded,
               (SELECT COUNT(*) FROM playlist_song_map m WHERE m.playlistId = playlist.id) AS total
        FROM playlist
        WHERE playlist.bookmarkedAt IS NOT NULL
          AND EXISTS (SELECT 1 FROM playlist_song_map m JOIN song s ON s.id = m.songId
                      WHERE m.playlistId = playlist.id AND s.isDownloaded = 1)
        ORDER BY playlist.name COLLATE NOCASE
        """,
    )
    fun downloadedPlaylists(): Flow<List<OfflineCollection>>

    @Transaction
    @Query("SELECT * FROM song WHERE isDownloaded = 1 ORDER BY dateDownload")
    fun downloadedSongsByCreateDateAsc(): Flow<List<Song>>

    /** Row 2263: the covers peeking out of the TV Inicio's cards and of «Pedir música»'s ideas. */
    @Query("SELECT thumbnailUrl FROM song WHERE liked = 1 AND thumbnailUrl <> '' GROUP BY thumbnailUrl ORDER BY MAX(likedDate) DESC LIMIT :limit")
    fun latestLikedCovers(limit: Int): Flow<List<String>>

    @Query("SELECT thumbnailUrl FROM song WHERE isDownloaded = 1 AND thumbnailUrl <> '' GROUP BY thumbnailUrl ORDER BY MAX(dateDownload) DESC LIMIT :limit")
    fun latestDownloadedCovers(limit: Int): Flow<List<String>>

    @Query("SELECT thumbnailUrl FROM song WHERE isLocal = 1 AND thumbnailUrl <> '' GROUP BY thumbnailUrl ORDER BY MAX(rowid) DESC LIMIT :limit")
    fun latestLocalCovers(limit: Int): Flow<List<String>>

    @Query(
        "SELECT thumbnailUrl FROM song WHERE totalPlayTime > 0 AND thumbnailUrl <> '' " +
            "GROUP BY thumbnailUrl ORDER BY MAX(totalPlayTime) DESC LIMIT :limit",
    )
    suspend fun mostPlayedCovers(limit: Int): List<String>

    /** Row 627: the albums with at least one downloaded song — what offline mode shows in the library. */
    @Query("SELECT DISTINCT m.albumId FROM song_album_map m JOIN song s ON s.id = m.songId WHERE s.isDownloaded = 1")
    fun albumIdsWithDownloads(): Flow<List<String>>

    /** Row 627: the playlists with at least one downloaded song — what offline mode shows in the library. */
    @Query("SELECT DISTINCT m.playlistId FROM playlist_song_map m JOIN song s ON s.id = m.songId WHERE s.isDownloaded = 1")
    fun playlistIdsWithDownloads(): Flow<List<String>>

    @Transaction
    @Query("SELECT * FROM song WHERE isDownloaded = 1 ORDER BY title")
    fun downloadedSongsByNameAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isDownloaded = 1 ORDER BY totalPlayTime")
    fun downloadedSongsByPlayTimeAsc(): Flow<List<Song>>

    @Query("UPDATE song SET isDownloaded = :downloaded, dateDownload = :date WHERE id = :songId")
    fun updateDownloadedInfo(songId: String, downloaded: Boolean, date: LocalDateTime?)

    /**
     * Marks a song downloaded WITHOUT touching an existing [dateDownload]. [updateDownloadedInfo] stamps "now", which is
     * right for a first download but wrong when a COMPLETED download is merely re-confirmed (a re-add that finds every
     * byte on disk, or the startup reconcile): the "Descargadas" list is ordered by that date and every song would jump
     * to the top.
     */
    @Query("UPDATE song SET isDownloaded = 1, dateDownload = COALESCE(dateDownload, :date) WHERE id = :songId")
    fun markDownloadedKeepingDate(songId: String, date: LocalDateTime)

    /** Flips ONLY the flag, keeping [dateDownload]: a song whose bytes come back is re-listed where it was. */
    @Query("UPDATE song SET isDownloaded = :downloaded WHERE id = :songId")
    fun setDownloadedFlag(songId: String, downloaded: Boolean)

    /** Ids of the songs the library lists as downloaded — one cheap read for the startup reconcile. */
    @Query("SELECT id FROM song WHERE isDownloaded = 1")
    fun downloadedSongIdsOnce(): List<String>

    /** Row 855: the rows [downloadedSongs] lists, for the Inicio «Descargado» tile (not Media3's download index). */
    @Query("SELECT COUNT(1) AS total, COALESCE(SUM(isVideo), 0) AS videos FROM song WHERE isDownloaded = 1")
    fun downloadedSongCounts(): Flow<DownloadedSongCounts>

    @Transaction
    @Query("SELECT * FROM song WHERE isUploaded = 1 ORDER BY dateDownload")
    fun uploadedSongsByCreateDateAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isUploaded = 1 ORDER BY title")
    fun uploadedSongsByNameAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isUploaded = 1 ORDER BY totalPlayTime")
    fun uploadedSongsByPlayTimeAsc(): Flow<List<Song>>

    @Transaction
    @Query("SELECT * FROM song WHERE isUploaded = 1 ORDER BY rowId")
    fun uploadedSongsByRowIdAsc(): Flow<List<Song>>

    fun uploadedSongs(
        sortType: SongSortType,
        descending: Boolean,
    ) = when (sortType) {
        SongSortType.CREATE_DATE -> uploadedSongsByCreateDateAsc()
        SongSortType.NAME ->
            uploadedSongsByNameAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs.sortedWith(compareBy(collator) { it.song.title })
            }

        SongSortType.ARTIST ->
            uploadedSongsByRowIdAsc().map { songs ->
                val collator = Collator.getInstance(Locale.getDefault())
                collator.strength = Collator.PRIMARY
                songs
                    .sortedWith(
                        compareBy<Song, String>(collator) { song ->
                            song.artists.joinToString("") { it.name }
                        }.thenBy(collator) { it.album?.title.orEmpty() },
                    )
            }

        SongSortType.PLAY_TIME -> uploadedSongsByPlayTimeAsc()
    }.map { it.reversed(descending) }

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        "SELECT * FROM (SELECT * FROM (SELECT *, 0 AS searchRank, song.rowid AS searchRowId FROM song WHERE (inLibrary IS NOT NULL OR liked = 1 OR isLocal = 1) AND title LIKE '%' || :query || '%' ORDER BY song.rowid LIMIT :previewSize) UNION ALL SELECT * FROM (SELECT *, 1 AS searchRank, song.rowid AS searchRowId FROM song WHERE (inLibrary IS NOT NULL OR liked = 1 OR isLocal = 1) AND NOT (title LIKE '%' || :query || '%') AND EXISTS(SELECT 1 FROM song_artist_map JOIN artist ON artist.id = song_artist_map.artistId WHERE song_artist_map.songId = song.id AND artist.name LIKE '%' || :query || '%') ORDER BY song.rowid LIMIT :previewSize)) ORDER BY searchRank, searchRowId LIMIT :previewSize",
    )
    fun searchSongs(
        query: String,
        previewSize: Int = Int.MAX_VALUE,
    ): Flow<List<Song>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        "SELECT *, (SELECT COUNT(1) FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE artistId = artist.id AND (song.inLibrary IS NOT NULL OR song.liked = 1 OR song.isLocal = 1)) AS songCount FROM artist WHERE name LIKE '%' || :query || '%' AND (songCount > 0 OR followedByUserAt IS NOT NULL) LIMIT :previewSize",
    )
    fun searchArtists(
        query: String,
        previewSize: Int = Int.MAX_VALUE,
    ): Flow<List<Artist>>

    @Transaction
    @SuppressWarnings(RoomWarnings.QUERY_MISMATCH)
    @Query(
        "SELECT * FROM album WHERE title LIKE '%' || :query || '%' AND (album.bookmarkedAt IS NOT NULL OR EXISTS(SELECT * FROM song WHERE song.albumId = album.id AND (song.inLibrary IS NOT NULL OR song.isLocal = 1))) LIMIT :previewSize",
    )
    fun searchAlbums(
        query: String,
        previewSize: Int = Int.MAX_VALUE,
    ): Flow<List<Album>>

    @Transaction
    @Query(
        "SELECT *, (SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = playlist.id) AS songCount FROM playlist WHERE name LIKE '%' || :query || '%' AND id != 'AURA_RADAR' LIMIT :previewSize",
    )
    fun searchPlaylists(
        query: String,
        previewSize: Int = Int.MAX_VALUE,
    ): Flow<List<Playlist>>

    @Transaction
    @Query("SELECT * FROM event ORDER BY timestamp DESC, rowId DESC")
    fun events(): Flow<List<EventWithSong>>

    // Bounded recent history for the taste engine: loading the ENTIRE history (with its song+artist
    // relations) on big restored databases starved the playback path. The recent events dominate taste.
    @Transaction
    @Query("SELECT * FROM event ORDER BY rowId DESC LIMIT :limit")
    fun recentEventsWithSong(limit: Int): Flow<List<EventWithSong>>

    /**
     * «Descubrimiento semanal»: every song the user already has — liked, in the library, or in a saved playlist (the daily AI list
     * included, the weekly list itself not). Id-only on purpose, read once per weekly run.
     */
    @Query(
        """
        SELECT id FROM song WHERE liked = 1 OR inLibrary IS NOT NULL
        UNION
        SELECT m.songId FROM playlist_song_map m JOIN playlist p ON p.id = m.playlistId
        WHERE p.bookmarkedAt IS NOT NULL AND p.id != 'AURA_WEEKLY'
        """,
    )
    suspend fun weeklyKnownSongIds(): List<String>

    /** Row 2140: the artists the user follows or has saved music of: liked, library, downloaded, in a list or an album of theirs (never Aura's own lists) ([iad1tya.echo.music.reco.AiMusic]). */
    @Query(
        """
        SELECT id, name FROM artist WHERE followedByUserAt IS NOT NULL
        UNION
        SELECT a.id, a.name FROM artist a JOIN song_artist_map m ON m.artistId = a.id JOIN song s ON s.id = m.songId
        WHERE s.liked = 1 OR s.inLibrary IS NOT NULL OR s.isDownloaded = 1 OR s.dateDownload IS NOT NULL
        UNION
        SELECT a.id, a.name FROM artist a JOIN song_artist_map m ON m.artistId = a.id
        JOIN playlist_song_map pm ON pm.songId = m.songId JOIN playlist p ON p.id = pm.playlistId
        WHERE (p.isEditable = 1 OR p.bookmarkedAt IS NOT NULL) AND p.id NOT IN ('AURA_AI_RECS', 'AURA_WEEKLY', 'AURA_RADAR') AND p.id NOT LIKE 'LPAur%'
        UNION
        SELECT a.id, a.name FROM artist a JOIN album_artist_map am ON am.artistId = a.id JOIN album al ON al.id = am.albumId
        WHERE al.bookmarkedAt IS NOT NULL OR al.likedDate IS NOT NULL OR al.inLibrary IS NOT NULL
        """,
    )
    suspend fun ownArtists(): List<OwnArtist>

    /** Distinct song ids ever played, newest first. Id-only on purpose: no relations are materialised. */
    @Query("SELECT songId FROM event GROUP BY songId ORDER BY MAX(id) DESC LIMIT :limit")
    suspend fun recentPlayedSongIds(limit: Int): List<String>

    /**
     * Title + first artist of every distinct song ever played (newest first). «Descubrir» compares by THIS, not by id
     * alone: the same song reaches the app under several ids (album track, official video, lyric video), and a
     * song heard as one of them is not «nueva» when YouTube offers it as another.
     */
    @Query(
        """
        SELECT song.title AS title,
               (SELECT artist.name FROM song_artist_map JOIN artist ON artist.id = song_artist_map.artistId
                WHERE song_artist_map.songId = song.id ORDER BY song_artist_map.position LIMIT 1) AS artist
        FROM song
        WHERE song.id IN (SELECT songId FROM event GROUP BY songId ORDER BY MAX(id) DESC LIMIT :limit)
        """,
    )
    suspend fun recentPlayedTitleArtists(limit: Int): List<PlayedTitleArtist>

    /** Distinct song ids played after [since] (an `event.timestamp` value, epoch ms). Id-only; uses the timestamp index. */
    @Query("SELECT songId FROM event WHERE timestamp > :since GROUP BY songId")
    suspend fun playedSongIdsSince(since: Long): List<String>

    /** Title + first artist of every distinct song played after [since], as [recentPlayedTitleArtists] gives them. */
    @Query(
        """
        SELECT song.title AS title,
               (SELECT artist.name FROM song_artist_map JOIN artist ON artist.id = song_artist_map.artistId
                WHERE song_artist_map.songId = song.id ORDER BY song_artist_map.position LIMIT 1) AS artist
        FROM song
        WHERE song.id IN (SELECT songId FROM event WHERE timestamp > :since GROUP BY songId)
        """,
    )
    suspend fun playedTitleArtistsSince(since: Long): List<PlayedTitleArtist>

    @Transaction
    @Query("SELECT * FROM event ORDER BY rowId ASC LIMIT 1")
    fun firstEvent(): Flow<EventWithSong?>

    // Most-recent single event (mirror of firstEvent). Home only needs the latest played song; loading the
    // whole event table (events()) just to read element 0 materialised every row + its relations.
    @Transaction
    @Query("SELECT * FROM event ORDER BY rowId DESC LIMIT 1")
    fun lastEvent(): Flow<EventWithSong?>

    // Bulk "unsync" statements for clearAllSyncedContent — each runs as ONE SQL UPDATE instead of materialising
    // the whole library (song+artist relations) into memory and updating row-by-row (OOM/ANR on big libraries).
    @Query("UPDATE song SET liked = 0, likedDate = NULL WHERE liked")
    suspend fun clearAllLikedSongs()

    @Query("UPDATE song SET inLibrary = NULL WHERE inLibrary IS NOT NULL")
    suspend fun clearAllLibrarySongs()

    @Query("UPDATE album SET bookmarkedAt = NULL WHERE bookmarkedAt IS NOT NULL")
    suspend fun clearAllLikedAlbums()

    // Clears the upload markers TOO, and deliberately without a WHERE on bookmarkedAt. This is a LOCAL
    // reset (logout, "borrar contenido sincronizado", account switch) — it must never turn into a mass
    // unsubscribe on the user's real YouTube account. Wiping local state is not a statement about that
    // account, so every marker goes at once and the reconciler is left with nothing to act on in
    // either direction. Mirror of ArtistSyncPolicy.afterLocalReset.
    @Query("UPDATE artist SET bookmarkedAt = NULL, followedByUserAt = NULL, ytmSyncedAt = NULL, unfollowedByUserAt = NULL WHERE bookmarkedAt IS NOT NULL OR followedByUserAt IS NOT NULL OR ytmSyncedAt IS NOT NULL OR unfollowedByUserAt IS NOT NULL")
    suspend fun clearAllBookmarkedArtists()

    /**
     * Cut every artist row loose from the YouTube ACCOUNT that is being detached — logout (BOTH
     * buttons), account switch, unparseable cookie, or a library restored from someone else's backup.
     * Mirror of `ArtistSyncPolicy.afterAccountDetached`; change one, change both.
     *
     * Deliberately does NOT touch `bookmarkedAt` (that is the library, and "cerrar sesión (mantener
     * datos)" promises to keep it) and does NOT touch `followedByUserAt` — clearing that would silently
     * destroy a follow that had not been pushed up yet, since the subscription read-back can only
     * re-stamp ids the account actually returns.
     *
     * `followedByUserAt` is NOT account-neutral, whatever an earlier version of this comment said:
     * [markArtistsSubscribedOnYtm] writes it wholesale from the attached account's remote list, so
     * most of the markers left standing here are a copy of the DETACHED account's follows. They are a
     * pending-SUBSCRIBE shape aimed at whoever signs in next. What keeps that harmless is that
     * `App.forgetAccount` revokes the library-upload switch in the same breath
     * (`LibraryUploadOptIn.onAccountDetached`), so no bulk push can run until the new account's owner
     * consents. See `ArtistSyncPolicy.afterAccountDetached`.
     *
     * The two columns it does clear are the account-scoped ones, and clearing them is what closes the
     * blocker: a row left in the pending-UNSUBSCRIBE shape (`unfollowedByUserAt` + `ytmSyncedAt`) after
     * a keep-data logout was later flushed against a DIFFERENT account, unsubscribing channels that
     * account's owner had never unfollowed.
     */
    @Query(
        """
        UPDATE artist SET ytmSyncedAt = NULL, unfollowedByUserAt = NULL
        WHERE ytmSyncedAt IS NOT NULL OR unfollowedByUserAt IS NOT NULL
        """
    )
    suspend fun clearArtistAccountSyncMarkers()

    /**
     * Cheap "did this database arrive with data already in it?" probe, used ONCE at startup by
     * `App.classifyInstallOrigin`. A genuine first-ever launch has an empty song table; a database
     * restored by a device-to-device transfer or a cloud backup does not. `EXISTS ... LIMIT 1` stops at
     * the first row, so this costs nothing even on a huge library.
     */
    @Query("SELECT EXISTS(SELECT 1 FROM song LIMIT 1)")
    suspend fun hasAnySong(): Boolean

    /**
     * Row 1176 (review): the size of the user's OWN library — liked, saved or local songs, saved playlists and their tracks,
     * followed artists, saved albums. Not the raw `song` table: every played song stays there after likes and lists are gone.
     */
    @Query(
        "SELECT (SELECT COUNT(*) FROM song WHERE liked = 1 OR inLibrary IS NOT NULL OR isLocal = 1) + " +
            "(SELECT COUNT(*) FROM playlist WHERE bookmarkedAt IS NOT NULL) + " +
            "(SELECT COUNT(*) FROM playlist_song_map WHERE playlistId IN (SELECT id FROM playlist WHERE bookmarkedAt IS NOT NULL)) + " +
            "(SELECT COUNT(*) FROM artist WHERE bookmarkedAt IS NOT NULL) + " +
            "(SELECT COUNT(*) FROM album WHERE bookmarkedAt IS NOT NULL OR inLibrary IS NOT NULL OR likedDate IS NOT NULL)",
    )
    suspend fun librarySize(): Int

    @Query("UPDATE song SET isUploaded = 0 WHERE isUploaded = 1")
    suspend fun clearAllUploadedSongs()

    @Query("UPDATE album SET isUploaded = 0 WHERE isUploaded = 1")
    suspend fun clearAllUploadedAlbums()

    @Query("SELECT COUNT(*) FROM event")
    fun eventCount(): Flow<Int>

    @Transaction
    @Query("DELETE FROM event")
    fun clearListenHistory()

    @Insert
    fun insert(outcome: PlayOutcomeEntity)

    /** The newest [limit] listens of songs the smart queue picked, newest first. */
    @Query("SELECT * FROM play_outcome WHERE queuePicked = 1 ORDER BY atMs DESC LIMIT :limit")
    suspend fun recentQueuePickedOutcomes(limit: Int): List<PlayOutcomeEntity>

    @Query("DELETE FROM play_outcome")
    fun clearPlayOutcomes()

    /** Keeps only the newest [keep] rows of each kind (queue-picked or not): nothing reads further back. */
    @Query(
        "DELETE FROM play_outcome WHERE id NOT IN (SELECT id FROM play_outcome WHERE queuePicked = 1 ORDER BY atMs DESC, id DESC LIMIT :keep) " +
            "AND id NOT IN (SELECT id FROM play_outcome WHERE queuePicked = 0 ORDER BY atMs DESC, id DESC LIMIT :keep)",
    )
    suspend fun prunePlayOutcomes(keep: Int)

    @Transaction
    @Query("SELECT * FROM search_history WHERE `query` LIKE :query || '%' ORDER BY id DESC")
    fun searchHistory(query: String = ""): Flow<List<SearchHistory>>

    @Transaction
    @Query("DELETE FROM search_history")
    fun clearSearchHistory()

    @Query("UPDATE search_history SET thumbnailUrl = :thumbnailUrl WHERE `query` = :query")
    fun setSearchHistoryThumbnail(query: String, thumbnailUrl: String)

    
    @Transaction
    @Query("SELECT * FROM recognition_history ORDER BY recognizedAt DESC")
    fun recognitionHistory(): Flow<List<RecognitionHistory>>

    @Transaction
    @Query("SELECT * FROM recognition_history WHERE id = :id")
    fun recognitionHistoryById(id: Long): Flow<RecognitionHistory?>

    @Transaction
    @Query("DELETE FROM recognition_history")
    fun clearRecognitionHistory()

    @Transaction
    @Query("DELETE FROM recognition_history WHERE id = :id")
    fun deleteRecognitionHistoryById(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(recognitionHistory: RecognitionHistory): Long

    @Delete
    fun delete(recognitionHistory: RecognitionHistory)

    @Query("UPDATE song SET totalPlayTime = totalPlayTime + :playTime WHERE id = :songId")
    fun incrementTotalPlayTime(songId: String, playTime: Long)

    /** Lifetime-heard ids in [ids] (visual ✓ + shuffle Continue seed). Empty [ids] is a no-op at the caller. */
    @Query("SELECT id FROM song WHERE totalPlayTime > 0 AND id IN (:ids)")
    suspend fun songIdsWithPlayTime(ids: List<String>): List<String>

    @Query("SELECT id FROM song WHERE totalPlayTime > 0 AND id IN (:ids)")
    fun songIdsWithPlayTimeFlow(ids: List<String>): Flow<List<String>>

    // HALLAZGO-012 (FASE 22): incrementPlayCount(songId, year, month), its runBlocking wrapper and
    // getPlayCountByMonth were removed here — all three were dead code with zero callers (the wrapper
    // was the only writer of the playCount table). The playCount TABLE itself stays: dropping it needs
    // a Room migration, which is out of scope for a cleanup pass.

    @Transaction
    @Query("UPDATE song SET inLibrary = :inLibrary WHERE id = :songId")
    fun inLibrary(
        songId: String,
        inLibrary: LocalDateTime?,
    )

    @Transaction
    @Query("UPDATE song SET libraryAddToken = :libraryAddToken, libraryRemoveToken = :libraryRemoveToken WHERE id = :songId")
    fun addLibraryTokens(
        songId: String,
        libraryAddToken: String?,
        libraryRemoveToken: String?,
    )

    @Transaction
    @Query("SELECT COUNT(1) FROM related_song_map WHERE songId = :songId LIMIT 1")
    fun hasRelatedSongs(songId: String): Boolean

    /** Row 1431: which of the user's songs each related song came from (the seeds «Para ti» judges its local pool by). */
    @Query("SELECT * FROM related_song_map WHERE relatedSongId IN (:relatedIds)")
    suspend fun relatedSeedMaps(relatedIds: List<String>): List<RelatedSongMap>

    @Transaction
    @Query(
        "SELECT song.* FROM (SELECT * from related_song_map GROUP BY relatedSongId) map JOIN song ON song.id = map.relatedSongId where songId = :songId",
    )
    fun getRelatedSongs(songId: String): Flow<List<Song>>

    @Transaction
    @Query(
        """
        SELECT song.*
        FROM (SELECT *
              FROM related_song_map
              GROUP BY relatedSongId) map
                 JOIN
             song
             ON song.id = map.relatedSongId
        WHERE songId = :songId
        """
    )
    fun relatedSongs(songId: String): List<Song>

    @Transaction
    @Query(
        """
        UPDATE playlist_song_map SET position =
            CASE
                WHEN position < :fromPosition THEN position + 1
                WHEN position > :fromPosition THEN position - 1
                ELSE :toPosition
            END
        WHERE playlistId = :playlistId AND position BETWEEN MIN(:fromPosition, :toPosition) AND MAX(:fromPosition, :toPosition)
    """,
    )
    fun move(
        playlistId: String,
        fromPosition: Int,
        toPosition: Int,
    )

    @Transaction
    @Query("DELETE FROM playlist_song_map WHERE playlistId = :playlistId")
    fun clearPlaylist(playlistId: String)

    @Transaction
    @Query("SELECT * FROM artist WHERE name = :name")
    fun artistByName(name: String): ArtistEntity?

    /** «No recomendar» without the card's artist id (owner 2026-12-08): only a FOLLOWED artist of that name, never a namesake. */
    @Query("SELECT * FROM artist WHERE name = :name COLLATE NOCASE AND followedByUserAt IS NOT NULL LIMIT 1")
    fun followedArtistByName(name: String): ArtistEntity?

    /** Row 1666: the player's «Suscrito» for an artist the song carries without its channel id; live, channels only. */
    @Query("SELECT id FROM artist WHERE name = :name COLLATE NOCASE AND followedByUserAt IS NOT NULL AND (id LIKE 'UC%' OR id LIKE 'MPLAUC%') ORDER BY followedByUserAt DESC LIMIT 1")
    fun followedChannelIdByName(name: String): Flow<String?>

    /** Row 1003: a photo the library already has for an artist of this name, whatever its id ([iad1tya.echo.music.utils.ArtistPhotoByName]). */
    @Query("SELECT thumbnailUrl FROM artist WHERE name = :name COLLATE NOCASE AND thumbnailUrl IS NOT NULL AND thumbnailUrl != '' LIMIT 1")
    fun artistPhotoByName(name: String): String?

    @Query("SELECT * FROM artist WHERE id = :id LIMIT 1")
    fun getArtistById(id: String): ArtistEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(song: SongEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(artist: ArtistEntity)

    // TOMBSTONE — do not resurrect. `followArtistsWithContent(now)` used to live here:
    //     UPDATE artist SET bookmarkedAt = :now WHERE bookmarkedAt IS NULL AND unfollowedByUserAt IS NULL
    //     AND id IN (SELECT artistId FROM song_artist_map UNION SELECT artistId FROM album_artist_map)
    // It bulk-bookmarked EVERY artist with any content in the library, and playing or liking a song
    // inserts into song_artist_map — so merely LISTENING made every whole UI surface (follow buttons,
    // badges, "tus artistas", release radar, home shelves) show the artist as "Suscrito". Owner report
    // 0.6.231: "a todo lo que escucho y le doy play automáticamente se suscribe... eso me puede meter
    // en problemas". A subscription is a DELIBERATE act: only `followedByUserAt` may express it (tap,
    // onboarding picker, Spotify/Tidal/Deezer import, or the account's own subscription read-back via
    // [markArtistsSubscribedOnYtm]). If "tus artistas" ever needs filling again, fill it from those
    // sources — never from the mere existence of songs.

    // ---- Library UPLOAD sync (Aura -> YouTube Music) -------------------------------------------
    // These queries are the ONLY source the uploader reads, and every one of them is a mirror of
    // `iad1tya.echo.music.utils.ArtistSyncPolicy` — change one, change both.
    //
    // Two rules, both learnt the hard way:
    //  1. NEVER key off `bookmarkedAt`. The removed followArtistsWithContent() statement set it on
    //     every artist that merely has a song in the library; uploading that set is what caused "me
    //     aparecen muchas suscripciones de cantantes que no sigo".
    //  2. NEVER infer the destructive direction from an ABSENCE. An unsubscribe requires the positive
    //     `unfollowedByUserAt` marker. A missing follow marker is what a logout, a "borrar contenido
    //     sincronizado", a restore from an old backup, an account switch and a half-written down-sync
    //     all produce — and a local clear must never be readable as "unsubscribe me from all of these".

    /** Deliberate follows that YouTube does not have a subscription for yet -> pending SUBSCRIBE. */
    @Query(
        """
        SELECT * FROM artist
        WHERE followedByUserAt IS NOT NULL AND ytmSyncedAt IS NULL AND unfollowedByUserAt IS NULL
          AND isLocal = 0
        ORDER BY followedByUserAt LIMIT :limit
        """
    )
    suspend fun artistsPendingSubscribe(limit: Int): List<ArtistEntity>

    /**
     * Rows the user deliberately UNFOLLOWED while we still hold a subscription for them -> pending
     * UNSUBSCRIBE. This is the ONLY query that can lead to removing something from the account.
     *
     * It matches on `unfollowedByUserAt` — written exclusively by [ArtistEntity.localToggleLike] when
     * the user unfollows an artist they had deliberately followed. Nothing that merely LOSES local
     * state can set it, which is what makes a local wipe inert instead of catastrophic. The two
     * absence conditions are kept as belt and braces: a re-follow supersedes the queued unsubscribe,
     * and a row we hold no subscription for has nothing to remove.
     */
    @Query(
        """
        SELECT * FROM artist
        WHERE unfollowedByUserAt IS NOT NULL AND followedByUserAt IS NULL AND ytmSyncedAt IS NOT NULL
          AND isLocal = 0
          AND (unfollowConfirmedAt IS NULL OR unfollowConfirmedAt < unfollowedByUserAt)
        LIMIT :limit
        """
    )
    suspend fun artistsPendingUnsubscribe(limit: Int): List<ArtistEntity>

    @Query("SELECT COUNT(*) FROM artist WHERE followedByUserAt IS NOT NULL AND isLocal = 0")
    suspend fun countDeliberateFollows(): Int

    @Query("SELECT COUNT(*) FROM artist WHERE followedByUserAt IS NOT NULL AND ytmSyncedAt IS NOT NULL AND isLocal = 0")
    suspend fun countFollowsSyncedToYtm(): Int

    /**
     * Follows the account has been seen to hold (`ytmSyncedAt`) — the only rows a COMPLETE subscription
     * read may judge as "gone from the account". See [ArtistSyncPolicy.followsGoneFromAccount]; the
     * policy applies the remaining refusals, this query just narrows the scan.
     */
    @Query(
        """
        SELECT * FROM artist
        WHERE followedByUserAt IS NOT NULL AND ytmSyncedAt IS NOT NULL AND unfollowedByUserAt IS NULL
          AND isLocal = 0
        """
    )
    suspend fun artistsFollowedAndSeenOnAccount(): List<ArtistEntity>

    /**
     * Drops the local follow of artists the account no longer lists, so the Library «Artistas» list
     * (which is `followedByUserAt IS NOT NULL`) mirrors the account. LOCAL state only: it never queues
     * anything for the account — `unfollowedByUserAt` stays NULL, `ytmSyncedAt` goes with the follow, so
     * the row ends in the inert "incidental" shape. The WHERE re-checks the follow and the absence of a
     * queued unfollow at write time, so a tap that landed after the scan wins.
     */
    @Query(
        """
        UPDATE artist SET bookmarkedAt = NULL, followedByUserAt = NULL, ytmSyncedAt = NULL
        WHERE id IN (:ids) AND followedByUserAt IS NOT NULL AND unfollowedByUserAt IS NULL
        """
    )
    suspend fun clearFollowsGoneFromAccount(ids: List<String>)

    /** Must stay identical to the predicate of [artistsPendingUnsubscribe] or the report lies. */
    @Query(
        """
        SELECT COUNT(*) FROM artist
        WHERE unfollowedByUserAt IS NOT NULL AND followedByUserAt IS NULL AND ytmSyncedAt IS NOT NULL
          AND isLocal = 0
          AND (unfollowConfirmedAt IS NULL OR unfollowConfirmedAt < unfollowedByUserAt)
        """
    )
    suspend fun countPendingUnsubscribes(): Int

    /** Stamp artists as "the account has this subscription" after a confirmed subscribe. */
    @Query("UPDATE artist SET ytmSyncedAt = :now WHERE id IN (:ids)")
    suspend fun markArtistsSyncedToYtm(ids: List<String>, now: java.time.LocalDateTime)

    /**
     * Clear the subscription state after a confirmed unsubscribe.
     */
    @Query("UPDATE artist SET ytmSyncedAt = NULL WHERE id IN (:ids)")
    suspend fun clearArtistsSyncedToYtm(ids: List<String>)

    /**
     * Clear upstream subscription state once the LIVE call in [ArtistEntity.toggleLike] has carried out
     * the unsubscribe on YouTube. Keeps `unfollowedByUserAt` intact: it is the RETRY for an unsubscribe
     * that may not have landed, and registry #150(d) is the standing warning against clearing it here.
     * Row 798: and stamps it as CONFIRMED (`unfollowConfirmedAt`), so the read-back never re-arms it into an
     * unsubscribe of a subscription the user makes again on YouTube ([ArtistSyncPolicy.afterConfirmedUnsubscribe]).
     * The upload pass confirms through this same function, keyed on the marker its call delivered.
     */
    @Query(
        """
        UPDATE artist SET ytmSyncedAt = NULL, unfollowConfirmedAt = unfollowedByUserAt
        WHERE id = :artistId
          AND followedByUserAt IS NULL
          AND unfollowedByUserAt IS NOT NULL
          AND unfollowedByUserAt <= :unfollowedAt
        """
    )
    suspend fun confirmArtistUnsubscribed(artistId: String, unfollowedAt: java.time.LocalDateTime)

    /**
     * Backfill for the v39->v40 columns and for every artist down-sync: record that the account really
     * IS subscribed to these artists. Only ids read back from FEmusic_library_corpus_artists get here,
     * so each one is a subscription that demonstrably exists on the user's account.
     *
     * Mirror of [iad1tya.echo.music.utils.ArtistSyncPolicy.afterRemoteSubscriptionSeen]. Two properties
     * matter more than anything else in this file:
     *
     *  - It does NOT read `bookmarkedAt`. The previous version did, and stamped `ytmSyncedAt` while
     *    leaving `followedByUserAt` NULL for every row whose bookmark had been cleared or never set —
     *    manufacturing the old pending-UNSUBSCRIBE signature out of thin air. Since the uploader reads
     *    the account list and flushes unsubscribes IN THE SAME PASS, that turned a logout, a restore or
     *    a plain incidental artist row into a real, irreversible mass unsubscribe.
     *  - It can never PRODUCE the pending-unsubscribe shape. `followedByUserAt` is stamped alongside
     *    `ytmSyncedAt` — except on rows that already carry a genuine `unfollowedByUserAt`, where the
     *    queued unfollow is preserved so an unsubscribe that never reached YouTube (offline, expired
     *    cookie) is retried instead of being silently lost.
     *  - Row 716: nor does it follow a spelling of the channel (`UC…` / `MPLAUC…`) while ANOTHER spelling
     *    carries the user's unfollow still owed to the account (marker set, not re-followed, `ytmSyncedAt` set —
     *    the predicate of [artistsPendingUnsubscribe]; a CONFIRMED unsubscribe clears `ytmSyncedAt` but keeps
     *    the marker, and must not block the alias forever): the account still listing the channel is that
     *    unfollow not having landed yet, and following the other spelling would resurrect «Suscrito» over it.
     *    `ArtistSyncPolicy.afterRemoteSubscriptionSeen(…, aliasPendingUnfollow)` is the mirror.
     *  - Row 798: a CONFIRMED unfollow (`unfollowConfirmedAt >= unfollowedByUserAt`) is never re-armed: `ytmSyncedAt`
     *    is not stamped on it, so the upload pass can never unsubscribe a channel the user re-subscribed to on
     *    YouTube. Newer than [holdSince] (`ArtistSyncPolicy.confirmedUnfollowHoldSince`, 30 days) the row stays as
     *    it is; older, the listing is his own re-subscription and is read back as a follow.
     */
    @Query(
        """
        UPDATE artist SET
            followedByUserAt = CASE
                WHEN unfollowConfirmedAt IS NOT NULL AND unfollowedByUserAt IS NOT NULL
                  AND unfollowConfirmedAt >= unfollowedByUserAt AND unfollowedByUserAt >= :holdSince
                  THEN followedByUserAt
                WHEN unfollowConfirmedAt IS NOT NULL AND unfollowedByUserAt IS NOT NULL
                  AND unfollowConfirmedAt >= unfollowedByUserAt
                  THEN COALESCE(followedByUserAt, :now)
                WHEN unfollowedByUserAt IS NOT NULL THEN followedByUserAt
                WHEN followedByUserAt IS NULL AND EXISTS (
                    SELECT 1 FROM artist AS spelling
                    WHERE spelling.unfollowedByUserAt IS NOT NULL AND spelling.followedByUserAt IS NULL
                      AND spelling.ytmSyncedAt IS NOT NULL
                      AND (
                        (substr(artist.id, 1, 2) = 'UC' AND spelling.id = 'MPLA' || artist.id)
                        OR (substr(artist.id, 1, 6) = 'MPLAUC' AND spelling.id = substr(artist.id, 5))
                      )
                ) THEN NULL
                ELSE COALESCE(followedByUserAt, :now)
            END,
            ytmSyncedAt = CASE
                WHEN unfollowConfirmedAt IS NOT NULL AND unfollowedByUserAt IS NOT NULL
                  AND unfollowConfirmedAt >= unfollowedByUserAt AND unfollowedByUserAt >= :holdSince
                  THEN ytmSyncedAt
                ELSE :now
            END,
            unfollowedByUserAt = CASE
                WHEN unfollowConfirmedAt IS NOT NULL AND unfollowedByUserAt IS NOT NULL
                  AND unfollowConfirmedAt >= unfollowedByUserAt AND unfollowedByUserAt < :holdSince
                  THEN NULL
                ELSE unfollowedByUserAt
            END,
            unfollowConfirmedAt = CASE
                WHEN unfollowConfirmedAt IS NOT NULL AND unfollowedByUserAt IS NOT NULL
                  AND unfollowConfirmedAt >= unfollowedByUserAt AND unfollowedByUserAt < :holdSince
                  THEN NULL
                ELSE unfollowConfirmedAt
            END
        WHERE id IN (:ids)
        """
    )
    suspend fun markArtistsSubscribedOnYtm(ids: List<String>, now: java.time.LocalDateTime, holdSince: java.time.LocalDateTime)

    /**
     * Row 716: the artist down-sync's metadata refresh, written column by column against the CURRENT row. It used
     * to write back a whole copy read before the page's channel lookups, so an unfollow tapped in that window was
     * overwritten (the follow came back, the marker that retries the unsubscribe was lost). The follow columns are
     * never written here, and the bookmark rule reads the stored marker at write time.
     */
    @Query(
        """
        UPDATE artist SET
            name = :name,
            thumbnailUrl = :thumbnailUrl,
            channelId = COALESCE(:channelId, channelId),
            bookmarkedAt = CASE WHEN unfollowedByUserAt IS NOT NULL THEN NULL ELSE COALESCE(bookmarkedAt, :now) END,
            lastUpdateTime = :now
        WHERE id = :id
        """
    )
    fun refreshSyncedArtistMetadata(
        id: String,
        name: String,
        thumbnailUrl: String?,
        channelId: String?,
        now: java.time.LocalDateTime,
    )

    /**
     * Row 716: remember a channel id resolved for an artist row without writing the rest of the row (the upload
     * pass used to write a copy read before its network call over any tap made meanwhile).
     */
    @Query(
        "UPDATE artist SET channelId = :channelId WHERE id = :id AND (channelId IS NULL OR channelId = '')" +
            // Row 2102: a row created from a song carries its own page id here, which is not a known channel.
            " OR id = :id AND (channelId = id OR 'MPLA' || channelId = id)"
    )
    suspend fun setArtistChannelIdIfMissing(id: String, channelId: String)

    /**
     * Row 716: retire the unfollow marker of a spelling whose channel the user followed again under another spelling
     * at [supersededBy] — only when that follow is NEWER than this unfollow, and while this row is still not
     * followed itself.
     */
    @Query(
        """
        UPDATE artist SET unfollowedByUserAt = NULL
        WHERE id = :id AND followedByUserAt IS NULL AND unfollowedByUserAt < :supersededBy
        """
    )
    suspend fun retireSupersededUnfollow(id: String, supersededBy: java.time.LocalDateTime)

    /**
     * Playlists that live only in Aura and should be created on the account ("las que ya tenga creadas
     * las asocie a mi cuenta"). A playlist that already has a browseId is already linked and is
     * EXCLUDED here — that is what makes re-running the upload unable to duplicate anything.
     * Excludes local-file playlists and the regenerated auto-recommendations playlist (a fixed-id row
     * this app rewrites in the background; uploading it would churn the account). Row 833: also the
     * Spotify «Liked Songs» mirror — those are likes, not a playlist the user asked to have on the account —
     * and an EMPTY Spotify mirror, which uploadPlaylists never creates on the account: counted as pending it
     * would keep the pass re-chaining itself forever (YtmSyncWorker) and the screen short of «todo listo».
     */
    @Query(
        """
        SELECT * FROM playlist
        WHERE browseId IS NULL AND bookmarkedAt IS NOT NULL AND isLocal = 0 AND id != 'AURA_WEEKLY'
          AND isEditable = 1 AND id != 'AURA_AI_RECS' AND id != 'SPOTIFY_LIKED_SONGS'
          AND NOT (substr(id, 1, 8) = 'SPOTIFY_'
            AND NOT EXISTS (SELECT 1 FROM playlist_song_map WHERE playlist_song_map.playlistId = playlist.id))
        ORDER BY bookmarkedAt LIMIT :limit
        """
    )
    suspend fun playlistsPendingUpload(limit: Int): List<PlaylistEntity>

    @Query(
        """
        SELECT COUNT(*) FROM playlist
        WHERE browseId IS NULL AND bookmarkedAt IS NOT NULL AND isLocal = 0 AND id != 'AURA_WEEKLY'
          AND isEditable = 1 AND id != 'AURA_AI_RECS' AND id != 'SPOTIFY_LIKED_SONGS'
          AND NOT (substr(id, 1, 8) = 'SPOTIFY_'
            AND NOT EXISTS (SELECT 1 FROM playlist_song_map WHERE playlist_song_map.playlistId = playlist.id))
        """
    )
    suspend fun countPlaylistsPendingUpload(): Int

    @Query("SELECT COUNT(*) FROM playlist WHERE browseId IS NOT NULL AND bookmarkedAt IS NOT NULL AND isLocal = 0")
    suspend fun countPlaylistsLinkedToYtm(): Int

    @Query("SELECT id FROM song WHERE liked = 1 AND isLocal = 0")
    suspend fun likedSongIdsSyncable(): List<String>

    @Query("SELECT COUNT(*) FROM album WHERE bookmarkedAt IS NOT NULL AND isLocal = 0")
    suspend fun countLikedAlbumsSyncable(): Int

    @Query("SELECT * FROM album WHERE bookmarkedAt IS NOT NULL AND isLocal = 0 AND playlistId IS NOT NULL")
    suspend fun likedAlbumsSyncable(): List<AlbumEntity>

    /** Song ids of a playlist in position order — the payload for uploading a local-only playlist. */
    @Query("SELECT songId FROM playlist_song_map WHERE playlistId = :playlistId ORDER BY position")
    suspend fun playlistSongIdsInOrder(playlistId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(album: AlbumEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(playlist: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(map: SongArtistMap)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(map: SongAlbumMap)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(map: AlbumArtistMap)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(map: PlaylistSongMap)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(searchHistory: SearchHistory)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(event: Event)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(map: RelatedSongMap)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(playCountEntity: PlayCountEntity): Long

    // ---- Batch insert primitives (sync path). Writing a whole block of rows through these inside a
    // single transaction makes Room's invalidation tracker emit ONCE per block instead of once per row
    // — that (plus dropping the old per-row throttle) is what removes the Library "flicker" during a
    // sync while still filling the list in near real time. IGNORE-on-conflict matches the single-row
    // inserts these replace. ----
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertSongs(songs: List<SongEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertArtists(artists: List<ArtistEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertSongArtistMaps(maps: List<SongArtistMap>)

    /**
     * Batch equivalent of [insert] (MediaMetadata): inserts a block of brand-new songs together with
     * their artist rows and song↔artist maps in a single transaction. [songs] and [mediaList] are
     * parallel / index-aligned — [songs] carries the fully-built SongEntity (liked/likedDate/isVideo/
     * library flags already applied by the caller) and [mediaList] carries the matching MediaMetadata
     * used to derive the artists. Mirrors the row-by-row semantics of [insert] (IGNORE-on-conflict,
     * artist id resolution) but emits a single Room invalidation for the whole block.
     */
    @Transaction
    fun insertSongsWithArtists(
        songs: List<SongEntity>,
        mediaList: List<MediaMetadata>,
    ) {
        if (songs.isEmpty()) return
        insertSongs(songs)
        val artistEntities = ArrayList<ArtistEntity>()
        val songArtistMaps = ArrayList<SongArtistMap>()
        // Cache generated ids for id-less artists so two songs in the SAME block that share an artist
        // without a channel id map to one artist row (the row-by-row path relied on the previous insert
        // being committed & findable by name; here we dedup in memory instead).
        val generatedIdByName = HashMap<String, String>()
        mediaList.forEach { mediaMetadata ->
            mediaMetadata.artists.forEachIndexed { index, artist ->
                val artistId = artist.id
                    ?: generatedIdByName[artist.name]
                    ?: artistByName(artist.name)?.id
                    ?: ArtistEntity.generateArtistId().also { generatedIdByName[artist.name] = it }
                artistEntities.add(
                    ArtistEntity(
                        id = artistId,
                        name = artist.name,
                        channelId = artist.id,
                    )
                )
                songArtistMaps.add(
                    SongArtistMap(
                        songId = mediaMetadata.id,
                        artistId = artistId,
                        position = index,
                    )
                )
            }
        }
        insertArtists(artistEntities)
        insertSongArtistMaps(songArtistMaps)
    }

    @Transaction
    fun insert(
        mediaMetadata: MediaMetadata,
        block: (SongEntity) -> SongEntity = { it },
    ) {
        if (insert(mediaMetadata.toSongEntity().let(block)) == -1L) return

        mediaMetadata.artists.forEachIndexed { index, artist ->
            val artistId = artist.id ?: artistByName(artist.name)?.id ?: ArtistEntity.generateArtistId()

            insert(
                ArtistEntity(
                    id = artistId,
                    name = artist.name,
                    channelId = artist.id,
                )
            )

            insert(
                SongArtistMap(
                    songId = mediaMetadata.id,
                    artistId = artistId,
                    position = index,
                )
            )
        }
    }

    @Transaction
    fun insert(albumPage: AlbumPage) {
        if (insert(
                AlbumEntity(
                    id = albumPage.album.browseId,
                    playlistId = albumPage.album.playlistId,
                    title = albumPage.album.title,
                    year = albumPage.album.year,
                    thumbnailUrl = albumPage.album.thumbnail,
                    songCount = albumPage.songs.size,
                    duration = albumPage.songs.sumOf { it.duration ?: 0 },
                    explicit = albumPage.album.explicit || albumPage.songs.any { it.explicit },
                    description = albumPage.description,
                ),
            ) == -1L
        ) {
            return
        }
        albumPage.songs
            .map(SongItem::toMediaMetadata)
            .onEach(::insert)
            .onEach {
                val existingSong = getSongByIdBlocking(it.id)
                if (existingSong != null) {
                    update(existingSong, it)
                }
            }.mapIndexed { index, song ->
                SongAlbumMap(
                    songId = song.id,
                    albumId = albumPage.album.browseId,
                    index = index,
                )
            }.forEach(::upsert)
        albumPage.album.artists
            ?.map { artist ->
                ArtistEntity(
                    id = artist.id ?: artistByName(artist.name)?.id
                    ?: ArtistEntity.generateArtistId(),
                    name = artist.name,
                )
            }?.onEach(::insert)
            ?.mapIndexed { index, artist ->
                AlbumArtistMap(
                    albumId = albumPage.album.browseId,
                    artistId = artist.id,
                    order = index,
                )
            }?.forEach(::insert)
    }

    @Transaction
    fun update(
        song: Song,
        mediaMetadata: MediaMetadata,
    ) {
        // Keep localaudioart: (exported/scanned MP3 APIC) — a later stream play must not stomp it
        // with the remote YouTube thumb and hide the cover the file actually carries.
        val incomingThumb = mediaMetadata.thumbnailUrl
        val existingThumb = song.song.thumbnailUrl
        val thumbnailUrl =
            if (existingThumb?.startsWith(iad1tya.echo.music.utils.coil.LocalAudioArtFetcher.SCHEME_PREFIX) == true &&
                incomingThumb?.startsWith(iad1tya.echo.music.utils.coil.LocalAudioArtFetcher.SCHEME_PREFIX) != true
            ) {
                existingThumb
            } else {
                incomingThumb
            }
        update(
            song.song.copy(
                title = mediaMetadata.title,
                duration = mediaMetadata.duration,
                thumbnailUrl = thumbnailUrl,
                albumId = mediaMetadata.album?.id,
                albumName = mediaMetadata.album?.title,
                libraryAddToken = mediaMetadata.libraryAddToken,
                libraryRemoveToken = mediaMetadata.libraryRemoveToken
            ),
        )
        songArtistMap(song.id).forEach(::delete)
        mediaMetadata.artists.forEachIndexed { index, artist ->
            val artistId = artist.id ?: artistByName(artist.name)?.id ?: ArtistEntity.generateArtistId()

            insert(
                ArtistEntity(
                    id = artistId,
                    name = artist.name,
                    channelId = artist.id,
                ),
            )
            insert(
                SongArtistMap(
                    songId = song.id,
                    artistId = artistId,
                    position = index,
                ),
            )
        }
    }

    @Update
    fun update(song: SongEntity)

    // Batch updates (sync path): one Room invalidation per block instead of per row.
    @Update
    fun updateSongs(songs: List<SongEntity>)

    @Update
    fun updateArtists(artists: List<ArtistEntity>)

    @Update
    fun update(artist: ArtistEntity)

    /** Followed artists with no cover image yet (e.g. artists that came in only via synced songs or
     *  via the account subscription read-back, which never stamps `bookmarkedAt`) — used to fetch and
     *  fill their picture in the background. */
    @Query("SELECT * FROM artist WHERE (followedByUserAt IS NOT NULL OR bookmarkedAt IS NOT NULL) AND (thumbnailUrl IS NULL OR thumbnailUrl = '') LIMIT :limit")
    suspend fun bookmarkedArtistsMissingImage(limit: Int): List<ArtistEntity>

    @Update
    fun update(album: AlbumEntity)

    @Update
    fun update(playlist: PlaylistEntity)

    @Update
    fun update(map: PlaylistSongMap)

    /** Row 2103: that column only, so a song moved meanwhile keeps its place. */
    @Query("UPDATE playlist_song_map SET setVideoId = :setVideoId WHERE id = :id AND setVideoId IS NULL")
    fun setPlaylistEntryId(id: Int, setVideoId: String)

    @Transaction
    fun update(
        artist: ArtistEntity,
        artistPage: ArtistPage
    ) {
        update(
            artist.copy(
                name = artistPage.artist.title,
                thumbnailUrl = artistPage.artist.thumbnail?.resize(544, 544),
                lastUpdateTime = LocalDateTime.now()
            )
        )
    }

    @Transaction
    fun update(
        album: AlbumEntity,
        albumPage: AlbumPage,
        artists: List<ArtistEntity>? = emptyList(),
    ) {
        // A caller can ask YouTube.album(withSongs = false) on purpose (AlbumViewModel skips the
        // song fetch once it believes it already has the full tracklist) — that response's
        // `songs` is deliberately an empty list, NOT "this album has zero songs". Before this,
        // songCount/duration were overwritten unconditionally, so every such revisit reset
        // songCount to 0 and silently erased the one signal AlbumViewModel could use to tell "fully
        // cached" apart from "only one song landed here from an unrelated context" (e.g. Novedades/
        // new-release radar surfacing just the lead single) — which is how an album with several
        // tracks could look fully loaded after just one, hand off to radio mid-album once that one
        // song ended, and read as "jumping to unrelated artists" (owner report). Preserve the old
        // values whenever this update did not actually fetch the songs.
        val songsFetched = albumPage.songs.isNotEmpty()
        update(
            album.copy(
                id = albumPage.album.browseId,
                playlistId = albumPage.album.playlistId,
                title = albumPage.album.title,
                year = albumPage.album.year,
                thumbnailUrl = albumPage.album.thumbnail,
                songCount = if (songsFetched) albumPage.songs.size else album.songCount,
                duration = if (songsFetched) albumPage.songs.sumOf { it.duration ?: 0 } else album.duration,
                // Unaffected by songsFetched: albumPage.album.explicit is page-level metadata, not
                // derived from the song list, so it's already correct regardless of withSongs.
                explicit = albumPage.album.explicit || albumPage.songs.any { it.explicit },
                description = albumPage.description ?: album.description,
            ),
        )
        albumPage.songs
            .map(SongItem::toMediaMetadata)
            .onEach(::insert)
            .onEach {
                val existingSong = getSongByIdBlocking(it.id)
                if (existingSong != null) {
                    update(existingSong, it)
                }
            }.mapIndexed { index, song ->
                SongAlbumMap(
                    songId = song.id,
                    albumId = albumPage.album.browseId,
                    index = index,
                )
            }.forEach(::upsert)

        albumPage.album.artists?.let { artists ->
            
            albumArtistMaps(album.id).forEach(::delete)
            artists
                .map { artist ->
                    ArtistEntity(
                        id = artist.id ?: artistByName(artist.name)?.id
                        ?: ArtistEntity.generateArtistId(),
                        name = artist.name,
                    )
                }.onEach(::insert)
                .mapIndexed { index, artist ->
                    AlbumArtistMap(
                        albumId = albumPage.album.browseId,
                        artistId = artist.id,
                        order = index,
                    )
                }.forEach(::insert)
        }
    }

    @Update
    fun update(playlistEntity: PlaylistEntity, playlistItem: PlaylistItem) {
        update(
            playlistEntity.copy(
                name = playlistItem.title,
                browseId = playlistItem.id,
                thumbnailUrl = playlistItem.thumbnail,
                isEditable = playlistItem.isEditable,
                remoteSongCount = playlistItem.songCountText?.let { Regex("""\d+""").find(it)?.value?.toIntOrNull() },
                playEndpointParams = playlistItem.playEndpoint?.params,
                shuffleEndpointParams = playlistItem.shuffleEndpoint?.params,
                radioEndpointParams = playlistItem.radioEndpoint?.params
            )
        )
    }

    @Upsert
    fun upsert(map: SongAlbumMap)

    @Upsert
    fun upsert(lyrics: LyricsEntity)

    @Upsert
    fun upsert(format: FormatEntity)

    @Upsert
    fun upsert(song: SongEntity)

    @Delete
    fun delete(song: SongEntity)

    @Delete
    fun delete(songArtistMap: SongArtistMap)

    @Delete
    fun delete(artist: ArtistEntity)

    @Delete
    fun delete(album: AlbumEntity)

    @Delete
    fun delete(albumArtistMap: AlbumArtistMap)

    @Delete
    fun delete(playlist: PlaylistEntity)

    @Delete
    fun delete(playlistSongMap: PlaylistSongMap)

    @Delete
    fun delete(lyrics: LyricsEntity)

    @Delete
    fun delete(searchHistory: SearchHistory)

    @Delete
    fun delete(event: Event)

    @Upsert
    suspend fun upsertReleases(items: List<ReleaseRadarItem>)

    /**
     * Insert only releases not already present (PK = artist|title dedupeKey). IGNORE means an
     * already-known release keeps its ORIGINAL [ReleaseRadarItem.fetchedAt] — i.e. fetchedAt marks
     * when a release was FIRST seen and is immutable across weekly re-fetches. This is what lets the
     * weekly window ([releasesSince]) and prune ([pruneReleasesBefore]) behave like Spotify's
     * Release Radar (only this week's drop is shown; older drops fall off).
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNewReleasesIgnore(items: List<ReleaseRadarItem>)

    /** Row 1215 (third review): the radar rows of these keys, read inside a transaction (what is really there before and after a write). */
    @Query("SELECT * FROM release_radar WHERE id IN (:ids)")
    suspend fun releasesByIds(ids: List<String>): List<ReleaseRadarItem>

    /** Row 1215 (fifth review): the radar rows that play these albums, read inside a transaction (an album is never listed twice). */
    @Query("SELECT * FROM release_radar WHERE playId IN (:playIds)")
    suspend fun releasesByPlayIds(playIds: List<String>): List<ReleaseRadarItem>

    /**
     * Owner 2026-12-12 (Biblioteca ▸ Listas, «La que más escuchas»): the lists whose songs were played longest since [since]
     * (epoch ms), most first. A song in several lists counts for each; a song twice in one list, once.
     */
    @Query(
        """
        SELECT m.playlistId FROM event e JOIN (SELECT DISTINCT playlistId, songId FROM playlist_song_map) m ON m.songId = e.songId
        WHERE e.timestamp >= :since GROUP BY m.playlistId ORDER BY SUM(e.playTime) DESC LIMIT :limit
        """,
    )
    fun mostPlayedPlaylistIds(since: Long, limit: Int): Flow<List<String>>

    @Query("SELECT * FROM release_radar ORDER BY releaseDate DESC")
    fun releasesByDateDesc(): Flow<List<ReleaseRadarItem>>

    /** The radar's type for the release that opens album [albumId] (`ReleaseRadarMatching.albumPageType`). */
    @Query("SELECT type FROM release_radar WHERE playId = :albumId LIMIT 1")
    fun releaseRadarTypeForAlbum(albumId: String): Flow<String?>

    /** The album page found a single track: the Novedades card says «Sencillo» too. */
    @Query("UPDATE release_radar SET type = 'single' WHERE playId = :albumId AND type != 'single'")
    suspend fun markRadarReleaseSingle(albumId: String)

    /** Row 726: YouTube's album-page type fills a radar row that has none (`Release`); a known type is never changed. */
    @Query("UPDATE release_radar SET type = :type WHERE playId = :albumId AND type = 'Release'")
    suspend fun fillRadarReleaseType(albumId: String, type: String)

    @Query("UPDATE release_radar SET seen = 1 WHERE seen = 0")
    suspend fun markAllReleasesSeen()

    @Query("DELETE FROM release_radar")
    suspend fun clearReleases()

    /** YouTube-fallback rows a Spotify row replaced (`ReleaseRadarRetention.upgradeYtRows`). */
    @Query("DELETE FROM release_radar WHERE id IN (:ids)")
    suspend fun deleteReleasesByIds(ids: List<String>)

    /**
     * Cumulative radar (owner 2026-11-23): a release leaves Novedades once it was SEEN there and at least one of its
     * songs was PLAYED. A song belongs to the release when its album id (the song row, or the album page's
     * song map) is the release's `playId` (the YouTube album browseId); a play is any `event` row — this device
     * or one synced from another. Indexed lookups on a table of at most a few hundred rows.
     * Owner 2026-12-02 («cuando ya haya escuchado el álbum, el single o el EP, apártalos; no quiero ver contenido
     * repetido»): a release played from ANOTHER YouTube copy (the single's own page, the artist's page, a search, a
     * playlist) has another album id, so it never left. A play also counts when the song's album title — or, for a
     * single, its own title — is the release's title AND one of its artists is the release's artist (by id or name).
     */
    @Query(
        """
        SELECT r.id FROM release_radar r
        WHERE r.seen = 1
          AND (
            (r.playId != '' AND EXISTS (SELECT 1 FROM song s JOIN event e ON e.songId = s.id WHERE s.albumId = r.playId))
            OR (r.playId != '' AND EXISTS (SELECT 1 FROM song_album_map m JOIN event e ON e.songId = m.songId WHERE m.albumId = r.playId))
            OR EXISTS (
              SELECT 1 FROM song s JOIN event e ON e.songId = s.id
              WHERE (s.albumName = r.title COLLATE NOCASE OR s.title = r.title COLLATE NOCASE)
                AND EXISTS (
                  SELECT 1 FROM song_artist_map sam JOIN artist a ON a.id = sam.artistId
                  WHERE sam.songId = s.id AND (sam.artistId = r.artistId OR a.name = r.artist COLLATE NOCASE)
                )
            )
          )
        """,
    )
    fun retiredReleaseIds(): Flow<List<String>>

    /** Marks as seen only the releases whose card was really shown (see `ReleaseRadarFeed.markShown`). */
    @Query("UPDATE release_radar SET seen = 1 WHERE seen = 0 AND playId IN (:playIds)")
    suspend fun markReleasesSeen(playIds: List<String>)

    /**
     * Drops rows the radar can no longer fetch again, so a pruned release never comes back as new: exact-date
     * rows older than the fetch window ([threshold]), year-only YouTube-fallback rows (pinned to 1 January) from
     * before this year ([ytThreshold]). See `ReleaseRadarRetention`.
     */
    @Query("DELETE FROM release_radar WHERE (source = 'yt' AND releaseDate < :ytThreshold) OR (source != 'yt' AND releaseDate < :threshold)")
    suspend fun pruneExpiredReleases(threshold: LocalDateTime, ytThreshold: LocalDateTime)

    @Upsert
    suspend fun upsertUpcomingReleases(items: List<UpcomingReleaseEntity>)

    @Query("SELECT * FROM upcoming_release ORDER BY releaseEpochMs ASC")
    fun upcomingReleases(): Flow<List<UpcomingReleaseEntity>>

    @Query("UPDATE upcoming_release SET presaved = :presaved WHERE id = :id")
    suspend fun setUpcomingPresaved(id: String, presaved: Boolean)

    /**
     * Apple Music's cards («No disponible aún» once out) are pruned by the radar pass that wrote them (`AppleReleases`).
     * Row 968: a card saved for its release day («Guardar al estrenarse») waits for the radar pass that saves its album to the
     * library and then deletes it (`ReleaseRadarWorker.Pass.savePresaved`).
     */
    @Query("DELETE FROM upcoming_release WHERE releaseEpochMs < :nowMs AND id NOT LIKE 'apple:%' AND presaved = 0")
    suspend fun prunePastUpcoming(nowMs: Long)

    @Query("DELETE FROM upcoming_release WHERE id IN (:ids)")
    suspend fun deleteUpcomingByIds(ids: List<String>)

    /** Row 1215 (fourth review): these «Próximamente» cards as they are now, read inside a transaction (their «Guardar al estrenarse»). */
    @Query("SELECT * FROM upcoming_release WHERE id IN (:ids)")
    suspend fun upcomingByIds(ids: List<String>): List<UpcomingReleaseEntity>

    // ---- Enhanced Shuffle ("Aleatorio mejorado") persistent per-context no-repeat memory ----

    /** Song ids already played this cycle for [contextId] (persists across restarts / days). */
    @Query("SELECT songId FROM enhanced_shuffle_played WHERE contextId = :contextId")
    suspend fun playedSongIdsForContext(contextId: String): List<String>

    /** Same memory as [playedSongIdsForContext] WITH when each song was heard (least-recent-first refills of the taste mix). */
    @Query("SELECT songId, playedAt FROM enhanced_shuffle_played WHERE contextId = :contextId")
    suspend fun playedAtForContext(contextId: String): List<iad1tya.echo.music.db.entities.EnhancedPlayedAt>

    /**
     * Reactive played-set for [contextId] (UI: per-song "ya reproducida" dim/check + the X/Y counter chip).
     * Emits a fresh list on every insert (song played) or clear (cycle reset), so the playlist screen updates
     * live as songs sound. Empty list = nothing played yet / context has no memory.
     */
    @Query("SELECT songId FROM enhanced_shuffle_played WHERE contextId = :contextId")
    fun playedSongIdsForContextFlow(contextId: String): Flow<List<String>>

    /** Record a song as played for a context. IGNORE = a re-play never rewrites the first-played row. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEnhancedPlayed(entity: EnhancedShufflePlayedEntity)

    /** Row 528 (device sync): the rows written after [since], oldest first — what has not been reported to the room yet. */
    @Query("SELECT * FROM enhanced_shuffle_played WHERE playedAt > :since ORDER BY playedAt ASC LIMIT :limit")
    suspend fun enhancedPlayedSince(since: Long, limit: Int): List<EnhancedShufflePlayedEntity>

    /** Row 528 (device sync): every context's cursor and cycle counter. */
    @Query("SELECT * FROM enhanced_shuffle_context")
    suspend fun allEnhancedContexts(): List<EnhancedShuffleContextEntity>

    /** Wipe a context's played-set so the next cycle starts fresh (called on cycle completion). */
    @Query("DELETE FROM enhanced_shuffle_played WHERE contextId = :contextId")
    suspend fun clearEnhancedContext(contextId: String)

    @Query("SELECT * FROM enhanced_shuffle_context WHERE contextId = :contextId")
    suspend fun getEnhancedContext(contextId: String): EnhancedShuffleContextEntity?

    @Upsert
    suspend fun upsertEnhancedContext(entity: EnhancedShuffleContextEntity)

    /** Ensure a context cursor row exists without clobbering an existing one (IGNORE on conflict). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEnhancedContextIgnore(entity: EnhancedShuffleContextEntity)

    /** Cycle completed for a context: bump the counter (played-set cleared separately). */
    @Query("UPDATE enhanced_shuffle_context SET cycleCount = cycleCount + 1, updatedAt = :updatedAt WHERE contextId = :contextId")
    suspend fun incrementEnhancedCycle(contextId: String, updatedAt: Long)

    /**
     * Orphan prune: drop enhanced-shuffle memory for "PL:<id>" contexts whose playlist no longer exists
     * (deleted playlists leave no FK to cascade — these tables are intentionally FK-less). Run once at
     * startup. "LIB:<tab>" contexts are bounded (a handful of tabs, reset each full cycle) and never orphan.
     */
    @Query("DELETE FROM enhanced_shuffle_played WHERE contextId LIKE 'PL:%' AND substr(contextId, 4) NOT IN (SELECT id FROM playlist)")
    suspend fun pruneOrphanEnhancedPlayed()

    /**
     * One-time repair (registry row 322): delete the rows the Continue seed used to BULK-import into a
     * list's no-repeat memory — every song of the list heard at some point, all written in one burst with
     * ONE shared `playedAt`. Real plays are written one per song change, so no genuine group of
     * [minBatch] rows ever shares a millisecond. A row that was already in the memory kept its original
     * timestamp (IGNORE insert), so only the imported ones are removed. Returns the rows deleted.
     */
    @Query(
        "DELETE FROM enhanced_shuffle_played WHERE contextId || '|' || playedAt IN (" +
            "SELECT contextId || '|' || playedAt FROM enhanced_shuffle_played " +
            "GROUP BY contextId, playedAt HAVING COUNT(*) >= :minBatch)",
    )
    suspend fun deleteBulkImportedEnhancedPlayed(minBatch: Int): Int

    @Query("DELETE FROM enhanced_shuffle_context WHERE contextId LIKE 'PL:%' AND substr(contextId, 4) NOT IN (SELECT id FROM playlist)")
    suspend fun pruneOrphanEnhancedContext()

    // ---- Radio continuation persistent no-repeat memory (ronda 10) ----
    // Separate table from Enhanced Shuffle on purpose — see RadioContinuationPlayedEntity's kdoc:
    // this tracks the RADIO's own additions after a collection ends, not the collection's tracklist.

    /** Song ids the radio already added after [contextId] ended, on any past listen (persists across restarts). */
    @Query("SELECT songId FROM radio_continuation_played WHERE contextId = :contextId")
    suspend fun radioContinuationPlayedIds(contextId: String): List<String>

    /** Record a batch of radio-continuation songs for a context. IGNORE = never rewrites a first-played row. */
    @Transaction
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRadioContinuationPlayed(entities: List<RadioContinuationPlayedEntity>)

    @Query("DELETE FROM radio_continuation_played WHERE contextId LIKE 'PL:%' AND substr(contextId, 4) NOT IN (SELECT id FROM playlist)")
    suspend fun pruneOrphanRadioContinuationPlayed()

    @Transaction
    @Query("SELECT * FROM playlist_song_map WHERE songId = :songId")
    fun playlistSongMaps(songId: String): List<PlaylistSongMap>

    @Transaction
    @Query("SELECT * FROM playlist_song_map WHERE playlistId = :playlistId AND position >= :from ORDER BY position")
    fun playlistSongMaps(
        playlistId: String,
        from: Int,
    ): List<PlaylistSongMap>

    @RawQuery
    fun raw(supportSQLiteQuery: SupportSQLiteQuery): Int

    fun checkpoint() {
        raw("PRAGMA wal_checkpoint(FULL)".toSQLiteQuery())
    }

    @Transaction
    @Query("SELECT * FROM song WHERE isLocal = 1 ORDER BY title COLLATE NOCASE, id")
    fun localSongs(): Flow<List<Song>>

    @Query("SELECT id FROM song WHERE isLocal = 1")
    suspend fun localSongIds(): List<String>

    @Query("DELETE FROM song WHERE isLocal = 1")
    fun clearLocalSongs()

    @Query("DELETE FROM album WHERE isLocal = 1 AND id NOT IN (SELECT DISTINCT albumId FROM song WHERE isLocal = 1 AND albumId IS NOT NULL)")
    fun pruneLocalAlbums()

    // Row 879: an album artist with no song of its own (a compilation's «Various Artists») stays while its album does.
    @Query("DELETE FROM artist WHERE isLocal = 1 AND id NOT IN (SELECT DISTINCT song_artist_map.artistId FROM song_artist_map JOIN song ON song_artist_map.songId = song.id WHERE song.isLocal = 1) AND id NOT IN (SELECT DISTINCT album_artist_map.artistId FROM album_artist_map JOIN album ON album_artist_map.albumId = album.id WHERE album.isLocal = 1)")
    fun pruneLocalArtists()

    /** Row 879: each local song's position in its album (disc then track), for Biblioteca ▸ Local sorted by album. */
    @Query("SELECT song_album_map.* FROM song_album_map JOIN song ON song.id = song_album_map.songId WHERE song.isLocal = 1")
    fun localSongAlbumMaps(): Flow<List<SongAlbumMap>>

    /** Row 903: the album positions of two queue neighbours («no fade inside an album played in order»). */
    @Query("SELECT * FROM song_album_map WHERE albumId = :albumId AND songId IN (:songIds)")
    suspend fun songAlbumMapsIn(albumId: String, songIds: List<String>): List<SongAlbumMap>

    @Query("SELECT * FROM artist WHERE id IN (:ids)")
    suspend fun getArtistEntitiesByIds(ids: List<String>): List<ArtistEntity>

    /** Row 2102: every stored row of the channel [ids] name, the same set [isAnyArtistFollowed] reads. */
    @Query(
        """
        SELECT * FROM artist WHERE
            id IN (:ids)
            OR channelId IN (:ids)
            OR channelId IN (SELECT own.channelId FROM artist AS own WHERE own.id IN (:ids) AND own.channelId LIKE 'UC%')
            OR id IN (SELECT own.channelId FROM artist AS own WHERE own.id IN (:ids) AND own.channelId LIKE 'UC%')
            OR id IN (SELECT 'MPLA' || own.channelId FROM artist AS own WHERE own.id IN (:ids) AND own.channelId LIKE 'UC%')
        """
    )
    fun artistRowsOfChannelInTransaction(ids: List<String>): List<ArtistEntity>

    /** Row 2102: the rows whose button subscribes one of these channels. */
    @Query("SELECT * FROM artist WHERE channelId IN (:channelIds)")
    fun artistRowsByChannelId(channelIds: List<String>): List<ArtistEntity>

    /** Blocking twin of [getArtistEntitiesByIds], for reads inside a running transaction (row 716). */
    @Query("SELECT * FROM artist WHERE id IN (:ids)")
    fun artistEntitiesByIdsInTransaction(ids: List<String>): List<ArtistEntity>

    @Query("SELECT * FROM album WHERE id IN (:ids)")
    suspend fun getAlbumEntitiesByIds(ids: List<String>): List<AlbumEntity>

    @Query("DELETE FROM song_album_map WHERE songId = :songId")
    fun deleteSongAlbumMaps(songId: String)

    @Query("DELETE FROM song_album_map WHERE songId = :songId AND albumId = :albumId")
    fun deleteSongAlbumMap(songId: String, albumId: String)

    @Query("DELETE FROM format WHERE id NOT IN (SELECT id FROM song)")
    fun pruneFormats()

    /** Refetch: drop a single stale format row so the next resolve re-stores the real itag/bitrate/loudness
     *  instead of the container the previous stream happened to have. */
    @Query("DELETE FROM format WHERE id = :id")
    fun deleteFormat(id: String)

    @Query("DELETE FROM playCount WHERE song NOT IN (SELECT id FROM song)")
    fun prunePlayCounts()

    @Query("DELETE FROM song WHERE id IN (:songIds)")
    fun deleteSongsByIds(songIds: List<String>)

    @Query("DELETE FROM song_artist_map WHERE songId = :songId")
    fun deleteSongArtistMaps(songId: String)

    @Query("DELETE FROM album_artist_map WHERE albumId IN (:albumIds)")
    fun deleteAlbumArtistMapsByAlbumIds(albumIds: List<String>)

    // Row 882: a moved or renamed local file takes its playlist entries, history, play counts and lyrics from its old row
    // (the new row must exist first: the foreign keys point at it) before the scan deletes the old one.
    @Query("UPDATE playlist_song_map SET songId = :newId WHERE songId = :oldId")
    fun moveLocalSongPlaylistEntries(oldId: String, newId: String)

    @Query("UPDATE event SET songId = :newId WHERE songId = :oldId")
    fun moveLocalSongEvents(oldId: String, newId: String)

    @Query(
        "UPDATE playCount SET song = :newId WHERE song = :oldId AND NOT EXISTS " +
            "(SELECT 1 FROM playCount AS taken WHERE taken.song = :newId AND taken.year = playCount.year AND taken.month = playCount.month)",
    )
    fun moveLocalSongPlayCounts(oldId: String, newId: String)

    @Query("UPDATE lyrics SET id = :newId WHERE id = :oldId AND NOT EXISTS (SELECT 1 FROM lyrics WHERE id = :newId)")
    fun moveLocalSongLyrics(oldId: String, newId: String)

    // Row 882 (review repair): which of these rows the user already used, so only an unused one takes a moved song's data.
    @Query("SELECT DISTINCT songId FROM playlist_song_map WHERE songId IN (:songIds)")
    fun localSongIdsInPlaylists(songIds: List<String>): List<String>

    @Query("SELECT DISTINCT songId FROM event WHERE songId IN (:songIds)")
    fun localSongIdsWithEvents(songIds: List<String>): List<String>

    @Query("SELECT DISTINCT song FROM playCount WHERE song IN (:songIds)")
    fun localSongIdsWithPlayCounts(songIds: List<String>): List<String>

    // ---- Library sync between the user's devices (registry row 536) ----------------------------------------------------------
    // The reads say what this device has; the writes apply what the others changed. Plain SQL on purpose: nothing here may go
    // through the paths that push to the YouTube account (a change that CAME from another device must not be sent back there).

    /** The playlists the library sync carries: the user's own (kept in the library and editable), never the special or generated ones. */
    @Query(
        """
        SELECT id, name, browseId FROM playlist
        WHERE bookmarkedAt IS NOT NULL AND isEditable = 1
          AND id NOT IN ('LP_LIKED', 'LP_DOWNLOADED', 'AURA_AI_RECS', 'AURA_WEEKLY')
        """
    )
    suspend fun syncPlaylistRows(): List<SyncPlaylistRow>

    @Query(
        """
        SELECT m.playlistId AS playlistId, m.songId AS songId FROM playlist_song_map m
        JOIN playlist p ON p.id = m.playlistId
        JOIN song s ON s.id = m.songId
        WHERE p.bookmarkedAt IS NOT NULL AND p.isEditable = 1
          AND p.id NOT IN ('LP_LIKED', 'LP_DOWNLOADED', 'AURA_AI_RECS', 'AURA_WEEKLY')
          AND s.isLocal = 0
        ORDER BY m.playlistId, m.position, m.id
        """
    )
    suspend fun syncMemberRows(): List<SyncMemberRow>

    /** Row 900: one playlist's entries in their order, to put them in the order another device gave them. */
    @Query("SELECT * FROM playlist_song_map WHERE playlistId = :playlistId ORDER BY position, id")
    suspend fun syncPlaylistMapRows(playlistId: String): List<PlaylistSongMap>

    @Query("UPDATE playlist_song_map SET position = :position WHERE id = :id")
    suspend fun syncSetMapPosition(id: Int, position: Int)

    /** Title, first artist and cover of songs, for the ones another device may never have seen. */
    @Query(
        """
        SELECT s.id AS id, s.title AS title, s.thumbnailUrl AS thumbnailUrl,
          (SELECT a.name FROM song_artist_map sam JOIN artist a ON a.id = sam.artistId
           WHERE sam.songId = s.id ORDER BY sam.position LIMIT 1) AS artist
        FROM song s WHERE s.id IN (:ids)
        """
    )
    suspend fun syncSongRows(ids: List<String>): List<SyncSongRow>

    @Query("SELECT COUNT(*) FROM song WHERE id = :id")
    suspend fun syncSongExists(id: String): Int

    // Saved albums (the heart on the album page): only the album, never its songs' likes.
    @Query("SELECT id, playlistId, title, year, thumbnailUrl, songCount, duration FROM album WHERE bookmarkedAt IS NOT NULL AND isLocal = 0 AND isUploaded = 0")
    suspend fun syncSavedAlbumRows(): List<SyncAlbumRow>

    @Query("SELECT COUNT(*) FROM album WHERE id = :id")
    suspend fun syncAlbumExists(id: String): Int

    @Query("UPDATE album SET bookmarkedAt = :date WHERE id = :id")
    suspend fun syncSetAlbumSaved(id: String, date: java.time.LocalDateTime?)

    // Listening history (the History screen): the last plays, and whether one is already here (to the second).
    @Query("SELECT songId, timestamp FROM event ORDER BY timestamp DESC LIMIT :limit")
    suspend fun syncRecentPlays(limit: Int): List<SyncPlayRow>

    @Query("SELECT COUNT(*) FROM event WHERE songId = :songId AND timestamp >= :from AND timestamp < :to")
    suspend fun syncPlayCount(songId: String, from: LocalDateTime, to: LocalDateTime): Int

    /** Row 2113: a listen taken out of the History on another device. */
    @Query("DELETE FROM event WHERE songId = :songId AND timestamp >= :from AND timestamp < :to")
    suspend fun syncDeletePlay(songId: String, from: LocalDateTime, to: LocalDateTime): Int

    @Query(
        """
        UPDATE song SET liked = :liked, likedDate = :date,
          inLibrary = CASE WHEN :liked = 1 AND inLibrary IS NULL THEN :date ELSE inLibrary END
        WHERE id = :id
        """
    )
    suspend fun syncSetLiked(id: String, liked: Boolean, date: java.time.LocalDateTime?)

    /** The local playlist for a sync key: the key IS its id (local-only lists) or its browseId (lists linked to YouTube). */
    @Query("SELECT id FROM playlist WHERE id = :key OR browseId = :key LIMIT 1")
    suspend fun syncPlaylistIdFor(key: String): String?

    /** Row 740: links a list to the YouTube playlist another device linked it to; never a list that has one, never a browseId already taken here. */
    @Query(
        """
        UPDATE playlist SET browseId = :browseId
        WHERE id = :id AND browseId IS NULL AND NOT EXISTS (SELECT 1 FROM playlist WHERE browseId = :browseId)
        """
    )
    suspend fun syncLinkPlaylist(id: String, browseId: String)

    /**
     * Row 1444: only the list's last-edit time, never the whole row (a rename or picture landing meanwhile stays). With
     * [onlyIf], only while the stored time is still that one (puts back what an unanswered question stamped).
     */
    @Query("UPDATE playlist SET lastUpdateTime = :at WHERE id = :id AND (:onlyIf IS NULL OR lastUpdateTime = :onlyIf)")
    suspend fun setPlaylistLastUpdateTime(id: String, at: java.time.LocalDateTime?, onlyIf: java.time.LocalDateTime?)

    @Query("UPDATE playlist SET name = :name, lastUpdateTime = :at WHERE id = :id AND name != :name")
    suspend fun syncRenamePlaylist(id: String, name: String, at: java.time.LocalDateTime)

    /** Members go with it (foreign key cascade). */
    @Query("DELETE FROM playlist WHERE id = :id")
    suspend fun syncDeletePlaylist(id: String)

    @Query("SELECT COUNT(*) FROM playlist_song_map WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun syncMemberCount(playlistId: String, songId: String): Int

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_song_map WHERE playlistId = :playlistId")
    suspend fun syncMaxPosition(playlistId: String): Int

    @Query("DELETE FROM playlist_song_map WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun syncRemoveMember(playlistId: String, songId: String)

    /** Registry 765: Listen Together durations stored in milliseconds. See `RoomDurationRepair`. */
    @Query("UPDATE song SET duration = duration / 1000 WHERE duration >= :minSeconds AND isLocal = 0 AND isUploaded = 0")
    suspend fun repairMillisecondDurations(minSeconds: Int): Int

    /**
     * Registry row 814 («Revisar suscripciones»): per artist row, the local evidence that the user listens to it —
     * liked songs, songs in HIS playlists (same predicate as [artistPageLibrarySongs], row 673), songs in the library
     * and plays in the history. Read once when the review screen opens. Local-file artists (`isLocal = 1`,
     * `LocalSongScanner`) are kept: their evidence reaches a subscription through the exact-name bridge.
     */
    @Query(
        """
        SELECT artist.id AS artistId, artist.name AS artistName,
               SUM(CASE WHEN song.liked = 1 THEN 1 ELSE 0 END) AS likedSongs,
               SUM(CASE WHEN EXISTS (
                       SELECT 1 FROM playlist_song_map
                       JOIN playlist ON playlist.id = playlist_song_map.playlistId
                       WHERE playlist_song_map.songId = song.id
                         AND (playlist.bookmarkedAt IS NOT NULL OR playlist.browseId IS NULL OR playlist.isLocal = 1)
                         AND playlist.id != 'AURA_AI_RECS' AND playlist.id != 'AURA_WEEKLY'
                         AND playlist.id != 'AURA_RADAR'
                   ) THEN 1 ELSE 0 END) AS playlistSongs,
               SUM(CASE WHEN song.inLibrary IS NOT NULL THEN 1 ELSE 0 END) AS librarySongs,
               SUM((SELECT COUNT(*) FROM event WHERE event.songId = song.id)) AS plays
        FROM artist
        JOIN song_artist_map ON song_artist_map.artistId = artist.id
        JOIN song ON song.id = song_artist_map.songId
        GROUP BY artist.id
        """
    )
    suspend fun artistInterestRows(): List<iad1tya.echo.music.utils.ArtistInterestRow>

    /** Row 813: the rows of one channel's spellings, re-emitted on every change (to see an unsubscribe confirmed). */
    @Query("SELECT * FROM artist WHERE id IN (:ids)")
    fun artistEntitiesByIdsFlow(ids: List<String>): Flow<List<ArtistEntity>>
}

/** One playlist as the library sync reads it. */
data class SyncPlaylistRow(val id: String, val name: String, val browseId: String?)

/** One song of one playlist. */
data class SyncMemberRow(val playlistId: String, val songId: String)

/** What the library sync tells another device about a saved album. */
data class SyncAlbumRow(val id: String, val playlistId: String?, val title: String, val year: Int?, val thumbnailUrl: String?, val songCount: Int, val duration: Int)

/** One listen, as the library sync reads it from the History table. */
data class SyncPlayRow(val songId: String, val timestamp: LocalDateTime)

/** What the library sync tells another device about a song. */
data class SyncSongRow(val id: String, val title: String, val thumbnailUrl: String?, val artist: String?)

/** One row of [DatabaseDao.recentPlayedTitleArtists]: what the song is called and who sings it (null = unknown). */
data class PlayedTitleArtist(val title: String, val artist: String?)
