/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package iad1tya.echo.music.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.toBitmap
import iad1tya.echo.music.MainActivity
import iad1tya.echo.music.R
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.ui.theme.ensureLegibleOn
import iad1tya.echo.music.ui.theme.extractThemeColor
import iad1tya.echo.music.utils.makeTimeString
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EchoMusicWidgetManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val playlistWidgetManager: PlaylistWidgetManager,
) {
    // The APP's singleton loader, not a private one: a private ImageLoader.Builder(context).build()
    // silently inherits Coil's OWN default disk cache (a different directory from the app's
    // filesDir/coil), so every widget user RE-DOWNLOADED and re-stored every cover the app had already
    // fetched — one full-size network hit per song, per widget, forever (battery/thermal audit).
    // PlaylistWidgetManager already did this correctly.
    private val imageLoader
        get() = context.imageLoader

    // Cache for album art to avoid reloading
    private var cachedArtworkUri: String? = null
    private var cachedAlbumArt: Bitmap? = null
    private var cachedCircularAlbumArt: Bitmap? = null
    /** The playing cover's colours (accent and dark card, [coverColors]); worked out once per cover. */
    private var cachedColors: CoverColors? = null

    /**
     * True when the user has AT LEAST ONE of our widgets on a home screen. Lets the 1 Hz updater skip its
     * entire body — binder round trips, RemoteViews building, bitmap work and the playlist widget's Room
     * queries — for the majority of users who have no widget at all (#55 battery/heat). Cheap: a few
     * getAppWidgetIds calls. A failed probe answers false (row 1274): the updater re-probes a minute later and the
     * event-driven updates (song, like, play/pause) still reach a real widget.
     */
    fun hasAnyWidget(): Boolean {
        val mgr = AppWidgetManager.getInstance(context) ?: return false
        return runCatching {
            listOf(
                MusicWidgetReceiver::class.java,
                TurntableWidgetReceiver::class.java,
            ).any { mgr.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() } ||
                playlistWidgetManager.hasAnyWidget()
        }.getOrDefault(false)
    }

    /**
     * Row 1274: the next [updateWidgets] re-parcels the full RemoteViews (a widget was added or resized, so its layout
     * may change while the content did not). A flag consumed at evaluation, so a full render already in flight cannot
     * swallow the request.
     */
    @Volatile
    private var fullRenderRequested = true

    fun requestFullRender() {
        fullRenderRequested = true
    }

    /** Music widgets drawn with the queue at the last full render: without one, a queue change is not content. */
    @Volatile
    private var queueWidgetShown = false

    fun wantsUpNext(): Boolean = fullRenderRequested || queueWidgetShown

    /** Row 1274: as [PlaylistWidgetManager]'s fingerprint — everything a full render depends on except the position. */
    private data class RenderedContent(
        val title: String,
        val artist: String,
        val artworkUri: String?,
        val isPlaying: Boolean,
        val isLiked: Boolean,
        val upNext: List<Pair<String, String>>,
        val musicWidgetIds: List<Int>,
        val turntableWidgetIds: List<Int>,
    )

    @Volatile
    private var lastRenderedContent: RenderedContent? = null
    private var ticksSinceFullRender = 0

    /** Music widgets drawn with the full layout at the last full render: their ring and their time «1:41 / 4:12». */
    @Volatile
    private var progressWidgetIds: List<Int> = emptyList()

    /** Row 1395: the other music widgets (2x2 cover, 4x1 bar) and the turntables at the last full render: their ring only. */
    @Volatile
    private var ringWidgetIds: List<Int> = emptyList()

    suspend fun updateWidgets(
        title: String,
        artist: String,
        artworkUri: String?,
        isPlaying: Boolean,
        isLiked: Boolean,
        duration: Long = 0,
        currentPosition: Long = 0,
        upNext: List<Pair<String, String>> = emptyList(),
    ) {
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val componentName = ComponentName(context, MusicWidgetReceiver::class.java)
        val widgetIds = appWidgetManager.getAppWidgetIds(componentName)
        val turntableComponentName = ComponentName(context, TurntableWidgetReceiver::class.java)
        val turntableWidgetIds = appWidgetManager.getAppWidgetIds(turntableComponentName)

        // Row 1274: the 1 Hz tick only moves the progress bar. While the content matches the last full render, ship one
        // setImageLevel action to the full-layout widgets (no bitmap, no re-inflation) — PlaylistWidgetManager's pattern,
        // with its periodic self-heal and the failed-artwork retry below.
        val content = RenderedContent(
            title = title,
            artist = artist,
            artworkUri = artworkUri,
            isPlaying = isPlaying,
            isLiked = isLiked,
            upNext = if (queueWidgetShown) upNext else emptyList(),
            musicWidgetIds = widgetIds.sorted(),
            turntableWidgetIds = turntableWidgetIds.sorted(),
        )
        val retryArtwork = artworkUri != null && artworkUri == cachedArtworkUri && cachedAlbumArt == null &&
            ++artworkRetryTicks % ARTWORK_RETRY_TICKS == 0
        val forced = fullRenderRequested
        fullRenderRequested = false
        if (!forced && !retryArtwork && content == lastRenderedContent &&
            ticksSinceFullRender < PlaylistWidgetManager.FULL_RENDER_MAX_TICKS
        ) {
            ticksSinceFullRender++
            val level = if (duration > 0) ((currentPosition.toDouble() / duration.toDouble()) * 10000).toInt() else 0
            val progressIds = progressWidgetIds
            if (progressIds.isNotEmpty()) {
                val partialViews = RemoteViews(context.packageName, R.layout.widget_music_player)
                partialViews.setInt(R.id.widget_progress_fill, "setImageLevel", level)
                partialViews.setTextViewText(R.id.widget_time, timeText(duration, currentPosition))
                progressIds.forEach { widgetId -> appWidgetManager.partiallyUpdateAppWidget(widgetId, partialViews) }
            }
            // Row 1395: the same tick moves the ring of the compact sizes and the turntable (one action, same view id in
            // their three layouts; a partial update's actions are merged by view id into the widget's last full views).
            // Review of row 1395 (rule 7): every RING_TICKS ticks, not every second; each partial update re-sends the widget's
            // whole view set (cover included) to the launcher, and a small ring moves too little in 1 s to show.
            val ringIds = ringWidgetIds
            if (ringIds.isNotEmpty() && ticksSinceFullRender % RING_TICKS == 0) {
                val ringViews = RemoteViews(context.packageName, R.layout.widget_compact_square)
                ringViews.setInt(R.id.widget_ring_fill, "setImageLevel", level)
                ringIds.forEach { widgetId -> appWidgetManager.partiallyUpdateAppWidget(widgetId, ringViews) }
            }
            playlistWidgetManager.updateWidgets(
                title = title,
                artist = artist,
                artworkUri = artworkUri,
                isPlaying = isPlaying,
                isLiked = isLiked,
                duration = duration,
                currentPosition = currentPosition,
            )
            return
        }

        // Use cached album art if URI hasn't changed, otherwise load new one
        val albumArt: Bitmap?
        val circularAlbumArt: Bitmap?
        val colors: CoverColors
        
        // `cachedAlbumArt != null` must NOT be part of the hit test: when a load fails we still cache the
        // URI with a null bitmap, so requiring non-null re-issued a full Coil execute() EVERY SECOND for
        // as long as that song played. Matching on the URI alone means one attempt per song — but a
        // FAILED load must still get a second chance, or one network blip at track start leaves the
        // launcher icon for the whole song (forever under repeat-one). Retry occasionally, not per tick.
        if (artworkUri != null && artworkUri == cachedArtworkUri && !retryArtwork) {
            albumArt = cachedAlbumArt
            circularAlbumArt = cachedCircularAlbumArt
            colors = cachedColors ?: coverColors(albumArt).also { cachedColors = it }
        } else {
            albumArt = artworkUri?.let { loadAlbumArt(it, 300) }
            circularAlbumArt = albumArt?.let { getCircularBitmap(it) }
            colors = withContext(Dispatchers.Default) { coverColors(albumArt) }
            // Update cache
            cachedArtworkUri = artworkUri
            cachedAlbumArt = albumArt
            cachedCircularAlbumArt = circularAlbumArt
            cachedColors = colors
        }
        val level = if (duration > 0) ((currentPosition.toDouble() / duration.toDouble()) * 10000).toInt() else 0

        // Update main music player widgets
        val fullLayoutIds = mutableListOf<Int>()
        val ringIds = mutableListOf<Int>()
        var anyQueue = false
        if (widgetIds.isNotEmpty()) {
            widgetIds.forEach { widgetId ->
                val options = appWidgetManager.getAppWidgetOptions(widgetId)
                if (usesFullLayout(options)) fullLayoutIds += widgetId else ringIds += widgetId
                if (usesFullLayout(options) && showsQueue(options)) anyQueue = true
                val views = createRemoteViewsForSize(
                    options,
                    title,
                    artist,
                    albumArt,
                    circularAlbumArt,
                    isPlaying,
                    isLiked,
                    duration,
                    currentPosition,
                    colors.accent,
                    upNext,
                )
                paintCard(
                    views,
                    colors,
                    ringLevel = if (usesFullLayout(options)) null else level,
                    labelId = if (isCompactSquare(options)) R.id.widget_compact_now_label else null,
                )
                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }

        // Update turntable widgets
        if (turntableWidgetIds.isNotEmpty()) {
            val turntableViews = createTurntableRemoteViews(
                circularAlbumArt,
                isPlaying,
                isLiked
            )
            paintCard(turntableViews, colors, ringLevel = level, labelId = null)
            ringIds += turntableWidgetIds.toList()
            turntableWidgetIds.forEach { widgetId ->
                appWidgetManager.updateAppWidget(widgetId, turntableViews)
            }
        }

        queueWidgetShown = anyQueue
        ringWidgetIds = ringIds
        progressWidgetIds = fullLayoutIds
        lastRenderedContent = content
        ticksSinceFullRender = 0

        playlistWidgetManager.updateWidgets(
            title = title,
            artist = artist,
            artworkUri = artworkUri,
            isPlaying = isPlaying,
            isLiked = isLiked,
            duration = duration,
            currentPosition = currentPosition,
        )
    }

    /**
     * The `else` branch of [createRemoteViewsForSize] (both compact branches are `minHeight < 100`, and a narrow widget of
     * any height is the 2x2 cover): the only layout with the time, its ring under the id `widget_progress_fill`.
     */
    private fun usesFullLayout(options: Bundle): Boolean =
        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) >= 180 &&
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) >= 100

    /** Owner 2026-12-16 (mockup «Reproductor grande · 4×4 con la cola»): a full-layout widget this tall also lists the queue. */
    private fun showsQueue(options: Bundle): Boolean =
        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) >= QUEUE_MIN_HEIGHT_DP

    /** The 2x2 cover branches of [createRemoteViewsForSize]: the only layout with the «now playing» label of its own. */
    private fun isCompactSquare(options: Bundle): Boolean =
        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) < 180

    /** Row 1395 (Option C «Editorial»): the cover's accent for the ring and labels, and the card's dark colour. */
    private data class CoverColors(val accent: Int, val card: Int)

    /**
     * The playing cover's colour as the app's theme takes it ([extractThemeColor]), read from a small copy of the cover:
     * the card is a deep shade of it ([WidgetCardColor], readable under white text) and the accent is the colour itself,
     * kept readable on that card. Aura's teal on the default card without a cover. Once per cover (full render only),
     * never on the 1 Hz tick.
     */
    private fun coverColors(albumArt: Bitmap?): CoverColors {
        val fallback = CoverColors(
            accent = ContextCompat.getColor(context, R.color.aura_widget_teal),
            card = ContextCompat.getColor(context, R.color.aura_widget_card),
        )
        if (albumArt == null) return fallback
        return runCatching {
            val small = Bitmap.createScaledBitmap(albumArt, COLOR_SAMPLE_PX, COLOR_SAMPLE_PX, true)
            val seed = small.extractThemeColor()
            if (small !== albumArt) small.recycle()
            val card = WidgetCardColor.fromSeed(seed.toArgb())
            CoverColors(accent = ensureLegibleOn(seed, Color(card)).toArgb(), card = card)
        }.getOrDefault(fallback)
    }

    /**
     * Row 1395: the card in the cover's dark colour (ImageView.setColorFilter keeps its rounded shape) and, on the sizes
     * with a ring of their own id (2x2 cover, 4x1 bar, turntable), the ring's accent and position. Full render only.
     */
    private fun paintCard(views: RemoteViews, colors: CoverColors, ringLevel: Int?, labelId: Int?) {
        views.setInt(R.id.widget_card_bg, "setColorFilter", colors.card)
        if (ringLevel != null) {
            views.setInt(R.id.widget_ring_fill, "setColorFilter", colors.accent)
            views.setInt(R.id.widget_ring_fill, "setImageLevel", ringLevel)
        }
        if (labelId != null) views.setTextColor(labelId, colors.accent)
    }

    /** «1:41 / 4:12» under the title of the 4x2 and 4x4; empty while the length is unknown. */
    private fun timeText(duration: Long, currentPosition: Long): String =
        if (duration > 0) "${makeTimeString(currentPosition.coerceIn(0, duration))} / ${makeTimeString(duration)}" else ""

    private fun createRemoteViewsForSize(
        options: Bundle,
        title: String,
        artist: String,
        albumArt: Bitmap?,
        circularAlbumArt: Bitmap?,
        isPlaying: Boolean,
        isLiked: Boolean,
        duration: Long,
        currentPosition: Long,
        accent: Int,
        upNext: List<Pair<String, String>>,
    ): RemoteViews {
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)

        // Determine widget size category
        // 2x2: approximately 110dp x 110dp (compact square)
        // 4x1: approximately 250dp x 40dp (wide single row)
        // Full: approximately 250dp x 110dp (default); at 4x4 it also lists the queue
        return when {
            minWidth < 180 && minHeight < 100 -> {
                // 2x2 Compact - the cover with title, artist and the play button
                createCompactSquareRemoteViews(title, artist, albumArt, isPlaying)
            }
            minWidth >= 180 && minHeight < 100 -> {
                // 4x1 Wide - Single row with album art, song info, like and play buttons
                createCompactWideRemoteViews(title, artist, albumArt, isPlaying, isLiked, narrow = minWidth < WIDE_ROOMY_DP)
            }
            minWidth < 180 -> {
                // Owner 2026-12-16: a narrow widget of any height is the 2x2 cover (the full row of controls did not fit)
                createCompactSquareRemoteViews(title, artist, albumArt, isPlaying)
            }
            else -> {
                // Full layout
                createRemoteViews(
                    title, artist, circularAlbumArt, isPlaying, isLiked, duration, currentPosition,
                    accent, if (showsQueue(options)) upNext else emptyList(), showsQueue(options),
                )
            }
        }
    }

    private fun createRemoteViews(
        title: String,
        artist: String,
        circularAlbumArt: Bitmap?,
        isPlaying: Boolean,
        isLiked: Boolean,
        duration: Long = 0,
        currentPosition: Long = 0,
        accent: Int,
        upNext: List<Pair<String, String>>,
        showQueue: Boolean,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_music_player)

        // Set song info
        views.setTextViewText(R.id.widget_song_title, title)
        views.setTextViewText(R.id.widget_artist_name, artist)

        // Option C «Editorial»: a very large title (two lines at 4x4), the accent label «NOW PLAYING · 01» (the « · 01» only
        // at 4x4, above the rows 02-05)
        views.setTextViewTextSize(R.id.widget_song_title, TypedValue.COMPLEX_UNIT_SP, if (showQueue) 30f else 22f)
        views.setInt(R.id.widget_song_title, "setMaxLines", if (showQueue) 2 else 1)
        views.setViewVisibility(R.id.widget_now_index, if (showQueue) View.VISIBLE else View.GONE)
        views.setTextColor(R.id.widget_now_label, accent)
        views.setTextColor(R.id.widget_now_index, accent)

        // The round cover inside the ring (the same circle the turntable uses); Aura's gradient label without one
        if (circularAlbumArt != null) {
            views.setImageViewBitmap(R.id.widget_album_art, circularAlbumArt)
        } else {
            views.setImageViewResource(R.id.widget_album_art, R.drawable.aura_widget_vinyl_label)
        }

        // Set play/pause icon (dark, on the light circle)
        val playPauseIcon = if (isPlaying) R.drawable.aura_widget_ic_pause else R.drawable.aura_widget_ic_play
        views.setImageViewResource(R.id.widget_play_pause, playPauseIcon)

        // Set like icon
        val likeIcon = if (isLiked) R.drawable.aura_widget_ic_heart else R.drawable.aura_widget_ic_heart_outline
        views.setImageViewResource(R.id.widget_like_button, likeIcon)

        // The ring's played part takes the cover's colour (the partial tick then only moves its level and the time)
        views.setInt(R.id.widget_progress_fill, "setColorFilter", accent)

        // 4x4: what plays next
        views.setViewVisibility(R.id.widget_queue_section, if (showQueue) View.VISIBLE else View.GONE)
        queueRows.forEachIndexed { index, row ->
            val item = upNext.getOrNull(index)
            views.setViewVisibility(row.rowId, if (item != null) View.VISIBLE else View.GONE)
            views.setTextColor(row.numberId, accent)
            if (item != null) {
                views.setTextViewText(row.titleId, item.first)
                views.setTextViewText(row.artistId, item.second)
                views.setOnClickPendingIntent(row.rowId, getOpenAppIntent())
            }
        }

        // Set Progress Level
        if (duration > 0) {
            val level = ((currentPosition.toDouble() / duration.toDouble()) * 10000).toInt()
            views.setInt(R.id.widget_progress_fill, "setImageLevel", level)
        } else {
            views.setInt(R.id.widget_progress_fill, "setImageLevel", 0)
        }
        views.setTextViewText(R.id.widget_time, timeText(duration, currentPosition))

        // Set click intents
        views.setOnClickPendingIntent(R.id.widget_album_art, getOpenAppIntent())
        views.setOnClickPendingIntent(R.id.widget_play_pause_container, getPlayPauseIntent())
        views.setOnClickPendingIntent(R.id.widget_like_button, getLikeIntent())
        views.setOnClickPendingIntent(R.id.widget_prev_button, getPreviousIntent())
        views.setOnClickPendingIntent(R.id.widget_next_button, getNextIntent())

        return views
    }

    private suspend fun loadAlbumArt(artworkUri: String, size: Int = 200): Bitmap? {
        return withContext(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(artworkUri)
                    .size(size, size)
                    .allowHardware(false)
                    .crossfade(300)
                    .build()
                val result = imageLoader.execute(request)
                result.image?.toBitmap()
            } catch (e: Exception) {
                null
            }
        }
    }

    // Memoized by (source bitmap identity, radius). The widget is redrawn on a 1 Hz ticker, and this
    // function allocated a fresh ~360 KB ARGB_8888 bitmap on EVERY tick (~21 MB/min of churn) even
    // though the artwork only changes once per song — a real contributor to the memory pressure behind
    // the silent low-memory kills. PlaylistWidgetManager already caches its rounded bitmap this way.
    private var cachedRoundedSource: Bitmap? = null
    private var cachedRoundedRadius: Float = -1f
    private var cachedRoundedResult: Bitmap? = null

    private fun getRoundedCornerBitmap(bitmap: Bitmap, cornerRadius: Float): Bitmap {
        cachedRoundedResult?.let { cached ->
            if (cachedRoundedSource === bitmap && cachedRoundedRadius == cornerRadius && !cached.isRecycled) {
                return cached
            }
        }
        return buildRoundedCornerBitmap(bitmap, cornerRadius).also {
            cachedRoundedSource = bitmap
            cachedRoundedRadius = cornerRadius
            cachedRoundedResult = it
        }
    }

    private fun buildRoundedCornerBitmap(bitmap: Bitmap, cornerRadius: Float): Bitmap {
        // Ensure the bitmap is square for thumbnails
        val size = minOf(bitmap.width, bitmap.height)
        val xOffset = (bitmap.width - size) / 2
        val yOffset = (bitmap.height - size) / 2
        val squareBitmap = Bitmap.createBitmap(bitmap, xOffset, yOffset, size, size)

        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint().apply {
            isAntiAlias = true
            isFilterBitmap = true
            shader = BitmapShader(squareBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        val rect = RectF(0f, 0f, size.toFloat(), size.toFloat())
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, paint)
        
        if (squareBitmap != bitmap) {
            squareBitmap.recycle()
        }
        
        return output
    }

    private fun getCircularBitmap(bitmap: Bitmap): Bitmap {
        val size = minOf(bitmap.width, bitmap.height)
        
        // First crop to square
        val xOffset = (bitmap.width - size) / 2
        val yOffset = (bitmap.height - size) / 2
        val squareBitmap = Bitmap.createBitmap(bitmap, xOffset, yOffset, size, size)

        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint =
            Paint().apply {
                isAntiAlias = true
                isFilterBitmap = true
                shader = BitmapShader(squareBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
        val radius = size / 2f
        canvas.drawCircle(radius, radius, radius, paint)

        if (squareBitmap != bitmap) {
            squareBitmap.recycle()
        }
        return output
    }

    private fun createCompactSquareRemoteViews(
        title: String,
        artist: String,
        albumArt: Bitmap?,
        isPlaying: Boolean
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_compact_square)

        views.setTextViewText(R.id.widget_compact_song_title, title)
        views.setTextViewText(R.id.widget_compact_artist_name, artist)

        // Set album art with rounded corners
        if (albumArt != null) {
            val roundedAlbumArt = getRoundedCornerBitmap(albumArt, 48f)
            views.setImageViewBitmap(R.id.widget_compact_album_art, roundedAlbumArt)
        } else {
            views.setImageViewBitmap(R.id.widget_compact_album_art, getRoundedDefaultIcon(48f))
        }

        // Set play/pause icon - light, on the glass button over the cover
        val playPauseIcon = if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        views.setImageViewResource(R.id.widget_compact_play_pause, playPauseIcon)

        // Set click intents
        views.setOnClickPendingIntent(R.id.widget_compact_album_art, getOpenAppIntent())
        views.setOnClickPendingIntent(R.id.widget_compact_play_container, getPlayPauseIntent())

        return views
    }

    private fun createCompactWideRemoteViews(
        title: String,
        artist: String,
        albumArt: Bitmap?,
        isPlaying: Boolean,
        isLiked: Boolean,
        narrow: Boolean = false,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_compact_wide)
        // Review of row 1395: on a 3-cell row (under ~230 dp) the fixed parts left the title no room; the small cover goes (the
        // title, which also opens the app, stays).
        views.setViewVisibility(R.id.widget_wide_album_art, if (narrow) android.view.View.GONE else android.view.View.VISIBLE)

        // Set song info
        views.setTextViewText(R.id.widget_wide_song_title, title)
        views.setTextViewText(R.id.widget_wide_artist_name, artist)

        // Set album art with rounded corners (48f to match 12dp at ~4x density for 48dp view)
        if (albumArt != null) {
            val roundedAlbumArt = getRoundedCornerBitmap(albumArt, 48f)
            views.setImageViewBitmap(R.id.widget_wide_album_art, roundedAlbumArt)
        } else {
            // Create rounded default icon
            views.setImageViewBitmap(R.id.widget_wide_album_art, getRoundedDefaultIcon(48f))
        }

        // Set play/pause icon (dark, on the light circle)
        val playPauseIcon = if (isPlaying) R.drawable.aura_widget_ic_pause else R.drawable.aura_widget_ic_play
        views.setImageViewResource(R.id.widget_wide_play_pause, playPauseIcon)

        // Set like icon
        val likeIcon = if (isLiked) R.drawable.aura_widget_ic_heart else R.drawable.aura_widget_ic_heart_outline
        views.setImageViewResource(R.id.widget_wide_like_button, likeIcon)

        // Set click intents
        views.setOnClickPendingIntent(R.id.widget_wide_album_art, getOpenAppIntent())
        views.setOnClickPendingIntent(R.id.widget_wide_song_title, getOpenAppIntent())
        views.setOnClickPendingIntent(R.id.widget_wide_play_container, getPlayPauseIntent())
        views.setOnClickPendingIntent(R.id.widget_wide_like_button, getLikeIntent())
        // Option C «Editorial» 4x1 bar (owner 2026-12-16): next beside the ring button
        views.setOnClickPendingIntent(R.id.widget_wide_next_button, getNextIntent())

        return views
    }

    private fun createTurntableRemoteViews(
        circularAlbumArt: Bitmap?,
        isPlaying: Boolean,
        isLiked: Boolean
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_turntable)

        // The cover is the record's label - Aura's gradient label when no track is loaded
        if (circularAlbumArt != null) {
            views.setImageViewBitmap(R.id.widget_turntable_album_art, circularAlbumArt)
        } else {
            views.setImageViewResource(R.id.widget_turntable_album_art, R.drawable.aura_widget_vinyl_label)
        }

        // Set play/pause icon (dark, on the light circle)
        val playPauseIcon = if (isPlaying) R.drawable.aura_widget_ic_pause else R.drawable.aura_widget_ic_play
        views.setImageViewResource(R.id.widget_turntable_play_pause, playPauseIcon)

        // Set click intents
        views.setOnClickPendingIntent(R.id.widget_turntable_album_art, getOpenAppIntent())
        views.setOnClickPendingIntent(R.id.widget_turntable_play_container, getTurntablePlayPauseIntent())
        views.setOnClickPendingIntent(R.id.widget_turntable_prev_button, getTurntablePreviousIntent())
        views.setOnClickPendingIntent(R.id.widget_turntable_next_button, getTurntableNextIntent())

        return views
    }
    
    // Cached per radius. This runs on the 1 Hz widget tick for every song WITHOUT artwork (local files
    // with no embedded cover, or a failed load) and used to build TWO throwaway 300x300 bitmaps each
    // time — and because the source bitmap was new every call, it also defeated the rounded-bitmap memo
    // and left its slot holding garbage. ~1 MB of churn per second, inside a memory-pressure fix.
    private val defaultIconCache = HashMap<Float, Bitmap>()

    // Widget ticks since the last artwork attempt, used only to re-try a FAILED load (see the hit test
    // in updateWidgetUI). ~30 s between retries: cheap enough to recover from a network blip, far from
    // the per-second storm the URI-only hit test was introduced to stop.
    private var artworkRetryTicks = 0

    private companion object {
        /** Review of row 1395: the compact rings move every 5 s (one partial update each), not every second. */
        const val RING_TICKS = 5

        /** Below this width the 4x1 drops its small cover so the title keeps room. */
        const val WIDE_ROOMY_DP = 230

        const val ARTWORK_RETRY_TICKS = 30

        /** About four launcher rows (the legacy 70 n - 30 dp rule gives 250 dp); three rows (~180 dp) stay without it. */
        const val QUEUE_MIN_HEIGHT_DP = 240

        /** Row 1395: the cover is read at this size for its colours (once per song). */
        const val COLOR_SAMPLE_PX = 64
    }

    private data class QueueRow(val rowId: Int, val numberId: Int, val titleId: Int, val artistId: Int)

    private val queueRows = listOf(
        QueueRow(R.id.widget_queue_row_1, R.id.widget_queue_row_1_number, R.id.widget_queue_row_1_title, R.id.widget_queue_row_1_artist),
        QueueRow(R.id.widget_queue_row_2, R.id.widget_queue_row_2_number, R.id.widget_queue_row_2_title, R.id.widget_queue_row_2_artist),
        QueueRow(R.id.widget_queue_row_3, R.id.widget_queue_row_3_number, R.id.widget_queue_row_3_title, R.id.widget_queue_row_3_artist),
        QueueRow(R.id.widget_queue_row_4, R.id.widget_queue_row_4_number, R.id.widget_queue_row_4_title, R.id.widget_queue_row_4_artist),
    )

    private fun getRoundedDefaultIcon(cornerRadius: Float): Bitmap {
        defaultIconCache[cornerRadius]?.takeIf { !it.isRecycled }?.let { return it }
        // Get the launcher icon and make it rounded
        val drawable = context.packageManager.getApplicationIcon(context.packageName)
        val size = 300
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        return buildRoundedCornerBitmap(bitmap, cornerRadius).also { defaultIconCache[cornerRadius] = it }
    }

    private fun getOpenAppIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun getPlayPauseIntent(): PendingIntent {
        val intent = Intent(context, MusicWidgetReceiver::class.java).apply {
            action = MusicWidgetReceiver.ACTION_PLAY_PAUSE
        }
        return PendingIntent.getBroadcast(
            context,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun getLikeIntent(): PendingIntent {
        val intent = Intent(context, MusicWidgetReceiver::class.java).apply {
            action = MusicWidgetReceiver.ACTION_LIKE
        }
        return PendingIntent.getBroadcast(
            context,
            2,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun getPreviousIntent(): PendingIntent {
        val intent = Intent(context, MusicWidgetReceiver::class.java).apply {
            action = MusicWidgetReceiver.ACTION_PREVIOUS
        }
        return PendingIntent.getBroadcast(
            context,
            6,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun getNextIntent(): PendingIntent {
        val intent = Intent(context, MusicWidgetReceiver::class.java).apply {
            action = MusicWidgetReceiver.ACTION_NEXT
        }
        return PendingIntent.getBroadcast(
            context,
            7,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun getTurntablePlayPauseIntent(): PendingIntent {
        val intent = Intent(context, TurntableWidgetReceiver::class.java).apply {
            action = TurntableWidgetReceiver.ACTION_TURNTABLE_PLAY_PAUSE
        }
        return PendingIntent.getBroadcast(
            context,
            3,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun getTurntableNextIntent(): PendingIntent {
        val intent = Intent(context, TurntableWidgetReceiver::class.java).apply {
            action = TurntableWidgetReceiver.ACTION_TURNTABLE_NEXT
        }
        return PendingIntent.getBroadcast(
            context,
            4,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun getTurntablePreviousIntent(): PendingIntent {
        val intent = Intent(context, TurntableWidgetReceiver::class.java).apply {
            action = TurntableWidgetReceiver.ACTION_TURNTABLE_PREVIOUS
        }
        return PendingIntent.getBroadcast(
            context,
            5,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
