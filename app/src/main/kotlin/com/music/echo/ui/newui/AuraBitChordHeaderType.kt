/*
 * Row 1064 (owner 2026-12-10, beta9: «Todos los títulos cuando uno entra en álbum, artista, playlist deben estar centrados y con
 * el estilo de BitChord»): the list pages' own headers take the type of BitChord's release header.
 * Adapted from kushagrasinghx/BitChord@06b6585 (GPL-3.0): ui/screens/DetailScreen.kt `ReleaseHeader` (the title in
 * headlineMedium, the credit in titleLarge at 19 sp and normal weight, the meta line in labelMedium, all centred), the same
 * styles [AuraBitChordReleaseHeader] draws on the album page.
 */
package iad1tya.echo.music.ui.newui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp

internal object AuraBitChordHeaderType {
    /** The page's name: up to two lines, centred. */
    val Title: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center)

    /** The line under the name (the list's author or artist). */
    val Credit: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal, fontSize = 19.sp, textAlign = TextAlign.Center)

    /** The small lines after it (source, count and length). */
    val Meta: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.labelMedium.copy(textAlign = TextAlign.Center)
}
