package com.music.innertube.pages

import com.music.innertube.models.Album
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.MusicResponsiveHeaderRenderer
import com.music.innertube.models.MusicResponsiveListItemRenderer
import com.music.innertube.models.SectionListRenderer
import com.music.innertube.models.SongItem
import com.music.innertube.models.getContinuation
import com.music.innertube.models.getItems
import com.music.innertube.models.oddElements
import com.music.innertube.models.response.BrowseResponse
import com.music.innertube.models.splitBySeparator
import com.music.innertube.utils.parseTime

data class AlbumPage(
    val album: AlbumItem,
    val songs: List<SongItem>,
    val otherVersions: List<AlbumItem>,
    val releasesForYou: List<AlbumItem> = emptyList(),
    val description: String? = null,
    val descriptionRuns: List<com.music.innertube.models.Run>? = null,
    /** The header subtitle's first run: the release type as YouTube words it in the request's `hl` («Single», «EP», «Album»…). */
    val typeText: String? = null,
    /** Aura row 1039: the songs the header says the album has («23 songs • 1 hour»), its unplayable ones included; null when not said. */
    val declaredSongCount: Int? = null,
) {
    companion object {
        fun getPlaylistId(response: BrowseResponse): String? {
            var playlistId = response.microformat?.microformatDataRenderer?.urlCanonical?.substringAfterLast('=')
            if (playlistId == null)
            {
                playlistId = response.header?.musicDetailHeaderRenderer?.menu?.menuRenderer?.topLevelButtons?.firstOrNull()
                    ?.buttonRenderer?.navigationEndpoint?.watchPlaylistEndpoint?.playlistId
            }
            return playlistId
        }

        fun getTitle(response: BrowseResponse): String? {
            val title = getHeader(response)?.title ?: response.header?.musicDetailHeaderRenderer?.title
            return title?.runs?.firstOrNull()?.text
        }

        fun getYear(response: BrowseResponse): Int? {
            val title = getHeader(response)?.subtitle ?: response.header?.musicDetailHeaderRenderer?.subtitle
            return title?.runs?.lastOrNull()?.text?.toIntOrNull()
        }

        fun getTypeText(header: MusicResponsiveHeaderRenderer?): String? =
            header?.subtitle?.runs?.firstOrNull()?.text

        /**
         * Aura row 1039: the leading number of the header's second subtitle when it is «count • length» («23 songs», «23 canciones»,
         * «23曲»): the album's own song count. Null for any other shape.
         */
        fun getDeclaredSongCount(header: MusicResponsiveHeaderRenderer?): Int? {
            val runs = header?.secondSubtitle?.runs ?: return null
            if (runs.size < 3) return null
            val text = runs.first().text.trim()
            val digits = text.takeWhile { it.isDigit() || it == ',' || it == '.' }.filter { it.isDigit() }
            if (digits.isEmpty() || digits.length > 4 || digits.length == text.length) return null
            return digits.toIntOrNull()?.takeIf { it > 0 }
        }

        /**
         * Aura row 1262: the album page's «Other versions» shelf ([contents]: its secondary column) in any language — its header
         * words a version (`version`, `versión`, `versiones`, `versões`, `versioni`, `Versionen`; English only before, so an app in
         * Spanish never had it) or, when no header does, a shelf that is not «Releases for you»/«More from» whose albums are titled as
         * [album] ([isVersionsShelf]). Empty when there is none.
         */
        fun otherVersions(contents: List<SectionListRenderer.Content>?, album: AlbumItem): List<AlbumItem> {
            val shelves = contents.orEmpty().mapNotNull { it.musicCarouselShelfRenderer }.map { shelf ->
                shelf.header?.musicCarouselShelfBasicHeaderRenderer?.title?.runs?.joinToString("") { it.text }.orEmpty() to
                    shelf.contents.mapNotNull { it.musicTwoRowItemRenderer }.mapNotNull(NewReleaseAlbumPage::fromMusicTwoRowItemRenderer)
            }
            // Review: its header first; the albums only when no header says so, and never the «Releases for you» / «More from» shelf.
            shelves.firstOrNull { (title, _) -> VERSIONS_HEADER.containsMatchIn(title) }?.let { return it.second }
            return shelves.firstOrNull { (title, items) -> !OTHER_SHELF_HEADER.containsMatchIn(title) && isVersionsShelf(items, album) }
                ?.second.orEmpty()
        }

        /**
         * Aura row 1262: at least two of [items], and at least half of them, are another album titled as [album] ([baseTitle]) — one
         * «<artist> (Deluxe)» among two «More from» cards is not a versions shelf.
         */
        fun isVersionsShelf(items: List<AlbumItem>, album: AlbumItem): Boolean {
            val title = baseTitle(album.title)
            if (title.isEmpty()) return false
            val same = items.count { it.browseId != album.browseId && baseTitle(it.title) == title }
            return same >= 2 && same * 2 >= items.size
        }

        /** Aura row 1262: [raw] without what is in brackets or after « - », lower case, letters and digits only. */
        fun baseTitle(raw: String): String =
            raw.replace(BRACKETED, " ").substringBefore(" - ").lowercase().filter { it.isLetterOrDigit() }

        private val VERSIONS_HEADER = Regex("(?i)\\bversi(o|ó)n|\\bvers(õ|o)es\\b")
        // The header [YouTube.album]'s `releasesForYou` reads («releases», «more from»), and its Spanish/Portuguese/Italian/German words.
        private val OTHER_SHELF_HEADER = Regex("(?i)releases|more from|lanzamientos|lançamentos|\\bm(á|a)s de\\b|\\bmais de\\b|\\baltro di\\b|\\bmehr von\\b")
        private val BRACKETED = Regex("\\([^)]*\\)|\\[[^\\]]*\\]")

        fun getThumbnail(response: BrowseResponse): String? {
            return response.background?.musicThumbnailRenderer?.getThumbnailUrl() ?: response.header?.musicDetailHeaderRenderer?.thumbnail
                ?.croppedSquareThumbnailRenderer?.getThumbnailUrl()
        }

        fun getArtists(response: BrowseResponse): List<Artist> {
            val artists = getHeader(response)?.straplineTextOne?.runs?.oddElements()?.map {
                Artist(
                    name = it.text,
                    id = it.navigationEndpoint?.browseEndpoint?.browseId
                )
            } ?: response.header?.musicDetailHeaderRenderer?.subtitle?.runs?.splitBySeparator()?.getOrNull(1)?.oddElements()?.map {
                Artist(
                    name = it.text,
                    id = it.navigationEndpoint?.browseEndpoint?.browseId
                )
            } ?: emptyList()

            return artists
        }

        private fun getHeader(response: BrowseResponse): MusicResponsiveHeaderRenderer? {
            val tabs = response.contents?.singleColumnBrowseResultsRenderer?.tabs
                ?: response.contents?.twoColumnBrowseResultsRenderer?.tabs
            val section =
                tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
            val header = section?.musicResponsiveHeaderRenderer
            return header
        }

        fun getSongs(response: BrowseResponse, album: AlbumItem): List<SongItem> {
            val tabs = response.contents?.singleColumnBrowseResultsRenderer?.tabs ?: response.contents?.twoColumnBrowseResultsRenderer?.tabs
            val shelfRenderer = tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()?.musicShelfRenderer ?:
                response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer?.contents?.firstOrNull()?.musicShelfRenderer

            val songs = shelfRenderer?.contents?.getItems()?.mapNotNull {
                getSong(it, album)
            }
            return songs ?: emptyList()
        }

        /**
         * Aura row 1719 (owner 2026-12-20, «cuando entro algún álbum siento que está tardando demasiado»): the songs the album's own
         * answer already lists (its secondary column's shelf), or null when that list cannot stand in for the `VL…` read
         * ([firstAnswerSuffices]) — then [com.music.innertube.YouTube.album] asks for it as before.
         */
        fun firstAnswerSongs(response: BrowseResponse, album: AlbumItem): List<SongItem>? {
            val shelf = response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer?.contents
                ?.firstOrNull()?.musicShelfRenderer ?: return null
            val contents = shelf.contents.orEmpty()
            val rows = contents.getItems()
            val songs = rows.mapNotNull { getSong(it, album, albumArtFirst = true) }
            val more = contents.getContinuation() != null || !shelf.continuations.isNullOrEmpty()
            // Review: a row with no artist of its own takes the album's; one whose title names a guest would lose that guest's credit.
            val guestsLost = rows.count { row ->
                PageHelper.extractRuns(row.flexColumns, "MUSIC_PAGE_TYPE_ARTIST").isEmpty() &&
                    PageHelper.extractRuns(row.flexColumns, "MUSIC_VIDEO").firstOrNull()?.text?.let(::namesGuest) == true
            }
            return songs.takeIf {
                firstAnswerSuffices(rows.size, songs.size, songs.count { song -> song.musicVideoType == null }, getDeclaredSongCount(getHeader(response)), more, guestsLost)
            }
        }

        /**
         * Aura row 1719: the first answer's list is the album only when every row of it was read ([parsed] == [rows]), each with its
         * audio/video type (the twins' swap needs it), the shelf has no further page ([more]) and it holds at least the songs the
         * header declares ([declared], row 1039; unknown → not judged, the `VL…` read decides).
         */
        fun firstAnswerSuffices(rows: Int, parsed: Int, withoutVideoType: Int, declared: Int?, more: Boolean, guestsLost: Int = 0): Boolean =
            declared != null && rows > 0 && parsed == rows && withoutVideoType == 0 && !more && parsed >= declared && guestsLost == 0

        private val GUEST = Regex("""(?i)(\(|\[|\s)(feat\.?|ft\.?|featuring|with|con|w/)\s""")

        /** Row 1719 review: [title] credits a guest («(feat. X)», «ft. X», «(con X)», «with X»). Pure. */
        fun namesGuest(title: String): Boolean = GUEST.containsMatchIn(title)

        fun getSong(renderer: MusicResponsiveListItemRenderer, album: AlbumItem? = null, albumArtFirst: Boolean = false): SongItem? {
            // Extract library tokens using the new method that properly handles multiple toggle items
            val libraryTokens = PageHelper.extractLibraryTokensFromMenuItems(renderer.menu?.menuRenderer?.items)

            return SongItem(
                id = renderer.playlistItemData?.videoId ?: renderer.navigationEndpoint?.watchEndpoint?.videoId
                ?: renderer.overlay?.musicItemThumbnailOverlayRenderer
                    ?.content?.musicPlayButtonRenderer
                    ?.playNavigationEndpoint?.watchEndpoint?.videoId
                ?: renderer.flexColumns.firstOrNull()
                    ?.musicResponsiveListItemFlexColumnRenderer
                    ?.text?.runs?.firstOrNull()
                    ?.navigationEndpoint?.watchEndpoint?.videoId
                ?: return null,
                title = PageHelper.extractRuns(renderer.flexColumns, "MUSIC_VIDEO").firstOrNull()?.text ?: return null,
                artists = PageHelper.extractRuns(renderer.flexColumns, "MUSIC_PAGE_TYPE_ARTIST").map{
                    Artist(
                        name = it.text,
                        id = it.navigationEndpoint?.browseEndpoint?.browseId
                    )
                }.ifEmpty {
                    // Fallback to album artists if no artists found in song data
                    album?.artists ?: emptyList()
                },
                album = album?.let {
                    Album(it.title, it.browseId)
                } ?: renderer.flexColumns.getOrNull(2)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()?.let {
                    Album(
                        name = it.text,
                        // Remote JSON may omit the browseId; skip building the album rather than crash the whole
                        // mapNotNull (one malformed row used to fail the entire album parse).
                        id = it.navigationEndpoint?.browseEndpoint?.browseId ?: return@let null,
                    )
                },
                duration = renderer.fixedColumns?.firstOrNull()
                    ?.musicResponsiveListItemFlexColumnRenderer?.text?.runs?.firstOrNull()
                    ?.text?.parseTime() ?: return null,
                musicVideoType = renderer.musicVideoType,
                // Row 1719: a row of the album's own answer without its own picture takes the album's, not its video still.
                thumbnail = (if (albumArtFirst) renderer.thumbnail?.musicThumbnailRenderer?.getThumbnailUrl()?.takeIf { it.isNotEmpty() } ?: album?.thumbnail else null)
                    ?: renderer.thumbnailUrlOrFallback ?: album?.thumbnail ?: return null,
                explicit = renderer.badges?.find {
                    it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                } != null,
                libraryAddToken = libraryTokens.addToken,
                libraryRemoveToken = libraryTokens.removeToken,
                unavailable = renderer.isGreyedOut,
            )
        }
    }
}

