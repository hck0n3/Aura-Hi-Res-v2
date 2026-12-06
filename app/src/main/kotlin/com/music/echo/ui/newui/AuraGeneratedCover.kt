package iad1tya.echo.music.ui.newui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.music.innertube.models.PlaylistItem
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.reco.AutoRecoPlaylistWorker
import iad1tya.echo.music.reco.WeeklyDiscoveryWorker
import iad1tya.echo.music.ui.theme.AppFontFamily
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.utils.rememberLeanMode
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/*
 * Registry ROWL4A — owner 2026-12-06: «Las portadas de las listas de Spotify y Apple me gustan mucho, pero las de YouTube Music
 * son muy básicas: haz un rediseño más premium para las portadas de todas las playlists que genera YouTube Music y las que
 * genera Aura, ambas con el mismo estilo nuevo».
 *
 * One cover for the lists a SERVICE makes, in the manner of Spotify's and Apple Music's «Mix» covers: the list's own artwork as
 * a card on a ground in that artwork's colours and the list's name in bold at the foot (Aura's lists also carry the «AURA» mark;
 * YouTube's name is not written, owner decision A1 / rows 815, 867, 868). It is only DRAWN, never stored: `thumbnailUrl` keeps
 * YouTube's image (OnlinePlaylistViewModel.refreshStoredThumbnail) and the screens' colours (row 360) keep the real artwork.
 *
 * Which lists wear it ([auraYtListOrigin], [auraLocalListOrigin]):
 *  · YouTube Music — ids `RD…` (its mixes, radios and its editorial `RDCLAK` lists; a browse id's `VL` dropped).
 *  · Aura — `AURA_AI_RECS`, `AURA_WEEKLY`, and the lists Aura saves for the user (AI generator, «Tu año en Aura», «Pedir
 *    música»), created with [PlaylistEntity.generateAuraPlaylistId].
 * Everything else keeps its cover: the user's own lists, the Spotify/Apple copies, Me gusta, Descargado, Mi top, En caché (the
 * 2×2 mosaic of row 458). A cover the user chose with the ✎ editor always wins.
 */

/** Who made a list that wears the generated cover. */
enum class AuraCoverOrigin { YouTubeMusic, Aura }

/** A generated cover to draw: who made the list, its name, and whether the name (and Aura's mark) are written on it. */
@Immutable
data class AuraGeneratedCover(
    val origin: AuraCoverOrigin,
    val title: String,
    /** False on a page's full-bleed hero: the page writes the name right under it, and its top sits under the back button. */
    val lettering: Boolean = true,
)

/** A YouTube list by its id (or browse id): YouTube Music made the `RD…` ones. Pure, for test. */
internal fun auraYtListOrigin(id: String?): AuraCoverOrigin? =
    if (id != null && id.removePrefix("VL").startsWith("RD")) AuraCoverOrigin.YouTubeMusic else null

/**
 * A library list: Aura's own ids first, else the YouTube list it is a copy of. A cover the user chose wins — the two markers
 * `OnlinePlaylistViewModel.refreshStoredThumbnail` already reads (a custom YouTube upload or a local crop). Pure, for test.
 */
internal fun auraLocalListOrigin(id: String, browseId: String?, thumbnailUrl: String?): AuraCoverOrigin? = when {
    thumbnailUrl != null && (thumbnailUrl.contains("studio_square_thumbnail") || thumbnailUrl.contains("content://")) -> null
    id == AutoRecoPlaylistWorker.PLAYLIST_ID || id == WeeklyDiscoveryWorker.PLAYLIST_ID -> AuraCoverOrigin.Aura
    PlaylistEntity.isAuraPlaylistId(id) -> AuraCoverOrigin.Aura
    else -> auraYtListOrigin(browseId)
}

internal fun auraGeneratedCoverFor(playlist: PlaylistItem): AuraGeneratedCover? =
    auraYtListOrigin(playlist.id)?.let { AuraGeneratedCover(it, playlist.title) }

internal fun auraGeneratedCoverFor(playlist: PlaylistEntity): AuraGeneratedCover? =
    auraLocalListOrigin(playlist.id, playlist.browseId, playlist.thumbnailUrl)?.let { AuraGeneratedCover(it, playlist.name) }

/** The ground of one generated cover, from its artwork's colours. */
@Immutable
internal data class AuraGeneratedTones(val top: Color, val bottom: Color, val glow: Color)

/**
 * The cover's main colour at [TOP_L] (its hue and chroma kept), its own ground ([AuraCoverMix]) at the foot, and its second
 * colour as a soft light. Pure on ARGB ints, for test.
 */
internal object AuraGeneratedCoverTones {
    /** Oklab L of the top colour: white text on it keeps ≥ 5.6:1 on every hue and chroma (measured), above AA's 4.5:1. */
    const val TOP_L = 0.50

    fun top(seed: Int): Int {
        val lab = Oklab.fromArgb(seed)
        return Oklab.toArgb(TOP_L, lab[1], lab[2])
    }

    fun from(entry: AuraBloomEntry): AuraGeneratedTones {
        val seed = entry.accentSeed.toArgb()
        return AuraGeneratedTones(
            top = Color(top(seed)),
            bottom = entry.ground ?: Color(AuraCoverMix.colouredGroundArgb(seed)),
            glow = entry.coverSecondary ?: entry.accentSeed,
        )
    }
}

/**
 * The colours of every generated cover seen in this process, by artwork. One 100 px decode and a palette per artwork
 * ([extractAuraBloom], the extraction the rest of the app uses), at most [PARALLEL] at once so a grid scrolled in does not
 * decode thirty covers together, then never again: the cover reads the map, nothing per frame. Kept out of [AuraBloomCache]
 * so browsing never pushes the playing song's colours out.
 */
internal object AuraGeneratedCoverCache {
    /** Three colours each: a long session of browsing stays a few kilobytes. */
    private const val MAX_ENTRIES = 256
    private const val PARALLEL = 2

    private val entries = object : LinkedHashMap<String, AuraGeneratedTones>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AuraGeneratedTones>?): Boolean =
            size > MAX_ENTRIES
    }
    private val decodes = Semaphore(PARALLEL)

    @Synchronized
    fun get(key: String?): AuraGeneratedTones? = key?.let { entries[it] }

    @Synchronized
    private fun put(key: String, tones: AuraGeneratedTones) {
        entries[key] = tones
    }

    /** The colours of [key]'s artwork, read from [fetchUrl] (the same request the cover draws, so the file is shared). */
    suspend fun resolve(context: Context, key: String, fetchUrl: String): AuraGeneratedTones? {
        get(key)?.let { return it }
        return decodes.withPermit {
            get(key) ?: try {
                extractAuraBloom(context, fetchUrl)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }?.let { entry -> AuraGeneratedCoverTones.from(entry).also { put(key, it) } }
        }
    }
}

/** Below this frame the cover is a thumbnail: the artwork alone on its colours, no text. */
internal val AURA_GENERATED_TEXT_MIN = 100.dp

/**
 * The generated cover, drawn inside [AuraCover]'s frame (which clips it, paints the brand placeholder under it while the colours
 * are read and draws the Apple edge over it). [frame] is that frame's width. Lean mode (row 395) reads no colours: the brand
 * placeholder stays as the ground, and the artwork card has no shadow.
 */
@Composable
internal fun AuraGeneratedArt(
    cover: AuraGeneratedCover,
    artUrl: String?,
    seed: String,
    frame: Dp,
    decodeTo: Int,
    modifier: Modifier = Modifier,
) {
    val lean = rememberLeanMode()
    val context = LocalContext.current
    val lettering = cover.lettering && frame >= AURA_GENERATED_TEXT_MIN
    // The artwork is a card inside the frame, so it is decoded at the card's share of the frame's size.
    val artFraction = if (lettering) 0.54f else 0.68f
    val artDecode = (decodeTo * artFraction).roundToInt().coerceAtLeast(64)
    val key = artUrl?.let(::upgradeAuraYoutubeCover)
    val tones by produceState(AuraGeneratedCoverCache.get(key), key, lean) {
        value = AuraGeneratedCoverCache.get(key)
        if (value != null || lean || key == null) return@produceState
        value = AuraGeneratedCoverCache.resolve(context.applicationContext, key, key.resize(artDecode, artDecode))
    }
    val shown = tones
    Box(
        modifier = modifier
            .fillMaxSize()
            // Brushes built once per size and colours (drawWithCache), then only blitted: nothing per frame.
            .drawWithCache {
                val ground = shown?.let { Brush.linearGradient(listOf(it.top, it.bottom), start = Offset.Zero, end = Offset.Infinite) }
                val glow = shown?.let {
                    Brush.radialGradient(
                        listOf(it.glow.copy(alpha = 0.40f), Color.Transparent),
                        center = Offset(size.width, 0f),
                        radius = size.maxDimension * 0.75f,
                    )
                }
                // The name sits on the foot: a dark rise under it keeps it legible on any colour.
                val foot = if (lettering) Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f)) else null
                onDrawBehind {
                    ground?.let { drawRect(it) }
                    glow?.let { drawRect(it) }
                    foot?.let { drawRect(it) }
                }
            },
    ) {
        val pad = frame * 0.075f
        if (artUrl != null) {
            val artShape = AuraShapes.Artwork
            Box(
                modifier = Modifier
                    .align(if (lettering) Alignment.TopEnd else Alignment.Center)
                    .then(if (lettering) Modifier.padding(top = pad, end = pad) else Modifier)
                    .size(frame * artFraction)
                    .then(if (lean) Modifier else Modifier.shadow(elevation = frame * 0.05f, shape = artShape, clip = false))
                    .auraArtworkEdge(artShape)
                    .background(Color.Black.copy(alpha = 0.18f)),
            ) {
                AuraStableCoverImage(
                    url = artUrl,
                    contentScale = ContentScale.Crop,
                    decodeTo = artDecode,
                    seed = seed,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (lettering) {
            val density = LocalDensity.current
            val shade = Shadow(color = Color.Black.copy(alpha = 0.35f), offset = Offset(0f, 1f), blurRadius = 6f)
            if (cover.origin == AuraCoverOrigin.Aura) {
                val markSize = with(density) { (frame * 0.06f).toSp() }
                Text(
                    text = stringResource(R.string.app_name_aura).uppercase(Locale.ROOT),
                    style = TextStyle(
                        fontFamily = AppFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = markSize,
                        lineHeight = markSize * 1.2f,
                        letterSpacing = 0.14.em,
                        color = Color.White.copy(alpha = 0.9f),
                        shadow = shade,
                    ),
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = pad, top = pad),
                )
            }
            val titleSize = with(density) { (frame * 0.095f).toSp() }
            Text(
                text = cover.title,
                style = TextStyle(
                    fontFamily = AppFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = titleSize,
                    lineHeight = titleSize * 1.08f,
                    letterSpacing = (-0.01).em,
                    color = Color.White,
                    shadow = shade,
                ),
                maxLines = 2,
                overflow = AuraDefaultOverflow,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = pad, end = pad, bottom = pad),
            )
        }
    }
}
