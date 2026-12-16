package iad1tya.echo.music.feature.radio

import android.content.Context
import android.content.SharedPreferences
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Adapted from LUC4N3X/Levyra-deepsound@e9896d6eb642ea86963924f9c63b0218c065d8ab (GPL-3.0)
 * `feature/radio/RadioStore.kt` — favorites (+ recent for cheap continuity) only.
 */
internal class RadioStore(private val preferences: SharedPreferences) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(iad1tya.echo.music.utils.GuestProfile.prefsName(PREFERENCES), Context.MODE_PRIVATE),
    )

    fun observeFavorites() = observeStations(KEY_FAVORITES)

    suspend fun favorites(): List<RadioStation> = withContext(Dispatchers.IO) {
        decode(preferences.getString(KEY_FAVORITES, null)).take(MAX_FAVORITES)
    }

    suspend fun setFavorite(station: RadioStation, favorite: Boolean, addedAt: Long): List<RadioStation> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val current = decode(preferences.getString(KEY_FAVORITES, null)).toMutableList()
                current.removeAll { it.uuid.equals(station.uuid, true) }
                if (favorite && station.preferredStreamUrl.isNotBlank()) {
                    current.add(0, station.copy(lastPlayedAt = 0L, addedAt = addedAt.coerceAtLeast(0L)))
                }
                val result = current.take(MAX_FAVORITES)
                if (!preferences.edit().putString(KEY_FAVORITES, encode(result)).commit()) {
                    error("Radio favorites storage failed")
                }
                result
            }
        }

    suspend fun recordRecent(station: RadioStation, playedAt: Long): List<RadioStation> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = decode(preferences.getString(KEY_RECENT, null)).toMutableList()
            if (station.preferredStreamUrl.isBlank()) return@withLock current
            current.removeAll { it.uuid.equals(station.uuid, true) }
            current.add(0, station.copy(lastPlayedAt = playedAt))
            val result = current.take(MAX_RECENT)
            preferences.edit().putString(KEY_RECENT, encode(result)).commit()
            result
        }
    }

    suspend fun recent(): List<RadioStation> = withContext(Dispatchers.IO) {
        decode(preferences.getString(KEY_RECENT, null)).sortedByDescending(RadioStation::lastPlayedAt).take(MAX_RECENT)
    }

    fun observeRecent() = observeStations(KEY_RECENT)

    suspend fun worldwideCountry(): String? = withContext(Dispatchers.IO) {
        preferences.getString(KEY_WORLDWIDE_COUNTRY, null)
            ?.trim()
            ?.uppercase(Locale.ROOT)
            ?.takeIf { it.length == 2 }
    }

    suspend fun setWorldwideCountry(code: String) = withContext(Dispatchers.IO) {
        val normalized = code.trim().uppercase(Locale.ROOT).take(2)
        if (normalized.length != 2) return@withContext
        preferences.edit().putString(KEY_WORLDWIDE_COUNTRY, normalized).commit()
    }

    private fun observeStations(key: String) = observe(key) { decode(preferences.getString(key, null)) }

    private fun <T> observe(key: String, read: () -> T) = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == key || changed == null) trySend(Unit)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate().map { read() }.distinctUntilChanged().flowOn(Dispatchers.IO)

    private fun encode(stations: List<RadioStation>): String = JSONArray().apply {
        stations.forEach { put(it.toJson()) }
    }.toString()

    private fun decode(raw: String?): List<RadioStation> = runCatching {
        val array = JSONArray(raw.orEmpty())
        buildList(array.length().coerceAtMost(MAX_DECODED_STATIONS)) {
            for (index in 0 until minOf(array.length(), MAX_DECODED_STATIONS)) {
                array.optJSONObject(index)?.toStation()?.let(::add)
            }
        }
    }.getOrDefault(emptyList())

    private fun RadioStation.toJson() = JSONObject()
        .put("uuid", uuid)
        .put("name", name)
        .put("url", streamUrl)
        .put("resolved", resolvedStreamUrl)
        .put("favicon", faviconUrl)
        .put("homepage", homepageUrl)
        .put("country", country)
        .put("countryCode", countryCode)
        .put("language", language)
        .put("tags", JSONArray(tags.take(24)))
        .put("codec", codec)
        .put("bitrate", bitrateKbps)
        .put("votes", votes)
        .put("clicks", clickCount)
        .put("ok", lastCheckOk)
        .put("playedAt", lastPlayedAt)
        .put("addedAt", addedAt)

    private fun JSONObject.toStation(): RadioStation? {
        val uuid = optString("uuid").trim()
        val name = optString("name").trim()
        if (uuid.isBlank() || name.isBlank()) return null
        val tagArray = optJSONArray("tags") ?: JSONArray()
        return RadioStation(
            uuid = uuid,
            name = name,
            streamUrl = optString("url").trim(),
            resolvedStreamUrl = optString("resolved").trim(),
            faviconUrl = optString("favicon").trim(),
            homepageUrl = optString("homepage").trim(),
            country = optString("country").trim(),
            countryCode = optString("countryCode").trim().uppercase(Locale.ROOT),
            language = optString("language").trim(),
            tags = buildList(tagArray.length().coerceAtMost(24)) {
                for (index in 0 until minOf(tagArray.length(), 24)) {
                    tagArray.optString(index).trim().takeIf(String::isNotBlank)?.let(::add)
                }
            },
            codec = optString("codec").trim(),
            bitrateKbps = optInt("bitrate", 0).coerceAtLeast(0),
            votes = optInt("votes", 0).coerceAtLeast(0),
            clickCount = optInt("clicks", 0).coerceAtLeast(0),
            lastCheckOk = optBoolean("ok", true),
            lastPlayedAt = optLong("playedAt", 0L).coerceAtLeast(0L),
            addedAt = optLong("addedAt", 0L).coerceAtLeast(0L),
        ).takeIf { it.preferredStreamUrl.isNotBlank() }
    }

    private companion object {
        val mutex = Mutex()
        const val PREFERENCES = "aura_live_radio"
        const val KEY_FAVORITES = "favorites"
        const val KEY_RECENT = "recent"
        const val KEY_WORLDWIDE_COUNTRY = "worldwide_country"
        const val MAX_FAVORITES = 200
        const val MAX_RECENT = 30
        const val MAX_DECODED_STATIONS = 256
    }
}
