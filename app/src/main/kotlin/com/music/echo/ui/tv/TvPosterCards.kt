package iad1tya.echo.music.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.newui.AuraCover

// The TV's poster cards (owner 2026-12-24, design A of the two he was shown): a colour of its own per place, its name in bold and
// one of the listener's own covers peeking out of the corner. Still gradients, nothing drawn per frame.

/** The colours of a poster card and the cover that peeks out of its corner (none: only the colour). */
@Immutable
internal data class TvPosterLook(val from: Color, val to: Color, val coverUrl: String? = null)

/** The four places of Inicio. Their lightest colour still reads under white text. */
internal object TvPosters {
    val Liked = TvPosterLook(Color(0xFFE23A5C), Color(0xFF5B1038))
    val Downloaded = TvPosterLook(Color(0xFF0F8F82), Color(0xFF073B4C))
    val Top = TvPosterLook(Color(0xFFC2680A), Color(0xFF6B2107))
    val Shuffle = TvPosterLook(Color(0xFF8B5CF6), Color(0xFF221A5C))
}

/** An idea of «Pedir música»: its colours and its glyph. */
@Immutable
internal data class TvIdeaLook(val look: TvPosterLook, val icon: Int)

/** The look of the suggestion [res] (`musicRequestSuggestions`); one added later gets Aura's sparkle. */
internal fun tvIdeaLook(res: Int): TvIdeaLook {
    fun idea(from: Long, to: Long, icon: Int) = TvIdeaLook(TvPosterLook(Color(from), Color(to)), icon)
    return when (res) {
        R.string.music_request_suggestion_like_artist -> idea(0xFFC8603C, 0xFF7A2438, R.drawable.person)
        R.string.music_request_suggestion_morning -> idea(0xFFC76F14, 0xFF7A2A0C, R.drawable.coffee)
        R.string.music_request_suggestion_afternoon -> idea(0xFFD4506A, 0xFF6B1F3A, R.drawable.headset_applemusic)
        R.string.music_request_suggestion_night -> idea(0xFF4F46E5, 0xFF120F35, R.drawable.bedtime)
        R.string.music_request_suggestion_study -> idea(0xFF148470, 0xFF0A3D45, R.drawable.headset_applemusic)
        R.string.music_request_suggestion_gym -> idea(0xFFDC3A3A, 0xFF5A0B1F, R.drawable.trending_up)
        R.string.music_request_suggestion_sleep -> idea(0xFF5B62E8, 0xFF15123F, R.drawable.bedtime)
        R.string.music_request_suggestion_drive -> idea(0xFF3478E0, 0xFF122A5C, R.drawable.location_on)
        R.string.music_request_suggestion_party -> idea(0xFFD93683, 0xFF5B0F3C, R.drawable.auto_awesome)
        R.string.music_request_suggestion_focus -> idea(0xFF0F7D8A, 0xFF0B3B4A, R.drawable.graphic_eq)
        R.string.music_request_suggestion_rain -> idea(0xFF2A7FB5, 0xFF17306B, R.drawable.cloud)
        R.string.music_request_suggestion_sunday -> idea(0xFFA3683C, 0xFF472213, R.drawable.coffee)
        R.string.music_request_suggestion_cleaning -> idea(0xFF4D8A12, 0xFF1F4A12, R.drawable.auto_awesome)
        R.string.music_request_suggestion_throwback -> idea(0xFFC2680A, 0xFF6B2107, R.drawable.history)
        R.string.music_request_suggestion_deepcuts -> idea(0xFF8B5CF6, 0xFF221A5C, R.drawable.explore_outlined)
        R.string.music_request_suggestion_worship -> idea(0xFFC9602A, 0xFF6B1F2B, R.drawable.favorite)
        R.string.music_request_suggestion_new -> idea(0xFFC043B0, 0xFF4B1A7D, R.drawable.new_release)
        else -> idea(0xFFA5326B, 0xFF3A2145, R.drawable.auto_awesome)
    }
}

/** What a poster card draws over its own size, clip and focus: colour, peeking cover, name and glyph. */
@Composable
internal fun BoxScope.TvPosterFace(title: String, icon: ImageVector, look: TvPosterLook, coverSize: Dp, titleLines: Int) {
    Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(look.from, look.to))))
    if (!look.coverUrl.isNullOrBlank()) {
        AuraCover(
            thumbnailUrl = look.coverUrl,
            size = coverSize,
            shape = RoundedCornerShape(8.dp),
            decodeTo = TV_POSTER_COVER_DECODE_PX,
            modifier = Modifier.align(Alignment.BottomEnd).offset(x = 14.dp, y = 16.dp).rotate(14f),
        )
    }
    Text(
        text = title,
        style = TvType.CardTitle.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 18.sp),
        color = TvColors.OnGround,
        maxLines = titleLines,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.align(Alignment.TopStart).padding(13.dp),
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(start = 11.dp, bottom = 10.dp)
            .size(28.dp)
            .background(Color.Black.copy(alpha = 0.28f), CircleShape),
    ) {
        Icon(icon, contentDescription = null, tint = TvColors.OnGround, modifier = Modifier.size(16.dp))
    }
}

/** «Pedir música»'s own colours, two still lights over a wine ground. */
internal fun Modifier.tvRequestAurora(): Modifier = this.drawWithCache {
    fun light(color: Color, x: Float, y: Float, radius: Float) = Brush.radialGradient(
        *tvEasedStops(0f, 1f, color, color.copy(alpha = 0f)).toTypedArray(),
        center = Offset(size.width * x, size.height * y),
        radius = size.width * radius,
    )
    val warm = light(Color(0xFFFF9A6B), 1f, 0f, 0.62f)
    val cool = light(Color(0xFF5B3DF5), 0f, 1f, 0.7f)
    onDrawBehind {
        drawRect(Color(0xFFA5326B))
        drawRect(warm)
        drawRect(cool)
    }
}

/** Inicio's poster cards: square, all the same height as «Pedir música»'s wide one. */
internal val TvPosterSize: Dp = 132.dp
internal val TvPosterRequestWidth: Dp = 276.dp
internal val TvPosterGap: Dp = 14.dp
internal val TvPosterShape = RoundedCornerShape(14.dp)

/** An idea of «Pedir música», four per row. */
internal val TvIdeaHeight: Dp = 96.dp
internal const val TV_IDEA_COLUMNS = 4

private const val TV_POSTER_COVER_DECODE_PX = 200
