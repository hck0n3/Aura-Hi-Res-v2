package iad1tya.echo.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.music.innertube.models.ArtistItem
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.newui.AuraChip
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.screens.welcome.WelcomeGhostButton
import iad1tya.echo.music.ui.screens.welcome.WelcomePillButton
import iad1tya.echo.music.ui.screens.welcome.WelcomePortadaArt
import iad1tya.echo.music.ui.screens.welcome.WelcomePortadaIntro
import iad1tya.echo.music.ui.screens.welcome.WelcomePortadaScreen
import iad1tya.echo.music.ui.screens.welcome.WelcomePortadaTitle
import iad1tya.echo.music.ui.screens.welcome.rememberWelcomePortada
import iad1tya.echo.music.viewmodels.OnboardingViewModel
import kotlinx.coroutines.launch
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

private const val MIN_ARTISTS = 3
private val SEARCH_SUGGESTIONS = listOf(
    "Pop", "Rock", "Reggaetón", "Hip-Hop", "Electrónica", "Latina", "K-Pop", "Cristiana",
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OnboardingArtistsScreen(
    navController: NavController,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsState()
    val results by viewModel.results.collectAsState()
    val selected by viewModel.selected.collectAsState()
    val scope = rememberCoroutineScope()
    var finishing by remember { mutableStateOf(false) }

    val onSave: () -> Unit = {
        ActionLog.tap(ActionId.ONBART_CONTINUE)
        finishing = true
        scope.launch {
            viewModel.finish()
            finishing = false
            // Row 871: opened from Ajustes ▸ Contenido now (the welcome no longer has this step).
            navController.popBackStack()
        }
    }
    // This step is optional too — let the user skip it like the others.
    val onSkip: () -> Unit = { ActionLog.tap(ActionId.ONBART_SKIP); navController.popBackStack() }
    val countText = if (selected.size < MIN_ARTISTS)
        "Seleccionados: ${selected.size} (faltan ${MIN_ARTISTS - selected.size})"
    else "Seleccionados: ${selected.size}"
    val countColor = if (selected.size >= MIN_ARTISTS) AuraPalette.Teal else MaterialTheme.colorScheme.onSurfaceVariant
    val saveText = if (finishing) "Guardando…" else stringResource(R.string.save)
    val searchField: @Composable (Modifier) -> Unit = { fieldModifier ->
        OutlinedTextField(
            value = query,
            onValueChange = { viewModel.query.value = it },
            label = { Text("Buscar artista") },
            leadingIcon = { Icon(painterResource(R.drawable.search), contentDescription = null) },
            singleLine = true,
            modifier = fieldModifier,
        )
    }

    // Row 1138 (owner 2026-12-13, «A · Portada y negro»): the new design's look, the same search, results and buttons.
    if (rememberWelcomePortada()) {
        WelcomePortadaScreen(
            art = WelcomePortadaArt.Artists,
            bottomBar = {
                Text(
                    text = countText,
                    style = AuraType.RowSubtitle,
                    fontWeight = FontWeight.SemiBold,
                    color = countColor,
                )
                WelcomePillButton(
                    text = saveText,
                    onClick = onSave,
                    enabled = selected.size >= MIN_ARTISTS && !finishing,
                    modifier = Modifier.fillMaxWidth(),
                )
                WelcomeGhostButton(
                    text = stringResource(R.string.cancel),
                    onClick = onSkip,
                    enabled = !finishing,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            // The results keep the room (about two rows at least): the header folds away as they scroll.
            body = { bodyModifier -> ArtistResults(viewModel, query, results, selected, bodyModifier) },
        ) {
            WelcomePortadaTitle(
                "Elige tus artistas favoritos",
                style = AuraType.ScreenTitle.copy(fontSize = 30.sp, lineHeight = 36.sp),
            )
            WelcomePortadaIntro("Mínimo $MIN_ARTISTS — así armamos tu inicio a tu gusto")
            searchField(Modifier.fillMaxWidth())
        }
        return
    }

    // Row 1213: opened from Ajustes ▸ Contenido in the right pane, the page stands on the Ajustes deep ground (Scaffold's default
    // container is the app scheme's opaque background); anywhere else, as before.
    val deepSettings = iad1tya.echo.music.ui.newui.auraOnSettingsDeepGround()
    Scaffold(
        containerColor = if (deepSettings) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.background,
        topBar = {
            iad1tya.echo.music.ui.component.AuraTopAppBar(title = {
                Column {
                    Text("Elige tus artistas favoritos", fontWeight = FontWeight.Bold)
                    Text(
                        "Mínimo $MIN_ARTISTS — así armamos tu inicio a tu gusto",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            })
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                Text(
                    text = countText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = countColor,
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onSave,
                    enabled = selected.size >= MIN_ARTISTS && !finishing,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text(saveText)
                }
                TextButton(
                    onClick = onSkip,
                    enabled = !finishing,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.cancel)) }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            searchField(Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            ArtistResults(viewModel, query, results, selected, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

/** The search's state: a spinner, the suggestion chips while the field is empty, or the artists to pick. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArtistResults(
    viewModel: OnboardingViewModel,
    query: String,
    results: List<ArtistItem>,
    selected: Set<String>,
    modifier: Modifier,
) {
    val suggested by viewModel.suggested.collectAsState()
    Column(modifier) {
        when {
            viewModel.searching -> {
                Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() }
            }
            query.isBlank() -> {
                // Friendly, interactive empty state: quick-search chips so it isn't a blank screen.
                Text(
                    "Empieza a buscar o prueba con:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SEARCH_SUGGESTIONS.forEach { term ->
                        AuraChip(
                            text = term,
                            selected = false,
                            onClick = { ActionLog.tap(ActionId.ONBART_SUGGESTION); viewModel.query.value = term },
                            glass = true,
                        )
                    }
                }
                // Row 1685: the artists of the genres picked in the step before, ready to tap.
                if (viewModel.suggesting) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() }
                } else if (suggested.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        stringResource(R.string.onboarding_artists_from_genres),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    ArtistGrid(viewModel, suggested, selected, Modifier.weight(1f).fillMaxWidth())
                }
            }
            else -> ArtistGrid(viewModel, results, selected, Modifier.fillMaxSize())
        }
    }
}

/** The artists to pick, as circles: panel-relative columns (split-screen aware), a phone or narrow pane keeps 3. */
@Composable
private fun ArtistGrid(viewModel: OnboardingViewModel, artists: List<ArtistItem>, selected: Set<String>, modifier: Modifier) {
    BoxWithConstraints(modifier = modifier) {
        val columns = (maxWidth / 120.dp).toInt().coerceAtLeast(3)
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(artists, key = { it.id }) { artist ->
                val isSelected = artist.id in selected
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { ActionLog.tap(ActionId.ONBART_ARTIST); viewModel.toggle(artist) },
                ) {
                    Box(contentAlignment = Alignment.BottomEnd) {
                        AsyncImage(
                            model = artist.thumbnail,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(CircleShape)
                                .then(
                                    if (isSelected) Modifier.border(3.dp, AuraPalette.Teal, CircleShape)
                                    else Modifier
                                ),
                        )
                        if (isSelected) {
                            Box(
                                Modifier.size(26.dp).clip(CircleShape).background(AuraPalette.Teal),
                                Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.check),
                                    contentDescription = null,
                                    tint = AuraPalette.OnAccent,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        artist.title,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
