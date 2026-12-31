package iad1tya.echo.music.echomusic.changelog

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.BuildConfig
import iad1tya.echo.music.R
import iad1tya.echo.music.echomusic.updater.UpdateBannerRules
import iad1tya.echo.music.ui.component.DefaultDialog
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.auraWindowInfo
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owner 2026-12-14 («cuando ya inicia dice lo nuevo que contiene la actualización»): on the first start of an updated build, a
 * sheet from the bottom with this version's changelog.json (the «Novedades» screen's own cache and parser), and a way to the
 * full screen. A release with no notes calls [onDone] at once (nothing is owed); notes that cannot be read now (offline)
 * call [onUnavailable], so the caller keeps them owed for a later start (row 1244 review).
 */
@Composable
fun WhatsNewAfterUpdateSheet(onDone: () -> Unit, onUnavailable: () -> Unit, onOpenAll: () -> Unit) {
    val context = LocalContext.current
    val done by rememberUpdatedState(onDone)
    val unavailable by rememberUpdatedState(onUnavailable)
    var sections by remember { mutableStateOf<List<ChangelogSection>?>(null) }
    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) { loadReleaseChangelog(context, "v${BuildConfig.VERSION_NAME}") }
            ?.map { ChangelogSection(it.title, UpdateBannerRules.noteLines(it.items, max = Int.MAX_VALUE)) }
            ?.filter { it.items.isNotEmpty() }
        when {
            loaded == null -> unavailable()
            loaded.isEmpty() -> done()
            else -> sections = loaded
        }
    }
    val shown = sections ?: return
    val skin = rememberAuraPanelSkin()
    val notesScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    // A TV is short: the title and the buttons stay whole.
    val notesHeight = if (rememberIsTvOrCar()) minOf(420f, auraWindowInfo().heightDp - 310f).coerceAtLeast(120f).dp else 420.dp
    val step = with(LocalDensity.current) { 160.dp.toPx() }
    DefaultDialog(
        // On a remote the focus stays on the buttons: Up and Down read the notes, while there is more of them that way.
        modifier = Modifier.onPreviewKeyEvent { event ->
            val by = when (event.key) {
                Key.DirectionDown -> if (notesScroll.canScrollForward) step else 0f
                Key.DirectionUp -> if (notesScroll.canScrollBackward) -step else 0f
                else -> 0f
            }
            if (by != 0f && event.type == KeyEventType.KeyDown) scope.launch { notesScroll.animateScrollBy(by) }
            by != 0f
        },
        onDismiss = { ActionLog.tap(ActionId.WHATSNEW_CLOSE); onDone() },
        title = { Text(stringResource(R.string.whats_new_sheet_title, BuildConfig.VERSION_NAME)) },
        bottomPanel = true,
        buttons = {
            TextButton(
                onClick = { ActionLog.tap(ActionId.WHATSNEW_ALL); onOpenAll() },
                modifier = Modifier.tvFocusable(rememberIsTvOrCar(), scaleFocused = 1f),
            ) {
                Text(stringResource(R.string.whats_new_sheet_all))
            }
            TextButton(
                onClick = { ActionLog.tap(ActionId.WHATSNEW_CLOSE); onDone() },
                modifier = Modifier.tvFocusable(rememberIsTvOrCar(), scaleFocused = 1f),
            ) {
                Text(stringResource(R.string.close))
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = notesHeight)
                .verticalScroll(notesScroll),
        ) {
            shown.forEach { section ->
                if (section.title.isNotBlank()) {
                    Text(
                        text = section.title,
                        style = AuraType.RowTitle,
                        fontWeight = FontWeight.Bold,
                        color = skin.ink,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                    )
                }
                section.items.forEach { item ->
                    Text(
                        text = "• $item",
                        style = AuraType.RowSubtitle,
                        color = skin.inkMuted,
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }
        }
    }
}
