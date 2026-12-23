package iad1tya.echo.music.reco

/**
 * Row 2192 (owner 2026-12-23: «que la cola nunca varíe de secular a cristiana, de cristiana a secular») — the songs of the singer he chose
 * that belong in the queue's faith. Knowing the SINGER is not enough: some recorded secular music before they turned to God, some sing to
 * God in one album of a secular career, and some songs are shared with a singer of the other side. What tells a song apart: its own words,
 * the genre iTunes gives its ALBUM, and the faith of the singers it is shared with. Unknown is never secular (row 999). Pure.
 */
class SeedSongFaith(
    /** The user's own correction, over everything. */
    corrected: Boolean?,
    /** What the queue already goes by. */
    queueFaith: Boolean?,
    /** The singer's faith as every source votes it. */
    voted: Boolean?,
    /** [voted] rests on nothing but an ordinary iTunes genre, which Christian salsa and rap carry too (row 1720). */
    hintOnly: Boolean,
    /** The song he chose, and its album. */
    chosenTitle: String,
    chosenAlbum: String?,
    /** The singer's page speaks of a secular career or of when they turned to God. */
    secularPast: Boolean,
    albums: List<Album>,
) {
    /** An album as iTunes knows it: its genre and its release date (ISO). */
    data class Album(val title: String, val genre: String?, val released: String?)

    private val proven: Boolean? = voted.takeIf { it == true || !hintOnly }
    private val christianAlbums = albums.filter { it.genre != null && GenreLane.isChristianGenre(it.genre) }.groupBy { key(it.title) }.keys

    // Before the singer's first Christian album (by its genre or its title): what came after turning to God is theirs, however filed.
    private val turned: String? = albums.filter { key(it.title) in christianAlbums || SeedArtistStudy.ownWordsChristian(it.title) }.mapNotNull { it.released?.take(DATE) }.minOrNull()
    private val secularAlbums: Set<String> = if (!secularPast || turned == null) {
        emptySet()
    } else {
        albums.filter { !it.genre.isNullOrBlank() && it.released != null && it.released.take(DATE) < turned }.map { key(it.title) }.toSet() - christianAlbums
    }

    /** The faith the songs are judged by; null = nothing is judged. */
    val queueChristian: Boolean? = when {
        corrected != null -> corrected
        proven == true -> true
        // An ambiguous word («Personal Jesus»), or a queue that went by it, never outweighs a singer known secular; what only a song of
        // faith says, or the album's own genre, does.
        chosenAlbum != null && key(chosenAlbum) in christianAlbums -> true
        SeedArtistStudy.plainlyFaith(listOfNotNull(chosenTitle, chosenAlbum).joinToString(" ")) -> true
        proven == false -> false
        queueFaith == true || saysFaith(chosenTitle, chosenAlbum) -> true
        // A secular verdict by the genre alone falls when iTunes itself files two of their albums as Christian (row 1668).
        queueFaith == false || voted == false -> if (christianAlbums.size >= CHRISTIAN_ALBUMS) null else false
        else -> null
    }

    /** [guests]: the PROVEN faith of the other singers of the song (null = not known, or only a hint). */
    fun fits(title: String, album: String?, guests: List<Boolean?>): Boolean {
        val known = queueChristian ?: return true
        val albumKey = album?.let(::key)?.takeIf { it.isNotEmpty() }
        val christianSong = saysFaith(title, album) || albumKey in christianAlbums
        if (!known) return !christianSong && guests.none { it == true }
        if (christianSong) return true
        return proven != false && guests.none { it == false } && albumKey !in secularAlbums
    }

    private fun saysFaith(title: String, album: String?) = SeedArtistStudy.ownWordsChristian(listOfNotNull(title, album).joinToString(" "))

    companion object {
        private const val CHRISTIAN_ALBUMS = 2
        private const val DATE = 10
        private val NOTE = Regex("[(\\[][^)\\]]*[)\\]]")
        private val STORE_TAIL = Regex("\\s+-\\s+(single|ep)\\s*$", RegexOption.IGNORE_CASE)

        private fun key(album: String): String = MusicStyle.fold(album.replace(STORE_TAIL, "").replace(NOTE, " ")).trim().replace(Regex("\\s+"), " ")

        private val SECULAR_PAST = Regex(
            "(?<!\\p{L})((musica|carrera|cantante|artista|musico|etapa|canciones|music|career|artist|singer)\\s+(secular(es)?|mundan[oa]s?)|secular\\s+(music|career|artist|singer)|" +
                "convirti\\p{L}*\\s+(al|a)\\s+(cristian\\p{L}*|evangel\\p{L}*|cristo|dios|senor)|" +
                "conversion\\s+(al|a)\\s+(cristian\\p{L}*|cristo|dios)|converted\\s+to\\s+christ\\p{L}*|(became|becoming)\\s+a\\s+(born\\s+again\\s+)?christian)(?!\\p{L})",
        )

        /** Whether the singer's page ([description]) speaks of a secular career or of a conversion. */
        fun secularPast(description: String?): Boolean = description != null && SECULAR_PAST.containsMatchIn(MusicStyle.fold(description))
    }
}
