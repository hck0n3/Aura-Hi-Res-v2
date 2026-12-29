package iad1tya.echo.music.playlistimport

import com.music.innertube.YouTube
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.reco.MusicStyle
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.text.Normalizer

/**
 * Row 2354 — a request that is a song's own name and who sings it («Despacito de Luis Fonsi»): which song found is that very one,
 * and not a cover, another version or something else of the artist's. Mirror of `request/named.rs` of Aura for PC.
 */
object MusicRequestNamed {
    /** Said around a name, and never missed in the song found. */
    private val AROUND = setOf(
        "cancion", "tema", "rola", "oficial", "official", "original", "audio", "video", "letra", "llamada", "llamado", "titulada",
        "cantante", "artista", "grupo", "song", "con", "por", "by", "ft", "feat", "featuring", "x", "e",
    )

    /** What a song is called in a request, not its name. */
    private val LABELS = setOf("cancion", "tema", "rola", "oficial", "official", "llamada", "titulada", "song")

    /** In the name of who sings other people's songs. */
    private val BORROWED = setOf(
        "tribute", "tributo", "cover", "covers", "karaoke", "homenaje", "originally", "famous", "instrumental", "lullaby",
    )

    /** Another recording of the song, besides the version words. */
    private val TAKES = setOf("take", "outtake", "rehearsal", "ensayo", "session", "sessions", "sesion", "sesiones")

    /** The same recording, only sounding better. */
    private val REMASTERS = setOf("remaster", "remastered", "remasterizado", "remasterizada")

    /** Several songs are asked for, unless the title has the word. */
    private val SEVERAL = setOf(
        "canciones", "musica", "temas", "rolas", "exitos", "mejores", "playlist", "lista", "songs", "music", "hits", "discografia",
        "album", "disco",
    )
    private val COLLECTION = setOf("mejor", "mejores", "musica", "canciones", "temas", "mix")
    private val ARTICLES = setOf("la", "el", "los", "las", "lo", "the", "un", "una")
    private val JOINING = setOf("de", "del", "by")

    /** Longer than any title with its singers. */
    private const val MAX_WORDS = 14

    /** How long a dictated request waits for its names to be looked up. */
    private const val HEARD_WAIT_MS = 2_500L

    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")

    private fun folded(text: String): List<String> =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
            .split(NOT_WORD).filter { it.isNotEmpty() }

    private fun isJoint(word: String) = word in MusicRequestQuery.CONNECTOR_WORDS

    private fun askedWords(request: String): List<String> = folded(MusicRequestQuery.withoutLeadIn(request))

    private fun needed(asked: List<String>): List<String> = asked.filter { !isJoint(it) && it !in AROUND }

    /**
     * What to have YouTube complete to find the song: the names without what joins them, since it completes «despacito luis fonsi»
     * to that song and «despacito de luis fonsi» to another of his, and then the title alone. Empty when the request is too short or
     * too long to name a song and a singer.
     */
    fun lookups(request: String): List<String> {
        val asked = askedWords(request)
        if (asked.size !in 2..MAX_WORDS || needed(asked).size < 2) return emptyList()
        // «La canción X», but «La Bachata».
        val bare = asked.dropWhile { it in ARTICLES }
        val said = (if (bare.firstOrNull() in LABELS) bare else asked).filter { it !in LABELS }
        val names = said.filter { it !in JOINING }.joinToString(" ")
        val title = said.take(said.indexOfLast { it in JOINING }.coerceAtLeast(0)).joinToString(" ")
        return listOf(names, title).filter { it.isNotEmpty() }
    }

    /** How far a word heard or typed is from the one written: none, only its spelling, or its sound too. */
    private enum class Off { NO, SPELLING, SOUND }

    private fun compare(said: String, written: String): Off? {
        if (said == written) return Off.NO
        val n = minOf(said.length, written.length)
        if (n < 4 || said.any { it.isDigit() }) return null
        val a = MusicRequestSpelling.key(said)
        val b = MusicRequestSpelling.key(written)
        if (a == b) return Off.SPELLING
        return Off.SOUND.takeIf { distance(a, b) <= if (n < 7) 1 else 2 }
    }

    private fun distance(a: String, b: String): Int {
        val row = IntArray(b.length + 1) { it }
        a.forEachIndexed { i, x ->
            var corner = row[0]
            row[0] = i + 1
            b.forEachIndexed { j, y ->
                val change = corner + if (x != y) 1 else 0
                corner = row[j + 1]
                row[j + 1] = minOf(change, corner + 1, row[j] + 1)
            }
        }
        return row[b.length]
    }

    private fun closest(said: String, written: List<String>): Off? = written.mapNotNull { compare(said, it) }.minOrNull()

    /** «salsa», «lo mejor», «éxitos»: with an artist they ask for his music, though he may have a song with that name. */
    private fun isNoTitle(base: List<String>): Boolean {
        val content = base.filter { !isJoint(it) }
        // «Lento» by Julieta Venegas is a song; «lento» and «suave» together are a mood.
        fun empty(word: String) = word in MusicRequestQuery.FILLER_WORDS ||
            (content.size > 1 && word in MusicRequestQuery.SOFT_WORDS) ||
            word in MusicRequestQuery.NAME_LEAD_WORDS || word in AROUND || word in COLLECTION
        return when {
            // «La La La» is one; «lo mejor» is not.
            content.isEmpty() -> base.size < 2 || base.any(::empty)
            base.size == 1 -> empty(base[0]) || MusicStyle.namesAStyle(base[0])
            else -> base.size < 3 && content.all(::empty)
        }
    }

    /** Not the recording asked for: a version nobody asked for, or not the version that was. */
    private fun anotherVersion(asked: List<String>, title: String): Boolean {
        fun version(word: String) = (word in AiPlaylistGenerator.VERSION_WORDS && word !in REMASTERS) || word in TAKES
        return folded(title).any(::version) != asked.any(::version)
    }

    /** How well [song] is the one asked for; null when something asked is not in it, or its title says something not asked. */
    private fun score(asked: List<String>, names: List<String>, several: List<String>, song: SongItem, exactly: Boolean): Double? {
        val title = folded(song.title)
        if (several.any { it !in title }) return null
        val base = folded(AiPlaylistGenerator.baseTitleKey(song.title))
        if (base.isEmpty() || isNoTitle(base)) return null
        fun said(word: String) = asked.any { compare(it, word) != null }
        val onlyJoints = base.all(::isJoint)
        if (!base.all { (isJoint(it) && !onlyJoints) || said(it) }) return null
        val artists = song.artists.map { folded(it.name) }
        val credits = artists.flatten()
        var spelling = 0
        var sound = 0
        var byArtist = false
        for (word in names) {
            val inTitle = closest(word, title)
            val inCredits = closest(word, credits)
            if (inCredits != null && inTitle == null) byArtist = true
            when (listOfNotNull(inTitle, inCredits).minOrNull() ?: return null) {
                Off.NO -> Unit
                Off.SPELLING -> spelling++
                Off.SOUND -> sound++
            }
        }
        if (!byArtist || (exactly && spelling + sound > 0) || sound * 2 > names.size) return null
        val another = anotherVersion(asked, song.title)
        if (credits.any { it in BORROWED && !said(it) } || (exactly && another)) return null
        fun whole(artist: List<String>) = artist.isNotEmpty() && artist.all { isJoint(it) || said(it) }
        val remaster = title.any { it in REMASTERS }
        val extra = title.count { word ->
            !isJoint(word) && !(remaster && (word in REMASTERS || word.all { it in '0'..'9' })) && !said(word)
        }
        var score = 10.0 - sound - 0.5 * spelling - 0.5 * minOf(extra, 4)
        if (artists.none(::whole)) score -= 1.0 else if (whole(artists.first())) score += 0.4
        if (another) score -= 5.0
        return score
    }

    /** The song the request names with its singer. [exactly]: the one asked for and written as it is, not only alike or another version. */
    fun find(request: String, songs: List<SongItem>, exactly: Boolean): SongItem? {
        val asked = askedWords(request)
        val names = needed(asked)
        if (names.size !in 2..MAX_WORDS) return null
        val several = folded(request).filter { it in SEVERAL }
        // The order they were found in settles the rest: the best known comes first.
        return songs.mapIndexedNotNull { i, song -> score(asked, names, several, song, exactly)?.let { song to it - i * 0.01 } }
            .maxByOrNull { it.second }?.first
    }

    /** Whether a suggestion has every word typed; the last may be only begun. */
    fun covers(typed: String, item: YTItem): Boolean {
        val words = folded(typed)
        val written = folded("${item.title} ${(item as? SongItem)?.artists.orEmpty().joinToString(" ") { it.name }}")
        return words.isNotEmpty() && words.withIndex().all { (i, word) ->
            isJoint(word) || written.any { if (i == words.lastIndex) it.startsWith(word) else it == word }
        }
    }

    /** What is suggested for [typed]: the song it names first, then what has every word typed, then the rest of [found]. */
    suspend fun suggestions(typed: String, found: List<YTItem>): List<YTItem> {
        var items = found
        if (items.none { covers(typed, it) }) {
            val better = lookups(typed).firstOrNull()?.let { completed(it) }.orEmpty().filter { covers(typed, it) }
            items = (better + items).distinctBy { it.id }
        }
        val named = find(typed, items.filterIsInstance<SongItem>(), exactly = true)
        return items.sortedBy { if (it === named) 0 else if (covers(typed, it)) 1 else 2 }
    }

    private suspend fun completed(words: String): List<YTItem> = YouTube.searchSuggestions(words).getOrNull()?.recommendedItems.orEmpty()

    private suspend fun completedAll(lookups: List<String>): List<YTItem> =
        coroutineScope { lookups.map { async { completed(it) } }.awaitAll() }.flatten()

    /**
     * The song [request] names, among [found] (the search of its words) or else among what YouTube completes its names to: it knows
     * the official one by heart, also misspelt or misheard, and answers when a search does not.
     */
    suspend fun lookUp(request: String, found: List<SongItem>): SongItem? {
        find(request, found, exactly = true)?.let { return it }
        val lookups = lookups(request)
        val names = lookups.firstOrNull() ?: return null
        if (MusicRequestArtist.confirm(names, found.map { it.artists.firstOrNull()?.name }) != null) return null
        val all = completedAll(lookups).filterIsInstance<SongItem>() + found
        return find(request, all, exactly = true) ?: find(request, all, exactly = false)
    }

    /**
     * What was dictated, with the song or the artist it names written as YouTube has it: the recognizer writes names by ear. As it
     * was heard when nothing sounds like it, or no answer comes in time.
     */
    suspend fun heard(text: String): String =
        withTimeoutOrNull(HEARD_WAIT_MS) { corrected(text, completedAll(lookups(text))) } ?: text

    /** [heard] among [found]; null: it is fine as it was heard. */
    fun corrected(text: String, found: List<YTItem>): String? {
        val songs = found.filterIsInstance<SongItem>()
        if (find(text, songs, exactly = true) != null) return null
        val asked = askedWords(text)
        find(text, songs, exactly = false)?.let { song ->
            if (anotherVersion(asked, song.title)) return null
            return song.artists.firstOrNull()?.let { "${song.title} de ${it.name}" } ?: song.title
        }
        val bare = asked.dropWhile { it in ARTICLES }
        val artist = found.filterIsInstance<ArtistItem>().firstOrNull { card ->
            val name = folded(card.title).dropWhile { it in ARTICLES }
            bare.size > 1 && bare.size == name.size && bare.zip(name).all { (a, b) -> compare(a, b) != null }
        }?.title
        return artist?.takeIf { folded(it) != asked }
    }
}
