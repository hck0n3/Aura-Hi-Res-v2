package iad1tya.echo.music.playback.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Row 2370: how «DJ Pro» hands one song over to the other, in shares of the mix: the old one ends its phrase and the new one takes
 * off at [at]; a bar is [bar] long. [blend]: two tracks without singing, the new one is heard more before it takes over. [apart]:
 * their beats cannot meet, and the new one waits without its drums ([DjMixShape.apart]) instead of coming in by its highs.
 */
data class DjHandover(val at: Float, val bar: Float, val blend: Boolean, val apart: Boolean = false) {
    /** How much later than in a usual mix the effect plays, to prepare that moment. */
    val late: Float get() = at - 0.6f
}

/**
 * Row 2312 (owner 2026-12-27: «solo escucho el mismo efecto de transición DJ … como si fuera un DJ de verdad»): how loud each
 * song is while an effect plays. Every style used to share the plain crossfade's volumes, so the tape stop, the echo or the
 * roll came in when the leaving song was already 7 to 27 dB under the new one: all of them were heard as the same fade. A DJ
 * lets the effect be heard and brings the new song in on it: the leaving song holds until [outHold] and is gone at [outGone];
 * the new one waits underneath ([under], as a share of its rise) until [inFrom] and is whole at [inFull]. Shares of the mix.
 * Design choices, not measurements; the same in Aura for PC (`crates/player/src/dj/style.rs`).
 */
data class DjMixShape(
    val outHold: Float,
    val outGone: Float,
    val under: Float,
    val inFrom: Float,
    val inFull: Float,
    /** Where the song goes away from behind its echo or reverb, for [heard]; past the end = it never does. */
    val cutAt: Float = 2f,
    /** Row 2338: where the new song gets to [under]. */
    val underAt: Float = inFrom,
    /** Row 2343: where the voice changes hands, for [voiceDb]; null = the new song never holds its own back. */
    val voiceAt: Float? = null,
    val voiceCutDb: Float = VOICE_CUT_DB,
    /** Row 2345: what [level] takes from the leaving song, in dB, and from where on. */
    val levelDb: Float = 0f,
    val levelAt: Float = 0f,
    /** Row 2345: how much of the leaving song is gone behind its effect, for [heard]. */
    val tailFall: Float = TAIL_FALL,
    /** Row 2370: set by [pro]. */
    val pro: DjHandover? = null,
) {
    /** Row 2370: the same effect as «DJ Pro» plays it: the new song comes in from its highs, and is whole as the other one leaves. */
    fun pro(style: DjOutStyle, h: DjHandover): DjMixShape = copy(
        outHold = 0.5f * h.at, // row 2390: these and [voiceDb], so that the new song is noticed as it comes in
        outGone = 1f,
        under = 0.72f,
        underAt = minOf(0.45f * h.at, h.at - h.bar),
        inFrom = h.at - h.bar,
        inFull = h.at + h.bar / 2f,
        cutAt = cutAt + h.late,
        voiceCutDb = if (h.apart) -2f else if (h.blend) -0.5f else -3.5f,
        levelDb = if (style == DjOutStyle.CURTAIN) -1f else levelDb,
        levelAt = if (style == DjOutStyle.CURTAIN) 0.32f + h.late else levelAt,
        pro = h,
    )

    /** Row 2370: where the progress [p] of the mix is in that of the effect. */
    fun fx(p: Float): Float = p - (pro?.late ?: 0f)

    /** The same for the filter of the new song. Row 2390: it comes out from under a wave little by little, from early on. */
    fun inFx(style: DjOutStyle, p: Float): Float =
        pro?.takeIf { style == DjOutStyle.WAVE }?.let { 0.5f + (p - 0.2f * it.at) / (3f * it.at) } ?: fx(p)

    /** Row 2370: what the highs of the old song step back by, in dB, for those of the new one. */
    fun roomDb(p: Float): Float = pro?.takeIf { !it.apart }?.let { ROOM_DB * DjMixCurves.smoothstep((p - 0.1f * it.at) / (0.45f * it.at)) } ?: 0f

    fun outGain(p: Float): Float = cos(HALF_PI * DjMixCurves.smoothstep((p - outHold) / (outGone - outHold))).coerceIn(0f, 1f)

    fun inGain(p: Float): Float {
        val rise = if (p < inFrom) under * DjMixCurves.smoothstep(p / underAt)
        else under + (1f - under) * DjMixCurves.smoothstep((p - inFrom) / (inFull - inFrom))
        return sin(HALF_PI * rise).coerceIn(0f, 1f)
    }

    /** How much of the leaving song may still sound behind its effect: the room the two songs need together counts this. */
    fun heard(p: Float): Float = 1f - tailFall * DjMixCurves.smoothstep((p - cutAt) / TAIL_LENGTH)

    /**
     * Row 2345 (owner 2026-12-29: «quiero que todas las transiciones tengan el mismo nivel de volumen»): the leaving song's volume on
     * top of [outGain] and of the room for both, so that every effect is heard as loud as the others. Measured on whole mixes.
     */
    fun level(p: Float): Float = 10f.pow(levelDb * DjMixCurves.smoothstep((p - levelAt) / 0.2f) / 20f)

    /**
     * Row 2326: the most both songs add up to, for the volumes [out] at [outP] and [inn] at [inP]. The one without its bass takes
     * less room: counted whole, a mix would sink by 5 dB while both sound.
     */
    fun sum(out: Float, outP: Float, inn: Float, inP: Float): Float =
        out * heard(outP) * (1f - BASS_ROOM * DjMixCurves.bassSwapShare(bassProgress(outP, leaves = true))) +
            inn * minOf(1f, lift(inP) * (1f - BASS_ROOM * (1f - DjMixCurves.bassSwapShare(bassProgress(inP))) - VOICE_ROOM * voiceCutDb * voiceHeld(inP) / VOICE_CUT_DB))

    /** The bass changes hands as the new song comes in: [p] as [DjMixCurves.bassSwapShare] takes it, with its middle there. */
    fun bassProgress(p: Float, leaves: Boolean = false): Float {
        val h = pro ?: return p - ((inFrom + inFull) / 2f - DjMixCurves.BASS_SWAP_CENTER)
        // Row 2370: on the first beat of the new phrase, never two at once.
        val from = if (leaves) h.at - 1.5f * h.bar else h.at - 0.35f * h.bar
        val to = if (leaves) h.at - 0.1f * h.bar else h.at + 0.3f * h.bar
        return DjMixCurves.BASS_SWAP_CENTER + ((p - from) / (to - from) * 2f - 1f) * DjMixCurves.BASS_SWAP_HALF_WIDTH
    }

    /** Row 2343: from where to where the new song gets its voice. */
    private fun voiceRange(): Pair<Float, Float>? =
        pro?.let { (it.at - it.bar) to (it.at + 0.6f * it.bar) } ?: voiceAt?.let { (it - VOICE_HALF) to (it + VOICE_HALF) }

    /** How much of its voice it still holds back, 1 to 0. */
    private fun voiceHeld(p: Float): Float =
        voiceRange()?.let { (from, to) -> 1f - DjMixCurves.smoothstep((p - from) / (to - from)) } ?: 0f

    /**
     * Row 2338: for two songs whose beats cannot meet: the new one is heard without its drums ([NO_DRUMS_HZ]) until those of the old
     * one are leaving, at [gone] ([drumsGone]), so that they are never heard against each other.
     */
    fun apart(gone: Float): DjMixShape = copy(inFrom = gone - 0.1f, inFull = gone + 0.12f, voiceCutDb = VOICE_APART_CUT_DB)

    /**
     * Row 2343: one voice and one tune at a time: those of the new song wait for the old one to leave ([voiceAt], [voiceGone]).
     * Until then only its beat is heard under the other (row 2390: in «DJ Pro» all of it but the bass, further down). In dB at [VOICE_HZ], at the new song's progress [p].
     */
    fun voiceDb(p: Float): Float {
        // Row 2370: its highs before its middle.
        val cut = pro?.takeIf { !it.apart }?.let { PRO_ONLY_HIGHS_DB + (voiceCutDb - PRO_ONLY_HIGHS_DB) * DjMixCurves.smoothstep((p - 0.1f * it.at) / (0.4f * it.at)) } ?: voiceCutDb
        return cut * voiceHeld(p)
    }

    /**
     * Row 2358: how much louder the new song is, as a gain, from the moment it has its voice until the mix is nearly over: both songs
     * turned down for the room of the two, the mix sank just as they changed, which was heard as a space between them.
     */
    fun lift(p: Float): Float = voiceRange()?.let { (from, to) ->
        val back = maxOf(minOf(LIFT_BACK, outGone - 0.12f), from + 0.08f)
        val rise = DjMixCurves.smoothstep((p - from) / (minOf(to, back) - from))
        1f + (LIFT - 1f) * rise * (1f - DjMixCurves.smoothstep((p - back) / 0.2f))
    } ?: 1f

    /**
     * Row 2362 (owner 2026-12-31, of how one song joins the other: «siento que ya le falta poco»): the same for the leaving song,
     * while the room for both and its effect take from it and the new one has no voice yet: measured, the mix sank by 2 to 3 dB there.
     * Not counted in [sum], which took back half of it: on real songs at full scale both together went past it in 9 samples of 20 mixes.
     */
    fun outLift(p: Float): Float {
        val back = pro?.let { it.at - 0.1f } ?: minOf(voiceAt ?: 1f, 0.6f)
        return 1f + (LIFT - 1f) * (if (pro != null) DjMixCurves.smoothstep((p - 0.03f) / 0.22f) else DjMixCurves.smoothstep((p - 0.1f) / 0.35f)) * (1f - DjMixCurves.smoothstep((p - back) / 0.15f))
    }

    /** Row 2338: the low-pass on the new song of such a pair: closed, and opening around the moment it comes in. */
    fun apartCutoffHz(p: Float): Float {
        val drop = (inFrom + inFull) / 2f
        val open = DjMixCurves.smoothstep((p - (drop - 0.08f)) / 0.16f)
        return CrossfadeDjSweep.exponentialInterpolate(if (pro != null) PRO_NO_DRUMS_HZ else NO_DRUMS_HZ, CrossfadeDjSweep.LOW_PASS_START_HZ, open)
    }

    companion object {
        /** Row 2338: how muffled a song is whose beat cannot meet the other's: it is heard, but not its drums. */
        const val NO_DRUMS_HZ = 700f

        /** Row 2390: in «DJ Pro» only the brightest of its drums are left out, and its middle is held back less to begin with. */
        const val PRO_NO_DRUMS_HZ = 1_600f
        const val PRO_ONLY_HIGHS_DB = -8f

        /** Row 2343: where voices and tunes are, how wide that is and how far the new song's step back. */
        const val VOICE_HZ = 1_000f
        const val VOICE_Q = 0.3f
        const val VOICE_CUT_DB = -18f
        const val VOICE_HALF = 0.1f

        /** Row 2343: and with no drums either ([apart]): together they would leave a hole. */
        const val VOICE_APART_CUT_DB = -9f

        /** Row 2358: the most of [lift], 3 dB, and from where on it goes back, at the latest. */
        const val LIFT = 1.4125375f
        private const val LIFT_BACK = 0.74f

        /** Row 2343: where a song that ends in a fade-out of its own has left, at the latest. */
        const val FADED = 0.5f

        /** Row 2338: where the drums of the old song leave, as a share of the mix. [brakeEnd]: of a tape stop. */
        fun drumsGone(style: DjOutStyle, brakeEnd: Float): Float = when (style) {
            DjOutStyle.TAPE_STOP -> minOf(brakeEnd - 0.1f, 0.78f) // row 2345: a long brake is slow enough by then
            DjOutStyle.SPACE, DjOutStyle.TAPE_ECHO -> 0.66f
            DjOutStyle.LOW_PASS_ECHO, DjOutStyle.BRAKE_ECHO -> 0.72f
            else -> 0.68f
        }

        /** Row 2343: and its voice: the low-pass and the room take it before the drums. */
        fun voiceGone(style: DjOutStyle, brakeEnd: Float): Float = when (style) {
            DjOutStyle.LOW_PASS, DjOutStyle.LOW_PASS_ECHO, DjOutStyle.SPACE, DjOutStyle.TAPE_ECHO, DjOutStyle.WAVE -> 0.61f // row 2362: WAVE and CURTAIN (were 0.68)
            DjOutStyle.CURTAIN -> 0.64f
            else -> drumsGone(style, brakeEnd)
        }

        private const val HALF_PI = (PI / 2).toFloat()

        /** The song behind the echo or the reverb goes away here, and only the repeats or the room are left. */
        const val ECHO_CUT = 0.72f
        const val REVERB_CUT = 0.6f
        const val CUT_LENGTH = 0.2f // rows 2317, 2318 (was 0.05): never cut
        const val GATE_AT = 0.25f
        const val GATE_FASTER = 0.5f
        const val RISER_DROP = 0.6f
        const val BACKSPIN_AT = 0.6f

        /** Row 2326: the share of a song's peaks that goes with its bass. */
        private const val BASS_ROOM = 0.3f

        /** Row 2343: and with its voice (row 2358: 0.5, as measured; was 0.35). */
        private const val VOICE_ROOM = 0.5f

        /** Row 2370: see [roomDb], and above which frequency. */
        const val ROOM_DB = -5f
        const val ROOM_HZ = 4_000f

        private const val TAIL_FALL = 0.65f
        private const val TAIL_LENGTH = 0.2f

        /** A mix shorter than this has no room for the showy effects of row 2312. */
        const val SHOW_MIN_MS = 4_000L

        /** With less of the leaving song left than this share of the new one's fade, the plain volumes: never a gap. */
        const val MIN_OVERLAP = 0.8f

        fun backspinMs(fadeMs: Long): Long = minOf(1_000L, (0.35f * fadeMs).toLong())

        /** How far the song behind the effect has gone away at [p], for a cut that starts at [at]. */
        fun cutShare(p: Float, at: Float): Float = DjMixCurves.smoothstep((p - at) / CUT_LENGTH)

        /**
         * The volumes for [style] in a mix of [fadeMs], or null for the crossfade's own. [fxEndMs]: where a tape stop or a loop
         * roll ends, in ms from the start of the mix.
         */
        fun of(style: DjOutStyle, fadeMs: Long, fxEndMs: Double = 0.0): DjMixShape? = when (style) {
            DjOutStyle.CLEAN -> null
            DjOutStyle.LOW_PASS -> together(0.62f, 1f, 0.66f, cutAt = 0.62f) // row 2358: the low-pass takes its peaks
            DjOutStyle.HIGH_PASS -> DjMixShape(0.6f, 0.95f, 0.45f, 0.4f, 0.8f)
            DjOutStyle.RADIO -> DjMixShape(0.55f, 0.95f, 0.45f, 0.4f, 0.8f)
            DjOutStyle.JET, DjOutStyle.PAN -> DjMixShape(0.6f, 1f, 0.45f, 0.4f, 0.85f)
            DjOutStyle.ECHO -> together(0.75f, 1f, 0.62f, cutAt = ECHO_CUT)
            DjOutStyle.LOW_PASS_ECHO -> together(0.75f, 1f, 0.62f, cutAt = 0.66f) // row 2358
            DjOutStyle.REVERB -> DjMixShape(0.7f, 1f, 0.4f, 0.5f, 0.78f, cutAt = REVERB_CUT)
            DjOutStyle.GATE -> DjMixShape(0.65f, 0.85f, 0.4f, 0.5f, 0.8f)
            DjOutStyle.RISER -> DjMixShape(0.58f, 0.66f, 0.35f, 0.56f, 0.64f)
            DjOutStyle.BACKSPIN -> after(BACKSPIN_AT + backspinMs(fadeMs) / fadeMs.toFloat(), 0.06f)
            DjOutStyle.TAPE_STOP -> (fxEndMs / fadeMs).toFloat().coerceIn(0.5f, 0.95f).let { // row 2318: never cut
                // Row 2345: the long brake: its slow end is loud next to a quiet song, and what it is turned down by is room for the new one.
                if (it > 0.9f) together(it - 0.2f, it, 0.62f, cutAt = 0.56f).copy(levelDb = -3.5f, levelAt = 0.56f, tailFall = 0.33f) else together(it - 0.2f, it, 0.62f)
            }
            DjOutStyle.LOOP_ROLL -> after((fxEndMs / fadeMs).toFloat(), 0.06f)
            // Row 2317.
            DjOutStyle.SPACE -> together(0.7f, 1f, 0.64f, cutAt = 0.72f)
            DjOutStyle.TAPE_ECHO -> together(0.76f, 1f, 0.6f, cutAt = 0.62f)
            DjOutStyle.BRAKE_ECHO -> together(0.8f, 1f, 0.62f, cutAt = 0.78f).copy(levelDb = -1.8f, levelAt = 0.5f) // row 2345 (row 2359: was -2.8, its slow end is shorter)
            // Nothing of the new song until its turntable starts: not even what the audio track held of it.
            DjOutStyle.DECKS -> DjMixShape(0.8f, 1f, 0f, DjSpinUp.SPIN_AT, 0.64f, cutAt = 0.78f, levelDb = -1f, levelAt = 0.15f) // rows 2345 and 2359 (was -1.8)
            // Row 2360: the effect is over the new song, which waits until it has had its say.
            DjOutStyle.CURTAIN -> DjMixShape(0.56f, 1f, 0.75f, 0.48f, 0.76f, cutAt = 0.4f, underAt = 0.3f, tailFall = 0.35f, levelDb = -1f, levelAt = 0.32f)
            DjOutStyle.WAVE -> DjMixShape(0.8f, 1f, 0.6f, 0.5f, 0.74f, cutAt = 0.52f, underAt = 0.3f, tailFall = 0.65f) // row 2365: these three to the end, little by little
        }

        /**
         * Row 2326 (owner 2026-12-27: «las transiciones DJ terminan solas sin mezclar las canciones»): both songs together first, as
         * loud as each other for half of the mix, and then the effect.
         */
        private fun together(outHold: Float, outGone: Float, inFull: Float, cutAt: Float = 2f) =
            DjMixShape(outHold, outGone, under = 0.6f, inFrom = 0.3f, inFull = inFull, cutAt = cutAt)

        /** For an effect that ends in silence at [end]: whole until [going] before, and the new song lands on it. */
        private fun after(end: Float, going: Float): DjMixShape {
            val e = end.coerceIn(0.3f, 0.95f)
            return DjMixShape(e - going, e, 0.4f, e - 0.24f, e + 0.05f)
        }
    }
}
