@file:OptIn(ExperimentalMaterial3Api::class)

package iad1tya.echo.music.ui.screens.migration

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.core.content.FileProvider
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.component.DefaultDialog
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.component.Material3SettingsGroup
import iad1tya.echo.music.ui.component.Material3SettingsItem

/**
 * Where a collection of this [kind] will land in Aura. Single source of truth for the wording —
 * `internal` rather than `private` so the redesigned migration screen states the same destination
 * instead of carrying a second mapping that could drift from this one.
 */
@androidx.annotation.StringRes
internal fun destinationRes(kind: com.aura.migration.model.CollectionKind): Int = when (kind) {
    com.aura.migration.model.CollectionKind.PLAYLIST -> R.string.migrate_dest_playlist
    com.aura.migration.model.CollectionKind.FAVORITE_TRACKS -> R.string.migrate_dest_liked
    com.aura.migration.model.CollectionKind.SAVED_ALBUMS -> R.string.migrate_dest_library
    com.aura.migration.model.CollectionKind.FOLLOWED_ARTISTS -> R.string.migrate_dest_artists
}

// ── CONFIRM ──────────────────────────────────────────────────────────────
