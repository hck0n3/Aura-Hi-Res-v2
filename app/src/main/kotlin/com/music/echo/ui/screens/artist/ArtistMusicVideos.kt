package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV
import com.music.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_UGC
import com.music.innertube.pages.ArtistSection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    /**
     * One item of the «Music Videos» shelf (`.marker.MusicVideos-`) of an Apple Music artist page, read by
     * [iad1tya.echo.music.utils.AppleMusicArtistPage.parse] in its one pass over the page (measured 2026-12-03: 12 `musicVideo` items,
     * the title in `titleLinks`, the year as the subtitle). Null for anything that is not a music video.
     */
    internal fun videoOf(item: JsonObject): AppleVideo? {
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

    /** Words that say an upload is not the music video wherever they are in its title (folded: no accents, lower case). */
    private val NOT_A_VIDEO_ANYWHERE = Regex(
        """\b(?:lyrics?|video ?lyrics?|v[ií]deo l[ií]rico|lirik|paroles|visuali[sz]er|karaoke|official audio|audio oficial|audio official|""" +
            """instrumental oficial|8d audio|sped up|slowed|official trailer|behind the scenes|making of)\b""",
    )

    /** Words that say it only in brackets or after a dash or a bar: «(Letra)», «- Audio», «[Visualizador]», «| Video Letra». */
    private val NOT_A_VIDEO_PART = Regex(
        """^(?:(?:con |video (?:con )?|official |oficial )?letras?|(?:official |oficial )?audio|visualizador|instrumental|pista|playback|""" +
            """(?:official )?teaser|(?:official )?trailer|detras de camaras)\b""",
    )

    /**
     * Owner 2026-12-22 («en la discografía del artista verifica que solo videos oficiales estén, no quiero nada de video lyrics; ni otros
     * videos que no sean oficiales»): whether [song] is a music video at all — not an upload by anyone (`MUSIC_VIDEO_TYPE_UGC`), and not a
     * lyric video, an audio-only upload, a visualizer, a karaoke or an instrumental, which YouTube Music files as the artist's videos
     * too (measured 2026-12-22: Lauren Daigle's «Light Of The World (Lyric Video)», «Lauren Daigle - Ego (Official Lyric Video)», Natan
     * El Profeta's «Natan El Profeta - Olvidarla (video lyric)», «… - Bendecido (Audio Oficial)», «Instrumental Oficial CHULETA», all
     * `MUSIC_VIDEO_TYPE_OMV` on the artist's own videos shelf).
     */
    fun isOfficialVideo(song: SongItem): Boolean {
        if (song.musicVideoType == MUSIC_VIDEO_TYPE_UGC) return false
        val title = ArtistDiscography.fold(song.title)
        if (NOT_A_VIDEO_ANYWHERE.containsMatchIn(title)) return false
        val parts = BRACKETED_PART.findAll(song.title).map { it.groupValues[1] } +
            song.title.split(" - ", " | ").drop(1).asSequence()
        return parts.none { NOT_A_VIDEO_PART.containsMatchIn(ArtistDiscography.fold(it)) }
    }

    private val LYRICS_LIST = Regex("""\b(?:lyrics?|video ?lyrics?|videos? (?:con )?letras?|con letras?|videos? liricos?)\b""")

    /** Owner 2026-12-22: a playlist of lyric videos (Funky's «Video Letras», measured 2026-12-22), by its title. */
    fun isLyricsList(title: String): Boolean = LYRICS_LIST.containsMatchIn(ArtistDiscography.fold(title))

    /** [items] without the playlists of lyric videos ([isLyricsList]). */
    fun withoutLyricsLists(items: List<com.music.innertube.models.YTItem>): List<com.music.innertube.models.YTItem> =
        items.filter { it !is com.music.innertube.models.PlaylistItem || !isLyricsList(it.title) }

    /** [items] without the videos that are not music videos ([isOfficialVideo]); anything that is not a video stays. */
    fun officialOnly(items: List<com.music.innertube.models.YTItem>): List<com.music.innertube.models.YTItem> =
        items.filter { it !is SongItem || !it.isVideoSong || isOfficialVideo(it) }

    private val VIDEO_WORD = Regex("""\bvideo""")
    private val LIVE_WORD = Regex("""\b(?:live|vivo|directo|concert|concierto)\b""")

    /** The page's music videos shelf: YouTube Music's «Vídeos» / «Videos» (or Aura's «Videos oficiales»), not its live performances. */
    internal fun isMusicVideosShelf(section: ArtistSection): Boolean {
        val title = ArtistDiscography.fold(section.title)
        return VIDEO_WORD.containsMatchIn(title) && !LIVE_WORD.containsMatchIn(title) && section.items.isNotEmpty() &&
            section.items.all { it is SongItem } && section.items.any { (it as SongItem).isVideoSong }
    }

    /**
     * [sections] with the Apple videos matched on YouTube ([apple]) joined in: after the videos of the page's first music videos shelf,
     * which keeps its title and its «ver todos»; a shelf named [newShelfTitle] when the page has none. A video already on ANY music videos
     * shelf of the page (the same id or the same [titleKey]) is not added again. [sections] itself when nothing is added.
     */
    fun withAppleVideos(sections: List<ArtistSection>, apple: List<SongItem>, artistName: String, newShelfTitle: String): List<ArtistSection> {
        val sections = officialShelves(sections)
        val apple = apple.filter(::isOfficialVideo)
        if (apple.isEmpty()) return sections
        val shelves = sections.filter(::isMusicVideosShelf)
        val ids = shelves.flatMap { it.items }.mapTo(HashSet()) { it.id }
        val keys = shownTitleKeys(shelves, artistName)
        val added = apple.filter { video ->
            val key = titleKey(video.title, artistName)
            ids.add(video.id) && (key.isEmpty() || keys.add(key))
        }
        if (added.isEmpty()) return sections
        val at = sections.indexOfFirst(::isMusicVideosShelf)
        if (at < 0) return sections + ArtistSection(title = newShelfTitle, items = added, moreEndpoint = null)
        return sections.toMutableList().also { it[at] = it[at].copy(items = it[at].items + added) }
    }

    /**
     * Owner 2026-12-22: a shelf of the artist's videos — his music videos or his live performances ([LIVE_WORD]), the songs flagged as
     * videos — never a songs shelf.
     */
    fun isVideosShelf(title: String, items: List<com.music.innertube.models.YTItem>): Boolean {
        val folded = ArtistDiscography.fold(title)
        return (VIDEO_WORD.containsMatchIn(folded) || LIVE_WORD.containsMatchIn(folded)) && items.isNotEmpty() &&
            items.all { it is SongItem } && items.any { (it as SongItem).isVideoSong }
    }

    /** Owner 2026-12-22: the page's videos shelves ([isVideosShelf]) with only the music videos ([officialOnly]) and no shelf with a playlist of lyric videos ([isLyricsList]); a shelf left with none goes. */
    private fun officialShelves(sections: List<ArtistSection>): List<ArtistSection> {
        fun officialItems(section: ArtistSection) =
            withoutLyricsLists(if (isVideosShelf(section.title, section.items)) officialOnly(section.items) else section.items)
        return if (sections.none { officialItems(it).size != it.items.size }) sections else sections.mapNotNull { section ->
            val kept = officialItems(section)
            when {
                kept.size == section.items.size -> section
                kept.isEmpty() -> null
                else -> section.copy(items = kept)
            }
        }
    }

    /** The [titleKey]s of the videos on [shelves] (the page's music videos shelves). */
    private fun shownTitleKeys(shelves: List<ArtistSection>, artistName: String): HashSet<String> =
        shelves.flatMap { it.items }.mapTo(HashSet()) { titleKey(it.title, artistName) }

    /**
     * Matches [apple] on YouTube, one [search] at a time (`<artist> <title>`): an Apple video whose title the page's shelves already show
     * ([shownTitleKeys]), that an earlier one of the same title asked for, or that an earlier run already had answered ([answered]: its
     * match, or null for none) costs no search. Every answer is written to [answered]. [onFound] gets the videos found so far, in Apple's
     * order, after each new one. A null answer is a search that went unanswered (the result is then not [Resolved.complete]).
     */
    suspend fun resolve(
        apple: List<AppleVideo>,
        artistName: String,
        artistChannelId: String?,
        shownTitleKeys: Set<String>,
        search: suspend (String) -> List<SongItem>?,
        answered: MutableMap<String, SongItem?> = HashMap(),
        onFound: (List<SongItem>) -> Unit = {},
    ): Resolved {
        val found = ArrayList<SongItem>()
        val asked = HashSet<String>()
        var complete = true
        for (video in apple) {
            val key = titleKey(video.title, artistName)
            if (key.isEmpty() || key in shownTitleKeys || !asked.add(key)) continue
            val match = if (answered.containsKey(key)) {
                answered[key]
            } else {
                val candidates = search("$artistName ${video.title}")
                if (candidates == null) {
                    complete = false
                    continue
                }
                pickMatch(video, candidates, artistName, artistChannelId).also { answered[key] = it }
            } ?: continue
            if (found.none { it.id == match.id }) {
                found.add(match)
                onFound(found.toList())
            }
        }
        return Resolved(found, complete)
    }

    /** At most this many artists are kept for the session. */
    private const val MAX_ARTISTS = 100

    /** One artist's session state: its Apple shelf once read, the searches answered, whether it is matched or being matched. */
    private class Entry {
        val videos = MutableStateFlow<List<SongItem>>(emptyList())
        @Volatile var apple: List<AppleVideo>? = null
        val answered = HashMap<String, SongItem?>()
        @Volatile var done = false
        @Volatile var running = false
    }

    private val entries = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > MAX_ARTISTS
    }

    private fun entryOf(artistId: String): Entry = synchronized(entries) { entries.getOrPut(artistId) { Entry() } }

    /** The Apple videos of the artist [artistId] matched on YouTube this session (none until [load] finds them). */
    fun state(artistId: String): StateFlow<List<SongItem>> = entryOf(artistId).videos

    /** Keeps the artist's Apple «Music Videos» shelf for the session, so a later visit can go on matching it without Apple. */
    fun keep(artistId: String, apple: List<AppleVideo>) {
        entryOf(artistId).apple = apple
    }

    /** Owner 2026-12-04: the artist's Apple videos once every one was answered (an empty list when Apple has none); null until then. */
    fun completed(artistId: String): List<SongItem>? = entryOf(artistId).let { entry ->
        when {
            entry.done -> entry.videos.value
            entry.apple?.isEmpty() == true -> emptyList()
            else -> null
        }
    }

    /**
     * Owner 2026-12-04: the copy kept on the phone of [completed] is shown at once — [final] (checked less than a day ago): as this
     * session's answer. Nothing changes once this session matched some.
     */
    fun restore(artistId: String, videos: List<SongItem>, final: Boolean, answered: Map<String, SongItem> = emptyMap()) {
        val entry = entryOf(artistId)
        synchronized(entry) {
            if (entry.done || entry.running || entry.videos.value.isNotEmpty()) return
            // Review fix: the videos already found are no search on the next check.
            for ((key, match) in answered) entry.answered.putIfAbsent(key, match)
            entry.videos.value = videos
            if (final) entry.done = true
        }
    }

    /** The videos found so far, by title key (a copy; empty when it could not be taken while a run writes). */
    fun answers(artistId: String): Map<String, SongItem> = entryOf(artistId).let { entry ->
        runCatching { HashMap(entry.answered).filterValues { it != null }.mapValues { it.value!! } }.getOrDefault(emptyMap())
    }

    /** Whether the artist has Apple videos still to match ([keep] read some, and no run answered them all yet). */
    fun pending(artistId: String): Boolean = entryOf(artistId).let { !it.done && !it.apple.isNullOrEmpty() }

    /**
     * Matches the artist's kept Apple videos ([keep]) once a session ([resolve]), one run at a time. A run stopped midway (the page left,
     * a search unanswered) keeps what it found and its answers: the next one asks only the rest. [sections] are the artist page's shelves.
     */
    suspend fun load(
        artistId: String,
        artistName: String,
        artistChannelId: String?,
        sections: List<ArtistSection>,
        search: suspend (String) -> List<SongItem>?,
    ) {
        val entry = entryOf(artistId)
        val apple = entry.apple
        if (apple.isNullOrEmpty() || entry.done) return
        synchronized(entry) {
            if (entry.running) return
            entry.running = true
        }
        try {
            val shown = shownTitleKeys(sections.filter(::isMusicVideosShelf), artistName)
            val resolved = resolve(apple, artistName, artistChannelId, shown, search, entry.answered) { partial -> entry.videos.value = partial }
            entry.videos.value = resolved.videos
            if (resolved.complete) entry.done = true
        } finally {
            entry.running = false
        }
    }
}
