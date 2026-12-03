package iad1tya.echo.music.spotify

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03: «me meto a esta lista ("This Is Michael Jackson") y no hay nada», «a veces las carga incompletas». The fixture is the
 * REAL anonymous-token `fetchPlaylist` answer for «This Is Michael Jackson» (37i9dQZF1DZ06evO1SVXaM, offset 0, limit 50) fetched on
 * 2026-12-03, trimmed to the fields read; its first three entries keep Spotify's newer `itemV3` shape too.
 */
class SpotifyPlaylistPageTest {

    private fun response(): JsonObject {
        val text = requireNotNull(javaClass.getResource("/spotify/fetch_playlist_this_is_michael_jackson.json")).readText()
        return Json.parseToJsonElement(text).jsonObject
    }

    /** [response] with its entries replaced by [edit] of them. */
    private fun withEntries(edit: (List<JsonObject>) -> List<JsonObject>): JsonObject {
        val root = response()
        val playlist = root["data"]!!.jsonObject["playlistV2"]!!.jsonObject
        val content = playlist["content"]!!.jsonObject
        val entries = edit(content["items"]!!.jsonArray.map { it.jsonObject })
        val newContent = JsonObject(content + ("items" to JsonArray(entries)))
        return JsonObject(mapOf("data" to JsonObject(mapOf("playlistV2" to JsonObject(playlist + ("content" to newContent))))))
    }

    @Test
    fun `the artist page finds This Is Michael Jackson`() {
        val text = requireNotNull(javaClass.getResource("/spotify/artist_overview_michael_jackson.json")).readText()
        val union = Json.parseToJsonElement(text).jsonObject["data"]!!.jsonObject["artistUnion"]!!.jsonObject
        val info = requireNotNull(SpotifyArtistInfo.parseOverview(union, "3fMbdgg4jU18AjLCKBhRSm", "Michael Jackson"))
        assertEquals("37i9dQZF1DZ06evO1SVXaM", info.thisIs?.id)
    }

    @Test
    fun `every track of the real page is read, with its length`() {
        val page = Spotify.parsePlaylistPage(response(), limit = 50, offset = 0)
        assertEquals(50, page.total)
        assertEquals(50, page.rawCount)
        assertEquals(50, page.items.size)
        val tracks = page.items.map { requireNotNull(it.track) }
        assertTrue(tracks.all { it.name.isNotBlank() && it.artists.isNotEmpty() })
        // Spotify sends the length as `trackDuration` now: read as 0 before, so the strict matching had no duration for any track.
        assertTrue(tracks.all { it.durationMs > 0 })
        val first = tracks.first()
        assertEquals("Billie Jean", first.name)
        assertEquals("7J1uxwnxfQLu4APicE5Rnj", first.id)
        assertEquals(293_802, first.durationMs)
        assertEquals(listOf("Michael Jackson"), first.artists.map { it.name })
        assertEquals("Thriller", first.album?.name)
        assertEquals(listOf("Michael Jackson", "Akon"), tracks.first { it.name == "Hold My Hand (with Akon)" }.artists.map { it.name })
    }

    @Test
    fun `an entry Spotify sends only in its itemV3 shape is still read`() {
        val expected = Spotify.parsePlaylistPage(response(), 50, 0).items.take(3).map { requireNotNull(it.track) }
        val onlyV3 = withEntries { entries -> entries.mapIndexed { i, e -> if (i < 3) JsonObject(e - "itemV2") else e } }
        val read = Spotify.parsePlaylistPage(onlyV3, 50, 0)
        assertEquals(50, read.items.size)
        read.items.take(3).map { requireNotNull(it.track) }.zip(expected).forEach { (got, want) ->
            assertEquals(want.name, got.name)
            assertEquals(want.id, got.id)
            assertEquals(want.artists.map { it.name }, got.artists.map { it.name })
            assertEquals(want.album?.name, got.album?.name)
            assertEquals(want.durationMs, got.durationMs)
        }
    }

    @Test
    fun `an entry that is no song keeps its place, so paging never stops early`() {
        val odd = withEntries { entries ->
            entries.mapIndexed { i, e -> if (i == 5) buildJsonObject { put("uid", "x") } else e }
        }
        val page = Spotify.parsePlaylistPage(odd, 50, 0)
        assertEquals(50, page.rawCount)
        assertEquals(50, page.items.size)
        assertNull(page.items[5].track)
        assertEquals("Rock with You - Single Version", page.items[6].track?.name)
    }
}
