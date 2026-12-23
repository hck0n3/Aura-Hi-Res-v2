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
    /** [lost]: removed by the devices and gone from the account; [again]: of those, the ones the last read had back. */
    private class State(val seen: Set<String>, val lost: Set<String>, val again: Set<String>)

    /** Saved again on YouTube, seen in one whole read already: the pull may bring them. */
    fun savedAgain(list: String): Set<String> = synchronized(LOCK) { load(list).again }

    /**
     * A WHOLE read of the account's [list] brought [has]; [here] = what Aura has of it, [removed] = what the devices removed from it.
     * Returns what was saved again there: lost, and back in two reads in a row (a single one may be an old copy). A read without most of
     * what is here is not believed, unless [sure].
     */
    fun note(list: String, here: Collection<String>, removed: Set<String>, has: Set<String>, sure: Boolean = false): Set<String> =
        synchronized(LOCK) {
            val before = load(list)
            if (!sure && (has.isEmpty() || has.size * 2 < here.size)) return before.again
            // Only what is removed can be lost: an item that is in Aura again, whoever brought it, starts over.
            val lost = (before.lost + (before.seen - has)).filterTo(HashSet()) { it in removed }
            // Deleted on YouTube and not yet here: the account had it, so its removal here will count as a loss.
            val leaving = here.filter { it in before.seen && it !in removed }
            val now = State(has + leaving, lost, lost.filterTo(HashSet()) { it in has })
            if (now.seen != before.seen || now.lost != before.lost || now.again != before.again) save(list, now)
            before.again.filterTo(HashSet()) { it in now.again }
        }

    /** [ids] are in Aura again: the next time one is removed, its copy on the account is an old one like any other. */
    fun back(list: String, ids: Collection<String>) = synchronized(LOCK) {
        val before = load(list)
        val lost = before.lost - ids.toSet()
        if (lost.size != before.lost.size) save(list, State(before.seen, lost, before.again - ids.toSet()))
    }

    /** Only the lists [keep] says are still of use (a deleted playlist's songs are not). */
    fun prune(keep: Set<String>) = synchronized(LOCK) {
        val names = keep.mapTo(HashSet()) { file(it).name }
        dir.listFiles().orEmpty().filter { it.name !in names }.forEach { it.delete() }
    }

    private fun file(list: String) = File(dir, list.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '.' }.joinToString("") + ".txt")

    private fun load(list: String): State {
        val lines = file(list).takeIf { it.isFile }?.readLines().orEmpty()
        if (lines.firstOrNull() != account) return State(emptySet(), emptySet(), emptySet())
        fun of(mark: Char) = lines.drop(1).filter { it.startsWith(mark) }.mapTo(HashSet()) { it.substring(1) }
        return State(seen = of('+'), lost = of('-') + of('='), again = of('='))
    }

    private fun save(list: String, state: State) {
        dir.mkdirs()
        val tmp = File(dir, "write.tmp")
        tmp.writeText((listOf(account) + state.seen.map { "+$it" } + state.lost.map { (if (it in state.again) "=" else "-") + it }).joinToString("\n"))
        if (!tmp.renameTo(file(list))) file(list).writeText(tmp.readText())
    }

    private companion object {
        val LOCK = Any()
    }
}
