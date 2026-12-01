package iad1tya.echo.music.playback.audio

import android.content.Context
import androidx.datastore.preferences.core.edit
import iad1tya.echo.music.constants.FidelityModeKey
import iad1tya.echo.music.utils.dataStore
import kotlinx.coroutines.flow.first

/**
 * Owner 2026-12-01: an EQ profile carries every Sound setting, «Modo Fidelidad» included. Fidelity is a playback-side mode
 * (row 902: the equalizer and Superpowered sources never know about it), so its entry of the profile's effects map lives
 * here, next to the mode, and the callers of `SoundEffectsSnapshot` add it. Same shape as the snapshot: 1f / 0f, and a
 * profile without the entry leaves the mode as it is.
 */
object ProfileFidelityField {
    private const val NAME = "fidelityMode"

    suspend fun capture(context: Context): Map<String, Float> =
        mapOf(NAME to if (context.dataStore.data.first()[FidelityModeKey] ?: false) 1f else 0f)

    suspend fun apply(context: Context, effects: Map<String, Float>) {
        val value = effects[NAME] ?: return
        context.dataStore.edit { it[FidelityModeKey] = value > 0.5f }
    }
}
