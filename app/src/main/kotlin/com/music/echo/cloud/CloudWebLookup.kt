package iad1tya.echo.music.cloud

import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.delay
import org.json.JSONObject

/**
 * Owner 2026-12-21 («si estoy escuchando música desde la nube y no tiene portada, y Aura puede identificar el artista, que ponga la
 * portada del artista o álbum que Aura identifique, en la mejor calidad, y todas las info que le falten a la canción a través de
 * internet»; «eso solo para los que no tengan portadas de la nube»): asks Deezer's public, keyless catalog (the one the artist pages
 * already read, [iad1tya.echo.music.utils.DeezerDiscography]) about a cloud song with no cover in its file or its folder.
 *
 * Only sure matches: the artist's name must be the tag's (accents, case and punctuation aside), and the album's or the song's title
 * must be the tag's too (a version in brackets aside). A song whose album is not known for sure gets its ARTIST's picture, never
 * another album's cover. Deezer's largest image (`cover_xl` / `picture_xl`, 1000×1000) is kept as an https URL: nothing is stored
 * on the phone but the URL, and the image loads like any other cover.
 *
 * Sent: the artist, the album or the song title, as typed in the file's tags. Nothing is logged (rule 4).
 */
/** One YouTube Music song result, as much of it as a cover needs. */
internal class YtmSong(val title: String, val artists: List<String>, val album: String?, val thumbnail: String?)

/** One YouTube Music artist result. */
internal class YtmArtist(val name: String, val thumbnail: String?)

/** YouTube Music searches, sent without the user's account. Null = not answered. */
internal interface CloudYtmSearch {
    suspend fun songs(query: String): List<YtmSong>?

    suspend fun artists(query: String): List<YtmArtist>?

    /** A search may go now (the app's shared YouTube search budget, row 1702). */
    fun mayAsk(): Boolean = true
}

/** `(url, params)` -> (HTTP status, body of a 2xx) or null when the request itself failed. */
internal typealias CloudWebFetch = suspend (String, Map<String, String>) -> Pair<Int, String?>?

internal object CloudWebLookup {
    private const val API = "https://api.deezer.com/"
    private const val SEARCH_LIMIT = "10"

    /** Deezer still refused after waiting (quota, 403/429): the rest of the lookups wait for the next run. */
    class Limited : Exception("deezer limited")

    private val MARKS = Regex("\\p{Mn}+")
    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")
    /** A bracketed EDITION note («(Deluxe)», «[Remastered 2011]»): the same recording or album. «(Live)», «(Acoustic)» are not. */
    private val EDITION = Regex(
        "\\s*[(\\[][^)\\]]*\\b(?:remaster(?:ed)?|deluxe|expanded|anniversary|edition|bonus|special)\\b[^)\\]]*[)\\]]",
        RegexOption.IGNORE_CASE,
    )

    /** Only a credited guest is split off («A feat. B»): «AC/DC», «Earth, Wind & Fire» or «Simon & Garfunkel» stay whole. */
    private val FEATURING = Regex("\\s+[(\\[]?(?:feat\\.?|ft\\.?|featuring)\\s+", RegexOption.IGNORE_CASE)
    private val VARIOUS = setOf("various artists", "various", "va", "varios artistas", "varios", "artistas varios")

    /** Deezer's documented quota is 50 requests per 5 s: one request at most every [PACE_MS], and a refusal waits [quotaWaitMs]. */
    private const val PACE_MS = 120L
    /** A var only so the tests need not wait for real. */
    internal var quotaWaitMs = 6_000L
    private const val QUOTA_RETRIES = 3

    @Volatile
    private var lastRequestAtMs = 0L

    /** A compilation's album artist: no artist picture stands for it. */
    fun isVarious(artist: String): Boolean = fold(artist) in VARIOUS

    fun fold(text: String): String =
        Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(MARKS, "").replace(NOT_WORD, " ").trim()

    /** The main artist of a tag such as «A feat. B» / «A (feat. B)». */
    fun primaryArtist(tag: String): String = tag.split(FEATURING).first().trim()

    fun sameArtist(candidate: String?, tag: String): Boolean {
        val theirs = fold(candidate.orEmpty())
        if (theirs.isEmpty()) return false
        return theirs == fold(tag) || theirs == fold(primaryArtist(tag))
    }

    /** Same title, or the same once an edition note («(Remastered 2011)», «(Deluxe)») is set aside; «(Live)» stays different. */
    fun sameTitle(candidate: String?, wanted: String): Boolean {
        val a = candidate.orEmpty()
        if (fold(a).isEmpty() || fold(wanted).isEmpty()) return false
        return fold(a) == fold(wanted) || fold(a.replace(EDITION, "")) == fold(wanted.replace(EDITION, ""))
    }

    /** Deezer's image URL when it is a real image: https, and not its placeholder (an empty image hash). */
    fun image(url: String?): String? = url?.trim()?.takeIf {
        it.startsWith("https://") && !it.contains("/cover//") && !it.contains("/artist//")
    }

    /** The `data` rows of a search answer; null when it is not one (Deezer reports its quota with a 200 and an `error`). */
    fun rows(body: String): List<JSONObject>? {
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return null
        if (o.has("error")) return null
        val data = o.optJSONArray("data") ?: return null
        return (0 until data.length()).mapNotNull { data.optJSONObject(it) }
    }

    fun isQuota(body: String): Boolean = runCatching { JSONObject(body).optJSONObject("error")?.optInt("code") == 4 }.getOrDefault(false)

    /** The album of [rows] (a `search/album` answer) by [artist] titled [album]; the exact title first. */
    fun pickAlbum(rows: List<JSONObject>, artist: String, album: String): JSONObject? {
        val byArtist = rows.filter { sameArtist(it.optJSONObject("artist")?.optString("name"), artist) && image(it.optString("cover_xl")) != null }
            .sortedBy { if (fold(it.optJSONObject("artist")?.optString("name").orEmpty()) == fold(artist)) 0 else 1 }
        return byArtist.firstOrNull { fold(it.optString("title")) == fold(album) } ?: byArtist.firstOrNull { sameTitle(it.optString("title"), album) }
    }

    /** The songs of [rows] (a `search/track` answer) by [artist] titled [title]. */
    fun matchingTracks(rows: List<JSONObject>, artist: String, title: String): List<JSONObject> = rows.filter { row ->
        sameArtist(row.optJSONObject("artist")?.optString("name"), artist) &&
            (sameTitle(row.optString("title"), title) || sameTitle(row.optString("title_short"), title))
    }

    /** The picture of the ONE artist of [rows] (a `search/artist` answer) named [artist]; null when none is, or two are. */
    fun pickArtistPicture(rows: List<JSONObject>, artist: String): String? {
        // The full name first: «Simon & Garfunkel» is never taken for a «Simon».
        val same = rows.filter { fold(it.optString("name")) == fold(artist) }.ifEmpty { rows.filter { sameArtist(it.optString("name"), artist) } }
        if (same.map { it.optString("id") }.distinct().size != 1) return null
        return image(same.first().optString("picture_xl"))
    }

    /** The year of an `album/<id>` answer (`release_date` = yyyy-MM-dd; Deezer writes 0000-00-00 when it does not know). */
    fun yearOf(body: String): Int? {
        val o = runCatching { JSONObject(body) }.getOrNull()?.takeIf { !it.has("error") } ?: return null
        return o.optString("release_date").take(4).toIntOrNull()?.takeIf { it in 1900..2100 }
    }

    /** A song with an album tag: its album's cover (and year when [needYear]), else its artist's picture. Null = not answered. */
    /**
     * Owner 2026-12-24 («si las canciones de mi nube no tienen portada, que las busque en YouTube Music, ya sea de la canción o del
     * artista»): the cover YouTube Music shows for the song itself — same title, one of its artists the tag's — at its largest. A song
     * of a known [album] takes it only from a result on that album (a single's cover is not the album's). Only the cover: the album
     * a song is filed under and its year stay Deezer's (row 1982). Null = no sure match, or not answered.
     */
    suspend fun songOnYouTubeMusic(ytm: CloudYtmSearch, artist: String, title: String, album: String?): CloudWebInfo? {
        if (isVarious(artist) || title.isBlank()) return null
        val rows = ytmPaced(ytm) { ytm.songs("$title ${primaryArtist(artist)}") } ?: return null
        val hit = rows.firstOrNull { row ->
            sameTitle(row.title, title) && row.artists.any { sameArtist(it, artist) } && bigYouTubeImage(row.thumbnail) != null &&
                (album == null || sameTitle(row.album, album))
        } ?: return null
        return CloudWebInfo(cover = bigYouTubeImage(hit.thumbnail))
    }

    /** The picture of the ONE YouTube Music artist named [artist] (the full name first), at its largest; null when none or two are. */
    suspend fun artistOnYouTubeMusic(ytm: CloudYtmSearch, artist: String): String? {
        if (isVarious(artist)) return null
        val rows = ytmPaced(ytm) { ytm.artists(primaryArtist(artist)) } ?: return null
        val same = rows.filter { fold(it.name) == fold(artist) }.ifEmpty { rows.filter { sameArtist(it.name, artist) } }
        return same.singleOrNull()?.thumbnail?.let(::bigYouTubeImage)
    }

    /**
     * A YouTube Music image URL at 1200 px (the largest size the app asks for), https only. A video frame (ytimg, what a song with
     * no artwork falls back to) is no cover; a yt3.ggpht avatar is kept as it is (rewriting it breaks its token).
     */
    fun bigYouTubeImage(url: String?): String? {
        val https = image(url) ?: return null
        if (https.contains("ytimg.com")) return null
        if (!https.contains("googleusercontent.com")) return https
        val base = https.substringBeforeLast('=', "")
        return if (base.isNotEmpty() && https.substringAfterLast('=').let { it.startsWith("w") || it.startsWith("s") }) "$base=w1200-h1200-p-l90-rj" else https
    }

    @Volatile
    private var lastYtmAtMs = 0L

    /**
     * One YouTube Music search at most every [YTM_PACE_MS], and only within the app's shared budget of YouTube searches
     * ([CloudYtmSearch.mayAsk], row 1702). A large library is a trickle from the user's IP, never a burst. Callers are one
     * index run at a time (its lock).
     */
    private const val YTM_PACE_MS = 5_000L

    private suspend fun <T> ytmPaced(ytm: CloudYtmSearch, search: suspend () -> T): T {
        val wait = lastYtmAtMs + YTM_PACE_MS - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        while (!ytm.mayAsk()) delay(YTM_PACE_MS)
        lastYtmAtMs = System.currentTimeMillis()
        return search()
    }

    suspend fun forAlbum(fetch: CloudWebFetch, artist: String, album: String, needYear: Boolean, ytm: CloudYtmSearch? = null): CloudWebInfo? {
        var found = search(fetch, "album", "artist:\"$artist\" album:\"$album\"") ?: return null
        // «Baby Nory Feat Ale…»: Deezer files the album under the main artist only.
        val main = primaryArtist(artist)
        if (pickAlbum(found, artist, album) == null && main != artist) found = search(fetch, "album", "artist:\"$main\" album:\"$album\"") ?: found
        val hit = pickAlbum(found, artist, album)
        if (hit != null) {
            val year = if (needYear) year(fetch, hit.optString("id")) else null
            return CloudWebInfo(cover = image(hit.optString("cover_xl")), year = year)
        }
        return artistOnly(fetch, artist, ytm)
    }

    /**
     * A song with no album tag: when every match of its artist and title is on ONE album, that album (name, cover, year when
     * [needYear]); on several, the artist's picture only (which album is meant is unknown). Null = not answered.
     */
    suspend fun forSong(fetch: CloudWebFetch, artist: String, title: String, needYear: Boolean, ytm: CloudYtmSearch? = null): CloudWebInfo? {
        var found = search(fetch, "track", "artist:\"$artist\" track:\"$title\"") ?: return null
        val main = primaryArtist(artist)
        if (matchingTracks(found, artist, title).isEmpty() && main != artist) found = search(fetch, "track", "artist:\"$main\" track:\"$title\"") ?: found
        val matches = matchingTracks(found, artist, title)
        val albums = matches.mapNotNull { it.optJSONObject("album") }.filter { image(it.optString("cover_xl")) != null }
            .distinctBy { it.optString("id") }
        if (albums.size == 1) {
            val album = albums.single()
            val year = if (needYear) year(fetch, album.optString("id")) else null
            return CloudWebInfo(cover = image(album.optString("cover_xl")), album = album.optString("title").takeIf { it.isNotBlank() }, year = year)
        }
        // Several albums: the artist's picture, only when every match is the same Deezer artist.
        val artists = matches.mapNotNull { it.optJSONObject("artist") }.distinctBy { it.optString("id") }
        val picture = artists.singleOrNull()?.let { image(it.optString("picture_xl")) }
        if (picture != null) return CloudWebInfo(cover = picture)
        return artistOnly(fetch, artist, ytm)
    }

    private suspend fun artistOnly(fetch: CloudWebFetch, artist: String, ytm: CloudYtmSearch? = null): CloudWebInfo? {
        if (isVarious(artist)) return CloudWebInfo()
        // Owner 2026-12-24: the artist's picture from YouTube Music first.
        if (ytm != null) artistOnYouTubeMusic(ytm, artist)?.let { return CloudWebInfo(cover = it) }
        val found = search(fetch, "artist", primaryArtist(artist)) ?: return null
        return CloudWebInfo(cover = pickArtistPicture(found, artist))
    }

    private suspend fun year(fetch: CloudWebFetch, albumId: String): Int? {
        if (albumId.isBlank() || !albumId.all(Char::isDigit)) return null
        val body = answer(fetch, API + "album/$albumId", emptyMap()) ?: return null
        return yearOf(body)
    }

    /** The rows of a search; null when it was not answered. Throws [Limited] when Deezer refuses for now. */
    private suspend fun search(fetch: CloudWebFetch, kind: String, query: String): List<JSONObject>? {
        val body = answer(fetch, API + "search/$kind", mapOf("q" to query, "limit" to SEARCH_LIMIT)) ?: return null
        return rows(body)
    }

    /** Paced under Deezer's quota; a refusal waits and asks again ([QUOTA_RETRIES] times) before giving up the run. */
    private suspend fun answer(fetch: CloudWebFetch, url: String, params: Map<String, String>): String? {
        repeat(QUOTA_RETRIES + 1) { attempt ->
            if (attempt > 0) delay(quotaWaitMs)
            val wait = lastRequestAtMs + PACE_MS - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            lastRequestAtMs = System.currentTimeMillis()
            val (status, body) = fetch(url, params) ?: return null
            val refused = status == 403 || status == 429 || (body != null && isQuota(body))
            if (!refused) return body
        }
        throw Limited()
    }
}
