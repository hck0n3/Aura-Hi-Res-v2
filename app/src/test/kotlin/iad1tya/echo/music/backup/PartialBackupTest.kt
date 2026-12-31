package iad1tya.echo.music.backup

import iad1tya.echo.music.viewmodels.BackupRestoreViewModel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Registry row 2382 (owner 2026-12-31): the local copy with only the parts picked, the shuffle's memory among them, that every Aura
 * restores by adding it to what is there. The SQL that takes parts out and adds them is RUN on the exported schema (with python3's
 * sqlite, the only one a JVM test has; without python3 those tests are skipped).
 */
class PartialBackupTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    private fun tempDir(): File = Files.createTempDirectory("aura-parts-test").toFile().also { it.deleteOnExit() }

    private val schema: JSONObject by lazy {
        val newest = File(root, "app/schemas/iad1tya.echo.music.db.InternalDatabase").listFiles()!!.maxByOrNull { it.nameWithoutExtension.toInt() }!!
        JSONObject(newest.readText()).getJSONObject("database")
    }

    private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)

    private val create: List<String> by lazy {
        schema.getJSONArray("entities").objects().flatMap { e ->
            val name = e.getString("tableName")
            (listOf(e.getString("createSql")) + (e.optJSONArray("indices")?.objects()?.map { it.getString("createSql") } ?: emptyList()))
                .map { it.replace("\${TABLE_NAME}", name) }
        }
    }

    private val columns: Map<String, List<PartialBackup.Column>> by lazy {
        schema.getJSONArray("entities").objects().associate { e ->
            e.getString("tableName") to e.getJSONArray("fields").objects().map {
                PartialBackup.Column(it.getString("columnName"), it.getString("affinity") == "TEXT", it.optBoolean("notNull") && !it.has("defaultValue"))
            }
        }
    }

    /** Fills two libraries, runs [scripts] on them (as `main`, with the other attached as `p` from the second on) and answers [ask]. */
    private fun run(mine: List<String>, theirs: List<String>, scripts: List<String>, onTheirs: List<String>, ask: List<String>): List<List<List<Any?>>> {
        val python = """
import json, sqlite3, sys
job = json.load(sys.stdin)
def new(path, rows):
    db = sqlite3.connect(path, isolation_level=None)
    for s in job["create"] + rows: db.execute(s)
    return db
import os, tempfile
d = tempfile.mkdtemp()
p = new(os.path.join(d, "p.db"), job["theirs"])
for s in job["onTheirs"]: p.execute(s)
p.execute("VACUUM"); p.close()
db = new(os.path.join(d, "m.db"), job["mine"])
db.execute("ATTACH DATABASE '%s' AS p" % os.path.join(d, "p.db"))
for s in job["scripts"]: db.execute(s)
assert db.execute("PRAGMA main.foreign_key_check").fetchall() == []
assert db.execute("PRAGMA main.integrity_check").fetchall() == [("ok",)]
print(json.dumps([db.execute(q).fetchall() for q in job["ask"]]))
"""
        val process = runCatching { ProcessBuilder("python3", "-I", "-c", python).redirectErrorStream(true).start() }.getOrNull()
        assumeTrue("python3 is not here", process != null)
        val job = JSONObject().put("create", JSONArray(create)).put("mine", JSONArray(mine)).put("theirs", JSONArray(theirs))
            .put("scripts", JSONArray(scripts)).put("onTheirs", JSONArray(onTheirs)).put("ask", JSONArray(ask))
        process!!.outputStream.use { it.write(job.toString().toByteArray()) }
        val out = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(60, TimeUnit.SECONDS))
        assertEquals(out, 0, process.exitValue())
        val answers = JSONArray(out)
        return (0 until answers.length()).map { q ->
            val rows = answers.getJSONArray(q)
            (0 until rows.length()).map { r -> rows.getJSONArray(r).let { row -> (0 until row.length()).map { row.get(it).takeIf { v -> v != JSONObject.NULL } } } }
        }
    }

    /** One row, with what the schema requires and [values] over it. */
    private fun row(table: String, vararg values: Pair<String, Any?>): String {
        val given = values.toMap()
        val all = columns.getValue(table).filter { it.required && it.name !in given && it.name != "id" }.associate { it.name to (if (it.text) "" else 0) } + given
        return "INSERT INTO \"$table\" (${all.keys.joinToString { "\"$it\"" }}) VALUES (" +
            all.values.joinToString { if (it is String) "'$it'" else it.toString() } + ")"
    }

    private fun song(id: String, vararg values: Pair<String, Any?>) = listOf(
        row("song", "id" to id, "title" to "T$id", *values),
        "INSERT OR IGNORE INTO artist (id, name, lastUpdateTime) VALUES ('UCof$id', 'A$id', 0)",
        row("song_artist_map", "songId" to id, "artistId" to "UCof$id"),
    )

    private fun library(): List<String> = song("a", "liked" to 1, "likedDate" to 5, "libraryAddToken" to "tok", "isDownloaded" to 1) + song("b") + song("c") +
        song("d", "totalPlayTime" to 900) + song("content://1", "isLocal" to 1) + listOf(
            row("artist", "id" to "UCf", "name" to "F", "bookmarkedAt" to 1, "followedByUserAt" to 1, "ytmSyncedAt" to 1),
            row("album", "id" to "MP1", "title" to "Al", "bookmarkedAt" to 1),
            row("album_artist_map", "albumId" to "MP1", "artistId" to "UCf"),
            row("playlist", "id" to "LPmine", "name" to "Mine", "bookmarkedAt" to 1, "autoDownload" to 1),
            row("playlist", "id" to "LPyoutube", "name" to "On YouTube", "browseId" to "PLyt", "bookmarkedAt" to 1),
            row("playlist", "id" to "LPout", "name" to "Out", "bookmarkedAt" to 1),
            row("playlist", "id" to "AURA_WEEKLY", "name" to "Weekly", "bookmarkedAt" to 1),
            row("playlist_song_map", "playlistId" to "LPmine", "songId" to "b", "position" to 0, "setVideoId" to "x"),
            row("playlist_song_map", "playlistId" to "LPmine", "songId" to "a", "position" to 1),
            row("playlist_song_map", "playlistId" to "LPmine", "songId" to "content://1", "position" to 2),
            row("playlist_song_map", "playlistId" to "LPyoutube", "songId" to "c", "position" to 0),
            row("playlist_song_map", "playlistId" to "LPout", "songId" to "d", "position" to 0),
            row("event", "songId" to "d", "timestamp" to 100, "playTime" to 900),
            row("playCount", "song" to "d", "year" to 2026, "month" to 12, "count" to 4),
            row("lyrics", "id" to "a", "lyrics" to "mine", "userEdited" to 1),
            row("lyrics", "id" to "b", "lyrics" to "found", "userEdited" to 0),
            row("enhanced_shuffle_played", "contextId" to "PL:LPmine", "songId" to "b", "playedAt" to 10),
            row("enhanced_shuffle_played", "contextId" to "PL:LPmine", "songId" to "a", "playedAt" to 11),
            row("enhanced_shuffle_played", "contextId" to "PL:LPyoutube", "songId" to "c", "playedAt" to 12),
            row("enhanced_shuffle_played", "contextId" to "AP:liked", "songId" to "a", "playedAt" to 13),
            row("enhanced_shuffle_context", "contextId" to "PL:LPyoutube", "lastSongId" to "c", "cycleCount" to 2),
            row("search_history", "query" to "q"),
        )

    private fun merge() = PartialBackup.mergeSql(columns, columns)

    @Test
    fun `only what was picked stays in the copy, with nothing of the account nor of the phone`() {
        val choice = BackupChoice(setOf(BackupPart.PLAYLISTS, BackupPart.SHUFFLE), setOf("LPmine", "LPyoutube", "AURA_WEEKLY"))
        val (lists, songs, artists, heard, rest, tokens) = run(
            emptyList(), library(), emptyList(), PartialBackup.trimSql(choice),
            listOf(
                "SELECT id, autoDownload FROM p.playlist ORDER BY id",
                "SELECT id, liked, likedDate FROM p.song ORDER BY id",
                "SELECT id FROM p.artist WHERE id = 'UCf' OR bookmarkedAt IS NOT NULL",
                "SELECT contextId, songId FROM p.enhanced_shuffle_played ORDER BY playedAt",
                "SELECT (SELECT COUNT(*) FROM p.event) + (SELECT COUNT(*) FROM p.lyrics) + (SELECT COUNT(*) FROM p.search_history) + (SELECT COUNT(*) FROM p.playCount) + (SELECT COUNT(*) FROM p.album)",
                "SELECT (SELECT COUNT(libraryAddToken) + SUM(isDownloaded) FROM p.song) + (SELECT COUNT(setVideoId) FROM p.playlist_song_map)",
            ),
        )
        assertEquals(listOf(listOf("LPmine", 0), listOf("LPyoutube", 0)), lists)
        assertEquals(listOf(listOf("a", 0, null), listOf("b", 0, null), listOf("c", 0, null), listOf("content://1", 0, null)), songs)
        assertTrue(artists.isEmpty())
        assertEquals("a YouTube list by the name every device knows", listOf("PL:LPmine b", "PL:LPmine a", "PL:PLyt c", "AP:liked a"), heard.map { it.joinToString(" ") })
        assertEquals(listOf(listOf(0)), rest)
        assertEquals(listOf(listOf(0)), tokens)
    }

    private operator fun <T> List<T>.component6(): T = this[5]

    @Test
    fun `adding a copy keeps everything that is here and twice is as once`() {
        val everything = BackupChoice(BackupPart.entries.toSet(), setOf("LPmine", "LPyoutube", "LPout"))
        val here = song("a") + song("z", "liked" to 1, "likedDate" to 9) + song("c") + listOf(
            row("playlist", "id" to "LPhere", "name" to "Same on YouTube", "browseId" to "PLyt", "bookmarkedAt" to 1, "autoDownload" to 1),
            row("playlist_song_map", "playlistId" to "LPhere", "songId" to "z", "position" to 0),
            row("artist", "id" to "UCf", "name" to "F", "unfollowedByUserAt" to 3),
            row("lyrics", "id" to "a", "lyrics" to "of this phone", "userEdited" to 1),
            row("event", "songId" to "z", "timestamp" to 100, "playTime" to 1),
            row("enhanced_shuffle_played", "contextId" to "PL:LPhere", "songId" to "z", "playedAt" to 1),
            row("enhanced_shuffle_context", "contextId" to "PL:LPhere", "lastSongId" to "z", "cycleCount" to 2),
            // The same number names another file on this phone.
            row("song", "id" to "content://1", "title" to "another", "isLocal" to 1),
            row("playlist", "id" to "LPfollowed", "name" to "Followed", "browseId" to "PLfol", "isEditable" to 0, "bookmarkedAt" to 1),
        ) + listOf("AL:over" to 1, "AL:later" to 0).flatMap { (list, lap) ->
            listOf(
                row("enhanced_shuffle_played", "contextId" to list, "songId" to "z", "playedAt" to 1),
                row("enhanced_shuffle_context", "contextId" to list, "cycleCount" to lap),
            )
        }
        val fromPc = listOf(
            row("enhanced_shuffle_played", "contextId" to "OL:PLyt", "songId" to "b", "playedAt" to 20),
            row("enhanced_shuffle_context", "contextId" to "OL:PLyt", "cycleCount" to 2),
            row("enhanced_shuffle_played", "contextId" to "PL:PLfol", "songId" to "b", "playedAt" to 21),
            row("enhanced_shuffle_played", "contextId" to "AL:over", "songId" to "b", "playedAt" to 22),
            row("enhanced_shuffle_played", "contextId" to "AL:later", "songId" to "b", "playedAt" to 23),
            row("enhanced_shuffle_context", "contextId" to "AL:later", "cycleCount" to 1),
        )
        val drop = listOf("new_song", "new_album", "list", "added", "start", "named", "context").map { "DROP TABLE temp.$it" }
        val got = run(
            here, library() + fromPc, merge() + drop + merge(), PartialBackup.trimSql(everything),
            listOf(
                "SELECT id, liked, likedDate, isDownloaded, libraryAddToken FROM main.song WHERE isLocal = 0 ORDER BY id",
                "SELECT id, name, autoDownload FROM main.playlist WHERE isEditable = 1 ORDER BY id",
                "SELECT playlistId, songId, position FROM main.playlist_song_map ORDER BY playlistId, position",
                "SELECT bookmarkedAt, followedByUserAt, ytmSyncedAt, unfollowedByUserAt FROM main.artist WHERE id = 'UCf'",
                "SELECT contextId, songId FROM main.enhanced_shuffle_played ORDER BY contextId, playedAt",
                "SELECT contextId, lastSongId, cycleCount FROM main.enhanced_shuffle_context WHERE contextId LIKE 'PL:%'",
                "SELECT id, lyrics FROM main.lyrics",
                "SELECT songId, playTime FROM main.event ORDER BY songId",
                "SELECT songId, artistId FROM main.song_artist_map ORDER BY songId",
                "SELECT count FROM main.playCount",
            ),
        )
        assertEquals(
            listOf(listOf("a", 1, 5, 0, null), listOf("b", 0, null, 0, null), listOf("c", 0, null, 0, null), listOf("d", 0, null, 0, null), listOf("z", 1, 9, 0, null)),
            got[0],
        )
        assertEquals(listOf(listOf("LPhere", "Same on YouTube", 1), listOf("LPmine", "Mine", 0), listOf("LPout", "Out", 0)), got[1])
        assertEquals(
            listOf(listOf("LPhere", "z", 0), listOf("LPhere", "c", 1), listOf("LPmine", "b", 0), listOf("LPmine", "a", 1), listOf("LPout", "d", 0)),
            got[2],
        )
        assertEquals(listOf(listOf(1, 1, null, null)), got[3])
        assertEquals(
            "a later lap replaces, an earlier one is over, and each list by the name it has here",
            listOf("AL:later b", "AL:over z", "AP:liked a", "OL:PLfol b", "PL:LPhere z", "PL:LPhere c", "PL:LPhere b", "PL:LPmine b", "PL:LPmine a"),
            got[4].map { it.joinToString(" ") },
        )
        assertEquals(listOf(listOf("PL:LPhere", "z", 2)), got[5])
        assertEquals(listOf(listOf("a", "of this phone")), got[6])
        assertEquals(listOf(listOf("d", 900), listOf("z", 1)), got[7])
        assertEquals(listOf("a UCofa", "b UCofb", "c UCofc", "d UCofd", "z UCofz"), got[8].map { it.joinToString(" ") })
        assertEquals(listOf(listOf(4)), got[9])
    }

    @Test
    fun `a copy from a version with fewer columns is added too`() {
        val fewer = columns.mapValues { (table, all) -> if (table == "song") all.filterNot { it.name == "videoFormatIncompatible" || it.name == "duration" } else all }
        val got = run(emptyList(), library(), PartialBackup.mergeSql(columns, fewer), emptyList(), listOf("SELECT COUNT(*), MAX(duration) FROM main.song"))
        assertEquals(listOf(listOf(4, 0)), got[0])
    }

    @Test
    fun `an older Aura finds nothing it knows inside, and this one everything`() {
        val dir = tempDir()
        val db = File(dir, "s.db").apply { writeText("db") }
        val prefs = File(dir, "shared_prefs").apply { mkdirs() }
        listOf("echo_eq_prefs", "artist_genres", "jr_license").forEach { File(prefs, "$it.xml").writeText("<map/>") }
        val choice = BackupChoice(setOf(BackupPart.TASTE, BackupPart.LYRICS), emptySet())
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            PartialBackup.writeAbout(zip, choice, 7)
            BackupRestoreViewModel.LibraryBackupZip.writeEntries(
                PartialBackup.inside(zip), db, prefs, "{}", learnedPrefs = listOf("artist_genres"), pinsJson = null, appearancePrefs = emptyList(),
            )
        }
        val entries = LinkedHashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes.toByteArray())).use { z ->
            generateSequence { z.nextEntry }.forEach { entries[it.name] = z.readBytes().toString(Charsets.UTF_8) }
        }
        assertEquals(listOf("aura_parts.json", "parts/song.db", "parts/shared_prefs/artist_genres.xml", "parts/aura_dislikes.json"), entries.keys.toList())
        assertEquals("db", entries["parts/song.db"])
        for (name in entries.keys) {
            assertNull(name, LearnedBackup.stagedPath(name))
            assertNull(name, BackupRestoreViewModel.restorablePrefFile(name))
            assertFalse(name, name in listOf("song.db", "aura_dislikes.json", "aura_pins.json"))
        }
        val about = JSONObject(entries.getValue("aura_parts.json"))
        assertEquals("[\"taste\",\"lyrics\"]", about.getJSONArray("parts").toString())
        assertEquals(1, PartialBackup.versionOf(about.toString()))
        assertEquals(2, PartialBackup.versionOf("""{"type":"aura-parts","version":2}"""))
        assertNull(PartialBackup.versionOf("[]"))
    }

    @Test
    fun `what Aura learned and the equalizer presets of this device stay`() {
        val dir = tempDir()
        val prefs = File(dir, "prefs").apply { mkdirs() }
        val files = File(dir, "files").apply { mkdirs() }
        val staged = File(dir, "staged")
        File(staged, "shared_prefs").mkdirs()
        File(staged, "files").mkdirs()
        File(prefs, "artist_genres.xml").writeText("<map><string name=\"a\">mine &amp; &lt;b&gt;\n2</string></map>")
        File(staged, "shared_prefs/artist_genres.xml").writeText("<map><string name=\"a\">theirs</string><int name=\"n\" value=\"4\" /></map>")
        File(staged, "shared_prefs/song_graph.xml").writeText("<map/>")
        File(files, "quick_skip_log.tsv").writeText("2\n3\n")
        File(staged, "files/quick_skip_log.tsv").writeText("1\n2\n")
        File(files, "song_map.bin").writeText("mine")
        File(staged, "files/song_map.bin").writeText("theirs")
        PartialBackup.keepLearned(staged, prefs, files)
        val joined = File(staged, "shared_prefs/artist_genres.xml").readText()
        assertEquals("twice is as once", joined, PartialBackup.joinPrefs(joined, joined))
        assertTrue(joined, joined.contains("mine &amp; &lt;b&gt;\n2") && joined.contains("name=\"n\"") && !joined.contains("theirs"))
        assertTrue("a store this device lacks comes whole", File(staged, "shared_prefs/song_graph.xml").isFile)
        assertEquals("1\n2\n3\n", File(staged, "files/quick_skip_log.tsv").readText())
        assertFalse(File(staged, "files/song_map.bin").exists())

        val eq = "nanosonic_eq_profiles.xml"
        File(prefs, eq).writeText("<map><string name=\"eq_profiles\">[{\"id\":\"1\",\"name\":\"mine\"},{\"id\":\"2\"}]</string></map>")
        File(prefs, "eq_device_profiles.xml").writeText("<map><string name=\"mine\">1</string><set name=\"s\"><string>x</string></set></map>")
        val outputs = File(dir, "o.xml").apply { writeText("<map><string name=\"theirs\">2</string><set name=\"s\"><string>y</string></set></map>") }
        val theirs = File(dir, eq).apply { writeText("<map><string name=\"eq_profiles\">[{\"id\":\"1\",\"name\":\"theirs\"}]</string></map>") }
        PartialBackup.keepEqualizer(mapOf(eq to theirs, "eq_device_profiles.xml" to outputs), prefs)
        assertTrue(outputs.readText().let { "mine" in it && "theirs" in it && "<string>x</string>" in it && "<string>y</string>" in it })
        val presets = JSONArray(theirs.readText().substringAfter("eq_profiles\">").substringBefore("</string>")).objects()
        assertEquals(listOf("1 theirs", "2 "), presets.map { it.getString("id") + " " + it.optString("name") })
    }

    @Test
    fun `a copy with parts is added, never put in place of the library`() {
        val restore = main("viewmodels/BackupRestoreViewModel.kt").substringAfter("fun restore(").substringBefore("private fun dbFileIntegrityOk(")
        val merged = restore.indexOf("PartialBackup.merge(library, temp)")
        assertTrue("after the copy is known to be sound and before anything live is touched", merged in restore.indexOf("validateAndPrepareRestoredDb(temp)")..restore.indexOf("database.close()"))
        assertTrue(restore.contains("if (!partial) runCatching { iad1tya.echo.music.devicesync.LibrarySyncAndroid.forgetAfterRestore(context) }"))
        assertTrue(restore.contains("json, dbReplaced = false)"))
        val screen = main("ui/screens/settings/BackupAndRestore.kt")
        assertTrue("a TV with no file picker writes to Downloads/Aura", screen.contains("viewModel.backupChosen(context, null, name, choice)"))
    }
}
