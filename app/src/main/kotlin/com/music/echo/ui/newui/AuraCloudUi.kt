package iad1tya.echo.music.ui.newui

import android.text.format.Formatter
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.R
import iad1tya.echo.music.cloud.CloudLibraryIndexer
import iad1tya.echo.music.cloud.CloudLibraryStats
import iad1tya.echo.music.ui.utils.rememberAuraTvFocus
import iad1tya.echo.music.ui.utils.tvFocusable

/*
 * Owner 2026-12-21 («que todo el apartado de importación por nube sea estético y pro al estilo de Aura, no quiero nada
 * básico») — the pieces both cloud pages (Ajustes ▸ Nube and Biblioteca ▸ Nube) are drawn with: a hero with Aura's
 * teal → blue → violet wash, the library's numbers, the import's live progress, and Aura's gradient button. Every colour
 * comes from the screen's [AuraPanelSkin]: Aura's own palette on a dark ground, the theme's on a light one.
 */

/** Aura's three accents on a dark ground, the theme's primary/secondary/tertiary on a light one. */
@Composable
internal fun auraCloudAccents(skin: AuraPanelSkin): List<Color> =
    if (skin.darkGround) {
        listOf(AuraPalette.Teal, AuraPalette.Blue, AuraPalette.Violet)
    } else {
        listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.tertiary)
    }

/** The cloud glyph on Aura's gradient disc. */
@Composable
internal fun AuraCloudBadge(skin: AuraPanelSkin, size: androidx.compose.ui.unit.Dp = 56.dp, glyph: Int = R.drawable.cloud) {
    val accents = auraCloudAccents(skin)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(accents)),
    ) {
        Icon(
            painter = painterResource(glyph),
            contentDescription = null,
            tint = if (skin.darkGround) AuraPalette.OnAccent else Color.White,
            modifier = Modifier.size(size * 0.48f),
        )
    }
}

/** The page's opening card: badge, title, the promise in one line and three chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AuraCloudHero(
    skin: AuraPanelSkin,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    val accents = auraCloudAccents(skin)
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(AuraShapes.Card)
            .background(skin.fill)
            .background(
                Brush.linearGradient(
                    listOf(accents[0].copy(alpha = 0.26f), accents[1].copy(alpha = 0.14f), accents[2].copy(alpha = 0.22f)),
                ),
            )
            .border(1.dp, skin.line, AuraShapes.Card)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            AuraCloudBadge(skin)
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
                color = skin.ink,
            )
        }
        Text(text = body, style = MaterialTheme.typography.bodyMedium, color = skin.inkMuted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AuraCloudChip(skin, R.drawable.cloud, stringResource(R.string.cloud_chip_no_download))
            AuraCloudChip(skin, R.drawable.graphic_eq, stringResource(R.string.cloud_chip_streaming))
            AuraCloudChip(skin, R.drawable.lock, stringResource(R.string.cloud_chip_read_only))
        }
    }
}

@Composable
private fun AuraCloudChip(skin: AuraPanelSkin, icon: Int, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(skin.ink.copy(alpha = 0.08f))
            .border(1.dp, skin.line, RoundedCornerShape(50))
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = skin.accent, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = skin.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A small rounded state label ([tone] = its colour: green connected, red reconnect, muted otherwise). */
@Composable
internal fun AuraCloudPill(text: String, tone: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        color = tone,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(tone.copy(alpha = 0.14f))
            .padding(horizontal = 9.dp, vertical = 3.dp),
    )
}

/** Section label above a group of cards, in the settings pages' own rhythm. */
@Composable
internal fun AuraCloudSectionLabel(skin: AuraPanelSkin, text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp),
        color = skin.inkFaint,
        modifier = modifier.padding(start = 4.dp, top = 10.dp, bottom = 2.dp),
    )
}

/** Aura's primary button: the accent gradient, full width or wrapping. Disabled = the gradient at a third. */
@Composable
internal fun AuraCloudGradientButton(
    skin: AuraPanelSkin,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: Int? = null,
) {
    val accents = auraCloudAccents(skin)
    val alpha = if (enabled) 1f else 0.35f
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        modifier = modifier
            .tvFocusable(rememberAuraTvFocus(), RoundedCornerShape(50), scaleFocused = 1f)
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(50))
            .background(Brush.horizontalGradient(accents.map { it.copy(alpha = alpha) }))
            .auraClickableInternal(onClick = onClick, enabled = enabled, contentDescription = text)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        val ink = if (skin.darkGround) AuraPalette.OnAccent else Color.White
        if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** The secondary button: a hairlined capsule in the page's ink. */
@Composable
internal fun AuraCloudOutlineButton(
    skin: AuraPanelSkin,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: Int? = null,
    tone: Color = skin.ink,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        modifier = modifier
            .tvFocusable(rememberAuraTvFocus(), RoundedCornerShape(50), scaleFocused = 1f)
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(50))
            .border(1.dp, if (enabled) tone.copy(alpha = 0.35f) else skin.line, RoundedCornerShape(50))
            .auraClickableInternal(onClick = onClick, enabled = enabled, contentDescription = text)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        val ink = if (enabled) tone else tone.copy(alpha = 0.4f)
        if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = ink, modifier = Modifier.size(17.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

/** Songs · albums · artists · what it weighs in the cloud, as four big numbers. */
@Composable
internal fun AuraCloudStats(skin: AuraPanelSkin, stats: CloudLibraryStats, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AuraCloudStat(skin, "%,d".format(stats.songs), stringResource(R.string.cloud_stat_songs))
        AuraCloudStat(skin, "%,d".format(stats.albums), stringResource(R.string.cloud_stat_albums))
        AuraCloudStat(skin, "%,d".format(stats.artists), stringResource(R.string.cloud_stat_artists))
        AuraCloudStat(skin, Formatter.formatShortFileSize(context, stats.bytes), stringResource(R.string.cloud_stat_size))
    }
}

@Composable
private fun RowScope.AuraCloudStat(skin: AuraPanelSkin, value: String, label: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(14.dp))
            .background(skin.ink.copy(alpha = 0.05f))
            .padding(vertical = 12.dp, horizontal = 4.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = skin.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = skin.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** The failure colour: the theme's own on a light page; the dark scheme's (readable on Aura's ground) on a dark one. */
@Composable
internal fun auraCloudWarn(skin: AuraPanelSkin): Color =
    if (skin.darkGround) darkColorScheme().error else MaterialTheme.colorScheme.error

/**
 * The skin of a card drawn on Aura's own dark ground (the Biblioteca's cloud card), whatever the Material theme says:
 * [rememberAuraPanelSkin] follows the theme's surface, which on a light theme would put dark ink on that dark card.
 */
internal fun auraCloudDarkSkin(): AuraPanelSkin = AuraPanelSkin(
    darkGround = true,
    ink = AuraPalette.OnGround,
    inkMuted = AuraPalette.OnGroundMuted,
    inkFaint = AuraPalette.OnGroundGhost,
    accent = AuraPalette.Teal,
    fill = AuraPalette.SurfaceFill,
    line = AuraPalette.SurfaceLine,
    hairline = AuraPalette.Divider,
)

/** The line that says where a running import is, or [idle] when none runs. */
@Composable
internal fun auraCloudProgressText(progress: CloudLibraryIndexer.Progress?, idle: String): String = when (progress?.step) {
    null -> idle
    CloudLibraryIndexer.Step.LISTING -> stringResource(R.string.cloud_import_listing, progress.folders, progress.songs)
    CloudLibraryIndexer.Step.READING -> stringResource(R.string.cloud_import_reading, progress.read, progress.toRead)
    CloudLibraryIndexer.Step.ONLINE -> stringResource(R.string.cloud_import_online, progress.read, progress.toRead)
    CloudLibraryIndexer.Step.SAVING -> stringResource(R.string.cloud_import_saving)
}

/**
 * The import's state: a spinner and the step while it runs (a bar that fills while titles and covers are read), [idle]
 * otherwise, in [warn] colour when the last run failed.
 */
@Composable
internal fun AuraCloudImportStatus(
    skin: AuraPanelSkin,
    running: Boolean,
    progress: CloudLibraryIndexer.Progress?,
    idle: String,
    failed: Boolean,
    modifier: Modifier = Modifier,
) {
    val accents = auraCloudAccents(skin)
    Column(modifier = modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (running) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = skin.accent,
                    trackColor = skin.ink.copy(alpha = 0.15f),
                )
            }
            Text(
                text = if (running) auraCloudProgressText(progress, idle) else idle,
                style = MaterialTheme.typography.bodyMedium,
                color = if (failed && !running) auraCloudWarn(skin) else skin.inkMuted,
                modifier = Modifier.weight(1f),
            )
        }
        val reading = running && progress != null && progress.toRead > 0 &&
            (progress.step == CloudLibraryIndexer.Step.READING || progress.step == CloudLibraryIndexer.Step.ONLINE)
        if (running) {
            val target = if (reading) progress!!.read.toFloat() / progress.toRead else 0f
            val fraction by animateFloatAsState(target, label = "cloud-import")
            if (reading) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                    color = accents[1],
                    trackColor = skin.ink.copy(alpha = 0.10f),
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                    color = accents[0],
                    trackColor = skin.ink.copy(alpha = 0.10f),
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                )
            }
        }
    }
}
