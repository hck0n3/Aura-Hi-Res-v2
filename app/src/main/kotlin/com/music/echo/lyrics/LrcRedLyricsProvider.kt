package iad1tya.echo.music.lyrics

import android.content.Context
import iad1tya.echo.music.betterlyrics.TTMLParser
import iad1tya.echo.music.constants.EnableLrcRedKey
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

/**
 * lrc.red: a search by "title artist", the hit that is the same song (same name, an artist in common, a
 * length within [DURATION_TOLERANCE_SECONDS]), then its TTML, word- or line-timed. The TTML goes through
 * the same [TTMLParser] as BetterLyrics, so word timings reach the karaoke sweep (rows 233/234).
 * Adapted from mostafaalagamy/Metrolist `LrcredLyricsProvider` and maxrave-dev/core `LyricsSourceSearch.lrcRed`
 * (GPL-3.0).
 */
object LrcRedLyricsProvider : LyricsProvider {
    override val name = "lrc.red"

    private const val SEARCH_URL = "https://lrc.red/api/v1"
    private const val ORIGIN = "https://lrc.red"

    /** The length window the SimpMusic provider uses. */
    private const val DURATION_TOLERANCE_SECONDS = 10.0

    /** Within this, two hits count as the same recording and the word-timed one is preferred (Metrolist's window). */
    private const val SAME_RECORDING_SECONDS = 2.0

    /** Hits whose TTML is fetched before giving up: one more if the best one cannot be read. */
    private const val MAX_LOOKUPS = 2

    private val json by lazy { Json { ignoreUnknownKeys = true } }

    @Serializable
    internal data class SearchAnswer(
        val results: List<Hit> = emptyList(),
    )

    @Serializable
    internal data class Hit(
        @SerialName("track_name") val trackName: String? = null,
        @SerialName("artist_name") val artistName: String? = null,
        val duration: Double? = null,
        val lyricsUrl: String? = null,
        /** "word", "line" or "none". */
        @SerialName("timing_type") val timingType: String? = null,
    )

    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableLrcRedKey] ?: true

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> =
        LyricsSourceSupport.fetch {
            val query = "$title $artist".trim()
            if (query.isEmpty()) throw LyricsSourceMiss("No query")
            val search = LyricsSourceSupport.client.get(SEARCH_URL) {
                header(HttpHeaders.UserAgent, LyricsSourceSupport.USER_AGENT)
                parameter("q", query)
            }.bodyAsText()
            val urls = pickLyricsUrls(search, title, artist, duration)
            if (urls.isEmpty()) throw LyricsSourceMiss("No lrc.red match")
            var failure: Exception? = null
            for (url in urls) {
                try {
                    val ttml = LyricsSourceSupport.client.get(url) {
                        header(HttpHeaders.UserAgent, LyricsSourceSupport.USER_AGENT)
                    }.bodyAsText()
                    ttmlToLrc(ttml)?.let { return@fetch it }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // One copy that cannot be read does not hide the next one.
                    failure = e
                }
            }
            throw failure ?: LyricsSourceMiss("Lyrics unavailable")
        }.onFailure { e -> Timber.tag(name).d("Lyrics fetch failed: ${e.message}") }

    /**
     * The lyrics URLs of the hits that are this song, best first. Only lrc.red's own URLs, since they are
     * fetched as they come. A hit too far off in length is rejected; with no length on our side, length
     * does not decide.
     */
    internal fun pickLyricsUrls(searchBody: String, title: String, artist: String, durationSeconds: Int): List<String> {
        val wantedTitle = titleKey(title)
        if (wantedTitle.isEmpty()) return emptyList()
        val wantedArtists = artistKeys(artist)
        return json.decodeFromString<SearchAnswer>(searchBody).results
            .mapNotNull { hit ->
                val url = hit.lyricsUrl?.trim()?.let { if (it.startsWith("/")) ORIGIN + it else it }
                    ?.takeIf { it.startsWith("$ORIGIN/") } ?: return@mapNotNull null
                if (hit.timingType != "word" && hit.timingType != "line") return@mapNotNull null
                if (titleKey(hit.trackName.orEmpty()) != wantedTitle) return@mapNotNull null
                val theirArtists = artistKeys(hit.artistName.orEmpty())
                if (wantedArtists.isNotEmpty() && theirArtists.isNotEmpty() &&
                    wantedArtists.none { ours -> theirArtists.any { it == ours || it.contains(ours) || ours.contains(it) } }
                ) return@mapNotNull null
                val theirSeconds = hit.duration
                val gap = when {
                    durationSeconds <= 0 -> 0.0
                    theirSeconds == null || theirSeconds <= 0 -> Double.POSITIVE_INFINITY
                    else -> abs(theirSeconds - durationSeconds)
                }
                if (gap.isFinite() && gap > DURATION_TOLERANCE_SECONDS) return@mapNotNull null
                Triple(url, hit.timingType == "word", gap)
            }
            .sortedWith(
                compareBy<Triple<String, Boolean, Double>> { it.third > SAME_RECORDING_SECONDS }
                    .thenByDescending { it.second }
                    .thenBy { it.third },
            )
            .map { it.first }
            .distinct()
            .take(MAX_LOOKUPS)
    }

    /** Aura's lyric carrier from lrc.red's TTML: `[mm:ss.cc]` lines, each followed by its word timings when it has them. */
    internal fun ttmlToLrc(ttml: String): String? {
        val lines = TTMLParser.parseTTML(ttml)
        if (lines.isEmpty()) return null
        return TTMLParser.toLRC(lines).trimEnd().ifBlank { null }
    }

    private val BRACKETED_VERSION_NOISE =
        Regex("""[(\[]\s*(?:feat\.?|ft\.?|with|prod\.?)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

    /**
     * A remaster mark and nothing else, in brackets or after " - ", with its year before or after:
     * "(Remastered 2011)", "(2011 Remaster)", "[2009 Digital Remaster]", "- Remastered 2011". A bracket that also
     * says something else ("(Live / Remastered 2011)") stays, so it can still tell a recording apart.
     */
    private val REMASTER_MARK = Regex(
        """(?:[(\[]\s*|\s[-–—]\s+)(?:\d{4}\s+)?(?:digital(?:ly)?\s+)?remaster(?:ed)?(?:\s+(?:in\s+)?\d{4})?(?:\s+version)?\s*(?:[)\]]|$)""",
        RegexOption.IGNORE_CASE,
    )
    private val TRAILING_FEATURE = Regex("""\s(?:feat\.?|ft\.?)\s.*$""", RegexOption.IGNORE_CASE)
    private val ARTIST_SEPARATOR = Regex("""[,&/]|\b(?:feat\.?|ft\.?|with|x)\b""", RegexOption.IGNORE_CASE)
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")

    /**
     * The title as compared: lowercase, punctuation gone, and without the credits and remaster marks that do
     * not change the recording. "(Live)", "(Acoustic)" or "(Remix)" stay, so another recording never matches.
     */
    private fun titleKey(title: String): String =
        normalize(title.replace(BRACKETED_VERSION_NOISE, " ").replace(REMASTER_MARK, " ").replace(TRAILING_FEATURE, ""))

    private fun artistKeys(artist: String): List<String> =
        artist.split(ARTIST_SEPARATOR).map(::normalize).filter { it.isNotEmpty() }

    private fun normalize(text: String): String = text.lowercase().replace(NON_WORD, " ").trim()
}
