package iad1tya.echo.music.ui.newui

/*
 * Plan, phase 1 item 4 (registry rows 875 and 876): how many columns the Biblioteca LIST view uses, and when a detail page
 * (album, playlist, artist, automatic list) puts its header in a column of its own. Pure — no Android, no Compose — so the
 * numbers are tested on the JVM. The callers pass the width of the pane they are laid out in (the window layer's
 * `auraPaneWidthDp()` or their own BoxWithConstraints) and the layer's `isCompactHeight`.
 *
 * A compact window (< AURA_MEDIUM_MIN_WIDTH_DP: a phone, the folded Fold7's cover screen) ALWAYS gets one column: nothing
 * changes there.
 */

/**
 * Pure: columns of the Biblioteca LIST view (songs, albums, artists, playlists, the pinned hub) for a pane [paneWidthDp]
 * wide. One on a compact window or a compact-height one ([compactHeight]: a phone on its side keeps its list), as always;
 * from the medium width, as many 400 dp columns as fit (two from 800 dp, three from 1200 dp). The GRID view is not decided
 * here: it keeps its own adaptive cells (`auraLibraryCellDp`).
 */
@Suppress("UNUSED_PARAMETER")
internal fun auraLibraryListColumns(paneWidthDp: Float, compactHeight: Boolean): Int =
    // Owner 2026-12-01: «la interfaz plegable me gusta como estaba antes, en la versión 2.0.68, pero solo a la hora de explorar
    // la música» — one column on every window, as in 2.0.68 (rows 875/876 are undone for browsing; Ajustes keeps its two panes).
    1

/**
 * Pure: width (dp) of the header column of a detail page in a pane [paneWidthDp] wide, or `null` = one column, exactly as
 * before. Two columns need a window that is not compact (width) nor compact-height (a phone on its side keeps its page),
 * and room for both: the header at 40 % of the pane between 320 and 430 dp, and at least 400 dp left for the tracks —
 * from a 720 dp pane on (a medium pane where it fits, every expanded pane).
 */
@Suppress("UNUSED_PARAMETER")
internal fun auraDetailHeaderWidthDp(paneWidthDp: Float, compactHeight: Boolean): Float? =
    // Owner 2026-12-01: back to the 2.0.68 detail pages — always the one-column page (see [auraLibraryListColumns]).
    null
