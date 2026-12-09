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
import androidx.compose.ui.layout.onPlaced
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
import iad1tya.echo.music.utils.AppleInfoDisk
import iad1tya.echo.music.utils.AppleMusicAlbumPage
import iad1tya.echo.music.utils.AppleMusicSongCredits
import iad1tya.echo.music.utils.CompletedDataStore
import iad1tya.echo.music.utils.InfoLanguage
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.resolveAppLanguageTag
import iad1tya.echo.music.utils.systemRegionCode
import iad1tya.echo.music.viewmodels.ArtistViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Owner 2026-12-03 («como Spotify»): what the phone, foldable and tablet player show under the lyrics, in Spotify's order —
 * «Acerca del artista», then the song's «Créditos» and «Sobre el álbum». It is a lazy list's last item (the lyrics view, the
 * queue's LETRA tab and the full-screen lyrics), so nothing is asked until it is scrolled into view; every source is the TV
 * «Información» panel's, the artist page's or the song's «Información» sheet's own, with their session caches. Follows the song
 * the lyrics show (the outgoing one during a crossfade). Nothing is logged.
 */
@Composable
internal fun AuraLyricsFooter(onOpenArtist: (String) -> Unit) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val meta by playerConnection.lyricsMediaMetadata.collectAsState()
    val song = meta ?: return
    // Review fix (rule 7): the cards (and every request they make) only once this item has been ON SCREEN for a moment — a list
    // prefetches the item after the last visible line without placing it, and a fling or the auto-scroll passing by places it
    // for a few frames only. Scrolled away, the item leaves composition and both flags start over.
    var placed by remember { mutableStateOf(false) }
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(placed) {
        if (!placed) return@LaunchedEffect
        delay(LYRICS_FOOTER_SETTLE_MS)
        settled = true
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .onPlaced { if (!placed) placed = true }
            .padding(top = 32.dp, bottom = 16.dp),
    ) {
        if (settled) {
            AuraAboutArtistCard(song, onOpenArtist)
            AuraSongCreditsCards(song)
        }
    }
}

/** How long the footer stays on screen before its cards ask anything (chosen, not measured: longer than a fling passing by). */
private const val LYRICS_FOOTER_SETTLE_MS = 400L

/** The cards' surface: the player's own card shape, a faint fill and the hairline. */
private fun Modifier.auraInfoCard(): Modifier = fillMaxWidth()
    .clip(AuraShapes.Card)
    .background(AuraPalette.OnGround.copy(alpha = 0.06f))
    .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Card)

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
    // Owner 2026-12-03: the bio offered in the app's language, as on the artist page.
    val aboutTranslation = rememberAboutTranslation(about?.plainText, about?.webBio?.language)
    val spotifyListeners = rememberPlayerArtistListeners(artistId, page?.artist?.title, enabled = showMonthlyListeners)
    val monthly = when {
        !showMonthlyListeners -> null
        spotifyListeners != null -> stringResource(
            R.string.artist_spotify_monthly_listeners,
            SpotifyArtistInfo.formatListeners(spotifyListeners, LocalConfiguration.current.locales[0]),
        )
        else -> iad1tya.echo.music.utils.ArtistMonthlyListeners.headerCount(page)?.let { stringResource(R.string.artist_monthly_listeners, it) }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .auraInfoCard()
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
                text = aboutTranslation.text ?: about.plainText,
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
            AboutTranslationLine(aboutTranslation)
        }
    }
}

/** The bio's first lines (owner: «2-3 líneas»); the artist page has the whole of it. */
private const val ABOUT_ARTIST_BIO_LINES = 3

/**
 * Spotify's monthly listeners of the artist: the artist page's own read ([SpotifyArtistInfo.fetch]), asked with the name YouTube
 * Music's page gives, as the artist page does; never while the owner hides the listeners. An artist page already opened this session
 * answers from its cache ([ArtistViewModel.spotifyInfoCache], read only: that cache stays the page's, filled only by the pages
 * opened); what the card asks is kept in [PlayerArtistListeners], the count alone, for the last artists played.
 */
@Composable
private fun rememberPlayerArtistListeners(artistId: String, pageName: String?, enabled: Boolean): Long? {
    val context = LocalContext.current
    var known by remember(artistId) { mutableStateOf(PlayerArtistListeners.known(artistId)) }
    val name = pageName?.trim().orEmpty()
    LaunchedEffect(artistId, name, enabled) {
        if (!enabled || name.isEmpty() || known != null) return@LaunchedEffect
        val outcome = playerSpotifyOutcome(context.applicationContext, artistId, name)
        if (!outcome.failed) {
            val answer = PlayerArtistListeners.Known(outcome.info?.monthlyListeners)
            PlayerArtistListeners.put(artistId, answer)
            known = answer
        }
    }
    return known?.count
}

/**
 * Review fix (row 1043): the card's one read of the artist's Spotify page, shared by its monthly listeners and its bio
 * ([iad1tya.echo.music.ui.tv.rememberTvArtistWebBio]) — the artist page's answer first, then an answer the card already got (kept
 * for the last artists played), else one request ([AuraPlayerInfoRequests], which keeps no success).
 */
internal suspend fun playerSpotifyOutcome(appContext: android.content.Context, artistId: String, name: String): SpotifyArtistInfo.Outcome {
    ArtistViewModel.spotifyInfoCache[artistId]?.let { return it }
    playerSpotifyAnswers[artistId]?.let { return it }
    return AuraPlayerInfoRequests.shared.once("spotify:$artistId", failed = { it.failed }) { SpotifyArtistInfo.fetch(appContext, name) }
        .also { if (!it.failed) playerSpotifyAnswers[artistId] = it }
}

private val playerSpotifyAnswers = iad1tya.echo.music.utils.BoundedLru<String, SpotifyArtistInfo.Outcome>(20)

/** The monthly listeners the card asked Spotify for, the most recently played artists kept. */
private object PlayerArtistListeners {
    /** [count] null: Spotify answered it has no such artist, or no count. */
    class Known(val count: Long?)

    private const val CACHE_SIZE = 50
    private val cache = object : LinkedHashMap<String, Known>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Known>?): Boolean = size > CACHE_SIZE
    }

    /** This session's answer: the artist page's cache first (read only), then the card's own. Null when neither has asked. */
    fun known(artistId: String): Known? =
        ArtistViewModel.spotifyInfoCache[artistId]?.let { Known(it.info?.monthlyListeners) }
            ?: synchronized(cache) { cache[artistId] }

    fun put(artistId: String, known: Known) {
        synchronized(cache) { cache[artistId] = known }
    }
}

/**
 * «Créditos» (Apple Music's performers, writers and production, the song's «Información» sheet's own source and cache
 * [AppleMusicSongCredits], keyed by the same song id) and «Sobre el álbum»: the editor notes of the Apple album that song page
 * links ([AppleMusicSongCredits.Credits.albumUrl]; Apple's song pages carry no note of the song itself). Each card only when
 * Apple has something; nothing otherwise.
 */
@Composable
private fun AuraSongCreditsCards(meta: MediaMetadata) {
    // Owner 2026-12-03: Apple's role names and album notes in the app's language when Apple has them.
    val context = LocalContext.current
    val language = remember(context) { resolveAppLanguageTag(context) }
    // Drawn at once when this session already has the song's credits (no card popping in a frame late).
    var credits by remember(meta.id) { mutableStateOf(AppleMusicSongCredits.cached(meta.id)) }
    LaunchedEffect(meta.id) {
        if (credits != null) return@LaunchedEffect
        val title = meta.title
        val artist = meta.artists.firstOrNull()?.name
        if (title.isBlank() || artist.isNullOrBlank()) return@LaunchedEffect
        val duration = meta.duration.takeIf { it > 0 }
        // Owner 2026-12-04: the credits kept on the phone show at once; the request (at most once a day) brings them up to date, and a
        // failed or empty answer leaves them on screen.
        val disk = withContext(Dispatchers.IO) { CompletedDataStore.shared(context.noBackupFilesDir) }
        withContext(Dispatchers.IO) { AppleMusicSongCredits.kept(disk, meta.id, language) }?.let { credits = it }
        val live = AuraPlayerInfoRequests.shared.once("credits:${meta.id}", failed = { it == null }) {
            withContext(Dispatchers.IO) { AppleMusicSongCredits.fetch(meta.id, title, artist, duration, systemRegionCode(), language, disk) }
        }
        if (live != null && !(live.isEmpty && credits?.isEmpty == false)) credits = live
    }
    val albumUrl = credits?.albumUrl
    var notes by remember(albumUrl) { mutableStateOf(albumUrl?.let(AppleAlbumNotes::cached)) }
    LaunchedEffect(albumUrl) {
        val url = albumUrl ?: return@LaunchedEffect
        if (notes != null) return@LaunchedEffect
        // Owner 2026-12-04: the notes kept on the phone paint at once (as the credits); a failed or empty answer leaves them on screen.
        val disk = withContext(Dispatchers.IO) { CompletedDataStore.shared(context.noBackupFilesDir) }
        withContext(Dispatchers.IO) { AppleAlbumNotes.kept(url, language, disk) }?.let { notes = it }
        val live = AuraPlayerInfoRequests.shared.once("album-notes:$url", failed = { it == null }) {
            withContext(Dispatchers.IO) { AppleAlbumNotes.fetch(url, language, disk) }
        }
        if (live != null && !(live.first.isEmpty() && notes?.first?.isNotEmpty() == true)) notes = live
    }
    val notesTranslation = rememberAboutTranslation(notes?.first?.takeIf { it.isNotBlank() }, notes?.second)

    credits?.takeIf { !it.isEmpty }?.let { found ->
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .auraInfoCard()
                .padding(16.dp),
        ) {
            Text(
                text = stringResource(R.string.song_info_credits),
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            listOf(
                R.string.song_info_credits_performers to found.performers,
                R.string.song_info_credits_writers to found.writers,
                R.string.song_info_credits_production to found.production,
            ).forEach { (label, group) ->
                if (group.isNotEmpty()) {
                    Text(
                        text = stringResource(label),
                        style = AuraType.RowSubtitle,
                        color = AuraPalette.OnGroundMuted,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    group.forEach { credit ->
                        Text(
                            text = if (credit.roles.isEmpty()) credit.name else "${credit.name} · ${credit.roles.joinToString(", ")}",
                            style = AuraType.RowSubtitle,
                            color = AuraPalette.OnGround,
                        )
                    }
                }
            }
            Text(
                text = stringResource(R.string.song_info_credits_source),
                style = AuraType.NavLabel,
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }

    notes?.first?.takeIf { it.isNotBlank() }?.let { original ->
        val text = notesTranslation.text ?: original
        var expanded by remember(albumUrl) { mutableStateOf(false) }
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .auraInfoCard()
                .clickable(role = Role.Button) {
                    ActionLog.tap(ActionId.PLR_INFO_ALBUM_NOTES)
                    expanded = !expanded
                }
                .padding(16.dp),
        ) {
            Text(
                text = stringResource(R.string.player_about_album),
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = text,
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGround,
                maxLines = if (expanded) Int.MAX_VALUE else ALBUM_NOTES_FOLDED_LINES,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.album_description_source_apple),
                style = AuraType.NavLabel,
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            AboutTranslationLine(notesTranslation)
        }
    }
}

/** Folded, the notes' first lines; a tap unfolds the whole text (nothing of it is lost). */
private const val ALBUM_NOTES_FOLDED_LINES = 4

/**
 * Apple's editor notes of an album page, by its URL, for the session (the most recently asked kept): «no notes» is an answer and
 * kept; a page that did not answer is asked again next time. One request (~50 KB compressed) per album. Never throws.
 * Owner 2026-12-03: each answer is (notes, the page's language). The page is asked in the app's language first (`?l=`); when Apple
 * has no notes in it (it never fills them with English), its English page — whose notes the card offers translated.
 */
private object AppleAlbumNotes {
    private const val CACHE_SIZE = 50
    private val cache = object : LinkedHashMap<String, Pair<String, String?>>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<String, String?>>?): Boolean = size > CACHE_SIZE
    }

    /** The notes already answered ("" = the album has none) and their language, or null when not asked yet. */
    fun cached(albumUrl: String): Pair<String, String?>? = synchronized(cache) { cache[albumUrl] }

    /**
     * The notes ("" when the album has none) and their language; null when the page did not answer. Owner 2026-12-04: the notes the
     * album page or this card kept on the phone ([AppleMusicAlbumPage.keptNotes], by Apple album and language) are given without a
     * request when read less than a day ago; older ones only paint ([kept]). The pages read are kept there too. File I/O.
     */
    suspend fun fetch(albumUrl: String, language: String, disk: CompletedDataStore): Pair<String, String?>? {
        cached(albumUrl)?.let { return it }
        val appleId = AppleInfoDisk.appleIdOf(albumUrl)
        val now = System.currentTimeMillis()
        val keptNative = appleId?.let { AppleMusicAlbumPage.keptNotes(disk, it, language) }?.takeIf { it.fresh(now) }
        val keptEnglish = appleId?.let { AppleMusicAlbumPage.keptNotes(disk, it, "en-US") }?.takeIf { it.fresh(now) }
        // Final without a request: notes in the app's language, or none in it and the English step settled (kept, or the page is English).
        val englishSettled = keptEnglish != null || InfoLanguage.same(keptNative?.value?.language, "en")
        if (keptNative != null && (keptNative.value.notes.isNotEmpty() || englishSettled)) {
            val answer = keptNative.value.notes.takeIf { it.isNotEmpty() }?.let { it to keptNative.value.language }
                ?: keptEnglish?.value?.takeIf { it.notes.isNotEmpty() }?.let { it.notes to it.language }
                ?: ("" to keptNative.value.language)
            synchronized(cache) { cache[albumUrl] = answer }
            return answer
        }
        // A page in the app's language read less than a day ago without notes is not asked again: straight to the English step.
        val native = if (keptNative != null) {
            AppleMusicAlbumPage.PageData(null, AppleMusicAlbumPage.AudioBadges.NONE, keptNative.value.language)
        } else {
            val parsed = AppleMusicAlbumPage.parseAlbumPage(AppleMusicAlbumPage.getText(albumUrl, mapOf("l" to language)) ?: return null)
            if (appleId != null && parsed != null) AppleMusicAlbumPage.keepNotes(disk, appleId, language, parsed)
            parsed
        }
        // Review fix (rule 7): the English page only when the page in the app's language answered without notes and is not English
        // itself — at most one more album page, once per album and session (this cache).
        val nativeLanguage = native?.language
        val notes = native?.notes?.let { it to nativeLanguage }
            ?: if (nativeLanguage != null && !InfoLanguage.same(nativeLanguage, "en")) {
                val html = AppleMusicAlbumPage.getText(albumUrl, mapOf("l" to "en-US")) ?: return null
                val page = AppleMusicAlbumPage.parseAlbumPage(html)
                if (appleId != null && page != null) AppleMusicAlbumPage.keepNotes(disk, appleId, "en-US", page)
                page?.notes.orEmpty() to page?.language
            } else {
                "" to nativeLanguage
            }
        // Review fix: an answer with no notes never replaces the notes kept — for the session too (the card stays on a reopening).
        val answer = notes.takeIf { it.first.isNotEmpty() } ?: kept(albumUrl, language, disk) ?: notes
        synchronized(cache) { cache[albumUrl] = answer }
        return answer
    }

    /** Owner 2026-12-04: the notes kept on the phone for the album at [albumUrl] (fresh or not; the app's language first), only to paint. */
    fun kept(albumUrl: String, language: String, disk: CompletedDataStore): Pair<String, String?>? {
        val appleId = AppleInfoDisk.appleIdOf(albumUrl) ?: return null
        return listOf(language, "en-US").firstNotNullOfOrNull { lang ->
            AppleMusicAlbumPage.keptNotes(disk, appleId, lang)?.value?.takeIf { it.notes.isNotEmpty() }?.let { it.notes to it.language }
        }
    }
}
