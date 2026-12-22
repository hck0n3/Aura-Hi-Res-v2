

package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.AlbumPage
import iad1tya.echo.music.cloud.CloudStreamingLink
import iad1tya.echo.music.cloud.isCloudSongId
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.releaseradar.ReleaseRadarMatching
import iad1tya.echo.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.ui.newui.isArtistGuestSectionTitle
import iad1tya.echo.music.utils.ArtistPageCache
import iad1tya.echo.music.utils.RelatedRelevance
import iad1tya.echo.music.reco.FootStyleFit
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import iad1tya.echo.music.models.toMediaMetadata
import com.music.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_ATV
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import iad1tya.echo.music.utils.Wikipedia
import iad1tya.echo.music.utils.AppleMusicAlbumPage
import iad1tya.echo.music.utils.AlbumDescriptionMemo
import iad1tya.echo.music.utils.AlbumDescriptionMemoStore
import iad1tya.echo.music.utils.AlbumCriticMemo
import iad1tya.echo.music.utils.AlbumCriticMemoStore
import iad1tya.echo.music.utils.AlbumCriticReview
import iad1tya.echo.music.utils.InfoLanguage
import iad1tya.echo.music.utils.InfoSourceOrder
import iad1tya.echo.music.utils.resolveAppLanguageTag
import iad1tya.echo.music.utils.systemRegionCode
import iad1tya.echo.music.utils.wikipediaArticleUrl
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class AlbumViewModel
@Inject
constructor(
    // `private val` (not a bare constructor param) because the fetch now lives in the retryable
    // [load], and a constructor parameter is only in scope for property initializers / init blocks.
    private val database: MusicDatabase,
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val albumId = savedStateHandle.get<String>("albumId")!!
    /** Row 1039 (review 5): this page was opened as itself (another version picked in «Otras versiones»): never swapped. */
    private val asIs = savedStateHandle.get<String>("asIs") == "true"
    val playlistId = MutableStateFlow("")
    val albumWithSongs =
        database
            .albumWithSongs(albumId)
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** `release_radar.type` of this album, so the page says Sencillo/EP/Álbum like its Novedades card. */
    val radarType =
        database
            .releaseRadarTypeForAlbum(albumId)
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** Row 726: the type YouTube's own album header gives (`ReleaseRadarMatching.youTubeHeaderType`), null if unknown. */
    val youTubeType = MutableStateFlow<String?>(null)
    /** Row 1070: the album as YouTube's first answer gives it (title, artists, year, cover), while its songs are still being read. */
    val headerPreview = MutableStateFlow<AlbumItem?>(null)
    var otherVersions = MutableStateFlow<List<AlbumItem>>(emptyList())
    var releasesForYou = MutableStateFlow<List<AlbumItem>>(emptyList())
    var moreFromArtist = MutableStateFlow<List<AlbumItem>>(emptyList())
    /** Owner 2026-12-03: whose releases «Más de este artista» shows and where its «Ver todo» goes; null until the artist page is read. */
    val moreFromArtistLink = MutableStateFlow<MoreFromArtistLink?>(null)
    var youMightAlsoLike = MutableStateFlow<List<YTItem>>(emptyList())
    var appearsOn = MutableStateFlow<List<PlaylistItem>>(emptyList())
    var description = MutableStateFlow<String?>(null)
    var descriptionRuns = MutableStateFlow<List<com.music.innertube.models.Run>?>(null)

    /** Owner 2026-12-03: what Apple Music says about this album ([AppleMusicAlbumPage]); null until it answers, or when Apple has no such album. */
    val appleInfo = MutableStateFlow<AppleMusicAlbumPage.Info?>(null)
    /** The text the Apple step of «Acerca de» gave in this visit (the album page's notes). */
    private val appleDescriptionText = MutableStateFlow<String?>(null)
    /** The text saved by an earlier visit that its record says is Apple's ([AlbumDescriptionMemo.fromApple]). */
    private val storedAppleText = MutableStateFlow<String?>(null)
    /** «Fuente: Apple Music» under «Acerca de»: the text shown is Apple's — given in this visit, or stored by an earlier one. */
    val descriptionFromApple: StateFlow<Boolean> =
        combine(description, descriptionRuns, appleInfo, appleDescriptionText, storedAppleText) { text, runs, info, appleText, stored ->
            runs.isNullOrEmpty() && text != null &&
                (text == appleText || text == stored || AppleMusicAlbumPage.isSameText(text, info?.notes))
        }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    /** Row 1040: a Wikipedia text of «Acerca de» (given in this visit or stored by an earlier one) and its article's page. */
    private val wikipediaText = MutableStateFlow<Pair<String, String>?>(null)
    /** «Fuente: Wikipedia (CC BY-SA)» under «Acerca de», opening this page: null unless the text shown is that Wikipedia text. */
    val descriptionWikipediaUrl: StateFlow<String?> =
        combine(description, descriptionRuns, wikipediaText) { text, runs, wiki ->
            wiki?.second?.takeIf { runs.isNullOrEmpty() && text != null && text == wiki.first }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** Row 1040: «Lo que dijo la crítica» — what Wikipedia's article quotes of the critics; null until read, or when it has nothing. */
    val criticReview = MutableStateFlow<AlbumCriticReview?>(null)
    private var criticJob: Job? = null
    /**
     * Owner 2026-12-03 (information in the app's language): the language [description] is written in — Wikipedia's edition or Apple's
     * page — or null when unknown (YouTube Music's own text, an older saved one, the token API's): the screen's translation detects it.
     */
    val descriptionLanguage = MutableStateFlow<String?>(null)
    private var appleJob: Deferred<AppleMusicAlbumPage.Info?>? = null
    /** Whether this visit's Apple request found the album (a copy painted from the phone is no answer: a Retry still asks). */
    @Volatile private var appleFound = false

    // Terminal-failure flag: true once the album fetch stops without having succeeded. The screen uses it
    // to stop the endless spinner and offer Retry, mirroring ArtistItemsViewModel.hasFailed. Irrelevant
    // while Room already has the album — the screen only consults it when there is nothing to render, and
    // it checks [notFound] FIRST because a deleted album is not a connection problem.
    private val _hasFailed = MutableStateFlow(false)
    val hasFailed: StateFlow<Boolean> = _hasFailed

    // Terminal NOT_FOUND: the album does not exist on YouTube any more (and its cached copy was deleted).
    // Distinct from [hasFailed], which means "couldn't reach it" — a connection error with a Retry button
    // is a lie here, because retrying can never succeed. The screen shows a plain "not available" message.
    private val _notFound = MutableStateFlow(false)
    val notFound: StateFlow<Boolean> = _notFound

    private var loadJob: Job? = null

    /**
     * Row 1039 (review 3, owner: «Lauren Daigle» must open the real album on the first tap): the album to show instead of this one —
     * the better edition ([AlbumEditions]) of an album that fails the quality check (Lauren Daigle's 8-clip bundle); the screen opens it
     * in this page's place. Null otherwise, and for an album opened as itself from «Otras versiones» ([asIs]).
     */
    val betterEdition = MutableStateFlow<AlbumItem?>(null)

    /** While that edition is looked for the page stays loading — at most [BETTER_EDITION_WAIT_MS], then it shows this album. */
    val lookingForBetterEdition = MutableStateFlow(false)

    /**
     * Row 1262: the full edition found after the page already showed this album (past [BETTER_EDITION_WAIT_MS], or a second look) and
     * its song count — the page offers it («Hay una edición completa (N canciones) · Abrir») instead of only remembering it.
     */
    val lateEdition = MutableStateFlow<Pair<AlbumItem, Int>?>(null)

    /** Row 1262: this page opened in place of that album (its bundle of clips) — it says so once, with the way to open that one as itself. */
    val openedInsteadOf = MutableStateFlow(if (asIs) null else AlbumEditions.takeSwap(albumId))

    // Row 1262: the «Otras versiones» YouTube's answer (or this session's copy of it) gave, null until one came — the look's cheapest
    // candidates, also for the look made from the songs on the phone before YouTube answers.
    private val versionsAnswer = MutableStateFlow<List<AlbumItem>?>(null)

    // Row 1222 (fourth review): the album artist's page this load showed (artist id, page as YouTube sent it), for the look's proof.
    private val shownArtistPage = MutableStateFlow<Pair<String, com.music.innertube.pages.ArtistPage>?>(null)

    /**
     * Row 1039 (review 3): when [current] (its songs: [songs], (seconds, title)) is an album of clips ([looksLikeClipBundle], review 4:
     * not any album failing the median check — punk, classical sets, a reprise are not looked at), looks for its better edition —
     * [ArtistItemsViewModel.betterEditionAnswer]'s rules: the same release, complete, at least as many songs — and records it. One
     * search and at most [BETTER_EDITION_READS] album reads. Review 4: the look goes on after the page shows (found then, only the
     * tiles take it); only a definite answer ends the album's looks for the session — leaving the page, a cut or no network leave
     * it to the next open ([AlbumEditions.startLook] / [AlbumEditions.endLook]). Review 6: a [retry] (the second look of one load)
     * comes after the page showed this album: it never brings the loading state back (review 7: and, like a late answer of the first
     * look, an edition it finds is only remembered for the next tap — the page on screen is never replaced).
     *
     * Row 1262 (owner, third report: «quiero una solución general»): also a cut edition ([ArtistItemsViewModel.truncatedEdition]);
     * the candidates cheapest first and the general rule that needs no iTunes proof ([FullEdition]); a late answer is offered on the
     * page ([lateEdition]), still never swapped; the answer kept on the phone ([FullEdition.write]); one `EDITION` line per look.
     */
    private fun lookForBetterEdition(
        current: AlbumItem,
        songs: List<Pair<Int, String>>,
        retry: Boolean = false,
        typeText: String? = null,
    ): Boolean {
        val artist = current.artists?.firstOrNull()
        val channel = artist?.id
        // Row 1262: an edition with fewer than 60 % of the songs of its title's known iTunes floor (a cut upload) is looked at too —
        // review (H1): only one YouTube types as an album, never a Single or an EP, with at least [FullEdition.MIN_CUT_SONGS] songs.
        // Second review: a bundle of clips is looked at whatever YouTube types it (a TikTok bundle may be an «EP»): [FullEdition.confirms]
        // guards what replaces it.
        val truncated = !asIs && channel != null && FullEdition.mayBeCut(typeText, songs.size) &&
            ArtistItemsViewModel.truncatedEdition(current, songs.size, artist?.name.orEmpty(), channel)
        if (!truncated) {
            if (asIs || !looksLikeClipBundle(songs.map { it.first })) return false
        }
        val quality = ArtistItemsViewModel.qualityOf(songs)
        val artistId = artist?.id ?: return false.also { if (!retry) Timber.i("%s", FullEdition.skipLine(albumId, "no_artist_channel")) }
        if (!AlbumEditions.startLook(albumId, android.os.SystemClock.elapsedRealtime(), retry)) return false
        if (!retry) lookingForBetterEdition.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val shown = if (retry) null else launch {
                kotlinx.coroutines.delay(BETTER_EDITION_WAIT_MS)
                lookingForBetterEdition.value = false
            }
            var answered = false
            val look = FullEdition.Look(
                albumId, quality.clipBundle, songs.size, ArtistItemsViewModel.editionFloor(current, artist.name, artistId),
                android.os.SystemClock.elapsedRealtime(),
            )
            var result: Result<AlbumItem?>? = null
            var within = false
            var hitsSeen: List<Pair<AlbumItem, AlbumQuality?>> = emptyList()
            try {
                // Row 1222 (fourth review): the floor from any entry (search, library, player) — his iTunes catalogue read here, and the
                // proof of whose it is from his page: this session's, the one kept on the phone, or the one this load reads below.
                // Fifth review: all at the same time — the search and its reads (the floor is needed only to accept), the two stores, the
                // proof — so the answer comes within the page's wait (row 1039 review 3: the real album at the first tap). One later than
                // the wait is remembered for the next tap, as review 7 decided: the page on screen is never replaced.
                // Row 1262: its «Otras versiones» and its longest song's album first, the album search after; [BETTER_EDITION_READS]
                // reads for the session (the retries included); the answer kept on the phone ([FullEdition.restore]) asks nothing.
                val hits = async {
                    ArtistItemsViewModel.readEditionHits(
                        current, artist.name, artistId, FullEdition.budget(albumId), BETTER_EDITION_READS,
                        versions = kotlinx.coroutines.withTimeoutOrNull(VERSIONS_WAIT_MS) { versionsAnswer.first { it != null } }.orEmpty(),
                        songs = songs, look = look,
                    )
                }
                fun floor() = ArtistItemsViewModel.editionFloor(current, artist.name, artistId)
                val proof = async {
                    val artistPage = artistPageCache[artistId] ?: ArtistPageCache.load(context, artistId)
                        ?: kotlinx.coroutines.withTimeoutOrNull(BETTER_EDITION_WAIT_MS) {
                            shownArtistPage.first { it?.first == artistId }
                        }?.second
                    ArtistItemsViewModel.noteEditionProof(artistId, artistPage)
                }
                ArtistItemsViewModel.readEditionCatalogue(artist.name) { floor() != null }
                if (floor() == null) proof.await() else proof.cancel()
                val answer = ArtistItemsViewModel.answerEdition(hits.await(), quality, floor())
                    // Row 1262: or, without the iTunes proof, the general rule on the same hits ([FullEdition.accepts]).
                    .let { proven ->
                        FullEdition.answer(
                            proven, hits.await(), current, songs, ArtistChannels.of(artistId) + artistId, floor(), look.unanswered,
                            look.unread, FullEdition::readOf,
                        )
                    }
                hitsSeen = hits.await().getOrNull().orEmpty()
                result = answer
                within = !retry && lookingForBetterEdition.value
                answered = answer.isSuccess
                // Review (H1, H2): only what the album's tiles keep ([AlbumEditions.takes]) opens or is kept, and nothing for a cut edition
                // YouTube's answer calls a Single or an EP (second review: a bundle of clips is replaced whatever its type).
                val found = answer.getOrNull()?.takeIf {
                    AlbumEditions.takes(current, it) && !(truncated && FullEdition.singleOrEp(youTubeType.value))
                }
                if (found == null && answer.getOrNull() != null) result = Result.success(null) // the log says what the page did
                if (found != null) {
                    AlbumEditions.record(current, found)
                    if (lookingForBetterEdition.value) betterEdition.value = found
                    else lateEdition.value = found to (
                        FullEdition.readOf(found.browseId)?.songs?.size ?: ArtistItemsViewModel.knownAlbumQuality(found.browseId)?.songCount ?: 0
                    )
                }
                if (answered) {
                    FullEdition.write(
                        iad1tya.echo.music.utils.CompletedDataStore.shared(context.noBackupFilesDir), albumId, found, System.currentTimeMillis(),
                    )
                }
            } finally {
                shown?.cancel()
                AlbumEditions.endLook(albumId, answered, android.os.SystemClock.elapsedRealtime(), cutOff = !isActive)
                if (!retry) lookingForBetterEdition.value = false
                val judged = hitsSeen.count { FullEdition.readOf(it.first.browseId) != null }
                Timber.i("%s", FullEdition.lookLine(look, hitsSeen.size, judged, result, android.os.SystemClock.elapsedRealtime(), within))
            }
        }
        return true
    }

    // Ronda 6 (dueño): "cuesta que muestre el contenido" al entrar a un álbum. Álbum era la única de
    // las tres pantallas (Artista y Playlist ya lo hacían) sin ningún caché de sesión — sus secciones
    // relacionadas (otherVersions/releasesForYou/moreFromArtist/appearsOn/youMightAlsoLike) arrancaban
    // vacías en cada ViewModel nuevo aunque el usuario ya hubiera visto ese álbum minutos antes. Mismo
    // patrón que ArtistViewModel.pageCache: en memoria, por proceso, solo pinta instantáneo una
    // REVISITA dentro de la misma sesión — no acelera la primera vez que se ve un álbum nunca visto,
    // esa sigue siendo una espera de red real e irreducible.
    /** The album artist ([artistId], [artistName]) and their discography shelf ([section], null = none, at [sectionIndex] of YouTube's sections). */
    data class MoreFromArtistLink(
        val artistId: String,
        val artistName: String,
        val sectionIndex: Int,
        val section: ArtistSection?,
    )

    /** What the end of the album page shows of its first artist [firstArtistId]: «Más de», «Aparece en» and «Quizá te guste». */
    private suspend fun loadArtistShelves(
        firstArtistId: String,
        thisAlbum: AlbumItem,
        pageSongs: List<RelatedRelevance.PageSong>,
        albumArtists: List<com.music.innertube.models.Artist>,
        singleArtist: Boolean,
        /** Titles «Más de» must not repeat besides this edition: an album of the cloud, which may carry no year. */
        withoutTitle: String? = null,
    ) {
        // Row 1717 (owner 2026-12-20; chose «Álbum: "Aparece en" filtrado»): the album's artists and style judge
        // its «Aparece en», worked out once (the stored songs when the page came without them).
        val songs = pageSongs.ifEmpty {
            database.albumWithSongs(albumId).first()?.songs.orEmpty().map { song ->
                RelatedRelevance.PageSong(song.id, song.artists.map { a -> com.music.innertube.models.Artist(a.name, a.id) }, song.title)
            }
        }
        val anchors = RelatedRelevance.anchorsOf(songs + RelatedRelevance.PageSong("", albumArtists))
        val profile = FootStyleFit.profileOf(context, songs.map { song -> FootStyleFit.entryOf(song) })
        fun show(artistPage: com.music.innertube.pages.ArtistPage) {
            shownArtistPage.value = firstArtistId to artistPage
            moreFromArtist.value = AlbumMoreFromArtist.releases(
                sections = artistPage.sections,
                artistId = firstArtistId,
                currentId = albumId,
                current = thisAlbum,
                isGuestSection = ::isArtistGuestSectionTitle,
                better = AlbumEditions.all.value,
            ).filterNot { release -> withoutTitle != null && RelatedRelevance.fold(release.title) == RelatedRelevance.fold(withoutTitle) }
            val discography = AlbumMoreFromArtist.discographySection(artistPage.sections, ::isArtistGuestSectionTitle)
            moreFromArtistLink.value = MoreFromArtistLink(
                artistId = firstArtistId,
                artistName = artistPage.artist.title,
                sectionIndex = discography?.index ?: -1,
                section = discography?.value,
            )
            appearsOn.value = artistPage.sections.asSequence()
                .flatMap { section -> section.items }
                .filterIsInstance<PlaylistItem>()
                .distinctBy { playlist -> playlist.id }
                .filter { playlist -> FootStyleFit.appearsOnKeeps(playlist, anchors, profile) }
                .take(12)
                .toList()
            val similar = artistPage.sections.asSequence()
                .filter { section -> isSimilarArtistSection(section.title) }
                .flatMap { section -> section.items }
                .distinctBy { item -> item.id }
                .take(12)
                .toList()
            youMightAlsoLike.value = similar.ifEmpty {
                artistPage.sections.asSequence()
                    .flatMap { section -> section.items }
                    .filterIsInstance<ArtistItem>()
                    .distinctBy { artist -> artist.id }
                    .take(12)
                    .toList()
            }
            if (singleArtist) {
                val artistEntity = database.getArtistById(firstArtistId)
                if (artistEntity?.thumbnailUrl == null) {
                    database.query {
                        getArtistById(firstArtistId)?.let { currentArtist ->
                            update(currentArtist, artistPage)
                        }
                    }
                }
            }
            relatedArtistCache[albumId] = RelatedArtistData(
                moreFromArtist = moreFromArtist.value,
                moreFromArtistLink = moreFromArtistLink.value,
                appearsOn = appearsOn.value,
                youMightAlsoLike = youMightAlsoLike.value,
            )
        }
        // Owner 2026-12-03: a page read live this session costs no request. Otherwise the copy the artist
        // page kept on disk (ArtistPageCache, up to 30 days old) only paints at once, and the live page is
        // read from YouTube, once per artist and session, and replaces it.
        val live = artistPageCache[firstArtistId]
        if (live != null) {
            show(live)
        } else {
            ArtistPageCache.load(context, firstArtistId)?.let { show(it) }
            YouTube.artist(firstArtistId).onSuccess { artistPage ->
                artistPageCache[firstArtistId] = artistPage
                show(artistPage)
            }
        }
    }

    /**
     * Owner 2026-12-22 («las sugerencias las quiero como lo que hace Aura cuando uno explora en el artista, EP, álbum»): an album of the
     * cloud ends with the same shelves, about the same artist on YouTube Music. Nothing when there is none of that name or no network.
     */
    private suspend fun loadCloudShelves(album: iad1tya.echo.music.db.entities.Album) {
        val songs = database.albumWithSongs(albumId).first()?.songs.orEmpty()
        if (songs.none { it.id.isCloudSongId() }) return
        val name = (album.artists.singleOrNull() ?: songs.firstOrNull()?.artists?.firstOrNull())?.name ?: return
        val artistId = CloudStreamingLink.artistId(name) ?: return
        val artist = com.music.innertube.models.Artist(name, artistId)
        loadArtistShelves(
            firstArtistId = artistId,
            thisAlbum = AlbumItem(
                browseId = albumId, playlistId = "", title = album.album.title, artists = listOf(artist), year = album.album.year,
                thumbnail = album.album.thumbnailUrl.orEmpty(),
            ),
            pageSongs = songs.map { song ->
                RelatedRelevance.PageSong(song.id, song.artists.map { a -> com.music.innertube.models.Artist(a.name, a.id) }, song.title)
            },
            albumArtists = listOf(artist),
            singleArtist = false,
            withoutTitle = album.album.title,
        )
    }

    private data class RelatedArtistData(
        val moreFromArtist: List<AlbumItem>,
        val moreFromArtistLink: MoreFromArtistLink?,
        val appearsOn: List<PlaylistItem>,
        val youMightAlsoLike: List<YTItem>,
    )

    companion object {
        private val albumPageCache = java.util.concurrent.ConcurrentHashMap<String, AlbumPage>()
        /** A video row's official-audio twin found this session (upgradeVideoTracksToAudio). */
        private val albumAudioTwins = java.util.concurrent.ConcurrentHashMap<String, com.music.innertube.models.SongItem>()
        /** Video rows already searched this session without an official twin: not searched again on the next visit. */
        private val albumTwinMisses: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
        private const val MAX_TWIN_LOOKUPS = 30
        private val relatedArtistCache = java.util.concurrent.ConcurrentHashMap<String, RelatedArtistData>()
        /** The album artist's page read LIVE from YouTube by an album visit this session, by artist id: another album of theirs asks for nothing. */
        private val artistPageCache = java.util.concurrent.ConcurrentHashMap<String, com.music.innertube.pages.ArtistPage>()

        /** Row 1039 (review 3): how long the page stays loading while a failing album's better edition is looked for. */
        private const val BETTER_EDITION_WAIT_MS = 6_000L

        /** Row 1719 (owner 2026-12-20, «Límite con red mala»): the most one attempt of the album read may take. */
        private const val ALBUM_ATTEMPT_TIMEOUT_MS = 20_000L

        // Row 1262: how long a look waits for YouTube's «Otras versiones» before it goes on without them (a load that never answers).
        private const val VERSIONS_WAIT_MS = 15_000L

        /** Row 1039 (review 3): the album reads that look may make (the search's first three hits). */
        private const val BETTER_EDITION_READS = 3

        /** Memory pressure (`App.onTrimMemory`): the three only speed up the next visit; an open album keeps what it already shows. */
        fun trimMemory() {
            albumPageCache.clear()
            relatedArtistCache.clear()
            artistPageCache.clear()
        }
    }

    init {
        load()
    }

    fun load() {
        _hasFailed.value = false
        _notFound.value = false
        // Owner 2026-12-04: what Apple said about this album, kept on the phone, paints at once — before and whatever YouTube answers.
        if (appleInfo.value == null) {
            viewModelScope.launch(Dispatchers.IO) {
                val disk = iad1tya.echo.music.utils.CompletedDataStore.shared(context.noBackupFilesDir)
                val kept = AppleMusicAlbumPage.kept(disk, albumId, resolveAppLanguageTag(context))
                if (kept != null) appleInfo.compareAndSet(null, kept)
            }
        }
        // Supersede any in-flight load, so a second Retry tap can't race the first one's terminal write.
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            // Row 1262: and one found on an earlier day, kept on the phone (a recent «none» is not asked again either).
            if (!asIs && albumId !in AlbumEditions.all.value) {
                withContext(Dispatchers.IO) {
                    FullEdition.restore(
                        iad1tya.echo.music.utils.CompletedDataStore.shared(context.noBackupFilesDir), albumId,
                        System.currentTimeMillis(), android.os.SystemClock.elapsedRealtime(),
                    )
                }
            }
            // Row 1039 (review 3): a better edition this session already found opens at once, nothing of this one is read.
            AlbumEditions.all.value[albumId]?.takeUnless { asIs }?.let {
                betterEdition.value = it
                return@launch
            }
            val album = database.album(albumId).first()
            // Owner 2026-12-21 (the cloud's own player opens this page): an album of the phone's or the cloud's files is complete in the
            // library; YouTube has no such id, and its «not found» would delete the album below.
            if (album?.album?.isLocal == true) {
                relatedArtistCache[albumId]?.let { cached ->
                    moreFromArtist.value = cached.moreFromArtist
                    moreFromArtistLink.value = cached.moreFromArtistLink
                    appearsOn.value = cached.appearsOn
                    youMightAlsoLike.value = cached.youMightAlsoLike
                } ?: withContext(Dispatchers.IO) { loadCloudShelves(album) }
                return@launch
            }
            val cachedSongCount = database.albumWithSongs(albumId).first()?.songs?.size ?: 0
            // A COUNT comparison against the album's own recorded songCount, not a bare "do we have
            // ANY songs" boolean: a single song can already be cached for this album from an
            // unrelated context (e.g. Novedades/new-release radar surfacing just its lead single)
            // while the rest of the tracklist was never fetched. The old boolean read that as "fully
            // cached" and the full fetch never ran again — the player queue then had just that one
            // song, looked "exhausted" the instant it ended, and handed the album off to radio
            // (unrelated artists) mid-album (owner report). `album.album.songCount` is trustworthy
            // once set by a real withSongs=true fetch (see DatabaseDao.update's matching fix, which
            // stopped a withSongs=false revisit from silently zeroing it back out); a brand-new
            // album (no row yet, `album == null`) still always fetches the full song list, same as
            // before.
            val hasSongs = album != null &&
                album.album.songCount > 0 &&
                cachedSongCount >= album.album.songCount
            // Row 1039 (review 3): the songs kept on the phone are judged at once, before YouTube answers.
            val storedArtist = album?.artists?.firstOrNull()
            // Review 5: a look from the phone's songs lets YouTube's answer below look once more in this load, whatever its wait.
            var lookedFromPhone = false
            if (album != null && hasSongs && storedArtist != null) {
                val stored = AlbumItem(
                    browseId = albumId,
                    playlistId = album.album.playlistId.orEmpty(),
                    title = album.album.title,
                    artists = listOf(com.music.innertube.models.Artist(storedArtist.name, storedArtist.id)),
                    year = album.album.year,
                    thumbnail = album.album.thumbnailUrl.orEmpty(),
                )
                val songs = database.albumWithSongs(albumId).first()?.songs.orEmpty()
                lookedFromPhone = lookForBetterEdition(stored, songs.map { song -> song.song.duration to song.song.title })
            }

            // Paint instantly from this session's cache while the network refresh below still runs.
            albumPageCache[albumId]?.let { cached ->
                playlistId.value = cached.album.playlistId
                youTubeType.value = ReleaseRadarMatching.youTubeHeaderType(cached.typeText)
                otherVersions.value = cached.otherVersions
                versionsAnswer.value = cached.otherVersions
                releasesForYou.value = RelatedRelevance.ownArtistReleases(cached.releasesForYou, cached.album.artists)
                if (description.value == null) description.value = cached.description
                if (descriptionRuns.value == null) descriptionRuns.value = cached.descriptionRuns
                if (!hasSongs && cached.songs.isNotEmpty()) {
                    database.transaction {
                        if (album == null) insert(cached) else update(album.album, cached, album.artists)
                    }
                }
            }
            relatedArtistCache[albumId]?.let { cached ->
                moreFromArtist.value = cached.moreFromArtist
                moreFromArtistLink.value = cached.moreFromArtistLink
                appearsOn.value = cached.appearsOn
                youMightAlsoLike.value = cached.youMightAlsoLike
            }

            val memo = withContext(Dispatchers.IO) { AlbumDescriptionMemoStore.get(context, albumId) }
            if (album?.description != null) {
                description.value = album.description
                descriptionLanguage.value = memo?.language
                if (memo?.fromApple == true) storedAppleText.value = album.description
                val stored = album.description
                val edition = memo?.language
                val article = memo?.wikiArticle?.takeIf { it.isNotEmpty() }
                if (stored != null && edition != null && article != null) wikipediaText.value = stored to wikipediaArticleUrl(edition, article)
            }
            // Retry a transient/throttled cold first fetch (YouTube throttles or cancels the very first
            // network call), mirroring ArtistViewModel. Without this, a throttled cold entry showed an
            // empty album until the user backed out and re-entered ("needs multiple entries to show
            // content"). Room already persists the song list; the only gap was this single un-retried fetch.
            var attempt = 0
            var loaded = false
            // Distinct from [loaded]: a terminal NOT_FOUND also stops the loop, but it is NOT a success.
            var succeeded = false
            // Row 1719 (owner 2026-12-20): ALBUM_LOAD timing, from this load's start; the header is handed over only before a second
            // (`VL…`) request, so its time says how many album requests the songs took (a continuation page is not counted).
            val loadStart = android.os.SystemClock.elapsedRealtime()
            var headerMs = -1L
            var songsMs = -1L
            var lookedAtAnswer = false
            // `isActive` in the condition: YouTube.album is runCatching{}-wrapped, so a CANCELLED job gets
            // a plain failure back instead of unwinding and would otherwise burn its remaining attempts.
            while (!loaded && attempt < 3 && isActive) {
            headerMs = -1L
            // Row 1719: a total limit per attempt (a bad network kept the skeleton for minutes); running out is a failed attempt, so
            // the next one or «Reintentar» follows. A cancelled load still unwinds (withTimeoutOrNull rethrows any other cancellation).
            (
                kotlinx.coroutines.withTimeoutOrNull(ALBUM_ATTEMPT_TIMEOUT_MS) {
                    withContext(Dispatchers.IO) {
                        YouTube.album(albumId, withSongs = !hasSongs, onHeader = {
                            headerPreview.value = it
                            headerMs = android.os.SystemClock.elapsedRealtime() - loadStart
                        })
                    }
                } ?: Result.failure(java.util.concurrent.TimeoutException("album attempt timed out"))
            )
                .onSuccess {
                    songsMs = android.os.SystemClock.elapsedRealtime() - loadStart
                    loaded = true
                    succeeded = true
                    playlistId.value = it.album.playlistId
                    youTubeType.value = ReleaseRadarMatching.youTubeHeaderType(it.typeText)
                    otherVersions.value = it.otherVersions
                    versionsAnswer.value = it.otherVersions
                    // Row 1205: YouTube's «Releases for you» is new music for the account, not about this album: only its artists' releases.
                    releasesForYou.value = RelatedRelevance.ownArtistReleases(it.releasesForYou, it.album.artists)
                    if (it.description != null) {
                        description.value = it.description
                        descriptionLanguage.value = null
                    }
                    descriptionRuns.value = it.descriptionRuns
                    // Row 1039 (review 3): judged before it is shown (the page waits while its better edition is looked for).
                    lookedAtAnswer = lookForBetterEdition(
                        it.album,
                        it.songs.map { song -> (song.duration ?: 0) to song.title }.ifEmpty {
                            database.albumWithSongs(albumId).first()?.songs?.map { song -> song.song.duration to song.song.title }.orEmpty()
                        },
                        retry = lookedFromPhone,
                        typeText = it.typeText,
                    )
                    database.transaction {
                        if (album == null) {
                            insert(it)
                        } else {
                            update(album.album, it, album.artists)
                        }
                    }
                    albumPageCache[albumId] = it
                    // Owner 2026-12-15: the tracks YouTube Music greys out for this country are hidden from the first visit.
                    iad1tya.echo.music.utils.UnavailableSongs.learnFrom(it.songs)
                    upgradeVideoTracksToAudio(it)
                    val apple = appleAlbumAsync(it, album)

                    val albumArtists = it.album.artists
                    val firstArtistId = albumArtists?.firstOrNull()?.id
                    val singleArtist = albumArtists?.size == 1
                    if (firstArtistId != null) {
                        val thisAlbum = it.album
                        val pageSongs = it.songs
                        viewModelScope.launch(Dispatchers.IO) {
                            loadArtistShelves(firstArtistId, thisAlbum, pageSongs.map { song -> RelatedRelevance.PageSong(song.id, song.artists, song.title) }, albumArtists.orEmpty(), singleArtist)
                        }
                    }
                    
                    // Owner 2026-12-03 (information in the app's language): a description an earlier visit saved is looked up again
                    // once for the app's language when it is not in it (or its language is unknown) and YouTube Music sends none.
                    val storedOnly = it.description == null && description.value != null
                    // Review fix (rule 7): an album no source had a text for is not looked up again on every visit.
                    val today = System.currentTimeMillis() / 86_400_000L
                    if (descriptionRuns.value == null &&
                        (
                            (description.value == null && AlbumDescriptionMemo.lookUpMissing(memo, resolveAppLanguageTag(context), today)) ||
                                (storedOnly && AlbumDescriptionMemo.needsLookup(memo, resolveAppLanguageTag(context)))
                            )
                    ) {
                        viewModelScope.launch(Dispatchers.IO) {
                            val artistName = album?.artists?.firstOrNull()?.name 
                                ?: database.albumWithSongs(albumId).first()?.artists?.firstOrNull()?.name
                            val appLanguage = resolveAppLanguageTag(context)
                            val described = describeAlbum(it.album.title, artistName, apple, appLanguage)
                            val found = described.found
                            if (found != null) {
                                if (found.fromApple) appleDescriptionText.value = found.text
                                found.wikiArticle?.takeIf { article -> article.isNotEmpty() }?.let { article ->
                                    wikipediaText.value = found.text to wikipediaArticleUrl(found.language ?: "en", article)
                                }
                                description.value = found.text
                                descriptionLanguage.value = found.language
                                val currentAlbum = database.album(albumId).first()
                                if (currentAlbum != null) {
                                    database.query {
                                        update(currentAlbum.album.copy(description = found.text))
                                    }
                                }
                            }
                            // Remembered when something was found, or when every source answered (review fix: a 404 or an album Apple
                            // does not know is an answer; no network is not): a lookup that found nothing better keeps the saved text,
                            // or the album without one, and is not repeated for this app language ([AlbumDescriptionMemo]).
                            if (found != null || described.answered) {
                                AlbumDescriptionMemoStore.put(
                                    context,
                                    albumId,
                                    AlbumDescriptionMemo(
                                        language = found?.language ?: memo?.language?.takeIf { storedOnly },
                                        checkedFor = InfoLanguage.base(appLanguage) ?: appLanguage,
                                        fromApple = found?.fromApple ?: (storedOnly && memo?.fromApple == true),
                                        checkedDay = today,
                                        wikiArticle = if (found != null) found.wikiArticle.orEmpty() else if (storedOnly) memo?.wikiArticle else "",
                                    ),
                                )
                            }
                        }
                    } else if (storedOnly && descriptionRuns.value == null && memo != null && memo.wikiArticleUnknown) {
                        // Row 1040: a Wikipedia text saved before its article was kept finds its article once, for the credit line.
                        val stored = description.value
                        viewModelScope.launch(Dispatchers.IO) {
                            val edition = memo.language ?: return@launch
                            val artistName = album?.artists?.firstOrNull()?.name
                                ?: database.albumWithSongs(albumId).first()?.artists?.firstOrNull()?.name
                            val lookup = Wikipedia.albumInfo(it.album.title, artistName, edition)
                            val article = lookup.article
                            if (article != null && stored != null) wikipediaText.value = stored to wikipediaArticleUrl(edition, article)
                            if (article != null || lookup.answered) {
                                AlbumDescriptionMemoStore.put(context, albumId, memo.copy(wikiArticle = article.orEmpty()))
                            }
                        }
                    }
                }.onFailure { err ->
                    if (err.message?.contains("NOT_FOUND") == true) {
                        // Album is genuinely gone: terminal, so stop retrying and delete the cached copy.
                        // Flag it as NOT_FOUND rather than letting it fall through to the generic
                        // "check your connection" + Retry, which can never succeed for a deleted album.
                        loaded = true
                        _notFound.value = true
                        reportException(err)
                        // Row 1262: the full edition kept on the phone for the bundle that opened it is gone — from the next launch that
                        // bundle opens as itself again, and its look is asked again a day later.
                        openedInsteadOf.value?.let { bundleId ->
                            // Review (H6): and in this session too.
                            AlbumEditions.forget(bundleId)
                            withContext(Dispatchers.IO) {
                                FullEdition.write(
                                    iad1tya.echo.music.utils.CompletedDataStore.shared(context.noBackupFilesDir), bundleId, null,
                                    System.currentTimeMillis(),
                                )
                            }
                        }
                        val albumToDelete = album?.album
                        if (albumToDelete != null) {
                            database.query {
                                delete(albumToDelete)
                            }
                        }
                    } else if (attempt >= 2) {
                        // Generic/transient failure (throttle/cancel): report only after retries are
                        // exhausted, and crucially do NOT delete or blank the cached album — a cold
                        // throttled fetch must never wipe an album Room already has.
                        reportException(err)
                    }
                }
            if (!loaded) {
                attempt++
                if (attempt < 3) kotlinx.coroutines.delay(700L * attempt)
            }
            }
            // Row 1719: one line per album load, ids and numbers only (AGENTS.md rule 4); -1 = not reached.
            Timber.i(
                "ALBUM_LOAD id=%s cached=%b header=%d songs=%d requests=%d look=%b attempts=%d ok=%b",
                albumId, hasSongs, if (headerMs >= 0) headerMs else songsMs, songsMs,
                if (songsMs < 0) 0 else if (headerMs >= 0) 2 else 1, lookedAtAnswer, minOf(attempt + 1, 3), succeeded,
            )
            // `isActive`: a job superseded by a newer load() returns failure from the runCatching{} wrapper
            // instead of unwinding, and there is no suspension point before this write on the last attempt
            // — so a dead job could flip the screen to the error state while its replacement is running.
            if (isActive) {
                _hasFailed.value = !succeeded
                // Row 1262: no answer from YouTube — a look waiting for its «Otras versiones» goes on without them.
                if (versionsAnswer.value == null) versionsAnswer.value = emptyList()
            }
            youTubeType.value?.let { database.fillRadarReleaseType(albumId, it) }
            // One track is a single: the radar row (typed by Spotify or, YouTube-only, by its title) learns it.
            if (database.album(albumId).first()?.album?.songCount == 1) database.markRadarReleaseSingle(albumId)
        }
    }

    /**
     * The Apple Music album of this YouTube album, asked once per visit (a failed or empty answer is asked again on a Retry; the object
     * keeps a definitive answer for the session). Off the main thread; it never fails the album page.
     */
    private fun appleAlbumAsync(page: AlbumPage, stored: iad1tya.echo.music.db.entities.Album?): Deferred<AppleMusicAlbumPage.Info?> {
        appleJob?.takeIf { !it.isCompleted || appleFound }?.let { return it }
        val artistName = page.album.artists?.firstOrNull()?.name ?: stored?.artists?.firstOrNull()?.name
        return viewModelScope.async(Dispatchers.IO) {
            // Owner 2026-12-03: the album page in the app's language (its notes when Apple has them in it).
            // Review fix: the deferred keeps Apple's «no such album» (Info.NOT_FOUND) apart from no answer (null) for the description
            // lookup; the page's own Apple data is only a found album, as before.
            // Owner 2026-12-04: what Apple said is kept on the phone (painted by [load]) and asked again at most once a day; a failed or
            // empty answer leaves the painted copy on screen.
            val disk = iad1tya.echo.music.utils.CompletedDataStore.shared(context.noBackupFilesDir)
            // Row 1039 (review): the album's own count as YouTube states it (its unplayable songs are not in [AlbumPage.songs]), and its
            // songs' titles only when they are a real album's, not clips — the session's verdict on it is kept for the artist page too.
            val quality = ArtistItemsViewModel.noteAlbumSongs(albumId, page.songs)
            AppleMusicAlbumPage.fetch(
                albumId, page.album.title, artistName, page.album.year, systemRegionCode(), resolveAppLanguageTag(context), disk,
                trackCount = maxOf(page.declaredSongCount ?: 0, page.songs.size).takeIf { it > 0 },
                songTitles = page.songs.map { it.title }.takeIf { quality?.basicOk == true },
            )
                .also { info ->
                    info?.takeIf { it.appleId.isNotEmpty() }?.let {
                        appleFound = true
                        appleInfo.value = it
                    }
                }
        }.also { appleJob = it }
    }

    /**
     * Row 1040: asked by the phone's album page once it shows the album (the TV page never asks). Read once per album and app
     * language — in the app's Wikipedia edition, else the English one — and kept; «nothing» is asked again after a month.
     */
    fun loadCriticReview(albumTitle: String, artistName: String?) {
        if (criticJob != null) return
        criticJob = viewModelScope.launch(Dispatchers.IO) {
            val language = InfoLanguage.base(resolveAppLanguageTag(context)) ?: "en"
            val today = System.currentTimeMillis() / 86_400_000L
            val memo = AlbumCriticMemoStore.get(context, albumId)
            AlbumCriticMemo.shown(memo)?.let { criticReview.value = it }
            if (!AlbumCriticMemo.needsLookup(memo, language, today)) return@launch
            val lookup = Wikipedia.albumCriticReview(albumTitle, artistName, listOf(language, "en").distinct())
            if (lookup.review != null || lookup.answered) {
                criticReview.value = lookup.review
                AlbumCriticMemoStore.put(context, albumId, AlbumCriticMemo(language, today, lookup.review))
            }
        }
    }

    /** A description found for «Acerca de»: its [language] (null: unknown) and whether it is Apple Music's. */
    private class FoundDescription(val text: String, val language: String?, val fromApple: Boolean, val wikiArticle: String? = null)

    /** What [describeAlbum] found, and whether every source it asked answered (review fix: «nothing» is then worth remembering). */
    private class Described(val found: FoundDescription?, val answered: Boolean)

    /**
     * Owner 2026-12-03: texts written by people in the app's language first — Wikipedia, then Apple's notes in it — then English
     * Wikipedia and Apple's English notes ([InfoSourceOrder.album]).
     */
    private suspend fun describeAlbum(
        title: String,
        artistName: String?,
        apple: Deferred<AppleMusicAlbumPage.Info?>,
        appLanguage: String,
    ): Described {
        var answered = true
        for (step in InfoSourceOrder.album(appLanguage)) {
            when (step) {
                is InfoSourceOrder.Step.Wikipedia -> {
                    val lookup = Wikipedia.albumInfo(title, artistName, step.edition)
                    lookup.text?.let { return Described(FoundDescription(it, step.edition, fromApple = false, wikiArticle = lookup.article), true) }
                    if (!lookup.answered) answered = false
                }
                is InfoSourceOrder.Step.Apple -> {
                    val info = apple.await()
                    if (info == null) {
                        answered = false
                        continue
                    }
                    if (info.appleId.isEmpty()) continue
                    // The English page is read only here, after the app-language steps found nothing (review fix 8: at most one
                    // more album page, once per album and session — AppleMusicAlbumPage.notesIn keeps it).
                    val notes = if (InfoLanguage.same(info.notesLanguage, step.language)) {
                        info.notes?.let { it to info.notesLanguage }
                    } else if (step.language == "en") {
                        val english = AppleMusicAlbumPage.notesIn(info, "en-US", iad1tya.echo.music.utils.CompletedDataStore.shared(context.noBackupFilesDir))
                        if (english == null) answered = false
                        english?.let { (text, language) -> text?.let { it to language } }
                    } else {
                        null
                    }
                    notes?.takeIf { (_, language) -> InfoLanguage.same(language, step.language) }
                        ?.let { (text, language) -> return Described(FoundDescription(text, language, fromApple = true), true) }
                }
            }
        }
        // Owner 2026-12-09: the token taken from Apple's web player is no longer used (its search API was the last step here).
        return Described(null, answered)
    }

    private fun isSimilarArtistSection(title: String): Boolean {
        val t = title.lowercase()
        return t.contains("similar") ||
            t.contains("also like") ||
            t.contains("fans might") ||
            t.contains("artistas similares") ||
            t.contains("you might") ||
            t.contains("quizá")
    }

    /**
     * Owner 2026-12-15 («que jale las canciones originales de los álbumes… con la mejor calidad posible»): a row of this album
     * that is a music video or a user upload (not the album's own audio) is swapped, in the stored album, for the SAME song's
     * official audio (SameSongTwin, official audio only) — so the whole album plays from the label's audio, not a mix of
     * masters. Only that row changes; a row without an official twin stays as it is. Found twins are remembered for the session.
     */
    private fun upgradeVideoTracksToAudio(page: AlbumPage) {
        // The page's own order is the stored map index (DatabaseDao.insert/update(albumPage)).
        val videoRows = page.songs.withIndex()
            .filter { (_, s) -> s.musicVideoType != null && s.musicVideoType != MUSIC_VIDEO_TYPE_ATV && s.id !in albumTwinMisses }
            .take(MAX_TWIN_LOOKUPS)
        if (videoRows.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val found = videoRows.mapNotNull { (index, s) ->
                val twin = albumAudioTwins[s.id] ?: run {
                    val wanted = iad1tya.echo.music.playback.SameSongTwin.Wanted(s.id, s.title, s.artists.firstOrNull()?.name, s.duration)
                    val results = runCatching {
                        YouTube.search("${wanted.title} ${wanted.artist.orEmpty()}".trim(), YouTube.SearchFilter.FILTER_SONG)
                            .getOrNull()?.items?.filterIsInstance<com.music.innertube.models.SongItem>().orEmpty()
                    }.getOrDefault(emptyList())
                    iad1tya.echo.music.playback.SameSongTwin.pick(wanted, results.filter { it.musicVideoType == MUSIC_VIDEO_TYPE_ATV })
                        ?.also { albumAudioTwins[s.id] = it }
                        ?: run { albumTwinMisses.add(s.id); null }
                } ?: return@mapNotNull null
                Triple(index, s.id, twin)
            }
            if (found.isEmpty()) return@launch
            database.transaction {
                val used = HashSet<String>()
                var swapped = 0
                for ((index, videoId, twin) in found) {
                    // A row the listener keeps (downloaded, liked, in the library) is never taken out of the album.
                    val stored = getSongByIdBlocking(videoId)?.song
                    if (stored != null && (stored.isDownloaded || stored.dateDownload != null || stored.liked || stored.inLibrary != null)) continue
                    if (!used.add(twin.id)) continue
                    insert(twin.toMediaMetadata())
                    deleteSongAlbumMap(videoId, albumId)
                    // A re-fetch put the video row back next to its twin: removing the video row above is all it takes.
                    insert(iad1tya.echo.music.db.entities.SongAlbumMap(songId = twin.id, albumId = albumId, index = index))
                    swapped++
                }
                // Ids only (AGENTS.md rule 4).
                if (swapped > 0) Timber.i("ALBUM_AUDIO_TWINS album=%s swapped=%d of %d", albumId, swapped, videoRows.size)
            }
        }
    }

}
