package iad1tya.echo.music.playback

import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

object CrossfadeMath {

    /** -1 dBTP: the most one player puts out while its Superpowered chain (and so its true-peak limiter) runs. */
    const val LIMITED_PEAK_LINEAR = 0.8912509f

    /**
     * Row 912: the gain BOTH players get while they overlap, so their sum can never pass 0 dBFS. Each player peaks at
     * most at [peakLinear], so the sum peaks at most at `(fadeIn + fadeOut) * peakLinear`; this brings that back to 1.0.
     * It is exactly 1 whenever the sum already fits — both ends of every fade, and the whole of every curve whose gains
     * add up to 1 or less — so it never steps. On the equal-power curves it dips by at most 2 dB at mid-blend behind the
     * limiter (3 dB without it), only for the instants the two gains together pass that limit. The curves themselves
     * ([getGains]) are untouched.
     */
    fun overlapHeadroom(fadeIn: Float, fadeOut: Float, peakLinear: Float): Float {
        val worst = (fadeIn + fadeOut) * peakLinear
        return if (worst > 1f) 1f / worst else 1f
    }

    /** Row 1597: where the leaving song's soft landing starts, as a share of its fade. */
    const val LANDING_START = 0.6f

    /**
     * Row 1597 (owner, beta 5: «al final de cada transición las canciones se escuchan cortadas … no la termina de bajar del
     * todo y se siente el corte»): an equal-power fade-out (curve 4: cos) is still at about −13 dB at 85 % of its fade and
     * falls fastest right at its end, which the ear hears as a cut. From [LANDING_START] on, the leaving song's gain [g] is
     * eased into g·g (the equal-gain landing of curve 8), so it reaches silence gradually, with a flat landing. Before
     * [LANDING_START] nothing changes; the incoming song's curve never changes.
     */
    fun softLanding(g: Float, p: Float): Float {
        if (p <= LANDING_START) return g
        val x = ((p - LANDING_START) / (1f - LANDING_START)).coerceIn(0f, 1f)
        val ease = x * x * (3f - 2f * x)
        val c = g.coerceIn(0f, 1f)
        return c * (1f - ease + ease * c)
    }

    /**
     * Gain pair (incoming, outgoing) for crossfade progress [p] in 0..1, per the selected style.
     *  0 = Linear: straight amplitude ramp (1 - p); amplitude sum never exceeds 1.0.
     *  1 = Smooth/equal-power (default): sin/cos keep incoming^2 + outgoing^2 = 1 (constant power), so
     *      both tracks carry the SAME power through the blend — the natural, even crossfade.
     *  2 = Long S-curve: equal-power but eased timing (very gradual in/out).
     *  3 = Exponential (quick): each track dominates its half, snappier handover.
     *  4 = «Cruce natural» (row 1256, owner beta 19 «el efecto de salida casi no se nota»): equal-power
     *      sin/cos over the WHOLE window, so the outgoing falls through the entire transition (−3 dB at
     *      the midpoint, still audible near the end) instead of the old smoothstep pair squeezed into the
     *      first 85%, which held it near full level and then silenced it for the last 15%.
     *  5 = V-fade (sequential, Poweramp-style "fade out, then in"): the outgoing fades fully OUT over
     *      the first half, then the incoming fades fully IN over the second half — the two songs are
     *      NEVER audible at once, so key/tempo clashes are impossible by design. The handover is
     *      back-to-back (a=b=0.5): the instant the outgoing dies the incoming is born — no silence
     *      gap, so the never-silence invariant holds (the research's configurable-gap variant was
     *      deliberately dropped for that reason).
     *  6 = Logarithmic / dB-linear (R=60dB, ffmpeg "log" / audio taper): a straight line on the dB
     *      scale — the decay the ear perceives as EVEN (the classic mastering/radio fade). Each track
     *      sits near −30dB at the midpoint, so the songs barely overlap audibly: the old one "dies
     *      for real" and the new one is born. The −60dB floor is spliced out exactly (subtract and
     *      renormalize) so the endpoints land at exactly 0 and 1.
     *  7 = Deep dip (CUBIC dipped): both gains are cubes, so the summed amplitude dips to 0.25 (−12dB)
     *      at the center — a clearly-audible "breath" between songs without ever reaching silence.
     *      Deliberately CUBIC, not parabolic: the parabolic dipped family is byte-identical to curve 3
     *      (Exponencial), so this deeper variant is what earns its own slot in the A/B set — the middle
     *      ground between curve 3's gentle −6dB dip and the V-fade's full valley.
     *  8 = Equal-GAIN raised cosine ("hsin", Hann window): sin²/cos² — amplitudes sum to EXACTLY 1 at
     *      every point, with zero-slope ends (the gentlest possible start and landing). The only pair
     *      that can never bump on correlated material (same-take edits, versions/remixes); on
     *      uncorrelated songs it has a soft −3dB power valley mid-blend. The equal-gain sibling of
     *      curve 2's equal-power S — the most educational A/B in the set.
     */
    fun getGains(curve: Int, p: Float): Pair<Float, Float> {
        val half = (Math.PI / 2.0).toFloat()
        return when (curve) {
            1 -> sin(p * half) to cos(p * half)
            2 -> {
                val s = p * p * (3f - 2f * p) // smoothstep
                sin(s * half) to cos(s * half)
            }
            3 -> (p * p) to ((1f - p) * (1f - p))
            4 -> sin(p * half) to cos(p * half)
            5 -> {
                // Sequential V: g_out = cos(π/2·min(1, p/0.5)) dies at the midpoint; g_in =
                // sin(π/2·max(0, (p−0.5)/0.5)) is born there. No overlap, and no gap either.
                val fadeOut = cos(half * (p / 0.5f).coerceAtMost(1f))
                val fadeIn = sin(half * ((p - 0.5f) / 0.5f).coerceAtLeast(0f))
                fadeIn to fadeOut
            }
            6 -> {
                // dB-linear: raw g_out = 10^(−R·p/20) with R=60 → 10^(−3p); mirrored for g_in.
                // Exact endpoint splice: subtract the −60dB floor (10^−3) and renormalize so the
                // curve reaches exactly 0/1 at the ends (still monotonic, still dB-straight).
                val floor = 1e-3f // 10^(−60/20)
                val fadeOut = (10f.pow(-3f * p) - floor) / (1f - floor)
                val fadeIn = (10f.pow(-3f * (1f - p)) - floor) / (1f - floor)
                fadeIn to fadeOut
            }
            7 -> (p * p * p) to ((1f - p) * (1f - p) * (1f - p))
            8 -> {
                // Raised cosine (Hann): sin²/cos² — exact unity amplitude sum, zero-slope ends.
                val s = sin(p * half)
                val c = cos(p * half)
                (s * s) to (c * c)
            }
            else -> p to (1f - p)
        }
    }

    /** Row 1256: curve 4's outgoing gain cos(p·π/2) is exactly 0.5 (−6.02 dB) at p = 2/3, since cos(π/3) = 1/2. */
    const val NATURAL_DJ_SWEEP_END = 2f / 3f

    /**
     * Row 1256: progress fed to the outgoing «Transición DJ» low-pass. On curve 4 its whole sweep runs while the
     * outgoing's curve gain is still at −6 dB or louder (−7.7 dB audible with Safe Volume's row-912 headroom, −8.7 dB
     * without; it used to reach 1 kHz only at −10 dB); every other curve is unchanged.
     */
    fun djOutgoingSweepProgress(curve: Int, outP: Float): Float =
        if (curve == 4) (outP / NATURAL_DJ_SWEEP_END).coerceIn(0f, 1f) else outP
}
