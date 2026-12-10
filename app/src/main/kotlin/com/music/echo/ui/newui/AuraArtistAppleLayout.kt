package iad1tya.echo.music.ui.newui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.innertube.models.YTItem
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources

/*
 * Row 1069 (owner, beta9: «Cuando entre a un artista quiero ese orden y esos tamaños de todos los elementos. Eso lo estoy sacando
 * de Apple Music» — «en Aura los siento muy pequeños»): the artist page of the new design on a phone takes the section order and
 * the sizes of Apple Music's artist page, measured on his screenshot (540 px wide ≙ a 411 dp phone: 1 px = 0.761 dp) — and, his
 * decision, «nunca más pequeño que hoy»: where Apple's element is smaller, Aura's own size stays (similar artists, the song pages
 * of four 66 dp rows with 50 dp covers, 14 dp between cards). Tablets, wide panes, the TV and the previous design keep theirs.
 */

/** Square covers (albums, singles, playlists, compilations, «Aparece en»): Apple's 217 px (Inicio's 150 dp before). */
internal val AURA_ARTIST_APPLE_COVER_WIDTH = 165.dp

/** 16:9 music videos: Apple's 449 px, two covers and the gap between them (Inicio's 248 dp before). */
internal val AURA_ARTIST_APPLE_VIDEO_WIDTH = 342.dp

/** Similar artists: Aura's 150 dp (Apple's 138 px = 105 dp would be smaller than today). */
internal val AURA_ARTIST_APPLE_ARTIST_WIDTH = 150.dp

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
