package iad1tya.echo.music.ui.newui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.ui.utils.auraTvRing
import iad1tya.echo.music.ui.utils.TvRowTrailingSlot
import iad1tya.echo.music.ui.utils.rememberTvRowTrailingFocus
import iad1tya.echo.music.ui.utils.tvRowTarget
import iad1tya.echo.music.ui.utils.tvRowTrailingKeys
import androidx.compose.ui.platform.LocalLayoutDirection
import iad1tya.echo.music.ui.tv.LocalTvMenuRowFocus
import iad1tya.echo.music.ui.tv.LocalTvMenuSkin
import iad1tya.echo.music.ui.tv.rememberTvMenuRowFocus
import iad1tya.echo.music.ui.tv.tvMenuRowInk
import iad1tya.echo.music.ui.tv.tvMenuRowPlate

/**
 * Fila 498 — LAS LOSAS DE CRISTAL DEL MENÚ ⋯, para el resto de ventanas.
 *
 * Dueño (2026-10-21, con la captura del menú ⋯ de una canción como modelo): *«quiero que Pedir música y Añadir a lista
 * de reproducción sean del mismo estilo que las opciones de esta imagen»*. El menú ⋯ ([iad1tya.echo.music.ui.component.Material3MenuGroup])
 * agrupa sus filas en UNA losa redondeada (20 dp) con la placa traslúcida y el filete de las demás ventanas flotantes,
 * filas de 54 dp con el texto grande del menú y separadores finos; Pedir música y Añadir a lista eran filas sueltas,
 * campos con otra forma y chips. Estas piezas son esa misma losa, para que las dos ventanas usen el mismo material
 * (`AuraPalette.SurfaceFill` + `SurfaceLine` + `Divider`: lo mismo que lee `rememberAuraPanelSkin` en terreno oscuro).
 */
internal val AuraGlassCorner = 20.dp

/** Alto mínimo de una fila de losa: el mismo que el del menú ⋯. */
internal val AuraGlassRowMinHeight = 54.dp

/**
 * UNA losa: el contenedor redondeado, traslúcido y con filete que agrupa filas relacionadas.
 *
 * Row 1160: [animateSize] only where rows come and go while the slab shows (a removed entry, another period). A slab
 * that unfolds a section with its own `AnimatedVisibility` (expand / shrink) already grows frame by frame: a second size
 * animation on top only chased it.
 */
@Composable
internal fun AuraGlassSlab(
    modifier: Modifier = Modifier,
    animateSize: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(AuraGlassCorner)
    // T10: a TV menu draws no hairlines (the avatar menu's flat card).
    val tvMenu = LocalTvMenuSkin.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (animateSize) Modifier.animateContentSize() else Modifier)
            .clip(shape)
            .background(AuraPalette.SurfaceFill)
            .then(if (tvMenu) Modifier else Modifier.border(1.dp, AuraPalette.SurfaceLine, shape)),
        content = content,
    )
}

/** El separador fino entre dos filas de una losa, sangrado hasta donde empieza el texto. */
@Composable
internal fun AuraGlassDivider(inset: Dp = 16.dp) {
    // T10: no separators in a TV menu.
    if (LocalTvMenuSkin.current) return
    Spacer(
        modifier = Modifier
            .padding(start = inset)
            .fillMaxWidth()
            .height(1.dp)
            .background(AuraPalette.Divider),
    )
}

/** Una fila de losa: icono opcional, título del menú (grande) y, si hace falta, algo al final. */
@Composable
internal fun AuraGlassRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    iconTint: Color = AuraPalette.OnGround,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    // Row 897: the remote reaches a control in [trailing] by key (it sits inside the row's own focus target).
    val tvTrailing = if (trailing != null) rememberTvRowTrailingFocus() else null
    val layoutDirection = LocalLayoutDirection.current
    // T10: in a TV menu the focused row is the avatar menu's (white plate, dark ink) instead of the ring.
    val tvMenuFocus = rememberTvMenuRowFocus()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            // Row 897: the TV remote's ring (inside an AuraTvFocusScope: every sheet and dialog that shows these rows).
            .let { if (tvMenuFocus != null) it.tvMenuRowPlate(tvMenuFocus) else it.auraTvRing(AuraShapes.Highlight) }
            .tvRowTrailingKeys(tvTrailing, layoutDirection)
            .tvRowTarget(tvTrailing)
            .auraClickableInternal(onClick = onClick, enabled = enabled, contentDescription = title)
            .heightIn(min = AuraGlassRowMinHeight)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(16.dp))
        } else if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = tvMenuRowInk(tvMenuFocus, if (enabled) iconTint else iconTint.copy(alpha = iconTint.alpha * 0.4f)),
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(16.dp))
        }
        Text(
            text = title,
            style = auraMenuRowLabel(),
            color = tvMenuRowInk(tvMenuFocus, AuraPalette.OnGround.copy(alpha = if (enabled) 1f else 0.4f)),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            CompositionLocalProvider(LocalTvMenuRowFocus provides tvMenuFocus) { TvRowTrailingSlot(tvTrailing, 8.dp, trailing) }
        }
    }
}

/** Lo mismo que [AuraGlassRow] con un icono vectorial (los de [AuraIcons]): el menú del reproductor los usa. */
@Composable
internal fun AuraGlassVectorRow(
    title: String,
    onClick: () -> Unit,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    iconTint: Color = AuraPalette.OnGround.copy(alpha = 0.75f),
    trailing: (@Composable () -> Unit)? = null,
) {
    val tvTrailing = if (trailing != null) rememberTvRowTrailingFocus() else null
    val layoutDirection = LocalLayoutDirection.current
    val tvMenuFocus = rememberTvMenuRowFocus()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .let { if (tvMenuFocus != null) it.tvMenuRowPlate(tvMenuFocus) else it.auraTvRing(AuraShapes.Highlight) }
            .tvRowTrailingKeys(tvTrailing, layoutDirection)
            .tvRowTarget(tvTrailing)
            .auraClickableInternal(onClick = onClick, contentDescription = title)
            .heightIn(min = AuraGlassRowMinHeight)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tvMenuRowInk(tvMenuFocus, iconTint),
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = title,
            style = auraMenuRowLabel(),
            color = tvMenuRowInk(tvMenuFocus, AuraPalette.OnGround),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            CompositionLocalProvider(LocalTvMenuRowFocus provides tvMenuFocus) { TvRowTrailingSlot(tvTrailing, 8.dp, trailing) }
        }
    }
}

/**
 * Un selector de varias opciones DENTRO de una losa («Pequeña / Grande», «Todo / Conocido / Descubrir»): la opción
 * elegida lleva el lavado de acento y su filete, las demás quedan en la losa.
 */
@Composable
internal fun AuraGlassSegmented(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(AuraGlassCorner)
    val cellShape = RoundedCornerShape(AuraGlassCorner - 4.dp)
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AuraPalette.SurfaceFill)
            .border(1.dp, AuraPalette.SurfaceLine, shape)
            .padding(4.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val on = index == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .auraTvRing(cellShape)
                    .clip(cellShape)
                    .background(if (on) AuraPalette.Teal.copy(alpha = 0.22f) else Color.Transparent)
                    .then(if (on) Modifier.border(1.dp, AuraPalette.Teal.copy(alpha = 0.45f), cellShape) else Modifier)
                    .auraClickableInternal(onClick = { ActionLog.tap(ActionId.GLASSROW_SEGMENT); onSelect(index) }, contentDescription = label)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Text(
                    text = label,
                    style = AuraType.Chip,
                    color = if (on) AuraPalette.OnGround else AuraPalette.OnGroundMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Un TRAMO de losa para una lista perezosa (`LazyColumn`): la lista de playlists de «Añadir a lista» puede tener cientos
 * de filas y no se puede componer entera dentro de una sola [AuraGlassSlab]. Cada fila pinta su trozo de la misma losa:
 * relleno y filete continuos (el primero redondea arriba, el último abajo; los de en medio solo llevan los lados) y el
 * separador fino debajo de todos menos del último. Se dibuja SIN recortar fuera de la fila: la forma completa de la losa
 * se prolonga y se recorta a los límites de este tramo, así que las esquinas salen exactas.
 */
@Composable
internal fun Modifier.auraGlassSegment(first: Boolean, last: Boolean, dividerInset: Dp = 16.dp): Modifier {
    val fill = AuraPalette.SurfaceFill
    val line = AuraPalette.SurfaceLine
    val divider = AuraPalette.Divider
    // T10: no hairline and no separator in a TV menu.
    val tvMenu = LocalTvMenuSkin.current
    val corners = RoundedCornerShape(
        topStart = if (first) AuraGlassCorner else 0.dp,
        topEnd = if (first) AuraGlassCorner else 0.dp,
        bottomStart = if (last) AuraGlassCorner else 0.dp,
        bottomEnd = if (last) AuraGlassCorner else 0.dp,
    )
    return this.drawBehind {
        val radius = AuraGlassCorner.toPx()
        val stroke = 1.dp.toPx()
        val extraTop = if (first) 0f else radius * 2f
        val extraBottom = if (last) 0f else radius * 2f
        clipRect {
            translate(top = -extraTop) {
                val outline = RoundedCornerShape(AuraGlassCorner).createOutline(
                    Size(size.width, size.height + extraTop + extraBottom),
                    layoutDirection,
                    this,
                )
                drawOutline(outline, color = fill)
                // El filete va por dentro del borde: un trazo centrado en el borde perdería la mitad al recortar.
                if (!tvMenu) translate(left = stroke / 2f, top = stroke / 2f) {
                    val inner = RoundedCornerShape(AuraGlassCorner).createOutline(
                        Size(size.width - stroke, size.height + extraTop + extraBottom - stroke),
                        layoutDirection,
                        this,
                    )
                    drawOutline(inner, color = line, style = Stroke(width = stroke))
                }
            }
        }
        if (!last && !tvMenu) {
            val y = size.height - stroke / 2f
            drawLine(
                color = divider,
                start = Offset(dividerInset.toPx(), y),
                end = Offset(size.width - stroke, y),
                strokeWidth = stroke,
            )
        }
    }.clip(corners)
}
