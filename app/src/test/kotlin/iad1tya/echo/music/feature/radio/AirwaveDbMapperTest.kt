package iad1tya.echo.music.feature.radio

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AirwaveDbMapperTest {
    @Test
    fun prefersRadioBrowserUuidSoMergesDedupeAgainstPrimaryCatalog() {
        val station = JSONObject(SAMPLE_RB).toAirwaveRadioStation()!!
        assertEquals("d5bc0c1b-53f2-43a2-ae65-7b7e39cd478b", station.uuid)
        assertEquals("https://stream.zeno.fm/yg1gkzwabzzuv", station.preferredStreamUrl)
        assertTrue(station.tags.any { it.equals("pop", true) })
    }

    @Test
    fun verifiedOnlyStationKeepsAirwaveIdAndHttpsStream() {
        val station = JSONObject(SAMPLE_VERIFIED).toAirwaveRadioStation()!!
        assertEquals("awb_verified_only_001", station.uuid)
        assertEquals("https://cdn.example.org/verified.mp3", station.preferredStreamUrl)
        assertEquals(50, station.votes)
    }

    @Test
    fun dropsCleartextAndPlaylistOnlyStreams() {
        assertNull(JSONObject(SAMPLE_HTTP_ONLY).toAirwaveRadioStation())
        assertNull(JSONObject(SAMPLE_PLAYLIST_ONLY).toAirwaveRadioStation())
    }

    @Test
    fun rockChipMapsToAirwaveRockCategory() {
        assertEquals("rock", RadioCategory.Rock.airwaveCategoryId)
        assertNull(RadioCategory.Popular.airwaveCategoryId)
    }

    private companion object {
        const val SAMPLE_RB = """
        {
          "id": "awb_2128d51f07119d9396b9",
          "name": "1 FM Hits Radio",
          "country": "HN",
          "languages": ["es"],
          "categories": ["pop"],
          "tags": ["hits"],
          "homepage": "https://example.org/",
          "favicon": "https://example.org/icon.png",
          "streams": [{
            "id": "aws_1",
            "url": "https://stream.zeno.fm/yg1gkzwabzzuv",
            "codec": "mp3",
            "bitrate": 128,
            "sources": ["radio-browser"],
            "sourceIds": ["d5bc0c1b-53f2-43a2-ae65-7b7e39cd478b"],
            "lastCheckOk": true
          }]
        }
        """.trimIndent()

        const val SAMPLE_VERIFIED = """
        {
          "id": "awb_verified_only_001",
          "name": "Verified Extra",
          "country": "PT",
          "languages": ["pt"],
          "categories": ["jazz"],
          "tags": [],
          "favicon": "",
          "streams": [{
            "id": "aws_2",
            "url": "https://cdn.example.org/verified.mp3",
            "codec": "aac",
            "bitrate": 96,
            "sources": ["verified-radio-streams"],
            "sourceIds": ["vrs-1"],
            "lastCheckOk": true
          }]
        }
        """.trimIndent()

        const val SAMPLE_HTTP_ONLY = """
        {
          "id": "awb_http",
          "name": "Cleartext",
          "country": "HN",
          "languages": ["es"],
          "categories": [],
          "tags": [],
          "streams": [{
            "url": "http://stream.example.org/live",
            "sources": ["verified-radio-streams"],
            "sourceIds": ["x"],
            "lastCheckOk": true
          }]
        }
        """.trimIndent()

        const val SAMPLE_PLAYLIST_ONLY = """
        {
          "id": "awb_pls",
          "name": "Playlist",
          "country": "HN",
          "languages": ["es"],
          "categories": [],
          "tags": [],
          "streams": [{
            "url": "https://cdn.example.org/live.m3u",
            "sources": ["verified-radio-streams"],
            "sourceIds": ["y"],
            "lastCheckOk": true
          }]
        }
        """.trimIndent()
    }
}
