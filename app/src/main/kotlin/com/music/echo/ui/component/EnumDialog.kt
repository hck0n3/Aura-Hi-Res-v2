

package iad1tya.echo.music.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

@Composable
fun <T> EnumDialog(
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
    title: String,
    current: T,
    values: List<T>,
    valueText: @Composable (T) -> String,
    valueDescription: (@Composable (T) -> String)? = null,
) {
    // Row 1113 («C · Dial»): opened by tapping a row of an Ajustes page, the options open inside that row's plate instead of
    // a window — same values, same current one, same onSelect and onDismiss. Anywhere else, the window as before.
    // Long lists (languages, countries) keep their window: it scrolls on its own instead of stretching the page.
    val inlineRow = rememberAuraSettingsInlineRow()?.takeIf { values.size <= AURA_SETTINGS_INLINE_MAX_OPTIONS }
    if (inlineRow != null) {
        AuraSettingsInlineChoiceHost(
            row = inlineRow,
            labels = values.map { valueText(it) },
            descriptions = valueDescription?.let { description -> values.map { description(it) } },
            selected = values.indexOf(current),
            onSelect = { index ->
                ActionLog.tap(ActionId.ENUMDLG_SELECT)
                onSelect(values[index])
            },
            onDismiss = onDismiss,
        )
        return
    }
    ListDialog(
        onDismiss = onDismiss,
    ) {
        items(values) { value ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        ActionLog.tap(ActionId.ENUMDLG_SELECT)
                        onSelect(value)
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                RadioButton(
                    selected = value == current,
                    onClick = null,
                )

                Column(
                    modifier = Modifier.padding(start = 16.dp),
                ) {
                    Text(
                        text = valueText(value),
                    )
                    if (valueDescription != null) {
                        Text(
                            text = valueDescription(value),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
