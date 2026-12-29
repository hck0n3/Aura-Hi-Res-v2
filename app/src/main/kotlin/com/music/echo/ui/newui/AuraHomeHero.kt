/*
 * Row 1042 (owner 2026-12-09: «la parte de arriba de Aura (Inicio) se ve muy vacía; la quiero como la de Levyra, pero adaptada a
 * lo que ya tenemos»): the new design's Inicio opens, on a phone, on «Tu sonido de hoy» — a photo of an artist the user played a
 * lot lately (another one each day) under the account, the chips, the greeting, the title, the faces of the mix and its ▶.
 * Adapted from LUC4N3X/Levyra-deepsound@704cef8 (GPL-3.0-only): skins/default/.../DefaultSoundtrackCard.kt (`DefaultSoundtrackCard`:
 * the photo's ground fades and its alignment, the overline / title / lead stack with its 8 dp spacing and its clearance for the
 * button, `SoundtrackPlayButton`: 72 dp, the shadow under it, the 34 dp glyph), app/.../LevyraApp.kt
 * (`HomeSoundtrackCompanionStack`: 30 dp faces, 10 dp overlap, 2 dp ring), app/.../HomeSoundtrackHero.kt (`homeSoundtrackQueue`:
 * the lead artist's songs first) and its strings (core_home_soundtrack_today_title / core_home_soundtrack_lead_artists, with
 * their translations). Copyright 2026 LUC4N3X and Levyra contributors.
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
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
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.ui.player.isVideoFrameCover
import iad1tya.echo.music.ui.player.playerCoverUrl
import iad1tya.echo.music.ui.player.rememberCanvasAnimationEnabled
import iad1tya.echo.music.ui.utils.resizePlayerCover
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.NetworkState
import iad1tya.echo.music.utils.rememberLeanMode
import iad1tya.echo.music.utils.rememberPreference
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One face of the row under the title: the artist and the picture drawn for them (theirs, else their song's cover). */
@Serializable
internal data class AuraHomeHeroFace(val id: String, val url: String? = null)

/**
 * The day's artist ([day] as an epoch day), picked once a day from the user's own plays ([auraHomeHeroPick]) and kept with the
 * faces last shown, across restarts, so Inicio draws it at once. An empty [id] means «no artist today».
 */
@Serializable
internal data class AuraHomeHeroDay(
    val day: Long,
    val id: String,
    val name: String = "",
    val photo: String = "",
    val faces: List<AuraHomeHeroFace> = emptyList(),
)

/**
 * What «Tu sonido de hoy» shows. [queue] is the day's artist's songs, then Inicio's own «Selección rápida»; [photo] the artist's
 * photo (or, with no artist today, the first song's cover) and [fallbackPhoto] what is drawn if it does not load.
 */
internal class AuraHomeHeroPlan(
    val photo: String,
    val fallbackPhoto: String?,
    val leadName: String?,
    val queue: List<Song>,
    val faces: List<AuraHomeHeroFace>,
    /** Owner 2026-12-22: more covers (the day's artist's own songs first), tried in turn when [photo] is too small for the hero. */
    val morePhotos: List<String> = emptyList(),
    /** Row 2305: the day's artist, when [photo] is theirs. */
    val leadId: String? = null,
    /**
     * Row 2305: the song whose album cover may move over [photo]: the first the day's artist heads (as a guest, the cover is
     * somebody else's), or the first of the mix.
     */
    val coverSong: Song? = null,
)

/**
 * The day's artist: one of the artists played most in the last four weeks [topArtists] (read once that day) that has a photo,
 * another each day ([epochDay]); «no artist» (an empty id) without any. It depends on nothing else, so the quick picks
 * reloading during the day never change it. Pure.
 */
internal fun auraHomeHeroPick(topArtists: List<ArtistEntity>, epochDay: Long): AuraHomeHeroDay {
    val candidates = topArtists.filter { !it.thumbnailUrl.isNullOrBlank() }.distinctBy { it.id }
    if (candidates.isEmpty()) return AuraHomeHeroDay(day = epochDay, id = "")
    val artist = candidates[Math.floorMod(epochDay, candidates.size.toLong()).toInt()]
    return AuraHomeHeroDay(day = epochDay, id = artist.id, name = artist.name, photo = artist.thumbnailUrl!!)
}

/**
 * The new day's [pick] when the saved one ([saved], an earlier day) is the same artist: it keeps the saved faces, so the next
 * start draws them at once instead of them popping in; the photo is always today's (a changed or dead URL is refreshed).
 * Another artist (or none) starts afresh. Pure.
 */
internal fun auraHomeHeroCarry(pick: AuraHomeHeroDay, saved: AuraHomeHeroDay?): AuraHomeHeroDay =
    if (saved == null || pick.id.isEmpty() || saved.id != pick.id) pick else pick.copy(faces = saved.faces)

/**
 * The hero from the day's artist [pick], Inicio's quick picks [songs] and the artist's own most played songs [artistSongs]. The
 * artist's songs in the quick picks lead the queue; with none there, their most played songs do; the rest of the quick picks
 * follow. With no artist today, the first song's cover and its artist; with no cover either, null (Inicio keeps its title). Pure.
 */
internal fun auraHomeHeroPlan(pick: AuraHomeHeroDay?, songs: List<Song>, artistSongs: List<Song>): AuraHomeHeroPlan? {
    val mix = songs.distinctBy { it.id }
    if (pick != null && pick.id.isNotEmpty() && pick.photo.isNotBlank()) {
        val byArtist: (Song) -> Boolean = { song -> song.artists.any { it.id == pick.id } }
        val lead = mix.filter(byArtist).ifEmpty { artistSongs.filter(byArtist).distinctBy { it.id }.take(AURA_HERO_LEAD_FROM_HISTORY) }
        val leadIds = lead.mapTo(HashSet()) { it.id }
        val queue = lead + mix.filter { it.id !in leadIds }
        return AuraHomeHeroPlan(
            photo = pick.photo,
            fallbackPhoto = queue.firstNotNullOfOrNull { song -> song.thumbnailUrl?.takeIf { it.isNotBlank() } },
            leadName = pick.name.takeIf { it.isNotBlank() },
            queue = queue,
            faces = if (queue.isEmpty()) pick.faces else auraHomeHeroFaces(queue, pick),
            morePhotos = auraHomeHeroCovers(lead.ifEmpty { queue }, pick.photo),
            leadId = pick.id,
            coverSong = lead.firstOrNull { it.artists.firstOrNull()?.id == pick.id },
        )
    }
    val first = mix.firstOrNull() ?: return null
    val cover = first.thumbnailUrl?.takeIf { it.isNotBlank() } ?: return null
    return AuraHomeHeroPlan(
        photo = cover,
        fallbackPhoto = null,
        leadName = first.artists.firstOrNull()?.name?.takeIf { it.isNotBlank() },
        queue = mix,
        faces = auraHomeHeroFaces(mix, null),
        morePhotos = auraHomeHeroCovers(mix, cover),
        coverSong = first,
    )
}

/** The first [AURA_HERO_MORE_PHOTOS] distinct covers of [songs] other than [photo]. Pure. */
private fun auraHomeHeroCovers(songs: List<Song>, photo: String): List<String> = songs.asSequence()
    .mapNotNull { song -> song.thumbnailUrl?.takeIf { it.isNotBlank() } }
    .filter { it != photo }
    .distinct()
    .take(AURA_HERO_MORE_PHOTOS)
    .toList()

/**
 * The first three artists of [queue]: the [lead] (the day's artist, with their photo) first, then each song's main artist once,
 * with their photo or else the song's cover.
 */
private fun auraHomeHeroFaces(queue: List<Song>, lead: AuraHomeHeroDay?): List<AuraHomeHeroFace> {
    val seen = HashSet<String>()
    val faces = ArrayList<AuraHomeHeroFace>(AURA_HERO_FACES)
    if (lead != null) {
        seen += lead.id
        faces += AuraHomeHeroFace(lead.id, lead.photo)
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

/** With none of the artist's songs in the quick picks, how many of their most played songs open the mix. */
private const val AURA_HERO_LEAD_FROM_HISTORY = 5

/** The plays the day's artist is picked from: the last four weeks (as Inicio's community seeds, `HomeViewModel`). */
private const val AURA_HERO_WINDOW_MS = 86400000L * 7 * 4

/** The saved [AuraHomeHeroDay] (JSON). Never logged. */
private val AuraHomeHeroDayKey = stringPreferencesKey("aura_home_hero_day")

private val AuraHomeHeroJson = Json { ignoreUnknownKeys = true }

internal fun auraHomeHeroEncode(day: AuraHomeHeroDay): String =
    AuraHomeHeroJson.encodeToString(AuraHomeHeroDay.serializer(), day)

internal fun auraHomeHeroDecode(saved: String): AuraHomeHeroDay? =
    if (saved.isBlank()) null else runCatching { AuraHomeHeroJson.decodeFromString(AuraHomeHeroDay.serializer(), saved) }.getOrNull()

/** The day's artist: one local query (the most played artists of the last four weeks), no network; null if it fails. */
private suspend fun auraHomeHeroLoadPick(database: MusicDatabase, day: Long): AuraHomeHeroDay? = withContext(Dispatchers.IO) {
    val since = System.currentTimeMillis() - AURA_HERO_WINDOW_MS
    runCatching { database.mostPlayedArtists(since, limit = 10).first() }.getOrNull()
        ?.let { read -> auraHomeHeroPick(iad1tya.echo.music.dislike.NotRecommended.live.value.without(read) { hides(it) }.map { it.artist }, day) }
}

/** The day's artist's most played songs, read once per artist and day, only while the quick picks hold none of theirs. */
private object AuraHomeHeroArtistSongs {
    @Volatile
    private var memo: Triple<Long, String, List<Song>>? = null

    fun cached(day: Long, artistId: String): List<Song>? = memo?.takeIf { it.first == day && it.second == artistId }?.third

    suspend fun load(database: MusicDatabase, day: Long, artistId: String): List<Song> {
        cached(day, artistId)?.let { return it }
        val since = System.currentTimeMillis() - AURA_HERO_WINDOW_MS
        val read = withContext(Dispatchers.IO) {
            runCatching { database.mostPlayedSongsByArtist(artistId, since, Long.MAX_VALUE).first() }.getOrNull()
        } ?: return emptyList()
        val songs = read.take(AURA_HERO_LEAD_FROM_HISTORY)
        memo = Triple(day, artistId, songs)
        return songs
    }
}

/**
 * The hero for the new design's Inicio, or null: off ([enabled] false — the previous design, TV and car), on a short window
 * (landscape phone: not enough height), or with nothing to show ([auraHomeHeroPlan]). Owner 2026-12-11: also on an unfolded
 * foldable / tablet (not only Compact), so «Tu sonido de hoy» stays premium when desplegado. The saved day's artist is drawn
 * at once — also on a new day's first start, until that day's is read (once) — and the faces shown are saved back for the next
 * start. The day turns at midnight (one wait, no polling) and is read again whenever Inicio resumes.
 */
@Composable
internal fun rememberAuraHomeHeroPlan(enabled: Boolean, songs: List<Song>?): AuraHomeHeroPlan? {
    val window = auraWindowInfo()
    if (!enabled || window.isCompactHeight) return null
    val database = LocalDatabase.current
    var day by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    LaunchedEffect(day) {
        // One wait until the next midnight; if it ends on the same date (the clock or time zone moved back) it waits again.
        var today = LocalDate.now().toEpochDay()
        while (today == day) {
            val now = LocalDateTime.now()
            delay(Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).toMillis().coerceAtLeast(1L))
            today = LocalDate.now().toEpochDay()
        }
        day = today
    }
    LifecycleResumeEffect(Unit) {
        day = LocalDate.now().toEpochDay()
        onPauseOrDispose { }
    }
    var saved by rememberPreference(AuraHomeHeroDayKey, "")
    val notRecommended by iad1tya.echo.music.dislike.NotRecommended.live.collectAsState()
    // Owner 2026-12-26: an artist marked «No recomendar» after being picked leaves at once.
    val pick = remember(saved, notRecommended) { auraHomeHeroDecode(saved)?.takeUnless { notRecommended.hidesArtist(it.id, it.name) } }
    LaunchedEffect(database, day, pick?.day) {
        if (pick?.day == day) return@LaunchedEffect
        auraHomeHeroLoadPick(database, day)?.let { saved = auraHomeHeroEncode(auraHomeHeroCarry(it, pick)) }
    }
    val artistId = pick?.id?.takeIf { it.isNotEmpty() }
    val needsHistory = artistId != null && songs.orEmpty().none { song -> song.artists.any { it.id == artistId } }
    val artistSongs by produceState(
        if (artistId == null) emptyList() else AuraHomeHeroArtistSongs.cached(day, artistId).orEmpty(),
        database,
        day,
        artistId,
        needsHistory,
    ) {
        if (artistId != null && needsHistory) value = AuraHomeHeroArtistSongs.load(database, day, artistId)
    }
    val plan = remember(pick, songs, artistSongs) { auraHomeHeroPlan(pick, songs.orEmpty(), artistSongs) }
    // Saved whenever the faces shown differ from the saved ones (also when today's artist is yesterday's again).
    LaunchedEffect(plan?.faces, pick, day) {
        val current = pick ?: return@LaunchedEffect
        if (plan != null && current.day == day && current.id.isNotEmpty() && plan.queue.isNotEmpty() && plan.faces != current.faces) {
            saved = auraHomeHeroEncode(current.copy(faces = plan.faces))
        }
    }
    return plan
}

/** How much of the window's height the hero takes on a phone (owner: «~45-50 %»). */
private const val AURA_HERO_SCREEN_SHARE = 0.48f

/** Row 1131: the share of Inicio's (and Biblioteca's) photo, from the bottom, its ground fade covered (from 46 %): it dissolves there. */
internal const val AURA_HERO_FOOT_DISSOLVE = 1f - 0.46f

/** Row 1123: the phone's share in «B · Portada y negro» (mock16: the photo 470 of 780 px). */
private const val AURA_HERO_PORTADA_SHARE = 470f / 780f

/** Wide / foldable: same share, but capped so a tall tablet does not open on a half-screen billboard. */
private val AURA_HERO_WIDE_MAX = 380.dp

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

/** Row 1294: the same scalloped ▶ for «Pedir música»'s «Empezar» on its full-screen page ([AuraMusicRequestPortadaPage]). */
internal val AuraHomePlayShape: androidx.compose.ui.graphics.Shape get() = AuraHeroPlayShape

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
    chrome: AuraHomeHeroChrome,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    /** Row 1123 (owner 2026-12-13, Inicio «B · Portada y negro», phone): the taller photo, the greeting and the title in two lines. */
    portada: Boolean = false,
    /** Row 2305: Inicio's list, whose scroll holds the moving photo still. */
    listState: LazyListState,
) {
    val window = auraWindowInfo()
    val wide = window.widthClass != AuraWidthClass.Compact
    // Row 1123 (owner 2026-12-13, «B · Portada y negro»): on a phone the photo is taller; wide keeps its share and cap.
    val share = if (portada) AURA_HERO_PORTADA_SHARE else AURA_HERO_SCREEN_SHARE
    val heroHeight = (window.heightDp * share).dp.let { if (wide) it.coerceAtMost(AURA_HERO_WIDE_MAX) else it }
    val pullUp = auraTopBarContentPadding()
    val statusBar = auraTopBarHeight() - AuraTopBarContentHeight
    val statusBarPx = with(LocalDensity.current) { statusBar.roundToPx() }
    val photoPx = with(LocalDensity.current) { maxOf(window.widthDp.dp, heroHeight).roundToPx() }.coerceAtMost(AURA_HERO_PHOTO_MAX_PX)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .auraHomeHeroPullUp(pullUp),
    ) {
        // Row 1131: on the new design's deep ground (darker further down) the photo's foot dissolves into it, as the album's hero does.
        val deep = AuraPalette.FlatGround
        // Row 1134 (owner's approved mock, tablet on its side): a pane wider than tall and expanded puts the photo on the right
        // [AURA_HERO_SIDE_SHARE], dissolving into the ground on its left edge, instead of a full-bleed crop that shows only a
        // forehead. The open foldable, a tablet upright, the split player's pane and the phone keep the full-bleed photo.
        val paneWidth = auraPaneWidthDp()
        val sidePhoto = !window.isCompactHeight && paneWidth > window.heightDp && paneWidth >= AURA_EXPANDED_MIN_WIDTH_DP
        val heroPx = with(LocalDensity.current) { heroHeight.roundToPx() }
        if (sidePhoto) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.TopEnd) {
                AuraHomeHeroPicture(
                    plan = plan,
                    px = photoPx,
                    heroPx = heroPx,
                    listState = listState,
                    chrome = chrome,
                    modifier = Modifier.fillMaxHeight().fillMaxWidth(AURA_HERO_SIDE_SHARE).auraHomeHeroSideDissolve(deep),
                )
            }
        } else {
            AuraHomeHeroPicture(
                plan = plan,
                px = photoPx,
                heroPx = heroPx,
                listState = listState,
                chrome = chrome,
                modifier = Modifier.matchParentSize().then(if (deep) Modifier.auraHeroDissolve(AURA_HERO_FOOT_DISSOLVE) else Modifier),
            )
        }
        // Levyra's ground fade (DefaultSoundtrackCard.kt), its top stop raised so the status bar's icons read over any photo.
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
        Column(Modifier.fillMaxWidth().heightIn(min = heroHeight)) {
            Spacer(Modifier.height(statusBar))
            AuraHomeHeroTopRow(barWidth = window.widthDp.dp, chips = chips, onHeight = { chrome.rowBottomPx = statusBarPx + it })
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth()) {
                AuraHomeHeroDetails(
                    plan = plan,
                    wordmark = wordmark,
                    greeting = greeting,
                    name = name,
                    portada = portada,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = AURA_BITCHORD_GUTTER,
                            end = AURA_BITCHORD_GUTTER,
                            bottom = 24.dp + AURA_HERO_PLAY * AURA_HERO_PLAY_OVERHANG,
                        ),
                )
                AuraHomeHeroPlayButton(
                    ready = plan.queue.isNotEmpty(),
                    onClick = onPlay,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = AURA_BITCHORD_GUTTER, bottom = 18.dp),
                )
            }
        }
    }
}

/**
 * Row 2305 (owner 2026-12-26: «si la portada es animada, también allí se anima»): the photo and, over it, its loop, dissolving into
 * the ground as one. It moves only with Inicio at its very top: from the first pixel of a scroll the top blur samples it
 * ([rememberAuraHomeHeroTopFade]), so it holds still there (row 1032), and it is let go once half of it has gone.
 */
@Composable
private fun AuraHomeHeroPicture(
    plan: AuraHomeHeroPlan,
    px: Int,
    heroPx: Int,
    listState: LazyListState,
    chrome: AuraHomeHeroChrome,
    modifier: Modifier,
) {
    val inView by remember(listState, heroPx) {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < heroPx / 2 }
    }
    val atRest by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 }
    }
    Box(modifier) {
        AuraHomeHeroPhoto(plan = plan, px = px, modifier = Modifier.fillMaxSize())
        AuraHomeHeroLoop(
            plan = plan,
            allowed = rememberCanvasAnimationEnabled(),
            inView = inView,
            atRest = atRest,
            modifier = Modifier.fillMaxSize(),
            onLoop = { chrome.photoMoves = it },
        )
    }
}

/** Row 1134: the share of the hero's width the photo takes on the right of a tablet on its side (the mock's 64 %). */
private const val AURA_HERO_SIDE_SHARE = 0.64f

/** Row 1134: the share of that photo, from its left edge, that dissolves into the ground (the mock's mask: opaque from 38 %). */
private const val AURA_HERO_SIDE_DISSOLVE = 0.38f

/**
 * Row 1134: the side photo's mask — its left edge dissolves into the ground ([auraHeroDissolve]'s eased ramp, mirrored) and, on
 * the deep ground ([foot]), its foot too, as the full-bleed photo's does (row 1131). One offscreen layer, redrawn only when the
 * photo redraws: nothing per frame.
 */
private fun Modifier.auraHomeHeroSideDissolve(foot: Boolean): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val side = Brush.horizontalGradient(
            *heroDissolveStops(AURA_HERO_SIDE_DISSOLVE).map { (at, color) -> (1f - at) to color }.reversed().toTypedArray(),
        )
        val bottom = if (foot) Brush.verticalGradient(*heroDissolveStops(AURA_HERO_FOOT_DISSOLVE)) else null
        onDrawWithContent {
            drawContent()
            drawRect(brush = side, blendMode = BlendMode.DstIn)
            if (bottom != null) drawRect(brush = bottom, blendMode = BlendMode.DstIn)
        }
    }

/** The item pulled up by [pullUp] (the list's top padding), so it starts at the screen's top edge. */
internal fun Modifier.auraHomeHeroPullUp(pullUp: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val up = pullUp.roundToPx().coerceAtMost(placeable.height)
    layout(placeable.width, placeable.height - up) { placeable.place(0, -up) }
}

/** The largest photo the hero asks for (the full-screen player cover's own cap, `PLAYER_COVER_MAX_PX`). */
private const val AURA_HERO_PHOTO_MAX_PX = 2048

/** The ▶ while there is nothing to play yet (Material's disabled content alpha, as `AuraBitChordArtist.kt`'s DISABLED_ALPHA). */
private const val AURA_HERO_PLAY_WAITING_ALPHA = 0.38f

/** Row 1294: that same dimming on «Pedir música»'s «Empezar» while there is no text to send. */
internal const val AURA_HOME_PLAY_WAITING_ALPHA = AURA_HERO_PLAY_WAITING_ALPHA

/**
 * The photo, crossfaded in once when it loads, at the hero's own size in pixels [px] — or at the player cover's smaller sizes
 * with Data Saver or Lean mode ([playerCoverUrl], the same rule) — and the first song's cover if the artist's does not load.
 *
 * Owner 2026-12-22 («No me gusta la calidad de como se ven las portadas en tu sonido de hoy», Aposento Alto's logo drawn in big
 * pixels): before anything is drawn, [auraHomeHeroChoose] asks the [auraHomeHeroPhotoSteps] in turn off screen; a picture whose
 * own file would be stretched more than [AURA_HERO_MAX_STRETCH] gives way to the next of the day's artist's covers. With nothing
 * sharper, the largest one is drawn at a size it stays sharp, over a soft copy of itself ([AuraHomeHeroSmallPhoto]), never
 * enlarged into pixels. The choice is kept for the app's run ([AuraHomeHeroChoices]), so scrolling back draws it at once.
 */
@Composable
private fun AuraHomeHeroPhoto(plan: AuraHomeHeroPlan, px: Int, modifier: Modifier) {
    val context = LocalContext.current
    val lean = rememberLeanMode()
    val dataSaver by rememberPreference(DataSaverEnabledKey, false)
    val pictures = listOfNotNull(plan.photo, plan.fallbackPhoto) + plan.morePhotos
    val steps = remember(pictures, dataSaver, lean, px) { auraHomeHeroPhotoSteps(pictures, dataSaver, lean, px) }
    val key = remember(steps, px) { steps.map { it.url } + px.toString() }
    var choice by remember(key) { mutableStateOf(AuraHomeHeroChoices[key] ?: AuraHomeHeroChoices.stored(context, key)) }
    var retries by remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(key, retries) {
        if (choice != null) return@LaunchedEffect
        while (true) {
            val epoch = NetworkState.epoch.value
            val chosen = auraHomeHeroChoose(context, steps, px, measure = !dataSaver && !lean)
            if (chosen != null) {
                AuraHomeHeroChoices.keep(context, key, chosen)
                choice = chosen
                return@LaunchedEffect
            }
            // Nothing loaded (offline, nothing cached): asked again when the network comes back, not on a timer.
            NetworkState.epoch.first { it != epoch }
        }
    }
    val shown = choice ?: return
    // A choice that no longer loads (the cache was cleared offline) is asked for again, once.
    val onError: () -> Unit = {
        if (retries == 0) {
            AuraHomeHeroChoices.forget(context, key)
            choice = null
            retries = 1
        }
    }
    if (shown.small) {
        AuraHomeHeroSmallPhoto(shown, modifier, onError)
    } else {
        val request = remember(shown.url) { ImageRequest.Builder(context).data(shown.url).crossfade(true).build() }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = BiasAlignment(0f, -0.35f),
            onError = { onError() },
            modifier = modifier,
        )
    }
}

/**
 * A picture too small for the hero: a soft copy of it fills the hero (decoded at [AURA_HERO_SOFT_PX] and smoothed when drawn
 * big, as the artist page's soft foot), and the picture itself sits on it at up to [AURA_HERO_SMALL_ENLARGE] times its own
 * pixels, where it is still sharp. Drawn once, nothing per frame.
 */
@Composable
private fun AuraHomeHeroSmallPhoto(shown: AuraHomeHeroChoice, modifier: Modifier, onError: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val soft = remember(shown.url) {
        ImageRequest.Builder(context).data(shown.url).size(AURA_HERO_SOFT_PX, AURA_HERO_SOFT_PX).memoryCacheKey("aura_hero_soft:${shown.url}").crossfade(true).build()
    }
    val sharp = remember(shown.url) { ImageRequest.Builder(context).data(shown.url).crossfade(true).build() }
    BoxWithConstraints(modifier) {
        AsyncImage(model = soft, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        val side = with(density) { (shown.side * AURA_HERO_SMALL_ENLARGE).toDp() }.coerceAtMost(maxWidth * 0.6f)
        Box(Modifier.fillMaxSize(), contentAlignment = BiasAlignment(0f, -0.35f)) {
            AsyncImage(
                model = sharp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { onError() },
                modifier = Modifier.size(side).clip(RoundedCornerShape(16.dp)),
            )
        }
    }
}

/** The hero's picture: its [url], and whether it is [small] (its own [side], in pixels, would be stretched over the hero). */
internal data class AuraHomeHeroChoice(val url: String, val small: Boolean, val side: Int)

/**
 * The pictures chosen, by their requests and the hero's size: for the run, and the last one on disk so the next start draws it at
 * once (row 1042) instead of asking again. Never logged.
 */
private object AuraHomeHeroChoices {
    private const val FILE = "aura_home_hero_photo"
    private val run = java.util.concurrent.ConcurrentHashMap<List<String>, AuraHomeHeroChoice>()

    private fun prefs(context: android.content.Context) =
        context.getSharedPreferences(iad1tya.echo.music.utils.GuestProfile.prefsName(FILE), android.content.Context.MODE_PRIVATE)

    operator fun get(key: List<String>): AuraHomeHeroChoice? = run[key]

    fun stored(context: android.content.Context, key: List<String>): AuraHomeHeroChoice? {
        val prefs = prefs(context)
        if (prefs.getString("key", null) != key.joinToString("\n")) return null
        val url = prefs.getString("url", null) ?: return null
        return AuraHomeHeroChoice(url, prefs.getBoolean("small", false), prefs.getInt("side", 0)).also { run[key] = it }
    }

    fun keep(context: android.content.Context, key: List<String>, choice: AuraHomeHeroChoice) {
        run[key] = choice
        prefs(context).edit()
            .putString("key", key.joinToString("\n"))
            .putString("url", choice.url)
            .putBoolean("small", choice.small)
            .putInt("side", choice.side)
            .apply()
    }

    fun forget(context: android.content.Context, key: List<String>) {
        run.remove(key)
        prefs(context).edit().clear().apply()
    }
}

/** A picture stretched more than this over the hero shows its pixels (the owner's 176 px avatar was ×8; a 720 px frame is ×2). */
internal const val AURA_HERO_MAX_STRETCH = 2.5f

/** The soft copy's decode size and how far a small picture may be enlarged before it softens. */
private const val AURA_HERO_SOFT_PX = 24
private const val AURA_HERO_SMALL_ENLARGE = 1.5f

/** How many covers [AuraHomeHeroPlan.morePhotos] holds. */
private const val AURA_HERO_MORE_PHOTOS = 3

/**
 * Asks [steps] in turn (from the disk cache when it has them) and returns the first that loads sharp enough for [px]: one that
 * [AuraHomeHeroPhotoStep.measures] and would be stretched more than [AURA_HERO_MAX_STRETCH] moves on to the next picture; one
 * that fails, to the next request. With none sharp, the largest that loaded, marked small; null when nothing loaded. Without
 * [measure] (Data Saver, Lean mode), the first that loads.
 */
private suspend fun auraHomeHeroChoose(context: android.content.Context, steps: List<AuraHomeHeroPhotoStep>, px: Int, measure: Boolean): AuraHomeHeroChoice? {
    val loader = coil3.SingletonImageLoader.get(context)
    var best: AuraHomeHeroChoice? = null
    var index = 0
    while (index < steps.size) {
        val step = steps[index]
        val result = loader.execute(
            ImageRequest.Builder(context)
                .data(step.url)
                .size(px, px)
                .precision(coil3.size.Precision.INEXACT)
                .build(),
        )
        val image = (result as? coil3.request.SuccessResult)?.image
        if (image == null) {
            index++
            continue
        }
        val side = minOf(image.width, image.height)
        // YouTube may answer a missing maxresdefault with a 120×90 grey placeholder instead of a 404 (Thumbnail.kt).
        if (step.url.contains("maxresdefault") && image.width < 400) {
            index++
            continue
        }
        if (!measure || !step.measures || side * AURA_HERO_MAX_STRETCH >= px) return AuraHomeHeroChoice(step.url, small = false, side = side)
        if (best == null || side > best.side) best = AuraHomeHeroChoice(step.url, small = true, side = side)
        index = auraHomeHeroNextPicture(steps, index) ?: break
    }
    return best
}

/**
 * One request of the hero's photo: the [picture]-th of the pictures tried (0 is the artist's photo). [measures]: what it answers
 * is the file's own size (the original, a video frame, any picture no server enlarges), so it shows whether it would stretch.
 */
internal data class AuraHomeHeroPhotoStep(val url: String, val picture: Int, val measures: Boolean)

/**
 * The requests of each of [pictures] (the artist's photo, then covers; repeated requests dropped), in order. With Data Saver or
 * Lean mode, one per picture (the player cover's smaller sizes). Otherwise: a video's frame from its 1280×720 maxresdefault; the
 * artist's Google photo as its original file ([auraHeroOriginal], also the sharpest), then at the hero's size ([resizePlayerCover], a channel
 * avatar too, [auraHeroSizedAvatar]), in YouTube's own big avatar form ([auraHeroNativeAvatar]) and as it is. Pure.
 */
internal fun auraHomeHeroPhotoSteps(pictures: List<String>, dataSaver: Boolean, lean: Boolean, px: Int): List<AuraHomeHeroPhotoStep> {
    val steps = ArrayList<AuraHomeHeroPhotoStep>()
    val seen = HashSet<String>()
    pictures.filter { it.isNotBlank() }.distinct().forEachIndexed { picture, source ->
        val sized = if (dataSaver || lean) playerCoverUrl(source, dataSaver, lean, px.toFloat()) else source.resizePlayerCover(px)
        val urls = if (dataSaver || lean) {
            listOf(sized)
        } else {
            listOfNotNull(
                auraHeroVideoFrame(source),
                // Only the artist's photo is measured from its original; a cover is trusted at the hero's size (no big download).
                if (picture == 0) source.auraHeroOriginal() else null,
                sized.auraHeroSizedAvatar(px),
                sized.auraHeroNativeAvatar(px),
                sized,
            )
        }
        for (url in urls) {
            if (!seen.add(url)) continue
            val google = url.contains("googleusercontent.com/") || url.contains("yt3.ggpht.com/")
            // A video's maxresdefault is 1280×720 when it exists (its grey stand-in is caught apart): trusted, as a Google size is.
            steps += AuraHomeHeroPhotoStep(url, picture, measures = url.endsWith("=s0") || (!google && !url.contains("maxresdefault")))
        }
    }
    return steps
}

/** After [index] loaded too small: the first request of the next picture (another size of the same file is not sharper). Pure. */
internal fun auraHomeHeroNextPicture(steps: List<AuraHomeHeroPhotoStep>, index: Int): Int? {
    val picture = steps.getOrNull(index)?.picture ?: return null
    return (index + 1 until steps.size).firstOrNull { steps[it].picture > picture }
}

/**
 * Owner 2026-12-22: a Google picture (`lh3…`, `yt3…`) as its original file (`=s0`), which the server never enlarges: its size is
 * the picture's own, and it is the sharpest there is. Anything else, null. Pure.
 */
internal fun String.auraHeroOriginal(): String? {
    if (!contains("googleusercontent.com/") && !contains("yt3.ggpht.com/")) return null
    val cut = lastIndexOf('=')
    return (if (cut > indexOf(".com/")) substring(0, cut) else this) + "=s0"
}

/** A video's frame ([isVideoFrameCover]) as its 1280×720 maxresdefault, without the query; null for any other picture. Pure. */
internal fun auraHeroVideoFrame(source: String): String? {
    if (!isVideoFrameCover(source)) return null
    val frame = source.substringBefore('?').replace(Regex("(default|mqdefault|hqdefault|sddefault|maxresdefault)\\.(jpg|webp)"), "maxresdefault.$2")
    return frame.takeIf { it.contains("maxresdefault") }
}

/**
 * Owner 2026-12-22: a channel's avatar (`yt3…`) in the form YouTube itself asks for its big ones (`=s900-c-k-c0x00ffffff-no-rj`
 * on a channel page), at the hero's [px]; one with no size at all gets that form added. Anything else, unchanged. Pure.
 */
internal fun String.auraHeroNativeAvatar(px: Int): String {
    if (!contains("yt3.ggpht.com/") && !contains("yt3.googleusercontent.com/")) return this
    val cut = lastIndexOf('=')
    if (cut < indexOf(".com/")) return "$this=s$px-c-k-c0x00ffffff-no-rj"
    if (!Regex("""(s\d+|w\d+-h\d+)(-.*)?""").matches(substring(cut + 1))) return this
    return substring(0, cut) + "=s$px-c-k-c0x00ffffff-no-rj"
}

/**
 * Owner 2026-12-12 («Tu sonido de hoy tiene que mostrar las portadas en mejor calidad»): a channel's avatar (`yt3…=s176-c-k…`),
 * which [resizePlayerCover] leaves at its small fixed size, asked for at the hero's [px] instead — Google's image server sizes
 * those too (checked 2026-12-12: `=w2048-h2048-p-l95-rj` answers 2048 px). Anything else, unchanged. Pure.
 */
internal fun String.auraHeroSizedAvatar(px: Int): String {
    if (!contains("yt3.ggpht.com/") && !contains("yt3.googleusercontent.com/")) return this
    val cut = lastIndexOf('=')
    if (cut < indexOf(".com/") || !Regex("""s\d+(-.*)?""").matches(substring(cut + 1))) return this
    return substring(0, cut) + "=w$px-h$px-p-l95-rj"
}

/**
 * The account's pill (the shared actions of every tab, behind the same glass as the bar's) and the mood chips beside it. When
 * the pill is unfolded and leaves the chips less than [AURA_HERO_CHIPS_MIN], the chips go on a line of their own under it, so
 * they (and «Tu año en Aura» among them) stay usable. [onHeight] gets the row's height whenever it changes.
 */
@Composable
private fun AuraHomeHeroTopRow(barWidth: Dp, chips: (LazyListScope.() -> Unit)?, onHeight: (Int) -> Unit) {
    val actions = auraHasTopActions()
    Layout(
        content = {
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
                    contentPadding = PaddingValues(end = AURA_BITCHORD_GUTTER),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    content = chips,
                )
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { onHeight(it.height) },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val line = AuraTopBarContentHeight.roundToPx()
        val pill = if (actions) measurables.first().measure(Constraints(maxWidth = width, maxHeight = line)) else null
        val beside = if (pill != null) pill.width + 8.dp.roundToPx() else AURA_BITCHORD_GUTTER.roundToPx()
        val below = pill != null && width - beside < AURA_HERO_CHIPS_MIN.roundToPx()
        val chipsX = if (below) AURA_BITCHORD_GUTTER.roundToPx() else beside
        val chipsWidth = (width - chipsX).coerceAtLeast(0)
        val row = if (chips != null) measurables.last().measure(Constraints(minWidth = chipsWidth, maxWidth = chipsWidth, maxHeight = line)) else null
        val height = if (below && row != null) line * 2 else line
        layout(width, height) {
            row?.placeRelative(chipsX, (if (below) line else 0) + (line - row.height) / 2)
            pill?.placeRelative(0, (line - pill.height) / 2)
        }
    }
}

/** The least room the chips keep beside the pill (one short chip); with less they go under it. */
private val AURA_HERO_CHIPS_MIN = AuraSpacing.MinTouchTarget * 2

/** The wordmark, the greeting (the name in the accent), «Tu sonido de hoy», and the faces with «Empieza con …». */
@Composable
private fun AuraHomeHeroDetails(
    plan: AuraHomeHeroPlan,
    wordmark: AnnotatedString,
    greeting: String,
    name: String?,
    portada: Boolean,
    modifier: Modifier,
) {
    val ink = AuraPalette.OnGround
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = wordmark,
            style = AuraType.MiniTitle,
            color = ink,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
        val overline = rememberAuraHomeHeroGreeting(greeting, name)
        Text(
            text = overline,
            // Row 1055: BitChord's strapline over a title (TopPicksShelf.kt `CardCaption` eyebrow, bodyMedium).
            style = AuraType.RowSubtitle,
            // Row 1123: «B · Portada y negro» draws it bigger and in full ink over the photo.
            color = if (portada) ink else AuraPalette.OnGroundMuted,
            fontSize = if (portada) 15.sp else TextUnit.Unspecified,
            fontWeight = if (portada) FontWeight.SemiBold else null,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
        if (portada) {
            // Row 1123: the title big, in two lines («Tu sonido / de hoy»), smaller only when it does not fit.
            Text(
                text = AnnotatedString(stringResource(R.string.home_hero_title)),
                style = AuraType.ScreenTitle.copy(
                    fontSize = 40.sp,
                    lineHeight = 1.em,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.035).em,
                    lineBreak = LineBreak.Heading,
                ),
                color = ink,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
                autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = 40.sp),
                modifier = Modifier
                    .padding(end = AURA_HERO_PLAY_CLEARANCE)
                    .semantics { heading() },
            )
        } else Text(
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
        AuraHomeHeroLead(plan = plan, modifier = Modifier.padding(end = AURA_HERO_PLAY_CLEARANCE))
    }
}

/** The greeting with the [name] in the accent («BUENAS NOCHES, JESUS»). */
@Composable
private fun rememberAuraHomeHeroGreeting(greeting: String, name: String?): AnnotatedString {
    val accent = AuraPalette.Teal
    return remember(greeting, name, accent) {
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
}

/** The faces and «Empieza con …» (the day's artist in bold), when there is either. */
@Composable
private fun AuraHomeHeroLead(plan: AuraHomeHeroPlan, modifier: Modifier) {
    val ink = AuraPalette.OnGround
    val leadName = plan.leadName
    if (leadName != null || plan.faces.isNotEmpty()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = modifier,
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

/** Up to three round faces, each over the next, in a ring of the page's ground. Row 1400: also the genre page's header. */
@Composable
internal fun AuraHomeHeroFaces(faces: List<AuraHomeHeroFace>) {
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

/**
 * The ▶: the accent on the scalloped shape, its soft shadow under it, the page's dark ink on the glyph. Until there is a song
 * to play ([ready] false: the quick picks and the artist's songs still loading, or none) it is dimmed and does nothing — it
 * neither plays nor logs a tap.
 */
@Composable
private fun AuraHomeHeroPlayButton(ready: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.play)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(AURA_HERO_PLAY)
            .alpha(if (ready) 1f else AURA_HERO_PLAY_WAITING_ALPHA)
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
            .clickable(enabled = ready, role = Role.Button, onClickLabel = label) {
                ActionLog.tap(ActionId.HOME_HERO_PLAY)
                onClick()
            }
            .semantics { contentDescription = label },
    ) {
        AuraIconGlyph(icon = AuraIcons.Play, contentDescription = null, size = 34.dp, tint = AuraPalette.OnAccent)
    }
}

/** What the hero tells Inicio's top chrome: where its own row (account and chips) ends, in px from the screen's top. */
@Stable
internal class AuraHomeHeroChrome {
    var rowBottomPx by mutableIntStateOf(0)

    /** Row 2305: the photo's loop is up, so no other animated cover of Inicio is. */
    var photoMoves by mutableStateOf(false)
}

/** The hero's row's bottom, or (not measured yet) the bar's own height. */
private fun AuraHomeHeroChrome.clearPx(barPx: Float): Float = if (rowBottomPx > 0) rowBottomPx.toFloat() else barPx

/**
 * The top blur's strength over Inicio while the hero shows: none at rest, full once the hero's own row has scrolled away — when
 * the bar comes in — so «Pedir música» and the pills pass under the bar blurred as under the old heading (the default ramps
 * over the whole first item, now the tall photo). Without a hero, [fallback]. Read in the blur's draw, never per frame here.
 */
@Composable
internal fun rememberAuraHomeHeroTopFade(
    listState: LazyListState,
    hero: Boolean,
    chrome: AuraHomeHeroChrome,
    fallback: () -> Float,
): () -> Float {
    val barPx = with(LocalDensity.current) { auraTopBarHeight().toPx() }
    val alpha = remember(listState, chrome, barPx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 1f
            else (listState.firstVisibleItemScrollOffset / chrome.clearPx(barPx)).coerceIn(0f, 1f)
        }
    }
    val heroFade = remember(alpha) { { alpha.value } }
    return if (hero) heroFade else fallback
}

/**
 * The frosted bar over Inicio while the hero shows: hidden while the hero's own row (account and chips) is on screen, faded in
 * once that row has scrolled away — never two account buttons at once. Without a hero it is always there.
 */
@Composable
internal fun AuraHomeHeroBarGate(
    listState: LazyListState,
    hero: Boolean,
    chrome: AuraHomeHeroChrome,
    modifier: Modifier = Modifier,
    bar: @Composable () -> Unit,
) {
    val barPx = with(LocalDensity.current) { auraTopBarHeight().toPx() }
    val shown by remember(listState, chrome, barPx, hero) {
        derivedStateOf {
            !hero || listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > chrome.clearPx(barPx)
        }
    }
    AnimatedVisibility(visible = shown, enter = fadeIn(), exit = fadeOut(), modifier = modifier) { bar() }
}
