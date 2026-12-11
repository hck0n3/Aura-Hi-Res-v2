package iad1tya.echo.music.feature.radio

import android.content.Context
import iad1tya.echo.music.releaseradar.AppleReleases
import iad1tya.echo.music.utils.AppleMusicAlbumPage
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONObject

/**
 * Station covers for the Radio tab. Radio Browser's favicon is often missing or a transparent logo,
 * which leaves an empty tile. Apple's public iTunes search (`entity=radioStation`) returns the
 * full-bleed artwork Apple Music uses for that station. A result is kept only when its name
 * actually matches, so a different station's art is never shown.
 */
internal fun radioNameKey(name: String): String {
    val folded = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
    return folded.lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9 ]"), " ")
        .replace(Regex("\\b(fm|am|radio|stereo|estacion|la|el|the|de|del|los|las)\\b"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
}

internal fun radioNameScore(wanted: String, candidate: String): Int {
    if (wanted.length < 3 || candidate.isBlank()) return 0
    if (wanted == candidate) return 10
    if (candidate.contains(wanted) || wanted.contains(candidate)) return 6
    val words = wanted.split(' ').filter { it.length >= 3 }
    if (words.isEmpty()) return 0
    val theirs = candidate.split(' ').toSet()
    val hits = words.count { it in theirs }
    if (hits == words.size) return 5
    if (words.any { it.length >= 5 && it in theirs }) return 3
    return 0
}

/** iTunes `artworkUrl100` upsized, or null when no result shares the station's name. */
internal fun radioItunesCover(body: String, stationName: String): String? {
    val results = runCatching { JSONObject(body).optJSONArray("results") }.getOrNull() ?: return null
    val wanted = radioNameKey(stationName)
    var bestUrl: String? = null
    var bestScore = 0
    for (index in 0 until results.length()) {
        val item = results.optJSONObject(index) ?: continue
        val label = item.optString("trackName").ifBlank { item.optString("collectionName") }
            .ifBlank { item.optString("artistName") }
        val score = radioNameScore(wanted, radioNameKey(label))
        if (score <= bestScore) continue
        val art = item.optString("artworkUrl100").trim()
        if (!art.startsWith("https://")) continue
        bestScore = score
        bestUrl = art.replace(Regex("""\d+x\d+bb"""), "600x600bb")
    }
    return bestUrl
}

internal fun radioCoverIsFullBleed(url: String?): Boolean = url?.contains("mzstatic.com") == true

/**
 * One lookup at a time. A 403/429 stops the rest of the pass. Hits are remembered on disk so the
 * next open does not ask again. Misses are remembered only for this process.
 */
internal class RadioArtworkResolver(
    context: Context,
    private val fetch: suspend (Map<String, String>) -> Pair<Int, String?>? = { params ->
        AppleMusicAlbumPage.getWithStatus("https://itunes.apple.com/search", params)
    },
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val memory = ConcurrentHashMap<String, String>()
    private val lookedUp = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    var limited: Boolean = false
        private set

    init {
        val raw = prefs.getString(KEY, null)
        if (!raw.isNullOrBlank()) {
            runCatching {
                val obj = JSONObject(raw)
                val keys = obj.keys()
                var kept = 0
                while (keys.hasNext() && kept < MAX_DISK) {
                    val uuid = keys.next()
                    val url = obj.optString(uuid)
                    if (uuid.isNotBlank() && url.startsWith("https://")) {
                        memory[uuid] = url
                        kept++
                    }
                }
            }
        }
    }

    fun cached(uuid: String): String? = memory[uuid]

    suspend fun resolve(station: RadioStation): String? {
        memory[station.uuid]?.let { return it.takeIf(String::isNotBlank) }
        if (station.uuid in lookedUp || limited) {
            return station.safeFaviconUrl.takeIf { it.isNotBlank() }
        }
        lookedUp.add(station.uuid)
        val country = station.countryCode.takeIf { it.length == 2 }?.lowercase(Locale.ROOT) ?: "us"
        val answer = fetch(
            mapOf(
                "term" to station.name.take(MAX_TERM),
                "entity" to "radioStation",
                "limit" to "5",
                "country" to country,
            ),
        )
        if (answer == null) {
            lookedUp.remove(station.uuid)
            return station.safeFaviconUrl.takeIf { it.isNotBlank() }
        }
        val (status, body) = answer
        if (AppleReleases.isRateLimited(status)) {
            limited = true
            return station.safeFaviconUrl.takeIf { it.isNotBlank() }
        }
        val artwork = body?.let { radioItunesCover(it, station.name) }
        val chosen = artwork ?: station.safeFaviconUrl.takeIf { it.isNotBlank() }.orEmpty()
        memory[station.uuid] = chosen
        if (artwork != null) persist(station.uuid, artwork)
        return chosen.takeIf { it.isNotBlank() }
    }

    private fun persist(uuid: String, url: String) {
        val obj = runCatching { JSONObject(prefs.getString(KEY, null).orEmpty()) }.getOrElse { JSONObject() }
        obj.put(uuid, url)
        while (obj.length() > MAX_DISK) {
            val first = obj.keys().asSequence().firstOrNull() ?: break
            obj.remove(first)
        }
        prefs.edit().putString(KEY, obj.toString()).apply()
    }

    private companion object {
        const val PREFS = "aura_live_radio_covers"
        const val KEY = "covers"
        const val MAX_DISK = 300
        const val MAX_TERM = 60
    }
}
