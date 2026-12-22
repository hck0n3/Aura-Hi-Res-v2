package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.music.innertube.models.YTItem
import iad1tya.echo.music.R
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
 * Apple's order of the shelves: Top canciones, Último lanzamiento, Álbumes imprescindibles, Álbumes, Sencillos y EP,
 * Videos musicales, Playlists, en vivo, Recopilaciones, Aparece en, Artistas similares — [appleArtistSectionRank]. Pure.
 */
internal fun auraArtistAppleSectionRank(title: String): Int = appleArtistSectionRank(title)

/** The indices of [titles] in the order the phone draws them ([auraArtistAppleSectionRank]; equal ranks keep their order). Pure. */
internal fun auraArtistAppleSectionOrder(titles: List<String>): List<Int> =
    titles.indices.sortedBy { auraArtistAppleSectionRank(titles[it]) }

/** «Álbumes imprescindibles»: Apple's 134 px cover, one row every 156 px (102 dp + 8 dp above and below). */
internal val AURA_ARTIST_APPLE_ESSENTIAL_ART = 102.dp

/**
 * Where «Álbumes imprescindibles» goes among [orderedTitles]: after top songs and latest release (rank ≤ 1), before albums.
 * At the end when no shelf comes after. Pure.
 */
internal fun auraArtistAppleEssentialsIndex(orderedTitles: List<String>): Int =
    orderedTitles.indexOfFirst { auraArtistAppleSectionRank(it) > 1 }.takeIf { it >= 0 } ?: orderedTitles.size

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
    /** Row 1118 («B · Editorial», phone): the big heading, and Apple's note in larger type under the title. */
    editorial: Boolean = false,
) {
    if (essentials.isEmpty()) return
    item(key = "aura_artist_essentials_label", contentType = "aura_artist_section__label") {
        if (editorial) {
            AuraArtistEditorialHeading(title = title, onShowAll = null, modifier = Modifier.animateItem())
        } else {
            AuraSectionHeader(title = title, modifier = Modifier.animateItem(), detailPage = true)
        }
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
            columns = if (editorial) {
                { titleColor, subtitleColor ->
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = AuraType.RowTitle,
                            color = titleColor,
                            maxLines = 2,
                            overflow = AuraDefaultOverflow,
                        )
                        essential.description?.let { note ->
                            Text(
                                text = note,
                                style = AuraType.RowSubtitle.copy(fontSize = 15.sp, lineHeight = 20.sp),
                                color = subtitleColor,
                                maxLines = 3,
                                overflow = AuraDefaultOverflow,
                            )
                        }
                    }
                }
            } else null,
            modifier = Modifier
                .animateItem()
                .padding(horizontal = AuraSpacing.Gutter, vertical = 4.dp),
        )
    }
}

/*
 * Row 1118 (owner 2026-12-12): of three mockups of the artist page he chose «B · Editorial (nombre enorme y cifras arriba)» — a lower
 * photo, the name huge under it, the subscribers / monthly listeners / Spotify listeners as big figures right under the name, three
 * labelled buttons (Radio, Aleatorio, Suscribirme), the popular songs numbered, a big heading over every shelf with «Ver todo» at its
 * end, and «Acerca de» last in larger type. Phone only (the new design, a compact window that is not landscape); the pieces below
 * draw it, every tap stays the caller's (AuraArtistScreen.kt).
 */

/** The editorial photo: lower than the square hero — 390 × 300 in the mockup. */
internal const val AURA_ARTIST_EDITORIAL_PHOTO_RATIO = 1.3f

/** How far the huge name sits up on the photo's dissolved foot (36 px of the mockup's 390 px phone). */
internal val AURA_ARTIST_EDITORIAL_NAME_LIFT = 36.dp

/** From this font scale the figures and the buttons stack instead of sharing a line (Buscar's own threshold). */
private const val AURA_ARTIST_EDITORIAL_STACK_SCALE = 1.3f

/** Places the header [lift] higher, over the foot of the photo above it, and gives that height back to the list. */
internal fun Modifier.auraArtistEditorialLift(lift: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val up = lift.roundToPx().coerceIn(0, placeable.height)
    layout(placeable.width, placeable.height - up) { placeable.place(0, -up) }
}

/** The huge name with whatever goes before it (the small artist video, as today). It shrinks before it would be cut. */
@Composable
internal fun AuraArtistEditorialName(
    name: String,
    leading: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        leading()
        Text(
            text = name,
            style = AuraType.ScreenTitle.copy(
                fontSize = 42.sp,
                lineHeight = 1.05.em,
                letterSpacing = (-0.03).em,
                fontWeight = FontWeight.ExtraBold,
            ),
            color = AuraPalette.OnGround,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
            autoSize = TextAutoSize.StepBased(minFontSize = 22.sp, maxFontSize = 42.sp),
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
    }
}

/** One count under the name: [value] as the page has always written it, and what it counts. */
internal class AuraArtistEditorialFigure(val value: String, val label: String)

/** What a count's own text says besides its number: «3,4 M oyentes mensuales» → «oyentes mensuales», in any language. Pure. */
internal fun auraArtistEditorialFigureLabel(text: String, value: String): String = text.replace(value, "").trim()

/** The counts as big figures in one line (stacked with large fonts); only the ones there are, nothing when none. */
@Composable
internal fun AuraArtistEditorialFigures(figures: List<AuraArtistEditorialFigure>, modifier: Modifier = Modifier) {
    if (figures.isEmpty()) return
    val valueStyle = AuraType.ScreenTitle.copy(
        fontSize = 22.sp,
        lineHeight = 1.2.em,
        letterSpacing = (-0.02).em,
        fontWeight = FontWeight.ExtraBold,
    )
    val labelStyle = AuraType.RowSubtitle.copy(fontSize = 11.5.sp, lineHeight = 14.sp)
    if (LocalDensity.current.fontScale >= AURA_ARTIST_EDITORIAL_STACK_SCALE) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (figure in figures) {
                // The label under its figure: beside a long one («103.456.789») it lost «Spotify» at large fonts.
                Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                    Text(
                        text = figure.value,
                        style = valueStyle,
                        color = AuraPalette.OnGround,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 22.sp),
                    )
                    Text(text = figure.label, style = labelStyle, color = AuraPalette.OnGroundMuted, maxLines = 3, overflow = AuraDefaultOverflow)
                }
            }
        }
    } else {
        Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (figure in figures) {
                Column(
                    Modifier
                        .weight(1f)
                        .semantics(mergeDescendants = true) {},
                ) {
                    Text(
                        text = figure.value,
                        style = valueStyle,
                        color = AuraPalette.OnGround,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 22.sp),
                    )
                    Text(text = figure.label, style = labelStyle, color = AuraPalette.OnGroundMuted, maxLines = 3, overflow = AuraDefaultOverflow)
                }
            }
        }
    }
}

/** A labelled button of the page: [onClick] is the caller's own action (its tap is logged there). */
internal class AuraArtistEditorialAction(
    val icon: ImageVector,
    val label: String,
    val accent: Boolean,
    val onClick: () -> Unit,
)

/**
 * The page's buttons with their names — [actions] (Radio / Reproducir first, then Aleatorio) and Suscribirme / Suscrito last —
 * sharing one line, or stacked with large fonts. Solid fills, no glass; the main one in the accent colour.
 */
@Composable
internal fun AuraArtistEditorialActions(
    actions: List<AuraArtistEditorialAction>,
    subscribed: Boolean,
    onSubscribe: () -> Unit,
    modifier: Modifier = Modifier,
    /** Row 1608 (owner 2026-12-17): the round «No recomendar» after Suscribirme; null = not offered. */
    onDoNotRecommend: (() -> Unit)? = null,
    /** Row 2010 (owner 2026-12-22): the artist is hidden — the button is lit and the same tap undoes it. */
    notRecommended: Boolean = false,
) {
    val blockLabel = stringResource(if (notRecommended) R.string.do_not_recommend_active else R.string.do_not_recommend)
    val star = if (subscribed) Icons.Rounded.Star else Icons.Rounded.StarBorder
    val subscribeLabel = stringResource(if (subscribed) R.string.subscribed else R.string.subscribe)
    if (LocalDensity.current.fontScale >= AURA_ARTIST_EDITORIAL_STACK_SCALE) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (action in actions) {
                AuraArtistEditorialButton(action.icon, action.label, action.accent, action.onClick, Modifier.fillMaxWidth())
            }
            AuraArtistEditorialButton(star, subscribeLabel, false, onSubscribe, Modifier.fillMaxWidth(), checked = subscribed)
            if (onDoNotRecommend != null) {
                AuraArtistEditorialButton(AuraIcons.Block, blockLabel, notRecommended, onDoNotRecommend, Modifier.fillMaxWidth())
            }
        }
    } else {
        BoxWithConstraints(modifier.fillMaxWidth()) {
            // A narrow button (a 360 dp phone) drops its icon, so «Suscribirme» keeps the whole word.
            val count = actions.size + 1
            val roundWidth = if (onDoNotRecommend != null) AuraSpacing.MinTouchTarget + 8.dp else 0.dp
            val buttonWidth = (maxWidth - roundWidth - 8.dp * (count - 1)) / count
            val showIcon = buttonWidth >= 112.dp * LocalDensity.current.fontScale
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (action in actions) {
                    AuraArtistEditorialButton(action.icon, action.label, action.accent, action.onClick, Modifier.weight(1f), showIcon = showIcon)
                }
                AuraArtistEditorialButton(star, subscribeLabel, false, onSubscribe, Modifier.weight(1f), checked = subscribed, showIcon = showIcon)
                if (onDoNotRecommend != null) {
                    // Row 1608: a 48 dp circle, the same solid fill; its name is spoken, not written.
                    val tapLabel = if (notRecommended) stringResource(R.string.hidden_items_undo) else blockLabel
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(AuraSpacing.MinTouchTarget)
                            .clip(CircleShape)
                            .background(if (notRecommended) AuraPalette.Teal else AuraSearchSolidFill)
                            .clickable(role = Role.Button, onClickLabel = tapLabel, onClick = onDoNotRecommend),
                    ) {
                        AuraIconGlyph(
                            icon = AuraIcons.Block,
                            contentDescription = blockLabel,
                            size = 20.dp,
                            tint = if (notRecommended) AuraPalette.OnAccent else AuraPalette.OnGround,
                        )
                    }
                }
            }
        }
    }
}

/** One labelled pill, 48 dp high; with [checked] it is a switch (Suscribirme / Suscrito), otherwise a button. */
@Composable
private fun AuraArtistEditorialButton(
    icon: ImageVector,
    label: String,
    accent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    checked: Boolean? = null,
    showIcon: Boolean = true,
) {
    val ink = if (accent) AuraPalette.OnAccent else AuraPalette.OnGround
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
            .clip(AuraShapes.Pill)
            .background(if (accent) AuraPalette.Teal else AuraSearchSolidFill)
            .then(
                if (checked != null) {
                    Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = { onClick() })
                } else {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                },
            )
            .padding(horizontal = 10.dp),
    ) {
        if (showIcon) {
            AuraIconGlyph(icon = icon, contentDescription = null, size = 18.dp, tint = ink)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = AuraType.Chip.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
            color = ink,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 13.sp),
        )
    }
}

/**
 * A shelf's big heading: a hairline above, the title large, «Ver todo» at its end in the accent colour. The whole line opens the
 * shelf's list ([onShowAll], the caller's), as the heading it replaces did; null = a heading with nothing behind it.
 */
@Composable
internal fun AuraArtistEditorialHeading(
    title: String,
    onShowAll: (() -> Unit)?,
    modifier: Modifier = Modifier,
    gutter: Dp = AuraSpacing.Gutter,
) {
    val rule = AuraPalette.OnGround.copy(alpha = 0.14f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(start = gutter, end = gutter, top = 18.dp)
            .drawBehind { drawLine(rule, Offset.Zero, Offset(size.width, 0f), strokeWidth = 1.dp.toPx()) }
            .then(
                if (onShowAll != null) {
                    Modifier
                        .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
                        .clip(AuraShapes.Highlight)
                        .clickable(onClickLabel = stringResource(R.string.novedades_see_all), role = Role.Button, onClick = onShowAll)
                } else {
                    Modifier
                },
            )
            .padding(top = 10.dp, bottom = 6.dp),
    ) {
        Text(
            text = title,
            style = AuraType.ContentSection.copy(
                fontSize = 22.sp,
                lineHeight = 1.2.em,
                letterSpacing = (-0.02).em,
                fontWeight = FontWeight.ExtraBold,
            ),
            color = AuraPalette.OnGround,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
        )
        if (onShowAll != null) {
            Text(
                text = stringResource(R.string.novedades_see_all),
                style = AuraType.RowTitle.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
                color = AuraPalette.Teal,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
        }
    }
}

/** A song of a ranked list with its place before it, large and in the accent colour; the place is drawn, not read out. */
@Composable
internal fun AuraArtistEditorialNumbered(number: Int, content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = number.toString(),
            style = AuraType.ScreenTitle.copy(
                fontSize = 22.sp,
                lineHeight = 1.2.em,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            ),
            color = AuraPalette.Teal,
            maxLines = 1,
            softWrap = false,
            overflow = AuraDefaultOverflow,
            modifier = Modifier
                .widthIn(min = 28.dp)
                .clearAndSetSemantics {},
        )
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) { content() }
    }
}
