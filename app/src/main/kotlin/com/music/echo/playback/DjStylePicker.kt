package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjOutStyle

/**
 * Row 1588 (owner, 2.0.76-beta5: «quiero que la decisión la tengas tú… que tenga una buena lógica a la hora de aplicar
 * los efectos de DJ», and «puede identificar en qué tipo de música meter los efectos»): which outgoing styles suit a song,
 * by the genre family Aura already knows of it ([iad1tya.echo.music.reco.MusicStyle]). One small table, easy to tune.
 * Every value is a design choice, not a measurement.
 */
internal object DjGenreTable {

    enum class GenreClass(val log: String) {
        /** Urban, dance, electronic, tropical. */
        ENERGETIC("energetic"),

        /** Rock and alternative. */
        ROCK("rock"),

        /** Ballads, romantic, acoustic, classical, jazz, soul, worship. */
        SOFT("soft"),

        /** Genre not known. */
        UNKNOWN("unknown"),
    }

    /**
     * Row 2313 (owner 2026-12-27, after hearing the thirteen effects one by one: «1, 4, 6 …, 11, estos fueron los que me
     * gustaron»): the only effects a DJ transition plays, for any music. The other ones stay in the code, never chosen. Row 2314
     * (owner, the same day, after hearing it with his music: «los cortes al ritmo … no me gustó … eliminarla de todos»): no gate.
     * Row 2360 (owner 2026-12-30, after hearing the seven of row 2317 with their names): no echoes, no brakes and no turntables;
     * the curtain and the wave, from a third sample.
     */
    val CHOSEN_PRO = setOf(DjOutStyle.LOW_PASS, DjOutStyle.SPACE, DjOutStyle.CURTAIN, DjOutStyle.WAVE)

    /**
     * Row 2398 (owner 2027-01-01: «Al DJ normal que tenemos agrega los nuevos efectos que tiene DJ pro»): and those of «DJ Pro», which
     * plays them in its own way ([iad1tya.echo.music.playback.audio.DjLiveKind]) and keeps the four above.
     */
    val CHOSEN = CHOSEN_PRO + setOf(DjOutStyle.AIR, DjOutStyle.SWIRL)

    val ELIGIBLE: Map<GenreClass, Set<DjOutStyle>> = GenreClass.values().associateWith { CHOSEN }

    /** Row 2413: what music a song is, with the names of MusicStyle; null = not known. */
    data class Kind(val style: String?, val family: String?) {
        /**
         * Whether a DJ keeps the two together only for a moment: salsa and merengue are played by hand and their tempo drifts, and a
         * change of genre is a change of rhythm (the owner chose it so, 2027-01-01). Each tropical music is a dance of its own.
         */
        fun brief(next: Kind): Boolean {
            fun differ(a: String?, b: String?) = a != null && b != null && a != b
            return style in PLAYED || next.style in PLAYED || differ(family, next.family) || family == "tropical" && differ(style, next.style)
        }
    }

    private val PLAYED = setOf("salsa", "merengue")

    /** Styles (MusicStyle ids) that decide on their own, whatever their family says. */
    private val SOFT_STYLES = setOf(
        "balada", "bolero", "bachata", "trova", "fado", "bossa", "mpb", "lofi", "ambient", "lounge", "gospel", "classical",
        "opera", "soundtrack", "musical", "jazz", "blues", "swing", "motown", "rnb", "doowop", "folk", "folklore", "country",
    )
    private val ENERGETIC_STYLES = setOf(
        "kpop", "hyperpop", "eurodance", "tropipop", "disco", "funk", "funkbr", "samba", "forro", "dancehall", "phonk",
    )

    /** Families (MusicStyle.FAMILY_*) for every other style. Missing families are [GenreClass.UNKNOWN]. */
    private val FAMILIES = mapOf(
        "urbano" to GenreClass.ENERGETIC,
        "electronica" to GenreClass.ENERGETIC,
        "tropical" to GenreClass.ENERGETIC,
        "afro" to GenreClass.ENERGETIC,
        "rock" to GenreClass.ROCK,
        "jazz-blues" to GenreClass.SOFT,
        "worship" to GenreClass.SOFT,
        "clasica" to GenreClass.SOFT,
        "chill" to GenreClass.SOFT,
        "iberica" to GenreClass.SOFT,
        "rnb" to GenreClass.SOFT,
        "country" to GenreClass.SOFT,
    )

    fun classOf(style: String?, family: String?): GenreClass = when {
        style != null && style in SOFT_STYLES -> GenreClass.SOFT
        style != null && style in ENERGETIC_STYLES -> GenreClass.ENERGETIC
        else -> family?.let { FAMILIES[it] } ?: GenreClass.UNKNOWN
    }

    /**
     * Row 1598 (owner, beta 5: «la frenada de disco no la he escuchado … más de 20 canciones»; most of his songs have no
     * known genre): a song whose genre Aura does not know but whose tempo it measured in [ENERGETIC_BPM] is mixed as
     * energetic. A slow or unmeasured one stays unknown. Review: the detector searches 70–180 BPM, so the range starts at
     * 105 (quiet pop, R&B and worship around 90–100 stay out) and two readings of the same song must agree
     * ([TEMPO_AGREE]); a slow ballad read at double tempo can still pass [NO VERIFICADO on real songs].
     */
    val ENERGETIC_BPM = 105.0..180.0
    const val TEMPO_AGREE = 0.04

    fun fromMeasuredTempo(bpmZ: Double?, bpmA: Double?): GenreClass {
        val bpms = listOfNotNull(bpmZ, bpmA).filter { it > 0.0 }
        if (bpms.isEmpty()) return GenreClass.UNKNOWN
        if (bpms.size == 2 && kotlin.math.abs(bpms[0] - bpms[1]) > TEMPO_AGREE * bpms.max()) return GenreClass.UNKNOWN
        return if (bpms.all { it in ENERGETIC_BPM }) GenreClass.ENERGETIC else GenreClass.UNKNOWN
    }

    /**
     * Row 2231 (owner 2026-12-24, «a veces solo hace el fundido cruzado normal, suave … quiero que se noten los efectos»): a DJ
     * transition always carries an effect. The clean mix is left out whenever another style is allowed.
     */
    fun withEffect(styles: Set<DjOutStyle>): Set<DjOutStyle> = (styles - DjOutStyle.CLEAN).ifEmpty { styles }

    /**
     * Two songs of different families: the more conservative set of the two (their common styles). Row 1598: a side whose
     * genre is unknown (the new song, not measured yet) does not narrow the other one's set.
     */
    fun eligible(out: GenreClass, inc: GenreClass): Set<DjOutStyle> = when {
        inc == GenreClass.UNKNOWN && out != GenreClass.UNKNOWN -> ELIGIBLE.getValue(out)
        out == GenreClass.UNKNOWN && inc != GenreClass.UNKNOWN -> ELIGIBLE.getValue(inc)
        else -> ELIGIBLE.getValue(out) intersect ELIGIBLE.getValue(inc)
    }
}

/**
 * Owner 2026-12-21 («lo mejor de lo mejor en las transiciones … sin ser repetitiva», option «Pareja + frases»): how well the two
 * songs of a transition fit by their beat, as automatic DJs judge a pair before choosing how to mix it. A long, clean blend of two
 * drum grids that do not line up is the classic «trainwreck»; DJ tools then leave on an echo, a reverb or a stop instead
 * (Spotify's automix falls back to an echo-out), and keep the long clean blends for beat-matched pairs.
 */
internal enum class DjPairFit(val log: String) {
    /** The incoming song was stretched and placed on the outgoing grid (row 1474) and arrived on time. */
    MATCHED("matched"),

    /** Both songs have a steady measured tempo but this blend is not beat-matched: their beats run against each other. */
    CLASH("clash"),

    /** A tempo is missing or not steady: nothing is known of how the beats meet. */
    UNKNOWN("unknown");

    companion object {
        fun of(beatMatched: Boolean, bpmOut: Double?, bpmIn: Double?): DjPairFit = when {
            beatMatched -> MATCHED
            (bpmOut ?: -1.0) > 0.0 && (bpmIn ?: -1.0) > 0.0 -> CLASH
            else -> UNKNOWN
        }

        /**
         * Row 2338: whether the new song's beat has to wait for the old one's to leave. Row 2396: whenever they are not matched, also
         * when none was found in one of them: not found is not the same as not there.
         */
        fun apart(pair: DjPairFit): Boolean = pair != MATCHED
    }
}

/**
 * Row 1588: picks each DJ transition's outgoing style so that even two hours of one genre never feel repetitive or tiring.
 * Pure, in memory only; [random] is injected for the tests. The numbers are design choices kept in the companion.
 *  - Tiers: [Tier.BASE] (low-pass, clean, high-pass, radio, jet, pan), [Tier.ACCENT] (echo, reverb, low-pass+echo, gate, space, tape echo),
 *    [Tier.SHOW] (loop roll, tape stop, riser, backspin, echo brake, decks). A weighted draw over the styles the genres allow, each with the
 *    [TIER_WEIGHT] of its tier. Row 2312: each style has its own, no longer a share of its tier's; without the clean mix (row 2231)
 *    the low-pass was alone in its tier on soft music and took one transition in three.
 *  - Never one of the last styles, up to [NO_REPEAT] of them where the genres allow enough others; one used in the last [RECENT_NEAR] transitions weighs [RECENT_NEAR_FACTOR], in the last
 *    [HISTORY] [RECENT_FAR_FACTOR].
 *  - Cooldowns in transitions: tape stop [TAPE_STOP_GAP] apart, loop roll [LOOP_ROLL_GAP], each other turntable stop [TAPE_STOP_GAP], any SHOW [SHOW_GAP] after
 *    another; after [MAX_NON_BASE_RUN] non-BASE in a row a BASE one is forced.
 *  - A manual change within [RAPID_MANUAL_MS] of the one before (rapid skipping): no SHOW. Row 2360 (owner: «solo escucho dos
 *    transiciones»): no longer BASE only, which with one plain style was the same one every other time.
 *  - An abrupt ending prefers an echo (row 1473): the echo styles the genres allow weigh [HARD_ENDING_ECHO_FACTOR]. Row
 *    1619 (owner 2026-12-17, «Eco solo más probable»): a preference, no longer the only choice — a ballad that ends
 *    abruptly had the plain echo alone and sounded the same every time.
 *  - An [energetic] song weighs the clean mix by [ENERGETIC_CLEAN_FACTOR] (row 1587). Row 2231: the DJ transitions no longer
 *    offer the clean mix ([DjGenreTable.withEffect]) unless it is the only style allowed.
 */
internal class DjStylePicker(private val random: kotlin.random.Random = kotlin.random.Random.Default) {

    enum class Tier { BASE, ACCENT, SHOW }

    private val history = ArrayDeque<DjOutStyle>()
    private val lastAt = HashMap<DjOutStyle, Int>()
    private var lastShowAt = -1_000
    private var count = 0
    private var lastManualAtMs = Long.MIN_VALUE

    /** Row 2394: whose turn it is among the effects of «DJ Pro», kept across restarts. */
    var turn = -1
        private set

    val last: DjOutStyle? get() = history.lastOrNull()

    /** Row 2100: the flavour each style had the last time it played (kept with the styles by [encode]). */
    private val lastFlavor = HashMap<DjOutStyle, iad1tya.echo.music.playback.audio.DjFlavor>()

    /** Row 2100 review: what each style's last flavour sounded like (the echo's delay, the brake's length, in ms). */
    private val lastSoundMs = HashMap<DjOutStyle, Int>()

    /**
     * Row 2100 (owner 2026-12-22, «los siento repetitivos»): how [style] plays this time — one of [DjFlavor.ALL], never the one it had
     * the last time; a style a flavour does not change always plays [DjFlavor.STANDARD]. An echo (at [bpm], 0 when unknown) or a tape
     * stop (in a fade of about [fadeOutMs]) also skips a flavour that would sound like the last one played ([DjFlavor.SOUND_ALIKE]).
     */
    fun flavorFor(style: DjOutStyle, bpm: Float = 0f, fadeOutMs: Long = Long.MAX_VALUE): iad1tya.echo.music.playback.audio.DjFlavor {
        if (!iad1tya.echo.music.playback.audio.DjFlavor.varies(style)) return iad1tya.echo.music.playback.audio.DjFlavor.STANDARD
        fun soundMs(f: iad1tya.echo.music.playback.audio.DjFlavor): Int? = when {
            style.echo || style == DjOutStyle.TAPE_ECHO -> DjMixPlanning.echoDelayMs(bpm, f.echoBeats)
            style == DjOutStyle.TAPE_STOP ->
                iad1tya.echo.music.playback.audio.DjFlavor.tapeStopMs(iad1tya.echo.music.playback.audio.DjFlavor.fit(f, fadeOutMs))
            else -> null
        }
        val others = iad1tya.echo.music.playback.audio.DjFlavor.ALL.filter { it != lastFlavor[style] }
        val lastMs = lastSoundMs[style]?.toFloat()
        val choices = if (lastMs == null) others else others.filter { f ->
            val ms = soundMs(f)?.toFloat() ?: return@filter true
            maxOf(ms, lastMs) / minOf(ms, lastMs) >= iad1tya.echo.music.playback.audio.DjFlavor.SOUND_ALIKE
        }.ifEmpty { others }
        val pick = choices[random.nextInt(choices.size)]
        lastFlavor[style] = pick
        soundMs(pick)?.let { lastSoundMs[style] = it } ?: lastSoundMs.remove(style)
        return pick
    }

    /**
     * Row 2100 review: the tape stop as it is really heard ([ms], fitted to the fade that plays), from the fade loop; the next one
     * is told apart from this, not from the estimate [flavorFor] made.
     */
    fun heardBrake(ms: Int) {
        if (ms > 0) lastSoundMs[DjOutStyle.TAPE_STOP] = ms
    }

    fun next(
        eligible: Set<DjOutStyle>,
        hardEnding: Boolean,
        manual: Boolean,
        nowMs: Long,
        loopRollPossible: Boolean,
        energetic: Boolean = false,
        pair: DjPairFit = DjPairFit.UNKNOWN,
        fadeMs: Long = Long.MAX_VALUE,
        apart: Boolean = false,
        pro: Boolean = false,
    ): DjOutStyle {
        val rapid = manual && lastManualAtMs != Long.MIN_VALUE && nowMs - lastManualAtMs in 0 until RAPID_MANUAL_MS
        if (manual) lastManualAtMs = nowMs
        val n = count++
        if (pro) { // row 2418: one after the other: there are enough of them for none to feel repeated
            turn = (turn + 1) % TURNS
            val own = iad1tya.echo.music.playback.audio.DjLiveKind.ofTurn(turn).second
            val room = own !in iad1tya.echo.music.playback.audio.DjTail.STYLES || fadeMs >= iad1tya.echo.music.playback.audio.DjMixShape.SHOW_MIN_MS
            return (if (own in eligible && room) own else DjOutStyle.LOW_PASS).also { remember(it, n) }
        }
        val candidates = eligible.filter { s ->
            (s != DjOutStyle.DECKS || !apart) && // row 2338: its turntable starts over the old beat
                (s != DjOutStyle.LOOP_ROLL || loopRollPossible) &&
                (s != DjOutStyle.TAPE_STOP || n - (lastAt[s] ?: -1_000) >= TAPE_STOP_GAP) &&
                (s != DjOutStyle.BACKSPIN && s != DjOutStyle.BRAKE_ECHO && s != DjOutStyle.DECKS || n - (lastAt[s] ?: -1_000) >= TAPE_STOP_GAP) &&
                (s !in iad1tya.echo.music.playback.audio.DjTail.STYLES || fadeMs >= iad1tya.echo.music.playback.audio.DjMixShape.SHOW_MIN_MS) &&
                (s != DjOutStyle.LOOP_ROLL && s != DjOutStyle.RISER || n - (lastAt[s] ?: -1_000) >= LOOP_ROLL_GAP) &&
                (s != DjOutStyle.BACKSPIN && s != DjOutStyle.RISER || fadeMs >= iad1tya.echo.music.playback.audio.DjMixShape.SHOW_MIN_MS) &&
                (tierOf(s) != Tier.SHOW || !rapid && n - lastShowAt >= SHOW_GAP)
        }
        val nonBaseRun = history.size >= MAX_NON_BASE_RUN && history.takeLast(MAX_NON_BASE_RUN).none { tierOf(it) == Tier.BASE }
        val base = candidates.filter { tierOf(it) == Tier.BASE }
        val pool = when {
            nonBaseRun -> base
            else -> candidates
        }.ifEmpty { base }.ifEmpty { listOf(DjOutStyle.LOW_PASS) }
        val prev = history.lastOrNull()
        // Row 2231 review: a base tier of one style (soft music without the clean mix) never repeats it; another allowed style plays.
        val rest = history.takeLast((eligible.size / 2).coerceIn(1, NO_REPEAT)) // rows 2312, 2314: half of them
        val choices = pool.filter { it !in rest }.ifEmpty { candidates.filter { it !in rest } }.ifEmpty { pool.filter { it != prev } }
            .ifEmpty { candidates.filter { it != prev } }.ifEmpty { pool }
        val recent = history.toList()
        val weights = choices.map { s ->
            val near = recent.takeLast(RECENT_NEAR).contains(s)
            val recency = if (near) RECENT_NEAR_FACTOR else if (s in recent) RECENT_FAR_FACTOR else 1.0
            val clean = if (energetic && s == DjOutStyle.CLEAN) ENERGETIC_CLEAN_FACTOR else 1.0 // row 1587
            val echo = if (hardEnding && s.echo) HARD_ENDING_ECHO_FACTOR else 1.0 // rows 1473, 1619
            val fit = PAIR_FACTOR[pair]?.get(s) ?: 1.0 // owner 2026-12-21: how the two songs' beats meet
            TIER_WEIGHT.getValue(tierOf(s)) * recency * clean * echo * fit
        }
        var x = random.nextDouble() * weights.sum()
        var pick = choices.last()
        for (i in choices.indices) {
            x -= weights[i]
            if (x < 0.0) {
                pick = choices[i]
                break
            }
        }
        remember(pick, n)
        return pick
    }

    private fun remember(pick: DjOutStyle, n: Int) {
        history.addLast(pick)
        while (history.size > HISTORY) history.removeFirst()
        lastAt[pick] = n
        if (tierOf(pick) == Tier.SHOW) lastShowAt = n
    }

    /**
     * What the picker remembers, as one line, so a restart of the app does not wipe it: the last [HISTORY] styles and how
     * many transitions ago each style and the last showy one were used (the cooldowns). The rapid-skip clock is not kept.
     */
    fun encode(): String {
        val hist = history.joinToString(",") { it.log }
        val ago = lastAt.entries.filter { count - it.value < MEMORY_AGO_CAP }.joinToString(",") { "${it.key.log}:${count - it.value}" }
        val show = (count - lastShowAt).coerceAtMost(MEMORY_AGO_CAP)
        val flav = lastFlavor.entries.joinToString(",") { "${it.key.log}:${iad1tya.echo.music.playback.audio.DjFlavor.ALL.indexOf(it.value)}" } // row 2100
        val snd = lastSoundMs.entries.joinToString(",") { "${it.key.log}:${it.value}" }
        return "v=1\thist=$hist\tago=$ago\tshow=$show\tflav=$flav\tsnd=$snd\tturn=$turn"
    }

    /**
     * Takes back a memory saved by [encode], only before this picker chose anything (what it chose since wins). Unknown
     * style names and malformed parts are skipped. Returns true when something was taken.
     */
    fun restore(text: String): Boolean {
        if (count != 0 || history.isNotEmpty()) return false
        val byLog = DjOutStyle.values().associateBy { it.log }
        var taken = false
        for (field in text.trim().split('\t')) {
            val key = field.substringBefore('=', "")
            val value = field.substringAfter('=', "")
            when (key) {
                "hist" -> value.split(',').mapNotNull { byLog[it] }.takeLast(HISTORY).forEach {
                    history.addLast(it)
                    taken = true
                }
                "ago" -> value.split(',').forEach { part ->
                    val style = byLog[part.substringBefore(':')]
                    val ago = part.substringAfter(':', "").toIntOrNull()
                    if (style != null && ago != null && ago in 1 until MEMORY_AGO_CAP) {
                        lastAt[style] = -ago
                        taken = true
                    }
                }
                "show" -> value.toIntOrNull()?.takeIf { it in 1 until MEMORY_AGO_CAP }?.let {
                    lastShowAt = -it
                    taken = true
                }
                "turn" -> value.toIntOrNull()?.takeIf { it in 0 until TURNS }?.let {
                    turn = it
                    taken = true
                }
                "flav" -> value.split(',').forEach { part -> // row 2100
                    val style = byLog[part.substringBefore(':')]
                    val flavor = part.substringAfter(':', "").toIntOrNull()?.let { iad1tya.echo.music.playback.audio.DjFlavor.ALL.getOrNull(it) }
                    if (style != null && flavor != null && iad1tya.echo.music.playback.audio.DjFlavor.varies(style)) {
                        lastFlavor[style] = flavor
                        taken = true
                    }
                }
                "snd" -> value.split(',').forEach { part -> // row 2100 review
                    val style = byLog[part.substringBefore(':')]
                    val ms = part.substringAfter(':', "").toIntOrNull()
                    if (style != null && ms != null && ms in 1..10_000 && iad1tya.echo.music.playback.audio.DjFlavor.varies(style)) {
                        lastSoundMs[style] = ms
                        taken = true
                    }
                }
            }
        }
        return taken
    }

    companion object {
        val TIER_WEIGHT = mapOf(Tier.BASE to 1.0, Tier.ACCENT to 1.0, Tier.SHOW to 1.0) // row 2317 (showy 0.6 before): all evenly
        private val TURNS = iad1tya.echo.music.playback.audio.DjLiveKind.TURNS
        const val NO_REPEAT = 3 // row 2312
        const val HISTORY = 6

        /** Saved distances past this mean «long ago» (every cooldown is far shorter). */
        const val MEMORY_AGO_CAP = 1_000

        /** Where [encode] is kept, in the app's files dir. */
        const val MEMORY_FILE = "dj_style_memory.txt"
        const val RECENT_NEAR = 3
        const val RECENT_NEAR_FACTOR = 0.2
        const val RECENT_FAR_FACTOR = 0.5
        const val TAPE_STOP_GAP = 3 // row 2313 (was 8): one of four now
        const val LOOP_ROLL_GAP = 5
        const val SHOW_GAP = 2 // row 2317 (was 3): three of seven are showy
        const val MAX_NON_BASE_RUN = 5 // row 2317 (was 3): only one of seven is plain
        const val RAPID_MANUAL_MS = 10_000L // row 1598 (was 20 s)

        /** Row 1619 (owner 2026-12-17): how much more an echo style weighs when the outgoing song ends abruptly. */
        const val HARD_ENDING_ECHO_FACTOR = 3.0

        /**
         * Owner 2026-12-21 («Pareja + frases»): each style's weight by how the pair's beats meet ([DjPairFit]); a style not
         * listed weighs 1.0, and [DjPairFit.UNKNOWN] changes nothing. Design values, not measured: beat-matched pairs lean to
         * the long blends where both grooves run together (clean, the filter sweeps, the roll on the shared grid); pairs whose
         * beats clash lean to the styles that take the outgoing groove away (echo, reverb, the dark sweep, the stop) and
         * rarely get the clean blend or the thin high-pass, which leave its drums running against the new ones.
         */
        val PAIR_FACTOR: Map<DjPairFit, Map<DjOutStyle, Double>> = mapOf(
            DjPairFit.MATCHED to mapOf(
                DjOutStyle.CLEAN to 1.6, DjOutStyle.LOW_PASS to 1.3, DjOutStyle.HIGH_PASS to 1.3, DjOutStyle.LOOP_ROLL to 1.5,
                DjOutStyle.ECHO to 0.7, DjOutStyle.LOW_PASS_ECHO to 0.8, DjOutStyle.REVERB to 0.7,
                DjOutStyle.GATE to 1.3, DjOutStyle.RISER to 1.3,
            ),
            DjPairFit.CLASH to mapOf(
                DjOutStyle.CLEAN to 0.3, DjOutStyle.HIGH_PASS to 0.6, DjOutStyle.LOOP_ROLL to 0.5,
                DjOutStyle.ECHO to 1.8, DjOutStyle.LOW_PASS_ECHO to 1.8, DjOutStyle.REVERB to 1.8, DjOutStyle.TAPE_STOP to 1.5,
                DjOutStyle.GATE to 0.6, DjOutStyle.BACKSPIN to 1.5, DjOutStyle.RISER to 1.3,
                DjOutStyle.SPACE to 1.5, DjOutStyle.TAPE_ECHO to 1.5, DjOutStyle.BRAKE_ECHO to 1.5, DjOutStyle.DECKS to 1.5,
            ),
        )

        /** Row 1587: an energetic song is mixed clean less often (it loses the most without an effect). */
        const val ENERGETIC_CLEAN_FACTOR = 0.5

        fun tierOf(s: DjOutStyle): Tier = when (s) {
            DjOutStyle.LOW_PASS, DjOutStyle.CLEAN, DjOutStyle.HIGH_PASS, DjOutStyle.RADIO, DjOutStyle.JET, DjOutStyle.PAN,
            DjOutStyle.AIR, DjOutStyle.SWIRL -> Tier.BASE // row 2398
            DjOutStyle.ECHO, DjOutStyle.REVERB, DjOutStyle.LOW_PASS_ECHO, DjOutStyle.GATE,
            DjOutStyle.SPACE, DjOutStyle.TAPE_ECHO, DjOutStyle.CURTAIN, DjOutStyle.WAVE -> Tier.ACCENT
            DjOutStyle.LOOP_ROLL, DjOutStyle.TAPE_STOP, DjOutStyle.RISER, DjOutStyle.BACKSPIN,
            DjOutStyle.BRAKE_ECHO, DjOutStyle.DECKS -> Tier.SHOW
        }
    }
}
