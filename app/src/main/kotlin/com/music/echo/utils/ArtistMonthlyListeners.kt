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
import iad1tya.echo.music.utils.discovery.DiscoveryRepository
import iad1tya.echo.music.viewmodels.ArtistViewModel
import java.io.File
import java.util.Locale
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Row ROWNE1 (owner 2026-12-06): «Siempre abajo de los nombres de los artistas quiero saber sus oyentes mensuales», and when YouTube
 * has none, «busca los de Spotify o los de Apple, y si en ninguno de esos se encuentra, pues allí no pongas nada».
 *
 * One answer per artist id, in this order:
 *  (a) the card's own line when YouTube wrote the MONTHLY audience there ([youTubeMonthlyCount]; a subscriber count is never taken);
 *  (b) the artist page's monthly audience ([ArtistPage.monthlyListenerText], a header field of its own): the page kept on disk or
 *      in memory first, else ONE `YouTube.artist` request;
 *  (c) Spotify's monthly listeners with an anonymous token ([DiscoveryRepository.artistFacts], no login; the artist page's own
 *      Spotify read first when it already has one);
 *  (d) Apple Music: no source in the app gives a listener count, so nothing is asked;
 *  (e) nothing: no line.
 * Answers are kept 7 days in `filesDir/[FILE]` (at most [MAX_ENTRIES]), so a grid costs nothing after its first visit. Lookups run
 * only for cards on screen (after [LOOKUP_DELAY_MS], so a fling asks nothing), two at a time, never with «Ahorro de datos» on, never
 * offline, never with «Oyentes mensuales» off. Nothing is logged.
 */
object ArtistMonthlyListeners {
    /** [youTube]: YouTube's count as it wrote it («489 M»); [spotify]: Spotify's; both null = neither has one. */
    @Serializable
    data class Known(val youTube: String? = null, val spotify: Long? = null, val at: Long = 0L)

    private const val FILE = "artist_monthly_listeners.json"
    const val KEEP_MS = 7L * 24 * 60 * 60 * 1000
    const val MAX_ENTRIES = 1000
    const val MAX_PARALLEL = 2
    /** A card must stay on screen this long before it asks. */
    const val LOOKUP_DELAY_MS = 600L
    /** A lookup that got no answer (network, refusal) is not repeated for this long; it is not kept on disk. */
    private const val RETRY_AFTER_MS = 20L * 60 * 1000
    private const val MAX_COUNT_CHARS = 16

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
            if (count.length <= MAX_COUNT_CHARS && count.first().isDigit()) return count.replace(' ', ' ')
        }
        return null
    }

    /**
     * The artist page header's monthly count: its own text read by [youTubeMonthlyCount], else the number the page already showed
     * ([ArtistPage.monthlyListenerCount]) — that field IS the monthly audience, only its wording is unknown. Null when there is none.
     */
    fun pageCount(page: ArtistPage?): String? =
        youTubeMonthlyCount(page?.monthlyListenerText) ?: page?.monthlyListenerCount?.trim()?.takeIf { it.isNotEmpty() }

    /** Only YouTube Music artist channels are asked about (an id from another store would only fail). */
    fun asksFor(artistId: String): Boolean = artistId.startsWith("UC")

    // ── Cache ────────────────────────────────────────────────────────────────────────────────────────────────────

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val known = LinkedHashMap<String, Known>(64, 0.75f, true)
    private val failedUntil = ConcurrentHashMap<String, Long>()
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val lookups = Semaphore(MAX_PARALLEL)
    @Volatile private var loaded = false

    /** This artist's kept answer, from memory only (call [load] first); null when none is kept or it is older than [KEEP_MS]. */
    @Synchronized
    fun peek(artistId: String, now: Long = System.currentTimeMillis()): Known? {
        val entry = known[artistId] ?: return null
        if (now - entry.at in 0 until KEEP_MS) return entry
        known.remove(artistId)
        return null
    }

    /** Reads the file once per run, on IO. */
    suspend fun load(context: Context) {
        if (loaded) return
        val file = File(context.applicationContext.filesDir, FILE)
        val stored = withContext(Dispatchers.IO) {
            runCatching { if (file.isFile) json.decodeFromString<Map<String, Known>>(file.readText()) else null }.getOrNull()
        }
        synchronized(this) {
            if (loaded) return
            loaded = true
            stored?.entries?.sortedBy { it.value.at }?.forEach { (id, entry) -> if (id !in known) known[id] = entry }
            trim()
        }
    }

    private fun keep(context: Context, artistId: String, entry: Known) {
        synchronized(this) {
            val held = known[artistId]
            if (held != null && held.youTube == entry.youTube && held.spotify == entry.spotify &&
                entry.at - held.at in 0 until KEEP_MS / 2
            ) {
                return
            }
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
    }

    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Mutex()
    @Volatile private var writePending = false

    /** One write for a burst of answers (a grid resolving), on IO, never under this object's lock. */
    private fun writeSoon(context: Context) {
        if (writePending) return
        writePending = true
        val dir = context.applicationContext.filesDir
        writer.launch {
            delay(2_000L)
            writeLock.withLock {
                writePending = false
                val copy = synchronized(this@ArtistMonthlyListeners) { known.toMap() }
                runCatching { File(dir, FILE).writeText(json.encodeToString(copy)) }
            }
        }
    }

    /** A free count (the card's own line, step a) is kept for the artist's other cards. */
    fun rememberFree(context: Context, artistId: String, youTubeCount: String) {
        if (!asksFor(artistId)) return
        keep(context, artistId, Known(youTube = youTubeCount, at = System.currentTimeMillis()))
    }

    // ── Lookup ───────────────────────────────────────────────────────────────────────────────────────────────────

    private fun online(context: Context): Boolean = try {
        (context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager)?.activeNetwork != null
    } catch (_: Exception) {
        true
    }

    /**
     * Steps (b)–(e) for [artistId] ([artistName] is only sent to Spotify, and only when YouTube has no count). Null when there is no
     * answer yet: offline, «Ahorro de datos» on, a request that failed (tried again after [RETRY_AFTER_MS]). Cancellation is passed on.
     */
    suspend fun lookup(context: Context, artistId: String, artistName: String): Known? {
        if (!asksFor(artistId)) return null
        load(context)
        return locks.getOrPut(artistId) { Mutex() }.withLock {
            peek(artistId)?.let { return@withLock it }
            val now = System.currentTimeMillis()
            if ((failedUntil[artistId] ?: 0L) > now) return@withLock null
            if (context.dataStore.getNonBlocking(DataSaverEnabledKey, false) || !online(context)) return@withLock null
            val answer = lookups.withPermit { ask(context, artistId, artistName) }
            // A card that left the screen mid-request is no failure (YouTube.artist turns the cancellation into a failed result).
            currentCoroutineContext().ensureActive()
            if (answer == null) {
                failedUntil[artistId] = System.currentTimeMillis() + RETRY_AFTER_MS
            } else {
                failedUntil.remove(artistId)
                keep(context, artistId, answer)
            }
            answer
        }
    }

    private suspend fun ask(context: Context, artistId: String, artistName: String): Known? {
        // (b) The artist page: the copy the artist screen kept, or the TV/player's, before asking YouTube. A copy saved before its
        // header text was kept may hold a cut count («489» for «489 M»): only one without any count is taken as it is.
        val page = ArtistPageCache.load(context, artistId)?.takeIf { it.monthlyListenerText != null || it.monthlyListenerCount == null }
            ?: iad1tya.echo.music.ui.tv.TvArtistPageCache.cached(artistId)
            ?: withContext(Dispatchers.IO) { YouTube.artist(artistId).getOrNull() }
            ?: return null
        pageCount(page)?.let { return Known(youTube = it, at = System.currentTimeMillis()) }
        // (c) Spotify: the artist page's own read when it has one, else the anonymous one.
        ArtistViewModel.spotifyInfoCache[artistId]?.takeIf { !it.failed }?.let { outcome ->
            return Known(spotify = outcome.info?.monthlyListeners, at = System.currentTimeMillis())
        }
        val name = page.artist.title.trim().ifEmpty { artistName.trim() }
        if (name.isEmpty()) return Known(at = System.currentTimeMillis())
        val facts = DiscoveryRepository.artistFacts(context, name) ?: return null
        // (d) Apple Music gives no listener count anywhere in the app; (e) nothing.
        return Known(spotify = facts.monthlyListeners?.takeIf { facts.found }, at = System.currentTimeMillis())
    }

    /** The count to show for [entry]: YouTube's as written, else Spotify's in the short form of [locale] («3,2 M»). */
    fun countText(entry: Known, locale: Locale): String? =
        entry.youTube ?: entry.spotify?.let { count ->
            runCatching {
                android.icu.text.CompactDecimalFormat.getInstance(locale, android.icu.text.CompactDecimalFormat.CompactStyle.SHORT)
                    .format(count)
            }.getOrNull()
        }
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
        if (known != null) return@LaunchedEffect
        ArtistMonthlyListeners.load(app)
        known = ArtistMonthlyListeners.peek(artistId)
        if (known != null || !ArtistMonthlyListeners.asksFor(artistId)) return@LaunchedEffect
        delay(ArtistMonthlyListeners.LOOKUP_DELAY_MS)
        known = ArtistMonthlyListeners.lookup(app, artistId, artistName)
    }
    val locale = LocalConfiguration.current.locales[0]
    val count = free ?: known?.let { ArtistMonthlyListeners.countText(it, locale) } ?: return null
    return stringResource(R.string.artist_monthly_listeners, count)
}

/** [rememberArtistMonthlyListeners] for a YouTube Music artist card. */
@Composable
fun rememberArtistMonthlyListeners(item: ArtistItem): String? =
    rememberArtistMonthlyListeners(item.id, item.title, item.audienceText)
