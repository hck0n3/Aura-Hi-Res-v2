package iad1tya.echo.music.karaoke

/**
 * Owner 2026-12-02 (Galaxy Z Fold7: «me dice que el dispositivo no tiene suficiente memoria»): the separator holds about nine
 * arrays the length of what it is given, so a whole 4-minute song needed ~400 MB of the app's heap — more than Android lets
 * one app have. The song is separated in [segmentFrames] pieces instead, each with [marginFrames] of the song on both sides
 * so the model hears the context (its own chunks are ~6 s), and joined with a [fadeFrames] crossfade at every seam. The
 * separator's memory is then bounded by the piece, not the song. Pure: no Android, tested on the JVM.
 */
internal fun separateInSegments(
    left: FloatArray,
    right: FloatArray,
    segmentFrames: Int,
    marginFrames: Int,
    fadeFrames: Int,
    cancelled: () -> Boolean,
    progress: (done: Int, total: Int) -> Unit,
    /**
     * After each piece, with the output it gave: frames before the returned index will not change again (the next piece
     * only blends into the last [fadeFrames] before its start), so they can already be played.
     */
    onFinal: (outL: FloatArray, outR: FloatArray, finalUntil: Int) -> Unit = { _, _, _ -> },
    separate: (FloatArray, FloatArray) -> Pair<FloatArray, FloatArray>,
): Pair<FloatArray, FloatArray> {
    require(left.size == right.size) { "channels differ" }
    require(segmentFrames > 0 && marginFrames >= fadeFrames && fadeFrames >= 0)
    val n = left.size
    val outL = FloatArray(n)
    val outR = FloatArray(n)
    if (n == 0) return outL to outR
    val total = (n + segmentFrames - 1) / segmentFrames
    var index = 0
    var start = 0
    while (start < n) {
        if (cancelled()) throw KaraokeCancelled()
        val end = minOf(n, start + segmentFrames)
        val from = maxOf(0, start - marginFrames)
        val to = minOf(n, end + marginFrames)
        val (sepL, sepR) = separate(left.copyOfRange(from, to), right.copyOfRange(from, to))
        // The seam: the last [fadeFrames] before [start] blend from the previous piece into this one.
        val fadeStart = if (start == 0) start else maxOf(from, start - fadeFrames)
        for (i in fadeStart until end) {
            val v = i - from
            if (i < start) {
                val a = (i - fadeStart + 1).toFloat() / (start - fadeStart + 1)
                outL[i] = outL[i] * (1f - a) + sepL[v] * a
                outR[i] = outR[i] * (1f - a) + sepR[v] * a
            } else {
                outL[i] = sepL[v]
                outR[i] = sepR[v]
            }
        }
        index++
        progress(index, total)
        onFinal(outL, outR, if (end == n) n else end - fadeFrames)
        start = end
    }
    return outL to outR
}
