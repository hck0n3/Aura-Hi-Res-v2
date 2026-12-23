package iad1tya.echo.music.reco

import android.content.Context

/**
 * Fila 354 — qué estilo toca cada artista, APRENDIDO de los títulos y álbumes que la app ve pasar (las listas
 * que pones, cada tanda de la cola y lo que trae la búsqueda de un estilo).
 *
 * Por qué: iTunes no distingue la cumbia de la salsa ("Salsa y Tropical", "Latin", "Christian & Gospel"
 * cubren a los dos), y muchos títulos no dicen su estilo. Pero el mismo artista sí lo dice en OTROS títulos o
 * en el nombre de sus álbumes ("Cumbias de adoración Vol. 2"): con eso, la siguiente vez que aparece una
 * canción suya sin pista, ya se sabe.
 *
 * Decide solo con evidencia clara: al menos [MIN_EVIDENCE] observaciones y un estilo con [MIN_SHARE] de ellas
 * (un artista que toca cumbia y salsa por igual queda sin estilo, y entonces nada lo descarta por él).
 * Local, acotado a [MAX_ARTISTS] artistas, sin red. Nada de esto va al registro (AGENTS regla 4).
 */
object ArtistStyleMemory {
    private const val PREFS = "artist_style_memory"
    const val MIN_EVIDENCE = 2
    const val MIN_SHARE = 0.7
    const val MAX_ARTISTS = 4000

    /**
     * Row 2134 (owner 2026-12-23, «Marcos Witt y la cola va a cambiar a Pepe Aguilar… en cuántos géneros»): the name under which one
     * song or album testifies for its artist, so the same title (heard again another day, in another edition, or the ten songs of one
     * themed album) is ONE piece of evidence. Null when the style is only in a version tag («(Versión Mariachi)», «[Salsa Remix]»):
     * that says how this take differs from what the artist plays. Pure.
     */
    fun evidenceOf(title: String?, album: String?, style: String): String? {
        val plainTitle = title?.replace(VERSION_TAG, " ")
        val plainAlbum = album?.replace(VERSION_TAG, " ")
        val source = when (style) {
            MusicStyle.fromText(plainTitle) -> plainTitle
            MusicStyle.fromText(plainAlbum) -> plainAlbum
            MusicStyle.fromText(listOfNotNull(plainTitle, plainAlbum).joinToString(" ")) -> plainTitle
            else -> null
        } ?: return null
        val base = MusicStyle.fold(source.replace(BRACKETS, " ")).trim()
        return base.ifEmpty { MusicStyle.fold(source).trim() }.takeIf { it.isNotEmpty() }
    }

    private val VERSION_TAG = Regex("[(\\[][^)\\]]*\\b(?:version|versión|remix|mix)\\b[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE)
    private val BRACKETS = Regex("[(\\[][^)\\]]*[)\\]]")

    /** artist key (lowercased, trimmed) → style id → count. */
    typealias Memory = Map<String, Map<String, Int>>

    fun key(artist: String?): String? = artist?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    /** The artist's style when the evidence is clear, else null. Pure. */
    fun styleOf(memory: Memory, artist: String?): String? {
        val counts = memory[key(artist) ?: return null] ?: return null
        val total = counts.values.sum()
        if (total < MIN_EVIDENCE) return null
        val (style, n) = counts.maxByOrNull { it.value } ?: return null
        return if (n.toDouble() / total >= MIN_SHARE) style else null
    }

    /** [memory] plus [observations] (artist → style). Pure; new artists beyond [maxArtists] are not added. */
    fun merged(memory: Memory, observations: List<Pair<String, String>>, maxArtists: Int = MAX_ARTISTS): Memory {
        if (observations.isEmpty()) return memory
        val out = HashMap<String, MutableMap<String, Int>>(memory.size + observations.size)
        memory.forEach { (k, v) -> out[k] = v.toMutableMap() }
        for ((artist, style) in observations) {
            val k = key(artist) ?: continue
            val counts = out[k] ?: if (out.size < maxArtists) HashMap<String, Int>().also { out[k] = it } else continue
            counts[style] = (counts[style] ?: 0) + 1
        }
        return out
    }

    // "cumbia:3,salsa:1"
    internal fun encode(counts: Map<String, Int>): String = counts.entries.joinToString(",") { "${it.key}:${it.value}" }

    internal fun decode(value: String): Map<String, Int> = value.split(',').mapNotNull { part ->
        val i = part.lastIndexOf(':')
        if (i <= 0) return@mapNotNull null
        val n = part.substring(i + 1).toIntOrNull() ?: return@mapNotNull null
        part.substring(0, i) to n
    }.toMap()

    // The titles already counted for an artist, kept as short hashes in the artist's own value («salsa:2,#1f3a.9b20»): a part with no
    // count, which [decode] skips, so an older backup and this one read each other.
    internal fun seenOf(value: String?): List<String> =
        value?.split(',')?.firstOrNull { it.startsWith("#") }?.drop(1)?.split('.')?.filter { it.isNotEmpty() }.orEmpty()

    internal fun encodeSeen(counts: Map<String, Int>, seen: List<String>): String =
        encode(counts) + if (seen.isEmpty()) "" else ",#" + seen.takeLast(MAX_SEEN).joinToString(".")

    internal fun hashOf(evidence: String): String = Integer.toHexString(evidence.hashCode())

    private const val MAX_SEEN = 40

    /**
     * Pure — [observations] whose evidence ([evidenceOf]; a null one always counts: the user's own correction) was not counted for that
     * artist before, nor earlier in the same list, with the hashes each artist ends up with.
     */
    internal fun unseen(
        observations: List<Pair<String, String>>,
        evidence: List<String?>,
        seenBefore: (String) -> List<String>,
    ): Pair<List<Pair<String, String>>, Map<String, List<String>>> {
        val seen = HashMap<String, MutableList<String>>()
        val fresh = observations.filterIndexed { i, (artist, _) ->
            val k = key(artist) ?: return@filterIndexed false
            val known = seen.getOrPut(k) { seenBefore(k).toMutableList() }
            val hash = evidence.getOrNull(i)?.let(::hashOf) ?: return@filterIndexed true
            if (hash in known) false else known.add(hash)
        }
        return fresh to seen
    }

    /**
     * Row 2134, once — what was learned before counted the same title again every day, so nothing tells a real style from one odd title.
     * An artist iTunes files only as Christian (a label that says no style, so nothing ever contradicted the mistake) learns again;
     * any other keeps its decided style, at the least evidence that decides, so a different title can now correct it. Row 2194: and one
     * whose decided style its own genre contradicts ([contradicted]: artist, style) learns again too. Pure.
     */
    internal fun migrated(memory: Memory, contradicted: (String, String) -> Boolean = { _, _ -> false }, christianOnly: (String) -> Boolean): Memory =
        memory.filterKeys { k -> !christianOnly(k) && styleOf(memory, k)?.let { contradicted(k, it) } != true }.mapValues { (k, counts) ->
            styleOf(memory, k)?.let { mapOf(it to MIN_EVIDENCE) } ?: counts.mapValues { (_, n) -> n.coerceAtMost(MIN_EVIDENCE) }
        }

    private fun prefs(context: Context) = context.getSharedPreferences(iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE)

    private const val SCHEMA_KEY = "__schema"

    /**
     * Row 604 (owner 2026-10-31, beta 11: «estaba escuchando música clásica cristiana y pasó a cristiana de niños»): until beta 10 this memory
     * was also TAUGHT the style a search had asked for (`implied`) for every artist the search returned, with no evidence of its own, and the
     * queue then admitted those artists «by learned» for ever. Beta 11 stopped teaching it, but what was already written stayed (the beta-11 log
     * still admits songs `kept by learned=4`). Once, at the first read after this update, the memory is emptied; it relearns from what the songs
     * say about themselves and from Last.fm tags. Values that are not strings (this marker) are ignored by [snapshot].
     */
    @Synchronized
    private fun ensureCurrent(context: Context) {
        val p = prefs(context)
        // Row 2194: a typed request also taught the style it asked for to the singers of any list YouTube returned for it (rancheras for
        // «country»), so version 3 goes through the same correction once more.
        if (p.getInt(SCHEMA_KEY, 0) in 2..3) {
            val old = p.all.mapNotNull { (k, v) -> (v as? String)?.let { k to decode(it) } }.toMap()
            val genres = runCatching { GenreCache.snapshot(context) }.getOrDefault(emptyMap())
            val edit = p.edit().clear().putInt(SCHEMA_KEY, SCHEMA_VERSION).putLong(RELEARN_KEY, System.currentTimeMillis())
            val otherMusic = { artist: String, style: String ->
                MusicStyle.fromGenre(GenreLane.lookupGenre(genres, artist)).family?.let { it !in MusicStyle.neighbourFamilies(setOf(style)) } == true
            }
            migrated(old, otherMusic) { GenreLane.lookupGenre(genres, it)?.let(GenreLane::isChristianGenre) == true }
                .forEach { (k, counts) -> edit.putString(k, encode(counts)) }
            edit.apply()
        }
        if (p.getInt(SCHEMA_KEY, 0) < SCHEMA_VERSION) p.edit().clear().putInt(SCHEMA_KEY, SCHEMA_VERSION).apply()
    }

    const val SCHEMA_VERSION = 4

    private const val RELEARN_KEY = "__relearn_since"

    /** Row 2134: artist pages studied before this moment ([SeedArtistStudy]) are read again, so what they teach is not missed for a week. */
    fun relearnSince(context: Context): Long {
        ensureCurrent(context)
        return prefs(context).getLong(RELEARN_KEY, 0L)
    }

    /** One disk read; call off the main thread, once per batch. */
    fun snapshot(context: Context): Memory {
        ensureCurrent(context)
        return prefs(context).all.mapNotNull { (k, v) -> (v as? String)?.let { k to decode(it) } }.toMap()
    }

    /**
     * Adds [observations] (artist → style) and persists only the artists that changed. Off the main thread. [evidence] names, one by one,
     * the title each observation comes from ([evidenceOf]): a title already counted for its artist adds nothing (row 2134).
     */
    @Synchronized
    fun learn(context: Context, observations: List<Pair<String, String>>, evidence: List<String?> = emptyList()) {
        if (observations.isEmpty()) return
        val before = snapshot(context) // also runs the one-time purge (ensureCurrent)
        val p = prefs(context)
        val (fresh, seen) = unseen(observations, evidence) { k -> seenOf(p.getString(k, null)) }
        if (fresh.isEmpty()) return
        val after = merged(before, fresh)
        val changed = fresh.mapNotNull { key(it.first) }.toSet()
        val edit = p.edit()
        var writes = 0
        for (k in changed) {
            val counts = after[k] ?: continue
            if (counts != before[k]) {
                edit.putString(k, encodeSeen(counts, seen[k].orEmpty()))
                writes++
            }
        }
        if (writes > 0) edit.apply()
    }
}
