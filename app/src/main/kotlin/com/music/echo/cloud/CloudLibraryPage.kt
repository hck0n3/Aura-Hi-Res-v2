package iad1tya.echo.music.cloud

/**
 * Registry row 1212 (owner 2026-12-14: «NECESITO QUE EN LA BIBLIOTECA HAYA UN APARTADO PARA ESA MÚSICA DE NUBE, QUE SE
 * SINCRONICE DESDE ALLÍ») — Biblioteca ▸ «Nube», pure part. The cloud's songs were already in the library (row 891: artists,
 * albums, search) but had no place of their own: Local lists only what is on the phone (row 855).
 */
object CloudLibraryPage {
    /** The cloud's songs among the library's local rows (the phone's and the cloud's share `isLocal = 1`), by title. */
    fun <T> songsOf(rows: List<T>, id: (T) -> String, title: (T) -> String): List<T> =
        rows.filter { id(it).isCloudSongId() }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { title(it) })

    /** Something to sync: at least one music folder chosen in Ajustes ▸ Nube. */
    fun hasFolders(folders: Map<String, List<String>>): Boolean = folders.values.any { it.isNotEmpty() }
}

/**
 * Owner 2026-12-21 («todo el apartado de importación por nube estético y pro»): what the cloud pages show of the library,
 * counted from the index on disk (no network). [bytes] is what the files weigh in the cloud — none of it is on the phone.
 */
data class CloudLibraryStats(
    val songs: Int,
    val albums: Int,
    val artists: Int,
    val bytes: Long,
    val withCovers: Int,
    val indexed: Boolean,
) {
    companion object {
        fun of(state: CloudLibraryState): CloudLibraryStats {
            val files = state.files
            fun norm(text: String?) = text?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            val albums = files.mapNotNullTo(HashSet()) { f ->
                norm(f.tags?.album ?: f.web?.album)?.let { album -> album to (norm(f.tags?.albumArtist) ?: norm(f.tags?.artist)) }
            }
            val artists = files.mapNotNullTo(HashSet()) { norm(it.tags?.albumArtist) ?: norm(it.tags?.artist) }
            return CloudLibraryStats(
                songs = files.size,
                albums = albums.size,
                artists = artists.size,
                bytes = files.sumOf { it.size.coerceAtLeast(0L) },
                withCovers = files.count { it.art != null || it.web?.cover != null },
                indexed = state.lastIndexAtMs > 0L,
            )
        }
    }
}
