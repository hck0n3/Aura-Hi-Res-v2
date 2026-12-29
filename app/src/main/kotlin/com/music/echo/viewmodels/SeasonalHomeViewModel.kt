package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.PlaylistItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.reco.ArtistFaith
import iad1tya.echo.music.reco.ArtistTagStyles
import iad1tya.echo.music.reco.GenreCache
import iad1tya.echo.music.reco.GenreLane
import iad1tya.echo.music.reco.SeasonalShelf
import iad1tya.echo.music.stats.ListeningStats
import iad1tya.echo.music.utils.discovery.DiscoveryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject

/**
 * Owner 2026-12-08: Inicio's shelf of playlists for the season of the year ([SeasonalShelf]), Christian, secular or both by the
 * user's last 30 days of listening. Loaded once per instance, on IO, after Inicio's own shelves (the screen decides when); the
 * answer is kept on disk for the day (`filesDir/discovery/seasonal.json`, the pattern of `DiscoveryRepository.readDaily`), so the
 * rest of the day costs no request and no database read. Logs carry counts only (AGENTS rule 4).
 */
@HiltViewModel
class SeasonalHomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val dislikeStore: iad1tya.echo.music.dislike.DislikeStore,
) : ViewModel() {

    class Shelf(val season: SeasonalShelf.Season, val playlists: List<PlaylistItem>)

    private val _shelf = MutableStateFlow<Shelf?>(null)
    val shelf: StateFlow<Shelf?> = _shelf.asStateFlow()

    /** The day whose shelf (or whose «nothing found») is shown: a failed load leaves it unset, so the next call tries again. */
    @Volatile private var loadedDay: LocalDate? = null
    private var loading: Job? = null

    /** Once a day: a new day reloads (its season can change at midnight), a failed load is tried again. Null = hidden. */
    fun load() {
        val day = LocalDate.now()
        if (loading?.isActive == true || loadedDay == day) return
        loading = viewModelScope.launch(Dispatchers.IO) {
            _shelf.value = try {
                today(day).also { loadedDay = day }?.let { withoutDisliked(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).w("SEASONAL failed: %s", e.javaClass.simpleName)
                null
            }
        }
    }

    /** A list with «No recomendar» (or by an artist with it) stays off the shelf, also when it comes back from the day's file. */
    private suspend fun withoutDisliked(shelf: Shelf): Shelf? {
        val disliked = try {
            dislikeStore.snapshot()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return shelf
        }
        val kept = shelf.playlists.filterNot { list ->
            list.id in disliked.playlists || list.author?.id?.let { it in disliked.artists } == true
        }
        return if (kept.isEmpty()) null else Shelf(shelf.season, kept)
    }

    private suspend fun today(today: LocalDate): Shelf? = cacheMutex.withLock {
        // South of the equator the seasons are the opposite ones: by the content country the rest of Inicio uses (kept 12 h).
        val southern = SeasonalShelf.isSouthern(DiscoveryRepository.contentCountry(context))
        val season = SeasonalShelf.seasonOf(today, southern)
        // The day's file is kept per language and hemisphere, so a change of country never shows the other half's lists.
        val language = DiscoveryRepository.appLanguage()
        val key = if (southern) "$language-south" else language
        readDaily(today, key)?.let { return@withLock Shelf(season, it) }
        val queries = SeasonalShelf.queries(season, taste(), spanish = language == "es")
        val picked = SeasonalShelf.interleave(queries.map { search(it) }, { it.id })
        Timber.tag(TAG).i("SEASONAL lists=%d", picked.size)
        if (picked.isEmpty()) return@withLock null
        writeDaily(today, key, picked)
        Shelf(season, picked)
    }

    /**
     * The owner's rule over the last [SeasonalShelf.LISTENING_DAYS] days of the `event` table (the reads of Estadísticas). A song is
     * Christian by the same evidence as the radio's style gate (`ExactStyleGate.christianEvidence`): its words or its artist's
     * iTunes genre ([GenreLane.laneOfTrack] over a [GenreCache] snapshot), or what Last.fm / the artist's page said of the artist.
     */
    private suspend fun taste(): SeasonalShelf.Taste {
        val from = ListeningStats.storedMillis(LocalDateTime.now().minusDays(SeasonalShelf.LISTENING_DAYS))
        val to = ListeningStats.ALL_TIME.endStored
        val plays = database.statsPlaysInRange(from, to)
        if (plays.isEmpty()) return SeasonalShelf.Taste.BOTH
        val songs = database.statsSongsInRange(from, to).associateBy { it.id }
        val artists = database.statsSongArtistsInRange(from, to).groupBy { it.songId }
        val genres = runCatching { GenreCache.snapshot(context) }.getOrDefault(emptyMap())
        val christianTags = runCatching { ArtistTagStyles.christianSnapshot(context) }.getOrDefault(emptyMap())
        // Owner 2026-12-17: every stored source votes on the artist ([ArtistFaith]); strong sources in conflict say nothing.
        val faithSources = ArtistFaith.stored(context, genres)
        // Row 999: unknown faith is not secular. A song counts as secular only when its artist is KNOWN not to be Christian (their
        // iTunes genre, or Last.fm's answer); with nothing known it is left out of the share.
        val christianSongs = HashMap<String, Boolean?>()
        val isChristian: (String) -> Boolean? = { songId ->
            if (christianSongs.containsKey(songId)) christianSongs[songId] else run {
                val song = songs[songId]
                if (song == null) {
                    null
                } else {
                    val primary = artists[songId]?.minByOrNull { it.position }?.name
                    val text = listOfNotNull(song.title, song.albumName).joinToString(" ")
                    val evidence = ArtistFaith.evidence(faithSources, christianTags, primary)
                    val faith = ArtistFaith.vote(evidence)
                    val artistKnown = evidence != ArtistFaith.FaithEvidence() || GenreLane.lookupGenre(genres, primary) != null
                    when {
                        faith == true -> true
                        // A known artist: its song's own words only, never its name (row 41); unknown artist: as before.
                        (if (artistKnown) GenreLane.laneOf(text) else GenreLane.laneOfTrack(genres, primary, text, null)) ==
                            GenreLane.CHRISTIAN -> true
                        faith == false -> false
                        else -> null
                    }
                }
            }.also { christianSongs[songId] = it }
        }
        // Review D2 of row 999: with too few songs of known faith, the little that is known does not decide the taste.
        val knownSongs = plays.asSequence().map { it.songId }.distinct().count { isChristian(it) != null }
        if (knownSongs < SeasonalShelf.FAITH_MIN_KNOWN_SONGS) return SeasonalShelf.Taste.BOTH
        val (christian, total) = SeasonalShelf.christianShare(plays.map { SeasonalShelf.Play(it.songId, it.playTime) }, isChristian)
        return SeasonalShelf.tasteOf(christian, total)
    }

    /** The playlists YouTube Music features for [query], topped up with people's playlists when it features few. */
    private suspend fun search(query: String): List<PlaylistItem> {
        // A failed search is a failed load (tried again on the next one), not «nothing found for today».
        val featured = YouTube.search(query, YouTube.SearchFilter.FILTER_FEATURED_PLAYLIST, anonymous = true)
            .getOrThrow().items.filterIsInstance<PlaylistItem>()
        if (featured.size >= SeasonalShelf.SHOWN) return featured
        val community = YouTube.search(query, YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST, anonymous = true)
            .getOrNull()?.items.orEmpty().filterIsInstance<PlaylistItem>()
        return (featured + community).distinctBy { it.id }
    }

    private fun cacheFile() = File(File(iad1tya.echo.music.utils.GuestProfile.dir(context.filesDir), "discovery").apply { mkdirs() }, "seasonal.json")

    private fun readDaily(today: LocalDate, key: String): List<PlaylistItem>? = runCatching {
        val file = cacheFile()
        if (!file.isFile) return@runCatching null
        val cached = json.decodeFromString(SeasonalDaily.serializer(), file.readText())
        cached.lists.takeIf { cached.day == today.toString() && cached.key == key && it.isNotEmpty() }
    }.getOrNull()

    private fun writeDaily(today: LocalDate, key: String, lists: List<PlaylistItem>) {
        runCatching {
            val value = SeasonalDaily(today.toString(), key, lists)
            cacheFile().writeText(json.encodeToString(SeasonalDaily.serializer(), value))
        }
    }

    private companion object {
        const val TAG = "Seasonal"
        val json = Json { ignoreUnknownKeys = true }
        /** One reader / writer of the day's file at a time (a phone Inicio and a TV Inicio never race on it). */
        val cacheMutex = Mutex()
    }
}

/**
 * One day's shelf: [day] (ISO date) and [key] (the app's language) must both match for it to be reused. The lists are kept whole
 * (endpoints, song count, author id), so a list read back from the file keeps its menu's Reproducir / Aleatorio / Radio.
 */
@Serializable
private data class SeasonalDaily(val day: String, val key: String, val lists: List<PlaylistItem>)
