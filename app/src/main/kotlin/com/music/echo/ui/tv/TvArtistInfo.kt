package iad1tya.echo.music.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.music.innertube.pages.ArtistPage
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.ShowArtistDescriptionKey
import iad1tya.echo.music.constants.ShowMonthlyListenersKey
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.spotify.SpotifyArtistInfo
import iad1tya.echo.music.ui.newui.AuraBloomCache
import iad1tya.echo.music.ui.newui.AuraCover
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraPlayerInfoRequests
import iad1tya.echo.music.ui.newui.artistAbout
import iad1tya.echo.music.ui.newui.artistBioSourceRes
import iad1tya.echo.music.ui.newui.rememberAuraBloom
import iad1tya.echo.music.ui.utils.tvModalFocusGroup
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.ArtistBioFallback
import iad1tya.echo.music.utils.ArtistSyncPolicy
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.resolveAppLanguageTag
import iad1tya.echo.music.utils.toggleArtistFollow
import iad1tya.echo.music.viewmodels.ArtistViewModel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * «Información» of the TV player, as Spotify on TV shows it (owner 2026-12-03: «la información del artista quiero que la
 * muestre tal cual la muestra Spotify», photo a8153433): the whole screen takes the cover's colour; the big cover on the left
 * with the song and its artist under it; on the right, «Acerca del artista» — the artist's photo and name, YouTube Music's
 * subscribers and monthly listeners when it gives them, the bio (YouTube Music's, else the web one with its source, the
 * artist page's own rule [artistAbout]) and the buttons: Seguir / Siguiendo (the shared follow tap), «Ir al artista» and
 * «Detalles de la canción» (the song's format sheet the button opened before — nothing is lost). Back closes it.
 */
@Composable
internal fun TvArtistInfoPanel(
    meta: MediaMetadata,
    onClose: () -> Unit,
    onGoToArtist: (String) -> Unit,
    onSongDetails: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val database = LocalDatabase.current
    val scope = rememberCoroutineScope()
    val artist = meta.artists.firstOrNull()
    val artistId = artist?.id
    val photo = rememberTvArtistPhoto(artistId)
    val page = rememberTvArtistPage(artistId)
    val showDescription by rememberPreference(ShowArtistDescriptionKey, defaultValue = true)
    val showMonthlyListeners by rememberPreference(ShowMonthlyListenersKey, defaultValue = true)
    val webBio = rememberTvArtistWebBio(artistId, page, enabled = showDescription, languageTag = remember { resolveAppLanguageTag(context) })
    val about = if (page != null && showDescription) artistAbout(page, webBio) else null
    val followed by remember(database, artistId) {
        if (artistId == null) flowOf(false) else database.isAnyArtistFollowed(ArtistSyncPolicy.aliasIds(artistId))
    }.collectAsState(initial = false)
    val toggleInFlight = remember { AtomicBoolean(false) }
    var bioExpanded by rememberSaveable { mutableStateOf(false) }

    // The cover's colour (the shared bloom cache, once per track), never a blur.
    rememberAuraBloom(meta.id)
    val seed = AuraBloomCache.accentSeed(meta.id)
    val ground = animateColorAsState(
        targetValue = seed?.let { lerp(TvColors.Ground, it.copy(alpha = 1f), 0.6f) } ?: TvColors.Ground,
        animationSpec = tween(TV_BACKDROP_FADE_MS),
        label = "tvInfoGround",
    )
    val firstFocus = remember { FocusRequester() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            // The animated colour is read in the draw phase only.
            .drawBehind { drawRect(ground.value) }
            // The remote stays in the panel until Back.
            .tvModalFocusGroup(initialFocus = firstFocus),
    ) {
        val coverSize = minOf(TvInfoCoverSize, maxHeight - TvTopBarHeight - 120.dp, maxWidth * 0.4f).coerceAtLeast(0.dp)
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = TvSpacing.Edge, bottom = TvSpacing.Edge, end = TvInfoCardWidth + TvSpacing.Edge * 2),
        ) {
            AuraCover(thumbnailUrl = meta.thumbnailUrl, size = coverSize, seed = meta.id, shape = RoundedCornerShape(10.dp), decodeTo = TV_BACKDROP_DECODE_PX)
            Spacer(Modifier.height(16.dp))
            Text(meta.title, style = TvType.Title, color = TvColors.OnGround, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                meta.artists.joinToString { it.name },
                style = TvType.PlayerArtist,
                color = TvColors.OnGround.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = TvSpacing.Edge, bottom = TvSpacing.Edge)
                .width(TvInfoCardWidth)
                // Never up under the top bar: the bio gives way so the buttons always show whole.
                .heightIn(max = (maxHeight - TvTopBarHeight - TvSpacing.Edge).coerceAtLeast(0.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(18.dp),
        ) {
            Text(stringResource(R.string.tv_about_the_artist), style = TvType.Shelf, color = TvColors.OnGround, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                AuraCover(
                    thumbnailUrl = photo,
                    size = TvInfoArtistPhotoSize,
                    seed = artistId ?: meta.id,
                    shape = RoundedCornerShape(6.dp),
                    decodeTo = 120,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = page?.artist?.title ?: artist?.name.orEmpty(),
                    style = TvType.CardTitle,
                    color = TvColors.OnGround,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Row 997: each count named («28,7 M Suscriptores · 489 M oyentes mensuales»); the listeners behind their switch.
            val counts = tvArtistCounts(
                page?.subscriberCountText?.takeIf { it.isNotBlank() }?.let { "$it ${stringResource(R.string.subscribers)}" },
                iad1tya.echo.music.utils.ArtistMonthlyListeners.headerCount(page)?.takeIf { showMonthlyListeners }
                    ?.let { stringResource(R.string.artist_monthly_listeners, it) },
            )
            if (counts != null) {
                Text(counts, style = TvType.Body, color = TvColors.OnGround.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            // Owner 2026-12-03: the bio offered in the app's language, as on the artist page.
            val aboutTranslation = iad1tya.echo.music.ui.newui.rememberAboutTranslation(about?.plainText, about?.webBio?.language)
            if (about != null) {
                TvInfoBio(
                    text = aboutTranslation.text ?: about.plainText,
                    footnote = about.webBio?.let { stringResource(artistBioSourceRes(it.source)) },
                    expanded = bioExpanded,
                    onClick = { ActionLog.tap(ActionId.TV_INFO_BIO); bioExpanded = !bioExpanded },
                    modifier = Modifier.weight(1f, fill = false),
                )
                iad1tya.echo.music.ui.newui.TvAboutTranslationLine(aboutTranslation)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (artistId != null) {
                    TvPillButton(
                        text = stringResource(if (followed) R.string.subscribed else R.string.subscribe),
                        icon = if (followed) AuraIcons.Check else AuraIcons.Plus,
                        active = followed,
                        onClick = {
                            ActionLog.tap(ActionId.TV_INFO_FOLLOW)
                            // One tap at a time, against the state the button showed (the artist page's rule, rows 700 / 716).
                            if (toggleInFlight.compareAndSet(false, true)) {
                                val shown = followed
                                val pageArtist = page?.artist
                                scope.launch(Dispatchers.IO) {
                                    try {
                                        database.toggleArtistFollow(
                                            artistId,
                                            pageArtist?.let {
                                                ArtistEntity(id = it.id, name = it.title, channelId = it.channelId, thumbnailUrl = it.thumbnail)
                                            },
                                            shownFollowed = shown,
                                        )
                                    } finally {
                                        toggleInFlight.set(false)
                                    }
                                }
                            }
                        },
                    )
                    TvPillButton(
                        text = stringResource(R.string.go_to_artist),
                        icon = AuraIcons.Artist,
                        modifier = Modifier.focusRequester(firstFocus),
                        onClick = { ActionLog.tap(ActionId.TV_INFO_GO_ARTIST); onGoToArtist(artistId) },
                    )
                }
                TvPillButton(
                    text = stringResource(R.string.tv_song_details),
                    modifier = if (artistId == null) Modifier.focusRequester(firstFocus) else Modifier,
                    onClick = { ActionLog.tap(ActionId.TV_INFO_DETAILS); onSongDetails() },
                )
            }
        }
    }
}

/** «2,544 suscriptores · 1,786 oyentes mensuales»: YouTube Music's own texts, either or both; null with neither. Pure, for test. */
internal fun tvArtistCounts(subscribers: String?, monthlyListeners: String?): String? =
    listOfNotNull(subscribers?.trim()?.takeIf { it.isNotEmpty() }, monthlyListeners?.trim()?.takeIf { it.isNotEmpty() })
        .takeIf { it.isNotEmpty() }
        ?.joinToString(" · ")

/** The bio, folded to a few lines; the remote can reach it, and OK unfolds it (as the artist page's «Acerca de»). */
@Composable
private fun TvInfoBio(text: String, footnote: String?, expanded: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (focused) Modifier.border(2.dp, TvColors.FocusOutline, shape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(6.dp),
    ) {
        Text(
            text = text,
            style = TvType.Body,
            color = TvColors.OnGround,
            maxLines = if (expanded) TV_INFO_BIO_EXPANDED_LINES else TV_INFO_BIO_FOLDED_LINES,
            overflow = TextOverflow.Ellipsis,
            // Short of room, the lines that fit, with «…» (the footnote is measured first).
            modifier = Modifier.weight(1f, fill = false),
        )
        if (footnote != null) {
            Text(footnote, style = TvType.CardSubtitle, color = TvColors.OnGround.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal const val TV_INFO_BIO_FOLDED_LINES = 3
internal const val TV_INFO_BIO_EXPANDED_LINES = 12

/** YouTube Music's artist page for the panel: the player's photo's own request ([TvArtistPageCache]), once per artist per run when it answers (a failure: again after 3 min). */
@Composable
internal fun rememberTvArtistPage(artistId: String?): ArtistPage? {
    var page by remember(artistId) { mutableStateOf(artistId?.let { TvArtistPageCache.cached(it) }) }
    LaunchedEffect(artistId) {
        val id = artistId ?: return@LaunchedEffect
        if (page != null || !tvFetchesArtistPhoto(id)) return@LaunchedEffect
        page = TvArtistPageCache.page(id)
    }
    return page
}

/**
 * The web bio when YouTube Music sends none — the artist page's own chain ([ArtistBioFallback.resolve], review fix row 1043: the
 * same bio as the artist page, with the page's songs as the evidence of a qualified Wikipedia title); the artist page's answer of
 * this session first ([ArtistViewModel.fallbackBioCache]). Asked only while the owner shows descriptions, once per artist per run
 * when answered.
 */
@Composable
internal fun rememberTvArtistWebBio(artistId: String?, page: ArtistPage?, enabled: Boolean, languageTag: String): ArtistBioFallback.Bio? {
    val context = LocalContext.current
    var bio by remember(artistId) { mutableStateOf(artistId?.let(::tvKnownWebBio)?.bio) }
    val needsWeb = page != null && !ArtistBioFallback.hasOwnBio(page)
    LaunchedEffect(artistId, needsWeb, enabled) {
        val id = artistId ?: return@LaunchedEffect
        if (!needsWeb || !enabled) return@LaunchedEffect
        tvKnownWebBio(id)?.let { bio = it.bio; return@LaunchedEffect }
        val artistPage = page ?: return@LaunchedEffect
        val name = artistPage.artist.title.trim()
        if (name.isEmpty()) return@LaunchedEffect
        val appContext = context.applicationContext
        val outcome = withContext(Dispatchers.IO) {
            ArtistBioFallback.resolve(
                name,
                languageTag,
                evidence = ArtistBioFallback.evidenceOf(artistPage),
                apple = {
                    ArtistViewModel.appleBioAnswers[id]?.let { ArtistBioFallback.AppleKnown(it.bio, it.pageUrl) }
                        ?: ArtistBioFallback.knownAppleBio(name)?.let { ArtistBioFallback.AppleKnown(it, null) }
                },
                spotify = {
                    ArtistViewModel.spotifyInfoCache[id]
                        ?: AuraPlayerInfoRequests.shared.once("spotify:$id", failed = { it.failed }) { SpotifyArtistInfo.fetch(appContext, name) }
                },
            )
        }
        // A step the panel cannot take (Apple's page, read only by the artist page) is not asked again on every open (battery); the
        // artist page's answer, once it has one, is read first.
        if (!outcome.failed) TvArtistInfoCache.bios[id] = outcome
        bio = outcome.bio
    }
    return bio
}

/** This run's answer for the artist: the artist page's first (the same bio on every screen), then the panel's own. */
private fun tvKnownWebBio(artistId: String): ArtistBioFallback.Outcome? =
    ArtistViewModel.fallbackBioCache[artistId] ?: TvArtistInfoCache.bios[artistId]

private object TvArtistInfoCache {
    val bios = ConcurrentHashMap<String, ArtistBioFallback.Outcome>()
}
