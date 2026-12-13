package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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
 * Registry 979 — owner 2026-12-06: «El estilo que le diste a las playlist de aparece en no me gusta esas no las toques devuelve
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
 * playlists shelf ([auraArtistShelfCover]). A cover the user chose with the ✎ and a Spotify/Apple artwork keep theirs. Row
 * 1002 (below) widens who wears it, «Aparece en» included.
 *
 * Registry 1002 — owner 2026-12-06: «Todos los estilos de las listas que yo cree más las que crea YouTube Music las quiero con
 * los marcos que te pedí» and «Cuando entre dentro de las playlist quiero que siempre mantenga el mismo diseño con marcos»; asked,
 * «Aparece en» → «Con marco también», and also «Las que crea Aura» and «Guardadas de otras personas». Every list of row 961 wears
 * this frame (YouTube Music's, Aura's: the mark in the corner is Aura's own), plus the lists YouTube Music's channel publishes,
 * the lists saved in the library and «Aparece en»; below [AURA_GENERATED_TEXT_MIN] the mark stays and only the name goes; a
 * list's page on the phone draws it whole as a card ([AuraFramedHeaderCard]).
 */

/** YouTube's automatic lists of the account (Liked Music, Episodes for later), left out like the library sync does. */
private val YT_AUTOMATIC_LISTS = setOf("LM", "SE")

internal fun auraFramedCover(title: String, listId: String) = auraListCover(AuraCoverOrigin.Frame, title, listId)

/**
 * A library list made by the user, in Aura or on their YouTube account (editable), or someone else's list saved from YouTube
 * (its [browseId], row 1002): the app's own id (`LP` + 8 letters, so not Me gusta, Descargado, the Spotify copies nor Aura's
 * automatic lists) that is not Aura's mark (row 961), and a cover from YouTube. Pure, for test.
 */
internal fun auraOwnListFramed(id: String, isEditable: Boolean, browseId: String?, thumbnailUrl: String?): Boolean =
    (isEditable || browseId != null) && LibrarySyncCore.isOwnPlaylistId(id) && !PlaylistEntity.isAuraPlaylistId(id) &&
        auraFrameArtFromYoutube(thumbnailUrl)

/**
 * YouTube's channel names on the lists it publishes itself, as HomeViewModel reads them (not UI text); checked against the
 * author and every subtitle run of a card ([PlaylistItem.subtitleRuns]). Pure, for test.
 */
internal fun auraYtMusicAuthor(name: String?): Boolean = name == "YouTube Music" || name == "YouTube"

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
 * A list's cover on an artist's page: «Aparece en» (row 1002, reversing row 979's «leave it alone») and the artist's playlists
 * shelf draw the frame on the lists that come from YouTube (Spotify, Apple and «This Is» tiles keep theirs), any other shelf as
 * everywhere else (row 961). Pure, for test.
 */
internal fun auraArtistShelfCover(item: YTItem, kind: AuraArtistShelfKind): AuraGeneratedCover? {
    if (item !is PlaylistItem) return null
    // Row 1004 (owner 2026-12-07): Spotify's «Se incluye en» lists, which only «Aparece en» holds, wear the frame too («This Is» does not).
    if (item.id.startsWith(ArtistLists.ID_PREFIX) && ArtistLists.keyOf(item)?.kind == ArtistLists.Kind.SPOTIFY_PLAYLIST) {
        return auraFramedCover(item.title, item.id)
    }
    return when (kind) {
        AuraArtistShelfKind.Guest, AuraArtistShelfKind.Playlists ->
            if (ArtistLists.isListTile(item)) null else auraFramedCover(item.title, item.id)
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

    /**
     * Row 1049 (owner 2026-12-09, beta8: «que siempre salgan de colores pero que solo sean de esas nuevas tonalidades»): the new
     * design's frames, only in the full-screen player's TIDAL tones ([AuraFlatGround.toneArgb]) — twelve hues 30° apart, always
     * coloured, white ink. Same slot per list as [ground].
     */
    val tidalGrounds = IntArray(12) { AuraFlatGround.toneArgb(it * 30f) }

    fun tidalGround(key: String): Int = tidalGrounds[(key.hashCode() and 0x7FFFFFFF) % tidalGrounds.size]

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
    const val MARGIN = 0.05f

    /**
     * The list's own cover, centred near the top; two tilted, dimmed copies of it stand behind it (the «pila»). Row 1153: owner
     * 2026-12-13, the covers inside the frame were too small — about two thirds of the side.
     */
    const val STACK = 0.68f
    const val STACK_TOP = 0.06f
    const val STACK_CORNER = 0.03f
    const val GHOST_TURN = 8f
    const val GHOST_SHIFT = 0.06f
    const val GAP = 0.03f

    /** The mark's drawable is the launcher's 108-unit square: at this size its dots end ~4 % from the right, ~6 % from the top. */
    const val MARK_BOX = 0.15f

    /** The name's line height, in ems, and its largest size, as a share of the side. */
    const val LINE_HEIGHT = 1.05f
    const val NAME_MAX = 0.085f

    /** Height left under the stack for the name, two lines at most. */
    fun nameHeight(frame: Dp): Dp = frame * (1f - STACK_TOP - STACK - GAP - MARGIN)
}

/**
 * The frame, drawn inside [AuraCover]'s frame by [AuraGeneratedArt]: the colour shading down, the list's cover on a stack of two
 * tilted copies of itself, its name under them at the left and Aura's mark in the top-right corner (row 1091, «A · Pila»). Below
 * [AURA_GENERATED_TEXT_MIN] the colour, the stack and the mark (the name would not be legible); without
 * [AuraGeneratedCover.lettering], only the colour and the stack.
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
    // Row 1049: with the new design (phone, also Buscar and the player's sheets) only the player's TIDAL tones; TV, car and the
    // switch off keep the vivid colours.
    val tidalTones = LocalAuraInterFace.current
    val ground = remember(colourKey, tidalTones) {
        if (tidalTones) AuraFrameColours.tidalGround(colourKey) else AuraFrameColours.ground(colourKey)
    }
    val ink = remember(ground) { Color(AuraFrameColours.ink(ground)) }
    val shade = remember(ground) { Brush.verticalGradient(listOf(Color(ground), lerp(Color(ground), Color.Black, 0.35f))) }
    // The name sits low, where the shade is ~30 % darker than the colour the mark reads on.
    val nameInk = remember(ground) { Color(AuraFrameColours.ink(lerp(Color(ground), Color.Black, 0.3f).toArgb())) }
    val lettering = cover.lettering && frame >= AURA_GENERATED_TEXT_MIN
    // Row 1002: a small cover (a list row, a small tile) keeps the mark, so it reads as the same frame.
    val mark = cover.lettering
    val margin = frame * AuraFrameGeometry.MARGIN
    val stack = frame * AuraFrameGeometry.STACK
    // Without the name the stack sits in the middle.
    val stackTop = if (lettering) frame * AuraFrameGeometry.STACK_TOP else (frame - stack) / 2
    val shape = RoundedCornerShape(frame * AuraFrameGeometry.STACK_CORNER)
    // One decode: the copies ask for the same image at the same size, so they share the cached bitmap.
    val decodeSide = (decodeTo * AuraFrameGeometry.STACK).roundToInt().coerceAtLeast(64)
    Box(modifier = modifier.fillMaxSize().background(shade)) {
        for (turn in listOf(-1f, 1f, 0f)) {
            val ghost = turn != 0f
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = stackTop)
                    .size(stack)
                    .graphicsLayer {
                        if (ghost) {
                            rotationZ = turn * AuraFrameGeometry.GHOST_TURN
                            translationX = turn * frame.toPx() * AuraFrameGeometry.GHOST_SHIFT
                            scaleX = 0.94f
                            scaleY = 0.94f
                        } else {
                            this.shape = shape
                            shadowElevation = frame.toPx() * 0.05f
                        }
                    }
                    .clip(shape)
                    .background(Color.Black.copy(alpha = 0.18f)),
            ) {
                if (artUrl != null) {
                    AuraStableCoverImage(
                        url = artUrl,
                        contentScale = ContentScale.Crop,
                        decodeTo = decodeSide,
                        seed = seed,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (ghost) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
            }
        }
        if (mark) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_aura_mono),
                contentDescription = null,
                colorFilter = ColorFilter.tint(ink),
                modifier = Modifier.align(Alignment.TopEnd).size(frame * AuraFrameGeometry.MARK_BOX),
            )
        }
        if (lettering) {
            // The name under the stack, at the left; it leaves the corner to the ✎ when the card draws one there.
            val end = if (cover.buttonBottomEnd) margin.coerceAtLeast(AURA_GENERATED_BUTTON_CLEAR) else margin
            val height = AuraFrameGeometry.nameHeight(frame)
            val width = frame - margin - end
            if (width > 0.dp) {
                val largest = with(LocalDensity.current) { (frame * AuraFrameGeometry.NAME_MAX).toSp() }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = margin, bottom = margin)
                        .size(width = width, height = height),
                    contentAlignment = Alignment.BottomStart,
                ) {
                    BasicText(
                        text = cover.title,
                        style = TextStyle(
                            fontFamily = AppFontFamily,
                            fontWeight = FontWeight.Black,
                            lineHeight = AuraFrameGeometry.LINE_HEIGHT.em,
                            letterSpacing = (-0.01).em,
                            color = nameInk,
                        ),
                        // A single word shrinks on one line instead of being cut in two.
                        maxLines = if (cover.title.trim().any { it.isWhitespace() }) 2 else 1,
                        overflow = AuraDefaultOverflow,
                        autoSize = TextAutoSize.StepBased(minFontSize = largest * 0.4f, maxFontSize = largest),
                    )
                }
            }
        }
    }
}

/**
 * Row 1002, a list's page on the phone: the frame whole, with its name and mark, as a square card centred under the top bar,
 * the wide pane's size ([AURA_WIDE_TOP_COVER]) or the pane's width when that is narrower; [content] gets that side. The
 * full-bleed hero would start the name inside the band that blurs and dissolves into the page, and put the mark under the status
 * bar. [statusBarInset]: the list's own padding does not already hold the status bar (a local list with songs).
 */
@Composable
internal fun AuraFramedHeaderCard(statusBarInset: Boolean, content: @Composable BoxScope.(Dp) -> Unit) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (statusBarInset) Modifier.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top)) else Modifier)
            // The top bar's height (its back button and padding), the spacer the phone's centred cover always had.
            .padding(top = 56.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        val side = minOf(maxWidth, AURA_WIDE_TOP_COVER)
        Box(
            modifier = Modifier
                .size(side)
                .clip(AuraShapes.Artwork)
                .auraArtworkEdge(AuraShapes.Artwork),
        ) { content(side) }
    }
}
