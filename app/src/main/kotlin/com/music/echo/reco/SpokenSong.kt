package iad1tya.echo.music.reco

/**
 * Row 2192 (owner 2026-12-23: «del cantante que pongo… hasta que él lo decida cambiar», in the car too) — a song or a singer asked for by
 * voice arrives as words, and the search it runs brings many singers. Which result the words name, so the queue starts there and follows
 * that singer. Null when they name neither («salsa cristiana», «música para correr»): the whole list plays, as before. Pure.
 */
object SpokenSong {
    private val FILLER = setOf(
        "de", "del", "la", "el", "los", "las", "un", "una", "y", "por", "con", "pon", "ponme", "pone", "poner", "reproduce", "reproducir", "toca",
        "cancion", "canciones", "musica", "tema", "temas", "exitos", "en", "aura", "play", "the", "a", "song", "songs", "music", "by", "from",
        "some", "on", "hits", "artista", "cantante", "grupo", "banda",
    )
    private val WORD = Regex("[^\\p{L}\\p{N}]+")
    private val NOTE = Regex("[(\\[][^)\\]]*[)\\]]")

    private fun words(text: String): List<String> = MusicStyle.fold(text.replace(NOTE, " ")).split(WORD).filter { it.isNotEmpty() }

    /** The place in [songs] of the one [query] names; [titleOf] and [singersOf] read a song. */
    fun <T> indexOf(query: String, songs: List<T>, titleOf: (T) -> String, singersOf: (T) -> List<String>): Int? {
        val asked = words(query)
        val core = asked.filterNot { it in FILLER }.toSet()
        if (core.isEmpty()) return null
        val styleAsked = MusicStyle.fromText(query) != null
        fun named(name: String): Set<String>? {
            val own = words(name).toSet()
            val essential = own - FILLER
            return when {
                essential.isEmpty() -> null
                // A one-word name that is also a kind of music («Funky») is the music.
                core.containsAll(essential) && !(styleAsked && own.size == 1) -> own
                // «Papo Rivera» for «José "Papo" Rivera».
                core.size >= 2 && own.containsAll(core) -> own
                else -> null
            }
        }
        var singerOnly: Int? = null
        var titleOnly: Int? = null
        songs.forEachIndexed { i, song ->
            val title = words(titleOf(song))
            val titleSaid = title.isNotEmpty() && asked.containsAll(title) && (title.toSet() - FILLER).isNotEmpty()
            val singer = singersOf(song).firstNotNullOfOrNull(::named)
            when {
                singer != null && titleSaid && (title.toSet() - singer - FILLER).isNotEmpty() -> return i
                singer != null && singerOnly == null && (core - singer).isEmpty() -> singerOnly = i
                titleSaid && titleOnly == null && !styleAsked && core.all { it in title } -> titleOnly = i
            }
        }
        return singerOnly ?: titleOnly
    }

    /** [songs] as the queue that starts on [start]: that song, then only the others of its singer. */
    fun <T> queueFrom(start: Int, songs: List<T>, singersOf: (T) -> List<String>): List<T> {
        val key = singersOf(songs[start]).firstOrNull()?.let { MusicStyle.fold(it).trim() } ?: return listOf(songs[start])
        return listOf(songs[start]) + songs.filterIndexed { i, s -> i != start && singersOf(s).any { MusicStyle.fold(it).trim() == key } }
    }
}
