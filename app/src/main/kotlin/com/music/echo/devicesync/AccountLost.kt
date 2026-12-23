package iad1tya.echo.music.devicesync

import java.io.File

/**
 * Row 2113 — what the YouTube account HAD and lost, per list of the account (its saved albums, its playlists, the songs of each one).
 * Something the devices removed that is on the account may be the old copy nobody told it about (it stays out), or saved again there
 * (it comes back): the second is only true when the account was seen without it after being seen WITH it. An item this account has not
 * received yet was never seen on it, so its absence says nothing. One small file per list in [dir], of one [account]; every change is
 * made under one lock.
 */
class AccountLost(private val dir: File, private val account: String) {
    /** One item gone from the account after its removal of time [removedAt]; [againAt] = when a read first had it back, or null. */
    private data class Loss(val removedAt: Long, val againAt: Long? = null)

    private class State(val seen: Set<String>, val lost: Map<String, Loss>)

    private fun State.savedAgain(removed: Map<String, Long>, now: Long): Set<String> =
        lost.filterTo(HashMap()) { (id, loss) -> loss.removedAt == removed[id] && loss.againAt != null && now - loss.againAt >= SECOND_LOOK_MS }.keys

    /** Saved again on YouTube, as an earlier whole read already said: a pull that meets one of them may bring it. */
    fun savedAgain(list: String, removed: Map<String, Long>, now: Long = System.currentTimeMillis()): Set<String> =
        synchronized(LOCK) { load(list).savedAgain(removed, now) }

    /**
     * A WHOLE read of the account's [list] brought [has]; [here] = what Aura has of it, [removed] = what the devices removed from it and
     * when. Returns what was saved again there: lost after THAT removal (one added again and removed again starts over, even if no read
     * saw it in between), and back in two reads [SECOND_LOOK_MS] apart (a single one may be an old copy). A read without most of what is
     * here is not believed, unless [sure].
     */
    fun note(
        list: String, here: Collection<String>, removed: Map<String, Long>, has: Set<String>, sure: Boolean = false,
        now: Long = System.currentTimeMillis(),
    ): Set<String> = synchronized(LOCK) {
        if (!sure && (has.isEmpty() || has.size * 2 < here.size)) return emptySet()
        val before = load(list)
        val lost = HashMap<String, Loss>()
        for ((id, at) in removed) {
            val known = before.lost[id]?.takeIf { it.removedAt == at }
            if (id in has) known?.let { lost[id] = it.copy(againAt = it.againAt ?: now) }
            else if (known != null || id in before.seen) lost[id] = Loss(at)
        }
        // Deleted on YouTube and not yet here: the account had it, so its removal here will count as a loss.
        val leaving = here.filter { it in before.seen && it !in removed }
        val after = State(has + leaving, lost)
        if (after.seen != before.seen || after.lost != before.lost) save(list, after)
        after.savedAgain(removed, now)
    }

    /** [ids] are in Aura again: the next time one is removed, its copy on the account is an old one like any other. */
    fun back(list: String, ids: Collection<String>) = synchronized(LOCK) {
        val before = load(list)
        val lost = before.lost - ids.toSet()
        if (lost.size != before.lost.size) save(list, State(before.seen, lost))
    }

    /** Only the lists [keep] says are still of use (a deleted playlist's songs are not). */
    fun prune(keep: Set<String>) = synchronized(LOCK) {
        val names = keep.mapTo(HashSet()) { file(it).name }
        dir.listFiles().orEmpty().filter { it.name !in names }.forEach { it.delete() }
    }

    private fun file(list: String) = File(dir, list.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '.' }.joinToString("") + ".txt")

    private fun load(list: String): State {
        val lines = file(list).takeIf { it.isFile }?.readLines().orEmpty()
        if (lines.firstOrNull() != account) return State(emptySet(), emptyMap())
        val seen = HashSet<String>()
        val lost = HashMap<String, Loss>()
        for (line in lines.drop(1)) {
            if (line.startsWith("+")) seen += line.substring(1)
            else if (line.startsWith("-")) line.substring(1).split('\t').let { lost[it[0]] = Loss(it.getOrNull(1)?.toLongOrNull() ?: 0L, it.getOrNull(2)?.toLongOrNull()) }
        }
        return State(seen, lost)
    }

    private fun save(list: String, state: State) {
        dir.mkdirs()
        val tmp = File(dir, "write.tmp")
        tmp.writeText((listOf(account) + state.seen.map { "+$it" } + state.lost.map { (id, l) -> "-$id\t${l.removedAt}" + (l.againAt?.let { "\t$it" } ?: "") }).joinToString("\n"))
        if (!tmp.renameTo(file(list))) file(list).writeText(tmp.readText())
    }

    private companion object {
        val LOCK = Any()

        /** As `AccountLiveSync.SECOND_LOOK_MS`: two reads seconds apart may both be the same old copy. */
        const val SECOND_LOOK_MS = 10 * 60_000L
    }
}
