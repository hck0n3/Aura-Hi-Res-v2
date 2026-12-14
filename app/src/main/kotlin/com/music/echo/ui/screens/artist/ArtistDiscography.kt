package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.YTItem
import java.text.Normalizer

/**
 * Row 612 (owner 2026-10-31: «las discografías de los artistas no deben tener álbumes repetidos»). YouTube lists the SAME release more than once
 * under different ids (clean and explicit editions, a re-issue under a regional catalogue) and the old `distinctBy { it.id }` only removes
 * the same id. Two albums are the same release when their title (accents, case, punctuation and spacing ignored), year and first artist
 * agree. A deluxe edition has another title, so it is a different release and stays. The first one listed is kept, in its place.
 */
object ArtistDiscography {
    private val MARKS = Regex("\\p{Mn}+")
    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")

    internal fun fold(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(MARKS, "").replace(NOT_WORD, " ").trim()

    internal fun keyOf(album: AlbumItem): String =
        "album|${fold(album.title)}|${album.year ?: 0}|${fold(album.artists?.firstOrNull()?.name.orEmpty())}"

    /**
     * Row 613 (owner 2026-10-31: «faltan muchas canciones del artista en su página, hay que buscarlas aparte»): the songs a search for the artist
     * brings that the page does not list. Only songs credited to THIS artist (a search for «Luis Miguel» also returns songs ABOUT him and covers
     * by others), and never one the page already has, by id or by title + first artist. Order of [found] is kept; at most [limit].
     */
    fun missingSongs(
        listed: List<com.music.innertube.models.SongItem>,
        found: List<com.music.innertube.models.SongItem>,
        artistName: String,
        limit: Int = 60,
        artistIds: Set<String> = emptySet(),
    ): List<com.music.innertube.models.SongItem> {
        val wanted = fold(artistName)
        if (wanted.isEmpty()) return emptyList()
        fun titleKey(s: com.music.innertube.models.SongItem) = fold(s.title) + "|" + fold(s.artists.firstOrNull()?.name.orEmpty())
        val seenIds = listed.mapTo(HashSet()) { it.id }
        val seenTitles = listed.mapTo(HashSet()) { titleKey(it) }
        // Row 1221 (third review): by his channel id when the hit's credit carries ids — the band «KALI» is no song of the rapper Kali.
        return found.filter { song ->
            creditsArtist(song.artists, artistIds, artistName) && seenIds.add(song.id) && seenTitles.add(titleKey(song))
        }.take(limit)
    }

    /**
     * Row 1221 (third review, owner 2026-12-14: «cosas que nada que ver»): [artists] (a song's or video's credit) names THIS artist. When
     * the credit carries channel ids, only by his ([artistIds]: his page's ids) — a namesake shares the name, never the channel. With no
     * id at all (or none of his known: [artistIds] empty), by one credited artist whose whole name is [artistName] (accents, case and
     * punctuation aside; [namedIn]) — never a part of a name («Morat» is not «Mora», «Kali Uchis» is not «Kali»). Pure.
     */
    internal fun creditsArtist(artists: List<com.music.innertube.models.Artist>, artistIds: Set<String>, artistName: String): Boolean {
        if (artistIds.isNotEmpty() && artists.any { !it.id.isNullOrBlank() }) return artists.any { it.id != null && it.id in artistIds }
        return namedIn(artists.map { it.name }, artistName)
    }

    /**
     * Row 1221 (third review): a guest song of a search for «feat. <artist>» credits him — in its credit ([creditsArtist]), or, when its
     * credit carries no channel id, in the «feat.» part of its title by a whole name ([titleCredits]); and it is not his own (he is not
     * its first artist). Pure.
     */
    internal fun guestOf(song: com.music.innertube.models.SongItem, artistIds: Set<String>, artistName: String): Boolean =
        guestCredits(song, artistIds, artistName) && !leads(song.artists, artistIds, artistName)

    /** Row 1221 (third review): he is the first credited artist of [artists] — by id, or by the whole name of an unlinked one. */
    private fun leads(artists: List<com.music.innertube.models.Artist>, artistIds: Set<String>, artistName: String): Boolean {
        val first = artists.firstOrNull() ?: return false
        if (artistIds.isNotEmpty() && artists.any { !it.id.isNullOrBlank() }) return first.id != null && first.id in artistIds
        return namedIn(listOf(first.name), artistName)
    }

    /** Row 1221 (third review): [guestOf] without the «not his own» part — what a guest shelf kept on the phone is filtered again by. */
    internal fun guestCredits(song: com.music.innertube.models.SongItem, artistIds: Set<String>, artistName: String): Boolean {
        val noIds = artistIds.isEmpty() || song.artists.none { !it.id.isNullOrBlank() }
        return creditsArtist(song.artists, artistIds, artistName) || (noIds && titleCredits(song.title, artistName))
    }

    private val TITLE_CREDIT_SPLIT =
        Regex("""\s*(?:,|&|\+|/|\bx\b|\by\b|\band\b|\bwith\b|\bcon\b|\bfeat\.?|\bft\.?|\bfeaturing\b)\s*""", RegexOption.IGNORE_CASE)

    /**
     * Row 1221 (third review): one of [credits] is [artistName] (as [fold]). Fourth review: each credit whole, as YouTube Music gave
     * its artists (it lists them apart) — never split inside one: «Simon & Garfunkel» is not «Simon», «Jesse & Joy» is not «Joy».
     */
    internal fun namedIn(credits: List<String>, artistName: String): Boolean {
        val wanted = fold(artistName)
        if (wanted.isEmpty()) return false
        return credits.any { fold(it) == wanted }
    }

    private val TITLE_CREDIT =
        Regex("""(?:[(\[]\s*(?:feat\.?|ft\.?|featuring|with|con)\s+([^)\]]+)[)\]])|(?:\s(?:feat\.?|ft\.?|featuring)\s+(.+)$)""", RegexOption.IGNORE_CASE)

    /**
     * Row 1221 (third review): the «(feat. …)» / «ft. …» part of [title] names [artistName] as a whole credit ([namedIn]). Fourth
     * review: only this part, plain text with no artist list, is split at its «,», «&», «+», «x», «y», «and», «with», «con».
     */
    internal fun titleCredits(title: String, artistName: String): Boolean =
        TITLE_CREDIT.findAll(title).any { m ->
            val part = m.groupValues[1].ifEmpty { m.groupValues[2] }
            namedIn(listOf(part) + part.split(TITLE_CREDIT_SPLIT), artistName)
        }

    /**
     * Row 1221 (fourth review): a community list a search for his release brought ([list]) is his — its author is him ([creditsArtist]:
     * by his channel id, or by whole name when it carries none), or one part of its title between «-», «–», «—», «|», «•», «:» is his
     * whole name («Mora - La Culpa»; not «Morat - Balas Perdidas»). Pure. Fifth review: also after « by », and each part without what
     * it holds in brackets («La Culpa - Mora (Álbum completo)», «La Culpa by Mora»); never a part of a name («Mora La Culpa» is not
     * read as his: the name would have to be cut out of the title).
     */
    internal fun creditsList(list: PlaylistItem, artistIds: Set<String>, artistName: String): Boolean =
        (list.author?.let { creditsArtist(listOf(it), artistIds, artistName) } == true) ||
            namedIn(list.title.split(LIST_TITLE_SPLIT).map { it.replace(LIST_TITLE_BRACKETS, " ") }, artistName)

    private val LIST_TITLE_SPLIT = Regex("""\s*[|•:]\s*|\s+[-–—]\s+|\s+by\s+""", RegexOption.IGNORE_CASE)

    private val LIST_TITLE_BRACKETS = Regex("""[(\[{][^)\]}]*[)\]}]""")

    /**
     * [items] without the repeated releases; every other kind of item (songs, videos, playlists, artists) is only de-duplicated by id, as
     * before. Row 621: the first version added the SAME key twice for those kinds, so the second add always failed and every one of them
     * was dropped — the artist's videos and songs vanished from the artist pages in beta 12.
     *
     * Row 1039: with [rank], a repeated release keeps the place of the first one listed but shows the edition [rank] scores highest (the
     * first on a tie): Lauren Daigle's 8-clip «Lauren Daigle» bundle and her 23-song «Lauren Daigle» album share title and year.
     * Row 1262 (fifth review, redone): on the same score, the explicit edition of a clean one ([outranks]; row 486).
     */
    fun dedupe(items: List<YTItem>, rank: ((AlbumItem) -> Int)? = null): List<YTItem> = editions(items, rank).first

    /**
     * Row 1039, row 486 (row 1262, fifth review redone): [item] shows in place of [current] — [rank] scores it higher, or the same and it is
     * explicit and [current] is not. One order (the score, then the mark): never a lower score over a higher one.
     */
    private fun outranks(item: AlbumItem, current: AlbumItem, rank: (AlbumItem) -> Int): Boolean =
        compareBy<AlbumItem>(rank, { it.explicit }).compare(item, current) > 0

    /** [dedupe]'s list and, with [rank], the edition it shows for each album it lists, by id. */
    private fun editions(items: List<YTItem>, rank: ((AlbumItem) -> Int)?): Pair<List<YTItem>, Map<String, AlbumItem>> {
        val seenIds = HashSet<String>()
        // An album that names no artist (the artist page lists its own albums so) is the same release as any of that title and year.
        val seenReleases = HashMap<String, HashSet<String>>()
        val keptByRelease = HashMap<String, MutableList<AlbumItem>>()
        val best = HashMap<String, AlbumItem>()
        val intoOf = HashMap<String, AlbumItem>()
        val kept = items.filter { item ->
            if (!seenIds.add(item.id)) return@filter false
            if (item !is AlbumItem) return@filter true
            val artist = fold(item.artists?.firstOrNull()?.name.orEmpty())
            val release = "${fold(item.title)}|${item.year ?: 0}"
            val artists = seenReleases.getOrPut(release) { HashSet() }
            val repeated = artists.isNotEmpty() && (artist.isEmpty() || "" in artists || artist in artists)
            artists.add(artist)
            if (!repeated) {
                keptByRelease.getOrPut(release) { ArrayList() }.add(item)
                intoOf[item.id] = item
            } else if (rank != null) {
                val into = keptByRelease[release]?.firstOrNull { k ->
                    fold(k.artists?.firstOrNull()?.name.orEmpty()).let { it.isEmpty() || artist.isEmpty() || it == artist }
                }
                if (into != null) intoOf[item.id] = into
                if (into != null && outranks(item, best[into.id] ?: into, rank)) best[into.id] = item
            }
            !repeated
        }
        val shown = if (rank == null) emptyMap() else intoOf.mapValues { (_, into) -> best[into.id] ?: into }
        return (if (best.isEmpty()) kept else kept.map { item -> (item as? AlbumItem)?.let { best[it.id] } ?: item }) to shown
    }

    /**
     * Owner 2026-12-08 («en algunos artistas entro a álbumes y veo hasta 4 álbumes repetidos»): an artist's own release list (the «Ver todos»
     * of its albums or singles) without the same release twice. Unlike [dedupe] a release with no year matches one of any year (a list
     * standing in for a release YouTube has no album for carries none, and is the same release as an album of that title); two that both
     * carry a year and differ in it stay apart («Chayanne» 1987 and 1988, self-titled albums), as row 612 keeps them, and a dated album
     * wins over a yearless one of its title wherever it stands. Songs, videos and
     * artists are only de-duplicated by id. The first one listed is kept, in its place.
     *
     * Row 1039: with [rank], two dated albums of one release keep the first one's place but show the edition [rank] scores highest (the
     * first on a tie; row 1262 fifth review, redone: on the same score the explicit one, [outranks]), as [dedupe] does on the page's
     * shelves.
     */
    fun dedupeReleases(items: List<YTItem>, rank: ((AlbumItem) -> Int)? = null): List<YTItem> {
        fun keyOf(item: YTItem): Triple<String, String, Int?>? = when (item) {
            is AlbumItem -> Triple(fold(item.title), fold(item.artists?.firstOrNull()?.name.orEmpty()), item.year)
            // A list's author is whoever uploaded it, not the artist: it matches an album of any artist of that title.
            is PlaylistItem -> Triple(fold(item.title), "", null)
            else -> null
        }?.takeIf { it.first.isNotEmpty() }
        fun sameArtist(a: String, b: String) = a.isEmpty() || b.isEmpty() || a == b
        // The dated releases decide first, wherever a yearless one stands: a list listed before «X» 1987 and «X» 1988 must not take
        // the place of both.
        val dated = HashMap<String, MutableList<Pair<String, Int>>>()
        val seenDatedIds = HashSet<String>()
        val keepDated = HashSet<String>()
        // Row 1039: per title, the id kept for each (artist, year) entry of [dated], and the better edition shown in its place.
        val keptIds = HashMap<String, MutableList<String>>()
        val byId = HashMap<String, AlbumItem>()
        val best = HashMap<String, AlbumItem>()
        for (item in items) {
            val (title, artist, year) = keyOf(item) ?: continue
            if (year == null || !seenDatedIds.add(item.id)) continue
            val kept = dated.getOrPut(title) { ArrayList() }
            val ids = keptIds.getOrPut(title) { ArrayList() }
            val at = kept.indexOfFirst { (a, y) -> y == year && sameArtist(a, artist) }
            if (at < 0) {
                kept.add(artist to year)
                ids.add(item.id)
                keepDated.add(item.id)
                (item as? AlbumItem)?.let { byId[item.id] = it }
            } else if (rank != null && item is AlbumItem) {
                val into = ids[at]
                val current = best[into] ?: byId[into]
                if (current != null && outranks(item, current, rank)) best[into] = item
            }
        }
        val seenIds = HashSet<String>()
        val yearless = HashMap<String, MutableList<String>>()
        val out = items.filter { item ->
            if (!seenIds.add(item.id)) return@filter false
            val (title, artist, year) = keyOf(item) ?: return@filter true
            if (year != null) return@filter item.id in keepDated
            if (dated[title].orEmpty().any { (a, _) -> sameArtist(a, artist) }) return@filter false
            val kept = yearless.getOrPut(title) { ArrayList() }
            if (kept.any { sameArtist(it, artist) }) return@filter false
            kept.add(artist)
            true
        }
        return if (best.isEmpty()) out else out.map { item -> best[item.id] ?: item }
    }

    /**
     * What each shelf of the artist page draws ([shelves]: their items, in the order the page draws them): its [dedupe]d items without
     * those an earlier shelf already shows, by id. A shelf left with nothing keeps its items, so its «Ver todos» stays reachable.
     *
     * Row 1262 (fifth review, redone; row 612): with [rank], an album another shelf also lists shows as the edition that shelf (the first
     * one listing it) shows for it — «Último lanzamiento», pinned from «Álbumes» before any rank, shows the edition «Álbumes» keeps, which
     * then does not draw the same disc a second time. The same album only: no release is ever matched across shelves.
     */
    fun shelves(shelves: List<List<YTItem>>, rank: ((AlbumItem) -> Int)? = null): List<List<YTItem>> {
        val drawn = shelves.map { editions(it, rank) }
        val shown = HashSet<String>()
        return drawn.mapIndexed { index, (own, _) ->
            val items = if (rank == null) {
                own
            } else {
                own.map { item ->
                    val source = drawn.indices.firstOrNull { it != index && item.id in drawn[it].second }
                    source?.let { drawn[it].second[item.id] } ?: item
                }
            }
            items.filter { shown.add(it.id) }.ifEmpty { items }
        }
    }
}
