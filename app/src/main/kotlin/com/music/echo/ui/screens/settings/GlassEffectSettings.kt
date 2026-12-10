/**
 * Aura Hi-Res Player (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package iad1tya.echo.music.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.LiquidGlassBlurRadiusKey
import iad1tya.echo.music.constants.LiquidGlassChromaticAberrationKey
import iad1tya.echo.music.constants.LiquidGlassGlobalEnabledKey
import iad1tya.echo.music.constants.LiquidGlassInteractiveKey
import iad1tya.echo.music.constants.LiquidGlassMiniPlayerEnabledKey
import iad1tya.echo.music.constants.LiquidGlassNavBarEnabledKey
import iad1tya.echo.music.constants.LiquidGlassSurfaceOpacityKey
import iad1tya.echo.music.constants.LiquidGlassSurfaceTintColorKey
import iad1tya.echo.music.constants.LiquidGlassVibrancyKey
import iad1tya.echo.music.ui.component.ColorPickerDialog
import iad1tya.echo.music.ui.component.DefaultDialog
import iad1tya.echo.music.ui.component.IconButton as AppIconButton
import iad1tya.echo.music.ui.component.Material3SettingsGroup
import iad1tya.echo.music.ui.component.Material3SettingsItem
import iad1tya.echo.music.ui.component.isGlassEligible
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * Liquid Glass (Beta) settings. The whole feature is DEFAULT OFF and additionally gated at
 * runtime by [isGlassEligible] (API 31+, raw tier MID/HIGH, not TV/car, Performance Mode off):
 * on ineligible devices the master switch is disabled and marked unavailable, and the effect
 * never renders regardless of the stored preferences.
 *
 * "Cristal interactivo" is the glass the Aura shell draws; NavigationBuilder.kt composes this screen
 * and the settings search points at it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassEffectSettings(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    val context = LocalContext.current
    // FORZABLE (owner directive 2026-08-29, S26 Ultra/One UI 8.5 report): the master switch must be
    // TOGGLEABLE on any device regardless of the OEM customization layer. The previous behavior gated
    // the switch itself behind isGlassEligible() (API/tier/TV/PerformanceMode), which on whole device
    // families rendered the row disabled — indistinguishable from a placebo setting. The eligibility
    // check now survives ONLY as the honest description of what the in-app pipeline guarantees; the
    // USER decides whether the effect renders. This is safe because the renderer that actually runs
    // is the haze shell glass (AuraGlass.kt — in-app RenderEffect blur, verified working on Samsung
    // where WINDOW blur is a silent no-op: HALLAZGO-034, rows 160/166), not the window-blur path.
    val glassEligible = remember { isGlassEligible(context) }

    val (globalEnabled, onGlobalEnabledChange) = rememberPreference(
        LiquidGlassGlobalEnabledKey, defaultValue = false
    )
    val (interactiveGlass, onInteractiveGlassChange) = rememberPreference(
        LiquidGlassInteractiveKey, defaultValue = false
    )
    val (vibrancy, onVibrancyChange) = rememberPreference(
        LiquidGlassVibrancyKey, defaultValue = 1f
    )
    val (blurRadius, onBlurRadiusChange) = rememberPreference(
        LiquidGlassBlurRadiusKey, defaultValue = 8f
    )
    val (chromaticAberration, onChromaticAberrationChange) = rememberPreference(
        // Owner 2026-12-02: OFF unless the user turned it on (a stored value always wins). Same default as MainActivity.
        LiquidGlassChromaticAberrationKey, defaultValue = false
    )
    // 0 marks the theme-adaptive default tint (see MainActivity); the picker then
    // shows the color the current theme resolves to.
    val (surfaceTintColorInt, onSurfaceTintColorChange) = rememberPreference(
        LiquidGlassSurfaceTintColorKey, defaultValue = 0
    )
    val adaptiveTintColor = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color(0xFFFAFAFA)
    } else {
        Color(0xFF121212)
    }
    val surfaceTintColor = if (surfaceTintColorInt == 0) {
        adaptiveTintColor
    } else {
        Color(surfaceTintColorInt)
    }
    val (surfaceOpacity, onSurfaceOpacityChange) = rememberPreference(
        LiquidGlassSurfaceOpacityKey, defaultValue = 0.4f
    )
    // Same defaults as MainActivity's GlassEffectConfig.
    val (miniPlayerEnabled, onMiniPlayerEnabledChange) = rememberPreference(
        LiquidGlassMiniPlayerEnabledKey, defaultValue = true
    )
    val (navBarEnabled, onNavBarEnabledChange) = rememberPreference(
        LiquidGlassNavBarEnabledKey, defaultValue = true
    )
    // The master switch governs the shell haze source (nav bar + mini pill + global top bar), and the two
    // per-component rows below are honoured by the Aura shell (see the group below). The classic
    // interface, its render sites and its route bounce were deleted on 2026-12-02.

    var showVibrancyDialog by rememberSaveable { mutableStateOf(false) }
    var showBlurRadiusDialog by rememberSaveable { mutableStateOf(false) }
    var showSurfaceOpacityDialog by rememberSaveable { mutableStateOf(false) }
    var showSurfaceTintDialog by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier
            .windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal)
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(
            Modifier.windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top)
            )
        )
        Material3SettingsGroup(
            title = stringResource(R.string.liquid_glass),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.check),
                    title = { Text(stringResource(R.string.liquid_glass_global_enabled)) },
                    description = {
                        // Honest description, never a gate (owner directive 2026-08-29): eligible
                        // devices keep the standard performance warning; anything else explains
                        // that forcing is deliberate and which pipeline actually renders.
                        Text(
                            stringResource(
                                if (glassEligible) {
                                    R.string.liquid_glass_performance_warning
                                } else {
                                    R.string.liquid_glass_forced_description
                                }
                            ) + "\n" + stringResource(R.string.liquid_glass_new_design_bars_desc)
                        )
                    },
                    enabled = true,
                    trailingContent = {
                        Switch(
                            checked = globalEnabled,
                            onCheckedChange = onGlobalEnabledChange,
                            enabled = true,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (globalEnabled) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onGlobalEnabledChange(!globalEnabled) }
                ),
                // "Cristal interactivo" — la otra versión del efecto (orden del dueño 2026-09-16:
                // *"otra versión de liquid glass que se pueda aplicar a las dos versiones de mi
                // apariencia"*). Vive DENTRO del grupo del interruptor maestro y deshabilitada cuando
                // ese está apagado, porque no es un efecto aparte: es otra receta para las mismas
                // superficies. Funciona en las DOS apariencias — con la nueva, MainActivity empieza a
                // grabar la capa de fondo que esta receta muestrea justo cuando esto se enciende.
                Material3SettingsItem(
                    icon = painterResource(R.drawable.tune),
                    title = { Text(stringResource(R.string.liquid_glass_interactive)) },
                    description = { Text(stringResource(R.string.liquid_glass_interactive_desc)) },
                    enabled = globalEnabled,
                    trailingContent = {
                        Switch(
                            checked = interactiveGlass,
                            onCheckedChange = onInteractiveGlassChange,
                            enabled = globalEnabled,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (interactiveGlass) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { if (globalEnabled) onInteractiveGlassChange(!interactiveGlass) }
                )
            )
        )

        Spacer(modifier = Modifier.height(27.dp))

        // Owner 2026-12-02 (design audit, item 7): the two per-surface switches are back because the new shell now
        // honours them (AuraShell.kt: AuraMiniPlayer, AuraNavigationBar, AuraWideNavCapsule) — off, that surface draws
        // its non-glass ground.
        Material3SettingsGroup(
            title = stringResource(R.string.liquid_glass_per_component),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.music_note),
                    title = { Text(stringResource(R.string.liquid_glass_mini_player)) },
                    // Row 1051: the new design's phone bar and mini always wear glass, whatever these two switches say.
                    description = { Text(stringResource(R.string.liquid_glass_new_design_bars_desc)) },
                    trailingContent = {
                        Switch(
                            checked = miniPlayerEnabled,
                            onCheckedChange = onMiniPlayerEnabledChange,
                            enabled = globalEnabled,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (miniPlayerEnabled) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    // Only with Liquid Glass on: with it off (or Performance Mode) no surface draws glass at all.
                    enabled = globalEnabled,
                    onClick = { onMiniPlayerEnabledChange(!miniPlayerEnabled) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.nav_bar),
                    title = { Text(stringResource(R.string.liquid_glass_nav_bar)) },
                    description = { Text(stringResource(R.string.liquid_glass_new_design_bars_desc)) },
                    trailingContent = {
                        Switch(
                            checked = navBarEnabled,
                            onCheckedChange = onNavBarEnabledChange,
                            enabled = globalEnabled,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (navBarEnabled) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    // Only with Liquid Glass on: with it off (or Performance Mode) no surface draws glass at all.
                    enabled = globalEnabled,
                    onClick = { onNavBarEnabledChange(!navBarEnabled) }
                ),
            )
        )

        Spacer(modifier = Modifier.height(27.dp))

        // Owner 2026-12-02 («no quiero que dejes nada pendiente»): the Aura glass with «Cristal interactivo» on DOES read
        // three of these values (vibrancy, blur radius, chromatic aberration — GlassEffect.kt liquidGlassInteractive), so
        // they are offered there and work. Lens height/amount and depth only ever drove the classic glass, deleted with it.
        // Row 1051: the new design's phone bar and mini always use them too (auraBarsGlass, while AuraNavFold.glassBar).
        val fineEffectsLive = (globalEnabled && interactiveGlass) || iad1tya.echo.music.ui.newui.AuraNavFold.glassBar
        val vibrancyRow = Material3SettingsItem(
            icon = painterResource(R.drawable.tune),
            title = { Text(stringResource(R.string.liquid_glass_vibrancy)) },
            description = { Text(stringResource(R.string.liquid_glass_vibrancy_desc)) },
            enabled = fineEffectsLive,
            onClick = { ActionLog.tap(ActionId.GLASS_VIBRANCY); showVibrancyDialog = true }
        )
        val blurRadiusRow = Material3SettingsItem(
            icon = painterResource(R.drawable.tune),
            title = { Text(stringResource(R.string.liquid_glass_blur_radius)) },
            description = { Text(stringResource(R.string.liquid_glass_blur_radius_desc)) },
            enabled = fineEffectsLive,
            onClick = { ActionLog.tap(ActionId.GLASS_BLUR_RADIUS); showBlurRadiusDialog = true }
        )
        val chromaticRow = Material3SettingsItem(
            icon = painterResource(R.drawable.tune),
            title = { Text(stringResource(R.string.liquid_glass_chromatic_aberration)) },
            enabled = fineEffectsLive,
            trailingContent = {
                Switch(
                    checked = chromaticAberration,
                    onCheckedChange = onChromaticAberrationChange,
                    enabled = fineEffectsLive,
                    thumbContent = {
                        Icon(
                            painter = painterResource(
                                id = if (chromaticAberration) R.drawable.check else R.drawable.close
                            ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize)
                        )
                    }
                )
            },
            onClick = { onChromaticAberrationChange(!chromaticAberration) }
        )
        Material3SettingsGroup(
            title = stringResource(R.string.liquid_glass_effects),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.palette),
                    title = { Text("El cristal de Aura se ajusta solo") },
                    description = {
                        Text(
                            "El cristal del reproductor, el mini reproductor y la barra de abajo toma los colores de " +
                                "la portada automáticamente. Con «Cristal interactivo» encendido, la viveza, el " +
                                "desenfoque y la aberración cromática de abajo también lo cambian; en Android 12 o posterior, " +
                                "con el diseño nuevo en el teléfono, siempre en la barra de abajo y el mini reproductor (salvo con el Modo " +
                                "alto rendimiento).",
                        )
                    },
                    enabled = false,
                    keepDescriptionLegible = true,
                ),
                vibrancyRow,
                blurRadiusRow,
                chromaticRow,
            ),
        )

        Spacer(modifier = Modifier.height(27.dp))

        Material3SettingsGroup(
            title = stringResource(R.string.liquid_glass_appearance),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.palette),
                    title = { Text(stringResource(R.string.liquid_glass_surface_tint)) },
                    description = { Text(stringResource(R.string.liquid_glass_surface_tint_desc)) },
                    onClick = { ActionLog.tap(ActionId.GLASS_SURFACE_TINT); showSurfaceTintDialog = true }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.tune),
                    title = { Text(stringResource(R.string.liquid_glass_surface_opacity)) },
                    description = { Text(stringResource(R.string.liquid_glass_surface_opacity_desc)) },
                    onClick = { ActionLog.tap(ActionId.GLASS_SURFACE_OPACITY); showSurfaceOpacityDialog = true }
                ),
            )
        )

        Spacer(modifier = Modifier.height(16.dp))
        Spacer(
            Modifier.windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom)
            )
        )
    }

    if (showVibrancyDialog) {
        var tempValue by remember { mutableFloatStateOf(vibrancy) }
        DefaultDialog(
            onDismiss = { tempValue = vibrancy; showVibrancyDialog = false },
            buttons = {
                TextButton(onClick = { ActionLog.tap(ActionId.GLASS_VIBRANCY_RESET); tempValue = 1f }) { Text(stringResource(R.string.reset)) }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = { ActionLog.tap(ActionId.GLASS_VIBRANCY_CANCEL); tempValue = vibrancy; showVibrancyDialog = false }) { Text(stringResource(android.R.string.cancel)) }
                TextButton(onClick = { ActionLog.tap(ActionId.GLASS_VIBRANCY_CONFIRM); onVibrancyChange(tempValue); showVibrancyDialog = false }) { Text(stringResource(android.R.string.ok)) }
            }
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                Text(text = stringResource(R.string.liquid_glass_vibrancy), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 16.dp))
                Text(text = "%.2f".format(tempValue), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 16.dp))
                Slider(value = tempValue, onValueChange = { tempValue = it }, valueRange = 0f..2f, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    if (showBlurRadiusDialog) {
        var tempValue by remember { mutableFloatStateOf(blurRadius) }
        DefaultDialog(
            onDismiss = { tempValue = blurRadius; showBlurRadiusDialog = false },
            buttons = {
                TextButton(onClick = { ActionLog.tap(ActionId.GLASS_BLUR_RADIUS_RESET); tempValue = 8f }) { Text(stringResource(R.string.reset)) }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = { ActionLog.tap(ActionId.GLASS_BLUR_RADIUS_CANCEL); tempValue = blurRadius; showBlurRadiusDialog = false }) { Text(stringResource(android.R.string.cancel)) }
                TextButton(onClick = { ActionLog.tap(ActionId.GLASS_BLUR_RADIUS_CONFIRM); onBlurRadiusChange(tempValue); showBlurRadiusDialog = false }) { Text(stringResource(android.R.string.ok)) }
            }
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                Text(text = stringResource(R.string.liquid_glass_blur_radius), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 16.dp))
                Text(text = "%.0f".format(tempValue), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 16.dp))
                Slider(value = tempValue, onValueChange = { tempValue = it }, valueRange = 0f..100f, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    if (showSurfaceOpacityDialog) {
        var tempValue by remember { mutableFloatStateOf(surfaceOpacity) }
        DefaultDialog(
            onDismiss = { tempValue = surfaceOpacity; showSurfaceOpacityDialog = false },
            buttons = {
                TextButton(onClick = { ActionLog.tap(ActionId.GLASS_SURFACE_OPACITY_RESET); tempValue = 0.4f }) { Text(stringResource(R.string.reset)) }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = { ActionLog.tap(ActionId.GLASS_SURFACE_OPACITY_CANCEL); tempValue = surfaceOpacity; showSurfaceOpacityDialog = false }) { Text(stringResource(android.R.string.cancel)) }
                TextButton(onClick = { ActionLog.tap(ActionId.GLASS_SURFACE_OPACITY_CONFIRM); onSurfaceOpacityChange(tempValue); showSurfaceOpacityDialog = false }) { Text(stringResource(android.R.string.ok)) }
            }
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                Text(text = stringResource(R.string.liquid_glass_surface_opacity), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 16.dp))
                Text(text = "%.2f".format(tempValue), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 16.dp))
                Slider(value = tempValue, onValueChange = { tempValue = it }, valueRange = 0f..1f, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    if (showSurfaceTintDialog) {
        ColorPickerDialog(
            initialColor = surfaceTintColor,
            title = stringResource(R.string.liquid_glass_surface_tint),
            onDismiss = { showSurfaceTintDialog = false },
            onConfirm = { color ->
                onSurfaceTintColorChange(color.toArgb())
                showSurfaceTintDialog = false
            },
            // Reset restores the theme-adaptive default rather than a fixed color.
            onReset = {
                onSurfaceTintColorChange(0)
                showSurfaceTintDialog = false
            },
        )
    }

    iad1tya.echo.music.ui.component.AuraTopAppBar(
        title = { Text(stringResource(R.string.liquid_glass_settings)) },
        navigationIcon = {
            AppIconButton(
                onClick = { ActionLog.tap(ActionId.GLASS_BACK); navController.navigateUp() },
                onLongClick = null,
            ) {
                Icon(
                    painterResource(R.drawable.arrow_back),
                    contentDescription = null,
                )
            }
        }
    )
}
