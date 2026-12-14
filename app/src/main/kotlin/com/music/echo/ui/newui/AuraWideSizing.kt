package iad1tya.echo.music.ui.newui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

/*
 * Row 1133 (owner 2026-12-13, tablet screenshot with ~13 tiny covers per row on Inicio: «no aprovecha los espacios y los tamaños
 * de las cosas muy pequeños para esta pantalla; quiero que la app sea capaz de detectar eso para asociar con los tamaños de Apple
 * Music en todos los dispositivos con sus miniaturas»; approved mockups mock20 plegable / tableta / comparacion): ONE sizing rule
 * for every shelf and grid of the new design on a WIDE pane. It decides from the width of the PANE the content is laid out in
 * (`auraPaneWidthDp()`: the split player's left pane counts its own width), never from a raw window read.
 *
 *  - Under [AURA_WIDE_SIZING_MIN_DP] (a phone, the split player's narrow left pane) and on a phone on its side (compact height,
 *    [auraWideSizingPaneDp]): the phone sizes stay exactly as today.
 *  - 600–839: covers 3, artists 5, videos 2, song columns 2; 840–1099: 4, 6, 2, 3; from 1100: 5, 8, 3, 3.
 *  - Margin / gap: 24 / 18 under 1000 dp, 40 / 20 from 1000 dp.
 *  - A horizontal shelf: N whole items and 30 % of the next one peeking at the right edge,
 *    width = (W − margin − N·gap) / (N + 0.3) (the mockups' measure: 690 dp → 185, 800 → 218, 1280 → 215).
 *  - A grid («Ver todo»): N columns filling the width exactly, width = (W − 2·margin − (N − 1)·gap) / N.
 *  - Texts do not grow: only the number of items per row and their size follow the pane.
 *  - Row 1146: past [AURA_WIDE_ITEM_CAP_PANE_DP] (a 1920 dp screen, a desktop window) covers, artists and videos keep the size
 *    they have at that width; a shelf shows more of them and a grid takes more columns, instead of growing past ~231 dp.
 * The rows keep each screen's own side margin and gap (their headings, rows and chips are laid on it), so the peek of the next
 * item is a little more than 30 % there; the grids take their N columns at their own margins, filling the row exactly.
 *
 * The rule itself is pure (no Android) so the table is tested on the JVM; the Compose readers at the end are event-driven
 * (the pane width changes on a rotation, a fold, a resize of the split pane — never per frame).
 */

/** From this pane width (dp) the rule applies; under it the phone sizes stay. Material's medium line. */
const val AURA_WIDE_SIZING_MIN_DP = 600f

/** How much of the next item peeks at the right edge of a shelf (30 % of one). */
const val AURA_WIDE_SHELF_PEEK = 0.3f

/** A song-list column shows a sliver of the next column (the mockup's 12 %). */
const val AURA_WIDE_SONG_COLUMN_PEEK = 0.12f

/**
 * Row 1146: the pane width (dp) past which covers, artists and videos stop growing — their size here (a large tablet: covers
 * ~231 dp in a shelf, ~241 dp in a grid) is their largest; a wider pane fits more of them instead. Song columns are not capped.
 */
const val AURA_WIDE_ITEM_CAP_PANE_DP = 1366f

/** What a row holds: square covers (albums, singles, EPs, lists, podcasts, songs), round artists, 16:9 videos, song-list columns. */
enum class AuraWideItem { Cover, Artist, Video, SongColumn }

/** One band of the rule: the side margin, the gap between items and how many of each fit in a visible row. */
data class AuraWideBand(
    val marginDp: Float,
    val gapDp: Float,
    val covers: Int,
    val artists: Int,
    val videos: Int,
    val songColumns: Int,
) {
    fun perRow(item: AuraWideItem): Int = when (item) {
        AuraWideItem.Cover -> covers
        AuraWideItem.Artist -> artists
        AuraWideItem.Video -> videos
        AuraWideItem.SongColumn -> songColumns
    }
}

/** The band for a pane [paneWidthDp] wide, or null under [AURA_WIDE_SIZING_MIN_DP] (phone sizes). Pure. */
fun auraWideBandOf(paneWidthDp: Float): AuraWideBand? {
    if (paneWidthDp < AURA_WIDE_SIZING_MIN_DP) return null
    val roomy = paneWidthDp >= 1000f
    val margin = if (roomy) 40f else 24f
    val gap = if (roomy) 20f else 18f
    return when {
        paneWidthDp < 840f -> AuraWideBand(margin, gap, covers = 3, artists = 5, videos = 2, songColumns = 2)
        paneWidthDp < 1100f -> AuraWideBand(margin, gap, covers = 4, artists = 6, videos = 2, songColumns = 3)
        else -> AuraWideBand(margin, gap, covers = 5, artists = 8, videos = 3, songColumns = 3)
    }
}

/** Which row of the rule a content kind follows. Pure. */
fun auraWideItemOf(kind: AuraContentKind): AuraWideItem = when (kind) {
    AuraContentKind.Video -> AuraWideItem.Video
    AuraContentKind.Artist -> AuraWideItem.Artist
    else -> AuraWideItem.Cover
}

/** Items of [item] per visible row on a pane [paneWidthDp] wide; null under 600 dp (phone). Pure. */
fun auraWideItemsPerRow(paneWidthDp: Float, item: AuraWideItem): Int? = auraWideBandOf(paneWidthDp)?.perRow(item)

/**
 * Width (dp) of one item of a horizontal shelf: N whole items and [AURA_WIDE_SHELF_PEEK] of the next one
 * (song columns: [AURA_WIDE_SONG_COLUMN_PEEK]); null under 600 dp (phone). Pure.
 */
fun auraWideShelfItemWidthDp(paneWidthDp: Float, item: AuraWideItem): Float? {
    val band = auraWideBandOf(paneWidthDp) ?: return null
    if (paneWidthDp > AURA_WIDE_ITEM_CAP_PANE_DP && item != AuraWideItem.SongColumn) {
        return auraWideShelfItemWidthDp(AURA_WIDE_ITEM_CAP_PANE_DP, item)
    }
    val n = band.perRow(item)
    val peek = if (item == AuraWideItem.SongColumn) AURA_WIDE_SONG_COLUMN_PEEK else AURA_WIDE_SHELF_PEEK
    return ((paneWidthDp - band.marginDp - n * band.gapDp) / (n + peek)).coerceAtLeast(0f)
}

/**
 * Columns of a «Ver todo» grid of [item] on a pane [paneWidthDp] wide; null under 600 dp (phone). Past
 * [AURA_WIDE_ITEM_CAP_PANE_DP], the fewest columns whose cells are no wider than at that width (never fewer than the band's). Pure.
 */
fun auraWideGridColumns(paneWidthDp: Float, item: AuraWideItem): Int? {
    val band = auraWideBandOf(paneWidthDp) ?: return null
    val n = band.perRow(item)
    if (paneWidthDp <= AURA_WIDE_ITEM_CAP_PANE_DP || item == AuraWideItem.SongColumn) return n
    val cap = auraWideGridCellDp(AURA_WIDE_ITEM_CAP_PANE_DP, band, n)
    val fit = ceil((paneWidthDp - 2 * band.marginDp + band.gapDp) / (cap + band.gapDp)).toInt()
    return maxOf(n, fit)
}

/** Width (dp) of one cell of that grid: its columns fill the pane exactly between the two margins; null under 600 dp. Pure. */
fun auraWideGridItemWidthDp(paneWidthDp: Float, item: AuraWideItem): Float? {
    val band = auraWideBandOf(paneWidthDp) ?: return null
    return auraWideGridCellDp(paneWidthDp, band, auraWideGridColumns(paneWidthDp, item) ?: return null)
}

/** One cell of [columns] that fill a pane [paneWidthDp] wide between the [band]'s two margins, [AuraWideBand.gapDp] apart. Pure. */
private fun auraWideGridCellDp(paneWidthDp: Float, band: AuraWideBand, columns: Int): Float =
    ((paneWidthDp - 2 * band.marginDp - (columns - 1) * band.gapDp) / columns).coerceAtLeast(0f)

/** Shelf card width of [kind] on a pane [paneWidthDp] wide, or null under 600 dp (the caller keeps its phone width). Pure. */
fun auraWideShelfCardWidth(paneWidthDp: Float, kind: AuraContentKind): Dp? =
    auraWideShelfItemWidthDp(paneWidthDp, auraWideItemOf(kind))?.dp

/**
 * True under the new design (Ajustes ▸ Apariencia), never on a TV or car screen: provided once around the app's pages
 * (MainActivity, next to `LocalContentPaneWidth`). False (the default) = the previous design, the TV and the car, whose sizes
 * stay exactly as before.
 */
internal val LocalAuraWideSizing = staticCompositionLocalOf { false }

/**
 * The pane width (dp) the rule reads where the caller is laid out: `auraPaneWidthDp()` under [LocalAuraWideSizing] (the split
 * player's left pane and a detail page's body column count their own width), 0 elsewhere — which every helper here reads as a
 * phone. A phone on its side (compact height, `isCompactHeight`) is a phone too: 0. Event-driven: it changes on a rotation, a
 * fold or a resize of the pane, never per frame.
 */
@Composable
internal fun auraWideSizingPaneDp(): Float =
    if (LocalAuraWideSizing.current && !auraWindowInfo().isCompactHeight) auraPaneWidthDp() else 0f

/** The band where the caller is laid out, or null (a phone-width pane, the previous design, the TV, the car). */
@Composable
internal fun auraWideSizingBand(): AuraWideBand? = auraWideBandOf(auraWideSizingPaneDp())
