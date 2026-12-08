package iad1tya.echo.music.ui.menu

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.db.entities.SpeedDialItem
import iad1tya.echo.music.ui.component.Material3MenuGroup
import iad1tya.echo.music.ui.component.Material3MenuItemData
import iad1tya.echo.music.ui.component.MenuHeader
import iad1tya.echo.music.ui.component.MenuHeaderCover
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.LibraryPin
import iad1tya.echo.music.utils.LibraryPinKind
import iad1tya.echo.music.utils.SavedExternalListsStore
import iad1tya.echo.music.utils.rememberSavedExternalLists
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Owner 2026-12-08: «Las listas importadas de otras plataformas también quiero que se puedan pinear» — the long-press menu of a
 * Spotify or Apple Music list saved to Biblioteca (row 1006), on the phone and the TV, from Biblioteca ▸ Listas, Fijados and Inicio:
 * «Fijar playlist al inicio», «Anclar en Biblioteca» and, while it is saved, «Quitar de la biblioteca».
 */
@Composable
fun SavedExternalListMenu(
    key: ArtistLists.Key,
    title: String,
    coverUrl: String?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val savedLists by rememberSavedExternalLists()
    val saved = savedLists.firstOrNull { it.key == key.value }
    val isPinned by remember(key) { database.speedDialDao.isPinned(key.value) }.collectAsState(initial = false)

    MenuHeader(
        title = title,
        subtitle = stringResource(
            if (key.kind == ArtistLists.Kind.SPOTIFY_PLAYLIST) R.string.artist_bio_source_spotify else R.string.album_description_source_apple,
        ),
        thumbnail = { MenuHeaderCover(thumbnailUrl = coverUrl) },
    )

    LazyColumn(
        contentPadding = PaddingValues(bottom = 8.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()),
    ) {
        item {
            Material3MenuGroup(
                items = buildList {
                    add(
                        Material3MenuItemData(
                            title = {
                                Text(
                                    text = if (isPinned) stringResource(R.string.unpin_from_speed_dial) else stringResource(R.string.pin_to_speed_dial),
                                )
                            },
                            icon = {
                                Icon(
                                    painter = painterResource(if (isPinned) R.drawable.remove else R.drawable.add),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                ActionLog.tap(ActionId.LIB_EXTERNAL_LIST_SPEED_DIAL)
                                val pinned = isPinned
                                context.applicationScope.launch(Dispatchers.IO) {
                                    if (pinned) {
                                        database.speedDialDao.delete(key.value)
                                    } else {
                                        database.speedDialDao.insert(
                                            SpeedDialItem(id = key.value, title = title, thumbnailUrl = coverUrl, type = "EXTERNAL_LIST"),
                                        )
                                    }
                                }
                                onDismiss()
                            },
                        ),
                    )
                    add(libraryPinMenuItem(LibraryPin(LibraryPinKind.EXTERNAL_LIST, key.value, title, thumbnailUrl = coverUrl), onDismiss))
                    if (saved != null) {
                        add(
                            Material3MenuItemData(
                                title = { Text(text = stringResource(R.string.remove_from_library)) },
                                icon = {
                                    Icon(
                                        painter = painterResource(R.drawable.library_add_check),
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    ActionLog.tap(ActionId.LIB_EXTERNAL_LIST_REMOVE)
                                    SavedExternalListsStore.toggle(context, saved)
                                    onDismiss()
                                },
                            ),
                        )
                    }
                },
            )
        }
    }
}
