package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.Playlist

/*
 * Owner 2026-12-12 («quiero que todo bonito y premium como la página de inicio»; chosen: «Cabecera como Inicio»): the new design's
 * Biblioteca opens, like Inicio's «Tu sonido de hoy», on a picture under the status bar — the covers the user saved last, as one
 * mosaic — fading into the page with Inicio's own fade, the big title on it. Only the heading changes: the chips, the shortcuts,
 * «Fijados» and «Ver todo» stay where and as they were.
 */

/** The most covers the mosaic shows (three across, two down). */
private const val AURA_LIBRARY_HERO_COVERS = 6

/** The picture's height, from the screen's top, as a share of the window's height: Inicio's hero's (AuraHomeHero.kt). */
private const val AURA_LIBRARY_HERO_SCREEN_SHARE = 0.48f

/**
 * The covers of the albums and playlists saved last (newest first by the date they were saved, the order of the library's own
 * «Fecha de creación» sort), one per picture, at most [AURA_LIBRARY_HERO_COVERS]: (seed, url). Pure.
 */
internal fun auraLibraryHeroCovers(albums: List<Album>, playlists: List<Playlist>): List<Pair<String, String>> {
    val fromAlbums = albums.mapNotNull { album ->
        album.album.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { Triple(album.album.bookmarkedAt, album.id, it) }
    }
    val fromPlaylists = playlists.mapNotNull { playlist ->
        playlist.thumbnails.firstOrNull()?.takeIf { it.isNotBlank() }?.let { Triple(playlist.playlist.bookmarkedAt, playlist.id, it) }
    }
    return (fromAlbums + fromPlaylists)
        .sortedByDescending { it.first }
        .distinctBy { it.third }
        .take(AURA_LIBRARY_HERO_COVERS)
        .map { it.second to it.third }
}

/**
 * The heading: [covers] (six as a 3×2 mosaic, fewer as the newest one alone) from the very top of the screen — pulled up by
 * [pullUp], the list's top padding, as Inicio's hero is — under Inicio's ground fade, with [title] in the page's big type at
 * its foot. Static: nothing is drawn per frame.
 */
@Composable
internal fun AuraLibraryHero(
    title: String,
    covers: List<Pair<String, String>>,
    pullUp: Dp,
    modifier: Modifier = Modifier,
    /** Row 1121 (Biblioteca «D · Revista», phone): the title larger, shrinking step by step before it would be cut. */
    bigTitle: Boolean = false,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val up = pullUp.roundToPx().coerceAtMost(placeable.height)
                layout(placeable.width, placeable.height - up) { placeable.place(0, -up) }
            },
    ) {
        val height = maxOf((auraWindowInfo().heightDp * AURA_LIBRARY_HERO_SCREEN_SHARE).dp, pullUp + 120.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            if (covers.size >= AURA_LIBRARY_HERO_COVERS) {
                Column(Modifier.fillMaxSize()) {
                    covers.chunked(3).take(2).forEach { row ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        ) {
                            row.forEach { (seed, url) ->
                                AuraStableCoverImage(
                                    url = url,
                                    contentScale = ContentScale.Crop,
                                    seed = seed,
                                    decodeTo = 384,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                )
                            }
                        }
                    }
                }
            } else {
                val (seed, url) = covers.first()
                AuraStableCoverImage(
                    url = url,
                    contentScale = ContentScale.Crop,
                    seed = seed,
                    decodeTo = 1024,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // Inicio's hero fade (AuraHomeHero.kt): the status bar's icons read over any cover, the foot melts into the page.
            Box(
                Modifier
                    .matchParentSize()
                    .drawWithCache {
                        val ground = AuraPalette.GroundDrawn
                        val fade = Brush.verticalGradient(
                            0f to ground.copy(alpha = 0.5f),
                            0.18f to Color.Transparent,
                            0.46f to Color.Transparent,
                            0.66f to ground.copy(alpha = 0.3f),
                            0.84f to ground.copy(alpha = 0.68f),
                            1f to ground,
                        )
                        onDrawBehind { drawRect(fade) }
                    },
            )
            Text(
                text = AnnotatedString(title),
                style = if (bigTitle) {
                    AuraType.ScreenTitle.copy(fontSize = 42.sp, lineHeight = 1.1.em, letterSpacing = (-0.03).em, fontWeight = FontWeight.ExtraBold)
                } else {
                    AuraType.ScreenTitle
                },
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                autoSize = if (bigTitle) {
                    TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = 42.sp)
                } else if (auraInterInForce()) {
                    AuraScreenTitleAutoSize
                } else {
                    null
                },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, bottom = 6.dp)
                    .semantics { heading() },
            )
        }
    }
}
