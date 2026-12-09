

package iad1tya.echo.music.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import iad1tya.echo.music.applecanvas.AppleMusicCanvasProvider
import iad1tya.echo.music.canvas.AppleMusicArtistBackgroundProvider
import iad1tya.echo.music.canvas.CanvasArtwork
import iad1tya.echo.music.canvas.TidalCanvasProvider
import iad1tya.echo.music.constants.EnableSpotifyCanvasKey
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.ui.player.CanvasAlbumMemo
import iad1tya.echo.music.ui.player.CanvasArtworkPlaybackCache
import iad1tya.echo.music.ui.player.canvasLookupOverNetwork
import iad1tya.echo.music.ui.player.canvasLookupWithoutNetwork
import iad1tya.echo.music.ui.player.canvasStorefront
import iad1tya.echo.music.utils.AppForeground
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

@Composable
fun rememberAlbumCanvas(
    albumTitle: String?,
    artistName: String?,
    firstSongTitle: String? = null,
    /**
     * Row 1038: also remember «this album has none» ([AlbumCanvasNone]) and honour the player's 24 h one on disk (row 993), so
     * Inicio's carousel does not search again each visit.
     */
    rememberNone: Boolean = false,
    /** Row 1038: with no album cover, the artist's motion background (the player's fallback); never cached as the album's. */
    artistFallback: Boolean = false,
): CanvasArtwork? {
    val cacheKey = remember(albumTitle, artistName) {
        if (albumTitle != null && artistName != null) "album|$albumTitle|$artistName" else null
    }

    var canvasArtwork by remember(cacheKey) {
        mutableStateOf(cacheKey?.let { CanvasArtworkPlaybackCache.get(it) })
    }
    
    val storefront = remember {
        val country = Locale.getDefault().country
        if (country.length == 2) country.lowercase(Locale.ROOT) else "us"
    }

    val memoContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    LaunchedEffect(albumTitle, artistName, firstSongTitle) {
        if (canvasArtwork != null || cacheKey == null) return@LaunchedEffect
        if (albumTitle.isNullOrBlank() || artistName.isNullOrBlank()) {
            canvasArtwork = null
            return@LaunchedEffect
        }

        // Row 562 — ONE answer per album, shared with the player: what the player (or an earlier visit) already found is used without a single
        // request, and what this page finds below is written there, so every song of the album shows the same animated cover.
        val albumMemoKey = CanvasAlbumMemo.key(artist = artistName, album = albumTitle, song = null)
        val memo = if (albumMemoKey != null) {
            // Row 993: on IO (the memo's first read loads its files).
            withContext(Dispatchers.IO) { CanvasAlbumMemo.lookup(memoContext, albumMemoKey) }
        } else null
        (memo as? CanvasAlbumMemo.Answer.Hit)?.let { hit ->
            canvasArtwork = hit.artwork
            CanvasArtworkPlaybackCache.put(cacheKey, hit.artwork)
            return@LaunchedEffect
        }
        // Row 1038: a «none» already known — this carousel's, or the player's lasting one on disk (row 993) — searches nothing.
        if (rememberNone && (AlbumCanvasNone.known(cacheKey) || (memo is CanvasAlbumMemo.Answer.None && memo.lasting))) {
            if (artistFallback) canvasArtwork = artistMotionCanvas(artistName, storefront)
            return@LaunchedEffect
        }

        var timedOut = false
        val validated = resolveAlbumCanvas(albumTitle, artistName, firstSongTitle, storefront, onTimeout = { timedOut = true })

        if (validated != null) {
            canvasArtwork = validated
            CanvasArtworkPlaybackCache.put(cacheKey, validated)
            if (albumMemoKey != null) {
                CanvasAlbumMemo.remember(memoContext, albumMemoKey, validated)
                iad1tya.echo.music.edge.EdgeClient.canvasShare(memoContext, albumMemoKey, validated)
            }
        } else if (isActive) {
            if (rememberNone) AlbumCanvasNone.remember(cacheKey, timedOut)
            if (artistFallback) canvasArtwork = artistMotionCanvas(artistName, storefront)
        }
    }

    return canvasArtwork
}

/**
 * Row 1038: the artist's motion background as the player's fallback builds it (`canvasLookupOverNetwork`, Thumbnail.kt), from
 * [AppleMusicArtistBackgroundProvider] and its own 24 h cache; null when there is none.
 */
internal suspend fun artistMotionCanvas(artistName: String, storefront: String): CanvasArtwork? {
    val url = runCatching {
        withContext(Dispatchers.IO) { AppleMusicArtistBackgroundProvider.getByArtistName(artistName, storefront) }
    }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
    return if (url.isNullOrBlank()) null else CanvasArtwork(artist = artistName, animated = url, videoUrl = url)
}

/**
 * Row 1038: «this album has none» as [rememberAlbumCanvas] found it, in memory only and only for the callers that ask
 * (`rememberNone`): [CanvasAlbumMemo]'s 20 min for an answered «none», its [CanvasAlbumMemo.TIMED_OUT_TTL_MS] after a timeout.
 * Never written into [CanvasAlbumMemo]: the player's song search may still find one (row 578).
 */
private object AlbumCanvasNone {
    private const val NONE_TTL_MS = 20L * 60 * 1000
    private val until = ConcurrentHashMap<String, Long>()

    fun known(key: String, now: Long = System.currentTimeMillis()): Boolean = (until[key] ?: 0L) > now

    fun remember(key: String, timedOut: Boolean, now: Long = System.currentTimeMillis()) {
        until.entries.removeIf { it.value <= now }
        until[key] = now + if (timedOut) CanvasAlbumMemo.TIMED_OUT_TTL_MS else NONE_TTL_MS
    }
}

/**
 * Row 1038 (owner 2026-12-09: «si muestra un artista y tiene portadas animadas, su álbum o el artista, que también se animen»): a
 * song's animated cover as the player finds it — its album's, else its artist's motion background — through the player's own
 * lookup and caches ([canvasLookupWithoutNetwork] / [canvasLookupOverNetwork]), so playing the song later asks nothing more.
 */
@Composable
internal fun rememberSongCanvas(song: Song): CanvasArtwork? {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val storefront = remember { canvasStorefront() }
    val spotifyCanvas by rememberPreference(EnableSpotifyCanvasKey, false)
    var artwork by remember(song.id) { mutableStateOf(CanvasArtworkPlaybackCache.get(song.id)) }
    LaunchedEffect(song.id) {
        if (artwork != null) return@LaunchedEffect
        val item = song.toMediaItem()
        artwork = canvasLookupWithoutNetwork(item, context).let { cheap ->
            cheap.artwork ?: run {
                AppForeground.visible.first { it }
                canvasLookupOverNetwork(item, context, storefront, spotifyCanvas, true, cheap)
            }
        }
    }
    return artwork
}

/**
 * Row 598 — THE album-cover search, one copy: the album page and the player both call it, so what the page finds the player finds too
 * (owner 2026-10-31, third beta in a row: «en la página del álbum se anima y en el reproductor no»; his beta-10 log: 7 × `CANVAS_MEMO none`,
 * not one hit). Apple Music first, then TIDAL, over the four spellings of album and artist, validated by artist (and by album for TIDAL).
 */
internal suspend fun resolveAlbumCanvas(
    albumTitle: String,
    artistName: String,
    firstSongTitle: String?,
    storefront: String,
    onTimeout: () -> Unit = {},
): CanvasArtwork? {
    var appleDone = false
    // Overall cap so a slow/hanging canvas provider can't leave the album "loading forever" — and so
    // the flow reliably falls through to the Tidal fallback below instead of blocking on it.
    val fetched = withTimeoutOrNull(8000L) { withContext(Dispatchers.IO) {
        val normalizedAlbumTitle = normalizeCanvasSongTitle(albumTitle)
        val normalizedFirstSongTitle = firstSongTitle?.let { normalizeCanvasSongTitle(it) }
        val normalizedArtistName = normalizeCanvasArtistName(artistName)


        val searchTasks = linkedSetOf(
            normalizedAlbumTitle to normalizedArtistName,
            albumTitle to normalizedArtistName,
            normalizedAlbumTitle to artistName,
            albumTitle to artistName,
        )

        if (normalizedFirstSongTitle != null) {
            searchTasks.add(normalizedFirstSongTitle to normalizedArtistName)
            searchTasks.add(firstSongTitle to normalizedArtistName)
        }

        searchTasks.filter { (s, a) -> s.isNotBlank() && a.isNotBlank() }
            .firstNotNullOfOrNull { (s, a) ->
                // Echo Canvas removed (owner directive 2026-09-14); Apple Music then TIDAL.
                AppleMusicCanvasProvider.getByAlbumArtist(
                    album = s,
                    artist = a,
                    storefront = storefront
                )?.takeIf { !it.preferredAnimationUrl.isNullOrBlank() }
                ?: TidalCanvasProvider.getByAlbumArtist(
                    album = s,
                    artist = a
                )?.takeIf { !it.preferredAnimationUrl.isNullOrBlank() }
            }
    }.also { appleDone = true } }
    if (!appleDone) onTimeout()


    var validated = fetched?.let { artwork ->
        val resultArtist = artwork.artist
        if (resultArtist != null && artistName.isNotBlank()) {
            if (resultArtist.contains(artistName, ignoreCase = true) || 
                artistName.contains(resultArtist, ignoreCase = true)) {
                artwork
            } else null
        } else artwork
    }

    if (validated == null) {
        var tidalDone = false
        val tidalFetched = withTimeoutOrNull(8000L) { withContext(Dispatchers.IO) {
            TidalCanvasProvider.getByAlbumArtist(
                album = albumTitle,
                artist = artistName
            )?.takeIf { !it.preferredAnimationUrl.isNullOrBlank() }
        }.also { tidalDone = true } }
        if (!tidalDone) onTimeout()
        validated = tidalFetched?.let { artwork ->
            val resultArtist = artwork.artist
            val canvasAlbumName = artwork.albumName

            val artistMatches = if (resultArtist != null && artistName.isNotBlank()) {
                resultArtist.contains(artistName, ignoreCase = true) || 
                artistName.contains(resultArtist, ignoreCase = true)
            } else true

            val albumMatches = if (canvasAlbumName != null && !albumTitle.isNullOrBlank()) {
                canvasAlbumName.trim().equals(albumTitle.trim(), ignoreCase = true)
            } else false

            if (artistMatches && albumMatches) artwork else null
        }
    }

    return validated
}

private fun normalizeCanvasSongTitle(raw: String): String {
    val stripped =
        raw
            .replace(Regex("\\s*\\[[^]]*]"), "")
            .replace(
                Regex(
                    "\\s*\\((?:feat\\.?|ft\\.?|featuring|with)\\b[^)]*\\)",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            )
            .replace(
                Regex(
                    "\\s*\\((?:official\\s*)?(?:music\\s*)?(?:video|mv|lyrics?|audio|visualizer|live|remaster(?:ed)?|version|edit|mix|remix)[^)]*\\)",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            )
            .replace(
                Regex(
                    "\\s*-\\s*(?:official\\s*)?(?:music\\s*)?(?:video|mv|lyrics?|audio|visualizer|live|remaster(?:ed)?|version|edit|mix|remix)\\b.*$",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            )
            .replace(Regex("\\s+"), " ")
            .trim()

    return stripped
        .trim('-')
        .replace(Regex("\\s+"), " ")
        .trim()
}

private fun normalizeCanvasArtistName(raw: String): String {
    val first =
        raw
            .split(
                Regex(
                    "(?:\\s*,\\s*|\\s*&\\s*|\\s+×\\s+|\\s+x\\s+|\\bfeat\\.?\\b|\\bft\\.?\\b|\\bfeaturing\\b|\\bwith\\b)",
                    RegexOption.IGNORE_CASE,
                ),
                limit = 2,
            ).firstOrNull().orEmpty()

    return first.replace(Regex("\\s+"), " ").trim()
}
