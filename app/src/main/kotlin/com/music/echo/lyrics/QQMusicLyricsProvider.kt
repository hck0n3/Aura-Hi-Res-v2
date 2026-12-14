package iad1tya.echo.music.lyrics

import android.content.Context
import iad1tya.echo.music.constants.EnableQQMusicKey
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.HttpHeaders
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import timber.log.Timber
import java.nio.ByteBuffer
import java.util.Base64

/**
 * QQ Music (y.qq.com): the search box's suggestions (the full search wants a signed request), one batch
 * song-detail call for their lengths, the hit closest in length, then its LRC.
 * Adapted from SimoHypers/limusic `qqmusic_get` (GPL-3.0).
 */
object QQMusicLyricsProvider : LyricsProvider {
    override val name = "QQMusic"

    private const val REFERER = "https://y.qq.com/"
    private val SONG_MID = Regex("[A-Za-z0-9]+")

    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableQQMusicKey] ?: true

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
            val found = LyricsSourceSupport.client.get("https://c.y.qq.com/splcloud/fcgi-bin/smartbox_new.fcg") {
                header(HttpHeaders.UserAgent, LyricsSourceSupport.USER_AGENT)
                header("Referer", REFERER)
                parameter("format", "json")
                parameter("key", "$title $artist")
            }.bodyAsText()
            val mids = songMids(found)
            if (mids.isEmpty()) throw LyricsSourceMiss("No QQ Music match")
            val detail = LyricsSourceSupport.client.get(
                "https://c.y.qq.com/v8/fcg-bin/fcg_play_single_song.fcg?format=json&songmid=${mids.joinToString(",")}"
            ) {
                header(HttpHeaders.UserAgent, LyricsSourceSupport.USER_AGENT)
                header("Referer", REFERER)
            }.bodyAsText()
            val mid = pickMid(detail, duration, title, artist, check) ?: throw LyricsSourceMiss("No QQ Music match")
            val lyric = LyricsSourceSupport.client.get(
                "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=$mid&format=json&nobase64=1"
            ) {
                header(HttpHeaders.UserAgent, LyricsSourceSupport.USER_AGENT)
                header("Referer", REFERER)
            }.bodyAsText()
            lyricFrom(lyric) ?: throw LyricsSourceMiss("Lyrics unavailable")
        }

    /** `data.song.itemlist[].mid`; only plain alphanumeric mids, since they go into a URL as they are. */
    internal fun songMids(smartboxBody: String): List<String> {
        val root = Json.parseToJsonElement(smartboxBody) as? JsonObject ?: return emptyList()
        val items = (((root["data"] as? JsonObject)?.get("song") as? JsonObject)?.get("itemlist") as? JsonArray)
            .orEmpty()
        return items.mapNotNull { ((it as? JsonObject)?.get("mid") as? JsonPrimitive)?.contentOrNull }
            .filter { SONG_MID.matches(it) }
    }

    /**
     * `data[]`; QQ reports the length in whole seconds, as `interval`. Only the songs that are this song
     * ([LyricsSongMatch], row 1233: `title`, which carries the version «(Remix)», «(Live …)» that `name` leaves out, or
     * `name` when `title` is missing or blank; `singer[].name`), then the closest in length.
     */
    internal fun pickMid(
        detailBody: String,
        durationSeconds: Int,
        title: String,
        artist: String,
        check: LyricsSongCheck? = LyricsSongCheck(title, artist, durationSeconds),
    ): String? {
        val root = Json.parseToJsonElement(detailBody) as? JsonObject ?: return null
        val songs = (root["data"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
            .filter { song ->
                check == null || check.accepts(
                    (song["title"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: (song["name"] as? JsonPrimitive)?.contentOrNull,
                    (song["singer"] as? JsonArray)
                        ?.mapNotNull { ((it as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull }
                        ?.joinToString(", "),
                    (song["interval"] as? JsonPrimitive)?.longOrNull?.toDouble(),
                )
            }
        val hit = LyricsSourceSupport.bestByDuration(durationSeconds, songs) { song ->
            (song["interval"] as? JsonPrimitive)?.longOrNull?.toDouble()
        }
        return (hit?.get("mid") as? JsonPrimitive)?.contentOrNull?.takeIf { SONG_MID.matches(it) }
    }

    /** `lyric`, base64-decoded when it is base64 (limusic decodes it even with `nobase64=1`), timed lines only. */
    internal fun lyricFrom(lyricBody: String): String? {
        val root = Json.parseToJsonElement(lyricBody) as? JsonObject ?: return null
        val raw = (root["lyric"] as? JsonPrimitive)?.contentOrNull ?: return null
        val decoded = runCatching {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(Base64.getDecoder().decode(raw))).toString()
        }.getOrNull()
        return LyricsSourceSupport.timedLrc(decoded ?: raw)
    }
}
