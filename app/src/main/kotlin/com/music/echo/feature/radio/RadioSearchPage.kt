package iad1tya.echo.music.feature.radio

import java.util.Locale

/**
 * Adapted from LUC4N3X/Levyra-deepsound@e9896d6eb642ea86963924f9c63b0218c065d8ab (GPL-3.0)
 * `feature/radio/RadioSearchPage.kt`.
 */
data class RadioSearchRequest(
    val field: String,
    val value: String,
    val offset: Int = 0,
    val tokenFallback: Boolean = false,
)

data class RadioStationPage(val stations: List<RadioStation>, val rawCount: Int)

data class RadioSearchPage(
    val stations: List<RadioStation>,
    val next: List<RadioSearchRequest>,
    val partialFailure: Boolean = false,
)

internal fun radioSearchRequests(query: String): List<RadioSearchRequest> = buildList {
    listOf("name", "country", "language", "tag").forEach { add(RadioSearchRequest(it, query)) }
    val normalized = normalizeRadioName(query)
    if (normalized.isNotBlank() && !normalized.equals(query, true)) {
        add(RadioSearchRequest("name", normalized))
    }
    radioSearchRequestTokens(query).take(4).forEach { token ->
        add(RadioSearchRequest("name", token, tokenFallback = true))
    }
}.distinctBy { it.field to it.value.lowercase(Locale.ROOT) }
