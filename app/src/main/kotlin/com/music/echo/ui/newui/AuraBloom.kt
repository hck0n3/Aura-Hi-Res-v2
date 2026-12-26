package iad1tya.echo.music.ui.newui

import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.size.Precision
import coil3.toBitmap
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.ui.utils.listCoverUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The ambient bloom: three soft radial gradients behind the content of every new screen
 * (`.bl { inset:-12% -22% 48%; filter:blur(26px); radial-gradient ×3 }` in the reference render).
 *
 * ## Thermal / battery contract — READ THIS BEFORE TOUCHING IT
 * The owner's permanent quality gate is that nothing new may heat the device or drain the battery.
 * Two rules follow, and both are enforced by the implementation below:
 *
 *  1. **Computed per TRACK, not per frame.** The colours are plain data ([AuraBloomColors]) resolved
 *     once per media id and memoised here. A screen that scrolls, a progress bar that ticks 60×/s, a
 *     recomposing row — none of them recompute anything. Only a track change does.
 *  2. **No `Modifier.blur`.** A 26 dp render-effect blur over a full-screen layer is a GPU cost paid on
 *     every single frame, and below API 31 it silently degrades. Radial gradients that fade to
 *     transparent already produce the render's look. Since HALLAZGO-055 the gradient field is
 *     rasterized ONCE per (size, colours, intensity) into a capped-resolution bitmap
 *     ([rasterizeBloomLobes]) and every frame after that is a single blit — re-shading three
 *     translucent radial gradients per frame (six during the per-track dissolve) was the fill-rate
 *     cost behind the owner's jank report. No offscreen layer on the draw path, no readback, no
 *     per-frame allocation.
 *
 *     HALLAZGO-060 tightened this: the raster is cached on the [AuraBloomState] instance keyed by
 *     (size, colours) — NOT intensity, which is draw-time alpha — because the drawWithCache block
 *     re-runs on every recomposition of the screen, and the rhythm bucket crossings rebuild the
 *     player's ground layer several times per second while music plays.
 *
 *  3. **Row 342 — the lobes MOVE (owner 2026-10-07: "los colores de la portada… animados").** Each
 *     lobe is now its own small raster (256 px, once per track) and every frame is three blits whose
 *     position and size follow [AuraAmbientMotion.phase]. That phase is ONE app-wide clock at 15 fps,
 *     read only in the draw phase (nothing recomposes), stopped in background, Performance Mode, a hot
 *     device, battery saver, low-tier devices and with system animations off. The screen's content
 *     sits in its own layer ([auraBloom]'s `graphicsLayer`), so a drift step re-records the lobes only.
 *     Owner 2026-10-09: FIVE lobes (two lower ones, so the cover's colours reach the whole screen) —
 *     five 256 px rasters per track (~1.3 MB), five blits per step (ten during the 1 s dissolve). A
 *     transparent lobe (the brand bloom's lower two) has no raster and no blit.
 *
 * ## The bloom REACTS to the artwork (0.6.146)
 * It used to claim to and did not: [AuraBloomCache.put] had no caller anywhere in `app/src/main`, so
 * [AuraBloomCache.get] always fell through to [AuraBloomColors.Brand] and every screen, every song and
 * every session got the identical teal/violet wash — a shipped placebo with a settings comment
 * documenting it. [rememberAuraBloom] now resolves the real thing:
 *
 *  · one 100×100 `Precision.INEXACT` Coil request per track, on [Dispatchers.IO]. That is byte for byte
 *    the request `MainActivity` already issues for the dynamic theme, so with the dynamic theme on this
 *    is a memory-cache HIT and costs no decode at all; with it off it is one 100×100 decode per track
 *    change, i.e. ~40 KB and a few ms, once.
 *  · [Palette] on [Dispatchers.Default], `maximumColorCount(24)` since row 341 ([CoverColors]).
 *  · at most ONE extraction in flight per media id ([AuraBloomCache.claim]), because Inicio, the
 *    player sheet and the queue can all be composed at the same instant with the same id.
 *
 * The draw path rasterizes the lobes once per track and blits them — still no `Modifier.blur`.
 */
object AuraBloomCache {

    /**
     * Bounded, snapshot-aware map keyed by media id. Snapshot-aware so a bloom stored *after* a screen
     * already composed still reaches it; bounded because a long session must not grow without limit.
     * 32 entries is a whole session's worth of tracks at a few bytes each.
     */
    private const val MAX_ENTRIES = 32

    private val entries = mutableStateMapOf<String, AuraBloomEntry>()
    private val insertionOrder = ArrayDeque<String>()

    /** Media ids whose extraction is currently running, so two screens never decode the same cover. */
    private val inFlight = HashSet<String>()

    /** Row 2283: ids whose entry comes from [recolor]; an extraction of their old picture never replaces it. The song playing's stays. */
    private val recolored = HashSet<String>()

    /** Returns the stored bloom for [mediaId], or [AuraBloomColors.Brand] when nothing was stored. */
    fun get(mediaId: String?): AuraBloomColors {
        if (mediaId.isNullOrEmpty()) return AuraBloomColors.Brand
        return entries[mediaId]?.colors ?: AuraBloomColors.Brand
    }

    /**
     * Opaque accent seed extracted with the bloom for [mediaId], or null when the cover has not been
     * resolved yet / there is no now-playing id. [AuraPaletteSync] reads this so Teal / buttons /
     * section titles follow the same cover as the wash — not only the ambient gradients.
     */
    fun accentSeed(mediaId: String?): Color? = entry(mediaId)?.accentSeed

    /** The whole extraction for [mediaId] (seed + the cover's other real colours), or null. */
    fun entry(mediaId: String?): AuraBloomEntry? {
        if (mediaId.isNullOrEmpty()) return null
        return entries[mediaId]
    }

    /**
     * Reserves [mediaId] for extraction. Returns `true` only for the FIRST caller: `false` means the
     * bloom is already stored or another composition is already resolving it. Every `true` must be
     * paired with a [put] or a [release], or that id can never be retried in this process.
     */
    @Synchronized
    fun claim(mediaId: String): Boolean {
        if (mediaId.isEmpty()) return false
        if (entries.containsKey(mediaId)) return false
        return inFlight.add(mediaId)
    }

    /** Gives up a [claim] that produced nothing, so a later screen may try again. */
    @Synchronized
    fun release(mediaId: String) {
        inFlight.remove(mediaId)
    }

    /**
     * Stores a bloom (+ accent seed) for [mediaId]. Call this from a coroutine on a background
     * dispatcher when a track changes — NEVER from a composable body or a draw lambda.
     */
    @Synchronized
    fun put(mediaId: String, entry: AuraBloomEntry) {
        if (mediaId.isEmpty()) return
        inFlight.remove(mediaId)
        if (mediaId in recolored) return
        store(mediaId, entry)
    }

    private fun store(mediaId: String, entry: AuraBloomEntry) {
        if (entries.put(mediaId, entry) == null) {
            insertionOrder.addLast(mediaId)
            while (insertionOrder.size > MAX_ENTRIES) {
                val oldest = insertionOrder.removeFirst()
                if (iad1tya.echo.music.ui.player.PlayingSongCover.isShownFor(oldest)) {
                    insertionOrder.addLast(oldest)
                } else {
                    entries.remove(oldest)
                    recolored.remove(oldest)
                }
            }
        }
    }

    /** Test / diagnostic hook. */
    @Synchronized
    fun clear() {
        entries.clear()
        insertionOrder.clear()
        inFlight.clear()
        recolored.clear()
    }

    /** Row 2283: [mediaId]'s colours from the cover that took its picture's place ([thumbnailUrl]), over the ones it had. */
    suspend fun recolor(context: android.content.Context, mediaId: String, thumbnailUrl: String) {
        val entry = runCatching { extractAuraBloom(context, thumbnailUrl, withFlatGround = true) }.getOrNull() ?: return
        synchronized(this) {
            recolored.add(mediaId)
            store(mediaId, entry)
        }
    }

    /**
     * Row 1022: whether [ensure] also extracts the new design's flat ground. Written by [AuraPaletteSync] (new design, not
     * TV / car), so the previous design and the TV never pay for it.
     */
    @Volatile
    var flatGroundWanted = false

    /** Like [claim], but also for an entry that exists without the flat ground (extracted before the new design was on). */
    @Synchronized
    private fun claimFlat(mediaId: String): Boolean {
        if (mediaId.isEmpty() || entries[mediaId]?.flatGround != null) return false
        return inFlight.add(mediaId)
    }

    /**
     * Row 1022: ensures the song PLAYING has an entry WITH its flat ground. An entry without it keeps being served
     * until the redone one replaces it (no flash through the brand palette). Only [AuraPaletteSync] in the new design.
     */
    suspend fun ensureFlat(context: android.content.Context, mediaId: String, thumbnailUrl: String) {
        if (!claimFlat(mediaId)) return
        val entry = runCatching {
            extractAuraBloom(context, thumbnailUrl, withFlatGround = true, listArt = AuraCoverFocus.isListArt(mediaId))
        }.getOrNull()
        if (entry != null) put(mediaId, entry) else release(mediaId)
    }

    /**
     * Ensures [mediaId] has a bloom+seed entry. Safe to call from several compositions: [claim]
     * dedupes in-flight work. Used by [rememberAuraBloom] and [AuraPaletteSync].
     */
    suspend fun ensure(context: android.content.Context, mediaId: String, thumbnailUrl: String) {
        if (!claim(mediaId)) return
        val entry = runCatching {
            extractAuraBloom(context, thumbnailUrl, withFlatGround = flatGroundWanted, listArt = AuraCoverFocus.isListArt(mediaId))
        }.getOrNull()
        if (entry != null) put(mediaId, entry) else release(mediaId)
    }
}

/** One cover extraction: ambient lobes + the opaque seed [AuraPalette] uses for chrome. */
@Immutable
data class AuraBloomEntry(
    val colors: AuraBloomColors,
    val accentSeed: Color,
    /**
     * The cover's second and third REAL colours (row 341, [CoverColors]), opaque, or null when the
     * cover has a single hue. [AuraAccent.fromCover] uses them for the accent trio instead of hues
     * rotated off the seed, so the gradients show the cover's own colours.
     */
    val coverSecondary: Color? = null,
    val coverTertiary: Color? = null,
    /**
     * Owner 2026-10-09: the cover's own ground ([AuraCoverMix]) — its main colour's hue, pulled towards the
     * cover's black as the black fills more of it. Null on an entry built without it ([auraArtworkGround]
     * of [accentSeed] is then used).
     */
    val ground: Color? = null,
    /** Bottom tone of the two-tone ground (the cover's second colour, same perceptual lightness). */
    val groundBottom: Color? = null,
    /** Every light-carrying colour of the cover (hues + its white), opaque — the timeline gradient. */
    val spectrum: List<Color> = emptyList(),
    /** Row 1022: the new design's flat TIDAL-like ground ([AuraFlatGround]). Null on an entry built without it. */
    val flatGround: Color? = null,
)

/**
 * The bloom a screen is currently painting, plus the dissolve between the previous one and it.
 *
 * A track change must not CUT from one wash to another — that is a full-screen colour jump on every
 * song. [progress] runs 0→1 on a very low-stiffness spring (~1 s) and the two blooms are cross-faded
 * in the DRAW phase, so the dissolve costs three extra transparent gradient fills for one second and
 * recomposes nothing at all.
 */
@Stable
class AuraBloomState internal constructor(initial: AuraBloomColors) {
    /** What we are dissolving FROM (the previous bloom, sampled at the instant it was interrupted). */
    internal var from by mutableStateOf(initial)

    /** What we are dissolving TO — the current track's bloom. */
    internal var to by mutableStateOf(initial)

    /** 0f = fully [from], 1f = fully [to]. Read in the draw phase only. */
    internal var progress by mutableFloatStateOf(1f)

    // HALLAZGO-060: the raster cache lives on the state instance (one per screen composition,
    // remembered) instead of inside the drawWithCache block, which re-runs on every recomposition.
    // Row 342 (owner 2026-10-07: "los colores de la portada… animados"): ONE small raster PER LOBE —
    // a radial gradient in that lobe's colour — keyed by the colours only. The geometry (where each
    // lobe is, how big) is applied at draw time, so the lobes can move without ever re-rasterizing.
    // Intensity is not part of the key either: it is draw-time alpha.
    private var lobeFromColors: AuraBloomColors? = null
    private var lobeToColors: AuraBloomColors? = null
    private var lobeFromImages: List<ImageBitmap?>? = null
    private var lobeToImages: List<ImageBitmap?>? = null

    /**
     * The lobe rasters for ([from], [to]): rasterizes only on a track change (and reuses the previous
     * track's images as the dissolve's "from"), never per frame, per size or per intensity.
     */
    internal fun lobesFor(
        from: AuraBloomColors,
        to: AuraBloomColors,
    ): Pair<List<ImageBitmap?>?, List<ImageBitmap?>> {
        val previousToColors = lobeToColors
        val previousToImages = lobeToImages
        val toImages = if (previousToImages != null && previousToColors == to) {
            previousToImages
        } else {
            rasterizeBloomLobes(to).also {
                lobeToColors = to
                lobeToImages = it
            }
        }
        val fromImages = when {
            from == to -> null
            lobeFromColors == from && lobeFromImages != null -> lobeFromImages
            previousToColors == from && previousToImages != null -> previousToImages
            else -> rasterizeBloomLobes(from)
        }
        if (fromImages != null) {
            lobeFromColors = from
            lobeFromImages = fromImages
        }
        return fromImages to toImages
    }

    /** Applied as ONE snapshot so no frame can ever see the new colours at the old progress. */
    internal fun retarget(next: AuraBloomColors) {
        Snapshot.withMutableSnapshot {
            from = blend(from, to, progress)
            to = next
            progress = 0f
        }
    }

    private fun blend(a: AuraBloomColors, b: AuraBloomColors, t: Float): AuraBloomColors =
        if (t >= 1f) b else AuraBloomColors(
            topLeft = lerpLobe(a.topLeft, b.topLeft, t),
            topRight = lerpLobe(a.topRight, b.topRight, t),
            center = lerpLobe(a.center, b.center, t),
            bottomLeft = lerpLobe(a.bottomLeft, b.bottomLeft, t),
            bottomRight = lerpLobe(a.bottomRight, b.bottomRight, t),
        )

    /**
     * A lobe that appears or disappears (the brand bloom has no lower lobes) fades in its OWN colour;
     * lerping from transparent black would darken it on the way.
     */
    private fun lerpLobe(a: Color, b: Color, t: Float): Color = when {
        a.alpha <= 0f && b.alpha <= 0f -> Color.Transparent
        a.alpha <= 0f -> b.copy(alpha = b.alpha * t)
        b.alpha <= 0f -> a.copy(alpha = a.alpha * (1f - t))
        else -> lerp(a, b, t)
    }
}

/**
 * Resolves the bloom for the currently playing track, once per track, and animates the dissolve.
 *
 * @param mediaId the current media id; pass `null` on screens with no now-playing context (the brand
 *   bloom is used, which is exactly what the render shows for Inicio / Biblioteca / Ajustes).
 */
@Composable
fun rememberAuraBloom(mediaId: String?): AuraBloomState {

    // The cover to extract from. Read from the SAME PlayerConnection the caller derived [mediaId] from,
    // and only used when the ids still agree — a stale url must never colour the wrong track.
    val playerConnection = LocalPlayerConnection.current
    val thumbnailUrl: String? = if (mediaId.isNullOrEmpty() || playerConnection == null) {
        null
    } else {
        val metadata by playerConnection.mediaMetadata.collectAsState()
        metadata?.takeIf { it.id == mediaId }?.thumbnailUrl?.listCoverUrl()
    }

    return rememberAuraBloomFromUrl(mediaId, thumbnailUrl)
}

/**
 * Fila 360 — the bloom of [key] extracted from [thumbnailUrl] (a now-playing track, or a screen's own cover —
 * see [rememberAuraBloomForCover]), with the same dissolve.
 */
@Composable
internal fun rememberAuraBloomFromUrl(key: String?, thumbnailUrl: String?): AuraBloomState {
    // Owner 2026-10-15 (*"el tiempo que todavía les falta para estar más acordado con la portada"*): the
    // colours used to fall back to the BRAND bloom for the whole time the new cover was being decoded and
    // sampled, and only then dissolve to the cover's own — two colour changes per song, the first one
    // wrong, and the right one arriving late. Now, while the cover of THIS key is still being resolved,
    // the bloom HOLDS what it was showing (one dissolve, straight to the right colours); the brand bloom
    // only returns when there is no cover to wait for, or when it never resolved (HOLD_MS).
    val cached = AuraBloomCache.entry(key)?.colors
    val state = remember { AuraBloomState(cached ?: AuraBloomColors.Brand) }
    val context = LocalContext.current
    val wantsCover = !key.isNullOrEmpty() && !thumbnailUrl.isNullOrEmpty()
    var gaveUp by remember(key, thumbnailUrl) { mutableStateOf(false) }
    LaunchedEffect(key, thumbnailUrl) {
        val id = key
        val url = thumbnailUrl
        if (id.isNullOrEmpty() || url.isNullOrEmpty()) return@LaunchedEffect
        AuraBloomCache.ensure(context, id, url)
        if (AuraBloomCache.entry(id) == null) {
            // Another composition may still be resolving it (ensure returns at once then): wait, don't flash.
            delay(AURA_COVER_HOLD_MS)
            if (AuraBloomCache.entry(id) == null) gaveUp = true
        }
    }
    val target = cached
        ?: if (wantsCover && !gaveUp) Snapshot.withoutReadObservation { state.to } else AuraBloomColors.Brand

    LaunchedEffect(target) {
        if (target == state.to) return@LaunchedEffect
        state.retarget(target)
        animate(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                // Deliberately the softest spring in the app: this is a full-screen colour change and
                // anything faster reads as a cut. ~1 s.
                stiffness = Spring.StiffnessVeryLow,
            ),
        ) { value, _ -> state.progress = value }
    }

    return state
}

/** How long the colours keep what they showed while a new cover is being resolved, before giving up. */
internal const val AURA_COVER_HOLD_MS = 4_000L

/**
 * One 100×100 decode (shared with the dynamic theme's Coil memory-cache slot) → [Palette] → three
 * lobe colours + an opaque accent seed for [AuraPalette]. Suspends on IO/Default; never call it from
 * composition or a draw lambda. Also the TV Inicio's wash (`ui/tv/TvComponents.kt` `TvCoverWash`), which keeps
 * its own colours out of [AuraBloomCache] so browsing never pushes the playing song's out.
 */
internal suspend fun extractAuraBloom(
    context: android.content.Context,
    thumbnailUrl: String,
    /** Row 1022: also the new design's flat ground ([AuraBloomEntry.flatGround]); the TV wash never asks for it. */
    withFlatGround: Boolean = false,
    /**
     * Row 1236 review (rows 360/1028): [thumbnailUrl] is a list's own picture — the colours are those of what its page draws,
     * YouTube's collage as its first cover ([auraListArt], brought to the same 100 px). Spotify's grid is its first cover always.
     */
    listArt: Boolean = false,
    /** Row 1236 fifth review: called when the colours come from the list's stored picture (the whole one failed), not the cut. */
    onStoredPicture: (() -> Unit)? = null,
): AuraBloomEntry? {
    val source = auraSpotifyMosaicFirst(thumbnailUrl)
    val bitmap: Bitmap = withContext(Dispatchers.IO) {
        fun request(cut: Boolean) = ImageRequest.Builder(context)
            .data(source)
            // 100×100 + INEXACT is the request MainActivity already makes for the dynamic theme, and
            // the memory-cache key of a request without transformations does not include the size —
            // so this SHARES that slot instead of forcing a second decode. Do not make it EXACT.
            .size(100, 100)
            .precision(Precision.INEXACT)
            .allowHardware(false)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .networkCachePolicy(CachePolicy.ENABLED)
            .crossfade(false)
            // Row 1236 review: last, as it asks the collage whole (its own size) and cuts it down to the same 100 px.
            .apply { if (cut) auraListArt(source, 100) }
            .build()
        // Row 1236 third review: the whole picture failing (offline after the update), the list's picture as it is stored — the one
        // on the disk — gives the colours rather than none.
        (
            context.imageLoader.execute(request(cut = listArt)).image
                ?: if (listArt && auraListArtStored(source) != null) {
                    context.imageLoader.execute(request(cut = false)).image?.also { onStoredPicture?.invoke() }
                } else {
                    null
                }
            )?.toBitmap()
    } ?: return null

    // Row 341 (owner 2026-10-07: "reflejar el color de las portadas exacto"): 24 buckets instead of 8, so
    // neighbouring tones of the cover are no longer merged into an in-between colour it does not have,
    // and the colours are chosen by how much of the cover they fill ([CoverColors.pick]) instead of
    // "vibrant first" — the colour the eye names wins, not a small vivid detail.
    val palette = withContext(Dispatchers.Default) {
        Palette.from(bitmap)
            .maximumColorCount(CoverColors.MAX_COLORS)
            .resizeBitmapArea(100 * 100)
            // Palette's DEFAULT filter throws away near-pure black (L ≤ 0.05) and near-pure white
            // (L ≥ 0.95) before counting. A cover that is mostly black or white then reported the share of
            // the few pixels left over — a black sleeve with a small coloured logo read as "all logo", and
            // an all-black one produced no palette at all. [CoverColors] already knows what to do with
            // black and white (they are the DARK / LIGHT tones), so every pixel counts.
            .clearFilters()
            .generate()
    }
    val flatGround = if (!withFlatGround) null else withContext(Dispatchers.Default) {
        // Row 1022: ≤ AuraFlatGround.MAX_SAMPLES pixels whatever size Coil hands back — one row read at a time, every step-th.
        val width = bitmap.width
        val height = bitmap.height
        val stride = AuraFlatGround.sampleStep(width, height)
        val row = IntArray(width)
        val samples = IntArray(((width + stride - 1) / stride) * ((height + stride - 1) / stride))
        var n = 0
        for (y in 0 until height step stride) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            for (x in 0 until width step stride) samples[n++] = row[x]
        }
        AuraFlatGround.groundArgb(samples, n)
    }
    val trio = CoverColors.pick(palette.swatches.map { CoverColors.Swatch(it.rgb, it.population) })
        ?: return null

    // A cover with few colours still gets some depth in the wash: its named light/dark variants fill the
    // lobes its own colours cannot (same hue, other lightness), as before row 341.
    val variants = listOfNotNull(
        palette.vibrantSwatch,
        palette.lightVibrantSwatch,
        palette.darkVibrantSwatch,
        palette.dominantSwatch,
        palette.mutedSwatch,
    ).map { it.rgb or (0xFF shl 24) }.filter { it != trio.primary }.distinct()

    // Owner 2026-10-09 (*"no quiero que omita los colores de las carátulas, que los mezcle bien"*): the
    // cover's black, its white and ALL its hues become one mix — see [AuraCoverMix]. Pure maths on ints,
    // a few microseconds, once per track.
    val mix = AuraCoverMix.resolve(trio, variants)
    return AuraBloomEntry(
        colors = AuraBloomColors(
            topLeft = Color(mix.lobes[0]),
            topRight = Color(mix.lobes[1]),
            center = Color(mix.lobes[2]),
            bottomLeft = Color(mix.lobes[3]),
            bottomRight = Color(mix.lobes[4]),
        ),
        // Opaque seed in the same perceptual band as the lobes, so chrome and wash agree.
        accentSeed = Color(mix.seed),
        coverSecondary = mix.second?.let { Color(it) },
        coverTertiary = mix.third?.let { Color(it) },
        ground = Color(mix.ground),
        groundBottom = Color(mix.groundBottom),
        spectrum = mix.spectrum.map { Color(it) },
        flatGround = flatGround?.let { Color(it) },
    )
}

/**
 * Paints the ambient bloom behind the content of a screen. Put it on the ROOT container of a new
 * screen, above the [AuraPalette.Ground] fill and below everything else — or simply use
 * [auraScreenBackground], which does both.
 *
 * @param intensity global multiplier, 0f..1f. The render dims the bloom on the denser screens
 *   (Cola `.45`, Biblioteca `.40`, Ajustes `.32`); pass those values, do not restyle the colours.
 * @param motion how far the lobes travel and breathe on the shared clock, 0f..1f (1 = as everywhere else).
 *   The full-screen player passes [AURA_PLAYER_GROUND_MOTION] (owner 2026-12-02: a calmer, Tidal-like ground).
 */
fun Modifier.auraBloom(
    colors: AuraBloomState,
    intensity: Float = 1f,
    motion: Float = 1f,
    /** A screen's bloom (row 1022): times [AuraPalette.ScreenBloom], read here so its 16 steps invalidate the cache only. */
    followsFlatGround: Boolean = false,
): Modifier = this.drawWithCache {
    // HALLAZGO-060: this block re-runs on every recomposition of the screen, so it only does a cache
    // lookup (the rasters live on [AuraBloomState]) and cheap geometry; intensity is draw-time alpha.
    // `colors.from` / `colors.to` are read HERE so a track change rebuilds the rasters once;
    // `colors.progress` (the dissolve) and [AuraAmbientMotion.phase] (the drift) are read in
    // `onDrawBehind`, so both invalidate DRAW only.
    val w = size.width
    val h = size.height
    val a = intensity.coerceIn(0f, 1f) * (if (followsFlatGround) AuraPalette.ScreenBloom else 1f)

    if (a <= 0f || w <= 0f || h <= 0f) {
        return@drawWithCache onDrawBehind { }
    }

    val (fromImages, toImages) = colors.lobesFor(colors.from, colors.to)
    val geometry = bloomLobeGeometry(w, h)

    onDrawBehind {
        val phase = AuraAmbientMotion.phase
        val p = colors.progress
        if (fromImages != null && p < 1f) {
            drawBloomLobes(fromImages, geometry, phase, (1f - p) * a, motion)
            drawBloomLobes(toImages, geometry, phase, p * a, motion)
        } else {
            drawBloomLobes(toImages, geometry, phase, a, motion)
        }
    }
}
    // Row 342: the screen's content gets its own layer, so each drift step re-records ONLY the ground
    // and the lobes (up to five blits), never the rows, text and images of the screen above them.
    .graphicsLayer()

/**
 * The now-playing cover's ground + bloom behind a screen that does not paint its own — the CLASSIC pages the shell
 * hosts (every `settings/…` sub-screen). Owner 2026-10-15: *«cada vez que me meto a un apartado de los ajustes no
 * coinciden los colores de la portada de la app en ellos»* — Inicio, Biblioteca and the Ajustes index drew the
 * cover's colours, the pages under them sat on the flat theme ground. Drawn by the shell under the NavHost, so the
 * ~25 classic pages get it without being touched; their transparent columns let it through. [enabled] false = a
 * no-op (every other route paints its own).
 */
@Composable
fun Modifier.auraShellScreenBackground(enabled: Boolean, intensity: Float = 0.32f): Modifier {
    val playerConnection = LocalPlayerConnection.current
    val metadataState = playerConnection?.mediaMetadata?.collectAsState()
    val bloom = rememberAuraBloom(metadataState?.value?.id)
    return if (enabled) this.auraScreenBackground(bloom, intensity) else this
}

/**
 * Ground fill + bloom in one modifier, for a screen root. Row 1022: while the new design's flat cover ground is in force
 * ([AuraPalette.FlatGround]) the screens are that one flat colour, like the player: the bloom fades out with the ground's
 * transition ([AuraPalette.ScreenBloom]) and then draws nothing.
 */
fun Modifier.auraScreenBackground(
    colors: AuraBloomState,
    intensity: Float = 1f,
    /** Row 1028 (2nd review): a screen INSIDE the player (its lyrics) paints the song's ground, not the page's under it. */
    onPlayer: Boolean = false,
    /** Row 1047 (review): the smooth per-frame fade only on the phone player; elsewhere the 16-step ground, like the frame around it. */
    smoothPlayerGround: Boolean = true,
): Modifier = this
    .then(if (onPlayer) Modifier.auraPlayerGroundFill(smoothPlayerGround) else Modifier.auraGroundFill())
    .auraBloom(colors, intensity, followsFlatGround = true)

/**
 * The (two-tone) ground: [AuraPalette.Ground] on top, easing into [AuraPalette.GroundBottom] below — the
 * cover's main and second colour at the same perceptual lightness (owner 2026-10-09). A flat rect when
 * the two are equal (AMOLED, custom Fondo, no cover). The brush is built once per (size, colours), not
 * per frame: the colours are read in the cache block, so only a palette change rebuilds it.
 */
// No parameters on purpose: the block captures nothing, so recomposing a screen never rebuilds it.
// Row 1028 (2nd review): the PAGES' ground ([AuraPalette.PageGround]), which keeps the page's own tone while the player shows over
// or beside it; equal to [AuraPalette.Ground] / [AuraPalette.GroundBottom] outside the new design's flat ground.
// Row 1065 (owner 2026-12-10, «la transición… del negro al color nuevo… se notan los cuadros»): a flat ground is read while
// drawing on the unquantised ease ([AuraPalette.PageGroundDrawn]), in its own layer — a redraw per frame of the 1 s fade, never a
// recomposition; at rest nothing reads a frame.
fun Modifier.auraGroundFill(): Modifier = this.graphicsLayer().drawWithCache {
    val topColor = AuraPalette.PageGround
    val bottomColor = AuraPalette.PageGroundBottom
    if (AuraPalette.FlatGround) {
        // Row 1131: the tone on the same per-frame ease, with its depth, light and grain over it ([AuraGroundDepth]).
        // Row 1148: painted by [AuraDeepGroundElement], next in the chain, from its cached layer ([AuraPageDeepTone]).
        onDrawBehind { }
    } else if (topColor == bottomColor) {
        onDrawBehind { drawRect(AuraPalette.PageGroundDrawn) }
    } else {
        val brush = auraGroundBrush(topColor, bottomColor)
        onDrawBehind { drawRect(brush) }
    }
}.then(AuraDeepGroundElement(AuraPageDeepTone)).graphicsLayer()

/**
 * Row 1028 (2nd review): the same fill for a screen inside the player — the song playing's ground ([AuraPalette.PlayerGround]);
 * the previous design's two tones whenever that is [AuraPalette.Ground] (as [AuraGroundLayer]'s `baseBottom`).
 */
fun Modifier.auraPlayerGroundFill(smooth: Boolean = true): Modifier = this.graphicsLayer().drawWithCache {
    // Row 1148: the branch on the stepped tone (16 writes per change; the smooth one equals it outside an ease) and the smooth
    // tone read only while drawing, so this cache is no longer rebuilt — with a new deep ground — on every frame of the 1 s ease.
    val topColor = AuraPalette.PlayerGround
    val bottomColor = if (topColor == AuraPalette.Ground) AuraPalette.GroundBottom else topColor
    if (topColor == bottomColor) {
        // Row 1131: the new design's deep ground, as the player's own ([AuraGroundLayer]): painted by [AuraDeepGroundElement],
        // next in the chain, from its cached layer (row 1148).
        val deep = AuraPalette.FlatGround
        onDrawBehind {
            if (!deep) drawRect(if (smooth) AuraPalette.PlayerGroundDrawn else AuraPalette.PlayerGround)
        }
    } else {
        val brush = auraGroundBrush(topColor, bottomColor)
        onDrawBehind { drawRect(brush) }
    }
}.then(AuraDeepGroundElement(if (smooth) AuraPlayerDeepToneSmooth else AuraPlayerDeepToneStepped)).graphicsLayer()

/** Row 1148: the pages' deep ground ([auraGroundFill]) — the tone on the per-frame ease of row 1065; null off the flat new design. */
private val AuraPageDeepTone: () -> Color? = { if (AuraPalette.FlatGround) AuraPalette.PageGroundDrawn else null }

/** Row 1148: [auraPlayerGroundFill]'s deep ground on the smooth (row 1047) and on the stepped ease. */
private val AuraPlayerDeepToneSmooth: () -> Color? = { auraPlayerDeepTone(smooth = true) }
private val AuraPlayerDeepToneStepped: () -> Color? = { auraPlayerDeepTone(smooth = false) }

/** The song's tone where [auraPlayerGroundFill] paints the deep ground (flat new design, one tone); null elsewhere. */
private fun auraPlayerDeepTone(smooth: Boolean): Color? {
    val top = AuraPalette.PlayerGround
    val bottom = if (top == AuraPalette.Ground) AuraPalette.GroundBottom else top
    if (!AuraPalette.FlatGround || top != bottom) return null
    return if (smooth) AuraPalette.PlayerGroundDrawn else top
}

/**
 * Row 1148 (review of row 1131, rule 7): the new design's deep ground — the flat tone with [AuraGroundDepth] over it — recorded
 * into ONE offscreen layer ([CompositingStrategy.Offscreen]: the GPU keeps it as a texture) that is recorded again only when the
 * tone or the size changes. While something animates above it (a progress bar, a list, a sheet) each frame draws that texture
 * once, instead of the tone, the depth, the light and the grain again (four full-screen passes). [tone] is read while drawing (the
 * 1 s colour ease still redraws it on every frame) and is null where the deep ground does not apply: then nothing is drawn. The
 * node keeps its [AuraGroundDepth] and its layer while attached — nothing is allocated per frame — and releases the layer when
 * detached.
 */
internal class AuraDeepGroundElement(private val tone: () -> Color?) : ModifierNodeElement<AuraDeepGroundNode>() {
    override fun create(): AuraDeepGroundNode = AuraDeepGroundNode(tone)

    override fun update(node: AuraDeepGroundNode) {
        node.tone = tone
    }

    override fun equals(other: Any?): Boolean = other is AuraDeepGroundElement && other.tone === tone

    override fun hashCode(): Int = tone.hashCode()
}

internal class AuraDeepGroundNode(var tone: () -> Color?) :
    Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode, CompositionLocalConsumerModifierNode {
    private val depth = AuraGroundDepth()
    private var layer: GraphicsLayer? = null
    private var recordedTone = Color.Unspecified
    private var recordedSize = Size.Unspecified

    // Row 1213: where this ground sits in the window, for a ground that is part of a wider one ([LocalAuraSharedGroundWidth]).
    private var left = 0f
    private var recordedShared = Float.NaN
    private var recordedLeft = 0f

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val x = coordinates.positionInWindow().x
        if (x != left) {
            left = x
            // Only a shared ground reads it: a screen sliding in on the phone never redraws its ground for it.
            if (currentValueOf(LocalAuraSharedGroundWidth) != null) invalidateDraw()
        }
    }

    override fun onAttach() {
        layer = requireGraphicsContext().createGraphicsLayer().apply { compositingStrategy = CompositingStrategy.Offscreen }
    }

    override fun onDetach() {
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
        recordedTone = Color.Unspecified
    }

    override fun ContentDrawScope.draw() {
        val ground = tone()
        val cached = layer
        if (ground != null && cached != null) {
            // Row 1213: on the two-pane Ajustes every ground lights the one ground under both panes (NaN: its own width).
            val shared = currentValueOf(LocalAuraSharedGroundWidth)?.toPx() ?: Float.NaN
            val offsetX = if (shared.isNaN()) 0f else left
            if (ground != recordedTone || size != recordedSize || !shared.equals(recordedShared) || offsetX != recordedLeft) {
                recordedTone = ground
                recordedSize = size
                recordedShared = shared
                recordedLeft = offsetX
                cached.record {
                    drawRect(ground)
                    depth.draw(this, ground, groundWidth = if (shared.isNaN()) size.width else shared, offsetX = offsetX)
                }
            }
            drawLayer(cached)
        }
        drawContent()
    }
}

/** The two-tone ground's gradient: the top tone holds over the upper third (where the text is). */
internal fun auraGroundBrush(top: Color, bottom: Color): Brush = Brush.verticalGradient(
    colorStops = arrayOf(0f to top, 0.35f to top, 1f to bottom),
)

/**
 * Row 1131 (owner 2026-12-13, «C · Profundo con textura», mock18 `gen.py`): what the new design's grounds paint OVER the flat
 * cover tone of rows 1022 / 1028 / 1065 — which stays the palette's ONE colour (ink, accents and text steps are measured on it):
 *  · depth: black over the tone, none at the top and [AURA_DEPTH_STOPS] further down — the mock's
 *    `linear-gradient(180deg, T 0%, TD 34%, #0d1117 72%, #0a0a0e)` fitted on its tone `#2f5f86` by Oklab lightness. Black over
 *    black is black, so with nothing playing (row 1028) the ground stays pure black;
 *  · a faint light of the tone at the top centre (the mock's `.tl`, [AURA_LIGHT_PEAK]), none on black;
 *  · film grain: [auraGroundGrainTile], made once, multiplied over the ground ([BlendMode.Modulate]: black stays black), so the
 *    gradient shows no bands.
 * Static: the depth and the grain are built once per size and the light once per tone (so only while a tone change eases, the
 * frames rows 1047 / 1065 already redraw); nothing here invalidates a draw by itself. [groundHeight] / [offsetY]: a plate over
 * the ground (a bar, an overlay) paints the part of the ground it covers.
 */
internal class AuraGroundDepth {
    private var width = -1f
    private var height = -1f
    private var offset = 0f
    private var depth: Brush? = null
    private var grain: Brush? = null
    private var lightTone = Color.Unspecified
    private var light: Brush? = null
    private var lightWidth = -1f
    private var lightOffsetX = 0f

    /**
     * Row 1148: [groundWidth] / [offsetX] place the light like [groundHeight] / [offsetY]: a plate narrower than the ground under
     * it, or not at its left edge, centres the light on that ground (the window, or the split player's pane), not on itself.
     */
    fun draw(
        scope: DrawScope,
        tone: Color,
        groundHeight: Float = scope.size.height,
        offsetY: Float = 0f,
        alpha: Float = 1f,
        groundWidth: Float = scope.size.width,
        offsetX: Float = 0f,
    ) {
        val w = scope.size.width
        if (w <= 0f || groundHeight <= 0f || alpha <= 0f) return
        if (w != width || groundHeight != height || offsetY != offset) {
            width = w
            height = groundHeight
            offset = offsetY
            depth = Brush.verticalGradient(
                colorStops = AURA_DEPTH_STOPS.map { (y, a) -> y to Color.Black.copy(alpha = a) }.toTypedArray(),
                startY = -offsetY,
                endY = groundHeight - offsetY,
            )
            lightTone = Color.Unspecified
        }
        if (groundWidth != lightWidth || offsetX != lightOffsetX) {
            lightWidth = groundWidth
            lightOffsetX = offsetX
            lightTone = Color.Unspecified
        }
        scope.drawRect(depth!!, alpha = alpha)
        // Row 1383: a «light effects» phone keeps the tone and its depth (the contrast the text steps were measured on), without
        // the light and the grain, the two extra full-surface passes.
        if (iad1tya.echo.music.utils.DeviceCapabilities.lightEffectsCached()) return
        // The light: none on black (row 1028), full on any flat tone (all lighter than [AURA_LIGHT_FULL_AT] in some channel).
        val gate = (maxOf(tone.red, tone.green, tone.blue) / AURA_LIGHT_FULL_AT).coerceIn(0f, 1f)
        val ry = AURA_LIGHT_RADIUS_Y * groundHeight
        val rx = AURA_LIGHT_RADIUS_X * groundWidth
        val cx = groundWidth / 2f - offsetX
        val cy = -AURA_LIGHT_TOP * groundHeight - offsetY
        val top = maxOf(0f, cy - ry * AURA_LIGHT_END)
        val bottom = minOf(scope.size.height, cy + ry * AURA_LIGHT_END)
        // The part of this surface the light's ellipse reaches across (all of it on a whole-width ground).
        val left = maxOf(0f, cx - rx * AURA_LIGHT_END)
        val right = minOf(w, cx + rx * AURA_LIGHT_END)
        if (gate > 0f && bottom > top && right > left) {
            if (tone != lightTone || light == null) {
                lightTone = tone
                val lit = auraToneLift(tone, AURA_LIGHT_LIFT)
                light = Brush.radialGradient(
                    colorStops = arrayOf(
                        0f to lit.copy(alpha = AURA_LIGHT_PEAK * gate),
                        AURA_LIGHT_MID to lit.copy(alpha = AURA_LIGHT_PEAK * AURA_LIGHT_MID_SHARE * gate),
                        AURA_LIGHT_END to lit.copy(alpha = 0f),
                    ),
                    center = Offset(cx, cy),
                    radius = ry,
                )
            }
            // Unscaled, so that the horizontal stretch below lands it on [left, right].
            val squeeze = ry / rx
            scope.scale(scaleX = rx / ry, scaleY = 1f, pivot = Offset(cx, cy)) {
                drawRect(
                    light!!,
                    topLeft = Offset(cx - (cx - left) * squeeze, top),
                    size = Size((right - left) * squeeze, bottom - top),
                    alpha = alpha,
                )
            }
        }
        // Multiplied, so it needs an opaque ground under it at full strength: a plate still fading in goes without.
        if (alpha >= 1f) {
            val g = grain ?: ShaderBrush(ImageShader(auraGroundGrainTile, TileMode.Repeated, TileMode.Repeated)).also { grain = it }
            scope.drawRect(g, blendMode = BlendMode.Modulate)
        }
    }
}

/**
 * Row 1131: [AuraGroundDepth] over a PLATE that paints the flat tone over the screen's ground — a top bar, a full-screen panel —
 * for the part of the window it covers, so plate and ground still read as one (a flat tone over the deep ground would end on
 * a step). Behind whatever this modifier follows; nothing outside the new design's deep ground.
 */
@Composable
internal fun Modifier.auraGroundDepthPlate(tone: () -> Color): Modifier {
    // The window layer's own measurement (AuraWindowInfoSourceGuardTest: no raw window reads outside it).
    val groundHeight = with(androidx.compose.ui.platform.LocalDensity.current) { auraWindowInfo().heightDp.dp.toPx() }
    // Row 1148 review: the light stays centred on the plate itself — the pane width is overridden for inner panes (Ajustes'
    // right pane, detail columns), so a window-x offset put the light at the plate's edge there.
    // Row 1213 (owner 2026-12-14): on the two-pane Ajustes the light is the one of the ground under both panes, so a bar of
    // the right pane continues the index's ground instead of lighting a second centre ([LocalAuraSharedGroundWidth]).
    val sharedWidth = with(androidx.compose.ui.platform.LocalDensity.current) { LocalAuraSharedGroundWidth.current?.toPx() }
    val depth = remember { AuraGroundDepth() }
    val top = remember { floatArrayOf(0f) }
    val left = remember { floatArrayOf(0f) }
    return this
        .onGloballyPositioned { top[0] = it.positionInWindow().y; left[0] = it.positionInWindow().x }
        .drawBehind {
            if (AuraPalette.FlatGround) {
                if (sharedWidth == null) {
                    depth.draw(this, tone(), groundHeight = groundHeight, offsetY = top[0])
                } else {
                    depth.draw(this, tone(), groundHeight = groundHeight, offsetY = top[0], groundWidth = sharedWidth, offsetX = left[0])
                }
            }
        }
}

/**
 * Row 1213 (owner 2026-12-14, «que el mismo fondo degradado lo muestre en todos los ajustes… cuando toco una de las opciones que
 * muestra los ajustes en el lado derecho no coincide con el mismo color; todo tiene que coincidir»): the width of the ONE ground
 * the screens stand on, from the window's left edge, where a screen covers only part of it — the two panes of Ajustes
 * (`AuraSettingsIndexHost`), whose ground the shell (or the index itself) paints under both panes. The deep grounds and plates
 * drawn there light that ground's top centre, not their own. null (everywhere else): each ground is its own width, as before.
 */
internal val LocalAuraSharedGroundWidth = staticCompositionLocalOf<androidx.compose.ui.unit.Dp?> { null }

/** Row 1131: black over the tone (y as a share of the ground's height → alpha), mock18 option C fitted on `#2f5f86`. */
internal val AURA_DEPTH_STOPS = arrayOf(0f to 0f, 0.34f to 0.41f, 0.72f to 0.81f, 1f to 0.88f)

/**
 * Row 1131: the mock's `.tl` light (`rgba(170,215,255,.55)` → `.12` at 45 % → 0 at 75 %, a 70 % ellipse of a box 44 px above the
 * phone's top, 260 px high and 32 px wider than its 390 × 844 px screen): the tone lifted as the mock's light is lifted from its
 * tone (+121/255 per channel), at a lower peak than the mock's screen blend — measured on TIDAL's tones, from 6 % of the height
 * down the ground is never lighter than the tone itself, so the text steps keep the contrast row 341 measured on it.
 */
internal const val AURA_LIGHT_PEAK = 0.25f
internal const val AURA_LIGHT_MID = 0.45f
internal const val AURA_LIGHT_MID_SHARE = 0.12f / 0.55f
internal const val AURA_LIGHT_END = 0.75f
internal const val AURA_LIGHT_LIFT = 121f / 255f
internal const val AURA_LIGHT_TOP = 44f / 844f
internal const val AURA_LIGHT_RADIUS_Y = 0.7f * 260f / 844f
internal const val AURA_LIGHT_RADIUS_X = 0.7f * 422f / 390f

/** Row 1131: the light's gate — below the darkest flat tone's channels ([AuraFlatGround.GROUND_MIN_LIGHTNESS]), 0 on black. */
internal const val AURA_LIGHT_FULL_AT = 0.1f

/** Row 1131: the grain tile's side (px, drawn 1:1, repeated) and how much darker its darkest pixel is (a ±1–3 / 255 dither). */
private const val AURA_GRAIN_TILE_PX = 128
internal const val AURA_GRAIN_DEPTH = 0.05f

/**
 * Row 1131: the film grain — [AURA_GRAIN_TILE_PX]² opaque greys from 1 − [AURA_GRAIN_DEPTH] to 1, from a fixed seed: made ONCE per
 * process, in memory (no disk), the first time a deep ground draws; every ground after that draws the same tile.
 */
internal val auraGroundGrainTile: ImageBitmap by lazy {
    val random = java.util.Random(1131L)
    val pixels = IntArray(AURA_GRAIN_TILE_PX * AURA_GRAIN_TILE_PX) {
        val v = 255 - (random.nextFloat() * AURA_GRAIN_DEPTH * 255f).toInt()
        (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }
    Bitmap.createBitmap(pixels, AURA_GRAIN_TILE_PX, AURA_GRAIN_TILE_PX, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** Side of one lobe raster, in px. A lobe is one soft radial gradient: 256 px upscaled is indistinguishable. */
private const val BLOOM_LOBE_RASTER_DIM = 256

/**
 * The lobes of [colors] (slot order: top-left, top-right, centre, bottom-left, bottom-right), each as a
 * small full-strength radial gradient (colour → transparent). A transparent lobe is null: no raster, no blit.
 */
private fun rasterizeBloomLobes(colors: AuraBloomColors): List<ImageBitmap?> =
    bloomLobeColors(colors).map { color ->
        if (color.alpha <= 0f) return@map null
        val dim = BLOOM_LOBE_RASTER_DIM
        val radius = dim / 2f
        val image = ImageBitmap(dim, dim)
        CanvasDrawScope().draw(
            Density(1f),
            LayoutDirection.Ltr,
            Canvas(image),
            Size(dim.toFloat(), dim.toFloat()),
        ) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(color, Color.Transparent),
                    center = Offset(radius, radius),
                    radius = radius,
                ),
            )
        }
        image
    }

/** The lobes of [colors] in slot order. */
internal fun bloomLobeColors(colors: AuraBloomColors): List<Color> =
    listOf(colors.topLeft, colors.topRight, colors.center, colors.bottomLeft, colors.bottomRight)

/** How many lobe slots the bloom has: the render's three plus the two lower ones (owner 2026-10-09). */
internal const val BLOOM_LOBE_COUNT = 5

/**
 * Where the lobes sit and how they move, for a [w]×[h] surface.
 *
 * Rest positions are the render's `.bl { inset: -12% -22% 48% }` band (owner 2026-10-06: it reaches 78 %
 * of the height): top-left, top-right and centre ellipses. Each lobe then orbits its rest point on its
 * own path — different directions and phases, integer frequencies so the cycle loops seamlessly — and
 * breathes ±10 % in size, so the cover's colours drift across each other instead of standing still
 * (row 342). The amplitudes are a fraction of the screen, so the motion reads the same on any panel.
 */
internal class BloomLobeGeometry(
    val centerX: FloatArray,
    val centerY: FloatArray,
    val radiusX: FloatArray,
    val radiusY: FloatArray,
    val amplitudeX: FloatArray,
    val amplitudeY: FloatArray,
)

internal fun bloomLobeGeometry(w: Float, h: Float): BloomLobeGeometry {
    val bandTop = -0.12f * h
    val bandHeight = 0.78f * h
    val bandLeft = -0.22f * w
    val bandWidth = 1.44f * w
    // x, y, x-radius, y-radius (fractions of the band) — the render's three radial gradients…
    val spec = arrayOf(
        floatArrayOf(0.26f, 0.20f, 0.44f, 0.38f),
        floatArrayOf(0.82f, 0.16f, 0.48f, 0.42f),
        floatArrayOf(0.50f, 0.50f, 0.52f, 0.38f),
    )
    // …and (owner 2026-10-09) two lower lobes in SCREEN fractions: below the band, where the screen used
    // to be flat ground. Wide and shallow, so they carry colour without a hot spot under the lists.
    val lower = arrayOf(
        floatArrayOf(0.20f, 0.86f, 0.62f, 0.30f),
        floatArrayOf(0.84f, 0.80f, 0.60f, 0.32f),
    )
    val n = BLOOM_LOBE_COUNT
    return BloomLobeGeometry(
        centerX = FloatArray(n) { if (it < 3) bandLeft + spec[it][0] * bandWidth else lower[it - 3][0] * w },
        centerY = FloatArray(n) { if (it < 3) bandTop + spec[it][1] * bandHeight else lower[it - 3][1] * h },
        radiusX = FloatArray(n) {
            (if (it < 3) spec[it][2] * bandWidth else lower[it - 3][2] * w).coerceAtLeast(1f)
        },
        radiusY = FloatArray(n) {
            (if (it < 3) spec[it][3] * bandHeight else lower[it - 3][3] * h).coerceAtLeast(1f)
        },
        amplitudeX = floatArrayOf(0.18f * w, 0.16f * w, 0.24f * w, 0.20f * w, 0.18f * w),
        amplitudeY = floatArrayOf(0.10f * h, 0.12f * h, 0.14f * h, 0.06f * h, 0.07f * h),
    )
}

/** Per-lobe drift: (x frequency, y frequency, phase offset). Integer frequencies → seamless loop. */
private val LOBE_DRIFT = arrayOf(
    floatArrayOf(1f, 1f, 0f),
    floatArrayOf(-1f, 1f, 0.33f),
    floatArrayOf(1f, -2f, 0.66f),
    floatArrayOf(-1f, -1f, 0.15f),
    floatArrayOf(1f, 2f, 0.50f),
)

/**
 * Offset of lobe [index] at [phase], as a fraction of its amplitude (-1..1 on each axis), plus its size
 * factor. Pure, for test.
 */
internal fun bloomLobeDrift(index: Int, phase: Float): Triple<Float, Float, Float> {
    val twoPi = 2f * kotlin.math.PI.toFloat()
    val drift = LOBE_DRIFT[index]
    val offset = drift[2]
    val dx = kotlin.math.sin(twoPi * (drift[0] * phase + offset))
    val dy = kotlin.math.cos(twoPi * (drift[1] * phase + offset))
    val breathe = 1f + 0.10f * kotlin.math.sin(twoPi * (2f * phase + offset))
    return Triple(dx, dy, breathe)
}

/** Up to five blits: the whole per-frame cost of the bloom besides a few sin/cos. */
private fun DrawScope.drawBloomLobes(
    images: List<ImageBitmap?>,
    geometry: BloomLobeGeometry,
    phase: Float,
    alpha: Float,
    motion: Float,
) {
    if (alpha <= 0f) return
    for (i in images.indices) {
        val image = images[i] ?: continue
        val (dx, dy, breathe) = bloomLobeDrift(i, phase)
        val scale = 1f + (breathe - 1f) * motion
        val rx = geometry.radiusX[i] * scale
        val ry = geometry.radiusY[i] * scale
        val cx = geometry.centerX[i] + dx * motion * geometry.amplitudeX[i]
        val cy = geometry.centerY[i] + dy * motion * geometry.amplitudeY[i]
        drawImage(
            image = image,
            dstOffset = IntOffset((cx - rx).toInt(), (cy - ry).toInt()),
            dstSize = IntSize((rx * 2f).toInt().coerceAtLeast(1), (ry * 2f).toInt().coerceAtLeast(1)),
            alpha = alpha,
        )
    }
}
