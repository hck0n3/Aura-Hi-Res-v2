package iad1tya.echo.music.ui.tv

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraSettingsDialSquare
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/** A theme of Ajustes on the TV: its row on the left, its [rows] and [picks] on the right. */
@Immutable
internal class TvSettingsTheme(
    val title: String,
    @DrawableRes val icon: Int,
    val color: Color,
    val rows: List<TvSettingsRow>,
    val picks: List<TvSettingsPick> = emptyList(),
    /** The account's theme: its photo instead of the icon ([imageUrl], once known). */
    val imageUrl: String? = null,
)

/** One setting of a theme. [on]: a switch, else it opens something. */
@Immutable
internal class TvSettingsRow(
    val title: String,
    val note: String?,
    @DrawableRes val icon: Int,
    val color: Color,
    val on: Boolean? = null,
    val onClick: () -> Unit,
)

/** A setting with two choices side by side; [first] is chosen or the other one is. */
@Immutable
internal class TvSettingsPick(val label: String, val note: String?, val first: String, val second: String, val firstChosen: Boolean, val onPick: (Boolean) -> Unit)

/**
 * Ajustes on the TV (owner 2026-12-29, over the photo of the old one, half empty and with a black band on top; his pick «1.
 * Lista y contenido»): the themes on the left and, on the right, what the one under the remote holds, never empty. The ground
 * is the caller's, painted up under the top bar ([tvBleedUnderTopBar]). [results] takes the right side while something is
 * searched, until a theme is picked ([onLeaveSearch]).
 */
@Composable
internal fun TvSettingsHome(
    title: String,
    searchField: @Composable (Modifier) -> Unit,
    results: (@Composable (Modifier) -> Unit)?,
    onLeaveSearch: () -> Unit,
    themes: List<TvSettingsTheme>,
) {
    val memory = rememberTvFocusMemory()
    var picked by rememberSaveable { mutableIntStateOf(0) }
    val shown = picked.coerceIn(themes.indices)
    val firstRow = remember { FocusRequester() }
    memory.RestoreFocus(ready = true)
    Row(
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        modifier = Modifier.fillMaxSize().padding(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 2.dp, bottom = 22.dp),
    ) {
        Column(Modifier.width(TvSettingsListWidth).fillMaxHeight()) {
            TvFitText(title, TvType.Title.copy(fontSize = 26.sp))
            searchField(Modifier.padding(top = 6.dp, bottom = 8.dp))
            // Back from the right side (and up or down from outside) lands on the theme shown, never on the nearest row.
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .weight(1f)
                    .focusRestorer(memory.fallback)
                    .verticalScroll(rememberScrollState()),
            ) {
                themes.forEachIndexed { index, theme ->
                    TvSettingsThemeRow(
                        theme = theme,
                        selected = index == shown && results == null,
                        onClick = { ActionLog.tap(ActionId.SETIDX_GROUP); picked = index; if (results != null) onLeaveSearch() else tvRequestFocus(firstRow) },
                        modifier = Modifier
                            .then(if (index == shown) Modifier.focusRequester(memory.fallback) else Modifier)
                            .tvRemembers(memory, "theme_" + theme.title)
                            .onFocusChanged { if (it.isFocused) picked = index },
                    )
                }
            }
        }
        val panel = Modifier.weight(1f).fillMaxHeight().clip(TvMenuShape).background(TvControls.Panel)
        if (results != null) {
            results(panel.padding(top = 12.dp))
        } else {
            key(shown) { TvSettingsPanel(themes[shown], memory, firstRow, panel) }
        }
    }
}

private val TvSettingsListWidth = 292.dp

@Composable
private fun TvSettingsThemeRow(theme: TvSettingsTheme, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(TvMenuRowShape)
            .background(if (focused) TvColors.OnGround else if (selected) TvControls.Plate else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .height(38.dp)
            .padding(horizontal = 10.dp),
    ) {
        if (theme.imageUrl != null) {
            AsyncImage(theme.imageUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(30.dp).clip(CircleShape))
        } else {
            AuraSettingsDialSquare(theme.icon, theme.color)
        }
        TvFitText(theme.title, TvType.Tab, Modifier.weight(1f), color = if (focused) TvColors.OnFocus else TvColors.OnGround)
    }
}

@Composable
private fun TvSettingsPanel(theme: TvSettingsTheme, memory: TvFocusMemory, firstRow: FocusRequester, modifier: Modifier) {
    Column(modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp)) {
        TvFitText(theme.title, TvType.Shelf, Modifier.padding(start = 4.dp, bottom = 10.dp))
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f).focusRestorer(firstRow).verticalScroll(rememberScrollState()).padding(bottom = 14.dp),
        ) {
            theme.rows.forEachIndexed { index, row ->
                TvSettingsRowView(
                    row,
                    Modifier
                        .then(if (index == 0) Modifier.focusRequester(firstRow) else Modifier)
                        .tvRemembers(memory, "row_" + row.title),
                )
            }
            if (theme.picks.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    theme.picks.forEach { TvSettingsPicker(it, memory, Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun TvSettingsRowView(row: TvSettingsRow, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = if (focused) TvColors.OnFocus else TvColors.OnGround
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .tvWholeInView()
            .clip(TvMenuRowShape)
            .background(if (focused) TvColors.OnGround else TvControls.Plate)
            .then(
                if (row.on != null) {
                    Modifier.toggleable(value = row.on, interactionSource = interaction, indication = null, role = Role.Switch, onValueChange = { row.onClick() })
                } else {
                    Modifier.clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = row.onClick)
                },
            )
            .height(50.dp)
            .padding(horizontal = 14.dp),
    ) {
        AuraSettingsDialSquare(row.icon, row.color)
        Column(Modifier.weight(1f)) {
            TvFitText(row.title, TvType.CardTitle.copy(fontSize = 15.sp), color = ink)
            if (row.note != null) TvFitText(row.note, TvType.CardSubtitle, color = ink.copy(alpha = 0.72f), min = 8.sp, lines = 2)
        }
        if (row.on != null) {
            TvSwitch(on = row.on, focused = focused)
        } else {
            Icon(AuraIcons.ChevronRight, contentDescription = null, tint = ink.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun TvSettingsPicker(pick: TvSettingsPick, memory: TvFocusMemory, modifier: Modifier) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.tvWholeInView().clip(TvMenuRowShape).background(TvControls.Plate).padding(12.dp),
    ) {
        TvFitText(pick.label, TvType.CardTitle, Modifier.padding(start = 2.dp))
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(pick.first to true, pick.second to false).forEach { (text, isFirst) ->
                val chosen = pick.firstChosen == isFirst
                val interaction = remember { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .tvRemembers(memory, "pick_" + pick.label + text)
                        .clip(TvSettingsCellShape)
                        .background(if (focused) TvColors.OnGround else if (chosen) TvControls.Chosen else TvControls.Free)
                        .selectable(chosen, interaction, null, role = Role.RadioButton) { pick.onPick(isFirst) }
                        .semantics { contentDescription = "$text, ${pick.label}" }
                        .padding(horizontal = 6.dp),
                ) {
                    TvFitText(text, TvType.Label, color = if (focused) TvColors.OnFocus else TvColors.OnGround, align = TextAlign.Center)
                }
            }
        }
        if (pick.note != null) TvFitText(pick.note, TvType.CardSubtitle, color = TvColors.OnGroundMuted, min = 8.sp, lines = 2)
    }
}

private val TvSettingsCellShape = RoundedCornerShape(10.dp)
