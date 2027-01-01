package iad1tya.echo.music.backup

import java.io.File
import java.io.InputStream
import java.io.ObjectInputStream
import java.io.ObjectStreamClass

/**
 * Row 1669 (owner 2026-12-18, «que todo lo que aprende se queda en el cel y en las copias de seguridad», «Meterlo todo»): what
 * Aura learned rides in the in-app backup (local, cloud and automatic: the same ZIP), so after a restore nothing is relearned.
 *
 * The owner's own stores only: the guest's live under `<name>__guest` and `guest_profile/` and are never named here. A restore
 * never writes them live (the player and the learning code keep them in memory and would save over them before the restart):
 * it [stage]s them in [PENDING_DIR] and the next start [applyPending]s them before anything opens them. A store the backup lacks
 * is never touched, so an older backup restores as before. Pure file work, no Android: unit-tested as it is.
 */
object LearnedBackup {
    /** SharedPreferences files (by name) of what Aura learned, as `shared_prefs/<name>.xml` in the backup. */
    val PREFS: List<String> = listOf(
        "continuation_skip_memory",   // ContinuationSkipMemory — skips in the smart queue
        "artist_style_memory",        // ArtistStyleMemory
        "artist_language_memory",     // ArtistLanguageMemory
        "seed_artist_study",          // SeedArtistStudy
        "song_graph",                 // SongGraphCache
        "artist_genres",              // GenreCache
        "artist_itunes_record_genre", // GenreCache — the faith of each artist's records
        "artist_itunes_id",           // GenreCache
        "listenbrainz_similar",       // ListenBrainzSimilar
        "musicbrainz_artist_style",   // ListenBrainzSimilar
        "musicbrainz_artist_faith",   // ListenBrainzSimilar
        "artist_lastfm_listeners",    // ArtistPopularity
        "artist_lastfm_style",        // ArtistTagStyles
        "artist_lastfm_christian",    // ArtistTagStyles
        "artist_lastfm_lane",         // ArtistTagStyles
        "deezer_related",             // DeezerRelated
        "song_chain_memory",          // SongChainMemory — the songs the user puts after a song (row 1676)
        "route_taste",                // RouteTaste — what he plays or skips per kind of output (row 1677)
        "home_impressions",           // HomeImpressions — what Inicio showed often and he never touched (row 1678)
        "release_alerts",             // ReleaseAlerts — the releases «Avisos de lanzamientos» already announced (row 1686)
        "artist_taste_edits",         // ArtistTasteEdits — the artists pinned or forgotten in «Mi gusto» (row 1684)
        "queue_hit_stats",            // QueueHitStats — the queue's songs heard or skipped, week by week (row 1688)
        "queue_tuning",               // QueueTuning — this user's weights of the queue's lifts, half to double (row 1689)
        "queue_model",                // QueueModel — the on-phone model of which signals predict his listening (row 1706)
        "listenbrainz_similar_tracks", // ListenBrainzTracks — each played song's similar songs (row 1712)
        "user_artist_faith",          // UserFaith — the user's «Es cristiana» / «No es cristiana» per seed artist (rows 1725, 1900)
        "search_memory",              // SearchMemory — what he searches and the artists he opens from the search (row 2040)
    )

    /** Files in the owner's files dir, as `learned/<name>` in the backup. */
    val FILES: List<String> = listOf(
        "quick_skip_log.tsv",        // QuickSkipLog
        "persistent_no_repeat.data", // MusicService — the 90-day no-repeat memory
        "same_song_twins.txt",       // SameSongTwinMemory
        "soft_like_log.tsv",         // SoftLikeLog (row 1675)
        "suggestion_memory.tsv",     // SuggestionMemory — the suggestions turned down or already shown per list (row 2080)
        "sound_embeddings.bin",      // SoundStore — what the audio models learned of each song (row 1691)
        "sound_taste_log.tsv",       // SoundStore — the songs his sound taste learned from (row 1691)
        "dj_track_facts.tsv",        // DjTrackFactsStore — each song's measured tempo, beats, intro and ending (rows 1470/1474)
        "tail_silence_hints.tsv",    // TailSilenceHintStore — where each song's music really ends, for the fades (row 1260)
        "song_map.bin",              // SongMap — his sessions' map (row 1907)
        "song_map_reset.txt",        // SongMap — what a factory reset forgot (row 1907)
    )

    const val FILES_ENTRY_DIR = "learned"

    /**
     * Under the app's data dir, inside `no_backup` (Android's `noBackupFilesDir`), which Google's cloud backup and device transfer
     * never copy (review 2026-12-18: a staging folder left behind elsewhere would carry these stores past HALLAZGO-016's exclusions).
     */
    const val PENDING_DIR = "no_backup/pending_learned_restore"

    private const val PREFS_SUB = "shared_prefs"
    private const val FILES_SUB = "files"
    private const val NO_REPEAT_FILE = "persistent_no_repeat.data"

    /** The DJ measures of each song (DjTrackFactsStore.FILE_NAME). */
    private const val DJ_FACTS_FILE = "dj_track_facts.tsv"

    /**
     * Fields of [DJ_FACTS_FILE] that belong to the phone that measured them, not to the song: `hiRes` (`hiResA` until row 2406) says whether this
     * phone's decoder hands the song over as float or above 48 kHz (row 1479). A backup restored on another phone drops
     * them, so they are measured again there (a missing field reads as «not measured»); everything else is the song's own.
     */
    private val DEVICE_FIELDS = listOf("hiRes=", "hiResA=")

    internal fun withoutDeviceFields(text: String): String =
        text.lineSequence().joinToString("\n") { line ->
            line.split('\t').filterNot { field -> DEVICE_FIELDS.any { field.startsWith(it) } }.joinToString("\t")
        }

    /**
     * Where a backup entry is staged (`shared_prefs/<name>.xml` or `files/<name>`, relative to [PENDING_DIR]), or null when it
     * is not a learned store. Only the basename counts, so no entry can climb out of its folder.
     */
    fun stagedPath(entryName: String): String? {
        val base = entryName.substringAfterLast('/')
        return when {
            entryName.startsWith("$PREFS_SUB/") && base.endsWith(".xml") && base.removeSuffix(".xml") in PREFS -> "$PREFS_SUB/$base"
            entryName.startsWith("$FILES_ENTRY_DIR/") && base in FILES -> "$FILES_SUB/$base"
            else -> null
        }
    }

    /**
     * Copies one entry into [pendingDir] at [stagedPath]. The no-repeat memory is a Java-serialised list: one that holds anything
     * but lists of strings and numbers is refused, so a foreign file can never make the player deserialise other classes.
     * Returns whether it was staged.
     */
    fun stage(pendingDir: File, stagedPath: String, input: InputStream): Boolean {
        val target = File(pendingDir, stagedPath)
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.outputStream().use { input.copyTo(it) }
        if (target.name == NO_REPEAT_FILE && !isPlainNoRepeat(temp)) {
            temp.delete()
            return false
        }
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
        return true
    }

    /**
     * Moves what a restore staged into place: `shared_prefs/…` into [sharedPrefsDir], `files/…` into [filesDir]. Each one replaces
     * the store of the same name; no other store is touched. Returns how many were applied; the staging folder is gone after.
     */
    fun applyPending(pendingDir: File, sharedPrefsDir: File, filesDir: File): Int {
        if (!pendingDir.isDirectory) return 0
        var applied = 0
        for ((sub, dest, allowed) in listOf(
            Triple(PREFS_SUB, sharedPrefsDir, PREFS.map { "$it.xml" }),
            Triple(FILES_SUB, filesDir, FILES),
        )) {
            File(pendingDir, sub).listFiles()?.forEach { f ->
                if (f.isFile && f.name in allowed) {
                    val ok = runCatching {
                        dest.mkdirs()
                        // Review 2026-12-18: copied next to the store first and swapped in by a rename, so a copy cut short (a full
                        // disk) leaves the store as it was instead of a half-written one.
                        val temp = File(dest, f.name + ".restore.tmp")
                        try {
                            if (sub == FILES_SUB && f.name == DJ_FACTS_FILE) temp.writeText(withoutDeviceFields(f.readText()))
                            else f.copyTo(temp, overwrite = true)
                            // Android reloads a preference from a leftover `<name>.xml.bak` in place of the file itself.
                            if (sub == PREFS_SUB) File(dest, f.name + ".bak").delete()
                            if (!temp.renameTo(File(dest, f.name))) throw java.io.IOException("rename failed")
                        } finally {
                            temp.delete()
                        }
                    }.isSuccess
                    if (ok) applied++
                }
            }
        }
        pendingDir.deleteRecursively()
        return applied
    }

    /** True when [file] reads back as a list holding only lists, strings and numbers (what MusicService writes). */
    internal fun isPlainNoRepeat(file: File): Boolean = runCatching {
        file.inputStream().buffered().use { raw ->
            object : ObjectInputStream(raw) {
                override fun resolveClass(desc: ObjectStreamClass): Class<*> {
                    if (desc.name !in PLAIN_CLASSES) throw java.io.InvalidClassException(desc.name, "not allowed")
                    return super.resolveClass(desc)
                }
            }.use { it.readObject() is List<*> }
        }
    }.getOrDefault(false)

    private val PLAIN_CLASSES = setOf("java.util.ArrayList", "java.lang.String", "java.lang.Long", "java.lang.Number")
}
