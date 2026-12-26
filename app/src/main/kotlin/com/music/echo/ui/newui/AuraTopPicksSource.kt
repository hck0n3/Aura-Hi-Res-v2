package iad1tya.echo.music.ui.newui

import android.content.Context
import android.os.SystemClock
import androidx.annotation.MainThread
import com.music.innertube.YouTube
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ArtistPage
import com.music.innertube.pages.BrowseResult
import iad1tya.echo.music.canvas.AppleMusicArtistBackgroundProvider
import iad1tya.echo.music.canvas.CanvasArtwork
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.dislike.DislikeMatch
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.dislike.DislikeStoreEntryPoint
import iad1tya.echo.music.utils.ArtistPageCache
import iad1tya.echo.music.viewmodels.ArtistCompletedData
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.Queue
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.reco.AiMusic
import iad1tya.echo.music.reco.SuggestionFit
import iad1tya.echo.music.reco.SuggestionTaste
import iad1tya.echo.music.reco.TasteMixPlanner
import iad1tya.echo.music.reco.TasteProfile
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import iad1tya.echo.music.utils.NetworkState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.util.Locale
import kotlin.random.Random

/*
 * Registry row 1054 (owner 2026-12-09, approved: «las funciones de ese carrusel deben ser idénticas, y su información, así como lo
 * hace BitChord»): the cards of BitChord's «Top Picks for You» row that Aura's lacked — a mood, «artist & similar artists» (two),
 * a featured artist, YouTube's New Release Mix and a discovery station — built from YouTube Music through Aura's own InnerTube
 * calls, and the queue each one starts when tapped.
 *
 * What it costs: the user's top artists are read from the database (no request); three artist pages are asked for, in
 * parallel, off the main thread, once a day (kept in memory), and again a few spaced times that day while the row came back
 * without any of these cards (row 1621); the mixes are the ones Inicio's feed already holds. A mood needs nothing until it is tapped. Every queue is fetched only on a tap. Inicio asks for the row only with data
 * saver, Performance mode and offline all off ([iad1tya.echo.music.ui.newui.AuraHomeScreen]); otherwise the row stays as it was.
 * A failure leaves the card out, silently. Nothing here is logged.
 *
 * Adapted from kushagrasinghx/BitChord (GPL-3.0): shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/TopPicks.kt and
 * shared/src/commonMain/kotlin/com/music/bitchord/data/model/TopPicks.kt.
 */

/**
 * Apple Music's seven «Find Your Mood» moods, the ones BitChord's Mood for You card is drawn from, each with its YouTube Music
 * mood category ([params], the same id in every interface language) and the words that steer it to a shelf of that category.
 */
internal enum class AuraTopPickMood(val params: String, val shelfWords: List<String> = emptyList()) {
    ENERGY(ENERGIZE),
    RELAX(CHILL_CATEGORY, listOf("unwind", "peaceful", "relaxing", "laidback")),
    FEELING_BLUE(SAD, listOf("sad", "feeling sad", "melanchol", "lonely", "tristeza", "bajón")),
    FEEL_GOOD(FEEL_GOOD_CATEGORY),
    FOCUS(FOCUS_CATEGORY),
    HEARTBREAK(SAD, listOf("heartbreak", "breakup", "break-up", "broken", "heartache", "desamor", "ruptura")),
    LOVE(ROMANCE),
}

// YouTube Music's mood categories, by id (BitChord's).
private const val CHILL_CATEGORY = "ggMPOg1uX1JOQWZFeDByc2Jm"
private const val ENERGIZE = "ggMPOg1uX2lRZUZiMnNrQnJW"
private const val FEEL_GOOD_CATEGORY = "ggMPOg1uXzZQbDB5eThLRTQ3"
private const val FOCUS_CATEGORY = "ggMPOg1uX0NvNGNhWThMYWRh"
private const val ROMANCE = "ggMPOg1uX1JCQnB2QXVYVEIz"
private const val SAD = "ggMPOg1uX3NISTh4UmtWcFgz"
private const val MOOD_CATEGORY_BROWSE_ID = "FEmusic_moods_and_genres_category"

/** An artist of the row: their channel, name, YouTube Music photo, audience line and the page's two queues. */
internal class AuraTopPickArtist(
    val id: String,
    val name: String,
    val photo: String,
    val audience: String?,
    val radio: WatchEndpoint?,
    val shuffle: WatchEndpoint?,
    /** Row 1054 (review): the titles the artist's own page vouches for — its songs and its own releases — to prove an Apple artist by. */
    val catalogue: List<String> = emptyList(),
)

/** One card BitChord's row has beyond Aura's release, station and song cards. [key] is the card's LazyRow key. */
internal sealed class AuraTopPickExtra(val key: String) {
    /** Where Aura's own station card (the hero's list) sits among them: BitChord's personal station. */
    object Station : AuraTopPickExtra("top_pick_station")

    class Mood(val mood: AuraTopPickMood, val hints: List<String>) : AuraTopPickExtra("top_pick_mood")

    /** The artist in a big circle and up to two of the artists their fans also play; plays the artist's radio. */
    class Similar(val artist: AuraTopPickArtist, val images: List<String>) : AuraTopPickExtra("top_pick_similar_${artist.id}")

    /** The artist's photo across the card, their motion background over it; plays the artist's shuffle. */
    class Featured(val artist: AuraTopPickArtist) : AuraTopPickExtra("top_pick_featured_${artist.id}")

    /** YouTube's New Release Mix, as Inicio's feed holds it. */
    class NewReleaseMix(val mix: PlaylistItem) : AuraTopPickExtra("top_pick_new_release_mix")

    /**
     * YouTube's Discover Mix ([mix]) or, without one, the top artist's radio with what was already heard and the artist themself
     * left out at play time ([seedArtistId], their channel: compared by id, never by name — «Eve» is not «Steve Lacy»).
     */
    class Discovery(val endpoint: WatchEndpoint, val mix: PlaylistItem?, val seedArtistId: String?) : AuraTopPickExtra("top_pick_discovery")
}

internal object AuraTopPicksSource {
    private val loading = Mutex()
    private val _row = MutableStateFlow<List<AuraTopPickExtra>?>(null)

    /** The app's context, kept by [load] for what a mood's queue reads on its tap (the stored taste knowledge). */
    @Volatile
    private var appContext: Context? = null

    /** The row's cards after Aura's release card, in their order ([AuraTopPickExtra.Station] among them); null = not built. */
    val row: StateFlow<List<AuraTopPickExtra>?> = _row.asStateFlow()

    // Written only under [loading].
    @Volatile private var day: LocalDate? = null
    @Volatile private var fullDay: LocalDate? = null
    @Volatile private var tries = 0
    @Volatile private var lastTryAt = 0L

    /**
     * Row 1621 (owner 2026-12-18, «Renovar a diario y reintentar»): builds the row once a day — a new calendar day builds it
     * again even when the app stayed open — and, while what came back has none of the cards ([auraTopPicksHasCards]: a failure,
     * no artist page, no mix), tries again after each of [AURA_TOP_PICKS_RETRY_GAPS_MS], then gives up until the next day.
     * Nothing while offline. Runs while Inicio is in view ([AuraHomeScreen] cancels it when Inicio leaves); a call waits for one
     * still finishing, and returns at once when the day's row has its cards or its tries are spent. [mixes] gives Inicio's feed
     * mixes as they are at each try. A thinner row never replaces one with cards.
     */
    suspend fun load(context: Context, database: MusicDatabase, mixes: () -> List<YTItem>) {
        appContext = context.applicationContext
        loading.withLock {
            while (true) {
                val today = LocalDate.now()
                if (today != day) {
                    day = today
                    tries = 0
                }
                if (fullDay == today) return
                val wait = auraTopPicksWaitMs(tries, SystemClock.elapsedRealtime() - lastTryAt) ?: return
                delay(wait)
                // Nothing while offline: the next return to Inicio tries again.
                if (!NetworkState.online.value) return
                val feedMixes = mixes()
                val built = try {
                    withContext(Dispatchers.IO) { build(context, database, feedMixes, java.time.LocalDateTime.now().hour) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null // Silent: counts as a try without cards.
                }
                tries++
                lastTryAt = SystemClock.elapsedRealtime()
                val full = auraTopPicksHasCards(built)
                if (built != null && (full || !auraTopPicksHasCards(_row.value))) _row.value = built
                if (full) fullDay = today
            }
        }
    }

    /**
     * The longest a card's tap waits for its queue: the same upper bound as a tap on a music video (`MUSIC_VIDEO_SWITCH_WAIT_MS`,
     * ArtistMusicVideosUi.kt) and as MusicService's own seed bound (15 s, PlayerConnection), so the wait never outlives the tap.
     * Not a measured time.
     */
    private const val TAP_WAIT_MS = 15_000L

    /** The tap whose queue is being fetched. Taps come on the main thread only. */
    private var pendingTap: Job? = null

    /**
     * What the player was doing at a card's tap: the queue generation (moves on a new queue only) and the song and its place in
     * the queue (move on a resume into another song, a skip or a tap on another song of the queue). Read on the main thread.
     */
    data class TapMoment(val generation: Int, val mediaId: String?, val index: Int)

    /**
     * Re-review of row 1054: a card's tap fetches its queue (a mood takes a few requests) on [scope], the app's, so leaving Inicio
     * does not drop it, and plays it on the main thread. A newer tap cancels the pending one: the last card tapped wins and two
     * queues never race. The fetch gives up after [TAP_WAIT_MS]. What the user did meanwhile wins: when the [moment] moved — a
     * new queue anywhere (MusicService.queueGeneration, bumped by every playQueue, as the smart mix checks in
     * AuraLocalPlaylistScreen), or another song or place in the queue (a skip, a tap on a queue song) — the late queue is
     * dropped. While this device controls another one ([remote], RemotePlayback.active), playQueue sends
     * the queue there and returns before queueGeneration moves, so nothing here could see what the user chose there meanwhile:
     * as the smart mix, no late queue then — none is fetched when it is active at the tap, and one that arrives while it is
     * active is dropped.
     */
    @MainThread
    fun tap(scope: CoroutineScope, remote: () -> Boolean, moment: () -> TapMoment, fetch: suspend () -> Queue?, play: (Queue) -> Unit) {
        pendingTap?.cancel()
        pendingTap = null
        if (remote()) return
        val momentAtTap = moment()
        pendingTap = scope.launch(Dispatchers.Main) {
            val queue = withTimeoutOrNull(TAP_WAIT_MS) { fetch() } ?: return@launch
            if (!remote() && moment() == momentAtTap) play(queue)
        }
    }

    /** The ids of the feed mixes the row took, so Inicio's mixes shelf does not repeat them (row 928). */
    fun mixIds(row: List<AuraTopPickExtra>?): Set<String> = row.orEmpty().mapNotNullTo(HashSet()) {
        when (it) {
            is AuraTopPickExtra.NewReleaseMix -> it.mix.id
            is AuraTopPickExtra.Discovery -> it.mix?.id
            else -> null
        }
    }

    /** How many artists get a page fetched, and how far down the user's chart they are drawn from (BitChord's). */
    private const val ARTISTS = 3
    private const val ARTIST_POOL = 10
    private const val RELATED_CANDIDATES = 4
    private const val TOP_ARTISTS_WINDOW_MS = 28L * 24 * 60 * 60 * 1000

    private suspend fun build(context: Context, database: MusicDatabase, mixes: List<YTItem>, hour: Int): List<AuraTopPickExtra> = coroutineScope {
        val since = System.currentTimeMillis() - TOP_ARTISTS_WINDOW_MS
        // Owner 2026-12-17: an artist with «No recomendar» is never suggested here — not as a card, not among «Fans también escuchan».
        val disliked = runCatching { DislikeStoreEntryPoint.get(context).snapshot() }.getOrDefault(DislikeStore.Disliked())
        val chart = runCatching { database.mostPlayedArtists(since, limit = ARTIST_POOL).first() }.getOrNull().orEmpty()
            .map { it.artist }
            .filter { it.id.startsWith("UC") && it.name.isNotBlank() && !it.name.equals("Various Artists", ignoreCase = true) }
            .filter { it.id !in disliked.artists }
        val ranked = weightedSample(chart, ARTISTS)
        val pages = ranked.map { artist -> async { keptPage(context, artist.id) ?: runCatching { YouTube.artist(artist.id).getOrNull() }.getOrNull() } }.awaitAll()
        val artists = ranked.zip(pages).mapNotNull { (entity, page) -> page?.let { entity to it } }
            .distinctBy { (entity, _) -> auraTopPickNameKey(entity.name) }
        val found = findMixes(mixes)
        buildList {
            add(AuraTopPickExtra.Station)
            add(AuraTopPickExtra.Mood(moodFor(hour), regionHints()))
            artists.getOrNull(0)?.let { (entity, page) -> andSimilar(entity.id, entity.name, entity.thumbnailUrl, page, disliked) }?.let(::add)
            artists.getOrNull(1)?.let { (entity, page) -> featured(entity.id, entity.name, entity.thumbnailUrl, page) }?.let(::add)
            found[Mix.NEW_RELEASE]?.let { add(AuraTopPickExtra.NewReleaseMix(it)) }
            artists.getOrNull(2)?.let { (entity, page) -> andSimilar(entity.id, entity.name, entity.thumbnailUrl, page, disliked) }?.let(::add)
            discovery(found, artists.firstOrNull()?.let { (entity, page) -> entity.id to page })?.let(::add)
        }.shuffled()
    }

    /**
     * Row 1054 (review): the artist page Aura already keeps on disk ([ArtistPageCache], saved by the artist page and Inicio's
     * other readers), when it is younger than the artist page's own refresh age ([ArtistCompletedData.CHECK_EVERY_MS], a day);
     * null = ask YouTube.
     */
    private suspend fun keptPage(context: Context, artistId: String): ArtistPage? {
        val savedAt = runCatching { ArtistPageCache.savedAt(context, artistId) }.getOrNull() ?: return null
        if (System.currentTimeMillis() - savedAt !in 0 until ArtistCompletedData.CHECK_EVERY_MS) return null
        return runCatching { ArtistPageCache.load(context, artistId) }.getOrNull()
    }

    /** [count] of [ranked] at random, the higher one sits the likelier (BitChord's `weightedSample`). Pure but for the dice. */
    private fun <T> weightedSample(ranked: List<T>, count: Int): List<T> {
        val pool = ranked.withIndex().toMutableList()
        val picked = mutableListOf<T>()
        while (picked.size < count && pool.isNotEmpty()) {
            val weights = pool.map { (ranked.size - it.index).toDouble() }
            var roll = Random.nextDouble() * weights.sum()
            val index = weights.indexOfFirst { roll -= it; roll <= 0 }.coerceAtLeast(0)
            picked += pool.removeAt(index).value
        }
        return picked
    }

    private fun artistOf(id: String, name: String, dbPhoto: String?, page: ArtistPage): AuraTopPickArtist? {
        val photo = page.artist.thumbnail?.takeIf { it.isNotBlank() } ?: dbPhoto?.takeIf { it.isNotBlank() } ?: return null
        return AuraTopPickArtist(
            id = id,
            name = page.artist.title.ifBlank { name },
            photo = photo,
            audience = page.monthlyListenerText?.takeIf { it.isNotBlank() } ?: page.subscriberCountText?.takeIf { it.isNotBlank() },
            radio = page.artist.radioEndpoint,
            shuffle = page.artist.shuffleEndpoint,
            catalogue = catalogueOf(page),
        )
    }

    /**
     * The titles the artist's page vouches for: its own shelves' songs and releases, never a guest shelf («Aparece en», «Featured
     * on») — row 1039's [ArtistExtraSources.ownTitlesOf]. Pure.
     */
    private fun catalogueOf(page: ArtistPage): List<String> = ArtistExtraSources.ownTitlesOf(page.sections).distinct()

    /**
     * Row 1054 (review): the featured artist's motion background, only from the Apple artist proven to be them — same name and
     * row 1039's homonym rule against [AuraTopPickArtist.catalogue] ([ArtistExtraSources.sameArtistCatalog]: two titles in common,
     * or one when either side has three or fewer); a homonym gets none, and the card keeps its photo. Asked once the card has
     * been in view at rest; failures are silent.
     */
    suspend fun featuredMotion(artist: AuraTopPickArtist, storefront: String): CanvasArtwork? = withContext(Dispatchers.IO) {
        val url = try {
            // Row 1039's homonym rule: two titles in common, or one when either side has three or fewer; nothing to compare, no video.
            if (artist.catalogue.isEmpty()) {
                null
            } else {
                AppleMusicArtistBackgroundProvider.getVerifiedByArtist(artist.id, artist.name, storefront) { appleTitles ->
                    ArtistExtraSources.sameArtistCatalog(appleTitles, artist.catalogue)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (url.isNullOrBlank()) null else CanvasArtwork(artist = artist.name, animated = url, videoUrl = url)
    }

    /** Row 2305: the day's artist's page, once read, so coming back to Inicio does not ask for it again. */
    @Volatile
    private var dayArtist: AuraTopPickArtist? = null

    /**
     * Row 2305 (owner 2026-12-26): the motion background of «Tu sonido de hoy»'s artist, proven to be them as the featured card's
     * ([featuredMotion]: a homonym's is never shown); null when there is none, or their page cannot be read. Failures are silent.
     */
    suspend fun dayArtistMotion(context: Context, id: String, name: String, photo: String, storefront: String): CanvasArtwork? {
        if (!id.startsWith("UC")) return null
        val artist = dayArtist?.takeIf { it.id == id } ?: withContext(Dispatchers.IO) {
            val page = keptPage(context, id) ?: runCatching { YouTube.artist(id).getOrNull() }
                .onFailure { if (it is CancellationException) throw it }.getOrNull()
            page?.let { artistOf(id, name, photo, it) }
        } ?: return null
        dayArtist = artist
        return featuredMotion(artist, storefront)
    }

    /** No photo or no radio, no card: the big circle is the card (BitChord's `andSimilar`). */
    private fun andSimilar(id: String, name: String, dbPhoto: String?, page: ArtistPage, disliked: DislikeStore.Disliked): AuraTopPickExtra? {
        val artist = artistOf(id, name, dbPhoto, page) ?: return null
        if (artist.radio == null) return null
        val own = auraTopPickNameKey(artist.name)
        // The page's «Fans might also like»: the first shelf made only of artists.
        val related = page.sections
            .firstOrNull { section -> section.items.isNotEmpty() && section.items.all { it is ArtistItem } }
            ?.items.orEmpty()
            .filterIsInstance<ArtistItem>()
            .filter { it.id != id && auraTopPickNameKey(it.title).let { key -> key.isNotEmpty() && key != own } }
            .filterNot { DislikeMatch.byDislikedArtist(disliked, it) }
            .distinctBy { auraTopPickNameKey(it.title) }
            .take(RELATED_CANDIDATES)
            .mapNotNull { it.thumbnail?.takeIf { url -> url.isNotBlank() } }
            .filter { it != artist.photo }
            .distinct()
            .take(2)
        return AuraTopPickExtra.Similar(artist, listOf(artist.photo) + related)
    }

    private fun featured(id: String, name: String, dbPhoto: String?, page: ArtistPage): AuraTopPickExtra? {
        val artist = artistOf(id, name, dbPhoto, page) ?: return null
        if (artist.shuffle == null && artist.radio == null) return null
        return AuraTopPickExtra.Featured(artist)
    }

    private fun discovery(found: Map<Mix, PlaylistItem>, seed: Pair<String, ArtistPage>?): AuraTopPickExtra? {
        found[Mix.DISCOVER]?.let { mix ->
            return AuraTopPickExtra.Discovery(mix.playEndpoint ?: WatchEndpoint(playlistId = mix.id), mix, seedArtistId = null)
        }
        // No Discover Mix: the top artist's radio, with what was heard and the artist left out at play time.
        val (id, page) = seed ?: return null
        val radio = page.artist.radioEndpoint ?: return null
        return AuraTopPickExtra.Discovery(radio, mix = null, seedArtistId = id)
    }

    private enum class Mix { DISCOVER, NEW_RELEASE }

    /** The account's mixes are `RDTMAK…` lists; which is which only their (English) titles say, as in BitChord. */
    private fun findMixes(items: List<YTItem>): Map<Mix, PlaylistItem> {
        val found = mutableMapOf<Mix, PlaylistItem>()
        items.filterIsInstance<PlaylistItem>()
            .filter { it.id.removePrefix("VL").startsWith("RDTMAK") }
            .forEach { item ->
                val title = item.title.lowercase(Locale.ROOT)
                val kind = when {
                    "discover" in title -> Mix.DISCOVER
                    "new release" in title -> Mix.NEW_RELEASE
                    else -> null
                }
                if (kind != null) found.putIfAbsent(kind, item)
            }
        return found
    }

    /** A mood at random, leaning on the hour (BitChord's `moodFor`). */
    private fun moodFor(hour: Int): AuraTopPickMood {
        val suited = when (hour) {
            in 5..8 -> listOf(AuraTopPickMood.ENERGY, AuraTopPickMood.FEEL_GOOD, AuraTopPickMood.FOCUS)
            in 9..11 -> listOf(AuraTopPickMood.FOCUS, AuraTopPickMood.FEEL_GOOD, AuraTopPickMood.ENERGY)
            in 12..16 -> listOf(AuraTopPickMood.FEEL_GOOD, AuraTopPickMood.FOCUS, AuraTopPickMood.ENERGY, AuraTopPickMood.RELAX)
            in 17..19 -> listOf(AuraTopPickMood.ENERGY, AuraTopPickMood.FEEL_GOOD, AuraTopPickMood.RELAX)
            in 20..22 -> listOf(AuraTopPickMood.LOVE, AuraTopPickMood.RELAX, AuraTopPickMood.HEARTBREAK, AuraTopPickMood.FEEL_GOOD)
            else -> listOf(AuraTopPickMood.RELAX, AuraTopPickMood.FEELING_BLUE, AuraTopPickMood.HEARTBREAK, AuraTopPickMood.LOVE)
        }
        return if (Random.nextFloat() < 0.7f) suited.random() else AuraTopPickMood.entries.random()
    }

    /** Words that steer a mood toward the listener's own scene (BitChord's `regionHints`). */
    private fun regionHints(): List<String> = when (Locale.getDefault().country) {
        "IN" -> listOf("bollywood", "indian", "hindi", "punjabi", "desi")
        "PK" -> listOf("pakistani", "urdu", "punjabi")
        "KR" -> listOf("k-pop", "korean")
        "JP" -> listOf("j-pop", "japanese")
        "BR" -> listOf("brazil", "sertanejo", "funk")
        "MX", "ES", "AR", "CO", "CL", "PE" -> listOf("latin", "latino", "reggaeton")
        else -> emptyList()
    }

    // ---- The queue a card starts, fetched only on its tap ----------------------------------------------------------------

    private const val MOOD_PLAYLISTS = 3
    private const val MOOD_QUEUE = 60
    private const val MIN_FILTERED_QUEUE = 12

    /**
     * The queue behind [pick] (never [AuraTopPickExtra.Station], which is Aura's own list): a radio, a shuffle or a mix as YouTube
     * gives it; a discovery station without what was already heard; a mood's own playlists mixed by taste ([auraMoodStation]). Null when there is
     * nothing to play (a failure included): the tap then does nothing.
     */
    suspend fun queue(pick: AuraTopPickExtra, title: String, database: MusicDatabase): Queue? = withContext(Dispatchers.IO) {
        try {
            when (pick) {
                AuraTopPickExtra.Station -> null
                is AuraTopPickExtra.Similar -> pick.artist.radio?.let { YouTubeQueue(it, automaticRadio = true) }
                is AuraTopPickExtra.Featured -> (pick.artist.shuffle ?: pick.artist.radio)?.let { YouTubeQueue(it) }
                is AuraTopPickExtra.NewReleaseMix -> YouTubeQueue(pick.mix.playEndpoint ?: WatchEndpoint(playlistId = pick.mix.id))
                is AuraTopPickExtra.Discovery -> discoveryQueue(pick, title, database)
                is AuraTopPickExtra.Mood -> moodQueue(pick, title, database)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /** «No me gusta» / «No recomendar» (the song, its artists, its album) never plays from a mood or «Descubrimiento». */
    private suspend fun withoutDisliked(songs: List<SongItem>): List<SongItem> {
        val disliked = appContext?.let { runCatching { DislikeStoreEntryPoint.get(it).snapshot() }.getOrNull() } ?: return songs
        return songs.filterNot { song ->
            DislikeMatch.isDisliked(disliked, song.id, song.artists.map { it.id }, song.album?.id, song.title, song.artists.firstOrNull()?.name)
        }
    }

    private suspend fun discoveryQueue(pick: AuraTopPickExtra.Discovery, title: String, database: MusicDatabase): Queue? {
        val songs = withoutAiMusic(withoutDisliked(runCatching { YouTube.next(pick.endpoint).getOrNull()?.items }.getOrNull().orEmpty()))
        if (songs.isEmpty()) return null
        val heard = runCatching { database.getSongsByIds(songs.map { it.id }) }.getOrNull().orEmpty()
            .filter { it.song.totalPlayTime > 0 }.mapTo(HashSet()) { it.id }
        val seed = pick.seedArtistId
        val kept = songs.filter { song ->
            song.id !in heard && (seed == null || song.artists.none { it.id == seed })
        }
        val station = if (kept.size >= MIN_FILTERED_QUEUE) kept.shuffled() else songs.shuffled()
        return ListQueue(title = title, items = station.distinctBy { it.id }.map { it.toMediaItem() })
    }

    /** Row 2140: a station Aura builds has no AI-generated music. */
    private suspend fun withoutAiMusic(songs: List<SongItem>): List<SongItem> {
        val context = appContext ?: return songs
        return AiMusic.without(context, songs, "station", AiMusic.SILENT_WAIT_MS, keepIfNothingLeft = true) { AiMusic.track(it) }
    }

    private suspend fun moodQueue(pick: AuraTopPickExtra.Mood, title: String, database: MusicDatabase): Queue? = coroutineScope {
        val mood = pick.mood
        val shelves = runCatching { YouTube.browse(MOOD_CATEGORY_BROWSE_ID, mood.params).getOrNull()?.items }.getOrNull().orEmpty()
        fun playlists(shelf: BrowseResult.Item) = shelf.items.filterIsInstance<PlaylistItem>()
        val candidates = shelves.filter { playlists(it).isNotEmpty() }
        fun score(shelf: BrowseResult.Item): Int {
            val name = shelf.title.orEmpty().lowercase(Locale.ROOT)
            return 2 * mood.shelfWords.count { it in name } + pick.hints.count { it.isNotBlank() && it in name }
        }
        val best = candidates.maxOfOrNull(::score) ?: return@coroutineScope null
        // With no scene in common, any shelf of the mood will do.
        val shelf = candidates.filter { score(it) == best }.random()
        val chosen = playlists(shelf).take(6).shuffled().take(MOOD_PLAYLISTS)
        val found: List<SongItem> = chosen.map { item ->
            async {
                runCatching { YouTube.next(WatchEndpoint(playlistId = item.id.removePrefix("VL"))).getOrNull()?.items }.getOrNull().orEmpty()
            }
        }.awaitAll().flatten().distinctBy { it.id }.let { withoutAiMusic(withoutDisliked(it)) }
        val fitting = tasteFitting(found, database)
        val songs = auraMoodStation(if (fitting.size >= MIN_FILTERED_QUEUE) fitting else found, TasteProfile.home, MOOD_QUEUE)
        if (songs.isEmpty()) null else ListQueue(title = title, items = songs.map { it.toMediaItem() })
    }

    /**
     * The songs of a mood that keep the language(s) and faith of the user's taste, as Inicio's «Para ti» judges a song with no seed
     * (rows 1430 and 1434: stored knowledge and two bounded database reads, no network). Unknown is never held against a song;
     * a failed read keeps them all.
     */
    private suspend fun tasteFitting(songs: List<SongItem>, database: MusicDatabase): List<SongItem> {
        val context = appContext ?: return songs
        return try {
            val fit = SuggestionFit.languageAndFaith(SuggestionTaste.read(context, database).taste)
            songs.filter { song -> SuggestionFit.fits(fit, SuggestionFit.Entry(song.title, song.artists.map { it.name }, song.album?.name)) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            songs
        }
    }
}

/**
 * Row 1621: the waits between the day's tries while the row comes back without cards — three retries, a minute, five and fifteen
 * after the try before. Not measured: the owner asked for «a few spaced retries».
 */
internal val AURA_TOP_PICKS_RETRY_GAPS_MS = longArrayOf(60_000L, 5 * 60_000L, 15 * 60_000L)

/** Row 1621: how long to wait before the day's try number [tries] (0 = the first, at once); null = the day's tries are spent. Pure. */
internal fun auraTopPicksWaitMs(tries: Int, sinceLastTryMs: Long): Long? = when {
    tries <= 0 -> 0L
    tries > AURA_TOP_PICKS_RETRY_GAPS_MS.size -> null
    else -> (AURA_TOP_PICKS_RETRY_GAPS_MS[tries - 1] - sinceLastTryMs.coerceAtLeast(0L)).coerceAtLeast(0L)
}

/** Row 1621: the row has at least one card beyond Aura's station and the mood (an artist, a mix or the discovery station). Pure. */
internal fun auraTopPicksHasCards(row: List<AuraTopPickExtra>?): Boolean = row.orEmpty().any {
    it is AuraTopPickExtra.Similar || it is AuraTopPickExtra.Featured || it is AuraTopPickExtra.NewReleaseMix || it is AuraTopPickExtra.Discovery
}

/**
 * Row 2182: at most [size] songs of a mood in the order of [taste], by the rules of «Mezcla de tu gusto» ([TasteMixPlanner]): his
 * artists are likelier, one song in five is any of the mood, the same artist is spaced and no two taps are the same. Pure.
 */
internal fun auraMoodStation(songs: List<SongItem>, taste: TasteProfile?, size: Int, random: Random = Random): List<SongItem> {
    val byId = songs.associateBy { it.id }
    val candidates = songs.map { song ->
        val names = song.artists.map { it.name }
        TasteMixPlanner.Candidate(
            id = song.id,
            title = song.title,
            artist = names.firstOrNull(),
            affinity = taste?.let { it.scoreNames(names, song.title) - it.softPenalty(song.id, song.artists.map { a -> a.id }, names) } ?: 0.0,
            liked = false,
            playTimeMs = 0L,
        )
    }
    return TasteMixPlanner.plan(candidates, memory = emptyMap(), size = size, random = random).picks.mapNotNull { byId[it.id] }
}

/** A name as compared when telling one artist from another (case and spacing aside). Pure. */
internal fun auraTopPickNameKey(name: String): String = name.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
