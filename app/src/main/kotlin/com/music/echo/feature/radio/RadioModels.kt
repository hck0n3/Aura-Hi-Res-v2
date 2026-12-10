package iad1tya.echo.music.feature.radio

import iad1tya.echo.music.models.MediaMetadata
import java.net.URI
import java.text.Normalizer
import java.util.Locale

/**
 * Adapted from LUC4N3X/Levyra-deepsound@e9896d6eb642ea86963924f9c63b0218c065d8ab (GPL-3.0)
 * `feature/radio/RadioModels.kt` — station model, URL policy, ranking and search matching only.
 * Levyra Track / artwork / retry / custom-station surfaces are not copied.
 */

internal const val LIVE_RADIO_SOURCE = "Live Radio"

data class RadioStation(
    val uuid: String,
    val name: String,
    val streamUrl: String,
    val resolvedStreamUrl: String,
    val faviconUrl: String,
    val homepageUrl: String,
    val country: String,
    val countryCode: String,
    val language: String,
    val tags: List<String>,
    val codec: String,
    val bitrateKbps: Int,
    val votes: Int,
    val clickCount: Int,
    val lastCheckOk: Boolean,
    val lastPlayedAt: Long = 0L,
    val addedAt: Long = 0L,
) {
    val preferredStreamUrl: String
        get() = resolvedStreamUrl.takeIf(RadioUrlPolicy::isAllowed)
            ?: streamUrl.takeIf(RadioUrlPolicy::isAllowed)
            .orEmpty()

    val safeFaviconUrl: String
        get() = faviconUrl.takeIf(RadioUrlPolicy::isAllowed).orEmpty()

    val qualityLabel: String
        get() = listOfNotNull(
            codec.trim().takeIf { it.isNotBlank() && !it.equals("UNKNOWN", ignoreCase = true) },
            bitrateKbps.takeIf { it > 0 }?.let { "$it kbps" },
        ).joinToString(" / ")
}

data class RadioDirectoryEntry(
    val name: String,
    val code: String = "",
    val stationCount: Int,
)

data class RadioFilter(
    val category: RadioCategory = RadioCategory.Popular,
    val countryCode: String? = null,
    val language: String? = null,
    val offset: Int = 0,
    val limit: Int = 32,
)

data class RadioLanguagePreference(
    val languageCode: String,
    val radioLanguages: List<String>,
    val preferredCountries: List<String>,
) {
    val primaryCountry: String get() = preferredCountries.first()
}

object RadioLanguagePreferences {
    private val values = listOf(
        preference("en", "English", "GB", "US", "CA", "AU", "IE", "NZ"),
        preference("es", "Spanish", "ES", "MX", "AR", "CO", "CL", "PE", "HN"),
        preference("pt", "Portuguese", "PT", "BR", "AO"),
        preference("fr", "French", "FR", "BE", "CA", "CH", "SN"),
        preference("de", "German", "DE", "AT", "CH"),
        preference("it", "Italian", "IT", "CH", "SM"),
        preference("nl", "Dutch", "NL", "BE"),
        preference("pl", "Polish", "PL"),
        preference("ru", "Russian", "RU", "BY", "KZ"),
        preference("ar", "Arabic", "SA", "EG", "AE", "MA", "DZ", "JO", "LB"),
        preference("ja", "Japanese", "JP"),
        preference("ko", "Korean", "KR"),
        preference("zh", "Chinese", "CN", "TW", "HK", "SG"),
        preference("hi", "Hindi", "IN"),
        preference("tr", "Turkish", "TR"),
    ).associateBy { it.languageCode }

    fun forLanguage(code: String): RadioLanguagePreference {
        val normalized = code.trim().lowercase(Locale.ROOT).substringBefore('-').take(8)
        return values[normalized] ?: values.getValue("en")
    }

    fun forDeviceLocale(locale: Locale = Locale.getDefault()): RadioLanguagePreference =
        forLanguage(locale.language)

    private fun preference(code: String, language: String, vararg countries: String) =
        RadioLanguagePreference(code, listOf(language), countries.toList())
}

object RadioUrlPolicy {
    private val privateIpv4Ranges = listOf(
        Regex("^10\\."),
        Regex("^127\\."),
        Regex("^169\\.254\\."),
        Regex("^192\\.168\\."),
        Regex("^172\\.(1[6-9]|2[0-9]|3[01])\\."),
        Regex("^100\\.(6[4-9]|[7-9][0-9]|1[0-2][0-9])\\."),
    )

    /**
     * HTTPS only: Aura's [network_security_config] forbids cleartext app-wide, so an http:// stream
     * would fail at play time even though RadioBrowser lists many of them.
     */
    fun isAllowed(value: String): Boolean {
        val uri = runCatching { URI(value.trim()) }.getOrNull() ?: return false
        if (uri.scheme?.lowercase(Locale.ROOT) != "https") return false
        if (!uri.userInfo.isNullOrBlank() || uri.host.isNullOrBlank()) return false
        if (uri.port != -1 && uri.port !in 1..65535) return false
        val host = uri.host.lowercase(Locale.ROOT).removePrefix("[").removeSuffix("]")
        if (host.all(Char::isDigit)) return false
        if (host == "localhost" || host.endsWith(".localhost") || host == "0.0.0.0" || host == "::1") return false
        if (privateIpv4Ranges.any { it.containsMatchIn(host) }) return false
        if (host.endsWith(".local") || host.endsWith(".internal")) return false
        if (host.startsWith("fc") || host.startsWith("fd") || host.startsWith("fe80")) return false
        return true
    }
}

private val radioPlaylistExtensions = listOf(".pls", ".m3u", ".asx", ".xspf", ".ram", ".wax")

internal fun isRadioPlaylistUrl(value: String): Boolean {
    val path = runCatching { URI(value.trim()).path }.getOrNull().orEmpty().lowercase(Locale.ROOT)
    return radioPlaylistExtensions.any(path::endsWith)
}

private val radioNameSeparatorPattern = Regex("[^\\p{L}\\p{N}]+")
private val radioCombiningMarkPattern = Regex("\\p{Mn}+")
private val radioApostrophePattern = Regex("['’ʼ`´]")

internal fun normalizeRadioName(value: String): String =
    Normalizer.normalize(value.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(radioCombiningMarkPattern, "")
        .replace(radioApostrophePattern, "")
        .replace(radioNameSeparatorPattern, " ")
        .trim()

internal fun radioSearchTokens(value: String): List<String> =
    normalizeRadioName(value)
        .split(' ')
        .map(String::trim)
        .filter { it.length >= 2 }
        .distinct()
        .take(8)

private val genericRadioSearchTokens = setOf("fm", "am", "radio", "the")

internal fun radioSearchRequestTokens(value: String): List<String> =
    radioSearchTokens(value)
        .filterNot(genericRadioSearchTokens::contains)
        .sortedByDescending(String::length)

internal fun radioStationMatchesSearch(station: RadioStation, query: String): Boolean {
    val allTokens = radioSearchTokens(query)
    val tokens = allTokens.filterNot(genericRadioSearchTokens::contains).ifEmpty { allTokens }
    if (tokens.isEmpty()) return false
    val searchable = normalizeRadioName(
        listOf(
            station.name,
            station.country,
            station.countryCode,
            station.language,
            station.tags.joinToString(" "),
        ).joinToString(" "),
    )
    return tokens.all { token -> searchable.contains(token) }
}

internal fun radioStationScore(station: RadioStation): Long {
    val codecScore = when (station.codec.uppercase(Locale.ROOT)) {
        "AAC", "AAC+", "MP3", "OGG", "OPUS", "FLAC" -> 4_000L
        else -> 0L
    }
    val bitrateScore = when (station.bitrateKbps) {
        in 48..320 -> 3_000L
        in 24..512 -> 1_000L
        else -> 0L
    }
    val httpsScore = if (station.preferredStreamUrl.startsWith("https://", true)) 2_000L else 0L
    return station.votes.toLong().coerceAtMost(200_000L) * 12L +
        station.clickCount.toLong().coerceAtMost(1_000_000L) + codecScore + bitrateScore + httpsScore
}

internal fun filterAndRankRadioStations(stations: List<RadioStation>): List<RadioStation> =
    distinctRadioStations(
        stations.asSequence()
            .filter { it.lastCheckOk }
            .filter { it.uuid.isNotBlank() && it.name.trim().length in 2..160 }
            .filter { it.preferredStreamUrl.isNotBlank() }
            // Aura has no playlist unwrap yet (Levyra's LiveRadioPlaylistDataSource) — skip .m3u/.pls.
            .filter { !isRadioPlaylistUrl(it.preferredStreamUrl) }
            .sortedByDescending(::radioStationScore)
            .toList(),
    )

internal fun filterAndRankRadioSearchResults(
    stations: List<RadioStation>,
    query: String,
    requireLocalMatch: Boolean = true,
): List<RadioStation> {
    val normalizedQuery = normalizeRadioName(query)
    val tokens = radioSearchTokens(query)
    return distinctRadioStations(
        stations.asSequence()
            .filter { it.uuid.isNotBlank() && it.name.isNotBlank() }
            .filter { it.preferredStreamUrl.isNotBlank() }
            .filter { !isRadioPlaylistUrl(it.preferredStreamUrl) }
            .filter { !requireLocalMatch || radioStationMatchesSearch(it, query) }
            .map { it to radioSearchScore(it, normalizedQuery, tokens) }
            .sortedByDescending { it.second }
            .map { it.first }
            .toList(),
    )
}

private fun radioSearchScore(station: RadioStation, normalizedQuery: String, tokens: List<String>): Long {
    val name = normalizeRadioName(station.name)
    val health = if (station.lastCheckOk) 1_000_000L else 0L
    val relevance = when {
        name == normalizedQuery -> 30_000_000L
        name.startsWith(normalizedQuery) -> 20_000_000L
        tokens.all(name::contains) -> 10_000_000L
        else -> 0L
    }
    return health + relevance + radioStationScore(station)
}

private fun distinctRadioStations(ranked: List<RadioStation>): List<RadioStation> {
    val seenUuids = hashSetOf<String>()
    val seenStreams = hashSetOf<String>()
    return ranked.filter { station ->
        val streamUri = runCatching { URI(station.preferredStreamUrl) }.getOrNull()
        val stream = streamUri?.let {
            "${it.host.orEmpty().lowercase(Locale.ROOT)}:${it.port}${it.path.orEmpty().trimEnd('/', ';')}?${it.query.orEmpty()}"
        } ?: station.preferredStreamUrl
        seenUuids.add(station.uuid.lowercase(Locale.ROOT)) && seenStreams.add(stream)
    }
}

/** Play through Aura's existing direct-URL path (same as podcasts: mediaId is the stream URL). */
fun RadioStation.toMediaMetadata(): MediaMetadata {
    val artist = country.ifBlank { language }.ifBlank { LIVE_RADIO_SOURCE }
    return MediaMetadata(
        id = preferredStreamUrl,
        title = name,
        artists = listOf(MediaMetadata.Artist(id = null, name = artist)),
        duration = -1,
        thumbnailUrl = safeFaviconUrl.takeIf { it.isNotBlank() },
        album = qualityLabel.takeIf { it.isNotBlank() }?.let { MediaMetadata.Album(id = "live-radio:$uuid", title = it) },
    )
}
