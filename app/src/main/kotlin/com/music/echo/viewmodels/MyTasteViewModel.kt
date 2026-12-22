package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.reco.AffinityEngine
import iad1tya.echo.music.reco.ArtistTasteEdits
import iad1tya.echo.music.reco.DayMixName
import iad1tya.echo.music.reco.MyTaste
import iad1tya.echo.music.reco.QueueHitStats
import iad1tya.echo.music.reco.QueueTuning
import iad1tya.echo.music.reco.RouteTaste
import iad1tya.echo.music.reco.SoftDislikeRank
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Row 1684 — «Mi gusto» (Ajustes ▸ Contenido ▸ Inicio y descubrimiento). Everything is read once when the screen opens, and again
 * after each «Fijar» / «Poner menos» / «Olvidar», on a background thread: the same taste model the player and Inicio build
 * ([AffinityEngine], with the same inputs), the artists' styles from the stores the smart queue reads, the last weeks' play hours and
 * the plays kept per output. Nothing runs while the screen is closed (rule 7); logs carry counts only (rule 4).
 */
@HiltViewModel
class MyTasteViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val dislikeStore: DislikeStore,
) : ViewModel() {

    data class UiState(
        val loading: Boolean = true,
        val artists: List<MyTaste.ArtistRow> = emptyList(),
        val styles: List<Pair<String, Int>> = emptyList(),
        val dayParts: List<Pair<DayMixName.Part, Int>>? = null,
        val routes: List<Pair<RouteTaste.Route, Int>>? = null,
        /** Row 1688: the queue's songs heard / skipped, newest week first. */
        val queueHits: List<QueueHitStats.Row> = emptyList(),
        /** Row 1708: the model test's batches, ON then OFF; null until both arms have [iad1tya.echo.music.reco.QueueTuning.MODEL_TEST_MIN]. */
        val modelTest: Pair<iad1tya.echo.music.reco.QueueTuning.Agg, iad1tya.echo.music.reco.QueueTuning.Agg>? = null,
        /** Row 1908: the model's own measure over its last songs; null until it measured [iad1tya.echo.music.reco.QueueModel.MIN_EXAMPLES]. */
        val modelCheck: iad1tya.echo.music.reco.QueueModel.Check? = null,
    ) {
        val isEmpty: Boolean get() = artists.isEmpty() && styles.isEmpty() && dayParts == null && routes == null && queueHits.isEmpty() && modelTest == null &&
            modelCheck == null
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        load()
    }

    private fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch(Dispatchers.IO) {
            val next = try {
                read()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w("MY_TASTE read failed: %s", e.javaClass.simpleName)
                UiState(loading = false)
            }
            Timber.i(
                "MY_TASTE artists=%d pinned=%d styles=%d hours=%b routes=%b",
                next.artists.size, next.artists.count { it.pinned }, next.styles.size, next.dayParts != null, next.routes != null,
            )
            _state.value = next
        }
    }

    private suspend fun read(): UiState {
        // The same inputs as HomeViewModel.refreshTasteProfile / MusicService.tasteProfile, so what is shown is what ranks.
        val events = runCatching { database.recentEventsWithSong(3000).first() }.getOrDefault(emptyList())
        val library = runCatching { database.librarySongsForTaste(AffinityEngine.MAX_LIBRARY).first() }.getOrDefault(emptyList())
        val followed = runCatching { database.artistsBookmarkedByCreateDateAsc().first().map { it.artist } }.getOrDefault(emptyList())
        val disliked = runCatching { dislikeStore.snapshot() }.getOrDefault(DislikeStore.Disliked())
        val genres = iad1tya.echo.music.reco.GenreCache.snapshot(context)
        val onboarding = iad1tya.echo.music.reco.OnboardingGenres.itunesGenres(context)
        val listenBrainz = if (
            context.dataStore.get(iad1tya.echo.music.constants.UseListenBrainzTasteKey, false) &&
            context.dataStore.get(iad1tya.echo.music.constants.ListenBrainzTokenKey, "").isNotBlank()
        ) iad1tya.echo.music.reco.ListenBrainzTasteSource.cached(context) else emptyMap()
        val quickSkips = runCatching { iad1tya.echo.music.reco.QuickSkipLog.read(context) }.getOrDefault(emptyList())
        val dislikedSongs = runCatching {
            disliked.songs.toList().chunked(900).flatMap { database.getSongsByIds(it) }
        }.getOrDefault(emptyList())
        val softLikes = runCatching { iad1tya.echo.music.reco.SoftLikeLog.read(context) }.getOrDefault(emptyList())
        val edits = ArtistTasteEdits.read(context)
        val profile = kotlinx.coroutines.withContext(Dispatchers.Default) {
            AffinityEngine.buildProfile(
                events, disliked, artistGenres = genres, onboardingGenres = onboarding, librarySongs = library, followedArtists = followed,
                externalArtistWeights = listenBrainz, quickSkips = quickSkips, dislikedSongs = dislikedSongs, softLikes = softLikes,
                tasteEdits = edits,
            )
        }

        // Row 1684 review: a pin that «No me gusta» or «No recomendar» (set elsewhere) overrides weighs nothing; it is dropped so it
        // never shows as «Fijado» nor takes one of the MAX_PINS places.
        val stalePins = edits.pins.filter { profile.learnedArtistWeight(it.id, it.name) <= 0.0 }
        if (stalePins.isNotEmpty()) {
            ArtistTasteEdits.update(context) { e -> stalePins.fold(e) { acc, p -> ArtistTasteEdits.unpinned(acc, p.id, p.name) } }
        }
        val pins = edits.pins - stalePins.toSet()
        val candidates = runCatching { database.mostPlayedArtists(fromTimeStamp = 0L, limit = MyTaste.CANDIDATES).first() }
            .getOrDefault(emptyList())
            .map { MyTaste.Candidate(it.artist.id, it.artist.name, it.artist.thumbnailUrl) } +
            followed.map { MyTaste.Candidate(it.id, it.name, it.thumbnailUrl) } +
            pins.map { MyTaste.Candidate(it.id, it.name, null) }
        val weightOf: (MyTaste.Candidate) -> Double = { profile.learnedArtistWeight(it.id, it.name) }
        val artists = MyTaste.topArtists(
            candidates,
            weightOf = weightOf,
            isPinned = { c -> pins.any { it.matches(c.id, c.name) } },
            isLess = { SoftDislikeRank.matches(disliked, null, listOf(it.id), listOf(it.name)) },
        )

        // Each artist's style as the smart queue reads it (row 1679's day mix does the same): learned tags, then the stored genre.
        val tags = iad1tya.echo.music.reco.ArtistTagStyles.snapshot(context)
        val memory = iad1tya.echo.music.reco.ArtistStyleMemory.snapshot(context)
        val tagStyles = iad1tya.echo.music.reco.ListenBrainzSimilar.styleSnapshot(context)
        fun styleOf(name: String): String? {
            val key = iad1tya.echo.music.reco.ArtistStyleMemory.key(name)
            val learned = key?.let { tags[it] } ?: iad1tya.echo.music.reco.ArtistStyleMemory.styleOf(memory, name) ?: key?.let { tagStyles[it] }
            val genre = iad1tya.echo.music.reco.GenreLane.lookupGenre(genres, name)
            return iad1tya.echo.music.reco.StyleContinuity.trackStyle(null, learned, genre)
                ?: iad1tya.echo.music.reco.MusicStyle.learnedFromGenre(genre)
        }
        val styles = MyTaste.topStyles(
            candidates.distinctBy { it.id ?: ArtistTasteEdits.nameKey(it.name) }.map { styleOf(it.name) to weightOf(it) },
        )

        val from = iad1tya.echo.music.stats.ListeningStats.storedMillis(
            java.time.LocalDateTime.now().minusDays(iad1tya.echo.music.reco.TimeOfDayTaste.DAYS),
        )
        val hours = runCatching {
            database.statsPlaysInRange(from, iad1tya.echo.music.stats.ListeningStats.ALL_TIME.endStored)
                .map { iad1tya.echo.music.reco.TimeOfDayTaste.hourOfStored(it.timestamp) }
        }.getOrDefault(emptyList())
        val routes = runCatching { RouteTaste.storedPlaysPerRoute(context) }.getOrDefault(emptyMap())
        val queueHits = runCatching { QueueHitStats.rows(QueueHitStats.weeks(context), java.time.LocalDate.now()) }.getOrDefault(emptyList())

        return UiState(
            loading = false,
            artists = artists,
            styles = styles,
            dayParts = MyTaste.dayParts(hours),
            routes = MyTaste.routes(routes),
            queueHits = queueHits,
            modelTest = runCatching { iad1tya.echo.music.reco.QueueTuning.modelTest(context) }.getOrNull()?.takeIf { it.first.n >= iad1tya.echo.music.reco.QueueTuning.MODEL_TEST_MIN && it.second.n >= iad1tya.echo.music.reco.QueueTuning.MODEL_TEST_MIN },
            modelCheck = runCatching { iad1tya.echo.music.reco.QueueModel.check(context) }.getOrNull()
                ?.takeIf { it.n >= iad1tya.echo.music.reco.QueueModel.MIN_EXAMPLES },
        )
    }

    /** «Fijar» / «Quitar fijado». False when [ArtistTasteEdits.MAX_PINS] are already pinned (nothing changes). */
    fun togglePin(row: MyTaste.ArtistRow, onFull: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = ArtistTasteEdits.update(context) { edits ->
                if (edits.isPinned(row.id, row.name)) ArtistTasteEdits.unpinned(edits, row.id, row.name)
                else ArtistTasteEdits.pinned(edits, row.id, row.name, System.currentTimeMillis())
            }
            // A pinned artist is wanted: its «Menos de esto» goes (the two would contradict each other).
            if (ok && row.less && !row.pinned) {
                SoftDislikeRank.artistKey(row.id, row.name)?.let { runCatching { dislikeStore.undoSoftDislikeArtist(it) } }
                row.name.trim().lowercase().takeIf { it.isNotEmpty() && it != SoftDislikeRank.artistKey(row.id, row.name) }
                    ?.let { runCatching { dislikeStore.undoSoftDislikeArtist(it) } }
            }
            if (!ok) kotlinx.coroutines.withContext(Dispatchers.Main) { onFull() }
            load()
        }
    }

    /** «Poner menos» = the artist's «Menos de esto» (its pin goes); tapped again, it is undone. */
    fun toggleLess(row: MyTaste.ArtistRow) {
        viewModelScope.launch(Dispatchers.IO) {
            val key = SoftDislikeRank.artistKey(row.id, row.name) ?: return@launch
            runCatching {
                if (row.less) {
                    dislikeStore.undoSoftDislikeArtist(key)
                    row.name.trim().lowercase().takeIf { it.isNotEmpty() && it != key }?.let { dislikeStore.undoSoftDislikeArtist(it) }
                } else {
                    dislikeStore.softDislikeArtist(key)
                    ArtistTasteEdits.update(context) { ArtistTasteEdits.unpinned(it, row.id, row.name) }
                }
            }
            load()
        }
    }

    /** Row 1689 — «Volver a los valores de fábrica»: the queue's self-tuned weights go back to 1 ([QueueTuning.reset]). */
    fun resetTuning(onDone: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { QueueTuning.reset(context) }
            runCatching { iad1tya.echo.music.reco.QueueModel.reset(context) } // Owner 2026-12-20 («Un modelo que aprenda de verdad»)
            // Row 1907: his sessions' map, and nothing heard before now is learned into it again.
            runCatching {
                iad1tya.echo.music.reco.SongMap.reset(
                    context, iad1tya.echo.music.stats.ListeningStats.storedMillis(java.time.LocalDateTime.now()),
                )
            }
            Timber.i("MY_TASTE tuning reset")
            kotlinx.coroutines.withContext(Dispatchers.Main) { load(); onDone() } // Row 1708: the model test's line goes too
        }
    }

    /** «Olvidar»: what was learned of the artist until now stops counting; the play history stays as it is. */
    fun forget(row: MyTaste.ArtistRow) {
        viewModelScope.launch(Dispatchers.IO) {
            ArtistTasteEdits.update(context) { ArtistTasteEdits.forgot(it, row.id, row.name, System.currentTimeMillis()) }
            // Row 1684 review: the smart queue's per-artist memories forget him too (its 30-day skip ban and the learned chain).
            iad1tya.echo.music.reco.ContinuationSkipMemory.forgive(context, iad1tya.echo.music.reco.ArtistStyleMemory.key(row.name))
            iad1tya.echo.music.reco.SongChainMemory.forgetArtist(context, row.name)
            iad1tya.echo.music.reco.SearchMemory.forgetArtist(context, row.name) // Row 2040
            load()
        }
    }
}
