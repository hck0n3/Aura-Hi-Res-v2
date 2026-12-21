package iad1tya.echo.music.cloud

import iad1tya.echo.music.db.entities.Song
import java.text.Normalizer
import java.util.Locale

/*
 * Owner 2026-12-21 («el apartado de música en la nube quiero que sea como otro reproductor donde se pueda explorar por álbumes,
 * carpetas y canciones, bien ordenado como un reproductor de música en nube profesional») — Biblioteca ▸ «Nube», the pure part:
 * the cloud's songs (library rows, row 891) as albums, artists, folders and sorted, filtered or searched songs. Tested on the
 * JVM; built off the main thread by CloudLibraryViewModel. Nothing here reads the network.
 */

enum class CloudSongSort { NAME, ARTIST, ALBUM, ADDED, LENGTH, PLAY_TIME }

enum class CloudAlbumSort { NAME, ARTIST, ADDED, YEAR, SONG_COUNT }

enum class CloudArtistSort { NAME, SONG_COUNT }

enum class CloudSongFilter { ALL, LIKED, DOWNLOADED, LOSSLESS }

/** An album of the cloud. [addedAt] = when its newest file came to the cloud ([CloudFileRecord.addedMs], else the file's date). */
data class CloudAlbumRow(
    val id: String,
    val title: String,
    val artist: String,
    val year: Int?,
    val songCount: Int,
    val addedAt: Long?,
    val thumbnailUrl: String?,
)

/** An artist of the cloud. [artist] is the library's row, for its photo; [coverUrl] = one of its songs' covers. */
data class CloudArtistRow(
    val artist: iad1tya.echo.music.db.entities.ArtistEntity,
    val songCount: Int,
    val albumCount: Int,
    val coverUrl: String?,
) {
    val id: String get() = artist.id
    val name: String get() = artist.name
}

object CloudText {
    private val MARKS = Regex("\\p{Mn}+")
    private val DIGITS = Regex("\\d+")
    private val SPACES = Regex("\\s+")

    /** Lower case and without accents: «Canción» and «cancion» are the same text. */
    fun fold(text: String): String = MARKS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase(Locale.ROOT).trim()

    /** The order people expect: no accents, no case, and numbers by their value («2 - b» before «10 - a»). */
    fun orderKey(text: String): String = DIGITS.replace(fold(text)) { it.value.trimStart('0').padStart(12, '0') }

    fun words(query: String): List<String> = fold(query).split(SPACES).filter(String::isNotEmpty)
}

/**
 * The folders of the cloud, as they are there. The first level is the cloud itself («OneDrive», «Dropbox»). Built once per
 * index, so opening a folder costs nothing however big the library is.
 */
class CloudFolderTree private constructor(private val nodes: Map<String, Node>) {
    data class Folder(val path: String, val name: String, val songCount: Int, val folderCount: Int)

    private class Node(val path: String) {
        val children = LinkedHashSet<String>()
        val songs = ArrayList<Pair<String, String>>()
        var total = 0
    }

    val isEmpty: Boolean get() = nodes.getValue(ROOT).total == 0

    fun has(path: String): Boolean = path in nodes

    fun folder(path: String): Folder? = nodes[path]?.let { Folder(it.path, nameOf(it.path), it.total, it.children.size) }

    /** The folders right inside [path], by name. */
    fun subfolders(path: String): List<Folder> = nodes[path]?.children.orEmpty().mapNotNull(::folder)

    /** The songs right inside [path], by file name (track 2 before track 10). */
    fun songsIn(path: String): List<String> = nodes[path]?.songs.orEmpty().map { it.first }

    /** Every song of [path] and what is under it, folder by folder, each in its own order. */
    fun songsUnder(path: String): List<String> {
        val out = ArrayList<String>()
        val pending = ArrayDeque<String>()
        pending.addLast(path)
        while (pending.isNotEmpty()) {
            val node = nodes[pending.removeLast()] ?: continue
            node.songs.mapTo(out) { it.first }
            node.children.reversed().forEach(pending::addLast)
        }
        return out
    }

    /** Where the view opens: past every folder that holds nothing but one folder («OneDrive ▸ Música»). */
    fun start(): String {
        var node = nodes.getValue(ROOT)
        while (node.songs.isEmpty() && node.children.size == 1) node = nodes.getValue(node.children.first())
        return node.path
    }

    /** [path] when it still exists, else the nearest folder above it that does (a sync may have removed it). */
    fun nearest(path: String): String {
        var at = path
        while (at !in nodes) at = parent(at)
        return at
    }

    /** Folders whose own name has every word of [words]. */
    fun search(words: List<String>, limit: Int): List<Folder> =
        if (words.isEmpty()) {
            emptyList()
        } else {
            nodes.keys.asSequence().filter { it != ROOT }
                .filter { path -> CloudText.fold(nameOf(path)).let { name -> words.all(name::contains) } }
                .mapNotNull(::folder).take(limit).toList()
        }

    companion object {
        const val ROOT = ""

        fun nameOf(path: String): String = path.substringAfterLast('/')

        fun parent(path: String): String = path.substringBeforeLast('/', "")

        /** [path] and every folder above it, from the cloud down: the breadcrumb. */
        fun trail(path: String): List<String> =
            if (path.isEmpty()) emptyList() else generateSequence(path) { parent(it).takeIf(String::isNotEmpty) }.toList().reversed()

        /** Of [records], the files the library has as songs ([songIds]). */
        fun of(records: List<CloudFileRecord>, songIds: Set<String>): CloudFolderTree {
            val nodes = LinkedHashMap<String, Node>()
            nodes[ROOT] = Node(ROOT)
            fun node(path: String): Node = nodes[path] ?: Node(path).also {
                nodes[path] = it
                node(parent(path)).children += path
            }
            records.forEach { record ->
                if (record.id !in songIds) return@forEach
                val cloud = CloudProvider.ofRemote(record.remote)?.label ?: record.remote
                val path = if (record.folder.isEmpty()) cloud else "$cloud/${record.folder}"
                node(path).songs += record.id to CloudText.orderKey(record.fileName)
                var up: String? = path
                while (up != null) {
                    node(up).total++
                    up = if (up == ROOT) null else parent(up)
                }
            }
            nodes.values.forEach { node ->
                node.songs.sortBy { it.second }
                val ordered = node.children.sortedBy { CloudText.orderKey(nameOf(it)) }
                node.children.clear()
                node.children += ordered
            }
            return CloudFolderTree(nodes)
        }
    }
}

/** Everything the cloud's own player shows, from the library's rows and the index on disk. */
class CloudBrowse(
    val songs: List<Song>,
    private val records: List<CloudFileRecord>,
    recentIds: List<String>,
    /** The one shown before: a like, a download or a song just heard changes only the shelves, so the rest is taken from it. */
    previous: CloudBrowse? = null,
) {
    /** Only while this one is built: kept, each would hold the one before it. */
    private var base: CloudBrowse? = previous?.takeIf { it.records === records && sameLibrary(it.songs, songs) }

    val byId: Map<String, Song> = songs.associateBy { it.id }

    /** When each song came to the cloud: the index that first saw it, else the file's own date. */
    val addedMs: Map<String, Long> = base?.addedMs ?: buildMap { records.forEach { r -> (r.addedMs ?: r.modTimeMs)?.let { put(r.id, it) } } }
    val folders: CloudFolderTree = base?.folders ?: CloudFolderTree.of(records, byId.keys)
    val albums: List<CloudAlbumRow> = base?.albums ?: albumsOf(songs, records, addedMs)
    val artists: List<CloudArtistRow> = base?.artists ?: artistsOf(songs)
    val totalSeconds: Long = songs.sumOf { it.song.duration.coerceAtLeast(0).toLong() }

    /** «Seguir escuchando»: the cloud's songs heard last, newest first. */
    val recent: List<Song> = recentIds.mapNotNull(byId::get).take(SHELF)
    val newAlbums: List<CloudAlbumRow> = sortAlbums(albums.filter { it.addedAt != null }, CloudAlbumSort.ADDED, descending = true).take(SHELF)
    val newSongs: List<Song> = songs.filter { it.id in addedMs }.sortedByDescending { addedMs[it.id] }.take(SHELF)
    val mostPlayed: List<Song> = songs.filter { it.song.totalPlayTime > 0L }.sortedByDescending { it.song.totalPlayTime }.take(SHELF)
    val liked: List<Song> = songs.filter { it.song.liked }.sortedByDescending { it.song.likedDate }.take(SHELF)
    val downloaded: List<Song> = songs.filter { it.song.isDownloaded }.sortedByDescending { it.song.dateDownload }.take(SHELF)

    private val searchText: Lazy<Map<String, String>> = base?.searchText ?: lazy {
        songs.associate { s -> s.id to CloudText.fold((listOf(s.song.title, s.song.albumName.orEmpty()) + s.artists.map { it.name }).joinToString(" ")) }
    }

    init {
        base = null
    }

    data class Found(
        val query: String = "",
        val songs: List<Song> = emptyList(),
        val albums: List<CloudAlbumRow> = emptyList(),
        val artists: List<CloudArtistRow> = emptyList(),
        val folders: List<CloudFolderTree.Folder> = emptyList(),
    ) {
        val isEmpty: Boolean get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty() && folders.isEmpty()
    }

    /** Every word of [query], in any order, with or without accents. A blank query finds nothing. */
    fun search(query: String): Found {
        val words = CloudText.words(query)
        if (words.isEmpty()) return Found(query)
        val text = searchText.value
        fun hit(where: String) = words.all(where::contains)
        return Found(
            query = query,
            songs = songs.filter { hit(text.getValue(it.id)) },
            albums = albums.filter { hit(CloudText.fold("${it.title} ${it.artist}")) }.take(SHELF),
            artists = artists.filter { hit(CloudText.fold(it.name)) }.take(SHELF),
            folders = folders.search(words, SHELF),
        )
    }

    companion object {
        /** Cards of one shelf. */
        const val SHELF = 20

        fun filterSongs(songs: List<Song>, filter: CloudSongFilter): List<Song> = when (filter) {
            CloudSongFilter.ALL -> songs
            CloudSongFilter.LIKED -> songs.filter { it.song.liked }
            CloudSongFilter.DOWNLOADED -> songs.filter { it.song.isDownloaded }
            CloudSongFilter.LOSSLESS -> songs.filter { CloudAudioFiles.isLosslessMime(it.format?.mimeType) }
        }

        /** [songs] in [sort]'s order; what a song lacks (a date, an album) goes last whatever the direction. */
        fun sortSongs(songs: List<Song>, sort: CloudSongSort, descending: Boolean, addedMs: Map<String, Long>): List<Song> = when (sort) {
            CloudSongSort.NAME -> ordered(songs, descending) { CloudText.orderKey(it.song.title) }
            CloudSongSort.ARTIST -> ordered(songs, descending) { s -> s.artists.firstOrNull()?.name?.let(CloudText::orderKey) }
            CloudSongSort.ALBUM -> ordered(songs, descending) { s -> s.song.albumName?.let(CloudText::orderKey) }
            CloudSongSort.ADDED -> ordered(songs, descending) { addedMs[it.id] }
            CloudSongSort.LENGTH -> ordered(songs, descending) { s -> s.song.duration.takeIf { it > 0 } }
            CloudSongSort.PLAY_TIME -> ordered(songs, descending) { it.song.totalPlayTime }
        }

        fun sortAlbums(albums: List<CloudAlbumRow>, sort: CloudAlbumSort, descending: Boolean): List<CloudAlbumRow> = when (sort) {
            CloudAlbumSort.NAME -> ordered(albums, descending) { CloudText.orderKey(it.title) }
            CloudAlbumSort.ARTIST -> ordered(albums, descending) { a -> a.artist.takeIf(String::isNotEmpty)?.let(CloudText::orderKey) }
            CloudAlbumSort.ADDED -> ordered(albums, descending) { it.addedAt }
            CloudAlbumSort.YEAR -> ordered(albums, descending) { it.year }
            CloudAlbumSort.SONG_COUNT -> ordered(albums, descending) { it.songCount }
        }

        /** Each key is computed once; ties keep the order of [items] (the library's, by title). */
        private fun <T, K : Comparable<K>> ordered(items: List<T>, descending: Boolean, key: (T) -> K?): List<T> {
            val (with, without) = items.map { it to key(it) }.partition { it.second != null }
            val sorted = if (descending) with.sortedByDescending { it.second } else with.sortedBy { it.second }
            return sorted.map { it.first } + without.map { it.first }
        }

        /** Artists by name (as [items] come) or by how many songs they have here. */
        fun sortArtists(items: List<CloudArtistRow>, sort: CloudArtistSort, descending: Boolean): List<CloudArtistRow> = when (sort) {
            CloudArtistSort.NAME -> if (descending) items.asReversed() else items
            CloudArtistSort.SONG_COUNT -> ordered(items, descending) { it.songCount }
        }

        /** The same songs with the same names, albums, artists and covers: nothing of what albums, artists, folders and search are made of changed. */
        private fun sameLibrary(a: List<Song>, b: List<Song>): Boolean = a.size == b.size && a.indices.all { i ->
            val x = a[i]
            val y = b[i]
            x === y || (
                x.id == y.id && x.song.title == y.song.title && x.song.albumId == y.song.albumId && x.song.albumName == y.song.albumName &&
                    x.song.year == y.song.year && x.song.thumbnailUrl == y.song.thumbnailUrl && x.artists == y.artists
                )
        }

        private fun albumsOf(songs: List<Song>, records: List<CloudFileRecord>, addedMs: Map<String, Long>): List<CloudAlbumRow> {
            val albumArtist = records.mapNotNull { r -> r.tags?.albumArtist?.trim()?.takeIf(String::isNotEmpty)?.let { r.id to it } }.toMap()
            val rows = songs.filter { it.song.albumId != null }.groupBy { it.song.albumId!! }.map { (id, tracks) ->
                CloudAlbumRow(
                    id = id,
                    title = tracks.firstNotNullOfOrNull { it.song.albumName }.orEmpty(),
                    // The album's own artist when its files say it; otherwise the one most of its songs are by.
                    artist = tracks.firstNotNullOfOrNull { albumArtist[it.id] }
                        ?: tracks.mapNotNull { it.artists.firstOrNull()?.name }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key.orEmpty(),
                    year = tracks.firstNotNullOfOrNull { it.song.year },
                    songCount = tracks.size,
                    addedAt = tracks.mapNotNull { addedMs[it.id] }.maxOrNull(),
                    thumbnailUrl = tracks.firstNotNullOfOrNull { it.song.thumbnailUrl },
                )
            }
            return sortAlbums(rows, CloudAlbumSort.NAME, descending = false)
        }

        private fun artistsOf(songs: List<Song>): List<CloudArtistRow> {
            val byArtist = LinkedHashMap<String, Pair<iad1tya.echo.music.db.entities.ArtistEntity, MutableList<Song>>>()
            songs.forEach { song -> song.artists.distinctBy { it.id }.forEach { a -> byArtist.getOrPut(a.id) { a to ArrayList() }.second += song } }
            return byArtist.values.map { (artist, tracks) ->
                CloudArtistRow(
                    artist = artist,
                    songCount = tracks.size,
                    albumCount = tracks.mapNotNullTo(HashSet()) { it.song.albumId }.size,
                    coverUrl = tracks.firstNotNullOfOrNull { it.song.thumbnailUrl },
                )
            }.sortedBy { CloudText.orderKey(it.name) }
        }
    }
}
