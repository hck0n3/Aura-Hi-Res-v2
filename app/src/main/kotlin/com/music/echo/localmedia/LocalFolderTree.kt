package iad1tya.echo.music.localmedia

/**
 * Owner 2026-12-21 («navegar la música del móvil por carpetas»): the folder view of Biblioteca ▸ Local. [folders] maps a
 * song id to the folder it is in, as `Music/Rock/1985` (no volume prefix, no trailing slash; "" = the storage root).
 */
class LocalFolderTree(private val folders: Map<String, String>) {

    data class Folder(val path: String, val name: String, val songCount: Int)

    /** What [path] holds: its subfolders (by name) and the ids of the songs right inside it. "" is the top. */
    data class Level(val subfolders: List<Folder>, val songIds: List<String>)

    fun level(path: String, order: Comparator<in String> = String.CASE_INSENSITIVE_ORDER): Level {
        val prefix = if (path.isEmpty()) "" else "$path/"
        val counts = LinkedHashMap<String, Int>()
        val here = ArrayList<String>()
        for ((id, folder) in folders) {
            when {
                folder.equals(path, ignoreCase = true) -> here += id
                path.isEmpty() || folder.startsWith(prefix, ignoreCase = true) -> {
                    val name = folder.substring(prefix.length).substringBefore('/')
                    if (name.isNotEmpty()) {
                        val existing = counts.keys.firstOrNull { it.equals(name, ignoreCase = true) } ?: name
                        counts[existing] = (counts[existing] ?: 0) + 1
                    }
                }
            }
        }
        val subfolders = counts.map { (name, count) -> Folder(prefix + name, name, count) }
            .sortedWith { a, b -> order.compare(a.name, b.name) }
        return Level(subfolders, here)
    }

    /** The folder [songId] is in, or null when it could not be read. */
    fun folderOf(songId: String): String? = folders[songId]

    /**
     * Where the view opens: the deepest folder every song shares (so «Music» alone is skipped), else the top.
     */
    fun start(): String {
        val all = folders.values.toList()
        if (all.isEmpty()) return ""
        var common = all.first().split('/')
        for (f in all) {
            val parts = f.split('/')
            var n = 0
            while (n < common.size && n < parts.size && common[n].equals(parts[n], ignoreCase = true)) n++
            common = common.take(n)
            if (common.isEmpty()) return ""
        }
        return common.joinToString("/")
    }

    companion object {
        /** The parent of [path], or "" at the top. */
        fun parent(path: String): String = path.substringBeforeLast('/', "")

        /** A MediaStore folder (RELATIVE_PATH or the DATA path's folder) as this tree keeps it. */
        fun normalize(relativePath: String?, absolutePath: String?): String? {
            relativePath?.trim()?.trim('/')?.takeIf { it.isNotEmpty() }?.let { return it }
            val folder = absolutePath?.replace('\\', '/')?.substringBeforeLast('/', "")?.takeIf { it.isNotEmpty() } ?: return null
            return folder
                .replace(Regex("(?i)^/storage/emulated/\\d+/?"), "")
                .replace(Regex("(?i)^/sdcard/?"), "")
                .replace(Regex("(?i)^/mnt/sdcard/?"), "")
                .replace(Regex("(?i)^/storage/[^/]+/?"), "")
                .trim('/')
        }

        /** A picked-folder (SAF) document id such as `primary:Music/Rock/song.flac` -> `Music/Rock`. */
        fun fromDocumentId(documentId: String?): String? {
            val path = documentId?.substringAfter(':', "")?.takeIf { it.isNotEmpty() } ?: return null
            return path.substringBeforeLast('/', "").trim('/')
        }
    }
}
