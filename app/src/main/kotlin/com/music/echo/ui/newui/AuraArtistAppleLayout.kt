package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.innertube.models.YTItem
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import iad1tya.echo.music.utils.AppleMusicArtistPage

/*
 * Row 1069 (owner, beta9: «Cuando entre a un artista quiero ese orden y esos tamaños de todos los elementos. Eso lo estoy sacando
 * de Apple Music» — «en Aura los siento muy pequeños»): the artist page of the new design on a phone takes the section order and
 * the sizes of Apple Music's artist page, measured on his screenshot (540 px wide ≙ a 411 dp phone: 1 px = 0.761 dp) — and, his
 * decision, «nunca más pequeño que hoy»: where Apple's element is smaller, Aura's own size stays (similar artists, the song pages
 * of four 66 dp rows with 50 dp covers, 14 dp between cards). Tablets, wide panes, the TV and the previous design keep theirs.
 */

/** Square covers (albums, singles, playlists, compilations, «Aparece en»): Apple's 217 px (Inicio's 150 dp before). */
internal val AURA_ARTIST_APPLE_COVER_WIDTH = 165.dp

/** 16:9 music videos: Apple's 449 px, two covers and the gap between them (Inicio's 248 dp before), on a 411 dp phone. */
internal val AURA_ARTIST_APPLE_VIDEO_WIDTH = 342.dp

/** Similar artists: Aura's 150 dp (Apple's 138 px = 105 dp would be smaller than today). */
internal val AURA_ARTIST_APPLE_ARTIST_WIDTH = 150.dp

/** The phone the screenshot stands for (540 px ≙ 411 dp): Apple's video is [AURA_ARTIST_APPLE_VIDEO_WIDTH] of it. */
internal val AURA_ARTIST_APPLE_PHONE_WIDTH = 411.dp

/**
 * Review fix: the video's width on a page [paneWidth] wide — Apple's 342 dp on a 411 dp phone and Apple's proportion of the width on a
 * narrower one (360 dp → 299 dp: the card no longer runs past the screen and the next one peeks), never below the new Inicio's 248 dp
 * of before nor above 342 dp. Pure.
 */
internal fun auraArtistAppleVideoWidth(paneWidth: Dp): Dp =
    (paneWidth * (AURA_ARTIST_APPLE_VIDEO_WIDTH / AURA_ARTIST_APPLE_PHONE_WIDTH))
        .coerceIn(AURA_NEW_HOME_VIDEO_WIDTH, AURA_ARTIST_APPLE_VIDEO_WIDTH)

/**
 * The card width of [kind] at [userScale] (the new Inicio's «Inicio enriquecido» × grid size, 1 at their defaults) on a page
 * [paneWidth] wide (only a video's depends on it, [auraArtistAppleVideoWidth]). Pure.
 */
internal fun auraArtistAppleCardWidth(kind: AuraContentKind, userScale: Float, paneWidth: Dp): Dp = when (kind) {
    AuraContentKind.Video -> auraArtistAppleVideoWidth(paneWidth)
    AuraContentKind.Artist -> AURA_ARTIST_APPLE_ARTIST_WIDTH
    else -> AURA_ARTIST_APPLE_COVER_WIDTH
} * userScale

/** The card scale that draws [item] at [auraArtistAppleCardWidth] through [AuraTypedYtCoverCard]. */
internal fun auraArtistAppleCardScale(item: YTItem, userScale: Float, paneWidth: Dp): Float =
    auraArtistAppleCardWidth(auraContentKind(item), userScale, paneWidth) / auraTypeVisual(item).shelfWidth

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

/** «Álbumes imprescindibles»: Apple's 134 px cover, one row every 156 px (102 dp + 8 dp above and below). */
internal val AURA_ARTIST_APPLE_ESSENTIAL_ART = 102.dp

/**
 * Where «Álbumes imprescindibles» goes among [orderedTitles] (the shelves in the order drawn): Apple's place, after its top songs and
 * latest release — the shared rank 3 of [appleArtistSectionRank]; at the end when no shelf comes after. Pure.
 */
internal fun auraArtistAppleEssentialsIndex(orderedTitles: List<String>): Int =
    orderedTitles.indexOfFirst { auraArtistAppleSectionRank(it) > 2 * 3 }.takeIf { it >= 0 } ?: orderedTitles.size

/**
 * Row 1069 (owner, beta9): Apple Music's «Álbumes imprescindibles» — its heading, then one row per album: the cover, the title, Apple's
 * note on one line and a chevron. [essentials] are the page's own items ([ArtistExtraSources.essentialItems]): a tap opens it as on
 * its shelf, a long press its menu. Nothing when there are none.
 */
internal fun LazyListScope.auraArtistAppleEssentialItems(
    essentials: List<Pair<YTItem, AppleMusicArtistPage.Essential>>,
    title: String,
    onClick: (YTItem) -> Unit,
    onLongClick: (YTItem) -> Unit,
) {
    if (essentials.isEmpty()) return
    item(key = "aura_artist_essentials_label", contentType = "aura_artist_section__label") {
        AuraSectionHeader(title = title, modifier = Modifier.animateItem(), detailPage = true)
    }
    items(
        count = essentials.size,
        key = { "aura_artist_essential_${essentials[it].first.id}" },
        contentType = { "aura_artist_essential" },
    ) { index ->
        val (item, essential) = essentials[index]
        AuraRow(
            title = item.title,
            subtitle = essential.description,
            onClick = { onClick(item) },
            onLongClick = { onLongClick(item) },
            artwork = {
                AuraCover(thumbnailUrl = item.thumbnail, size = AURA_ARTIST_APPLE_ESSENTIAL_ART, seed = item.id)
            },
            trailing = {
                AuraIconGlyph(icon = AuraIcons.ChevronRight, contentDescription = null, size = 18.dp, tint = AuraPalette.OnGroundMuted)
            },
            modifier = Modifier
                .animateItem()
                .padding(horizontal = AuraSpacing.Gutter, vertical = 4.dp),
        )
    }
}
