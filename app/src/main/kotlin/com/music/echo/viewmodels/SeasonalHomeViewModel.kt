package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.Artist
import com.music.innertube.models.PlaylistItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.reco.ArtistStyleMemory
import iad1tya.echo.music.reco.ArtistTagStyles
import iad1tya.echo.music.reco.GenreCache
import iad1tya.echo.music.reco.GenreLane
import iad1tya.echo.music.reco.SeasonalShelf
import iad1tya.echo.music.reco.SeedArtistStudy
import iad1tya.echo.music.stats.ListeningStats
import iad1tya.echo.music.utils.discovery.DiscoveryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
) : ViewModel() {

    class Shelf(val season: SeasonalShelf.Season, val playlists: List<PlaylistItem>)

    private val _shelf = MutableStateFlow<Shelf?>(null)
    val shelf: StateFlow<Shelf?> = _shelf.asStateFlow()

    private var started = false

    /** Idempotent. Null = hidden (nothing found, or no network). */
    fun load() {
        if (started) return
        started = true
        viewModelScope.launch(Dispatchers.IO) {
            _shelf.value = try {
                today(LocalDate.now())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).w("SEASONAL failed: %s", e.javaClass.simpleName)
                null
            }
        }
    }

    private suspend fun today(today: LocalDate): Shelf? = cacheMutex.withLock {
        val season = SeasonalShelf.seasonOf(today)
        val language = DiscoveryRepository.appLanguage()
        readDaily(today, language)?.let { return@withLock Shelf(season, it) }
        val queries = SeasonalShelf.queries(season, taste(), spanish = language == "es")
        val picked = SeasonalShelf.interleave(queries.map { search(it) }, { it.id })
        Timber.tag(TAG).i("SEASONAL lists=%d", picked.size)
        if (picked.isEmpty()) return@withLock null
        writeDaily(today, language, picked)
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
        val seedChristian = runCatching { SeedArtistStudy.christianSnapshot(context) }.getOrDefault(emptyMap())
        // Row 999: unknown faith is not secular. A song counts as secular only when its artist is KNOWN not to be Christian (their
        // iTunes genre, or Last.fm's answer); with nothing known it is left out of the share.
        val christianSongs = HashMap<String, Boolean?>()
        val isChristian: (String) -> Boolean? = { songId ->
            christianSongs.getOrPut(songId) {
                val song = songs[songId]
                if (song == null) {
                    null
                } else {
                    val primary = artists[songId]?.minByOrNull { it.position }?.name
                    val text = listOfNotNull(song.title, song.albumName).joinToString(" ")
                    val key = ArtistStyleMemory.key(primary)
                    when {
                        GenreLane.laneOfTrack(genres, primary, text, null) == GenreLane.CHRISTIAN ||
                            key?.let { christianTags[it] == true || seedChristian[it] == true } == true -> true
                        GenreLane.lookupGenre(genres, primary) != null || key?.let { christianTags[it] == false } == true -> false
                        else -> null
                    }
                }
            }
        }
        val (christian, total) = SeasonalShelf.christianShare(plays.map { SeasonalShelf.Play(it.songId, it.playTime) }, isChristian)
        return SeasonalShelf.tasteOf(christian, total)
    }

    /** The playlists YouTube Music features for [query], topped up with people's playlists when it features few. */
    private suspend fun search(query: String): List<PlaylistItem> {
        val featured = YouTube.search(query, YouTube.SearchFilter.FILTER_FEATURED_PLAYLIST, anonymous = true)
            .getOrNull()?.items.orEmpty().filterIsInstance<PlaylistItem>()
        if (featured.size >= SeasonalShelf.SHOWN) return featured
        val community = YouTube.search(query, YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST, anonymous = true)
            .getOrNull()?.items.orEmpty().filterIsInstance<PlaylistItem>()
        return (featured + community).distinctBy { it.id }
    }

    private fun cacheFile() = File(File(context.filesDir, "discovery").apply { mkdirs() }, "seasonal.json")

    private fun readDaily(today: LocalDate, key: String): List<PlaylistItem>? = runCatching {
        val file = cacheFile()
        if (!file.isFile) return@runCatching null
        val cached = json.decodeFromString(SeasonalDaily.serializer(), file.readText())
        cached.lists.takeIf { cached.day == today.toString() && cached.key == key && it.isNotEmpty() }?.map { it.toItem() }
    }.getOrNull()

    private fun writeDaily(today: LocalDate, key: String, lists: List<PlaylistItem>) {
        runCatching {
            val value = SeasonalDaily(today.toString(), key, lists.map { SeasonalList(it.id, it.title, it.author?.name, it.thumbnail, it.subtitleRuns) })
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

/** One day's shelf: [day] (ISO date) and [key] (the app's language) must both match for it to be reused. */
@Serializable
private data class SeasonalDaily(val day: String, val key: String, val lists: List<SeasonalList>)

@Serializable
private data class SeasonalList(
    val id: String,
    val title: String,
    val author: String?,
    val thumbnail: String?,
    val subtitleRuns: List<String>? = null,
) {
    fun toItem() = PlaylistItem(
        id = id,
        title = title,
        author = author?.let { Artist(name = it, id = null) },
        songCountText = null,
        thumbnail = thumbnail,
        playEndpoint = null,
        shuffleEndpoint = null,
        radioEndpoint = null,
        subtitleRuns = subtitleRuns,
    )
}
