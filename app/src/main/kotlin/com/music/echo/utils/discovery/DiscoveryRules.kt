package iad1tya.echo.music.utils.discovery

import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * The pure decisions of the discovery shelves (owner 2026-12-03): what the user's genres are, which new releases and categories
 * fit them, which Spotify chart is the user's country, what counts as «the same song» across Apple, Spotify and the feed, which
 * artists are new to the user and how much of a «descubridor» they are. No I/O, no clock: everything is a parameter.
 */
object DiscoveryRules {

    // ── Shared keys ────────────────────────────────────────────────────────────────────────────────────────────────

    private val MARKS = Regex("\\p{Mn}+")
    private val FEAT = Regex("""\s*[(\[]\s*(?:feat|ft|featuring|con|with)\.?\s[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val NON_WORD = Regex("[^\\p{L}\\p{Nd}]+")

    /** Accents, case, punctuation and a «(feat. …)» tail aside. */
    fun fold(text: String): String =
        Normalizer.normalize(text.replace(FEAT, " "), Normalizer.Form.NFD)
            .replace(MARKS, "")
            .lowercase(Locale.ROOT)
            .replace(NON_WORD, " ")
            .trim()

    private val CREDIT_SEPARATOR = Regex("""\s*(?:,|&| x | y |\b(?:featuring|feat|ft)\b\.?)\s*""", RegexOption.IGNORE_CASE)

    /** The lead credited artist: «A & B», «A, B», «A feat. B» and «A x B» all lead with A. */
    fun leadArtist(credited: String): String =
        credited.split(CREDIT_SEPARATOR)
            .firstOrNull { it.isNotBlank() }?.trim() ?: credited.trim()

    /** «The same song» on Inicio: the folded title and the folded lead artist. */
    fun songKey(title: String, artist: String): String = fold(title) + "|" + fold(leadArtist(artist))

    /**
     * Inicio's «sin contenido repetido» rule (registry row 928) for the discovery shelves, whose songs have no YouTube id until
     * tapped: [items] whose [keyOf] is not in [shown] yet, each once, at most [limit]; fewer than [min] = the shelf is hidden (null)
     * and claims nothing, else their keys join [shown] for the shelves below.
     */
    fun <T> claimFresh(items: List<T>?, shown: MutableSet<String>, keyOf: (T) -> String, min: Int, limit: Int = Int.MAX_VALUE): List<T>? {
        if (items.isNullOrEmpty()) return null
        val mine = LinkedHashSet<String>()
        val out = ArrayList<T>()
        for (item in items) {
            if (out.size >= limit) break
            val key = keyOf(item)
            if (key in shown || !mine.add(key)) continue
            out += item
        }
        if (out.size < min) return null
        shown.addAll(mine)
        return out
    }

    // ── The user's genres ─────────────────────────────────────────────────────────────────────────────────────────

    /**
     * The user's top genres: each artist's genre (the phone's `GenreCache`, lowercased name → iTunes genre) weighted by its listening
     * time, at most [limit], heaviest first. Artists without a known genre are skipped (nothing is fetched for this).
     */
    fun topGenres(artistWeights: List<Pair<String, Long>>, genreByArtist: Map<String, String>, limit: Int = 3): List<String> {
        val totals = LinkedHashMap<String, Pair<String, Long>>()
        for ((name, weight) in artistWeights) {
            val genre = genreByArtist[name.lowercase()]?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val key = fold(genre)
            val previous = totals[key]
            totals[key] = (previous?.first ?: genre) to ((previous?.second ?: 0L) + weight.coerceAtLeast(1L))
        }
        return totals.values.sortedByDescending { it.second }.take(limit).map { it.first }
    }

    /**
     * How well a release's iTunes genre fits the user's [topGenres] (heaviest first): 0 for none; the same genre scores most, a
     * genre that shares a word («Latin Urban» and «Latin») a little less, and the user's first genre more than the third.
     */
    fun genreFit(releaseGenre: String?, topGenres: List<String>): Int {
        val release = releaseGenre?.let(::fold)?.takeIf { it.isNotEmpty() } ?: return 0
        val releaseWords = release.split(' ').filter { it.length >= 3 }.toSet()
        var best = 0
        topGenres.forEachIndexed { index, genre ->
            val wanted = fold(genre)
            val rankBonus = (topGenres.size - index)
            val score = when {
                wanted == release -> 10 + rankBonus
                wanted.split(' ').filter { it.length >= 3 }.any { it in releaseWords } -> 5 + rankBonus
                else -> 0
            }
            if (score > best) best = score
        }
        return best
    }

    // ── «Lanzamientos de la semana» ────────────────────────────────────────────────────────────────────────────────

    /** How many days back a release still counts as «this week's». */
    const val NEW_RELEASE_DAYS = 7L

    private val DJ_MIX = Regex("""\(DJ Mix\)""", RegexOption.IGNORE_CASE)

    /**
     * The week's releases ([entries] in Apple's page order) ranked for the user: released in the last [NEW_RELEASE_DAYS] days up to
     * [today] (never a pre-release), no DJ mixes, one per title and artist, those that fit [topGenres] first (Apple's order kept
     * inside each level), at most [limit].
     */
    fun rankNewReleases(
        entries: List<DiscoveryParsers.ItunesEntry>,
        topGenres: List<String>,
        today: LocalDate,
        limit: Int,
    ): List<DiscoveryParsers.ItunesEntry> {
        val from = today.minusDays(NEW_RELEASE_DAYS)
        return entries.asSequence()
            .filter { e -> e.releaseDate != null && !e.releaseDate.isBefore(from) && !e.releaseDate.isAfter(today) }
            .filterNot { DJ_MIX.containsMatchIn(it.title) }
            .distinctBy { songKey(it.title, it.artist) }
            .withIndex()
            .sortedWith(compareByDescending<IndexedValue<DiscoveryParsers.ItunesEntry>> { genreFit(it.value.genre, topGenres) }.thenBy { it.index })
            .map { it.value }
            .take(limit)
            .toList()
    }

    // ── «Lanzamientos por género» (Novedades) ──────────────────────────────────────────────────────────────────────

    /**
     * Apple's genres for Novedades' chips: those that fit the user's [topGenres] ([genreFit]: the same genre first, then one that
     * shares a word; the user's first genre before the third) ahead, the rest in Apple's order. Pure.
     */
    fun orderGenres(genres: List<DiscoveryParsers.AppleGenre>, topGenres: List<String>): List<DiscoveryParsers.AppleGenre> =
        genres.withIndex()
            .sortedWith(compareByDescending<IndexedValue<DiscoveryParsers.AppleGenre>> { genreFit(it.value.title, topGenres) }.thenBy { it.index })
            .map { it.value }

    /** The genre opened first: the best fit of the user's genres; null when none fits (nothing is asked until a chip is tapped). */
    fun preferredGenre(genres: List<DiscoveryParsers.AppleGenre>, topGenres: List<String>): DiscoveryParsers.AppleGenre? =
        orderGenres(genres, topGenres).firstOrNull()?.takeIf { genreFit(it.title, topGenres) > 0 }

    /**
     * Owner 2026-12-04 («en las novedades solo quiero contenido de artista que sigo»): the [items] credited to an artist the user
     * follows ([followed]: [fold]ed names), in their order. Apple's line «A, B & C» / «A feat. B» counts for each of A, B and C,
     * and for every run of them read back with its own separators, so a name that has «&», «,» or « x » itself («Thelma & James»,
     * «Tyler, The Creator», «Lil Nas X») still matches next to other credits. One half of a duo matches too («James»).
     */
    fun <T> byFollowedArtists(items: List<T>, followed: Set<String>, artistOf: (T) -> String): List<T> {
        if (followed.isEmpty()) return emptyList()
        return items.filter { item -> creditsFollowed(artistOf(item), followed) }
    }

    private fun creditsFollowed(credited: String, followed: Set<String>): Boolean {
        val starts = ArrayList<Int>()
        val ends = ArrayList<Int>()
        var start = 0
        for (separator in CREDIT_SEPARATOR.findAll(credited)) {
            starts += start
            ends += separator.range.first
            start = separator.range.last + 1
        }
        starts += start
        ends += credited.length
        for (i in starts.indices) {
            for (j in i until ends.size) {
                val key = fold(credited.substring(starts[i], ends[j]))
                if (key.isNotEmpty() && key in followed) return true
            }
        }
        return false
    }

    // ── Spotify categories ─────────────────────────────────────────────────────────────────────────────────────────

    /**
     * Spotify browse categories that are not music (podcasts, audiobooks and their genres), read from Spotify's own grid on
     * 2026-12-03, plus the «Música» hub itself (its tile would only open the grid again). Category ids are the same in every
     * language; a title with «podcast» / «audiobook» / «audiolibro» / «pódcast» is left out too.
     */
    private val NON_MUSIC_CATEGORY_IDS = setOf(
        "0JQ5DAqbMKFSi39LMRT0Cy", // Música (hub)
        "0JQ5DArNBzkmxXHCqFLx2J", // Pódcasts
        "0JQ5DAqbMKFETqK4t8f1n3", // Audiolibros
        "0JQ5DAqbMKFDr3oFeQnVxq", // El 2026 en pódcasts
        "0JQ5DAqbMKFHVTqbgoF3gD", // 2026 in Audiobooks
        "0JQ5DAqbMKFxWQsECEMiK5", // Podcast New Releases
        "0JQ5DAqbMKFHF46W0MwaAA", // Misterio e intriga
        "0JQ5DAqbMKFGmztXKJ44L2", // Biografías y memorias
        "0JQ5DAqbMKFN0lmhry1LfG", // Ficción y literatura
        "0JQ5DAqbMKFJ4DMqAKdPAs", // Autoayuda y mejora personal
    )
    private val NON_MUSIC_WORDS = listOf("podcast", "audiobook", "audiolibro")

    fun musicCategories(categories: List<DiscoveryParsers.SpotifyCategory>): List<DiscoveryParsers.SpotifyCategory> =
        categories.filter { c -> c.id !in NON_MUSIC_CATEGORY_IDS && NON_MUSIC_WORDS.none { fold(c.title).replace(" ", "").contains(it) } }

    /**
     * iTunes genre words → the Spotify category of that genre (ids read from Spotify's grid on 2026-12-03, the same in every
     * language). Checked in this order, so «Pop Latino» is Latin and «Indie Pop» is Indie before the plain «Pop».
     */
    private val GENRE_CATEGORY: List<Pair<List<String>, String>> = listOf(
        listOf("christian", "gospel", "worship", "cristian") to "0JQ5DAqbMKFy0OenPG51Av",
        listOf("mexican", "mexicana", "regional") to "0JQ5DAqbMKFDTEtSaS4R92",
        listOf("latin", "latino", "latina", "urbano", "reggaeton", "salsa", "tropical", "bachata", "spanish", "espanol") to "0JQ5DAqbMKFxXaXKP7zcDp",
        listOf("k pop", "kpop") to "0JQ5DAqbMKFGvOw3O4nLAf",
        listOf("hip hop", "rap") to "0JQ5DAqbMKFQ00XGBls6ym",
        listOf("r b", "rnb") to "0JQ5DAqbMKFEZPnFQSFB1T",
        listOf("soul") to "0JQ5DAqbMKFIpEuaCnimBj",
        listOf("dance", "electronic", "electronica", "house", "techno") to "0JQ5DAqbMKFHOzuVTgTizF",
        listOf("metal") to "0JQ5DAqbMKFDkd668ypn6O",
        listOf("punk") to "0JQ5DAqbMKFAjfauKLOZiv",
        listOf("alternative", "alternativa") to "0JQ5DAqbMKFFtlLYUHv8bT",
        listOf("indie") to "0JQ5DAqbMKFCWjUTdzaG0e",
        listOf("rock") to "0JQ5DAqbMKFDXXwE9BDJAr",
        listOf("country") to "0JQ5DAqbMKFKLfwjuJMoNC",
        listOf("jazz") to "0JQ5DAqbMKFAJ5xb0fwo9m",
        listOf("blues") to "0JQ5DAqbMKFQiK2EHwyjcU",
        listOf("classical", "clasica") to "0JQ5DAqbMKFPrEiAOxgac3",
        listOf("folk", "singer songwriter", "acoustic") to "0JQ5DAqbMKFy78wprEpAjl",
        listOf("afro") to "0JQ5DAqbMKFNQ0fGp4byGU",
        listOf("reggae", "dancehall", "caribbean") to "0JQ5DAqbMKFObNLOHydSW8",
        listOf("arab", "arabic") to "0JQ5DAqbMKFQ1UFISXj59F",
        listOf("funk", "disco") to "0JQ5DAqbMKFFsW9N8maB6z",
        listOf("ambient", "new age") to "0JQ5DAqbMKFLjmiZRss79w",
        listOf("anime") to "0JQ5DAqbMKFziKOShCi009",
        listOf("pop") to "0JQ5DAqbMKFEC4WFtoNRpw",
    )

    private fun containsWord(folded: String, word: String): Boolean =
        Regex("(^| )" + Regex.escape(word) + "( |$)").containsMatchIn(folded)

    /** The Spotify category id of an iTunes genre; null when none fits. */
    fun categoryIdForGenre(genre: String): String? {
        val folded = fold(genre)
        if (folded.isEmpty()) return null
        return GENRE_CATEGORY.firstOrNull { (words, _) -> words.any { containsWord(folded, it) } }?.second
    }

    /**
     * Owner 2026-12-06 (G1): the Spotify category of a YouTube Music genre / mood page titled [label]: the [grid]'s category of the
     * same name ([fold]ed: «Relajación», «Fiesta»), else the one of its genre words ([categoryIdForGenre]) when the grid has it.
     * Null when none fits (the page shows no Spotify lists).
     */
    fun categoryForPage(label: String, grid: List<DiscoveryParsers.SpotifyCategory>): DiscoveryParsers.SpotifyCategory? {
        val folded = fold(label)
        if (folded.isEmpty()) return null
        grid.firstOrNull { fold(it.title) == folded }?.let { return it }
        val id = categoryIdForGenre(label) ?: return null
        return grid.firstOrNull { it.id == id }
    }

    /** The categories of [topGenres] that the user's grid really has, each once, in the genres' order, at most [limit]. */
    fun categoriesForGenres(
        topGenres: List<String>,
        grid: List<DiscoveryParsers.SpotifyCategory>,
        limit: Int,
    ): List<DiscoveryParsers.SpotifyCategory> {
        val byId = grid.associateBy { it.id }
        return topGenres.mapNotNull { categoryIdForGenre(it)?.let(byId::get) }.distinctBy { it.id }.take(limit)
    }

    /**
     * The editorial playlists of each category, interleaved (one of each in turn) so every genre shows, each playlist once,
     * at most [perCategory] per category and [limit] in all.
     */
    fun interleavePlaylists(
        perCategoryShelves: List<Pair<DiscoveryParsers.SpotifyCategory, List<DiscoveryParsers.SpotifyShelf>>>,
        perCategory: Int,
        limit: Int,
    ): List<Pair<DiscoveryParsers.SpotifyCategory, DiscoveryParsers.SpotifyPlaylistCard>> {
        val queues = perCategoryShelves.map { (category, shelves) ->
            category to shelves.flatMap { it.playlists }.distinctBy { it.id }.take(perCategory).toMutableList()
        }
        val seen = HashSet<String>()
        val out = ArrayList<Pair<DiscoveryParsers.SpotifyCategory, DiscoveryParsers.SpotifyPlaylistCard>>()
        while (out.size < limit && queues.any { it.second.isNotEmpty() }) {
            for ((category, queue) in queues) {
                if (out.size >= limit) break
                while (queue.isNotEmpty()) {
                    val next = queue.removeAt(0)
                    if (seen.add(next.id)) {
                        out += category to next
                        break
                    }
                }
            }
        }
        return out
    }

    // ── Spotify's «Top 50» of the country ──────────────────────────────────────────────────────────────────────────

    /**
     * The «Top 50 - <país>» playlist of Spotify's charts page: the one named after [countryNameEnglish] when the page lists it,
     * else the local «Top 50» of the short «Featured Charts» shelf (Spotify features the visitor's own country there; the long
     * shelves list every country alphabetically and are not used for this). Never the global one. Null when there is none.
     */
    fun localTop50(shelves: List<DiscoveryParsers.SpotifyShelf>, countryNameEnglish: String?): DiscoveryParsers.SpotifyPlaylistCard? {
        val prefix = "top 50 "
        fun isTop50(card: DiscoveryParsers.SpotifyPlaylistCard) = fold(card.title).startsWith(prefix)
        fun isGlobal(card: DiscoveryParsers.SpotifyPlaylistCard) = fold(card.title) == "top 50 global"
        val all = shelves.flatMap { it.playlists }
        countryNameEnglish?.let(::fold)?.takeIf { it.isNotEmpty() }?.let { wanted ->
            all.firstOrNull { isTop50(it) && fold(it.title) == prefix + wanted }?.let { return it }
        }
        val featured = shelves.firstOrNull { shelf -> shelf.playlists.size <= FEATURED_SHELF_MAX && shelf.playlists.any(::isGlobal) }
        return featured?.playlists?.firstOrNull { isTop50(it) && !isGlobal(it) }
    }

    private const val FEATURED_SHELF_MAX = 6

    /**
     * «Lo más escuchado en tu país»: Apple's chart and Spotify's merged — a song in both climbs (the sum of 1/rank), each song
     * once (the first source's spelling kept), at most [limit].
     */
    fun <T> mergeCharts(sources: List<List<T>>, keyOf: (T) -> String, limit: Int): List<T> {
        val score = LinkedHashMap<String, Double>()
        val first = HashMap<String, T>()
        for (source in sources) {
            source.forEachIndexed { index, item ->
                val key = keyOf(item)
                if (key.isBlank() || key == "|") return@forEachIndexed
                score[key] = (score[key] ?: 0.0) + 1.0 / (index + 1)
                first.putIfAbsent(key, item)
            }
        }
        return score.entries.sortedByDescending { it.value }.take(limit).mapNotNull { first[it.key] }
    }

    // ── «Descubre por artistas parecidos» ──────────────────────────────────────────────────────────────────────────

    /**
     * [count] of the first [pool] of [ranked] drawn with [random], the higher one sits the likelier (the weights of Top Picks'
     * `weightedSample`: first of ten weighs 10, last 1), each once, in the order drawn. Pure but for [random].
     */
    fun <T> weightedSample(ranked: List<T>, count: Int, pool: Int, random: Random): List<T> {
        val top = ranked.take(pool)
        val left = top.withIndex().toMutableList()
        val picked = ArrayList<T>()
        while (picked.size < count && left.isNotEmpty()) {
            val weights = left.map { (top.size - it.index).toDouble() }
            var roll = random.nextDouble() * weights.sum()
            val index = weights.indexOfFirst { roll -= it; roll <= 0 }.coerceAtLeast(0)
            picked += left.removeAt(index).value
        }
        return picked
    }

    /**
     * The artists similar to the user's [seeds] (each seed's list in its service's order) that the user does not know yet: not
     * in [knownArtists] (folded names of the library, the history and the follows), each once, one from each seed in turn so no
     * single artist fills the shelf, at most [limit].
     */
    fun <T> newToYou(seeds: List<List<T>>, nameOf: (T) -> String, knownArtists: Set<String>, limit: Int): List<T> {
        val queues = seeds.map { it.toMutableList() }
        val seen = HashSet<String>(knownArtists)
        val out = ArrayList<T>()
        while (out.size < limit && queues.any { it.isNotEmpty() }) {
            for (queue in queues) {
                if (out.size >= limit) break
                while (queue.isNotEmpty()) {
                    val candidate = queue.removeAt(0)
                    val key = fold(nameOf(candidate))
                    if (key.isNotEmpty() && seen.add(key)) {
                        out += candidate
                        break
                    }
                }
            }
        }
        return out
    }

    // ── «Popularidad» ──────────────────────────────────────────────────────────────────────────────────────────────

    /**
     * How much of a «descubridor» the user is, 0-100, from the monthly listeners of their top artists: each artist scores on a
     * log scale between 10 million listeners or more (0, everybody knows them) and 10 thousand or fewer (100), and the score is
     * the average weighted by listening time. Null without any number.
     */
    fun discovererScore(artists: List<Pair<Long, Long>>): Int? {
        val usable = artists.filter { it.first > 0 }
        if (usable.isEmpty()) return null
        val low = ln(POPULAR_FLOOR.toDouble())
        val high = ln(POPULAR_CEILING.toDouble())
        var sum = 0.0
        var weights = 0.0
        for ((listeners, weight) in usable) {
            val x = ((high - ln(listeners.toDouble())) / (high - low)).coerceIn(0.0, 1.0)
            val w = weight.coerceAtLeast(1L).toDouble()
            sum += x * w
            weights += w
        }
        return (sum / weights * 100).roundToInt().coerceIn(0, 100)
    }

    /** At or below this many monthly listeners an artist is «poco conocido» (score 100). */
    const val POPULAR_FLOOR = 10_000L

    /** At or above this many monthly listeners an artist is known by everybody (score 0). */
    const val POPULAR_CEILING = 10_000_000L
}
