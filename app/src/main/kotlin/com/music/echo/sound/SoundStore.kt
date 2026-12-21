package iad1tya.echo.music.sound

import android.content.Context
import java.io.File

/**
 * Row 1691 («Similitud por sonido»): the three small files of the sound analysis, in the profile's own folder
 * ([iad1tya.echo.music.utils.GuestProfile.dir], like `QuickSkipLog`): a guest never writes the owner's.
 *
 *  · [FILE_NAME]: what the models learned of each song ([SoundVectors.Entry]), at most [SoundVectors.MAX_SONGS], LRU. Written only
 *    by [SoundAnalysisWorker], once per run. In the in-app backup (`LearnedBackup.FILES`).
 *  · [TASTE_FILE]: the songs he heard to their end, liked or skipped early, newest last, at most [TASTE_CAP]; written by the player
 *    at a song change (`learnListening`, off the main thread) and by the worker (likes). In the in-app backup too. «Borrar
 *    historial de escucha» clears it: it is listening history.
 *  · [PENDING_FILE]: the songs waiting to be analysed (the candidates the infinite queue saw recently), at most [PENDING_CAP].
 *    A work list, not something learned: not in the backup.
 *  · [FAILED_FILE]: the songs that could not be analysed and when each is tried again ([SoundPlan.Failure]), at most
 *    [SoundPlan.FAILED_CAP]. A work list too: not in the backup.
 *  · [BUDGET_FILE] (in `noBackupFilesDir`, one per phone): the clip bytes fetched today on a metered network ([SoundPlan.fits]).
 *
 * «Borrar historial de escucha» deletes the first four ([clearTaste]); a run that started before it writes nothing back.
 *
 * Ids only in these files; nothing here is logged. The pure parts work on [File]s and are unit-tested as they are.
 */
object SoundStore {
    const val FILE_NAME = "sound_embeddings.bin"
    const val TASTE_FILE = "sound_taste_log.tsv"
    const val PENDING_FILE = "sound_pending.txt"
    const val FAILED_FILE = "sound_failed.tsv"
    const val BUDGET_FILE = "sound_metered_budget.txt"

    const val TASTE_CAP = 600
    const val PENDING_CAP = 400

    private val lock = Any()

    /** Moves at every [clearTaste]: a worker run that read the files before it must not write them back ([writeEntriesIf]). */
    private var generation = 0

    fun generation(): Int = synchronized(lock) { generation }

    // ---- pure line formats ----

    fun encodeEvent(e: SoundVectors.Event, atMs: Long): String = "${e.id.clean()}\t${if (e.heard) "H" else "S"}\t$atMs"

    fun decodeEvent(line: String): SoundVectors.Event? {
        val p = line.split('\t')
        if (p.size != 3 || p[0].isBlank() || p[2].toLongOrNull() == null) return null
        return when (p[1]) {
            "H" -> SoundVectors.Event(p[0], heard = true)
            "S" -> SoundVectors.Event(p[0], heard = false)
            else -> null
        }
    }

    /** Pure: [old] with [added] in front (newest first), no repeats, at most [cap]. */
    fun pendingMerged(old: List<String>, added: List<String>, cap: Int = PENDING_CAP): List<String> =
        (added.filter { it.isNotBlank() } + old).distinct().take(cap)

    private fun String.clean() = replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    private fun writeAtomically(file: File, bytes: ByteArray) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    // ---- files ----

    fun readEntries(file: File): List<SoundVectors.Entry> =
        synchronized(lock) { if (file.isFile) SoundVectors.decode(file.readBytes()) else emptyList() }

    fun writeEntries(file: File, entries: Collection<SoundVectors.Entry>) =
        synchronized(lock) { writeAtomically(file, SoundVectors.encode(entries)) }

    /** [writeEntries] only when nothing was cleared since [gen] ([generation]); false when skipped. */
    fun writeEntriesIf(file: File, entries: Collection<SoundVectors.Entry>, gen: Int): Boolean = synchronized(lock) {
        if (generation != gen) return false
        writeAtomically(file, SoundVectors.encode(entries))
        true
    }

    fun readFailures(file: File): List<SoundPlan.Failure> =
        synchronized(lock) { if (file.isFile) file.readLines().mapNotNull(SoundPlan::decodeFailure) else emptyList() }

    /** Writes [failures] only when nothing was cleared since [gen]. */
    fun writeFailuresIf(file: File, failures: List<SoundPlan.Failure>, gen: Int) {
        synchronized(lock) {
            if (generation != gen) return
            writeAtomically(file, failures.joinToString("\n", transform = SoundPlan::encodeFailure).toByteArray())
        }
    }

    fun readTaste(file: File): List<SoundVectors.Event> =
        synchronized(lock) { if (file.isFile) file.readLines().mapNotNull(::decodeEvent).takeLast(TASTE_CAP) else emptyList() }

    /** Appends [events] (one line each), the oldest dropped beyond [TASTE_CAP]. */
    fun appendTaste(file: File, events: List<SoundVectors.Event>, atMs: Long) {
        if (events.isEmpty()) return
        synchronized(lock) {
            val old = if (file.isFile) file.readLines().filter { decodeEvent(it) != null } else emptyList()
            val text = (old + events.map { encodeEvent(it, atMs) }).takeLast(TASTE_CAP).joinToString("\n")
            writeAtomically(file, text.toByteArray())
        }
    }

    fun readPending(file: File): List<String> =
        synchronized(lock) { if (file.isFile) file.readLines().filter { it.isNotBlank() }.take(PENDING_CAP) else emptyList() }

    fun addPending(file: File, ids: List<String>) {
        if (ids.isEmpty()) return
        synchronized(lock) {
            val old = if (file.isFile) file.readLines().filter { it.isNotBlank() } else emptyList()
            writeAtomically(file, pendingMerged(old, ids.map { it.clean() }).joinToString("\n").toByteArray())
        }
    }

    fun removePending(file: File, ids: Set<String>, gen: Int) {
        if (ids.isEmpty()) return
        synchronized(lock) {
            if (generation != gen) return
            val old = if (file.isFile) file.readLines().filter { it.isNotBlank() } else return
            writeAtomically(file, old.filterNot { it in ids }.joinToString("\n").toByteArray())
        }
    }

    /** Deletes [files] (and their temporary copies) and moves [generation]. */
    fun clear(vararg files: File) = synchronized(lock) {
        generation++
        for (file in files) {
            file.delete()
            File(file.parentFile, file.name + ".tmp").delete()
        }
        cached = null
    }

    /** Clip bytes fetched on a metered network on [day]. */
    fun meteredUsed(file: File, day: Long): Long =
        synchronized(lock) { SoundPlan.usedOn(if (file.isFile) file.readText() else null, day) }

    fun addMetered(file: File, day: Long, bytes: Long) {
        if (bytes <= 0) return
        synchronized(lock) {
            val used = SoundPlan.usedOn(if (file.isFile) file.readText() else null, day)
            writeAtomically(file, SoundPlan.encodeUsed(day, used + bytes).toByteArray())
        }
    }

    // ---- per profile ----

    private fun dir(context: Context) = iad1tya.echo.music.utils.GuestProfile.dir(context.applicationContext.filesDir)

    fun entriesFile(context: Context) = File(dir(context), FILE_NAME)
    fun tasteFile(context: Context) = File(dir(context), TASTE_FILE)
    fun pendingFile(context: Context) = File(dir(context), PENDING_FILE)
    fun failedFile(context: Context) = File(dir(context), FAILED_FILE)
    fun budgetFile(context: Context) = File(context.applicationContext.noBackupFilesDir, BUDGET_FILE)

    /** A song heard to its end ([heard]) or skipped early. Off the main thread; one small write per song change at most. */
    fun recordTaste(context: Context, id: String, heard: Boolean) =
        appendTaste(tasteFile(context), listOf(SoundVectors.Event(id, heard)), System.currentTimeMillis())

    /**
     * «Borrar historial de escucha» (fresh review): the taste log, and with it what was analysed (the store keeps which songs and
     * when), the songs waiting and the failed ones. Nothing of it stays on the phone.
     */
    fun clearTaste(context: Context) = clear(tasteFile(context), entriesFile(context), pendingFile(context), failedFile(context))

    /** What the queue reads once per batch: the store in memory and the taste built from it. */
    class Snapshot(val index: SoundVectors.Index, val taste: SoundVectors.Taste?)

    @Volatile
    private var cached: Pair<String, Snapshot>? = null

    /** Row 1906: the last [snapshot] read, in memory only (null before the first); a song he chose reads it, never the files. */
    fun cachedSnapshot(): Snapshot? = cached?.second

    /**
     * The store and the taste, read again only when one of the two files changed (one `stat` each otherwise). Off the main
     * thread. Null when nothing was analysed yet.
     */
    fun snapshot(context: Context): Snapshot? {
        val store = entriesFile(context)
        val taste = tasteFile(context)
        if (!store.isFile) return null
        val key = "${store.path}|${store.lastModified()}|${store.length()}|${taste.lastModified()}|${taste.length()}"
        cached?.takeIf { it.first == key }?.let { return it.second }
        val index = SoundVectors.Index(readEntries(store))
        val snap = Snapshot(index, SoundVectors.taste(index, readTaste(taste)))
        cached = key to snap
        return snap
    }
}
