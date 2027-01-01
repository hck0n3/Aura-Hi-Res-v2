package iad1tya.echo.music.playback.audio

/**
 * Row 1587 (owner, 2.0.76-beta5: «el estilo DJ, el efecto es muy repetitivo… efectos diferentes en cada canción»): how the
 * outgoing song leaves in a DJ transition. Every style keeps the bass swap (row 1471) and the volume matching (row 1472);
 * [log] is what the shareable log prints (`style=`). [echo]: the outgoing song leaves on the row-1473 echo.
 * [incomingHighPass]: the incoming song opens its row-1180 high-pass; without it, it comes in full band (its bass still
 * held back by the bass swap until the middle), so the two songs are never thin at the same time.
 */
enum class DjOutStyle(val log: String, val echo: Boolean, val incomingHighPass: Boolean) {
    /** Today's sweep: the leaving song darkens (low-pass) and the new one opens from its bass up. */
    LOW_PASS("lowpass", echo = false, incomingHighPass = true),

    /** «Filtro brillante»: the leaving song loses its bass and thins out; the new one comes in full. */
    HIGH_PASS("highpass", echo = false, incomingHighPass = false),

    /** The leaving song stays full and leaves on repeats of itself. */
    ECHO("echo", echo = true, incomingHighPass = true),

    /** No filter and no echo: only the bass swap and the gains. */
    CLEAN("clean", echo = false, incomingHighPass = false),

    /** Darkening and echo together. */
    LOW_PASS_ECHO("lowpass-echo", echo = true, incomingHighPass = true),

    /** Row 1588: the leaving song dissolves into a large-room reverb while it fades ([DjReverb]). */
    REVERB("reverb", echo = false, incomingHighPass = true),

    /** Row 1588: the leaving song slows to a stop, pitch falling with it, like a turntable stopped by hand ([DjVarispeed]). */
    TAPE_STOP("tapestop", echo = false, incomingHighPass = true),

    /** Row 1588: the leaving song's last beat repeats at 1/2, 1/4 and 1/8 of a beat ([DjVarispeed]); needs its beat grid. */
    LOOP_ROLL("looproll", echo = false, incomingHighPass = true),

    // Row 2312: [DjOutFx].

    /** «Radio vieja»: the leaving song shrinks into a small old radio. */
    RADIO("radio", echo = false, incomingHighPass = false),

    /** «Avión»: a slow flanger sweeps through it, like a jet passing by. */
    JET("jet", echo = false, incomingHighPass = true),

    /** «Giro»: it swings from one side to the other. */
    PAN("pan", echo = false, incomingHighPass = true),

    /** «Cortes al ritmo»: it is chopped at half beats and then at quarters. */
    GATE("gate", echo = false, incomingHighPass = true),

    /** «Subida»: it thins out under a rising noise and the new song drops in. */
    RISER("riser", echo = false, incomingHighPass = true),

    /** «Rebobinado»: the record is thrown backwards and slows to a stop. */
    BACKSPIN("backspin", echo = false, incomingHighPass = true),

    // Row 2317: [DjTail].

    /** «Espacio»: the leaving song darkens and floats away into a huge hall. */
    SPACE("space", echo = false, incomingHighPass = false),

    /** «Eco de cinta»: one beat of it goes from ear to ear until it is gone. */
    TAPE_ECHO("tape-echo", echo = false, incomingHighPass = false),

    /** «Freno con eco»: a long turntable stop that leaves its echo and a hall behind. */
    BRAKE_ECHO("brake-echo", echo = false, incomingHighPass = false),

    /** «Cambio de platos»: its turntable is stopped while the new song's is started ([DjSpinUp]). */
    DECKS("decks", echo = false, incomingHighPass = false),

    // Row 2360: [DjTail].

    /** «Telón»: the leaving song's middle empties and it opens to both sides, with the new one between them. */
    CURTAIN("curtain", echo = false, incomingHighPass = false),

    /** «Ola de mar»: a wave of the sea covers it, and leaves the new one when it goes back. */
    WAVE("wave", echo = false, incomingHighPass = false),

    // Row 2398: the two effects of «DJ Pro» ([DjLiveKind]), here over the leaving song only ([DjOutFx]).

    /** «Aire»: the leaving song loses its body and turns light, until it is gone. */
    AIR("air", echo = false, incomingHighPass = false),

    /** «Remolino»: a slow turn goes round it. */
    SWIRL("swirl", echo = false, incomingHighPass = false),
}

/** Row 1587: the outgoing and incoming filter settings of each [DjOutStyle] at a fade progress (pure, unit-tested). */
object DjOutStyles {
    /**
     * Where the outgoing high-pass of [DjOutStyle.HIGH_PASS] ends. Design choice: 1 kHz leaves a thin, radio-like song
     * (no bass, no low mids) without the harshness the owner heard on the incoming side at 2 kHz (row 1206).
     */
    const val HIGH_PASS_OUT_END_HZ = 1_000f

    /** Row 2312: how much of the low-pass sweep [DjOutStyle.LOW_PASS_ECHO] runs. */
    const val LOW_PASS_ECHO_SHARE = 0.6f

    /** Row 2317: [DjOutStyle.SPACE] darkens a little slower than the plain sweep. */
    const val SPACE_SHARE = 0.89f

    /** The filter type on the outgoing song. The open styles use a fully open low-pass (transparent), as the sweep starts. */
    fun outgoingFilter(style: DjOutStyle): CrossfadeDjFilterAudioProcessor.FilterType =
        if (style == DjOutStyle.HIGH_PASS || style == DjOutStyle.RISER) CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS
        else CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS

    /**
     * Row 2326: where the sweep of [style] is at [p] of a mix with the volumes of [DjMixShape]: first both songs sound together as
     * they are.
     */
    fun shapedSweep(style: DjOutStyle, p: Float): Float = when (style) {
        DjOutStyle.LOW_PASS -> eased((p - 0.25f) / 0.6f)
        DjOutStyle.LOW_PASS_ECHO -> (p - 0.4f) / (0.85f * LOW_PASS_ECHO_SHARE)
        DjOutStyle.SPACE -> eased((p - 0.2f) / 0.65f) / SPACE_SHARE
        else -> p * 1.5f
    }.coerceIn(0f, 1f)

    /** Row 2395: the sweep that darkens a song little by little from the first moment: [CrossfadeDjSweep.lowPassCutoffHz] begins at its fastest. */
    private fun eased(x: Float): Float = 1f - kotlin.math.sqrt(1f - DjMixCurves.smoothstep(x))

    /** The outgoing cutoff at its sweep progress [p] (the row-1256 mapped progress). */
    fun outgoingCutoffHz(style: DjOutStyle, p: Float): Float = when (style) {
        DjOutStyle.LOW_PASS -> CrossfadeDjSweep.lowPassCutoffHz(p)
        // Row 2312: it stops darkening at about 500 Hz, or its repeats would be too dull to be heard.
        DjOutStyle.LOW_PASS_ECHO -> CrossfadeDjSweep.lowPassCutoffHz(p * LOW_PASS_ECHO_SHARE)
        DjOutStyle.SPACE -> CrossfadeDjSweep.lowPassCutoffHz(p * SPACE_SHARE)
        DjOutStyle.HIGH_PASS, DjOutStyle.RISER -> highPassOutCutoffHz(p)
        else -> CrossfadeDjSweep.LOW_PASS_START_HZ
    }

    /**
     * The outgoing high-pass of [DjOutStyle.HIGH_PASS]: from 20 Hz to [HIGH_PASS_OUT_END_HZ], exponential in frequency and
     * eased in (p²), so the leaving song keeps its bass until the bass swap and thins out after it.
     */
    fun highPassOutCutoffHz(p: Float): Float {
        val t = p.coerceIn(0f, 1f)
        return CrossfadeDjSweep.exponentialInterpolate(CrossfadeDjSweep.HIGH_PASS_END_HZ, HIGH_PASS_OUT_END_HZ, t * t)
    }

    /** Row 2360: the new song comes out from under the water of [DjOutStyle.WAVE]; with any other style it has its high-pass. */
    fun incomingFilter(style: DjOutStyle): CrossfadeDjFilterAudioProcessor.FilterType =
        if (style == DjOutStyle.WAVE) CrossfadeDjFilterAudioProcessor.FilterType.SOFT_LOW_PASS
        else CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS

    /** Row 2360: how muffled the new song is under the wave, and where it comes out. In Aura for PC 500 Hz, with one stage, not two. */
    private const val UNDER_WATER_HZ = 900f

    /**
     * The incoming cutoff at its progress [inP], for [incomingFilter]: the row-1180 opening, or open (20 Hz) for a full-band
     * entry; row 2360: a low-pass that opens as the wave goes back.
     */
    fun incomingCutoffHz(style: DjOutStyle, inP: Float): Float =
        if (style == DjOutStyle.WAVE) UNDER_WATER_HZ + (CrossfadeDjSweep.LOW_PASS_START_HZ - UNDER_WATER_HZ) * DjMixCurves.smoothstep((inP - 0.5f) / 0.2f)
        else if (style.incomingHighPass) CrossfadeDjSweep.highPassCutoffHz(inP) else CrossfadeDjSweep.HIGH_PASS_END_HZ
}
