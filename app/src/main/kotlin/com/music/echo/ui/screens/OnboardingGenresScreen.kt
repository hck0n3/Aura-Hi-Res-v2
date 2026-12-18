package iad1tya.echo.music.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.edit
import androidx.navigation.NavController
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.OnboardingGenresKey
import iad1tya.echo.music.ui.newui.AuraChip
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.screens.welcome.WelcomeGhostButton
import iad1tya.echo.music.ui.screens.welcome.WelcomePillButton
import iad1tya.echo.music.ui.screens.welcome.WelcomePortadaArt
import iad1tya.echo.music.ui.screens.welcome.WelcomePortadaIntro
import iad1tya.echo.music.ui.screens.welcome.WelcomePortadaScreen
import iad1tya.echo.music.ui.screens.welcome.WelcomePortadaTitle
import iad1tya.echo.music.ui.screens.welcome.rememberWelcomePortada
import iad1tya.echo.music.ui.screens.Screens
import iad1tya.echo.music.utils.dataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

private val GENRES = listOf(
    "Pop", "Rock", "Hip-Hop / Rap", "R&B", "Electrónica", "Reggaetón", "Latina",
    "Trap", "K-Pop", "Indie", "Jazz", "Clásica", "Country", "Metal", "Cristiana / Gospel",
    "Salsa", "Bachata", "Banda / Regional", "Blues", "Folk", "Punk", "Soul", "Funk", "Lo-fi",
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OnboardingGenresScreen(
    navController: NavController,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(setOf<String>()) }
    // Row 871: opened from Ajustes ▸ Contenido now, so it starts from what is saved — «Guardar» must never wipe the
    // genres picked earlier just because the screen opened empty.
    LaunchedEffect(Unit) {
        val saved = context.dataStore.data.first()[OnboardingGenresKey].orEmpty()
            .split(',').map { it.trim() }.filter { it in GENRES }.toSet()
        if (selected.isEmpty()) selected = saved
    }

    fun goBack() {
        navController.popBackStack()
    }

    // Row 1685 (owner 2026-12-18, «Artistas en la bienvenida»): opened from «Conecta tu música», the genres lead to the artists of
    // those genres. The artist step takes this page's place, so it sits right above the welcome (a step of it, row 871) and
    // «Guardar» / «Cancelar» there go back to «Conecta tu música». Opened from Ajustes, as before.
    val fromWelcome = remember {
        navController.previousBackStackEntry?.destination?.route == iad1tya.echo.music.ui.screens.welcome.WELCOME_CONNECT_ROUTE
    }

    // Row 1685 review: a quick double tap on «Continuar» ran this twice; the second navigate found no "onboarding_genres" to pop
    // and stacked a second artist step.
    var continuing by remember { mutableStateOf(false) }

    fun persistAndContinue() {
        if (continuing) return
        continuing = true
        scope.launch {
            context.dataStore.edit { it[OnboardingGenresKey] = selected.joinToString(",") }
            if (fromWelcome) {
                navController.navigate("onboarding_artists") { popUpTo("onboarding_genres") { inclusive = true } }
            } else {
                goBack()
            }
        }
    }

    val onSave: () -> Unit = { ActionLog.tap(ActionId.ONBGEN_CONTINUE); persistAndContinue() }
    val onCancel: () -> Unit = { ActionLog.tap(ActionId.ONBGEN_SKIP); goBack() }
    val saveText = stringResource(if (fromWelcome) R.string.welcome_continue else R.string.save) +
        if (selected.isEmpty()) "" else " (${selected.size})"
    val chips: @Composable () -> Unit = {
        GENRES.forEach { genre ->
            AuraChip(
                text = genre,
                selected = genre in selected,
                onClick = {
                    ActionLog.tap(ActionId.ONBGEN_GENRE)
                    selected = if (genre in selected) selected - genre else selected + genre
                },
                glass = true,
            )
        }
    }

    // Row 1138 (owner 2026-12-13, «A · Portada y negro»): the new design's look, the same genres, «Guardar» and «Cancelar».
    if (rememberWelcomePortada()) {
        WelcomePortadaScreen(
            art = WelcomePortadaArt.Genres,
            bottomBar = {
                WelcomePillButton(text = saveText, onClick = onSave, modifier = Modifier.fillMaxWidth())
                WelcomeGhostButton(text = stringResource(R.string.cancel), onClick = onCancel, modifier = Modifier.fillMaxWidth())
            },
        ) {
            WelcomePortadaTitle(
                "¿Qué géneros te gustan?",
                style = AuraType.ScreenTitle.copy(fontSize = 30.sp, lineHeight = 36.sp),
            )
            WelcomePortadaIntro("Opcional — ayuda a afinar tus recomendaciones")
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { chips() }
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
                    Text("¿Qué géneros te gustan?", fontWeight = FontWeight.Bold)
                    Text(
                        "Opcional — ayuda a afinar tus recomendaciones",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            })
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                Button(
                    onClick = onSave,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                ) {
                    Text(saveText)
                }
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.cancel)) }
            }
        },
    ) { padding ->
        FlowRow(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) { chips() }
    }
}
