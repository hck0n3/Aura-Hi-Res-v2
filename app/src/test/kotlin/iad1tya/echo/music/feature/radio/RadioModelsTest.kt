package iad1tya.echo.music.feature.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Adapted from LUC4N3X/Levyra-deepsound@e9896d6eb642ea86963924f9c63b0218c065d8ab (GPL-3.0)
 * `feature/radio/RadioModelsTest.kt` — URL policy and ranking guards only.
 */
class RadioModelsTest {
    @Test
    fun streamPolicyAllowsPublicHttpsAndRejectsCleartextOrLocalTargets() {
        assertTrue(RadioUrlPolicy.isAllowed("https://stream.example.org/live.mp3"))
        // Aura forbids cleartext app-wide (network_security_config).
        assertFalse(RadioUrlPolicy.isAllowed("http://stream.example.org/live.mp3"))
        assertFalse(RadioUrlPolicy.isAllowed("http://93.184.216.34:8000/radio"))
        assertFalse(RadioUrlPolicy.isAllowed("file:///data/local/tmp/audio"))
        assertFalse(RadioUrlPolicy.isAllowed("http://localhost:8000/live"))
        assertFalse(RadioUrlPolicy.isAllowed("https://user:pass@example.org/live"))
    }

    @Test
    fun rankingDropsPlaylistOnlyUrls() {
        val direct = station(uuid = "a", name = "Direct", streamUrl = "https://cdn.example.org/live")
        val playlist = station(uuid = "b", name = "Playlist", streamUrl = "https://cdn.example.org/live.m3u")
        assertEquals(listOf("a"), filterAndRankRadioStations(listOf(direct, playlist)).map { it.uuid })
    }

    @Test
    fun safeFaviconUrlRejectsUnsafeTargetsAndAcceptsPublicHttp() {
        val base = station(uuid = "test-station")
        assertEquals("", base.copy(faviconUrl = "http://127.0.0.1/icon.png").safeFaviconUrl)
        assertEquals("", base.copy(faviconUrl = "http://192.168.1.1/icon.png").safeFaviconUrl)
        assertEquals("", base.copy(faviconUrl = "file:///data/local/tmp/icon.png").safeFaviconUrl)
        assertEquals(
            "https://radio.example/icon.png",
            base.copy(faviconUrl = "https://radio.example/icon.png").safeFaviconUrl,
        )
    }

    @Test
    fun preferredStreamPrefersResolvedWhenAllowed() {
        val station = station(
            streamUrl = "http://example.org/fallback",
            resolvedStreamUrl = "https://cdn.example.org/live",
        )
        assertEquals("https://cdn.example.org/live", station.preferredStreamUrl)
        assertEquals("https://cdn.example.org/live", station.toMediaMetadata().id)
    }

    @Test
    fun rankingKeepsHealthyPlayableStationsOnly() {
        val ok = station(uuid = "a", name = "Alpha FM", votes = 10, lastCheckOk = true)
        val broken = station(uuid = "b", name = "Broken", votes = 99, lastCheckOk = false)
        val noStream = station(
            uuid = "c",
            name = "Silent",
            streamUrl = "",
            resolvedStreamUrl = "",
            lastCheckOk = true,
        )
        val ranked = filterAndRankRadioStations(listOf(broken, noStream, ok))
        assertEquals(listOf("a"), ranked.map { it.uuid })
    }

    @Test
    fun deviceLocaleSpanishPrefersSpanishSpeakingCountries() {
        val preference = RadioLanguagePreferences.forLanguage("es")
        assertEquals("ES", preference.primaryCountry)
        assertTrue(preference.preferredCountries.contains("HN"))
    }

    private fun station(
        uuid: String = "uuid",
        name: String = "Station",
        streamUrl: String = "https://stream.example.org/live",
        resolvedStreamUrl: String = "",
        faviconUrl: String = "",
        votes: Int = 0,
        lastCheckOk: Boolean = true,
    ) = RadioStation(
        uuid = uuid,
        name = name,
        streamUrl = streamUrl,
        resolvedStreamUrl = resolvedStreamUrl,
        faviconUrl = faviconUrl,
        homepageUrl = "",
        country = "Example",
        countryCode = "EX",
        language = "English",
        tags = emptyList(),
        codec = "MP3",
        bitrateKbps = 128,
        votes = votes,
        clickCount = 0,
        lastCheckOk = lastCheckOk,
    )
}
