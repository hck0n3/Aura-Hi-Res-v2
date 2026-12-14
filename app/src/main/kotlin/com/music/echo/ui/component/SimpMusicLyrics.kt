package iad1tya.echo.music.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.lyrics.LyricsEntry
import iad1tya.echo.music.lyrics.WordTimestamp
import iad1tya.echo.music.ui.screens.settings.LyricsPosition
import java.text.BreakIterator
import java.text.Bidi

/*
 * «SimpMusic» lyrics style — owner 2026-12-13 (registry row 1195): «que actúe como actúa SimpMusic cuando pone las letras
 * llenándose letra por letra».
 *
 * Adapted from maxrave-dev/SimpMusic@0659635 (GPL-3.0), composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/component/
 * LyricsView.kt: `RichSyncLyricsLineItem` (the words of a line in a FlowRow), `AnimatedWord` (each letter dim → lit as the
 * playhead crosses it) and `LyricsLineItem` (a line without word timings lights up whole). Its default «Classic» look, which
 * has no glow: past letters in full ink, the letter being sung blended from the pending colour to the ink by how far the
 * playhead is through it, the letters still to come in the pending colour, every other line dim.
 *
 * What changed to fit Aura, and why (AGENTS rule 7, battery):
 *  · No second clock. SimpMusic interpolates its 100 ms position ticks per frame (`rememberSmoothPlayhead`); Aura's lyrics
 *    view already samples the player once per display frame while playing and ~8 Hz while paused (Lyrics.kt ticker, row 899).
 *    [playheadMs] reads that one value.
 *  · Read in DRAW, never in composition. SimpMusic composes one Text per LETTER and animates each; here a word is one text
 *    layout drawn with one brush whose stops sit on the letter edges, and the position is read inside `drawBehind`. A frame
 *    of the sung line therefore redraws a handful of words and recomposes nothing; past and coming lines read no clock.
 *  · Lines without word timings are never given made-up ones (registry row 7, owner 2026-11-22: «No volver a fabricarlo»):
 *    they light up whole, as SimpMusic's own `LyricsLineItem` does.
 */

/** SimpMusic's `DimRichPendingColor` (LightGray at 0.6): the letters of the sung line that have not been reached. */
internal const val SIMPMUSIC_PENDING_ALPHA = 0.6f

/** SimpMusic's «Default 500ms if no reference» for a word whose end is unknown. */
internal const val SIMPMUSIC_FALLBACK_WORD_MS = 500L

/** How long a line takes to light up whole or to dim again (the same 350 ms as `rememberWholeLineFillProgress`). */
private const val SIMPMUSIC_LINE_FADE_MS = 350

/** One timed word, in milliseconds of the song. */
internal data class SimpMusicWord(val text: String, val startMs: Long, val endMs: Long)

/**
 * The words of a line with an end that is always after the start: the word's own end when the source gave one, else the next
 * word's start (SimpMusic's rule), else [SIMPMUSIC_FALLBACK_WORD_MS] after its start.
 */
internal fun simpMusicWords(words: List<WordTimestamp>): List<SimpMusicWord> = words.mapIndexed { index, word ->
    val start = (word.startTime * 1000).toLong()
    val ownEnd = (word.endTime * 1000).toLong()
    val nextStart = words.getOrNull(index + 1)?.let { (it.startTime * 1000).toLong() }
    val end = when {
        ownEnd > start -> ownEnd
        nextStart != null && nextStart > start -> nextStart
        else -> start + SIMPMUSIC_FALLBACK_WORD_MS
    }
    SimpMusicWord(word.text, start, end)
}

/** How far the playhead is through [word]: 0 before it, 1 after it, linear in time in between (SimpMusic's wipe is linear). */
internal fun simpMusicWordProgress(nowMs: Long, word: SimpMusicWord): Float = when {
    nowMs <= word.startMs -> 0f
    nowMs >= word.endMs -> 1f
    else -> (nowMs - word.startMs).toFloat() / (word.endMs - word.startMs).toFloat()
}

/**
 * Review (row 1195): the letters of [text] as the eye counts them — grapheme clusters, so an emoji, a flag or a letter with its
 * combining marks is ONE letter. Returns the cluster boundaries as char offsets, 0 first and `text.length` last.
 */
internal fun simpMusicLetterBounds(text: String): IntArray {
    if (text.isEmpty()) return intArrayOf(0)
    val iterator = BreakIterator.getCharacterInstance()
    iterator.setText(text)
    val bounds = ArrayList<Int>(text.length + 1)
    var at = iterator.first()
    while (at != BreakIterator.DONE) {
        bounds.add(at)
        at = iterator.next()
    }
    return bounds.toIntArray()
}

/**
 * Review (row 1195): whether a line reads right to left (Arabic, Hebrew, Persian…), from its first strong character. The app
 * lays everything out left to right (`supportsRtl` off), so such a line's words are put in a right-to-left row explicitly.
 */
internal fun simpMusicLineIsRtl(text: String): Boolean =
    text.isNotEmpty() && !Bidi(text, Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT).baseIsLeftToRight()

/**
 * SimpMusic's letter rule: a word's progress is shared evenly among its [letterCount] letters. The whole part of the result is
 * the number of letters already lit; the fraction is how far the next letter is from pending to lit.
 */
internal fun simpMusicLitLetters(progress: Float, letterCount: Int): Float =
    if (letterCount <= 0) 0f else progress.coerceIn(0f, 1f) * letterCount

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun SimpMusicLyricsLine(
    entry: LyricsEntry,
    isSynced: Boolean,
    isActive: Boolean,
    /** The live position (offset applied). Called only while drawing the sung line. */
    playheadMs: () -> Long,
    ink: Color,
    dimAlpha: Float,
    textSize: Float,
    lineSpacing: Float,
    lyricsTextPosition: LyricsPosition,
    showRomanized: Boolean,
    showTranslated: Boolean,
    isSelectionModeActive: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val fontFamily = LocalLyricsFontFamily.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()

    // Real word timings only (row 7). Hindi keeps the whole-line light, as in the other styles (its letters combine).
    val timedWords = remember(entry.text, entry.words) {
        entry.words?.takeIf { it.isNotEmpty() && !iad1tya.echo.music.lyrics.LyricsUtils.isHindi(entry.text) }
            ?.let(::simpMusicWords)
    }
    val plainWords = remember(entry.text) { entry.text.split(" ").filter { it.isNotEmpty() } }
    val letterBounds = remember(timedWords) { timedWords?.map { simpMusicLetterBounds(it.text) } }
    val rtl = remember(entry.text) { simpMusicLineIsRtl(entry.text) }

    val lit = !isSynced || isActive
    // A line lights up whole, and a line that is left dims again, over the same short fade. Read in draw.
    val lineFill = animateFloatAsState(
        targetValue = if (lit) 1f else 0f,
        animationSpec = tween(SIMPMUSIC_LINE_FADE_MS),
        label = "simpMusicLineFill",
    )
    val litColor = ink
    val dimColor = ink.copy(alpha = ink.alpha * dimAlpha)
    val pendingColor = ink.copy(alpha = ink.alpha * SIMPMUSIC_PENDING_ALPHA)

    val alignment = when {
        entry.isBackground -> Alignment.CenterHorizontally
        entry.agent == "v1" -> Alignment.Start
        entry.agent == "v2" -> Alignment.End
        entry.agent == "v1000" -> Alignment.CenterHorizontally
        else -> when (lyricsTextPosition) {
            LyricsPosition.LEFT -> Alignment.Start
            LyricsPosition.CENTER -> Alignment.CenterHorizontally
            LyricsPosition.RIGHT -> Alignment.End
        }
    }
    val textAlign = when (alignment) {
        Alignment.CenterHorizontally -> TextAlign.Center
        Alignment.End -> TextAlign.Right
        else -> TextAlign.Left
    }
    val size = if (entry.isBackground) textSize * 0.85f else textSize
    val style = TextStyle(
        fontFamily = fontFamily,
        fontSize = size.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = (size * lineSpacing.coerceAtMost(1.3f)).sp,
    )

    Column(
        horizontalAlignment = alignment,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .background(
                if (isSelected && isSelectionModeActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                else Color.Transparent,
            )
            .padding(horizontal = 24.dp, vertical = (8 * lineSpacing).dp),
    ) {
        // A right-to-left line lays its words out from the right (review): the row runs RTL, so the side the user chose is
        // asked for with the mirrored alignment (Start is the right edge there).
        val rowAlignment = if (!rtl) alignment else when (alignment) {
            Alignment.Start -> Alignment.End
            Alignment.End -> Alignment.Start
            else -> alignment
        }
        CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = entry.text },
                horizontalArrangement = Arrangement.spacedBy(with(density) { (size * 0.25f).sp.toDp() }, rowAlignment),
                verticalArrangement = Arrangement.spacedBy(
                    with(density) { (size * (lineSpacing.coerceAtMost(1.3f) - 1f).coerceAtLeast(0f)).sp.toDp() },
                ),
            ) {
                if (timedWords != null && isActive && isSynced) {
                    // The sung line: every letter follows the playhead, read here in draw only.
                    timedWords.forEachIndexed { index, word ->
                        val bounds = letterBounds!![index]
                        SimpMusicWordText(word.text, style, measurer) { layout ->
                            val progress = simpMusicWordProgress(playheadMs(), word)
                            when {
                                progress <= 0f -> drawText(layout, color = pendingColor)
                                progress >= 1f -> drawText(layout, color = litColor)
                                else -> drawSimpMusicLetters(layout, bounds, progress, pendingColor, litColor)
                            }
                        }
                    }
                } else {
                    // Any other line (and a sung line without word timings): one colour, faded on the line's change only.
                    (timedWords?.map { it.text } ?: plainWords).forEach { text ->
                        SimpMusicWordText(text, style, measurer) { layout ->
                            drawText(layout, color = lerp(dimColor, litColor, lineFill.value))
                        }
                    }
                }
            }
        }

        if (showRomanized) {
            val romanizedText by entry.romanizedTextFlow.collectAsState()
            romanizedText?.let { romanized ->
                Text(
                    text = romanized,
                    fontSize = (size * 0.65f).sp,
                    fontFamily = fontFamily,
                    color = if (lit) ink.copy(alpha = ink.alpha * 0.6f) else dimColor,
                    textAlign = textAlign,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 2.dp).fillMaxWidth(),
                )
            }
        }

        if (showTranslated) {
            val translatedText by entry.translatedTextFlow.collectAsState()
            translatedText?.let { translated ->
                Text(
                    text = translated,
                    fontSize = (size * 0.7f).sp,
                    fontFamily = fontFamily,
                    color = if (lit) ink.copy(alpha = ink.alpha * 0.8f) else dimColor,
                    textAlign = textAlign,
                    fontWeight = FontWeight.Medium,
                    lineHeight = (size * 0.7f * lineSpacing.coerceAtMost(1.3f)).sp,
                    modifier = Modifier.padding(top = 4.dp).fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * One word: measured once per layout pass by the shared [measurer] (the line's width bounds it), drawn by [draw] with the
 * measured layout. Nothing is recomposed to repaint it: a new frame only runs [draw] again.
 */
@Composable
private fun SimpMusicWordText(
    text: String,
    style: TextStyle,
    measurer: TextMeasurer,
    draw: DrawScope.(TextLayoutResult) -> Unit,
) {
    val measured = remember { arrayOfNulls<TextLayoutResult>(1) }
    Layout(
        modifier = Modifier.drawBehind { measured[0]?.let { draw(it) } },
    ) { _, constraints ->
        val result = measurer.measure(
            text = text,
            style = style,
            constraints = Constraints(maxWidth = constraints.maxWidth),
            layoutDirection = layoutDirection,
            density = this,
        )
        measured[0] = result
        layout(result.size.width, result.size.height) {}
    }
}

/**
 * A word being sung: the letters before the one being reached in [lit], that letter blended from [pending] to [lit] by how far
 * the playhead is through it, the rest in [pending]. Letters are grapheme clusters ([bounds], from [simpMusicLetterBounds]), so
 * an emoji is one letter. Hard stops on the letter's own edges, taken from the measured layout; a right-to-left word fills from
 * the right. A word too long for the line wraps: each of its lines is drawn on its own, so the fill follows the letters' order
 * (the lines above the letter being reached lit, the ones below pending), never the horizontal position alone.
 */
private fun DrawScope.drawSimpMusicLetters(
    layout: TextLayoutResult,
    bounds: IntArray,
    progress: Float,
    pending: Color,
    lit: Color,
) {
    val letters = bounds.size - 1
    if (letters <= 0) {
        drawText(layout, color = lit)
        return
    }
    val filled = simpMusicLitLetters(progress, letters)
    val index = filled.toInt().coerceIn(0, letters - 1)
    val reaching = lerp(pending, lit, (filled - index).coerceIn(0f, 1f))
    val first = bounds[index]
    val last = (bounds[index + 1] - 1).coerceAtLeast(first)
    val reachingLine = layout.getLineForOffset(first)
    val brush = simpMusicLetterBrush(layout, first, last, reaching, pending, lit)
    if (layout.lineCount == 1) {
        drawText(layout, brush = brush)
        return
    }
    for (line in 0 until layout.lineCount) {
        clipRect(top = layout.getLineTop(line), bottom = layout.getLineBottom(line)) {
            when {
                line < reachingLine -> drawText(layout, color = lit)
                line > reachingLine -> drawText(layout, color = pending)
                else -> drawText(layout, brush = brush)
            }
        }
    }
}

/** The brush of the line holding the letter being reached, whose chars run from [first] to [last]. */
private fun simpMusicLetterBrush(
    layout: TextLayoutResult,
    first: Int,
    last: Int,
    reaching: Color,
    pending: Color,
    lit: Color,
): Brush {
    val width = layout.size.width.toFloat().coerceAtLeast(1f)
    var left = Float.MAX_VALUE
    var right = -Float.MAX_VALUE
    for (offset in first..last) {
        val box = layout.getBoundingBox(offset)
        left = minOf(left, box.left)
        right = maxOf(right, box.right)
    }
    val from = (left / width).coerceIn(0f, 1f)
    val to = (right / width).coerceIn(from, 1f)
    val (before, after) = if (layout.getBidiRunDirection(first) == ResolvedTextDirection.Rtl) pending to lit else lit to pending
    return Brush.horizontalGradient(
        0f to before,
        from to before,
        from to reaching,
        to to reaching,
        to to after,
        1f to after,
        startX = 0f,
        endX = width,
    )
}
