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

    /**
     * Row 1414 — the share of the songs the USER chose and kept (style known) a style needs to join the session: the share a list's
     * profile needs to keep a style («Mejorar lista», `SuggestionFit.STYLE_SHARE`), above [StyleContinuity.COLLECTION_STYLE_FLOOR],
     * so a stray song the user picked does not open a second genre.
     */
    const val JOIN_MIN_SHARE = 0.25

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
     * [chosen] = the user put it there (tapped it, a list or a search of theirs, «play next»), not the smart queue: row 1414.
     */
    data class Play(val id: String, val artistKey: String?, val style: String?, val family: String?, val kept: Boolean, val chosen: Boolean)

    /**
     * The styles the user's own listening adds to the session's [current] ones: a concrete style (never a generic one: pop, worship)
     * KNOWN for at least [JOIN_MIN_KEPT] songs the user CHOSE and kept, holding at least [JOIN_MIN_SHARE] of the chosen kept songs
     * whose style is known, or the style of the last [FOLLOW_RUN] songs when the user chose and kept all of them and they are that
     * one style (the user changed genre). Row 1414: a song the smart queue put there (a filler it let in as unknown, later found to be
     * salsa) never counts, however it was heard — the queue must not lock in its own drift. Skipped and unknown songs add nothing.
     * Empty when nothing new. [plays] oldest first.
     */
    fun joined(plays: List<Play>, current: Set<String>?): Set<String> {
        val have = current.orEmpty()
        val known = plays.filter { it.kept && it.chosen && it.style != null && it.style !in MusicStyle.YIELDING }
        val out = LinkedHashSet<String>()
        if (known.isNotEmpty()) {
            known.groupingBy { it.style!! }.eachCount().forEach { (style, n) ->
                if (style !in have && n >= JOIN_MIN_KEPT && n.toDouble() / known.size >= JOIN_MIN_SHARE) out += style
            }
        }
        if (plays.size >= FOLLOW_RUN) {
            val run = plays.takeLast(FOLLOW_RUN)
            val style = run.first().style
            if (style != null && style !in MusicStyle.YIELDING && style !in have && run.all { it.kept && it.chosen && it.style == style }) out += style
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

    /**
     * The ids of the songs the user KEPT that fit the session, newest first, at most [max]: what the next batches may seed from.
     * Row 1426: a song the smart queue put there seeds only when its style is PROVEN one of the session's (or it is one of the
     * context's own artists), never on its family alone: its radio is where the drift comes from.
     */
    fun keptSeeds(
        plays: List<Play>,
        styles: Set<String>?,
        families: Set<String>,
        ownArtists: Set<String>,
        max: Int = KEPT_SEEDS,
    ): List<String> = plays.asReversed().asSequence()
        .filter { it.kept && fits(it, styles, families, ownArtists) }
        .filter { it.chosen || (styles != null && it.style in styles) || (it.artistKey != null && it.artistKey in ownArtists) }
        .map { it.id }
        .distinct()
        .take(max)
        .toList()

    /**
     * The song a re-seed of a one-song queue grows from once its anchor is spent: a kept, fitting song not used yet ([used]: the seeds
     * already spent, the anchor among them, the one spent longest ago first) — row 1415: a spent one only when every kept song is spent.
     * Row 1462 (replaces row 1422's «the playing kept song, else the newest kept»): then the kept song spent longest ago, so the
     * re-seeds rotate through every kept song instead of repeating the one just spent; never a filler the gate let in, whose radio is
     * the drift. [current] only when nothing was kept yet (the song the re-seed used before row 1410).
     */
    fun driftProofSeed(current: String?, kept: List<String>, used: Collection<String>): String? {
        kept.firstOrNull { it !in used }?.let { return it }
        val order = used.toList()
        return kept.minByOrNull { order.lastIndexOf(it) } ?: current
    }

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
