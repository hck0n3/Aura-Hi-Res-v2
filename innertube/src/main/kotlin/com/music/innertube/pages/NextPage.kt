package com.music.innertube.pages

import com.music.innertube.models.Album
import com.music.innertube.models.Artist
import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.models.PlaylistPanelVideoRenderer
import com.music.innertube.models.SongItem
import com.music.innertube.models.Tabs
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.oddElements
import com.music.innertube.models.splitBySeparator
import com.music.innertube.utils.parseTime

data class NextResult(
    val title: String? = null,
    val items: List<SongItem>,
    val currentIndex: Int? = null,
    val lyricsEndpoint: BrowseEndpoint? = null,
    val relatedEndpoint: BrowseEndpoint? = null,
    val continuation: String?,
    val endpoint: WatchEndpoint, // current or continuation next endpoint
)

object NextPage {
    /**
     * Aura row 1205: the «Related» tab's endpoint of a watch page. Found by what it is (page type MUSIC_PAGE_TYPE_TRACK_RELATED, or a
     * browse id starting «MPTRt»), not by its place: YouTube Music now sends Up next · Lyrics · Comments · Related, so the third tab
     * (the old place, still the fallback for the three-tab layout) is Comments, which has no endpoint.
     */
    fun relatedTabEndpoint(tabs: List<Tabs.Tab>?): BrowseEndpoint? {
        val endpoints = tabs.orEmpty().map { it.tabRenderer.endpoint?.browseEndpoint }
        return endpoints.firstOrNull { endpoint ->
            endpoint != null && (
                endpoint.browseEndpointContextSupportedConfigs?.browseEndpointContextMusicConfig?.pageType ==
                    BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.MUSIC_PAGE_TYPE_TRACK_RELATED ||
                    endpoint.browseId.startsWith("MPTRt")
                )
        } ?: endpoints.getOrNull(2)
    }

    fun fromPlaylistPanelVideoRenderer(renderer: PlaylistPanelVideoRenderer): SongItem? {
        val longByLineRuns = renderer.longBylineText?.runs?.splitBySeparator() ?: return null

        // Extract library tokens using the new method that properly handles multiple toggle items
        val libraryTokens = PageHelper.extractLibraryTokensFromMenuItems(renderer.menu?.menuRenderer?.items)

        return SongItem(
            id = renderer.videoId ?: return null,
            title =
                renderer.title
                    ?.runs
                    ?.firstOrNull()
                    ?.text ?: return null,
            artists =
                longByLineRuns.firstOrNull()?.oddElements()?.map {
                    Artist(
                        name = it.text,
                        id = it.navigationEndpoint?.browseEndpoint?.browseId,
                    )
                } ?: return null,
            album =
                longByLineRuns
                    .getOrNull(1)
                    ?.firstOrNull()
                    ?.takeIf {
                        it.navigationEndpoint?.browseEndpoint != null
                    }?.let {
                        Album(
                            name = it.text,
                            id = it.navigationEndpoint?.browseEndpoint?.browseId!!,
                        )
                    },
            duration =
                renderer.lengthText
                    ?.runs
                    ?.firstOrNull()
                    ?.text
                    ?.parseTime() ?: return null,
            musicVideoType = renderer.navigationEndpoint.musicVideoType,
            thumbnail =
                renderer.thumbnail.thumbnails
                    .lastOrNull()
                    ?.url ?: return null,
            explicit =
                renderer.badges?.find {
                    it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                } != null,
            libraryAddToken = libraryTokens.addToken,
            libraryRemoveToken = libraryTokens.removeToken,
            // A watch-queue row YouTube itself labels unplayable ("Video unavailable" etc.).
            unavailable = renderer.unplayableText?.runs?.isNotEmpty() == true,
        )
    }
}
