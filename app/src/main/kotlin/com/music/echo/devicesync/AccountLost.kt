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
    private class State(val seen: Set<String>, val lost: Set<String>)

    fun lost(list: String): Set<String> = synchronized(LOCK) { load(list).lost }

    /**
     * A WHOLE read of the account's [list] brought [has]; [here] = what Aura has of it, [removed] = what the devices removed from it.
     * Returns what was lost before this read. A read without most of what is here is not believed, unless [sure].
     */
    fun note(list: String, here: Collection<String>, removed: Set<String>, has: Set<String>, sure: Boolean = false): Set<String> =
        synchronized(LOCK) {
            val before = load(list)
            if (!sure && (has.isEmpty() || has.size * 2 < here.size)) return before.lost
            val hereNow = here.toHashSet()
            val lost = (before.lost.filter { it !in has || it in removed } + (before.seen - has)).filterTo(HashSet()) { it in hereNow || it in removed }
            if (lost != before.lost || has != before.seen) save(list, State(has, lost))
            before.lost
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
        if (lines.firstOrNull() != account) return State(emptySet(), emptySet())
        fun of(mark: Char) = lines.drop(1).filter { it.startsWith(mark) }.mapTo(HashSet()) { it.substring(1) }
        return State(seen = of('+'), lost = of('-'))
    }

    private fun save(list: String, state: State) {
        dir.mkdirs()
        val tmp = File(dir, "write.tmp")
        tmp.writeText((listOf(account) + state.seen.map { "+$it" } + state.lost.map { "-$it" }).joinToString("\n"))
        if (!tmp.renameTo(file(list))) file(list).writeText(tmp.readText())
    }

    private companion object {
        val LOCK = Any()
    }
}
