package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.ShowArtistDescriptionKey
import iad1tya.echo.music.constants.ShowMonthlyListenersKey
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.spotify.SpotifyArtistInfo
import iad1tya.echo.music.ui.tv.rememberTvArtistPage
import iad1tya.echo.music.ui.tv.rememberTvArtistPhoto
import iad1tya.echo.music.ui.tv.rememberTvArtistWebBio
import iad1tya.echo.music.ui.tv.tvFetchesArtistPhoto
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.resolveAppLanguageTag
import iad1tya.echo.music.viewmodels.ArtistViewModel

/**
 * Owner 2026-12-03 («como Spotify»): what the phone, foldable and tablet player show under the lyrics, in Spotify's order —
 * «Acerca del artista». It is a lazy list's last item (the lyrics view, the queue's LETRA tab and the full-screen lyrics), so
 * nothing is asked until it is scrolled into view; every source is the TV «Información» panel's or the artist page's own, with
 * their session caches. Follows the song the lyrics show (the outgoing one during a crossfade). Nothing is logged.
 */
@Composable
internal fun AuraLyricsFooter(onOpenArtist: (String) -> Unit) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val meta by playerConnection.lyricsMediaMetadata.collectAsState()
    val song = meta ?: return
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 32.dp, bottom = 16.dp),
    ) {
        AuraAboutArtistCard(song, onOpenArtist)
    }
}

/**
 * «Acerca del artista», as Spotify's: the artist's photo and name, the monthly listeners (Spotify's, the artist page's own read
 * and cache; YouTube Music's when Spotify has none) and the first lines of the bio (the artist page's rule, [artistAbout]). A tap
 * opens the artist page, which has the whole bio. Only for an artist with a YouTube Music page (the TV panel's rule); the
 * artist page's «Mostrar descripción» and «Oyentes mensuales» switches hide those parts here too, and nothing is asked for them.
 */
@Composable
private fun AuraAboutArtistCard(meta: MediaMetadata, onOpenArtist: (String) -> Unit) {
    val artist = meta.artists.firstOrNull() ?: return
    val artistId = artist.id?.takeIf { tvFetchesArtistPhoto(it) } ?: return
    val context = LocalContext.current
    val photo = rememberTvArtistPhoto(artistId)
    val page = rememberTvArtistPage(artistId)
    val showDescription by rememberPreference(ShowArtistDescriptionKey, defaultValue = true)
    val showMonthlyListeners by rememberPreference(ShowMonthlyListenersKey, defaultValue = true)
    val webBio = rememberTvArtistWebBio(artistId, page, enabled = showDescription, languageTag = remember { resolveAppLanguageTag(context) })
    val about = if (page != null && showDescription) artistAbout(page, webBio) else null
    val spotifyListeners = rememberPlayerArtistSpotify(artistId, page?.artist?.title, enabled = showMonthlyListeners)?.monthlyListeners
    val monthly = when {
        !showMonthlyListeners -> null
        spotifyListeners != null -> stringResource(
            R.string.artist_spotify_monthly_listeners,
            SpotifyArtistInfo.formatListeners(spotifyListeners, LocalConfiguration.current.locales[0]),
        )
        else -> page?.monthlyListenerCount?.takeIf { it.isNotBlank() }?.let { "$it ${stringResource(R.string.monthly_listeners)}" }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(AuraShapes.Card)
            .background(AuraPalette.OnGround.copy(alpha = 0.06f))
            .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Card)
            .clickable(role = Role.Button) {
                ActionLog.tap(ActionId.PLR_INFO_ARTIST)
                onOpenArtist(artistId)
            }
            .padding(16.dp),
    ) {
        Text(
            text = stringResource(R.string.tv_about_the_artist),
            style = AuraType.RowTitle,
            color = AuraPalette.OnGround,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            AuraCover(thumbnailUrl = photo, size = 64.dp, seed = artistId, shape = CircleShape, decodeTo = 160)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = page?.artist?.title ?: artist.name,
                    style = AuraType.RowTitle,
                    color = AuraPalette.OnGround,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (monthly != null) {
                    Text(
                        text = monthly,
                        style = AuraType.RowSubtitle,
                        color = AuraPalette.OnGroundMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (about != null) {
            Text(
                text = about.runs?.takeIf { it.isNotEmpty() }?.joinToString("") { it.text } ?: about.text,
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGround,
                maxLines = ABOUT_ARTIST_BIO_LINES,
                overflow = TextOverflow.Ellipsis,
            )
            about.webBio?.let { bio ->
                Text(
                    text = stringResource(artistBioSourceRes(bio.source)),
                    style = AuraType.NavLabel,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The bio's first lines (owner: «2-3 líneas»); the artist page has the whole of it. */
private const val ABOUT_ARTIST_BIO_LINES = 3

/**
 * The artist's Spotify page for the monthly listeners: the artist page's own read ([SpotifyArtistInfo.fetch]) and session cache
 * ([ArtistViewModel.spotifyInfoCache], keyed by the same YouTube Music id), so the card and the page ask Spotify once between
 * them. Asked with the name YouTube Music's page gives, as the artist page does; never while the owner hides the listeners.
 */
@Composable
private fun rememberPlayerArtistSpotify(artistId: String, pageName: String?, enabled: Boolean): SpotifyArtistInfo.Info? {
    val context = LocalContext.current
    var info by remember(artistId) { mutableStateOf(ArtistViewModel.spotifyInfoCache[artistId]?.info) }
    val name = pageName?.trim().orEmpty()
    LaunchedEffect(artistId, name, enabled) {
        if (!enabled || name.isEmpty() || info != null || ArtistViewModel.spotifyInfoCache.containsKey(artistId)) return@LaunchedEffect
        val appContext = context.applicationContext
        val outcome = AuraPlayerInfoRequests.shared.once("spotify:$artistId") {
            ArtistViewModel.spotifyInfoCache[artistId]
                ?: SpotifyArtistInfo.fetch(appContext, name).also { if (!it.failed) ArtistViewModel.spotifyInfoCache[artistId] = it }
        }
        info = outcome.info
    }
    return info
}
