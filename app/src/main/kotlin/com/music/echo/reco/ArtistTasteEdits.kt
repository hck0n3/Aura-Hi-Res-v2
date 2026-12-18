package iad1tya.echo.music.reco

import android.content.Context

/**
 * Row 1684 (owner 2026-12-18, «Mi gusto»: «ves lo que Aura aprendió de ti y lo ajustas: fijar, poner menos u olvidar»): the two
 * edits the user makes by hand to what the taste model learned of an artist. «Poner menos» is the existing «Menos de esto» of the
 * artist ([SoftDislikeRank], kept in the dislike store), so it is not here.
 *
 * - **Fijado** ([Edits.pins], at most [MAX_PINS]): [AffinityEngine] gives the artist the weight of the strongest artist the model
 *   knows, so it ranks as a favourite wherever taste ranks (Home, the infinite queue, search, smart shuffle). Never for an artist
 *   marked «No me gusta», «No recomendar» or «Menos de esto»: those win.
 * - **Olvidado** ([Edits.forgotten], the newest [MAX_FORGOTTEN]): everything the model learned of the artist BEFORE that moment
 *   (plays, skips, soft likes, library, follow, ListenBrainz) stops counting; what the user does after it counts again. The play
 *   history itself is never touched: Estadísticas, Historial and every other screen keep it as it is.
 *
 * Matched by artist id or, when an entry has none or the other side has none, by name (case-insensitive). The pure part is tested
 * on the JVM; the store is a small SharedPreferences file per profile (the guest keeps its own) that rides in the backup
 * ([iad1tya.echo.music.backup.LearnedBackup]).
 */
object ArtistTasteEdits {
    private const val PREFS = "artist_taste_edits"
    private const val KEY_PINS = "pins"
    private const val KEY_FORGOTTEN = "forgotten"

    const val MAX_PINS = 20
    const val MAX_FORGOTTEN = 300
    private const val MAX_NAME_CHARS = 120

    data class Entry(val id: String?, val name: String, val atMs: Long) {
        fun matches(artistId: String?, artistName: String?): Boolean {
            if (id != null && artistId != null && artistId.isNotBlank()) return id == artistId
            return nameKey(artistName)?.let { it == nameKey(name) } == true
        }
    }

    data class Edits(val pins: List<Entry> = emptyList(), val forgotten: List<Entry> = emptyList()) {
        private val forgotById: Map<String, Long> by lazy {
            HashMap<String, Long>().also { m -> forgotten.forEach { e -> e.id?.let { m.merge(it, e.atMs, ::maxOf) } } }
        }
        private val forgotByName: Map<String, Long> by lazy {
            HashMap<String, Long>().also { m -> forgotten.forEach { e -> nameKey(e.name)?.let { m.merge(it, e.atMs, ::maxOf) } } }
        }

        fun isPinned(id: String?, name: String?): Boolean = pins.any { it.matches(id, name) }

        /** When the artist was forgotten (the latest time), or null. By id first; by name when the artist or the entry has no id. */
        fun forgottenAt(id: String?, name: String?): Long? {
            if (forgotten.isEmpty()) return null
            val byId = id?.takeIf { it.isNotBlank() }?.let { forgotById[it] }
            if (byId != null) return byId
            val byName = nameKey(name)?.let { forgotByName[it] } ?: return null
            // A name match counts only when one of the two sides has no id (another artist may share the name).
            val idLess = id.isNullOrBlank() || forgotten.any { it.id == null && nameKey(it.name) == nameKey(name) }
            return byName.takeIf { idLess }
        }

        /** True when what the model learned of the artist at [atMs] no longer counts. */
        fun forgets(id: String?, name: String?, atMs: Long): Boolean = forgottenAt(id, name)?.let { atMs < it } == true

        /** A source with no date (library, ListenBrainz): it counts only once the artist is no longer forgotten. */
        fun forgetsUndated(id: String?, name: String?): Boolean = forgottenAt(id, name) != null

        val isEmpty: Boolean get() = pins.isEmpty() && forgotten.isEmpty()
    }

    fun nameKey(name: String?): String? = name?.trim()?.replace(Regex("\\s+"), " ")?.lowercase()?.takeIf { it.isNotEmpty() }

    private fun cleanName(name: String): String = name.replace(Regex("[\\t\\r\\n]+"), " ").trim().take(MAX_NAME_CHARS)

    private fun cleanId(id: String?): String? = id?.replace(Regex("[\\t\\r\\n]+"), "")?.trim()?.takeIf { it.isNotEmpty() }

    /** Pure: [edits] with the artist pinned (no longer forgotten); null when [MAX_PINS] are already pinned. Unchanged if pinned. */
    fun pinned(edits: Edits, id: String?, name: String, now: Long): Edits? {
        val clean = cleanName(name)
        if (clean.isEmpty() && cleanId(id) == null) return edits
        if (edits.isPinned(id, clean)) return edits
        if (edits.pins.size >= MAX_PINS) return null
        return Edits(
            pins = edits.pins + Entry(cleanId(id), clean, now),
            forgotten = edits.forgotten.filterNot { it.matches(id, clean) },
        )
    }

    /** Pure: [edits] without the artist's pin. */
    fun unpinned(edits: Edits, id: String?, name: String): Edits = edits.copy(pins = edits.pins.filterNot { it.matches(id, name) })

    /** Pure: [edits] with the artist forgotten at [now] (its pin dropped); the oldest leave past [MAX_FORGOTTEN]. */
    fun forgot(edits: Edits, id: String?, name: String, now: Long): Edits {
        val clean = cleanName(name)
        if (clean.isEmpty() && cleanId(id) == null) return edits
        val kept = edits.forgotten.filterNot { it.matches(id, clean) } + Entry(cleanId(id), clean, now)
        return Edits(
            pins = edits.pins.filterNot { it.matches(id, clean) },
            forgotten = kept.sortedBy { it.atMs }.takeLast(MAX_FORGOTTEN),
        )
    }

    /** Pure: one line per entry, `id<TAB>name<TAB>atMs` (an empty id when there is none). */
    fun encode(entries: List<Entry>): String = entries.joinToString("\n") { "${it.id.orEmpty()}\t${cleanName(it.name)}\t${it.atMs}" }

    /** Pure: [encode] read back; a malformed line is skipped. */
    fun decode(text: String?): List<Entry> = text.orEmpty().lineSequence().mapNotNull { line ->
        val p = line.split('\t')
        if (p.size != 3) return@mapNotNull null
        val at = p[2].toLongOrNull() ?: return@mapNotNull null
        val id = p[0].takeIf { it.isNotBlank() }
        if (id == null && p[1].isBlank()) return@mapNotNull null
        Entry(id, p[1], at)
    }.toList()

    /** When the edits last changed in this process: the player's taste cache is rebuilt after it (`MusicService.tasteProfile`). */
    @Volatile
    var changedAtMs: Long = 0L
        private set

    private val lock = Any()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(
        iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE,
    )

    /** The edits of the profile in use. Off the main thread. */
    fun read(context: Context): Edits = runCatching {
        val p = prefs(context)
        Edits(decode(p.getString(KEY_PINS, null)), decode(p.getString(KEY_FORGOTTEN, null)))
    }.getOrDefault(Edits())

    /** Applies [change]; false (nothing written) when it returns null. Off the main thread; one small write per tap. */
    fun update(context: Context, change: (Edits) -> Edits?): Boolean = synchronized(lock) {
        val next = change(read(context)) ?: return@synchronized false
        prefs(context).edit()
            .putString(KEY_PINS, encode(next.pins))
            .putString(KEY_FORGOTTEN, encode(next.forgotten))
            .apply()
        changedAtMs = System.currentTimeMillis()
        true
    }
}
