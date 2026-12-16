package iad1tya.echo.music.reco

/**
 * Row 1410 — the sub-genres a smart-queue SESSION follows, from its seed and from what the user actually lets play.
 *
 * Owner 2026-12-16: «estoy escuchando merengue y se me desvía por ratos a salsa, bachata y cumbia… eso solo es un ejemplo, quiero que
 * se cumpla en general para todos los que detecte… y si hay varios artistas, varios géneros y varios idiomas también». Merengue/salsa/
 * bachata/cumbia, rock/metal, rap/trap, house/techno… are close neighbours in YouTube's radio and related-artist data, so a session
 * whose sub-genre is not pinned fills up with its neighbours. Every rule here is general: it reads the style ids of [MusicStyle] (one
 * taxonomy for every genre the app can name) and never a particular genre. A session is MULTI-MODAL: the seed's styles plus every
 * style the user kept playing often enough are its clusters; a candidate must fit one of them (never an in-between genre), and a
 * single-style session stays strict. Pure: no network, no disk, no log.
 */
object SessionStyle {

    /** Kept songs of one style the session does not follow yet that make it a cluster of the session. */
    const val JOIN_MIN_KEPT = 2

    /** Songs in a row, each heard to the end and all of one known style, that make that style a cluster even when it is a small share. */
    const val FOLLOW_RUN = 3

    /** The most recent songs remembered per queue (in memory only). */
    const val RECENT_PLAYS = 12

    /** How many songs the user kept may seed the next batches. */
    const val KEPT_SEEDS = 3

    /** Artists whose style is asked to MusicBrainz per batch (its own one-request-per-second limit applies) and per queue. */
    const val STYLE_LOOKUPS_PER_BATCH = 5
    const val STYLE_LOOKUPS_PER_QUEUE = 20

    /**
     * One song that played in this queue. [style]/[family] are what is KNOWN of it (its own words, its artist's learned style,
     * tags or a concrete iTunes genre), null when nothing says. [kept] = it played to its natural end; a skip is not kept.
     */
    data class Play(val id: String, val artistKey: String?, val style: String?, val family: String?, val kept: Boolean)

    /**
     * The styles the user's own listening adds to the session's [current] ones: a concrete style (never a generic one: pop, worship)
     * KNOWN for at least [JOIN_MIN_KEPT] kept songs and holding at least [StyleContinuity.COLLECTION_STYLE_FLOOR] of the kept songs
     * whose style is known — the same share a mixed playlist needs to keep a style — or the style of the last [FOLLOW_RUN] songs when
     * all were kept and are that one style (the user changed genre). Skipped and unknown songs add nothing. Empty when nothing new.
     * [plays] oldest first.
     */
    fun joined(plays: List<Play>, current: Set<String>?): Set<String> {
        val have = current.orEmpty()
        val known = plays.filter { it.kept && it.style != null && it.style !in MusicStyle.YIELDING }
        val out = LinkedHashSet<String>()
        if (known.isNotEmpty()) {
            known.groupingBy { it.style!! }.eachCount().forEach { (style, n) ->
                if (style !in have && n >= JOIN_MIN_KEPT && n.toDouble() / known.size >= StyleContinuity.COLLECTION_STYLE_FLOOR) out += style
            }
        }
        if (plays.size >= FOLLOW_RUN) {
            val run = plays.takeLast(FOLLOW_RUN)
            val style = run.first().style
            if (style != null && style !in MusicStyle.YIELDING && style !in have && run.all { it.kept && it.style == style }) out += style
        }
        return out
    }

    /** Whether [p] belongs to the session: one of its own artists, else its known style is one of the session's (else its known family). */
    fun fits(p: Play, styles: Set<String>?, families: Set<String>, ownArtists: Set<String>): Boolean = when {
        p.artistKey != null && p.artistKey in ownArtists -> true
        !styles.isNullOrEmpty() -> p.style != null && p.style in styles
        families.isNotEmpty() -> p.family != null && p.family in families
        else -> false
    }

    /** The ids of the songs the user KEPT that fit the session, newest first, at most [max]: what the next batches may seed from. */
    fun keptSeeds(
        plays: List<Play>,
        styles: Set<String>?,
        families: Set<String>,
        ownArtists: Set<String>,
        max: Int = KEPT_SEEDS,
    ): List<String> = plays.asReversed().asSequence()
        .filter { it.kept && fits(it, styles, families, ownArtists) }
        .map { it.id }
        .distinct()
        .take(max)
        .toList()

    /**
     * The song a re-seed of a one-song queue grows from once its anchor is spent: a kept, fitting song not used yet, else the newest
     * kept one; the song playing now ([current], maybe a filler the gate let in) only when the user has kept nothing that fits.
     */
    fun driftProofSeed(current: String?, kept: List<String>, used: Set<String>): String? =
        kept.firstOrNull { it !in used } ?: kept.firstOrNull() ?: current

    /** A song already queued by the gate, as the tail check sees it. */
    data class Queued(val id: String, val style: String?, val ownArtist: Boolean)

    /**
     * The queued songs now PROVEN to be another style than every one of the session's [styles] (their artist's style was learned after
     * they were queued), with the same verdict the gate gives a new candidate ([StyleContinuity.verdict]): a parent or related style,
     * an unknown one or one of the context's own artists stays. Empty when the session's style is unknown.
     */
    fun offStyleQueued(queued: List<Queued>, styles: Set<String>?): Set<String> {
        if (styles.isNullOrEmpty()) return emptySet()
        val target = StyleContinuity.Target(styles = styles, language = null, christian = false)
        return queued.filter { q ->
            q.style != null && StyleContinuity.verdict(
                target,
                StyleContinuity.Candidate(
                    textStyle = null,
                    learnedStyle = q.style,
                    genre = MusicStyle.GenreInfo(null, null),
                    language = null,
                    ownArtist = q.ownArtist,
                    fromSearch = false,
                ),
            ) == StyleContinuity.Verdict.OFF
        }.mapTo(HashSet()) { it.id }
    }

    /** Which of [artists] (names, maybe repeated) to ask about now: not asked in this queue yet, at most [max]. */
    fun styleLookups(artists: List<String>, asked: Set<String>, max: Int = STYLE_LOOKUPS_PER_BATCH): List<String> =
        artists.filter { it.isNotBlank() }
            .distinctBy { DeezerRelated.key(it) }
            .filter { DeezerRelated.key(it) !in asked }
            .take(max.coerceAtLeast(0))
}
