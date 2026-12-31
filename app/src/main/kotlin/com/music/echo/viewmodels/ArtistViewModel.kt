

package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.filterExplicit
import com.music.innertube.models.filterVideoSongs
import com.music.innertube.models.filterYoutubeShorts
import com.music.innertube.pages.ArtistPage
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.HideYoutubeShortsKey
import iad1tya.echo.music.cloud.cloudAlbumsOfArtist
import iad1tya.echo.music.cloud.withCloudSongsOf
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.extensions.filterExplicit
import iad1tya.echo.music.extensions.filterExplicitAlbums
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.ui.screens.artist.ArtistPopularOrder
import iad1tya.echo.music.utils.ArtistPageCache
import iad1tya.echo.music.utils.ArtistSyncPolicy
import iad1tya.echo.music.utils.isNameFollowed
import iad1tya.echo.music.utils.toggleArtistFollow
import iad1tya.echo.music.utils.toggleOwnArtistFollow
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import javax.inject.Inject
import iad1tya.echo.music.extensions.filterVideoSongs as filterVideoSongsLocal
import iad1tya.echo.music.artistvideo.ArtistVideoCanvasProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ArtistViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    savedStateHandle: SavedStateHandle,
    dislikeStore: iad1tya.echo.music.dislike.DislikeStore,
    private val syncUtils: iad1tya.echo.music.utils.SyncUtils,
) : ViewModel() {
    val artistId = savedStateHandle.get<String>("artistId")!!

    /**
     * Owner 2026-12-17 and 2026-12-26: the artists with «No recomendar», left out of this page (auraArtistOnlineSections). Its own
     * artist is not one of them: the page was opened on purpose.
     */
    val dislikedArtists: StateFlow<Set<String>> = dislikeStore.disliked
        .map { it.artists - artistId }
        .catch { emit(emptySet()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    var artistPage by mutableStateOf<ArtistPage?>(null)
    
    private val _artistVideoUrl = MutableStateFlow<String?>(null)
    val artistVideoUrl: StateFlow<String?> = _artistVideoUrl

    private val _artistVideoSong = MutableStateFlow<com.music.innertube.models.SongItem?>(null)
    val artistVideoSong: StateFlow<com.music.innertube.models.SongItem?> = _artistVideoSong

    // Terminal-failure flag: true once every retry of the artist fetch failed AND we have no page to
    // show (not even a cached one). The screen uses it to stop the endless shimmer and offer Retry,
    // mirroring ArtistItemsViewModel.hasFailed.
    private val _hasFailed = MutableStateFlow(false)
    val hasFailed: StateFlow<Boolean> = _hasFailed

    // YouTube's artist shelf only ships ~5 "Songs" / populares. The moreEndpoint is the full
    // popularity-sorted list the owner swipes 4-at-a-time. Kept off [artistPage] so the classic
    // vertical artist screen does not dump dozens of rows.
    private val _expandedPopularSongs = MutableStateFlow<List<SongItem>>(emptyList())
    val expandedPopularSongs: StateFlow<List<SongItem>> = _expandedPopularSongs

    // iTunes release dates for the Aura artist page's «Último lanzamiento» card — see
    // [iad1tya.echo.music.ui.newui.ArtistLatestRelease]. Null until loaded / when iTunes fails: the card
    // then falls back to YouTube Music's own shelf order (never an alphabetical tie-break any more).
    private val _latestReleaseDates =
        MutableStateFlow<iad1tya.echo.music.ui.newui.ArtistLatestRelease.DateIndex?>(null)
    val latestReleaseDates: StateFlow<iad1tya.echo.music.ui.newui.ArtistLatestRelease.DateIndex?> =
        _latestReleaseDates
    private var latestReleaseDatesFor: String? = null

    // Owner 2026-12-03: «la biografía no siempre aparece; que la jale de la web cuando no la encuentre». The «Acerca de» text
    // when YouTube Music sends no description: Wikipedia (the user's language, then English) — see
    // [iad1tya.echo.music.utils.ArtistBioFallback]. Null while loading, when YouTube Music has its own, or when no source has one.
    private val _fallbackBio = MutableStateFlow<iad1tya.echo.music.utils.ArtistBioFallback.Bio?>(null)
    val fallbackBio: StateFlow<iad1tya.echo.music.utils.ArtistBioFallback.Bio?> = _fallbackBio
    private var fallbackBioRequested = false

    /**
     * Owner 2026-12-09 («el Acerca de de algunos artistas sale vacío»): every source of the web bio was asked (or the page could not be
     * loaded): «Acerca de» then shows, without one, the sentence built from the page ([iad1tya.echo.music.ui.newui.artistGeneratedAbout]).
     */
    private val _fallbackBioSettled = MutableStateFlow(false)
    val fallbackBioSettled: StateFlow<Boolean> = _fallbackBioSettled

    /**
     * Review fix (row 1043, round 2): the web bio's search ended without Apple's answer (not in time, or its page not known); what
     * the other sources answered, for the Apple step taken when Apple's page answers later ([recordAppleBio]).
     */
    private val appleStepOwed = java.util.concurrent.atomic.AtomicReference<AppleStepOwed?>(null)

    private class AppleStepOwed(val name: String, val languageTag: String, val before: iad1tya.echo.music.utils.ArtistBioFallback.Outcome)

    /** Apple Music's bio of this artist (its page's, in the app's language or the store's); null when there is none or no answer. */
    private val appleBio = kotlinx.coroutines.CompletableDeferred<iad1tya.echo.music.utils.ArtistBioFallback.Bio?>()

    private fun completeAppleBio(sections: iad1tya.echo.music.utils.AppleMusicArtistPage.Sections?) {
        val bio = sections?.let(::recordAppleBio)
        appleBio.complete(bio ?: appleBioCache[artistId])
    }

    /** The Apple page answered: its bio (or none) for this session and, owner 2026-12-04 plan, kept on the phone with the shelves. */
    private fun recordAppleBio(sections: iad1tya.echo.music.utils.AppleMusicArtistPage.Sections): iad1tya.echo.music.utils.ArtistBioFallback.Bio? {
        val bio = sections.bio?.let {
            iad1tya.echo.music.utils.ArtistBioFallback.Bio(it, iad1tya.echo.music.utils.ArtistBioFallback.Source.APPLE_MUSIC, sections.bioLanguage)
        }
        if (bio != null) {
            appleBioCache[artistId] = bio
            // Review fix: the TV «Información» panel and the player's card take the same Apple step from what is known.
            sections.artistName?.let { iad1tya.echo.music.utils.ArtistBioFallback.rememberAppleBio(it, bio) }
        }
        // Review fix (row 1043): the page's address is kept with it, for the English bio on a visit that reads Apple from the copy.
        val pageUrl = sections.pageUrl?.takeUnless { sections.lookupOnly }.orEmpty()
        appleBioAnswers[artistId] = ArtistCompletedData.AppleBio(sections.artistName, bio, pageUrl)
        noteAnswer(PART_APPLE_BIO)
        takeOwedAppleStep()
        return bio
    }

    /**
     * Row 1333: a namesake's first page gave way to [chosen], his: its bio and address replace the namesake's, and «Acerca de», when it
     * shows the namesake's Apple bio, is asked again.
     */
    private fun replaceAppleBio(page: ArtistPage, chosen: iad1tya.echo.music.utils.AppleMusicArtistPage.Sections) {
        val before = appleBioAnswers[artistId]?.bio
        appleBioCache.remove(artistId)
        recordAppleBio(chosen)
        if (before == null || _fallbackBio.value != before) return
        fallbackBioCache.remove(artistId)
        viewModelScope.launch(Dispatchers.IO) {
            settleFallbackBio(
                iad1tya.echo.music.utils.ArtistBioFallback.resolve(
                    page.artist.title.trim(),
                    iad1tya.echo.music.utils.resolveAppLanguageTag(context),
                    evidence = iad1tya.echo.music.utils.ArtistBioFallback.evidenceOf(page),
                    apple = { appleKnown() },
                    spotify = {
                        spotifyJob?.join()
                        spotifyInfoCache[artistId]
                    },
                ),
            )
        }
    }

    /** What is known of the Apple page now: this session's answer first (a late retry's included), null while it is not known. */
    private fun appleKnown(): iad1tya.echo.music.utils.ArtistBioFallback.AppleKnown? =
        appleBioAnswers[artistId]?.let { iad1tya.echo.music.utils.ArtistBioFallback.AppleKnown(it.bio, it.pageUrl) }

    /** Review fix (row 1043, round 2): Apple answered after the search ended — its step now; its bio replaces Aura's sentence. */
    private fun takeOwedAppleStep() {
        val known = appleKnown() ?: return
        val owed = appleStepOwed.getAndSet(null) ?: return
        viewModelScope.launch(Dispatchers.IO) {
            settleFallbackBio(iad1tya.echo.music.utils.ArtistBioFallback.appleStep(owed.name, owed.languageTag, known, owed.before))
        }
    }

    /** The web bio's answer: shown, and remembered (session and phone) when final; owed to Apple when only its step is missing. */
    private fun settleFallbackBio(outcome: iad1tya.echo.music.utils.ArtistBioFallback.Outcome) {
        // A miss is remembered for the session too: an artist no source knows is not asked for again on every visit (battery,
        // AGENTS rule 7). A request that went unanswered, or a step that could not be taken, is not a miss: the next visit asks again.
        val final = !outcome.failed && !outcome.incomplete
        if (final) {
            fallbackBioCache[artistId] = outcome
            noteAnswer(PART_BIO)
        }
        // Owner 2026-12-04: a request that went unanswered never takes away the bio shown from the copy kept on the phone.
        if (final || outcome.bio != null) _fallbackBio.value = outcome.bio
        _fallbackBioSettled.value = true
    }

    // Owner 2026-12-04 (approved plan): what this page completed from Apple Music and Spotify is kept on the phone
    // ([ArtistCompletedData]) and shown from there at once ([restoreCompleted]); a part read less than a day ago is this session's answer
    // (no request), an older one is only shown until its live answer comes. [keptExtras]: the Apple shelves kept, due for that check.
    private var completedRestored = false
    private var keptExtras: ArtistExtraSources.Extras? = null

    /** Review fix: the similar artists painted from a copy due for its check; a complete pass drops those it no longer finds. */
    private var keptSimilarIds: Set<String> = emptySet()

    private suspend fun restoreCompleted() {
        if (completedRestored) return
        val id = artistId
        val file = ArtistCompletedData.fileOf(id)
        // Review fix: the language and the record are read first; the page is marked restored only once both were.
        val (language, read) = withContext(Dispatchers.IO) {
            iad1tya.echo.music.utils.resolveAppLanguageTag(context) to file?.let {
                iad1tya.echo.music.utils.CompletedDataStore.shared(context.noBackupFilesDir).read(it)?.let { text -> ArtistCompletedData.decode(id, text) }
            }
        }
        appLanguage = language
        // Review fix: a language change only recreates the screens — this session's bios read in another language are dropped.
        for (part in listOf(PART_BIO, PART_APPLE_BIO)) {
            val readIn = bioLanguages["$id|$part"] ?: continue
            if (readIn == language) continue
            bioLanguages.remove("$id|$part")
            partTimes.remove("$id|$part")
            if (part == PART_BIO) fallbackBioCache.remove(id) else {
                appleBioAnswers.remove(id)
                appleBioCache.remove(id)
                // Apple's page is read again in the new language, or its bio step stays empty and the web bio is kept as final.
                artistExtrasRetryOwed.add(id)
            }
        }
        completedRestored = true
        val kept = read ?: return
        val now = System.currentTimeMillis()
        kept.applePage?.let { applePageChoices.putIfAbsent(id, it) }
        appleMatchMemo.restore(kept.memo)
        // Row 1239 (review, rule 7): the «Aparece en» answers kept a week, «not on YouTube Music» ones too: a revisit searches nothing.
        val guestAnswers = kept.freshGuestAnswers(now)
        appleMatchMemo.restoreAnswers(guestAnswers.mapValues { it.value.match })
        noteGuestKeys(id, guestAnswers.keys)
        // Second review (D2): the records its «Ver todo» goes on with when the page is not matched again ([offerKeptGuestBacklog]).
        kept.guestRecords?.let { guestRecordsByArtist.putIfAbsent(id, it) }
        // Review fix: the bios were read in the app's language of then; in another one they are due at once (and not shown).
        val sameLanguage = kept.language == language
        // Review fix (row 1043, round 2): a copy kept before Apple's page address was is not fresh — the page is read once more.
        val appleBioPart = kept.appleBio?.takeIf { sameLanguage && it.fresh(now) && it.value.pageUrl != null }
        appleBioPart?.let { part ->
            if (partTimes.putIfAbsent("$id|$PART_APPLE_BIO", part.at) == null) bioLanguages["$id|$PART_APPLE_BIO"] = language
            appleBioAnswers.putIfAbsent(id, part.value)
            part.value.bio?.let { bio ->
                appleBioCache.putIfAbsent(id, bio)
                part.value.artistName?.let { iad1tya.echo.music.utils.ArtistBioFallback.rememberAppleBio(it, bio) }
            }
        }
        // Apple's music videos and bio come from the same Apple page read: the shelves are final only with them.
        val appleFresh = kept.extras?.fresh(now) == true && kept.videos?.fresh(now) == true && appleBioPart != null
        kept.extras?.let { part ->
            if (appleFresh) {
                if (artistExtrasCache.putIfAbsent(id, part.value) == null) partTimes["$id|$PART_EXTRAS"] = part.at
            } else if (!artistExtrasCache.containsKey(id)) {
                keptExtras = part.value
            }
            if (_artistExtras.value == null) _artistExtras.value = part.value
        }
        kept.videos?.let { part ->
            iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos.restore(id, part.value, final = appleFresh, answered = kept.videoAnswers)
            if (appleFresh) partTimes.putIfAbsent("$id|$PART_VIDEOS", part.at)
        }
        kept.spotify?.let { part ->
            if (part.fresh(now) &&
                spotifyInfoCache.putIfAbsent(id, iad1tya.echo.music.spotify.SpotifyArtistInfo.Outcome(part.value, failed = false)) == null
            ) {
                partTimes["$id|$PART_SPOTIFY"] = part.at
            }
            val info = part.value
            if (info != null && _spotifyInfo.value == null) {
                _spotifyInfo.value = info
                _includedInTiles.value = includedInTilesOf(info)
                info.thisIs?.let { thisIs ->
                    _thisIsTile.value = iad1tya.echo.music.ui.screens.artist.ArtistThisIs.tileOf(thisIs)
                    ArtistLists.spotifyKey(thisIs.id)?.let { ArtistListResolver.register(it, thisIs.name) }
                }
            }
        }
        kept.latest?.let { part ->
            if (part.fresh(now) && spotifyLatestCache.putIfAbsent(id, ArtistExtraSources.LatestResolved(part.value, complete = true)) == null) {
                partTimes["$id|$PART_LATEST"] = part.at
            }
            if (_spotifyLatest.value == null) _spotifyLatest.value = part.value
        }
        kept.similar?.let { part ->
            if (part.fresh(now)) {
                if (spotifySimilarCache.putIfAbsent(id, part.value) == null) partTimes["$id|$PART_SIMILAR"] = part.at
            } else {
                keptSimilarIds = part.value.mapTo(HashSet()) { it.id }
            }
            if (_spotifySimilar.value.isEmpty()) _spotifySimilar.value = part.value
        }
        kept.ranking?.let { part ->
            if (part.fresh(now) && popularRankingCache.putIfAbsent(id, part.value) == null) partTimes["$id|$PART_RANKING"] = part.at
            if (_popularRanking.value == null) _popularRanking.value = part.value
        }
        kept.bio?.takeIf { sameLanguage }?.let { part ->
            // Owner 2026-12-09: a «none» an older bio search answered is not final — the page asks the current one again.
            val finalAnswer = part.value != null || kept.bioChain == ArtistCompletedData.BIO_CHAIN
            if (part.fresh(now) && finalAnswer &&
                fallbackBioCache.putIfAbsent(id, iad1tya.echo.music.utils.ArtistBioFallback.Outcome(part.value, failed = false)) == null
            ) {
                partTimes["$id|$PART_BIO"] = part.at
                bioLanguages["$id|$PART_BIO"] = language
            }
            if (_fallbackBio.value == null) _fallbackBio.value = part.value
        }
    }

    /** This session has a complete answer for [part] (read now): the copy kept on the phone is brought up to date. */
    private fun noteAnswer(part: String) {
        partTimes["$artistId|$part"] = System.currentTimeMillis()
        // Review fix: a bio is kept with the app language it was read in.
        if (part == PART_BIO || part == PART_APPLE_BIO) {
            bioLanguages["$artistId|$part"] = appLanguage ?: iad1tya.echo.music.utils.resolveAppLanguageTag(context)
        }
        keepCompleted()
    }

    /** The app's language this page was opened in ([restoreCompleted]). */
    @Volatile private var appLanguage: String? = null

    /**
     * Writes this artist's complete answers of the session (each with the time it was read) over the copy kept on the phone, part by
     * part: a part this session has no answer for stays as kept, and an empty answer never replaces one that is not. Nothing is
     * written when nothing changed. In the background, one write at a time.
     */
    private fun keepCompleted() {
        val id = artistId
        val file = ArtistCompletedData.fileOf(id) ?: return
        fun <T> part(name: String, value: T, known: Boolean): ArtistCompletedData.Part<T>? =
            partTimes["$id|$name"]?.takeIf { known }?.let { ArtistCompletedData.Part(value, it) }
        completedScope.launch {
            val language = iad1tya.echo.music.utils.resolveAppLanguageTag(context)
            val store = iad1tya.echo.music.utils.CompletedDataStore.shared(context.noBackupFilesDir)
            synchronized(completedLock) {
                // Review fix: the session's answers are read under the lock, so a later write never carries older ones than an earlier.
                val extras = artistExtrasCache[id]?.let { part(PART_EXTRAS, it, true) }
                val videos = iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos.completed(id)?.let { value ->
                    (partTimes["$id|$PART_VIDEOS"] ?: partTimes["$id|$PART_EXTRAS"])?.let { ArtistCompletedData.Part(value, it) }
                }
                val spotify = spotifyInfoCache[id].let { part(PART_SPOTIFY, it?.info, it != null) }
                val latest = spotifyLatestCache[id].let { part(PART_LATEST, it?.latest, it != null) }
                val similar = spotifySimilarCache[id]?.let { part(PART_SIMILAR, it, true) }
                val ranking = popularRankingCache[id]?.let { part(PART_RANKING, it, true) }
                // Review fix: a bio of the session read in another language than now is not written under this one.
                val bio = fallbackBioCache[id].let { part(PART_BIO, it?.bio, it != null && bioLanguages["$id|$PART_BIO"] == language) }
                val appleBio = appleBioAnswers[id]?.let { part(PART_APPLE_BIO, it, bioLanguages["$id|$PART_APPLE_BIO"] == language) }
                val kept = store.read(file)?.let { ArtistCompletedData.decode(id, it) }
                // Review fix: bios kept in another app language are not carried over.
                val sameLanguage = kept?.language == language
                val merged = ArtistCompletedData(
                    artistId = id,
                    // Row 1221 (second review): a complete pass that took a namesake's additions away replaces the kept copy, emptied too.
                    extras = if (extras != null && id in extrasProofReplaces) extras else ArtistCompletedData.next(extras, kept?.extras) { it.isEmpty },
                    videos = ArtistCompletedData.next(videos, kept?.videos) { it.isEmpty() },
                    spotify = ArtistCompletedData.next(spotify, kept?.spotify) { it == null },
                    // Review fix: Spotify's answer that it has no (newer) latest release replaces the kept one.
                    latest = ArtistCompletedData.next(latest, kept?.latest),
                    similar = ArtistCompletedData.next(similar, kept?.similar) { it.isEmpty() },
                    ranking = ArtistCompletedData.next(ranking, kept?.ranking) { it.keys.isEmpty() },
                    bio = ArtistCompletedData.next(bio, kept?.bio?.takeIf { sameLanguage }) { it == null },
                    appleBio = ArtistCompletedData.next(appleBio, kept?.appleBio?.takeIf { sameLanguage }),
                    language = language,
                    // Review fix: Apple's videos already answered, so a check searches only the new ones.
                    videoAnswers = kept?.videoAnswers.orEmpty() + iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos.answers(id),
                    bioChain = if (bio != null) ArtistCompletedData.BIO_CHAIN else kept?.bioChain ?: 0,
                    guestAnswers = guestAnswersToKeep(id, kept, System.currentTimeMillis()),
                    guestRecords = guestRecordsByArtist[id] ?: kept?.guestRecords,
                    // Row 1286: his «Ver todo» lists' read of Spotify's whole discography — this session's, else the one kept.
                    spotifyDiscography = ArtistCompletedData.next(spotifyDiscographyCache[id], kept?.spotifyDiscography),
                    // Row 1288: the releases his «Ver todo» lists built — the kept ones still fresh and this session's.
                    builtAnswers = ArtistCompletedData.keptGuestAnswers(
                        kept?.builtAnswers.orEmpty(), ArtistReleaseBuilds.answersOf(id), System.currentTimeMillis(),
                    ),
                    applePage = applePageChoices[id] ?: kept?.applePage,
                )
                if (merged.isEmpty) return@launch
                val shown = merged.shownIds()
                val withMemo = merged.copy(memo = kept?.memo.orEmpty().filterValues { it.id in shown } + appleMatchMemo.foundFor(shown))
                if (withMemo != kept) store.write(file, ArtistCompletedData.encode(withMemo))
            }
        }
    }

    private fun loadFallbackBio(page: ArtistPage) {
        if (iad1tya.echo.music.utils.ArtistBioFallback.hasOwnBio(page)) return
        fallbackBioCache[artistId]?.let { cached ->
            _fallbackBio.value = cached.bio
            _fallbackBioSettled.value = true
            return
        }
        val name = page.artist.title.trim()
        if (name.isEmpty()) _fallbackBioSettled.value = true
        if (name.isEmpty() || fallbackBioRequested) return
        fallbackBioRequested = true
        viewModelScope.launch(Dispatchers.IO) {
            // Nothing is asked for while the owner keeps the description hidden; it starts if he shows it again.
            context.dataStore.data.first { it[iad1tya.echo.music.constants.ShowArtistDescriptionKey] ?: true }
            // Review fix (row 1043, round 2): «Acerca de» shows its loading lines 12 s at most from the start of this search (not from
            // the page's creation); a bio found later still replaces Aura's sentence.
            val cap = viewModelScope.launch {
                kotlinx.coroutines.delay(ABOUT_WAIT_CAP_MS)
                _fallbackBioSettled.value = true
            }
            val languageTag = iad1tya.echo.music.utils.resolveAppLanguageTag(context)
            // Owner 2026-12-03 (information in the app's language): Apple Music's bio, from the artist page the shelves read anyway
            // ([loadArtistExtras], asked in the app's language), is the step after Wikipedia in that language.
            // Owner 2026-12-09 («el Acerca de de algunos artistas sale vacío»): the whole chain, shared with the TV panel and the player's
            // card — Wikipedia, Apple in the app's language, English Wikipedia, Spotify's biography (round 2, read once for the page
            // anyway), then Apple's bio in another language or its English page.
            val outcome = iad1tya.echo.music.utils.ArtistBioFallback.resolve(
                name,
                languageTag,
                evidence = iad1tya.echo.music.utils.ArtistBioFallback.evidenceOf(page),
                apple = {
                    // Review fix (row 1043, round 2): this session's answer of Apple's page first (a retry's too); else the first read,
                    // waited for a short while. An Apple page not answered is «not known», never «no bio».
                    appleKnown() ?: run {
                        withTimeoutOrNull(APPLE_BIO_WAIT_MS) { appleBio.await() }
                        appleKnown()
                    }
                },
                spotify = {
                    spotifyJob?.join()
                    spotifyInfoCache[artistId]
                },
            )
            cap.cancel()
            settleFallbackBio(outcome)
            // Only Apple's step is missing: it is taken when Apple's page answers (a retry of [loadArtistExtras]), if it did meanwhile now.
            if (outcome.bio == null && outcome.incomplete) {
                appleStepOwed.set(AppleStepOwed(name, languageTag, outcome))
                takeOwedAppleStep()
            }
        }
    }

    // Owner 2026-12-03: «"Aparece en" y "A los fans podría gustarle" = YouTube Music + Apple Music; separa los álbumes en vivo como Apple
    // Music, sin repetirlos». The Apple Music shelves matched on YouTube Music — see
    // [iad1tya.echo.music.ui.screens.artist.ArtistExtraSources]; the screen merges them at draw time, never into [artistPage] or its
    // caches. Null while loading or when the network failed: the page is then exactly YouTube Music's. Starts from the session cache so
    // coming back to an artist draws the same shelves at once (no layout jump).
    private val _artistExtras = MutableStateFlow(artistExtrasCache[artistId])
    val artistExtras: StateFlow<iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.Extras?> = _artistExtras
    private var artistExtrasRequested = false

    // Row 1039: the quality of the own albums that share title and year with another one on the page (Lauren Daigle's 8-clip bundle and
    // her album), so the shelves show the better edition ([ArtistDiscography.dedupe]). Review 2: at most [MAX_EDITION_READS] album reads
    // a page for these probes. Owner 2026-12-10: a lone shelved album iTunes already knows a track count for is read too — YouTube Music
    // often lists only the clip bundle of that title, so "repeated titles only" never found it. Row 1222: the better-edition searches
    // read with their own [BETTER_EDITION_READS] — sharing this budget, the probes of a page with four floored albums (Lauren Daigle's)
    // spent it all and the search for the failing bundle's real edition could read none of its hits.
    private val _editionQuality = MutableStateFlow<Map<String, AlbumQuality>>(emptyMap())
    val editionQuality: StateFlow<Map<String, AlbumQuality>> = _editionQuality
    // Fourth review: read and written on the main thread and from the probes' IO work (an album with no answer is freed for the next run).
    private val editionsAsked: MutableSet<String> = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap())
    private val editionReads = java.util.concurrent.atomic.AtomicInteger(0)
    private val betterEditionsAsked = java.util.concurrent.atomic.AtomicInteger(0)
    private var editionCatalogueAsked = false

    // Row 1039 (review): the better editions found for the albums that failed the check — by this page or a «Ver todos» list — the
    // page's tiles open instead ([AlbumEditions]).
    val betterEditions: StateFlow<Map<String, com.music.innertube.models.AlbumItem>> = AlbumEditions.all

    /**
     * Row 1039: probes the page's own albums that share title and year with another one, and lone shelved albums whose title iTunes
     * already lists with a track count (Lauren Daigle's only «Lauren Daigle» tile is the 8-clip bundle — never repeated). An album of
     * clips gets its better edition looked for ([ArtistItemsViewModel.betterEdition], at most [MAX_BETTER_EDITION_SEARCHES] a page; row
     * 1222: each with its own [BETTER_EDITION_READS] album reads, never what the probes left).
     *
     * Row 1222 (review): the floors only from an iTunes artist proven to be this one ([ArtistHomonyms.provenKnownCatalogue], against his
     * page's own shelves as YouTube sent them); an album whose songs the phone keeps is judged from them, with no read; the
     * [MAX_EDITION_READS] reads go to the most suspect first — a repeated title, then one the phone knows to have far fewer songs than
     * iTunes' floor ([editionProbeOrder]), then the largest floors — and a candidate past the cap is not counted. Only an album of clips
     * ([AlbumQuality.clipBundle]) is searched for, as on the album page: a real one failing for a short «Reprise» is not.
     */
    fun probeEditions(sections: List<ArtistSection>) {
        probedSections = sections
        val own = sections.filterNot { iad1tya.echo.music.ui.newui.isArtistGuestSectionTitle(it.title) }
        val albums = own.flatMap { it.items }.filterIsInstance<com.music.innertube.models.AlbumItem>().distinctBy { it.browseId }
        val listedIds = sections.flatMap { it.items }.filterIsInstance<com.music.innertube.models.AlbumItem>().mapTo(HashSet()) { it.browseId }
        val repeated = albums.groupBy { iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(it.title) + "|" + (it.year ?: 0) }
            .values.filter { it.size > 1 }.flatten()
        val shelved = own.filterNot { ArtistHomonyms.SINGLES_SHELF.containsMatchIn(it.title) }
            .flatMap { it.items }.filterIsInstance<com.music.innertube.models.AlbumItem>().filterNot { isEpOrSingle(it.title) }
        val name = artistPage?.artist?.title?.trim().orEmpty()
        val floors = if (name.isEmpty()) {
            emptyMap()
        } else {
            buildFloorTracks(ArtistHomonyms.provenKnownCatalogue(artistId, name, pageProof(sentSections)).map { it.title to it.trackCount })
        }
        val flooredIds = shelved.mapNotNull { album ->
            album.browseId.takeIf { floors[plainKey(reconKey(album.title))] != null }
        }.toHashSet()
        val open = (repeated + shelved).distinctBy { it.browseId }.filter { it.browseId !in editionsAsked }
        val known = open.mapNotNull { album -> ArtistItemsViewModel.knownAlbumQuality(album.browseId)?.let { album to it } }
        val knownIds = known.mapTo(HashSet()) { it.first.browseId }
        val repeatedIds = repeated.mapTo(HashSet()) { it.browseId }
        val candidates = open.filter { it.browseId !in knownIds && (it.browseId in repeatedIds || it.browseId in flooredIds) }
        // Row 1222 (fourth review): the catalogue the floors come from is read whenever it is not known yet — also when some album's
        // verdict is already known (opened before on its own page): without it that album has no floor, so no search, and the run the
        // catalogue's arrival makes asks again (with the shelves drawn last).
        if (name.isNotEmpty() && shelved.isNotEmpty() && !editionCatalogueAsked && ArtistHomonyms.knownCatalogue(name).isEmpty()) {
            editionCatalogueAsked = true
            viewModelScope.launch(Dispatchers.IO) {
                ArtistHomonyms.stores().forEach { store ->
                    runCatching { ArtistHomonyms.catalogue(name, store, paced = false) }
                }
                if (ArtistHomonyms.knownCatalogue(name).isNotEmpty()) {
                    withContext(Dispatchers.Main.immediate) { probeEditions(probedSections ?: sections) }
                }
            }
        }
        if (known.isEmpty() && candidates.isEmpty()) return
        known.forEach { editionsAsked += it.first.browseId }
        candidates.forEach { editionsAsked += it.browseId }
        viewModelScope.launch(Dispatchers.IO) {
            // What the phone keeps of each candidate: its songs (a whole list is a verdict with no read) or only its song count.
            val local = ArrayList<Pair<com.music.innertube.models.AlbumItem, AlbumQuality>>()
            val keptCounts = HashMap<String, Int>()
            for (album in candidates) {
                val kept = runCatching { database.albumWithSongs(album.browseId).first() }.getOrNull()
                val count = kept?.let { it.album.songCount } ?: 0
                val songs = kept?.songs.orEmpty()
                val verdict = if (count > 0 && songs.size >= count) {
                    ArtistItemsViewModel.noteAlbumDurations(album.browseId, songs.map { it.song.duration to it.song.title })
                } else {
                    null
                }
                if (verdict != null) local += album to verdict else if (count > 0) keptCounts[album.browseId] = count
            }
            val localIds = local.mapTo(HashSet()) { it.first.browseId }
            val toRead = ArrayList<com.music.innertube.models.AlbumItem>()
            for (album in editionProbeOrder(candidates.filter { it.browseId !in localIds }, repeatedIds, floors, keptCounts)) {
                if (editionReads.incrementAndGet() > MAX_EDITION_READS) {
                    editionReads.decrementAndGet()
                    break
                }
                toRead += album
            }
            val found = known + local + toRead.mapNotNull { album -> ArtistItemsViewModel.fetchAlbumQuality(album.browseId)?.let { album to it } }
            if (found.isNotEmpty()) _editionQuality.update { it + found.map { (album, quality) -> album.browseId to quality } }
            if (name.isEmpty()) return@launch
            var searched = 0
            var recorded = 0
            for ((album, quality) in found) {
                if (!quality.clipBundle || quality.songCount < 2 || album.browseId in AlbumEditions.all.value) continue
                // Row 1222 (fourth review): no proven floor yet (his catalogue or his page's own shelves still on their way) — no search
                // and none of the page's searches spent; the album is asked again by the run their arrival makes.
                // Fifth review: the floor as it is now, not as this pass began (the catalogue may have come meanwhile); and a floor that
                // came between this check and the release (its run found the album still asked) has it asked again at once.
                if (ArtistItemsViewModel.editionFloor(album, name, artistId) == null) {
                    editionsAsked -= album.browseId
                    if (ArtistItemsViewModel.editionFloor(album, name, artistId) != null) {
                        withContext(Dispatchers.Main.immediate) { probeEditions(probedSections ?: sections) }
                    }
                    continue
                }
                if (betterEditionsAsked.incrementAndGet() > MAX_BETTER_EDITION_SEARCHES) break
                searched++
                val searchReads = java.util.concurrent.atomic.AtomicInteger(0)
                val answer = runCatching {
                    // Row 1262 (third review): an edition the page already lists after one it does not, of the same explicit mark.
                    ArtistItemsViewModel.betterEditionAnswer(album, quality, name, artistId, searchReads, BETTER_EDITION_READS) { it in listedIds }
                }.getOrElse { Result.failure(it) }
                answer.getOrNull()?.let { AlbumEditions.record(album, it) }
                if (answer.getOrNull() != null) recorded++
                // Without an answer (no network, a hit not judged) the next run may ask again, within the page's searches.
                if (answer.isFailure) editionsAsked -= album.browseId
            }
            // Row 1262: what the artist page did about its albums' editions (counts only).
            timber.log.Timber.i(
                "EDITION probe candidates=%d known=%d local=%d read=%d bundles=%d searched=%d found=%d",
                candidates.size, known.size, local.size, toRead.size, found.count { it.second.clipBundle }, searched, recorded,
            )
        }
    }

    // Row 1039: the namesake evidence of this channel ([ArtistHomonyms], shared with its «Ver todos»), and whether the page still holds
    // back the suspects waiting for the artist's iTunes catalogue: until it is read (or could not be), at most [ArtistHomonyms.HOLD_MS]
    // from the first albums.
    val namesakeAnswers: StateFlow<Map<String, NamesakeEvidence>> = ArtistHomonyms.all
    private val _namesakeHolding = MutableStateFlow(true)
    val namesakeHolding: StateFlow<Boolean> = _namesakeHolding
    private var namesakeTimer: kotlinx.coroutines.Job? = null
    private var namesakeCatalogueAsked = false

    /**
     * Row 1039: adds the albums and the other items the page shows to the artist's namesake evidence and, when a suspect waits for his
     * iTunes catalogue, has it read ([ArtistHomonyms.requestCatalogue]: shared, paced, never parked behind this page) — once a page.
     * Row 1221 (third review): from the shelves YouTube Music sent for his channel only ([sentSections]; nothing until they are known —
     * the live page calls this again), never the shelves as drawn ([drawn]): that evidence also decides what proves whose a store's catalogue is
     * ([ArtistHomonyms.proofTitles]), and «Videos oficiales» or «Aparece en» built by the app hold another artist's titles. The screen
     * still hides from the shelves as drawn ([ArtistHomonyms.withoutHidden] adds them itself). Fourth review: the hold's limit
     * ([ArtistHomonyms.HOLD_MS]) starts from the albums drawn, whatever YouTube sent — a page that never brings its shelves (offline,
     * painted from the phone, no album shelf of its own) must not hold its suspects back for the whole visit.
     */
    fun checkNamesakes(drawn: List<ArtistSection>, artistName: String?) {
        if (namesakeTimer == null && ArtistHomonyms.ownAlbums(drawn).isNotEmpty()) {
            namesakeTimer = viewModelScope.launch {
                kotlinx.coroutines.delay(ArtistHomonyms.HOLD_MS)
                _namesakeHolding.value = false
            }
        }
        val sections = sentSections
        val own = ArtistHomonyms.ownAlbums(sections)
        if (own.isEmpty()) return
        val name = artistName?.trim()?.takeIf { it.isNotEmpty() }
        ArtistHomonyms.note(artistId, own, ArtistHomonyms.othersOf(sections, name), page = true)
        if (name == null || namesakeCatalogueAsked) return
        val reading = ArtistHomonyms.requestCatalogue(artistId, name) ?: return
        namesakeCatalogueAsked = true
        // Row 1221 (fifth review): the catalogue is asked only now (YouTube's own shelves came, maybe 7 s after the albums were drawn
        // from the phone): a hold still on gets its whole [ArtistHomonyms.HOLD_MS] from here — once a page, so at most twice that from
        // the first albums, never for good — or the suspects would show for the last second and vanish when the answer comes.
        if (_namesakeHolding.value) {
            namesakeTimer?.cancel()
            namesakeTimer = viewModelScope.launch {
                kotlinx.coroutines.delay(ArtistHomonyms.HOLD_MS)
                _namesakeHolding.value = false
            }
        }
        viewModelScope.launch {
            try {
                reading.join()
            } finally {
                _namesakeHolding.value = false
            }
        }
    }

    // The page's background matching runs one stage after the other, all under [ArtistListResolver.backgroundSearches]: Apple's shelves
    // first, then the popular songs' order, the «This Is» preload last. Each stage completes its job when it ends or has nothing to do.
    private val appleShelvesDone = Job()

    // Review fix: Apple's latest release is final (its YouTube Music album, playlist or built list, and its date) — what Spotify's
    // latest is compared with ([loadSpotifyLatest]); the shelves themselves ([appleShelvesDone]) are done before.
    private val appleLatestReady = Job()
    private val popularOrderDone = Job()

    // Row 1333: the Apple page is known to be his or a namesake's (its namesakes tried, after the first pass): Apple's videos wait for it.
    private val applePageSettled = Job()

    // Row 1239 (review): Spotify's similar artists had their first pass (or the page has none to match).
    private val spotifySimilarFirstPass = Job()

    // Whether this artist page is on screen ([setOnScreen], from the screen's lifecycle). A page covered by another one (still in the
    // back stack) or left in the background matches nothing more and retries nothing until it is shown again: the next artist page
    // opened never waits behind it on the shared search limit. True until the screen says otherwise.
    private val onScreen = MutableStateFlow(true)

    fun setOnScreen(visible: Boolean) {
        onScreen.value = visible
    }

    private suspend fun awaitOnScreen() {
        onScreen.first { it }
    }

    /**
     * [ArtistListResolver.backgroundSearches] for this page's own background matching (Apple's shelves, Spotify's similar artists, the
     * popular songs' order, the own catalogue): a search waits until the page is on screen, and one whose turn comes while the page is
     * covered gives its permit straight back (to the page in front) and waits to be shown again.
     */
    private val pageSearches: Semaphore = object : Semaphore {
        private val shared = ArtistListResolver.backgroundSearches
        override val availablePermits: Int get() = if (onScreen.value) shared.availablePermits else 0

        override suspend fun acquire() {
            while (true) {
                awaitOnScreen()
                shared.acquire()
                if (onScreen.value) return
                shared.release()
            }
        }

        override fun tryAcquire(): Boolean {
            if (!onScreen.value || !shared.tryAcquire()) return false
            if (onScreen.value) return true
            shared.release()
            return false
        }

        override fun release() = shared.release()
    }

    /**
     * Owner 2026-12-03, round 2: «si alguna canción en YouTube existe pero en video pues la agregas de igual manera». The Apple release
     * [album] as a list tile built from its songs ([ArtistListResolver]: song search, then the video); null when the lookup or the
     * searches went unanswered (the run is then retried once), a tile-less result when none of its first songs is on YouTube Music.
     * Round 7: a release only Spotify lists ([ArtistExtraSources.SPOTIFY_ID_PREFIX]) is built from Spotify's songs of it.
     */
    private suspend fun buildAppleRelease(
        album: iad1tya.echo.music.utils.AppleMusicArtistPage.Album,
        store: String,
        artistName: String,
        uploads: Boolean = false,
    ): ArtistExtraSources.Built? {
        val key = releaseKey(album, store) ?: return ArtistExtraSources.Built(null)
        val title = ArtistExtraSources.displayTitle(album.title)
        ArtistListResolver.register(key, title)
        // Owner's order (round 7): official songs first; users' uploads only as the last resort ([uploads]). Review fix: that run looks
        // again for the songs still missing whatever their «missing» marks (set by the official-only pass), also when the list was
        // dropped from memory meanwhile ([iad1tya.echo.music.spotifyimport.UploadedVideoMatch.Allowed.lastResort]).
        withContext(iad1tya.echo.music.spotifyimport.UploadedVideoMatch.Allowed(uploads, lastResort = uploads)) {
            ArtistListResolver.load(context, key, ArtistExtraSources.BUILT_CHECK_TRACKS, background = true)
        }
        val state = ArtistListResolver.state(key).value
        if (state.failed) return null
        if (state.songs.isEmpty()) return ArtistExtraSources.Built(null)
        val year = album.year ?: if (key.kind == ArtistLists.Kind.APPLE_RELEASE) {
            ArtistListResolver.appleRelease(key)?.releaseDate?.take(4)?.toIntOrNull()
        } else {
            null
        }
        return ArtistExtraSources.Built(
            ArtistLists.tile(key, title, artistName, iad1tya.echo.music.utils.AppleMusicArtistPage.artworkUrl(album.artwork), year?.toString()),
        )
    }

    @Volatile private var musicVideosStarted = false

    /**
     * Owner-approved «Videos musicales»: the artist's Apple «Music Videos» ([iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos.keep])
     * matched on YouTube, after Apple's shelves, under the page's searches; a run left midway goes on at the next visit. Rule 7: no
     * search while «Ocultar vídeos» is on (nothing found would be shown) — it starts if that is turned off while the page is open.
     */
    private fun loadMusicVideos(page: ArtistPage) {
        if (musicVideosStarted || !iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos.pending(artistId)) return
        musicVideosStarted = true
        viewModelScope.launch(Dispatchers.IO) {
            appleShelvesDone.join()
            applePageSettled.join()
            context.dataStore.data.first { it[HideVideoSongsKey] != true }
            iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos.load(
                artistId, page.artist.title.trim(), page.artist.id, artistPage?.sections ?: page.sections,
            ) { query ->
                pageSearches.withPermit {
                    YouTube.search(query, YouTube.SearchFilter.FILTER_VIDEO).getOrNull()?.items?.filterIsInstance<SongItem>()
                }
            }
            if (iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos.completed(artistId) != null) noteAnswer(PART_VIDEOS)
        }
    }

    /** The list an Apple release — or, round 7, a release only Spotify lists (`sp:<id>`), or only Deezer (`dz:<id>`) — is built from. */
    private fun releaseKey(album: iad1tya.echo.music.utils.AppleMusicArtistPage.Album, store: String): ArtistLists.Key? =
        if (album.appleId.startsWith(ArtistExtraSources.SPOTIFY_ID_PREFIX)) {
            ArtistLists.spotifyReleaseKey(album.appleId.removePrefix(ArtistExtraSources.SPOTIFY_ID_PREFIX))
        } else if (album.appleId.startsWith(ArtistExtraSources.DEEZER_ID_PREFIX)) {
            ArtistLists.deezerReleaseKey(album.appleId.removePrefix(ArtistExtraSources.DEEZER_ID_PREFIX))
        } else {
            ArtistLists.appleKey(ArtistLists.Kind.APPLE_RELEASE, store, album.appleId)
        }

    private fun loadArtistExtras(page: ArtistPage, guestShelf: Job) {
        if (artistExtrasRequested) return
        val cached = artistExtrasCache[artistId]
        // A complete result is final for the session; a partial one (a search failed) is shown as it is and asked again once.
        if (cached != null && !artistExtrasRetryOwed.remove(artistId)) {
            // Row 1239 (second review, D2): no pass runs, so its «Aparece en» «Ver todo» goes on with the records kept for it.
            page.artist.title.trim().takeIf { it.isNotEmpty() }?.let(::offerKeptGuestBacklog)
            appleShelvesDone.complete()
            appleLatestReady.complete()
            applePageSettled.complete()
            loadMusicVideos(page)
            completeAppleBio(null)
            return
        }
        val name = page.artist.title.trim()
        if (name.isEmpty()) {
            appleShelvesDone.complete()
            appleLatestReady.complete()
            applePageSettled.complete()
            completeAppleBio(null)
            return
        }
        artistExtrasRequested = true
        // Review fix: its iTunes calls wait while the page is covered and give a turn reached meanwhile back (release lookups after
        // the urgent ones: [iad1tya.echo.music.utils.AppleMusicArtistPage.ItunesCaller]).
        viewModelScope.launch(Dispatchers.IO + iad1tya.echo.music.utils.AppleMusicArtistPage.ItunesCaller(urgent = false, visible = onScreen)) {
            // Round 4 («a toda costa»): an unanswered Apple page is asked again after growing pauses while the page is open.
            // Owner 2026-12-03: the page is asked in the app's language — its bio is the web bio's Apple step ([completeAppleBio]).
            val language = iad1tya.echo.music.utils.resolveAppLanguageTag(context)
            // Row 1332: the page proven his on an earlier visit (a namesake of the first iTunes hit) is read directly, with no search.
            val chosenUrl = applePageChoices[artistId]?.chosenUrl
            suspend fun readApplePage() = if (chosenUrl != null) {
                iad1tya.echo.music.utils.AppleMusicArtistPage.fetchPage(chosenUrl, name, language)
            } else {
                iad1tya.echo.music.utils.AppleMusicArtistPage.fetch(name, iad1tya.echo.music.utils.systemRegionCode(), language)
            }
            var firstPage = readApplePage()
            completeAppleBio(firstPage)
            for (pause in APPLE_RESUME_DELAYS_MS) {
                if (firstPage != null) break
                appleShelvesDone.complete()
                appleLatestReady.complete()
                kotlinx.coroutines.delay(pause)
                awaitOnScreen()
                firstPage = readApplePage()
                // Review fix: an answer on a retry is recorded too (else the next day asks Apple again for the bio alone).
                firstPage?.let(::recordAppleBio)
            }
            // Row 1332: the other hits with his exact name from the same search, tried after the first pass when this page is not his.
            val namesakeUrls = firstPage?.namesakeUrls.orEmpty()
            // No Apple page: Spotify/Deezer «Aparece en» still resolve on YouTube Music ([AppleMusicArtistPage.Sections.EMPTY]).
            var apple = firstPage ?: iad1tya.echo.music.utils.AppleMusicArtistPage.Sections.EMPTY
            // Owner 2026-12-08 («compara todas las fuentes… y ahora Deezer»): Deezer's releases, read at most once per page open and
            // kept for the session, alongside Apple's «See All» pages; never waited for (as Spotify's) and never an error on screen.
            val deezerJob = if (deezerReleasesCache.containsKey(artistId)) {
                null
            } else {
                launch {
                    val outcome = iad1tya.echo.music.utils.DeezerDiscography.fetch(name)
                    if (!outcome.failed) deezerReleasesCache[artistId] = outcome.releases
                }
            }
            iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos.keep(artistId, apple.musicVideos)
            loadMusicVideos(page)
            // Round 2 («Esenciales de Apple»): where each editorial playlist's songs are read from once it is opened. Round 4 («quiero
            // todas las playlists de Apple Music»): every one of them is a tile at once — they need no matching to be shown.
            // Row 1221 (review): Apple's playlists are shown once its page is known to be his — at once when his page's own shelves
            // already prove it, else when a pass proved it against his whole YouTube Music catalogue ([appleProven]): a namesake's
            // «Esenciales» are not his.
            var appleProven = false
            fun showPlaylists() {
                for (playlist in apple.playlists) {
                    val key = ArtistLists.appleKey(ArtistLists.Kind.APPLE_PLAYLIST, apple.store, playlist.appleId) ?: continue
                    ArtistListResolver.register(key, playlist.title, playlist.url)
                }
                val proven = appleProven || ArtistExtraSources.provenSameArtist(
                    ArtistExtraSources.catalogTitles(apple),
                    pageProof(page.sections),
                    name,
                )
                // Apple's «Top Songs» go with them: the popular songs' order waits for the first Apple answer that is not null.
                val tiles = ArtistExtraSources.Extras.EMPTY.copy(
                    playlists = if (proven) ArtistExtraSources.playlistTiles(apple) else emptyList(),
                    topSongs = apple.topSongs.take(ArtistPopularOrder.MAX_RANKED),
                )
                _artistExtras.value = (_artistExtras.value ?: cached)?.let { tiles + it } ?: tiles
            }
            showPlaylists()
            // Round 4: the shelves Apple cuts on the artist page («See All»), read in full.
            var completed = iad1tya.echo.music.utils.AppleMusicArtistPage.complete(apple)
            apple = completed.sections
            showPlaylists()
            // Apple's guest albums are compared with the page's «Aparece en» once the iTunes / «feat.» one is built, so a
            // collaboration that shelf already found is not searched again nor shown twice.
            guestShelf.join()
            val sections = artistPage?.sections ?: page.sections
            // Round 4 («lo más rápido posible»): the artist's own YouTube Music releases are compared before any search.
            val ownCatalog = ownCatalogOnce(page.sections)
            // Owner 2026-12-16 («el orden de su discografía de Apple Music… sí o sí»): the first iTunes hit with his exact name may be a
            // namesake's page, which the proof (rows 1039/1221: two titles in common) drops whole; the other exact hits of the same search
            // are tried — at most [APPLE_NAMESAKE_TRIES] — and the first proven one is his. Row 1332: after the first pass (never delaying
            // it), and remembered on the phone ([ArtistCompletedData.ApplePageChoice]): a later visit reads that page directly or tries none.
            val firstAppleId = apple.pageUrl?.let(iad1tya.echo.music.utils.AppleMusicArtistPage::artistIdOf)
            val namesakeTitles = proofTitles(page.sections)
            // Fewer than two own titles can prove no page: nothing more is asked (rule 7).
            val namesakesDue = chosenUrl == null && firstAppleId != null && namesakeUrls.isNotEmpty() && completed.complete &&
                applePageChoices[artistId]?.firstId != firstAppleId && namesakeTitles.size >= 2 &&
                !ArtistExtraSources.provenSameArtist(ArtistExtraSources.catalogTitles(apple), namesakeTitles, name)
            if (!namesakesDue) applePageSettled.complete()
            // Owner 2026-12-03, round 7 («la combinación de los resultados de Spotify, Apple Music y YouTube Music… su discografía
            // completa»): Spotify's releases Apple lacks go through the same completion. Review fix: never waited for — Apple's shelves
            // show at once; a pass run before Spotify answered is not final ([pass]), so the next one takes them.
            // Owner 2026-12-04: the copy kept on the phone due for its daily check ([keptExtras]) is the base the passes add to.
            var previous = cached ?: keptExtras
            var checkingKept = cached == null && keptExtras != null
            // What the last pass left: Apple and YouTube Music answered ([restComplete]); Spotify's read failed for this visit.
            var restComplete = false
            var spotifyFailed = false
            var deezerPending = false
            suspend fun pass(): Boolean {
                // A pass run before Spotify answered is not the last one: the next takes its releases. Review fix: nor one after a read
                // that failed (not cached: the next visit asks again) — only an answer, the artist found or not, counts.
                // Row 1239 (review M1): nor one after a read whose «Aparece en» pages stopped part way ([SpotifyArtistInfo.Outcome.partial]).
                val spotifyRead = spotifyInfoCache[artistId]?.partial == false
                // Review fix: a read that failed this visit (its job over, nothing cached) cannot change before the next one.
                spotifyFailed = !spotifyRead && spotifyJob?.isActive != true
                // Nor one before Deezer answered, nor (review fix, as Spotify's) one after a Deezer read that failed: the next visit asks
                // again, and a check of the copy kept on the phone never drops what Deezer added the day before.
                deezerPending = deezerJob?.isActive == true
                val deezerRead = deezerReleasesCache.containsKey(artistId)
                // Row 1039: Apple's, Spotify's and Deezer's releases complete the discography only when their catalogue is this artist's
                // (found by name, a namesake's otherwise): titles in common with what YouTube Music lists as his.
                // Row 1221 (review): the same own titles as Spotify's latest release ([proofTitles]): his page's own shelves and their
                // «Ver todos» lists, YouTube Music's alone.
                val ownTitles = proofTitles(page.sections)
                val appleTitles = ArtistExtraSources.catalogTitles(apple)
                val appleMine = ArtistExtraSources.provenSameArtist(appleTitles, ownTitles, name)
                if (appleMine) appleProven = true
                // Row 1332: the page chosen on an earlier visit is no longer proven his: the next visit searches again.
                if (chosenUrl != null && !appleMine && appleTitles.isNotEmpty() && ownTitles.size >= 2 && completed.complete) {
                    applePageChoices[artistId] = ArtistCompletedData.ApplePageChoice(firstId = "")
                }
                val appleOwn = if (appleMine) apple else ArtistExtraSources.withoutReleases(apple)
                val spotifyInfo = spotifyInfoCache[artistId]?.info
                val spotifyOwn = spotifyInfo
                    ?.takeIf { ArtistExtraSources.provenSameArtist(ArtistExtraSources.catalogTitles(it), ownTitles, name) }
                val deezerReleases = deezerReleasesCache[artistId].orEmpty()
                val deezerOwn = deezerReleases
                    .takeIf { releases -> ArtistExtraSources.provenSameArtist(releases.map { it.name }, ownTitles, name) }
                    .orEmpty()
                // Row 1221 (review): what an earlier run kept (the copy on the phone, read under another day's titles or an older rule)
                // loses what came from a source that answered now with a catalogue that is not his — even when this run adds nothing.
                val base = previous?.withoutSources(
                    apple = appleTitles.isNotEmpty() && !appleMine,
                    spotify = spotifyInfo != null && spotifyOwn == null,
                    deezer = deezerReleases.isNotEmpty() && deezerOwn.isEmpty(),
                )
                // Second review: what the proof took away from that copy stays away on the phone, even when nothing is left
                // ([extrasProofReplaces]: an empty answer otherwise never replaces a kept one).
                if (base != previous) extrasProofReplaces.add(artistId)
                val stores = ArtistExtraSources.withSpotifyAppearsOn(
                    ArtistExtraSources.withDeezerReleases(
                        ArtistExtraSources.withSpotifyReleases(appleOwn, spotifyOwn?.discography.orEmpty(), name),
                        deezerOwn,
                        name,
                    ),
                    spotifyOwn?.appearsOn.orEmpty(),
                    name,
                ).let { ArtistExtraSources.withoutOwnStoreGuests(it, name) } // Row 1239 (sixth review): his own releases are no guests.
                // Row 1239 (review): the «Aparece en» answers of these records are kept on the phone a week ([keepGuestAnswers]).
                val guestStore = stores.store
                noteGuestKeys(artistId, stores.appearsOn.map { ArtistExtraSources.appearsMemoKey(guestStore, it.appleId) })
                noteGuestRecords(artistId, guestStore, stores.appearsOn)
                val resolved = ArtistExtraSources.resolve(
                    apple = stores,
                    artistName = name,
                    artistChannelId = page.artist.id,
                    artistChannelIds = channelIds(page),
                    sections = sections,
                    searchAlbums = { query -> searchYouTubeAlbums(query) },
                    // Row 1239 (review, rule 7): the page searches only the first «Aparece en» records, after its other matching; the
                    // rest are matched as its «Ver todo» is scrolled, under the same shared limit, their answers kept on the phone.
                    appearsBudget = ArtistExtraSources.APPEARS_PAGE_BUDGET,
                    beforeGuests = { awaitGuestsTurn() },
                    onGuestBacklog = { pending -> offerGuestBacklog(artistId, context, guestStore, name, pending) },
                    searchArtists = { query ->
                        YouTube.search(query, YouTube.SearchFilter.FILTER_ARTIST).getOrNull()
                            ?.items?.filterIsInstance<com.music.innertube.models.ArtistItem>()
                    },
                    // Round 2: an Apple release with no YouTube Music album is built from its songs (and videos) found on YouTube Music —
                    // shown only when some of its first songs are there; the rest are matched when it is opened.
                    buildRelease = { album ->
                        awaitOnScreen()
                        buildAppleRelease(album, apple.store, name)
                    },
                    // The latest release's date: an urgent iTunes turn, only while the page is on screen.
                    releaseDate = { appleId ->
                        awaitOnScreen()
                        withContext(iad1tya.echo.music.utils.AppleMusicArtistPage.ItunesCaller(urgent = true, visible = onScreen)) {
                            ArtistLists.appleKey(ArtistLists.Kind.APPLE_RELEASE, apple.store, appleId)
                                ?.let { ArtistListResolver.appleRelease(it)?.releaseDate }
                        }
                    },
                    // Review fix: the page's next stages (Spotify's similar artists, the popular songs' order, the lists' preload) wait
                    // for the shelves' own searches, not for the releases' lookups, playlists and built lists that come after them.
                    onShelvesMatched = { appleShelvesDone.complete() },
                    // Review fix: Spotify's latest waits for Apple's final one (fallback and date included), not for the shelves.
                    onLatestReady = { appleLatestReady.complete() },
                    searchLimit = pageSearches,
                    ownCatalog = ownCatalog,
                    memo = appleMatchMemo,
                    // Round 4: each item shows up in its shelf as soon as it is matched.
                    onProgress = { partial ->
                        _artistExtras.value = base?.let { partial + it } ?: partial
                        // Row 1239 (fifth review): the releases this pass adds to his shelves, for «Aparece en»'s rule ([guestRuleOf]).
                        noteProgressExtras(artistId, partial)
                    },
                    // Round 5 («si en YouTube un usuario normal lo subió como álbum o como playlist, agrégalo»): a release YouTube Music
                    // has no album for is looked for among the playlists (users' and YouTube Music's own), checked against Apple's songs.
                    // Round 7: the community lists (as the owner searches them: by the album's title, then with the artist), then — only
                    // when those brought no list worth reading (rule 7) — YouTube Music's featured ones.
                    searchPlaylists = { query, featured ->
                        val filter = if (featured) YouTube.SearchFilter.FILTER_FEATURED_PLAYLIST else YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST
                        YouTube.search(query, filter).getOrNull()?.items?.filterIsInstance<com.music.innertube.models.PlaylistItem>()
                    },
                    // The last resort: built with users' uploads of the songs still missing.
                    buildFromUploads = { album ->
                        awaitOnScreen()
                        buildAppleRelease(album, apple.store, name, uploads = true)
                    },
                    // A list that cannot be read (deleted, private, another shape) is no failure of the network: just no songs.
                    // Review fix: an HTTP answer that is no playlist (429, 4xx, 5xx: innertube throws them) or the network is no answer —
                    // asked again on the next pass; only a list that came back unreadable (parse failure, no songs) is «not this one».
                    playlistSongs = { id ->
                        val read = YouTube.playlist(id)
                        val error = read.exceptionOrNull()
                        // A 429, a 401/403 (expired cookies, a bot check), a 5xx or the network: no answer. Any other 4xx
                        // (404, 410: a deleted list; 400) is final — not this one.
                        val status = (error as? io.ktor.client.plugins.ResponseException)?.response?.status?.value
                        when {
                            error == null -> read.getOrNull()?.songs.orEmpty()
                            status == 429 || status == 401 || status == 403 || com.music.innertube.retryableInnerTubeError(error) -> null
                            else -> emptyList()
                        }
                    },
                    // Review fix (rule 7): one answer per release for the session, an empty one too (iTunes knows no songs of it).
                    releaseTracks = { album ->
                        awaitOnScreen()
                        val key = releaseKey(album, apple.store)
                        if (key == null) {
                            emptyList()
                        } else if (key.kind == ArtistLists.Kind.SPOTIFY_RELEASE) {
                            // Round 7: a release only Spotify lists is compared by Spotify's songs (no iTunes turn).
                            ArtistListResolver.spotifyRelease(context, key)
                        } else if (key.kind == ArtistLists.Kind.DEEZER_RELEASE) {
                            ArtistListResolver.deezerRelease(key, ArtistExtraSources.displayTitle(album.title))
                        } else {
                            appleTrackTitles[key.value] ?: ArtistListResolver.appleRelease(key)?.tracks?.also {
                                if (appleTrackTitles.size >= 500) appleTrackTitles.clear()
                                appleTrackTitles[key.value] = it
                            }
                        }
                    },
                    albumSongs = { id -> YouTube.album(id).getOrNull()?.songs },
                )
                // Row 1239 (review): the page's «Aparece en» answers are kept on the phone at once (written only when something is new).
                keepGuestAnswers(context.applicationContext, artistId)
                // Row 1239: counts only (AGENTS rule 4) — Apple's and Spotify's «Aparece en» records, the two joined without repeats, and
                // those found on YouTube Music (only those are shown).
                timber.log.Timber.tag("ArtistExtras").i(
                    "APPEARS_ON apple=%d spotify=%d merged=%d matched=%d",
                    appleOwn.appearsOn.size, spotifyOwn?.appearsOn?.size ?: 0, stores.appearsOn.size, resolved.extras.appearsOn.size,
                )
                // A partial run keeps what an earlier one found. Owner 2026-12-04: a complete run that checks the copy kept on the phone
                // replaces it — what Apple no longer lists goes — never with nothing.
                val checked = checkingKept && resolved.complete && completed.complete && spotifyRead && deezerRead && !resolved.extras.isEmpty
                if (checked) checkingKept = false
                val extras = if (checked) resolved.extras else base?.let { resolved.extras + it } ?: resolved.extras
                previous = extras
                artistExtrasCache[artistId] = extras
                _artistExtras.value = extras
                restComplete = resolved.complete && completed.complete
                return restComplete && spotifyRead && deezerRead
            }
            var complete = pass()
            if (!complete) artistExtrasRetryOwed.add(artistId)
            // The next background stages (the popular songs' order, the lists' preload) go on after the first pass.
            appleShelvesDone.complete()
            appleLatestReady.complete()
            if (namesakesDue) {
                // Row 1332: page reads only (no iTunes search again); a read that went unanswered leaves the choice to the next visit.
                var proven: Triple<String, iad1tya.echo.music.utils.AppleMusicArtistPage.Sections,
                    iad1tya.echo.music.utils.AppleMusicArtistPage.Completed>? = null
                var answered = true
                for (url in namesakeUrls.take(APPLE_NAMESAKE_TRIES)) {
                    awaitOnScreen()
                    val next = iad1tya.echo.music.utils.AppleMusicArtistPage.fetchPage(url, name, language)
                    if (next == null) {
                        answered = false
                        break
                    }
                    val nextCompleted = iad1tya.echo.music.utils.AppleMusicArtistPage.complete(next)
                    if (ArtistExtraSources.provenSameArtist(ArtistExtraSources.catalogTitles(nextCompleted.sections), namesakeTitles, name)) {
                        proven = Triple(url, next, nextCompleted)
                        break
                    }
                    if (!nextCompleted.complete) answered = false
                }
                if (proven != null || answered) {
                    applePageChoices[artistId] = ArtistCompletedData.ApplePageChoice(firstAppleId.orEmpty(), proven?.first)
                    keepCompleted()
                }
                proven?.let { (_, chosenPage, chosenCompleted) ->
                    completed = chosenCompleted
                    apple = completed.sections
                    // Row 1333: his page's videos, bio and address, not the namesake's.
                    iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos.keep(artistId, chosenPage.musicVideos)
                    replaceAppleBio(page, chosenPage)
                }
                applePageSettled.complete()
                if (proven != null) {
                    showPlaylists()
                    complete = pass()
                    if (!complete) artistExtrasRetryOwed.add(artistId)
                }
            }
            // Round 4 («nunca te rindas»): what went unanswered (a 429, no network) is asked again after growing pauses while the page
            // is open — only that: [appleMatchMemo] keeps every answer. Still unanswered after the last one: asked again on the next visit.
            for (pause in APPLE_RESUME_DELAYS_MS) {
                // Review fix: only Spotify's failed read left — no pass can change it this visit; the debt stays for the next one.
                // Review fix: nor while only failed reads (Spotify's, Deezer's) are left.
                if (complete || (restComplete && (spotifyFailed || spotifyInfoCache[artistId] != null) && !deezerPending)) break
                kotlinx.coroutines.delay(pause)
                awaitOnScreen()
                if (!completed.complete) {
                    completed = iad1tya.echo.music.utils.AppleMusicArtistPage.complete(completed.sections, completed)
                    apple = completed.sections
                    showPlaylists()
                }
                complete = pass()
            }
            if (complete) {
                artistExtrasRetryOwed.remove(artistId)
                noteAnswer(PART_EXTRAS)
            }
        }.invokeOnCompletion {
            appleShelvesDone.complete()
            appleLatestReady.complete()
            applePageSettled.complete()
        }
    }

    // Row 1221 (review): [ownYouTubeCatalog], read once a page for the shelves' matching and every identity check of the stores.
    private var ownCatalogRead: kotlinx.coroutines.Deferred<List<com.music.innertube.models.AlbumItem>>? = null

    private suspend fun ownCatalogOnce(sections: List<ArtistSection>): List<com.music.innertube.models.AlbumItem> =
        synchronized(this) {
            ownCatalogRead ?: viewModelScope.async(Dispatchers.IO) { ownYouTubeCatalog(sections) }.also { ownCatalogRead = it }
        }.await()

    /**
     * Row 1221 (review): what proves an Apple page, a Spotify profile or Deezer's list is this artist's — the titles of his page's own
     * shelves ([sections] as YouTube sent them; no guest shelf) and of their «Ver todos» lists ([ownCatalogOnce]): YouTube Music's alone.
     * The shelves and Spotify's latest release ask the same; noted for his «Ver todos» lists ([ArtistHomonyms.noteProof]).
     */
    private suspend fun proofTitles(sections: List<ArtistSection>): List<String> {
        ArtistHomonyms.noteProof(artistId, ownCatalogOnce(sections))
        return pageProof(sections).toList()
    }

    /**
     * Row 1221 (second review): the proof without his «Ver todos» lists (no network): [sections] — the shelves YouTube Music sent for
     * his channel ([sentSections]), never one the app built («Videos oficiales» is searched by his NAME: a namesake's clips) — noted with
     * what was noted before, without the albums the namesake rule hides ([ArtistHomonyms.proofTitles]).
     */
    private fun pageProof(sections: List<ArtistSection>): Set<String> {
        ArtistHomonyms.noteProof(artistId, ArtistExtraSources.ownItemsOf(sections))
        return ArtistHomonyms.proofTitles(artistId)
    }

    /**
     * Row 1221 (second review): the page's shelves as YouTube Music sent them for this channel (hide settings applied), before the app
     * adds any («Aparece en», «Videos oficiales», the stores' shelves): the only ones that prove whose a store's catalogue is.
     */
    @Volatile private var sentSections: List<ArtistSection> = emptyList()

    /**
     * Row 1221 (third review): this artist's channel ids — the one navigated to, the page's own and the one it resolved to. Fifth
     * review: YouTube channels only («UC…»): a library row's own id (`LA…`) is in no credit, and alone it would turn every hit away.
     */
    private fun channelIds(page: ArtistPage?): Set<String> {
        val ids = listOfNotNull(artistId, resolvedChannelIds[artistId], page?.artist?.id, page?.artist?.channelId).filterTo(HashSet()) { it.startsWith("UC") }
        // Noted for his «Ver todos» lists, opened by this page's route id ([ArtistChannels]).
        ArtistChannels.note(artistId, ids)
        return ids
    }

    /**
     * Row 1221 (third review): [sections] with each guest shelf's songs credited to this artist only ([iad1tya.echo.music.ui.screens
     * .artist.ArtistDiscography.guestCredits]); its albums and lists stay (YouTube Music's own). A shelf left with nothing goes.
     */
    private fun creditedGuests(sections: List<ArtistSection>, page: ArtistPage): List<ArtistSection> {
        val name = page.artist.title.trim()
        if (name.isEmpty()) return sections
        val ids = channelIds(page)
        return sections.mapNotNull { section ->
            if (!iad1tya.echo.music.ui.newui.isArtistGuestSectionTitle(section.title)) return@mapNotNull section
            val kept = section.items.filter {
                it !is SongItem || iad1tya.echo.music.ui.screens.artist.ArtistDiscography.guestCredits(it, ids, name)
            }
            when {
                kept.size == section.items.size -> section
                kept.isEmpty() -> null
                else -> section.copy(items = kept)
            }
        }
    }

    // Row 1221 (third review): the shelves the screen last asked [probeEditions] about, asked again once the page's own proof is known.
    private var probedSections: List<ArtistSection>? = null

    /**
     * Round 4: the artist's own releases YouTube Music has beyond the page's shelves — each own album / single shelf's «Ver todos» list
     * (its first [OWN_CATALOG_PAGES] pages, under the page's shared search limit) and the library's albums of this artist — for
     * [ArtistExtraSources.resolve] to match Apple's releases without a search. Empty on any failure (the releases are then searched).
     */
    private suspend fun ownYouTubeCatalog(sections: List<ArtistSection>): List<com.music.innertube.models.AlbumItem> {
        val out = ArrayList<com.music.innertube.models.AlbumItem>()
        val shelves = sections.filter { section ->
            section.moreEndpoint != null && section.items.isNotEmpty() &&
                section.items.all { it is com.music.innertube.models.AlbumItem } &&
                !iad1tya.echo.music.ui.newui.isArtistGuestSectionTitle(section.title)
        }
        for (shelf in shelves) {
            val endpoint = shelf.moreEndpoint ?: continue
            val first = pageSearches.withPermit { YouTube.artistItems(endpoint).getOrNull() } ?: continue
            out += first.items.filterIsInstance<com.music.innertube.models.AlbumItem>()
            var continuation = first.continuation
            var pages = 1
            while (continuation != null && pages < OWN_CATALOG_PAGES) {
                val token = continuation
                val next = pageSearches.withPermit { YouTube.artistItemsContinuation(token).getOrNull() } ?: break
                out += next.items.filterIsInstance<com.music.innertube.models.AlbumItem>()
                continuation = next.continuation
                pages++
            }
        }
        runCatching { database.artistAlbumsPreview(artistId, Int.MAX_VALUE).first() }.getOrNull().orEmpty()
            .filter { !it.album.isLocal && !it.album.isUploaded && it.album.id.startsWith("MPRE") }
            .mapNotNullTo(out) { album ->
                com.music.innertube.models.AlbumItem(
                    browseId = album.album.id,
                    playlistId = album.album.playlistId ?: return@mapNotNullTo null,
                    title = album.album.title,
                    artists = album.artists.map { com.music.innertube.models.Artist(it.name, it.id) },
                    year = album.album.year,
                    thumbnail = album.album.thumbnailUrl.orEmpty(),
                )
            }
        return out.distinctBy { it.id }
    }

    // Owner 2026-12-03, round 3: «el último lanzamiento de cada artista, lo compare de YouTube Music, Apple Music y Spotify Music y que
    // ponga el que tiene la fecha más reciente». Spotify's latest release ([iad1tya.echo.music.spotify.SpotifyArtistInfo.Info.latestRelease],
    // from the Spotify page read once for the artist) on YouTube Music, matched as Apple's is; the screen compares the three dates
    // ([iad1tya.echo.music.ui.newui.ArtistLatestRelease.newestSource]). Null while loading, when Spotify has none or it is not on YouTube
    // Music. Starts from the session cache.
    private val _spotifyLatest = MutableStateFlow(spotifyLatestCache[artistId]?.latest)
    val spotifyLatest: StateFlow<ArtistExtraSources.Latest?> = _spotifyLatest
    private var spotifyLatestRequested = false

    /** Spotify's release [release] as a list tile built from its songs, as [buildAppleRelease] builds Apple's. */
    private suspend fun buildSpotifyRelease(
        release: iad1tya.echo.music.spotify.SpotifyArtistInfo.Release,
        artistName: String,
    ): ArtistExtraSources.Built? {
        val key = ArtistLists.spotifyReleaseKey(release.id) ?: return ArtistExtraSources.Built(null)
        ArtistListResolver.register(key, release.name)
        // Review fix: official songs only, as Apple's built releases (the matches are kept for the session; users' uploads are the
        // last resort, never taken while building).
        withContext(iad1tya.echo.music.spotifyimport.UploadedVideoMatch.Allowed(false)) {
            ArtistListResolver.load(context, key, ArtistExtraSources.BUILT_CHECK_TRACKS, background = true)
        }
        if (ArtistListResolver.state(key).value.let { !it.failed && it.songs.isEmpty() }) {
            // Review fix: the latest release has no playlist step — a single YouTube Music only has as a user's upload is looked for
            // with the uploads' last resort (the official pass's «missing» marks ignored), as an Apple release's step 4; else its
            // tile-less answer would be kept for the session.
            withContext(iad1tya.echo.music.spotifyimport.UploadedVideoMatch.Allowed(true, lastResort = true)) {
                ArtistListResolver.load(context, key, ArtistExtraSources.BUILT_CHECK_TRACKS, background = true)
            }
        }
        val state = ArtistListResolver.state(key).value
        if (state.failed) return null
        if (state.songs.isEmpty()) return ArtistExtraSources.Built(null)
        return ArtistExtraSources.Built(ArtistLists.tile(key, release.name, artistName, release.artwork, release.year?.toString()))
    }

    private fun loadSpotifyLatest(page: ArtistPage, guestShelf: Job) {
        if (spotifyLatestRequested) return
        if (spotifyLatestCache.containsKey(artistId)) {
            // Another page of the same artist may have filled the session cache after this one started from it.
            _spotifyLatest.value = spotifyLatestCache[artistId]?.latest
            return
        }
        val name = page.artist.title.trim()
        if (name.isEmpty()) return
        spotifyLatestRequested = true
        viewModelScope.launch(Dispatchers.IO) {
            // No request of its own for the Spotify page: the one [loadSpotify] reads (or its session cache).
            spotifyJob?.join()
            // Review fix: Spotify answered with no latest release (or one not newer than Apple's): that is the answer — the copy kept on
            // the phone stops showing it. Unanswered: the kept one stays.
            fun settleNone() {
                spotifyLatestCache[artistId] = ArtistExtraSources.LatestResolved(null, complete = true)
                noteAnswer(PART_LATEST)
                _spotifyLatest.value = null
            }
            val outcome = spotifyInfoCache[artistId] ?: return@launch
            // Row 1039: a namesake's profile (no titles in common with the artist's page) brings no latest release.
            // Row 1221 (review): against the same own titles as the shelves ([proofTitles]) — a profile proven for one is for the other.
            val ownTitles = proofTitles(page.sections)
            val own = outcome.info?.takeIf { ArtistExtraSources.provenSameArtist(ArtistExtraSources.catalogTitles(it), ownTitles, name) }
            val release = own?.latestRelease ?: return@launch settleNone()
            val date = release.releaseDate ?: release.year?.toString()
            guestShelf.join()
            appleLatestReady.join()
            // A tie goes to Apple: Spotify's is looked for only when it is known to be newer than Apple's latest.
            val apple = _artistExtras.value?.latest
            if (apple != null && !iad1tya.echo.music.ui.newui.ArtistLatestRelease.isNewer(
                    iad1tya.echo.music.ui.newui.ArtistLatestRelease.Dated(date, release.year),
                    iad1tya.echo.music.ui.newui.ArtistLatestRelease.Dated(apple.releaseDate, ArtistExtraSources.releaseYear(apple.item)),
                )
            ) {
                // Review fix: settled only against Apple's live answer; a latest painted from a kept copy proves nothing.
                if (artistExtrasCache.containsKey(artistId)) settleNone()
                return@launch
            }
            val resolved = ArtistExtraSources.resolveLatest(
                title = release.name,
                year = release.year,
                releaseDate = date,
                artistName = name,
                sections = artistPage?.sections ?: page.sections,
                searchAlbums = { query ->
                    YouTube.search(query, YouTube.SearchFilter.FILTER_ALBUM).getOrNull()
                        ?.items?.filterIsInstance<com.music.innertube.models.AlbumItem>()
                },
                buildRelease = { buildSpotifyRelease(release, name) },
                searchLimit = pageSearches,
                channelIds = channelIds(page),
            )
            // A request that went unanswered is asked again on the next visit; an answer (found or not) is kept for the session.
            if (resolved.complete) {
                spotifyLatestCache[artistId] = resolved
                noteAnswer(PART_LATEST)
            }
            // Owner 2026-12-04: an unanswered request never takes away the latest release shown from the copy kept on the phone.
            if (resolved.complete || resolved.latest != null) _spotifyLatest.value = resolved.latest
        }
    }

    // Owner 2026-12-03, round 2: the artist's public Spotify page ([iad1tya.echo.music.spotify.SpotifyArtistInfo]) — read with an
    // anonymous token when Spotify is not connected, so it works for everyone. Null while loading, when the network failed or when
    // Spotify has no artist of that name: the page is then as before. Starts from the session cache (no layout jump on the way back).
    private val _spotifyInfo = MutableStateFlow(spotifyInfoCache[artistId]?.info)
    val spotifyInfo: StateFlow<iad1tya.echo.music.spotify.SpotifyArtistInfo.Info?> = _spotifyInfo
    private var spotifyRequested = false
    private var spotifyJob: Job? = null

    // Owner 2026-12-03: «agrega la playlist que crea Spotify de cada artista, "This Is" + el nombre del artista». The tile of
    // [iad1tya.echo.music.ui.screens.artist.ArtistThisIs], from the Spotify page's own lists. Null until found or when Spotify has none.
    private val _thisIsTile = MutableStateFlow(
        spotifyInfoCache[artistId]?.info?.thisIs?.let(iad1tya.echo.music.ui.screens.artist.ArtistThisIs::tileOf),
    )
    val thisIsTile: StateFlow<com.music.innertube.models.PlaylistItem?> = _thisIsTile

    // Owner 2026-12-03, round 2: «que en "Aparece en" salga el apartado de Spotify donde dice "Se incluye en"». The playlists the Spotify
    // page lists the artist in, as list tiles (their songs are matched only when one is opened).
    private val _includedInTiles = MutableStateFlow(includedInTilesOf(spotifyInfoCache[artistId]?.info))
    val includedInTiles: StateFlow<List<com.music.innertube.models.PlaylistItem>> = _includedInTiles

    // Owner 2026-12-06 (X1): the foot of one of this page's lists of another platform offers its other lists and related artists.
    init {
        viewModelScope.launch {
            // Row 1717 (owner 2026-12-20: «no son de acuerdo al contenido»): Spotify's «Se incluye en» lists are other people's lists
            // the artist appears in, about anything: never his foot's own lists.
            combine(_thisIsTile, _artistExtras, _spotifyInfo) { thisIs, extras, info ->
                ExternalListFooter.ArtistContext(
                    lists = listOfNotNull(thisIs) + extras?.playlists.orEmpty(),
                    spotifyRelated = info?.relatedArtists.orEmpty(),
                    appleSimilar = extras?.similarArtists.orEmpty().map { it.title },
                )
            }.distinctUntilChanged().collect { ExternalListFooter.registerArtist(artistId, it) }
        }
    }

    private fun includedInTilesOf(info: iad1tya.echo.music.spotify.SpotifyArtistInfo.Info?) =
        info?.includedIn.orEmpty().mapNotNull { playlist ->
            val key = iad1tya.echo.music.ui.screens.artist.ArtistLists.spotifyKey(playlist.id) ?: return@mapNotNull null
            ArtistListResolver.register(key, playlist.name)
            iad1tya.echo.music.ui.screens.artist.ArtistLists.tile(
                key = key,
                title = playlist.name,
                author = playlist.owner?.displayName,
                thumbnail = playlist.images.filter { it.url.isNotBlank() }.maxByOrNull { it.width ?: 0 }?.url,
            )
        }

    // Owner-approved idea «Populares en orden real»: Spotify's top tracks (Apple's «Top Songs» when Spotify has none) as the order of
    // the popular songs — see [iad1tya.echo.music.ui.screens.artist.ArtistPopularOrder]. Null while loading or when neither has any:
    // YouTube Music's order then stays.
    private val _popularRanking = MutableStateFlow(popularRankingCache[artistId])
    val popularRanking: StateFlow<ArtistPopularOrder.Ranking?> = _popularRanking
    private var popularRankingRequested = false

    private fun loadPopularRanking(page: ArtistPage, popularExpansion: Job) {
        if (popularRankingRequested) return
        val name = page.artist.title.trim()
        if (popularRankingCache.containsKey(artistId) || name.isEmpty()) {
            popularOrderDone.complete()
            return
        }
        popularRankingRequested = true
        viewModelScope.launch(Dispatchers.IO) {
            spotifyJob?.join()
            val ranked = spotifyInfoCache[artistId]?.info?.topTracks.orEmpty().take(ArtistPopularOrder.MAX_RANKED).ifEmpty {
                // Apple's shelf comes with the other Apple shelves (bounded wait: no Apple answer, no Apple order).
                val apple = withTimeoutOrNull(APPLE_TOP_SONGS_WAIT_MS) { artistExtras.first { it != null } }?.topSongs.orEmpty()
                apple.take(ArtistPopularOrder.MAX_RANKED).map { title ->
                    iad1tya.echo.music.spotify.models.SpotifyTrack(
                        name = title,
                        artists = listOf(iad1tya.echo.music.spotify.models.SpotifySimpleArtist(name = name)),
                    )
                }
            }
            if (ranked.isEmpty()) return@launch
            // The ranked songs YouTube Music's popular list lacks are looked for on YouTube Music (at most [POPULAR_MATCHES], strict
            // matching), once Apple's shelves are done (bounded wait) and under the page's shared search limit.
            popularExpansion.join()
            val youTube = _expandedPopularSongs.value.ifEmpty {
                (artistPage ?: page).sections.firstOrNull { isPopularSongsSection(it) }?.items.orEmpty().filterIsInstance<SongItem>()
            }
            val shownKeys = youTube.mapTo(HashSet()) { ArtistPopularOrder.songKey(it.title) }
            val missing = ranked.filter { ArtistPopularOrder.songKey(it.name) !in shownKeys }.distinctBy { ArtistPopularOrder.songKey(it.name) }
                .take(POPULAR_MATCHES)
            val matched = if (missing.isEmpty()) {
                emptyList()
            } else {
                withTimeoutOrNull(APPLE_TOP_SONGS_WAIT_MS) { appleShelvesDone.join() }
                iad1tya.echo.music.spotifyimport.SpotifyImportRepository.get(context)
                    .matchExternalTracks(missing, limit = missing.size, backgroundLimit = pageSearches)
            }
            val extra = missing.zip(matched).mapNotNull { (track, match) ->
                match?.let(ArtistListResolver::songOf)?.takeIf { !it.isVideoSong }?.let { ArtistPopularOrder.songKey(track.name) to it }
            }.toMap()
            val ranking = ArtistPopularOrder.Ranking(ranked.map { ArtistPopularOrder.songKey(it.name) }.distinct(), extra)
            popularRankingCache[artistId] = ranking
            // Review fix: kept on the phone only from a complete source — Spotify answered and Apple's shelves finished answering.
            if (spotifyInfoCache[artistId] != null && appleShelvesDone.isCompleted && artistExtrasCache.containsKey(artistId) &&
                artistId !in artistExtrasRetryOwed
            ) {
                noteAnswer(PART_RANKING)
            }
            _popularRanking.value = ranking
        }.invokeOnCompletion { popularOrderDone.complete() }
    }

    // Owner 2026-12-03, round 4: «En "A los fans también les podría interesar" quiero que esos artistas se complementen con los de Apple
    // Music más los de YouTube Music más los de Spotify, sin repetir a ninguno». Spotify's related artists (the same Spotify page
    // [loadSpotify] reads, no request of its own) matched on YouTube Music; the screen adds them after YouTube Music's and Apple's
    // ([ArtistExtraSources.merge]). Fills in as they are matched; starts from the session cache.
    private val _spotifySimilar = MutableStateFlow(spotifySimilarCache[artistId].orEmpty())
    val spotifySimilar: StateFlow<List<com.music.innertube.models.ArtistItem>> = _spotifySimilar
    private var spotifySimilarRequested = false

    private fun loadSpotifySimilar(page: ArtistPage) {
        if (spotifySimilarRequested) return
        val name = page.artist.title.trim()
        if (spotifySimilarCache.containsKey(artistId) || name.isEmpty()) {
            spotifySimilarFirstPass.complete()
            return
        }
        spotifySimilarRequested = true
        viewModelScope.launch(Dispatchers.IO) {
            spotifyJob?.join()
            val related = spotifyInfoCache[artistId]?.info?.relatedArtists.orEmpty()
            if (related.isEmpty()) return@launch
            // Apple's similar artists first: a name they already brought is not searched again.
            appleShelvesDone.join()
            val order = related.map { it.name }
            suspend fun pass(): Boolean {
                val known = (artistPage ?: page).sections.flatMap { it.items }.filterIsInstance<com.music.innertube.models.ArtistItem>() +
                    _artistExtras.value?.similarArtists.orEmpty()
                val resolved = ArtistExtraSources.resolveSimilar(
                    candidates = related.map { it.spotifyId to it.name },
                    memoPrefix = "spotify",
                    artistName = name,
                    artistChannelId = page.artist.id,
                    known = known,
                    searchArtists = { query ->
                        YouTube.search(query, YouTube.SearchFilter.FILTER_ARTIST).getOrNull()
                            ?.items?.filterIsInstance<com.music.innertube.models.ArtistItem>()
                    },
                    searchLimit = pageSearches,
                    memo = appleMatchMemo,
                    // A resumed pass keeps what an earlier one showed, in Spotify's order (no artist vanishes and comes back).
                    onProgress = { found -> _spotifySimilar.update { ArtistExtraSources.keepingEarlier(order, it, found) } },
                )
                // Review fix: a complete pass drops the artists painted from the kept copy that Spotify no longer relates.
                val artists = _spotifySimilar.updateAndGet { current ->
                    val earlier = if (resolved.complete) current.filter { it.id !in keptSimilarIds } else current
                    ArtistExtraSources.keepingEarlier(order, earlier, resolved.artists)
                }
                if (resolved.complete) {
                    spotifySimilarCache[artistId] = artists
                    noteAnswer(PART_SIMILAR)
                }
                return resolved.complete
            }
            // What went unanswered is asked again after the same growing pauses as Apple's shelves (the memo keeps every answer).
            val firstComplete = pass()
            spotifySimilarFirstPass.complete()
            if (firstComplete) return@launch
            for (pause in APPLE_RESUME_DELAYS_MS) {
                kotlinx.coroutines.delay(pause)
                awaitOnScreen()
                if (pass()) break
            }
        }.invokeOnCompletion { spotifySimilarFirstPass.complete() }
    }

    /**
     * Row 1239 (second review, D2): the page kept on the phone (or this session's answer) is final, so no pass offers its «Aparece en»
     * backlog: it is offered from the records kept with it — those no answer covers yet — unless one is already waiting. Third review:
     * only those a pass would search ([ArtistExtraSources.appearsCandidates]: none the page's guest shelves show by title).
     */
    private fun offerKeptGuestBacklog(name: String) {
        if (iad1tya.echo.music.ui.screens.artist.ArtistGuestBacklog.hasMore(artistId)) return
        val kept = guestRecordsByArtist[artistId] ?: return
        val pending = kept.records
            .filter { appleMatchMemo.lookup(ArtistExtraSources.appearsMemoKey(kept.store, it.appleId)) == null }
            .map { it.toAlbum() }
            .let { ArtistExtraSources.appearsCandidates(it, artistPage?.sections.orEmpty()) }
        // Third review: their answers are kept on the phone too ([keepGuestAnswers] keeps those of [guestKeys]), or a restart loses them.
        noteGuestKeys(artistId, pending.map { ArtistExtraSources.appearsMemoKey(kept.store, it.appleId) })
        offerGuestBacklog(artistId, context, kept.store, name, pending)
    }

    /**
     * Row 1239 (review, rule 7): the page's «Aparece en» searches wait for its other matching — Apple's shelves, Spotify's similar
     * artists' first pass, the popular songs' order — so they never delay them; at most [GUESTS_WAIT_MS].
     */
    private suspend fun awaitGuestsTurn() {
        withTimeoutOrNull(GUESTS_WAIT_MS) {
            appleShelvesDone.join()
            spotifySimilarFirstPass.join()
            popularOrderDone.join()
        }
    }

    private fun loadSpotify(page: ArtistPage) {
        val name = page.artist.title.trim()
        if (name.isEmpty() || spotifyRequested) return
        spotifyRequested = true
        spotifyJob = viewModelScope.launch(Dispatchers.IO) {
            // A miss is remembered for the session; a request that went unanswered is asked again on the next visit. Row 1239 (review
            // M1): so is one whose «Aparece en» pages stopped part way — shown meanwhile, never kept on the phone as complete.
            val earlier = spotifyInfoCache[artistId]
            val outcome = earlier?.takeUnless { it.partial }
                ?: iad1tya.echo.music.spotify.SpotifyArtistInfo.fetch(context, name, withAppearsOn = true).let {
                    if (it.failed) return@let earlier ?: it
                    spotifyInfoCache[artistId] = it
                    if (!it.partial) noteAnswer(PART_SPOTIFY)
                    it
                }
            val info = outcome.info ?: return@launch
            _spotifyInfo.value = info
            _includedInTiles.value = includedInTilesOf(info)
            val thisIs = info.thisIs ?: return@launch
            _thisIsTile.value = iad1tya.echo.music.ui.screens.artist.ArtistThisIs.tileOf(thisIs)
            // «Trata de precargarla en segundo plano»: preloaded first of the page's lists ([preloadLists]).
            val listKey = iad1tya.echo.music.ui.screens.artist.ArtistLists.spotifyKey(thisIs.id) ?: return@launch
            ArtistListResolver.register(listKey, thisIs.name)
        }
    }

    private var listsPreloadStarted = false

    /**
     * Owner 2026-12-03: «esas playlists o discos que pone de retorno en el artista las tiene que cargar en segundo plano». Every list tile
     * of the page (the «This Is», Apple's playlists, the releases built from their songs, «Se incluye en») is matched while the page is
     * open, as its last background stage (after Apple's shelves and the popular songs' order), one list at a time and behind any list on
     * screen ([ArtistListResolver.preload]): first the first screenful of each, then to their end the «This Is», the first
     * [ArtistListResolver.PRELOAD_FULL_PLAYLISTS] Apple playlists and the releases, and the other lists (the further Apple playlists, «Se
     * incluye en») as far as [ArtistListResolver.PRELOAD_REST]. Every tile stays on the page. Leaving the page pauses it; what was
     * matched stays.
     */
    private fun preloadLists() {
        if (listsPreloadStarted) return
        listsPreloadStarted = true
        viewModelScope.launch(Dispatchers.IO) {
            spotifyJob?.join()
            popularOrderDone.join()
            appleShelvesDone.join()
            // Review fix: the shelves are done before the releases built from their songs, the users' playlists accepted and Apple's
            // latest come: the page's lists are followed as they arrive, each new one preloaded once, the same way.
            val started = HashSet<iad1tya.echo.music.ui.screens.artist.ArtistLists.Key>()
            // Review fix: Spotify's latest is followed too — it can win «Último lanzamiento» after the last extras emission.
            kotlinx.coroutines.flow.combine(_artistExtras, _spotifyLatest) { e, s -> e to s }.collect { (extras, spotify) ->
                val playlists = extras?.playlists.orEmpty()
                val fullTiles = listOfNotNull(_thisIsTile.value) + playlists.take(ArtistListResolver.PRELOAD_FULL_PLAYLISTS) +
                    listOfNotNull(extras?.latest?.item, spotify?.item)
                val full = fullTiles.mapNotNull { iad1tya.echo.music.ui.screens.artist.ArtistLists.keyOf(it) }.distinct()
                // Review fix (rule 7): every Apple release with no YouTube Music album is now a built list — they are «rest», not
                // matched to the end in the background (the latest release still is).
                val rest = (playlists.drop(ArtistListResolver.PRELOAD_FULL_PLAYLISTS) + _includedInTiles.value +
                    extras?.albums.orEmpty() + extras?.singles.orEmpty() + extras?.compilations.orEmpty() + extras?.liveLists.orEmpty())
                    .mapNotNull { iad1tya.echo.music.ui.screens.artist.ArtistLists.keyOf(it) }.distinct() - full.toSet()
                val newFull = full.filter { started.add(it) }
                val newRest = rest.filter { started.add(it) }
                // Only while the page is on screen ([setOnScreen]): covered or in the background, the list being matched stops (it
                // keeps what it found) and goes on from there when the page is shown again.
                for (key in newFull + newRest) whileOnScreen { ArtistListResolver.preload(context, key, ArtistListResolver.PRELOAD_TRACKS) }
                for (key in newFull) whileOnScreen { ArtistListResolver.preload(context, key, ArtistListResolver.ALL) }
                for (key in newRest) whileOnScreen { ArtistListResolver.preload(context, key, ArtistListResolver.PRELOAD_REST) }
            }
        }
    }

    /** Runs [block] while the page is on screen: stopped when it is covered, run again when it is shown, until it ends. */
    private suspend fun whileOnScreen(block: suspend () -> Unit) {
        while (true) {
            awaitOnScreen()
            val ended = coroutineScope {
                val work = async { block() }
                val watcher = launch {
                    onScreen.first { !it }
                    work.cancel()
                }
                val outcome = runCatching { work.await() }
                watcher.cancel()
                outcome.exceptionOrNull() !is kotlinx.coroutines.CancellationException
            }
            currentCoroutineContext().ensureActive()
            if (ended) return
        }
    }

    /**
     * Load (once per artist name per session) the iTunes release dates that break same-year ties on the
     * «Último lanzamiento» card. Two stores at most (US + the device's own region), the same public
     * search the discography screen already uses; the result is cached for the whole session so reopening
     * the artist costs nothing. Called only by the Aura artist screen — the classic one has no such card.
     */
    fun loadLatestReleaseDates(artistName: String) {
        val name = artistName.trim()
        if (name.isEmpty() || latestReleaseDatesFor == name) return
        latestReleaseDatesFor = name
        releaseDatesCache[name.lowercase()]?.let {
            _latestReleaseDates.value = it
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val stores = listOf("us", iad1tya.echo.music.utils.systemRegionCode()).distinct()
            val hits = coroutineScope {
                stores.map { store ->
                    // Row 1039 (review): the session's shared answers — the namesake check reads these two stores too.
                    async { ArtistHomonyms.catalogue(name, store, paced = false).orEmpty() }
                }.awaitAll().flatten()
            }
            // Nothing came back (offline, iTunes down, unknown artist): leave the card on shelf order and
            // do NOT cache the miss — the next visit retries.
            if (hits.isEmpty()) return@launch
            val index = iad1tya.echo.music.ui.newui.ArtistLatestRelease.DateIndex.build(
                hits.map { Triple(reconKey(it.title), isEpOrSingle(it.title), it.releaseDate) },
            )
            releaseDatesCache[name.lowercase()] = index
            if (latestReleaseDatesFor == name) _latestReleaseDates.value = index
        }
    }

    val libraryArtist = database.artist(artistId)
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    /** Row 2332: the whole artist on YouTube Music, when this page is of the user's own files; null while unknown or when there is none. */
    val fullArtistId = libraryArtist
        .map { it?.artist?.name?.takeIf { iad1tya.echo.music.localmedia.isLocalArtistId(artistId) } }
        .distinctUntilChanged()
        .map { name -> name?.let { iad1tya.echo.music.cloud.CloudStreamingLink.artistId(it) } }
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    /** Row 2383: the page of [fullArtistId], only for the «Acerca de» of an artist of the user's own files; its music is never drawn there. */
    val ownAboutPage: StateFlow<ArtistPage?> = fullArtistId
        .map { id -> id?.let { ownAboutPageOf(it) } }
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    private suspend fun ownAboutPageOf(id: String): ArtistPage? {
        // As in [loadFallbackBio]: nothing is asked for while the description is hidden.
        context.dataStore.data.first { it[iad1tya.echo.music.constants.ShowArtistDescriptionKey] ?: true }
        val page = pageCache[id] ?: ArtistPageCache.load(context, id)
            ?: withContext(Dispatchers.IO) { YouTube.artist(id) }.getOrNull()?.also { ArtistPageCache.save(context, id, it) }
            ?: return null
        // The own page settled without asking anyone: Aura's sentence waits for this search.
        if (!fallbackBioRequested) _fallbackBioSettled.value = false
        loadFallbackBio(page)
        return page
    }

    // The ONE answer to "is this artist subscribed?" for both artist screens. It reads the deliberate-
    // follow column (`followedByUserAt`, registry #154) of EVERY spelling of this channel id, not only
    // the id the page was opened under: the library sync stores the account's artists under the id
    // YouTube lists them with, which is not always the one a song or an album links to. Only a tap and
    // the library sync's subscription read-back write that column; opening a page never does (row 700).
    // Row 2316: and of the channel the page's button subscribes, which is usually another id: a follow made on another device is
    // stored under it, and the open page must show it.
    val isSubscribed = snapshotFlow { artistPage?.artist?.channelId }
        .flatMapLatest { channel ->
            database.isAnyArtistFollowed((ArtistSyncPolicy.aliasIds(artistId) + channel?.let(ArtistSyncPolicy::aliasIds).orEmpty()).distinct())
        }
        .let { byId ->
            // Row 2330: an artist of the user's own files has no channel; its name tells.
            if (!iad1tya.echo.music.localmedia.isLocalArtistId(artistId)) byId
            else combine(byId, libraryArtist.flatMapLatest { database.isNameFollowed(it?.artist?.name.orEmpty()) }) { id, name -> id || name }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, false)

    /**
     * The follow button. Subscribed (under any spelling of the id) -> unfollow every row that carries
     * the follow, so the button cannot get stuck on "Suscrito"; otherwise follow the row for this id
     * (or insert one built from the page). Same `toggleLike` as ever, so the live YouTube call and the
     * `confirmArtistUnsubscribed` write-back are untouched.
     */
    fun toggleSubscription() {
        val pageArtist = artistPage?.artist
        // Row 700: one tap at a time, and only against the state the button showed — a second tap that
        // lands before the first one's write is dropped instead of toggling straight back. Row 716: the
        // check runs inside the toggle's transaction, and the guard is held until that write is committed.
        val shownFollowed = isSubscribed.value
        if (!toggleInFlight.compareAndSet(false, true)) return
        // Row 2330: an own artist's channel may have to be looked up first; leaving the page does not lose the tap.
        val own = iad1tya.echo.music.localmedia.isLocalArtistId(artistId)
        (if (own) context.applicationScope else viewModelScope).launch(Dispatchers.IO) {
            try {
                libraryArtist.value?.artist?.takeIf { own }?.let {
                    database.toggleOwnArtistFollow(it, shownFollowed)
                    return@launch
                }
                // Shared with the artist menus (utils/ArtistFollowToggle.kt): one definition of the tap.
                database.toggleArtistFollow(
                    artistId,
                    pageArtist?.let {
                        ArtistEntity(id = it.id, name = it.title, channelId = it.channelId, thumbnailUrl = it.thumbnail)
                    },
                    shownFollowed = shownFollowed,
                )
            } finally {
                toggleInFlight.set(false)
            }
        }
    }

    private val toggleInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

    // TOMBSTONE (row 700, owner 2026-11-23, «el peor error»): `reconcileRemoteSubscription` (row 487) is
    // gone. Opening an artist page asked the account's subscribe button and, on a `subscribed = true`,
    // WROTE `followedByUserAt` — the page then read «Suscrito» for artists the owner never followed
    // (five `ARTIST_PAGE_SUBSCRIPTION_HEALED` in 30 min around «Pedir música», four undone by hand). It
    // also fought the library mirror (`ArtistSyncPolicy.followsGoneFromAccount`), which keeps «Artistas»
    // to the account's library list and clears such a row on its next complete walk when that list does
    // not hold it. Do not bring back any write of the follow column that is not a tap or that read-back.

    // Display name used to bridge YouTube channel ids and local LA######## artist rows that share a name.
    // Updated whenever the page (or a local artist row) resolves — empty means id-only matching.
    private val libraryMatchName = MutableStateFlow("")
    /** The name «Tu biblioteca» matches with, handed to its «Ver todo» so both list the same songs (row 965). */
    val artistPageLibraryName: StateFlow<String> = libraryMatchName

    // FULL local song list for this artist. [librarySongs] below is deliberately a 3-item PREVIEW for the
    // shelf, so any action that plays "the artist's songs" (Shuffle / Play all) must read this instead —
    // shuffling the preview could only ever pick from 3 songs.
    // Includes liked-only songs and same-name artist ids (YTM sync often sets liked without inLibrary).
    val allLibrarySongs = context.dataStore.data
        // hideVideoSongs also folds in Data Saver (which forces video-hiding of its own, same as
        // MusicService.playQueue's filter): this list is what Shuffle/Play-all actually queues (see
        // the comment above), and MusicService strips video songs from that same queue at play time
        // when either switch is on. Without this, the count shown here (and shuffled from) could be
        // much larger than what actually lands in the player — an artist with many video-tagged
        // songs looked like it queued ~100 while only a much smaller audio-only subset ever played,
        // which reads as the queue "repeating" once that shorter real queue runs out.
        .map { (it[HideExplicitKey] ?: false) to ((it[HideVideoSongsKey] ?: false) || (it[DataSaverEnabledKey] ?: false)) }
        .distinctUntilChanged()
        .combine(libraryMatchName) { prefs, name -> prefs to name }
        .flatMapLatest { (prefs, name) ->
            val (hideExplicit, hideVideoSongs) = prefs
            database.artistLibraryOrLikedSongs(artistId, name)
                .map { songs -> if (iad1tya.echo.music.localmedia.isLocalArtistId(artistId)) songs.filter { it.song.isLocal } else songs }
                .map { songs ->
                    songs.filterExplicit(hideExplicit)
                        .filterVideoSongsLocal(hideVideoSongs)
                        .sortedByDescending { it.song.totalPlayTime }
                }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // «Tu biblioteca» on a YouTube artist's page (owner 2026-12-06, row 965): only the songs he liked
    // (DatabaseDao.artistPageLibrarySongs); no like, nothing there. [allLibrarySongs] stays the broad local catalogue on purpose:
    // it is what a local-files artist and the offline fallback (`showLocal`) list and play, where downloads and
    // device files must not disappear. Same explicit / video filters and order as [allLibrarySongs].
    val artistPageLibrarySongs = context.dataStore.data
        .map { (it[HideExplicitKey] ?: false) to ((it[HideVideoSongsKey] ?: false) || (it[DataSaverEnabledKey] ?: false)) }
        .distinctUntilChanged()
        .combine(libraryMatchName) { prefs, name -> prefs to name }
        .flatMapLatest { (prefs, name) ->
            val (hideExplicit, hideVideoSongs) = prefs
            database.artistPageLibrarySongs(artistId, name)
                .map { songs ->
                    songs.filterExplicit(hideExplicit)
                        .filterVideoSongsLocal(hideVideoSongs)
                        .sortedByDescending { it.song.totalPlayTime }
                }
                // Owner 2026-12-22: and what his cloud has of the artist, liked or not, each song once.
                .withCloudSongsOf(database, name)
                .map { songs -> songs.sortedByDescending { it.song.totalPlayTime } }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** Owner 2026-12-22: the artist's albums in the person's cloud (empty: none, and the page shows no such shelf). */
    val cloudAlbums = libraryMatchName
        .flatMapLatest { name -> database.cloudAlbumsOfArtist(name) }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val librarySongs = allLibrarySongs
        .map { it.take(3) }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val libraryAlbums = context.dataStore.data
        .map { it[HideExplicitKey] ?: false }
        .distinctUntilChanged()
        .flatMapLatest { hideExplicit ->
            // Row 2332: all of them on the page of the user's own files, which has nothing else.
            val own = iad1tya.echo.music.localmedia.isLocalArtistId(artistId)
            (if (own) database.artistAlbumsPreview(artistId, Int.MAX_VALUE) else database.artistAlbumsPreview(artistId)).map { it.filterExplicitAlbums(hideExplicit) }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    companion object {
        // moreEndpoint + a few continuations. Enough for every page of 4 the owner can swipe,
        // without walking a 400-track catalogue on every artist open (heat/battery gate).
        private const val POPULAR_SONGS_CAP = 80
        private const val POPULAR_SONGS_MAX_CONTINUATIONS = 4

        // In-memory, per-session cache of the fetched artist page keyed by artistId, so re-opening an
        // artist renders instantly (no spinner) while a fresh copy is still fetched in the background.
        private val pageCache =
            java.util.concurrent.ConcurrentHashMap<String, ArtistPage>()

        /** Row 1239 (second review): this session's page of [artistId], if it was opened ([pageCache]). */
        internal fun sessionPageOf(artistId: String): ArtistPage? = pageCache[artistId]

        // Data saving: the «Aparece en» shelf as it was built, before any filter, by artistId — what the page kept on the phone
        // stores ([pageCache] holds it filtered). Cleared with [pageCache].
        private val appearsOnRaw =
            java.util.concurrent.ConcurrentHashMap<String, ArtistSection>()

        // Locally-created artist row id ("LA########") -> the YouTube channel id resolved by NAME.
        // An empty value marks a resolved-miss so the search isn't repeated all session. In memory ONLY:
        // writing this into ArtistEntity.channelId would feed YouTube.subscribeChannel (toggleLike +
        // the subscriptions sync) and could subscribe the user's account to a same-named wrong artist.
        private val resolvedChannelIds =
            java.util.concurrent.ConcurrentHashMap<String, String>()

        // Session cache of the expanded populares list (moreEndpoint), keyed by the navigated artistId.
        private val popularSongsCache =
            java.util.concurrent.ConcurrentHashMap<String, List<SongItem>>()

        // Session cache of the «Último lanzamiento» iTunes date index, keyed by lowercased artist name.
        private val releaseDatesCache = java.util.concurrent.ConcurrentHashMap<
            String,
            iad1tya.echo.music.ui.newui.ArtistLatestRelease.DateIndex,
        >()

        // Session cache of the web bio fallback, keyed by the navigated artistId (a null bio = every source answered it has none).
        internal val fallbackBioCache =
            java.util.concurrent.ConcurrentHashMap<String, iad1tya.echo.music.utils.ArtistBioFallback.Outcome>()

        // Session cache of Apple Music's bio of each artist page read this session (for a visit that does not read the page again).
        private val appleBioCache =
            java.util.concurrent.ConcurrentHashMap<String, iad1tya.echo.music.utils.ArtistBioFallback.Bio>()

        // Review fix: how long the web bio waits for the Apple page the shelves ask for, at most — a short window, so «Acerca de»
        // of an artist whose bio is only in English Wikipedia is not held back behind the iTunes turn.
        private const val APPLE_BIO_WAIT_MS = 2_500L

        /** Review fix (row 1043): the longest «Acerca de» shows its loading lines before what is known (the coordinator's 12 s). */
        private const val ABOUT_WAIT_CAP_MS = 12_000L

        // Session cache of the Apple Music shelves matched on YouTube Music, keyed by the navigated artistId.
        private val artistExtrasCache =
            java.util.concurrent.ConcurrentHashMap<String, iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.Extras>()

        // Artists whose cached Apple shelves came from a run with a failed search and have not been retried yet (at most once a session).
        private val artistExtrasRetryOwed = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

        // Row 1221 (second review): artists whose earlier shelves (the copy on the phone) lost what a source proven not his had added: the
        // session's complete answer replaces the kept one even when it is empty.
        private val extrasProofReplaces = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

        // Round 4: Spotify's related artists matched on YouTube Music, keyed by the navigated artistId (only a run where every search
        // answered).
        private val spotifySimilarCache =
            java.util.concurrent.ConcurrentHashMap<String, List<com.music.innertube.models.ArtistItem>>()

        // Round 4: every Apple item's YouTube Music match answered this session (bounded LRU), so a resumed run or another visit
        // searches only what was never answered.
        private val appleMatchMemo = ArtistExtraSources.MatchMemo()

        // Review fix (rule 7): the song titles of each Apple release looked up this session (an empty list = iTunes knows none), so it is
        // asked once. Bounded: cleared past 500 releases.
        private val appleTrackTitles = java.util.concurrent.ConcurrentHashMap<String, List<iad1tya.echo.music.utils.AppleMusicArtistPage.Track>>()

        // Round 4: the pauses before an unanswered Apple page or search is asked again while the artist page is open.
        private val APPLE_RESUME_DELAYS_MS = listOf(10_000L, 30_000L, 90_000L, 240_000L)

        // Owner 2026-12-16: how many more iTunes hits with the artist's exact name are tried when the first is not proven his (limit 5).
        private const val APPLE_NAMESAKE_TRIES = 2

        // Row 1332: by artist id, the Apple page chosen among the hits with his exact name ([ArtistCompletedData.applePage]).
        private val applePageChoices = java.util.concurrent.ConcurrentHashMap<String, ArtistCompletedData.ApplePageChoice>()

        // Round 4: pages of each own album / single shelf's «Ver todos» read to match Apple's releases without a search.
        private const val OWN_CATALOG_PAGES = 4

        // Row 1039 (review 2): the album reads one artist page makes at most to probe its own albums, every read counted.
        private const val MAX_EDITION_READS = 4
        // Row 1222: the album reads of one better-edition search (its first three hits), as on the album page — its own, so the page's
        // probes can never leave it none. At most MAX_BETTER_EDITION_SEARCHES × 3 more reads a page, only when an album failed.
        private const val BETTER_EDITION_READS = 3
        // Row 1039 (review): the better-edition searches one page makes at most.
        private const val MAX_BETTER_EDITION_SEARCHES = 2

        // Session cache of Spotify's latest release matched on YouTube Music, keyed by the navigated artistId (a null latest = not found).
        private val spotifyLatestCache = java.util.concurrent.ConcurrentHashMap<String, ArtistExtraSources.LatestResolved>()

        // Session cache of the artist's Spotify page, keyed by the navigated artistId (a null info = Spotify has no such artist). The
        // songs of its lists are kept by [ArtistListResolver].
        internal val spotifyInfoCache =
            java.util.concurrent.ConcurrentHashMap<String, iad1tya.echo.music.spotify.SpotifyArtistInfo.Outcome>()

        // Owner 2026-12-08: Deezer's releases of each artist read this session, keyed by the navigated artistId (empty = Deezer has no
        // artist of exactly that name, or two). A read that went unanswered is not kept: the next page open that matches Apple's shelves
        // asks again.
        private val deezerReleasesCache =
            java.util.concurrent.ConcurrentHashMap<String, List<iad1tya.echo.music.spotify.SpotifyArtistInfo.Release>>()

        // Session cache of the «Populares en orden real» ranking, keyed by the navigated artistId.
        private val popularRankingCache = java.util.concurrent.ConcurrentHashMap<String, ArtistPopularOrder.Ranking>()

        // How long the popular songs' order waits for the Apple shelves (they come with a few dozen searches): for their «Top Songs»
        // fallback, and before its own matching starts.
        private const val APPLE_TOP_SONGS_WAIT_MS = 30_000L

        // Ranked popular songs YouTube Music's list lacks that are looked for per artist (each up to three searches).
        private const val POPULAR_MATCHES = 5

        // Owner 2026-12-04: the parts of [ArtistCompletedData]; by "<artistId>|<part>", when this session's answer was read (or the
        // time of the copy kept on the phone it was taken from). Their writes run outside any page, one at a time.
        private const val PART_EXTRAS = "extras"
        private const val PART_VIDEOS = "videos"
        private const val PART_SPOTIFY = "spotify"
        private const val PART_LATEST = "latest"
        private const val PART_SIMILAR = "similar"
        private const val PART_RANKING = "ranking"
        private const val PART_BIO = "bio"
        private const val PART_APPLE_BIO = "appleBio"
        internal val appleBioAnswers = java.util.concurrent.ConcurrentHashMap<String, ArtistCompletedData.AppleBio>()
        // Review fix: by "<artistId>|<part>", the app language each bio of the session was read in.
        private val bioLanguages = java.util.concurrent.ConcurrentHashMap<String, String>()
        private val partTimes = java.util.concurrent.ConcurrentHashMap<String, Long>()
        private val completedScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
        private val completedLock = Any()

        // Row 1239 (review): how long the page's «Aparece en» searches wait at most for its other matching ([awaitGuestsTurn]).
        private const val GUESTS_WAIT_MS = 60_000L

        // Row 1239 (review): by artist id, the memo keys of the stores' «Aparece en» records his page listed — the answers kept on the
        // phone ([keepGuestAnswers]). Bounded: cleared past 200 artists.
        private val guestKeys = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()

        // Row 1239 (second review, D2): by artist id, the stores' «Aparece en» records his page listed, kept on the phone with the
        // answers ([ArtistCompletedData.guestRecords]). Bounded as [guestKeys].
        private val guestRecordsByArtist = java.util.concurrent.ConcurrentHashMap<String, ArtistCompletedData.GuestRecords>()

        private fun noteGuestRecords(artistId: String, store: String, albums: List<iad1tya.echo.music.utils.AppleMusicArtistPage.Album>) {
            if (guestRecordsByArtist.size >= 200 && !guestRecordsByArtist.containsKey(artistId)) guestRecordsByArtist.clear()
            val records = albums.take(ArtistCompletedData.MAX_GUEST_ANSWERS).map(ArtistCompletedData.GuestRecord::of)
            guestRecordsByArtist[artistId] = ArtistCompletedData.GuestRecords(store, records)
        }

        /**
         * Row 1239 (third review): the albums found on YouTube Music for [artistId]'s kept «Aparece en» records ([guestRecordsByArtist])
         * — what its «Ver todo» found as it was scrolled, shown again when it is reopened before the page's next pass. Those a pass
         * already placed ([artistExtrasCache]: on the shelf, or left out of it on purpose, e.g. one of his own) are not his list's to add.
         * Fourth review: nor what the page's guest-shelf [rule] keeps off it (his own shelves' items, a collaboration a guest shelf shows
         * by title) — that cache is written only when a pass ends.
         */
        internal fun guestFindsOf(artistId: String, rule: ArtistExtraSources.GuestShelfRule): List<com.music.innertube.models.AlbumItem> {
            val placed = artistExtrasCache[artistId]?.appearsOn.orEmpty().mapTo(HashSet()) { it.id }
            return guestRecordsByArtist[artistId]?.foundIn(appleMatchMemo).orEmpty().filterNot { it.id in placed }
                .filter(rule::admits)
        }

        // Row 1239 (fifth review): by artist id, the latest shelves a running pass published ([guestRuleOf]); bounded as [guestKeys].
        private val progressExtras = java.util.concurrent.ConcurrentHashMap<String, ArtistExtraSources.Extras>()

        private fun noteProgressExtras(artistId: String, extras: ArtistExtraSources.Extras) {
            if (progressExtras.size >= 200 && !progressExtras.containsKey(artistId)) progressExtras.clear()
            progressExtras[artistId] = extras
        }

        /**
         * Row 1239 (fifth review): the guest-shelf rule of [artistId]'s page — its shelves as drawn when «Ver todo» opened ([drawn]) and
         * the releases the stores added to his own shelves ([artistExtrasCache], and what a pass published): those matched before the list
         * was opened again. Sixth review: the pass pauses while «Ver todo» covers the page, so this learns nothing while the list is open;
         * what keeps a store's own release out of the guests then is [ArtistExtraSources.withoutOwnStoreGuests], applied to the stores'
         * records before any queue is built. Built when a page of the list is added or it opens, never per frame.
         */
        internal fun guestRuleOf(artistId: String, drawn: List<com.music.innertube.pages.ArtistSection>): ArtistExtraSources.GuestShelfRule {
            val own = listOfNotNull(artistExtrasCache[artistId], progressExtras[artistId])
                .flatMap { it.albums + it.singles + it.compilations + it.liveAlbums }
            return ArtistExtraSources.GuestShelfRule(drawn, own)
        }

        private fun noteGuestKeys(artistId: String, keys: Collection<String>) {
            if (keys.isEmpty()) return
            if (guestKeys.size >= 200 && !guestKeys.containsKey(artistId)) guestKeys.clear()
            guestKeys.merge(artistId, keys.toHashSet()) { old, new -> old + new }
        }

        private suspend fun searchYouTubeAlbums(query: String): List<com.music.innertube.models.AlbumItem>? =
            YouTube.search(query, YouTube.SearchFilter.FILTER_ALBUM).getOrNull()
                ?.items?.filterIsInstance<com.music.innertube.models.AlbumItem>()

        /**
         * Row 1239 (review, rule 7): what the artist page left of the stores' «Aparece en» ([pending]) for its «Ver todo» to match as it
         * is scrolled ([ArtistGuestBacklog]) — under the app's shared background limit, each answer kept on the phone. Holds no page.
         */
        private fun offerGuestBacklog(
            artistId: String,
            context: Context,
            store: String,
            name: String,
            pending: List<iad1tya.echo.music.utils.AppleMusicArtistPage.Album>,
        ) {
            val appContext = context.applicationContext
            iad1tya.echo.music.ui.screens.artist.ArtistGuestBacklog.offer(
                artistId,
                pending,
                match = { album ->
                    ArtistListResolver.backgroundSearches.withPermit {
                        ArtistExtraSources.matchGuest(album, store, name, { query -> searchYouTubeAlbums(query) }, appleMatchMemo)
                    }
                },
                onAnswered = { keepGuestAnswers(appContext, artistId) },
            )
        }

        // Row 1286: by artist id, his whole Spotify discography as his «Ver todo» lists read it this session — only a complete read.
        private val spotifyDiscographyCache =
            java.util.concurrent.ConcurrentHashMap<String, ArtistCompletedData.Part<ArtistCompletedData.StoreDiscography>>()

        /** Row 1286: [id]'s copy kept on the phone; null when none can be read. */
        private suspend fun readKept(context: Context, id: String): ArtistCompletedData? {
            val file = ArtistCompletedData.fileOf(id) ?: return null
            return withContext(Dispatchers.IO) {
                iad1tya.echo.music.utils.CompletedDataStore.shared(context.applicationContext.noBackupFilesDir).read(file)
                    ?.let { ArtistCompletedData.decode(id, it) }
            }
        }

        /**
         * Row 1286 (owner: «"Ver todo" se queda corto si no lo abres desde la página del artista»): what [artistId]'s page added to his
         * shelves from Apple Music, Spotify and Deezer — this session's pass, else the copy kept on the phone (what the page shows from
         * it). No request. Null when the page never completed any.
         */
        internal suspend fun extrasOf(context: Context, artistId: String): ArtistExtraSources.Extras? =
            artistExtrasCache[artistId] ?: readKept(context, artistId)?.extras?.value

        /**
         * Row 1286 (owner: «de Spotify solo llega una parte de la discografía»): the releases Spotify's whole discography and Deezer list for
         * [artistName], each source only when its catalogue is proven his ([ArtistExtraSources.provenSameArtist] with [ownTitles], rows
         * 1039 and 1221), Spotify's first. Asked only by his «Ver todo» lists, never by the page: Spotify's read is kept a day
         * ([spotifyDiscographyOf]), Deezer's for the session (the page's own cache, [deezerReleasesCache]).
         */
        internal suspend fun storeReleases(context: Context, artistId: String, artistName: String, ownTitles: Collection<String>): StoreReleases =
            coroutineScope {
                // Review: each source under its own bound (iTunes' own), so a slow one never costs the other's answer.
                val spotify = async { withTimeoutOrNull(ArtistHomonyms.CATALOGUE_WAIT_MS) { spotifyDiscographyOf(context, artistId, artistName) } }
                val deezer = async {
                    withTimeoutOrNull(ArtistHomonyms.CATALOGUE_WAIT_MS) {
                        deezerReleasesCache[artistId] ?: iad1tya.echo.music.utils.DeezerDiscography.fetch(artistName)
                            .takeUnless { it.failed }?.releases?.also { deezerReleasesCache[artistId] = it }
                    }
                }
                fun proven(releases: List<iad1tya.echo.music.spotify.SpotifyArtistInfo.Release>?) =
                    releases?.takeIf { ArtistExtraSources.provenSameArtist(it.map { release -> release.name }, ownTitles, artistName) }.orEmpty()
                val spotifyRead = spotify.await()
                val deezerRead = deezer.await()
                StoreReleases(
                    proven(spotifyRead?.releases).map { StoreRelease(ArtistExtraSources.SPOTIFY_ID_PREFIX + it.id, it) } +
                        proven(deezerRead).map { StoreRelease(ArtistExtraSources.DEEZER_ID_PREFIX + it.id, it) },
                    // Review: a source that did not answer, or Spotify's pages cut short, is no complete answer (the list is repaired later).
                    complete = spotifyRead?.complete == true && deezerRead != null,
                )
            }

        /**
         * Row 1286: [artistId]'s whole Spotify discography ([iad1tya.echo.music.spotify.SpotifyArtistInfo.fetchDiscography]) — a read of
         * less than a day (this session's or kept on the phone) is the answer; else his Spotify page (this session's, the one kept, or one
         * read without its «Aparece en») gives his id and its releases, which stay the answer when the whole list is not served. Only a
         * complete read is kept. Null when Spotify did not answer; empty when it has no artist of that name. Review: with whether it is
         * complete ([iad1tya.echo.music.spotify.SpotifyArtistInfo.DiscographyRead.complete]).
         */
        private suspend fun spotifyDiscographyOf(context: Context, artistId: String, artistName: String): iad1tya.echo.music.spotify.SpotifyArtistInfo.DiscographyRead? {
            val now = System.currentTimeMillis()
            fun answer(releases: List<iad1tya.echo.music.spotify.SpotifyArtistInfo.Release>) = iad1tya.echo.music.spotify.SpotifyArtistInfo.DiscographyRead(releases, complete = true)
            spotifyDiscographyCache[artistId]?.takeIf { it.fresh(now) }?.let { return answer(it.value.releases) }
            val kept = readKept(context, artistId)
            kept?.spotifyDiscography?.takeIf { it.fresh(now) }?.let { part ->
                spotifyDiscographyCache.putIfAbsent(artistId, part)
                return answer(part.value.releases)
            }
            val session = spotifyInfoCache[artistId]
            val info = when {
                session != null -> session.info ?: return answer(emptyList())
                kept?.spotify != null -> kept.spotify.value ?: return answer(emptyList())
                else -> {
                    val outcome = iad1tya.echo.music.spotify.SpotifyArtistInfo.fetch(context.applicationContext, artistName)
                    if (outcome.failed) return null
                    outcome.info ?: run {
                        keepSpotifyDiscography(context, artistId, ArtistCompletedData.StoreDiscography(null, emptyList()))
                        return answer(emptyList())
                    }
                }
            }
            val read = iad1tya.echo.music.spotify.SpotifyArtistInfo.fetchDiscography(context.applicationContext, info.spotifyId, info.discography)
            if (read.complete) keepSpotifyDiscography(context, artistId, ArtistCompletedData.StoreDiscography(info.spotifyId, read.releases))
            return read
        }

        /** Row 1286: [value] as this session's read of [id]'s whole Spotify discography, written to the copy kept on the phone. */
        private fun keepSpotifyDiscography(context: Context, id: String, value: ArtistCompletedData.StoreDiscography) {
            val part = ArtistCompletedData.Part(value, System.currentTimeMillis())
            spotifyDiscographyCache[id] = part
            val file = ArtistCompletedData.fileOf(id) ?: return
            val appContext = context.applicationContext
            completedScope.launch {
                val store = iad1tya.echo.music.utils.CompletedDataStore.shared(appContext.noBackupFilesDir)
                synchronized(completedLock) {
                    val kept = store.read(file)?.let { ArtistCompletedData.decode(id, it) }
                    val next = (kept ?: ArtistCompletedData(artistId = id)).copy(spotifyDiscography = part)
                    if (next != kept) store.write(file, ArtistCompletedData.encode(next))
                }
            }
        }

        /**
         * Row 1288: [artistId]'s «Aparece en» records row 1239 accepted as his ([guestRecordsByArtist]) whose matching answered «none»,
         * offered to his «Ver todo» to build from their songs ([ArtistReleaseBuilds]) — never a «Various Artists» record (row 1239 places
         * one only with its year, and a built one has none to compare). Holds no page.
         */
        internal fun offerGuestBuilds(artistId: String) {
            val records = guestRecordsByArtist[artistId] ?: return
            val candidates = records.records.map { it.toAlbum() }
                .filter { appleMatchMemo.lookup(ArtistExtraSources.appearsMemoKey(records.store, it.appleId))?.let { answer -> answer.match == null } == true }
                .filterNot(ArtistExtraSources::isVariousArtistsRecord)
                .mapNotNull { album ->
                    ArtistReleaseBuilds.keyOf(album.appleId, records.store)?.let { key ->
                        ArtistReleaseBuilds.Candidate(
                            key, ArtistExtraSources.displayTitle(album.title), album.leadArtists?.joinToString(", ") ?: album.subtitle, null, album.guestYear,
                        )
                    }
                }
            ArtistReleaseBuilds.offer(ArtistReleaseBuilds.guestList(artistId), artistId, candidates)
        }

        /**
         * Row 1288: the next page of [artistId]'s list [list] ([ArtistReleaseBuilds.next]) — his answers kept on the phone read first, once
         * per process; what it answers written there.
         */
        internal suspend fun nextBuilds(context: Context, artistId: String, list: String, maxBatches: Int): ArtistReleaseBuilds.Page {
            val appContext = context.applicationContext
            if (ArtistReleaseBuilds.firstRead(artistId)) {
                readKept(appContext, artistId)?.builtAnswers
                    ?.let { ArtistReleaseBuilds.restore(ArtistCompletedData.keptGuestAnswers(it, emptyMap(), System.currentTimeMillis())) }
            }
            return ArtistReleaseBuilds.next(list, maxBatches, onAnswered = { id, answers -> keepBuiltAnswers(appContext, id, answers) }) { candidate ->
                withContext(Dispatchers.IO) { ArtistReleaseBuilds.build(appContext, candidate) }
            }
        }

        /** Row 1288: the releases [id]'s «Ver todo» lists built, written to the copy kept on the phone, nothing else changed. */
        private fun keepBuiltAnswers(context: Context, id: String, answers: Map<String, com.music.innertube.models.YTItem?>) {
            val file = ArtistCompletedData.fileOf(id) ?: return
            completedScope.launch {
                val store = iad1tya.echo.music.utils.CompletedDataStore.shared(context.noBackupFilesDir)
                synchronized(completedLock) {
                    val kept = store.read(file)?.let { ArtistCompletedData.decode(id, it) }
                    val next = (kept ?: ArtistCompletedData(artistId = id)).copy(
                        // Second review: the answers as [ArtistReleaseBuilds.next] gave them, not read again after a bound cleared them.
                        builtAnswers = ArtistCompletedData.keptGuestAnswers(kept?.builtAnswers.orEmpty(), answers, System.currentTimeMillis()),
                    )
                    if (next != kept && !next.isEmpty) store.write(file, ArtistCompletedData.encode(next))
                }
            }
        }

        /** Row 1239 (review): [id]'s «Aparece en» answers to keep — the kept ones still fresh and this session's ([guestKeys]). */
        private fun guestAnswersToKeep(id: String, kept: ArtistCompletedData?, nowMs: Long): Map<String, ArtistCompletedData.GuestAnswer> =
            ArtistCompletedData.keptGuestAnswers(kept?.guestAnswers.orEmpty(), appleMatchMemo.answersFor(guestKeys[id].orEmpty()), nowMs)

        /** Row 1239 (review): the «Aparece en» answers of [id]'s «Ver todo» written to the copy kept on the phone, nothing else changed. */
        private fun keepGuestAnswers(context: Context, id: String) {
            val file = ArtistCompletedData.fileOf(id) ?: return
            completedScope.launch {
                val store = iad1tya.echo.music.utils.CompletedDataStore.shared(context.noBackupFilesDir)
                synchronized(completedLock) {
                    val kept = store.read(file)?.let { ArtistCompletedData.decode(id, it) }
                    val next = (kept ?: ArtistCompletedData(artistId = id)).copy(
                        guestAnswers = guestAnswersToKeep(id, kept, System.currentTimeMillis()),
                        guestRecords = guestRecordsByArtist[id] ?: kept?.guestRecords,
                    )
                    if (next != kept && !next.isEmpty) store.write(file, ArtistCompletedData.encode(next))
                }
            }
        }

        /**
         * Memory pressure (`App.onTrimMemory`): ONLY the two caches that just repaint the next visit sooner (the page kept on disk still
         * paints at once). The others are answers a running page reads back or keeps on the phone ([keepCompleted]): they stay.
         */
        fun trimMemory() {
            pageCache.clear()
            appearsOnRaw.clear()
            popularSongsCache.clear()
        }
    }

    init {
        viewModelScope.launch {
            libraryArtist.collect { row ->
                val localName = row?.artist?.name?.trim().orEmpty()
                if (localName.isNotBlank()) libraryMatchName.value = localName
            }
        }
        viewModelScope.launch {
            context.dataStore.data
                .map {
                    Triple(
                        it[HideExplicitKey] ?: false,
                        it[HideVideoSongsKey] ?: false,
                        it[HideYoutubeShortsKey] ?: false
                    )
                }
                .distinctUntilChanged()
                .collect { (hideExplicit, hideVideoSongs, hideYoutubeShorts) ->
                    // A hide setting changed on this page: the page kept (filtered with the old one) is not enough.
                    fetchArtistsFromYTM(hideExplicit, hideVideoSongs, hideYoutubeShorts, forceLive = enteredOnce)
                    enteredOnce = true
                }
        }
    }

    private fun noteLibraryArtistName(name: String?) {
        val trimmed = name?.trim().orEmpty()
        if (trimmed.isNotBlank()) libraryMatchName.value = trimmed
    }

    private var fetchJob: Job? = null
    private var enteredOnce = false

    // Public entry point used by ArtistScreen. Reads the current hide-keys off the
    // main thread via the DataStore Flow (which reads on its own IO dispatcher)
    // instead of three blocking runBlocking reads, then delegates to the worker.
    fun fetchArtistsFromYTM() {
        viewModelScope.launch {
            val prefs = context.dataStore.data.first()
            fetchArtistsFromYTM(
                prefs[HideExplicitKey] ?: false,
                prefs[HideVideoSongsKey] ?: false,
                prefs[HideYoutubeShortsKey] ?: false,
                forceLive = true,
            )
        }
    }

    // Cancels any in-flight fetch before starting a new one, so a hide-key change
    // (or a manual re-fetch) supersedes the previous fetch instead of racing an
    // uncancelled concurrent one. Hide-key values are passed in (already in hand
    // from the init collect / the public overload), avoiding blocking DataStore reads.
    fun fetchArtistsFromYTM(
        hideExplicit: Boolean,
        hideVideoSongs: Boolean,
        hideYoutubeShorts: Boolean,
        forceLive: Boolean = false,
    ) {
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            _hasFailed.value = false

            popularSongsCache[artistId]?.let { cachedPopular ->
                if (cachedPopular.isNotEmpty()) _expandedPopularSongs.value = cachedPopular
            }
            if (artistPage == null) {
                pageCache[artistId]?.let {
                    artistPage = it
                    noteLibraryArtistName(it.artist.title)
                }
                    ?: ArtistPageCache.load(context, artistId)?.let { persisted ->
                        creditedGuests(persisted.sections, persisted).find { it.title.equals("Aparece en", ignoreCase = true) }?.let { appearsOnRaw[artistId] = it }
                        if (artistPage == null) {
                            val filtered = persisted.copy(
                                sections = creditedGuests(persisted.sections, persisted)
                                    .map { s -> s.copy(items = iad1tya.echo.music.utils.UnavailableSongs.playableOnly(s.items.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs).filterYoutubeShorts(hideYoutubeShorts))) }
                                    .filter { s -> s.items.isNotEmpty() }
                            )
                            pageCache[artistId] = filtered
                            artistPage = filtered
                            noteLibraryArtistName(filtered.artist.title)
                        }
                    }
            } else {
                noteLibraryArtistName(artistPage?.artist?.title)
            }
            // Review fix: after the page kept on the phone is painted (it no longer waits for this read), before the live page.
            restoreCompleted()

            val localRow = database.artist(artistId).first()?.artist
            var effectiveArtistId = artistId
            if (localRow != null && !localRow.isYouTubeArtist && !localRow.isLocal) {
                val cached = resolvedChannelIds[artistId]
                val resolved: String?
                if (cached != null) {
                    resolved = cached
                } else {
                    val searchResult = runCatching {
                        YouTube.search(localRow.name, YouTube.SearchFilter.FILTER_ARTIST).getOrNull()
                    }.getOrNull()
                    val match = searchResult?.items
                        ?.filterIsInstance<com.music.innertube.models.ArtistItem>()
                        ?.firstOrNull { candidate ->
                            candidate.id.startsWith("UC") &&
                                candidate.title.trim().equals(localRow.name.trim(), ignoreCase = true)
                        }
                        ?.id
                    if (match == null && searchResult != null) resolvedChannelIds[artistId] = ""
                    resolved = match
                }
                if (resolved.isNullOrEmpty()) {
                    return@launch
                }
                effectiveArtistId = resolved
                resolvedChannelIds[artistId] = resolved
            }
            
            val cachedAppearsOn: com.music.innertube.pages.ArtistSection? =
                artistPage?.sections?.find { it.title.equals("Aparece en", ignoreCase = true) }
                    ?: pageCache[artistId]?.sections?.find { it.title.equals("Aparece en", ignoreCase = true) }

            // Data saving (owner 2026-12-06): the page kept on the phone stands without asking YouTube again while younger than a day
            // (as this page's other kept parts, [ArtistCompletedData.CHECK_EVERY_MS]), or always on mobile data with Data Saver on. It is
            // kept as YouTube sent it, so today's hide settings and unavailable marks are applied below as to a live page; a «Videos
            // oficiales» shelf the app built (kept by an older version) is left out so its search runs again for «Ver todos».
            val keptAt = if (forceLive || artistPage == null) null else ArtistPageCache.savedAt(context, artistId)
            val kept = keptAt?.let { at ->
                val saverOnMobile = withContext(Dispatchers.IO) {
                    (context.dataStore.data.first()[DataSaverEnabledKey] ?: false) &&
                        context.getSystemService(android.net.ConnectivityManager::class.java)?.let {
                            iad1tya.echo.music.playback.NetworkStreamQuality.currentNetwork(it) ==
                                iad1tya.echo.music.playback.NetworkStreamQuality.Network.MOBILE
                        } == true
                }
                if (!ArtistPageCache.keptIsEnough(at, System.currentTimeMillis(), ArtistCompletedData.CHECK_EVERY_MS, saverOnMobile)) {
                    null
                } else {
                    ArtistPageCache.load(context, artistId)?.let { p ->
                        p.copy(sections = p.sections.filterNot { it.title.equals("Videos oficiales", ignoreCase = true) })
                    }
                }
            }

            // Row 2054: an artist of the user's own files goes straight to its library page: three requests that YouTube always
            // refused, and their waits, came first.
            val ownFilesOnly = iad1tya.echo.music.localmedia.isLocalArtistId(effectiveArtistId)
            var attempt = if (ownFilesOnly) 3 else 0
            var loaded = false
            while (!loaded && attempt < 3 && isActive) {
            withContext(Dispatchers.IO) { (kept?.let { Result.success(it) } ?: YouTube.artist(effectiveArtistId)) }
                .onSuccess { page ->
                    // Row 1221 (third review): a guest shelf kept on the phone by an older version (its «feat.» search credited by part of
                    // a name: Morat on Mora's page) is filtered again as a new one is.
                    val filteredSections = creditedGuests(page.sections, page)
                        .map { section ->
                            section.copy(items = iad1tya.echo.music.utils.UnavailableSongs.playableOnly(section.items.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs).filterYoutubeShorts(hideYoutubeShorts)))
                        }
                        .filter { section -> section.items.isNotEmpty() }

                    val filteredPage = page.copy(sections = filteredSections)
                    channelIds(filteredPage)
                    // Row 1221 (fourth review): a page kept on the phone also holds the «Aparece en» the app built (its «feat.» search:
                    // other artists' songs) — never YouTube's own, so never the namesake evidence or the proof.
                    sentSections = if (kept == null) filteredSections else filteredSections.filterNot { isAppearsOnSectionTitle(it.title) }
                    artistPage = filteredPage
                    // Row 1221 (third review): the namesake evidence and the editions' floors from the shelves YouTube sent, now that they
                    // are known — a page painted from the phone before ran them without (its shelves may compare equal, so the screen's
                    // effects would not run again).
                    checkNamesakes(filteredSections, filteredPage.artist.title)
                    probedSections?.let { probeEditions(it) }
                    noteLibraryArtistName(filteredPage.artist.title)
                    pageCache[artistId] = filteredPage
                    loaded = true
                    launch(Dispatchers.IO) {
                        // Row 2102: which channel this page's button subscribes, and whether the account agrees with what is shown.
                        iad1tya.echo.music.utils.ArtistChannels.learn(database, artistId, page.artist.title, page.artist.channelId)
                        syncUtils.checkArtistOnAccount(artistId)
                    }
                    loadFallbackBio(filteredPage)
                    loadSpotify(filteredPage)
                    if (kept == null) launch { ArtistPageCache.save(context, artistId, page) }
                    val popularExpansion = launch(Dispatchers.IO) {
                        expandPopularSongsSection(
                            page = filteredPage,
                            hideExplicit = hideExplicit,
                            hideVideoSongs = hideVideoSongs,
                            hideYoutubeShorts = hideYoutubeShorts,
                        )
                    }
                    loadPopularRanking(filteredPage, popularExpansion)

                    val topSongsSection = page.sections.find { it.items.firstOrNull() is com.music.innertube.models.SongItem }
                    launch(Dispatchers.IO) {
                        for (item in topSongsSection?.items.orEmpty()) {
                            if (item is com.music.innertube.models.SongItem) {
                                val canvas = ArtistVideoCanvasProvider.getBySongArtist(
                                    song = item.title,
                                    artist = page.artist?.title ?: ""
                                )
                                if (canvas?.preferredAnimationUrl != null) {
                                    _artistVideoUrl.value = canvas.preferredAnimationUrl
                                    _artistVideoSong.value = item
                                    break
                                }
                            }
                        }
                    }

                    val guestShelf = launch(Dispatchers.IO) {
                        val artistName = page.artist?.title ?: return@launch
                        val nativeSeed = guestCollaborationItems(page.sections)
                        val cachedItems = if (cachedAppearsOn != null) {
                            appearsOnRaw[artistId]?.items ?: cachedAppearsOn.items
                        } else {
                            emptyList()
                        }
                        val guests: List<com.music.innertube.models.YTItem> = when {
                            nativeSeed.isNotEmpty() -> (nativeSeed + cachedItems).distinctBy { it.id }
                            cachedItems.isNotEmpty() -> cachedItems
                            else -> {
                                // Round 6: Apple's «Aparece en» completes past 20 via [ArtistExtraSources]; feat. searches only when
                                // YouTube Music brought no guest albums/songs (lists alone are not «Aparece en»).
                                val sem = Semaphore(2)
                                val fromFeatSearch = withTimeoutOrNull(4000L) {
                                    coroutineScope {
                                        listOf(
                                            "feat. $artistName",
                                            "ft. $artistName",
                                            "featuring $artistName",
                                        ).map { q ->
                                            async {
                                                sem.withPermit {
                                                    YouTube.search(q, YouTube.SearchFilter.FILTER_SONG)
                                                        .getOrNull()?.items
                                                        ?.filterIsInstance<com.music.innertube.models.SongItem>()
                                                        // Row 1221 (third review): his by channel id, or by a whole credited name — the
                                                        // search for «feat. Mora» also brings Morat's songs, «feat. Kali» Kali Uchis'.
                                                        ?.filter { s -> iad1tya.echo.music.ui.screens.artist.ArtistDiscography.guestOf(s, channelIds(page), artistName) }
                                                        ?.take(15)
                                                        .orEmpty()
                                                }
                                            }
                                        }.awaitAll().flatten()
                                    }
                                }.orEmpty()
                                fromFeatSearch.distinctBy { it.id }
                            }
                        }.filter { it !is SongItem || iad1tya.echo.music.ui.screens.artist.ArtistDiscography.guestCredits(it, channelIds(page), artistName) }
                            .take(60)
                        val items = guests.filter { !hideExplicit || !it.explicit }
                        if (items.isEmpty()) return@launch
                        withContext(Dispatchers.Main) {
                            val current = artistPage ?: return@withContext
                            if (artistGuestReleaseShelf(current.sections)) {
                                return@withContext
                            }
                            // Drop native Appears/Featuring shelves we already merged into "Aparece en"
                            // so the page does not show the same collaborations twice under two titles.
                            val withoutNativeAppears = current.sections.filterNot {
                                isAppearsOnSectionTitle(it.title)
                            }
                            val updated = current.copy(
                                sections = withoutNativeAppears + com.music.innertube.pages.ArtistSection(
                                    title = "Aparece en",
                                    items = items,
                                    moreEndpoint = null,
                                ),
                            )
                            artistPage = updated
                            pageCache[artistId] = updated
                            val guestsShelf = com.music.innertube.pages.ArtistSection(title = "Aparece en", items = guests, moreEndpoint = null)
                            appearsOnRaw[artistId] = guestsShelf
                            val keptWithGuests = page.copy(
                                sections = page.sections.filterNot { isAppearsOnSectionTitle(it.title) } + guestsShelf,
                            )
                            launch { ArtistPageCache.save(context, artistId, keptWithGuests, savedAtMs = keptAt.takeIf { kept != null }) }
                        }
                    }
                    // Row 1221 (review): his page's own shelves as YouTube sent them prove whose a store's catalogue is, here and in his
                    // «Ver todos» lists ([ArtistHomonyms.proofTitles]) — never the shelves as drawn, with the stores' additions.
                    ArtistHomonyms.noteProof(artistId, ArtistExtraSources.ownItemsOf(filteredPage.sections))
                    loadArtistExtras(filteredPage, guestShelf)
                    loadSpotifyLatest(filteredPage, guestShelf)
                    loadSpotifySimilar(filteredPage)
                    preloadLists()

                    // "Videos oficiales": the artist's official music videos from YouTube, playable via the
                    // integrated video mode. (iTunes only exposes ~30s previews + Apple links, not playable
                    // streams, so YouTube is the playable source for this section.)
                    // Prefer native YTM Videos/Videoclips shelves that already expose moreEndpoint —
                    // those paginate via AuraArtistItemsScreen. Only synthesize when missing.
                    launch(Dispatchers.IO) {
                        val artistName = page.artist?.title ?: return@launch
                        if (page.sections.any { isNativeOrOfficialVideosSection(it) }) return@launch
                        val searchResult = YouTube.search(artistName, YouTube.SearchFilter.FILTER_VIDEO)
                            .getOrNull() ?: return@launch
                        val videos = searchResult.items
                            .filterIsInstance<com.music.innertube.models.SongItem>()
                            .filter { v ->
                                // Row 1221 (third review): by his channel id, or a whole credited name — never part of one.
                                v.isVideoSong && iad1tya.echo.music.ui.screens.artist.ArtistDiscography.creditsArtist(v.artists, channelIds(page), artistName) &&
                                    // Owner 2026-12-22: his music videos only, before the shelf keeps its first 20.
                                    iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos.isOfficialVideo(v)
                            }
                            .filter { !hideExplicit || !it.explicit }
                            .distinctBy { it.id }
                            .take(20)
                        if (videos.isEmpty()) return@launch
                        withContext(Dispatchers.Main) {
                            val current = artistPage ?: return@withContext
                            if (current.sections.any { isNativeOrOfficialVideosSection(it) }) return@withContext
                            // Stash search continuation so "Ver todos" can paginate (shelf stays ~20).
                            iad1tya.echo.music.ui.screens.artist.ArtistSectionBuffer.videoSearchContinuation =
                                searchResult.continuation
                            iad1tya.echo.music.ui.screens.artist.ArtistSectionBuffer.videoSearchQuery =
                                artistName
                            iad1tya.echo.music.ui.screens.artist.ArtistSectionBuffer.videoSearchArtistFilter =
                                artistName
                            iad1tya.echo.music.ui.screens.artist.ArtistSectionBuffer.videoSearchArtistIds = channelIds(page)
                            artistPage = current.copy(
                                sections = current.sections + com.music.innertube.pages.ArtistSection(
                                    title = "Videos oficiales",
                                    items = videos,
                                    moreEndpoint = null,
                                ),
                            )
                        }
                    }
                }.onFailure {
                    if (attempt >= 2) reportException(it)
                }
            if (!loaded) {
                attempt++
                if (attempt < 3) kotlinx.coroutines.delay(700L * attempt)
            }
            }
            // Every retry failed. Only a terminal failure if there is nothing to show at all — with a
            // cached/persisted page the screen renders normally and must NOT flip to the retry state.
            //
            // `isActive` is REQUIRED, not defensive: YouTube.artist is runCatching{}-wrapped, so a job
            // cancelled by a newer fetchArtistsFromYTM() returns failure here instead of throwing, and on
            // attempt == 2 there is no suspension point between the last call and this write. Without the
            // guard the dead job could set hasFailed = true AFTER its replacement cleared it, showing the
            // error + Retry UI while a fresh fetch was still running.
            if (!loaded && artistPage == null && isActive) {
                _hasFailed.value = true
            }
            // Owner 2026-12-09: a page painted from the copy on the phone that could not be read again still gets its «Acerca de».
            if (!loaded && isActive) _fallbackBioSettled.value = true
        }
    }

    /**
     * True when the page already has a usable Videos shelf — either native YTM Videos/Videoclips
     * with a browse moreEndpoint (paginates via ArtistItems), or our synthetic Videos oficiales.
     */
    private fun isNativeOrOfficialVideosSection(section: com.music.innertube.pages.ArtistSection): Boolean {
        val title = section.title.trim()
        if (title.equals("Videos oficiales", ignoreCase = true)) return true
        val looksLikeVideos =
            title.contains("video", ignoreCase = true) ||
                title.contains("vídeo", ignoreCase = true) ||
                title.contains("videoclips", ignoreCase = true)
        return looksLikeVideos && section.moreEndpoint != null
    }

    /**
     * Replace YouTube's 5-song populares teaser with the moreEndpoint list (then continuations),
     * bounded so a huge catalogue cannot fan out on every artist open.
     */
    private suspend fun expandPopularSongsSection(
        page: ArtistPage,
        hideExplicit: Boolean,
        hideVideoSongs: Boolean,
        hideYoutubeShorts: Boolean,
    ) {
        val section = page.sections.firstOrNull { isPopularSongsSection(it) } ?: return
        val more = section.moreEndpoint ?: return
        val shelfSongs = section.items.filterIsInstance<SongItem>()
        val first = YouTube.artistItems(more).getOrNull() ?: return
        val collected = first.items.filterIsInstance<SongItem>().toMutableList()
        var continuation = first.continuation
        var pages = 0
        while (
            currentCoroutineContext().isActive &&
            continuation != null &&
            collected.size < POPULAR_SONGS_CAP &&
            pages < POPULAR_SONGS_MAX_CONTINUATIONS
        ) {
            val next = YouTube.artistItemsContinuation(continuation).getOrNull() ?: break
            collected += next.items.filterIsInstance<SongItem>()
            continuation = next.continuation
            pages++
        }
        if (!currentCoroutineContext().isActive) return
        val expanded = (shelfSongs + collected)
            .distinctBy { it.id }
            .filterExplicit(hideExplicit)
            .filterVideoSongs(hideVideoSongs)
            .filterYoutubeShorts(hideYoutubeShorts)
            .let { iad1tya.echo.music.utils.UnavailableSongs.playableOnly(it) }
            .take(POPULAR_SONGS_CAP)
        if (expanded.size <= shelfSongs.size) return
        _expandedPopularSongs.value = expanded
        popularSongsCache[artistId] = expanded
    }

    private fun isPopularSongsSection(section: ArtistSection): Boolean {
        if (section.items.isEmpty()) return false
        if (section.items.any { item -> item !is SongItem || item.isVideoSong }) return false
        return isArtistPopularSongsTitle(section.title)
    }

    /** Same titles the New UI ranks as "Canciones populares" / Songs. */
    private fun isArtistPopularSongsTitle(title: String): Boolean {
        val t = title.trim().lowercase()
        if (t == "songs" || t == "canciones") return true
        return t.contains("top song") ||
            t.contains("popular song") ||
            t.contains("canciones populares") ||
            t.contains("canciones más populares") ||
            t.contains("canciones mas populares") ||
            t.contains("canciones más escuchadas") ||
            t.contains("canciones mas escuchadas") ||
            t.contains("canciones más reproducid") ||
            t.contains("canciones mas reproducid") ||
            t.contains("top track")
    }

    /** YTM shelves that already list guest/featuring credits — merge into our "Aparece en". */
    private fun isAppearsOnSectionTitle(title: String): Boolean {
        val t = title.trim()
        if (t.equals("Aparece en", ignoreCase = true)) return true
        return t.contains("appear", ignoreCase = true) ||
            t.contains("featuring", ignoreCase = true) ||
            t.contains("featured", ignoreCase = true) ||
            t.contains("colabor", ignoreCase = true) ||
            t.contains("appears on", ignoreCase = true)
    }

    /** Guest collaborations on the live YouTube Music page — albums and songs only (lists go to Listas at draw time). */
    private fun guestCollaborationItems(sections: List<ArtistSection>): List<com.music.innertube.models.YTItem> =
        sections.filter { iad1tya.echo.music.ui.newui.isArtistGuestSectionTitle(it.title) }
            .flatMap { it.items }
            .filter { it is com.music.innertube.models.AlbumItem || it is com.music.innertube.models.SongItem }

    private fun artistGuestReleaseShelf(sections: List<ArtistSection>): Boolean =
        sections.any { section ->
            iad1tya.echo.music.ui.newui.isArtistGuestSectionTitle(section.title) &&
                section.items.any { it is com.music.innertube.models.AlbumItem || it is com.music.innertube.models.SongItem }
        }
}

/** Row 1286: one release of Spotify's or Deezer's for an artist's «Ver todo» lists: [id] carries the source's prefix (`sp:` / `dz:`). */
internal data class StoreRelease(val id: String, val release: iad1tya.echo.music.spotify.SpotifyArtistInfo.Release)

/** Row 1286 (review): the stores' releases ([ArtistViewModel.storeReleases]) and whether every source answered whole ([complete]). */
internal data class StoreReleases(val releases: List<StoreRelease>, val complete: Boolean)
