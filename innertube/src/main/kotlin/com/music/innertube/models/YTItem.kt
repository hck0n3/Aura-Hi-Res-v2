package com.music.innertube.models

import com.music.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_ATV
import kotlinx.serialization.Serializable

@Serializable
sealed class YTItem {
    abstract val id: String
    abstract val title: String
    abstract val thumbnail: String?
    abstract val explicit: Boolean
    abstract val shareLink: String
}

@Serializable
data class Artist(
    val name: String,
    val id: String?,
)

@Serializable
data class Album(
    val name: String,
    val id: String,
)

@Serializable
data class SongItem(
    override val id: String,
    override val title: String,
    val artists: List<Artist>,
    val album: Album? = null,
    val duration: Int? = null,
    val musicVideoType: String? = null,
    val chartPosition: Int? = null,
    val chartChange: String? = null,
    override val thumbnail: String,
    override val explicit: Boolean = false,
    val endpoint: WatchEndpoint? = null,
    val setVideoId: String? = null,
    val libraryAddToken: String? = null,
    val libraryRemoveToken: String? = null,
    val historyRemoveToken: String? = null,
    /**
     * YouTube Music marks this song as unavailable (greyed out in a list, or unplayable in a watch queue).
     * Parsers set it; the app hides/skips such songs instead of failing to play them (owner 2026-10-06).
     */
    val unavailable: Boolean = false,
    /**
     * The «N views» part of the item's subtitle, as YouTube Music wrote it in the client's language («1382 M de
     * visualizaciones»); null when the answer carried none. Shown under a video of an artist's videos grid (owner 2026-12-06).
     */
    val viewCountText: String? = null,
) : YTItem() {
    val isVideoSong: Boolean
        get() = musicVideoType != null && musicVideoType != MUSIC_VIDEO_TYPE_ATV

    override val shareLink: String
        get() = "https://music.youtube.com/watch?v=$id"
}

@Serializable
data class AlbumItem(
    val browseId: String,
    val playlistId: String,
    override val id: String = browseId,
    override val title: String,
    val artists: List<Artist>?,
    val year: Int? = null,
    override val thumbnail: String,
    override val explicit: Boolean = false,
    val description: String? = null,
    /** Aura row 1222: a search result's release type as YouTube words it first in its line («Single», «EP», «Álbum»…); null elsewhere. */
    val typeText: String? = null,
) : YTItem() {
    override val shareLink: String
        get() = "https://music.youtube.com/playlist?list=$playlistId"
}

@Serializable
data class PlaylistItem(
    override val id: String,
    override val title: String,
    val author: Artist?,
    val songCountText: String?,
    override val thumbnail: String?,
    val playEndpoint: WatchEndpoint?,
    val shuffleEndpoint: WatchEndpoint?,
    val radioEndpoint: WatchEndpoint?,
    val isEditable: Boolean = false,
    /**
     * Every text run of the card's subtitle, where the card has one («Playlist», the channel, the count…); [author] keeps its own
     * parser-specific run. The app reads it to tell the lists YouTube Music publishes itself (row 1002).
     */
    val subtitleRuns: List<String>? = null,
) : YTItem() {
    override val explicit: Boolean
        get() = false
    override val shareLink: String
        get() = "https://music.youtube.com/playlist?list=$id"
}

@Serializable
data class ArtistItem(
    override val id: String,
    override val title: String,
    override val thumbnail: String?,
    val channelId: String? = null,
    val playEndpoint: WatchEndpoint? = null,
    val shuffleEndpoint: WatchEndpoint?,
    val radioEndpoint: WatchEndpoint?,
    /**
     * The artist card's audience line as YouTube Music wrote it in the client's language («1,2 M de suscriptores»); null when
     * the answer carried none. Read for the monthly listeners under the artist's name (owner 2026-12-06), never shown as it is.
     */
    val audienceText: String? = null,
) : YTItem() {
    override val explicit: Boolean
        get() = false
    override val shareLink: String
        get() = "https://music.youtube.com/channel/$id"
}

/**
 * Explicit content is NEVER hidden (owner 2026-10-20: "que no haya nada que me oculte"). Kept as a no-op, and
 * [enabled] deliberately ignored, so every `filterExplicit(...)` call site (search, home, artist, charts…) is
 * inert even if a stray `true` reaches it; the badge is still parsed so the "E" icon keeps showing.
 */
@Suppress("UNUSED_PARAMETER")
fun <T : YTItem> List<T>.filterExplicit(enabled: Boolean = true): List<T> = this

fun <T : YTItem> List<T>.filterVideoSongs(disableVideos: Boolean = false) =
    if (disableVideos) {
        filterNot { it is SongItem && it.isVideoSong }
    } else {
        this
    }

/**
 * Without the songs and videos YouTube Music marks unavailable ([SongItem.unavailable]) or that the app
 * learned are unavailable ([hiddenIds]). Albums, artists and playlists pass untouched.
 */
fun <T : YTItem> List<T>.filterUnavailable(hiddenIds: Set<String> = emptySet()) =
    filterNot { it is SongItem && (it.unavailable || it.id in hiddenIds) }

fun <T : YTItem> List<T>.filterYoutubeShorts(enabled: Boolean = false) =
    if (enabled) {
        filterNot { it is PlaylistItem && it.id.startsWith("SS") }
    } else {
        this
    }
