package iad1tya.echo.music.backup

import android.database.sqlite.SQLiteDatabase
import java.io.ByteArrayInputStream
import java.io.File
import java.io.StringWriter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element

/** What a copy can hold, in the order it is shown: the same parts and order as Aura for PC. [id] is written in the copy. */
enum class BackupPart(val id: String) {
    PLAYLISTS("playlists"),
    LIKES("likes"),
    HISTORY("history"),
    SHUFFLE("shuffle"),
    FOLLOWING("following"),
    TASTE("taste"),
    LYRICS("lyrics"),
    SETTINGS("settings"),
}

/** What was picked for a copy; [playlists] are the ids of the lists that go in. */
data class BackupChoice(val parts: Set<BackupPart>, val playlists: Set<String>) : java.io.Serializable

/**
 * Row 2376 (owner 2026-12-31): a copy with only the parts picked, the same file for Aura on PC, Android and TV. It is added to what
 * is there and deletes nothing. Its entries are those of the whole copy, inside [INSIDE]: a version from before this one finds none
 * it knows and leaves its library alone, instead of replacing it with the few parts of the copy.
 */
object PartialBackup {
    const val INSIDE = "parts/"

    /** Says what the file is. */
    const val ABOUT = "aura_parts.json"
    private const val TYPE = "aura-parts"
    const val VERSION = 1

    fun about(choice: BackupChoice, nowMs: Long): String = JSONObject()
        .put("type", TYPE).put("version", VERSION).put("createdAt", nowMs)
        .put("parts", JSONArray(BackupPart.entries.filter { it in choice.parts }.map { it.id }))
        .toString()

    fun writeAbout(out: ZipOutputStream, choice: BackupChoice, nowMs: Long) {
        out.putNextEntry(ZipEntry(ABOUT))
        out.write(about(choice, nowMs).toByteArray())
    }

    /** The version of the format, or null when [json] is not a copy with parts. */
    fun versionOf(json: String): Int? =
        runCatching { JSONObject(json).takeIf { it.optString("type") == TYPE }?.getInt("version") }.getOrNull()

    /** The archive that puts every entry of a whole copy inside [INSIDE]. */
    fun inside(out: ZipOutputStream): ZipOutputStream = object : ZipOutputStream(out) {
        override fun putNextEntry(e: ZipEntry) = out.putNextEntry(ZipEntry(INSIDE + e.name))
        override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
        override fun closeEntry() = out.closeEntry()
        override fun finish() = Unit
        override fun close() = Unit
    }

    /** How much there is of a part, for the screen that picks them. */
    val AMOUNTS: Map<BackupPart, String> = mapOf(
        BackupPart.LIKES to "SELECT COUNT(*) FROM song WHERE liked = 1",
        BackupPart.HISTORY to "SELECT COUNT(*) FROM event",
        BackupPart.SHUFFLE to "SELECT COUNT(*) FROM enhanced_shuffle_played",
        BackupPart.FOLLOWING to "SELECT (SELECT COUNT(*) FROM artist WHERE bookmarkedAt IS NOT NULL) + (SELECT COUNT(*) FROM album WHERE bookmarkedAt IS NOT NULL)",
        BackupPart.LYRICS to "SELECT COUNT(*) FROM lyrics WHERE userEdited = 1",
    )

    // --- the library ---------------------------------------------------------------------------------------------------------

    data class Column(val name: String, val text: Boolean, val required: Boolean)

    /** Leaves in [file], a copy of the library, only what was picked. */
    fun trim(file: File, choice: BackupChoice) = open(file).use { db ->
        inTransaction(db, trimSql(choice))
        db.execSQL("VACUUM") // what was taken out is not left in the file
    }

    /** Adds the library of a copy with parts, [parts], to [library], a copy of this device's. */
    fun merge(library: File, parts: File) = open(library).use { db ->
        val before = broken(db)
        db.execSQL("ATTACH DATABASE '${parts.path.replace("'", "''")}' AS p")
        inTransaction(db, mergeSql(columns(db, "main"), columns(db, "p")))
        check(broken(db) <= before) { "foreign key violation after the merge" }
    }

    /** Rows that name one that is not there. */
    private fun broken(db: SQLiteDatabase): Int = db.rawQuery("PRAGMA main.foreign_key_check", null).use { it.count }

    /** Whether the library of a copy brings artists its user follows. */
    fun hasFollows(parts: File): Boolean = open(parts).use { db ->
        db.rawQuery("SELECT 1 FROM artist WHERE followedByUserAt IS NOT NULL LIMIT 1", null).use { it.moveToFirst() }
    }

    private fun open(file: File) = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE)

    private fun inTransaction(db: SQLiteDatabase, statements: List<String>) {
        db.beginTransaction()
        try {
            statements.forEach(db::execSQL)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun columns(db: SQLiteDatabase, schema: String): Map<String, List<Column>> {
        val tables = db.rawQuery("SELECT name FROM $schema.sqlite_master WHERE type = 'table'", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        return tables.associateWith { table ->
            db.rawQuery("PRAGMA $schema.table_info(\"$table\")", null).use { c ->
                buildList {
                    while (c.moveToNext()) add(Column(c.getString(1), c.getString(2).equals("TEXT", true), c.getInt(3) != 0 && c.isNull(4)))
                }
            }
        }
    }

    private fun quoted(ids: Collection<String>) = ids.joinToString(",") { "'" + it.replace("'", "''") + "'" }

    internal fun trimSql(choice: BackupChoice): List<String> = buildList {
        fun has(part: BackupPart) = part in choice.parts
        if (has(BackupPart.SHUFFLE)) {
            // A list of YouTube is named by its id there, which every device knows (as DeviceSyncEngine.contextToWire).
            for (table in SHUFFLE_TABLES) {
                add(
                    "UPDATE OR IGNORE $table SET contextId = 'PL:' || (SELECT browseId FROM playlist WHERE id = substr(contextId, 4)) " +
                        "WHERE substr(contextId, 1, 3) = 'PL:' AND EXISTS " +
                        "(SELECT 1 FROM playlist WHERE id = substr(contextId, 4) AND browseId <> '')",
                )
                add(
                    "DELETE FROM $table WHERE substr(contextId, 1, 3) = 'PL:' AND EXISTS " +
                        "(SELECT 1 FROM playlist WHERE id = substr(contextId, 4) AND browseId <> '' AND browseId <> id)",
                )
            }
        } else {
            for (table in SHUFFLE_TABLES + "radio_continuation_played") add("DELETE FROM $table")
        }
        val lists = if (has(BackupPart.PLAYLISTS)) choice.playlists - AUTOMATIC else emptySet()
        add("DELETE FROM playlist WHERE id NOT IN (${quoted(lists)})")
        add("DELETE FROM playlist_song_map WHERE playlistId NOT IN (SELECT id FROM playlist)")
        if (!has(BackupPart.LIKES)) add("UPDATE song SET liked = 0, likedDate = NULL, inLibrary = NULL")
        if (!has(BackupPart.HISTORY)) {
            for (table in listOf("event", "play_outcome", "playCount", "search_history", "recognition_history")) add("DELETE FROM $table")
            add("UPDATE song SET totalPlayTime = 0")
        }
        if (!has(BackupPart.FOLLOWING)) {
            add("UPDATE artist SET bookmarkedAt = NULL, followedByUserAt = NULL")
            add("UPDATE album SET bookmarkedAt = NULL, likedDate = NULL, inLibrary = NULL")
            add("DELETE FROM upcoming_release")
        }
        add("DELETE FROM lyrics" + if (has(BackupPart.LYRICS)) " WHERE userEdited = 0" else "")
        if (!has(BackupPart.SETTINGS)) add("DELETE FROM speed_dial_item")

        // What belongs to this device or to its YouTube account, and what is found again by itself.
        add("UPDATE artist SET ytmSyncedAt = NULL, unfollowedByUserAt = NULL, unfollowConfirmedAt = NULL")
        add("UPDATE song SET libraryAddToken = NULL, libraryRemoveToken = NULL, dateDownload = NULL, isDownloaded = 0")
        add("UPDATE playlist SET autoDownload = 0")
        add("UPDATE playlist_song_map SET setVideoId = NULL")
        for (table in listOf("format", "related_song_map", "set_video_id", "release_radar")) add("DELETE FROM $table")

        // The songs, albums and artists that nothing left needs.
        add(
            "DELETE FROM song WHERE liked = 0 AND inLibrary IS NULL AND totalPlayTime = 0 " +
                "AND id NOT IN (SELECT songId FROM playlist_song_map) AND id NOT IN (SELECT songId FROM event) AND id NOT IN (SELECT id FROM lyrics)",
        )
        add("DELETE FROM song_album_map WHERE songId NOT IN (SELECT id FROM song)")
        add(
            "DELETE FROM album WHERE bookmarkedAt IS NULL AND likedDate IS NULL AND inLibrary IS NULL " +
                "AND id NOT IN (SELECT albumId FROM song_album_map) AND id NOT IN (SELECT albumId FROM song WHERE albumId IS NOT NULL)",
        )
        add("DELETE FROM song_artist_map WHERE songId NOT IN (SELECT id FROM song)")
        add("DELETE FROM album_artist_map WHERE albumId NOT IN (SELECT id FROM album)")
        add(
            "DELETE FROM artist WHERE bookmarkedAt IS NULL AND followedByUserAt IS NULL " +
                "AND id NOT IN (SELECT artistId FROM song_artist_map) AND id NOT IN (SELECT artistId FROM album_artist_map)",
        )
    }

    /**
     * What adds the tables of `p` to those of `main`, each with its [Column]s. SQLite of Android 8 (3.18): no upsert, no window
     * functions. Running it twice adds nothing the second time.
     */
    internal fun mergeSql(mine: Map<String, List<Column>>, theirs: Map<String, List<Column>>): List<String> = buildList {
        /** Copies the rows of `p.table s`: [set] gives a column its own value (null: SQLite's), and one the copy lacks is empty. */
        fun insert(table: String, where: String, set: Map<String, String?> = emptyMap(), from: String = "p.\"$table\" s") {
            val there = theirs[table]?.mapTo(HashSet()) { it.name } ?: return
            val values = mine[table].orEmpty().mapNotNull { c ->
                val value = when {
                    c.name in set -> set[c.name]
                    c.name in there -> "s.\"${c.name}\""
                    c.required -> if (c.text) "''" else "0"
                    else -> null
                }
                value?.let { c.name to it }
            }
            add(
                "INSERT OR IGNORE INTO main.\"$table\" (${values.joinToString { "\"${it.first}\"" }}) " +
                    "SELECT ${values.joinToString { it.second }} FROM $from WHERE $where",
            )
        }

        /** Of a row that is on both sides, [columns] take the copy's value where this device has none. */
        fun fill(table: String, vararg columns: String, also: String = "") = add(
            "UPDATE main.\"$table\" SET " + columns.joinToString { "$it = COALESCE($it, (SELECT s.$it FROM p.\"$table\" s WHERE s.id = main.\"$table\".id))" } +
                also + " WHERE id IN (SELECT id FROM p.\"$table\" WHERE " + columns.joinToString(" OR ") { "$it IS NOT NULL" } + ")",
        )

        // A file of the phone's own is a song only where that same file is; elsewhere its id names another one, or none.
        val sameFile = if (theirs["song"].orEmpty().any { it.name == "duration" }) " AND m.duration = p.song.duration" else ""
        add("DELETE FROM p.song WHERE isLocal <> 0 AND NOT EXISTS (SELECT 1 FROM main.song m WHERE m.id = p.song.id AND m.title = p.song.title$sameFile)")
        for ((table, id) in listOf(
            "playlist_song_map" to "songId", "event" to "songId", "play_outcome" to "songId", "playCount" to "song", "lyrics" to "id",
            "enhanced_shuffle_played" to "songId", "radio_continuation_played" to "songId",
        )) {
            if (table in theirs) add("DELETE FROM p.$table WHERE substr($id, 1, 8) = 'content:' AND $id NOT IN (SELECT id FROM p.song)")
        }

        // The songs with who plays them.
        add("CREATE TEMP TABLE new_song AS SELECT id FROM p.song WHERE isLocal = 0 AND id NOT IN (SELECT id FROM main.song)")
        add("CREATE TEMP TABLE new_album AS SELECT id FROM p.album WHERE id NOT IN (SELECT id FROM main.album)")
        val noAccount = mapOf("ytmSyncedAt" to "NULL", "unfollowedByUserAt" to "NULL", "unfollowConfirmedAt" to "NULL")
        insert("artist", "1", noAccount)
        insert("album", "1")
        insert(
            "song", "s.id IN (SELECT id FROM new_song)",
            mapOf("libraryAddToken" to "NULL", "libraryRemoveToken" to "NULL", "dateDownload" to "NULL", "isDownloaded" to "0"),
        )
        insert("song_artist_map", "s.songId IN (SELECT id FROM new_song) AND s.artistId IN (SELECT id FROM main.artist)")
        insert("song_album_map", "s.songId IN (SELECT id FROM new_song) AND s.albumId IN (SELECT id FROM main.album)")
        insert("album_artist_map", "s.albumId IN (SELECT id FROM new_album) AND s.artistId IN (SELECT id FROM main.artist)")

        fill("song", "likedDate", "inLibrary")
        add("UPDATE main.song SET liked = 1 WHERE liked = 0 AND id IN (SELECT id FROM p.song WHERE liked = 1)")
        add(
            "UPDATE main.song SET totalPlayTime = MAX(totalPlayTime, (SELECT s.totalPlayTime FROM p.song s WHERE s.id = main.song.id)) " +
                "WHERE id IN (SELECT id FROM p.song WHERE totalPlayTime > 0)",
        )
        fill("artist", "bookmarkedAt", "followedByUserAt", also = ", unfollowedByUserAt = NULL, unfollowConfirmedAt = NULL")
        fill("album", "bookmarkedAt", "likedDate", "inLibrary")

        // A list is the same one by its id or by the one YouTube gives it.
        add(
            "CREATE TEMP TABLE list AS SELECT s.id AS theirs, COALESCE((SELECT m.id FROM main.playlist m WHERE m.id = s.id), " +
                "(SELECT m.id FROM main.playlist m WHERE m.browseId <> '' AND m.browseId = s.browseId LIMIT 1), s.id) AS ours FROM p.playlist s",
        )
        insert("playlist", "s.id IN (SELECT theirs FROM list WHERE theirs = ours)", mapOf("autoDownload" to "0"))
        add(
            "UPDATE main.playlist SET bookmarkedAt = (SELECT s.bookmarkedAt FROM p.playlist s JOIN list l ON l.theirs = s.id " +
                "WHERE l.ours = main.playlist.id) WHERE bookmarkedAt IS NULL AND id IN (SELECT ours FROM list)",
        )
        // Its songs that are missing here go at the end, in their order.
        add("CREATE TEMP TABLE added (n INTEGER PRIMARY KEY, playlistId TEXT, songId TEXT)")
        add(
            "INSERT INTO added (playlistId, songId) SELECT l.ours, s.songId FROM p.playlist_song_map s JOIN list l ON l.theirs = s.playlistId " +
                "WHERE s.songId IN (SELECT id FROM main.song) AND l.ours || ' ' || s.songId NOT IN " +
                "(SELECT playlistId || ' ' || songId FROM main.playlist_song_map) ORDER BY l.ours, s.position, s.id",
        )
        add(
            "CREATE TEMP TABLE start AS SELECT playlistId, MIN(n) AS first, COALESCE((SELECT MAX(m.position) + 1 FROM main.playlist_song_map m " +
                "WHERE m.playlistId = added.playlistId), 0) AS position FROM added GROUP BY playlistId",
        )
        add(
            "INSERT INTO main.playlist_song_map (playlistId, songId, position) SELECT a.playlistId, a.songId, b.position + a.n - b.first " +
                "FROM added a JOIN start b ON b.playlistId = a.playlistId ORDER BY a.n",
        )

        fun missing(table: String, vararg key: String): String {
            fun joined(alias: String) = key.joinToString(" || ' ' || ") { "$alias.$it" }
            return "${joined("s")} NOT IN (SELECT ${joined("m")} FROM main.$table m)"
        }
        val byItself = mapOf("id" to null)
        insert("event", "s.songId IN (SELECT id FROM main.song) AND ${missing("event", "timestamp", "songId")}", byItself)
        insert("play_outcome", missing("play_outcome", "atMs", "songId"), byItself)
        insert("playCount", "1")
        add(
            "UPDATE main.playCount SET count = MAX(count, COALESCE((SELECT s.count FROM p.playCount s WHERE s.song = main.playCount.song " +
                "AND s.year = main.playCount.year AND s.month = main.playCount.month), 0))",
        )
        insert("search_history", "1", byItself)
        insert("recognition_history", missing("recognition_history", "recognizedAt", "trackId"), byItself)

        add("DELETE FROM main.lyrics WHERE userEdited = 0 AND id IN (SELECT id FROM p.lyrics WHERE userEdited = 1)")
        insert("lyrics", "s.userEdited = 1")
        insert("upcoming_release", "1")
        insert("speed_dial_item", "1")

        // What the shuffles already played, under the name each list has here (as ShuffleContexts.forPlaylist).
        add(
            "CREATE TEMP TABLE named AS SELECT c.id AS theirs, substr(c.id, 4) AS k, c.id AS ours, CASE WHEN substr(c.id, 1, 3) IN ('PL:', 'OL:') THEN COALESCE(" +
                "(SELECT ours FROM list WHERE theirs = substr(c.id, 4)), (SELECT m.id FROM main.playlist m WHERE m.id = substr(c.id, 4)), " +
                "(SELECT m.id FROM main.playlist m WHERE m.browseId IN (substr(c.id, 4), 'VL' || substr(c.id, 4)) ORDER BY m.isEditable DESC LIMIT 1)) END AS list, " +
                "COALESCE((SELECT s.cycleCount FROM p.enhanced_shuffle_context s WHERE s.contextId = c.id), 0) AS lap " +
                "FROM (SELECT contextId AS id FROM p.enhanced_shuffle_played UNION SELECT contextId FROM p.enhanced_shuffle_context) c",
        )
        add(
            "UPDATE named SET ours = (SELECT CASE WHEN m.isEditable = 0 AND m.browseId <> '' " +
                "THEN 'OL:' || (CASE WHEN substr(m.browseId, 1, 2) = 'VL' THEN substr(m.browseId, 3) ELSE m.browseId END) ELSE 'PL:' || m.id END " +
                "FROM main.playlist m WHERE m.id = named.list) WHERE list IS NOT NULL",
        )
        add("UPDATE named SET ours = 'OL:' || k WHERE list IS NULL AND substr(theirs, 1, 3) = 'PL:' AND substr(k, 1, 2) <> 'LP'")
        // As between the user's devices (ShuffleMerge): a later lap replaces, the same one adds up, an earlier one is over.
        add(
            "CREATE TEMP TABLE context AS SELECT n.theirs, n.ours, n.lap, COALESCE((SELECT m.cycleCount FROM main.enhanced_shuffle_context m " +
                "WHERE m.contextId = n.ours), 0) AS here FROM named n WHERE n.lap = (SELECT MAX(o.lap) FROM named o WHERE o.ours = n.ours)",
        )
        add("DELETE FROM context WHERE lap < here")
        for (table in SHUFFLE_TABLES) add("DELETE FROM main.$table WHERE contextId IN (SELECT ours FROM context WHERE lap > here)")
        for (table in SHUFFLE_TABLES) {
            insert(table, "1", mapOf("contextId" to "c.ours"), from = "p.$table s JOIN context c ON c.theirs = s.contextId")
        }
        insert("radio_continuation_played", "1")
    }

    private val SHUFFLE_TABLES = listOf("enhanced_shuffle_played", "enhanced_shuffle_context")

    /** The lists Aura makes and fills by itself. */
    val AUTOMATIC = setOf("LP_LIKED", "LP_DOWNLOADED", "AURA_AI_RECS", "AURA_WEEKLY")

    // --- the files -----------------------------------------------------------------------------------------------------------

    /**
     * What Aura learned here stays: of the stores a restore staged in [staged], each keeps this device's own values and only brings
     * what is missing. A store of one piece that is already here stays as it is.
     */
    fun keepLearned(staged: File, sharedPrefsDir: File, filesDir: File) {
        File(staged, "shared_prefs").listFiles()?.forEach { theirs ->
            val mine = prefFile(sharedPrefsDir, theirs.name) ?: return@forEach
            val joined = runCatching { joinPrefs(mine.readText(), theirs.readText()) }.getOrNull()
            if (joined != null) theirs.writeText(joined) else theirs.delete()
        }
        File(staged, "files").listFiles()?.forEach { theirs ->
            val mine = File(filesDir, theirs.name).takeIf { it.isFile } ?: return@forEach
            if (theirs.name in LOGS) {
                theirs.writeText((theirs.readLines() + mine.readLines()).distinct().joinToString("") { it + "\n" })
            } else {
                theirs.delete()
            }
        }
    }

    /**
     * The equalizer of a copy, [theirs] (file name to extracted file), with what this device has and it lacks: presets, the EQ of
     * each output and the favourites. What is in both comes as in the copy.
     */
    fun keepEqualizer(theirs: Map<String, File>, sharedPrefsDir: File) {
        for (name in listOf("nanosonic_eq_profiles.xml", "eq_device_profiles.xml", "echo_eq_prefs.xml")) {
            val copy = theirs[name] ?: continue
            val mine = prefFile(sharedPrefsDir, name) ?: continue
            copy.writeText(joinPrefs(copy.readText(), mine.readText()) { key, a, b -> if (key == "eq_profiles") joinById(a, b) else a })
        }
    }

    /** Android keeps the last whole version of a preference as `.bak` while it writes the next. */
    private fun prefFile(dir: File, name: String): File? = listOf(File(dir, "$name.bak"), File(dir, name)).firstOrNull { it.isFile }

    private val LOGS = setOf("quick_skip_log.tsv", "soft_like_log.tsv", "suggestion_memory.tsv")

    private fun joinById(first: String, second: String): String {
        val out = JSONArray(first)
        val ids = (0 until out.length()).mapTo(HashSet()) { out.getJSONObject(it).optString("id") }
        val more = JSONArray(second)
        for (i in 0 until more.length()) more.getJSONObject(i).let { if (it.optString("id") !in ids) out.put(it) }
        return out.toString()
    }

    /** Two files of preferences as one: [first] with the keys only [second] has; [both] decides a text that is in the two. */
    internal fun joinPrefs(first: String, second: String, both: (key: String, first: String, second: String) -> String = { _, a, _ -> a }): String {
        fun parse(text: String) = require("<!DOCTYPE" !in text).let {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(text.toByteArray()))
        }
        fun entries(map: Element) = (0 until map.childNodes.length).mapNotNull { map.childNodes.item(it) as? Element }
        val out = parse(first)
        val here = entries(out.documentElement).associateBy { it.getAttribute("name") }
        for (theirs in entries(parse(second).documentElement)) {
            val key = theirs.getAttribute("name")
            val mine = here[key]
            if (mine == null) out.documentElement.appendChild(out.importNode(theirs, true))
            else if (mine.tagName == "string" && theirs.tagName == "string") mine.textContent = both(key, mine.textContent, theirs.textContent)
            else if (mine.tagName == "set" && theirs.tagName == "set") {
                val there = entries(mine).mapTo(HashSet()) { it.textContent }
                entries(theirs).filter { it.textContent !in there }.forEach { mine.appendChild(out.importNode(it, true)) }
            }
        }
        return StringWriter().also { TransformerFactory.newInstance().newTransformer().transform(DOMSource(out), StreamResult(it)) }.toString()
    }
}
