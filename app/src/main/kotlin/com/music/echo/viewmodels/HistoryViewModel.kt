

package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.pages.HistoryPage
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.HistorySource
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.dislike.withoutNotRecommended
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import iad1tya.echo.music.db.entities.EventWithSong
import iad1tya.echo.music.stats.ListeningStats
import iad1tya.echo.music.stats.statsInput
import iad1tya.echo.music.ui.newui.HistoryPeriod
import iad1tya.echo.music.ui.newui.historyPeriodRange
import timber.log.Timber
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    val database: MusicDatabase,
) : ViewModel() {
    var historySource = MutableStateFlow(HistorySource.LOCAL)

    private val today = LocalDate.now()
    private val thisMonday = today.with(DayOfWeek.MONDAY)
    private val lastMonday = thisMonday.minusDays(7)

    private val remoteHistory = MutableStateFlow<HistoryPage?>(null)
    val historyPage: StateFlow<HistoryPage?> =
        combine(remoteHistory, iad1tya.echo.music.dislike.NotRecommended.live) { page, hidden ->
            page?.copy(
                sections = page.sections?.map { it.copy(songs = hidden.without(it.songs) { song -> hides(song) }) }?.filter { it.songs.isNotEmpty() },
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** False until the first remote fetch finishes (success or failure) — History stops the spinner either way. */
    val remoteHistorySettled = MutableStateFlow(false)

    /** Every listen Historial shows (videos hidden when the user hides them), newest first; read once for both views. */
    private val listenedEvents =
        context.dataStore.data
            .map { it[HideVideoSongsKey] ?: false }
            .distinctUntilChanged()
            .flatMapLatest { hideVideoSongs ->
                database
                    .events()
                    .map { events -> events.filter { !hideVideoSongs || !it.song.song.isVideo } }
            }.shareIn(viewModelScope, SharingStarted.Lazily, replay = 1)

    // Owner 2026-12-15: a song known to be unavailable is not listed (a download still plays, so it stays); the period's
    // figures still count its listens ([listenedEvents]), they happened.
    private val shownEvents =
        combine(listenedEvents, iad1tya.echo.music.utils.UnavailableSongs.ids) { events, hidden ->
            iad1tya.echo.music.utils.UnavailableSongs.hideUnavailableBy(events, hidden) { it.song }
        }.withoutNotRecommended { hides(it.song) }
            .shareIn(viewModelScope, SharingStarted.Lazily, replay = 1)

    val events =
        shownEvents
                    .map { events ->
                        events
                            .groupBy {
                                val date = it.event.timestamp.toLocalDate()
                                val daysAgo = ChronoUnit.DAYS.between(date, today).toInt()
                                when {
                                    daysAgo == 0 -> DateAgo.Today
                                    daysAgo == 1 -> DateAgo.Yesterday
                                    date >= thisMonday -> DateAgo.ThisWeek
                                    date >= lastMonday -> DateAgo.LastWeek
                                    else -> DateAgo.Other(date.withDayOfMonth(1))
                                }
                            }.toSortedMap(
                                compareBy { dateAgo ->
                                    when (dateAgo) {
                                        DateAgo.Today -> 0L
                                        DateAgo.Yesterday -> 1L
                                        DateAgo.ThisWeek -> 2L
                                        DateAgo.LastWeek -> 3L
                                        is DateAgo.Other -> ChronoUnit.DAYS.between(dateAgo.date, today)
                                    }
                                },
                            ).mapValues { entry ->
                                entry.value.distinctBy { it.song.id }
                            }
                    }
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyMap())

    // Owner 2026-12-12 («apartados de historial por día, semana, mes y año… estadístico, no solo una simple lista»).
    val period = MutableStateFlow(HistoryPeriod.DAY)
    val periodOffset = MutableStateFlow(0)
    /** True only while the period panel is drawn (new design, local history): otherwise nothing below is computed. */
    val periodActive = MutableStateFlow(false)

    /** The period's listens by day, newest day first, each song once a day. */
    val periodDays: StateFlow<List<Pair<LocalDate, List<EventWithSong>>>> =
        combine(shownEvents, period, periodOffset, periodActive) { events, p, offset, active ->
            if (!active) return@combine emptyList()
            val range = historyPeriodRange(p, offset, LocalDate.now())
            events.filter { it.event.timestamp in range }
                .groupBy { it.event.timestamp.toLocalDate() }
                .map { (day, list) -> day to list.distinctBy { it.song.id } }
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /**
     * The period's figures, from the same [ListeningStats] as Estadísticas. Recomputed when the period changes or a listen is
     * added or removed ([MusicDatabase.statsEventCount]), never on a timer; nothing leaves the phone.
     */
    val periodSummary: StateFlow<ListeningStats.Summary?> =
        combine(
            period,
            periodOffset,
            periodActive,
            database.statsEventCount(),
            // The songs Historial lists (videos left out when the user hides them), so the figures count what the list shows.
            listenedEvents.map { events -> events.mapTo(HashSet()) { it.song.id } }.distinctUntilChanged(),
        ) { p, offset, active, _, shownIds -> Triple(p, offset, shownIds.takeIf { active }) }
            .mapLatest { (p, offset, shownIds) ->
                if (shownIds == null) return@mapLatest null
                withContext(Dispatchers.IO) {
                    try {
                        val today = LocalDate.now()
                        val range = historyPeriodRange(p, offset, today)
                        val from = ListeningStats.storedMillis(range.start)
                        val to = ListeningStats.storedMillis(range.endExclusive)
                        val (plays, songs) = statsInput(
                            database.statsPlaysInRange(from, to),
                            database.statsSongsInRange(from, to),
                            database.statsSongArtistsInRange(from, to),
                            iad1tya.echo.music.dislike.NotRecommended.live.value,
                        )
                        ListeningStats.summarize(range = range, plays = plays.filter { it.songId in shownIds }, songs = songs, today = today)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // The class name only (rule 4).
                        Timber.w("History period summary failed: %s", e.javaClass.simpleName)
                        null
                    }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        fetchRemoteHistory()
    }

    fun fetchRemoteHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            remoteHistorySettled.value = false
            YouTube.musicHistory().onSuccess {
                remoteHistory.value = it
            }.onFailure {
                reportException(it)
            }
            remoteHistorySettled.value = true
        }
    }
}

sealed class DateAgo {
    data object Today : DateAgo()

    data object Yesterday : DateAgo()

    data object ThisWeek : DateAgo()

    data object LastWeek : DateAgo()

    class Other(
        val date: LocalDate,
    ) : DateAgo() {
        override fun equals(other: Any?): Boolean {
            if (other is Other) return date == other.date
            return super.equals(other)
        }

        override fun hashCode(): Int = date.hashCode()
    }
}
