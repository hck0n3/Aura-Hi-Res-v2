package iad1tya.echo.music.releaseradar

import android.content.Context
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.pages.ArtistPage
import dagger.hilt.android.EntryPointAccessors
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.releaseradar.OwnPageReleases.inYears
import iad1tya.echo.music.utils.ArtistSyncPolicy
import iad1tya.echo.music.utils.GuestProfile
import iad1tya.echo.music.utils.NetworkState
import iad1tya.echo.music.utils.dataStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.ResponseException
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Row 2355 (owner 2026-12-29: «no está analizando todas mis suscripciones de manera real»): every subscription's own YouTube Music
 * page is read, and each release of the radar's window it lists goes to Novedades with its exact day. The stores ([ReleaseRadarWorker])
 * look an artist up by NAME, answer only part of a burst of searches and give one release per artist: what they miss is here.
 * An artist followed just now is read at once ([onFollowed]).
 */
object OwnPages {
    private const val TAG = "OwnPages"
    private const val PREFS = "release_radar_own_pages"
    private const val READ_AT_KEY = "read_at"
    private const val TRIED_AT_KEY = "tried_at"
    private const val DAYS_KEY = "days"

    /** Artists in flight; each one asks its few feeds one after another. */
    private const val AT_ONCE = 4

    /** A page read this recently is not read again by a pass: a pull asks again sooner, «Ahorro de datos» on mobile data later. */
    private const val PASS_AGE_MS = 5 * 60 * 60_000L
    private const val PULL_AGE_MS = 10 * 60_000L
    private const val SAVER_AGE_MS = 24 * 60 * 60_000L

    /** One that did not answer whole waits this long, behind the others. */
    private const val RETRY_MS = 30 * 60_000L

    /** This many pages (or feeds) in a row without an answer: YouTube is not reachable now, the rest wait for the next pass. */
    private const val GIVE_UP_AFTER = 8

    private val READING = Mutex()
    private val WRITING = Mutex()

    @Volatile private var app: Context? = null

    fun install(context: Context) {
        app = context.applicationContext
    }

    /** [ok]: the pages (and the days of their albums) answered, or none was due. [answered]: one did. [news]: the releases the table did not hold. */
    data class Outcome(val ok: Boolean, val answered: Boolean, val news: List<ReleaseRadarItem>)

    private val client by lazy {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 12_000
                requestTimeoutMillis = 20_000
                socketTimeoutMillis = 20_000
            }
            expectSuccess = false
        }
    }

    /** An artist was just followed: his releases do not wait for the next pass. */
    fun onFollowed(artistId: String) {
        val context = app ?: return
        if (GuestProfile.active) return
        context.applicationScope.launch(Dispatchers.IO) {
            quietly {
                val ids = ArtistSyncPolicy.aliasIds(artistId)
                val rows = database(context).artistRowsOfChannelInTransaction(ids).filter { it.followedByUserAt != null }
                read(context, OwnPageReleases.toRead(rows.sortedByDescending { it.id in ids }))
            }
        }
    }

    /** Novedades opened between two passes: the subscriptions never read, or followed again since, whatever device they came from. */
    suspend fun readNew(context: Context) {
        if (GuestProfile.active || !NetworkState.online.value) return
        withContext(Dispatchers.IO) {
            quietly {
                READING.withLock {
                    val due = due(context, Long.MAX_VALUE)
                    val yesterday = LocalDateTime.now().minusDays(1)
                    read(context, if (saving(context)) due.filter { it.followedByUserAt?.isAfter(yesterday) == true } else due)
                }
            }
        }
    }

    /** A radar pass's share: every subscription whose page is due. */
    suspend fun readAll(context: Context, pulled: Boolean): Outcome {
        var outcome = Outcome(ok = false, answered = false, emptyList())
        quietly {
            READING.withLock {
                outcome = read(context, due(context, if (saving(context)) SAVER_AGE_MS else if (pulled) PULL_AGE_MS else PASS_AGE_MS))
            }
        }
        return outcome
    }

    /** «Ahorro de datos» on mobile data. */
    private suspend fun saving(context: Context): Boolean =
        context.dataStore.data.first()[DataSaverEnabledKey] == true && RadarPlaylist.metered(context)

    private suspend fun due(context: Context, minAgeMs: Long): List<ArtistEntity> {
        val artists = OwnPageReleases.toRead(database(context).artistsBookmarkedByNameAsc().first().map { it.artist })
        val readAt = AppleReleases.readAnsweredAt(prefs(context).getStringSet(READ_AT_KEY, null).orEmpty())
        val triedAt = AppleReleases.readAnsweredAt(prefs(context).getStringSet(TRIED_AT_KEY, null).orEmpty())
        return OwnPageReleases.due(artists, readAt, triedAt, System.currentTimeMillis(), minAgeMs, minOf(minAgeMs, RETRY_MS), ZoneId.systemDefault())
    }

    private suspend fun read(context: Context, artists: List<ArtistEntity>): Outcome {
        if (artists.isEmpty()) return Outcome(ok = true, answered = false, emptyList())
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val windowStart = today.minusDays(ReleaseRadarRetention.MAX_AGE_DAYS)
        val days = ConcurrentHashMap(OwnPageReleases.readDays(prefs(context).getStringSet(DAYS_KEY, null).orEmpty()))
        val permits = Semaphore(AT_ONCE)
        val failedInARow = AtomicInteger(0)
        val answered = AtomicInteger(0)
        val feedsAsked = AtomicInteger(0)
        val feedsFailedInARow = AtomicInteger(0)
        val feedsAnswered = AtomicInteger(0)
        val news = coroutineScope {
            artists.map { artist ->
                async {
                    permits.withPermit {
                        if (failedInARow.get() >= GIVE_UP_AFTER) return@withPermit emptyList<ReleaseRadarItem>()
                        val answer = page(artist)
                        val page = answer.getOrNull()
                        if (page == null) {
                            if (!refused(answer.exceptionOrNull())) failedInARow.incrementAndGet()
                            return@withPermit keep(context, artist, complete = false, emptyMap(), emptyList(), windowStart)
                        }
                        failedInARow.set(0)
                        answered.incrementAndGet()
                        var complete = true
                        val shelves = OwnPageReleases.candidates(page.sections, windowStart) +
                            OwnPageReleases.fullLists(page.sections, windowStart).map { list ->
                                val full = YouTube.artistItems(list).onFailure { if (it is CancellationException) throw it }.getOrNull()
                                if (full == null) complete = false
                                full?.items.orEmpty().filterIsInstance<AlbumItem>().inYears(windowStart)
                            }
                        val learned = HashMap<String, Long>()
                        val found = ArrayList<ReleaseRadarItem>()
                        val asked = HashSet<String>()
                        for (shelf in shelves) {
                            var older = 0
                            for (album in shelf) {
                                val known = days[album.browseId]
                                if (known != null && known < windowStart.toEpochDay()) continue
                                if (known == null && older >= OwnPageReleases.OLDER_IN_A_ROW) continue
                                if (!asked.add(album.browseId)) continue
                                val held = database(context).releasesByPlayIds(listOf(album.browseId))
                                if (known != null && held.any { it.source != ReleaseRadarRetention.SOURCE_YT }) continue
                                if (feedsFailedInARow.get() >= GIVE_UP_AFTER) {
                                    complete = false
                                    continue
                                }
                                feedsAsked.incrementAndGet()
                                val feed = feed(album.playlistId)
                                if (feed == null) {
                                    feedsFailedInARow.incrementAndGet()
                                    complete = false
                                    continue
                                }
                                feedsFailedInARow.set(0)
                                feedsAnswered.incrementAndGet()
                                val published = OwnPageReleases.published(feed, zone)?.takeUnless { it.day.isAfter(today) } ?: continue
                                learned[album.browseId] = OwnPageReleases.storedDay(published.day, windowStart)
                                if (published.day.isBefore(windowStart)) {
                                    older++
                                } else {
                                    older = 0
                                    // The explicit edition first: it stays when the clean one is the same release.
                                    val row = OwnPageReleases.row(artist, album, published)
                                    if (album.explicit) found.add(0, row) else found += row
                                }
                            }
                        }
                        keep(context, artist, complete, learned, found, windowStart)
                    }
                }
            }.awaitAll().flatten()
        }
        val feedsOk = feedsAsked.get() == 0 || feedsAnswered.get() > 0
        // Counts only (rule 4).
        Timber.tag(TAG).i(
            "RADAR_OWN_PAGES due=%d read=%d feeds=%d dated=%d new=%d",
            artists.size, answered.get(), feedsAsked.get(), feedsAnswered.get(), news.size,
        )
        return Outcome(ok = answered.get() > 0 && feedsOk, answered = answered.get() > 0, news)
    }

    /** The artist's page. One without a single release is asked once more: YouTube sometimes leaves the shelves out. */
    private suspend fun page(artist: ArtistEntity): Result<ArtistPage> {
        val id = ArtistSyncPolicy.channelKey(artist.id)
        val first = YouTube.artist(id).onFailure { if (it is CancellationException) throw it }
        if (first.isFailure || first.getOrThrow().sections.any { section -> section.items.any { it is AlbumItem } }) return first
        return YouTube.artist(id).onFailure { if (it is CancellationException) throw it }.takeIf { it.isSuccess } ?: first
    }

    /** YouTube answered that there is no such page (a closed channel): it says nothing about the others. */
    private fun refused(error: Throwable?): Boolean = generateSequence(error) { it.cause }.take(8)
        .firstNotNullOfOrNull { (it as? ResponseException)?.response?.status?.value }
        .let { it == 400 || it == 404 || it == 410 }

    /** The album's feed; empty when YouTube has none for it, null when it did not answer. */
    private suspend fun feed(playlistId: String): String? = try {
        val response = client.get("https://www.youtube.com/feeds/videos.xml") { parameter("playlist_id", playlistId) }
        when {
            response.status.isSuccess() -> response.bodyAsText()
            response.status == HttpStatusCode.NotFound -> ""
            else -> null
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** What one artist gave, written at once: a pass stopped half-way loses nothing. */
    private suspend fun keep(
        context: Context,
        artist: ArtistEntity,
        complete: Boolean,
        learned: Map<String, Long>,
        found: List<ReleaseRadarItem>,
        windowStart: LocalDate,
    ): List<ReleaseRadarItem> = WRITING.withLock {
        val prefs = prefs(context)
        val news = if (found.isEmpty()) emptyList() else {
            val database = database(context)
            var write = OwnPageReleases.Write(emptyList(), emptyList(), emptyList())
            database.withTransaction {
                ReleaseRadarWorker.dropOldWeeklyTable(context, this)
                val held = releasesByPlayIds(found.map { it.playId }) + releasesByIds(found.map { it.id }.distinct())
                write = OwnPageReleases.write(held.distinctBy { it.id }, found)
                if (write.deleteIds.isNotEmpty()) deleteReleasesByIds(write.deleteIds)
                if (write.upserts.isNotEmpty()) upsertReleases(write.upserts)
            }
            ReleaseRadarWorker.markStored(context)
            write.news
        }
        val edit = prefs.edit()
        if (learned.isNotEmpty()) {
            val days = OwnPageReleases.readDays(prefs.getStringSet(DAYS_KEY, null).orEmpty())
            edit.putStringSet(DAYS_KEY, OwnPageReleases.writeDays(days + learned, windowStart))
        }
        val key = if (complete) READ_AT_KEY else TRIED_AT_KEY
        val at = AppleReleases.readAnsweredAt(prefs.getStringSet(key, null).orEmpty())
        edit.putStringSet(key, AppleReleases.writeAnsweredAt(at, setOf(artist.id), System.currentTimeMillis(), at.keys + artist.id))
        edit.apply()
        news
    }

    private suspend fun quietly(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).w("RADAR_OWN_PAGES failed: %s", iad1tya.echo.music.utils.privacySafeSummary(e))
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun database(context: Context): MusicDatabase = EntryPointAccessors
        .fromApplication(context.applicationContext, ReleaseRadarWorker.ReleaseRadarEntryPoint::class.java)
        .database()
}
