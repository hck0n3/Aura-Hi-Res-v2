
@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package iad1tya.echo.music.ui.newui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.currentCompositeKeyHashCode
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Ronda 5 (premium UX, dueño): la transición "hero" — la portada de un álbum crece visualmente desde
 * la tarjeta en Inicio hasta el header de AlbumScreen, en vez de que la navegación simplemente
 * reemplace la pantalla. Alcance decidido con el dueño (2026-09-23): SOLO álbum, SOLO desde Inicio,
 * para probarla en dispositivo antes de extenderla a Artista/Playlist/Biblioteca/Buscar — ver el
 * comentario en MainActivity.kt sobre por qué esto no se pudo verificar visualmente desde aquí.
 *
 * [SharedTransitionScope] solo existe dentro de un `SharedTransitionLayout` (armado una vez en
 * MainActivity.kt, envolviendo el NavHost — nunca se reconstruye por pantalla) y
 * [AnimatedVisibilityScope] solo existe dentro del `composable { }` de cada destino de Navigation
 * Compose. Ninguno de los dos llega por defecto a un composable anidado varios niveles adentro (una
 * tarjeta de portada dentro de un estante dentro de una pantalla), así que se publican una vez aquí y
 * cada composable que los necesita los lee — sin tener que agregar un parámetro nuevo a toda la cadena
 * de llamadas entre el NavHost y la tarjeta.
 *
 * `null` por defecto (no `error()`): un composable de portada puede vivir fuera de cualquier pantalla
 * navegable (por ejemplo dentro de un diálogo, o en un preview) y ahí simplemente no hay transición que
 * animar — [auraSharedAlbumCoverElement] ya maneja ese caso devolviendo el modifier sin tocar.
 */
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalNavAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * Publica ambos locals para todo lo que se componga dentro de [content] — se llama una vez por cada
 * destino de Navigation Compose que participe de una transición compartida (hoy: Inicio como origen,
 * Álbum como destino), pasando el propio `AnimatedVisibilityScope` que el `composable { }` de ese
 * destino ya trae como receptor.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ProvideNavSharedTransition(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    /**
     * Row 1298: the pages added by that row pass [LocalAuraRichMotion] — off, they publish nothing, exactly as before them.
     * The provider itself stays, so a flip of the switch (the battery saver) never rebuilds the page or loses its scroll.
     */
    enabled: Boolean = true,
    /** Row 1302: the page's rows come in one after the other when it opens (never Inicio: the screen the app opens on). */
    stagger: Boolean = true,
    content: @Composable () -> Unit,
) {
    // Row 1300: the browsing pages that publish this (never Ajustes, the equalizer, the bars or the player) also sink their
    // cards, buttons and rows under the finger — with the rich motion only, read from the same switch.
    val base = LocalIndication.current
    val rich = LocalAuraRichMotion.current
    val indication = remember(base, rich) { auraPressIndication(base, rich) }
    val entrance = rememberAuraStagger(enabled = rich && stagger)
    CompositionLocalProvider(
        LocalSharedTransitionScope provides sharedTransitionScope.takeIf { enabled },
        LocalNavAnimatedVisibilityScope provides animatedVisibilityScope.takeIf { enabled },
        LocalIndication provides indication,
        LocalAuraStagger provides entrance,
        content = content,
    )
}

/**
 * La portada de ESTE álbum participa en la transición hero si — y solo si — hay un
 * [SharedTransitionScope] y un [AnimatedVisibilityScope] publicados (este destino/origen fue envuelto
 * con [ProvideNavSharedTransition]); si no, devuelve el modifier intacto — el mismo comportamiento de
 * siempre, sin animación, para cualquier tarjeta de portada que no participe todavía (que es casi
 * todas: el alcance de esta ronda es solo Inicio → Álbum).
 *
 * `sharedBounds`, no `sharedElement`: el origen (tarjeta cuadrada 1:1) y el destino (hero, a veces
 * banda ancha en pantallas grandes — ver AuraAlbumHero) no comparten la misma proporción, y
 * `sharedElement` asume que sí. `sharedBounds` anima el CONTENEDOR entre ambas formas; el contenido de
 * adentro (la imagen) se recorta a lo que quepa en cada instante, que es exactamente cómo se ve el
 * mismo gesto en Spotify/Apple Music.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.auraSharedAlbumCoverElement(albumId: String): Modifier {
    // Lean mode (registry 395): no per-card bounds tracking — each Inicio album card carried one, and the hero
    // transition itself is exactly the kind of extra work a 1-2 GB phone should not do.
    if (iad1tya.echo.music.utils.rememberLeanMode()) return this
    val sharedTransitionScope = LocalSharedTransitionScope.current ?: return this
    val animatedVisibilityScope = LocalNavAnimatedVisibilityScope.current ?: return this
    // Row 1298: with the rich motion on, Inicio's album cards are origins like every other cover (only the tapped one).
    if (LocalAuraRichMotion.current) {
        return auraSharedOrigin(sharedTransitionScope, animatedVisibilityScope, AuraSharedHeroKind.Album.key(albumId))
    }
    return with(sharedTransitionScope) {
        this@auraSharedAlbumCoverElement.sharedBounds(
            rememberSharedContentState(key = "aura-album-cover-$albumId"),
            animatedVisibilityScope = animatedVisibilityScope,
        )
    }
}

/** Row 1298: what a cover opens — its key names the page whose header it grows into. */
enum class AuraSharedHeroKind {
    Album,
    Playlist,
    Artist;

    /** Album keeps Ronda 5's key. A YouTube list id is read without its «VL» browse prefix, as the list routes take it. */
    fun key(id: String): String = when (this) {
        Album -> "aura-album-cover-$id"
        Playlist -> "aura-playlist-cover-${id.removePrefix("VL")}"
        Artist -> "aura-artist-cover-$id"
    }
}

/**
 * Row 1298: the cover the finger last went down on, by key and by its place in the composition. Two cards of the same
 * album (Inicio can show one in two shelves) would be two origins of one key; once the finger has gone down on one of
 * them, only that one takes part, there and on the way back (its place is the same when the page comes back).
 */
internal object AuraHeroOrigin {
    var pressed by mutableStateOf<Pair<String, Long>?>(null)

    /** Pure, for test: a cover of [key] at [place] takes part unless another cover of the same key was the one pressed. */
    fun takesPart(pressed: Pair<String, Long>?, key: String, place: Long): Boolean =
        pressed == null || pressed.first != key || pressed.second == place
}

/** Row 1298: the flight's spring — [AuraRichMotionValues.HERO_STIFFNESS], no bounce. */
private val AuraHeroBounds = object : BoundsTransform {
    override fun createAnimationSpec(initialBounds: Rect, targetBounds: Rect): FiniteAnimationSpec<Rect> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = AuraRichMotionValues.HERO_STIFFNESS,
        visibilityThreshold = Rect.VisibilityThreshold,
    )
}

/**
 * Row 1298 (owner 2026-12-14): a cover on a list, a shelf or a grid that opens an album, a list or an artist grows into that
 * page's header and goes back to its place. Nothing without [LocalAuraRichMotion] or outside a page that publishes the
 * transition (Buscar never does: row 1024).
 */
@Composable
fun Modifier.auraSharedCoverElement(kind: AuraSharedHeroKind, id: String): Modifier {
    if (!LocalAuraRichMotion.current) return this
    val sharedTransitionScope = LocalSharedTransitionScope.current ?: return this
    val animatedVisibilityScope = LocalNavAnimatedVisibilityScope.current ?: return this
    return auraSharedOrigin(sharedTransitionScope, animatedVisibilityScope, kind.key(id))
}

/**
 * Row 1298: the header of the page a cover opens — always the destination of its key. Album keeps Ronda 5's hero when the
 * rich motion is off; the other pages have none then.
 */
@Composable
fun Modifier.auraSharedHeaderElement(kind: AuraSharedHeroKind, id: String): Modifier {
    if (!LocalAuraRichMotion.current) return if (kind == AuraSharedHeroKind.Album) auraSharedAlbumCoverElement(id) else this
    val sharedTransitionScope = LocalSharedTransitionScope.current ?: return this
    val animatedVisibilityScope = LocalNavAnimatedVisibilityScope.current ?: return this
    return with(sharedTransitionScope) {
        this@auraSharedHeaderElement.sharedBounds(
            rememberSharedContentState(key = kind.key(id)),
            animatedVisibilityScope = animatedVisibilityScope,
            boundsTransform = AuraHeroBounds,
        )
    }
}

/** Row 1298: the YouTube item's cover as an origin, for the three kinds that open a page with a header. */
@Composable
internal fun Modifier.auraSharedYtItemCover(item: com.music.innertube.models.YTItem): Modifier = when (item) {
    is com.music.innertube.models.AlbumItem -> auraSharedCoverElement(AuraSharedHeroKind.Album, item.id)
    is com.music.innertube.models.PlaylistItem -> auraSharedCoverElement(AuraSharedHeroKind.Playlist, item.id)
    is com.music.innertube.models.ArtistItem -> auraSharedCoverElement(AuraSharedHeroKind.Artist, item.id)
    else -> this
}

@Composable
private fun Modifier.auraSharedOrigin(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    key: String,
): Modifier {
    val place = currentCompositeKeyHashCode
    val takesPart by remember(key, place) { derivedStateOf { AuraHeroOrigin.takesPart(AuraHeroOrigin.pressed, key, place) } }
    // Noted on the way down (Initial pass, nothing consumed): the click and every gesture over the cover are untouched.
    val noted = this.pointerInput(key, place) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            AuraHeroOrigin.pressed = key to place
        }
    }
    if (!takesPart) return noted
    return with(sharedTransitionScope) {
        noted.sharedBounds(
            rememberSharedContentState(key = key),
            animatedVisibilityScope = animatedVisibilityScope,
            boundsTransform = AuraHeroBounds,
        )
    }
}
