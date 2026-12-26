package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.cloud.BestSourcePolicy
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.db.entities.PlaylistSongMap
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.db.getSongsByIdsFlowChunked
import iad1tya.echo.music.reco.GenreCache
import iad1tya.echo.music.stats.ListeningStats
import iad1tya.echo.music.stats.WrappedBuilder
import iad1tya.echo.music.stats.WrappedHub
import iad1tya.echo.music.stats.statsInput
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Registry row 910 — «Tu año en Aura» / «Tu mes». Reads the phone's own listening history once, when the screen opens,
 * and builds the cards with [WrappedBuilder]. No AI: genres come from what the phone already knows
 * ([GenreCache.snapshot]), and a failure is written to the local log by class name only (rule 4).
 *
 * The hub (owner 2026-12-03) adds the artwork and the actions: the top songs as library rows (to play them, open their
 * menu and save them as a playlist), the artists' stored photos and, for the first [WrappedHub.PHOTO_FETCH_CAP] online
 * artists with none, the photo of their artist page fetched ONCE per opening, the way the library sync fills them
 * (`SyncUtils.fillMissingArtistImages`). Only the artist's channel id goes out, as when the user opens that artist.
 */
@HiltViewModel
class WrappedViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    sealed interface State {
        data object Loading : State
        data object Invalid : State
        data class Done(
            val period: WrappedBuilder.Period,
            val story: WrappedBuilder.Story,
            val summary: ListeningStats.Summary? = null,
        ) : State
    }

    val period: WrappedBuilder.Period? = WrappedBuilder.parse(savedStateHandle.get<String>("period"))

    private val _state = MutableStateFlow<State>(if (period == null) State.Invalid else State.Loading)
    val state: StateFlow<State> = _state

    /**
     * The top songs' and the genre lists' ([WrappedHub.genreLists]) library rows by id (live: a like or a download shows at
     * once). Songs with no row are left out.
     */
    private val _songs = MutableStateFlow<Map<String, Song>>(emptyMap())
    val songs: StateFlow<Map<String, Song>> = _songs

    /** Artist id -> photo, for the artists the hub and the stories draw. */
    private val _artistPhotos = MutableStateFlow<Map<String, String>>(emptyMap())
    val artistPhotos: StateFlow<Map<String, String>> = _artistPhotos

    /** The playlist «Guardar en tu biblioteca» saved (now or on an earlier opening) and really stored; null = not yet. */
    private val _savedPlaylistId = MutableStateFlow<String?>(null)
    val savedPlaylistId: StateFlow<String?> = _savedPlaylistId

    /** A save on its way: a second tap before it lands does nothing. Main thread only. */
    private var saving = false

    /** Genre key -> the playlist its list's «Guardar en tu biblioteca» saved and really stored ([saveGenreSongs]). */
    private val _savedGenrePlaylists = MutableStateFlow<Map<String, String>>(emptyMap())
    val savedGenrePlaylists: StateFlow<Map<String, String>> = _savedGenrePlaylists

    /** The genre lists whose save is on its way. Main thread only. */
    private val savingGenres = HashSet<String>()

    init {
        val p = period
        if (p != null) {
            viewModelScope.launch {
                val summary = withContext(Dispatchers.IO) {
                    try {
                        summarize(p)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Timber.w("Wrapped failed: %s", e.javaClass.simpleName)
                        null
                    }
                }
                val previous = if (summary == null) null else withContext(Dispatchers.IO) { previousMinutes(p, summary.historyStart) }
                _state.value = if (summary == null) {
                    State.Invalid
                } else {
                    val story = WrappedBuilder.build(summary, previous)
                    if (story is WrappedBuilder.Story.Ready) loadArtwork(summary)
                    State.Done(p, story, summary)
                }
            }
        }
    }

    private fun loadArtwork(summary: ListeningStats.Summary) {
        val songIds = (summary.topSongs + WrappedHub.genreLists(summary).flatMap { it.songs }).map { it.id }.distinct()
        viewModelScope.launch {
            database.getSongsByIdsFlowChunked(songIds).collect { rows -> _songs.value = rows.associateBy { it.id } }
        }
        val artistIds = (summary.topArtists.take(WrappedHub.SHELF_LIMIT) + summary.newArtists.take(WrappedHub.NEW_ARTISTS_SHOWN))
            .map { it.id }
            .distinct()
        if (artistIds.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val stored = try {
                database.getArtistEntitiesByIds(artistIds)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w("Wrapped artists failed: %s", e.javaClass.simpleName)
                emptyList()
            }
            _artistPhotos.value = stored.mapNotNull { a -> a.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { a.id to it } }.toMap()
            val missing = WrappedHub.artistsNeedingPhoto(
                ids = artistIds,
                storedThumbnails = stored.associate { it.id to it.thumbnailUrl },
                localIds = stored.filter { it.isLocal }.map { it.id }.toSet(),
            )
            val byId = stored.associateBy { it.id }
            for (id in missing) {
                try {
                    val thumb = YouTube.artist(id).getOrNull()?.artist?.thumbnail
                    val row = byId[id]
                    if (!thumb.isNullOrBlank() && row != null) {
                        database.update(row.copy(thumbnailUrl = thumb))
                        _artistPhotos.update { it + (id to thumb) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w("Wrapped artist photo failed: %s", e.javaClass.simpleName)
                }
            }
        }
    }

    /**
     * «Guardar en tu biblioteca»: the top songs, in their order, as a new playlist of the library named [name] (the same
     * rows «Pedir música» writes when it saves a list). Once per visit; songs with no library row are skipped. A local
     * library list with that name already there (saved on an earlier opening: the name carries the period) is opened
     * instead of a second copy. The screen shows «Guardada» and opens the list only once the list is really stored.
     */
    fun saveTopSongs(name: String) {
        if (_savedPlaylistId.value != null) return
        if (saving) return
        val summary = (_state.value as? State.Done)?.summary ?: return
        val known = _songs.value
        val ids = summary.topSongs.map { it.id }.filter { it in known }
        if (ids.isEmpty()) return
        saving = true
        viewModelScope.launch {
            try {
                _savedPlaylistId.value = withContext(Dispatchers.IO) {
                    val existing = database.playlistsByNameAsc().first()
                        .firstOrNull { it.playlist.name == name && it.playlist.isLocal && it.playlist.browseId == null }
                    if (existing != null) return@withContext existing.id
                    val playlist = PlaylistEntity(
                        id = PlaylistEntity.generateAuraPlaylistId(),
                        name = name,
                        bookmarkedAt = LocalDateTime.now(),
                        isEditable = true,
                        isLocal = true,
                    )
                    database.withTransaction {
                        insert(playlist)
                        ids.forEachIndexed { index, id -> insert(PlaylistSongMap(playlistId = playlist.id, songId = id, position = index)) }
                    }
                    database.getPlaylistById(playlist.id)?.id
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w("Wrapped save failed: %s", e.javaClass.simpleName)
            } finally {
                saving = false
            }
        }
    }

    /**
     * «Guardar en tu biblioteca» of the genre [genreKey]'s list ([WrappedHub.genreLists]): what [saveTopSongs] does for the top
     * songs, with that list's songs and its own saved state. Once per list and visit; songs with no library row are skipped;
     * a local library list named [name] already there is opened instead; «Guardada» only once the list is really stored.
     */
    fun saveGenreSongs(genreKey: String, name: String) {
        if (genreKey in _savedGenrePlaylists.value) return
        if (genreKey in savingGenres) return
        val summary = (_state.value as? State.Done)?.summary ?: return
        val known = _songs.value
        val ids = WrappedHub.genreLists(summary).firstOrNull { it.genre.key == genreKey }?.songs.orEmpty()
            .map { it.id }
            .filter { it in known }
        if (ids.isEmpty()) return
        savingGenres += genreKey
        viewModelScope.launch {
            try {
                val stored = withContext(Dispatchers.IO) {
                    val existing = database.playlistsByNameAsc().first()
                        .firstOrNull { it.playlist.name == name && it.playlist.isLocal && it.playlist.browseId == null }
                    if (existing != null) return@withContext existing.id
                    val playlist = PlaylistEntity(
                        id = PlaylistEntity.generateAuraPlaylistId(),
                        name = name,
                        bookmarkedAt = LocalDateTime.now(),
                        isEditable = true,
                        isLocal = true,
                    )
                    database.withTransaction {
                        insert(playlist)
                        ids.forEachIndexed { index, id -> insert(PlaylistSongMap(playlistId = playlist.id, songId = id, position = index)) }
                    }
                    database.getPlaylistById(playlist.id)?.id
                }
                if (stored != null) _savedGenrePlaylists.update { it + (genreKey to stored) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w("Wrapped genre save failed: %s", e.javaClass.simpleName)
            } finally {
                savingGenres -= genreKey
            }
        }
    }

    private suspend fun summarize(p: WrappedBuilder.Period): ListeningStats.Summary = wrappedSummary(context, database, p.range)

    /**
     * The minutes of the period before (last year, last month; only up to the same point while [p] still runs,
     * [WrappedBuilder.previousRange]), for «+12 % que en …», only when that stretch had enough music to have a summary of its
     * own ([WrappedBuilder.hasEnough]), at the same pace ([WrappedBuilder.atSamePace]); null otherwise or on a failure (the
     * card then says nothing).
     */
    private suspend fun previousMinutes(p: WrappedBuilder.Period, historyStart: LocalDateTime?): Long? {
        val now = LocalDateTime.now()
        val range = WrappedBuilder.previousRange(p, now)
        return try {
            val hidden = iad1tya.echo.music.dislike.NotRecommended.live.value
            val left = if (hidden.isEmpty) emptyList() else {
                val ids = iad1tya.echo.music.stats.hiddenSongIds(
                    database.statsSongsInRange(range.startStored, range.endStored),
                    database.statsSongArtistsInRange(range.startStored, range.endStored),
                    hidden,
                )
                database.statsPlaysInRange(range.startStored, range.endStored).filter { it.songId in ids }
            }
            val plays = database.statsPlayCountInRange(range.startStored, range.endStored) - left.size
            val playTimeMs = database.statsPlayTimeInRange(range.startStored, range.endStored) - left.sumOf { it.playTime.coerceAtLeast(0L) }
            playTimeMs.takeIf { WrappedBuilder.hasEnough(plays, it / 60_000L) }
                ?.let { WrappedBuilder.atSamePace(it, p, now, historyStart) }?.div(60_000L)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w("Wrapped previous period failed: %s", e.javaClass.simpleName)
            null
        }
    }
}

/**
 * The summary of [range] the hub and its stories read (row 910), from the phone's own history only; also the figures of
 * Inicio's «Tu año en Aura» panel (row 1107), so both show the same numbers. Call it off the main thread.
 */
internal suspend fun wrappedSummary(context: Context, database: MusicDatabase, range: ListeningStats.Range): ListeningStats.Summary {
    val from = range.startStored
    val to = range.endStored
    val (plays, songs) = statsInput(
        database.statsPlaysInRange(from, to),
        database.statsSongsInRange(from, to),
        database.statsSongArtistsInRange(from, to),
        iad1tya.echo.music.dislike.NotRecommended.live.value,
    )
    val firstPlays = ListeningStats.artistFirstPlays(
        database.statsArtistFirstPlays().map { Triple(it.artistId, it.name, ListeningStats.fromStored(it.firstPlayed)) },
    )
    return ListeningStats.summarize(
        range = range,
        plays = plays,
        songs = songs,
        genreByArtistName = GenreCache.snapshot(context),
        artistFirstPlayed = firstPlays,
        today = LocalDate.now(),
        limit = WrappedHub.LIST_LIMIT,
        sourceOf = { id ->
            when (BestSourcePolicy.sourceOf(id)) {
                BestSourcePolicy.Source.PHONE -> ListeningStats.SOURCE_PHONE
                BestSourcePolicy.Source.CLOUD -> ListeningStats.SOURCE_CLOUD
                BestSourcePolicy.Source.ONLINE -> ListeningStats.SOURCE_ONLINE
            }
        },
    )
}
