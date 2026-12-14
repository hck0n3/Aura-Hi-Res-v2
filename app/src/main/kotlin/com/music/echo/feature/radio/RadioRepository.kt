package iad1tya.echo.music.feature.radio

import android.content.Context
import java.util.LinkedHashMap
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * Adapted from LUC4N3X/Levyra-deepsound@e9896d6eb642ea86963924f9c63b0218c065d8ab (GPL-3.0)
 * `feature/radio/RadioRepository.kt` — discover / search / favorites; no custom import/playlist.
 * AirwaveDB (CC0) is merged as a second automatic source on discover.
 */
internal class RadioRepository(
    context: Context,
    private val api: RadioBrowserApi = RadioBrowserApi(),
    private val airwaveApi: AirwaveDbApi = AirwaveDbApi(),
    private val store: RadioStore = RadioStore(context),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val cacheLock = Any()
    private val memoryCache = object : LinkedHashMap<String, CacheEntry>(MAX_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    suspend fun discover(
        preference: RadioLanguagePreference,
        filter: RadioFilter,
        localeBoost: Boolean,
    ): List<RadioStation> = withContext(Dispatchers.IO) {
        val key = listOf(filter.category.name, filter.countryCode, filter.language, filter.offset, localeBoost)
            .joinToString("|")
        getCachedStations(key)?.let { return@withContext it }
        val stations = if (localeBoost && filter.offset == 0 && filter.category == RadioCategory.Popular) {
            localeDiscovery(preference, filter.limit)
        } else {
            mergeBrowserAndAirwave(preference, filter)
        }
        val ranked = filterAndRankRadioStations(stations).take(filter.limit)
        putCachedStations(key, ranked)
        ranked
    }

    private fun getCachedStations(key: String): List<RadioStation>? = synchronized(cacheLock) {
        val entry = memoryCache[key] ?: return null
        if (now() - entry.savedAt < STATION_CACHE_MS) {
            entry.stations
        } else {
            memoryCache.remove(key)
            null
        }
    }

    private fun putCachedStations(key: String, stations: List<RadioStation>) = synchronized(cacheLock) {
        val currentTime = now()
        val iterator = memoryCache.entries.iterator()
        while (iterator.hasNext()) {
            if (currentTime - iterator.next().value.savedAt >= STATION_CACHE_MS) {
                iterator.remove()
            }
        }
        memoryCache[key] = CacheEntry(stations, currentTime)
    }

    private suspend fun localeDiscovery(preference: RadioLanguagePreference, limit: Int): List<RadioStation> =
        coroutineScope {
            val deferreds = buildList {
                add(
                    async {
                        try {
                            Result.success(api.stations(RadioFilter(countryCode = preference.primaryCountry, limit = limit)))
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Throwable) {
                            Result.failure(error)
                        }
                    },
                )
                add(
                    async {
                        try {
                            Result.success(
                                api.stations(RadioFilter(language = preference.radioLanguages.first(), limit = 18)),
                            )
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Throwable) {
                            Result.failure(error)
                        }
                    },
                )
                preference.preferredCountries.drop(1).take(2).forEach { country ->
                    add(
                        async {
                            try {
                                Result.success(api.stations(RadioFilter(countryCode = country, limit = 10)))
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Throwable) {
                                Result.failure(error)
                            }
                        },
                    )
                }
                // AirwaveDB second source: primary + up to two smaller preferred countries (fail-soft).
                airwaveCountries(preference).forEach { country ->
                    add(
                        async {
                            try {
                                Result.success(
                                    airwaveApi.stationsForCountry(
                                        countryCode = country,
                                        category = RadioCategory.Popular,
                                        limit = if (country.equals(preference.primaryCountry, true)) limit else 12,
                                    ),
                                )
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Throwable) {
                                Result.failure(error)
                            }
                        },
                    )
                }
            }
            val results = deferreds.awaitAll()
            val (successes, failures) = results.partition { it.isSuccess }
            if (successes.isEmpty() && failures.isNotEmpty()) {
                throw failures.first().exceptionOrNull() ?: IllegalStateException("Radio discovery failed")
            }
            successes.flatMap { it.getOrDefault(emptyList()) }
        }

    private suspend fun mergeBrowserAndAirwave(
        preference: RadioLanguagePreference,
        filter: RadioFilter,
    ): List<RadioStation> = coroutineScope {
        val browser = async {
            try {
                Result.success(api.stations(filter))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Result.failure(error)
            }
        }
        val country = filter.countryCode?.takeIf { it.isNotBlank() } ?: preference.primaryCountry
        val airwave = async {
            try {
                Result.success(
                    airwaveApi.stationsForCountry(
                        countryCode = country,
                        category = filter.category,
                        limit = filter.limit,
                        offset = filter.offset,
                    ),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Result.failure(error)
            }
        }
        val browserResult = browser.await()
        val airwaveResult = airwave.await()
        if (browserResult.isFailure && airwaveResult.isFailure) {
            throw browserResult.exceptionOrNull() ?: airwaveResult.exceptionOrNull()
                ?: IllegalStateException("Radio discovery failed")
        }
        browserResult.getOrDefault(emptyList()) + airwaveResult.getOrDefault(emptyList())
    }

    /** Prefer country packs that fit the AirwaveDB download budget on a phone. */
    private fun airwaveCountries(preference: RadioLanguagePreference): List<String> {
        val ordered = preference.preferredCountries
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter { it.length == 2 }
            .distinct()
        val light = ordered.filter { it !in AIRWAVE_HEAVY_COUNTRIES }
        // Keep a light pack when the primary country dump is huge (e.g. US); else include primary.
        val primary = ordered.firstOrNull()
        return buildList {
            if (primary != null && primary !in AIRWAVE_HEAVY_COUNTRIES) add(primary)
            addAll(light.filter { it != primary }.take(if (primary in AIRWAVE_HEAVY_COUNTRIES) 3 else 2))
        }.distinct().take(3)
    }

    suspend fun search(query: String, cursor: List<RadioSearchRequest>? = null): RadioSearchPage =
        withContext(Dispatchers.IO) {
            val local = if (cursor == null) {
                store.favorites().filter { radioStationMatchesSearch(it, query) }
            } else {
                emptyList()
            }
            val page = try {
                api.search(query, cursor)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (local.isEmpty()) throw error
                RadioSearchPage(emptyList(), radioSearchRequests(query), partialFailure = true)
            }
            page.copy(
                stations = filterAndRankRadioSearchResults(local + page.stations, query, requireLocalMatch = false),
            )
        }

    suspend fun favorites(): List<RadioStation> = store.favorites()

    fun observeFavorites() = store.observeFavorites()

    fun observeRecent() = store.observeRecent()

    suspend fun recent(): List<RadioStation> = store.recent()

    suspend fun setFavorite(station: RadioStation, favorite: Boolean): List<RadioStation> =
        store.setFavorite(station, favorite, now())

    suspend fun recordRecent(station: RadioStation): List<RadioStation> =
        store.recordRecent(station, now())

    suspend fun recordClick(stationUuid: String) = api.recordClick(stationUuid)

    suspend fun worldwideCountry(): String? = store.worldwideCountry()

    suspend fun setWorldwideCountry(code: String) = store.setWorldwideCountry(code)

    private data class CacheEntry(val stations: List<RadioStation>, val savedAt: Long)

    private companion object {
        const val MAX_CACHE_ENTRIES = 48
        const val STATION_CACHE_MS = 30 * 60 * 1_000L
        /** Country JSON packs that routinely exceed the Airwave download budget on a phone. */
        val AIRWAVE_HEAVY_COUNTRIES = setOf("US", "DE", "FR", "GB", "BR", "MX", "ES", "IT", "CA", "AU", "RU", "IN", "CN")
    }
}
