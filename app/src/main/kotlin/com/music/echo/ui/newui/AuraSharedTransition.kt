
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
import android.os.SystemClock
import androidx.compose.foundation.LocalIndication
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.currentCompositeKeyHashCode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.node.ModifierNodeElement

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
    // Row 1298 review: the cover this page was opened from — the press its card's click left a moment ago, taken when the page
    // is first composed (read without observing: nothing recomposes for it) and kept with the page's saved state, so its way
    // back from a deeper page is the same flight. No press (the player's «Ir al álbum», a tab, a deep link): no flight.
    val openedBy = rememberSaveable { mutableStateOf(if (rich) AuraHeroOrigin.fresh(SystemClock.uptimeMillis()) else null) }.value
    if (rich) {
        // While the page lives its flight is alive (the cover it came from takes part on the way back); the press is spent.
        DisposableEffect(openedBy) {
            AuraHeroOrigin.opened(openedBy)
            onDispose { AuraHeroOrigin.closed(openedBy) }
        }
    }
    CompositionLocalProvider(
        LocalSharedTransitionScope provides sharedTransitionScope.takeIf { enabled },
        LocalNavAnimatedVisibilityScope provides animatedVisibilityScope.takeIf { enabled },
        LocalIndication provides indication,
        LocalAuraStagger provides entrance,
        LocalAuraHeroOpenedBy provides openedBy,
        content = content,
    )
}

/** Row 1298 review: the origin the page under it was opened from ([ProvideNavSharedTransition]); null = none, no header flies. */
internal val LocalAuraHeroOpenedBy = compositionLocalOf<AuraHeroOrigin.Flight?> { null }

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
 * Row 1298 (review): which covers fly. An origin is one cover: its key AND its place in the composition (two cards of one album
 * — Inicio can show it in two shelves — are two origins). It takes part only when ITS card's click was the one that opened the
 * page (the press, spent when that page appears), or while that page lives (the way back). A header takes part only on the
 * page a press of its key opened ([LocalAuraHeroOpenedBy]). So nothing flies between two pages that both merely show a cover
 * (Inicio ⇄ Biblioteca, Inicio ⇄ Novedades, the player's «Ir al álbum»), and a scroll that starts on a cover records nothing.
 */
internal object AuraHeroOrigin {
    /** One origin: the cover's key and its place ([currentCompositeKeyHashCode], the same when its page comes back). */
    internal data class Flight(val key: String, val place: Long) : java.io.Serializable {
        /**
         * Row 1298 second review: the tapped card's picture, so the page it opens can show it in a provisional header while its
         * own data loads ([auraHeroOpening]). Outside the identity (not in the data class's equality); saved with the page.
         */
        var picture: Picture? = null
    }

    /** Row 1298 second review: a card's picture as its cover asked for it (the same request: the bitmap in the memory cache). */
    internal data class Picture(val url: String, val decodeTo: Int, val listArt: Boolean) : java.io.Serializable

    private class Press(val flight: Flight, val atMs: Long)

    private var pending by mutableStateOf<Press?>(null)
    private val flights = mutableStateListOf<Flight>()

    /** From the card's click ([auraHeroClick]): every way it is activated (finger, TalkBack, keyboard), never a scroll. */
    fun press(flight: Flight) {
        pending = Press(flight, SystemClock.uptimeMillis())
    }

    /** The press a page appearing now was opened by, if any (not observed: a composition reads it once). */
    fun fresh(nowMs: Long): Flight? =
        Snapshot.withoutReadObservation { pending }?.takeIf { pressIsFresh(it.atMs, nowMs) }?.flight

    /** A page appeared: its flight lives with it, and any press is spent (one left without a page opening goes too). */
    fun opened(flight: Flight?) {
        if (flight != null) flights += flight
        pending = null
    }

    fun closed(flight: Flight?) {
        if (flight != null) flights.remove(flight)
    }

    /** Observed by the cover's shared bounds: a change re-evaluates the match. */
    fun originEnabled(origin: Flight): Boolean = originTakesPart(pending?.flight, flights, origin)

    /** Pure, for test: the press opens a page within [AuraRichMotionValues.HERO_PRESS_VALID_MS] or it is not that page's. */
    fun pressIsFresh(atMs: Long, nowMs: Long): Boolean = nowMs - atMs in 0..AuraRichMotionValues.HERO_PRESS_VALID_MS

    /** Pure, for test: this very cover was clicked, or the page it opened lives. Nothing pressed: no cover. */
    fun originTakesPart(pressed: Flight?, flying: List<Flight>, origin: Flight): Boolean = origin == pressed || origin in flying

    /** Pure, for test: a header flies only on the page a press of its key opened. */
    fun headerTakesPart(openedBy: Flight?, key: String): Boolean = openedBy?.key == key

    /**
     * Pure, for test. Row 1298 second review: the key the shared bounds match on — the cover's key AND the origin's place, so a
     * header meets only the very cover that opened its page (and that cover only it). Two pages of one album opened from two
     * shelves (Biblioteca's and Novedades', swapped by a tab) never fly into each other: their keys differ.
     */
    fun sharedKey(key: String, place: Long): String = "$key@$place"

    /** Pure, for test: the press that opened a page was a cover of [kind] (the page's own key: that press opened it). */
    fun opensKind(openedBy: Flight, kind: AuraSharedHeroKind): Boolean = openedBy.key.startsWith(kind.key(""))
}

/** Row 1298 review: one cover as an origin — its shared bounds are on, but take part only as [AuraHeroOrigin] says. */
@Stable
internal class AuraHeroOriginRef(val flight: AuraHeroOrigin.Flight) : SharedTransitionScope.SharedContentConfig {
    // Row 1298 second review: the card's picture ([auraHeroPicture]); plain, read when the card is clicked.
    var picture: AuraHeroOrigin.Picture? = null

    fun press() = AuraHeroOrigin.press(flight.copy().also { it.picture = picture })

    override val SharedTransitionScope.SharedContentState.isEnabled: Boolean
        get() = AuraHeroOrigin.originEnabled(flight)
}

/** Row 1298 review: marks the cover modifier with its origin, so the card that carries it records the press in its own click. */
private class AuraHeroOriginMark(val origin: AuraHeroOriginRef) : ModifierNodeElement<AuraHeroOriginMark.MarkNode>() {
    class MarkNode : Modifier.Node()

    override fun create() = MarkNode()
    override fun update(node: MarkNode) = Unit
    override fun equals(other: Any?) = other is AuraHeroOriginMark && other.origin === origin
    override fun hashCode() = System.identityHashCode(origin)
}

private fun Modifier.auraHeroOriginRef(): AuraHeroOriginRef? =
    foldIn<AuraHeroOriginRef?>(null) { found, element -> found ?: (element as? AuraHeroOriginMark)?.origin }

/**
 * Row 1298 second review: the card that carries a hero cover tells it its picture as its cover asks for it (idempotent, the
 * item's own; nothing without a hero cover; none for a generated cover, which is not that picture), so the page it opens can
 * show that picture while it loads.
 */
internal fun auraHeroPicture(cover: Modifier, url: String?, decodeTo: Int, listArt: Boolean, generated: Boolean) {
    val origin = cover.auraHeroOriginRef() ?: return
    val picture = url?.takeIf { it.isNotBlank() && !generated }?.let { AuraHeroOrigin.Picture(it, decodeTo, listArt) }
    if (origin.picture != picture) origin.picture = picture
}

/**
 * Row 1298 review: a card's click, recording first the press of the hero cover it carries ([auraSharedCoverElement] and the
 * others put it on the cover's modifier); a card without one keeps its click untouched (Buscar, the switch off).
 */
internal fun auraHeroClick(cover: Modifier, onClick: (() -> Unit)?): (() -> Unit)? {
    val origin = cover.auraHeroOriginRef() ?: return onClick
    return onClick?.let { click -> { origin.press(); click() } }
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
    // Row 1298 review: only on the page a press of this cover opened (the same page on the way back); otherwise no flight.
    if (!AuraHeroOrigin.headerTakesPart(LocalAuraHeroOpenedBy.current, kind.key(id))) return this
    val openedBy = LocalAuraHeroOpenedBy.current ?: return this
    return auraHeroDestination(sharedTransitionScope, animatedVisibilityScope, openedBy)
}

/**
 * Row 1298 second review: the press that opened this page, when it was a cover of [kind] with a picture — for the provisional
 * header the page draws while its own data loads (row 1070's way for albums). Null with the switch off, outside a page that
 * publishes the transition, or with no such press: the page's loading state of today.
 */
@Composable
internal fun auraHeroOpening(kind: AuraSharedHeroKind): AuraHeroOrigin.Flight? {
    if (!LocalAuraRichMotion.current || LocalSharedTransitionScope.current == null || LocalNavAnimatedVisibilityScope.current == null) {
        return null
    }
    return LocalAuraHeroOpenedBy.current?.takeIf { it.picture != null && AuraHeroOrigin.opensKind(it, kind) }
}

/**
 * Row 1298 third review: the provisional picture again, the very request the provisional header drew (in the memory cache), from
 * the caches only — laid over the real header's cover until that one's own picture is on screen ([AuraCover.onShown]), so the
 * handover never shows the cover's empty gradient. Nothing when the caches no longer hold it: the real header's own loading.
 */
@Composable
internal fun AuraHeroOpeningPicture(picture: AuraHeroOrigin.Picture, modifier: Modifier = Modifier) {
    AuraStableCoverImage(
        url = picture.url,
        contentScale = ContentScale.Crop,
        modifier = modifier,
        decodeTo = picture.decodeTo,
        seed = picture.url,
        listArt = picture.listArt,
        cacheOnly = true,
    )
}

/** Row 1298 second review: the provisional header's destination — the same key the real header takes over ([auraHeroOpening]). */
@Composable
internal fun Modifier.auraSharedOpeningElement(opening: AuraHeroOrigin.Flight): Modifier {
    val sharedTransitionScope = LocalSharedTransitionScope.current ?: return this
    val animatedVisibilityScope = LocalNavAnimatedVisibilityScope.current ?: return this
    return auraHeroDestination(sharedTransitionScope, animatedVisibilityScope, opening)
}

@Composable
private fun Modifier.auraHeroDestination(
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    openedBy: AuraHeroOrigin.Flight,
): Modifier = with(sharedTransitionScope) {
    this@auraHeroDestination.sharedBounds(
        rememberSharedContentState(key = AuraHeroOrigin.sharedKey(openedBy.key, openedBy.place)),
        animatedVisibilityScope = animatedVisibilityScope,
        boundsTransform = AuraHeroBounds,
    )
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
    coverKey: String,
): Modifier {
    val place = currentCompositeKeyHashCode
    val origin = remember(coverKey, place) { AuraHeroOriginRef(AuraHeroOrigin.Flight(coverKey, place)) }
    // Row 1298 second review: matched with the one header this very cover opened ([AuraHeroOrigin.sharedKey]).
    val key = AuraHeroOrigin.sharedKey(coverKey, place)
    // Row 1298 review: the bounds are always tracked (the cover is measured before its flight starts), but the cover takes part
    // only while [AuraHeroOriginRef.isEnabled] says so — a state the shared bounds observe, so the click turns it on in time.
    return with(sharedTransitionScope) {
        this@auraSharedOrigin.then(AuraHeroOriginMark(origin)).sharedBounds(
            rememberSharedContentState(key, origin),
            animatedVisibilityScope = animatedVisibilityScope,
            boundsTransform = AuraHeroBounds,
        )
    }
}
