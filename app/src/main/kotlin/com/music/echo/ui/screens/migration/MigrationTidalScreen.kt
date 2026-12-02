@file:OptIn(ExperimentalMaterial3Api::class)

package iad1tya.echo.music.ui.screens.migration

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.aura.migration.model.SourcePlaylist
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.TidalClientIdKey
import iad1tya.echo.music.migration.TidalAuthCallbackBus
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.utils.rememberPreference

@Composable
private fun LoginCard(loggingIn: Boolean, onLogin: () -> Unit) {
    iad1tya.echo.music.ui.component.AuraCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.migrate_tidal_login_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.migrate_tidal_login_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onLogin,
                enabled = !loggingIn,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                if (loggingIn) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Text(stringResource(R.string.migrate_tidal_login))
                }
            }
        }
    }
}

@Composable
private fun ConnectedCard(
    state: TidalAuthUiState,
    urlField: String,
    onUrlChange: (String) -> Unit,
    onImportUrl: () -> Unit,
    onPickPlaylist: (SourcePlaylist) -> Unit,
    onReload: () -> Unit,
    onLogout: () -> Unit,
) {
    iad1tya.echo.music.ui.component.AuraCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.migrate_tidal_connected),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(onClick = onLogout) {
                    Text(stringResource(R.string.migrate_tidal_logout))
                }
            }

            // Collection: nicer path — tap a playlist to import it.
            Text(
                text = stringResource(R.string.migrate_tidal_pick_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            when {
                state.collectionLoading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            text = stringResource(R.string.migrate_tidal_loading),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                state.collection.isNotEmpty() -> {
                    state.collection.forEach { playlist ->
                        // Shared row: TidalSource now returns the user's LIBRARY (favourites / saved
                        // albums / followed artists) alongside real playlists, and the row is what makes
                        // that difference visible (badge + "where this lands" line).
                        MigrationCollectionRow(playlist = playlist, onClick = { onPickPlaylist(playlist) })
                    }
                    TextButton(onClick = onReload) {
                        Text(stringResource(R.string.migrate_tidal_reload))
                    }
                }

                else -> {
                    Text(
                        text = stringResource(R.string.migrate_tidal_no_playlists),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = onReload) {
                        Text(stringResource(R.string.migrate_tidal_reload))
                    }
                }
            }

            HorizontalDivider()

            // URL field: minimal, always-works path — import a specific playlist by link.
            Text(
                text = stringResource(R.string.migrate_tidal_url_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = urlField,
                onValueChange = onUrlChange,
                singleLine = true,
                label = { Text(stringResource(R.string.migrate_tidal_url_label)) },
                placeholder = { Text("https://tidal.com/playlist/…") },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = onImportUrl,
                enabled = urlField.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(stringResource(R.string.migrate_tidal_import))
            }
        }
    }
}

@Composable
private fun ErrorCard(text: String, onDismiss: () -> Unit) {
    iad1tya.echo.music.ui.component.AuraCard(
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.warning),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.ok))
            }
        }
    }
}

// Opens the Tidal authorize URL in a Chrome Custom Tab (mirrors the license screen's Gumroad checkout —
// the user stays in-app and the redirect returns cleanly). Falls back to any external browser.
// `internal` so the redesigned Tidal screen opens the SAME Custom Tab with the same fallback rather
// than owning a second launcher that could diverge on the redirect path.
internal fun openAuthUrl(context: Context, url: String) {
    val uri = Uri.parse(url)
    runCatching {
        androidx.browser.customtabs.CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
            .launchUrl(context, uri)
    }.onFailure {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
    }
}

internal fun openExternal(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}
