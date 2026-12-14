package iad1tya.echo.music.ui.screens.welcome

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import iad1tya.echo.music.constants.AuraNewDesignDefault
import iad1tya.echo.music.constants.AuraNewDesignKey
import iad1tya.echo.music.constants.OfflineModeKey
import iad1tya.echo.music.ui.newui.AURA_HERO_FOOT_DISSOLVE
import iad1tya.echo.music.ui.newui.AuraGroundDepth
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.AuraWidthClass
import iad1tya.echo.music.ui.newui.CARD_TINT_ALPHA
import iad1tya.echo.music.ui.newui.CARD_TINT_LIFT
import iad1tya.echo.music.ui.newui.LocalAuraInterFace
import iad1tya.echo.music.ui.newui.LocalAuraSearchSolid
import iad1tya.echo.music.ui.newui.auraHeroDissolve
import iad1tya.echo.music.ui.newui.auraToneLift
import iad1tya.echo.music.ui.newui.auraWindowInfo
import iad1tya.echo.music.ui.newui.extractAuraBloom
import iad1tya.echo.music.ui.screens.search.suggestions.AppleMusicScraper
import iad1tya.echo.music.ui.screens.search.suggestions.SuggestionAlbum
import iad1tya.echo.music.ui.screens.search.suggestions.SuggestionMatch
import iad1tya.echo.music.ui.theme.AuraInterTypography
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.discovery.DiscoveryRepository
import iad1tya.echo.music.utils.rememberPreference
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Row 1138 (owner 2026-12-13, first-launch mock21 option «A · Portada y negro»): the welcome's look in the new design. Each step
 * opens with a mosaic of covers or one cover that dissolves into the deep ground of row 1131 ([AuraGroundDepth] over the cover's
 * tone), a 34 sp title over it, the choices in one solid group in that tone ([welcomePortadaGroup]) and a teal pill at the foot.
 * Inicio «B · Portada y negro»'s pieces (row 1123): the photo's foot dissolve ([auraHeroDissolve] with [AURA_HERO_FOOT_DISSOLVE]).
 *
 * The same gate as the app's new design ([rememberWelcomePortada], MainActivity's `newDesignPhone`): never on TV or in the car,
 * never with the previous design. Every step keeps its choices, buttons, back paths and saved values; only the drawing changes.
 */
@Composable
internal fun rememberWelcomePortada(): Boolean {
    val (newDesignOn) = rememberPreference(AuraNewDesignKey, AuraNewDesignDefault)
    val isTvOrCar = rememberIsTvOrCar()
    return newDesignOn && !isTvOrCar
}

/**
 * Owner order (2026-12-13): «que las portadas de arriba cambien según los artistas del momento que estén para ese momento en que
 * se instale la app por primera vez». The covers are the albums most played RIGHT NOW in the device's country, read live from the
 * same public Apple Music feed Buscar's «Tendencias» reads ([AppleMusicScraper.fetchTopAlbums], no account, no cookie, nothing of
 * the user sent but the country), in the country the discovery shelves use ([DiscoveryRepository.contentCountry]). One artist per
 * cover ([pick]). Never bundled, never invented: with no answer the steps draw the same layout on the deep ground alone.
 *
 * Fetched ONCE per process, off the main thread, the first time a step of the new look is shown (the terms screen on a fresh
 * install), and kept in memory for every step ([covers]); a failed fetch is retried when the next step opens, never in a loop.
 * The images go through the app's Coil loader at the size they are drawn ([sized]); each step's lead cover also gives that step
 * its tone ([extractAuraBloom]'s flat ground, one 100 px decode each, [TONED] at most). Offline mode: no request at all.
 */
internal object WelcomeCovers {
    private const val TAG = "Welcome"

    /** The feed's 20 albums, one per artist: at most this many covers. */
    const val MAX_COVERS = 20

    /** Covers that also give a tone: the lead cover of each of the six steps ([WelcomePortadaArt.offset] 0..5). */
    const val TONED = 6

    /** The decode the tone is taken from ([extractAuraBloom] asks for 100 × 100). */
    private const val TONE_PX = 100

    /** The largest size asked for: the one [AppleMusicScraper] itself writes into the feed's URLs. */
    const val MAX_PX = 1400

    @Immutable
    data class Cover(val url: String, val tone: Color? = null)

    private val state = MutableStateFlow<List<Cover>>(emptyList())
    val covers: StateFlow<List<Cover>> = state.asStateFlow()

    private val running = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start(context: Context) {
        if (state.value.isNotEmpty() || !running.compareAndSet(false, true)) return
        val app = context.applicationContext
        scope.launch {
            try {
                if (app.dataStore.data.first()[OfflineModeKey] == true) return@launch
                val urls = pick(AppleMusicScraper.fetchTopAlbums(DiscoveryRepository.contentCountry(app)))
                if (urls.isEmpty()) {
                    Timber.tag(TAG).w("WELCOME covers unavailable")
                    return@launch
                }
                state.value = urls.map { Cover(it) }
                state.value = urls.mapIndexed { i, url ->
                    val tone = if (i < TONED) {
                        runCatching { extractAuraBloom(app, sized(url, TONE_PX), withFlatGround = true)?.flatGround }.getOrNull()
                    } else {
                        null
                    }
                    Cover(url, tone)
                }
            } catch (e: Exception) {
                Timber.tag(TAG).w("WELCOME covers failed: %s", e.javaClass.simpleName)
            } finally {
                running.set(false)
            }
        }
    }

    /** One cover per lead artist, in the feed's order, https only. Pure. */
    fun pick(albums: List<SuggestionAlbum>, max: Int = MAX_COVERS): List<String> =
        albums.mapNotNull { album ->
            album.thumbnailUrl?.takeIf { it.startsWith("https://") }
                ?.let { SuggestionMatch.primaryArtistName(album.artist).lowercase(Locale.ROOT) to it }
        }
            .distinctBy { it.first }
            .map { it.second }
            .take(max)

    private val APPLE_SIZE = Regex("""\d+x\d+(?=bb\.[A-Za-z]+$)""")

    /** The Apple artwork URL at [px] × [px] (`…/1400x1400bb.jpg` → `…/600x600bb.jpg`); any other URL as it is. Pure. */
    fun sized(url: String, px: Int): String = APPLE_SIZE.replace(url, "${px}x$px")

    /** The size to ask for a cell [cellWidthPx] wide: rounded up to 100 px, between 100 and [MAX_PX]. Pure. */
    fun coverPx(cellWidthPx: Int): Int = ((cellWidthPx + 99) / 100 * 100).coerceIn(100, MAX_PX)
}

/**
 * What each step opens with (mock21 `gen.py`, A_*: the phone is 844 px tall): a mosaic of [mosaicRows] rows (0 = one cover) of
 * [artPx] px, the title [topPx] px below the status bar, starting at the feed's cover [offset].
 */
internal enum class WelcomePortadaArt(val mosaicRows: Int, val offset: Int, val artPx: Float, val topPx: Float) {
    Terms(3, 0, 300f, 150f),
    Permissions(0, 1, 280f, 118f),
    Connect(3, 2, 260f, 104f),
    Done(0, 3, 470f, 300f),
    Genres(2, 4, 240f, 120f),
    Artists(0, 5, 260f, 120f),
}

/** The mock's phone height, in px, its sizes are fractions of. */
private const val WELCOME_MOCK_SCREEN_PX = 844f

/** Wide windows: the band capped as Inicio's photo is (`AuraHomeHero.kt` `AURA_HERO_WIDE_MAX`, 380 dp). */
private val WELCOME_ART_WIDE_MAX = 380.dp

/** The content column's widest (fold / tablet: no stretched phone layout). */
private val WELCOME_CONTENT_MAX = 560.dp

/** The mock's mosaic cell is 130 × 100 px: columns are added on wider windows to keep that shape. */
private const val WELCOME_MOSAIC_CELL_ASPECT = 130f / 100f
private const val WELCOME_MOSAIC_MIN_COLUMNS = 3

/** The ground's tone before (or without) a cover: mock21's `groundC` default `#2f5f86`, the tone row 1131's stops were fitted on. */
private val WelcomePortadaTone = Color(0xFF2F5F86)

/** The ground's own 1 s ease (row 1065) when the cover's tone arrives. */
private const val WELCOME_TONE_FADE_MS = 1000

/** The mock's `.ph-sh` over the covers: dark under the status bar, `#0d1117` at 75 %, clear at the foot. */
private val WelcomeShadeInk = Color(0xFF0D1117)

/** The mock's groups (`.grp`, 20 px corners). */
private val WelcomeGroupShape = RoundedCornerShape(20.dp)

/** How far the scrolling content fades out above the bottom buttons. */
private val WELCOME_FOOT_FADE = 24.dp

private val LocalWelcomeTone = compositionLocalOf<State<Color>?> { null }

/**
 * One step in the new look: the ground, the covers band, [content] in a centred column and [bottomBar] at the foot. Without
 * [body] the column (and the band) scroll as a whole. With [body] (a step whose own list scrolls: the terms' document, the
 * artists' results) [content] is a header that never leaves [body] less than [minBody] (or 60 % of the room) and folds away
 * as [body] scrolls ([WelcomeCollapsingColumn]), so big fonts, short windows and the keyboard still leave the list readable.
 * While the keyboard is up the foot steps aside and the page ends above it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WelcomePortadaScreen(
    art: WelcomePortadaArt,
    bottomBar: @Composable ColumnScope.() -> Unit,
    body: (@Composable (Modifier) -> Unit)? = null,
    minBody: Dp = WELCOME_MIN_BODY,
    content: @Composable ColumnScope.() -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { WelcomeCovers.start(context) }
    val covers by WelcomeCovers.covers.collectAsState()
    val window = auraWindowInfo()
    val wide = window.widthClass != AuraWidthClass.Compact
    val fullArt = (window.heightDp * art.artPx / WELCOME_MOCK_SCREEN_PX).dp
    val artHeight = if (wide) fullArt.coerceAtMost(WELCOME_ART_WIDE_MAX) else fullArt
    val titleTop = artHeight * (art.topPx / art.artPx)
    val lead = if (covers.isEmpty()) null else covers[art.offset % covers.size]
    // Read in the draw phase only: the ease redraws the ground, it never recomposes the step.
    val tone = animateColorAsState(lead?.tone ?: WelcomePortadaTone, tween(WELCOME_TONE_FADE_MS), label = "welcomeTone")
    val depth = remember { AuraGroundDepth() }
    val sides = WindowInsets.systemBars.only(WindowInsetsSides.Horizontal)
    val keyboard = WindowInsets.isImeVisible

    MaterialTheme(colorScheme = MaterialTheme.colorScheme, typography = AuraInterTypography, shapes = MaterialTheme.shapes) {
        CompositionLocalProvider(
            LocalAuraInterFace provides true,
            // Solid chips (glass only on what floats), as Novedades' «Portada y negro» does.
            LocalAuraSearchSolid provides true,
            LocalWelcomeTone provides tone,
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val t = tone.value
                        drawRect(t)
                        depth.draw(this, t)
                    },
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .imePadding(),
                ) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .welcomeFootFade(),
                    ) {
                        val column = Modifier
                            .widthIn(max = WELCOME_CONTENT_MAX)
                            .fillMaxWidth()
                            .windowInsetsPadding(sides)
                            .statusBarsPadding()
                            .padding(start = 20.dp, end = 20.dp, top = titleTop, bottom = 16.dp)
                        if (body == null) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                WelcomePortadaArtBand(art, covers, artHeight)
                                Column(column, content = content)
                            }
                        } else {
                            WelcomeCollapsingColumn(
                                minBody = minBody,
                                header = {
                                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                                        WelcomePortadaArtBand(art, covers, artHeight)
                                        Column(column, content = content)
                                    }
                                },
                                body = {
                                    body(
                                        Modifier
                                            .widthIn(max = WELCOME_CONTENT_MAX)
                                            .fillMaxWidth()
                                            .windowInsetsPadding(sides)
                                            .padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                                    )
                                },
                            )
                        }
                    }
                    // The keyboard covers the foot anyway; stepping it aside gives the list that room (back as it closes).
                    if (!keyboard) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .windowInsetsPadding(sides)
                                .navigationBarsPadding()
                                .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Column(
                                Modifier
                                    .widthIn(max = WELCOME_CONTENT_MAX)
                                    .fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                content = bottomBar,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The least the list keeps under a header: about two rows of artists, or a good page of the terms. */
private val WELCOME_MIN_BODY = 300.dp

/** On a window too short for [WELCOME_MIN_BODY], the header still takes no more than this share of the room. */
private const val WELCOME_HEADER_MAX_SHARE = 0.4f

/**
 * [header] above [body], [body] getting the rest. The header shows at most what leaves [minBody] to the body (never more than
 * [WELCOME_HEADER_MAX_SHARE] of the room on a short window): what does not fit slides up out of sight from the top (photo,
 * then title), and scrolling the body up folds the rest away down to the status bar; it comes back once the body is back at
 * its top. Layout only (the fold is read in the measure pass): nothing recomposes while it moves, nothing runs when idle.
 */
@Composable
private fun WelcomeCollapsingColumn(
    minBody: Dp,
    header: @Composable () -> Unit,
    body: @Composable () -> Unit,
) {
    val fold = remember { WelcomeHeaderFold() }
    val statusBars = WindowInsets.statusBars
    Layout(
        contents = listOf(header, body),
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .nestedScroll(fold),
    ) { (headerParts, bodyParts), constraints ->
        val width = constraints.maxWidth
        val total = constraints.maxHeight
        val headerPlaced = headerParts.map { it.measure(Constraints(maxWidth = width)) }
        val headerHeight = headerPlaced.maxOfOrNull { it.height } ?: 0
        val floor = minOf(statusBars.getTop(this), headerHeight)
        val cap = maxOf(total - minBody.roundToPx(), (total * WELCOME_HEADER_MAX_SHARE).roundToInt())
        val start = minOf(headerHeight, cap).coerceAtLeast(floor)
        fold.maxFold = (start - floor).toFloat()
        val shown = start - fold.folded.coerceIn(0f, fold.maxFold).roundToInt()
        val bodyHeight = (total - shown).coerceAtLeast(0)
        val bodyPlaced = bodyParts.map { it.measure(Constraints(maxWidth = width, minHeight = bodyHeight, maxHeight = bodyHeight)) }
        layout(width, total) {
            headerPlaced.forEach { it.place((width - it.width) / 2, shown - headerHeight) }
            bodyPlaced.forEach { it.place((width - it.width) / 2, shown) }
        }
    }
}

/** How far the header is folded, in px: taken from the body's upward scroll first, given back only once the body is at its top. */
private class WelcomeHeaderFold : NestedScrollConnection {
    var folded by mutableFloatStateOf(0f)
    var maxFold = 0f

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available.y >= 0f) return Offset.Zero
        val now = folded.coerceIn(0f, maxFold)
        val next = (now - available.y).coerceAtMost(maxFold)
        folded = next
        return Offset(0f, -(next - now))
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y <= 0f) return Offset.Zero
        val now = folded.coerceIn(0f, maxFold)
        val next = (now - available.y).coerceAtLeast(0f)
        folded = next
        return Offset(0f, now - next)
    }
}

/**
 * The covers at the top, full width: [art]'s mosaic (or its one cover) under the mock's shade, its foot dissolving into the ground
 * (Inicio B's [AURA_HERO_FOOT_DISSOLVE]). Nothing at all until the covers are known — no placeholder boxes; each image fades in
 * as Coil delivers it.
 */
@Composable
private fun WelcomePortadaArtBand(art: WelcomePortadaArt, covers: List<WelcomeCovers.Cover>, height: Dp) {
    if (covers.isEmpty()) return
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(height)
            .auraHeroDissolve(AURA_HERO_FOOT_DISSOLVE)
            .drawWithCache {
                val shade = Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.35f),
                    0.3f to Color.Transparent,
                    0.75f to WelcomeShadeInk.copy(alpha = 0.55f),
                    1f to Color.Transparent,
                )
                onDrawWithContent {
                    drawContent()
                    drawRect(shade)
                }
            },
    ) {
        val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }
        if (art.mosaicRows == 0) {
            WelcomeCoverImage(covers[art.offset % covers.size].url, WelcomeCovers.coverPx(widthPx), Modifier.fillMaxSize())
        } else {
            val rows = art.mosaicRows
            val columns = if (maxHeight.value <= 0f) {
                WELCOME_MOSAIC_MIN_COLUMNS
            } else {
                (maxWidth.value * rows / maxHeight.value / WELCOME_MOSAIC_CELL_ASPECT).roundToInt().coerceAtLeast(WELCOME_MOSAIC_MIN_COLUMNS)
            }
            val px = WelcomeCovers.coverPx(widthPx / columns)
            Column(Modifier.fillMaxSize()) {
                repeat(rows) { row ->
                    Row(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        repeat(columns) { column ->
                            val cover = covers[(art.offset + row * columns + column) % covers.size]
                            WelcomeCoverImage(
                                cover.url,
                                px,
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeCoverImage(url: String, px: Int, modifier: Modifier) {
    val context = LocalContext.current
    val request = remember(url, px) {
        ImageRequest.Builder(context).data(WelcomeCovers.sized(url, px)).crossfade(true).build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}

/** The scrolling content fades out over [WELCOME_FOOT_FADE] above the buttons (the mock's `.bot.fd`), on whatever ground is there. */
private fun Modifier.welcomeFootFade(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val fade = Brush.verticalGradient(
            0f to Color.Black,
            1f to Color.Transparent,
            startY = size.height - WELCOME_FOOT_FADE.toPx(),
            endY = size.height,
        )
        onDrawWithContent {
            drawContent()
            drawRect(fade, blendMode = BlendMode.DstIn)
        }
    }

/** The mock's solid group in the step's tone (`.grp` + `CARD`): the tone lifted as row 1131's cards are ([AuraPalette.CardFill]). */
@Composable
internal fun Modifier.welcomePortadaGroup(): Modifier {
    val tone = LocalWelcomeTone.current
    return this
        .clip(WelcomeGroupShape)
        .drawBehind { drawRect(auraToneLift(tone?.value ?: WelcomePortadaTone, CARD_TINT_LIFT).copy(alpha = CARD_TINT_ALPHA)) }
}

/** The step's big title (AuraType.ScreenTitle, 34 sp in the new design). */
@Composable
internal fun WelcomePortadaTitle(text: String, modifier: Modifier = Modifier, style: TextStyle = AuraType.ScreenTitle) {
    Text(
        text = text,
        style = style,
        color = AuraPalette.OnGround,
        modifier = modifier.padding(top = 8.dp, bottom = 8.dp),
    )
}

/** The line under the title (the mock's `.a-i`). */
@Composable
internal fun WelcomePortadaIntro(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = AuraType.RowSubtitle,
        color = AuraPalette.OnGroundMuted,
        modifier = modifier.padding(bottom = 12.dp),
    )
}

/** The teal pill at the foot (the mock's `.pbtn`: 50 dp, dimmed when disabled). */
@Composable
internal fun WelcomePillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 50.dp),
        enabled = enabled,
        shape = AuraShapes.Pill,
        colors = ButtonDefaults.buttonColors(
            containerColor = AuraPalette.Teal,
            contentColor = AuraPalette.OnAccent,
            disabledContainerColor = AuraPalette.Teal.copy(alpha = 0.30f),
            disabledContentColor = AuraPalette.OnAccent.copy(alpha = 0.55f),
        ),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
    ) {
        Text(text = text, style = AuraType.RowTitle, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

/** A disabled label's ink: Material's 38 % of the colour it would have. */
private const val WELCOME_DISABLED_ALPHA = 0.38f

/** The quiet text button beside or under it (the mock's `.ghost`: «Salir», «Cancelar»). */
@Composable
internal fun WelcomeGhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TextButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), enabled = enabled) {
        Text(
            text = text,
            style = AuraType.RowTitle,
            color = AuraPalette.OnGroundMuted.let { if (enabled) it else it.copy(alpha = it.alpha * WELCOME_DISABLED_ALPHA) },
            textAlign = TextAlign.Center,
        )
    }
}
