package iad1tya.echo.music.cloud

import java.security.MessageDigest
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/*
 * Registry row 891 — the cloud music library, pure part (tested on the JVM).
 *
 *  - A cloud song is a row of the same `song` table the phone's scanner fills (isLocal = 1, same artist/album ids and
 *    rules), with an id of its own scheme, [CloudSongIds]: derived from the remote and the path, stable across indexes,
 *    and it never reveals the path or the file name (song ids reach the shared log, rule 4).
 *  - What the index knows of each file (path, size, date, tags read) lives in [CloudLibraryState], kept next to the
 *    encrypted rclone.conf in noBackupFilesDir (never in a backup): the path is what playback needs to find the file.
 *  - An index is incremental: a file whose size and date did not change keeps the tags read last time ([CloudIndexPolicy]).
 */

object CloudSongIds {
    const val SCHEME = "aura-cloud"
    private const val PREFIX = "$SCHEME://"

    /** `aura-cloud://<remote>/<32 hex>`: the same file always gets the same id; neither its path nor its name can be read back. */
    fun of(remote: String, path: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$remote\u0000$path".toByteArray(Charsets.UTF_8))
        val hex = digest.take(16).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return "$PREFIX$remote/$hex"
    }

    fun isCloud(id: String?): Boolean = id != null && id.startsWith(PREFIX)

    fun remoteOf(id: String): String? =
        if (!isCloud(id)) null else id.removePrefix(PREFIX).substringBefore('/').takeIf { it.isNotEmpty() }
}

fun String.isCloudSongId(): Boolean = CloudSongIds.isCloud(this)

/** The audio files the cloud library takes: the ones Biblioteca plays (each mime type is in SupportedLocalAudio's list). */
object CloudAudioFiles {
    private val MIME_BY_EXTENSION = mapOf(
        "mp3" to "audio/mpeg",
        "flac" to "audio/flac",
        "m4a" to "audio/mp4",
        "m4b" to "audio/mp4",
        "aac" to "audio/aac",
        "ogg" to "audio/ogg",
        "oga" to "audio/ogg",
        "opus" to "audio/opus",
        "wav" to "audio/wav",
        "mka" to "audio/x-matroska",
    )

    private val LOSSLESS_MIME = setOf("audio/flac", "audio/x-flac", "audio/wav", "audio/wave", "audio/x-wav")

    fun extensionOf(name: String): String = name.substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.ROOT)

    fun isAudio(name: String): Boolean = extensionOf(name) in MIME_BY_EXTENSION

    fun mimeOf(name: String): String? = MIME_BY_EXTENSION[extensionOf(name)]

    /** FLAC and WAV. An .m4a may hold ALAC, but nothing tells without opening it, so it counts as compressed. */
    fun isLosslessMime(mimeType: String?): Boolean = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT) in LOSSLESS_MIME
}

/** The tags of one file. A file read with no tag at all is a [CloudTags] with every field null (not "unread"). */
data class CloudTags(
    val title: String? = null,
    val artist: String? = null,
    val albumArtist: String? = null,
    val album: String? = null,
    val year: Int? = null,
    val disc: Int? = null,
    val track: Int? = null,
    val durationMs: Long? = null,
)

/**
 * One audio file of the index. [tags] null = not read yet; [tagsFor] = the [CloudIndexPolicy.fingerprint] they were read at.
 * [art] = the cover's key in [CloudArtStore] (embedded or the folder's cover image), null = none found; [artFor] = the
 * fingerprint the cover was looked for at (null = never looked: an index made before covers existed).
 */
data class CloudFileRecord(
    val id: String,
    val remote: String,
    val path: String,
    val size: Long,
    val modTimeMs: Long?,
    val tags: CloudTags? = null,
    val tagsFor: String? = null,
    val art: String? = null,
    val artFor: String? = null,
    /** What the internet gave a file the cloud has no cover for ([CloudWebInfo]); [webFor] = the fingerprint it was asked at. */
    val web: CloudWebInfo? = null,
    val webFor: String? = null,
    /**
     * When an index first saw the file (owner 2026-12-21, «agregado recientemente»): [modTimeMs] is the file's own date, so an old album
     * uploaded today would never be new. Null for what the first index of all brought: there is no «before» to be newer than.
     */
    val addedMs: Long? = null,
) {
    val fileName: String get() = path.substringAfterLast('/')

    /** The folder the file is in ("" = the cloud's root). */
    val folder: String get() = path.substringBeforeLast('/', missingDelimiterValue = "")
}

/**
 * Owner 2026-12-21 («si no tiene portada y Aura puede identificar el artista, que ponga la portada del artista o álbum en la mejor
 * calidad, y las info que le falten a la canción a través de internet»; «eso solo para los que no tengan portadas de la nube»): what
 * Deezer's public catalog says of a cloud song whose file and folder have no cover, found only by an exact match of its artist (and
 * album or title). [cover] = an https image (the album's, or the artist's when the album is not known for sure); [album] and [year]
 * fill only what the file's tags lack. All null = asked, nothing sure found.
 */
data class CloudWebInfo(
    val cover: String? = null,
    val album: String? = null,
    val year: Int? = null,
)

/** [folders]: remote -> the folders the user chose ("" is the whole cloud). [lastIndexAtMs]: 0 = never indexed. */
data class CloudLibraryState(
    val folders: Map<String, List<String>> = emptyMap(),
    val files: List<CloudFileRecord> = emptyList(),
    val lastIndexAtMs: Long = 0L,
)

object CloudIndexPolicy {
    /**
     * Bounds of one index run (a whole cloud is never walked without an end). Design values, not measured. Owner
     * 2026-12-21 («tengo 80 GB en la nube»): an 80 GB library is ~16 000 MP3 or ~3 000 FLAC files in one folder per
     * album, which the first bounds (2 000 folders, 20 000 files) could cut short.
     */
    const val MAX_FOLDERS_PER_RUN = 10_000
    const val MAX_FILES_PER_RUN = 60_000
    const val MAX_DEPTH = 12

    /**
     * At most this many files' tags are read by the AUTOMATIC run (once per app start, on Wi-Fi), the same bound as the
     * phone's ReplayGain reads (row 725). A run the user asked for (import, «Sincronizar») reads them all: [tagReadLimit].
     */
    const val MAX_TAG_READS_PER_RUN = 200

    /** Folders listed at once, and files whose tags are read at once (each read is a few small Range requests). */
    const val LIST_PARALLELISM = 4
    const val TAG_READ_PARALLELISM = 4

    /** Tags read between two writes of the library (the songs fill in while the import goes on). */
    const val TAG_BATCH = 120

    /** A folder cover image (cover.jpg…) larger than this is not fetched. */
    const val MAX_FOLDER_ART_BYTES = 4L * 1024 * 1024

    /** How many tags a run reads: all of them when the user asked, [MAX_TAG_READS_PER_RUN] for the automatic one. */
    fun tagReadLimit(userAsked: Boolean): Int = if (userAsked) Int.MAX_VALUE else MAX_TAG_READS_PER_RUN

    /** The cover was never looked for at this version of the file (an index made before covers, or the file changed). */
    fun needsArtLook(record: CloudFileRecord): Boolean = !artLooked(record)

    /**
     * The cover rules a look was made with: 2 = any picture of the folder counts (owner 2026-12-21). A file whose cover was
     * FOUND under the old rules keeps it; one with none found is looked at again once, before the internet is asked for it.
     */
    private const val ART_RULES = 2

    fun artLookKey(size: Long, modTimeMs: Long?): String = fingerprint(size, modTimeMs) + "#a" + ART_RULES

    fun artLooked(record: CloudFileRecord): Boolean =
        record.artFor == artLookKey(record.size, record.modTimeMs) ||
            (record.art != null && record.artFor == fingerprint(record.size, record.modTimeMs))

    /**
     * Owner 2026-12-21: the internet is asked only for a file whose tags were read, whose cover was looked for in the cloud
     * (the file and its folder) and not found, that names an artist, and that was not asked about at this version of it.
     */
    fun needsWebLook(record: CloudFileRecord, knownArtists: Map<String, String> = emptyMap()): Boolean {
        val fingerprint = fingerprint(record.size, record.modTimeMs)
        val artist = CloudTagFallback.named(record, knownArtists).artist
        return record.tagsFor == fingerprint && record.art == null && artLooked(record) && !webLooked(record) &&
            artist != null
    }

    /**
     * The internet was asked about this version of the file: with a cover found, or with none under the current sources
     * ([webNoneKey]). Owner 2026-12-24 (YouTube Music): a song asked before it, with no cover found, is asked once more.
     */
    fun webLooked(record: CloudFileRecord): Boolean {
        val fingerprint = fingerprint(record.size, record.modTimeMs)
        return (record.webFor == fingerprint && record.web?.cover != null) || record.webFor == webNoneKey(record.size, record.modTimeMs)
    }

    /** Asked, no cover found, with the sources of [WEB_RULES]: not asked again until they change. */
    fun webNoneKey(size: Long, modTimeMs: Long?): String = fingerprint(size, modTimeMs) + "#w" + WEB_RULES

    /** What the internet said of THIS version of the file (asked, or answered by Deezer alone: [webDeezerKey]). */
    fun webCurrent(record: CloudFileRecord): Boolean {
        val fingerprint = fingerprint(record.size, record.modTimeMs)
        return record.webFor == fingerprint || record.webFor?.startsWith("$fingerprint#") == true
    }

    /**
     * Deezer answered, YouTube Music is still to be asked ([tries] = the runs it did not answer): shown, and asked again until
     * YouTube Music answers or [WEB_TRIES] runs went by.
     */
    fun webDeezerKey(size: Long, modTimeMs: Long?, tries: Int): String = fingerprint(size, modTimeMs) + "#d" + tries

    fun webDeezerOnly(record: CloudFileRecord): Boolean =
        record.webFor?.startsWith(fingerprint(record.size, record.modTimeMs) + "#d") == true

    fun webTries(record: CloudFileRecord): Int =
        record.webFor?.removePrefix(fingerprint(record.size, record.modTimeMs) + "#d")?.toIntOrNull()?.takeIf { webDeezerOnly(record) } ?: 0

    const val WEB_TRIES = 3

    /** 2: YouTube Music (the song's cover, the artist's picture) before Deezer. */
    const val WEB_RULES = 2

    /** Internet lookups of the AUTOMATIC run (an album or a song each); a run the user asked for does them all. */
    const val MAX_WEB_LOOKUPS_PER_RUN = 100

    fun webLookupLimit(userAsked: Boolean): Int = if (userAsked) Int.MAX_VALUE else MAX_WEB_LOOKUPS_PER_RUN

    /** The cover image names a folder may hold, best first (lower case). */
    private val FOLDER_ART_NAMES = listOf("cover", "folder", "front", "album", "albumart", "albumartlarge")
    private val FOLDER_ART_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

    /** Rank of a folder cover image by name (lower is better), null when [name] is not one. */
    fun folderArtRank(name: String): Int? {
        val ext = CloudAudioFiles.extensionOf(name)
        if (ext !in FOLDER_ART_EXTENSIONS) return null
        val base = name.substringBeforeLast('.').lowercase(Locale.ROOT)
        FOLDER_ART_NAMES.indexOf(base).takeIf { it >= 0 }?.let { return it }
        // Owner 2026-12-21 («si en la carpeta de la nube hay una portada, que agarre la portada que está dentro»): any other
        // picture of the folder, after the usual names: one that says cover/front/folder first, then any but a back, a disc,
        // a booklet scan or an artist photo.
        if (isNotAFrontCover(base)) return null
        return if (LIKELY_COVER.containsMatchIn(base)) FOLDER_ART_NAMES.size else FOLDER_ART_NAMES.size + 1
    }

    private val LIKELY_COVER = Regex("cover|front|folder|portada|caratula|carátula")
    // Words, not letters: «Discovery.jpg» or «Back in Black.jpg» are covers; «back.jpg», «Album - back.jpg», «CD1.jpg»,
    // «disc 2.png», «back cover.jpg», «Back 600dpi.jpg», «CD Art.jpg», «contra.jpg» are not: a not-front word that is the
    // last word, or the only kind of word, once the neutral ones (cover, art, dpi, hi-res, photo…) and the numbers are set aside.
    private val NOT_FRONT_WORDS = setOf(
        "back", "rear", "trasera", "contra", "contraportada", "contratapa", "contracara", "inlay", "inside", "interior", "booklet", "tray", "disc", "disk", "cd",
        "label", "artist", "logo", "scan", "spine",
    )
    private val NEUTRAL_WORDS = setOf(
        "cover", "front", "page", "side", "of", "the", "portada", "caratula", "art", "artwork", "dpi", "hi", "res", "high",
        "large", "small", "hq", "photo", "image", "img", "pic", "picture", "foto", "imagen", "big", "full", "size",
    )

    private fun isNotFrontWord(word: String): Boolean = word in NOT_FRONT_WORDS

    private fun isNotAFrontCover(base: String): Boolean {
        val words = base.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() && it !in NEUTRAL_WORDS }
        if (words.none(::isNotFrontWord)) return false
        return isNotFrontWord(words.last()) || words.all(::isNotFrontWord)
    }
    /** The automatic index (once per app start) runs only when the last one is older than this. */
    const val STALE_AFTER_MS = 24 * 60 * 60 * 1000L

    /** The folder browser shows at most this many folders of one folder. */
    const val FOLDER_BROWSER_LIMIT = 300

    /**
     * The files of [now] (id to size and date) that are one of [previous] renamed or moved: same size and date, the old one is gone, and
     * there is only one of each. They are not new in the cloud.
     */
    fun movedFrom(previous: List<CloudFileRecord>, now: Map<String, Pair<Long, Long?>>): Map<String, CloudFileRecord> {
        val before = previous.associateBy { it.id }
        val gone = previous.filter { it.id !in now && it.modTimeMs != null }.groupBy { it.size to it.modTimeMs }
        return now.entries.filter { it.key !in before && it.value.second != null }.groupBy({ it.value }, { it.key })
            .mapNotNull { (file, ids) -> gone[file]?.singleOrNull()?.let { old -> ids.singleOrNull()?.let { it to old } } }.toMap()
    }

    fun fingerprint(size: Long, modTimeMs: Long?): String = "$size:${modTimeMs ?: -1L}"

    /** Tags are read for a new file, a changed file, or one whose read never happened. */
    fun needsTagRead(previous: CloudFileRecord?, size: Long, modTimeMs: Long?): Boolean =
        previous?.tags == null || previous.tagsFor != fingerprint(size, modTimeMs)

    fun isStale(lastIndexAtMs: Long, nowMs: Long): Boolean =
        lastIndexAtMs <= 0L || nowMs < lastIndexAtMs || nowMs - lastIndexAtMs >= STALE_AFTER_MS

    fun normalizeFolder(path: String): String = path.trim().trim('/')

    fun isUnder(path: String, folder: String): Boolean = folder.isEmpty() || path == folder || path.startsWith("$folder/")

    /** A folder inside another chosen one adds nothing: only the outermost ones are walked. */
    fun outermost(folders: Collection<String>): List<String> {
        val normalized = folders.map(::normalizeFolder).distinct().sorted()
        return normalized.filter { f -> normalized.none { other -> other != f && isUnder(f, other) } }
    }

    data class Merge(val records: List<CloudFileRecord>, val gone: List<CloudFileRecord>)

    /**
     * Pure. The index after walking [remote]: [seen] replaces what it had; a previous file of [remote] not seen is GONE
     * only when its chosen folder was walked completely ([completeFolders]) or it is no longer under a chosen folder. A file
     * under a folder that could not be read completely is kept as it was (a failed listing never removes anything), and
     * the files of other remotes are untouched.
     */
    fun merge(
        previous: List<CloudFileRecord>,
        remote: String,
        chosen: List<String>,
        completeFolders: Set<String>,
        seen: List<CloudFileRecord>,
    ): Merge {
        val seenIds = seen.mapTo(HashSet(), CloudFileRecord::id)
        val kept = ArrayList<CloudFileRecord>()
        val gone = ArrayList<CloudFileRecord>()
        previous.forEach { old ->
            when {
                old.remote != remote -> kept += old
                old.id in seenIds -> Unit
                else -> {
                    val folder = chosen.firstOrNull { isUnder(old.path, it) }
                    if (folder != null && folder !in completeFolders) kept += old else gone += old
                }
            }
        }
        return Merge(records = kept + seen, gone = gone)
    }
}

/** The title, artist and duration a cloud song shows. The file name is the title only when the file has no title tag. */
object CloudTagFallback {
    fun title(tags: CloudTags?, fileName: String): String =
        tags?.title?.trim()?.takeIf { it.isNotEmpty() }
            ?: fileName.substringBeforeLast('.').trim().takeIf { it.isNotEmpty() }
            ?: fileName

    private fun artistTag(tags: CloudTags?): String? = tags?.artist?.trim()?.takeIf { it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true) }

    fun hasArtistTag(tags: CloudTags?): Boolean = artistTag(tags) != null

    /** What a song is called and who sings it; [artist] null = nothing says it. */
    data class Named(val title: String, val artist: String?)

    /** «03 - », «03. »: a track number for sure. «99 Luftballons» keeps its number: [BARE_NUMBER] is only set aside to compare a name. */
    private val TRACK_NUMBER = Regex("^\\d{1,3}\\s*[-._)]\\s+")
    private val BARE_NUMBER = Regex("^\\d{1,3}[\\s._-]+")
    private const val DASH = " - "

    /** The parts of a name around its « - », the track number set aside. One part only: the name says no artist. */
    private fun parts(name: String): List<String> = name.replace(TRACK_NUMBER, "").split(DASH).map(String::trim).filter(String::isNotEmpty)

    /**
     * Owner 2026-12-22 («FEELING FREE - Chino monte» in the folder CHINO MONTE, «Artista desconocido»): a file with no artist tag (or
     * not read yet) takes it from its name, but only what something else confirms, never a guess: one end of the « - » must be the
     * name of its folder (or of the one above, «Artist/Album», which goes first: the title track «Innuendo - Queen» is Queen's), or an
     * artist the cloud already has by its tags ([known], folded name to its spelling). The rest is then the title, unless the file has
     * a title tag of its own. A name that says no artist takes the folder's, only when it is a known artist.
     */
    fun named(record: CloudFileRecord, known: Map<String, String> = emptyMap()): Named {
        val title = title(record.tags, record.fileName)
        artistTag(record.tags)?.let { return Named(title, it) }
        val folders = foldersOf(record)
        val artistFolder = folders.firstOrNull { it in known }
        // An album folder inside a known artist's is not an artist.
        val confirming = artistFolder?.let { listOf(it) } ?: folders
        fromName(title, confirming, known, folderIsArtist = artistFolder != null)?.let { return it }
        // The title tag says only the title: the file name may still say who sings it.
        if (!record.tags?.title.isNullOrBlank()) {
            fromName(record.fileName.substringBeforeLast('.').trim(), confirming, known, folderIsArtist = artistFolder != null)
                ?.let { return Named(title, it.artist) }
        }
        return Named(title, artistFolder?.let(known::get))
    }

    /**
     * Folders that hold music of anybody (every word of the name says so: «Mi música», not «Roxy Music»): they are no artist, and a
     * folder inside them is not an album of theirs.
     */
    private const val GENERIC_WORD =
        "(?:musicas?|music|musik|musique|canciones|songs?|audios?|mp3|flac|descargas|downloads?|artistas?|artists?|albums?|albumes|discos|discografias?|varios|various|mis?|my|de|y|and)"
    private val GENERIC_FOLDER = Regex("$GENERIC_WORD(?: $GENERIC_WORD)*")

    /** The folder above and the file's own, folded, without the generic ones. */
    private fun foldersOf(record: CloudFileRecord): List<String> =
        record.folder.split('/').takeLast(2).map(CloudWebLookup::fold).filter { it.isNotEmpty() && !GENERIC_FOLDER.matches(it) }

    /**
     * Whether [artist] is one [named] may have given this file when less of the cloud was known (its folder or an end of its name):
     * the library may be put right then. Any other artist is somebody's choice and stays.
     */
    fun mayHaveGiven(record: CloudFileRecord, artist: String): Boolean {
        if (hasArtistTag(record.tags)) return false
        val key = CloudWebLookup.fold(artist)
        return key in foldersOf(record) || listOf(title(record.tags, record.fileName), record.fileName.substringBeforeLast('.')).any { name ->
            val parts = parts(name)
            parts.size >= 2 && listOf(parts.first(), parts.first().replace(BARE_NUMBER, ""), parts.last()).any { CloudWebLookup.fold(it) == key }
        }
    }

    private fun fromName(name: String, folders: List<String>, known: Map<String, String>, folderIsArtist: Boolean): Named? {
        val parts = parts(name)
        if (parts.size < 2) return null
        val whole = parts.first()
        // (the end as written, whether it is the first one); «03 Ana - Uno» is also tried as «Ana».
        val ends = listOf(whole to true, whole.replace(BARE_NUMBER, "") to true, parts.last() to false)
        // Inside another folder that may be the artist's, a name that STARTS with its own folder is «Album - Title» as much as
        // «Artist - Title» («Michael Jackson/Thriller/Thriller - Live»): not confirmed.
        val end = folders.withIndex().firstNotNullOfOrNull { (depth, folder) ->
            ends.firstOrNull { (text, first) -> CloudWebLookup.fold(text) == folder && (depth == 0 || !first) }
        }
            ?: ends.firstOrNull { !folderIsArtist && CloudWebLookup.fold(it.first) in known }
            ?: return null
        val rest = (if (end.second) parts.drop(1) else parts.dropLast(1)).joinToString(DASH).replace(TRACK_NUMBER, "")
        return Named(rest, known[CloudWebLookup.fold(end.first)] ?: end.first)
    }

    /**
     * Every title [named] may give a file with no artist tag, depending on its folder and on the rest of the cloud, besides
     * [title]: a file moved to another folder is still the same song (row 882).
     */
    fun otherTitles(record: CloudFileRecord): Set<String> {
        val title = title(record.tags, record.fileName)
        val parts = parts(title).takeIf { it.size >= 2 } ?: return emptySet()
        return setOf(parts.drop(1), parts.dropLast(1)).mapTo(LinkedHashSet()) { it.joinToString(DASH).replace(TRACK_NUMBER, "") } - title
    }

    /** The artists the cloud's own tags name, as [named] takes them; [split] = the person's artist separators. */
    fun knownArtists(records: List<CloudFileRecord>, split: (String) -> List<String>): Map<String, String> {
        val out = HashMap<String, String>()
        for (name in records.mapNotNullTo(LinkedHashSet()) { artistTag(it.tags) }.flatMap(split).filterNot(CloudWebLookup::isVarious)) CloudWebLookup.fold(name).takeIf(String::isNotEmpty)?.let { out.putIfAbsent(it, name) }
        return out
    }

    fun durationSeconds(tags: CloudTags?): Int = ((tags?.durationMs ?: 0L) / 1000L).toInt().coerceAtLeast(0)
}

/** A path of the cloud as the serve's URL path: every byte outside the unreserved set is percent-encoded. */
object CloudPaths {
    fun encode(path: String): String = path.split('/').joinToString("/") { segment ->
        buildString {
            segment.toByteArray(Charsets.UTF_8).forEach { b ->
                val c = b.toInt() and 0xff
                if ((c in 'a'.code..'z'.code) || (c in 'A'.code..'Z'.code) || (c in '0'.code..'9'.code) || c == '-'.code ||
                    c == '.'.code || c == '_'.code || c == '~'.code
                ) {
                    append(c.toChar())
                } else {
                    append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 0xf])
                }
            }
        }
    }
}

/** The index file, as JSON. Anything unreadable is an empty library: the songs in the database are kept either way. */
object CloudLibraryCodec {
    private const val VERSION = 1

    fun encode(state: CloudLibraryState): String = JSONObject()
        .put("v", VERSION)
        .put("lastIndexAtMs", state.lastIndexAtMs)
        .put("folders", JSONObject().apply { state.folders.forEach { (remote, list) -> put(remote, JSONArray(list)) } })
        .put("files", JSONArray().apply { state.files.forEach { put(fileJson(it)) } })
        .toString()

    fun decode(text: String?): CloudLibraryState {
        if (text.isNullOrBlank()) return CloudLibraryState()
        return runCatching {
            val o = JSONObject(text)
            if (o.optInt("v") != VERSION) return CloudLibraryState()
            val folders = LinkedHashMap<String, List<String>>()
            o.optJSONObject("folders")?.let { f ->
                f.keys().forEach { remote ->
                    val arr = f.optJSONArray(remote) ?: return@forEach
                    folders[remote] = (0 until arr.length()).map { arr.optString(it) }
                }
            }
            val files = o.optJSONArray("files")?.let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::file) } }
            CloudLibraryState(folders = folders, files = files.orEmpty(), lastIndexAtMs = o.optLong("lastIndexAtMs", 0L))
        }.getOrDefault(CloudLibraryState())
    }

    private fun fileJson(r: CloudFileRecord): JSONObject = JSONObject()
        .put("id", r.id)
        .put("remote", r.remote)
        .put("path", r.path)
        .put("size", r.size)
        .apply {
            r.modTimeMs?.let { put("mod", it) }
            r.tagsFor?.let { put("tagsFor", it) }
            r.art?.let { put("art", it) }
            r.artFor?.let { put("artFor", it) }
            r.webFor?.let { put("webFor", it) }
            r.addedMs?.let { put("added", it) }
            r.web?.let { w ->
                put(
                    "web",
                    JSONObject().apply {
                        w.cover?.let { put("cover", it) }
                        w.album?.let { put("album", it) }
                        w.year?.let { put("year", it) }
                    },
                )
            }
            r.tags?.let { t ->
                put(
                    "tags",
                    JSONObject().apply {
                        t.title?.let { put("title", it) }
                        t.artist?.let { put("artist", it) }
                        t.albumArtist?.let { put("albumArtist", it) }
                        t.album?.let { put("album", it) }
                        t.year?.let { put("year", it) }
                        t.disc?.let { put("disc", it) }
                        t.track?.let { put("track", it) }
                        t.durationMs?.let { put("durationMs", it) }
                    },
                )
            }
        }

    private fun file(o: JSONObject): CloudFileRecord? {
        val id = o.optString("id").takeIf { it.isNotEmpty() } ?: return null
        val remote = o.optString("remote").takeIf { it.isNotEmpty() } ?: return null
        val path = o.optString("path").takeIf { it.isNotEmpty() } ?: return null
        val tags = o.optJSONObject("tags")?.let { t ->
            CloudTags(
                title = t.str("title"),
                artist = t.str("artist"),
                albumArtist = t.str("albumArtist"),
                album = t.str("album"),
                year = t.int("year"),
                disc = t.int("disc"),
                track = t.int("track"),
                durationMs = if (t.has("durationMs")) t.optLong("durationMs") else null,
            )
        }
        return CloudFileRecord(
            id = id,
            remote = remote,
            path = path,
            size = o.optLong("size", -1L),
            modTimeMs = if (o.has("mod")) o.optLong("mod") else null,
            tags = tags,
            tagsFor = o.str("tagsFor"),
            art = o.str("art"),
            artFor = o.str("artFor"),
            web = o.optJSONObject("web")?.let { w ->
                CloudWebInfo(cover = w.str("cover")?.takeIf { it.startsWith("https://") }, album = w.str("album"), year = w.int("year"))
            },
            webFor = o.str("webFor"),
            addedMs = if (o.has("added")) o.optLong("added") else null,
        )
    }

    private fun JSONObject.str(key: String): String? = if (has(key) && !isNull(key)) optString(key) else null

    private fun JSONObject.int(key: String): Int? = if (has(key) && !isNull(key)) optInt(key) else null
}

/**
 * Pure. Walks the chosen folders breadth first with [list] (one `operations/list` per folder), bounded by folders, files
 * and depth. A chosen folder is COMPLETE only when every folder under it was listed: hitting a bound or a listing that
 * failed leaves it incomplete, and the index then keeps every file it had there ([CloudIndexPolicy.merge]).
 * [checkActive] throws to cancel (the caller's coroutine was cancelled).
 *
 * [parallelism] folders are listed at once through [listWave] (default: one by one with [list]); their results are taken
 * in queue order, so the walk, its bounds and its result are the same whatever the parallelism. [onProgress] gets the
 * folders listed and the audio files found after each wave. The best cover image of each folder (cover.jpg…,
 * [CloudIndexPolicy.folderArtRank]) is kept in [Result.folderArt].
 */
object CloudFolderWalk {
    data class Result(
        val files: List<CloudEntry>,
        val completeFolders: Set<String>,
        val foldersListed: Int,
        val failedListings: Int,
        /** Folder -> the path of its cover image. */
        val folderArt: Map<String, String> = emptyMap(),
    )

    fun walk(
        chosen: List<String>,
        list: (String) -> List<CloudEntry>,
        checkActive: () -> Unit = {},
        maxFolders: Int = CloudIndexPolicy.MAX_FOLDERS_PER_RUN,
        maxFiles: Int = CloudIndexPolicy.MAX_FILES_PER_RUN,
        maxDepth: Int = CloudIndexPolicy.MAX_DEPTH,
        parallelism: Int = 1,
        listWave: (List<String>) -> List<kotlin.Result<List<CloudEntry>>> = { dirs -> dirs.map { dir -> listOne(list, dir) } },
        onProgress: (foldersListed: Int, filesFound: Int) -> Unit = { _, _ -> },
    ): Result {
        var listed = 0
        var failed = 0
        val files = ArrayList<CloudEntry>()
        val complete = LinkedHashSet<String>()
        val art = HashMap<String, Pair<Int, String>>()
        for (root in CloudIndexPolicy.outermost(chosen)) {
            var whole = true
            val queue = ArrayDeque<Pair<String, Int>>()
            queue.addLast(root to 0)
            while (queue.isNotEmpty()) {
                checkActive()
                if (listed >= maxFolders) {
                    whole = false
                    break
                }
                val wave = ArrayList<Pair<String, Int>>()
                while (queue.isNotEmpty() && wave.size < parallelism.coerceAtLeast(1) && listed + wave.size < maxFolders) {
                    wave += queue.removeFirst()
                }
                val results = listWave(wave.map { it.first })
                wave.forEachIndexed { index, (dir, depth) ->
                    val result = results.getOrNull(index) ?: kotlin.Result.failure(IllegalStateException("no listing"))
                    val error = result.exceptionOrNull()
                    if (error is java.util.concurrent.CancellationException) throw error
                    val entries = result.getOrNull()
                    if (entries == null) {
                        failed++
                        whole = false
                        return@forEachIndexed
                    }
                    listed++
                    entries.sortedBy { it.name }.forEach { entry ->
                        when {
                            entry.isDir -> if (depth + 1 <= maxDepth) queue.addLast(entry.path to depth + 1) else whole = false
                            !CloudAudioFiles.isAudio(entry.name) -> {
                                val rank = CloudIndexPolicy.folderArtRank(entry.name)
                                if (rank != null && entry.size in 1..CloudIndexPolicy.MAX_FOLDER_ART_BYTES) {
                                    val folder = entry.path.substringBeforeLast('/', missingDelimiterValue = "")
                                    val best = art[folder]
                                    if (best == null || rank < best.first) art[folder] = rank to entry.path
                                }
                            }
                            files.size < maxFiles -> files += entry
                            else -> whole = false
                        }
                    }
                }
                onProgress(listed, files.size)
            }
            if (whole) complete += root
        }
        return Result(
            files = files,
            completeFolders = complete,
            foldersListed = listed,
            failedListings = failed,
            folderArt = art.mapValues { it.value.second },
        )
    }

    private fun listOne(list: (String) -> List<CloudEntry>, dir: String): kotlin.Result<List<CloudEntry>> = try {
        kotlin.Result.success(list(dir))
    } catch (e: java.util.concurrent.CancellationException) {
        throw e
    } catch (e: Exception) {
        kotlin.Result.failure(e)
    }
}
