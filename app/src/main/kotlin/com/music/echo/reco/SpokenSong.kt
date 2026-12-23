package iad1tya.echo.music.reco

import iad1tya.echo.music.playlistimport.MusicRequestMoods
import iad1tya.echo.music.playlistimport.MusicRequestRegion

/**
 * Row 2192 (owner 2026-12-23: «del cantante que pongo… hasta que él lo decida cambiar», in the car too) — a song or a singer asked for by
 * voice arrives as words, and the search it runs brings many singers. Which result the words name, so the queue starts there and follows
 * that singer. Null when they name neither («salsa cristiana», «música para dormir»): the whole list plays, as before. Pure.
 */
object SpokenSong {
    /** The result the words name, and the singer to follow (one of the song's, not always the first credited). */
    data class Named(val index: Int, val singer: String?)

    private val FILLER = setOf(
        "de", "del", "la", "el", "los", "las", "lo", "un", "una", "y", "por", "para", "con", "en", "a", "al", "que", "me", "mas", "todo", "todos",
        "todas", "pon", "ponme", "pone", "poner", "reproduce", "reproducir", "reproduceme", "toca", "quiero", "quisiera", "escuchar", "oir", "favor",
        "algo", "alguna", "alguno", "cancion", "canciones", "musica", "tema", "temas", "exito", "exitos", "mejor", "mejores", "grandes", "mix",
        "radio", "album", "disco", "discos", "lista", "playlist", "nuevo", "nueva", "nuevas", "nuevos", "ultimo", "ultima", "vivo", "aura",
        "artista", "cantante", "grupo", "banda", "ano", "anos", "decada", "play", "the", "song", "songs", "music", "by", "from", "of", "and", "to",
        "for", "listen", "want", "i", "some", "something", "on", "hits", "best", "greatest", "new", "latest", "live",
        "cuna", "relajacion", "relaxing", "himno", "himnos", "coro", "coros", "antiguo", "antiguos", "antigua", "antiguas", "viejitas", "hymns",
    )
    private val FAITH = Regex("cristian[oa]s?|christian|catolic[oa]s?|evangelic[oa]s?|gospel|adoracion|alabanzas?|worship|praise|secular(es)?")
    /** Words that name nobody when they are all that is said: «música de Colombia», «canciones de Dios». */
    private val THEME: Set<String> by lazy {
        MusicRequestRegion.ALL.flatMap { it.words }.flatMap { it.split(' ') }.toSet() + setOf("dios", "jesus", "cristo", "biblia", "biblicas", "barrio", "iglesia", "god")
    }
    private val WORD = Regex("[^\\p{L}\\p{N}]+")
    private val NOTE = Regex("[(\\[][^)\\]]*[)\\]]")

    private fun words(text: String): List<String> = MusicStyle.fold(text.replace(NOTE, " ")).split(WORD).filter { it.isNotEmpty() }

    /** The words of [query] that can name somebody: not the filler, nor a kind of music, a faith, a moment or a year. */
    private fun naming(query: String): Set<String> {
        var left = " ${words(MusicStyle.withoutStyles(query)).joinToString(" ")} "
        MusicRequestMoods.momentPhrases.forEach { left = left.replace(" $it ", " ") }
        return left.split(' ').filterTo(LinkedHashSet()) { w ->
            w.isNotEmpty() && w !in FILLER && !FAITH.matches(w) && !w.all(Char::isDigit) && !MusicRequestMoods.isMomentWord(w)
        }
    }

    /** The one of [songs] that [query] names; [titleOf] and [singersOf] read a song. */
    fun <T> find(query: String, songs: List<T>, titleOf: (T) -> String, singersOf: (T) -> List<String>): Named? {
        val asked = words(query)
        val core = naming(query)
        if (core.isEmpty() || THEME.containsAll(core)) return null
        fun said(name: String): Set<String>? {
            val own = words(name).toSet()
            val essential = own - FILLER
            return own.takeIf {
                (essential.isNotEmpty() && asked.containsAll(essential) && essential.any { it in core }) ||
                    // «Papo Rivera» for «José "Papo" Rivera».
                    (core.size >= 2 && own.containsAll(core)) ||
                    // «Banda MS» for «Banda MS de Sergio Lizárraga»: the name's first words said as they are, one of them its own.
                    (own.containsAll(core) && words(name).let { all ->
                        (2..all.size).any { n -> all.take(n).any { it in core } && asked.windowed(n).any { it == all.take(n) } }
                    })
            }
        }

        class Row(val index: Int, val title: List<String>, val singers: List<Pair<String, Set<String>?>>) {
            val titleSaid = title.isNotEmpty() && asked.containsAll(title)
            val named = singers.filter { it.second != null }
            val leads = singers.firstOrNull()?.second != null
        }
        val rows = songs.mapIndexed { i, s -> Row(i, words(titleOf(s)), singersOf(s).map { it to said(it) }) }

        // A song and its singer: the longest title said («Amor Eterno» before «Amor»), theirs before one they are a guest in.
        rows.filter { r -> r.titleSaid && r.named.any { (_, own) -> (r.title.toSet() - own.orEmpty() - FILLER).isNotEmpty() } }
            .sortedWith(compareByDescending<Row> { it.title.size }.thenByDescending { it.leads })
            .firstOrNull()?.let { return Named(it.index, it.named.first().first) }

        // Everything said names one singer, or exactly one song: whichever the search put first.
        fun covers(own: Set<String>?) = own != null && (core - own).isEmpty()
        val singer = rows.firstOrNull { covers(it.singers.firstOrNull()?.second) }
        val title = rows.firstOrNull { r -> r.titleSaid && core.all { it in r.title } }
        listOfNotNull(singer, title).minByOrNull { it.index }?.let { return Named(it.index, it.singers.firstOrNull()?.first) }
        rows.firstOrNull { r -> r.named.any { covers(it.second) } }?.let { r -> return Named(r.index, r.named.first { covers(it.second) }.first) }

        // Several singers («Alex Zurdo y Redimi2»): the song they share, else the one said first.
        val everyone = rows.flatMap { r -> r.named.flatMap { it.second.orEmpty() } }.toSet()
        if ((core - everyone).isNotEmpty()) return null
        fun place(own: Set<String>?) = asked.indexOfFirst { it in core && it in own.orEmpty() }
        rows.firstOrNull { r -> (core - r.named.flatMap { it.second.orEmpty() }.toSet()).isEmpty() }
            ?.let { r -> return Named(r.index, r.named.minByOrNull { place(it.second) }?.first) }
        return rows.filter { it.leads }.minByOrNull { place(it.singers.first().second) }?.let { Named(it.index, it.singers.first().first) }
    }

    /** [songs] as a queue that starts on [start] and goes on only with [singer]'s, to go on with after the ones that land. */
    fun <T> queueFrom(start: Int, singer: String?, songs: List<T>, singersOf: (T) -> List<String>): List<T> {
        val key = singer?.let { MusicStyle.fold(it).trim() }
        return listOf(songs[start]) + songs.filterIndexed { i, s -> i != start && key != null && singersOf(s).any { MusicStyle.fold(it).trim() == key } }
    }
}
