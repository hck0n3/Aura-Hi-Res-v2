package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV
import com.music.innertube.pages.ArtistSection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Owner-approved «Videos musicales»: the artist's official music videos on the artist page — YouTube Music's own videos shelf with the
 * videos of the «Music Videos» shelf of the PUBLIC Apple Music artist page (no token) joined in, each one matched to its official YouTube
 * video ([pickMatch]); an Apple video with no match is not shown, and no video is shown twice. Nothing is played from Apple. The Apple
 * shelf is read from the page [iad1tya.echo.music.utils.AppleMusicArtistPage.fetch] already downloads; the matching runs in the artist
 * page's background searches ([iad1tya.echo.music.viewmodels.ArtistViewModel]); the screens join the result in at draw time
 * ([withAppleVideos]). Nothing here is logged (titles and artist names are user data, AGENTS rule 4).
 */
object ArtistMusicVideos {

    /** One video of Apple's «Music Videos» shelf: what the YouTube matching needs, nothing else. */
    data class AppleVideo(val appleId: String, val title: String, val year: Int?)

    /** What [resolve] found, and whether every search answered (a partial result is asked again on a later visit). */
    data class Resolved(val videos: List<SongItem>, val complete: Boolean)

    private val SERVER_DATA =
        Regex("""<script[^>]*id="serialized-server-data"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    /**
     * The «Music Videos» shelf (`.marker.MusicVideos-`) of an Apple Music artist page's HTML, in Apple's order (measured 2026-12-03: 12
     * `musicVideo` items, the title in `titleLinks`, the year as the subtitle). Empty when the page has no such shelf or another shape.
     */
    internal fun parseApple(html: String): List<AppleVideo> = runCatching {
        val raw = SERVER_DATA.find(html)?.groupValues?.get(1) ?: return@runCatching emptyList()
        val sections = json.parseToJsonElement(raw).obj()?.get("data").arr()?.firstOrNull().obj()?.get("data").obj()?.get("sections").arr()
            ?: return@runCatching emptyList()
        sections.mapNotNull { it.obj() }
            .filter { it["id"].str()?.substringAfter(".marker.", "")?.substringBefore('-') == "MusicVideos" }
            .flatMap { it["items"].arr().orEmpty().mapNotNull { item -> item.obj()?.let(::videoOf) } }
            .distinctBy { it.appleId }
    }.getOrDefault(emptyList())

    private fun videoOf(item: JsonObject): AppleVideo? {
        val descriptor = item["contentDescriptor"].obj() ?: return null
        if (descriptor["kind"].str() != "musicVideo") return null
        val id = descriptor["identifiers"].obj()?.get("storeAdamID").str() ?: item["id"].str() ?: return null
        val title = item["titleLinks"].arr()?.firstOrNull().obj()?.get("title").str() ?: item["title"].str() ?: return null
        val year = item["subtitleLinks"].arr()?.firstOrNull().obj()?.get("title").str()?.trim()?.takeIf { it.length == 4 }?.toIntOrNull()
        return AppleVideo(id, title.trim(), year)
    }

    private val BRACKETED_PART = Regex("""[(\[]([^)\]]*)[)\]]""")

    /** A bracketed part that only says the upload is the official video («(Official Music Video)», «[Video Oficial]»). */
    private val OFFICIAL_TAG = Regex(
        """^(?:official (?:music )?video(?: clip)?|official (?:hd|4k) video|video ?clip oficial|video oficial|clip officiel)(?: (?:hd|4k))?$""",
    )

    /**
     * The key two video titles are compared on: accents, case and punctuation aside, without a leading «<artist> - » and without the
     * brackets that only say it is the official video. Any other bracket stays: «WE PRAY (TINI Version)» is not «WE PRAY».
     */
    internal fun titleKey(title: String, artistName: String): String {
        var text = title
        val dash = text.indexOf(" - ")
        if (dash > 0 && ArtistDiscography.fold(text.substring(0, dash)) == ArtistDiscography.fold(artistName)) text = text.substring(dash + 3)
        text = BRACKETED_PART.replace(text) { part ->
            if (OFFICIAL_TAG.matches(ArtistDiscography.fold(part.groupValues[1]))) " " else part.value
        }
        return ArtistDiscography.fold(text)
    }

    private fun credited(song: SongItem, artistName: String, artistChannelId: String?): Boolean {
        val wanted = ArtistDiscography.fold(artistName)
        return song.artists.any { (artistChannelId != null && it.id == artistChannelId) || ArtistDiscography.fold(it.name) == wanted }
    }

    /**
     * The YouTube video of the Apple video [apple] among [candidates] (a YouTube Music video search, in its order): the first OFFICIAL music
     * video (`MUSIC_VIDEO_TYPE_OMV`) credited to the artist whose [titleKey] is Apple's. YouTube Music writes «ALL MY LOVE» for the video
     * and for its «Directors' Cut» alike (measured 2026-12-03), so a version Apple names in brackets only matches a title that names it too.
     */
    internal fun pickMatch(apple: AppleVideo, candidates: List<SongItem>, artistName: String, artistChannelId: String?): SongItem? {
        val key = titleKey(apple.title, artistName)
        if (key.isEmpty()) return null
        return candidates.firstOrNull { song ->
            song.musicVideoType == MUSIC_VIDEO_TYPE_OMV && !song.unavailable && credited(song, artistName, artistChannelId) &&
                titleKey(song.title, artistName) == key
        }
    }

    private val VIDEO_WORD = Regex("""\bvideo""")
    private val LIVE_WORD = Regex("""\b(?:live|vivo|directo|concert|concierto)\b""")

    /** The page's music videos shelf: YouTube Music's «Vídeos» / «Videos» (or Aura's «Videos oficiales»), not its live performances. */
    internal fun isMusicVideosShelf(section: ArtistSection): Boolean {
        val title = ArtistDiscography.fold(section.title)
        return VIDEO_WORD.containsMatchIn(title) && !LIVE_WORD.containsMatchIn(title) && section.items.isNotEmpty() &&
            section.items.all { it is SongItem } && section.items.any { (it as SongItem).isVideoSong }
    }

    /**
     * [sections] with the Apple videos matched on YouTube ([apple]) joined in: after the videos of the page's music videos shelf, which
     * keeps its title and its «ver todos»; a shelf named [newShelfTitle] when the page has none. A video already on that shelf (the same
     * id or the same [titleKey]) is not added again. [sections] itself when nothing is added.
     */
    fun withAppleVideos(sections: List<ArtistSection>, apple: List<SongItem>, artistName: String, newShelfTitle: String): List<ArtistSection> {
        if (apple.isEmpty()) return sections
        val at = sections.indexOfFirst(::isMusicVideosShelf)
        val shelf = sections.getOrNull(at)
        val ids = shelf?.items.orEmpty().mapTo(HashSet()) { it.id }
        val keys = shelf?.items.orEmpty().mapTo(HashSet()) { titleKey(it.title, artistName) }
        val added = apple.filter { video ->
            val key = titleKey(video.title, artistName)
            ids.add(video.id) && (key.isEmpty() || keys.add(key))
        }
        if (added.isEmpty()) return sections
        if (shelf == null) return sections + ArtistSection(title = newShelfTitle, items = added, moreEndpoint = null)
        return sections.toMutableList().also { it[at] = shelf.copy(items = shelf.items + added) }
    }

    /**
     * Matches [apple] on YouTube, one [search] at a time (`<artist> <title>`): an Apple video whose title the page's shelf already shows
     * ([shownTitleKeys]) or that an earlier one of the same title asked for costs no search. [onFound] gets the videos found so far, in
     * Apple's order, after each new one. A null answer is a search that went unanswered (the result is then not [Resolved.complete]).
     */
    suspend fun resolve(
        apple: List<AppleVideo>,
        artistName: String,
        artistChannelId: String?,
        shownTitleKeys: Set<String>,
        search: suspend (String) -> List<SongItem>?,
        onFound: (List<SongItem>) -> Unit = {},
    ): Resolved {
        val found = ArrayList<SongItem>()
        val asked = HashSet<String>()
        var complete = true
        for (video in apple) {
            val key = titleKey(video.title, artistName)
            if (key.isEmpty() || key in shownTitleKeys || !asked.add(key)) continue
            val candidates = search("$artistName ${video.title}")
            if (candidates == null) {
                complete = false
                continue
            }
            val match = pickMatch(video, candidates, artistName, artistChannelId) ?: continue
            if (found.none { it.id == match.id }) {
                found.add(match)
                onFound(found.toList())
            }
        }
        return Resolved(found, complete)
    }

    /** At most this many artists' matched videos are kept for the session. */
    private const val MAX_ARTISTS = 100

    private val states = object : LinkedHashMap<String, MutableStateFlow<List<SongItem>>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MutableStateFlow<List<SongItem>>>?) =
            (size > MAX_ARTISTS).also { evict -> if (evict && eldest != null) done.remove(eldest.key) }
    }
    private val done = HashSet<String>()

    private fun flowOf(artistId: String): MutableStateFlow<List<SongItem>> =
        synchronized(states) { states.getOrPut(artistId) { MutableStateFlow(emptyList()) } }

    /** The Apple videos of the artist [artistId] matched on YouTube this session (none until [load] finds them). */
    fun state(artistId: String): StateFlow<List<SongItem>> = flowOf(artistId)

    /**
     * Matches the artist's Apple videos once a session ([resolve]); a run that went partly unanswered keeps what it found and is run
     * again on the next call. [sections] are the artist page's shelves (its music videos shelf's titles cost no search).
     */
    suspend fun load(
        artistId: String,
        apple: List<AppleVideo>,
        artistName: String,
        artistChannelId: String?,
        sections: List<ArtistSection>,
        search: suspend (String) -> List<SongItem>?,
    ) {
        if (apple.isEmpty() || synchronized(states) { artistId in done }) return
        val flow = flowOf(artistId)
        val shown = sections.firstOrNull(::isMusicVideosShelf)?.items.orEmpty().mapTo(HashSet()) { titleKey(it.title, artistName) }
        val earlier = flow.value
        val resolved = resolve(apple, artistName, artistChannelId, shown, search) { partial ->
            flow.value = (partial + earlier).distinctBy { it.id }
        }
        flow.value = (resolved.videos + earlier).distinctBy { it.id }
        if (resolved.complete) synchronized(states) { done.add(artistId) }
    }
}
