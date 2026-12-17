package iad1tya.echo.music.viewmodels

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.spotify.SpotifyArtistInfo
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import iad1tya.echo.music.ui.screens.artist.ArtistPopularOrder
import iad1tya.echo.music.utils.ArtistBioFallback
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Owner 2026-12-04 (approved plan, point 1): what an artist page completed from Apple Music and Spotify, kept on the phone — the Apple
 * shelves matched on YouTube Music ([extras]: albums, EPs and singles, compilations, «Aparece en», playlists, similar artists, the latest
 * release), Apple's music videos ([videos]), the Spotify page ([spotify]: monthly listeners, biography, top tracks, «This Is», «Se
 * incluye en»; null value = Spotify has no such artist), Spotify's latest release ([latest]) and similar artists ([similar]), the popular
 * songs' order ([ranking]) and the web biography ([bio]). Each part is an answer that was complete, with the time it was read; a part
 * read less than [CHECK_EVERY_MS] ago is final for the session ([Part.fresh]), an older one is only shown until the live answer comes.
 * [memo]: the YouTube Music matches of the Apple items shown, so a later check searches only what is new. Review fix: [appleBio], Apple's
 * bio of the artist page (the web bio's Apple step; the shelves are final only with it), and [language], the app's language the bios
 * were read in (another language makes them due at once). Pure, for JVM tests.
 */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@Serializable
internal data class ArtistCompletedData(
    @kotlinx.serialization.EncodeDefault val v: Int = VERSION,
    val artistId: String,
    val extras: Part<ArtistExtraSources.Extras>? = null,
    val videos: Part<List<SongItem>>? = null,
    val spotify: Part<SpotifyArtistInfo.Info?>? = null,
    val latest: Part<ArtistExtraSources.Latest?>? = null,
    val similar: Part<List<ArtistItem>>? = null,
    val ranking: Part<ArtistPopularOrder.Ranking>? = null,
    val bio: Part<ArtistBioFallback.Bio?>? = null,
    val memo: Map<String, YTItem> = emptyMap(),
    val appleBio: Part<AppleBio>? = null,
    val language: String? = null,
    /** Apple's music videos found on YouTube, by [iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos]' title key. */
    val videoAnswers: Map<String, SongItem> = emptyMap(),
    /** The web bio's search [bio] was read with (0: before [BIO_CHAIN]); a «none» of an older one is asked again at once. */
    val bioChain: Int = 0,
    /**
     * Row 1239 (review, rule 7): the stores' «Aparece en» records answered on YouTube Music — its album, or null: none there — by the
     * match memo's key, each with when it was answered; kept [GUEST_ANSWER_MS], so a revisit or its «Ver todo» searches nothing again.
     */
    val guestAnswers: Map<String, GuestAnswer> = emptyMap(),
    /**
     * Row 1239 (second review, D2): the stores' «Aparece en» records the page listed — what matching one needs — so its «Ver todo» goes
     * on with those not answered yet when the page itself is not matched again (a fresh copy, after the app was closed).
     */
    val guestRecords: GuestRecords? = null,
    /**
     * Row 1286: the artist's whole Spotify discography as his «Ver todo» lists read it ([SpotifyArtistInfo.allDiscography]), kept a day
     * like the Spotify page ([Part.fresh]), so opening them again reads nothing.
     */
    val spotifyDiscography: Part<StoreDiscography>? = null,
    /**
     * Row 1288: the releases his «Ver todo» lists built from their songs ([ArtistReleaseBuilds]) — the tile, or null: none of its songs
     * is on YouTube Music — by list key, each with when it was answered; kept [GUEST_ANSWER_MS], as [guestAnswers].
     */
    val builtAnswers: Map<String, GuestAnswer> = emptyMap(),
    /** Row 1332: which of the iTunes hits with his exact name was tried as his Apple page, and the one proven his ([ApplePageChoice]). */
    val applePage: ApplePageChoice? = null,
) {
    /**
     * Row 1332: the first iTunes hit with the artist's exact name ([firstId], its Apple artist id) was not proven his, and its namesakes
     * were tried: [chosenUrl] is the page proven his (read directly on the next visits), null when none was — those are not tried again
     * while the first hit is still [firstId]. An empty [firstId] matches no page: the next visit searches again.
     */
    @Serializable
    data class ApplePageChoice(val firstId: String, val chosenUrl: String? = null)

    /** Row 1286: [releases] of the Spotify artist [spotifyId]; [spotifyId] null: Spotify has no artist of that name. */
    @Serializable
    data class StoreDiscography(val spotifyId: String?, val releases: List<SpotifyArtistInfo.Release>)

    /** Row 1239 (second review): the «Aparece en» records of one store ([store]: the Apple storefront the page read). */
    @Serializable
    data class GuestRecords(val store: String, val records: List<GuestRecord>) {
        /** Row 1239 (third review): the albums [memo] answered these records with, in the stores' order, each once. */
        fun foundIn(memo: ArtistExtraSources.MatchMemo): List<AlbumItem> =
            records.mapNotNull { memo.lookup(ArtistExtraSources.appearsMemoKey(store, it.appleId))?.match as? AlbumItem }.distinctBy { it.id }
    }

    /**
     * Row 1239 (second review): one «Aparece en» record, as [iad1tya.echo.music.utils.AppleMusicArtistPage.Album] holds it. Eleventh
     * review: with a Spotify record's artists each whole ([leadArtists]; null in a copy kept before them), matched the same way again.
     */
    @Serializable
    data class GuestRecord(
        val appleId: String,
        val title: String,
        val subtitle: String? = null,
        val guestYear: Int? = null,
        val leadArtists: List<String>? = null,
    ) {
        fun toAlbum() = iad1tya.echo.music.utils.AppleMusicArtistPage.Album(appleId, title, subtitle, guestYear = guestYear, leadArtists = leadArtists)

        companion object {
            fun of(album: iad1tya.echo.music.utils.AppleMusicArtistPage.Album) =
                GuestRecord(album.appleId, album.title, album.subtitle, album.guestYear, album.leadArtists)
        }
    }

    /** Row 1239 (review): one «Aparece en» answer ([guestAnswers]). */
    @Serializable
    data class GuestAnswer(val match: YTItem? = null, val at: Long)

    /** Row 1239 (review): the [guestAnswers] answered less than [GUEST_ANSWER_MS] before [nowMs]. */
    fun freshGuestAnswers(nowMs: Long): Map<String, GuestAnswer> = guestAnswers.filterValues { nowMs - it.at in 0 until GUEST_ANSWER_MS }

    /**
     * Apple's bio of the artist page ([bio] null: Apple has none) and the artist's name there (what the TV panel and the player match).
     * Review fix (row 1043): [pageUrl], the page it was read from (empty: Apple has no page; null: a copy kept before it was).
     */
    @Serializable
    data class AppleBio(val artistName: String?, val bio: ArtistBioFallback.Bio?, val pageUrl: String? = null)

    @Serializable
    data class Part<T>(val value: T, val at: Long) {
        fun fresh(nowMs: Long): Boolean = nowMs - at in 0 until CHECK_EVERY_MS
    }

    /** The ids of the YouTube Music items the kept shelves show: the matches of [memo] worth keeping. */
    fun shownIds(): Set<String> {
        val ids = HashSet<String>()
        extras?.value?.let { e ->
            for (item in e.liveAlbums + e.appearsOn + e.similarArtists + e.playlists + e.albums + e.singles + e.compilations + e.liveLists) {
                ids += item.id
            }
            e.latest?.item?.id?.let { ids += it }
        }
        similar?.value?.forEach { ids += it.id }
        return ids
    }

    /** No part kept: nothing to write. */
    val isEmpty: Boolean
        get() = extras == null && videos == null && spotify == null && latest == null && similar == null && ranking == null && bio == null &&
            appleBio == null && guestAnswers.isEmpty() && guestRecords == null && spotifyDiscography == null &&
            builtAnswers.isEmpty() && applePage == null

    companion object {
        /**
         * Row 1221 (review): 2 since the stores' releases need proof that their catalogue is the artist's. A copy kept under the old
         * rule ([BEFORE_PROOF]) keeps everything but what that rule decided — the matched shelves ([extras]) and Spotify's latest
         * release ([latest]), a namesake's releases among them, final for a day — which are read again instead of shown.
         * Second review: 3 since that proof counts only the shelves YouTube Music sent for his channel — a copy proven by a shelf the app
         * built («Videos oficiales», searched by his name: a namesake's clips) is read again the same way ([PROVEN_BY_APP_SHELVES]).
         */
        const val VERSION = 3

        /** Row 1221: the version of the copies kept before the identity proof ([VERSION]). */
        const val BEFORE_PROOF = 1

        /** Row 1221 (second review): the version of the copies proven with the shelves the app built too ([VERSION]). */
        const val PROVEN_BY_APP_SHELVES = 2

        /** Owner 2026-12-09 («el Acerca de… sale vacío»): the bio search with Wikipedia's music titles and Apple's English bio. */
        const val BIO_CHAIN = 2

        /** An artist page already completed is checked against its sources at most once a day. */
        const val CHECK_EVERY_MS = 24 * 60 * 60_000L

        /** Row 1239 (review): how long an «Aparece en» answer is kept ([guestAnswers]). Reviewer's value, not measured. */
        const val GUEST_ANSWER_MS = 7 * 24 * 60 * 60_000L

        /** Row 1239 (review): the most «Aparece en» answers kept per artist (the newest): Apple's and Spotify's 200 each. */
        const val MAX_GUEST_ANSWERS = 400

        /**
         * Row 1239 (review): the «Aparece en» answers to keep — the [kept] ones still fresh at [nowMs], with this session's [session] ones
         * ([ArtistExtraSources.MatchMemo.answersFor]): one the copy already has (the same album, or none again) keeps its time, a new or
         * changed one is dated [nowMs]; at most [MAX_GUEST_ANSWERS], the newest.
         */
        fun keptGuestAnswers(kept: Map<String, GuestAnswer>, session: Map<String, YTItem?>, nowMs: Long): Map<String, GuestAnswer> {
            val out = LinkedHashMap<String, GuestAnswer>()
            for ((key, answer) in kept) if (nowMs - answer.at in 0 until GUEST_ANSWER_MS) out[key] = answer
            for ((key, match) in session) {
                val earlier = out[key]
                if (earlier == null || earlier.match?.id != match?.id) out[key] = GuestAnswer(match, nowMs)
            }
            if (out.size <= MAX_GUEST_ANSWERS) return out
            return out.entries.sortedByDescending { it.value.at }.take(MAX_GUEST_ANSWERS).associateTo(LinkedHashMap()) { it.key to it.value }
        }

        private val json = Json { ignoreUnknownKeys = true }

        fun fileOf(artistId: String): String? = "artist~$artistId".takeIf { Regex("[A-Za-z0-9._~-]{1,200}").matches(it) }

        fun encode(data: ArtistCompletedData): String = json.encodeToString(serializer(), data)

        /** [artistId]'s record, or null for a text that is not a whole one of it. */
        fun decode(artistId: String, text: String): ArtistCompletedData? =
            runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
                ?.takeIf { it.v in BEFORE_PROOF..VERSION && it.artistId == artistId }
                ?.let { if (it.v <= PROVEN_BY_APP_SHELVES) it.copy(v = VERSION, extras = null, latest = null) else it }

        /**
         * The part to keep: this session's answer [session] when it has one (with the time it was read; a part taken from the disk copy
         * keeps that copy's time), else the [kept] one. An empty answer ([isEmpty]) never replaces a kept part that is not: that is no
         * proof the source lost everything.
         */
        fun <T> next(session: Part<T>?, kept: Part<T>?, isEmpty: (T) -> Boolean = { false }): Part<T>? =
            if (session == null || (isEmpty(session.value) && kept != null && !isEmpty(kept.value))) kept else session
    }
}
