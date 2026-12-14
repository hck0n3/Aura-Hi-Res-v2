package iad1tya.echo.music.lyrics

import android.content.Context
import iad1tya.echo.music.constants.EnableNeteaseKey
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.HttpHeaders
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Parameters
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import timber.log.Timber

/**
 * Netease Cloud Music (music.163.com): a search, the hit closest in length, then its LRC.
 * Adapted from SimoHypers/limusic `netease_get` (GPL-3.0).
 */
object NeteaseLyricsProvider : LyricsProvider {
    override val name = "Netease"

    private const val REFERER = "https://music.163.com/"

    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableNeteaseKey] ?: true

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> {
        val check = LyricsSongCheck(title, artist, duration)
        return lyricsFor(title, artist, duration, check).let(check::verdict)
            .onFailure { e -> Timber.tag(name).d("Lyrics fetch failed: ${e.message}") }
    }

    /**
     * Row 1233 (review): the manual «Buscar letra» panel is the user's way out when the check turns the right song away
     * (another spelling, an alias, a radio edit), so here it lists the hit closest in length unchecked, as before row 1233.
     */
    override suspend fun getAllLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
        callback: (String) -> Unit,
    ) {
        lyricsFor(title, artist, duration, check = null)
            .onFailure { e -> Timber.tag(name).d("Lyrics fetch failed: ${e.message}") }
            .onSuccess(callback)
    }

    /** The search, the pick ([check] null: unchecked) and the lyrics. */
    private suspend fun lyricsFor(title: String, artist: String, duration: Int, check: LyricsSongCheck?): Result<String> =
        LyricsSourceSupport.fetch {
            // POST /api/search/get: the GET /api/search/get/web form answers an encrypted blob (limusic).
            val search = LyricsSourceSupport.client.post("https://music.163.com/api/search/get") {
                header(HttpHeaders.UserAgent, LyricsSourceSupport.USER_AGENT)
                header("Referer", REFERER)
                setBody(FormDataContent(Parameters.build {
                    append("s", "$title $artist")
                    append("type", "1")
                    append("limit", "5")
                    append("offset", "0")
                }))
            }.bodyAsText()
            val songId = pickSongId(search, duration, title, artist, check) ?: throw LyricsSourceMiss("No Netease match")
            val lyric = LyricsSourceSupport.client.get("https://music.163.com/api/song/lyric") {
                header(HttpHeaders.UserAgent, LyricsSourceSupport.USER_AGENT)
                header("Referer", REFERER)
                parameter("id", songId)
                parameter("lv", 1)
                parameter("kv", 1)
                parameter("tv", -1)
            }.bodyAsText()
            lyricFrom(lyric) ?: throw LyricsSourceMiss("Lyrics unavailable")
        }

    /**
     * `result.songs[]`; Netease reports `duration` in milliseconds. Only the hits that are this song
     * ([LyricsSongMatch], row 1233: `name`, `artists[].name`), then the closest in length.
     */
    internal fun pickSongId(
        searchBody: String,
        durationSeconds: Int,
        title: String,
        artist: String,
        check: LyricsSongCheck? = LyricsSongCheck(title, artist, durationSeconds),
    ): Long? {
        val root = Json.parseToJsonElement(searchBody) as? JsonObject ?: return null
        val songs = ((root["result"] as? JsonObject)?.get("songs") as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            .orEmpty()
            .filter { song ->
                check == null || check.accepts(
                    (song["name"] as? JsonPrimitive)?.contentOrNull,
                    (song["artists"] as? JsonArray)
                        ?.mapNotNull { ((it as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull }
                        ?.joinToString(", "),
                    (song["duration"] as? JsonPrimitive)?.longOrNull?.let { it / 1000.0 },
                )
            }
        val hit = LyricsSourceSupport.bestByDuration(durationSeconds, songs) { song ->
            (song["duration"] as? JsonPrimitive)?.longOrNull?.let { it / 1000.0 }
        }
        return (hit?.get("id") as? JsonPrimitive)?.longOrNull
    }

    /** `lrc.lyric`, keeping only its timestamped lines. */
    internal fun lyricFrom(lyricBody: String): String? {
        val root = Json.parseToJsonElement(lyricBody) as? JsonObject ?: return null
        val lrc = ((root["lrc"] as? JsonObject)?.get("lyric") as? JsonPrimitive)?.contentOrNull ?: return null
        return LyricsSourceSupport.timedLrc(lrc)
    }
}
