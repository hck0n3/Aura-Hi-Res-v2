package iad1tya.echo.music.releaseradar

import iad1tya.echo.music.db.entities.ReleaseRadarItem
import iad1tya.echo.music.db.entities.UpcomingReleaseEntity
import iad1tya.echo.music.ui.screens.artist.ArtistDiscography
import iad1tya.echo.music.utils.AppleMusicAlbumPage
import iad1tya.echo.music.utils.ExternalCatalog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Owner 2026-12-03 («Novedades con Apple»): the followed artists' releases as Apple Music lists them, with Apple's exact date — the day
 * it comes out even when YouTube Music has not got it yet, and the releases ANNOUNCED for the coming days (Apple's pre-releases). Read
 * from the public iTunes API: the artist's Apple id once (`search?entity=musicArtist`, exact name), then their newest albums ten artists a
 * request (`lookup?id=…&entity=album&sort=recent`; checked 2026-12-03: it lists pre-releases with their future date, which the iTunes
 * search does not). The radar pass ([ReleaseRadarWorker]) turns them into the normal playable radar row once YouTube Music has the album,
 * and meanwhile into a «Próximamente» card ([UpcomingReleaseEntity], id [UPCOMING_ID_PREFIX]…) that says its date or «No disponible aún».
 * Nothing here is logged (artist names and titles are user data, AGENTS rule 4).
 */
object AppleReleases {

    /** `release_radar.source` of a release Apple dated (its row is playable: it holds the YouTube Music album). */
    const val SOURCE_APPLE = "apple"

    /** Id prefix of the «Próximamente» rows this source writes, so it prunes only its own. */
    const val UPCOMING_ID_PREFIX = "apple:"

    /** Artists per `lookup` request. */
    const val LOOKUP_BATCH = 10

    /**
     * Albums asked per artist. `sort=recent` orders by when Apple ADDED the album, not by its date (a re-added 2012 album came first);
     * on 2026-12-03 every release of the last 60 days and every pre-release of six artists sat within the first six of fifty. 25 per
     * artist keeps margin at ~22 KB (compressed) for ten artists.
     */
    const val LOOKUP_LIMIT_PER_ARTIST = 25

    /** New artist-id searches per pass: Apple documents about 20 calls a minute for the iTunes API. The answers are remembered. */
    const val RESOLVE_PER_PASS = 20

    data class Release(
        val appleId: String,
        val artistId: String,
        val artist: String,
        /** Without iTunes' «- Single» / «- EP» suffix ([ExternalCatalog.itunesCollectionTitle]), as YouTube Music names the album. */
        val title: String,
        val rawTitle: String,
        val date: LocalDate,
        val trackCount: Int,
        val artworkUrl: String?,
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val ARTWORK_SIZE = Regex("""\d+x\d+bb""")

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    /** Folded name: the key of the remembered artist ids. */
    fun nameKey(name: String): String = ArtistDiscography.fold(name)

    /** The Apple id of [name] from an iTunes `entity=musicArtist` search: the first artist with exactly that name; null when none. */
    internal fun pickArtistId(body: String, name: String): String? = runCatching {
        val wanted = nameKey(name)
        if (wanted.isEmpty()) return@runCatching null
        json.parseToJsonElement(body.trim()).obj()?.get("results").arr().orEmpty()
            .mapNotNull { it.obj() }
            .firstOrNull { it["wrapperType"].str() == "artist" && nameKey(it["artistName"].str().orEmpty()) == wanted }
            ?.get("artistId").str()
    }.getOrNull()

    /** Whether an iTunes answer came back at all (an empty search is an answer: «Apple has no such artist»). */
    internal fun isItunesAnswer(body: String): Boolean =
        runCatching { json.parseToJsonElement(body.trim()).obj()?.get("results") is JsonArray }.getOrDefault(false)

    /** Every dated album of a `lookup` answer (the artist rows and undated albums left out); null when it is not an iTunes answer. */
    internal fun parseLookup(body: String): List<Release>? = runCatching {
        val results = json.parseToJsonElement(body.trim()).obj()?.get("results").arr() ?: return@runCatching null
        results.mapNotNull { it.obj() }.mapNotNull { o ->
            if (o["wrapperType"].str() != "collection") return@mapNotNull null
            val id = o["collectionId"].str() ?: return@mapNotNull null
            val raw = o["collectionName"].str()?.trim() ?: return@mapNotNull null
            val date = o["releaseDate"].str()?.takeIf { it.length >= 10 }?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
                ?: return@mapNotNull null
            Release(
                appleId = id,
                artistId = o["artistId"].str().orEmpty(),
                artist = o["artistName"].str().orEmpty().trim(),
                title = ExternalCatalog.itunesCollectionTitle(raw),
                rawTitle = raw,
                date = date,
                trackCount = (o["trackCount"] as? JsonPrimitive)?.intOrNull ?: 0,
                artworkUrl = o["artworkUrl100"].str()?.replace(ARTWORK_SIZE, "600x600bb"),
            )
        }
    }.getOrNull()

    /** Second review of row 1215: one collection's songs (ms, 0 when Apple gave none) and how many music videos its count holds. */
    data class Tracks(val songsMs: List<Int>, val videos: Int)

    /**
     * Review of row 1215: each collection's songs and music videos of a `lookup?id=…&entity=song` answer — the proof
     * [UpcomingDueCheck.proves] needs. Only `kind` song is a song: «the eternal sunshine tour live» counts 24 = 23 songs + 1 video,
     * «HABIBTI (FOMO)» 24 with 9 videos (2026-12-14). A collection with no track row is absent. Null when it is not an iTunes answer.
     */
    internal fun parseTracks(body: String): Map<String, Tracks>? = runCatching {
        val results = json.parseToJsonElement(body.trim()).obj()?.get("results").arr() ?: return@runCatching null
        results.mapNotNull { it.obj() }
            .filter { it["wrapperType"].str() == "track" }
            .mapNotNull { o -> o["collectionId"].str()?.let { it to o } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, tracks) ->
                Tracks(
                    songsMs = tracks.filter { it["kind"].str() == "song" }.map { (it["trackTimeMillis"] as? JsonPrimitive)?.intOrNull ?: 0 },
                    videos = tracks.count { it["kind"].str() == "music-video" },
                )
            }
    }.getOrNull()

    /** What one pass learns, split: released inside [windowStart]..[today] and announced for after [today]; only the artists' OWN albums. */
    data class Split(val released: List<Release>, val upcoming: List<Release>)

    fun split(releases: List<Release>, ownIds: Set<String>, today: LocalDate, windowStart: LocalDate): Split {
        val own = releases.filter { it.artistId in ownIds }.distinctBy { it.appleId }
        return Split(
            released = own.filter { !it.date.isBefore(windowStart) && !it.date.isAfter(today) },
            upcoming = own.filter { it.date.isAfter(today) },
        )
    }

    /** A released Apple release keeps its «No disponible aún» card while the radar still searches YouTube Music for it every pass. */
    fun unavailableKeptSince(today: LocalDate): LocalDate = today.minusDays(ReleaseRadarRetention.LOOKUP_RETRY_DAYS)

    fun isAppleUpcoming(row: UpcomingReleaseEntity): Boolean = row.id.startsWith(UPCOMING_ID_PREFIX)

    /**
     * «No disponible aún» only on an Apple card whose day came (the radar still searches YouTube Music for it). Another source's card
     * with a past day may just be stale (Spotify's scan did not run), so it keeps saying its date.
     */
    fun showsNotAvailableYet(row: UpcomingReleaseEntity, today: LocalDate): Boolean = isAppleUpcoming(row) && !dayOf(row).isAfter(today)

    /** Row 366 (only followed artists): the ids of the Apple cards whose artist is no longer subscribed in Aura, also when none is. */
    fun unfollowedCards(rows: List<UpcomingReleaseEntity>, followedArtistIds: Set<String>): List<String> =
        rows.filter { isAppleUpcoming(it) && it.artistId !in followedArtistIds }.map { it.id }

    /** The day of an upcoming row (its epoch is that day's start in UTC, as every writer of the table stores it). */
    fun dayOf(row: UpcomingReleaseEntity): LocalDate = java.time.Instant.ofEpochMilli(row.releaseEpochMs).atZone(ZoneOffset.UTC).toLocalDate()

    fun epochOf(date: LocalDate): Long = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()

    /** Row 1217: `prunePastUpcoming`'s bound — the cards whose day is before the user's [today] (never one still to come). */
    fun pruneBefore(today: LocalDate): Long = epochOf(today)

    /**
     * Review of row 1216: another source's (Spotify's) cards whose album the radar pass read with another date — Spotify's date now,
     * never a guessed one. Matched by the album id only (the card's id is Spotify's album id), so a single with the album's name never
     * moves the album's card.
     */
    fun correctedSpotifyCards(rows: List<UpcomingReleaseEntity>, dates: Map<String, LocalDate>): List<UpcomingReleaseEntity> =
        rows.filterNot(::isAppleUpcoming).mapNotNull { row ->
            dates[row.id]?.takeIf { it != dayOf(row) }?.let { row.copy(releaseEpochMs = epochOf(it)) }
        }

    /** The «Próximamente» row of an Apple release; [previous] keeps the user's «Guardar al salir». */
    fun upcomingRow(release: Release, auraArtistId: String, previous: UpcomingReleaseEntity?): UpcomingReleaseEntity =
        UpcomingReleaseEntity(
            id = UPCOMING_ID_PREFIX + release.appleId,
            artistId = auraArtistId,
            artistName = release.artist,
            title = release.title,
            releaseEpochMs = epochOf(release.date),
            artworkUri = release.artworkUrl ?: previous?.artworkUri,
            youtubeBrowseId = null,
            presaved = previous?.presaved == true,
        )

    /**
     * The «Próximamente» shelf as drawn: an Apple card for a release another source already announces is left out (the other card
     * stays), and an Apple «No disponible aún» card older than [unavailableKeptSince] is dropped even before the next pass prunes it.
     * Owner 2026-12-12 («los estrenos si ya estrenaron no los mantengas allí»): a card whose release is already in the radar goes —
     * [released] is the radar's latest day per `ReleaseRadarMatching.dedupeKey`, matched only from the card's day (a day early for
     * the stores' time zones; a title-track single out weeks before its album does not take the album's card) and only when both
     * artist and title keep letters after the key's folding ([letterKey], eighth review: a non-Latin title by its own letters) — and another source's card goes
     * on its day, presaved or not (the radar pass still saves a presaved album from the stored row). Fifth/sixth reviews of row 1215:
     * [released] as [releasedDays] builds it — Apple's «Instagram (feat. Blessd & Wisin)» card is out with Spotify's single «Instagram»
     * ([releasedOn]); and an Apple card goes beside another source's card of the same release, a guest credit apart, of the same days.
     */
    fun visibleUpcoming(
        rows: List<UpcomingReleaseEntity>,
        today: LocalDate,
        released: Map<String, LocalDate> = emptyMap(),
    ): List<UpcomingReleaseEntity> {
        val othersRows = rows.filterNot(::isAppleUpcoming)
        // Eighth review: by [letterKey] (every letter kept: «LOVE 사랑» is not «LOVE 이별»).
        val others = othersRows.mapNotNullTo(HashSet()) { letterKey(it.artistName, it.title) }
        // Sixth review (M7): another source's card by its own key (a title without a guest credit) → its days.
        val othersDays = othersRows.mapNotNull { card -> letterKey(card.artistName, card.title)?.let { it to dayOf(card) } }
            .groupBy({ it.first }, { it.second })
        val oldest = unavailableKeptSince(today)
        return rows.filter { row ->
            val key = letterKey(row.artistName, row.title)
            val out = releasedOn(row.artistName, row.title, released)?.let { !it.isBefore(dayOf(row).minusDays(1)) } == true
            val announcedElsewhere = (key != null && key in others) || letterCreditFreeKey(row.artistName, row.title)?.let { bare ->
                othersDays[bare].orEmpty().any { kotlin.math.abs(it.toEpochDay() - dayOf(row).toEpochDay()) <= 1 }
            } == true
            when {
                out -> false
                isAppleUpcoming(row) -> !announcedElsewhere && !dayOf(row).isBefore(oldest)
                else -> dayOf(row).isAfter(today)
            }
        }
    }

    /**
     * Third review of row 1215: the Apple cards a pass is about to write back, without those whose release a «Próximamente» check
     * turned into a radar row meanwhile ([rows] of their keys) — the rule [visibleUpcoming] hides them by: a row of the same release
     * ([releasedOn]) from the card's day − 1 on. An older single of the album's name keeps the album's card.
     */
    fun withoutReleased(cards: List<UpcomingReleaseEntity>, rows: List<ReleaseRadarItem>): List<UpcomingReleaseEntity> {
        val released = releasedDays(rows)
        return cards.filterNot { card ->
            releasedOn(card.artistName, card.title, released)?.let { !it.isBefore(dayOf(card).minusDays(1)) } == true
        }
    }

    /**
     * Fifth review of row 1215: the keys a release answers to — its radar key ([ReleaseRadarMatching.dedupeKey]) and the same without a
     * guest credit, a store suffix or an explicit mark ([UpcomingDueCheck.creditlessKey]); none whose artist or title folds to nothing
     * (a non-Latin title would collide with every other one of its artist). Sixth/seventh reviews: only for the rows a pass reads by
     * key; whether a release is OUT goes by [releasedOn], and which card inherits «Guardar al estrenarse» by [sameCardRelease], one way.
     */
    fun releaseKeys(artist: String, title: String): List<String> =
        listOf(ReleaseRadarMatching.dedupeKey(artist, title), UpcomingDueCheck.creditlessKey(artist, title))
            .filter { !it.startsWith("|") && !it.endsWith("|") }
            .distinct()

    /** A radar key that folds to letters on both sides (a non-Latin title folds to nothing: it would collide). */
    private fun validKey(key: String): String? = key.takeIf { !it.startsWith("|") && !it.endsWith("|") }

    /**
     * Sixth review of row 1215: the key of a title WITH a store suffix, an explicit mark or a guest credit, without them («Instagram
     * (feat. Blessd & Wisin)» → «Instagram»); null when the title has none (its own key is all there is).
     */
    fun creditFreeKey(artist: String, title: String): String? {
        val bare = validKey(UpcomingDueCheck.creditlessKey(artist, title)) ?: return null
        return bare.takeIf { it != ReleaseRadarMatching.dedupeKey(artist, title) }
    }

    private val ASCII_FOLD = Regex("[a-z0-9 ]*")

    /**
     * Row 1215 (eighth review): the key [releasedDays], [releasedOn] and [visibleUpcoming] compare by — the radar key
     * ([ReleaseRadarMatching.dedupeKey]) when the artist and the title fold to Latin letters and digits only (unchanged for them), else
     * both folded with every letter kept ([ArtistDiscography.fold]: the radar key keeps only a-z and 0-9, so «LOVE 사랑» and «LOVE 이별»
     * were both «love» and one hid or skipped the other). Null when either folds to nothing.
     */
    fun letterKey(artist: String, title: String): String? {
        val a = ArtistDiscography.fold(artist)
        val t = ArtistDiscography.fold(title)
        if (a.isEmpty() || t.isEmpty()) return null
        return if (ASCII_FOLD.matches(a) && ASCII_FOLD.matches(t)) validKey(ReleaseRadarMatching.dedupeKey(artist, title)) else "$a|$t"
    }

    /** [creditFreeKey] in [letterKey] form. */
    private fun letterCreditFreeKey(artist: String, title: String): String? {
        val bare = letterKey(artist, UpcomingDueCheck.creditlessTitle(title)) ?: return null
        return bare.takeIf { it != letterKey(artist, title) }
    }

    /** [releasedDays]' entries for a single or an EP, by its own key: what a card with a guest credit may match ([releasedOn]). */
    private const val SINGLE_KEY_PREFIX = "single:"

    /**
     * Fifth/sixth reviews of row 1215: the radar's latest day per key of its rows (what [visibleUpcoming] and [withoutReleased] read) —
     * every row by its own key, and a single or an EP also as [SINGLE_KEY_PREFIX] + its key.
     */
    fun releasedDays(rows: Collection<ReleaseRadarItem>): Map<String, LocalDate> {
        val released = HashMap<String, LocalDate>()
        for (row in rows) {
            // Eighth review: a hidden year-only row is not drawn anywhere; it does not stand for a release either.
            if (ReleaseRadarRetention.isHiddenYt(row)) continue
            val day = row.releaseDate.toLocalDate()
            val key = letterKey(row.artist, row.title) ?: continue
            released.merge(key, day) { a, b -> maxOf(a, b) }
            if (row.type == ReleaseRadarMatching.TYPE_SINGLE || row.type == ReleaseRadarMatching.TYPE_EP) {
                released.merge(SINGLE_KEY_PREFIX + key, day) { a, b -> maxOf(a, b) }
            }
        }
        return released
    }

    /**
     * Sixth review of row 1215: the radar's latest day of a card's release — a row of its own key; or, for a card whose title carries
     * a guest credit or a store suffix ([creditFreeKey]: Apple keeps «(feat. X)» in a single's name), a SINGLE or an EP of the title
     * without it (Spotify's «Instagram»). Never the other way round: an album «X» is not out because the single «X (feat. Y)» of its
     * eve is, and a single does not take an album card's credit-free name.
     */
    fun releasedOn(artist: String, title: String, released: Map<String, LocalDate>): LocalDate? {
        val own = letterKey(artist, title)?.let { released[it] }
        val single = letterCreditFreeKey(artist, title)?.let { released[SINGLE_KEY_PREFIX + it] }
        return listOfNotNull(own, single).maxOrNull()
    }

    /**
     * Row 1215 (fourth review): a card the pass must not drop although Apple no longer gives it as a card — its eve, its day or the
     * days the radar still searches it ([unavailableKeptSince]), with no release row of its key yet ([withoutReleased]). The pass
     * skipped it (held by an older single of that name, or not the artist's newest): the «Próximamente» check proves it. Sixth review:
     * never a card whose title has no radar key (a non-Latin title): the check cannot look it up, so it is not kept for it.
     */
    fun awaitsItsRow(card: UpcomingReleaseEntity, today: LocalDate, rows: Collection<ReleaseRadarItem>): Boolean {
        val day = dayOf(card)
        return releaseKeys(card.artistName, card.title).isNotEmpty() &&
            !day.isAfter(today.plusDays(1)) && !day.isBefore(unavailableKeptSince(today)) &&
            withoutReleased(listOf(card), rows.toList()).isNotEmpty()
    }

    /**
     * Sixth review of row 1215: the marked («Guardar al estrenarse») Apple cards Apple no longer gives at all ([splitIds]: every id of
     * its answer) for an artist it answered ([answeredArtists]) — a pre-order's id replaced at release, or withdrawn. Only these pass
     * their mark on ([sameCardRelease]).
     */
    fun goneMarkedCards(
        existing: List<UpcomingReleaseEntity>,
        splitIds: Set<String>,
        answeredArtists: Set<String>,
    ): List<UpcomingReleaseEntity> =
        existing.filter { isAppleUpcoming(it) && it.presaved && it.id !in splitIds && it.artistId in answeredArtists }

    /**
     * Sixth review of row 1215: whether the new card [b] is the release of the gone marked card [a] — the same day and artist, and the
     * same title. Seventh review: one way only, as [creditFreeKey]: the same title a store suffix or an explicit mark apart
     * ([UpcomingDueCheck.exactTitleKey]: «X» and «X [Clean]»), or [a]'s title without its guest credit is [b]'s («Instagram (feat.
     * Blessd & Wisin)» → «Instagram»); never the marked album «X» to the single «X (feat. Y)». Titles compared with every letter kept.
     */
    fun sameCardRelease(a: UpcomingReleaseEntity, b: UpcomingReleaseEntity): Boolean {
        if (dayOf(a) != dayOf(b) || nameKey(a.artistName) != nameKey(b.artistName)) return false
        val own = UpcomingDueCheck.exactTitleKey(b.title)
        if (own.isEmpty()) return false
        return own == UpcomingDueCheck.exactTitleKey(a.title) || own == UpcomingDueCheck.creditlessTitleKey(a.title)
    }

    /**
     * Sixth review of row 1215: the «Próximamente» cards a check found already out under another radar key (card id → that album's
     * playId), stored as `id<TAB>playId` (the same form as the remembered Apple ids).
     */
    fun readHeldCards(entries: Set<String>): Map<String, String> = entries.mapNotNull { entry ->
        val tab = entry.indexOf('\t')
        if (tab > 0 && tab < entry.length - 1) entry.substring(0, tab) to entry.substring(tab + 1) else null
    }.toMap()

    fun writeHeldCards(held: Map<String, String>): Set<String> = held.map { (id, playId) -> "$id\t$playId" }.toSet()

    /** Apple answers the iTunes API's rate limit with 403 (seen 2026-12-03, empty body); 429 is the standard code for it. */
    fun isRateLimited(status: Int): Boolean = status == 403 || status == 429

    /**
     * After a pass met the rate limit, the Apple step asks nothing for this long: Apple documents about 20 calls a minute, so a pull
     * made right after it would only be refused again and keep the limit on. The next pass after it asks as usual.
     */
    const val RATE_LIMIT_COOLDOWN_MS = 60_000L

    fun coolingDown(limitedAtMs: Long, nowMs: Long): Boolean = nowMs - limitedAtMs in 0L until RATE_LIMIT_COOLDOWN_MS

    /**
     * The order of a pass's lookups: the artists Apple answered longest ago (or never) first. A rate limit stops a pass part-way
     * through, always after the same first batches, so the artists past that point were never asked; now they go first next pass.
     * Ties keep their order.
     */
    fun oldestAnsweredFirst(appleIds: List<String>, answeredAt: Map<String, Long>): List<String> =
        appleIds.sortedBy { answeredAt[it] ?: Long.MIN_VALUE }

    /** When Apple last answered each artist's lookup, stored as "appleId\tepochMs"; unreadable entries are dropped. */
    fun readAnsweredAt(stored: Set<String>): Map<String, Long> = stored.mapNotNull { entry ->
        val tab = entry.indexOf('\t')
        if (tab <= 0) return@mapNotNull null
        entry.substring(tab + 1).toLongOrNull()?.let { entry.substring(0, tab) to it }
    }.toMap()

    /** [answeredAt] with the [answered] artists stamped [nowMs], kept only for the Apple ids still remembered ([keep]). */
    fun writeAnsweredAt(answeredAt: Map<String, Long>, answered: Set<String>, nowMs: Long, keep: Set<String>): Set<String> =
        (answeredAt + answered.associateWith { nowMs }).filterKeys { it in keep }.map { (id, at) -> "$id\t$at" }.toSet()

    /**
     * The Apple id of [name] from album hits already fetched (artist name to artist id, e.g. the radar's iTunes album search): the id
     * most of the albums credited to exactly that name carry; null when none, or on a tie. Saves that artist's id search.
     */
    fun artistIdFromAlbums(name: String, albums: List<Pair<String?, String?>>): String? {
        val wanted = nameKey(name)
        if (wanted.isEmpty()) return null
        val counts = albums.filter { (artist, _) -> nameKey(artist.orEmpty()) == wanted }
            .mapNotNull { (_, id) -> id?.takeIf { it.isNotBlank() } }
            .groupingBy { it }.eachCount()
        val top = counts.values.maxOrNull() ?: return null
        return counts.filterValues { it == top }.keys.singleOrNull()
    }

    /**
     * The iTunes requests of ONE radar pass: in [store], then `us` when that store does not answer. The first rate-limit answer
     * ([isRateLimited]) stops every later request of the pass ([limited]): the rest would only fail too; the next pass asks again.
     * Row 1664: a background pass shares the genre cache's per-minute iTunes budget; a request over it is not made (as unanswered).
     */
    class ItunesSession(
        private val store: String,
        private val fetch: suspend (String, Map<String, String>) -> Pair<Int, String?>? = { url, params ->
            if (iad1tya.echo.music.reco.GenreCache.tryTakeItunesRequest()) AppleMusicAlbumPage.getWithStatus(url, params) else null
        },
    ) {
        var limited = false
            private set

        /** The body of one GET of the iTunes API; null when neither store answered or the pass is [limited]. */
        suspend fun get(path: String, params: Map<String, String>): String? {
            for (country in listOf(store, "us").distinct()) {
                if (limited) return null
                val (status, body) = fetch("https://itunes.apple.com/$path", params + ("country" to country)) ?: continue
                if (isRateLimited(status)) limited = true
                if (body != null) return body
            }
            return null
        }
    }

    /**
     * The Apple ids of [names] (folded name → id, "" when Apple has none), [known] first; at most [RESOLVE_PER_PASS] new searches, one at
     * a time, none once [session] is limited. A failed search is not remembered (asked again next pass).
     */
    suspend fun resolveArtistIds(names: List<String>, known: Map<String, String>, session: ItunesSession): Map<String, String> {
        val out = HashMap(known)
        var searches = 0
        for (name in names.distinctBy(::nameKey)) {
            val key = nameKey(name)
            if (key.isEmpty() || key in out) continue
            if (searches >= RESOLVE_PER_PASS || session.limited) break
            searches++
            val body = session.get("search", mapOf("term" to name, "entity" to "musicArtist", "limit" to "5")) ?: continue
            if (!isItunesAnswer(body)) continue
            out[key] = pickArtistId(body, name).orEmpty()
        }
        return out
    }

    /**
     * The newest albums of the artists [appleIds], [LOOKUP_BATCH] a request, one request at a time (none once [session] is limited), plus
     * the ids whose request answered (an artist whose batch failed must not lose its cards). Never throws.
     */
    suspend fun fetchRecent(appleIds: List<String>, session: ItunesSession): Pair<List<Release>, Set<String>> {
        val releases = ArrayList<Release>()
        val answered = HashSet<String>()
        for (batch in appleIds.distinct().filter { it.isNotBlank() }.chunked(LOOKUP_BATCH)) {
            if (session.limited) break
            val body = session.get(
                "lookup",
                mapOf("id" to batch.joinToString(","), "entity" to "album", "limit" to LOOKUP_LIMIT_PER_ARTIST.toString(), "sort" to "recent"),
            ) ?: continue
            val parsed = parseLookup(body) ?: continue
            releases += parsed
            answered += batch
        }
        return releases to answered
    }
}
