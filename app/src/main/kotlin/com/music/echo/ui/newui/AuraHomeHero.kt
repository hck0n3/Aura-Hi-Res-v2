/*
 * Row 1042 (owner 2026-12-09: «la parte de arriba de Aura (Inicio) se ve muy vacía; la quiero como la de Levyra, pero adaptada a
 * lo que ya tenemos»): the new design's Inicio opens, on a phone, on «Tu sonido de hoy» — a photo of an artist the user played a
 * lot lately (another one each day) under the account, the chips, the greeting, the title, the faces of the mix and its ▶.
 * Adapted from LUC4N3X/Levyra-deepsound@704cef8 (GPL-3.0-only): skins/default/.../DefaultSoundtrackCard.kt (`DefaultSoundtrackCard`:
 * the photo's ground fades and its alignment, the overline / title / lead stack with its 8 dp spacing and its clearance for the
 * button, `SoundtrackPlayButton`: 72 dp, the shadow under it, the 34 dp glyph), app/.../LevyraApp.kt
 * (`HomeSoundtrackCompanionStack`: 30 dp faces, 10 dp overlap, 2 dp ring), app/.../HomeSoundtrackHero.kt (`homeSoundtrackQueue`:
 * the lead artist's songs first) and its strings (core_home_soundtrack_today_title / core_home_soundtrack_lead_artists, es + en).
 */
package iad1tya.echo.music.ui.newui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.ui.utils.COVER_PLAYER_BUCKET
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.ui.utils.resizePlayerCover
import iad1tya.echo.music.utils.rememberLeanMode
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** One face of the row under the title: the artist and the picture drawn for them (theirs, else their song's cover). */
internal class AuraHomeHeroFace(val id: String, val url: String?)

/**
 * What «Tu sonido de hoy» shows. [queue] is Inicio's own «Selección rápida» with the day's artist's songs first; [photo] the
 * artist's photo (or, with no artist to show, the first song's cover) and [fallbackPhoto] what is drawn if it does not load.
 */
internal class AuraHomeHeroPlan(
    val photo: String,
    val fallbackPhoto: String?,
    val leadName: String?,
    val queue: List<Song>,
    val faces: List<AuraHomeHeroFace>,
)

/**
 * The day's hero from Inicio's quick picks [songs] and the artists played most in the last four weeks [topArtists] (most first).
 * The artist is one of those with a photo and a song in the mix, another each day ([epochDay]); their songs lead the queue.
 * With none, the first song's cover and its artist; with no cover either, null (Inicio keeps its title). Pure.
 */
internal fun auraHomeHeroPlan(songs: List<Song>, topArtists: List<ArtistEntity>, epochDay: Long): AuraHomeHeroPlan? {
    val mix = songs.distinctBy { it.id }
    if (mix.isEmpty()) return null
    val inMix = mix.flatMapTo(HashSet()) { song -> song.artists.map { it.id } }
    val candidates = topArtists.filter { it.id in inMix && !it.thumbnailUrl.isNullOrBlank() }
    val fallbackCover = mix.firstNotNullOfOrNull { song -> song.thumbnailUrl?.takeIf { it.isNotBlank() } }
    if (candidates.isNotEmpty()) {
        val artist = candidates[Math.floorMod(epochDay, candidates.size.toLong()).toInt()]
        val (lead, rest) = mix.partition { song -> song.artists.any { it.id == artist.id } }
        val queue = lead + rest
        return AuraHomeHeroPlan(
            photo = artist.thumbnailUrl!!,
            fallbackPhoto = fallbackCover,
            leadName = artist.name,
            queue = queue,
            faces = auraHomeHeroFaces(queue, artist),
        )
    }
    val first = mix.first()
    val cover = first.thumbnailUrl?.takeIf { it.isNotBlank() } ?: return null
    return AuraHomeHeroPlan(
        photo = cover,
        fallbackPhoto = null,
        leadName = first.artists.firstOrNull()?.name?.takeIf { it.isNotBlank() },
        queue = mix,
        faces = auraHomeHeroFaces(mix, null),
    )
}

/**
 * The first three artists of [queue]: the [lead] (the day's artist, with their photo) first, then each song's main artist once,
 * with their photo or else the song's cover.
 */
private fun auraHomeHeroFaces(queue: List<Song>, lead: ArtistEntity?): List<AuraHomeHeroFace> {
    val seen = HashSet<String>()
    val faces = ArrayList<AuraHomeHeroFace>(AURA_HERO_FACES)
    if (lead != null) {
        seen += lead.id
        faces += AuraHomeHeroFace(lead.id, lead.thumbnailUrl)
    }
    for (song in queue) {
        if (faces.size >= AURA_HERO_FACES) break
        val artist = song.artists.firstOrNull() ?: continue
        if (!seen.add(artist.id)) continue
        faces += AuraHomeHeroFace(artist.id, artist.thumbnailUrl?.takeIf { it.isNotBlank() } ?: song.thumbnailUrl)
    }
    return faces
}

private const val AURA_HERO_FACES = 3

/**
 * The most played artists of the last four weeks, read once a day (the same window and size as Inicio's community seeds,
 * `HomeViewModel.getCommunityPlaylists`): one local query per day, no network. A failed read is not kept.
 */
private object AuraHomeHeroArtists {
    @Volatile
    private var memo: Pair<Long, List<ArtistEntity>>? = null

    fun cached(day: Long): List<ArtistEntity>? = memo?.takeIf { it.first == day }?.second

    suspend fun load(database: MusicDatabase, day: Long): List<ArtistEntity> {
        cached(day)?.let { return it }
        val since = System.currentTimeMillis() - 86400000L * 7 * 4
        val read = withContext(Dispatchers.IO) {
            runCatching { database.mostPlayedArtists(since, limit = 10).first() }.getOrNull()
        } ?: return emptyList()
        val artists = read.map { it.artist }
        memo = day to artists
        return artists
    }
}

/**
 * The hero for the new design's Inicio on a phone held upright, or null: off ([enabled] false — the previous design, TV and
 * car), on a wide or short window (tablet, unfolded foldable, landscape: their Inicio is unchanged), while the day's artists
 * are read, or with nothing to show ([auraHomeHeroPlan]).
 */
@Composable
internal fun rememberAuraHomeHeroPlan(enabled: Boolean, songs: List<Song>?): AuraHomeHeroPlan? {
    val window = auraWindowInfo()
    if (!enabled || window.widthClass != AuraWidthClass.Compact || window.isCompactHeight) return null
    val database = LocalDatabase.current
    val day = LocalDate.now().toEpochDay()
    val artists by produceState(AuraHomeHeroArtists.cached(day), database, day) {
        value = AuraHomeHeroArtists.load(database, day)
    }
    val top = artists ?: return null
    return remember(songs, top, day) { songs?.let { auraHomeHeroPlan(it, top, day) } }
}

/** How much of the window's height the hero takes on a phone (owner: «~45-50 %»). */
private const val AURA_HERO_SCREEN_SHARE = 0.48f

/** The ▶ (DefaultSoundtrackCard.kt `SoundtrackPlaySize`, `SoundtrackPlayClearance`, `SoundtrackPlayOverhang`). */
private val AURA_HERO_PLAY = 72.dp
private val AURA_HERO_PLAY_CLEARANCE = AURA_HERO_PLAY + 12.dp
private const val AURA_HERO_PLAY_OVERHANG = 0.3f

/** The faces (LevyraApp.kt `HOME_HERO_COMPANION_SIZE`, `_OVERLAP`, the 2 dp ring). */
private val AURA_HERO_FACE = 30.dp
private val AURA_HERO_FACE_OVERLAP = 10.dp
private val AURA_HERO_FACE_RING = 2.dp

/** The actions pill's 48 dp touch boxes around its 44 dp glass, and its edge 16 dp in (AuraFrostedTopBar.kt). */
private val AURA_HERO_TOUCH_SLACK = (AuraSpacing.MinTouchTarget - AuraTopControlSize) / 2

/**
 * The ▶'s scalloped edge: Levyra's `MaterialShapes.Cookie9Sided` at rest (nine lobes), drawn here as a plain path — no shape
 * library and no animation. The lobes dip [AURA_HERO_SCALLOP_DEPTH] of the radius.
 */
private const val AURA_HERO_SCALLOPS = 9
private const val AURA_HERO_SCALLOP_DEPTH = 0.12f
private val AuraHeroPlayShape = GenericShape { size, _ ->
    val cx = size.width / 2f
    val cy = size.height / 2f
    val outer = minOf(cx, cy)
    val steps = AURA_HERO_SCALLOPS * 16
    for (i in 0..steps) {
        val t = i.toFloat() / steps * 2f * PI.toFloat()
        val r = outer * (1f - AURA_HERO_SCALLOP_DEPTH * (1f - cos(AURA_HERO_SCALLOPS * t)) / 2f)
        val x = cx + r * sin(t)
        val y = cy - r * cos(t)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/**
 * «Tu sonido de hoy» (Levyra's `DefaultSoundtrackCard`, with Aura's data, actions and palette): the photo from the top of the
 * screen (under the status bar) fading into [AuraPalette.Ground]; on it, the account's actions pill (the shared
 * [AuraBitChordTopActions], the same as the bar's) with the mood [chips] beside it; at its foot the wordmark, the greeting with
 * the [name] in the accent, the title, the faces and «Empieza con …», and the ▶ ([onPlay]). The item is pulled up over the list's
 * top padding so the photo starts at the screen's edge; nothing in it moves by itself.
 */
@Composable
internal fun AuraHomeHero(
    plan: AuraHomeHeroPlan,
    wordmark: AnnotatedString,
    greeting: String,
    name: String?,
    chips: (LazyListScope.() -> Unit)?,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val window = auraWindowInfo()
    val heroHeight = (window.heightDp * AURA_HERO_SCREEN_SHARE).dp
    val pullUp = auraTopBarContentPadding()
    val statusBar = auraTopBarHeight() - AuraTopBarContentHeight
    val ground = AuraPalette.Ground
    val photoPx = with(LocalDensity.current) { maxOf(window.widthDp.dp, heroHeight).roundToPx() }.coerceAtLeast(COVER_PLAYER_BUCKET)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val up = pullUp.roundToPx().coerceAtMost(placeable.height)
                layout(placeable.width, placeable.height - up) { placeable.place(0, -up) }
            },
    ) {
        AuraHomeHeroPhoto(plan = plan, px = photoPx, modifier = Modifier.matchParentSize())
        // Levyra's ground fade (DefaultSoundtrackCard.kt), its top stop raised so the status bar's icons read over any photo.
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to ground.copy(alpha = 0.5f),
                        0.18f to Color.Transparent,
                        0.46f to Color.Transparent,
                        0.66f to ground.copy(alpha = 0.3f),
                        0.84f to ground.copy(alpha = 0.68f),
                        1f to ground,
                    ),
                ),
        )
        Column(Modifier.fillMaxWidth().heightIn(min = heroHeight)) {
            Spacer(Modifier.height(statusBar))
            AuraHomeHeroTopRow(barWidth = window.widthDp.dp, chips = chips)
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth()) {
                AuraHomeHeroDetails(
                    plan = plan,
                    wordmark = wordmark,
                    greeting = greeting,
                    name = name,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = AURA_BITCHORD_GUTTER,
                            end = AURA_BITCHORD_GUTTER,
                            bottom = 24.dp + AURA_HERO_PLAY * AURA_HERO_PLAY_OVERHANG,
                        ),
                )
                AuraHomeHeroPlayButton(
                    onClick = onPlay,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = AURA_BITCHORD_GUTTER, bottom = 18.dp),
                )
            }
        }
    }
}

/** The photo, crossfaded in once when it loads, at the hero's size; the first song's cover if the artist's does not load. */
@Composable
private fun AuraHomeHeroPhoto(plan: AuraHomeHeroPlan, px: Int, modifier: Modifier) {
    val context = LocalContext.current
    val lean = rememberLeanMode()
    var failed by remember(plan.photo) { mutableStateOf(false) }
    val source = (if (failed) plan.fallbackPhoto else plan.photo) ?: return
    val url = remember(source, lean, px) { if (lean) source.resize(px, px) else source.resizePlayerCover(px) }
    val request = remember(url) { ImageRequest.Builder(context).data(url).crossfade(true).build() }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = BiasAlignment(0f, -0.35f),
        onError = { if (!failed && plan.fallbackPhoto != null && plan.fallbackPhoto != plan.photo) failed = true },
        modifier = modifier,
    )
}

/** The account's pill (the shared actions of every tab, behind the same glass as the bar's) and the mood chips beside it. */
@Composable
private fun AuraHomeHeroTopRow(barWidth: Dp, chips: (LazyListScope.() -> Unit)?) {
    val actions = auraHasTopActions()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(AuraTopBarContentHeight),
    ) {
        if (actions) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(start = AURA_BITCHORD_GUTTER - AURA_HERO_TOUCH_SLACK)
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ),
            ) {
                Box(
                    Modifier
                        .matchParentSize()
                        .padding(AURA_HERO_TOUCH_SLACK)
                        .auraTopControlGlass(AuraShapes.Pill),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { AuraBitChordTopActions(barWidth = barWidth) }
            }
        }
        if (chips != null) {
            LazyRow(
                contentPadding = PaddingValues(start = if (actions) 8.dp else AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
                content = chips,
            )
        }
    }
}

/** The wordmark, the greeting (the name in the accent), «Tu sonido de hoy», and the faces with «Empieza con …». */
@Composable
private fun AuraHomeHeroDetails(
    plan: AuraHomeHeroPlan,
    wordmark: AnnotatedString,
    greeting: String,
    name: String?,
    modifier: Modifier,
) {
    val accent = AuraPalette.Teal
    val ink = AuraPalette.OnGround
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = wordmark,
            style = AuraType.MiniTitle,
            color = ink,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
        val overline = remember(greeting, name, accent) {
            buildAnnotatedString {
                append(greeting)
                if (name != null) {
                    append(", ")
                    pushStyle(SpanStyle(color = accent))
                    append(name)
                    pop()
                }
            }
        }
        Text(
            text = overline,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp),
            color = AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
        Text(
            // The same overload as [AuraBitChordHomeTitle]'s, the one that takes autoSize.
            text = AnnotatedString(stringResource(R.string.home_hero_title)),
            style = AuraType.ScreenTitle,
            color = ink,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            autoSize = if (auraInterInForce()) AuraScreenTitleAutoSize else null,
            modifier = Modifier
                .padding(end = AURA_HERO_PLAY_CLEARANCE)
                .semantics { heading() },
        )
        val leadName = plan.leadName
        if (leadName != null || plan.faces.isNotEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(end = AURA_HERO_PLAY_CLEARANCE),
            ) {
                if (plan.faces.isNotEmpty()) AuraHomeHeroFaces(plan.faces)
                if (leadName != null) {
                    val lead = stringResource(R.string.home_hero_lead, leadName)
                    val text = remember(lead, leadName, ink) {
                        buildAnnotatedString {
                            append(lead)
                            val start = lead.indexOf(leadName)
                            if (start >= 0) addStyle(SpanStyle(color = ink, fontWeight = FontWeight.SemiBold), start, start + leadName.length)
                        }
                    }
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = ink.copy(alpha = 0.72f),
                        maxLines = 2,
                        overflow = AuraDefaultOverflow,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
    }
}

/** Up to three round faces, each over the next, in a ring of the page's ground. */
@Composable
private fun AuraHomeHeroFaces(faces: List<AuraHomeHeroFace>) {
    val ring = AuraPalette.Ground
    Row(horizontalArrangement = Arrangement.spacedBy(-AURA_HERO_FACE_OVERLAP)) {
        faces.forEachIndexed { index, face ->
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .zIndex((faces.size - index).toFloat())
                    .size(AURA_HERO_FACE)
                    .clip(CircleShape)
                    .background(ring),
            ) {
                AuraCover(
                    thumbnailUrl = face.url,
                    size = AURA_HERO_FACE - AURA_HERO_FACE_RING * 2,
                    seed = face.id,
                    shape = CircleShape,
                    decodeTo = 96,
                )
            }
        }
    }
}

/** The ▶: the accent on the scalloped shape, its soft shadow under it, the page's dark ink on the glyph. */
@Composable
private fun AuraHomeHeroPlayButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.play)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(AURA_HERO_PLAY)
            .drawBehind {
                val shadowCenter = center + Offset(0f, size.height * 0.08f)
                val radius = size.minDimension * 0.72f
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color.Black.copy(alpha = 0.32f), Color.Transparent),
                        center = shadowCenter,
                        radius = radius,
                    ),
                    radius = radius,
                    center = shadowCenter,
                )
            }
            .clip(AuraHeroPlayShape)
            .background(AuraPalette.Teal)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
    ) {
        AuraIconGlyph(icon = AuraIcons.Play, contentDescription = null, size = 34.dp, tint = AuraPalette.OnAccent)
    }
}

/**
 * The frosted bar over Inicio while the hero shows: hidden while the hero's own row (account and chips) is on screen, faded in
 * once that row has scrolled under the status bar — never two account buttons at once. Without a hero it is always there.
 */
@Composable
internal fun AuraHomeHeroBarGate(
    listState: LazyListState,
    hero: Boolean,
    modifier: Modifier = Modifier,
    bar: @Composable () -> Unit,
) {
    val clearPx = with(LocalDensity.current) { auraTopBarHeight().toPx() }
    val shown by remember(listState, clearPx, hero) {
        derivedStateOf { !hero || listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > clearPx }
    }
    AnimatedVisibility(visible = shown, enter = fadeIn(), exit = fadeOut(), modifier = modifier) { bar() }
}
