package iad1tya.echo.music.utils

/**
 * Registry row 910 — pure: how the artwork and the lines of a shared recap card fit [WrappedImage]'s fixed picture. The
 * roomiest [Step] whose block ends above [plan]'s `bottom` wins; when even the tightest one overflows, the trailing lines
 * that do not fit are left out. So nothing is drawn over the footer or off the picture.
 */
internal object WrappedImageLayout {
    /** The artwork's side, the lines' text size and how many rows one line may wrap to. */
    data class Step(val artSize: Float, val lineSize: Float, val lineMaxLines: Int)

    /** The chosen [step] and how many of the lines are drawn: all of them unless even the tightest step overflows. */
    data class Plan(val step: Step, val lineCount: Int)

    /** Space under the artwork, and between two lines. */
    const val ART_GAP = 72f
    const val LINE_GAP = 48f

    /** Roomiest first. The first one is the picture as it always was. */
    val STEPS = listOf(
        Step(artSize = 480f, lineSize = 52f, lineMaxLines = 3),
        Step(artSize = 360f, lineSize = 52f, lineMaxLines = 2),
        Step(artSize = 300f, lineSize = 44f, lineMaxLines = 2),
        Step(artSize = 240f, lineSize = 40f, lineMaxLines = 1),
    )

    /**
     * [top]: where the artwork (or the first line, with no artwork) starts; [bottom]: the lowest y anything may reach.
     * [lineHeight]: the drawn height of line `index` at a text size, wrapped to at most `maxLines` rows.
     */
    fun plan(
        top: Float,
        bottom: Float,
        hasArt: Boolean,
        lineCount: Int,
        lineHeight: (index: Int, size: Float, maxLines: Int) -> Float,
    ): Plan {
        for (step in STEPS) {
            if (end(top, hasArt, step, lineCount, lineHeight) <= bottom) return Plan(step, lineCount)
        }
        val tightest = STEPS.last()
        var count = lineCount
        while (count > 0 && end(top, hasArt, tightest, count, lineHeight) > bottom) count--
        return Plan(tightest, count)
    }

    /** Where the block ends: the artwork and its gap, then [count] lines with a gap between two of them. */
    fun end(top: Float, hasArt: Boolean, step: Step, count: Int, lineHeight: (index: Int, size: Float, maxLines: Int) -> Float): Float {
        var y = if (hasArt) top + step.artSize + ART_GAP else top
        for (i in 0 until count) {
            if (i > 0) y += LINE_GAP
            y += lineHeight(i, step.lineSize, step.lineMaxLines)
        }
        return y
    }
}
