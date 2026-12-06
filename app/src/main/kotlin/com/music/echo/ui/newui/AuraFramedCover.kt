package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.devicesync.LibrarySyncCore
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.ui.theme.AppFontFamily
import java.net.URI
import kotlin.math.pow
import kotlin.math.roundToInt

/*
 * Registry ROWN5A — owner 2026-12-06: «El estilo que le diste a las playlist de aparece en no me gusta esas no las toques devuelve
 * su estilo. El estilo que quiero que cambies es de las listas que crearé yo o que tengo creadas y el estilo donde dice listas
 * creadas por el artista pero solo quiero [que cambies] las que vienen de YouTube o YouTube Music … las quiero como este estilo
 * que las genera TIDAL».
 *
 * The «marco» (Aura's own, never TIDAL's name or mark): the square in one vivid colour, the list's own cover inset at its left and
 * foot, its name in heavy type up the right edge (read from the bottom, two lines at most, the largest size that fits) and Aura's
 * mark small in the top-right corner, both in black or white, whichever reads better on the colour. The colour comes from the
 * list's id ([AuraFrameColours]): no image is decoded, nothing is fetched, nothing runs per frame.
 *
 * Who wears it: the user's own lists whose cover comes from YouTube ([auraOwnListFramed], [auraOwnYtListFramed], through
 * [auraGeneratedCoverFor], so every screen of row 961 draws it), and on an artist's page the YouTube lists of the artist's own
 * playlists shelf ([auraArtistShelfCover]); the «Aparece en» shelf goes back to YouTube's own artwork. A cover the user chose with
 * the ✎ and a Spotify/Apple artwork keep theirs.
 */

/** YouTube's automatic lists of the account (Liked Music, Episodes for later), left out like the library sync does. */
private val YT_AUTOMATIC_LISTS = setOf("LM", "SE")

internal fun auraFramedCover(title: String, listId: String) =
    AuraGeneratedCover(AuraCoverOrigin.Frame, title, frameKey = listId.removePrefix("VL"))

/**
 * A library list made by the user, in Aura or on their YouTube account: editable, with the app's own id (`LP` + 8 letters, so not
 * Me gusta, Descargado, the Spotify copies nor Aura's automatic lists) that is not Aura's mark (row 961), and a cover from YouTube.
 * Pure, for test.
 */
internal fun auraOwnListFramed(id: String, isEditable: Boolean, thumbnailUrl: String?): Boolean =
    isEditable && LibrarySyncCore.isOwnPlaylistId(id) && !PlaylistEntity.isAuraPlaylistId(id) && auraFrameArtFromYoutube(thumbnailUrl)

/** The user's own list as YouTube gives it (its page, the account's library): editable and not an automatic one. Pure, for test. */
internal fun auraOwnYtListFramed(id: String, isEditable: Boolean, thumbnail: String?): Boolean =
    isEditable && id.removePrefix("VL") !in YT_AUTOMATIC_LISTS && auraFrameArtFromYoutube(thumbnail)

/**
 * No cover of its own (its first songs' covers are drawn) or YouTube's artwork; never one the user uploaded
 * (`studio_square_thumbnail`, row 961's marker), a local crop (`content://`) nor a Spotify/Apple artwork. Pure, for test.
 */
internal fun auraFrameArtFromYoutube(url: String?): Boolean {
    if (url.isNullOrBlank()) return true
    if (url.contains("studio_square_thumbnail")) return false
    val host = runCatching { URI(url).host }.getOrNull()?.lowercase() ?: return false
    return host.endsWith("ytimg.com") || host.endsWith("googleusercontent.com") || host.endsWith("ggpht.com")
}

/** The shelf of an artist's page a list is on, which decides its cover ([auraArtistShelfCover]). */
internal enum class AuraArtistShelfKind { Guest, Playlists, Other }

/**
 * «Aparece en» (a guest title), the artist's own playlists shelf (only lists and not a guest title, the shelf
 * [iad1tya.echo.music.ui.screens.artist.ArtistThisIs.withTile] puts «This Is» in), or another shelf. The guest title is only
 * matched in a few languages, so a shelf whose YouTube lists were all made by YouTube Music (`RD…`, none the artist's) is
 * «Aparece en» in any language.
 */
internal fun auraArtistShelfKind(section: ArtistSection): AuraArtistShelfKind {
    val youtubeLists = section.items.filterNot { ArtistLists.isListTile(it) }
    return when {
        isArtistGuestSectionTitle(section.title) -> AuraArtistShelfKind.Guest
        section.items.isEmpty() || !section.items.all { it is PlaylistItem } -> AuraArtistShelfKind.Other
        youtubeLists.isNotEmpty() && youtubeLists.all { auraYtListOrigin(it.id) != null } -> AuraArtistShelfKind.Guest
        else -> AuraArtistShelfKind.Playlists
    }
}

/**
 * A list's cover on an artist's page: «Aparece en» keeps YouTube's own artwork, the artist's playlists shelf draws the frame on the
 * lists that come from YouTube (Spotify, Apple and «This Is» tiles keep theirs), any other shelf as everywhere else (row 961).
 * Pure, for test.
 */
internal fun auraArtistShelfCover(item: YTItem, kind: AuraArtistShelfKind): AuraGeneratedCover? {
    if (item !is PlaylistItem) return null
    return when (kind) {
        AuraArtistShelfKind.Guest -> null
        AuraArtistShelfKind.Playlists -> if (ArtistLists.isListTile(item)) null else auraFramedCover(item.title, item.id)
        AuraArtistShelfKind.Other -> auraGeneratedCoverFor(item)
    }
}

/** The frame's colour, by the list's id over a few vivid colours, and the ink (black or white) that reads best on it. Pure. */
internal object AuraFrameColours {
    val grounds = intArrayOf(
        0xFFFFD60A.toInt(), // yellow
        0xFFFF9F1C.toInt(), // orange
        0xFFFF6B6B.toInt(), // coral
        0xFFC6F432.toInt(), // lime
        0xFF3FE7CE.toInt(), // Aura's teal
        0xFF2FA6F0.toInt(), // Aura's blue
        0xFFFF8AD8.toInt(), // pink
        0xFF6A5BFF.toInt(), // Aura's violet
        0xFF1E40FF.toInt(), // blue
        0xFFC2185B.toInt(), // raspberry
        0xFF7B1FA2.toInt(), // purple
        0xFF2E7D32.toInt(), // green
    )

    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val BLACK = 0xFF000000.toInt()

    fun ground(key: String): Int = grounds[(key.hashCode() and 0x7FFFFFFF) % grounds.size]

    fun ink(ground: Int): Int = if (contrast(WHITE, ground) >= contrast(BLACK, ground)) WHITE else BLACK

    /** WCAG 2 contrast ratio of two opaque colours. */
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun luminance(argb: Int): Double {
        fun channel(v: Int): Double = (v / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * channel((argb shr 16) and 0xFF) + 0.7152 * channel((argb shr 8) and 0xFF) + 0.0722 * channel(argb and 0xFF)
    }
}

/** The frame's proportions, as shares of its side. */
internal object AuraFrameGeometry {
    const val MARGIN = 0.04f
    const val PHOTO = 0.73f
    const val GAP = 0.03f
    const val PHOTO_CORNER = 0.025f

    /** The mark's drawable is the launcher's 108-unit square: at this size its dots end ~4 % from the right, ~6 % from the top. */
    const val MARK_BOX = 0.19f

    /** The name's line height, in ems: one line at the largest size fills the band beside the photo. */
    const val LINE_HEIGHT = 1.05f

    /** Thickness of the band the name runs up, beside the photo. */
    fun band(frame: Dp): Dp = frame * (1f - 2 * MARGIN - PHOTO - GAP)
}

/**
 * The frame, drawn inside [AuraCover]'s frame like [AuraGeneratedArt] (which hands it [AuraCoverOrigin.Frame]). Below
 * [AURA_GENERATED_TEXT_MIN], or without [AuraGeneratedCover.lettering] (a page's full-bleed hero), only the colour and the photo.
 */
@Composable
internal fun AuraFramedArt(
    cover: AuraGeneratedCover,
    artUrl: String?,
    seed: String,
    frame: Dp,
    decodeTo: Int,
    modifier: Modifier = Modifier,
) {
    val colourKey = cover.frameKey ?: cover.title
    val ground = remember(colourKey) { AuraFrameColours.ground(colourKey) }
    val ink = remember(ground) { Color(AuraFrameColours.ink(ground)) }
    val lettering = cover.lettering && frame >= AURA_GENERATED_TEXT_MIN
    val margin = frame * AuraFrameGeometry.MARGIN
    val photo = frame * AuraFrameGeometry.PHOTO
    Box(modifier = modifier.fillMaxSize().background(Color(ground))) {
        if (artUrl != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = margin, bottom = margin)
                    .size(photo)
                    .clip(RoundedCornerShape(frame * AuraFrameGeometry.PHOTO_CORNER))
                    .background(Color.Black.copy(alpha = 0.18f)),
            ) {
                AuraStableCoverImage(
                    url = artUrl,
                    contentScale = ContentScale.Crop,
                    decodeTo = (decodeTo * AuraFrameGeometry.PHOTO).roundToInt().coerceAtLeast(64),
                    seed = seed,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        if (lettering) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_aura_mono),
                contentDescription = null,
                colorFilter = ColorFilter.tint(ink),
                modifier = Modifier.align(Alignment.TopEnd).size(frame * AuraFrameGeometry.MARK_BOX),
            )
            // The name runs up beside the photo, from its foot to its top; above the ✎ when the card draws one there.
            val band = AuraFrameGeometry.band(frame)
            val bottom = if (cover.buttonBottomEnd) margin.coerceAtLeast(AURA_GENERATED_BUTTON_CLEAR) else margin
            val length = photo + margin - bottom
            if (length > 0.dp) {
                val largest = with(LocalDensity.current) { (band / AuraFrameGeometry.LINE_HEIGHT).toSp() }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = margin, bottom = bottom)
                        .size(width = band, height = length),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    BasicText(
                        text = cover.title,
                        style = TextStyle(
                            fontFamily = AppFontFamily,
                            fontWeight = FontWeight.Black,
                            lineHeight = AuraFrameGeometry.LINE_HEIGHT.em,
                            letterSpacing = (-0.01).em,
                            color = ink,
                        ),
                        // A single word shrinks on one line instead of being cut in two.
                        maxLines = if (cover.title.trim().any { it.isWhitespace() }) 2 else 1,
                        overflow = AuraDefaultOverflow,
                        autoSize = TextAutoSize.StepBased(minFontSize = largest * 0.25f, maxFontSize = largest),
                        modifier = Modifier.auraReadsUpward(),
                    )
                }
            }
        }
    }
}

/** Lays its content out along the height and turns it a quarter to the left, so it reads from the bottom up. */
private fun Modifier.auraReadsUpward(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(Constraints(maxWidth = constraints.maxHeight, maxHeight = constraints.maxWidth))
    layout(placeable.height, placeable.width) {
        placeable.placeWithLayer(
            x = (placeable.height - placeable.width) / 2,
            y = (placeable.width - placeable.height) / 2,
        ) { rotationZ = -90f }
    }
}
