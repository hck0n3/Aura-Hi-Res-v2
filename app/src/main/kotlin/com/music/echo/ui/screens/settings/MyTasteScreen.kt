package iad1tya.echo.music.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.reco.ArtistTasteEdits
import iad1tya.echo.music.reco.DayMixName
import iad1tya.echo.music.reco.MusicStyle
import iad1tya.echo.music.reco.MyTaste
import iad1tya.echo.music.reco.QueueHitStats
import iad1tya.echo.music.reco.RouteTaste
import iad1tya.echo.music.ui.component.AuraAlertDialog
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.component.Material3SettingsGroup
import iad1tya.echo.music.ui.component.Material3SettingsItem
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.MyTasteViewModel

/**
 * Row 1684 — Ajustes ▸ Contenido ▸ «Mi gusto»: what Aura learned of the user (styles, hours, outputs, artists) and, per artist,
 * «Fijar», «Poner menos» («Menos de esto») and «Olvidar». The read-only parts come first and the artists last, so on the TV the
 * focusable rows are at the bottom and the D-pad scrolls the whole page. Names are shown, never logged (AGENTS rule 4).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyTasteScreen(
    navController: NavController,
    @Suppress("UNUSED_PARAMETER") scrollBehavior: TopAppBarScrollBehavior,
) {
    val context = LocalContext.current
    val viewModel: MyTasteViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    var acting by remember { mutableStateOf<MyTaste.ArtistRow?>(null) }
    val pinnedLabel = stringResource(R.string.my_taste_pinned)
    val lessLabel = stringResource(R.string.my_taste_less)
    val pinsFull = stringResource(R.string.my_taste_pins_full, ArtistTasteEdits.MAX_PINS)
    val resetDone = stringResource(R.string.my_taste_reset_tuning_done)

    Column(
        Modifier
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom))
            .padding(horizontal = 16.dp),
    ) {
        Text(
            text = stringResource(R.string.my_taste_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        )
        when {
            state.loading -> Text(stringResource(R.string.my_taste_loading), modifier = Modifier.padding(vertical = 24.dp))
            state.isEmpty -> Text(stringResource(R.string.my_taste_empty), modifier = Modifier.padding(vertical = 24.dp))
        }
        if (!state.loading && state.styles.isNotEmpty()) {
            ShareGroup(stringResource(R.string.my_taste_styles), R.drawable.tune, state.styles.map { MusicStyle.displayName(it.first) to it.second })
        }
        state.dayParts?.let { parts ->
            ShareGroup(stringResource(R.string.my_taste_hours), R.drawable.history, parts.map { dayPartLabel(it.first) to it.second })
        }
        state.routes?.let { routes ->
            ShareGroup(stringResource(R.string.my_taste_routes), R.drawable.headset_applemusic, routes.map { routeLabel(it.first) to it.second })
        }
        if (!state.loading && state.queueHits.isNotEmpty()) {
            QueueHitsGroup(state.queueHits)
        }
        // Row 1708: the model's test, with and without it, once both arms have enough batches (kept across weeks).
        if (!state.loading) {
            state.modelTest?.let { (on, off) ->
                Text(
                    text = stringResource(
                        R.string.my_taste_model_test,
                        Math.round(on.mean * 100).toInt(), on.n, Math.round(off.mean * 100).toInt(), off.n,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 27.dp),
                )
            }
            // Row 1908 («5. El modelo se mide solo»): how much less (or more) it errs than without it, over its last songs.
            state.modelCheck?.let { check ->
                val gain = Math.round(kotlin.math.abs(check.gainPercent)).toInt()
                Text(
                    text = when {
                        gain == 0 -> stringResource(R.string.my_taste_model_check_even, check.n)
                        check.trusted -> stringResource(R.string.my_taste_model_check_better, gain, check.n)
                        else -> stringResource(R.string.my_taste_model_check_worse, gain, check.n)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 27.dp),
                )
            }
        }
        if (!state.loading && state.artists.isNotEmpty()) {
            Material3SettingsGroup(
                title = stringResource(R.string.my_taste_artists),
                items = state.artists.map { row ->
                    val status = listOfNotNull(pinnedLabel.takeIf { row.pinned }, lessLabel.takeIf { row.less }).joinToString(" · ")
                    val statusLine: (@Composable () -> Unit)? = if (status.isEmpty()) null else {
                        { Text(text = status) }
                    }
                    Material3SettingsItem(
                        icon = painterResource(if (row.pinned) R.drawable.ic_push_pin else R.drawable.artist),
                        title = { Text(text = row.name) },
                        description = statusLine,
                        onClick = { ActionLog.tap(ActionId.MYTASTE_ARTIST); acting = row },
                    )
                },
            )
            Spacer(modifier = Modifier.height(27.dp))
        }
        // Row 1689: a one-time action, not a switch: the queue's self-tuned weights back to their factory values.
        if (!state.loading) {
            Material3SettingsGroup(
                title = stringResource(R.string.my_taste_queue_hits),
                items = listOf(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.restore),
                        title = { Text(text = stringResource(R.string.my_taste_reset_tuning)) },
                        description = { Text(text = stringResource(R.string.my_taste_reset_tuning_note)) },
                        onClick = {
                            ActionLog.tap(ActionId.MYTASTE_RESET_TUNING)
                            viewModel.resetTuning { Toast.makeText(context, resetDone, Toast.LENGTH_SHORT).show() }
                        },
                    ),
                ),
            )
            Spacer(modifier = Modifier.height(27.dp))
        }
    }

    iad1tya.echo.music.ui.component.AuraTopAppBar(
        title = { Text(stringResource(R.string.my_taste_title)) },
        navigationIcon = {
            IconButton(
                onClick = { ActionLog.tap(ActionId.MYTASTE_BACK); navController.navigateUp() },
                onLongClick = null,
            ) {
                Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
            }
        },
    )

    acting?.let { row ->
        AuraAlertDialog(
            onDismissRequest = { acting = null },
            title = { Text(row.name) },
            text = {
                Column {
                    TextButton(onClick = {
                        ActionLog.tap(ActionId.MYTASTE_PIN)
                        acting = null
                        viewModel.togglePin(row) { Toast.makeText(context, pinsFull, Toast.LENGTH_SHORT).show() }
                    }) { Text(stringResource(if (row.pinned) R.string.my_taste_unpin else R.string.my_taste_pin)) }
                    TextButton(onClick = {
                        ActionLog.tap(ActionId.MYTASTE_LESS)
                        acting = null
                        viewModel.toggleLess(row)
                    }) { Text(stringResource(if (row.less) R.string.my_taste_undo_less else R.string.my_taste_play_less)) }
                    TextButton(onClick = {
                        ActionLog.tap(ActionId.MYTASTE_FORGET)
                        acting = null
                        viewModel.forget(row)
                    }) { Text(stringResource(R.string.my_taste_forget)) }
                    Text(
                        text = stringResource(R.string.my_taste_forget_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { ActionLog.tap(ActionId.MYTASTE_CLOSE); acting = null }) { Text(stringResource(R.string.close)) }
            },
        )
    }
}

/** A read-only group: one row per item with its share. */
@Composable
private fun ShareGroup(title: String, icon: Int, items: List<Pair<String, Int>>) {
    if (items.isEmpty()) return
    val percent = items.map { stringResource(R.string.my_taste_share, it.second) }
    Material3SettingsGroup(
        title = title,
        items = items.mapIndexed { i, (label, _) ->
            Material3SettingsItem(
                icon = painterResource(icon),
                title = { Text(text = label) },
                trailingContent = { Text(text = percent[i]) },
            )
        },
    )
    Spacer(modifier = Modifier.height(27.dp))
}

/** Row 1688 — «Aciertos de la cola»: one row per week, newest first, with a text bar (no chart). Read-only. */
@Composable
private fun QueueHitsGroup(rows: List<QueueHitStats.Row>) {
    val labels = rows.map { r ->
        when (r.weeksAgo) {
            0 -> stringResource(R.string.my_taste_week_this)
            1 -> stringResource(R.string.my_taste_week_last)
            else -> stringResource(R.string.my_taste_weeks_ago, r.weeksAgo)
        }
    }
    val counts = rows.map { stringResource(R.string.my_taste_queue_hits_count, it.percent, it.hits, it.total) }
    // Row 1703: the songs Aura proposed against YouTube's, once Aura proposed any that week.
    val splits = rows.map {
        if (it.auraTotal <= 0) null else stringResource(
            R.string.my_taste_queue_hits_split, it.auraPercent, it.auraTotal, it.youTubePercent, it.youTubeTotal,
        )
    }
    Text(
        text = stringResource(R.string.my_taste_queue_hits_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    )
    Material3SettingsGroup(
        title = stringResource(R.string.my_taste_queue_hits),
        items = rows.mapIndexed { i, r ->
            Material3SettingsItem(
                icon = painterResource(R.drawable.queue_music),
                title = { Text(text = labels[i]) },
                description = { Text(text = splits[i]?.let { "${textBar(r.percent)}\n$it" } ?: textBar(r.percent)) },
                trailingContent = { Text(text = counts[i]) },
            )
        },
    )
    Spacer(modifier = Modifier.height(27.dp))
}

/** Ten blocks, one per 10 %. */
private fun textBar(percent: Int): String {
    val full = ((percent.coerceIn(0, 100) + 5) / 10).coerceIn(0, 10)
    return "\u2588".repeat(full) + "\u2591".repeat(10 - full)
}

@Composable
private fun dayPartLabel(part: DayMixName.Part): String = stringResource(
    when (part) {
        DayMixName.Part.MORNING -> R.string.my_taste_morning
        DayMixName.Part.AFTERNOON -> R.string.my_taste_afternoon
        DayMixName.Part.NIGHT -> R.string.my_taste_night
        DayMixName.Part.LATE_NIGHT -> R.string.my_taste_late_night
    },
)

@Composable
private fun routeLabel(route: RouteTaste.Route): String = stringResource(
    when (route) {
        RouteTaste.Route.CAR -> R.string.my_taste_car
        RouteTaste.Route.HEADPHONES -> R.string.my_taste_headphones
        RouteTaste.Route.SPEAKER -> R.string.my_taste_speaker
    },
)
