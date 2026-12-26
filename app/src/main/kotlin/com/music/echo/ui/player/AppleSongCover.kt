package iad1tya.echo.music.ui.player

import iad1tya.echo.music.canvas.AppleMusicCatalog
import iad1tya.echo.music.playback.NoRepeatKey
import iad1tya.echo.music.ui.screens.artist.ArtistDiscography
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import iad1tya.echo.music.utils.AppleMusicAlbumPage
import java.net.URI
import java.net.URLEncoder
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Row 2282 (owner 2026-12-26, «solo quiero portadas de alta calidad»): the record cover, in Apple's store, of a song someone uploaded
 * as a video. Only the same artist, title, version and length (never a compilation) counts. Nothing is logged.
 */
internal object AppleSongCover {
    data class Row(val title: String, val artist: String, val album: String, val durationMs: Long, val url: String)

    /** [complete] false: a request failed or the length is not known yet, so «not there» is not an answer. */
    class Answer(val cover: Row?, val complete: Boolean)

    private const val LENGTH_SLACK_MS = 6_000L
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val UPLOAD_TITLE = Regex("""^(.+?)\s[-–—]\s(.+)$""")
    private val COMPILATION = Regex(
        """#\s*1\b|\b(mejor(es)?|grandes|[ée]xitos|best of|greatest|hits|essentials?|collection|colecci[óo]n|antolog[íi]a|anthology|top \d+|karaoke|tribut[eo]|various|varios|playlist)\b""",
        RegexOption.IGNORE_CASE,
    )

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    private fun JsonElement?.long(): Long? = (this as? JsonPrimitive)?.longOrNull

    fun isAppleCover(url: String): Boolean = runCatching {
        URI(url).let { it.scheme == "https" && it.host.endsWith(".mzstatic.com") }
    }.getOrDefault(false)

    private fun row(title: String?, artist: String?, album: String?, durationMs: Long?, art: String?): Row? {
        val url = art?.let { "${it.substringBeforeLast('/')}/1200x1200bb.jpg" }?.takeIf(::isAppleCover) ?: return null
        return Row(title ?: return null, artist ?: return null, album ?: return null, durationMs ?: return null, url)
    }

    fun catalogRows(body: String): List<Row>? = runCatching {
        val results = json.parseToJsonElement(body).obj()?.get("results").obj() ?: return@runCatching null
        results["songs"].obj()?.get("data").arr().orEmpty().mapNotNull { song ->
            val o = song.obj()?.get("attributes").obj() ?: return@mapNotNull null
            row(o["name"].str(), o["artistName"].str(), o["albumName"].str(), o["durationInMillis"].long(), o["artwork"].obj()?.get("url").str())
        }
    }.getOrNull()

    fun itunesRows(body: String): List<Row>? = runCatching {
        json.parseToJsonElement(body.trim()).obj()?.get("results").arr()?.mapNotNull { song ->
            val o = song.obj() ?: return@mapNotNull null
            row(o["trackName"].str(), o["artistName"].str(), o["collectionName"].str(), o["trackTimeMillis"].long(), o["artworkUrl100"].str())
        }
    }.getOrNull()

    /** Title to artist: the ones an upload writes in its title («Ricardo Montaner - Tan Enamorados»), then the song's own. */
    fun names(title: String, artist: String?): List<Pair<String, String>> {
        val written = UPLOAD_TITLE.find(title.trim())?.let { it.groupValues[2] to it.groupValues[1] }
        val own = artist?.takeIf { it.isNotBlank() }?.let { title to it }
        val known = written != null && own != null && AppleMusicAlbumPage.sameArtist(written.second, own.second)
        return listOfNotNull(written, own.takeUnless { known }).filter { NoRepeatKey.normalizeTitle(it.first).isNotEmpty() }
    }

    private fun isSong(row: Row, name: Pair<String, String>): Boolean =
        AppleMusicAlbumPage.sameArtist(row.artist, name.second) &&
            NoRepeatKey.normalizeTitle(row.title) == NoRepeatKey.normalizeTitle(name.first)

    fun pick(rows: List<Row>, name: Pair<String, String>, album: String?, durationSec: Int): Row? {
        val same = rows.filter { row ->
            abs(row.durationMs - durationSec * 1000L) <= LENGTH_SLACK_MS && isSong(row, name) &&
                if (album.isNullOrBlank()) !COMPILATION.containsMatchIn(row.album) else ArtistExtraSources.sameTitle(row.album, album)
        }
        return same.firstOrNull { ArtistDiscography.fold(it.title) == ArtistDiscography.fold(name.first) } ?: same.firstOrNull()
    }

    /** Each of [names] in the [country] store, then in the «us» one, until one has the cover. [durationSec] is asked once a song matches. */
    suspend fun find(names: List<Pair<String, String>>, album: String?, country: String, durationSec: suspend () -> Int?): Answer {
        var complete = true
        for (name in names) {
            for (store in listOf(country, "us").distinct()) {
                val rows = ask("${name.second} ${NoRepeatKey.normalizeTitle(name.first)}", store)
                if (rows == null) complete = false
                if (rows == null || rows.none { isSong(it, name) }) continue
                val seconds = durationSec() ?: return Answer(null, complete = false)
                pick(rows, name, album, seconds)?.let { return Answer(it, complete = true) }
            }
        }
        return Answer(null, complete)
    }

    private suspend fun ask(term: String, store: String): List<Row>? =
        AppleMusicCatalog.get("/v1/catalog/$store/search?term=${URLEncoder.encode(term, "UTF-8")}&types=songs&limit=25")?.let(::catalogRows)
            ?: AppleMusicAlbumPage.getText(
                "https://itunes.apple.com/search",
                mapOf("term" to term, "entity" to "song", "country" to store, "limit" to "25"),
            )?.let(::itunesRows)
}
