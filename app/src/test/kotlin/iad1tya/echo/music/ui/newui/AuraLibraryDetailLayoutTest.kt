package iad1tya.echo.music.ui.newui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Registry rows 875 and 876 put the Biblioteca list and the detail pages in columns on a wide pane. Owner 2026-12-01: «la
 * interfaz plegable me gusta como estaba antes, en la versión 2.0.68, pero solo a la hora de explorar la música» — browsing is
 * one column on every window again, as in 2.0.68.
 */
class AuraLibraryDetailLayoutTest {

    @Test
    fun `the Biblioteca list is one column on every window`() {
        for (compact in listOf(false, true)) {
            var w = 0f
            while (w <= 3000f) {
                assertEquals("$w", 1, auraLibraryListColumns(w, compactHeight = compact))
                w += 7f
            }
        }
    }

    @Test
    fun `detail pages keep the one-column page on every window`() {
        for (compact in listOf(false, true)) {
            var w = 0f
            while (w <= 3000f) {
                assertNull("$w", auraDetailHeaderWidthDp(w, compactHeight = compact))
                w += 3f
            }
        }
    }
}
