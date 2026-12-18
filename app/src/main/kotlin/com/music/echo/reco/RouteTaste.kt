package iad1tya.echo.music.reco

import android.content.Context
import iad1tya.echo.music.eq.audio.OutputCategory

/**
 * Row 1677 (owner 2026-12-18, «Gusto según dónde escuchas: distinto en el carro, con audífonos o con altavoz (solo guarda el tipo de
 * aparato, nunca su nombre)»): per kind of output, the artists (and through them the styles) the user lets play to the end or skips
 * early, and a gentle lean toward them on that output.
 *
 * The kind comes from [OutputClassifier][iad1tya.echo.music.eq.audio.OutputClassifier] (row 919), read only on an audio-device event
 * and when playback starts, never polled: [Route.CAR] (Android Auto or a car's Bluetooth), [Route.HEADPHONES] (wired, USB headset,
 * Bluetooth / LE headphones and hearing aids), [Route.SPEAKER] (the phone, a Bluetooth speaker, anything else). Only the kind is kept:
 * no device name or address is stored or logged.
 *
 * [Bias.lean] is a nudge in [-1, 1]: the infinite queue turns it into at most [QUEUE_RANKS] places (a lift inside the taste pull's
 * cap, never for a song the genre or faith rule holds back; a demotion never drops anything) and Home into at most [HOME_WEIGHT] of
 * a taste score. It never empties a list and never changes which songs the queue's style gate lets in. Guest mode keeps its own store.
 */
object RouteTaste {
    private const val PREFS = "route_taste"

    enum class Route(val key: String) { CAR("car"), HEADPHONES("headphones"), SPEAKER("speaker") }

    /** Plays (to the end + early skips) an artist needs on a route before it leans anything. */
    const val MIN_EVENTS = 3

    /** Past this many plays of one artist on one route both counts halve, so an old habit fades. Not measured. */
    const val MAX_EVENTS = 40

    /** Artists kept per route (the least recently played leave first). */
    const val MAX_ARTISTS = 300

    const val ARTIST_SHARE = 0.7
    const val STYLE_SHARE = 0.3

    /** The most places the lean moves a song in an infinite-queue batch, and the most it adds to a Home taste score. Not measured. */
    const val QUEUE_RANKS = 3.0
    const val HOME_WEIGHT = 0.25

    /** The kind of output playing now; null until the service has read it. Written on events only. */
    @Volatile
    var current: Route? = null

    /** Pure: the route of [category], Android Auto first. */
    fun routeOf(category: OutputCategory, androidAuto: Boolean): Route = when {
        androidAuto || category == OutputCategory.CAR -> Route.CAR
        category == OutputCategory.HEADPHONES_WIRED || category == OutputCategory.HEADPHONES_BT -> Route.HEADPHONES
        else -> Route.SPEAKER
    }

    data class Counts(val full: Int, val skip: Int, val lastMs: Long)

    /** Pure: [c] after one more play heard to its end ([full]) or skipped early. */
    fun withPlay(c: Counts?, full: Boolean, now: Long): Counts {
        var f = (c?.full ?: 0) + if (full) 1 else 0
        var s = (c?.skip ?: 0) + if (full) 0 else 1
        if (f + s > MAX_EVENTS) {
            f /= 2
            s /= 2
        }
        return Counts(f, s, now)
    }

    /** Pure: -1 (always skipped) … 1 (always heard), or null below [MIN_EVENTS]. */
    fun score(full: Int, skip: Int): Double? =
        if (full + skip < MIN_EVENTS) null else (full - skip).toDouble() / (full + skip)

    /** The lean of one route: what its artists and their styles scored, and the genre snapshot that names a candidate's style. */
    class Bias(
        val route: Route,
        private val artists: Map<String, Double>,
        private val styles: Map<String, Double>,
        private val genres: Map<String, String>,
    ) {
        val size: Int get() = artists.size + styles.size

        /** -1 … 1 for a song by [artistName] (its style read from its own words, else its artist's genre). */
        fun lean(artistName: String?, title: String?, album: String?): Double {
            val a = key(artistName)?.let { artists[it] } ?: 0.0
            val style = GenreLane.styleOfTrack(genres, artistName, title, album)
            val s = style?.let { styles[it] } ?: 0.0
            return (a * ARTIST_SHARE + s * STYLE_SHARE).coerceIn(-1.0, 1.0)
        }
    }

    fun key(artistName: String?): String? = artistName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    /**
     * Pure: the [Bias] of [route] from [entries] (artist key → counts on that route) and [genres] (a [GenreCache] snapshot): every
     * artist with [MIN_EVENTS] plays, and every style whose artists add up to [MIN_EVENTS]. Null when nothing qualifies.
     */
    fun bias(route: Route, entries: Map<String, Counts>, genres: Map<String, String>): Bias? {
        val artists = HashMap<String, Double>()
        val styleFull = HashMap<String, Int>()
        val styleSkip = HashMap<String, Int>()
        for ((artist, c) in entries) {
            score(c.full, c.skip)?.let { artists[artist] = it }
            val style = GenreLane.styleOfTrack(genres, artist, null) ?: continue
            styleFull.merge(style, c.full, Int::plus)
            styleSkip.merge(style, c.skip, Int::plus)
        }
        val styles = styleFull.keys.mapNotNull { s -> score(styleFull.getValue(s), styleSkip[s] ?: 0)?.let { s to it } }.toMap()
        if (artists.isEmpty() && styles.isEmpty()) return null
        return Bias(route, artists, styles, genres)
    }

    /** Pure: the artist keys to drop so that at most [cap] remain on one route, the least recently played first. */
    fun evicted(lastSeen: Map<String, Long>, cap: Int): Set<String> =
        if (lastSeen.size <= cap) emptySet()
        else lastSeen.entries.sortedBy { it.value }.take(lastSeen.size - cap).mapTo(HashSet()) { it.key }

    fun encode(c: Counts): String = "${c.full},${c.skip},${c.lastMs}"

    fun decode(value: String?): Counts? {
        val p = value?.split(',') ?: return null
        if (p.size != 3) return null
        return Counts(p[0].toIntOrNull() ?: return null, p[1].toIntOrNull() ?: return null, p[2].toLongOrNull() ?: return null)
    }

    private const val SEP = '|'

    private val lock = Any()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(
        iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE,
    )

    /** One play of [artistName] on [route]. Off the main thread; one small write per song change at most. */
    fun record(context: Context, route: Route, artistName: String?, full: Boolean, now: Long = System.currentTimeMillis()) {
        val artist = key(artistName) ?: return
        synchronized(lock) {
            val p = prefs(context)
            val k = route.key + SEP + artist
            val editor = p.edit().putString(k, encode(withPlay(decode(p.getString(k, null)), full, now)))
            val prefix = route.key + SEP
            val mine = p.all.keys.filter { it.startsWith(prefix) }.toHashSet().also { it.add(k) }
            if (mine.size > MAX_ARTISTS) {
                val lastSeen = mine.associateWith { if (it == k) now else decode(p.getString(it, null))?.lastMs ?: 0L }
                evicted(lastSeen, MAX_ARTISTS).forEach { editor.remove(it) }
            }
            editor.apply()
        }
    }

    /** The lean of the route playing now ([current]), or null. Off the main thread: one store read and, when it has data, a genre snapshot. */
    fun biasNow(context: Context, genres: Map<String, String>? = null): Bias? {
        val route = current ?: return null
        val prefix = route.key + SEP
        val entries = prefs(context).all.mapNotNull { (k, v) ->
            if (!k.startsWith(prefix)) null else decode(v as? String)?.let { k.removePrefix(prefix) to it }
        }.toMap()
        if (entries.isEmpty()) return null
        return bias(route, entries, genres ?: GenreCache.snapshot(context))
    }

    /** Row 1684 — «Mi gusto» («dónde escuchas»): plays kept per route (heard + skipped) in [all], the store's raw entries. Pure. */
    fun playsPerRoute(all: Map<String, *>): Map<Route, Int> {
        val out = HashMap<Route, Int>()
        for ((k, v) in all) {
            val route = Route.entries.firstOrNull { k.startsWith(it.key + SEP) } ?: continue
            val c = decode(v as? String) ?: continue
            out.merge(route, c.full + c.skip, Int::plus)
        }
        return out
    }

    /** [playsPerRoute] of the profile in use. Off the main thread: one store read. */
    fun storedPlaysPerRoute(context: Context): Map<Route, Int> = playsPerRoute(prefs(context).all)

    /** «Borrar historial de escucha» forgets these too. */
    fun clear(context: Context) {
        synchronized(lock) { prefs(context).edit().clear().apply() }
    }
}
