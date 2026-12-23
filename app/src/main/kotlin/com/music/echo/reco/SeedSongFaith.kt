package iad1tya.echo.music.reco

/**
 * Row 2192 (owner 2026-12-23: «que la cola nunca varíe de secular a cristiana, de cristiana a secular») — the songs of the singer he chose
 * that belong in the queue's faith. Knowing the SINGER is not enough: some recorded secular music before they turned to God, some sing to
 * God in one album of a secular career, and some songs are shared with a singer of the other side. What tells a song apart: its own words,
 * the genre iTunes gives its ALBUM, and the faith of the singers it is shared with. Pure.
 */
class SeedSongFaith(
    /** The queue's faith: true Christian, false secular, null unknown (nothing is judged: unknown is never secular, row 999). */
    private val queueChristian: Boolean?,
    /** The singer is known Christian by every source. */
    private val singerChristian: Boolean,
    /** The singer's page speaks of a secular career or of when they turned to God. */
    private val secularPast: Boolean,
    /** Album title to the genre iTunes files it under, as iTunes answered. */
    albumGenres: List<Pair<String, String?>>,
) {
    private val christianAlbums = albumGenres.filter { (_, g) -> g != null && GenreLane.isChristianGenre(g) }.mapTo(HashSet()) { key(it.first) }
    private val otherAlbums = albumGenres.filter { (_, g) -> !g.isNullOrBlank() && !GenreLane.isChristianGenre(g) }
        .mapTo(HashSet()) { key(it.first) } - christianAlbums

    /** [guests]: the PROVEN faith of the other singers of the song (null = not known, or only a hint). */
    fun fits(title: String, album: String?, guests: List<Boolean?>): Boolean {
        val known = queueChristian ?: return true
        val albumKey = album?.let(::key)?.takeIf { it.isNotEmpty() }
        val christianSong = SeedArtistStudy.ownWordsChristian(listOfNotNull(title, album).joinToString(" ")) || albumKey in christianAlbums
        if (!known) return !christianSong && guests.none { it == true }
        if (christianSong) return true
        if (guests.any { it == false }) return false
        if (!singerChristian) return false
        // iTunes files Christian salsa and rap under ordinary genres too (row 1720): that genre only counts for a singer with a secular
        // past, and only next to other albums of theirs it does call Christian.
        return !(secularPast && christianAlbums.isNotEmpty() && albumKey in otherAlbums)
    }

    companion object {
        private val NOTE = Regex("[(\\[][^)\\]]*[)\\]]")
        private val STORE_TAIL = Regex("\\s+-\\s+(single|ep)\\s*$", RegexOption.IGNORE_CASE)

        private fun key(album: String): String = MusicStyle.fold(album.replace(STORE_TAIL, "").replace(NOTE, " ")).trim().replace(Regex("\\s+"), " ")

        private val SECULAR_PAST = Regex(
            "(?<!\\p{L})(secular(es)?|mundan[oa]s?|convirti\\p{L}*\\s+(al|a)\\s+(cristian\\p{L}*|evangel\\p{L}*|cristo|dios|senor)|" +
                "conversion\\s+(al|a)\\s+(cristian\\p{L}*|cristo|dios)|converted\\s+to\\s+christ\\p{L}*|(became|becoming)\\s+a\\s+(born\\s+again\\s+)?christian)(?!\\p{L})",
        )

        /** Whether the singer's page ([description]) speaks of a secular career or of a conversion. */
        fun secularPast(description: String?): Boolean = description != null && SECULAR_PAST.containsMatchIn(MusicStyle.fold(description))
    }
}
