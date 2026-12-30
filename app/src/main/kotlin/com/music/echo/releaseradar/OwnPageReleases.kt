package iad1tya.echo.music.releaseradar

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.utils.ArtistSyncPolicy
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * Row 2355: the pure rules of [OwnPages] — what a subscribed artist's own YouTube Music page says is new, with the day YouTube
 * published it (the feed of the album's audio playlist; the page itself only gives the year).
 */
object OwnPageReleases {
    /** `release_radar.source` of a release read from the artist's own page: exact date, playable. */
    const val SOURCE = "ytm"

    /** Albums of one shelf whose day was not known and turned out older than the window, in a row, before the rest wait for the next pass. */
    const val OLDER_IN_A_ROW = 10

    /** One subscription, one page: the rows of one channel stored under two ids are read once. */
    fun toRead(followed: List<ArtistEntity>): List<ArtistEntity> = followed
        .filter { it.name.isNotBlank() && ArtistSyncPolicy.channelKey(it.id).startsWith("UC") }
        .distinctBy { ArtistSyncPolicy.subscriptionKey(it) }

    /**
     * The artists whose page is due, the one looked at longest ago first. One followed again after its last read is due at once; one that
     * did not answer whole ([triedAt]) waits [retryMs] and its turn, so pages that never answer do not keep the others out.
     */
    fun due(
        artists: List<ArtistEntity>,
        readAt: Map<String, Long>,
        triedAt: Map<String, Long>,
        nowMs: Long,
        minAgeMs: Long,
        retryMs: Long,
        zone: ZoneId,
    ): List<ArtistEntity> = artists.filter { artist ->
        val read = readAt[artist.id] ?: 0L
        val tried = triedAt[artist.id] ?: 0L
        val followedMs = artist.followedByUserAt?.atZone(zone)?.toInstant()?.toEpochMilli() ?: 0L
        val isDue = read == 0L || followedMs > read || nowMs - read >= minAgeMs || read > nowMs
        isDue && (tried == 0L || tried > nowMs || followedMs > tried || nowMs - tried >= retryMs)
    }.sortedBy { maxOf(readAt[it.id] ?: 0L, triedAt[it.id] ?: 0L) }

    /** The page's albums, singles and EPs that can be inside the window by their year, shelf by shelf (each one is newest first). */
    fun candidates(sections: List<ArtistSection>, windowStart: LocalDate): List<List<AlbumItem>> =
        sections.map { it.items.filterIsInstance<AlbumItem>().inYears(windowStart) }.filter { it.isNotEmpty() }

    fun List<AlbumItem>.inYears(windowStart: LocalDate): List<AlbumItem> =
        filter { (it.year ?: 0) >= windowStart.year && it.playlistId.isNotBlank() }.distinctBy { it.browseId }

    /**
     * The full lists worth asking: those of a shelf the page cut short with a recent enough release. The page shows ten and not always
     * the newest ones (YouTube serves several versions of it), so a remix of this week can be only in the full list.
     */
    fun fullLists(sections: List<ArtistSection>, windowStart: LocalDate): List<BrowseEndpoint> = sections.mapNotNull { section ->
        val albums = section.items.filterIsInstance<AlbumItem>()
        section.moreEndpoint?.takeIf { albums.any { (it.year ?: 0) >= windowStart.year } }
    }

    data class Published(val day: LocalDate, val songs: Int)

    private val ENTRY_PUBLISHED = Regex("<entry>.*?<published>([^<]+)</published>.*?</entry>", RegexOption.DOT_MATCHES_ALL)

    /**
     * The day a release came out and its songs (15 at most) from its playlist's feed: its newest song's day, as an album can hold
     * singles published before. The feed's own `published` is the playlist's, not used. Null without songs.
     */
    fun published(feed: String, zone: ZoneId): Published? {
        val days = ENTRY_PUBLISHED.findAll(feed).mapNotNull { match ->
            runCatching { OffsetDateTime.parse(match.groupValues[1]).atZoneSameInstant(zone).toLocalDate() }.getOrNull()
        }.toList()
        return days.maxOrNull()?.let { Published(it, days.size) }
    }

    /** The stores' own rule: up to three songs a single, four to six an EP, more an album. */
    fun type(title: String, songs: Int): String =
        ReleaseRadarMatching.releaseType(if (songs >= 7) "album" else "single", songs, title)

    fun row(artist: ArtistEntity, album: AlbumItem, published: Published) = ReleaseRadarItem(
        id = ReleaseRadarMatching.dedupeKey(artist.name, album.title),
        artistId = artist.id,
        title = album.title,
        artist = artist.name,
        type = type(album.title, published.songs),
        releaseDate = published.day.atStartOfDay(),
        artworkUri = album.thumbnail,
        source = SOURCE,
        playId = album.browseId,
    )

    /** What to write for the releases found: [deleteIds] first, then [upserts]. [news] are the albums the table did not hold. */
    data class Write(val deleteIds: List<String>, val upserts: List<ReleaseRadarItem>, val news: List<ReleaseRadarItem>)

    /**
     * Every release of the artist gets a row of its own. An album the table holds with an exact date stays as it is; a year-only row of
     * it becomes the exact one, «seen» kept. Two albums of one key (the single and the album «X», titles in another script): the newest
     * has the key, as the stores' rows expect ([ReleaseRadarRetention.newerOfHeldKeys]), the other one the key and its album.
     */
    fun write(held: Collection<ReleaseRadarItem>, found: List<ReleaseRadarItem>): Write {
        val table = held.associateByTo(HashMap()) { it.id }
        val deletes = LinkedHashSet<String>()
        val upserts = LinkedHashMap<String, ReleaseRadarItem>()
        val news = ArrayList<ReleaseRadarItem>()
        fun put(row: ReleaseRadarItem) {
            table[row.id] = row
            upserts[row.id] = row
        }
        for (release in found.sortedBy { it.releaseDate }.distinctBy { it.playId }) {
            val same = table.values.filter { it.playId == release.playId }
            if (same.any { it.source != ReleaseRadarRetention.SOURCE_YT }) continue
            same.forEach {
                table.remove(it.id)
                deletes += it.id
            }
            val row = if (same.isEmpty()) release.also { news += it } else release.copy(
                seen = same.any { it.seen },
                fetchedAt = same.filterNot(ReleaseRadarRetention::isHiddenYt).minOfOrNull { it.fetchedAt } ?: release.fetchedAt,
            )
            val holder = table[row.id]
            when {
                holder == null || holder.source == ReleaseRadarRetention.SOURCE_YT || holder.playId.isBlank() -> put(row)
                sameRelease(holder, row) -> news.removeAll { it.playId == row.playId }
                holder.releaseDate.isBefore(row.releaseDate) -> {
                    put(holder.copy(id = ownId(holder)))
                    put(row)
                }
                else -> put(row.copy(id = ownId(row)))
            }
        }
        return Write(deletes.filterNot { it in upserts }, upserts.values.toList(), news)
    }

    /** YouTube Music lists the explicit and the clean edition apart: one title, the same days, the same kind. */
    private fun sameRelease(a: ReleaseRadarItem, b: ReleaseRadarItem): Boolean = a.title.equals(b.title, ignoreCase = true) &&
        a.type == b.type && kotlin.math.abs(a.releaseDate.toLocalDate().toEpochDay() - b.releaseDate.toLocalDate().toEpochDay()) <= 1

    private fun ownId(row: ReleaseRadarItem) = "${row.id}|${row.playId}"

    /** Album → the day it came out, as stored («browseId\tepochDay»): a release's day never changes, so it is asked once. */
    fun readDays(stored: Set<String>): Map<String, Long> = AppleReleases.readAnsweredAt(stored)

    /** Only the days the year filter can ask about again; an older one is kept as the day before that year. */
    fun writeDays(days: Map<String, Long>, windowStart: LocalDate): Set<String> {
        val oldest = LocalDate.of(windowStart.year, 1, 1).toEpochDay() - 1
        return days.filterValues { it >= oldest }.map { (id, day) -> "$id\t$day" }.toSet()
    }

    fun storedDay(day: LocalDate, windowStart: LocalDate): Long =
        maxOf(day.toEpochDay(), LocalDate.of(windowStart.year, 1, 1).toEpochDay() - 1)
}
