package iad1tya.echo.music.spotify

import iad1tya.echo.music.spotify.models.SpotifyArtist
import iad1tya.echo.music.spotify.models.SpotifyImage
import iad1tya.echo.music.spotify.models.SpotifyPlaylist
import iad1tya.echo.music.spotify.models.SpotifyPlaylistOwner
import iad1tya.echo.music.spotify.models.SpotifySimpleArtist
import iad1tya.echo.music.spotify.models.SpotifyTrack
import iad1tya.echo.music.ui.screens.artist.ArtistDiscography
import iad1tya.echo.music.ui.screens.artist.ArtistThisIs
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Owner 2026-12-03, round 2: what the artist page reads from the artist's PUBLIC Spotify page (`queryArtistOverview`): the monthly
 * listeners, the biography, the top tracks in Spotify's order, the «This Is» playlist and the playlists Spotify lists the artist in
 * («Featuring» and «Discovered on»). An anonymous web-player token is enough, so it works without a Spotify login; the user's session
 * is used when connected ([iad1tya.echo.music.spotifyimport.SpotifyImportRepository.ensureSpotifyReadToken]). Nothing here is logged
 * (artist names and bios are user data, AGENTS rule 4). The parsing is pure (JVM-tested against a real answer).
 */
object SpotifyArtistInfo {

    /** At most this many «Se incluye en» playlists reach the artist page. */
    const val MAX_INCLUDED_IN = 10

    @kotlinx.serialization.Serializable
    data class Info(
        val spotifyId: String,
        val monthlyListeners: Long?,
        /** Spotify's biography as sent (it carries `<a>` links). */
        val biography: String?,
        val topTracks: List<SpotifyTrack>,
        val thisIs: SpotifyPlaylist?,
        /** The other playlists that include the artist, «Featuring» first and then «Discovered on», without repeats. */
        val includedIn: List<SpotifyPlaylist>,
        /** Owner 2026-12-03 (round 3): the artist's newest release on Spotify ([latestReleaseOf]), one of the «Último lanzamiento» candidates. */
        val latestRelease: Release? = null,
        /** Owner 2026-12-03 (round 4): Spotify's «Fans also like», in its order — joined into «A los fans también les podría interesar». */
        val relatedArtists: List<iad1tya.echo.music.utils.discovery.DiscoveryParsers.RelatedArtist> = emptyList(),
        /**
         * Owner 2026-12-03, round 7 («la combinación de los resultados de Spotify, Apple Music y YouTube Music… su discografía completa»):
         * the artist's own releases the Spotify page lists (albums, singles and EPs, compilations — the newest of each group: the
         * overview carries no more), newest first, each once ([discographyOf]).
         */
        val discography: List<Release> = emptyList(),
        /** Owner 2026-12-08: Spotify's «Aparece en» — other artists' records with this one on them ([appearsOnOf]), in Spotify's order. */
        val appearsOn: List<AppearsOn> = emptyList(),
    )

    /** One record of Spotify's «Aparece en»: the release and its primary artists, as Spotify credits them. */
    @kotlinx.serialization.Serializable
    data class AppearsOn(val release: Release, val artists: List<String>)

    /** One release of the artist's Spotify discography: [releaseDate] is `yyyy-MM-dd` when Spotify knows the day, else null. */
    @kotlinx.serialization.Serializable
    data class Release(
        val id: String,
        val name: String,
        val releaseDate: String?,
        val year: Int?,
        val artwork: String?,
        /** Round 7: Spotify's type of it (`ALBUM`, `SINGLE`, `EP`, `COMPILATION`), when it says. */
        val kind: String? = null,
    )

    /**
     * [info] when Spotify has the artist; without it, [failed] tells a request that went unanswered from «Spotify has no such artist».
     * Row 1239 (review M1): [partial] — its «Aparece en» pages stopped part way (a later page went unanswered): shown, never final.
     */
    data class Outcome(val info: Info?, val failed: Boolean, val partial: Boolean = false)

    /** Row 1239 (review M1): the «Aparece en» records read ([items]) and whether every page asked for answered ([complete]). */
    data class AppearsOnRead(val items: List<AppearsOn>, val complete: Boolean)

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    /** Owner-approved «Oyentes mensuales»: the full count as Spotify shows it, grouped for [locale] («3.004.978» in Spanish). */
    fun formatListeners(count: Long, locale: java.util.Locale): String = java.text.NumberFormat.getIntegerInstance(locale).format(count)

    /** The Spotify id of the FIRST search hit named exactly [artistName] (accents and case aside); null when none is. */
    fun pickArtistId(artists: List<SpotifyArtist>, artistName: String): String? {
        val wanted = ArtistDiscography.fold(artistName)
        if (wanted.isEmpty()) return null
        return artists.firstOrNull { it.id.isNotBlank() && ArtistDiscography.fold(it.name) == wanted }?.id
    }

    private fun playlistOf(element: JsonElement): SpotifyPlaylist? {
        val data = element.obj()?.get("data").obj() ?: return null
        if (data["__typename"].str() != "Playlist") return null
        val id = data["uri"].str()?.substringAfterLast(':')?.takeIf { it.isNotBlank() } ?: return null
        val images = data["images"].obj()?.get("items").arr()?.firstOrNull().obj()?.get("sources").arr().orEmpty().mapNotNull { source ->
            val o = source.obj() ?: return@mapNotNull null
            SpotifyImage(
                url = o["url"].str() ?: return@mapNotNull null,
                height = o["height"].str()?.toIntOrNull(),
                width = o["width"].str()?.toIntOrNull(),
            )
        }
        return SpotifyPlaylist(
            id = id,
            name = data["name"].str()?.trim().orEmpty(),
            images = images,
            owner = data["ownerV2"].obj()?.get("data").obj()?.get("name").str()?.let { SpotifyPlaylistOwner(displayName = it) },
            uri = "spotify:playlist:$id",
        )
    }

    private fun trackOf(element: JsonElement): SpotifyTrack? {
        val track = element.obj()?.get("track").obj() ?: return null
        val name = track["name"].str()?.trim() ?: return null
        return SpotifyTrack(
            id = track["id"].str().orEmpty(),
            name = name,
            artists = track["artists"].obj()?.get("items").arr().orEmpty().mapNotNull { artist ->
                val o = artist.obj() ?: return@mapNotNull null
                val artistName = o["profile"].obj()?.get("name").str() ?: return@mapNotNull null
                SpotifySimpleArtist(id = o["uri"].str()?.substringAfterLast(':'), name = artistName, uri = o["uri"].str())
            },
            durationMs = track["duration"].obj()?.get("totalMilliseconds").str()?.toIntOrNull() ?: 0,
            uri = track["uri"].str(),
        )
    }

    /**
     * One release node of `discography` (`latest`, or one of `albums` / `singles` `items[].releases.items[]`). Spotify fills a date it only
     * knows to the year with January 1st (`"precision":"YEAR"`), so only a `DAY` precision gives a [Release.releaseDate].
     */
    internal fun releaseOf(element: JsonElement?): Release? {
        val node = element.obj() ?: return null
        val id = node["uri"].str()?.substringAfterLast(':')?.takeIf { it.isNotBlank() } ?: node["id"].str() ?: return null
        val name = node["name"].str()?.trim() ?: return null
        val date = node["date"].obj()
        val year = date?.get("year").str()?.toIntOrNull()
        val month = date?.get("month").str()?.toIntOrNull()
        val day = date?.get("day").str()?.toIntOrNull()
        val releaseDate = if (year != null && month != null && day != null && date?.get("precision").str() == "DAY") {
            // ROOT: the app sets the default locale to the user's language, and %d would write Persian/Arabic/Bengali digits,
            // which then compare as text above any ASCII day (the latest-release choice compares these strings).
            String.format(java.util.Locale.ROOT, "%04d-%02d-%02d", year, month, day)
        } else {
            null
        }
        val artwork = node["coverArt"].obj()?.get("sources").arr().orEmpty().mapNotNull { it.obj() }
            .maxByOrNull { it["width"].str()?.toIntOrNull() ?: 0 }?.get("url").str()
        return Release(id, name, releaseDate, year, artwork, node["type"].str())
    }

    /**
     * Round 7: every release of `discography`'s `albums`, `singles`, `compilations` and `popularReleasesAlbums` groups (each item, or its
     * `releases.items[]`), each once by id, newest first. A group's `COMPILATION` type comes from the group when the node says none.
     */
    internal fun discographyOf(discography: JsonObject?): List<Release> {
        discography ?: return emptyList()
        val out = ArrayList<Release>()
        for ((group, kind) in listOf("albums" to "ALBUM", "singles" to "SINGLE", "compilations" to "COMPILATION", "popularReleasesAlbums" to null)) {
            for (item in discography[group].obj()?.get("items").arr().orEmpty()) {
                val nodes = item.obj()?.get("releases").obj()?.get("items").arr() ?: listOf(item)
                nodes.mapNotNull(::releaseOf).mapTo(out) { release -> if (release.kind == null && kind != null) release.copy(kind = kind) else release }
            }
        }
        return out.distinctBy { it.id }.sortedByDescending { it.releaseDate ?: it.year?.toString().orEmpty() }
    }

    /**
     * The artist's newest release on Spotify: `discography.latest` and the first (newest) of its albums and of its singles — Spotify sends
     * no `latest` for some artists — the most recent of them by date (year, then the known day), `latest` on a tie.
     */
    internal fun latestReleaseOf(discography: JsonObject?): Release? {
        discography ?: return null
        fun firstOf(group: String) = discography[group].obj()?.get("items").arr()?.firstOrNull().obj()
            ?.let { it["releases"].obj()?.get("items").arr()?.firstOrNull() ?: it }
        return listOfNotNull(releaseOf(discography["latest"]), releaseOf(firstOf("albums")), releaseOf(firstOf("singles")))
            .maxWithOrNull(compareBy<Release>({ it.year ?: Int.MIN_VALUE }, { it.releaseDate != null }, { it.releaseDate.orEmpty() }))
    }

    /** `relatedContent.appearsOn` of an `artistUnion` (overview or [Spotify.artistAppearsOn]): each item's first release, once by id. */
    internal fun appearsOnOf(artistUnion: JsonObject?): List<AppearsOn> {
        val items = artistUnion?.get("relatedContent").obj()?.get("appearsOn").obj()?.get("items").arr().orEmpty()
        return items.mapNotNull { item ->
            val node = item.obj()?.get("releases").obj()?.get("items").arr()?.firstOrNull().obj() ?: return@mapNotNull null
            val release = releaseOf(node) ?: return@mapNotNull null
            val artists = node["artists"].obj()?.get("items").arr().orEmpty()
                .mapNotNull { it.obj()?.get("profile").obj()?.get("name").str()?.trim() }
            AppearsOn(release, artists)
        }.distinctBy { it.release.id }
    }

    /** Row 1239: the records `queryArtistAppearsOn` is asked for a page at a time (psst's page). */
    const val APPEARS_ON_PAGE = 50

    /**
     * Row 1239 (owner, beta 19: «"Aparece en"… lo comparo con Apple Music y Spotify y nada que ver»): every page of Spotify's «Aparece en»
     * ([page]: the `artistUnion` at an offset, null when unanswered), [APPEARS_ON_PAGE] at a time from 0, until its `totalCount`, an
     * empty page or [iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.MAX_SPOTIFY_APPEARS_ON] — then the overview's [preview]
     * (its first records), each record once, in Spotify's order. An unanswered page keeps what came before it; none answered: [preview].
     * Review M1: a page past the first that went unanswered leaves the read not [AppearsOnRead.complete] (asked again on a later visit);
     * the first one unanswered is complete only when [notServed] says Spotify does not serve the query (its hash refused): the overview's
     * records, as before row 1239. Second review (M-a): a 429 or the network on the first page is no such answer.
     */
    internal suspend fun allAppearsOn(
        preview: List<AppearsOn>,
        notServed: () -> Boolean = { true },
        page: suspend (offset: Int) -> JsonObject?,
    ): AppearsOnRead {
        val max = iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.MAX_SPOTIFY_APPEARS_ON
        val read = ArrayList<AppearsOn>()
        var offset = 0
        var complete = true
        while (offset < max) {
            val union = page(offset)
            if (union == null) {
                complete = offset == 0 && notServed()
                break
            }
            val section = union["relatedContent"].obj()?.get("appearsOn").obj()
            if (section?.get("items").arr().isNullOrEmpty()) break
            read += appearsOnOf(union)
            offset += APPEARS_ON_PAGE
            val total = section?.get("totalCount").str()?.toIntOrNull()
            if (total != null && offset >= total) break
        }
        return AppearsOnRead((read + preview).distinctBy { it.release.id }.take(max), complete)
    }

    /** Row 1286: the releases `queryArtistDiscographyAll` is asked for a page at a time (as [APPEARS_ON_PAGE]). */
    const val DISCOGRAPHY_PAGE = 50

    /** Row 1286: the releases read ([releases]) and whether every page asked for answered ([complete]). */
    data class DiscographyRead(val releases: List<Release>, val complete: Boolean)

    /** Row 1286: `discography.all` of an `artistUnion` ([Spotify.artistDiscographyAll]): each item's first release, once by id. */
    internal fun discographyAllOf(artistUnion: JsonObject?): List<Release> =
        artistUnion?.get("discography").obj()?.get("all").obj()?.get("items").arr().orEmpty()
            .mapNotNull { item -> releaseOf(item.obj()?.get("releases").obj()?.get("items").arr()?.firstOrNull()) }
            .distinctBy { it.id }

    /**
     * Row 1286 (owner: «completar la discografía que se ve en pantalla»; «de Spotify solo llega una parte»): every page of the artist's
     * whole Spotify discography ([page]: the `artistUnion` at an offset, null when unanswered), [DISCOGRAPHY_PAGE] at a time from 0, until
     * its `totalCount`, an empty page or [iad1tya.echo.music.utils.AppleMusicArtistPage.LOOKUP_CAP] — then the overview's [preview], each
     * release once. The same reading as [allAppearsOn]: a page past the first that went unanswered leaves it not [DiscographyRead.complete];
     * the first one unanswered gives [preview] alone, complete only when [notServed] says Spotify does not serve the query (412).
     */
    internal suspend fun allDiscography(
        preview: List<Release>,
        notServed: () -> Boolean = { true },
        page: suspend (offset: Int) -> JsonObject?,
    ): DiscographyRead {
        val max = iad1tya.echo.music.utils.AppleMusicArtistPage.LOOKUP_CAP
        val read = ArrayList<Release>()
        var offset = 0
        var complete = true
        while (offset < max) {
            val union = page(offset)
            if (union == null) {
                complete = offset == 0 && notServed()
                break
            }
            val all = union["discography"].obj()?.get("all").obj()
            if (all?.get("items").arr().isNullOrEmpty()) break
            read += discographyAllOf(union)
            offset += DISCOGRAPHY_PAGE
            val total = all?.get("totalCount").str()?.toIntOrNull()
            if (total != null && offset >= total) break
        }
        return DiscographyRead((read + preview).distinctBy { it.id }.take(max), complete)
    }

    /**
     * Row 1286: [allDiscography] of the Spotify artist [spotifyId], [preview] being the overview's releases. With the token in memory; with
     * none, one read token first — never a new one for a refused page (a rotated hash would mint one per artist). Nothing logged.
     */
    suspend fun fetchDiscography(context: android.content.Context, spotifyId: String, preview: List<Release>): DiscographyRead {
        if (Spotify.accessToken == null) {
            val repository = iad1tya.echo.music.spotifyimport.SpotifyImportRepository.get(context)
            val hasToken = runCatching { repository.ensureSpotifyReadToken() }.getOrDefault(false)
            currentCoroutineContext().ensureActive()
            if (!hasToken) return DiscographyRead(preview, complete = false)
        }
        var firstFailure: Throwable? = null
        var refreshed = false
        val read = allDiscography(preview, notServed = { (firstFailure as? Spotify.SpotifyException)?.statusCode == 412 }) { offset ->
            withFreshToken(
                mayRefresh = { !refreshed.also { refreshed = true } },
                refresh = {
                    val repository = iad1tya.echo.music.spotifyimport.SpotifyImportRepository.get(context)
                    runCatching { repository.ensureSpotifyReadToken() }.getOrDefault(false).also { currentCoroutineContext().ensureActive() }
                },
            ) { Spotify.artistDiscographyAll(spotifyId, DISCOGRAPHY_PAGE, offset) }
                .onFailure { if (offset == 0) firstFailure = it }.getOrNull()
        }
        currentCoroutineContext().ensureActive()
        return read
    }

    /**
     * Row 1286 (review): [read], and once more after [refresh] when it failed with 401 (the token in memory expired) and [mayRefresh] — as
     * [withReadToken] does, once per read; never for any other failure (a refused query, 412, would mint a token per artist).
     */
    internal suspend fun <T> withFreshToken(mayRefresh: () -> Boolean, refresh: suspend () -> Boolean, read: suspend () -> Result<T>): Result<T> {
        val first = read()
        if ((first.exceptionOrNull() as? Spotify.SpotifyException)?.statusCode != 401 || !mayRefresh()) return first
        return if (refresh()) read() else first
    }

    /** The parts of one `artistUnion` (see [Spotify.artistOverview]) the artist page uses; null when it is not an artist. */
    fun parseOverview(artistUnion: JsonObject, spotifyId: String, artistName: String): Info? = runCatching {
        if (artistUnion["profile"].obj() == null) return@runCatching null
        val related = artistUnion["relatedContent"].obj()
        val playlists = (related?.get("featuringV2").obj()?.get("items").arr().orEmpty() +
            related?.get("discoveredOnV2").obj()?.get("items").arr().orEmpty())
            .mapNotNull(::playlistOf)
            .distinctBy { it.id }
        val thisIs = ArtistThisIs.pick(playlists, artistName)
        Info(
            spotifyId = spotifyId,
            monthlyListeners = artistUnion["stats"].obj()?.get("monthlyListeners").str()?.toLongOrNull()?.takeIf { it > 0 },
            biography = artistUnion["profile"].obj()?.get("biography").obj()?.get("text").str(),
            topTracks = artistUnion["discography"].obj()?.get("topTracks").obj()?.get("items").arr().orEmpty().mapNotNull(::trackOf),
            thisIs = thisIs,
            includedIn = playlists.filter { it.id != thisIs?.id && it.name.isNotBlank() }.take(MAX_INCLUDED_IN),
            latestRelease = latestReleaseOf(artistUnion["discography"].obj()),
            relatedArtists = iad1tya.echo.music.utils.discovery.DiscoveryParsers.spotifyRelatedArtists(artistUnion),
            discography = discographyOf(artistUnion["discography"].obj()),
            appearsOn = appearsOnOf(artistUnion),
        )
    }.getOrNull()

    /**
     * The Spotify page of [artistName]: a read token (the session's, else an anonymous one), one search and one `queryArtistOverview`.
     * Cancellation is passed on; nothing else is thrown.
     */
    suspend fun fetch(context: android.content.Context, artistName: String, withAppearsOn: Boolean = false): Outcome {
        val name = artistName.trim()
        if (name.isEmpty()) return Outcome(null, failed = false)
        val found = withReadToken(context) { Spotify.search(name, types = listOf("artist"), limit = 5) }
            ?: return Outcome(null, failed = true)
        val id = pickArtistId(found.artists?.items.orEmpty(), name) ?: return Outcome(null, failed = false)
        val overview = withReadToken(context) { Spotify.artistOverview(id) } ?: return Outcome(null, failed = true)
        val info = parseOverview(overview, id, name)
        // Owner 2026-12-08: for the artist page only ([withAppearsOn]), its own query with the token already in hand — never a new token
        // for it (a rejected hash would mint one per artist). Row 1239: every page of it ([allAppearsOn]), not only when the overview
        // carries none (the overview carries its first records alone). Unanswered: the overview's records.
        if (!withAppearsOn || info == null || Spotify.accessToken == null) {
            return Outcome(info, failed = false)
        }
        // Second review (M-a): why the first page went unanswered — only a refused hash (412) is «Spotify does not serve it».
        var firstFailure: Throwable? = null
        val appearsOn = allAppearsOn(info.appearsOn, notServed = { (firstFailure as? Spotify.SpotifyException)?.statusCode == 412 }) { offset ->
            Spotify.artistAppearsOn(id, APPEARS_ON_PAGE, offset).onFailure { if (offset == 0) firstFailure = it }.getOrNull()
        }
        currentCoroutineContext().ensureActive()
        val items = appearsOn.items
        return Outcome(if (items == info.appearsOn) info else info.copy(appearsOn = items), failed = false, partial = !appearsOn.complete)
    }

    /**
     * [read] with the Spotify token already in memory (the session's, or the anonymous one an earlier read minted); only when there is none
     * or the read fails, a fresh read token ([iad1tya.echo.music.spotifyimport.SpotifyImportRepository.ensureSpotifyReadToken]) and one
     * more try — so an artist page does not mint a token per request. Null when it still fails. Cancellation is passed on.
     */
    suspend fun <T> withReadToken(context: android.content.Context, read: suspend () -> Result<T>): T? {
        if (Spotify.accessToken != null) {
            read().getOrNull()?.let { return it }
            currentCoroutineContext().ensureActive()
        }
        val repository = iad1tya.echo.music.spotifyimport.SpotifyImportRepository.get(context)
        val hasToken = runCatching { repository.ensureSpotifyReadToken() }.getOrDefault(false)
        currentCoroutineContext().ensureActive()
        if (!hasToken) return null
        val result = read().getOrNull()
        currentCoroutineContext().ensureActive()
        return result
    }
}
