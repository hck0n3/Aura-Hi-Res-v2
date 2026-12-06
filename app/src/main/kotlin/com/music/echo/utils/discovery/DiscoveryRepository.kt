package iad1tya.echo.music.utils.discovery

import android.content.Context
import android.content.pm.PackageManager
import android.telephony.TelephonyManager
import com.music.innertube.YouTube
import com.music.innertube.models.PlaylistItem
import iad1tya.echo.music.constants.ContentCountryKey
import iad1tya.echo.music.constants.SYSTEM_DEFAULT
import iad1tya.echo.music.spotify.Spotify
import iad1tya.echo.music.spotify.SpotifyArtistInfo
import iad1tya.echo.music.spotify.SpotifyAuth
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.systemRegionCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.File
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * The network side of the discovery shelves (owner 2026-12-03): public Apple Music and Spotify pages, read with no account and no
 * token except Spotify search and the artist overview, which use an anonymous token, never the user's session ([anonymousRead]). Every
 * call runs on IO, never throws (null = «hide the shelf»), and is BOUNDED and CACHED:
 *  · country charts and the week's releases: once a day per country, kept on disk (`filesDir/discovery`), so a cold start the
 *    same day costs no request;
 *  · Spotify's category grid: once a day per language, on disk;
 *  · a category's playlists, a playlist's songs, an artist's overview: once per session, in memory (bounded LRU, cleared under
 *    memory pressure: [trimMemory]).
 * Logs carry counts and HTTP codes only — never a title, an artist, a playlist name or a URL with its query (AGENTS rule 4).
 */
object DiscoveryRepository {

    private const val TAG = "Discovery"

    /** Spotify's «Listas de éxitos» category (read from its grid on 2026-12-03; the id is the same in every country and language). */
    private const val SPOTIFY_CHARTS_CATEGORY = "0JQ5DAudkNjCgYMM0TZXDw"

    /** Songs and albums kept of the country charts. */
    const val CHART_SONGS = 25
    const val CHART_ALBUMS = 15

    /** Apple ids looked up for the week's releases: one iTunes request (its documented limit is 200 ids). */
    private const val NEW_PAGE_IDS = 150

    /** Session caches, least recently used dropped first: category shelves, playlist pages and artist overviews kept at most. */
    private const val SHELVES_CACHED = 32
    private const val PLAYLISTS_CACHED = 16
    private const val ARTISTS_CACHED = 64

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val json = Json { ignoreUnknownKeys = true }

    private fun get(url: String, language: String? = null): String? = try {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", DESKTOP_UA)
            .apply { if (language != null) header("Accept-Language", language) }
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Timber.tag(TAG).w("GET %s -> HTTP %d", request.url.host, response.code)
                null
            } else {
                response.body?.string()
            }
        }
    } catch (e: Exception) {
        Timber.tag(TAG).w("GET %s failed: %s", runCatching { java.net.URI(url).host }.getOrNull(), e.javaClass.simpleName)
        null
    }

    // ── Country and language ───────────────────────────────────────────────────────────────────────────────────────

    /**
     * Ajustes ▸ Contenido ▸ «País de contenido» when the user picked one, else where the device is ([CountryDetection]): its mobile
     * network, its SIM, the internet connection's country ([internetCountry]), the system region (not the forced UI language). Lowercase.
     */
    suspend fun contentCountry(context: Context): String = withContext(Dispatchers.IO) {
        val configured = runCatching { context.dataStore.data.first()[ContentCountryKey] }.getOrNull()
        // «Predeterminado del sistema» is stored as SYSTEM_DEFAULT (ContentSettings); "system" is the row's own default.
        val explicit = configured.takeUnless { it.isNullOrBlank() || it == "system" || it == SYSTEM_DEFAULT }
        CountryDetection.resolve(DeviceCountrySources(context.applicationContext, explicit))
    }

    /** No location permission: the network and SIM countries need none, and are read only on a device with telephony. */
    private class DeviceCountrySources(private val context: Context, private val explicit: String?) : CountryDetection.Sources {
        private val telephony by lazy {
            runCatching {
                if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
                    context.getSystemService(TelephonyManager::class.java)
                } else {
                    null
                }
            }.getOrNull()
        }

        override fun explicit() = explicit
        override fun network() = runCatching { telephony?.networkCountryIso }.getOrNull()
        override fun sim() = runCatching { telephony?.simCountryIso }.getOrNull()
        override suspend fun internet() = internetCountry(context)
        override fun locale() = systemRegionCode()
    }

    /** How long the internet connection's country is reused (memory and `filesDir/discovery`) before it is asked again. */
    private const val INTERNET_COUNTRY_TTL_MS = 12 * 60 * 60 * 1000L

    /** After a failed ask, how long the internet connection's country is not asked again (the last one known is used meanwhile). */
    private const val INTERNET_COUNTRY_RETRY_MS = 5 * 60 * 1000L

    @Serializable
    private data class InternetCountry(val country: String, val atMs: Long)

    @Volatile
    private var internetMemory: CountryDetection.InternetMemory? = null
    private val internetCountryMutex = Mutex()

    /**
     * Bounded at 5 s once connected: the blocking call is not stopped by a cancelled coroutine, so it must end on its own. OkHttp's
     * callTimeout does not cut a DNS lookup in progress, so with no working internet it can take longer; a failure then keeps the
     * last known country.
     */
    private val noRedirectClient by lazy {
        client.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /**
     * The country of the internet connection, for a device with no mobile network or SIM (a tablet on Wi-Fi): the Apple Music
     * storefront `music.apple.com/` redirects to by IP, read without following it (no body, nothing of the user sent). At most one
     * request per [INTERNET_COUNTRY_TTL_MS]; when it fails, the last country known however old ([CountryDetection.InternetMemory]),
     * not asked again for [INTERNET_COUNTRY_RETRY_MS]; null only when none was ever known.
     */
    private suspend fun internetCountry(context: Context): String? {
        internetCountryMutex.withLock {
            val now = System.currentTimeMillis()
            val file = cacheFile(context, "internet_country.json")
            val memory = internetMemory
                ?: runCatching { json.decodeFromString(InternetCountry.serializer(), file.readText()) }.getOrNull()
                    ?.let { CountryDetection.InternetMemory(CountryDetection.normalize(it.country), it.atMs) }
                ?: CountryDetection.InternetMemory()
            if (!CountryDetection.shouldAsk(memory, now, INTERNET_COUNTRY_TTL_MS, INTERNET_COUNTRY_RETRY_MS)) {
                internetMemory = memory
                return memory.country
            }
            val next = CountryDetection.afterAsk(memory, appleStorefront(), now)
            internetMemory = next
            if (next.failedAtMs == null && next.country != null) {
                runCatching { file.writeText(json.encodeToString(InternetCountry.serializer(), InternetCountry(next.country, next.seenAtMs))) }
            }
            return next.country
        }
    }

    private fun appleStorefront(): String? = try {
        val request = Request.Builder().url("https://music.apple.com/").header("User-Agent", DESKTOP_UA).build()
        noRedirectClient.newCall(request).execute().use { response ->
            CountryDetection.appleStorefront(response.header("Location"))
                .also { if (it == null) Timber.tag(TAG).w("COUNTRY storefront -> HTTP %d", response.code) }
        }
    } catch (e: Exception) {
        Timber.tag(TAG).w("COUNTRY storefront failed: %s", e.javaClass.simpleName)
        null
    }

    /** The app's language for Spotify's localized titles («Latina», «Décadas»). */
    fun appLanguage(): String = Locale.getDefault().language.ifBlank { "en" }

    // ── Daily disk cache ───────────────────────────────────────────────────────────────────────────────────────────

    /** One day's answer: [day] (ISO date) and [key] (country or language) must both match for it to be reused. */
    @Serializable
    data class Daily<T>(val day: String, val key: String, val value: T)

    private fun cacheFile(context: Context, name: String) = File(File(context.filesDir, "discovery").apply { mkdirs() }, name)

    private fun <T> readDaily(context: Context, name: String, key: String, today: LocalDate, serializer: KSerializer<T>): T? = runCatching {
        val file = cacheFile(context, name)
        if (!file.isFile) return@runCatching null
        val cached = json.decodeFromString(Daily.serializer(serializer), file.readText())
        cached.value.takeIf { cached.day == today.toString() && cached.key == key }
    }.getOrNull()

    private fun <T> writeDaily(context: Context, name: String, key: String, today: LocalDate, serializer: KSerializer<T>, value: T) {
        runCatching { cacheFile(context, name).writeText(json.encodeToString(Daily.serializer(serializer), Daily(today.toString(), key, value))) }
    }

    // ── 1. «Lo más escuchado en tu país» ───────────────────────────────────────────────────────────────────────────

    @Serializable
    data class ChartSong(
        val title: String,
        val artist: String,
        val durationMs: Int,
        val artworkUrl: String?,
    )

    @Serializable
    data class ChartAlbum(val title: String, val artist: String, val artworkUrl: String?)

    @Serializable
    data class CountryCharts(val songs: List<ChartSong>, val albums: List<ChartAlbum>)

    private val chartsMutex = Mutex()

    /**
     * Today's top of [country]: Apple Music's chart page (songs with their length, and albums) merged with Spotify's «Top 50» of
     * the country when Spotify lists one; the Apple charts feed the Sugerencias tab already reads when the page fails. At most four
     * requests a day: Apple's page, Spotify's charts page and the Top 50 itself (or the feed instead of Apple's page).
     */
    suspend fun countryCharts(context: Context, country: String, today: LocalDate = LocalDate.now()): CountryCharts? =
        withContext(Dispatchers.IO) {
            chartsMutex.withLock {
                readDaily(context, "charts.json", country, today, CountryCharts.serializer())?.let { return@withContext it }
                val apple = get("https://music.apple.com/$country/new/top-charts")?.let(DiscoveryParsers::appleItems).orEmpty()
                var appleSongs = apple.filter { it.kind == DiscoveryParsers.AppleKind.SONG }
                    .map { ChartSong(it.title, it.subtitle, it.durationMs, it.artworkUrl) }
                if (appleSongs.isEmpty()) {
                    appleSongs = runCatching {
                        iad1tya.echo.music.ui.screens.search.suggestions.AppleMusicScraper.fetchTopSongs(country)
                    }.getOrDefault(emptyList()).map { ChartSong(it.title, it.artist, 0, it.thumbnailUrl) }
                }
                val albums = apple.filter { it.kind == DiscoveryParsers.AppleKind.ALBUM }
                    .map { ChartAlbum(it.title, it.subtitle, it.artworkUrl) }
                    .take(CHART_ALBUMS)
                val spotifySongs = spotifyTop50(country)
                val songs = DiscoveryRules.mergeCharts(
                    listOf(appleSongs, spotifySongs),
                    keyOf = { DiscoveryRules.songKey(it.title, it.artist) },
                    limit = CHART_SONGS,
                )
                Timber.tag(TAG).i(
                    "CHARTS apple_songs=%d spotify_songs=%d albums=%d shown=%d",
                    appleSongs.size, spotifySongs.size, albums.size, songs.size,
                )
                if (songs.isEmpty() && albums.isEmpty()) return@withContext null
                CountryCharts(songs, albums).also { writeDaily(context, "charts.json", country, today, CountryCharts.serializer(), it) }
            }
        }

    private fun spotifyTop50(country: String): List<ChartSong> {
        val englishName = Locale("", country.uppercase(Locale.ROOT)).getDisplayCountry(Locale.ENGLISH).takeIf { it.isNotBlank() }
        val shelves = get("https://open.spotify.com/genre/$SPOTIFY_CHARTS_CATEGORY", language = "en")
            ?.let(DiscoveryParsers::spotifyCategoryShelves).orEmpty()
        val top50 = DiscoveryRules.localTop50(shelves, englishName) ?: return emptyList()
        val playlist = embedPlaylistBlocking(top50.id) ?: return emptyList()
        return playlist.tracks.map { t ->
            ChartSong(t.title, t.artists.joinToString(", "), t.durationMs, null)
        }
    }

    // ── 2. «Lanzamientos de la semana» ─────────────────────────────────────────────────────────────────────────────

    @Serializable
    data class Release(
        val appleId: String,
        val isAlbum: Boolean,
        val title: String,
        val artist: String,
        val genre: String?,
        val releaseDate: String?,
        val artworkUrl: String?,
        val durationMs: Int,
    ) {
        fun toEntry() = DiscoveryParsers.ItunesEntry(
            appleId, isAlbum, title, artist, genre,
            releaseDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }, artworkUrl, durationMs,
        )
    }

    private val releasesMutex = Mutex()

    /**
     * The albums and songs of Apple Music's «Nuevo» page for [country] with their release date and genre (one iTunes lookup for
     * all of them, genres in English so they compare with the phone's genre cache). Two requests a day; not ranked here.
     */
    suspend fun weekReleases(context: Context, country: String, today: LocalDate = LocalDate.now()): List<DiscoveryParsers.ItunesEntry>? =
        withContext(Dispatchers.IO) {
            releasesMutex.withLock {
                readDaily(context, "releases.json", country, today, ListSerializer(Release.serializer()))?.let { cached ->
                    return@withContext cached.map { it.toEntry() }
                }
                val ids = get("https://music.apple.com/$country/new")?.let(DiscoveryParsers::appleItems).orEmpty()
                    .filter { (it.kind == DiscoveryParsers.AppleKind.ALBUM || it.kind == DiscoveryParsers.AppleKind.SONG) && it.appleId.all(Char::isDigit) }
                    .map { it.appleId }
                    .distinct()
                    .take(NEW_PAGE_IDS)
                if (ids.isEmpty()) return@withContext null
                val body = get("https://itunes.apple.com/lookup?id=${ids.joinToString(",")}&country=$country&lang=en_us")
                    ?: return@withContext null
                val order = ids.withIndex().associate { it.value to it.index }
                val entries = DiscoveryParsers.itunesEntries(body).sortedBy { order[it.appleId] ?: Int.MAX_VALUE }
                Timber.tag(TAG).i("RELEASES ids=%d entries=%d", ids.size, entries.size)
                if (entries.isEmpty()) return@withContext null
                writeDaily(
                    context, "releases.json", country, today, ListSerializer(Release.serializer()),
                    entries.map { Release(it.appleId, it.isAlbum, it.title, it.artist, it.genre, it.releaseDate?.toString(), it.artworkUrl, it.durationMs) },
                )
                entries
            }
        }

    // ── 2b. «Lanzamientos por género» (Novedades) ──────────────────────────────────────────────────────────────────

    /**
     * Apple Music's «Browse by Genre» room, linked from its «Nuevo» page (read on 2026-12-03: the same id in the «us» and «mx»
     * storefronts). Its tiles are the genres' own pages (Apple curators), each with a «New Releases» and a «Best New Songs» shelf.
     */
    private const val APPLE_GENRE_ROOM = "6456176470"

    /** The English shelf titles of a genre's page, asked with `l=en-US` so they are the same in every storefront (2026-12-03). */
    private const val GENRE_NEW_ALBUMS_SHELF = "New Releases"
    private const val GENRE_NEW_SONGS_SHELF = "Best New Songs"

    @Serializable
    private data class CachedGenre(val curatorId: String, val title: String, val label: String? = null)

    /** One album or song of a genre's page. */
    @Serializable
    data class GenreItem(val appleId: String, val title: String, val artist: String, val artworkUrl: String?, val durationMs: Int = 0)

    @Serializable
    data class GenreReleases(val albums: List<GenreItem>, val songs: List<GenreItem>)

    private val genresMutex = Mutex()

    /**
     * Apple Music's genres for [country], in Apple's order: English names (compared with the user's genres) and, shown, the names
     * in the app's language. One request a day per country and language (two when the app is not in English), on disk; when only
     * the localized read fails, English is shown and nothing is cached, so the next load asks again.
     */
    suspend fun appleGenres(context: Context, country: String, today: LocalDate = LocalDate.now()): List<DiscoveryParsers.AppleGenre>? =
        withContext(Dispatchers.IO) {
            genresMutex.withLock {
                val language = appLanguage()
                val key = "$country|$language"
                readDaily(context, "genres.json", key, today, ListSerializer(CachedGenre.serializer()))?.let { cached ->
                    return@withContext cached.map { DiscoveryParsers.AppleGenre(it.curatorId, it.title, it.label ?: it.title) }
                }
                val english = get("https://music.apple.com/$country/room/$APPLE_GENRE_ROOM?l=en-US")?.let(DiscoveryParsers::appleGenres).orEmpty()
                if (english.isEmpty()) {
                    Timber.tag(TAG).i("GENRES count=0")
                    return@withContext null
                }
                val local = if (language == "en") {
                    english
                } else {
                    get("https://music.apple.com/$country/room/$APPLE_GENRE_ROOM?l=$language")?.let(DiscoveryParsers::appleGenres).orEmpty()
                }
                val genres = DiscoveryParsers.labelled(english, local)
                Timber.tag(TAG).i("GENRES count=%d localized=%d", genres.size, local.size)
                if (local.isNotEmpty()) {
                    writeDaily(
                        context, "genres.json", key, today, ListSerializer(CachedGenre.serializer()),
                        genres.map { CachedGenre(it.curatorId, it.title, it.label) },
                    )
                }
                genres
            }
        }

    /**
     * The «New Releases» (albums) and «Best New Songs» of one genre's page ([curatorId]) for [country]: one request a day per
     * country and genre, on disk (`genre_<id>.json`); asked only for the genre the user opened. Null = nothing to show.
     */
    suspend fun genreReleases(context: Context, country: String, curatorId: String, today: LocalDate = LocalDate.now()): GenreReleases? =
        withContext(Dispatchers.IO) {
            if (!curatorId.all(Char::isDigit)) return@withContext null
            genresMutex.withLock {
                val file = "genre_$curatorId.json"
                readDaily(context, file, country, today, GenreReleases.serializer())?.let { return@withContext it }
                val html = get("https://music.apple.com/$country/curator/$curatorId?l=en-US") ?: return@withContext null
                fun shelf(title: String) = DiscoveryParsers.appleShelf(html, title)
                    .map { GenreItem(it.appleId, it.title, it.subtitle, it.artworkUrl, it.durationMs) }
                val albums = shelf(GENRE_NEW_ALBUMS_SHELF).filter { it.appleId.all(Char::isDigit) }
                val songs = shelf(GENRE_NEW_SONGS_SHELF).filter { it.appleId.all(Char::isDigit) }
                Timber.tag(TAG).i("GENRE releases albums=%d songs=%d", albums.size, songs.size)
                if (albums.isEmpty() && songs.isEmpty()) return@withContext null
                GenreReleases(albums, songs).also { writeDaily(context, file, country, today, GenreReleases.serializer(), it) }
            }
        }

    // ── Genre and mood tiles: their own artwork (owner 2026-12-04, «Como Apple Music») ─────────────────────────────

    /** Apple Music's rooms «Browse by Genre», «Decades» and «Moods and Activities», linked from its «Nuevo» page (read 2026-12-04). */
    private val APPLE_ART_ROOMS = listOf(APPLE_GENRE_ROOM, "6456176471", "6456176472")

    /** YouTube category pages read at once for their first playlist's cover. */
    private const val YOUTUBE_ART_READS = 2

    /** How long a room Apple did not answer waits before it is asked again the same day (chosen in review, not measured). */
    private const val APPLE_ART_RETRY_MS = 15 * 60 * 1000L

    private val categoryArtMutex = Mutex()

    /** Apple's artworks by English name ([GenreTileArt.normalize]d); [complete] = every room was read today. */
    data class AppleCategoryArt(val art: Map<String, String>, val complete: Boolean)

    /** Today's reading of Apple's rooms for [country]: what [roomsRead] gave, and when the rooms not read may be asked again. */
    private class AppleArtDay(val day: String, val country: String, val art: Map<String, String>, val roomsRead: Set<String>, val retryAtMs: Long)

    /** Today's Apple artworks in memory, so a tile asks no disk. */
    @Volatile
    private var categoryArtMemory: AppleArtDay? = null

    /**
     * An Apple room page: its HTML; "" when Apple has no such page in that store (HTTP 404: read, with no artwork, so the tiles
     * may use their own pages); null when it was not read (no network, another HTTP error).
     */
    private fun appleRoomPage(url: String): String? = try {
        val request = Request.Builder().url(url).header("User-Agent", DESKTOP_UA).build()
        client.newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> response.body?.string()
                response.code == 404 -> ""
                else -> {
                    Timber.tag(TAG).w("GET %s -> HTTP %d", request.url.host, response.code)
                    null
                }
            }
        }
    } catch (e: Exception) {
        Timber.tag(TAG).w("GET %s failed: %s", runCatching { java.net.URI(url).host }.getOrNull(), e.javaClass.simpleName)
        null
    }

    /**
     * The artwork of each of Apple Music's genre, decade and mood pages for [country]: three requests a day per country, kept on
     * disk (`category_art.json`) only when all three were read. A room Apple did not answer is asked again after
     * [APPLE_ART_RETRY_MS], and until then the day is not [AppleCategoryArt.complete].
     */
    suspend fun appleCategoryArt(
        context: Context,
        country: String,
        today: LocalDate = LocalDate.now(),
        nowMs: Long = System.currentTimeMillis(),
    ): AppleCategoryArt = withContext(Dispatchers.IO) {
        categoryArtMutex.withLock {
            val day = today.toString()
            val serializer = MapSerializer(String.serializer(), String.serializer())
            val known = categoryArtMemory?.takeIf { it.day == day && it.country == country }
                ?: readDaily(context, "category_art.json", country, today, serializer)?.let { AppleArtDay(day, country, it, APPLE_ART_ROOMS.toSet(), 0L) }
            val state = if (known == null || (known.roomsRead.size < APPLE_ART_ROOMS.size && nowMs >= known.retryAtMs)) {
                val art = LinkedHashMap(known?.art.orEmpty())
                val read = known?.roomsRead.orEmpty().toMutableSet()
                for (room in APPLE_ART_ROOMS) {
                    if (room in read) continue
                    val html = appleRoomPage("https://music.apple.com/$country/room/$room?l=en-US") ?: continue
                    DiscoveryParsers.appleCuratorArt(html).forEach { (title, url) -> art.putIfAbsent(GenreTileArt.normalize(title), url) }
                    read += room
                }
                Timber.tag(TAG).i("CATEGORY_ART rooms=%d/%d art=%d", read.size, APPLE_ART_ROOMS.size, art.size)
                if (read.size == APPLE_ART_ROOMS.size) writeDaily(context, "category_art.json", country, today, serializer, art)
                AppleArtDay(day, country, art, read, nowMs + APPLE_ART_RETRY_MS)
            } else {
                known
            }
            categoryArtMemory = state
            AppleCategoryArt(state.art, state.roomsRead.size == APPLE_ART_ROOMS.size)
        }
    }

    // ── Inside a genre / mood: Apple Music's lists of the same page (owner 2026-12-06, G1) ─────────────────────────

    private val curatorsMutex = Mutex()

    /** Today's page ids of Apple's rooms for [country]: what [roomsRead] gave, and when the rooms not read may be asked again. */
    private class AppleCuratorsDay(val day: String, val country: String, val ids: Map<String, String>, val roomsRead: Set<String>, val retryAtMs: Long)

    @Volatile
    private var curatorsMemory: AppleCuratorsDay? = null

    /**
     * The page id of each of Apple Music's genre, decade and mood pages for [country], by English name ([GenreTileArt.normalize]d),
     * read from the rooms [appleCategoryArt] reads: three requests a day per country, asked only when a genre / mood page is opened,
     * kept on disk (`category_curators.json`) only when all three were read. A room Apple did not answer is asked again after
     * [APPLE_ART_RETRY_MS]. Null = none known.
     */
    suspend fun appleCurators(
        context: Context,
        country: String,
        today: LocalDate = LocalDate.now(),
        nowMs: Long = System.currentTimeMillis(),
    ): Map<String, String>? = withContext(Dispatchers.IO) {
        curatorsMutex.withLock {
            val day = today.toString()
            val serializer = MapSerializer(String.serializer(), String.serializer())
            val known = curatorsMemory?.takeIf { it.day == day && it.country == country }
                ?: readDaily(context, "category_curators.json", country, today, serializer)?.let { AppleCuratorsDay(day, country, it, APPLE_ART_ROOMS.toSet(), 0L) }
            val state = if (known == null || (known.roomsRead.size < APPLE_ART_ROOMS.size && nowMs >= known.retryAtMs)) {
                val ids = LinkedHashMap(known?.ids.orEmpty())
                val read = known?.roomsRead.orEmpty().toMutableSet()
                for (room in APPLE_ART_ROOMS) {
                    if (room in read) continue
                    val html = appleRoomPage("https://music.apple.com/$country/room/$room?l=en-US") ?: continue
                    DiscoveryParsers.appleGenres(html).forEach { ids.putIfAbsent(GenreTileArt.normalize(it.title), it.curatorId) }
                    read += room
                }
                Timber.tag(TAG).i("CURATORS rooms=%d/%d pages=%d", read.size, APPLE_ART_ROOMS.size, ids.size)
                if (read.size == APPLE_ART_ROOMS.size) writeDaily(context, "category_curators.json", country, today, serializer, ids)
                AppleCuratorsDay(day, country, ids, read, nowMs + APPLE_ART_RETRY_MS)
            } else {
                known
            }
            curatorsMemory = state
            state.ids.takeIf { it.isNotEmpty() }
        }
    }

    /** One editorial playlist of an Apple Music genre, decade or mood page. */
    @Serializable
    data class CuratorPlaylist(val appleId: String, val title: String, val artworkUrl: String?)

    private val curatorListsMutex = Mutex()

    /**
     * The editorial playlists of one Apple Music genre, decade or mood page ([curatorId]) for [country], in page order, named in the
     * app's language when Apple has it: one request a day per country, language and page, on disk (`curator_lists_<id>.json`); asked
     * only for the page the user opened. Null = nothing to show.
     */
    suspend fun curatorPlaylists(context: Context, country: String, curatorId: String, today: LocalDate = LocalDate.now()): List<CuratorPlaylist>? =
        withContext(Dispatchers.IO) {
            if (!curatorId.all(Char::isDigit)) return@withContext null
            curatorListsMutex.withLock {
                val language = appLanguage()
                val key = "$country|$language"
                val file = "curator_lists_$curatorId.json"
                val serializer = ListSerializer(CuratorPlaylist.serializer())
                readDaily(context, file, key, today, serializer)?.let { return@withContext it }
                val html = get("https://music.apple.com/$country/curator/$curatorId?l=$language") ?: return@withContext null
                val playlists = DiscoveryParsers.appleItems(html)
                    .filter { it.kind == DiscoveryParsers.AppleKind.PLAYLIST }
                    .map { CuratorPlaylist(it.appleId, it.title, it.artworkUrl) }
                Timber.tag(TAG).i("CURATOR playlists=%d", playlists.size)
                if (playlists.isEmpty()) return@withContext null
                playlists.also { writeDaily(context, file, key, today, serializer, it) }
            }
        }

    private val youtubeArtMutex = Mutex()
    private val youtubeArtGate = Semaphore(YOUTUBE_ART_READS)

    /** Today's covers of YouTube category pages (`browseId|params` → URL, "" = the page has no playlist), as on disk. */
    @Volatile
    private var youtubeArtMemory: Daily<Map<String, String>>? = null

    /** Category pages asked in this process (`day|browseId|params`): one request per page and day at most, even when it failed. */
    private val youtubeArtAsked = ConcurrentHashMap.newKeySet<String>()

    /** What a read of a category page ended in, for the tiles waiting on it: its cover, or [Retry] when the reading tile went away. */
    private sealed interface YoutubeArtOutcome {
        data class Done(val url: String?) : YoutubeArtOutcome
        data object Retry : YoutubeArtOutcome
    }

    /** The category pages being read now (`day|browseId|params`): a second tile of the same page waits for that read. */
    private val youtubeArtInFlight = ConcurrentHashMap<String, CompletableDeferred<YoutubeArtOutcome>>()

    private fun youtubeArtKey(browseId: String, params: String?) = "$browseId|${params.orEmpty()}"

    /** Today's covers of YouTube category pages for the app's language, from memory or disk. Call under [youtubeArtMutex]. */
    private fun youtubeArtToday(context: Context, today: LocalDate): Map<String, String> {
        val language = appLanguage()
        youtubeArtMemory?.takeIf { it.day == today.toString() && it.key == language }?.let { return it.value }
        val disk = readDaily(context, "category_art_yt.json", language, today, MapSerializer(String.serializer(), String.serializer())).orEmpty()
        youtubeArtMemory = Daily(today.toString(), language, disk)
        return disk
    }

    /**
     * The cover of the first playlist of a YouTube Music genre / mood page — the page its tile opens — for a tile Apple has no
     * artwork for: one request a day per page (in the app's language), [YOUTUBE_ART_READS] at once, kept on disk
     * (`category_art_yt.json`). A tile of a page being read waits for that read; when the reading tile goes away first, the page
     * may be asked again. Null = none.
     */
    private suspend fun youtubeCategoryArt(context: Context, browseId: String, params: String?, today: LocalDate): String? {
        val key = youtubeArtKey(browseId, params)
        val asked = "$today|$key"
        youtubeArtMutex.withLock { youtubeArtToday(context, today)[key] }?.let { return it.ifEmpty { null } }
        val mine = CompletableDeferred<YoutubeArtOutcome>()
        val running = youtubeArtInFlight.putIfAbsent(asked, mine)
        if (running != null) {
            return when (val outcome = running.await()) {
                is YoutubeArtOutcome.Done -> outcome.url
                // The reading tile went away: this one reads the page itself.
                YoutubeArtOutcome.Retry -> youtubeCategoryArt(context, browseId, params, today)
            }
        }
        if (!youtubeArtAsked.add(asked)) {
            // A read that ended between the memory look above and putIfAbsent has already stored its cover.
            val stored = youtubeArtMutex.withLock { youtubeArtToday(context, today)[key] }?.ifEmpty { null }
            youtubeArtInFlight.remove(asked, mine)
            mine.complete(YoutubeArtOutcome.Done(stored))
            return stored
        }
        val url = try {
            readYoutubeCategoryArt(context, key, browseId, params, today)
        } catch (e: Throwable) {
            if (e is CancellationException) youtubeArtAsked.remove(asked)
            youtubeArtInFlight.remove(asked, mine)
            mine.complete(if (e is CancellationException) YoutubeArtOutcome.Retry else YoutubeArtOutcome.Done(null))
            throw e
        }
        youtubeArtInFlight.remove(asked, mine)
        mine.complete(YoutubeArtOutcome.Done(url))
        return url
    }

    /** One read of a category page for [youtubeCategoryArt]: its first playlist's cover, kept for the day. */
    private suspend fun readYoutubeCategoryArt(context: Context, key: String, browseId: String, params: String?, today: LocalDate): String? {
        val page = youtubeArtGate.withPermit { YouTube.browse(browseId, params) }.getOrNull()
        currentCoroutineContext().ensureActive()
        if (page == null) {
            Timber.tag(TAG).w("CATEGORY_ART youtube page failed")
            return null
        }
        val cover = page.items.asSequence().flatMap { it.items }.filterIsInstance<PlaylistItem>().firstNotNullOfOrNull { it.thumbnail }
        youtubeArtMutex.withLock {
            val updated = youtubeArtToday(context, today) + (key to cover.orEmpty())
            youtubeArtMemory = Daily(today.toString(), appLanguage(), updated)
            writeDaily(context, "category_art_yt.json", appLanguage(), today, MapSerializer(String.serializer(), String.serializer()), updated)
        }
        return cover
    }

    /** What a genre / mood tile shows now from memory only (no disk, no network): its first frame, before [categoryTileArt]. */
    fun peekCategoryTileArt(label: String, browseId: String, params: String?, today: LocalDate = LocalDate.now()): String? {
        categoryArtMemory?.takeIf { it.day == today.toString() }?.art?.let { GenreTileArt.appleMatch(label, it) }?.let { return it }
        return youtubeArtMemory?.takeIf { it.day == today.toString() && it.key == appLanguage() }?.value?.get(youtubeArtKey(browseId, params))
            ?.ifEmpty { null }
    }

    /**
     * The artwork of the YouTube Music genre / mood tile [label] (its page: [browseId], [params]): Apple Music's own artwork for that
     * genre, mood or decade ([GenreTileArt.appleMatch]); else the cover of the first playlist of the tile's page. Asked by a tile when
     * it is shown. The tile's own page is asked only once every Apple room was read today (Apple not answering = no request per
     * tile). Null = no artwork.
     */
    suspend fun categoryTileArt(context: Context, label: String, browseId: String, params: String?, today: LocalDate = LocalDate.now()): String? =
        withContext(Dispatchers.IO) {
            val apple = appleCategoryArt(context, contentCountry(context), today)
            GenreTileArt.appleMatch(label, apple.art) ?: if (apple.complete) youtubeCategoryArt(context, browseId, params, today) else null
        }

    // ── 3 and 5. Spotify categories and their playlists ────────────────────────────────────────────────────────────

    @Serializable
    private data class CachedCategory(val id: String, val title: String, val imageUrl: String?, val color: String?)

    private val gridMutex = Mutex()

    /** Spotify's «Explorar todo» grid in the app's language (one request a day), music categories only. */
    suspend fun spotifyCategories(context: Context, today: LocalDate = LocalDate.now()): List<DiscoveryParsers.SpotifyCategory>? =
        withContext(Dispatchers.IO) {
            gridMutex.withLock {
                val language = appLanguage()
                readDaily(context, "categories.json", language, today, ListSerializer(CachedCategory.serializer()))?.let { cached ->
                    return@withContext cached.map { DiscoveryParsers.SpotifyCategory(it.id, it.title, it.imageUrl, it.color) }
                }
                val grid = get("https://open.spotify.com/search", language)?.let(DiscoveryParsers::spotifyCategories).orEmpty()
                val music = DiscoveryRules.musicCategories(grid)
                Timber.tag(TAG).i("CATEGORIES lang=%s grid=%d music=%d", language, grid.size, music.size)
                if (music.isEmpty()) return@withContext null
                writeDaily(context, "categories.json", language, today, ListSerializer(CachedCategory.serializer()), music.map { CachedCategory(it.id, it.title, it.imageUrl, it.color) })
                music
            }
        }

    private val shelvesCache = SessionLruCache<String, List<DiscoveryParsers.SpotifyShelf>>(SHELVES_CACHED)

    /** The playlist shelves of one category, in the app's language. One request per category and session. */
    suspend fun categoryShelves(categoryId: String): List<DiscoveryParsers.SpotifyShelf>? = withContext(Dispatchers.IO) {
        shelvesCache[categoryId]?.let { return@withContext it }
        val shelves = get("https://open.spotify.com/genre/$categoryId", appLanguage())
            ?.let(DiscoveryParsers::spotifyCategoryShelves).orEmpty()
        Timber.tag(TAG).i("CATEGORY shelves=%d playlists=%d", shelves.size, shelves.sumOf { it.playlists.size })
        shelves.takeIf { it.isNotEmpty() }?.also { shelvesCache[categoryId] = it }
    }

    private val embedCache = SessionLruCache<String, DiscoveryParsers.SpotifyEmbedPlaylist>(PLAYLISTS_CACHED)

    private fun embedPlaylistBlocking(playlistId: String): DiscoveryParsers.SpotifyEmbedPlaylist? {
        embedCache[playlistId]?.let { return it }
        val playlist = get("https://open.spotify.com/embed/playlist/$playlistId")?.let(DiscoveryParsers::spotifyEmbedPlaylist)
        return playlist?.takeIf { it.tracks.isNotEmpty() }?.also { embedCache[playlistId] = it }
    }

    /** A Spotify playlist's songs from its public embed page (no token). One request per playlist and session. */
    suspend fun embedPlaylist(playlistId: String): DiscoveryParsers.SpotifyEmbedPlaylist? =
        withContext(Dispatchers.IO) { embedPlaylistBlocking(playlistId) }

    // ── 4 and 7. Artists: related artists and monthly listeners ────────────────────────────────────────────────────

    /** What Spotify says of one of the user's artists; [found] false = Spotify has no artist of that name. */
    data class ArtistFacts(
        val found: Boolean,
        val spotifyId: String? = null,
        val monthlyListeners: Long? = null,
        val related: List<DiscoveryParsers.RelatedArtist> = emptyList(),
    )

    private val artistCache = SessionLruCache<String, ArtistFacts>(ARTISTS_CACHED)

    /** Memory pressure (`App.onTrimMemory`): the session caches go; the daily disk caches stay. */
    fun trimMemory() {
        shelvesCache.clear()
        embedCache.clear()
        artistCache.clear()
    }

    /** The anonymous web-player token of [anonymousRead]; minted again only when a read with it fails. */
    @Volatile
    private var anonymousToken: String? = null
    private val anonymousMutex = Mutex()

    /**
     * [read] with an ANONYMOUS Spotify token only — never the user's Spotify session, even when one is connected (owner 2026-12-03,
     * privacy: the names of the user's artists must not be tied to their account). The token in memory first; when there is none or
     * the read fails, a fresh anonymous one and one more try. Null when it still fails. Cancellation is passed on.
     */
    internal suspend fun <T> anonymousRead(read: suspend () -> Result<T>): T? {
        val held = anonymousToken
        if (held != null) {
            val first = withContext(Spotify.TokenOverride(held)) { read() }
            first.getOrNull()?.let { return it }
            currentCoroutineContext().ensureActive()
            // Only an expired/refused token (401) is worth a new one; a rate limit, a rotated hash or the network would just add
            // two more requests to Spotify's token endpoint while it is already refusing.
            if ((first.exceptionOrNull() as? Spotify.SpotifyException)?.statusCode != 401) return null
        }
        val fresh = anonymousMutex.withLock {
            anonymousToken?.takeIf { it != held }
                ?: SpotifyAuth.fetchAnonymousAccessToken().getOrNull()?.accessToken?.takeIf { it.isNotBlank() }
                    ?.also { anonymousToken = it }
        }
        currentCoroutineContext().ensureActive()
        if (fresh == null) return null
        return withContext(Spotify.TokenOverride(fresh)) { read() }.getOrNull()
    }

    /**
     * Spotify's overview of the artist named [artistName] (only that name leaves the phone): one search and one `queryArtistOverview`
     * with an anonymous token ([anonymousRead]), never the user's session. Once per artist and session; null when Spotify did not
     * answer (tried again next session).
     */
    @Suppress("UNUSED_PARAMETER")
    suspend fun artistFacts(context: Context, artistName: String): ArtistFacts? = withContext(Dispatchers.IO) {
        val key = DiscoveryRules.fold(artistName)
        if (key.isEmpty()) return@withContext ArtistFacts(found = false)
        artistCache[key]?.let { return@withContext it }
        try {
            val found = anonymousRead { Spotify.search(artistName, types = listOf("artist"), limit = 5) }
                ?: return@withContext null
            val id = SpotifyArtistInfo.pickArtistId(found.artists?.items.orEmpty(), artistName)
            val facts = if (id == null) {
                ArtistFacts(found = false)
            } else {
                val union = anonymousRead { Spotify.artistOverview(id) } ?: return@withContext null
                ArtistFacts(
                    found = true,
                    spotifyId = id,
                    monthlyListeners = DiscoveryParsers.spotifyMonthlyListeners(union),
                    related = DiscoveryParsers.spotifyRelatedArtists(union),
                )
            }
            artistCache[key] = facts
            facts
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).w("ARTIST facts failed: %s", e.javaClass.simpleName)
            null
        }
    }
}
