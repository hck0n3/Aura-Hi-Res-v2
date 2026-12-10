package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.innertube.models.YTItem
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import iad1tya.echo.music.ui.utils.tvFocusRestorer

/*
 * Row 1069 (owner, beta9: «Cuando entre a un artista quiero ese orden y esos tamaños de todos los elementos. Eso lo estoy sacando
 * de Apple Music» — «en Aura los siento muy pequeños»): the artist page of the new design on a phone takes the section order and
 * the sizes of Apple Music's artist page, measured on his screenshot (540 px wide ≙ a 411 dp phone: 1 px = 0.761 dp).
 * Tablets, wide panes, the TV and the previous design keep theirs.
 */

/** Square covers (albums, singles, playlists, compilations, «Aparece en»): 217 px. */
internal val AURA_ARTIST_APPLE_COVER_WIDTH = 165.dp

/** 16:9 music videos: 449 px (two covers and the gap between them). */
internal val AURA_ARTIST_APPLE_VIDEO_WIDTH = 342.dp

/** Similar artists' photos: 138 px. */
internal val AURA_ARTIST_APPLE_ARTIST_WIDTH = 105.dp

/** Between two cards of a row: 16 px. */
internal val AURA_ARTIST_APPLE_CARD_GAP = 12.dp

/** A song row's cover: 63 px. */
internal val AURA_ARTIST_APPLE_SONG_ART = 48.dp

/** A song row: 74 px from one rule to the next (56 dp and the 1 dp rule). */
internal val AURA_ARTIST_APPLE_SONG_ROW = 56.dp

/** [AURA_ARTIST_APPLE_SONG_ROW] minus the row's two text lines at 100 % ([AuraType.RowTitle] 20 sp + [AuraType.RowSubtitle] 18 sp). */
internal val AURA_ARTIST_APPLE_SONG_TEXT_PAD = 18.dp

/** Songs per page of «Top canciones»: five rows. */
internal const val AURA_ARTIST_APPLE_SONGS_PER_PAGE = 5

/** What the page leaves at the right of a song page: 14 px (the next page starts off screen, as Apple's). */
internal val AURA_ARTIST_APPLE_SONG_PAGE_END = 11.dp

/** Apple's spacing for the page's rows ([AuraShelf] through [LocalAuraShelfMetrics]): the page's margin, 12 dp between cards. */
internal val AuraArtistAppleShelfMetrics = AuraShelfMetrics(gutter = AuraSpacing.Gutter, gap = AURA_ARTIST_APPLE_CARD_GAP, top = AuraSpacing.SectionGap)

/** The card width of [kind] at [userScale] (the new Inicio's «Inicio enriquecido» × grid size, 1 at their defaults). Pure. */
internal fun auraArtistAppleCardWidth(kind: AuraContentKind, userScale: Float): Dp = when (kind) {
    AuraContentKind.Video -> AURA_ARTIST_APPLE_VIDEO_WIDTH
    AuraContentKind.Artist -> AURA_ARTIST_APPLE_ARTIST_WIDTH
    else -> AURA_ARTIST_APPLE_COVER_WIDTH
} * userScale

/** The card scale that draws [item] at [auraArtistAppleCardWidth] through [AuraTypedYtCoverCard]. */
internal fun auraArtistAppleCardScale(item: YTItem, userScale: Float): Float =
    auraArtistAppleCardWidth(auraContentKind(item), userScale) / auraTypeVisual(item).shelfWidth

/**
 * Apple's order of the shelves: Top canciones, Álbumes, Sencillos y EP, Videos musicales, Playlists, (en vivo), Recopilaciones,
 * Aparece en, Artistas similares — [appleArtistSectionRank]'s order with the artist's own Singles & EP shelf right after his albums
 * (9: between the albums, 2 × 4, and the videos, 2 × 5). Pure.
 */
internal fun auraArtistAppleSectionRank(title: String): Int =
    if (ArtistExtraSources.isSinglesShelf(title)) 9 else 2 * appleArtistSectionRank(title)

/** The indices of [titles] in the order the phone draws them ([auraArtistAppleSectionRank]; equal ranks keep their order). Pure. */
internal fun auraArtistAppleSectionOrder(titles: List<String>): List<Int> =
    titles.indices.sortedBy { auraArtistAppleSectionRank(titles[it]) }

/**
 * «Top canciones» as Apple's: pages of [AURA_ARTIST_APPLE_SONGS_PER_PAGE] rows swiped sideways, each page the width of the page
 * but [AURA_ARTIST_APPLE_SONG_PAGE_END], a rule between rows. The slot grows with the two text lines (row 870, large font).
 */
@Composable
internal fun AuraArtistAppleSongPages(
    itemCount: Int,
    modifier: Modifier = Modifier,
    itemContent: @Composable (index: Int) -> Unit,
) {
    if (itemCount <= 0) return
    val pageCount = (itemCount + AURA_ARTIST_APPLE_SONGS_PER_PAGE - 1) / AURA_ARTIST_APPLE_SONGS_PER_PAGE
    val rowSlot = with(LocalDensity.current) {
        maxOf(AURA_ARTIST_APPLE_SONG_ROW, AuraType.RowTitle.lineHeight.toDp() + AuraType.RowSubtitle.lineHeight.toDp() + AURA_ARTIST_APPLE_SONG_TEXT_PAD)
    }
    val rows = minOf(itemCount, AURA_ARTIST_APPLE_SONGS_PER_PAGE)
    val pageHeight = rowSlot * rows + 1.dp * (rows - 1)
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val pageWidth = maxWidth - AuraSpacing.Gutter - AURA_ARTIST_APPLE_SONG_PAGE_END
        val (listState, fling) = rememberAuraShelfFlingBehavior()
        LazyRow(
            state = listState,
            flingBehavior = fling,
            userScrollEnabled = pageCount > 1,
            contentPadding = PaddingValues(start = AuraSpacing.Gutter, end = AURA_ARTIST_APPLE_SONG_PAGE_END),
            horizontalArrangement = Arrangement.spacedBy(AURA_ARTIST_APPLE_CARD_GAP),
            modifier = Modifier
                .fillMaxWidth()
                .height(pageHeight + AuraSpacing.SectionGap)
                .padding(top = AuraSpacing.SectionGap)
                .passVerticalToParent(listState)
                .tvFocusRestorer(),
        ) {
            items(count = pageCount, key = { page -> "aura_artist_apple_song_page_$page" }) { page ->
                val start = page * AURA_ARTIST_APPLE_SONGS_PER_PAGE
                val end = minOf(start + AURA_ARTIST_APPLE_SONGS_PER_PAGE, itemCount)
                Column(Modifier.width(pageWidth).height(pageHeight)) {
                    for (i in start until end) {
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier.fillMaxWidth().height(rowSlot),
                        ) { itemContent(i) }
                        if (i < end - 1) AuraDivider(Modifier.padding(start = AURA_ARTIST_APPLE_SONG_ART + AuraSpacing.RowInner))
                    }
                }
            }
        }
    }
}
