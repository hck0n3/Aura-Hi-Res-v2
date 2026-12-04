

package iad1tya.echo.music.ui.screens

import android.content.res.Configuration.ORIENTATION_LANDSCAPE
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.newui.AuraGenreTile
import iad1tya.echo.music.ui.newui.AuraLoadingLine
import iad1tya.echo.music.ui.newui.AuraSectionHeader
import iad1tya.echo.music.ui.newui.AuraSpacing
import iad1tya.echo.music.ui.newui.rememberAuraGenreArtUrl
import iad1tya.echo.music.viewmodels.MoodAndGenresViewModel
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoodAndGenresScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: MoodAndGenresViewModel = hiltViewModel(),
) {
    val localConfiguration = LocalConfiguration.current
    val itemsPerRow = if (localConfiguration.orientation == ORIENTATION_LANDSCAPE) 3 else 2

    val moodAndGenresList by viewModel.moodAndGenres.collectAsState()

    // Owner 2026-12-02 («todo en esta app tiene que seguir con el mismo diseño… lo más premium posible»): the same Aura
    // layout as Buscar ▸ Explorar — section headers, the Aura tile, the gutter — instead of the classic Material buttons.
    LazyColumn(
        contentPadding = LocalPlayerAwareWindowInsets.current
            .add(androidx.compose.foundation.layout.WindowInsets(top = iad1tya.echo.music.constants.AppBarHeight))
            .asPaddingValues(),
    ) {
        if (moodAndGenresList == null) {
            item(key = "mood_and_genres_loading") {
                AuraLoadingLine(Modifier.animateItem())
            }
        }

        // Review 2026-12-04: a header and then one item per row (as Buscar ▸ Explorar), so only the rows shown are composed and
        // only their tiles ask for their artwork.
        moodAndGenresList?.forEachIndexed { index, moodAndGenres ->
            item(key = "mood_and_genres_section_$index") {
                AuraSectionHeader(title = moodAndGenres.title, modifier = Modifier.animateItem())
            }
            itemsIndexed(
                items = moodAndGenres.items.chunked(itemsPerRow),
                key = { rowIndex, _ -> "mood_and_genres_section_${index}_row_$rowIndex" },
            ) { _, row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .padding(horizontal = AuraSpacing.Gutter, vertical = 5.dp),
                ) {
                    row.forEach {
                        AuraGenreTile(
                            label = it.title,
                            onClick = {
                                ActionLog.tap(ActionId.MOODS_ITEM)
                                navController.navigate("youtube_browse/${it.endpoint.browseId}?params=${it.endpoint.params}")
                            },
                            modifier = Modifier.weight(1f),
                            imageUrl = rememberAuraGenreArtUrl(it),
                            color = Color(it.stripeColor),
                        )
                    }

                    repeat(itemsPerRow - row.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }

    iad1tya.echo.music.ui.component.AuraTopAppBar(
        title = { Text(stringResource(R.string.mood_and_genres)) },
        navigationIcon = {
            IconButton(
                onClick = { ActionLog.tap(ActionId.MOODS_BACK); navController.navigateUp() },
                onLongClick = null,
            ) {
                Icon(
                    painterResource(R.drawable.arrow_back),
                    contentDescription = null,
                )
            }
        },
    )
}
