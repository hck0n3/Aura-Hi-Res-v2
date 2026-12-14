package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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

/** Row 1124 (Biblioteca «C · Compacto sólido», phone): the lower picture of the compact hub, from the screen's top. */
private val AURA_LIBRARY_HERO_COMPACT_HEIGHT = 200.dp

/**
 * The covers of the albums and playlists saved last (newest first by the date they were saved, the order of the library's own
 * «Fecha de creación» sort), one per picture, at most [AURA_LIBRARY_HERO_COVERS]. Pure.
 */
internal fun auraLibraryHeroCovers(albums: List<Album>, playlists: List<Playlist>): List<AuraLibraryHeroCover> {
    val fromAlbums = albums.mapNotNull { album ->
        album.album.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { album.album.bookmarkedAt to AuraLibraryHeroCover(album.id, it) }
    }
    val fromPlaylists = playlists.mapNotNull { playlist ->
        playlist.thumbnails.firstOrNull()?.takeIf { it.isNotBlank() }?.let {
            playlist.playlist.bookmarkedAt to AuraLibraryHeroCover(playlist.id, it, listArt = playlist.playlist.thumbnailUrl != null)
        }
    }
    return (fromAlbums + fromPlaylists)
        .sortedByDescending { it.first }
        .distinctBy { it.second.url }
        .take(AURA_LIBRARY_HERO_COVERS)
        .map { it.second }
}

/**
 * One picture of the heading. Row 1236 (owner: «No quiero cuadrícula en las listas», «Sí, en todas»): [listArt] — the list's own
 * picture (YouTube's 2×2 collage drawn as its first cover); never a song's cover standing in for a list without one, nor an album's.
 */
internal data class AuraLibraryHeroCover(val seed: String, val url: String, val listArt: Boolean = false)

/**
 * The heading: [covers] (six as a 3×2 mosaic, fewer as the newest one alone) from the very top of the screen — pulled up by
 * [pullUp], the list's top padding, as Inicio's hero is — under Inicio's ground fade, with [title] in the page's big type at
 * its foot. Static: nothing is drawn per frame.
 */
@Composable
internal fun AuraLibraryHero(
    title: String,
    covers: List<AuraLibraryHeroCover>,
    pullUp: Dp,
    modifier: Modifier = Modifier,
    /** Row 1124: the compact hub's lower picture ([AURA_LIBRARY_HERO_COMPACT_HEIGHT]) instead of Inicio's share of the window. */
    compact: Boolean = false,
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
        val height = maxOf(
            if (compact) AURA_LIBRARY_HERO_COMPACT_HEIGHT else (auraWindowInfo().heightDp * AURA_LIBRARY_HERO_SCREEN_SHARE).dp,
            // Row 1151 (review): the list now starts right under the status bar ([pullUp] smaller); the floor stays the one it had
            // under the frosted bar, so the covers keep their size.
            auraTopBarContentPadding() + 120.dp,
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            // Row 1131: on the new design's deep ground the covers' foot dissolves into it (as Inicio's photo, AuraHomeHero.kt).
            val dissolve = if (AuraPalette.FlatGround) Modifier.auraHeroDissolve(AURA_HERO_FOOT_DISSOLVE) else Modifier
            if (covers.size >= AURA_LIBRARY_HERO_COVERS) {
                Column(Modifier.fillMaxSize().then(dissolve)) {
                    covers.chunked(3).take(2).forEach { row ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        ) {
                            row.forEach { (seed, url, listArt) ->
                                AuraStableCoverImage(
                                    url = url,
                                    contentScale = ContentScale.Crop,
                                    seed = seed,
                                    decodeTo = 384,
                                    listArt = listArt,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                )
                            }
                        }
                    }
                }
            } else {
                val (seed, url, listArt) = covers.first()
                AuraStableCoverImage(
                    url = url,
                    contentScale = ContentScale.Crop,
                    seed = seed,
                    decodeTo = 1024,
                    listArt = listArt,
                    modifier = Modifier.fillMaxSize().then(dissolve),
                )
            }
            // Inicio's hero fade (AuraHomeHero.kt): the status bar's icons read over any cover, the foot melts into the page.
            Box(
                Modifier
                    .matchParentSize()
                    .drawWithCache {
                        val ground = AuraPalette.GroundDrawn
                        // Row 1131: on the deep ground only the status bar's stop — the photo's own foot dissolves into the ground instead.
                        val fade = if (AuraPalette.FlatGround) {
                            Brush.verticalGradient(0f to ground.copy(alpha = 0.5f), 0.18f to Color.Transparent)
                        } else {
                            Brush.verticalGradient(
                                0f to ground.copy(alpha = 0.5f),
                                0.18f to Color.Transparent,
                                0.46f to Color.Transparent,
                                0.66f to ground.copy(alpha = 0.3f),
                                0.84f to ground.copy(alpha = 0.68f),
                                1f to ground,
                            )
                        }
                        onDrawBehind { drawRect(fade) }
                    },
            )
            Text(
                text = AnnotatedString(title),
                style = AuraType.ScreenTitle,
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                autoSize = if (auraInterInForce()) AuraScreenTitleAutoSize else null,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, bottom = 6.dp)
                    .semantics { heading() },
            )
        }
    }
}
