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
