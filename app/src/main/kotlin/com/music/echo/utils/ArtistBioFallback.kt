package iad1tya.echo.music.utils

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.SongItem
import com.music.innertube.pages.ArtistPage
import iad1tya.echo.music.spotify.SpotifyArtistInfo
import iad1tya.echo.music.spotifyimport.SpotifyExactImportPolicy
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLQueryComponent
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.text.Normalizer
import java.util.Locale

/**
 * Owner 2026-12-03: «La información del artista, su biografía, no siempre aparece; me gustaría que eso lo jalara de la web cuando no
 * la encuentre». The artist page's «Acerca de» text when YouTube Music sends none: Wikipedia in the user's language, then English
 * Wikipedia. The parsing and the page choice are pure (JVM-tested); [fetch] makes at most three Wikipedia requests per language, and
 * the artist's name only travels in those requests, never to a log.
 */
object ArtistBioFallback {
    private const val USER_AGENT = "AuraHiRes (https://github.com/hck0n3)"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val client by lazy {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                requestTimeoutMillis = 15_000
                socketTimeoutMillis = 15_000
            }
            expectSuccess = false
        }
    }

    /** [wikidata]: the page's Wikidata item («Q506405»), the same for the artist's page in every edition; null when not read. */
    data class WikiSummary(
        val type: String?,
        val title: String?,
        val description: String?,
        val extract: String?,
        val wikidata: String? = null,
    )

    data class WikiHit(val key: String, val title: String, val description: String?)

    /** Words that say a Wikipedia page is about a music act (English, Spanish, Portuguese, French, German, Italian), accent-free. */
    private val MUSIC_WORDS = Regex(
        "\\b(singer|songwriter|band|musician|rapper|composer|duo|trio|dj|vocalist|guitarist|pianist|orchestra|choir|" +
            "music group|musical group|record producer|worship|gospel|" +
            "cantante|cantautor|cantautora|banda|grupo musical|agrupacion musical|musico|musica cristiana|rapero|rapera|compositor|compositora|" +
            "orquesta|coro|dueto|interprete|alabanza|adoracion|" +
            "cantor|cantora|grupo|" +
            "chanteur|chanteuse|groupe|musicien|musicienne|" +
            "sanger|sangerin|musiker|" +
            "cantautrice|musicista|gruppo)\\b",
    )

    private fun fold(text: String): String =
        Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    /** True when [text] (a Wikipedia short description or intro) is about a singer, band or other music act. */
    fun isMusicText(text: String?): Boolean = !text.isNullOrBlank() && MUSIC_WORDS.containsMatchIn(fold(text))

    /** A short description that names a music genre, not an act (measured 2026-12-09: en «Funky» redirects to «Funk», «Music genre»). */
    private val GENRE_WORDS = Regex(
        "\\b(genero musical|genero de musica|music genre|genre of music|genre musical|estilo musical|subgenero|musikgenre|genere musicale)\\b",
    )

    /** What a disambiguation page says of itself, in its intro (measured: «puede referirse a:») or its short description. */
    private val REFERS_TO = Regex("\\b(may|can|might) (also )?refer to\\b|\\bpuede(n)? (referirse|hacer referencia) a\\b")
    private val DISAMBIGUATION_DESCRIPTION = Regex("desambiguacion|disambiguation")

    /** Owner 2026-12-09 («el Acerca de de algunos artistas sale vacío»): a page that lists other pages is never a bio, whatever its type. */
    fun isDisambiguation(summary: WikiSummary): Boolean =
        summary.type == "disambiguation" ||
            REFERS_TO.containsMatchIn(fold(summary.extract.orEmpty())) ||
            DISAMBIGUATION_DESCRIPTION.containsMatchIn(fold(summary.description.orEmpty()))

    /** YouTube Music sent the artist a bio with something to read (an empty or blank one is none: the web one is looked for). */
    fun hasOwnBio(page: ArtistPage): Boolean =
        page.descriptionRuns?.any { it.text.isNotBlank() } == true || !page.description.isNullOrBlank()

    /**
     * What the artist page itself names besides the artist: its songs' and records' titles (without «(En vivo)»-style brackets) and the
     * artists credited on them — never its similar artists, nor a title too common to tell artists apart ([GENERIC_TITLES]). A Wikipedia
     * page found under a music title or by the search («Lead (banda)») is taken only when it names them ([corroborates]) — measured
     * 2026-12-09: es.wikipedia's «Lead (banda)» is a Japanese hip-hop group, YouTube Music's «Lead» the worship group with Marcos Brunet.
     */
    fun evidenceOf(page: ArtistPage): List<String> {
        val own = fold(page.artist.title.trim())
        val out = LinkedHashSet<String>()
        for (item in page.sections.flatMap { it.items }) {
            when (item) {
                is SongItem -> {
                    out += item.title
                    item.artists.forEach { out += it.name }
                }
                is AlbumItem -> {
                    out += item.title
                    item.artists.orEmpty().forEach { out += it.name }
                }
                else -> Unit
            }
        }
        return out.map { fold(it.replace(BRACKETS, " ").replace(Regex("\\s+"), " ").trim()) }
            .filter { it.length >= EVIDENCE_MIN_CHARS && it != own && it !in GENERIC_TITLES }
            .distinct()
    }

    /** Shorter names and titles («Yo», «Él») are too common in any text to tell one artist from another. */
    private const val EVIDENCE_MIN_CHARS = 4

    private val BRACKETS = Regex("[(\\[][^)\\]]*[)\\]]")

    /** Review fix (row 1043): titles any bio can contain — editions, and the words of so many worship and love songs. Accent-free. */
    private val GENERIC_TITLES = setOf(
        "live", "en vivo", "ao vivo", "intro", "outro", "interlude", "interludio", "remix", "remixes", "acoustic", "acustico",
        "deluxe", "deluxe edition", "instrumental", "version", "radio edit", "remastered", "medley", "demo", "reprise",
        "bonus track", "single", "greatest hits", "grandes exitos", "exitos", "hits", "the best", "lo mejor",
        "amor", "love", "jesus", "jesucristo", "cristo", "christ", "dios", "god", "senor", "lord", "gloria", "glory",
        "aleluya", "hallelujah", "hosanna", "santo", "holy", "gracia", "grace", "gracias", "worship", "adoracion", "alabanza",
        "praise", "faith", "esperanza", "hope", "vida", "life", "libre", "free", "emmanuel", "yahweh", "espiritu santo",
        "holy spirit", "navidad", "christmas", "padre", "father", "rey de reyes", "king of kings",
    )

    /**
     * True when [text] names the artist page's [evidence] as whole words: two of its names or titles, or one distinctive enough alone
     * (at least two words and eight letters: «Marcos Brunet», «Los Vencedores»).
     */
    fun corroborates(text: String?, evidence: List<String>): Boolean {
        val folded = fold(text ?: return false)
        val named = evidence.filter { Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(it) + "(?![\\p{L}\\p{N}])").containsMatchIn(folded) }
        return named.size >= 2 || named.any { it.trim().split(' ').size >= 2 && it.count(Char::isLetter) >= 8 }
    }

    /**
     * Review fix (row 1043): the page Wikipedia answered (its [WikiSummary.title], after a redirect) is the artist's own, a «(cantante)»
     * qualifier aside — «Josh Morales» redirects to his band «Miel San Marcos», not a bio of him. A page without a title is not judged.
     */
    fun isTitleOf(summary: WikiSummary, artistName: String): Boolean {
        val title = summary.title?.replace('_', ' ')?.replace(QUALIFIER, "")?.takeIf { it.isNotBlank() } ?: return true
        return SpotifyExactImportPolicy.matchKey(title) == SpotifyExactImportPolicy.matchKey(artistName)
    }

    /**
     * Review fix (row 1043, rounds 2-3): a page under another name is still the artist's when its intro gives [artistName] as the
     * subject's other name — «also known by his stage names 2Pac», «más conocido por su nombre artístico Funky» — the name right after
     * the alias phrase, or in its short list of other names («stage names Makaveli and 2Pac»), quotes allowed, no other clause between:
     * «también conocido como MSM, es un grupo de los hermanos Josh Morales» does not give «Josh Morales» as the subject's name.
     */
    fun namesAsAlias(extract: String?, artistName: String): Boolean {
        val name = fold(artistName.trim()).takeIf { it.isNotEmpty() } ?: return false
        val text = fold(extract ?: return false)
        return Regex(
            "\\b$ALIAS_PHRASE$ALIAS_QUOTES$ALIAS_OTHER_NAMES(?<![\\p{L}\\p{N}])" + Regex.escape(name) + "(?![\\p{L}\\p{N}])",
        ).containsMatchIn(text)
    }

    /** The phrases that introduce the subject's other names (on [fold]ed text). */
    private const val ALIAS_PHRASE =
        "(?:known (?:professionally |mononymously |simply )?(?:as|by)(?: (?:his|her|their) (?:stage |professional )?names?)?|" +
            "better known (?:as|by)(?: (?:his|her|their) (?:stage )?names?)?|stage names?|also called|nicknamed|pseudonyms?|" +
            "(?:mas |mejor )?conocid[oa]s? (?:artisticamente |profesionalmente )?(?:como|por)(?: (?:su|el) (?:nombre artistico|seudonimo|apodo))?|" +
            "nombre artistico(?: de)?|apodad[oa]|seudonimo(?: de)?)"

    /** Spaces, a colon and quotes (or italics marks) before a name. */
    private const val ALIAS_QUOTES = "[\\s:\"'“”«»‘’*_]*"

    /** At most three other names of up to three words before the artist's, each followed by «,», «and», «y», «or» or «o». */
    private const val ALIAS_OTHER_NAMES =
        "(?:[^\\s,.;:()]+(?: [^\\s,.;:()]+){0,2}[\"'“”«»‘’*_]*(?:, and |, y |, | and | y | or | o )[\\s\"'“”«»‘’*_]*){0,3}"

    /** An intro that says its subject is a group («es un grupo guatemalteco», «is a band», «was a duo»), on [fold]ed text. */
    private val GROUP_INTRO = Regex(
        "\\b(?:es|era|fue|son|eran|is|was|are|were) (?:un|una|a|an) (?:[^\\s.;]+ ){0,3}?" +
            "(?:grupo|banda|duo|dueto|trio|cuarteto|ministerio|coro|orquesta|colectivo|band|group|quartet|ministry|choir|orchestra|" +
            "collective|ensemble)\\b",
    )

    /** Words that make a name a group's, not a person's. */
    private val GROUP_NAME_WORDS = setOf("los", "las", "the", "band", "banda", "grupo", "ministerio", "coro", "worship", "church", "iglesia", "y", "and")

    /** «Josh Morales»: two or three capitalised words, none of a group's ([GROUP_NAME_WORDS]). */
    fun looksLikePerson(artistName: String): Boolean {
        val words = artistName.trim().split(Regex("\\s+"))
        return words.size in 2..3 &&
            words.all { word -> word.first().isUpperCase() && word.all { it.isLetter() || it == '.' || it == '\'' || it == '-' } } &&
            words.none { fold(it) in GROUP_NAME_WORDS }
    }

    /**
     * Review fix (row 1043, round 3): the page Wikipedia answered is [artistName]'s — its own title (a qualifier aside), or another
     * that gives the artist as its subject's other name ([namesAsAlias]: «2Pac» → «Tupac Shakur»), never a group's page for a
     * person's name ([GROUP_INTRO]). The page's evidence does not make another name's page the artist's: «Josh Morales» redirects to
     * «Miel San Marcos», his band, whose intro names him («los tres hermanos Josh, Luis y Sammy Morales») — not his bio.
     */
    fun isAbout(summary: WikiSummary, artistName: String): Boolean {
        if (isTitleOf(summary, artistName)) return true
        val extract = summary.extract ?: return false
        if (!namesAsAlias(extract, artistName)) return false
        return !(looksLikePerson(artistName) && GROUP_INTRO.containsMatchIn(fold(extract)))
    }

    /** A text worth showing as [artistName]'s bio: it has letters and is more than the name itself. */
    fun isReadableBio(text: String?, artistName: String): Boolean {
        val trimmed = text?.trim().orEmpty()
        if (trimmed.none(Char::isLetter)) return false
        return SpotifyExactImportPolicy.matchKey(trimmed) != SpotifyExactImportPolicy.matchKey(artistName)
    }

    /** The Wikipedia language edition for an app language tag («es-419» → «es»); the old ISO codes Java still returns are mapped. */
    fun wikiLanguage(languageTag: String?): String {
        val language = runCatching { Locale.forLanguageTag(languageTag.orEmpty()).language }.getOrNull().orEmpty().lowercase(Locale.ROOT)
        val mapped = when (language) {
            "iw" -> "he"
            "in" -> "id"
            "ji" -> "yi"
            else -> language
        }
        return mapped.takeIf { it.matches(Regex("[a-z]{2,3}")) } ?: "en"
    }

    /** A REST `page/summary` answer; null when it does not parse. */
    fun parseSummary(body: String): WikiSummary? = runCatching {
        val o = json.parseToJsonElement(body) as? JsonObject ?: return@runCatching null
        WikiSummary(o.str("type"), o.str("title"), o.str("description"), o.str("extract"), o.str("wikibase_item"))
    }.getOrNull()

    /** The pages of a REST `search/page` answer; empty when it does not parse. */
    fun parseSearch(body: String): List<WikiHit> = runCatching {
        val pages = (json.parseToJsonElement(body) as? JsonObject)?.get("pages") as? JsonArray ?: return@runCatching emptyList()
        pages.mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val key = o.str("key")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            WikiHit(key = key, title = o.str("title").orEmpty(), description = o.str("description") ?: o.str("excerpt")?.let(::stripTags))
        }
    }.getOrDefault(emptyList())

    /**
     * The intro of [summary] when it is an article (never a disambiguation page) about a music act; null otherwise. The music check is
     * what keeps a same-named politician, place or film out of the artist page.
     */
    fun acceptSummary(summary: WikiSummary?, artistName: String = ""): String? {
        if (summary == null || isDisambiguation(summary)) return null
        val extract = summary.extract?.trim().orEmpty()
        if (extract.isEmpty() || !isReadableBio(extract, artistName)) return null
        if (GENRE_WORDS.containsMatchIn(fold(summary.description.orEmpty()))) return null
        if (!isMusicText(summary.description) && !isMusicText(extract)) return null
        return extract
    }

    /**
     * The pages of an action-API `query` answer (`formatversion=2`, `prop=extracts|description|pageprops`) for [titles], in that order:
     * each title followed through Wikipedia's normalisation and redirects; a missing page is left out. Empty when it does not parse.
     */
    fun parseQueryPages(body: String, titles: List<String>): List<WikiSummary> = runCatching {
        val query = (json.parseToJsonElement(body) as? JsonObject)?.get("query") as? JsonObject ?: return@runCatching emptyList()
        fun moves(key: String): Map<String, String> = (query[key] as? JsonArray).orEmpty().mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val from = o.str("from") ?: return@mapNotNull null
            val to = o.str("to") ?: return@mapNotNull null
            from to to
        }.toMap()
        val normalized = moves("normalized")
        val redirects = moves("redirects")
        val pages = (query["pages"] as? JsonArray).orEmpty().mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            if (o["missing"] != null || o["invalid"] != null) return@mapNotNull null
            val title = o.str("title") ?: return@mapNotNull null
            val props = o["pageprops"] as? JsonObject
            val disambiguation = props?.containsKey("disambiguation") == true
            title to WikiSummary(
                if (disambiguation) "disambiguation" else "standard", title, o.str("description"), o.str("extract"), props?.str("wikibase_item"),
            )
        }.toMap()
        titles.mapNotNull { requested ->
            val title = normalized[requested] ?: requested
            pages[redirects[title] ?: title]
        }
    }.getOrDefault(emptyList())

    /** The first search hit whose title (without a «(cantante)»-style qualifier) is the artist's name and whose description is music. */
    fun pickSearchHit(hits: List<WikiHit>, artistName: String): String? {
        val wanted = SpotifyExactImportPolicy.matchKey(artistName)
        if (wanted.isEmpty()) return null
        return hits.firstOrNull { hit ->
            SpotifyExactImportPolicy.matchKey(hit.title.replace(QUALIFIER, "")) == wanted && isMusicText(hit.description)
        }?.key
    }

    private val QUALIFIER = Regex("\\s*\\([^)]*\\)\\s*$")

    private fun stripTags(text: String): String =
        text.replace(Regex("<[^>]+>"), "")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")

    /**
     * Owner 2026-12-03, round 2: «agrega la información de Spotify del artista cuando no encuentres resultados». Spotify's biography
     * without its HTML: its `<a>` links keep their text (artist and label names), tags and entities go, paragraphs stay. Null when
     * nothing readable is left.
     */
    fun cleanSpotifyBio(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val text = stripTags(raw.replace("\r", ""))
            .lines()
            .joinToString("\n") { it.replace(Regex("[ \\t\\u00A0]+"), " ").trim() }
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
        return text.takeIf { it.any(Char::isLetter) }
    }

    /** Where a fallback bio comes from: the «Acerca de» block names it under the text (attribution, CC BY-SA). */
    enum class Source { WIKIPEDIA, SPOTIFY, APPLE_MUSIC }

    /** [language]: the one [text] is written in (Wikipedia's edition, Apple's page); null when the source does not say (Spotify). */
    @kotlinx.serialization.Serializable
    data class Bio(val text: String, val source: Source, val language: String? = null)

    /**
     * What [fetch] found: [bio] when a source had one. Without one, [failed] tells a request that went unanswered (no network, a 429, a
     * 5xx: ask again on a later visit) from every source answering that it has none (worth remembering for the session). Review fix
     * (row 1043): [incomplete] — a step [resolve] could not take (Apple not answered in time, its page not known): never a final «none».
     */
    data class Outcome(val bio: Bio?, val failed: Boolean, val incomplete: Boolean = false)

    /**
     * What is known of the artist's Apple Music page: its [bio] (in the page's language) and the page's address ([pageUrl]; empty when
     * Apple has no page for the artist; null when it is not known, e.g. a copy kept before it was).
     */
    data class AppleKnown(val bio: Bio?, val pageUrl: String?)

    /** Apple Music bios the artist pages read this session, by artist name ([SpotifyExactImportPolicy.matchKey]); bounded. */
    private val knownAppleBios = BoundedLru<String, Bio>(64)

    /** Review fix: an artist page's Apple bio, for the other places that show the same artist's bio ([fetch] without its own). */
    fun rememberAppleBio(artistName: String, bio: Bio) {
        val key = SpotifyExactImportPolicy.matchKey(artistName)
        if (key.isNotEmpty()) knownAppleBios[key] = bio
    }

    /** The Apple bio an artist page read this session for [artistName] (the TV panel's and the player card's Apple step). */
    fun knownAppleBio(artistName: String): Bio? = knownAppleBios[SpotifyExactImportPolicy.matchKey(artistName.trim())]

    /** A request that got no answer; [fetch] asks Wikipedia nothing more after the first one. */
    private class Unanswered : Exception()

    /**
     * The bio for [artistName]: Wikipedia in [languageTag]'s language, then Apple Music's bio in it ([appleBio], only when Apple's page
     * has it in that language), then English Wikipedia ([InfoSourceOrder.artist]). An unanswered Wikipedia request ends Wikipedia's steps
     * ([Outcome.failed]); an unanswered Apple page only skips its step. Cancellation is passed on; nothing else is thrown.
     */
    suspend fun fetch(
        artistName: String,
        languageTag: String?,
        appleBio: (suspend () -> Bio?)? = null,
        evidence: List<String> = emptyList(),
    ): Outcome {
        val name = artistName.trim()
        if (name.isEmpty()) return Outcome(null, failed = false)
        val language = wikiLanguage(languageTag)
        // Review fix: without its own Apple source (the TV panel, the player's card), the Apple bio an artist page read this session.
        val apple = appleBio ?: { knownAppleBios[SpotifyExactImportPolicy.matchKey(name)] }
        // Owner 2026-12-09 («el Acerca de de algunos artistas sale vacío»): an unanswered Wikipedia request skips Wikipedia's other
        // steps only — the next sources are still asked. A bio found after one is shown but [Outcome.failed] (asked again next visit).
        var unanswered = false
        // Review fix (row 1043, round 2): the app language's page of the artist that names none of the page's evidence (es «Funky
        // (rapero)»), by Wikidata item — shown when a later edition's page of the same item names it (en «Funky (rapper)»).
        val held = HashMap<String, Pair<String, String>>()
        for (step in InfoSourceOrder.artist(language)) {
            when (step) {
                is InfoSourceOrder.Step.Wikipedia -> {
                    if (unanswered) continue
                    try {
                        fromWikipedia(name, step.edition, evidence, held)?.let { found ->
                            val (text, edition) = found.wikidata?.let { held[it] } ?: (found.text to step.edition)
                            return Outcome(Bio(text, Source.WIKIPEDIA, edition), failed = false)
                        }
                    } catch (e: Unanswered) {
                        unanswered = true
                    }
                }
                is InfoSourceOrder.Step.Apple ->
                    apple()?.takeIf { InfoLanguage.same(it.language, step.language) && isReadableBio(it.text, name) }
                        ?.let { return Outcome(it, failed = unanswered) }
            }
        }
        return Outcome(null, failed = unanswered)
    }

    /**
     * Owner 2026-12-09 («el Acerca de de algunos artistas sale vacío»), the whole chain — the artist page's, and (review fix) the TV
     * «Información» panel's and the player's «Acerca del artista» card's, so the three show the same bio: [fetch], then the artist's
     * Spotify biography ([spotify]; null: not answered), then Apple's bio in whatever language its page gave ([apple]; null: not answered
     * in time), else its English page (one more request, only here; measured 2026-12-09: Niko Eme's and Lauren Daigle's Apple bios
     * exist only in English).
     */
    suspend fun resolve(
        artistName: String,
        languageTag: String?,
        evidence: List<String>,
        apple: suspend () -> AppleKnown?,
        spotify: suspend () -> SpotifyArtistInfo.Outcome?,
    ): Outcome {
        val name = artistName.trim()
        if (name.isEmpty()) return Outcome(null, failed = false)
        var outcome = fetch(name, languageTag, appleBio = { apple()?.bio }, evidence = evidence)
        if (outcome.bio != null) return outcome
        val read = spotify()
        cleanSpotifyBio(read?.info?.biography)?.takeIf { isReadableBio(it, name) }
            ?.let { return Outcome(Bio(it, Source.SPOTIFY), failed = outcome.failed) }
        if (read == null || read.failed) outcome = outcome.copy(failed = true)
        return appleStep(name, languageTag, apple(), outcome)
    }

    /**
     * The last step of [resolve], on what is [known] of the artist's Apple page (null: not answered yet — [Outcome.incomplete]):
     * its bio in whatever language, else its English page. Review fix (row 1043, round 2): the artist page takes it again when
     * Apple answers late, over the [before] outcome of the other sources.
     */
    suspend fun appleStep(artistName: String, languageTag: String?, known: AppleKnown?, before: Outcome): Outcome {
        val name = artistName.trim()
        before.bio?.let { return before }
        if (known == null) return before.copy(incomplete = true)
        known.bio?.takeIf { isReadableBio(it.text, name) }?.let { return Outcome(it, failed = before.failed) }
        val url = known.pageUrl ?: return before.copy(incomplete = true)
        if (url.isEmpty() || InfoLanguage.same(languageTag, "en")) return before.copy(incomplete = false)
        val english = AppleMusicArtistPage.bioIn(url, "en-US") ?: return before.copy(failed = true, incomplete = false)
        val text = english.first?.takeIf { isReadableBio(it, name) } ?: return before.copy(incomplete = false)
        return Outcome(Bio(text, Source.APPLE_MUSIC, english.second), failed = before.failed)
    }

    /**
     * The plain title, then (owner 2026-12-09) the edition's music titles in one request — «Funky» is a jazz style on es.wikipedia and
     * redirects to «Funk» on en.wikipedia; «Funky (rapero)» / «Funky (rapper)» is the artist (measured 2026-12-09) — then the search.
     * Review fix (row 1043): the plain title only when Wikipedia does not redirect it to another name ([isTitleOf]); a page under another
     * title (a music title or the search's) only with the page's [evidence], when it names it ([corroborates]).
     */
    private suspend fun fromWikipedia(
        name: String,
        edition: String,
        evidence: List<String>,
        held: MutableMap<String, Pair<String, String>>,
    ): WikiFind? {
        val base = "https://$edition.wikipedia.org"
        summary(base, name)?.takeIf { isAbout(it, name) }?.let { plain ->
            acceptSummary(plain, name)?.let { return WikiFind(it, plain.wikidata) }
        }
        // A page of the artist's name without the evidence is held for a later edition's page of the same item.
        fun take(page: WikiSummary): WikiFind? {
            qualifiedBio(page, name, evidence)?.let { return WikiFind(it, page.wikidata) }
            val wikidata = page.wikidata ?: return null
            if (wikidata !in held) heldBio(page, name)?.let { held[wikidata] = it to edition }
            return null
        }
        if (evidence.isEmpty()) return null
        val titles = InfoSourceOrder.wikipediaArtistTitles(name, edition)
        if (titles.isNotEmpty()) {
            val body = get(
                "$base/w/api.php",
                mapOf(
                    "action" to "query",
                    "format" to "json",
                    "formatversion" to "2",
                    "redirects" to "1",
                    "prop" to "extracts|description|pageprops",
                    "ppprop" to "disambiguation|wikibase_item",
                    "exintro" to "1",
                    "explaintext" to "1",
                    "exlimit" to "max",
                    "titles" to titles.joinToString("|"),
                ),
            )
            body?.let { parseQueryPages(it, titles) }.orEmpty()
                .firstNotNullOfOrNull { page -> take(page) }
                ?.let { return it }
        }
        val hits = get("$base/w/rest.php/v1/search/page", mapOf("q" to name, "limit" to "5"))?.let(::parseSearch).orEmpty()
        val key = pickSearchHit(hits, name) ?: return null
        if (key == name.replace(' ', '_')) return null
        return summary(base, key)?.let { take(it) }
    }

    private class WikiFind(val text: String, val wikidata: String?)

    /**
     * Review fix (row 1043, round 2): a page under a music title that is the artist's by its name alone (its title, or its intro's
     * «más conocido por su nombre artístico Funky»): held, never shown on its own — only when another edition's page of the same
     * Wikidata item names the artist page's evidence.
     */
    internal fun heldBio(page: WikiSummary, name: String): String? =
        acceptSummary(page, name)?.takeIf { isAbout(page, name) }

    /** A page found under another title than the artist's name: its bio only when it is the artist's and names the page's [evidence]. */
    internal fun qualifiedBio(page: WikiSummary, name: String, evidence: List<String>): String? =
        acceptSummary(page, name)?.takeIf {
            isAbout(page, name) && corroborates("${page.description.orEmpty()} $it", evidence)
        }

    private suspend fun summary(base: String, title: String): WikiSummary? =
        get("$base/api/rest_v1/page/summary/${title.replace(' ', '_').encodeURLQueryComponent()}")?.let(::parseSummary)

    /** The body of a 2xx answer; null for any other answer (404: no such page). Throws [Unanswered] on no answer, a 429 or a 5xx. */
    private suspend fun get(url: String, query: Map<String, String> = emptyMap()): String? = try {
        val response = client.get(url) {
            header("User-Agent", USER_AGENT)
            query.forEach { (key, value) -> parameter(key, value) }
        }
        when {
            response.status.value == 429 || response.status.value >= 500 -> throw Unanswered()
            response.status.isSuccess() -> response.bodyAsText()
            else -> null
        }
    } catch (e: Unanswered) {
        throw e
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        throw Unanswered()
    } catch (e: Exception) {
        throw Unanswered()
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}
