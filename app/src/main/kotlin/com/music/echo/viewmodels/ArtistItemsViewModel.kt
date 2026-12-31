

package iad1tya.echo.music.viewmodels

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.models.filterExplicit
import com.music.innertube.models.filterVideoSongs
import iad1tya.echo.music.ui.screens.artist.ArtistGuestBacklog
import iad1tya.echo.music.ui.screens.artist.ArtistSectionBuffer
import iad1tya.echo.music.utils.ItunesAlbumHit
import iad1tya.echo.music.utils.iTunesDiscography
import iad1tya.echo.music.utils.systemRegionCode
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.models.ItemsPage
import kotlinx.coroutines.flow.first
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import iad1tya.echo.music.utils.CompletedDataStore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import timber.log.Timber
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.ceil

// ─────────────────────────────────────────────────────────────────────────────────────────────────
// Reconciliation contract of the artist discography (pure: no network, no Android, unit-testable —
// see DiscographyKeysTest). Kept at file top level, like BackupGate.kt, so the rules that decide which
// releases are "the same album" and which are "already present" can be verified without a device.
// ─────────────────────────────────────────────────────────────────────────────────────────────────

// Instrumental / karaoke / backing-track uploads: a duplicate of a real album with the vocals
// stripped. Dropped during reconciliation UNLESS the artist's genuine iTunes release is itself
// instrumental (see itunesInstrumental in buildCompleteDiscography).
// Row 1039: «pistas» (Funky, «UNO (Pistas Originales)»: the album's backing tracks) — the plural only; «pista» is a word of titles.
private val INSTRUMENTAL = Regex("(?i)\\b(instrumental|karaoke|backing track|playback|pistas)\\b")

/** Row 1039: [title] names an instrumental / backing-track edition ([INSTRUMENTAL]). */
fun isInstrumentalTitle(title: String): Boolean = INSTRUMENTAL.containsMatchIn(title)

/**
 * Row 1039 (review): [title] is an instrumental EDITION of another release — the marker only in its edition part («UNO (Pistas
 * Originales)», «X (Instrumental)»), as [buildInstrumentalTitles] tells them; a release that is instrumental by itself («Instrumental
 * Worship, Vol. 3» of an instrumental pianist) is not one. Review 2: a marker after a dash or a colon («Álbum - Instrumental», «X -
 * Instrumental Version», «Álbum: Pistas») or in brackets is the edition part too.
 */
fun isInstrumentalEdition(title: String): Boolean =
    INSTRUMENTAL.containsMatchIn(title) &&
        !INSTRUMENTAL.containsMatchIn(iTunesDiscography.normalizeTitle(title.replace(INSTRUMENTAL_EDITION_PART, " ")))

/** Review 2: an edition part that names the instrumental: «- Instrumental», «: Pistas», «(Instrumental Version)», «[Karaoke]». */
private val INSTRUMENTAL_EDITION_PART =
    Regex("(?i)(\\s[-–—]\\s*|:\\s*)[^-–—:()\\[\\]]*\\b(instrumental|karaoke|backing track|playback|pistas)\\b[^-–—:()\\[\\]]*$|[(\\[][^()\\[\\]]*\\b(instrumental|karaoke|backing track|playback|pistas)\\b[^()\\[\\]]*[)\\]]")

// Live / acoustic / unplugged editions are DIFFERENT recordings of the same title (common for the
// app's worship/Latin audience: studio + "En Vivo"). They must NOT collapse into the studio album
// during dedupe — unlike deluxe/remaster/instrumental, which are the same recording and do collapse.
private val LIVE_ACOUSTIC =
    Regex("(?i)\\b(en\\s*vivo|ao\\s*vivo|(?<=[-–—(\\[]\\s{0,2})el\\s*concierto|en\\s*directo|live|directo|unplugged|ac[uú]stico|acoustic|en\\s*concierto)\\b")

/** Suffix [reconKey] appends to a live/acoustic edition so it never collapses into the studio one. */
const val LIVE_MARKER = "|live"

/**
 * Structural quality of one YouTube-Music album (song count + whether the median track is long enough to
 * be a real track, not a truncated preview). Kept without the iTunes track-count check so it can be cached
 * independent of which title it matched. Only ever built from a probe that actually RETURNED data — a
 * failed probe is represented by `null`, never by an instance (see fetchAlbumQuality).
 */
data class AlbumQuality(
    val songCount: Int,
    val basicOk: Boolean,
    /**
     * Row 1222 (review): an album of clips ([looksLikeClipBundle]: Lauren Daigle's 8-clip bundle), not one failing only for a short
     * «Reprise» or «Prelude» — what makes the artist page look for another edition, as the album page does.
     */
    val clipBundle: Boolean = false,
)

/**
 * Dedup key: normalized title PLUS a marker so live/acoustic editions stay distinct from the studio
 * release (same title, different recording). normalizeTitle strips "en vivo/live", so we re-add it.
 *
 * THIS IS THE ONE KEY the whole pipeline must use — have/missing, grouping, assembly and merge. Mixing it
 * with the flat normalized title is what let a live edition mask a studio album of the same name, so the
 * studio release was never searched (see buildCompleteDiscography).
 */
fun reconKey(rawTitle: String): String {
    val base = iTunesDiscography.normalizeTitle(rawTitle)
    return if (LIVE_ACOUSTIC.containsMatchIn(rawTitle)) "$base$LIVE_MARKER" else base
}

/**
 * The plain (marker-free) normalized title behind a [reconKey] — iTunes has no separate live entry, so
 * every iTunes-side lookup (expected/floor track counts, instrumental) keys by this.
 */
fun plainKey(key: String): String = key.removeSuffix(LIVE_MARKER)

/**
 * Apply the album quality verdict: needs a long-enough median track AND (when iTunes gives a track count)
 * at least ~60% of [floor], so a truncated/half upload is rejected. A null quality (the probe never ran or
 * failed) is NOT a verdict and is never "complete"; reconciliation still falls back to showing the ungated
 * candidate rather than an empty discography.
 */
fun isComplete(quality: AlbumQuality?, floor: Int?): Boolean {
    if (quality == null || !quality.basicOk) return false
    if (floor != null && floor > 0 && quality.songCount < ceil(floor * 0.6).toInt()) return false
    return true
}

/**
 * Does a base (already-listed) album count as ALREADY PRESENT, i.e. must NOT be re-searched?
 *
 * Only a probe that actually returned data and then FAILED the gate makes an album re-searchable. A `null`
 * quality means the probe never ran (past the fetch cap) or could not complete (YouTube throttling /
 * timeout) — that is INCONCLUSIVE, and the conservative answer is "assume present". Treating an
 * inconclusive probe as "missing" (0.6.97) meant a throttled run filled `missing` with titles the user
 * already sees and burned the search budget on them, so the genuinely absent albums were never looked up.
 * Degrading to "no supplementation" is always better than supplementing the wrong things.
 */
fun countsAsHave(quality: AlbumQuality?, floor: Int?): Boolean =
    quality == null || isComplete(quality, floor)

/**
 * Acceptance floor per normalized title from the merged iTunes store results: how many tracks the SMALLEST
 * LEGITIMATE edition of that release has. Feeds [isComplete] / [countsAsHave].
 *
 * The "multi-track only" rule is the whole point. [iTunesDiscography.normalizeTitle] strips the "- Single"
 * suffix, so iTunes' 1-track "Look Up Child - Single" lands on the SAME key as the 13-track album
 * "Look Up Child". A plain MIN therefore pinned the floor at 1, which collapsed the gate
 * (`songCount < ceil(1 * 0.6)` only rejects an album with ZERO songs): a 3-of-13 truncated upload passed
 * [isComplete], counted as already-present, was never re-completed, and outranked a complete community
 * upload during reconciliation. Only editions with more than one track may set the floor.
 *
 * A title iTunes knows ONLY as a 1-track release really is a single, so it keeps its own count as the floor.
 * Unknown counts (0) never become the floor; a title with nothing but unknowns maps to 0 = "do not gate".
 *
 * "More than one track" is NOT enough on its own, because the same suffix strip also collapses "- EP":
 * a 4-track "X - EP" shares the key of the 12-track album "X" and pins the floor at 4, whose gate is
 * `ceil(4 * 0.6) = 3` — so a 3-of-12 TRUNCATED upload passes [isComplete], is marked present by
 * [countsAsHave] and can win Phase D, replacing the real album. The MAX-based rule this replaced demanded 8.
 *
 * Hence the ratio rule: an edition with LESS THAN HALF the tracks of the fullest known edition is a
 * mini/EP/sampler pressing, not a legitimate short edition of the album, and may not set the gate. Half is
 * chosen because it separates the two cases cleanly in real catalogs — a standard edition is never under
 * half of its own deluxe (12 vs 24, 13 vs 24: kept, so the MIN-across-stores rule that protects standard
 * editions survives), while an EP/mini is (4 vs 12, 2 vs 12: ignored). A genuinely short album still keeps a
 * real floor: it is the fullest edition of itself, so it always passes its own ratio test.
 *
 * The remaining error is deliberately one-sided. A floor that is too HIGH only wastes one search — the
 * release stays in `missing`, is looked up again, and Phase D still falls back to the best album it has. A
 * floor that is too LOW admits a truncated upload as the winner, which is a visibly broken album.
 */
fun buildFloorTracks(itunesMeta: List<Pair<String, Int>>): Map<String, Int> =
    itunesMeta
        .groupBy { iTunesDiscography.normalizeTitle(it.first) }
        .mapValues { (_, v) ->
            val editions = v.mapNotNull { (_, count) -> count.takeIf { it > 1 } }
            val fullest = editions.maxOrNull() ?: 0
            editions.filter { it * 2 >= fullest }.minOrNull() ?: v.maxOf { it.second }
        }
        .filterKeys { it.isNotBlank() }

/**
 * Ranking reference per normalized title: the FULLEST edition iTunes knows (MAX across stores). Used only to
 * rank candidates ("track count closest to expected wins") so a deluxe upload still beats a truncated one —
 * never as an acceptance threshold, which is [buildFloorTracks]' job.
 */
fun buildExpectedTracks(itunesMeta: List<Pair<String, Int>>): Map<String, Int> =
    itunesMeta
        .groupBy { iTunesDiscography.normalizeTitle(it.first) }
        .mapValues { (_, v) -> v.maxOf { it.second } }
        .filterKeys { it.isNotBlank() }

/**
 * Normalized titles whose GENUINE iTunes release is itself instrumental (e.g. an album actually called
 * "Instrumental Worship"). For those, an instrumental YouTube candidate is the real record, not a karaoke
 * duplicate, so the anti-instrumental guard must stand down.
 *
 * Keyed by the title AFTER normalization and matched AFTER normalization. Matching the RAW title made the
 * guard dead in its most common form: [iTunesDiscography.normalizeTitle] drops parentheticals, so
 * "Lenguaje de Amor (Instrumental)" produced the key of the STUDIO album and whitelisted karaoke uploads for
 * it. A parenthesised "(Instrumental)" is an edition marker, not an instrumental release.
 */
fun buildInstrumentalTitles(itunesMeta: List<Pair<String, Int>>): Set<String> =
    itunesMeta
        .mapNotNull { (raw, _) ->
            iTunesDiscography.normalizeTitle(raw)
                .takeIf { it.isNotBlank() && INSTRUMENTAL.containsMatchIn(it) }
        }
        .toSet()

/**
 * Earliest known iTunes/Apple Music release date per [reconKey], across every store queried. Powers the
 * discography's on-screen ORDER: "que se apegue al orden de las discografías de iTunes y Apple Music" (the
 * owner, ronda 9) — that order is reverse-chronological, newest release first. Keyed by reconKey (not the
 * plain iTunes norm) so a live/acoustic edition, which is its own separate entry on screen, is ordered by
 * its OWN date rather than borrowing the studio release's.
 *
 * The EARLIEST date across stores wins, not the latest: a delayed regional listing (a store that only
 * caught up months later) must never push a release later than its real, original release date.
 *
 * A title with no parseable date is simply absent from the map — never zero, never "now". The caller treats
 * "unknown" as "sort last", so a missing date costs at most a worse position, never a dropped release.
 */
private val EP_OR_SINGLE = Regex("(?i)[-–—]\\s*(ep|single)\\b|\\((?:ep|single)\\)")

/** Does iTunes mark [title] as an EP or a Single (e.g. "Privé - EP", "Solo (Single)")? */
fun isEpOrSingle(title: String): Boolean = EP_OR_SINGLE.containsMatchIn(title)

/**
 * Row 1288 (second review): the iTunes hit a missing [title] is built from, among [hits] of its [reconKey] («X - Single» and «X» share
 * it) — one of the title's own type (single/EP or not), the fullest; the other type only in the Albums list, never in the Singles &
 * EP one (an album built there would repeat his Albums, rows 16/292). Pure.
 */
internal fun buildHitFor(title: String, hits: List<ItunesAlbumHit>, isSinglesSection: Boolean): ItunesAlbumHit? {
    val sameKey = hits.filter { reconKey(it.title) == reconKey(title) }
    val sameType = sameKey.filter { isEpOrSingle(it.title) == isEpOrSingle(title) }
    return sameType.ifEmpty { if (isSinglesSection) emptyList() else sameKey }.maxByOrNull { it.trackCount }
}

/**
 * Row 1286: a Spotify or Deezer release ([name], of their type [kind]) under the name iTunes would give it — «- Single» / «- EP» on a single
 * or an EP, so the completion's Albums / Singles rules ([isEpOrSingle]) read it as they read iTunes' own.
 */
fun storeCompletionTitle(name: String, kind: String?): String = when {
    isEpOrSingle(name) -> name
    kind == "SINGLE" -> "$name - Single"
    kind == "EP" -> "$name - EP"
    else -> name
}

fun buildReleaseDates(itunesMeta: List<Pair<String, String?>>): Map<String, String> {
    val out = HashMap<String, String>()
    for ((rawTitle, date) in itunesMeta) {
        if (date.isNullOrBlank()) continue
        val key = reconKey(rawTitle)
        val prev = out[key]
        if (prev == null || date < prev) out[key] = date
    }
    return out
}

/**
 * Does [candidateTitle] have the same "liveness" as the release the search asked for ([requestedKey])?
 *
 * Every YouTube lookup targets the marker-free normalized title, so a search for a live edition happily
 * matches the STUDIO album of the same name. The album branch used to accept that hit; the key it was filed
 * under was then discarded and the item regrouped by `reconKey(item.title)`, so the studio album landed in
 * the studio group, no live group was ever created — and because the album search had "succeeded", the
 * community-playlist fallback (which does check liveness) never ran. The live edition stayed missing and the
 * search was wasted. Both branches now gate on this.
 */
fun matchesLiveness(candidateTitle: String, requestedKey: String): Boolean =
    reconKey(candidateTitle).endsWith(LIVE_MARKER) == requestedKey.endsWith(LIVE_MARKER)

/**
 * Is [ytTitle] plausibly the release the completion asked for ([target] — the marker-FREE normalized title)?
 *
 * Short titles (singles feed the Albums completion too) need an EXACT match — a fuzzy substring would let a
 * single like "Amor" match the album "Lenguaje de Amor". Only titles ≥6 chars use the fuzzy contains() so
 * genuinely long titles still tolerate minor punctuation/edition differences.
 *
 * Top level (was a local of buildCompleteDiscography) because BOTH acceptance paths must apply it: the album
 * search AND the album materialized from a community playlist. The materialization used to accept whatever
 * album its tracks pointed at with no title relation at all, so an unrelated compilation ("Colección de Oro")
 * could be published as the missing release.
 */
fun titleMatch(ytTitle: String, target: String): Boolean {
    val yt = iTunesDiscography.normalizeTitle(ytTitle)
    return yt == target || (target.length >= 6 && (yt.contains(target) || target.contains(yt)))
}

/** Row 1039: Latin letters of the Baltic, Slavic and neighbouring alphabets — none of the es / pt / fr / de / it / nordic ones. */
private const val LATIN_EXTENDED = "ąčęėįšųūžłćńśźżřďěňťůĺľŕőűđăășşțţğıāēģīķļņ"

/** Row 1039 (review 2): one mark for the East Asian scripts — a Japanese title may be all Han, a Korean one may carry Han. */
private val EAST_ASIAN = setOf(
    Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA,
    Character.UnicodeScript.HANGUL, Character.UnicodeScript.BOPOMOFO,
)
private val OTHER_SCRIPTS = setOf(
    Character.UnicodeScript.CYRILLIC, Character.UnicodeScript.GREEK, Character.UnicodeScript.ARABIC,
    Character.UnicodeScript.HEBREW, Character.UnicodeScript.THAI,
)

/**
 * Row 1039 (review 2): the writings of [title] that can tell a namesake's album apart — Cyrillic, Greek, Arabic, Hebrew, Thai, the East
 * Asian scripts (one mark) and the Baltic/Slavic Latin letters (one mark). Plain Latin, the common accents and anything else: none.
 */
internal fun writingMarks(title: String): Set<String> =
    title.lowercase().mapNotNullTo(HashSet()) { c ->
        when {
            c in LATIN_EXTENDED -> "LATIN_EXTENDED"
            !c.isLetter() -> null
            else -> when (val script = Character.UnicodeScript.of(c.code)) {
                in EAST_ASIAN -> "EAST_ASIAN"
                in OTHER_SCRIPTS -> script.name
                else -> null
            }
        }
    }

/**
 * Row 1039: what the namesake rule says of an artist's albums — those not his ([hidden]); [pending] when they are only suspects yet
 * (the iTunes catalogue is not known): shown or held back, never hidden for good.
 */
data class NamesakeVerdict(val hidden: Set<String>, val pending: Boolean)

/**
 * Row 1039 (owner 2026-12-09, Funky: «álbumes que no tienen nada que ver con el cantante»): YouTube Music merges namesakes into one
 * channel. Review 2 (coordinator, measured: iTunes `kr` lists IU's 55 releases in English, `jp` romanizes ONE OK ROCK): one rule, every
 * part required —
 *  (a) the album's title is written in a script or alphabet ([writingMarks]) that NONE of the artist's other items use: [otherTitles]
 *      (the page's songs (2026-12-22: no longer its singles and EPs, judged as albums are), videos, what he appears on, his name) nor his albums that are not suspects;
 *  (b) the suspects are a minority of [albums];
 *  (c) his iTunes catalogue ([catalogue]: his own artist id, at least five titles, confirmed by the albums it shares with [albums])
 *      does not have it;
 *  (d) any evidence missing keeps it: no catalogue answer yet → [NamesakeVerdict.pending]; a catalogue that proves nothing → kept.
 */
fun homonymAlbumIds(albums: List<AlbumItem>, otherTitles: Collection<String>, catalogue: List<String>?): NamesakeVerdict {
    val kept = NamesakeVerdict(emptySet(), pending = false)
    val candidates = albums.filter { writingMarks(it.title).isNotEmpty() }
    if (candidates.isEmpty()) return kept
    val norms = catalogue.orEmpty().map(iTunesDiscography::normalizeTitle).filter { it.isNotBlank() }
    val confirmed = catalogue != null && norms.size >= 5 &&
        iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.sameArtistCatalog(catalogue, albums.map { it.title })
    fun inCatalogue(album: AlbumItem) = confirmed && norms.any { titleMatch(album.title, it) }
    val his = HashSet<String>()
    otherTitles.flatMapTo(his, ::writingMarks)
    albums.filter { writingMarks(it.title).isEmpty() || inCatalogue(it) }.flatMapTo(his) { writingMarks(it.title) }
    if (confirmed) catalogue.orEmpty().flatMapTo(his, ::writingMarks)
    val suspects = candidates.filter { album -> !inCatalogue(album) && writingMarks(album.title).none { it in his } }
    if (suspects.isEmpty() || suspects.size * 2 >= albums.size) return kept
    if (catalogue == null) return NamesakeVerdict(suspects.mapTo(HashSet()) { it.id }, pending = true)
    if (!confirmed) return kept
    return NamesakeVerdict(suspects.mapTo(HashSet()) { it.id }, pending = false)
}

/**
 * Row 1221 (owner 2026-12-14, «en las discografías me sigue agregando cosas que nada que ver»): of [hits] (iTunes' search by the artist's
 * NAME, every store; each store keeps its most frequent artist id, [iTunesDiscography.filterHomonyms]) only those of an iTunes artist
 * proven to be this one: its titles share titles with [ownTitles] (what YouTube Music lists as his) by
 * [iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.provenSameArtist]. Measured: for «Kali» the US store's most frequent id is an
 * indie-rock band (9 of 13 hits), not the Slovak rapper, whose page then got «Circles», «Lucy», «Addicted». A hit with no artist id, or of
 * an id that proves nothing, completes nothing.
 */
internal fun provenCatalogue(hits: List<ItunesAlbumHit>, ownTitles: Collection<String>, artistName: String): List<ItunesAlbumHit> {
    val proven = hits.filter { it.artistId != null }.groupBy { it.artistId }.filterValues { group ->
        iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.provenSameArtist(group.map { it.title }, ownTitles, artistName)
    }.keys
    return hits.filter { it.artistId in proven }
}

/**
 * Row 1039: what the namesake rule knows of one artist — gathered by his page and its «Ver todos» lists, never a verdict: the verdict
 * is worked out again from all of it ([verdict]), so a list with more albums or a later catalogue may still decide.
 */
data class NamesakeEvidence(
    /** The titles of his page's other items and his name; [othersKnown] once his page gave them (without them nothing is a suspect). */
    val others: Set<String> = emptySet(),
    val othersKnown: Boolean = false,
    /** His own albums seen so far, by id (the page's shelves and its lists). */
    val albums: Map<String, AlbumItem> = emptyMap(),
    /** His iTunes catalogue's titles; null until iTunes answered every store asked. */
    val catalogue: List<String>? = null,
) {
    fun verdict(): NamesakeVerdict =
        if (!othersKnown) NamesakeVerdict(emptySet(), pending = false) else homonymAlbumIds(albums.values.toList(), others, catalogue)

    /** With [newAlbums] and [newOthers] added; [page]: these are his page's (rule (a) can be applied from now on). */
    fun with(newAlbums: List<AlbumItem>, newOthers: Collection<String>, page: Boolean): NamesakeEvidence = copy(
        others = if (others.size >= 600) others else others + newOthers,
        othersKnown = othersKnown || page,
        albums = if (albums.size >= 600) albums else albums + newAlbums.associateBy { it.id },
    )
}

/**
 * Row 1039: the namesake evidence per artist channel, shared by the artist page's shelves and its «Ver todos» lists (phone and TV) so
 * both hide the same albums, and the artist's iTunes catalogue it uses, shared with «Último lanzamiento» and the «Ver todos»
 * completion. A suspect waiting for the catalogue is held back at most [HOLD_MS] (then shown); a later «not his» removes it.
 */
object ArtistHomonyms {
    const val HOLD_MS = 8_000L

    /** Review 2: how long the «Ver todos» completion waits for one store's catalogue (another screen may be asking it) before going on. */
    const val CATALOGUE_WAIT_MS = 12_000L

    private val evidence = MutableStateFlow<Map<String, NamesakeEvidence>>(emptyMap())
    val all: kotlinx.coroutines.flow.StateFlow<Map<String, NamesakeEvidence>> = evidence

    fun evidence(artistId: String): NamesakeEvidence? = evidence.value[artistId]

    /** Adds [albums] (his own) and [others] (rule (a)'s, [othersOf]; [page]: his page's) to [artistId]'s evidence. */
    fun note(artistId: String, albums: List<AlbumItem>, others: Collection<String>, page: Boolean) {
        evidence.update { current ->
            val merged = (current[artistId] ?: NamesakeEvidence()).with(albums, others, page)
            (if (current.size >= 300) emptyMap() else current) + (artistId to merged)
        }
    }

    // Row 1221 (review): what YouTube Music ITSELF lists as the artist's — the titles of his page's own shelves as YouTube sent them
    // (no guest shelf, nothing Apple, Spotify or Deezer added) and of their «Ver todos» lists — by artist id, for the session. The only
    // proof whose an iTunes catalogue found by name is: the drawn shelves ([evidence]) hold the stores' additions, so a namesake's two
    // releases added there once would «prove» his whole catalogue.
    // Second review: kept as the items (by id), so the albums the namesake rule hides are no proof either (below).
    private val proof = java.util.concurrent.ConcurrentHashMap<String, Map<String, YTItem>>()

    /** Row 1221: adds [items] (YouTube Music's own items of [artistId]) to his proof. */
    fun noteProof(artistId: String, items: Collection<YTItem>) {
        if (items.isEmpty()) return
        if (proof.size >= 300) proof.clear()
        proof.merge(artistId, items.associateBy { it.id }) { kept, new -> if (kept.size >= 2_000) new else kept + new }
    }

    /**
     * Row 1221: YouTube Music's own titles of [artistId] noted this session ([noteProof]); empty when none. Second review: without the
     * albums the namesake rule (row 1039) hides or still holds back — YouTube Music merges namesakes into one channel (Funky: the
     * Lithuanian and the Russian group), and the other group's albums would prove the other group's iTunes catalogue.
     */
    fun proofTitles(artistId: String): Set<String> {
        val items = proof[artistId]?.values?.toList() ?: return emptySet()
        val hidden = evidence(artistId)?.let { proofHiddenIds(items, it) }.orEmpty()
        return items.filter { it.id !in hidden }.mapTo(HashSet()) { it.title }
    }

    /** Row 1221 (second review): the albums of [items] the namesake rule hides by [evidence] (with them added), pending ones too. */
    internal fun proofHiddenIds(items: List<YTItem>, evidence: NamesakeEvidence): Set<String> {
        val albums = items.filterIsInstance<AlbumItem>()
        if (albums.isEmpty()) return emptySet()
        return hiddenIds(items, evidence.with(albums, emptyList(), page = false).verdict(), holding = true)
    }

    /**
     * Row 1221 (review): [knownCatalogue] of [artistName] kept only for an iTunes artist proven to be [artistId] ([provenCatalogue]
     * against [proofTitles] and [moreOwn]): the floors of the editions' check never come from a namesake's track counts. Unproven:
     * empty — no floor.
     */
    internal fun provenKnownCatalogue(artistId: String?, artistName: String, moreOwn: Collection<String> = emptyList()): List<ItunesAlbumHit> {
        val own = artistId?.let { proofTitles(it) }.orEmpty() + moreOwn
        return provenCatalogue(knownCatalogue(artistName), own, artistName)
    }

    private fun noteCatalogue(artistId: String, titles: List<String>) {
        evidence.update { current -> current + (artistId to (current[artistId] ?: NamesakeEvidence()).copy(catalogue = titles)) }
    }

    /** A shelf (or «Ver todos» list) of singles and EPs (since 2026-12-22 its releases are judged as albums are, [albumShelf]). */
    val SINGLES_SHELF = Regex("(?i)single|sencillo|\\bep\\b")

    // Owner 2026-12-22 («a veces entro a un artista y hay contenido que nada que ver»): his singles and EPs are judged as his albums
    // are — Funky's Russian namesake's single and EP showed, and as «his other items» they brought the Russian albums back. Review fix:
    // not one in an East Asian script, which iTunes romanizes or translates (row 1039: `jp` ONE OK ROCK, `kr` IU), so its catalogue
    // never has it — such a single stays one of his other items, as before.
    private fun albumShelf(title: String) =
        !iad1tya.echo.music.ui.newui.isArtistGuestSectionTitle(title)

    /** Whether [item] of a shelf titled [shelf] is judged as one of his releases (not one of his other items). */
    internal fun judgedRelease(shelf: String, item: YTItem): Boolean =
        item is AlbumItem && albumShelf(shelf) && !(SINGLES_SHELF.containsMatchIn(shelf) && "EAST_ASIAN" in writingMarks(item.title))

    /** The artist page's own releases: those of its own shelves (not a guest shelf), albums and, judged as albums are, its singles. */
    fun ownAlbums(sections: List<com.music.innertube.pages.ArtistSection>): List<AlbumItem> =
        sections.flatMap { section -> section.items.filter { judgedRelease(section.title, it) } }.filterIsInstance<AlbumItem>().distinctBy { it.id }

    /** Rule (a)'s other items of the page: its songs, videos and lists, what he appears on, his [artistName] — no other artist. */
    fun othersOf(sections: List<com.music.innertube.pages.ArtistSection>, artistName: String?): List<String> =
        listOfNotNull(artistName) + sections.flatMap { section ->
            section.items.filter { it !is com.music.innertube.models.ArtistItem && !judgedRelease(section.title, it) }.map { it.title }
        }

    /** What [items] must not show by [verdict]: its hidden albums — while [holding], also those still pending. */
    fun hiddenIds(items: List<YTItem>, verdict: NamesakeVerdict, holding: Boolean): Set<String> {
        if (verdict.hidden.isEmpty() || (verdict.pending && !holding)) return emptySet()
        return items.mapNotNullTo(HashSet()) { item -> item.id.takeIf { item is AlbumItem && it in verdict.hidden } }
    }

    /**
     * The artist page's [sections] without the albums [evidence] (with the page's own items added: rules (a) and (b) need no network)
     * says are a namesake's; a shelf left with nothing goes.
     */
    fun withoutHidden(
        sections: List<com.music.innertube.pages.ArtistSection>,
        evidence: NamesakeEvidence?,
        holding: Boolean,
        artistName: String?,
    ): List<com.music.innertube.pages.ArtistSection> {
        val own = ownAlbums(sections)
        if (own.none { writingMarks(it.title).isNotEmpty() }) return sections
        val verdict = (evidence ?: NamesakeEvidence()).with(own, othersOf(sections, artistName), page = true).verdict()
        val hidden = hiddenIds(own, verdict, holding)
        if (hidden.isEmpty()) return sections
        return sections.mapNotNull { section ->
            if (!albumShelf(section.title)) return@mapNotNull section
            val kept = section.items.filterNot { it.id in hidden }
            when {
                kept.size == section.items.size -> section
                kept.isEmpty() -> null
                else -> section.copy(items = kept)
            }
        }
    }

    /** [current] with [back] put again where [base] had them (before the next of [base] [current] shows), the rest at the end. */
    fun restore(current: List<YTItem>, base: List<YTItem>, back: List<YTItem>): List<YTItem> {
        val out = current.toMutableList()
        val shown = out.mapTo(HashSet()) { it.id }
        for (item in back) {
            if (!shown.add(item.id)) continue
            val at = base.indexOfFirst { it.id == item.id }
            val next = if (at < 0) null else base.drop(at + 1).firstOrNull { b -> out.any { it.id == b.id } }
            val index = next?.let { n -> out.indexOfFirst { it.id == n.id } } ?: -1
            if (index >= 0) out.add(index, item) else out.add(item)
        }
        return out
    }

    // Review 2: the iTunes answers, for the session, and the requests on their way. A request runs in this object's own scope — never
    // parked behind a covered page, never cancelled by a screen that stopped waiting — and everyone asking the same store waits for it
    // (each with its own time limit) instead of asking again. A failed or throttled request is not kept: the next look asks again.
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val catalogues = java.util.concurrent.ConcurrentHashMap<String, List<ItunesAlbumHit>>()
    private val asking = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<List<ItunesAlbumHit>?>>()
    private val checking = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()

    /**
     * The iTunes albums of [artistName] in [store] ([iTunesDiscography.fetchAlbumMetaOrNull]), asked once a session; null when iTunes
     * did not answer. [paced]: in the app's iTunes turn as an urgent call with no page to wait for; «Último lanzamiento» and the
     * «Ver todos» completion keep asking at once, as before. Whoever asks first decides; the others wait for that answer.
     */
    internal suspend fun catalogue(artistName: String, store: String, paced: Boolean): List<ItunesAlbumHit>? {
        val key = artistName.trim().lowercase() + "|" + store
        catalogues[key]?.let { return it }
        if (asking.size >= 200) asking.clear()
        val request = asking.computeIfAbsent(key) {
            lateinit var self: kotlinx.coroutines.Deferred<List<ItunesAlbumHit>?>
            self = scope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                try {
                    val answer = if (paced) {
                        kotlinx.coroutines.withContext(iad1tya.echo.music.utils.AppleMusicArtistPage.ItunesCaller(urgent = true)) {
                            iad1tya.echo.music.utils.AppleMusicArtistPage.inItunesTurn { iTunesDiscography.fetchAlbumMetaOrNull(artistName, store) }
                        }
                    } else {
                        iTunesDiscography.fetchAlbumMetaOrNull(artistName, store)
                    }
                    answer?.also {
                        if (catalogues.size >= 400) catalogues.clear()
                        catalogues[key] = it
                    }
                } finally {
                    asking.remove(key, self)
                }
            }
            self
        }
        request.start()
        return request.await()
    }

    /** The stores the namesake rule reads the catalogue from: the US store and the device's (the two «Último lanzamiento» asks). */
    fun stores(): List<String> = listOf("us", systemRegionCode()).distinct()

    /** What this session already read of [artistName]'s catalogue in [stores]: no request. */
    internal fun knownCatalogue(artistName: String): List<ItunesAlbumHit> =
        stores().flatMap { store -> catalogues[artistName.trim().lowercase() + "|" + store].orEmpty() }

    /**
     * Reads [artistName]'s iTunes catalogue ([stores], paced, shared) into [artistId]'s evidence — only the albums of his own artist id
     * ([iTunesDiscography.filterHomonyms]) — when some album still waits for it. One read per artist at a time, in this object's scope;
     * when a store does not answer nothing is noted (the albums stay pending: shown once the hold ends, asked again by the next look).
     */
    fun requestCatalogue(artistId: String, artistName: String): kotlinx.coroutines.Job? {
        if (evidence(artistId)?.verdict()?.pending != true) return null
        if (checking.size >= 200) checking.clear()
        return checking.compute(artistId) { _, running ->
            running?.takeIf { it.isActive } ?: scope.launch {
                val read = stores().map { store -> catalogue(artistName, store, paced = true) ?: return@launch }.flatten()
                noteCatalogue(artistId, iTunesDiscography.filterHomonyms(read).map { it.title }.distinct())
            }
        }
    }
}

/**
 * Row 1039 (review: Lauren Daigle's page may list only her 8-clip bundle «Lauren Daigle», with no other edition to prefer): the better
 * edition found for an album that failed the quality check — by «Ver todos» or the artist page's own look — so its tile on the artist
 * page (phone and TV) and in «Más de este artista» opens the real album. By YouTube album id, for the session.
 */
object AlbumEditions {
    private val better = MutableStateFlow<Map<String, AlbumItem>>(emptyMap())
    val all: kotlinx.coroutines.flow.StateFlow<Map<String, AlbumItem>> = better

    /**
     * Review 2: [replacement] is the same release as [failing] — the same normalized title (no containment: «Greatest Hits» is not
     * «Greatest Hits, Vol. 2»), the same liveness, and a year at most one apart (known, when [failing]'s is). Row 1262: [yearOptional]
     * — a [replacement] without a year is not rejected for it (a search result or a shelf card that does not show one).
     */
    fun sameRelease(failing: AlbumItem, replacement: AlbumItem, yearOptional: Boolean = false): Boolean {
        val title = iTunesDiscography.normalizeTitle(failing.title)
        if (title.isBlank() || iTunesDiscography.normalizeTitle(replacement.title) != title) return false
        if (!matchesLiveness(replacement.title, reconKey(failing.title))) return false
        // Row 1222 (review): «X (Remixes)», «X (Sped Up)» or «X (Slowed + Reverb)» share X's normalized title and year, but are
        // another record of it — never the edition a failing «X» opens.
        if (versionMarkers(replacement.title) != versionMarkers(failing.title)) return false
        val year = failing.year ?: return true
        val other = replacement.year ?: return yearOptional
        return abs(other - year) <= 1
    }

    /** Row 1222: the version words of [title] ([VERSION_WORDS]) — a remix or a sped-up record is not the album. */
    internal fun versionMarkers(title: String): Set<String> =
        VERSION_WORDS.findAll(title).mapTo(HashSet()) { it.value.lowercase().replace(Regex("[^a-z0-9]"), "").removeSuffix("es") }

    private val VERSION_WORDS =
        Regex("(?i)\\b(remix(?:es)?|sped[\\s-]*up|speed[\\s-]*up|slowed|reverb|nightcore|8d|a\\s*cappella|acapella|karaoke|instrumental)\\b")

    fun record(failing: AlbumItem, found: AlbumItem) {
        // Row 1262: an edition whose page shows no year is taken by its title, channel and songs ([FullEdition.accepts]) — the failing
        // album's year stands for it, as [withBetter] already shows it.
        val replacement = dated(failing, found)
        if (replacement.browseId == failing.browseId || !sameRelease(failing, replacement)) return
        better.update { (if (it.size >= 300) emptyMap() else it) + (failing.browseId to replacement) }
    }

    private fun dated(failing: AlbumItem, found: AlbumItem): AlbumItem = if (found.year == null) found.copy(year = failing.year) else found

    /** Row 1262 review (H2): whether [record] keeps [found] for [failing] — the album page opens or keeps nothing it would not. */
    fun takes(failing: AlbumItem, found: AlbumItem): Boolean {
        val replacement = dated(failing, found)
        return replacement.browseId != failing.browseId && sameRelease(failing, replacement)
    }

    /** Row 1262 review (H6): [browseId]'s edition is gone (its page answered NOT_FOUND): that album opens as itself again. */
    fun forget(browseId: String) {
        better.update { if (browseId in it) it - browseId else it }
    }

    /** Row 1262: the edition the phone kept for [browseId] ([FullEdition.restore]; judged when it was found). */
    fun restore(browseId: String, replacement: AlbumItem) {
        if (replacement.browseId == browseId) return
        better.update { (if (it.size >= 300) emptyMap() else it) + (browseId to replacement) }
    }

    // Row 1262: the album page that opened its full edition in place of a bundle ([noteSwap], by the edition's id → the bundle's): that
    // page says so once, with the way back to the other one ([takeSwap]).
    private val swaps = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun noteSwap(fromAlbumId: String, toAlbumId: String) {
        if (swaps.size >= 300) swaps.clear()
        swaps[toAlbumId] = fromAlbumId
    }

    fun takeSwap(albumId: String): String? = swaps.remove(albumId)

    // Review 4: the albums the album page has a definite answer for (found or none), those it is looking for now, and when a look
    // that ended without an answer (no network, a hit not judged) did — asked again on the next open, not sooner than [LOOK_BACKOFF_MS];
    // one cut off by leaving the page is asked again on the next open. Review 5: after [MAX_UNANSWERED_RETRIES] retries without an
    // answer, none for the session. An album opened as itself («Otras versiones») carries that in its own route (`asIs`), not here
    // (review 8: and a queue started from it, in its saved source page: [asIsSourceRoute]).
    // Row 1262: when each definite answer came (elapsed ms): a «none» is asked again [FullEdition.RECHECK_MS] later, not frozen.
    private val looked = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val looking = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
    private val unanswered = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Int>>()
    const val LOOK_BACKOFF_MS = 30_000L
    const val MAX_UNANSWERED_RETRIES = 2

    /** Review 4: the album page that opens [browseId] opens this one — its better edition when known. */
    fun openId(browseId: String): String = better.value[browseId]?.browseId ?: browseId

    /**
     * Review 8: the «Reproduciendo desde» page (`sourceRoute`, saved with the queue) of every queue started from [browseId] opened as
     * itself — its album page with `asIs=true` (play, shuffle, a track) or the menu of an «Otras versiones» item. It outlives the
     * process with the queue; a plain album queue (`AL:<id>`, set by every album play) carries none.
     */
    fun asIsSourceRoute(browseId: String): String = "album/$browseId?asIs=true"

    /**
     * Review 6: what follows `album/` when the player (or its queue) opens [browseId]'s page: the album itself when the playing queue
     * was started from it opened as itself ([queueSourceRoute] is [asIsSourceRoute] — Lauren Daigle's bundle picked in «Otras
     * versiones» and played), else [openId].
     */
    fun playerPath(browseId: String, queueSourceRoute: String?): String =
        if (queueSourceRoute == asIsSourceRoute(browseId)) "$browseId?asIs=true" else openId(browseId)

    /**
     * Review 4: whether the album page may look for [browseId]'s better edition now — no definite answer yet, no look running, and
     * the last unanswered one at least [LOOK_BACKOFF_MS] ago ([nowMs]); true marks it as running until [endLook]. Review 5: [retry]
     * (the second look of one load of the page, after its first ended without an answer) is not held by that wait.
     */
    fun startLook(browseId: String, nowMs: Long, retry: Boolean = false): Boolean {
        looked[browseId]?.let { at -> if (nowMs - at < FullEdition.RECHECK_MS) return false else looked.remove(browseId) }
        if (!retry && unanswered[browseId]?.let { nowMs - it.first < LOOK_BACKOFF_MS } == true) return false
        if (looking.size >= 300) looking.clear()
        return looking.add(browseId)
    }

    /**
     * Review 4: the look for [browseId] ended — with a definite answer ([answered]) it is not asked again this session; [cutOff] (the
     * page left before the answer) leaves it free for the next open. Review 5: the look after [MAX_UNANSWERED_RETRIES] retries that
     * ended without an answer counts as «none».
     */
    fun endLook(browseId: String, answered: Boolean, nowMs: Long, cutOff: Boolean = false) {
        looking.remove(browseId)
        if (cutOff && !answered) return
        val misses = if (answered) 0 else (unanswered[browseId]?.second ?: 0) + 1
        if (answered || misses > MAX_UNANSWERED_RETRIES) {
            noteAnswered(browseId, nowMs)
        } else {
            if (unanswered.size >= 300) unanswered.clear()
            unanswered[browseId] = nowMs to misses
        }
    }

    /** Row 1262: [browseId] had a definite answer at [atMs] (elapsed): no look before [FullEdition.RECHECK_MS] after it. */
    fun noteAnswered(browseId: String, atMs: Long) {
        if (looked.size >= 300) looked.clear()
        looked[browseId] = atMs
        unanswered.remove(browseId)
    }

    /**
     * [items] with each album [better] has another edition for opening that edition: the same tile, retargeted to its ids. Review 2:
     * never removed — left as it is when that edition is already listed (an id is never listed twice).
     */
    fun withBetter(items: List<YTItem>, better: Map<String, AlbumItem>): List<YTItem> {
        if (better.isEmpty() || items.none { it is AlbumItem && it.browseId in better }) return items
        val listed = items.mapTo(HashSet()) { it.id }
        return items.map { item ->
            val album = item as? AlbumItem ?: return@map item
            val replacement = better[album.browseId] ?: return@map item
            if (!listed.add(replacement.id)) {
                item
            } else {
                album.copy(
                    browseId = replacement.browseId,
                    playlistId = replacement.playlistId,
                    id = replacement.id,
                    thumbnail = replacement.thumbnail,
                    year = replacement.year ?: album.year,
                    // Row 1262 (fifth review, redone): an explicit mark is never taken away (row 486) — an edition read from its own page
                    // carries none (`YouTube.album` and a list's materialized album set none), and an explicit edition gives the tile its own.
                    explicit = album.explicit || replacement.explicit,
                )
            }
        }
    }

    /** The same for every shelf of an artist page. */
    fun withBetterSections(
        sections: List<com.music.innertube.pages.ArtistSection>,
        better: Map<String, AlbumItem>,
    ): List<com.music.innertube.pages.ArtistSection> =
        if (better.isEmpty()) {
            sections
        } else {
            sections.map { section ->
                val items = withBetter(section.items, better)
                if (items === section.items) section else section.copy(items = items)
            }
        }
}

/**
 * Is this verdict strictly better evidence about an album than [other]? A conclusive "looks like a real
 * album" beats "looks truncated", and between two same-shaped verdicts the one that saw MORE tracks wins.
 *
 * Used so a cached quality entry is never DOWNGRADED by a later, poorer parse of the same album: the caches
 * are process-wide, so one bad parse would otherwise make a real album read as truncated on every other
 * artist screen for the rest of the session.
 */
private fun AlbumQuality.betterThan(other: AlbumQuality): Boolean =
    if (basicOk != other.basicOk) basicOk else songCount > other.songCount

/**
 * Ronda 7 (dueño): "no quiero que me ponga álbumes con canciones cortadas". [AlbumQuality]'s median
 * check only catches an album that is ENTIRELY short clips (caso Lauren Daigle documentado); it misses
 * ONE truncated track mixed into an otherwise normal album (un rip cortado, una vista previa subida
 * por error), porque la mediana del resto lo tapa.
 *
 * Umbral DELIBERADAMENTE CONSERVADOR — absoluto Y relativo A LA VEZ, no cualquiera de los dos solo —
 * para no tumbar álbumes reales con un interludio corto legítimo (comunes en varios géneros): solo
 * cuenta como truncada una pista que sea chica en términos absolutos (menos de 60s) Y muy por debajo de
 * lo que el resto del álbum viene sonando (menos de la mitad de su propia mediana). Un álbum de
 * canciones genuinamente cortas (mediana baja) queda a salvo porque ahí "la mitad de la mediana"
 * también es baja. Pública/testeable — ver [ItunesHomonymFilterTest]-style pruebas puras en
 * DiscographyKeysTest.
 *
 * Row 1039: a short track TITLED as an interlude, intro, outro or skit ([titles], aligned with [durations]) is the record's own short
 * piece, not a cut: Lauren Daigle's 2023 album has three «Interlude #n» of 53–57 s among 23 songs and failed here, so its 8-clip bundle
 * of the same name kept its place.
 */
internal fun hasTruncatedTrack(durations: List<Int>, median: Int, titles: List<String> = emptyList()): Boolean =
    durations.indices.any { i ->
        durations[i] < 60 && durations[i] < median / 2 && titles.getOrNull(i)?.let { SHORT_PIECE.containsMatchIn(it) } != true
    }

private val SHORT_PIECE = Regex("(?i)\\b(interlude|interludio|intro|outro|skit)\\b")

/**
 * Row 1039 (review 4): an album of clips (Lauren Daigle's TikTok bundle: 8 tracks of 0:23–1:04), not one of short songs — at least
 * three quarters of its timed tracks ([durations], seconds; 0 or less = unknown) under 65 s AND under 90 s a track on average. What
 * makes the album page look for another edition; punk, classical sets and an album with a few interludes are not.
 */
fun looksLikeClipBundle(durations: List<Int>): Boolean {
    val timed = durations.filter { it > 0 }
    if (timed.size < 2) return false
    return timed.count { it < 65 } * 4 >= timed.size * 3 && timed.sum() < timed.size * 90
}

/**
 * Row 1039: the edition to take among search [matches] (already filtered to the release): one known to pass first, else the first one
 * not known to fail; null when every match is known to fail. No network: the session's verdicts only ([quality], by browse id).
 *
 * Row 1222 (review): those titled exactly as the release ([target], normalized) go first. The title relation accepts containment, so
 * the search for Lauren Daigle's «Lauren Daigle» may also bring her single «Lauren Daigle with The Preservation Hall Jazz Band
 * Christmas» (iTunes, 2026); taken first, it would be the only hit probed, fail the floor of 23, and leave the 8-clip bundle as the
 * best of the group.
 */
internal fun pickEdition(
    matches: List<AlbumItem>,
    floor: Int?,
    target: String,
    albumRelease: Boolean,
    quality: (String) -> AlbumQuality?,
): AlbumItem? {
    val ordered = matches.filterNot { singleForAlbum(it, albumRelease) }.sortedWith(
        compareByDescending<AlbumItem> { iTunesDiscography.normalizeTitle(it.title) == target }
            .thenByDescending { quality(it.browseId)?.songCount ?: 0 },
    )
    return ordered.firstOrNull { isComplete(quality(it.browseId), floor) }
        ?: ordered.firstOrNull { quality(it.browseId) == null }
}

/**
 * Row 1221 (fifth review): the YouTube channels («UC…») of each artist page opened this session, by its route id — a channel, or a
 * library row (`LA…`) whose channel the page resolved by name — so its «Ver todos» lists ([ArtistItemsViewModel], opened with the
 * same route id) credit by them. In memory only, like the resolution itself.
 */
object ArtistChannels {
    private val known = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()

    fun note(routeId: String, ids: Collection<String>) {
        val channels = ids.filterTo(HashSet()) { it.startsWith("UC") }
        if (channels.isEmpty()) return
        if (known.size >= 300) known.clear()
        known.merge(routeId, channels) { kept, new -> kept + new }
    }

    /** [routeId]'s channels: itself when a channel, and those its page noted; empty when none is known (then by whole name). */
    fun of(routeId: String?): Set<String> {
        val id = routeId ?: return emptySet()
        return known[id].orEmpty() + listOfNotNull(id.takeIf { it.startsWith("UC") })
    }
}

/**
 * Row 1221 (fourth review, owner 2026-12-14: «cosas que nada que ver»): an album hit is [artistName]'s. With no credit, yes (the
 * artist page lists its own so). Fifth review: [iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.creditsOwn]'s rule — by his
 * channels ([channelIds], [ArtistChannels.of]: a library row's too) when the hit carries ids (the electronic Mora's «La Culpa» shares
 * the urban Mora's name, never his channel), else by one credited artist's whole name, never split. Pure.
 */
internal fun creditedAlbum(artists: List<com.music.innertube.models.Artist>?, channelIds: Set<String>, artistName: String): Boolean =
    artists.isNullOrEmpty() ||
        iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.creditsOwn(
            artists, iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.ownName(artistName), channelIds,
        )

/**
 * Row 1222 (second review): [hit] is a single YouTube Music offers for an ALBUM of iTunes ([albumRelease]: [buildAlbumTitles]). The
 * normalized title drops «- Single» and YouTube titles its singles without it, so a same-titled single ties with the album as an exact
 * match; it is never the album's edition. The type is the search line's first word ([AlbumItem.typeText]), known in English and Spanish
 * ([iad1tya.echo.music.releaseradar.ReleaseRadarMatching.youTubeHeaderType]); in another language nothing is excluded (its song count
 * then decides, once read). Third review: by iTunes' own naming, no song-count threshold — an EP («X (Remixes) - EP», 5 songs) that
 * YouTube types «Single» may still be its edition.
 */
internal fun singleForAlbum(hit: AlbumItem, albumRelease: Boolean): Boolean =
    albumRelease &&
        iad1tya.echo.music.releaseradar.ReleaseRadarMatching.youTubeHeaderType(hit.typeText) ==
        iad1tya.echo.music.releaseradar.ReleaseRadarMatching.TYPE_SINGLE

/**
 * Row 1222 (third review): the normalized titles iTunes lists as an album — a release of that title not marked «- EP» or «- Single»
 * ([isEpOrSingle]) in its name.
 */
fun buildAlbumTitles(itunesMeta: List<Pair<String, Int>>): Set<String> =
    itunesMeta.filterNot { (raw, _) -> isEpOrSingle(raw) }
        .mapNotNullTo(HashSet()) { (raw, _) -> iTunesDiscography.normalizeTitle(raw).takeIf { it.isNotBlank() } }

/**
 * Row 1222 (review): the order the artist page reads its edition [candidates] in, within its few reads: a title the page lists twice
 * ([repeatedIds]) first, then one the phone knows to have fewer songs ([keptCounts], by browse id) than 60 % of the iTunes floor of its
 * title ([floors]: a clip bundle or a cut upload, whatever its floor's size), then the largest floors. Pure.
 */
internal fun editionProbeOrder(
    candidates: List<AlbumItem>,
    repeatedIds: Set<String>,
    floors: Map<String, Int>,
    keptCounts: Map<String, Int>,
): List<AlbumItem> {
    fun floor(album: AlbumItem) = floors[plainKey(reconKey(album.title))] ?: 0
    fun suspect(album: AlbumItem): Boolean {
        val count = keptCounts[album.browseId] ?: return false
        return floor(album) > 0 && count < ceil(floor(album) * 0.6).toInt()
    }
    return candidates.sortedWith(
        compareByDescending<AlbumItem> { it.browseId in repeatedIds }.thenByDescending { suspect(it) }.thenByDescending { floor(it) },
    )
}

/**
 * Row 1039: the score [iad1tya.echo.music.ui.screens.artist.ArtistDiscography.dedupe] keeps the better of two editions of one release
 * by: one known to pass the quality check, then one not probed, then one known to fail; more songs between two of the same kind.
 */
fun editionRank(quality: AlbumQuality?): Int = when {
    quality == null -> 1_000
    quality.basicOk -> 2_000 + quality.songCount
    else -> quality.songCount.coerceAtMost(999)
}

/**
 * One album materialized from a community playlist's tracks: the fetched [AlbumItem] plus the structural
 * verdict of the FULL track list it arrived with ([quality] is null when the fetch came back with NO
 * parseable songs, which is inconclusive — never a verdict).
 *
 * Cached per albumId so the acceptance rules (credit / title relation / liveness / instrumental /
 * completeness floor) can be re-applied for a DIFFERENT requested release without a second network request.
 * Caching the item alone was not enough: a cache hit then had no track list to judge, so it was returned
 * unchecked.
 */
private data class MaterializedAlbum(val album: AlbumItem, val quality: AlbumQuality?)

/**
 * The outcome of ONE buildCompleteDiscography run: the list to publish plus whether that run LOST DATA.
 *
 * [degraded] is true when at least one release was cut off by a time budget (a lookup or a quality probe that
 * never returned) or had to be published as a community playlist's partial slice instead of the full album.
 * It is the difference between "YouTube/iTunes really has nothing more" (a stable answer, re-running changes
 * nothing) and "this run was starved by the network" (a re-run on a better connection would find more) — the
 * only thing that makes a cached discography worth repairing later.
 */
private data class DiscographyRun(
    val items: List<YTItem>,
    val degraded: Boolean,
    /** Row 1288: the releases its searches answered with nothing, to build from their songs at the list's end ([ArtistReleaseBuilds]). */
    val builds: List<ArtistReleaseBuilds.Candidate> = emptyList(),
)

/**
 * One completed discography as cached for the process (see ArtistItemsViewModel.completedCache).
 *
 * Storing the plain list was the bug: a run degraded by a bad connection was cached exactly as incomplete as
 * the network made it and then republished verbatim on every later open, with no network and no way to
 * refresh — the discography stayed short for the whole process lifetime. Carrying [degraded] and
 * [builtAtElapsedMs] alongside the items is what lets a later open notice "this entry was built on a bad
 * network, and that was a while ago" and heal it in the background.
 *
 * [builtAtElapsedMs] is SystemClock.elapsedRealtime (monotonic), not wall time: the whole cache is
 * process-scoped, and a wall-clock jump (timezone/NTP) must not make an entry look 3 hours old.
 */
/** The continuation of an artist-page list still filling in: the screen keeps its end marker, whose sight resumes a paused list. */
private const val LIST_FILLING = "aura_list_filling"

private data class CompletedDiscography(
    val items: List<YTItem>,
    val degraded: Boolean,
    val builtAtElapsedMs: Long,
    val builds: List<ArtistReleaseBuilds.Candidate> = emptyList(),
)

@HiltViewModel
class ArtistItemsViewModel
@Inject
constructor(
    @ApplicationContext val context: Context,
    private val database: MusicDatabase,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val browseId = savedStateHandle.get<String>("browseId")!!
    private val params = savedStateHandle.get<String>("params")
    private val artistId = savedStateHandle.get<String>("artistId")

    /** Owner 2026-12-26: [items] without what is marked «No recomendar»; whole on a page of that very artist, opened on purpose. */
    fun shownOf(items: List<YTItem>, hidden: iad1tya.echo.music.dislike.NotRecommended): List<YTItem> =
        if (hidden.hidesArtist(artistId, null)) items else hidden.without(items) { hides(it) }

    // Row 1286 (review): what tells this list from another of the same browse id (his Albums from his Singles): its params, decoded as
    // [ArtistSectionBuffer.sameParams] compares them; empty without them.
    private val listParams: String =
        params?.takeUnless { it == "null" || it.isEmpty() }?.let { ":" + ArtistSectionBuffer.percentDecoded(it) }.orEmpty()

    /** The Spotify «This Is» list: songs, drawn as a song list even when one of its matches is a video (owner 2026-12-03). */
    val isSongPlaylist: Boolean = browseId == ArtistSectionBuffer.PLAYLIST_BUFFER_BROWSE_ID

    // Owner 2026-12-03, round 2: the artist-page list in [params] («This Is», «Se incluye en», Apple's playlists, an Apple release) —
    // shown as its songs are matched, never played on opening.
    val listKey = if (isSongPlaylist) iad1tya.echo.music.ui.screens.artist.ArtistLists.parseKey(params) else null
    private var listJob: kotlinx.coroutines.Job? = null

    /** The artist-page list's own image as its opener gave it ([ArtistListResolver.registerCover]; null = none) and where its songs come from. */
    val listCover: String? = listKey?.let { ArtistListResolver.coverOf(it) }
    val listKind: iad1tya.echo.music.ui.screens.artist.ArtistLists.Kind? = listKey?.kind

    /**
     * Row 995 (owner 2026-12-06): this page's own route, which the player's «Reproduciendo desde» opens for a queue started here
     * ([iad1tya.echo.music.playback.queues.ListQueue.sourceRoute]) — a list of another platform is found again by its key
     * ([ArtistListResolver.open]), a YouTube «ver todos» by its browse id. Null for the pages built from in-memory buffers.
     */
    val sourceRoute: String? = when {
        listKey != null -> "artist/$artistId/items?browseId=$browseId&params=${listKey.value}"
        isSongPlaylist || browseId.startsWith(ArtistSectionBuffer.DISCOGRAPHY_BUFFER_BROWSE_ID) -> null
        else -> "artist/$artistId/items?browseId=${android.net.Uri.encode(browseId)}" +
            params?.let { "&params=" + android.net.Uri.encode(it) }.orEmpty()
    }

    /** Owner 2026-12-06 (X1): the foot of an artist-page list — its platform's other lists and its artists; null for any other list. */
    val footer: ExternalListFooter? = listKey?.let { ExternalListFooter(context, database, it, artistId, viewModelScope) }

    // The «Álbumes en vivo» of the artist page this list was opened from ([proofTitlesOf] leaves them out). Empty for any other list.
    // Row 2361 (owner 2026-12-31): they are in the list too — «Ver todo» is everything, what the page already shows included.
    // Row 1286 (review): that very list — by its browse id AND params ([ArtistSectionBuffer.isShelfList]): his Albums and Singles share the
    // browse id, so the page's buffers of one never go with the other opened from elsewhere. The same for the buffers below.
    private val pageShelf: Boolean = ArtistSectionBuffer.isShelfList(browseId, params)
    private val liveAlbumsShown: List<AlbumItem> =
        if (artistId != null && pageShelf && ArtistSectionBuffer.liveAlbumsArtistId == artistId) ArtistSectionBuffer.liveAlbums else emptyList()

    // Row 2361: what the shelf this list was opened from shows; the list always has it. Empty for any other list.
    private val shelfShown: List<YTItem> =
        if (artistId != null && pageShelf && ArtistSectionBuffer.liveAlbumsArtistId == artistId) ArtistSectionBuffer.shelfShown else emptyList()

    // Round 2 (owner 2026-12-03: «toda su discografía sea la de YouTube más la de Apple Music»): the Apple releases the artist page
    // added to the shelf this list was opened from. Empty for any other list.
    // Row 1286 (owner: «"Ver todo" se queda corto si no lo abres desde la página del artista»): they come with this very list only when
    // the page opened it knowing them ([ArtistSectionBuffer.additionsKnown]); any other opening reads the page's own when it loads.
    private val additionsFromPage: Boolean =
        artistId != null && ArtistSectionBuffer.liveAlbumsArtistId == artistId && ArtistSectionBuffer.additionsKnown && pageShelf
    @Volatile private var appleAdditions: List<YTItem> =
        if (additionsFromPage) ArtistSectionBuffer.appleAdditions else emptyList()

    /** Owner 2026-12-16 («el orden de su discografía de Apple Music»): Apple's order of this list, which its grid follows. */
    @Volatile var appleOrder: Map<String, Int> =
        if (additionsFromPage) ArtistSectionBuffer.appleOrder else emptyMap()
        private set

    // Row 1239: this list is YouTube Music's own behind the artist page's «Aparece en» «Ver todo» — other artists' records: never
    // completed with nor counted as his discography (his own albums were added to it). Review D1: the stores' guests the page added to
    // that shelf ([guestAdditions]) are shown in this list only; review M3: known by its browse id AND params, per artist — after the
    // process was lost, by the page kept on the disk ([guestListFromKeptPage]).
    private val guestEntry: ArtistSectionBuffer.GuestList? =
        artistId?.let { ArtistSectionBuffer.guestListOf(it) }?.takeIf { it.isList(browseId, params) }
    @Volatile private var guestList: Boolean = guestEntry != null
    // Third review: with what its «Ver todo» found as it was scrolled ([ArtistViewModel.guestFindsOf]), until the page's next pass shows it.
    // Fourth review: only what the page's guest-shelf rule admits ([guestRule]).
    private val guestAdditions: List<YTItem> =
        (guestEntry?.additions.orEmpty() + guestEntry?.takeIf { it.records }?.let { guestRule() }?.let { rule -> artistId?.let { ArtistViewModel.guestFindsOf(it, rule) } }.orEmpty())
            .distinctBy { it.id }

    /** Row 1239 (fifth review): the page's guest-shelf rule now — its shelves as drawn and its latest releases; null with no page. */
    private fun guestRule(): iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.GuestShelfRule? {
        val id = artistId ?: return null
        return guestEntry?.sections?.let { ArtistViewModel.guestRuleOf(id, it) }
    }

    // Row 971: the view counts of the artist-page shelf this list was opened from. Empty for any other list.
    private val shelfViewCounts: Map<String, String> =
        if (artistId != null && pageShelf && ArtistSectionBuffer.liveAlbumsArtistId == artistId) ArtistSectionBuffer.shelfViewCounts else emptyMap()

    // Owner 2026-12-08: what the artist page's Singles & EP shelf shows, when this list is that page's Albums «Ver todos». Empty otherwise.
    // Row 2361: it only leaves completing EPs and singles to that shelf's own list; the ones YouTube Music lists here stay.
    private val singlesShelfIds: Set<String> =
        if (artistId != null && pageShelf && ArtistSectionBuffer.liveAlbumsArtistId == artistId) {
            ArtistSectionBuffer.singlesShelf.mapTo(HashSet()) { it.id }
        } else {
            emptySet()
        }

    // Row 1786: the page's album names, when this list is that page's Singles & EP «Ver todos» (its EPs named as one go). Empty otherwise.
    private val albumNames: Map<String, Set<Int?>> =
        if (artistId != null && pageShelf && ArtistSectionBuffer.liveAlbumsArtistId == artistId) ArtistSectionBuffer.albumNames else emptyMap()

    // Row 1039: the albums this list does not show because the namesake rule ([ArtistHomonyms]) hides them or holds them back, kept to
    // be put back when it lets them go. Review 2: a later «not his» (a catalogue that came late) also takes away one already shown.
    private val namesakeHolding = MutableStateFlow(false)
    private val heldNamesakes = java.util.Collections.synchronizedMap(LinkedHashMap<String, YTItem>())
    @Volatile private var namesakeBase: List<YTItem> = emptyList()
    private var namesakeWatch: kotlinx.coroutines.Job? = null

    /**
     * Row 1221 (review): the titles that prove whose an iTunes catalogue is, for this list — its own items ([base]) without those the
     * artist page added from the stores ([appleAdditions]), its live albums ([liveAlbumsShown]: Apple's) and the albums the namesake rule
     * hides, plus YouTube Music's own titles of his page ([pageProof]).
     */
    private fun proofTitlesOf(base: List<YTItem>, pageProof: Collection<String>): List<String> {
        val added = (appleAdditions + liveAlbumsShown).mapTo(HashSet()) { it.id }
        val hidden = namesakeHidden(base)
        val own = base.filter { it.id !in added && it.id !in hidden && !iad1tya.echo.music.ui.screens.artist.ArtistLists.isListTile(it) }
        return own.map { it.title } + pageProof
    }

    private fun namesakeHidden(items: List<YTItem>): Set<String> {
        val id = artistId ?: return emptySet()
        val verdict = ArtistHomonyms.evidence(id)?.verdict() ?: return emptySet()
        return ArtistHomonyms.hiddenIds(items, verdict, namesakeHolding.value)
    }

    private fun withoutNamesakes(items: List<YTItem>): List<YTItem> {
        val hidden = namesakeHidden(items)
        if (hidden.isEmpty()) return items
        items.filter { it.id in hidden }.forEach { heldNamesakes[it.id] = it }
        return items.filterNot { it.id in hidden }
    }

    /**
     * Row 1039: adds [baseItems] to the artist's namesake evidence (its releases; since 2026-12-22 a singles list's ones too, judged as
     * albums are); holds back the suspects still waiting for his iTunes catalogue — asked here when nobody did
     * ([ArtistHomonyms.requestCatalogue], shared with the artist page) — at most [ArtistHomonyms.HOLD_MS], and from then on follows
     * every change of the rule: what it lets go comes back through this list's own filters ([distinctReleases]), what it hides goes.
     */
    private fun holdNamesakes(baseItems: List<YTItem>, singles: Boolean) {
        val id = artistId ?: return
        if (guestList) return
        val shelf = if (singles) "Singles" else ""
        val (releases, others) = baseItems.filterIsInstance<AlbumItem>().partition { ArtistHomonyms.judgedRelease(shelf, it) }
        ArtistHomonyms.note(id, releases, others.map { it.title }, page = false)
        namesakeBase = baseItems
        if (ArtistHomonyms.evidence(id)?.verdict()?.pending == true) {
            namesakeHolding.value = true
            viewModelScope.launch(Dispatchers.IO) { resolveArtistName()?.let { ArtistHomonyms.requestCatalogue(id, it) } }
            viewModelScope.launch {
                withTimeoutOrNull(ArtistHomonyms.HOLD_MS) { ArtistHomonyms.all.first { it[id]?.verdict()?.pending != true } }
                namesakeHolding.value = false
            }
        }
        if (namesakeWatch == null) {
            namesakeWatch = viewModelScope.launch {
                ArtistHomonyms.all.combine(namesakeHolding) { all, holding -> all[id] to holding }.collect { refilterNamesakes() }
            }
        }
    }

    /** The list as the namesake rule says now: the albums it hides taken away, those it let go put back where the list had them. */
    private fun refilterNamesakes() {
        while (true) {
            val current = itemsPage.value ?: return
            val held = synchronized(heldNamesakes) { heldNamesakes.values.toList() }
            val hidden = namesakeHidden(current.items + held)
            val returning = held.filterNot { it.id in hidden }
            val gone = current.items.filter { it.id in hidden }
            if (returning.isEmpty() && gone.isEmpty()) return
            val next = current.copy(
                items = distinctReleases(ArtistHomonyms.restore(current.items.filterNot { it.id in hidden }, namesakeBase, returning)),
            )
            if (itemsPage.compareAndSet(current, next)) {
                synchronized(heldNamesakes) {
                    returning.forEach { heldNamesakes.remove(it.id) }
                    gone.forEach { heldNamesakes[it.id] = it }
                }
                return
            }
        }
    }

    // Every publish of the list goes through here: with what its shelf shows (row 2361) and Apple's additions, and its videos the
    // shelf showed with the shelf's view count (row 971).
    // Owner 2026-12-22: a list of his videos (by its title) keeps only the music videos (no lyric videos, audio uploads, anyone's uploads).
    private fun published(listed: List<YTItem>, shelf: List<YTItem> = shelfShown): List<YTItem> {
        val items = iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.withShelf(listed, shelf)
        return officialVideosOnly(distinctReleases(
            ArtistSectionBuffer.withViewCounts(
                iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.withAdditions(
                    withoutNamesakes(items),
                    if (guestList) guestAdditions else appleAdditions,
                ),
                shelfViewCounts,
            ),
        ))
    }

    private fun officialVideosOnly(items: List<YTItem>): List<YTItem> {
        val lists = iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos.withoutLyricsLists(items)
        if (!iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos.isVideosShelf(title.value, lists)) return lists
        return iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos.officialOnly(lists)
    }

    // Owner 2026-12-08 («hasta 4 álbumes repetidos»): a release list shows each release once. Row 2361: what its own shelf shows stays.
    private fun distinctReleases(items: List<YTItem>): List<YTItem> {
        if (items.none { it is AlbumItem }) return items
        // Row 1039: of two editions of one release, the one this session probed as a real album (Lauren Daigle's, not her 8-clip bundle).
        val shown = shelfShown.mapTo(HashSet()) { it.id }
        val kept = iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.withoutAlbumNamesakes(items, albumNames).mapTo(HashSet()) { it.id }
        val own = items.filter { it.id in kept || it.id in shown }
        return iad1tya.echo.music.ui.screens.artist.ArtistDiscography.dedupeReleases(own) {
            editionRank(albumQualityCache[it.browseId])
        }
    }

    val title = MutableStateFlow("")
    val itemsPage = MutableStateFlow<ItemsPage?>(null)
    // Terminal-failure flag: when YouTube.artistItems fails (e.g. the Videos "more" browse), flip this so
    // the screen STOPS the shimmer and offers Retry instead of spinning forever (itemsPage stays null).
    val hasFailed = MutableStateFlow(false)
    // An artist-page list that stopped with rows on screen and some tracks still missing or unanswered: «Reintentar» at its end looks
    // for them again ([retryList]).
    val listCanRetry = MutableStateFlow(false)
    // Tracks of an artist-page list left out of it once its matching settled ([ArtistListResolver.shownRows]): counted at its end.
    val listUnavailable = MutableStateFlow(0)
    // An artist-page list whose run still has tracks of the source without a row: its header's actions wait for them — not while
    // that run only waits to ask again after an unanswered search ([ArtistListResolver.State.retrying]).
    val listFilling = MutableStateFlow(false)

    // The artist-page list's last state said its source could not be read at all (its «Reintentar» reads it again).
    private var listSourceFailed = false

    companion object {
        private const val TAG = "DISCOGRAPHY"

        // Community lists checked per missing release when the first is not it (owner 2026-12-08); each costs one playlist fetch.
        private const val COMMUNITY_CANDIDATES = 3

        // Hard size cap for the session caches below. They live in the companion object, i.e. they are
        // PROCESS-wide and survive every screen — without a cap they only ever grow (one entry per album
        // browseId the user ever scrolls past). Same pattern as MusicService's shuffleScoreCache: these are
        // pure accelerators, so dropping them wholesale costs at most a re-fetch, never correctness.
        private const val CACHE_MAX_ENTRIES = 2_000

        /** Store [value] under [key], clearing the cache first if it has reached [CACHE_MAX_ENTRIES]. */
        private fun <K : Any, V : Any> putCapped(
            cache: java.util.concurrent.ConcurrentHashMap<K, V>,
            key: K,
            value: V,
        ) {
            if (cache.size >= CACHE_MAX_ENTRIES) cache.clear()
            cache[key] = value
        }

        // How long a DEGRADED cache entry must have been sitting before a later open is allowed to spend
        // network on repairing it. The point is that the repair must never ride on the SAME bad connection
        // that produced the degraded entry: re-running two minutes later (still on the same weak mobile
        // data) would just burn battery to reproduce the same short list. Ten minutes is long enough that
        // the user has plausibly moved/changed network, and short enough that a normal listening session
        // still heals itself.
        private const val DEGRADED_REPAIR_MIN_AGE_MS = 10 * 60 * 1000L

        // The ONE-SHOT background repair (see maybeRepairDegradedDiscography) is the only place the
        // 60/80 on-open caps are worth exceeding: it runs at most once per artist section, off the
        // critical path, and only once the run it is healing is already confirmed degraded. Large
        // (especially Latin/regional/worship) catalogs that hit the on-open cap on every single open
        // get one real chance here to complete past it instead of repeating the same first slice forever.
        private const val REPAIR_BASE_ALBUM_CAP = 150
        private const val REPAIR_MISSING_RELEASE_CAP = 250

        // Per-artist cache of the completed (iTunes-driven) discography for this app session, so
        // re-opening the same artist's albums shows the full list instantly instead of re-fetching.
        // The value carries the run's DEGRADED verdict + build time (see CompletedDiscography), because an
        // entry built on a bad network used to be republished, incomplete, forever.
        private val completedCache =
            java.util.concurrent.ConcurrentHashMap<String, CompletedDiscography>()

        // Cache keys whose background repair has already been STARTED in this process (in flight or
        // finished). `add` returning false is both guards at once: at most one repair in flight per artist
        // section, and at most one repair ATTEMPT per artist section per process — so a permanently bad
        // network cannot turn every single open into another full completion run (battery/heat).
        private val repairAttempted = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

        // Per-browseId cache of album quality for the session (so re-checking the same album — base or a
        // completion candidate — never re-hits the network).
        //
        // WRITE RULE, and it is not optional: only a CONCLUSIVE probe (one that came back with a non-empty
        // track list) may be stored, and a stored verdict is never downgraded (see cacheAlbumQuality). A
        // failed or empty probe leaves NO entry: absence means "unknown", which countsAsHave reads as
        // "assume present". Because this map is process-wide, one unconditional write of a bad parse turns a
        // single throttled request into a session-long "this album is truncated" lie for EVERY other artist
        // screen — countsAsHave would then report a real album as missing everywhere.
        private val albumQualityCache =
            java.util.concurrent.ConcurrentHashMap<String, AlbumQuality>()

        // Per-albumId cache of the FULL album materialized from a community-playlist discovery (see
        // materializeAlbumFromPlaylistSongs). Ensures ONE YouTube.album fetch per unique album even when
        // several missing releases resolve to the same album, so the completion never becomes a per-track
        // fetch storm. It caches the fetch OUTCOME (item + the verdict of the full track list), not an
        // approval: every acceptance rule is re-applied per requested release on a cache hit, because the
        // same album can be right for one release and wrong for another (studio vs live). A fetch that threw
        // is not stored (mirrors fetchAlbumQuality's don't-cache-a-failure rule); a fetch that returned an
        // empty track list IS stored as unusable, so a dead album is not re-requested by every release.
        private val fullAlbumCache =
            java.util.concurrent.ConcurrentHashMap<String, MaterializedAlbum>()

        /**
         * Structural quality of a proper YouTube-Music album, cached per browseId for the session. Fetches the
         * album once (bounded by the caller's semaphore/timeout). Song durations are in SECONDS (innertube
         * parseTime maps "m:ss" → seconds), so a real track is ≥ 90 s at the median; a source full of ~1:03
         * clips (the truncated Lauren Daigle "official") has a low median and fails. `basicOk` excludes the
         * iTunes track-count check so the result is independent of which title it matched.
         *
         * Returns null when the probe itself could not complete (YouTube throttled/failed the fetch) OR when it
         * came back EMPTY. Both are INCONCLUSIVE, not verdicts, so neither is written to the cache — caching one
         * would turn a single throttled request into a session-long "this album is truncated" lie for every later
         * phase and every other artist screen. The empty case is not hypothetical: YouTube.albumSongs ends in
         * `?: emptyList()`, so a parse miss surfaces as a SUCCESSFUL fetch carrying zero songs, which would
         * otherwise be stored as the maximally damaging verdict AlbumQuality(0, basicOk = false).
         */
        internal suspend fun fetchAlbumQuality(browseId: String): AlbumQuality? {
            albumQualityCache[browseId]?.let { return it }
            val songs = YouTube.album(browseId).getOrNull()?.songs ?: return null
            return cacheAlbumQuality(browseId, songs)
        }

        /**
         * Row 1262: [browseId]'s page for a full-edition look — its album (artists with their channels, year) and songs ([FullEdition.Read],
         * kept for the session) — its verdict stored as [fetchAlbumQuality]'s. Null when it could not be read or came back empty. Fourth
         * review: an empty page is no firm answer (a structure the parser does not know also gives none, see [fetchAlbumQuality]) — not
         * kept, «not judged», its turn given back ([FullEdition.read]).
         */
        internal suspend fun readEdition(browseId: String): FullEdition.Read? {
            FullEdition.readOf(browseId)?.let { return it }
            val page = YouTube.album(browseId).getOrNull() ?: return null
            if (page.songs.isEmpty()) return null
            cacheAlbumQuality(browseId, page.songs)
            return FullEdition.keep(browseId, FullEdition.Read(page.album, page.songs.map { (it.duration ?: 0) to it.title }))
        }

        /** Row 1262: [album] (its [songCount] songs) is a cut edition of its title — under 60 % of the iTunes floor already known. No network. */
        internal fun truncatedEdition(album: AlbumItem, songCount: Int, artistName: String, artistId: String): Boolean =
            FullEdition.truncated(songCount, editionFloor(album, artistName, artistId))

        /** Row 1039: the session's verdict on one album, when it was already probed (no network); null when unknown. */
        internal fun knownAlbumQuality(browseId: String): AlbumQuality? = albumQualityCache[browseId]

        /** Row 1039 (review): the verdict on an album whose songs another screen already read (the album page): no request. */
        internal fun noteAlbumSongs(browseId: String, songs: List<SongItem>): AlbumQuality? = cacheAlbumQuality(browseId, songs)

        /**
         * Row 1039 (review): another edition of [album] (one that failed the check: Lauren Daigle's 8-clip «Lauren Daigle») that
         * passes it — the same search and filters as the «Ver todos» completion (credit, title, liveness, instrumental), of at most
         * three hits the one [preferredEdition] takes ([fetchAlbumQuality], shared; row 1262 second review: no longer the first that
         * passes). Null when none does: the tile stays as it is. Review 2: only
         * the same release ([AlbumEditions.sameRelease]: same title, year ±1 — never «Greatest Hits, Vol. 2» for «Greatest Hits»),
         * complete against the iTunes count this session already read ([isComplete], the completion's floor) and with at least as
         * many songs as [failing]; an album not read yet only while [reads] stays within [maxReads] (the page's budget).
         */
        internal suspend fun betterEdition(
            album: AlbumItem,
            failing: AlbumQuality,
            artistName: String,
            artistId: String,
            reads: java.util.concurrent.atomic.AtomicInteger,
            maxReads: Int,
        ): AlbumItem? = betterEditionAnswer(album, failing, artistName, artistId, reads, maxReads).getOrNull()

        /**
         * Review 4: [betterEdition] telling «none» apart from «not known»: a failure when the search did not answer or a hit could not
         * be judged (its read failed or the budget ran out) and none passed; success (the edition, or null: there is none) otherwise.
         * Row 1262 third review: [listed] — an album the page already lists (by browse id), after one it does not list with the same
         * explicit mark (fourth review: never before an explicit one, row 486).
         */
        internal suspend fun betterEditionAnswer(
            album: AlbumItem,
            failing: AlbumQuality,
            artistName: String,
            artistId: String,
            reads: java.util.concurrent.atomic.AtomicInteger,
            maxReads: Int,
            listed: (String) -> Boolean = { false },
        ): Result<AlbumItem?> {
            // Row 1221 (review): the floor only from an iTunes artist proven to be this one — never a namesake's track count.
            val floor = editionFloor(album, artistName, artistId)
            // Row 1222 (third review): no proven floor, no replacement (a 10-of-23 upload would pass). Fourth review: never a definite
            // «none» either — his iTunes catalogue or his page's proof may still be on its way ([noteEditionProof], [readEditionCatalogue]): asked again.
            if (floor == null) return Result.failure(IllegalStateException("no proven floor yet"))
            val page = YouTube.search(editionQuery(artistName, album), YouTube.SearchFilter.FILTER_ALBUM).getOrNull()
                ?: return Result.failure(IllegalStateException("search not answered"))
            val hits = editionCandidates(album, page.items, artistName, artistId)
            var unjudged = false
            val judged = hits.map { hit ->
                val quality = albumQualityCache[hit.browseId]
                    ?: if (reads.incrementAndGet() <= maxReads) fetchAlbumQuality(hit.browseId) else null
                if (quality == null) unjudged = true
                hit to quality
            }
            val found = preferredEdition(judged, failing, floor, listed)
            return if (found == null && unjudged) Result.failure(IllegalStateException("not judged")) else Result.success(found)
        }

        /**
         * Row 1222 (fourth review): what [betterEditionAnswer]'s floor needs, for a screen that is not the artist page (the album page,
         * opened from a search, the library or the player) — the proof of whose an iTunes catalogue is, from [artistPage]: his page as
         * YouTube Music sent it (kept or live), its own shelves only ([ArtistHomonyms.noteProof]: no guest shelf, not the «Videos
         * oficiales» an older version kept with it).
         */
        internal fun noteEditionProof(artistId: String, artistPage: com.music.innertube.pages.ArtistPage?) {
            val page = artistPage ?: return
            ArtistHomonyms.noteProof(
                artistId,
                iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.ownItemsOf(
                    page.sections.filterNot { it.title.equals("Videos oficiales", ignoreCase = true) },
                ),
            )
        }

        /**
         * Row 1222 (fourth review): [artistName]'s iTunes catalogue for the floor ([ArtistHomonyms.catalogue]: shared, once a session).
         * Fifth review: its stores are asked at the same time, and the wait ends as soon as [enough] (the floor is there) — the other
         * store's answer is still kept when it comes ([ArtistHomonyms.catalogue] reads in its own scope).
         */
        internal suspend fun readEditionCatalogue(artistName: String, enough: () -> Boolean = { false }) {
            if (enough()) return
            coroutineScope {
                val reads = ArtistHomonyms.stores().map { store ->
                    async { runCatching { ArtistHomonyms.catalogue(artistName, store, paced = false) } }
                }
                if (reads.isEmpty()) return@coroutineScope
                val done = kotlinx.coroutines.CompletableDeferred<Unit>()
                reads.forEach { read ->
                    launch {
                        read.await()
                        if (enough() || reads.all { it.isCompleted }) done.complete(Unit)
                    }
                }
                done.await()
                // Only this wait is cut: each store's read goes on in [ArtistHomonyms]' scope and is kept.
                reads.forEach { it.cancel() }
            }
        }

        /** Row 1222 (fifth review): [album]'s floor — the track count of its title in the iTunes catalogue proven to be his; null: none yet. */
        internal fun editionFloor(album: AlbumItem, artistName: String, artistId: String): Int? =
            buildFloorTracks(ArtistHomonyms.provenKnownCatalogue(artistId, artistName).map { it.title to it.trackCount })[plainKey(reconKey(album.title))]

        // Row 1222 (fifth review): the candidates of each album's search this session (by its id): the album page's retries search once.
        private val editionHitsCache = java.util.concurrent.ConcurrentHashMap<String, List<AlbumItem>>()

        /**
         * Row 1222 (fifth review): the album page's search for [album]'s other edition and its candidates' verdicts, read at the same
         * time (at most [maxReads] reads; a known verdict costs none) — run while the floor is still being made ready, so the answer comes
         * within the page's wait. A failure when the search did not answer.
         *
         * Row 1262: cheapest first — the bundle's own «Otras versiones» ([versions]) and the album of its longest song ([songs])
         * ([FullEdition.nearHits], their own reads); the album search's hits read only when none of them is its full edition, and a hit
         * of it without a year is not rejected for that. Every hit is read whole ([readEdition]) so [FullEdition.accepts] can judge it;
         * [reads] is the album search's alone (review H3).
         */
        internal suspend fun readEditionHits(
            album: AlbumItem,
            artistName: String,
            artistId: String,
            reads: java.util.concurrent.atomic.AtomicInteger,
            maxReads: Int,
            versions: List<AlbumItem> = emptyList(),
            songs: List<Pair<Int, String>> = emptyList(),
            look: FullEdition.Look? = null,
        ): Result<List<Pair<AlbumItem, AlbumQuality?>>> = coroutineScope {
            // Review (H3): the album search goes at the same time as the near candidates' reads (the answer within the page's wait);
            // its hits are read only when none of them is the full edition, with [reads] for them alone. No read left: no search.
            val searched = async<List<AlbumItem>?> {
                if (reads.get() >= maxReads && !editionHitsCache.containsKey(album.browseId)) return@async emptyList()
                val hits = editionHitsCache[album.browseId] ?: run {
                    // Review (H4): sent without the account — an automatic search, not one of the user's (row 997).
                    val page = YouTube.search(editionQuery(artistName, album), YouTube.SearchFilter.FILTER_ALBUM, anonymous = true).getOrNull()
                        ?: return@async null
                    editionCandidates(album, page.items, artistName, artistId, yearOptional = true).also {
                        if (editionHitsCache.size >= 300) editionHitsCache.clear()
                        editionHitsCache[album.browseId] = it
                    }
                }
                hits
            }
            val near = FullEdition.nearHits(album, songs, artistName, artistId, versions, editionFloor(album, artistName, artistId), look)
            if (near.found) {
                searched.cancel()
                return@coroutineScope Result.success(near.hits)
            }
            val hits = searched.await() ?: return@coroutineScope Result.failure(IllegalStateException("search not answered"))
            val nearIds = near.hits.mapTo(HashSet()) { it.first.browseId }
            Result.success(
                near.hits + hits.filter { it.browseId !in nearIds }.map { hit ->
                    async {
                        look?.sources?.putIfAbsent(hit.browseId, "search")
                        FullEdition.read(hit.browseId, reads, maxReads)
                        hit to albumQualityCache[hit.browseId]
                    }
                }.awaitAll(),
            )
        }

        /**
         * Row 1222 (fifth review): [betterEditionAnswer]'s verdict on hits read beforehand ([readEditionHits]) against [floor]: a failure
         * with no floor (asked again), when the search did not answer, or when a hit could not be judged and none passed. Pure.
         * Row 1262 review: of the hits it accepts, the one [preferredEdition] takes.
         */
        internal fun answerEdition(hits: Result<List<Pair<AlbumItem, AlbumQuality?>>>, failing: AlbumQuality, floor: Int?): Result<AlbumItem?> {
            if (floor == null) return Result.failure(IllegalStateException("no proven floor yet"))
            val read = hits.getOrElse { return Result.failure(it) }
            val found = preferredEdition(read, failing, floor)
            return if (found == null && read.any { it.second == null }) Result.failure(IllegalStateException("not judged")) else Result.success(found)
        }

        /**
         * Row 1262 second review: of [judged] hits (in search order, with their verdicts), those [acceptsEdition] takes, the explicit card
         * first, then the one with more songs ([FullEdition.answer]'s H7; row 486: explicit is never hidden); a tie keeps the search
         * order. Null when none is taken. Pure — the artist page's search ([betterEditionAnswer]) and the album page's ([answerEdition]).
         * Third review: between those with the same explicit mark, one the page does not already list ([listed]) before the songs — a
         * «(Deluxe)» already on the page would leave the bundle's tile as it is ([AlbumEditions.withBetter] never lists an id twice).
         * Fourth review: never a clean one before an explicit one, listed or not (row 486; the choice is kept for the whole session).
         */
        internal fun preferredEdition(
            judged: List<Pair<AlbumItem, AlbumQuality?>>,
            failing: AlbumQuality,
            floor: Int?,
            listed: (String) -> Boolean = { false },
        ): AlbumItem? =
            judged.filter { (_, quality) -> acceptsEdition(quality, failing, floor) }
                .maxWithOrNull(
                    compareBy<Pair<AlbumItem, AlbumQuality?>>({ it.first.explicit }, { !listed(it.first.browseId) }, { it.second?.songCount }),
                )?.first

        /** Row 1222: the album search [betterEditionAnswer] makes for [album]'s other edition. */
        internal fun editionQuery(artistName: String, album: AlbumItem): String = "$artistName ${album.title}"

        /**
         * Row 1222 (review): of a search's [items], the first three that may be [album]'s other edition: another album, the same release
         * ([AlbumEditions.sameRelease]: title, liveness, version words, year ±1), no instrumental one for a vocal album, credited to the
         * artist ([artistId] or [artistName]) when it names anyone. Pure. Row 1262: [yearOptional] — a hit without a year (the album
         * page's own search) is not rejected for it.
         */
        internal fun editionCandidates(
            album: AlbumItem,
            items: List<YTItem>,
            artistName: String,
            artistId: String,
            yearOptional: Boolean = false,
        ): List<AlbumItem> {
            val instrumental = INSTRUMENTAL.containsMatchIn(album.title)
            return items
                .filterIsInstance<AlbumItem>()
                .filter { hit ->
                    hit.browseId != album.browseId && AlbumEditions.sameRelease(album, hit, yearOptional) &&
                        (instrumental || !INSTRUMENTAL.containsMatchIn(hit.title)) &&
                        creditedAlbum(hit.artists, ArtistChannels.of(artistId), artistName)
                }
                .take(3)
        }

        /**
         * Row 1222: a read edition ([quality]) replaces [failing] — complete against [floor] and at least as many songs. Pure. Third
         * review: never without a floor (an unproven catalogue): any edition of ≥ 8 good songs would pass for a 23-song album.
         */
        internal fun acceptsEdition(quality: AlbumQuality?, failing: AlbumQuality, floor: Int?): Boolean =
            floor != null && isComplete(quality, floor) && quality!!.songCount >= failing.songCount

        /**
         * The ONLY writer of [albumQualityCache]. Turns an already-fetched track list into a verdict and stores it
         * under two rules, both of which exist because the cache is process-wide and unbounded in lifetime:
         *
         *  • CONCLUSIVE ONLY — an empty [songs] list is a failed parse, not a zero-track album, so nothing is
         *    stored and null is returned. Absence reads as "unknown", which countsAsHave treats as "assume
         *    present"; a stored AlbumQuality(0, false) would instead make every other artist screen report that
         *    album as missing for the rest of the session.
         *  • NEVER DOWNGRADE — if a verdict is already stored, a new one replaces it only when it is better
         *    evidence (see betterThan). Two callers probe the same album (the base/found quality probes and the
         *    community-playlist materialization); the poorer parse must not overwrite the richer one.
         *
         * Returns the verdict now in force for [browseId] (which may be the previously cached, better one).
         */
        private fun cacheAlbumQuality(browseId: String, songs: List<SongItem>): AlbumQuality? =
            if (songs.isEmpty()) null else cacheAlbumVerdict(browseId, qualityFromSongs(songs))

        /**
         * Row 1222 (review): the verdict on an album whose songs the phone keeps ((seconds, title), 0 or less = unknown), stored as one
         * read from YouTube would be — so the artist page judges it without a read. Second review: only when there are at least two songs
         * and the phone knows every one's duration (a song saved but never played keeps -1): unknown durations would read as a median
         * of 0, a failing verdict kept for the session that «Ver todos» would then replace. Null otherwise — the album is read instead.
         */
        internal fun noteAlbumDurations(browseId: String, songs: List<Pair<Int, String>>): AlbumQuality? =
            if (songs.size < 2 || songs.any { it.first <= 0 }) null else cacheAlbumVerdict(browseId, qualityOf(songs))

        private fun cacheAlbumVerdict(browseId: String, fresh: AlbumQuality): AlbumQuality {
            val prev = albumQualityCache[browseId]
            if (prev != null && !fresh.betterThan(prev)) return prev
            putCapped(albumQualityCache, browseId, fresh)
            return fresh
        }

        /**
         * The structural [AlbumQuality] verdict for an already-fetched track list (song count + whether the
         * median track is long enough to be a real track). Pure: it turns songs into a verdict and nothing else —
         * every write to the shared cache goes through [cacheAlbumQuality], which alone decides whether the
         * verdict is conclusive enough to store. Both probe paths ([fetchAlbumQuality] and
         * [materializeAlbumFromPlaylistSongs]) reach the cache that way, so the album fetched to materialize a
         * community-playlist discovery is never re-probed by Phase C/D.
         * Durations are in SECONDS (innertube parseTime), so a real track is ≥ 90 s median.
         */
        private fun qualityFromSongs(songs: List<SongItem>): AlbumQuality =
            qualityOf(songs.map { (it.duration ?: 0) to it.title })

        /**
         * Row 1039 (review 3): the same verdict from each song's (duration in seconds, title) — 0 when unknown — so the album page
         * can judge the songs it keeps on the phone too.
         */
        internal fun qualityOf(songs: List<Pair<Int, String>>): AlbumQuality =
            if (songs.size < 2) {
                AlbumQuality(songCount = songs.size, basicOk = false)
            } else {
                val timed = songs.filter { it.first > 0 }
                val durations = timed.map { it.first }
                val median = if (durations.isEmpty()) 0 else durations.sorted()[durations.size / 2]
                // Ver hasTruncatedTrack (arriba en el archivo) para la explicación completa del umbral.
                val truncatedTrack = hasTruncatedTrack(durations, median, timed.map { it.second })
                if (truncatedTrack) {
                    Timber.tag(TAG).i(
                        "album quality: %d/%d tracks look truncated (< min(60s, median/2), median=%ds) — rejecting",
                        durations.count { it < 60 && it < median / 2 }, songs.size, median,
                    )
                }
                AlbumQuality(songCount = songs.size, basicOk = median >= 90 && !truncatedTrack, clipBundle = looksLikeClipBundle(durations))
            }
    }

    init {
        load()
    }

    fun load() {
        // «Reintentar» is only shown on a failure: a load from there reads the list again from its source. A list with rows on screen
        // is never read again from scratch here (it would collapse and lose the scroll): its «Reintentar» is [retryList]. Only a source
        // that could not be read is read again; a list read whose searches went unanswered looks for its tracks without a match.
        val retrying = hasFailed.value && itemsPage.value == null
        val rereadSource = retrying && listSourceFailed
        hasFailed.value = false
        // Owner 2026-12-03, round 2: a list of the artist page. What the page preloaded shows at once; the rest fills in while it is open
        // — every track, in the source's order, a missing one as unavailable — and goes on when the screen is left
        // ([ArtistListResolver.open]).
        if (browseId == ArtistSectionBuffer.PLAYLIST_BUFFER_BROWSE_ID) {
            val key = listKey
            if (key == null) {
                hasFailed.value = true
                return
            }
            title.value = ArtistListResolver.titleOf(key).orEmpty()
            listJob?.cancel()
            listJob = viewModelScope.launch {
                ArtistListResolver.open(context, key, fresh = rereadSource, recheck = true, force = retrying && !rereadSource)
                ArtistListResolver.state(key).collect { state ->
                    // Finished (done or stalled) only once no run holds the list: while one runs it is still filling, never «Reintentar».
                    val stopped = (state.done || state.stalled) && !state.running
                    if (state.rows.isNotEmpty()) {
                        val shown = ArtistListResolver.shownRows(state)
                        listUnavailable.value = state.rows.size - shown.size
                        itemsPage.value = ItemsPage(items = shown, continuation = LIST_FILLING.takeUnless { stopped })
                    }
                    listSourceFailed = state.failed
                    hasFailed.value = state.songs.isEmpty() && !state.running && (state.failed || stopped)
                    listCanRetry.value = state.rows.isNotEmpty() && stopped && (state.stalled || state.songs.size < state.rows.size)
                    listFilling.value = state.running && state.pending && !state.retrying
                }
            }
            return
        }
        // Ronda 2, punto 9 del dueño: cuando YouTube no da `moreEndpoint` para Álbumes/Singles, la
        // pantalla ya guarda los items ya cargados en ArtistSectionBuffer y navega aquí con este
        // browseId centinela — leer de ahí en vez de llamar a YouTube.artistItems es la ÚNICA
        // diferencia con el camino normal; todo lo de abajo (completar contra iTunes, cachear, mergear
        // paginación) es exactamente el mismo código que ya corre para el camino con moreEndpoint.
        if (browseId.startsWith(ArtistSectionBuffer.DISCOGRAPHY_BUFFER_BROWSE_ID)) {
            viewModelScope.launch {
                onItemsLoaded(ArtistSectionBuffer.title, ArtistSectionBuffer.items, continuation = null)
            }
            return
        }
        viewModelScope.launch {
            YouTube
                .artistItems(
                    BrowseEndpoint(
                        browseId = browseId,
                        params = params,
                    ),
                ).onSuccess { artistItemsPage ->
                    onItemsLoaded(artistItemsPage.title, artistItemsPage.items, artistItemsPage.continuation ?: guestMore())
                }.onFailure {
                    reportException(it)
                    hasFailed.value = true
                }
        }
    }

    private suspend fun onItemsLoaded(pageTitle: String?, items: List<YTItem>, continuation: String?) {
                    if (!guestList) guestList = guestListFromKeptPage()
                    val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                    val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                    title.value = pageTitle.orEmpty()
                    // Is THIS see-all the Singles/EP section (vs Albums)? Drives which iTunes releases the
                    // completion targets, so Singles/EPs get completed too (the owner wants ALL of them).
                    val isSinglesSection =
                        Regex("(?i)single|sencillo|\\bep\\b").containsMatchIn(pageTitle ?: "")
                    val baseItems = items
                        .distinctBy { it.id }
                        .filterExplicit(hideExplicit)
                        .filterVideoSongs(hideVideoSongs)
                        .let { iad1tya.echo.music.utils.UnavailableSongs.playableOnly(it) }
                    // Row 1286: opened from another screen (or without them), his own Albums / Singles list shows what his page added from
                    // Apple Music, Spotify and Deezer too — this session's pass, else the copy kept on the phone; no request.
                    val ownId = artistId
                    if (!additionsFromPage && !guestList && ownId != null && baseItems.any { it is AlbumItem }) {
                        val pageExtras = ArtistViewModel.extrasOf(context, ownId)
                        appleAdditions = iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.additionsFor(pageTitle.orEmpty(), pageExtras)
                        appleOrder = iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.appleOrderFor(pageTitle.orEmpty(), pageExtras)
                    }
                    // For the albums list, build the COMPLETE discography up front (iTunes-driven, in
                    // parallel) and publish it in ONE shot, so the whole discography shows at once instead
                    // of extra albums popping in seconds later. Other lists publish as-is.
                    // Show the YouTube list IMMEDIATELY (fast), then complete it against iTunes/Apple Music
                    // in the background and publish the full discography in ONE update (not in batches).
                    // Row 1785: after the app was closed, the list completed before is read from the phone before anything is shown.
                    val keptKey = "${artistId ?: ""}:$browseId" + listParams
                    val kept = if (keepsDiscography() && !guestList && baseItems.any { it is AlbumItem } && completedCache[keptKey] == null) {
                        readKeptDiscography(keptKey)
                    } else {
                        null
                    }
                    if (baseItems.any { it is AlbumItem }) holdNamesakes(baseItems, isSinglesSection)
                    itemsPage.value = ItemsPage(items = published(baseItems), continuation = continuation)
                    // Row 613: the artist's SONGS list (YouTube's own page of it) leaves songs out; add what a search for the artist finds.
                    // Not for the artist's VIDEOS list (those are songs flagged as video): a song search must not add audio tracks to it.
                    if (baseItems.isNotEmpty() && baseItems.all { it is SongItem && !it.isVideoSong }) {
                        viewModelScope.launch {
                            val name = resolveArtistName() ?: return@launch
                            val found = withTimeoutOrNull(9_000L) {
                                val first = YouTube.search(name, YouTube.SearchFilter.FILTER_SONG).getOrNull() ?: return@withTimeoutOrNull emptyList()
                                val more = first.continuation?.let { YouTube.searchContinuation(it).getOrNull()?.items.orEmpty() }.orEmpty()
                                (first.items + more).filterIsInstance<SongItem>()
                            }.orEmpty()
                            val extra = iad1tya.echo.music.ui.screens.artist.ArtistDiscography
                                .missingSongs(baseItems.filterIsInstance<SongItem>(), found, name, artistIds = ArtistChannels.of(artistId))
                                .filterExplicit(hideExplicit)
                                .filterVideoSongs(hideVideoSongs)
                                .let { iad1tya.echo.music.utils.UnavailableSongs.playableOnly(it) }
                            if (extra.isNotEmpty()) {
                                Timber.tag("ArtistItems").i("ARTIST_SONGS_COMPLETED listed=%d added=%d", baseItems.size, extra.size)
                                val current = itemsPage.value
                                itemsPage.value = ItemsPage(
                                    items = (current?.items ?: baseItems) + extra,
                                    continuation = current?.continuation ?: continuation,
                                )
                            }
                        }
                    }
                    if (baseItems.any { it is AlbumItem } && !guestList) {
                        // Key by artist AND browse: the same artist's Albums and Singles/EP see-all screens
                        // share artistId but differ by browseId. Keying by artistId alone made opening one
                        // section serve the OTHER's cached list (albums showing under Singles).
                        // Review (row 1286): and by params — his Albums and Singles share the browse id (row 1239 M3).
                        val cacheKey = "${artistId ?: ""}:$browseId" + listParams
                        // Row 1785: the list kept on the phone is shown as it was, under today's settings.
                        val cached = completedCache[cacheKey] ?: kept?.let { k ->
                            CompletedDiscography(
                                k.items.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs),
                                k.degraded,
                                SystemClock.elapsedRealtime(),
                                k.candidates(),
                            ).also { putCapped(completedCache, cacheKey, it) }
                        }
                        if (cached != null) {
                            // Re-opening the same section: show the full discography instantly. Merge with
                            // whatever is already shown and KEEP the live continuation — never rewind paging.
                            // The reconciled `cached` is the authority, so mergeDiscography also drops any
                            // base duplicate (e.g. instrumental) that the fresh base publish re-introduced.
                            // Row 1288: its releases to build, offered again (those answered cost nothing: their answer is kept).
                            artistId?.let { id -> ArtistReleaseBuilds.offer(ArtistReleaseBuilds.ownList(id, browseId + listParams), id, cached.builds) }
                            val current = itemsPage.value
                            itemsPage.value = ItemsPage(
                                items = published(mergeDiscography(cached.items, current?.items ?: emptyList())),
                                continuation = current?.continuation ?: continuation ?: guestMore(),
                            )
                            // ONLY AFTER that instant publish (no shimmer, no added latency, no network on
                            // this path): if the cached entry was built on a starved network it is stale-
                            // incomplete forever, so schedule ONE background repair. Returns immediately —
                            // and does nothing at all for a clean entry.
                            maybeRepairDegradedDiscography(cacheKey, cached, baseItems, hideExplicit, hideVideoSongs, isSinglesSection)
                            // Row 1785: a kept list due for its check gets only what is new, in place.
                            if (kept?.due(hideVideoSongs, System.currentTimeMillis()) == true) {
                                checkKeptDiscography(cacheKey, kept, baseItems, hideExplicit, hideVideoSongs, isSinglesSection)
                            }
                        } else {
                            viewModelScope.launch {
                                // A run that THREW is degraded by definition, but it also returns baseItems
                                // unchanged, so the `!= baseItems` guard below keeps it out of the cache.
                                val completion =
                                    runCatching { buildCompleteDiscography(baseItems, hideExplicit, isSinglesSection) }
                                        .getOrDefault(DiscographyRun(baseItems, degraded = true))
                                val complete = completion.items
                                // Row 1288: the releases its searches found nothing for, built at the list's end as it is scrolled.
                                artistId?.let { id -> ArtistReleaseBuilds.offer(ArtistReleaseBuilds.ownList(id, browseId + listParams), id, completion.builds) }
                                // Publish whenever reconciliation CHANGED the list — it may add albums, but it
                                // may also just de-duplicate (drop an instrumental/truncated copy) or swap a
                                // truncated upload for a full one, which need not grow the count. `!=` covers
                                // all three; identical means nothing to do (never publish an empty/no-op).
                                if (complete.isNotEmpty() && complete != baseItems) {
                                    putCapped(
                                        completedCache,
                                        cacheKey,
                                        CompletedDiscography(complete, completion.degraded, SystemClock.elapsedRealtime(), completion.builds),
                                    )
                                    // Merge with whatever the user has scrolled in by now and keep the LIVE
                                    // continuation, so the completion never overwrites loaded pages or
                                    // rewinds paging back to page 1.
                                    val current = itemsPage.value
                                    itemsPage.value = ItemsPage(
                                        items = published(mergeDiscography(complete, current?.items ?: emptyList())),
                                        continuation = current?.continuation ?: continuation ?: guestMore(),
                                    )
                                } else if (completion.builds.isNotEmpty()) {
                                    itemsPage.update { current -> current?.let { ItemsPage(it.items, it.continuation ?: guestMore()) } }
                                }
                                // Row 1785: kept on the phone, so the next open after the app was closed does not do it all again.
                                // Not when the screen was left meanwhile: a run cut short is no list to keep.
                                // Review m5: like the memory copy, not a clean run that added nothing.
                                if (complete.isNotEmpty() && isActive && (completion.degraded || complete != baseItems)) {
                                    keepDiscography(cacheKey, complete, completion.degraded, 0, completion.builds, hideExplicit, hideVideoSongs)
                                }
                            }
                        }
                    }
    }

    /** Row 1785: [listKey]'s list kept on the phone ([ArtistDiscographyKept]), or null when there is none whole. */
    private suspend fun readKeptDiscography(listKey: String): ArtistDiscographyKept? = withContext(Dispatchers.IO) {
        runCatching {
            CompletedDataStore.shared(context.noBackupFilesDir).read(ArtistDiscographyKept.nameOf(listKey))
                ?.let { ArtistDiscographyKept.decode(listKey, it) }
        }.getOrNull()
    }

    /**
     * Row 1785 (review): only a list with its own browse id is kept on the phone — the one opened from the page's buffer is named by the
     * shelf's place on the page, which changes between visits (row 14: one section's list must never show under another).
     */
    private fun keepsDiscography(): Boolean =
        artistId != null && !browseId.startsWith(ArtistSectionBuffer.DISCOGRAPHY_BUFFER_BROWSE_ID)

    /** Row 1785: keeps [items] on the phone as [listKey]'s list; written even when the screen is left meanwhile. */
    private suspend fun keepDiscography(
        listKey: String,
        items: List<YTItem>,
        degraded: Boolean,
        checks: Int,
        builds: List<ArtistReleaseBuilds.Candidate>,
        hideExplicit: Boolean,
        hideVideoSongs: Boolean,
    ) {
        if (!keepsDiscography()) return
        withContext(Dispatchers.IO + NonCancellable) {
            runCatching {
                val kept = ArtistDiscographyKept(
                    ArtistDiscographyKept.VERSION, listKey, items, hideExplicit, hideVideoSongs, degraded, System.currentTimeMillis(), checks,
                    ArtistDiscographyKept.buildsOf(builds),
                )
                CompletedDataStore.shared(context.noBackupFilesDir).write(ArtistDiscographyKept.nameOf(listKey), ArtistDiscographyKept.encode(kept))
            }
        }
    }

    /**
     * Row 1785: [kept], shown as it was, is due for its check ([ArtistDiscographyKept.due]): the completion runs once more in the
     * background (once per process, as [maybeRepairDegradedDiscography]) and only what it has new is added, in place
     * ([ArtistDiscographyKept.withNew]); a run that fails or finds nothing new changes nothing on screen.
     */
    private fun checkKeptDiscography(
        cacheKey: String,
        kept: ArtistDiscographyKept,
        baseItems: List<YTItem>,
        hideExplicit: Boolean,
        hideVideoSongs: Boolean,
        isSinglesSection: Boolean,
    ) {
        if (!repairAttempted.add(cacheKey)) return
        viewModelScope.launch {
            // Review: a list cut short by a bad network is read again with the repair's wider limits ([maybeRepairDegradedDiscography]).
            val fresh = runCatching {
                if (kept.degraded) {
                    buildCompleteDiscography(
                        baseItems, hideExplicit, isSinglesSection,
                        baseAlbumCap = REPAIR_BASE_ALBUM_CAP,
                        missingReleaseCap = REPAIR_MISSING_RELEASE_CAP,
                    )
                } else {
                    buildCompleteDiscography(baseItems, hideExplicit, isSinglesSection)
                }
            }.getOrNull()
            // The screen was left meanwhile: nothing was checked, the next open checks again.
            if (!isActive) return@launch
            val shown = completedCache[cacheKey] ?: return@launch
            if (fresh == null) {
                keepDiscography(cacheKey, shown.items, true, kept.checks + 1, shown.builds, hideExplicit, hideVideoSongs)
                return@launch
            }
            // Review B1: a run that brought nothing beyond YouTube's list (no artist name, no store answered) is no evidence: the kept
            // list stays as it is, and it counts as a check that did not get its answers.
            if (fresh.items.isEmpty() || fresh.items == baseItems) {
                keepDiscography(cacheKey, shown.items, shown.degraded, kept.checks + 1, shown.builds, hideExplicit, hideVideoSongs)
                return@launch
            }
            val items = ArtistDiscographyKept.withNew(shown.items, fresh.items, ::reconKey)
            // Only a partial playlist swapped for its album leaves the shown list.
            val dropped = shown.items.mapTo(HashSet()) { it.id } - items.mapTo(HashSet()) { it.id }
            // Re-review: the releases to build are never lost to a run whose stores answered nothing, and a run that brought nothing new
            // does not clear the kept list's degraded mark.
            val builds = (shown.builds + fresh.builds).distinctBy { it.key.value }
            val degraded = fresh.degraded || (items == shown.items && shown.degraded)
            putCapped(completedCache, cacheKey, CompletedDiscography(items, degraded, SystemClock.elapsedRealtime(), builds))
            keepDiscography(cacheKey, items, degraded, if (degraded) kept.checks + 1 else 0, builds, hideExplicit, hideVideoSongs)
            if (builds != shown.builds) {
                artistId?.let { id -> ArtistReleaseBuilds.offer(ArtistReleaseBuilds.ownList(id, browseId + listParams), id, builds) }
            }
            if (items != shown.items || builds != shown.builds) {
                itemsPage.update { current ->
                    ItemsPage(
                        items = published(mergeDiscography(items, current?.items.orEmpty().filterNot { it.id in dropped })),
                        continuation = current?.continuation ?: guestMore(),
                    )
                }
            }
        }
    }

    private suspend fun resolveArtistName(): String? {
        val id = artistId ?: return null
        runCatching { database.artist(id).first()?.artist?.name }.getOrNull()
            ?.takeIf { it.isNotBlank() }?.let { return it }
        return runCatching { YouTube.artist(id).getOrNull()?.artist?.title }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /**
     * Complete the artist's discography using iTunes / Apple Music as the authoritative source of which
     * releases exist (albums, EPs AND singles) AND how many tracks each has, then resolve each missing one
     * on YouTube / YouTube Music IN PARALLEL — first as a proper album, otherwise as a community/user
     * upload. Every album candidate (base list included) is quality-gated (median track length + iTunes
     * track count) and reconciled to ONE winner per logical album, so truncated/instrumental duplicates
     * (e.g. Lauren Daigle self-titled) are dropped. Returns the full, de-duplicated list to publish at once,
     * together with whether this particular run LOST DATA to the network (see [DiscographyRun.degraded]) —
     * which is what makes the cached result eligible for a later background repair.
     */
    private suspend fun buildCompleteDiscography(
        baseItems: List<YTItem>,
        hideExplicit: Boolean,
        isSinglesSection: Boolean,
        // Overridable ONLY by the background repair path (see maybeRepairDegradedDiscography). The first,
        // on-open run always uses the small defaults — the caps exist for battery/heat, and most catalogs
        // never hit them. A repair run fires at most ONCE per artist section for the whole process, at
        // least 10 minutes after a degraded run, off the critical path (nothing is on screen waiting for
        // it) — exactly the one place "a toda costa" (the owner, ronda 9) is worth spending real budget on.
        baseAlbumCap: Int = 60,
        missingReleaseCap: Int = 80,
    ): DiscographyRun = coroutineScope {
        // Set by [withBudget] whenever one of the time budgets below expires, and by the community-playlist
        // fallback when a release can only be published as a partial slice. It is the ONLY thing that
        // distinguishes "this is everything that exists" from "this is everything the network let us see".
        val degraded = java.util.concurrent.atomic.AtomicBoolean(false)
        // No completion possible at all (unknown artist name) — that is not a network degradation, and the
        // caller discards a result identical to baseItems anyway.
        val artistName = resolveArtistName() ?: return@coroutineScope DiscographyRun(baseItems, degraded = false)
        val norm = iTunesDiscography::normalizeTitle
        // Ronda 9 (dueño): "algunos álbumes se repiten en sencillos y EPs" — el filtro simétrico
        // anterior (isEpOrSingle == isSinglesSection) solo se aplicaba a lo que se completaba desde
        // iTunes, nunca a lo que YouTube Music YA trae nativamente en el shelf de esta sección. Si el
        // propio catálogo de YouTube Music clasifica mal una publicación (un single/EP listado bajo
        // "Álbumes", o viceversa), ese ítem pasaba sin filtro. Se excluye acá también: sigue teniendo
        // su oportunidad real de aparecer en la sección que le corresponde, por sus propios base items
        // O por la completación desde iTunes de ESA sección — nunca desaparece del todo, solo deja de
        // mostrarse en la sección equivocada.
        val baseAlbums = baseItems.filterIsInstance<AlbumItem>().filter { isEpOrSingle(it.title) == isSinglesSection }

        // Row 1221 (fourth review): by his channel id when the hit carries ids ([creditedAlbum]).
        val channels = ArtistChannels.of(artistId)
        fun credited(a: AlbumItem): Boolean = creditedAlbum(a.artists, channels, artistName)
        // titleMatch is now a top-level helper (see above): the community-playlist materialization must
        // apply the SAME title relation as the album search, and a local function is invisible to it.

        // iTunes / Apple Music is the authority on which releases exist AND how many tracks each has. Query
        // several stores in parallel and merge — the US store, the device's local store, and the main
        // Spanish-speaking markets — so a Latin/regional artist's catalog (e.g. Alex Campos) isn't cut
        // short by the US store alone. Each store is one cheap request; only releases that ALSO resolve on
        // YouTube are actually added — row 1221: and only those of an iTunes artist proven to be this one ([provenCatalogue]).
        val stores = listOf("us", systemRegionCode(), "mx", "es", "co", "ar", "cl").distinct()
        // Row 1221: what YouTube Music ITSELF lists as his — this list as YouTube sent it (no album the namesake rule hides, nothing the
        // artist page added from Apple, Spotify or Deezer, no live album of its own shelf) and his page's own shelves ([ArtistHomonyms.
        // proofTitles]). Review: never the drawn shelves ([ArtistHomonyms.evidence]): they hold the stores' additions and «Aparece en», so
        // two releases of a namesake added there once «proved» his whole catalogue.
        val ownTitles = proofTitlesOf(baseItems, artistId?.let(ArtistHomonyms::proofTitles).orEmpty())
        // Row 1286 (owner: «completar la discografía que se ve en pantalla», whatever screen opened it): Spotify's WHOLE discography and
        // Deezer's, each only from a catalogue proven his ([ArtistViewModel.storeReleases]), read alongside iTunes', bounded as it is.
        val storeRead = artistId?.let { id ->
            // Review: each store under its own bound, inside — a slow one never costs the other's answer.
            async { ArtistViewModel.storeReleases(context, id, artistName, ownTitles) }
        }
        // Row 1288: the store each iTunes release was read from, by its id — what one YouTube Music has no album for is built from.
        val storeOfRelease = java.util.concurrent.ConcurrentHashMap<String, String>()
        val itunesMeta = stores
            // Row 1039 (review): through the session's shared answers, so the artist page's and this list's look ask each store once;
            // review 2: a store another screen is still asking is waited for a bounded time, then left out.
            .map { store ->
                async {
                    store to withTimeoutOrNull(ArtistHomonyms.CATALOGUE_WAIT_MS) { ArtistHomonyms.catalogue(artistName, store, paced = false) }.orEmpty()
                }
            }
            .awaitAll()
            // Review: in the stores' order, not whichever answered first — a release is always built from the same store (its list key).
            .onEach { (store, hits) -> hits.forEach { hit -> hit.collectionId?.let { storeOfRelease.putIfAbsent(it, store) } } }
            .map { it.second }
            .flatten()
            .let { hits -> provenCatalogue(hits, ownTitles, artistName) }
        // Two views of the SAME iTunes track counts, per normalized title (built by the pure, unit-tested
        // helpers at the top of this file — see DiscographyKeysTest):
        //  • expectedTracks = MAX across stores — the fullest known edition. Used ONLY to RANK candidates
        //    ("track count closest to expected wins"), so a deluxe edition still beats a truncated upload.
        //  • floorTracks = smallest MULTI-TRACK edition across stores — the SMALLEST legitimate release.
        //    Used as the ≥60% ACCEPTANCE floor. Using the MAX as the floor rejected a perfectly good
        //    standard edition whenever any single store listed a deluxe/expanded one (12 real tracks vs a
        //    ceil(24*0.6)=15 floor); using a plain MIN let iTunes' 1-track "… - Single" entry (same
        //    normalized key as the album) collapse the floor to 1 and disable the gate entirely.
        val itunesPairs = itunesMeta.map { it.title to it.trackCount }
        val expectedTracks: Map<String, Int> = buildExpectedTracks(itunesPairs)
        val floorTracks: Map<String, Int> = buildFloorTracks(itunesPairs)
        // Norm-titles whose GENUINE iTunes release is itself instrumental — for these we must NOT drop
        // instrumental YouTube candidates (a real instrumental album is not a karaoke duplicate). Matched
        // AFTER normalization, so a parenthesised "(Instrumental)" edition cannot whitelist the studio title.
        val itunesInstrumental: Set<String> = buildInstrumentalTitles(itunesPairs)
        // Row 1222 (third review): the titles iTunes lists as albums — only for those is YouTube's «Single» never the edition.
        val itunesAlbums: Set<String> = buildAlbumTitles(itunesPairs)
        // Row 1286: after iTunes' titles, the stores' — under the name iTunes would give them ([storeCompletionTitle]), never a
        // compilation, nor a title iTunes or the page's additions already have (the same release: [reconKey], editions and years aside).
        // A read cut off by its budget is a degraded run (repaired later); no store answer at all is just no store titles. Review: so is a
        // store that did not answer, or Spotify's pages cut short — never cached as a clean list.
        val storeAnswer = storeRead?.await()
        if (storeAnswer != null && !storeAnswer.complete) degraded.set(true)
        val storeReleases = storeAnswer?.releases.orEmpty().filter { it.release.kind != "COMPILATION" }
        val knownKeys = (itunesMeta.map { it.title } + appleAdditions.map { it.title }).mapTo(HashSet()) { reconKey(it) }
        val storeDated = storeReleases
            .map { storeCompletionTitle(it.release.name, it.release.kind) to (it.release.releaseDate ?: it.release.year?.toString()) }
            .filter { (title, _) -> reconKey(title) !in knownKeys }
        val storeTitles = storeDated.map { it.first }
        Timber.tag(TAG).i("STORE_TITLES releases=%d added=%d", storeReleases.size, storeTitles.distinct().size)
        val itunes = (itunesMeta.map { it.title } + storeTitles).distinct()
        // Ronda 9 (dueño): "que se apegue al orden de las discografías de iTunes y Apple Music" — see
        // buildReleaseDates. Used only at final assembly, below, to ORDER the published list.
        val releaseDateByKey: Map<String, String> = buildReleaseDates(itunesMeta.map { it.title to it.releaseDate } + storeDated)

        // 6 concurrent network calls (album fetches + searches): more can itself trip YouTube throttling,
        // which then times out individual lookups and silently drops real albums. Shared across all phases.
        val semaphore = Semaphore(6)

        // Phase A — quality-gate the BASE albums (bounded, cached). A base album whose probe RETURNED data
        // and then failed the gate is left OUT of `have`, so a truncated/preview "official" upload becomes
        // eligible for re-completion and can be replaced by a full album or community upload. Capped at 60
        // fetches so a huge catalog can't turn this into a long network burst (battery/heat).
        val baseUnique = baseAlbums.distinctBy { it.browseId }
        val probedBase = baseUnique.take(baseAlbumCap)
        if (baseUnique.size > probedBase.size) {
            // No silent caps: say out loud that the rest were NOT probed (they are trusted as present).
            Timber.tag(TAG).i(
                "quality probe cap: probed %d of %d base albums; the remaining %d are trusted as present",
                probedBase.size, baseUnique.size, baseUnique.size - probedBase.size,
            )
            // This IS a degradation, not just a log line: an unprobed base album is trusted as present
            // (countsAsHave), so a truncated one past the cap silently keeps its slot forever unless a
            // later, wider repair run re-probes it. Without this, a large catalog that hits the cap on
            // EVERY open never becomes eligible for maybeRepairDegradedDiscography.
            degraded.set(true)
        }
        // A probe cut off here leaves the album's quality UNKNOWN, which countsAsHave reads as "assume
        // present": a truncated base album then silently keeps its slot and is never re-completed. That is a
        // degraded run, so it is recorded (withBudget) — the budget itself is untouched.
        probedBase.map { a ->
            async { semaphore.withPermit { withBudget(12000L, degraded) { fetchAlbumQuality(a.browseId) } } }
        }.awaitAll()
        // `have` is keyed by reconKey — the SAME key grouping/assembly/merge use below. Keying it by the flat
        // norm (the 0.6.98 asymmetry) let a live edition on the YouTube page ("Lenguaje de Amor (En Vivo)")
        // share the studio album's key, so the STUDIO release counted as already-present and was never
        // searched — neither as an album nor as a community playlist. countsAsHave() additionally treats an
        // unprobed / failed probe as present, so throttling degrades to "no supplementation", not "wrong
        // supplementation" (see countsAsHave). Real duplicates still collapse: identical titles share a key.
        val have = baseAlbums
            .filter { countsAsHave(albumQualityCache[it.browseId], floorTracks[norm(it.title)]) }
            .map { reconKey(it.title) }
            .toSet()
        val reSearchable = baseUnique.size - baseUnique.count {
            countsAsHave(albumQualityCache[it.browseId], floorTracks[norm(it.title)])
        }
        if (reSearchable > 0) {
            Timber.tag(TAG).i(
                "%d base album(s) probed as truncated → eligible for re-completion", reSearchable,
            )
        }

        // Pre-publish audit (ronda 9 cont.): the Ronda-9 comment this replaces claimed "every artist's
        // Singles/EP see-all runs this same completion engine too, so a single no longer needs the Albums
        // screen as its only way to ever be found" — FALSE for an artist whose YouTube Music page has no
        // native Singles/EP SECTION at all (only Albums). `isSinglesSection` (above) is derived from the
        // page TITLE of whichever section the user is inside; if YouTube never shows a "Singles & EPs" /
        // "Sencillos y EPs" shelf for this artist (see `sections` in the artist page — built straight from
        // YouTube's own response, nothing synthesized), no screen with isSinglesSection=true is ever
        // reachable, so filtering iTunes EPs/singles OUT of the Albums completion would drop them with no
        // other screen to complete them on — reintroducing regression 866b4c8 (fila 16,
        // docs/REGRESSION_REGISTRY.md: "singles-heavy catalog, nothing published anywhere"). Losing an
        // artist's entire missing-singles catalog is worse than an occasional duplicate row between two
        // "ver todos" screens (and duplication of NATIVE items across sections is separately handled by the
        // `baseAlbums` filter above, which is safe because it never removes iTunes-sourced content — only a
        // YouTube item already shown correctly in its own native section). So: Albums completes against the
        // WHOLE iTunes catalog again, EPs/singles included, matching the historical fix; only the
        // Singles/EP screen restricts itself to EP/Single (nothing is lost there either way).
        val missingAll = itunes
            // Symmetric with `have`: compare reconKey to reconKey. A live iTunes entry no longer hides the
            // studio release of the same name (and vice versa) — each is looked up on its own.
            .filter { norm(it).isNotBlank() && reconKey(it) !in have }
            .filter { !isSinglesSection || isEpOrSingle(it) }
            // Owner 2026-12-08 («EP repetidos que están donde están todos los álbumes»): when the artist page HAS a Singles & EP
            // shelf, its own «Ver todos» completes the EPs and singles, so the Albums list no longer adds them (row 16 still holds
            // for a page without that shelf: there the Albums list is their only screen).
            .filter { isSinglesSection || singlesShelfIds.isEmpty() || !isEpOrSingle(it) }
            // Also reconKey: a studio and a live edition of the same name are two DIFFERENT releases and both
            // deserve a lookup. A true duplicate (same title twice across stores) still collapses here.
            .distinctBy { reconKey(it) }
        val missing = missingAll.take(missingReleaseCap)
        if (missingAll.size > missing.size) {
            // No silent caps: say how many releases are NOT looked up this run. Counts only: a WARN reaches the log the
            // user shares, where artist names and release titles never go (AGENTS.md rule 4).
            Timber.tag(TAG).w(
                "completion cap: searching %d of %d missing releases; %d NOT looked up this run",
                missing.size, missingAll.size, missingAll.size - missing.size,
            )
            // Same reasoning as the base-album cap above: releases past this cap are simply never looked
            // up this run, which is exactly what a degraded run means, and the only way a later repair
            // (with a wider cap) ever gets scheduled for a backlog this large.
            degraded.set(true)
        }
        Timber.tag(TAG).i(
            "%d base albums, %d already present, %d to look up", baseAlbums.size, have.size, missing.size,
        )

        // Phase B — resolve each missing release on YouTube (album first, else community playlist).
        // Row 1288: the releases whose album and playlist searches ran to their end (none cut off by its budget).
        val answered: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
        val found = missing.map { mt ->
            async {
                semaphore.withPermit {
                  // Bound each lookup so one slow YouTube search can't stall the whole completion.
                  // 12s (was 8s) gives a throttled search enough time to return before being dropped.
                  // THE most damaging degradation: when this budget expires the release is DROPPED from the
                  // discography outright, so withBudget marks the run for a later repair. Note it cannot be
                  // inferred from the null result — a lookup that simply found nothing returns null too.
                  withBudget(12000L, degraded) {
                    val target = norm(mt)
                    // Key every hit by reconKey, like the rest of the pipeline, so a live edition's result
                    // can never be filed under (and claimed by) the studio release of the same name.
                    val key = reconKey(mt)
                    val allowInstrumental = target in itunesInstrumental
                    val albumSearch = YouTube.search("$artistName $mt", YouTube.SearchFilter.FILTER_ALBUM)
                    val matches = albumSearch
                        .getOrNull()?.items?.filterIsInstance<AlbumItem>()
                        ?.filter {
                            credited(it) && titleMatch(it.title, target) &&
                                // Same "liveness" as the release we searched for. `target` is the
                                // marker-FREE normalized title, so without this a search for
                                // "X (En Vivo)" matched the STUDIO album "X": the hit was filed under the
                                // live key, that key was then dropped, Phase D regrouped it by
                                // reconKey(item.title) into the STUDIO group — and since the album search
                                // had "succeeded", the community-playlist fallback below (which does check
                                // liveness) never ran. The live edition stayed missing and the lookup was
                                // wasted. A studio request still matches a studio album: both keys are
                                // marker-free.
                                matchesLiveness(it.title, key) &&
                                // Skip a karaoke/instrumental upload here: reconciliation drops an
                                // instrumental-only completion group (Phase D), so accepting one would
                                // consume this slot and leave the title with NOTHING — no album AND no
                                // community playlist, because the fallback below never got to run.
                                (allowInstrumental || !INSTRUMENTAL.containsMatchIn(it.title))
                        }.orEmpty()
                    // Row 1039: not just the first hit — an edition this session already probed as failing (Lauren Daigle's 8-clip
                    // bundle, filed under the album's own title) is skipped for one that passed or is not known yet; when every hit is
                    // known to fail, the community-playlist fallback below still runs, and the first hit stays the last resort.
                    val album = pickEdition(matches, floorTracks[target], target, target in itunesAlbums) { albumQualityCache[it] }
                    val lastResort = matches.firstOrNull { !singleForAlbum(it, target in itunesAlbums) }?.let { key to (it as YTItem) }
                    if (album != null) {
                        // Quality is gated later during reconciliation (Phase C/D), so a truncated album
                        // hit here can still lose to a full community upload for the same title.
                        key to (album as YTItem)
                    } else {
                        val playlistSearch = YouTube.search("$artistName $mt", YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST)
                        val candidates = playlistSearch
                            .getOrNull()?.items?.filterIsInstance<PlaylistItem>()
                            ?.filter { p ->
                                val t = norm(p.title)
                                (t == target || (target.length >= 4 && (t.contains(target) || target.contains(t)))) &&
                                    // Row 1221 (fourth review): his list by author id or by a whole name in its title — not «Morat».
                                    iad1tya.echo.music.ui.screens.artist.ArtistDiscography.creditsList(
                                        p, channels, artistName,
                                    ) &&
                                    // Same "liveness" as the release we searched for, so a studio upload is
                                    // never filed as the live edition (or the other way round).
                                    matchesLiveness(p.title, key)
                            }
                            .orEmpty()
                            // Owner 2026-12-08 («ya te había pedido que a través de cualquier playlist que tuviera el álbum
                            // lo agregaras»): not only the first list the search brings — the next ones get their chance
                            // when it is not the release.
                            .take(COMMUNITY_CANDIDATES)

                        var picked: Pair<String, YTItem>? = null
                        for (pl in candidates) {
                            // The community playlist is only a DISCOVERY vehicle. Its OWN track list is
                            // whatever the uploader curated — usually just the album's tracks that happened to
                            // land in this playlist, i.e. a partial slice, not the full record. Fetch its
                            // songs ONCE and, when they reference a real YouTube-Music album (SongItem.album.id
                            // — an MPREb… browseId), materialize the COMPLETE album via YouTube.album(id) and
                            // add THAT instead of the partial playlist. Only if there is no album id (or the
                            // album fetch fails) do we fall back to the playlist, still quality-gated so a
                            // truncated/preview upload (the Lauren Daigle problem) is rejected — the floor is
                            // the SMALLEST edition iTunes knows, not the largest (see floorTracks).
                            val plSongs = YouTube.playlist(pl.id).getOrNull()?.songs
                            // OWN inner budget: this is the 4th sequential request of this release's
                            // lookup (album search -> playlist search -> playlist songs -> album). Left
                            // inside the outer 12s window alone, a slow album fetch expired the WHOLE
                            // block, so `withTimeoutOrNull` returned null and the release was dropped —
                            // strictly worse than before, when the playlist fallback below was published.
                            // Bounding it separately means a slow album fetch degrades to that fallback
                            // instead of losing the release ("faltan álbumes", the owner's actual report).
                            val fullAlbum = plSongs?.let {
                                withBudget(4000L, degraded) {
                                    materializeAlbumFromPlaylistSongs(
                                        songs = it,
                                        target = target,
                                        requestedKey = key,
                                        floor = floorTracks[target],
                                        allowInstrumental = allowInstrumental,
                                        credited = { alb -> credited(alb) },
                                    )
                                }
                            }
                            picked = when {
                                // Full album wins — but ONLY if it already passed, inside the materializer,
                                // the same acceptance rules the album-search branch above applies (credit,
                                // title relation, liveness, instrumental) PLUS the completeness floor. It
                                // must be judged there, not left to Phase D: a completion-only group has no
                                // community playlist to fall back to (playlistByKey[key] is null once this
                                // branch returns an album), so Phase D's last-resort `bestAlbum` line would
                                // publish it UNGATED — a 3-track upload for a 13-track release, or even a
                                // zero-track album, exactly what the floor exists to reject.
                                fullAlbum != null -> key to (fullAlbum as YTItem)
                                // Graceful fallback: no album id or the album fetch failed → keep the partial
                                // playlist rather than drop the release entirely, if it clears the floor.
                                //
                                // Deliberately NOT marked as degraded. Landing here is usually DETERMINISTIC
                                // — YouTube genuinely has no album for that release — so a repair run would
                                // reach the exact same fallback and cost ~470 requests for nothing, once per
                                // process, for every artist with a community-only release. The case that IS
                                // recoverable, "the album exists but its fetch timed out", is already flagged
                                // by the inner budget above, so nothing repairable is lost by staying quiet
                                // here. Battery and heat are a standing constraint; a retry that cannot
                                // improve the result is pure cost.
                                // Owner 2026-12-08 («me aparece una playlist que nada que ver»): and only a list of
                                // the artist's own songs — a mix that merely carries the title in its name is not it.
                                plSongs != null && songsLookComplete(plSongs, floorTracks[target]) &&
                                    iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.mostlyArtistSongs(
                                        artistName,
                                        plSongs,
                                        channelIds = channels,
                                        // The release itself is an instrumental / backing-track one («Álbum (Pistas)»): its
                                        // songs are alternative versions by design.
                                        allowAltVersions = allowInstrumental ||
                                            iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.isAltVersion(mt),
                                    ) -> {
                                    key to (pl as YTItem)
                                }
                                else -> null
                            }
                            if (picked != null) break
                        }
                        // Review: only when both searches answered — a failed one (offline, throttled) is no «nothing there».
                        if (albumSearch.isSuccess && playlistSearch.isSuccess) answered.add(key)
                        picked ?: lastResort
                    }
                  }
                }
            }
        }.awaitAll().filterNotNull()

        // KEEP THE KEY. A found album stays paired with the reconKey it was fetched FOR, not with the key of
        // its own title. Dropping the key here and regrouping by reconKey(item.title) below is what let an
        // album materialized for "X (En Vivo)" land in the STUDIO group of "X" — the live edition then had no
        // group at all and stayed missing, the very bug the liveness filters exist to prevent.
        val foundAlbums: List<Pair<String, AlbumItem>> =
            found.mapNotNull { (t, item) -> (item as? AlbumItem)?.let { t to it } }
        val foundPlaylists = found.mapNotNull { (t, item) -> (item as? PlaylistItem)?.let { t to it } }

        // Phase C — quality-gate the found albums too (bounded, cached), so reconciliation can rank them
        // against the base albums by real track count.
        // Same as Phase A: a cut-off probe leaves the found album unranked/ungated, so the group can be
        // reconciled to a worse winner than the data would have allowed → degraded run.
        foundAlbums.map { it.second }.distinctBy { it.browseId }.map { a ->
            async { semaphore.withPermit { withBudget(12000L, degraded) { fetchAlbumQuality(a.browseId) } } }
        }.awaitAll()

        // Phase D — reconcile per normalized title: ONE winner per logical album. Ranking for albums:
        //   passes quality gate > track count closest to iTunes expected > non-instrumental > more tracks.
        val baseBrowseIds = baseAlbums.mapTo(HashSet()) { it.browseId }
        // `floor` gates acceptance (smallest legit edition), `expected` ranks by closeness (fullest edition).
        fun rank(floor: Int?, expected: Int?): Comparator<AlbumItem> = compareBy<AlbumItem>(
            { if (isComplete(albumQualityCache[it.browseId], floor)) 1 else 0 },
            {
                val tc = albumQualityCache[it.browseId]?.songCount ?: 0
                if (expected != null && expected > 0) -abs(tc - expected) else 0
            },
            { if (INSTRUMENTAL.containsMatchIn(it.title)) 0 else 1 },
            { albumQualityCache[it.browseId]?.songCount ?: 0 },
        )

        // Group by reconKey so studio and live/acoustic editions of the same title are SEPARATE groups
        // (each keeps its own winner); iTunes lookups below still use the plain norm. A BASE album is keyed
        // by its own title (it is what the artist page shows); a FOUND album keeps the key it was searched
        // for, so it can never be refiled into another release's group.
        val albumGroups: Map<String, List<AlbumItem>> =
            (baseAlbums.map { reconKey(it.title) to it } + foundAlbums)
                .groupBy({ it.first }, { it.second })
        // Keyed by reconKey (same space as albumGroups / winnerByNorm), so the studio group can only claim a
        // studio community upload and a live group can only claim a live one.
        val playlistByKey: Map<String, PlaylistItem> = foundPlaylists.associate { it.first to it.second }
        val winnerByNorm = LinkedHashMap<String, YTItem>()
        for ((nt, group) in albumGroups) {
            // iTunes expected-count / instrumental lookups key by the PLAIN norm (iTunes has no separate
            // live entry), while the group key `nt` may carry the |live marker. Derived from the KEY, not
            // from group.first().title: the group's members are now filed under the key they were fetched
            // for, so the first member's own title is no longer guaranteed to reproduce it. For a base-keyed
            // group this is identical (plainKey(reconKey(t)) == normalizeTitle(t)).
            val plainNorm = plainKey(nt)
            val expected = expectedTracks[plainNorm]
            val floor = floorTracks[plainNorm]
            val allowInstrumental = plainNorm in itunesInstrumental
            // Drop instrumental/karaoke copies unless iTunes says this release is genuinely instrumental.
            val nonInstr = group.filterNot { !allowInstrumental && INSTRUMENTAL.containsMatchIn(it.title) }
            val hasBase = group.any { it.browseId in baseBrowseIds }
            // Never empty a group that was already visible (had a base album): fall back to the raw group.
            // A completion-only group that is all-instrumental IS dropped (it was never shown → not worse),
            // and Phase B no longer accepts an instrumental album hit, so the community-playlist fallback
            // below still gets its chance for that title instead of the title vanishing entirely.
            val pool = if (nonInstr.isNotEmpty()) nonInstr else if (hasBase) group else emptyList()
            val bestAlbum = pool.maxWithOrNull(rank(floor, expected))
            val bestAlbumComplete = bestAlbum != null && isComplete(albumQualityCache[bestAlbum.browseId], floor)
            val playlist = playlistByKey[nt]
                ?.takeIf { allowInstrumental || !INSTRUMENTAL.containsMatchIn(it.title) }
            val winner: YTItem? = when {
                bestAlbum != null && bestAlbumComplete -> bestAlbum   // a good, full album wins
                playlist != null -> playlist                          // else a full community upload
                bestAlbum != null -> bestAlbum                        // else the best (failing) album as fallback
                else -> null                                          // instrumental-only completion → drop
            }
            if (winner != null) winnerByNorm[nt] = winner
        }
        // Community playlists whose title has NO album group at all (album search found nothing, or the only
        // album hit was a karaoke upload). This is the path that puts "Lenguaje de Amor" back on the screen
        // when YouTube has no proper album for it — exactly the behaviour the owner remembers.
        for ((nt, pl) in playlistByKey) {
            if (nt !in winnerByNorm) {
                // itunesInstrumental holds PLAIN norms, so strip the |live marker before looking it up.
                val allowInstrumental = plainKey(nt) in itunesInstrumental
                if (allowInstrumental || !INSTRUMENTAL.containsMatchIn(pl.title)) winnerByNorm[nt] = pl
            }
        }

        // Assemble preserving the original base order: replace each album with its reconciled winner (first
        // occurrence only → de-dupes base duplicates), keep non-album base items (singles/videos) in place,
        // then append completion winners for titles not present in the base list. `resultKeys[i]` carries
        // the reconKey an album/completion entry was filed under (null for a passthrough non-album item),
        // so the reordering pass below can find its release date without re-deriving it from the item.
        val emitted = HashSet<String>()
        // Also dedupe by ITEM ID, not just by key. Two different keys can legitimately resolve to the SAME
        // YouTube release (e.g. a live request whose only credible candidate is an album already shown under
        // another key), and listing one album twice is a visible bug.
        val emittedIds = HashSet<String>()
        val result = ArrayList<YTItem>()
        val resultKeys = ArrayList<String?>()
        for (item in baseItems) {
            if (item is AlbumItem) {
                if (isEpOrSingle(item.title) != isSinglesSection) {
                    // Misfiled by YouTube Music itself (see baseAlbums above) — never shown in THIS
                    // section, but its id is remembered so a completion result elsewhere can't collide.
                    emittedIds.add(item.id)
                    continue
                }
                val nt = reconKey(item.title)
                // Remember EVERY base album id — including one dropped here as a duplicate key, and one that
                // lost its group to a better candidate — so the completion loop can never re-append a base
                // album under some other key.
                emittedIds.add(item.id)
                if (!emitted.add(nt)) continue
                val winner = winnerByNorm[nt] ?: item // fallback: original base item (never make it empty)
                // Row 1039 (review): a base album that failed the check and lost to a real one (Lauren Daigle's bundle, listed alone):
                // its tile on the artist page and «Más de este artista» opens that one too.
                if (winner is AlbumItem && albumQualityCache[item.browseId]?.basicOk == false && albumQualityCache[winner.browseId]?.basicOk == true) {
                    AlbumEditions.record(item, winner)
                }
                emittedIds.add(winner.id)
                result.add(winner)
                resultKeys.add(nt)
            } else {
                result.add(item)
                resultKeys.add(null)
                emittedIds.add(item.id)
            }
        }
        for ((nt, w) in winnerByNorm) {
            if (emitted.add(nt) && emittedIds.add(w.id)) {
                result.add(w)
                resultKeys.add(nt)
            }
        }
        // Ronda 9 (dueño): "que se apegue al orden de las discografías de iTunes y Apple Music" — reorder
        // ONLY the keyed (album) slots by release date, newest first; a non-album passthrough entry (no
        // key) keeps its original position untouched. An album whose date iTunes never gave us (`?: ""`,
        // the empty string sorts last under descending order) simply falls to the end instead of pretending
        // to know when it came out — the SAME "never invent a decision from insufficient evidence" rule the
        // rest of this file already follows for quality/homonym gating.
        val datedIndices = resultKeys.indices.filter { resultKeys[it] != null }
        val reordered = datedIndices
            .sortedByDescending { idx -> releaseDateByKey[resultKeys[idx]] ?: "" }
            .map { idx -> result[idx] }
        datedIndices.forEachIndexed { i, idx -> result[idx] = reordered[i] }
        val items = if (hideExplicit) result.filterExplicit(true) else result
        if (degraded.get()) {
            Timber.tag(TAG).w(
                "DEGRADED run (a lookup/probe hit its budget, or a release fell back to a partial " +
                    "playlist) → %d items cached as repairable", items.size,
            )
        }
        // Row 1288 (owner, point 16): a release its searches answered with nothing — no album, no list — is built from its songs at the
        // list's end, as it is scrolled ([ArtistReleaseBuilds]): Apple's from the store it was read from, Spotify's and Deezer's by id.
        val builds = missing.filter { reconKey(it) in answered && reconKey(it) !in emitted }.distinctBy { reconKey(it) }.mapNotNull { title ->
            // Review: «X - Single» and «X» share a key — the one of the title's own type is built ([buildHitFor]).
            val apple = buildHitFor(title, itunesMeta.filter { it.collectionId?.let(storeOfRelease::containsKey) == true }, isSinglesSection)
            val appleId = apple?.collectionId
            val store = storeReleases.firstOrNull { storeCompletionTitle(it.release.name, it.release.kind) == title }
            when {
                apple != null && appleId != null -> iad1tya.echo.music.ui.screens.artist.ArtistLists
                    .appleKey(iad1tya.echo.music.ui.screens.artist.ArtistLists.Kind.APPLE_RELEASE, storeOfRelease.getValue(appleId), appleId)
                    ?.let { key ->
                        ArtistReleaseBuilds.Candidate(
                            key, iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.displayTitle(apple.title), artistName,
                            apple.artwork?.replace("100x100bb", "600x600bb"), apple.releaseDate?.take(4)?.toIntOrNull(),
                        )
                    }
                store != null -> ArtistReleaseBuilds.keyOf(store.id, "-")?.let { key ->
                    ArtistReleaseBuilds.Candidate(key, store.release.name, artistName, store.release.artwork, store.release.year)
                }
                else -> null
            }
        }
        Timber.tag(TAG).i("RELEASES_TO_BUILD %d", builds.size)
        DiscographyRun(items, degraded.get(), builds)
    }

    /**
     * Run [block] under [timeoutMs] exactly as `withTimeoutOrNull` does, and RECORD in [degraded] whether the
     * budget expired. The budgets themselves are unchanged — this only observes them.
     *
     * The null result cannot be used for that: `withTimeoutOrNull` collapses "the lookup finished and found
     * nothing" (a stable answer — re-running changes nothing) and "the lookup was CUT OFF" (data lost to a
     * bad network) into the same null. The flag is therefore set from a marker written INSIDE the block,
     * which a timeout can never reach.
     */
    private suspend fun <T> withBudget(
        timeoutMs: Long,
        degraded: java.util.concurrent.atomic.AtomicBoolean,
        block: suspend () -> T,
    ): T? {
        var finished = false
        val value = withTimeoutOrNull(timeoutMs) { block().also { finished = true } }
        if (!finished) degraded.set(true)
        return value
    }

    /**
     * SELF-HEALING of [completedCache]: re-run the completion ONCE, in the background, for an artist section
     * whose cached discography was built on a starved network.
     *
     * Why it exists: a degraded run used to be cached exactly as incomplete as the network made it, and every
     * later open republished it verbatim — no network, no retry, no way to refresh. The discography stayed
     * short for the whole process lifetime ("la discografía SIGUE sin salir completa").
     *
     * What it is NOT: it is not a poller and it does not loop. It is scheduled only by a real user action
     * (opening the section again), never on the FIRST open of an artist, and only when ALL of these hold:
     *  • the cached entry is degraded (a clean entry is never re-run: nothing to heal),
     *  • it was built at least [DEGRADED_REPAIR_MIN_AGE_MS] ago (so the repair does not ride the same bad
     *    connection that produced it), and
     *  • no repair has been started for this section yet in this process ([repairAttempted]).
     *
     * WORST-CASE COST — one repair equals at most ONE more completion run, at WIDER caps than the first open
     * (see [REPAIR_BASE_ALBUM_CAP] / [REPAIR_MISSING_RELEASE_CAP]): ≤7 iTunes store requests + ≤150 base
     * quality probes + ≤250 releases × ≤4 requests each (album search, playlist search, playlist songs,
     * album fetch) + ≤250 found-album probes ≈ 1450 requests, at 6 concurrent (the existing semaphore). In
     * practice far fewer: albumQualityCache / fullAlbumCache are process-wide, so everything the first run
     * already resolved is served from memory. And it can happen AT MOST ONCE per artist section for the
     * entire life of the process — a permanently bad network, or a catalog large enough to hit the FIRST
     * run's smaller cap, costs one extra (wider) run, not one per open.
     *
     * The wider cap matters specifically because [degraded] is now ALSO set when the first run's 60/80 caps
     * themselves truncate the catalog (ronda 9 — "sigo con el problema de las discografías incompletas...
     * a toda costa"), not only on a genuine network stall. Re-running that case at the SAME 60/80 caps would
     * reprocess the identical first slice forever and never make progress; the wider cap here is the one
     * place in the whole pipeline it is safe to spend that much budget, because it is bounded to at most one
     * run, off the critical path, and only after the network has plausibly changed.
     */
    private fun maybeRepairDegradedDiscography(
        cacheKey: String,
        cached: CompletedDiscography,
        baseItems: List<YTItem>,
        hideExplicit: Boolean,
        hideVideoSongs: Boolean,
        isSinglesSection: Boolean,
    ) {
        if (!cached.degraded) return
        val ageMs = SystemClock.elapsedRealtime() - cached.builtAtElapsedMs
        if (ageMs < DEGRADED_REPAIR_MIN_AGE_MS) return
        // Atomic claim: false means another open already started (or finished) this section's one repair.
        if (!repairAttempted.add(cacheKey)) return
        // Off the critical path: the cached list is already on screen (published by the caller before this
        // call), and everything below is network work on Dispatchers.IO.
        viewModelScope.launch(Dispatchers.IO) {
            Timber.tag(TAG).i(
                "repairing degraded discography %s (%d items, built %d s ago)",
                cacheKey, cached.items.size, ageMs / 1000,
            )
            val fresh =
                runCatching {
                    buildCompleteDiscography(
                        baseItems, hideExplicit, isSinglesSection,
                        baseAlbumCap = REPAIR_BASE_ALBUM_CAP,
                        missingReleaseCap = REPAIR_MISSING_RELEASE_CAP,
                    )
                }
                    .onFailure { Timber.tag(TAG).w(it, "repair run for %s failed → keeping the cached list", cacheKey) }
                    .getOrNull() ?: return@launch
            // A run that produced nothing beyond the base list (artist name unresolvable, every lookup empty)
            // is not evidence about anything, and merging it over the cache could only take things away.
            if (fresh.items.isEmpty() || fresh.items == baseItems) {
                Timber.tag(TAG).i("repair run for %s completed nothing → keeping the cached list", cacheKey)
                return@launch
            }
            // MERGE, NEVER REPLACE: a release the first (degraded) run did find survives even if this run missed
            // it, while a release now recovered as a REAL ALBUM takes the stale partial playlist's place.
            // Row 1785: in place — what is shown never moves ([ArtistDiscographyKept.withNew]).
            val healed = ArtistDiscographyKept.withNew(cached.items, fresh.items, ::reconKey)

            // ── MONOTONICITY GATE — the repair may only ever ADD. A worse retry is a complete no-op. ──────
            // A previous fix in this file dropped releases an earlier build had shown; that must not recur,
            // so the merged list is checked against the cached one on all three axes before anything is
            // published or stored:
            //   1. it may not be SHORTER,
            //   2. every RELEASE (reconKey) already on screen must still be there — the id may change only
            //      because a partial playlist was upgraded to its real album, never because it vanished,
            //   3. no album the cache had already resolved may be DISPLACED by a different one: re-deciding
            //      a release is not repairing it, and this run may itself be degraded.
            val healedIds = healed.mapTo(HashSet()) { it.id }
            val cachedIds = cached.items.mapTo(HashSet()) { it.id }
            val healedKeys = healed.mapTo(HashSet()) { reconKey(it.title) }
            val cachedKeys = cached.items.mapTo(HashSet()) { reconKey(it.title) }
            val displacedAlbums = cached.items.filterIsInstance<AlbumItem>().filterNot { it.id in healedIds }
            if (healed.size < cached.items.size || !healedKeys.containsAll(cachedKeys) || displacedAlbums.isNotEmpty()) {
                Timber.tag(TAG).w(
                    "repair for %s was NOT strictly better (%d → %d items, %d release(s) lost, %d album(s) displaced) → discarded",
                    cacheKey, cached.items.size, healed.size, (cachedKeys - healedKeys).size, displacedAlbums.size,
                )
                return@launch
            }

            // Store the healed list with the NEW run's verdict: a repair that came back clean clears the
            // degraded flag, so the entry is never considered for repair again.
            putCapped(
                completedCache,
                cacheKey,
                CompletedDiscography(healed, fresh.degraded, SystemClock.elapsedRealtime(), fresh.builds),
            )
            // Row 1785 (review): and on the phone, so the next cold open shows the healed list.
            // Review m4: a repair that is still degraded spends the kept list's checks (the next is its daily one).
            if (isActive) {
                keepDiscography(
                    cacheKey, healed, fresh.degraded, if (fresh.degraded) ArtistDiscographyKept.MAX_DEGRADED_CHECKS else 0, fresh.builds,
                    hideExplicit, hideVideoSongs,
                )
            }
            if (healedIds == cachedIds) {
                Timber.tag(TAG).i(
                    "repair for %s recovered nothing new (%d items, degraded=%b) → nothing republished",
                    cacheKey, healed.size, fresh.degraded,
                )
                return@launch
            }
            // Re-read the item list HERE, after the network, and merge into it — never into the snapshot
            // taken before the run (same rule loadMore follows): a continuation page may have landed while
            // the repair was in flight, and republishing a stale snapshot would erase it.
            itemsPage.update { current ->
                ItemsPage(
                    items = published(mergeDiscography(healed, current?.items ?: emptyList())),
                    continuation = current?.continuation,
                )
            }
            Timber.tag(TAG).i(
                "repair for %s published: %d → %d items (degraded=%b)",
                cacheKey, cached.items.size, healed.size, fresh.degraded,
            )
        }
    }

    /**
     * A community playlist matched a missing release, but the playlist is only a DISCOVERY vehicle: its own
     * track list is whatever the uploader curated — usually a partial slice of the album. When its [songs]
     * reference a real YouTube-Music album (SongItem.album.id — an MPREb… browseId), materialize the COMPLETE
     * album via [YouTube.album] and return it, so the discography shows the full release instead of the
     * playlist's subset.
     *
     * IT IS AN ACCEPTANCE DECISION, NOT A LOOKUP. Whatever it returns is published by Phase D essentially
     * unchallenged: for a completion-only group there is no competing base album and no community playlist
     * left (this branch consumed it), so Phase D's last-resort `bestAlbum` line emits it even when it fails
     * the gate. Every rule the album-search branch applies must therefore be applied HERE:
     *
     *  • CREDIT — [credited], so a same-titled record by another artist is not adopted.
     *  • TITLE RELATION — [titleMatch] against [target]. Without it the "album most tracks belong to" wins by
     *    majority alone, so a playlist padded with an unrelated compilation ("Colección de Oro") publishes
     *    that compilation as the missing release.
     *  • LIVENESS — [matchesLiveness] against [requestedKey]. A request for "X (En Vivo)" whose tracks point
     *    at the STUDIO album must be REJECTED, not answered with the studio record: the live edition would
     *    stay missing while its slot was spent, which is the exact bug the album branch already fixed.
     *  • INSTRUMENTAL — a karaoke/backing-track upload is not the release (unless iTunes says this release is
     *    genuinely instrumental, [allowInstrumental]).
     *  • COMPLETENESS — the FULL track list must clear [isComplete] against [floor]. A community playlist that
     *    references a 3-track upload of a 13-track album must add NOTHING, exactly as before this feature
     *    existed; and a zero-track album (YouTube.albumSongs ends in `?: emptyList()`, so a parse miss is a
     *    SUCCESS with no songs) is rejected outright.
     *
     * Bounded and deduped: exactly ONE album is chosen and fetched ONCE — the outcome is cached by albumId in
     * [fullAlbumCache], so several releases resolving to the same album, and several tracks of the same album,
     * never trigger more than one fetch. The cache stores the FETCH, not an approval: the rules above are
     * re-applied on every hit, because the same album can be right for one requested release and wrong for
     * another. The fetch also seeds [albumQualityCache] (conclusive results only, see [cacheAlbumQuality])
     * from the FULL track list, so Phase C/D judge the whole album rather than the playlist's partial count
     * and never re-probe it.
     *
     * Returns null whenever the tracks carry no usable album id, the fetch fails, or any rule above rejects
     * the album — the caller then falls back to the partial playlist (itself floor-gated) rather than
     * dropping the release, and the reason is logged.
     */
    private suspend fun materializeAlbumFromPlaylistSongs(
        songs: List<SongItem>,
        target: String,
        requestedKey: String,
        floor: Int?,
        allowInstrumental: Boolean,
        credited: (AlbumItem) -> Boolean,
    ): AlbumItem? {
        val norm = iTunesDiscography::normalizeTitle
        // Dedupe by albumId across the playlist's tracks: pick ONE album, not one per track.
        val albumRefs = songs.mapNotNull { it.album }.filter { it.id.isNotBlank() }
        if (albumRefs.isEmpty()) return null
        val trackCountById = albumRefs.groupingBy { it.id }.eachCount()
        // Insertion order = first-seen track order, so ties break deterministically.
        val nameById = LinkedHashMap<String, String>()
        albumRefs.forEach { if (it.id !in nameById) nameById[it.id] = it.name }

        // Only refs that could plausibly BE the requested release may be considered. Screening on the ref's
        // name (carried by the song metadata, no network) also means an unrelated album is never fetched.
        val candidates = nameById.entries.filter { (_, name) ->
            titleMatch(name, target) &&
                matchesLiveness(name, requestedKey) &&
                (allowInstrumental || !INSTRUMENTAL.containsMatchIn(name))
        }
        if (candidates.isEmpty()) {
            Timber.tag(TAG).i(
                "no track of the community playlist points at a matching album (saw: %s) → keeping the partial playlist",
                nameById.keys.take(5).joinToString(", "),
            )
            return null
        }
        // Among the plausible refs prefer an EXACT normalized title, but inside that preference pick the album
        // MOST of the playlist's tracks belong to. Taking the first exact match instead (the old firstOrNull)
        // let a stray songs[0] override an overwhelming majority: normalizeTitle strips "- Single", so a
        // 1-track "X - Single" ref matched `target` exactly and beat an 11-to-1 majority for the 13-track "X".
        val exact = candidates.filter { norm(it.value) == target }
        val pool = if (exact.isNotEmpty()) exact else candidates
        val albumId = pool.maxByOrNull { trackCountById[it.key] ?: 0 }?.key ?: return null

        val materialized = fullAlbumCache[albumId] ?: run {
            val page = YouTube.album(albumId).getOrElse {
                // A thrown fetch is NOT negative-cached (same rule as fetchAlbumQuality): it is a transport
                // failure, not evidence about the album.
                Timber.tag(TAG).w(
                    it, "community-playlist album fetch failed for %s; falling back to the partial playlist set", albumId,
                )
                return null
            }
            // Conclusive results only — an empty track list must never be published as a verdict.
            MaterializedAlbum(page.album, cacheAlbumQuality(albumId, page.songs))
                .also { m -> putCapped(fullAlbumCache, albumId, m) }
        }

        val album = materialized.album
        val quality = materialized.quality
        if (quality == null) {
            // Fetch succeeded but carried no parseable songs. NEVER publish a zero-track album.
            Timber.tag(TAG).w(
                "materialized album %s came back with no tracks → keeping the partial playlist",
                albumId,
            )
            return null
        }
        // Re-check the fetched album itself: the ref name in the song metadata is not always the album's own
        // title, and on a cache hit these rules were last evaluated for a DIFFERENT requested release.
        if (!credited(album) ||
            !titleMatch(album.title, target) ||
            !matchesLiveness(album.title, requestedKey) ||
            (!allowInstrumental && INSTRUMENTAL.containsMatchIn(album.title))
        ) {
            Timber.tag(TAG).i(
                "materialized album %s is not the requested release → keeping the partial playlist",
                albumId,
            )
            return null
        }
        if (!isComplete(quality, floor)) {
            // The whole point of the floor: a community playlist pointing at a truncated upload must add
            // NOTHING rather than publish a 3-of-13 album as the missing release.
            Timber.tag(TAG).i(
                "materialized album %s has %d track(s), below the floor (%s) → keeping the partial playlist",
                albumId, quality.songCount, floor?.toString() ?: "none",
            )
            return null
        }
        return album
    }

    /** Album quality gate for one [album] against its iTunes [floor] track count. */
    @Suppress("unused")
    private suspend fun isAlbumComplete(album: AlbumItem, floor: Int?): Boolean =
        isComplete(fetchAlbumQuality(album.browseId), floor)

    /**
     * Quality control for a community-uploaded source, evaluated on its already-fetched [songs]: reject it
     * if its tracks look truncated/previews (median track under ~90 s), it has too few tracks, it carries NO
     * real duration metadata at all, or it is clearly shorter than the iTunes [floor] track count (the
     * SMALLEST edition iTunes lists, so a standard edition is not rejected for being shorter than some
     * store's deluxe). Real album tracks average a few minutes, so a source full of 20-60 s clips (or with
     * no durations to verify) is bad.
     *
     * This is the FALLBACK gate only: it decides whether to keep the playlist's partial slice when the full
     * album could not be materialized (see [materializeAlbumFromPlaylistSongs]). It stays strict — the
     * decision is whether to ADD something new, so an unverifiable source is rejected. The caller fetches the
     * playlist once and passes the songs here, so no extra network call is made.
     */
    private fun songsLookComplete(songs: List<SongItem>, floor: Int? = null): Boolean {
        if (songs.size < 2) return false
        val durations = songs.mapNotNull { it.duration }.filter { it > 0 }
        if (durations.isEmpty()) return false // require REAL durations — an unverifiable source is rejected
        val median = durations.sorted()[durations.size / 2]
        if (median < 90) return false
        if (floor != null && floor > 0 && songs.size < ceil(floor * 0.6).toInt()) return false
        return true
    }

    /**
     * Merge the reconciled discography [primary] (the authority) with whatever the user has already scrolled
     * in [secondary], keeping every primary item and appending only secondary items that are NOT already
     * present (by id) and are NOT a duplicate album of a title primary already covers (by normalized title).
     * This keeps live continuation pages while preventing a base duplicate (e.g. an instrumental copy that
     * the fast base publish showed) from creeping back in.
     */
    private fun mergeDiscography(primary: List<YTItem>, secondary: List<YTItem>): List<YTItem> {
        val ids = primary.mapTo(HashSet()) { it.id }
        // Titles primary covers with a REAL ALBUM. The old filter only dropped a secondary item when it
        // was itself an AlbumItem, so once a release was upgraded from "only exposed as a playlist" to the
        // full album, the stale PlaylistItem was not an AlbumItem and survived: the same record showed
        // TWICE — the complete album and, right next to it, the truncated playlist. That is the shape of
        // the owner's report ("la playlist que mete el disco está incompleta"): the incomplete copy was
        // never meant to still be on screen once the album itself had been recovered.
        // A community upload that won its title over a truncated album (Phase D) covers that title too: the truncated
        // album must not come back next to it (owner 2026-12-08, «hasta 4 álbumes repetidos»).
        val albumNorms = primary.filter { it is AlbumItem || it is PlaylistItem }.mapTo(HashSet()) { reconKey(it.title) }
        val extras = secondary.filter { item ->
            item.id !in ids && reconKey(item.title) !in albumNorms
        }
        return primary + extras
    }

    /** «Reintentar» at the end of an artist-page list with rows: every track shown as missing is looked for again, the rows kept. */
    fun retryList() {
        listKey?.let { ArtistListResolver.open(context, it, force = true) }
    }

    private var listShown = false

    /** The screen of an artist-page list is visible (ON_START) or not (ON_STOP, gone): its searches go first only while it is. */
    fun setListShown(shown: Boolean) {
        val key = listKey ?: return
        if (shown == listShown) return
        listShown = shown
        footer?.shown?.value = shown
        ArtistListResolver.setShown(key, shown)
    }

    override fun onCleared() {
        setListShown(false)
        super.onCleared()
    }

    /**
     * Row 1239 (review, rule 7): past YouTube Music's last page, the «Aparece en» list goes on with the stores' records its artist page
     * left unmatched ([ArtistGuestBacklog]) — null for any other list, or when none is left.
     */
    private fun guestMore(): String? =
        ArtistGuestBacklog.MORE.takeIf { guestEntry?.records == true && artistId?.let(ArtistGuestBacklog::hasMore) == true } ?: buildMore()

    // Row 1288: the guest list's releases to build are offered once per opening, when its records' matching is over.
    @Volatile private var guestBuildsOffered = false

    /**
     * Row 1288: the list's releases to build from their songs ([ArtistReleaseBuilds]) — its own releases the completion found nothing for,
     * or, in the «Aparece en» list once its records' backlog is over, the records answered «none». Null when none is left.
     */
    private fun buildMore(): String? {
        val id = artistId ?: return null
        val list = if (guestList) {
            if (guestEntry?.records != true || ArtistGuestBacklog.hasMore(id)) return null
            if (!guestBuildsOffered) {
                guestBuildsOffered = true
                ArtistViewModel.offerGuestBuilds(id)
            }
            ArtistReleaseBuilds.guestList(id)
        } else {
            ArtistReleaseBuilds.ownList(id, browseId + listParams)
        }
        return ArtistReleaseBuilds.MORE.takeIf { ArtistReleaseBuilds.hasMore(list) }
    }

    /** Row 1288: the next releases built ([buildMore]) at the end of the list, as [loadGuestMore] does with the records. */
    private suspend fun loadBuildMore() {
        val id = artistId ?: return
        val list = if (guestList) ArtistReleaseBuilds.guestList(id) else ArtistReleaseBuilds.ownList(id, browseId + listParams)
        val rule = if (guestList) guestRule() else null
        var batches = 0
        while (batches < ArtistGuestBacklog.MAX_EMPTY_BATCHES) {
            val page = ArtistViewModel.nextBuilds(context, id, list, ArtistGuestBacklog.MAX_EMPTY_BATCHES - batches)
            batches += page.batches
            val found = page.found.filter { rule?.admits(it) != false }
            var added = false
            itemsPage.update { current ->
                val before = current?.items.orEmpty()
                val after = distinctReleases(iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.withAdditions(before, found))
                added = after.size > before.size
                val more = page.more && (added || batches < ArtistGuestBacklog.MAX_EMPTY_BATCHES)
                ItemsPage(items = after, continuation = ArtistReleaseBuilds.MORE.takeIf { more })
            }
            if (added || !page.more) return
        }
    }

    /** Row 1239 (review): the next records of the backlog ([guestMore]) at the end of the list, never repeating one it shows. */
    private suspend fun loadGuestMore() {
        val id = artistId ?: return
        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
        // Second review (D3): a page whose finds the list already shows adds nothing — the next one is asked at once. Third review (rule
        // 7): those batches count as finding nothing — at most [ArtistGuestBacklog.MAX_EMPTY_BATCHES] batches with nothing new per call,
        // then the list stops (its next opening goes on).
        val rule = guestRule()
        var batches = 0
        while (batches < ArtistGuestBacklog.MAX_EMPTY_BATCHES) {
            val page = ArtistGuestBacklog.next(id, ArtistGuestBacklog.MAX_EMPTY_BATCHES - batches)
            batches += page.batches
            // Fourth review: never one the page keeps off its guest shelf (one of his own, a collaboration it shows by title).
            val found = page.found.filterNot { hideExplicit && it.explicit }.filter { rule?.admits(it) != false }
            var added = false
            itemsPage.update { current ->
                val before = current?.items.orEmpty()
                val after = distinctReleases(iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.withAdditions(before, found))
                added = after.size > before.size
                val more = page.more && (added || batches < ArtistGuestBacklog.MAX_EMPTY_BATCHES)
                ItemsPage(items = after, continuation = if (more) ArtistGuestBacklog.MORE else buildMore())
            }
            if (added || !page.more) return
        }
    }

    /**
     * Review M3: a list opened with no «Aparece en» «Ver todo» of this process behind it (the player's «Reproduciendo desde» after the app
     * was closed) is the «Aparece en» one when the artist's page — this session's, else the one kept on the disk — has a guest shelf with
     * this very list ([browseId], [params]). Unknown (no page, or its guest shelf is the app's own, with no list): false, as before.
     * Second review (M-c): also when another shelf of the same artist was opened since the restart.
     */
    private suspend fun guestListFromKeptPage(): Boolean {
        val id = artistId ?: return false
        if (ArtistSectionBuffer.guestListOf(id) != null) return false
        if (browseId.startsWith(ArtistSectionBuffer.DISCOGRAPHY_BUFFER_BROWSE_ID)) return false
        val kept = ArtistViewModel.sessionPageOf(id)
            ?: runCatching { iad1tya.echo.music.utils.ArtistPageCache.load(context, id) }.getOrNull()
            ?: return false
        return kept.sections.any { section ->
            val more = section.moreEndpoint
            more != null && iad1tya.echo.music.ui.newui.isArtistGuestSectionTitle(section.title) &&
                ArtistSectionBuffer.GuestList(more.browseId, more.params, emptyList()).isList(browseId, params)
        }
    }

    /** The continuation a [loadMore] request is out for (main thread only). */
    private var loadingContinuation: String? = null

    fun loadMore() {
        // An artist-page list has no next page: it fills in on its own, and reaching its end only asks a paused one to go on.
        if (browseId == ArtistSectionBuffer.PLAYLIST_BUFFER_BROWSE_ID) {
            listKey?.let { ArtistListResolver.open(context, it) }
            return
        }
        viewModelScope.launch {
            // Capture ONLY the continuation token up front. The item LIST must be re-read AFTER the
            // request completes: buildCompleteDiscography publishes the completed discography while this
            // continuation is in flight, and merging into a PRE-NETWORK snapshot silently erased every
            // release the completion had just added. Concretely — 25 items on screen, the user scrolls,
            // the completion lands 12 recovered releases (37 on screen), then the continuation returns and
            // republishes its stale 25 + the new page. The 12 are gone. They survive only in
            // completedCache, so they come back if he leaves and re-enters the artist, and vanish again on
            // the next scroll. Any artist whose grid paginates hits this; it is not a rare race.
            val continuation = itemsPage.value?.continuation ?: return@launch
            // One request per page: the grid's end and the playlist search's fill-up can both ask for the same page, and a late
            // duplicate answer would put the continuation back a page.
            if (continuation == loadingContinuation) return@launch
            loadingContinuation = continuation
            try {
                if (continuation == ArtistGuestBacklog.MORE) {
                    loadGuestMore()
                    return@launch
                }
                if (continuation == ArtistReleaseBuilds.MORE) {
                    loadBuildMore()
                    return@launch
                }
                YouTube
                    .artistItemsContinuation(continuation)
                    .onSuccess { artistItemsContinuationPage ->
                        val hideExplicit = context.dataStore.get(HideExplicitKey, false)
                        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
                        // Filter the NEW page only — what is already published was filtered when it was built,
                        // and re-filtering it here would re-apply the rules to completion results too.
                        val newItems = artistItemsContinuationPage.items
                            .filterExplicit(hideExplicit)
                            .filterVideoSongs(hideVideoSongs)
                            .let { iad1tya.echo.music.utils.UnavailableSongs.playableOnly(it) }
                            .let { published(it, shelf = emptyList()) }
                        itemsPage.update { current ->
                            ItemsPage(
                                // distinctBy keeps the FIRST occurrence, so a completed release already in
                                // `current` wins over a duplicate id arriving in the new page; distinctReleases does the
                                // same for a release the completion found under another id (owner 2026-12-08).
                                items = distinctReleases(((current?.items ?: emptyList()) + newItems).distinctBy { it.id }),
                                continuation = artistItemsContinuationPage.continuation ?: guestMore(),
                            )
                        }
                    }.onFailure {
                        reportException(it)
                    }
            } finally {
                if (loadingContinuation == continuation) loadingContinuation = null
            }
        }
    }
}
