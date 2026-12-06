package iad1tya.echo.music.utils

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.music.innertube.YouTube
import com.music.innertube.models.ArtistItem
import com.music.innertube.pages.ArtistPage
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.constants.ShowMonthlyListenersKey
import iad1tya.echo.music.playback.NetworkStreamQuality
import iad1tya.echo.music.spotify.Spotify
import iad1tya.echo.music.spotify.models.SpotifyArtist
import iad1tya.echo.music.ui.screens.artist.ArtistDiscography
import iad1tya.echo.music.utils.discovery.DiscoveryParsers
import iad1tya.echo.music.utils.discovery.DiscoveryRepository
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Row ROWNE1 (owner 2026-12-06): «Siempre abajo de los nombres de los artistas quiero saber sus oyentes mensuales», and when YouTube
 * has none, «busca los de Spotify o los de Apple, y si en ninguno de esos se encuentra, pues allí no pongas nada».
 *
 * One answer per artist id, in this order:
 *  (a) the card's own line when YouTube wrote the MONTHLY audience there ([youTubeMonthlyCount]; a subscriber count is never taken);
 *  (b) YouTube's monthly audience asked for: the artist page header ([ArtistPage.monthlyListenerText]) of the copy already on the
 *      phone; else an artist search for the name (≈3 KB, without the user's account), its hit with this id; else ONE
 *      `YouTube.artist` download (≈18 KB), kept in [ArtistPageCache] for the artist page, at most [MAX_PAGES_PER_DAY_ON_MOBILE] a
 *      day on mobile data (once they are used up, the artist is not asked again, search included, until the next day). Only a
 *      wording [youTubeMonthlyCount] knows counts: an unknown one goes on to Spotify, never a guessed number;
 *  (c) Spotify's monthly listeners with the anonymous token ([DiscoveryRepository.anonymousRead], no login), only when the artist
 *      is Spotify's TOP hit and its only one of that exact name ([spotifyArtistFor]); on IO, one at a time and outside the two
 *      YouTube lookups; every Spotify read stops for [SPOTIFY_PAUSE_MS] after a refusal (429, or a read still waiting after
 *      [SPOTIFY_READ_TIMEOUT_MS]), a token failure or [SPOTIFY_FAILURES_TO_PAUSE] failures in a row;
 *  (d) Apple Music: no source in the app gives a listener count, so nothing is asked;
 *  (e) nothing: no line.
 * Answers are kept 7 days in `filesDir/[FILE]` (at most [MAX_ENTRIES]); «YouTube has none» is kept the same way, so a Spotify that
 * fails never brings the YouTube download back. A lookup with no answer waits [RETRY_AFTER_MS] (kept on disk too). Lookups run only
 * for cards on screen (after [LOOKUP_DELAY_MS], so a fling asks nothing), two at a time, never offline, never with «Oyentes
 * mensuales» off, and not on mobile data with «Ahorro de datos» on (row 992's rule). Nothing is logged.
 */
object ArtistMonthlyListeners {
    /**
     * [youTube]: YouTube's count as it wrote it («489 M»); [spotify]: Spotify's; both null with [spotifyPending] false = neither has
     * one. [spotifyPending]: YouTube has none and Spotify is still to answer, asked with [spotifyName].
     */
    @Serializable
    data class Known(
        val youTube: String? = null,
        val spotify: Long? = null,
        val at: Long = 0L,
        val spotifyPending: Boolean = false,
        val spotifyName: String? = null,
    )

    /** Everything kept in [FILE]. */
    @Serializable
    private data class Stored(
        val known: Map<String, Known> = emptyMap(),
        val retryAt: Map<String, Long> = emptyMap(),
        val spotifyPausedUntil: Long = 0L,
        val pageDay: Long = 0L,
        val pagesThatDay: Int = 0,
    )

    private const val FILE = "artist_monthly_listeners.json"
    const val KEEP_MS = 7L * 24 * 60 * 60 * 1000
    const val MAX_ENTRIES = 1000
    const val MAX_PARALLEL = 2
    /** A card must stay on screen this long before it asks. */
    const val LOOKUP_DELAY_MS = 600L
    /** A lookup that got no answer (network, refusal, the day's downloads used up) is not repeated for this long. */
    const val RETRY_AFTER_MS = 20L * 60 * 1000
    /** New artist-page downloads for this line on mobile data, per day; none counted on Wi-Fi. */
    const val MAX_PAGES_PER_DAY_ON_MOBILE = 40
    const val SPOTIFY_PAUSE_MS = 30L * 60 * 1000
    const val SPOTIFY_FAILURES_TO_PAUSE = 3
    private const val MAX_COUNT_CHARS = 16
    private const val DAY_MS = 24L * 60 * 60 * 1000
    /**
     * The longest any artist waits before it is asked again: [RETRY_AFTER_MS] after a failure, until the next day once the day's
     * mobile downloads are used up ([MAX_PAGES_PER_DAY_ON_MOBILE]). Also the cap on a saved wait when it is read back.
     */
    const val MAX_RETRY_WAIT_MS = DAY_MS
    /**
     * One Spotify read of this line gives up after this long and counts as a refusal (the Spotify client waits out a 429's
     * Retry-After before it answers): the pause then stops the others.
     */
    const val SPOTIFY_READ_TIMEOUT_MS = 15_000L

    /**
     * YouTube Music's monthly audience line, one per language, the count in the group. Read from music.youtube.com's answers on
     * 2026-12-06 (artist search, artist page header) for en, en-GB, en-IN, es, es-ES, es-419, es-MX, es-US, pt, pt-BR, pt-PT, fr,
     * de, it, ru, uk, ar, fa, tr, id, hi, ja, ko, zh-CN, zh-TW, zh-HK, vi, pl, nl, th, ca, cs, el, hu, ro, sv, bn, fil, ms, sw, ur
     * and ta. Another language, or a wording YouTube changes, matches none: then the card asks (b)/(c) instead, never guesses.
     */
    private val monthlyTemplates: List<Regex> = listOf(
        "(.+?) monthly audience",
        "(.+?) usuarios mensuales",
        "público mensual: (.+?) usuarios",
        "(.+?) ouvintes mensais",
        "(.+?) visitantes por mês",
        "(.+?) auditeurs/mois",
        "(.+?) zuschauer/monat",
        "(.+?) ascoltatori mensili",
        "(.+?) слушател\\p{L}* в месяц",
        "(.+?) слухач\\p{L}* на місяць",
        "(.+?) مشاهد شهريًا",
        "(.+?) مخاطب ماهانه",
        "aylık kitle: (.+?)",
        "(.+?) audiens bulanan",
        "हर महीने (.+?) दर्शक",
        "月間視聴者数[:：] ?(.+?)(?: ?人)?",
        "월간 시청자 (.+?) ?명",
        "每月听众[:：] ?(.+?)",
        "(.+?) ?位每月觀眾",
        "每月 ?(.+?) ?位觀眾",
        "(.+?) khán thính giả mỗi tháng",
        "(.+?) odbiorc\\p{L}* miesięcznie",
        "maandelijks publiek van (.+?)",
        "มีผู้ชมรายเดือน (.+?)(?: คน)?",
        "(.+?) públic mensual",
        "(.+?) posluchač\\p{L}* měsíčně",
        "κοινό (.+?) ατόμων τον μήνα",
        "(.+?) havi közönség",
        "(.+?) (?:de )?ascultători lunari",
        "(.+?) lyssnare per månad",
        "(.+?) ?জন মাসিক দর্শক",
        "(.+?) audience kada buwan",
        "(.+?) khalayak bulanan",
        "hadhira (.+?) kila mwezi",
        "(.+?) ماہانہ ناظرین",
        "(.+?) மாதாந்திரப் பார்வையாளர்கள்",
    ).map { Regex("(?iu)$it") }

    private val directionMarks = Regex("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]")
    private val spaces = Regex("[\\s\\u00A0\\u202F]+")

    /**
     * The count of [text] when it is YouTube's MONTHLY audience («489 M usuarios mensuales» → «489 M», the space kept unbreakable);
     * null for a subscriber or view count, a bare type, or a wording [monthlyTemplates] does not know. Pure, for tests.
     */
    fun youTubeMonthlyCount(text: String?): String? {
        val clean = text?.replace(directionMarks, "")?.replace(spaces, " ")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        for (template in monthlyTemplates) {
            val count = template.matchEntire(clean)?.groupValues?.getOrNull(1)?.trim() ?: continue
            if (count.length <= MAX_COUNT_CHARS && count.first().isDigit()) return count.replace(' ', '\u00A0')
        }
        return null
    }

    /** The artist page header's monthly count, only in a wording [youTubeMonthlyCount] knows. Pure, for tests. */
    fun pageCount(page: ArtistPage?): String? = youTubeMonthlyCount(page?.monthlyListenerText)

    /**
     * What a page HEADER shows (the artist chip, the player's and TV's artist panels): [pageCount], else the number those headers
     * already showed before row ROWNE1 ([ArtistPage.monthlyListenerCount], the header's own monthly field) so a language not read yet
     * does not lose its chip. The cards never use this. Pure, for tests.
     */
    fun headerCount(page: ArtistPage?): String? =
        pageCount(page) ?: page?.monthlyListenerCount?.trim()?.takeIf { it.isNotEmpty() }

    /** Only YouTube Music artist channels are asked about (an id from another store would only fail). */
    fun asksFor(artistId: String): Boolean = artistId.startsWith("UC")

    /**
     * Row ROWNE1, Spotify namesakes: the id of Spotify's FIRST artist hit only when it is named exactly [artistName] (accents and case
     * aside) and no other hit is; null otherwise, so a small artist never gets a famous namesake's listeners. Pure, for tests.
     */
    fun spotifyArtistFor(artists: List<SpotifyArtist>, artistName: String): String? {
        val wanted = ArtistDiscography.fold(artistName)
        if (wanted.isEmpty()) return null
        val hits = artists.filter { it.id.isNotBlank() }
        val top = hits.firstOrNull()?.takeIf { ArtistDiscography.fold(it.name) == wanted } ?: return null
        return top.id.takeIf { hits.count { ArtistDiscography.fold(it.name) == wanted } == 1 }
    }

    /** May one more artist page be downloaded for this line? Wi-Fi: always; mobile data: [MAX_PAGES_PER_DAY_ON_MOBILE] a day. Pure. */
    fun pageAllowed(onMobile: Boolean, pageDay: Long, pagesThatDay: Int, today: Long): Boolean =
        !onMobile || pageDay != today || pagesThatDay < MAX_PAGES_PER_DAY_ON_MOBILE

    // ── Cache ────────────────────────────────────────────────────────────────────────────────────────────────────

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val known = LinkedHashMap<String, Known>(64, 0.75f, true)
    private val retryAt = HashMap<String, Long>()
    private var spotifyPausedUntil = 0L
    private var spotifyFailures = 0
    private var pageDay = 0L
    private var pagesThatDay = 0
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val lookups = Semaphore(MAX_PARALLEL)
    private val spotifySteps = Semaphore(1)
    private val loadLock = Mutex()
    @Volatile private var loaded = false

    /** This artist's kept answer, from memory only (call [load] first); null when none is kept or it is older than [KEEP_MS]. */
    @Synchronized
    fun peek(artistId: String, now: Long = System.currentTimeMillis()): Known? {
        val entry = known[artistId] ?: return null
        if (now - entry.at in 0 until KEEP_MS) return entry
        known.remove(artistId)
        return null
    }

    /** Reads the file once per run, on IO; callers arriving meanwhile wait for that one read. */
    suspend fun load(context: Context) {
        if (loaded) return
        loadLock.withLock {
            if (loaded) return
            val file = File(context.applicationContext.filesDir, FILE)
            val stored = withContext(Dispatchers.IO) {
                runCatching { if (file.isFile) json.decodeFromString<Stored>(file.readText()) else null }.getOrNull()
            }
            synchronized(this) {
                // A clock that was ahead when these were saved must not hold anything back for longer than they ever last.
                val now = System.currentTimeMillis()
                stored?.known?.entries?.sortedBy { it.value.at }?.forEach { (id, entry) -> if (id !in known) known[id] = entry }
                stored?.retryAt?.forEach { (id, at) -> retryAt.putIfAbsent(id, minOf(at, now + MAX_RETRY_WAIT_MS)) }
                spotifyPausedUntil = maxOf(spotifyPausedUntil, minOf(stored?.spotifyPausedUntil ?: 0L, now + SPOTIFY_PAUSE_MS))
                if (stored != null && stored.pageDay >= pageDay) {
                    pagesThatDay = if (stored.pageDay == pageDay) maxOf(pagesThatDay, stored.pagesThatDay) else stored.pagesThatDay
                    pageDay = stored.pageDay
                }
                trim()
                loaded = true
            }
        }
    }

    private fun keep(context: Context, artistId: String, entry: Known) {
        synchronized(this) {
            val held = known[artistId]
            if (held != null && held.copy(at = entry.at) == entry && entry.at - held.at in 0 until KEEP_MS / 2) return
            known.remove(artistId)
            known[artistId] = entry
            trim()
        }
        writeSoon(context)
    }

    private fun trim() {
        while (known.size > MAX_ENTRIES) {
            val oldest = known.entries.iterator()
            if (!oldest.hasNext()) break
            oldest.next()
            oldest.remove()
        }
        if (retryAt.size > MAX_ENTRIES) {
            val now = System.currentTimeMillis()
            retryAt.entries.removeAll { it.value <= now }
        }
    }

    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Mutex()
    @Volatile private var writePending = false

    /**
     * One write for a burst of answers (a grid resolving), on IO, never under this object's lock; written to a temporary file and
     * renamed, so a write cut short never leaves half a file.
     */
    private fun writeSoon(context: Context) {
        if (writePending) return
        writePending = true
        val dir = context.applicationContext.filesDir
        writer.launch {
            delay(2_000L)
            writeLock.withLock {
                writePending = false
                val copy = synchronized(this@ArtistMonthlyListeners) {
                    val now = System.currentTimeMillis()
                    Stored(known.toMap(), retryAt.filterValues { it > now }, spotifyPausedUntil, pageDay, pagesThatDay)
                }
                runCatching {
                    val temp = File(dir, "$FILE.tmp")
                    temp.writeText(json.encodeToString(copy))
                    if (!temp.renameTo(File(dir, FILE))) temp.delete()
                }
            }
        }
    }

    /** A free count (the card's own line, step a) is kept for the artist's other cards. */
    fun rememberFree(context: Context, artistId: String, youTubeCount: String) {
        if (!asksFor(artistId)) return
        keep(context, artistId, Known(youTube = youTubeCount, at = System.currentTimeMillis()))
    }

    // ── Lookup ───────────────────────────────────────────────────────────────────────────────────────────────────

    private fun connectivity(context: Context): android.net.ConnectivityManager? =
        runCatching { context.getSystemService(android.net.ConnectivityManager::class.java) }.getOrNull()

    /**
     * Steps (b)–(e) for [artistId] ([artistName] is searched on YouTube, and sent to Spotify only when YouTube has no count). Returns
     * what is known after it: a final answer, «YouTube has none, Spotify pending», or null (offline, «Ahorro de datos» on mobile data,
     * a failure — tried again after [RETRY_AFTER_MS]). Cancellation is passed on.
     */
    suspend fun lookup(context: Context, artistId: String, artistName: String): Known? {
        if (!asksFor(artistId)) return null
        load(context)
        return locks.getOrPut(artistId) { Mutex() }.withLock {
            val held = peek(artistId)
            if (held != null && !held.spotifyPending) return@withLock held
            val now = System.currentTimeMillis()
            if ((synchronized(this) { retryAt[artistId] } ?: 0L) > now) return@withLock held
            val cm = connectivity(context)
            if (cm?.activeNetwork == null && cm != null) return@withLock held
            val onMobile = cm != null && NetworkStreamQuality.currentNetwork(cm) == NetworkStreamQuality.Network.MOBILE
            if (onMobile && context.dataStore.getNonBlocking(DataSaverEnabledKey, false)) return@withLock held
            // YouTube's steps share the two lookups; Spotify's runs after, one at a time on its own, so a Spotify that makes the app
            // wait never holds back the YouTube lookups.
            val step = if (held != null) Step.Found(held) else lookups.withPermit { ask(context, artistId, artistName, onMobile) }
            // «YouTube has none» is kept before Spotify is asked, so a card that leaves meanwhile never brings the YouTube steps back.
            if (held == null && step is Step.Found && step.known.spotifyPending) keep(context, artistId, step.known)
            val answer = when (step) {
                is Step.Found -> if (step.known.spotifyPending) {
                    spotifySteps.withPermit { withContext(Dispatchers.IO) { askSpotify(step.known.spotifyName.orEmpty()) } }
                } else {
                    step.known
                }
                else -> null
            }
            // A card that left the screen mid-request is no failure (YouTube's reads turn the cancellation into a failed result).
            currentCoroutineContext().ensureActive()
            synchronized(this) {
                val time = System.currentTimeMillis()
                when {
                    // Row ROWNE1: the day's mobile downloads are used up — not asked again (search included) until tomorrow.
                    step is Step.DayUsedUp -> retryAt[artistId] = (time / DAY_MS + 1) * DAY_MS
                    answer == null -> retryAt[artistId] = time + RETRY_AFTER_MS
                    answer.spotifyPending -> retryAt[artistId] = maxOf(time + RETRY_AFTER_MS, spotifyPausedUntil)
                    else -> retryAt.remove(artistId)
                }
            }
            if (answer != null) keep(context, artistId, answer) else writeSoon(context)
            answer ?: held
        }
    }

    /** What the YouTube steps found: an answer (maybe «YouTube has none, Spotify pending»), a failure, or the day's downloads used up. */
    private sealed interface Step {
        class Found(val known: Known) : Step
        object Failed : Step
        object DayUsedUp : Step
    }

    private suspend fun ask(context: Context, artistId: String, artistName: String, onMobile: Boolean): Step {
        val name = artistName.trim()
        // (b) The artist page already on the phone costs nothing: the copy the artist screen kept (one saved before the header text was
        // kept may hold a cut count, «489» for «489 M»: only one without any count is taken as it is), or the TV/player's.
        val kept = ArtistPageCache.load(context, artistId)?.takeIf { it.monthlyListenerText != null || it.monthlyListenerCount == null }
            ?: iad1tya.echo.music.ui.tv.TvArtistPageCache.cached(artistId)
        // Else a light artist search (YouTube writes each hit's monthly audience under its name), sent WITHOUT the user's account so it
        // never lands in their search history; else one page download.
        if (kept == null && name.isNotEmpty()) {
            val hits = withContext(Dispatchers.IO) {
                YouTube.search(name, YouTube.SearchFilter.FILTER_ARTIST, anonymous = true).getOrNull()
            } ?: return Step.Failed
            hits.items.filterIsInstance<ArtistItem>().firstOrNull { it.id == artistId }?.audienceText
                ?.let(::youTubeMonthlyCount)
                ?.let { return Step.Found(Known(youTube = it, at = System.currentTimeMillis())) }
        }
        val page = kept ?: run {
            if (!takeDownload(context, onMobile)) return Step.DayUsedUp
            download(context, artistId) ?: return Step.Failed
        }
        pageCount(page)?.let { return Step.Found(Known(youTube = it, at = System.currentTimeMillis())) }
        // (c) YouTube has none (or a wording not read yet): kept as such; Spotify is asked next, outside these steps.
        val spotifyName = page.artist.title.trim().ifEmpty { name }
        return Step.Found(Known(at = System.currentTimeMillis(), spotifyPending = true, spotifyName = spotifyName))
    }

    /** Counts one more page download against the day's mobile allowance; false when it is used up. */
    private fun takeDownload(context: Context, onMobile: Boolean): Boolean {
        val today = System.currentTimeMillis() / DAY_MS
        synchronized(this) {
            if (!pageAllowed(onMobile, pageDay, pagesThatDay, today)) return false
            if (!onMobile) return true
            if (pageDay != today) {
                pageDay = today
                pagesThatDay = 0
            }
            pagesThatDay++
        }
        writeSoon(context)
        return true
    }

    private suspend fun download(context: Context, artistId: String): ArtistPage? {
        val page = withContext(Dispatchers.IO) { YouTube.artist(artistId).getOrNull() } ?: return null
        // Row 992: the artist page opened next uses this copy instead of downloading it again.
        ArtistPageCache.save(context, artistId, page)
        return page
    }

    /** Step (c): Spotify's count for [name], or «pending» while Spotify is paused or failing (YouTube's «none» is kept either way). */
    private suspend fun askSpotify(name: String): Known {
        val now = System.currentTimeMillis()
        val pending = Known(at = now, spotifyPending = true, spotifyName = name)
        if (name.isEmpty()) return Known(at = now)
        if (synchronized(this) { spotifyPausedUntil } > now) return pending
        val found = spotifyRead { Spotify.search(name, types = listOf("artist"), limit = 5) } ?: return pending
        val id = spotifyArtistFor(found.artists?.items.orEmpty(), name) ?: return Known(at = now)
        val union = spotifyRead { Spotify.artistOverview(id) } ?: return pending
        // (d) Apple Music gives no listener count anywhere in the app; (e) nothing.
        return Known(spotify = DiscoveryParsers.spotifyMonthlyListeners(union), at = System.currentTimeMillis())
    }

    /**
     * One Spotify read with the anonymous token [DiscoveryRepository] already holds (a new one only when it has none or it expired).
     * A refusal (429), a token that cannot be had (no read, or a 401) or [SPOTIFY_FAILURES_TO_PAUSE] failures in a row pause every
     * Spotify read of this line for [SPOTIFY_PAUSE_MS]; so does a read still waiting after [SPOTIFY_READ_TIMEOUT_MS] (a 429's
     * Retry-After). The artist page's own Spotify read (its own token) is never paused by it.
     */
    private suspend fun <T> spotifyRead(read: suspend () -> Result<T>): T? {
        var called = false
        var status: Int? = null
        var answered = false
        val value = withTimeoutOrNull(SPOTIFY_READ_TIMEOUT_MS) {
            DiscoveryRepository.anonymousRead {
                called = true
                read().also { status = (it.exceptionOrNull() as? Spotify.SpotifyException)?.statusCode }
            }.also { answered = true }
        }
        currentCoroutineContext().ensureActive()
        if (!answered) status = 429
        synchronized(this) {
            if (value != null) {
                spotifyFailures = 0
            } else {
                spotifyFailures++
                if (!called || status == 401 || status == 429 || spotifyFailures >= SPOTIFY_FAILURES_TO_PAUSE) {
                    spotifyPausedUntil = System.currentTimeMillis() + SPOTIFY_PAUSE_MS
                    spotifyFailures = 0
                }
            }
        }
        return value
    }

    /** The count to show for [entry]: YouTube's as written, else Spotify's through [compact] («3,2 M»). */
    fun countText(entry: Known, compact: (Long) -> String?): String? = entry.youTube ?: entry.spotify?.let(compact)
}

/**
 * «N oyentes mensuales» for the artist of a card, or null (no line): see [ArtistMonthlyListeners]. [cardText] is the line YouTube
 * sent with the card ([ArtistItem.audienceText]), used only when it is the monthly audience.
 */
@Composable
fun rememberArtistMonthlyListeners(artistId: String, artistName: String, cardText: String?): String? {
    val context = LocalContext.current
    val show = remember { context.dataStore.getNonBlocking(ShowMonthlyListenersKey, true) }
    if (!show) return null
    val free = remember(cardText) { ArtistMonthlyListeners.youTubeMonthlyCount(cardText) }
    var known by remember(artistId) { mutableStateOf(ArtistMonthlyListeners.peek(artistId)) }
    LaunchedEffect(artistId, free) {
        val app = context.applicationContext
        if (free != null) {
            ArtistMonthlyListeners.load(app)
            ArtistMonthlyListeners.rememberFree(app, artistId, free)
            return@LaunchedEffect
        }
        if (known?.spotifyPending == false) return@LaunchedEffect
        ArtistMonthlyListeners.load(app)
        known = ArtistMonthlyListeners.peek(artistId)
        if (known?.spotifyPending == false || !ArtistMonthlyListeners.asksFor(artistId)) return@LaunchedEffect
        delay(ArtistMonthlyListeners.LOOKUP_DELAY_MS)
        known = ArtistMonthlyListeners.lookup(app, artistId, artistName)
    }
    val locale = LocalConfiguration.current.locales[0]
    val compact = remember(locale) {
        runCatching {
            android.icu.text.CompactDecimalFormat.getInstance(locale, android.icu.text.CompactDecimalFormat.CompactStyle.SHORT)
        }.getOrNull()
    }
    val count = free ?: known?.let { entry -> ArtistMonthlyListeners.countText(entry) { compact?.format(it) } } ?: return null
    return stringResource(R.string.artist_monthly_listeners, count)
}

/** [rememberArtistMonthlyListeners] for a YouTube Music artist card. */
@Composable
fun rememberArtistMonthlyListeners(item: ArtistItem): String? =
    rememberArtistMonthlyListeners(item.id, item.title, item.audienceText)
