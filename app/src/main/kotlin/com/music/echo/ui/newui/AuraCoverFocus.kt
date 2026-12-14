package iad1tya.echo.music.ui.newui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import iad1tya.echo.music.constants.AuraNewDesignDefault
import iad1tya.echo.music.constants.AuraNewDesignKey
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.utils.rememberPreference

/**
 * Fila 360 — WHICH cover the app's colours follow.
 *
 * 🔴 Dueño (2026-10-08): *"cada vez que entre a un álbum, playlist, single, donde sale el listado de
 * canciones, que tenga el color de la portada allí también; y si algo se está reproduciendo, que siempre
 * mantenga el color de la portada donde entro, a menos que esté en Inicio o en el reproductor: ahí muestra
 * el color de lo que se está reproduciendo"*.
 *
 * Until now every colour (ground, the moving lobes, accents, the cover-tinted ink) followed the song PLAYING,
 * so opening an album painted it with another record's colours. Now a screen with its own cover (album,
 * playlist, single, artist) declares it with [AuraCoverFocusEffect]; [AuraPaletteSync] and the screen's bloom
 * follow it while that screen is on top. Inicio declares nothing (now playing), and the full player always
 * wins ([playerExpanded]): opening the player over an album shows what is playing.
 *
 * Main-thread snapshot state; one owner at a time — the screen that entered last (navigating album → album
 * hands over cleanly, and a screen leaving never clears the focus of the one that replaced it).
 */
object AuraCoverFocus {
    /** [page]: an artist / album / EP / single / playlist page — the new design's flat tone follows only those (row 1028). */
    data class Cover(val key: String, val url: String, val page: Boolean = true)

    private var owner: Any? = null
    private var screenCover by mutableStateOf<Cover?>(null)

    /** Mirrored by the Aura player sheet: while it is expanded the colours are the now-playing ones. */
    var playerExpanded by mutableStateOf(false)

    /** The cover the colours follow now, or null = the song playing. */
    val active: Cover? get() = if (playerExpanded) null else screenCover

    /** Row 1028: the cover the page shown declared, whatever the player does (the new design weighs the player itself). */
    val screen: Cover? get() = screenCover

    /**
     * Row 1028: the player sheet is anything but collapsed OVER the page — from the first pixel of a drag, not only fully open.
     * 2nd review: the palette (ink, accents, timeline) is then the song's, switched in one write; the page keeps its ground.
     */
    var playerCoversPage by mutableStateOf(false)

    /**
     * Row 1028: the player is open in a split pane BESIDE the page (wide windows). 2nd review: the palette is the song's (the
     * player's), measured to read on the page's ground too, which keeps its own tone.
     */
    var playerBesidePage by mutableStateOf(false)

    fun enter(cover: Cover, by: Any) {
        owner = by
        screenCover = cover
    }

    fun leave(by: Any) {
        if (owner !== by) return
        owner = null
        screenCover = null
    }

    /** Cache key of a screen cover — distinct from media ids so a cover is extracted once per url. */
    fun keyOf(url: String, listArt: Boolean = false): String = (if (listArt) LIST_ART_KEY else "cover:") + url

    /**
     * Row 1236 review: a list's OWN picture (rows 360/1028: the page's colours) — its colours are read from what the page draws,
     * YouTube's collage as its first cover ([auraListArt]); [AuraBloomCache] tells it by this key.
     */
    const val LIST_ART_KEY = "listcover:"

    fun isListArt(key: String): Boolean = key.startsWith(LIST_ART_KEY)
}

/** Declares this screen's own cover as the one the app's colours follow while the screen is shown. */
@Composable
fun AuraCoverFocusEffect(coverUrl: String?, detailPage: Boolean = true, listArt: Boolean = false) {
    DisposableEffect(coverUrl, detailPage, listArt) {
        val token = Any()
        if (!coverUrl.isNullOrBlank()) {
            AuraCoverFocus.enter(AuraCoverFocus.Cover(AuraCoverFocus.keyOf(coverUrl, listArt), coverUrl, detailPage), token)
        }
        onDispose { AuraCoverFocus.leave(token) }
    }
}

/**
 * Row 1028 (owner 2026-12-09): a page with its own cover wears that cover's flat TIDAL tone in the new design.
 * Owner 2026-12-11: that page tone stays while browsing even if another song is playing; Inicio and the open player keep the
 * playing song. [AuraCoverFocusEffect] for the new design only (not on TV / car). One call at the top of the page's content;
 * it clears itself when the page goes. The tone is the same [AuraFlatGround] extraction as the song playing's (once per cover,
 * cached) and eases in like it.
 */
@Composable
fun AuraPageGround(coverUrl: String?) {
    val newDesignOn by rememberPreference(AuraNewDesignKey, AuraNewDesignDefault)
    val isTvOrCar = rememberIsTvOrCar()
    AuraCoverFocusEffect(if (newDesignOn && !isTvOrCar) coverUrl else null)
}

/**
 * The bloom of a screen that has its own cover: that cover's colours, or — while it has none — the song
 * playing, exactly like [rememberAuraBloom].
 */
@Composable
fun rememberAuraBloomForCover(coverUrl: String?, nowPlayingId: String?, listArt: Boolean = false): AuraBloomState =
    if (coverUrl.isNullOrBlank()) {
        rememberAuraBloom(nowPlayingId)
    } else {
        rememberAuraBloomFromUrl(AuraCoverFocus.keyOf(coverUrl, listArt), coverUrl)
    }
