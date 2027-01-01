package iad1tya.echo.music.backup

import iad1tya.echo.music.viewmodels.BackupRestoreViewModel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.ObjectOutputStream
import java.nio.file.Files
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1669 (owner 2026-12-18, «que todo lo que aprende se queda en el cel y en las copias de seguridad», «Meterlo
 * todo»): what Aura learned travels in the in-app backup and comes back after a restore, the owner's only, staged and applied at
 * the next start, and an older backup without it restores as before (nothing is wiped).
 */
class LearnedBackupGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun tempDir(): File = Files.createTempDirectory("aura-learned-test").toFile().also { it.deleteOnExit() }

    private fun noRepeatBytes(vararg payload: Any): ByteArray =
        ByteArrayOutputStream().also { b -> ObjectOutputStream(b).use { it.writeObject(arrayListOf(*payload)) } }.toByteArray()

    private fun plainNoRepeat() = noRepeatBytes(
        arrayListOf("dQw4w9WgXcQ"), arrayListOf("song|artist"), arrayListOf(1_700_000_000_000L), arrayListOf(1_700_000_000_000L),
    )

    @Test
    fun `every learned store is named where it is written, as the owner's, and passes the exclusion list`() {
        val sources = mapOf(
            "continuation_skip_memory" to "reco/ContinuationSkipMemory.kt",
            "artist_style_memory" to "reco/ArtistStyleMemory.kt",
            "artist_language_memory" to "reco/ArtistLanguageMemory.kt",
            "seed_artist_study" to "reco/SeedArtistStudy.kt",
            "song_graph" to "reco/SongGraphCache.kt",
            "artist_genres" to "reco/GenreCache.kt",
            "artist_itunes_record_genre" to "reco/GenreCache.kt",
            "artist_itunes_id" to "reco/GenreCache.kt",
            "listenbrainz_similar" to "reco/ListenBrainzSimilar.kt",
            "musicbrainz_artist_style" to "reco/ListenBrainzSimilar.kt",
            "musicbrainz_artist_faith" to "reco/ListenBrainzSimilar.kt",
            "artist_lastfm_listeners" to "reco/ArtistPopularity.kt",
            "artist_lastfm_style" to "reco/ArtistTagStyles.kt",
            "artist_lastfm_christian" to "reco/ArtistTagStyles.kt",
            "artist_lastfm_lane" to "reco/ArtistTagStyles.kt",
            "deezer_related" to "reco/DeezerRelated.kt",
            "song_chain_memory" to "reco/SongChainMemory.kt",
            "route_taste" to "reco/RouteTaste.kt",
            "home_impressions" to "reco/HomeImpressions.kt",
            "release_alerts" to "releaseradar/ReleaseAlerts.kt",
            "artist_taste_edits" to "reco/ArtistTasteEdits.kt",
            "queue_hit_stats" to "reco/QueueHitStats.kt",
            "queue_tuning" to "reco/QueueTuning.kt",
            "queue_model" to "reco/QueueModel.kt",
            "listenbrainz_similar_tracks" to "reco/ListenBrainzTracks.kt",
            "user_artist_faith" to "reco/UserFaith.kt",
            "search_memory" to "reco/SearchMemory.kt",
        )
        assertEquals(sources.keys.toList(), LearnedBackup.PREFS)
        for ((name, file) in sources) {
            assertTrue("$name in $file", Regex("""const val \w*PREFS = "$name"""").containsMatchIn(main(file)))
            assertTrue(name, BackupExclusions.allows("shared_prefs/$name.xml"))
        }
        assertTrue(main("reco/QuickSkipLog.kt").contains("const val FILE_NAME = \"quick_skip_log.tsv\""))
        assertTrue(main("playback/MusicService.kt").contains("const val PERSISTENT_NO_REPEAT_FILE = \"persistent_no_repeat.data\""))
        assertTrue(main("playback/SameSongTwinMemory.kt").contains("const val FILE_NAME = \"same_song_twins.txt\""))
        // Row 1675: the soft likes (playlist, download, share, lyrics, replay, volume) are learned too.
        assertTrue(main("reco/SoftLikeLog.kt").contains("const val FILE_NAME = \"soft_like_log.tsv\""))
        // Row 2080: the suggestions turned down or seen, per list.
        assertTrue(main("reco/SuggestionMemory.kt").contains("const val FILE_NAME = \"suggestion_memory.tsv\""))
        // Row 1691: what the audio models learned of each song and the songs his sound taste learned from.
        assertTrue(main("sound/SoundStore.kt").contains("const val FILE_NAME = \"sound_embeddings.bin\""))
        assertTrue(main("sound/SoundStore.kt").contains("const val TASTE_FILE = \"sound_taste_log.tsv\""))
        // The transitions learn too: each song's tempo, beats, intro and ending, and where its music really ends.
        assertTrue(main("playback/DjTrackFactsStore.kt").contains("const val FILE_NAME = \"dj_track_facts.tsv\""))
        assertTrue(main("playback/TailSilenceHintStore.kt").contains("const val FILE_NAME = \"tail_silence_hints.tsv\""))
        // Row 1907: his sessions' map.
        assertTrue(main("reco/SongMap.kt").contains("const val FILE_NAME = \"song_map.bin\""))
        assertTrue(main("reco/SongMap.kt").contains("const val RESET_FILE = \"song_map_reset.txt\""))
        assertEquals(
            listOf(
                "quick_skip_log.tsv", "persistent_no_repeat.data", "same_song_twins.txt", "soft_like_log.tsv", "suggestion_memory.tsv",
                "sound_embeddings.bin", "sound_taste_log.tsv", "dj_track_facts.tsv", "tail_silence_hints.tsv",
                "song_map.bin", "song_map_reset.txt",
            ),
            LearnedBackup.FILES,
        )
        for (name in LearnedBackup.FILES) assertTrue(name, BackupExclusions.allows("learned/$name"))
        for (name in LearnedBackup.PREFS + LearnedBackup.FILES) {
            assertFalse("never the guest's", name.contains("guest"))
            assertFalse("never the licence or a live store", name in listOf("jr_license", "aura_live_radio", "aura_edge", "device_sync_state"))
        }
    }

    @Test
    fun `a copy carries the learned stores and restoring it brings them back byte for byte, the guest's never`() {
        val src = tempDir()
        val db = File(src, "snapshot.db").apply { writeBytes(ByteArray(512) { it.toByte() }) }
        val prefs = File(src, "shared_prefs").apply { mkdirs() }
        val files = File(src, "files").apply { mkdirs() }
        LearnedBackup.PREFS.forEach { File(prefs, "$it.xml").writeText("<map><string name=\"k\">$it</string></map>") }
        LearnedBackup.PREFS.forEach { File(prefs, "${it}__guest.xml").writeText("guest") }
        File(files, "quick_skip_log.tsv").writeText("a\tb\n")
        File(files, "persistent_no_repeat.data").writeBytes(plainNoRepeat())
        File(files, "same_song_twins.txt").writeText("aaa bbb\n")
        File(files, "soft_like_log.tsv").writeText("s\tUCa\tA\t1\tshare\n")
        File(files, "suggestion_memory.tsv").writeText("p1\tREJECTED\ts\t1\n")
        File(files, "sound_embeddings.bin").writeBytes(ByteArray(64) { (it * 7).toByte() })
        File(files, "sound_taste_log.tsv").writeText("dQw4w9WgXcQ\tH\t1\n")
        File(files, "dj_track_facts.tsv").writeText("dQw4w9WgXcQ\tdur=200000\tbpmA=120.0000\n")
        File(files, "tail_silence_hints.tsv").writeText("dQw4w9WgXcQ\t3500\t200000\n")
        File(files, "song_map.bin").writeBytes(ByteArray(32) { (it * 3).toByte() })
        File(files, "song_map_reset.txt").writeText("1766000000000")
        File(files, "guest_profile").mkdirs()
        File(files, "guest_profile/quick_skip_log.tsv").writeText("guest")

        val zip = ByteArrayOutputStream().also { b ->
            ZipOutputStream(b).use {
                BackupRestoreViewModel.LibraryBackupZip.writeEntries(it, db, prefs, null, learnedPrefs = LearnedBackup.PREFS, learnedFilesDir = files)
            }
        }.toByteArray()

        val part = File(tempDir(), LearnedBackup.PENDING_DIR)
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(zip)).use { input ->
            var e = input.nextEntry
            while (e != null) {
                names += e.name
                LearnedBackup.stagedPath(e.name)?.let { assertTrue(e!!.name, LearnedBackup.stage(part, it, input)) }
                e = input.nextEntry
            }
        }
        assertEquals(
            listOf("song.db") + LearnedBackup.PREFS.map { "shared_prefs/$it.xml" } + LearnedBackup.FILES.map { "learned/$it" },
            names,
        )
        assertFalse(names.any { it.contains("guest") })

        val dest = tempDir()
        val destPrefs = File(dest, "shared_prefs")
        val destFiles = File(dest, "files")
        assertEquals(LearnedBackup.PREFS.size + LearnedBackup.FILES.size, LearnedBackup.applyPending(part, destPrefs, destFiles))
        LearnedBackup.PREFS.forEach { assertArrayEquals(it, File(prefs, "$it.xml").readBytes(), File(destPrefs, "$it.xml").readBytes()) }
        LearnedBackup.FILES.forEach { assertArrayEquals(it, File(files, it).readBytes(), File(destFiles, it).readBytes()) }
        assertFalse("the staging folder is gone", part.exists())
    }

    @Test
    fun `without the learned stores a copy is what it was, and an old copy wipes nothing`() {
        val src = tempDir()
        val db = File(src, "snapshot.db").apply { writeBytes(ByteArray(16)) }
        val prefs = File(src, "shared_prefs").apply { mkdirs() }
        File(prefs, "artist_genres.xml").writeText("x")
        val zip = ByteArrayOutputStream().also { b -> ZipOutputStream(b).use { BackupRestoreViewModel.LibraryBackupZip.writeEntries(it, db, prefs) } }
        ZipInputStream(ByteArrayInputStream(zip.toByteArray())).use { assertEquals("song.db", it.nextEntry.name); assertNull(it.nextEntry) }

        val dest = tempDir()
        val live = File(dest, "shared_prefs").apply { mkdirs() }
        File(live, "artist_genres.xml").writeText("live")
        File(live, "song_graph.xml").writeText("live graph")
        assertEquals("nothing staged, nothing applied", 0, LearnedBackup.applyPending(File(dest, LearnedBackup.PENDING_DIR), live, File(dest, "files")))
        val part = File(dest, LearnedBackup.PENDING_DIR)
        LearnedBackup.stage(part, "shared_prefs/artist_genres.xml", ByteArrayInputStream("restored".toByteArray()))
        File(live, "artist_genres.xml.bak").writeText("stale")
        assertEquals(1, LearnedBackup.applyPending(part, live, File(dest, "files")))
        assertEquals("restored", File(live, "artist_genres.xml").readText())
        assertFalse("Android would reload the stale .bak instead", File(live, "artist_genres.xml.bak").exists())
        assertEquals("a store the backup lacks is untouched", "live graph", File(live, "song_graph.xml").readText())
    }

    @Test
    fun `only learned entries are staged, by their own name, and a foreign no-repeat file is refused`() {
        assertEquals("shared_prefs/artist_genres.xml", LearnedBackup.stagedPath("shared_prefs/artist_genres.xml"))
        assertEquals("shared_prefs/artist_genres.xml", LearnedBackup.stagedPath("shared_prefs/../../artist_genres.xml"))
        assertEquals("files/same_song_twins.txt", LearnedBackup.stagedPath("learned/same_song_twins.txt"))
        assertNull("the EQ keeps its own route", LearnedBackup.stagedPath("shared_prefs/echo_eq_prefs.xml"))
        assertNull(LearnedBackup.stagedPath("shared_prefs/jr_license.xml"))
        assertNull(LearnedBackup.stagedPath("shared_prefs/artist_genres__guest.xml"))
        assertNull(LearnedBackup.stagedPath("learned/song.db"))
        assertNull(LearnedBackup.stagedPath("learned/persistent_queue.data"))
        assertNull(LearnedBackup.stagedPath("files/quick_skip_log.tsv"))

        val part = tempDir()
        assertTrue(LearnedBackup.stage(part, "files/persistent_no_repeat.data", ByteArrayInputStream(plainNoRepeat())))
        assertFalse(LearnedBackup.stage(part, "files/persistent_no_repeat.data", ByteArrayInputStream(noRepeatBytes(java.util.Date(0)))))
        assertFalse(LearnedBackup.stage(part, "files/persistent_no_repeat.data", ByteArrayInputStream("not java".toByteArray())))
        assertFalse(File(part, "files/persistent_no_repeat.data.tmp").exists())
    }

    @Test
    fun `the owner's copy only, staged by the restore and applied at the next start before anything opens it`() {
        val vm = main("viewmodels/BackupRestoreViewModel.kt")
        val write = vm.substringAfter("fun write(context: Context, database: MusicDatabase, uri: Uri) {").substringBefore("internal fun writeEntries(")
        assertTrue(write.contains("val owner = !iad1tya.echo.music.utils.GuestProfile.active"))
        assertTrue(write.contains("learnedPrefs = if (owner) iad1tya.echo.music.backup.LearnedBackup.PREFS else emptyList(),"))
        assertTrue(write.contains("learnedFilesDir = if (owner) context.filesDir else null,"))
        val restore = vm.substringAfter("fun restore(context: Context, uri: Uri) {").substringBefore("private fun dbFileIntegrityOk(")
        assertTrue("the guest never restores", restore.indexOf("if (iad1tya.echo.music.utils.GuestProfile.active) {") < restore.indexOf("learnedPart"))
        assertTrue(restore.contains("LearnedBackup.PENDING_DIR + \".part\""))
        // Committed only after the database step and the EQ prefs; a rollback or a failure throws the staged copy away.
        val commit = restore.indexOf("if (!learnedPart.renameTo(pending))")
        assertTrue(commit > restore.indexOf("// ---- 3b."))
        assertTrue(restore.substringAfter("// ROLLBACK").substringBefore("restartApp(context)").contains("learnedPart.deleteRecursively()"))
        assertTrue(restore.substringAfter("}.onFailure { e ->").contains("runCatching { learnedPart.deleteRecursively() }"))
        assertFalse("never written live", restore.substringAfter("// ---- 3b.").substringBefore("cleanupRestoreTemps(").contains("LearnedBackup"))

        val app = main("App.kt")
        val attach = app.substringAfter("override fun attachBaseContext(base: Context) {").substringBefore("\n    }\n")
        val apply = attach.indexOf("LearnedBackup.applyPending(")
        assertTrue(apply > attach.indexOf("iad1tya.echo.music.utils.GuestProfile.init(base)"))
        assertTrue(apply < attach.indexOf("super.attachBaseContext("))
        assertTrue(attach.contains("if (!iad1tya.echo.music.utils.GuestProfile.active) {"))

        // Google's cloud backup and device transfer stay as they were (HALLAZGO-016).
        for (rules in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val xml = File(root, "app/src/main/res/xml/$rules").readText()
            assertFalse(rules, xml.contains("pending_learned_restore") || xml.contains("<include"))
        }
    }

    /** Review 2026-12-18: the staging folder is never copied by Google, a cut copy never breaks a store, a mid-write pref is read whole. */
    @Test
    fun `the staged stores stay out of Google's backup and land whole`() {
        assertTrue(LearnedBackup.PENDING_DIR.startsWith("no_backup/"))
        val lb = main("backup/LearnedBackup.kt")
        assertTrue(lb.contains("val temp = File(dest, f.name + \".restore.tmp\")"))
        assertTrue(lb.contains("if (!temp.renameTo(File(dest, f.name))) throw java.io.IOException(\"rename failed\")"))
        val dest = tempDir()
        val pending = File(dest, LearnedBackup.PENDING_DIR)
        File(pending, "shared_prefs").mkdirs()
        File(pending, "shared_prefs/song_graph.xml").writeText("<map/>")
        val prefs = File(dest, "prefs").apply { mkdirs() }
        File(prefs, "song_graph.xml.bak").writeText("old")
        assertEquals(1, LearnedBackup.applyPending(pending, prefs, File(dest, "files")))
        assertEquals("<map/>", File(prefs, "song_graph.xml").readText())
        assertFalse(File(prefs, "song_graph.xml.bak").exists())
        assertFalse(File(prefs, "song_graph.xml.restore.tmp").exists())
        val vm = main("viewmodels/BackupRestoreViewModel.kt")
        assertTrue(vm.contains("val f = java.io.File(sharedPrefsDir, \"\$name.xml.bak\").takeIf { it.isFile } ?: java.io.File(sharedPrefsDir, \"\$name.xml\")"))
    }

    @Test
    fun `a restored DJ measure forgets what belonged to the phone that measured it`() {
        // Review 2026-12-21: hiResA depends on the phone's decoder (row 1479); restored on another phone it would let a
        // hi-res song be stretched onto the 16-bit chain. Dropped, it is measured again there; the song's own facts stay.
        val line = "dQw4w9WgXcQ\tdur=200000\tlead=640\tbpmA=120.0000\thiResA=0\tbarZ=1"
        val out = LearnedBackup.withoutDeviceFields("$line\thiRes=0\nabc\thiResA=1\n")
        assertEquals("dQw4w9WgXcQ\tdur=200000\tlead=640\tbpmA=120.0000\tbarZ=1\nabc\n", out)
        val decoded = iad1tya.echo.music.playback.DjTrackFactsStore.decode(out)
        assertEquals(-1, decoded.getValue("dQw4w9WgXcQ").hiResA)
        assertEquals(120.0, decoded.getValue("dQw4w9WgXcQ").bpmA, 0.0)

        val pending = tempDir()
        File(pending, "files").mkdirs()
        File(pending, "files/dj_track_facts.tsv").writeText("$line\n")
        val dest = tempDir()
        assertEquals(1, LearnedBackup.applyPending(pending, File(tempDir(), "shared_prefs"), dest))
        assertFalse(File(dest, "dj_track_facts.tsv").readText().contains("hiRes"))
    }

    @Test
    fun `the guest never writes the owner's transition stores`() {
        // Review 2026-12-21: these stores now ride in the owner's backup, so a guest keeps its own under guest_profile/.
        val dj = main("playback/DjMixEngine.kt") + main("playback/CrossfadeEngine.kt") + main("viewmodels/HomeViewModel.kt")
        for (store in listOf("DjTrackFactsStore.FILE_NAME", "TailSilenceHintStore.FILE_NAME", "DjStylePicker.MEMORY_FILE")) {
            assertFalse(store, Regex("""(?<!GuestProfile\.dir\()(context\.)?filesDir\.resolve\([\w.]*""" + Regex.escape(store)).containsMatchIn(dj))
        }
        assertTrue(dj.contains("GuestProfile.dir(filesDir).resolve(TailSilenceHintStore.FILE_NAME)"))
        assertTrue(dj.contains("GuestProfile.dir(filesDir).resolve(DjTrackFactsStore.FILE_NAME)"))
    }
}
